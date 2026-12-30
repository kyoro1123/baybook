// JNI bridge to Zyphra's ZONOS3 runtime: load the backbone and the ZAC codec, speak one
// passage at a time as a stream of 16-bit PCM chunks, cancel from any thread.
//
// The path follows the runtime's own server: normalize the text (digits, dates, money
// into words, zyphra-textnorm), build the prompt with the speaker embedding, generate
// code rows under LACI, and decode them with the codec's streaming decoder as they become
// final, so sound starts long before the passage is finished.
//
// LACI (the server's `laci: true`, src/server/scheduler.cpp) watches the model's reading
// position while it speaks. A skipped phrase, a stall, a passage ended early, or speech
// running on past the text is rolled back to where it went wrong and spoken again with
// another seed; once the text is read, the take ends a second later. Left alone, the model
// does all four now and then, most of all with a speaker embedding, which is how we speak.
//
// Everything about scheduling, caching and retries lives in Kotlin; this file only
// translates between the two worlds.

#include <jni.h>
#include <android/log.h>
#include <dlfcn.h>
#include <sched.h>

#include <algorithm>
#include <atomic>
#include <chrono>
#include <cmath>
#include <cstdint>
#include <cstdlib>
#include <exception>
#include <memory>
#include <optional>
#include <string>
#include <utility>
#include <vector>

#include "ggml-cpu.h"
#include "laci-heads-en.h"
#include "laci-heads-zh.h"
#include "npy.h"
#include "npu.h"
#include "utf8.h"
#include "zac.h"
#include "zonos3-laci.h"
#include "zonos3-sampler.h"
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
    // By the book's language; empty when the heads could not be read (then speech runs unguarded).
    std::optional<zonos3_laci::LaciHeads> heads_zh, heads_en;
    std::atomic<bool> cancelled{false};
    int               threads = 1;

    const zonos3_laci::LaciHeads * heads(const std::string & language) const {
        const auto & h = language == "zh" ? heads_zh : heads_en;
        return h ? &*h : nullptr;
    }
};

std::optional<zonos3_laci::LaciHeads> parse_heads(const unsigned char * json, size_t len, const char * name) {
    try {
        return zonos3_laci::LaciHeads::parse(std::string(reinterpret_cast<const char *>(json), len), name);
    } catch (const std::exception & e) {
        LOGW("LACI heads %s: %s", name, e.what());
        return std::nullopt;
    }
}

void destroy(Engine * engine) {
    if (engine->textnorm) zyphra_textnorm_delete(engine->textnorm);
    if (engine->zac_loaded) zac_free(engine->zac);
    zonos3_model_free(engine->model);
    delete engine;
}

void set_threads(ggml_backend_t backend, int threads) {
    if (backend != nullptr && ggml_backend_is_cpu(backend)) ggml_backend_cpu_set_n_threads(backend, threads);
}

// Never more threads than the cores Android lets us use, which it can cut at any moment,
// for one when the screen goes off. ggml's threads wait for each other at every step, so
// one thread without a core holds up all the rest: six threads on four cores had not
// finished 36 s of speech after 100 s, four threads took 31 s.
void fit_threads(Engine & engine) {
    cpu_set_t cores;
    if (sched_getaffinity(0, sizeof(cores), &cores) != 0) return;
    const int threads = std::min(engine.threads, CPU_COUNT(&cores));
    set_threads(engine.model.backend, threads);
    set_threads(engine.zac.backend, threads);
}

// The codec's big matrix products suit a Snapdragon's NPU: a third of the CPU's time, and a
// cooler phone. The backbone's many tiny steps stay on the CPU.
bool load_codec(Engine & engine, const std::string & path, bool npu) {
    if (!npu || npu_generation() == 0) return zac_load(engine.zac, path.c_str(), /*use_gpu=*/false);
    // The NPU's half of ggml, one small library per chip generation, is unpacked next to this one.
    Dl_info self;
    if (dladdr(reinterpret_cast<const void *>(&load_codec), &self) != 0) {
        const std::string lib = self.dli_fname;
        setenv("ADSP_LIBRARY_PATH", lib.substr(0, lib.rfind('/')).c_str(), /*overwrite=*/1);
    }
    try {
        if (zac_load(engine.zac, path.c_str(), /*use_gpu=*/true)) return true;
        LOGW("codec: could not load for the NPU");
    } catch (const std::exception & e) {
        LOGW("codec: no NPU here, %s", e.what());
    }
    engine.zac = zac_model();
    return zac_load(engine.zac, path.c_str(), /*use_gpu=*/false);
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

// Hands decoded audio to Kotlin: drops the first `skip` samples, applies the codec's
// headroom gain and the runtime's soft limiter, as the server's output stage does.
// The silence-prefill frames are dropped only for a passage that joins straight onto the
// one before; otherwise they are the pause the passage opens with (Lead in NativeTts.kt).
struct Output {
    JNIEnv *  env;
    jobject   sink;
    jmethodID on_pcm;
    int64_t   skip;
    float     gain;
    int       frame;            // samples in one of the model's frames
    std::vector<float> levels{};  // how loud each frame is, for finding the quiet between passages
    int64_t   samples = 0;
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
        levels.resize(static_cast<size_t>((samples + static_cast<int64_t>(pcm.size()) + frame - 1) / frame), 0.0f);
        for (const float v : pcm) levels[static_cast<size_t>(samples++ / frame)] += v * v;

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

// Code rows in, sound out: rows arrive once they are final, and every frame whose last
// (most delayed) codebook is in goes to the codec, a short window first so sound starts
// quickly, then doubling up to about a second, where the codec is efficient.
struct Speech {
    const zonos3_model & model;
    const zac_model &    zac;
    Output &             out;
    int                  ncb;
    std::vector<int32_t> rows;  // [n, ncb]; row r holds codebook c of frame r - c
    zac_stream           stream;
    std::vector<float>   pcm;
    int                  eos = -1;  // first frame past the speech, once any codebook says stop
    int                  window = FIRST_WINDOW;
    bool                 failed = false;

    void add(const int32_t * row) {
        const int r = static_cast<int>(rows.size()) / ncb;
        rows.insert(rows.end(), row, row + ncb);
        for (int c = 0; c < ncb; ++c)
            if (row[c] == static_cast<int32_t>(model.hp.eoa_id)) eos = eos < 0 ? r - c : std::min(eos, r - c);
    }

    // Decodes the complete frames below `limit` (-1: no limit) once a window's worth is in.
    void decode(int limit) {
        const int height = static_cast<int>(rows.size()) / ncb;
        int complete = height - (ncb - 1);
        if (eos >= 0) complete = std::min(complete, eos);
        if (limit >= 0) complete = std::min(complete, limit);
        if (failed || complete - stream.n_done < window) return;
        pcm.clear();
        if (!zac_stream_decode(zac, stream, rows.data(), height, complete, pcm)) {
            failed = true;
            return;
        }
        out.emit(pcm);
        window = std::min(window * 2, MAX_WINDOW);
    }

    // The rest of the speech up to frame `end` (-1: wherever the rows stop), then the
    // codec's held-back tail.
    bool finish(int end) {
        const int height = static_cast<int>(rows.size()) / ncb;
        if (end < 0) end = eos >= 0 ? eos : height;
        const int last = std::min(end, height - ncb + 1);
        pcm.clear();
        if (failed || (last > stream.n_done && !zac_stream_decode(zac, stream, rows.data(), height, last, pcm)) ||
            !zac_stream_flush(zac, stream, pcm)) {
            return false;
        }
        out.emit(pcm);
        return true;
    }
};

// Several passages spoken in one go, and where each one after the first begins in the sound.
// LACI already watches which word is being read at every frame. A passage begins where its
// text starts being read, or rather in the quietest frame next to that: attention moves on
// a little before or after the breath between them.
struct Cuts {
    static constexpr int SETTLED = 30;  // frames, 2 s: attention may glance ahead, but not for this long

    std::vector<int> starts;  // the text row each passage after the first starts at
    std::vector<int> read;    // the text row read at each audio row
    size_t           next = 0;
    int              from = 0;  // the frame the passage being spoken began at

    // The frame the next passage begins at, once it can be told from the first `rows` rows; -1 before.
    int find(int rows, const std::vector<float> & levels, bool all) const {
        const int start = starts[next];
        const int n = std::min(rows, static_cast<int>(read.size()));
        if (!all) {
            if (n - from < SETTLED) return -1;
            for (int r = n - SETTLED; r < n; ++r) if (read[r] < start) return -1;
        }
        // The split that puts the fewest frames on the wrong side.
        int cut = from, wrong = 0, least = 0;
        for (int r = from; r < n; ++r) {
            wrong += read[r] < start ? -1 : 1;
            if (wrong < least) { least = wrong; cut = r + 1; }
        }
        const int size = static_cast<int>(levels.size());
        if (!all && size <= cut + 4) return -1;
        const int lo = std::max(from + 1, cut - 8), hi = std::min(size - 1, cut + 4);
        if (lo > hi) return size;
        return static_cast<int>(std::min_element(levels.begin() + lo, levels.begin() + hi + 1) - levels.begin());
    }
};

// The text row (within the prompt's text) that what comes after `before` starts at.
int text_row_after(const zonos3_model & model, const std::string & before, const zonos3_prompt_options & options,
                   const zonos3_prompt & whole) {
    zonos3_prompt head;
    int at = 0, n = 0, whole_at = 0, whole_n = 0;
    if (!zonos3_build_prompt(model, before, options, head, nullptr) ||
        !zonos3_locate_text_span(model, head.ids.data(), head.n_rows, at, n) ||
        !zonos3_locate_text_span(model, whole.ids.data(), whole.n_rows, whole_at, whole_n)) return -1;
    const int ncb = static_cast<int>(model.hp.n_codebooks), W = ncb + 1;
    int i = 0;
    // The head's last row closes the text, which the whole does not do there.
    while (i < std::min(n - 1, whole_n) && head.ids[(at + i) * W + ncb] == whole.ids[(whole_at + i) * W + ncb]) ++i;
    return i;
}

// One passage through one decode slot, as the server's scheduler runs a request with a
// batch of one: sample a row, show LACI the reading position, step. On a failure, LACI
// hands back where to resume; the slot is re-filled with the prompt plus the rows kept,
// and a fresh sampler (the retry's seed, the kept rows as its repetition history) goes on.
struct Take {
    const zonos3_model &              model;
    const zonos3_prompt &             prompt;
    zonos3_sampling                   sampling;
    zonos3_batch_ctx                  bc;
    zonos3_slot                       slot;
    std::unique_ptr<zonos3_sampler>   sampler;
    std::unique_ptr<zonos3_laci::LaciSession> laci;  // null: unguarded
    zonos3_laci::ProbeControl         probe;
    std::vector<float>                logits;
    int                               max_frames = 0;
    bool                              readout_ready = false;

    Take(const zonos3_model & m, const zonos3_prompt & p, const zonos3_sampling & sp) : model(m), prompt(p), sampling(sp) {}
    ~Take() { zonos3_batch_free(bc); }

    void new_sampler(uint32_t seed) {
        zonos3_sampling sp = sampling;
        sp.seed = seed;
        sampler = std::make_unique<zonos3_sampler>(sp, model.hp);
    }

    void set_windows(const std::optional<zonos3_laci::Windows> & mask) {
        slot.probe.windows.clear();
        if (mask) for (const auto & w : *mask) slot.probe.windows.push_back({w.head.layer, w.head.head, w.lo, w.hi});
    }

    bool start(const zonos3_laci::LaciHeads * heads, int frames) {
        const int ncb = static_cast<int>(model.hp.n_codebooks), W = ncb + 1;
        const int n0 = prompt.n_rows, P = prompt.prefill_frames;
        zonos3_batch_features features;
        int text_start = -1, text_len = 0;
        if (heads && zonos3_locate_text_span(model, prompt.ids.data(), n0, text_start, text_len)) {
            features.probe_max_text = text_len;
            for (const auto & h : heads->heads) slot.probe.heads.push_back({h.layer, h.head});
            slot.probe.text_start = text_start;
            slot.probe.text_len = text_len;
            probe.text_len = text_len;
            zonos3_laci::SessionParams p;
            p.heads = *heads;
            for (int r = n0 - P; r < n0; ++r)
                p.prefill_rows.emplace_back(prompt.ids.begin() + static_cast<size_t>(r) * W,
                                            prompt.ids.begin() + static_cast<size_t>(r + 1) * W);
            p.seed = static_cast<int64_t>(sampling.seed);
            p.max_tokens = frames;
            p.n_codebooks = ncb;
            laci = std::make_unique<zonos3_laci::LaciSession>(std::move(p));
        }
        // Room for the prompt and every frame a take may make: a rollback re-fills the
        // prompt plus the kept rows and has only the rest of the budget left.
        if (!zonos3_batch_init(bc, model, 1, n0 + frames, {}, features)) return false;
        slot.index = 0;
        slot.active = true;
        slot.n_past = n0;
        slot.prefill = P;
        if (laci) set_windows(laci->probe_mask());
        max_frames = frames;
        new_sampler(sampling.seed);
        logits.assign(static_cast<size_t>(model.hp.audio_vocab) * ncb, 0.0f);
        const std::vector<float> ids(prompt.ids.begin(), prompt.ids.end());
        return zonos3_batch_slot_prefill(bc, 0, ids.data(), n0, prompt.cond, logits.data());
    }

    // scheduler.cpp laci_resume.
    bool resume(const zonos3_laci::Continuation & c) {
        const int ncb = static_cast<int>(model.hp.n_codebooks), W = ncb + 1;
        const int base = prompt.n_rows - prompt.prefill_frames;
        const auto & stream = laci->stream();
        std::vector<float> ids(static_cast<size_t>(base + c.n_rows) * W);
        std::copy_n(prompt.ids.begin(), static_cast<size_t>(base) * W, ids.begin());
        for (int r = 0; r < c.n_rows; ++r)
            for (int k = 0; k < W; ++k) ids[static_cast<size_t>(base + r) * W + k] = static_cast<float>(stream[r][k]);
        zonos3_conditioning cond = prompt.cond;
        if (c.condition_values) cond.buckets.assign(c.condition_values->begin(), c.condition_values->end());
        slot.done = false;
        slot.step = 0;
        slot.eos_frame = -1;
        slot.countdown = -1;
        slot.n_past = base + c.n_rows;
        slot.prefill = c.n_rows;
        slot.next_ids.clear();
        set_windows(laci->probe_mask());
        probe.mask.reset();
        probe.stop = false;
        readout_ready = false;
        max_frames = c.max_tokens;
        new_sampler(static_cast<uint32_t>(static_cast<uint64_t>(c.seed.value_or(sampling.seed)) & 0xFFFFFFFFu));
        for (int r = prompt.prefill_frames; r < c.n_rows; ++r)
            sampler->accept(std::vector<int>(stream[r].begin(), stream[r].begin() + ncb));
        sampler->generated = 0;
        return zonos3_batch_slot_prefill(bc, 0, ids.data(), slot.n_past, cond, logits.data());
    }
};

}  // namespace

extern "C" JNIEXPORT jlong JNICALL
Java_app_baybook_data_speech_NativeTts_init(JNIEnv * env, jobject, jstring backbone, jstring codec, jint threads, jboolean npu) {
    auto * engine = new Engine();
    const std::string backbone_path = utf8(env, backbone);
    const std::string codec_path = utf8(env, codec);
    if (!zonos3_model_load(engine->model, backbone_path.c_str(), /*use_gpu=*/false)) {
        LOGW("load failed: %s", backbone_path.c_str());
        destroy(engine);
        return 0;
    }
    engine->zac_loaded = load_codec(*engine, codec_path, npu);
    if (!engine->zac_loaded) {
        LOGW("codec load failed: %s", codec_path.c_str());
        destroy(engine);
        return 0;
    }
    // Without it numbers are read as the model guesses; speech still works.
    engine->textnorm = zyphra_textnorm_new(nullptr, 0);
    if (engine->textnorm == nullptr) LOGW("text normalizer unavailable");
    engine->heads_zh = parse_heads(laci_heads_zh_json, laci_heads_zh_json_len, "zh");
    engine->heads_en = parse_heads(laci_heads_en_json, laci_heads_en_json_len, "en");
    engine->threads = threads;
    LOGI("zonos3 ready, %d threads, codec on %s", threads, ggml_backend_name(engine->zac.backend));
    return reinterpret_cast<jlong>(engine);
}

extern "C" JNIEXPORT jint JNICALL
Java_app_baybook_data_speech_NativeTts_synthesize(
    JNIEnv * env, jobject, jlong handle, jobjectArray texts, jstring voice, jstring language, jlong seed, jint max_frames,
    jint lead_frames, jobject sink) {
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
    // A lead is the model's own silence prefill, longer or shorter (at most the runtime's
    // limit) and kept in the sound; none is the default prefill, decoded only as context.
    const bool lead = lead_frames > 0;
    if (lead) options.silence_prefill_frames = std::min<int>(lead_frames, zonos3_generation().silence_prefill_max_frames);
    zonos3_prompt prompt;
    std::string err, text;
    std::vector<std::string> before;  // what is read ahead of each passage after the first
    for (jsize i = 0; i < env->GetArrayLength(texts); ++i) {
        if (i > 0) {
            text += "\n";
            before.push_back(text);
        }
        auto passage = static_cast<jstring>(env->GetObjectArrayElement(texts, i));
        text += spoken(*engine, utf8(env, passage), utf8(env, language));
        env->DeleteLocalRef(passage);
    }
    if (!zonos3_build_prompt(model, text, options, prompt, &err)) {
        LOGW("prompt: %s", err.c_str());
        return STATUS_FAILED;
    }
    Cuts cuts;
    for (const auto & b : before) cuts.starts.push_back(text_row_after(model, b, options, prompt));
    // The prompt and every generated frame must fit the trained context.
    const int frames = std::min<int>(std::max(max_frames, 1), static_cast<int>(model.hp.n_ctx_train) - prompt.n_rows);
    if (frames <= 0) return STATUS_FAILED;

    zonos3_sampling sampling;
    // Same seed, same audio: a cancelled load is retried from the byte it stopped at. A
    // retry's seed is derived from it, so a retried take comes out the same too.
    sampling.seed = static_cast<uint32_t>(static_cast<uint64_t>(seed) & 0xffffffffull);

    const int ncb = static_cast<int>(model.hp.n_codebooks);
    const int prefill = prompt.prefill_frames;
    jclass cls = env->GetObjectClass(sink);
    Output out{env, sink, env->GetMethodID(cls, "onPcm", "([SI)Z"),
               lead ? 0 : static_cast<int64_t>(prefill) * zac_samples_per_frame(zac), zac_output_gain(zac, -1.0),
               zac_samples_per_frame(zac)};
    const jmethodID on_passage = env->GetMethodID(cls, "onPassage", "(I)V");
    env->DeleteLocalRef(cls);

    Speech speech{model, zac, out, ncb};
    // The stream starts with the silence-prefill rows.
    const std::vector<int32_t> silence = zonos3_prefill_codes(model, prompt);
    for (int r = 0; r < prefill; ++r) speech.add(silence.data() + static_cast<size_t>(r) * ncb);

    const auto started = std::chrono::steady_clock::now();
    fit_threads(*engine);
    Take take(model, prompt, sampling);
    if (!take.start(engine->heads(utf8(env, language)), frames)) {
        LOGW("prefill failed");
        return STATUS_FAILED;
    }
    zonos3_laci::LaciSession * laci = take.laci.get();
    if (!laci && !cuts.starts.empty()) {
        LOGW("several passages cannot be told apart without LACI");
        return STATUS_FAILED;
    }
    cuts.read.assign(static_cast<size_t>(prefill), 0);
    // Tells Kotlin of every passage that is known to be over.
    const auto cut = [&](bool all) {
        while (cuts.next < cuts.starts.size() && !out.stopped) {
            const int frame = cuts.find(static_cast<int>(speech.rows.size()) / ncb, out.levels, all);
            if (frame < 0) return;
            env->CallVoidMethod(sink, on_passage, static_cast<jint>(std::min<int64_t>(static_cast<int64_t>(frame) * out.frame, out.samples)));
            if (env->ExceptionCheck()) out.stopped = true;
            cuts.from = frame;
            ++cuts.next;
        }
    };
    // Rows LACI has made final go to the codec; with LACI off, every row is final.
    const auto add_final = [&](zonos3_laci::RowRange range) {
        for (int r = range.begin; r < range.end; ++r) speech.add(laci->stream()[r].data());
    };
    const auto stop_row = [&]() -> int {
        const auto * detector = laci ? laci->detector() : nullptr;
        const auto row = detector ? detector->stop_row() : std::nullopt;
        return row ? *row : -1;
    };

    std::vector<int32_t> sampled;
    int retries = 0;
    for (;;) {
        if (engine->cancelled.load(std::memory_order_relaxed) || out.stopped) return STATUS_CANCELLED;
        fit_threads(*engine);
        zonos3_slot & slot = take.slot;
        if (laci && take.readout_ready) {
            take.readout_ready = false;
            try {
                laci->on_step(take.probe, slot.step, slot.readout.argmax, static_cast<double>(slot.readout.centroid));
            } catch (const std::exception & e) {
                LOGW("LACI: %s", e.what());
                return STATUS_FAILED;
            }
            take.set_windows(take.probe.mask);
            cuts.read.push_back(slot.readout.argmax);
        }
        sampled.clear();
        if (laci) take.sampler->stop_bias = static_cast<float>(laci->stop_boost());
        zonos3_slot_sample(model, slot, *take.sampler, take.logits.data(), sampled, take.max_frames, {});
        if (laci) {
            std::optional<int> eos;  // in the attempt's own generated rows
            if (slot.eos_frame >= 0) eos = std::max(0, slot.eos_frame - laci->attempt_start());
            laci->append(slot.next_ids, eos);
            if (take.probe.stop) slot.done = true;
            if (!slot.done) add_final(laci->drain());
        } else {
            speech.add(sampled.data());
        }
        speech.decode(stop_row());
        if (speech.failed) break;
        cut(false);

        if (slot.done) {
            if (!laci) break;
            std::optional<zonos3_laci::Continuation> again;
            try {
                again = laci->finish_attempt();
            } catch (const std::exception & e) {
                LOGW("LACI: %s", e.what());
                return STATUS_FAILED;
            }
            if (!again) {
                add_final(laci->drain(/*final=*/true));
                break;
            }
            const auto & f = laci->failures().back();
            LOGW("LACI: %s at row %d, again from row %d", f.kind.c_str(), f.detect_row, f.rollback_row);
            ++retries;
            // Out of retries LACI lets the model go on as it will, which with several passages
            // can mean leaving a whole one out (2026-12: 0.07 s of sound for a hundred
            // characters). Those that are done are good; the rest is asked for again.
            if (!cuts.starts.empty() && retries >= zonos3_laci::Config().max_retries) return STATUS_CANCELLED;
            if (!take.resume(*again)) {
                LOGW("LACI: re-prefill failed");
                return STATUS_FAILED;
            }
            cuts.read.resize(std::min(cuts.read.size(), static_cast<size_t>(again->n_rows)));
            add_final(laci->drain());
            continue;  // the re-filled slot samples from its prefill logits first
        }
        if (!zonos3_batch_step(take.bc, {&slot})) {
            LOGW("decode step failed");
            return STATUS_FAILED;
        }
        std::copy_n(zonos3_batch_slot_logits(take.bc, 0), take.logits.size(), take.logits.begin());
        take.readout_ready = slot.probe.enabled();
    }
    if (engine->cancelled.load() || (out.stopped && !env->ExceptionCheck())) return STATUS_CANCELLED;
    if (speech.failed || env->ExceptionCheck()) {
        LOGW("synthesis failed (codec)");
        return STATUS_FAILED;
    }

    // Where the speech ends: LACI's end (the text read and a second more, or the model's
    // own stop), else the model's stop.
    int end = -1;
    if (laci) {
        const auto & e = laci->end();
        if (e && e->second) end = *e->second;
        const double took = std::chrono::duration<double>(std::chrono::steady_clock::now() - started).count();
        LOGW("LACI: %s after %d retries, %.1f s of speech in %.1f s", e ? e->first.c_str() : "?", retries,
             (end >= 0 ? end : static_cast<int>(speech.rows.size()) / ncb) / ZONOS3_FRAME_RATE, took);
    } else if (take.slot.eos_frame >= 0) {
        end = take.slot.eos_frame;
    }
    if (!speech.finish(end)) {
        LOGW("codec failed at the end");
        return STATUS_FAILED;
    }
    cut(true);
    if (env->ExceptionCheck()) return STATUS_FAILED;
    return out.stopped ? STATUS_CANCELLED : STATUS_OK;
}

extern "C" JNIEXPORT jint JNICALL
Java_app_baybook_data_speech_NativeTts_npuGeneration(JNIEnv *, jobject) {
    return npu_generation();
}

extern "C" JNIEXPORT jboolean JNICALL
Java_app_baybook_data_speech_NativeTts_onNpu(JNIEnv *, jobject, jlong handle) {
    return !ggml_backend_is_cpu(reinterpret_cast<Engine *>(handle)->zac.backend);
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
