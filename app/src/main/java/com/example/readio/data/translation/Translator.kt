package com.example.readio.data.translation

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.example.readio.data.device.DeviceProfile
import com.example.readio.data.model.ModelFile
import com.example.readio.data.model.ModelStore
import com.example.readio.data.speech.InferenceGate
import com.example.readio.domain.error.Codes
import com.example.readio.domain.error.ReadioException
import com.example.readio.domain.model.Language
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.Executors
import javax.inject.Inject
import javax.inject.Singleton

/** The JNI surface of libreadio_mt.so. */
internal object NativeMt {
    init {
        System.loadLibrary("readio_mt")
    }

    external fun load(path: String, threads: Int): Long

    /** One chat turn; null on failure or cancellation. */
    external fun generate(handle: Long, message: String, maxTokens: Int, seed: Int): String?

    external fun cancel(handle: Long)

    external fun free(handle: Long)
}

/**
 * A paragraph in one language, out in the other, on the phone, with Hy-MT.
 *
 * The model is 1.35 GB, so it is loaded on first use and let go after [IDLE_UNLOAD_MS]
 * of nothing to do. Results are kept on disk, so a paragraph is only ever translated once.
 *
 * Never at the same time as speech. Both engines keep their worker threads spinning on
 * the big cores, and run side by side each slows the other several times over (measured:
 * a paragraph in 74 s instead of 8, the voice at a fifth of real time). So a translation
 * takes the whole CPU for its few seconds and speech steps aside between sentences.
 *
 * A paragraph asked for twice while it is being made — worked on ahead, then reached by
 * the voice — is made once: the second asker joins the work in progress.
 */
@Singleton
class Translator @Inject constructor(
    @param:ApplicationContext context: Context,
    private val models: ModelStore,
    private val gate: InferenceGate,
) {
    private val cacheDir = File(context.filesDir, "translations")
    private val dispatcher = Executors.newSingleThreadExecutor { Thread(it, "translate") }.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    /** The model's own thread: it blocks for seconds at a time, and the bookkeeping above must not wait on it. */
    private val engine = Executors.newSingleThreadExecutor { Thread(it, "translate-model") }.asCoroutineDispatcher()
    private val mutex = Mutex()
    private var handle = 0L
    private var unload: Job? = null

    /** One paragraph's translation, shared by everyone who asks for it while it runs. Guarded by [inFlight]. */
    private class Work {
        lateinit var result: Deferred<String?>
        var waiters = 0
        /** The native handle while it is the one generating, so it can be stopped. */
        var running = 0L
    }

    private val inFlight = HashMap<String, Work>()

    /**
     * [previous] is the paragraph before this one, given to the model as background so
     * that names and forms of address come out the same way twice.
     */
    suspend fun translate(text: String, previous: String?, from: Language, to: Language): String {
        val message = prompt(text, previous, to)
        val cached = cacheFile(message)
        withContext(dispatcher) { cached.takeIf { it.exists() }?.readText() }?.let { return it }

        val work = synchronized(inFlight) {
            inFlight.getOrPut(message) {
                Work().also { w -> w.result = scope.async { generate(w, message, text, cached) } }
            }.also { it.waiters++ }
        }
        try {
            return work.result.await() ?: throw ReadioException(Codes.TRN_FAILED, "empty result")
        } finally {
            release(work)
        }
    }

    private fun release(work: Work) = synchronized(inFlight) {
        work.waiters--
        if (work.waiters > 0 || work.result.isCompleted) return@synchronized
        // Nobody wants it any more — but the reader who let go of the next paragraph
        // usually asks for it again a moment later, when the voice arrives. Stop only
        // if that does not happen.
        scope.launch {
            delay(ABANDON_GRACE_MS)
            synchronized(inFlight) {
                if (work.waiters > 0) return@synchronized
                if (work.running != 0L) NativeMt.cancel(work.running)
                work.result.cancel()
            }
        }
    }

    private suspend fun generate(work: Work, message: String, text: String, cached: File): String? = try {
        mutex.withLock {
            unload?.cancel()
            val h = withContext(engine) { open() }
            synchronized(inFlight) { work.running = h }
            val maxTokens = (text.length * 3 + 64).coerceAtMost(1536)
            val started = SystemClock.elapsedRealtime()
            val result = gate.translating {
                withContext(engine) { NativeMt.generate(h, message, maxTokens, text.hashCode()) }
            }
            synchronized(inFlight) { work.running = 0L }
            Log.i(TAG, "translated ${text.length} chars in ${SystemClock.elapsedRealtime() - started} ms")
            scheduleUnload()
            result?.trim()?.takeIf { it.isNotEmpty() }?.also {
                cacheDir.mkdirs()
                cached.writeText(it)
            }
        }
    } finally {
        synchronized(inFlight) { inFlight.remove(message) }
    }

    private fun open(): Long {
        if (handle != 0L) return handle
        if (!DeviceProfile.supportsLocalModels) throw ReadioException(Codes.ENGINE_UNSUPPORTED)
        val path = models.path(ModelFile.TRANSLATOR) ?: throw ReadioException(Codes.MODEL_MISSING)
        val started = SystemClock.elapsedRealtime()
        val h = NativeMt.load(path.path, DeviceProfile.inferenceThreads)
        if (h == 0L) throw ReadioException(Codes.TRN_FAILED, "load failed")
        Log.i(TAG, "loaded in ${SystemClock.elapsedRealtime() - started} ms")
        handle = h
        return h
    }

    private fun scheduleUnload() {
        unload = scope.launch {
            delay(IDLE_UNLOAD_MS)
            mutex.withLock {
                if (handle != 0L) NativeMt.free(handle)
                handle = 0L
            }
        }
    }

    private fun cacheFile(message: String): File {
        val digest = MessageDigest.getInstance("SHA-1").digest("$MODEL_VERSION|$message".toByteArray())
        return File(cacheDir, digest.joinToString("") { "%02x".format(it) } + ".txt")
    }

    private companion object {
        const val TAG = "Translator"
        const val IDLE_UNLOAD_MS = 120_000L
        const val MODEL_VERSION = 1
        const val ABANDON_GRACE_MS = 1_000L
    }
}

/**
 * Hy-MT's own prompt wording: Chinese instructions when translating into English or
 * between Chinese and another language, English instructions into Chinese.
 */
internal fun prompt(text: String, previous: String?, to: Language): String {
    val context = previous?.trim()?.takeIf { it.isNotEmpty() }
    return if (to == Language.EN) {
        if (context == null) "将以下文本翻译为英语，注意只需要输出翻译后的结果，不要额外解释：\n\n$text"
        else "【背景信息】\n$context\n\n请结合背景信息，将以下文本翻译为英语。注意不要翻译背景信息，只需要输出翻译后的结果，不要额外解释：\n【待翻译文本】\n$text"
    } else {
        if (context == null) "Translate the following segment into Chinese, without additional explanation.\n\n$text"
        else "[Context]\n$context\n\nUsing the context above, translate the following segment into Chinese. " +
            "Do not translate the context, and output only the translation, without additional explanation.\n[Segment]\n$text"
    }
}
