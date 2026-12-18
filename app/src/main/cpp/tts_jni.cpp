// JNI bridge to qwentts.cpp: load a talker + codec pair, synthesise one passage at a
// time as a stream of 16-bit PCM chunks, cancel from any thread.
//
// Everything about scheduling, caching and retries lives in Kotlin; this file only
// translates between the two worlds.

#include <jni.h>
#include <android/log.h>
#include <pthread.h>

#include <atomic>
#include <cmath>
#include <cstdlib>
#include <vector>

#include "qwen.h"

#define TAG "ReadioTts"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, TAG, __VA_ARGS__)

namespace {

JavaVM * g_vm = nullptr;
pthread_key_t g_detach_key;

// qwentts calls back from its own compute thread, which the JVM has never seen. It is
// attached on first use and detached when the thread ends, through the key's destructor.
JNIEnv * env_for_this_thread() {
    JNIEnv * env = nullptr;
    if (g_vm->GetEnv(reinterpret_cast<void **>(&env), JNI_VERSION_1_6) == JNI_OK) return env;
    if (g_vm->AttachCurrentThread(&env, nullptr) != JNI_OK) return nullptr;
    pthread_setspecific(g_detach_key, env);
    return env;
}

struct Engine {
    qt_context *      ctx = nullptr;
    std::atomic<bool> cancelled{false};
};

struct Call {
    Engine *  engine;
    jobject   sink;
    jmethodID on_pcm;
    bool      sink_failed = false;
};

bool on_cancel(void * user) {
    return static_cast<Call *>(user)->engine->cancelled.load(std::memory_order_relaxed);
}

bool on_chunk(const float * samples, int n, void * user) {
    auto * call = static_cast<Call *>(user);
    if (call->engine->cancelled.load(std::memory_order_relaxed)) return false;
    JNIEnv * env = env_for_this_thread();
    if (!env) return false;

    std::vector<jshort> pcm(static_cast<size_t>(n));
    for (int i = 0; i < n; ++i) {
        float s = samples[i];
        s = s > 1.f ? 1.f : (s < -1.f ? -1.f : s);
        pcm[static_cast<size_t>(i)] = static_cast<jshort>(std::lrintf(s * 32767.f));
    }
    jshortArray array = env->NewShortArray(n);
    if (!array) { env->ExceptionClear(); return false; }
    env->SetShortArrayRegion(array, 0, n, pcm.data());
    jboolean keep = env->CallBooleanMethod(call->sink, call->on_pcm, array, n);
    env->DeleteLocalRef(array);
    if (env->ExceptionCheck()) {
        env->ExceptionClear();
        call->sink_failed = true;
        return false;
    }
    return keep == JNI_TRUE;
}

void on_log(qt_log_level level, const char * msg, void *) {
    if (level < QT_LOG_INFO) return;
    __android_log_print(level >= QT_LOG_WARN ? ANDROID_LOG_WARN : ANDROID_LOG_INFO, "qwentts", "%s", msg);
}

std::string utf8(JNIEnv * env, jstring s) {
    if (!s) return {};
    const char * chars = env->GetStringUTFChars(s, nullptr);
    std::string out(chars);
    env->ReleaseStringUTFChars(s, chars);
    return out;
}

}  // namespace

extern "C" JNIEXPORT jint JNI_OnLoad(JavaVM * vm, void *) {
    g_vm = vm;
    pthread_key_create(&g_detach_key, [](void *) { g_vm->DetachCurrentThread(); });
    qt_log_set(on_log, nullptr);
    return JNI_VERSION_1_6;
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_example_readio_data_speech_NativeTts_init(
        JNIEnv * env, jobject, jstring talker, jstring codec, jstring codec_device, jint threads) {
    // Read once, by ggml, when the backends are created: they have to be in place first.
    setenv("QT_THREADS", std::to_string(threads).c_str(), 1);
    // Adreno reports integer dot product support and then loses the device using it.
    setenv("GGML_VK_DISABLE_INTEGER_DOT_PRODUCT", "1", 1);
    std::string device = utf8(env, codec_device);
    if (device.empty()) unsetenv("QT_CODEC_DEVICE");
    else setenv("QT_CODEC_DEVICE", device.c_str(), 1);

    std::string talker_path = utf8(env, talker);
    std::string codec_path  = utf8(env, codec);
    qt_init_params params;
    qt_init_default_params(&params);
    params.talker_path = talker_path.c_str();
    params.codec_path  = codec_path.c_str();
    // The talker always runs on the CPU: its per-frame graphs are too small for the
    // GPU to win (measured), and only the codec moves.
    params.device = "CPU";
    params.use_fa = false;

    qt_context * ctx = qt_init(&params);
    if (!ctx) {
        LOGW("qt_init failed: %s", qt_last_error());
        return 0;
    }
    auto * engine = new Engine();
    engine->ctx = ctx;
    LOGI("loaded (%s), codec on %s, %d threads", qt_version(), device.empty() ? "CPU" : device.c_str(), threads);
    return reinterpret_cast<jlong>(engine);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_example_readio_data_speech_NativeTts_synthesize(
        JNIEnv * env, jobject, jlong handle, jstring text, jstring speaker, jstring language,
        jlong seed, jboolean stream, jint max_frames, jobject sink) {
    auto * engine = reinterpret_cast<Engine *>(handle);
    if (!engine) return QT_STATUS_INVALID_PARAMS;
    engine->cancelled.store(false);

    std::string text_s = utf8(env, text), speaker_s = utf8(env, speaker), lang_s = utf8(env, language);
    Call call{engine, env->NewGlobalRef(sink), nullptr};
    jclass cls   = env->GetObjectClass(sink);
    call.on_pcm  = env->GetMethodID(cls, "onPcm", "([SI)Z");
    env->DeleteLocalRef(cls);

    qt_tts_params p;
    qt_tts_default_params(&p);
    p.text               = text_s.c_str();
    p.speaker            = speaker_s.c_str();
    p.lang               = lang_s.c_str();
    p.seed               = seed;
    // The model now and then fails to find its end-of-speech and keeps going: forty
    // seconds of noise for "（1779）". The cap comes from the text's length.
    if (max_frames > 0) p.max_new_tokens = max_frames;
    p.cancel             = on_cancel;
    p.cancel_user_data   = &call;
    // Streaming gets the first sound out in about 0.3 s but decodes in small chunks,
    // which is slower overall (measured RTF 1.09 against 0.86). Kotlin streams only when
    // the listener is waiting, and makes sentences whole while working ahead.
    if (stream) {
        p.on_chunk           = on_chunk;
        p.on_chunk_user_data = &call;
    }

    qt_audio out = {};
    qt_status status = qt_synthesize(engine->ctx, &p, &out);
    if (status == QT_STATUS_OK && !stream && out.n_samples > 0) {
        if (!on_chunk(out.samples, out.n_samples, &call)) status = QT_STATUS_CANCELLED;
    }
    qt_audio_free(&out);
    env->DeleteGlobalRef(call.sink);
    if (status != QT_STATUS_OK && status != QT_STATUS_CANCELLED) {
        LOGW("synthesis failed (%d): %s", status, qt_last_error());
    }
    if (call.sink_failed) return QT_STATUS_GENERATE_FAILED;
    return status;
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_readio_data_speech_NativeTts_cancel(JNIEnv *, jobject, jlong handle) {
    if (auto * engine = reinterpret_cast<Engine *>(handle)) engine->cancelled.store(true);
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_readio_data_speech_NativeTts_free(JNIEnv *, jobject, jlong handle) {
    auto * engine = reinterpret_cast<Engine *>(handle);
    if (!engine) return;
    qt_free(engine->ctx);
    delete engine;
}
