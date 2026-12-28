package app.baybook.data.translation

import android.content.Context
import android.os.SystemClock
import android.util.Log
import app.baybook.data.device.DeviceProfile
import app.baybook.data.device.Npu
import app.baybook.data.model.ModelFile
import app.baybook.data.model.ModelStore
import app.baybook.data.sha1
import app.baybook.data.speech.InferenceGate
import app.baybook.domain.error.AppException
import app.baybook.domain.error.ErrorCode
import app.baybook.domain.model.Language
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executors
import javax.inject.Inject
import javax.inject.Singleton

/** The JNI surface of libbaybook_mt.so. */
internal object NativeMt {
    init {
        System.loadLibrary("baybook_mt")
    }

    external fun load(path: String, threads: Int, npu: Boolean): Long

    external fun onNpu(handle: Long): Boolean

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
 * takes the whole CPU for its few seconds and speech steps aside between pieces ([InferenceGate]).
 */
@Singleton
class Translator @Inject constructor(
    @ApplicationContext context: Context,
    private val models: ModelStore,
    private val gate: InferenceGate,
    private val npu: Npu,
) {
    private val cacheDir = File(context.filesDir, "translations")

    /** The model's own thread: it blocks for seconds at a time. */
    private val engine = Executors.newSingleThreadExecutor { Thread(it, "translate") }.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + engine)
    private val mutex = Mutex()
    private var handle = 0L
    private var askedNpu = false
    private var unload: Job? = null

    suspend fun translate(text: String, to: Language): String {
        val message = prompt(text, to)
        val cached = cacheFile(message)
        withContext(Dispatchers.IO) { cached.takeIf { it.exists() }?.readText() }?.let { return it }

        return mutex.withLock {
            unload?.cancel()
            try {
                val result = generate(message, text)
                // A full disk costs the next look, not this one.
                withContext(Dispatchers.IO) { runCatching { cacheDir.mkdirs(); cached.writeText(result) } }
                result
            } finally {
                // Also when the card was put away half way: the model would otherwise stay
                // in memory until the next translation, however long that is.
                scheduleUnload()
            }
        }
    }

    private suspend fun generate(message: String, text: String): String = coroutineScope {
        val h = withContext(engine) { open() }
        // The model knows nothing of coroutines: this is how putting the card away stops it.
        val stop = launch(start = CoroutineStart.UNDISPATCHED) { try { awaitCancellation() } finally { NativeMt.cancel(h) } }
        val maxTokens = (text.length * 3 + 64).coerceAtMost(1536)
        val result = gate.translating {
            withContext(engine) { NativeMt.generate(h, message, maxTokens, text.hashCode()) }
        }
        stop.cancel()
        result?.trim()?.takeIf { it.isNotEmpty() } ?: throw AppException(ErrorCode.TRANSLATION_FAILED, "empty result")
    }

    private fun open(): Long {
        val wanted = npu.wanted()
        if (handle != 0L && wanted == askedNpu) return handle
        close()
        if (!DeviceProfile.supportsLocalModels) throw AppException(ErrorCode.ENGINE_UNSUPPORTED)
        val path = models.path(ModelFile.TRANSLATOR) ?: throw AppException(ErrorCode.MODEL_MISSING)
        val started = SystemClock.elapsedRealtime()
        val h = NativeMt.load(path.path, DeviceProfile.inferenceThreads, wanted)
        if (h == 0L) throw AppException(ErrorCode.TRANSLATION_FAILED, "load failed")
        Log.i(TAG, "loaded in ${SystemClock.elapsedRealtime() - started} ms")
        askedNpu = wanted
        npu.opened(wanted, NativeMt.onNpu(h))
        handle = h
        return h
    }

    private fun close() {
        if (handle != 0L) NativeMt.free(handle)
        handle = 0L
    }

    private fun scheduleUnload() {
        unload = scope.launch {
            delay(IDLE_UNLOAD_MS)
            mutex.withLock {
                close()
            }
        }
    }

    fun cacheBytes(): Long = cacheDir.listFiles().orEmpty().sumOf { it.length() }

    fun clearCache() {
        cacheDir.deleteRecursively()
    }

    private fun cacheFile(message: String) = File(cacheDir, sha1("$MODEL_VERSION|$message") + ".txt")

    private companion object {
        const val TAG = "Translator"
        const val IDLE_UNLOAD_MS = 120_000L
        const val MODEL_VERSION = 3
    }
}

/**
 * The model card's "Default Translation" prompt, word for word: a 1.8B model follows the
 * phrasing it was trained on far better than a paraphrase. Chinese instructions into
 * English, English instructions into Chinese, each naming the language in its own words.
 *
 * The card's prompt with background was tried, with the paragraph before as the background:
 * in 6 of 60 tries the model translated the background too, or instead (2026-12).
 */
internal fun prompt(text: String, to: Language): String =
    if (to == Language.EN) "将以下文本翻译为英语，注意只需要输出翻译后的结果，不要额外解释：\n\n$text"
    else "Translate the following text into Chinese. Note that you should only output the translated result without any additional explanation:\n\n$text"
