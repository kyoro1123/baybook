// JNI bridge to llama.cpp for Hy-MT: load the model, run one chat turn, cancel.
//
// Prompt wording, caching and when to load or unload are Kotlin's business; this file
// applies the model's own chat template, samples, and stops at end of generation.

#include <jni.h>
#include <android/log.h>

#include <atomic>
#include <exception>
#include <string>
#include <vector>

#include "llama.h"
#include "npu.h"
#include "utf8.h"

#define TAG "BaybookMt"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, TAG, __VA_ARGS__)

namespace {

struct Translator {
    llama_model *     model = nullptr;
    llama_context *   ctx   = nullptr;
    std::atomic<bool> cancelled{false};
    bool              npu = false;
};

bool on_abort(void * user) {
    return static_cast<Translator *>(user)->cancelled.load(std::memory_order_relaxed);
}

void on_log(ggml_log_level level, const char * text, void *) {
    if (level < GGML_LOG_LEVEL_WARN) return;
    __android_log_print(ANDROID_LOG_WARN, "llama", "%s", text);
}

// Modified UTF-8 is what NewStringUTF expects; a token boundary can split a multi-byte
// character, so the text is only converted once, at the end, from complete bytes.
jstring to_jstring(JNIEnv * env, const std::string & bytes) {
    std::u16string out;
    for (size_t i = 0; i < bytes.size();) {
        unsigned char c = bytes[i];
        uint32_t cp;
        int len;
        if (c < 0x80) { cp = c; len = 1; }
        else if ((c >> 5) == 0x6) { cp = c & 0x1f; len = 2; }
        else if ((c >> 4) == 0xe) { cp = c & 0x0f; len = 3; }
        else if ((c >> 3) == 0x1e) { cp = c & 0x07; len = 4; }
        else { ++i; continue; }
        if (i + len > bytes.size()) break;
        for (int k = 1; k < len; ++k) cp = (cp << 6) | (bytes[i + k] & 0x3f);
        i += len;
        if (cp >= 0x10000) {
            cp -= 0x10000;
            out.push_back(static_cast<char16_t>(0xd800 + (cp >> 10)));
            out.push_back(static_cast<char16_t>(0xdc00 + (cp & 0x3ff)));
        } else {
            out.push_back(static_cast<char16_t>(cp));
        }
    }
    return env->NewString(reinterpret_cast<const jchar *>(out.data()), static_cast<jsize>(out.size()));
}

void set_tokens(llama_batch_ext * batch, const llama_token * tokens, int32_t n, llama_pos pos0) {
    llama_batch_ext_clear(batch);
    for (int32_t i = 0; i < n; ++i) {
        int32_t   idx = llama_batch_ext_add_token(batch, 0, tokens[i]);
        llama_pos pos = pos0 + i;
        llama_batch_ext_set_pos(batch, idx, &pos);
    }
    llama_batch_ext_set_output_logits(batch, n - 1, true);
}

// As small as a passage allows. An NPU program can address 3 GB on a Snapdragon 8 Gen 2, the
// voice and the translator share it, and when it runs out the whole app is ended: with
// llama.cpp's own sizes the two came to 2.8 GB there, with these to 2.3.
bool open(Translator & t, const std::string & path, int threads, bool npu) {
    ggml_backend_dev_t device = npu ? ggml_backend_dev_by_type(GGML_BACKEND_DEVICE_TYPE_GPU) : nullptr;
    if (npu && !device) return false;
    ggml_backend_dev_t devices[] = {device, nullptr};
    llama_model_params mp = llama_model_default_params();
    mp.devices      = devices;
    mp.n_gpu_layers = npu ? 99 : 0;
    mp.no_host      = true;  // the word table is read by the CPU only
    llama_context_params cp = llama_context_default_params();
    cp.n_ctx               = 2048;  // the longest passage and its longest answer
    cp.n_batch             = 2048;
    cp.n_ubatch            = 128;
    cp.n_threads           = threads;
    cp.n_threads_batch     = threads;
    cp.op_offload          = npu;
    cp.abort_callback      = on_abort;
    cp.abort_callback_data = &t;
    try {
        t.model = llama_model_load_from_file(path.c_str(), mp);
        t.ctx   = t.model ? llama_init_from_model(t.model, cp) : nullptr;
    } catch (const std::exception & e) {
        LOGW("%s: %s", npu ? "no NPU here" : "load failed", e.what());
    }
    if (t.ctx) return true;
    if (t.model) llama_model_free(t.model);
    t.model = nullptr;
    return false;
}

}  // namespace

extern "C" JNIEXPORT jlong JNICALL
Java_app_baybook_data_translation_NativeMt_load(JNIEnv * env, jobject, jstring path, jint threads, jboolean npu) {
    llama_log_set(on_log, nullptr);
    llama_backend_init();

    const std::string model_path = utf8(env, path);
    auto * t = new Translator();
    // On a Snapdragon's NPU a passage is read at once and written a little faster, and the
    // CPU rests; anywhere it will not open, on the CPU.
    t->npu = npu && npu_generation() != 0 && open(*t, model_path, threads, /*npu=*/true);
    if (!t->npu && !open(*t, model_path, threads, /*npu=*/false)) {
        LOGW("cannot load %s", model_path.c_str());
        delete t;
        return 0;
    }
    LOGI("loaded on %s, %d threads", t->npu ? "NPU" : "CPU", threads);
    return reinterpret_cast<jlong>(t);
}

/** One user turn through the model's chat template. Null on failure or cancellation. */
extern "C" JNIEXPORT jstring JNICALL
Java_app_baybook_data_translation_NativeMt_generate(
        JNIEnv * env, jobject, jlong handle, jstring message, jint max_tokens, jint seed) {
    auto * t = reinterpret_cast<Translator *>(handle);
    if (!t) return nullptr;
    t->cancelled.store(false);
    const llama_vocab * vocab = llama_model_get_vocab(t->model);

    std::string content = utf8(env, message);
    llama_chat_message chat[] = {{"user", content.c_str()}};
    const char * tmpl = llama_model_chat_template(t->model, nullptr);
    std::vector<char> formatted(content.size() * 2 + 512);
    int32_t n = llama_chat_apply_template(tmpl, chat, 1, true, formatted.data(), (int32_t) formatted.size());
    if (n > (int32_t) formatted.size()) {
        formatted.resize(n);
        n = llama_chat_apply_template(tmpl, chat, 1, true, formatted.data(), (int32_t) formatted.size());
    }
    if (n < 0) {
        LOGW("chat template failed");
        return nullptr;
    }
    std::string prompt(formatted.data(), n);

    const int32_t n_prompt = -llama_tokenize(vocab, prompt.c_str(), (int32_t) prompt.size(), nullptr, 0, true, true);
    std::vector<llama_token> tokens(n_prompt);
    llama_tokenize(vocab, prompt.c_str(), (int32_t) prompt.size(), tokens.data(), n_prompt, true, true);
    // The model's own template opens with this marker. llama.cpp's built-in version of it
    // leaves the marker out, and the model file says not to add one.
    tokens.insert(tokens.begin(), llama_vocab_bos(vocab));

    llama_memory_clear(llama_get_memory(t->ctx), true);

    // Hy-MT's published sampling settings.
    llama_sampler * sampler = llama_sampler_chain_init(llama_sampler_chain_default_params());
    llama_sampler_chain_add(sampler, llama_sampler_init_penalties(llama_vocab_n_tokens(vocab), 64, 1.05f, 0.0f, 0.0f));
    llama_sampler_chain_add(sampler, llama_sampler_init_top_k(20));
    llama_sampler_chain_add(sampler, llama_sampler_init_top_p(0.6f, 1));
    llama_sampler_chain_add(sampler, llama_sampler_init_temp(0.7f));
    llama_sampler_chain_add(sampler, llama_sampler_init_dist(static_cast<uint32_t>(seed)));

    llama_batch_ext * batch = llama_batch_ext_init(t->ctx);
    set_tokens(batch, tokens.data(), (int32_t) tokens.size(), 0);
    llama_pos pos = 0;
    int32_t   n_batch = (int32_t) tokens.size();
    std::string out;
    bool ok = true;

    for (int i = 0; i < max_tokens; ++i) {
        // The abort callback stops only the CPU, not work that runs on the NPU.
        if (t->cancelled.load()) break;
        if (llama_process(t->ctx, LLAMA_PROCESS_TYPE_DECODE, batch) != 0) { ok = false; break; }
        pos += n_batch;
        llama_token next = llama_sampler_sample(sampler, t->ctx, -1);
        if (llama_vocab_is_eog(vocab, next)) break;
        char piece[256];
        int  len = llama_token_to_piece(vocab, next, piece, sizeof(piece), 0, false);
        if (len > 0) out.append(piece, len);
        set_tokens(batch, &next, 1, pos);
        n_batch = 1;
    }

    llama_batch_ext_free(batch);
    llama_sampler_free(sampler);
    if (!ok || t->cancelled.load()) return nullptr;
    return to_jstring(env, out);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_app_baybook_data_translation_NativeMt_onNpu(JNIEnv *, jobject, jlong handle) {
    return reinterpret_cast<Translator *>(handle)->npu;
}

extern "C" JNIEXPORT void JNICALL
Java_app_baybook_data_translation_NativeMt_cancel(JNIEnv *, jobject, jlong handle) {
    if (auto * t = reinterpret_cast<Translator *>(handle)) t->cancelled.store(true);
}

extern "C" JNIEXPORT void JNICALL
Java_app_baybook_data_translation_NativeMt_free(JNIEnv *, jobject, jlong handle) {
    auto * t = reinterpret_cast<Translator *>(handle);
    if (!t) return;
    llama_free(t->ctx);
    llama_model_free(t->model);
    delete t;
}
