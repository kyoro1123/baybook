// JNI bridge to Zyphra's ZONOS3 runtime: load the backbone and the ZAC codec, speak one
// passage at a time as a stream of 16-bit PCM chunks, cancel from any thread.
//
// The path follows the runtime's own server: normalize the text (digits, dates, money
// into words, zyphra-textnorm), build the prompt with the speaker
// embedding, generate code rows, and decode them with the codec's streaming decoder as
// they become complete, so sound starts long before the passage is finished.
//
// Everything about scheduling, caching and retries lives in Kotlin; this file only
// translates between the two worlds.

#include <jni.h>
#include <android/log.h>

#include <algorithm>
#include <atomic>
#include <cmath>
#include <cstdint>
#include <string>
#include <utility>
#include <vector>

#include "ggml-cpu.h"
#include "npy.h"
#include "zac.h"
#include "zonos3.h"
#include "zyphra_textnorm.h"

#define TAG "BaybookTts"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, TAG, __VA_ARGS__)

namespace {

constexpr jint STATUS_OK = 0;
constexpr jint STATUS_FAILED = -1;
constexpr jint STATUS_CANCELLED = -5;

// Frames decoded per codec call: a short first window so sound starts quickly, then
// doubling up to about a second (15 frames a second), where the codec is efficient.
constexpr int FIRST_WINDOW = 4;
constexpr int MAX_WINDOW = 16;

// The same loudness and brightness asked of every passage. Left unknown, the model picks
// both afresh each time: a passage tends to start loud and fade, and the next starts loud
// again, as if a different reader had taken over (upstream issue #12, where the authors
// point to these condition rows). Values are bucketed by the checkpoint's own edges, so a
// retrained model with other edges still gets the nearest bucket. Speaking rate stays
// unknown: the model paces itself to the text, which reads more naturally than a fixed rate.
constexpr double LOUDNESS_LUFS = -19.0;
constexpr double FMAX_HZ = 18000.0;

std::vector<int32_t> condition_buckets(const zonos3_model & model) {
    if (model.hp.n_cond == 0) return {};
    // Start all unknown (the bucket count is the unknown id), then fill what we set.
    std::vector<int32_t> buckets(model.hp.cond_bucket_counts.begin(), model.hp.cond_bucket_counts.end());
    const std::pair<const char *, double> wanted[] = {{"loudness", LOUDNESS_LUFS}, {"fmax", FMAX_HZ}};
    for (const auto & [name, value] : wanted) {
        const int index = zonos3_condition_index(model, name);
        if (index < 0) continue;
        const int bucket = zonos3_condition_bucket(model, index, value);
        if (bucket >= 0) buckets[index] = bucket;
    }
    return buckets;
}

struct Engine {
    zonos3_model      model;
    zac_model         zac;
    bool              zac_loaded = false;
    zyphra_textnorm * textnorm = nullptr;
    std::atomic<bool> cancelled{false};
};

void destroy(Engine * engine) {
    if (engine->textnorm) zyphra_textnorm_delete(engine->textnorm);
    if (engine->zac_loaded) zac_free(engine->zac);
    zonos3_model_free(engine->model);
    delete engine;
}

void set_threads(ggml_backend_t backend, int threads) {
    if (backend != nullptr && ggml_backend_is_cpu(backend)) ggml_backend_cpu_set_n_threads(backend, threads);
}

// Java's "modified UTF-8" differs from UTF-8 for characters outside the BMP, which
// books do contain (rare CJK, emoji), so go through UTF-16 ourselves.
std::string utf8(JNIEnv * env, jstring s) {
    const jsize n = env->GetStringLength(s);
    std::u16string units(static_cast<size_t>(n), u'\0');
    env->GetStringRegion(s, 0, n, reinterpret_cast<jchar *>(units.data()));
    std::string out;
    out.reserve(units.size() * 3);
    for (size_t i = 0; i < units.size(); ++i) {
        uint32_t c = units[i];
        if (c >= 0xD800 && c < 0xDC00 && i + 1 < units.size() && units[i + 1] >= 0xDC00 && units[i + 1] < 0xE000) {
            c = 0x10000 + ((c - 0xD800) << 10) + (units[++i] - 0xDC00);
        } else if (c >= 0xD800 && c < 0xE000) {
            c = 0xFFFD;  // a lone surrogate
        }
        if (c < 0x80) {
            out += static_cast<char>(c);
        } else if (c < 0x800) {
            out += static_cast<char>(0xC0 | (c >> 6));
            out += static_cast<char>(0x80 | (c & 0x3F));
        } else if (c < 0x10000) {
            out += static_cast<char>(0xE0 | (c >> 12));
            out += static_cast<char>(0x80 | ((c >> 6) & 0x3F));
            out += static_cast<char>(0x80 | (c & 0x3F));
        } else {
            out += static_cast<char>(0xF0 | (c >> 18));
            out += static_cast<char>(0x80 | ((c >> 12) & 0x3F));
            out += static_cast<char>(0x80 | ((c >> 6) & 0x3F));
            out += static_cast<char>(0x80 | (c & 0x3F));
        }
    }
    return out;
}

// The words the model should say: "2026年" -> "二零二六年", "$3.50" -> "three dollars
// fifty". Never fails; a sentence the grammar cannot handle comes back as typed.
std::string spoken(const Engine & engine, const std::string & text, const std::string & language) {
    if (engine.textnorm == nullptr) return text;
    char * out = zyphra_textnorm_normalize(engine.textnorm, text.data(), text.size(), language.data(), language.size());
    if (out == nullptr) return text;
    std::string result = out;
    zyphra_textnorm_free(out);
    return result;
}

// Hands decoded audio to Kotlin: drops the silence-prefill samples (decoded only as
// context), applies the codec's headroom gain and the runtime's soft limiter, as the
// server's output stage does.
struct Output {
    JNIEnv *  env;
    jobject   sink;
    jmethodID on_pcm;
    int64_t   skip;
    float     gain;
    bool      stopped = false;  // the reader no longer wants it, or the call failed

    void emit(std::vector<float> & pcm) {
        if (stopped || pcm.empty()) return;
        if (skip > 0) {
            const size_t n = std::min(pcm.size(), static_cast<size_t>(skip));
            pcm.erase(pcm.begin(), pcm.begin() + static_cast<std::ptrdiff_t>(n));
            skip -= static_cast<int64_t>(n);
        }
        if (pcm.empty()) return;
        for (float & v : pcm) v *= gain;
        zonos3_soft_limit(pcm.data(), pcm.size());

        const auto n = static_cast<jsize>(pcm.size());
        jshortArray array = env->NewShortArray(n);
        if (array == nullptr) { stopped = true; return; }
        std::vector<jshort> out(pcm.size());
        for (size_t i = 0; i < pcm.size(); ++i) {
            out[i] = static_cast<jshort>(std::lrintf(std::clamp(pcm[i], -1.0f, 1.0f) * 32767.0f));
        }
        env->SetShortArrayRegion(array, 0, n, out.data());
        const jboolean go_on = env->CallBooleanMethod(sink, on_pcm, array, n);
        env->DeleteLocalRef(array);
        if (env->ExceptionCheck() || !go_on) stopped = true;
    }
};

}  // namespace

extern "C" JNIEXPORT jlong JNICALL
Java_app_baybook_data_speech_NativeTts_init(JNIEnv * env, jobject, jstring backbone, jstring codec, jint threads) {
    auto * engine = new Engine();
    const std::string backbone_path = utf8(env, backbone);
    const std::string codec_path = utf8(env, codec);
    if (!zonos3_model_load(engine->model, backbone_path.c_str(), /*use_gpu=*/false)) {
        LOGW("load failed: %s", backbone_path.c_str());
        destroy(engine);
        return 0;
    }
    engine->zac_loaded = zac_load(engine->zac, codec_path.c_str(), /*use_gpu=*/false);
    if (!engine->zac_loaded) {
        LOGW("codec load failed: %s", codec_path.c_str());
        destroy(engine);
        return 0;
    }
    // Without it numbers are read as the model guesses; speech still works.
    engine->textnorm = zyphra_textnorm_new(nullptr, 0);
    if (engine->textnorm == nullptr) LOGW("text normalizer unavailable");
    // Both default to ggml's four threads. The codec is most of the work (measured on the
    // phone: 3.3 s with four threads, 2.75 s with six, for 9.6 s of speech).
    set_threads(engine->model.backend, threads);
    set_threads(engine->zac.backend, threads);
    LOGI("zonos3 ready, %d threads", threads);
    return reinterpret_cast<jlong>(engine);
}

extern "C" JNIEXPORT jint JNICALL
Java_app_baybook_data_speech_NativeTts_synthesize(
    JNIEnv * env, jobject, jlong handle, jstring text, jstring voice, jstring language, jlong seed, jint max_frames,
    jobject sink) {
    auto * engine = reinterpret_cast<Engine *>(handle);
    if (engine == nullptr) return STATUS_FAILED;
    engine->cancelled.store(false);
    const zonos3_model & model = engine->model;
    const zac_model & zac = engine->zac;

    std::vector<float> speaker;
    std::vector<int64_t> shape;
    const std::string voice_path = utf8(env, voice);
    if (!npy::load_f32(voice_path, speaker, shape) || speaker.size() != model.hp.speaker_dim) {
        LOGW("voice %s: not a %u-value embedding", voice_path.c_str(), model.hp.speaker_dim);
        return STATUS_FAILED;
    }
    zonos3_prompt_options options;
    options.speaker_embedding = speaker.data();
    options.condition_buckets = condition_buckets(model);
    zonos3_prompt prompt;
    std::string err;
    if (!zonos3_build_prompt(model, spoken(*engine, utf8(env, text), utf8(env, language)), options, prompt, &err)) {
        LOGW("prompt: %s", err.c_str());
        return STATUS_FAILED;
    }
    // The prompt and every generated frame must fit the trained context.
    const int frames = std::min<int>(std::max(max_frames, 1), static_cast<int>(model.hp.n_ctx_train) - prompt.n_rows);
    if (frames <= 0) return STATUS_FAILED;

    zonos3_sampling sampling;
    // Same seed, same audio: a cancelled load is retried from the byte it stopped at.
    sampling.seed = static_cast<uint32_t>(static_cast<uint64_t>(seed) & 0xffffffffull);

    const int ncb = static_cast<int>(model.hp.n_codebooks);
    const int prefill = prompt.prefill_frames;
    // The stream starts with the silence-prefill rows; row r holds codebook c of frame r - c.
    std::vector<int32_t> rows = zonos3_prefill_codes(model, prompt);
    jclass cls = env->GetObjectClass(sink);
    Output out{env, sink, env->GetMethodID(cls, "onPcm", "([SI)Z"),
               static_cast<int64_t>(prefill) * zac_samples_per_frame(zac), zac_output_gain(zac, -1.0)};
    env->DeleteLocalRef(cls);

    zac_stream stream;
    std::vector<float> pcm;
    int eos = -1;  // first frame past the speech, in stream rows; known once any codebook says stop
    int window = FIRST_WINDOW;
    bool codec_failed = false;

    const zonos3_frame_cb on_frame = [&](int index, const int32_t * codes, int n) {
        if (engine->cancelled.load(std::memory_order_relaxed) || out.stopped) return false;
        rows.insert(rows.end(), codes, codes + n);
        for (int c = 0; c < n; ++c) {
            if (codes[c] == static_cast<int32_t>(model.hp.eoa_id)) {
                const int at = prefill + index - c;
                eos = eos < 0 ? at : std::min(eos, at);
            }
        }
        const int height = static_cast<int>(rows.size()) / ncb;
        int complete = height - (ncb - 1);
        if (eos >= 0) complete = std::min(complete, eos);
        if (complete - stream.n_done >= window) {
            pcm.clear();
            if (!zac_stream_decode(zac, stream, rows.data(), height, complete, pcm)) {
                codec_failed = true;
                return false;
            }
            out.emit(pcm);
            window = std::min(window * 2, MAX_WINDOW);
        }
        return !out.stopped;
    };

    std::vector<int32_t> generated;
    int eos_frame = -1;
    const int made = zonos3_generate(model, prompt, frames, sampling, 1.0f, generated, eos_frame, true, nullptr, on_frame);
    if (engine->cancelled.load() || (out.stopped && !env->ExceptionCheck())) return STATUS_CANCELLED;
    if (made < 0 || codec_failed || env->ExceptionCheck()) {
        LOGW("synthesis failed (generated %d, codec %s)", made, codec_failed ? "failed" : "ok");
        return STATUS_FAILED;
    }

    // The rest of the speech, then the codec's held-back tail.
    const int height = static_cast<int>(rows.size()) / ncb;
    const int end_of_speech = eos_frame >= 0 ? eos_frame : eos;
    const int last = std::min(end_of_speech >= 0 ? end_of_speech : height, height - ncb + 1);
    pcm.clear();
    if ((last > stream.n_done && !zac_stream_decode(zac, stream, rows.data(), height, last, pcm)) ||
        !zac_stream_flush(zac, stream, pcm)) {
        LOGW("codec failed at the end");
        return STATUS_FAILED;
    }
    out.emit(pcm);
    if (env->ExceptionCheck()) return STATUS_FAILED;
    return out.stopped ? STATUS_CANCELLED : STATUS_OK;
}

extern "C" JNIEXPORT void JNICALL
Java_app_baybook_data_speech_NativeTts_cancel(JNIEnv *, jobject, jlong handle) {
    auto * engine = reinterpret_cast<Engine *>(handle);
    if (engine) engine->cancelled.store(true);
}

extern "C" JNIEXPORT void JNICALL
Java_app_baybook_data_speech_NativeTts_free(JNIEnv *, jobject, jlong handle) {
    auto * engine = reinterpret_cast<Engine *>(handle);
    if (engine) destroy(engine);
}
