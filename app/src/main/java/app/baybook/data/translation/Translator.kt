package app.baybook.data.translation

import android.content.Context
import android.os.SystemClock
import android.util.Log
import app.baybook.data.device.DeviceProfile
import app.baybook.data.model.ModelFile
import app.baybook.data.model.ModelStore
import app.baybook.data.speech.InferenceGate
import app.baybook.domain.error.AppException
import app.baybook.domain.error.ErrorCode
import app.baybook.domain.model.Language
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

/** The JNI surface of libbaybook_mt.so. */
internal object NativeMt {
    init {
        System.loadLibrary("baybook_mt")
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
 * takes the whole CPU for its few seconds and speech steps aside between pieces ([InferenceGate]).
 *
 * A paragraph asked for twice while it is being made — the card put away and opened again
 * on the same paragraph — is made once: the second asker joins the work in progress.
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
    private class Work(val message: String) {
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
    suspend fun translate(text: String, previous: String?, to: Language): String {
        val message = prompt(text, previous, to)
        val cached = cacheFile(message)
        withContext(dispatcher) { cached.takeIf { it.exists() }?.readText() }?.let { return it }

        val work = synchronized(inFlight) {
            inFlight.getOrPut(message) {
                val plain = prompt(text, null, to).takeIf { it != message }
                Work(message).also { w -> w.result = scope.async { generate(w, message, plain, text, to, cached) } }
            }.also { it.waiters++ }
        }
        try {
            return work.result.await() ?: throw AppException(ErrorCode.TRANSLATION_FAILED, "empty result")
        } finally {
            release(work)
        }
    }

    private fun release(work: Work) = synchronized(inFlight) {
        work.waiters--
        if (work.waiters > 0 || work.result.isCompleted) return@synchronized
        // Nobody wants it any more — but a card put away by mistake is usually opened
        // again a moment later. Stop only if that does not happen.
        scope.launch {
            delay(ABANDON_GRACE_MS)
            synchronized(inFlight) {
                if (work.waiters > 0) return@synchronized
                if (work.running != 0L) NativeMt.cancel(work.running)
                work.result.cancel()
                // Asked for again from here on, it starts afresh instead of joining this.
                inFlight.remove(work.message, work)
            }
        }
    }

    /**
     * [plain] is the same request without the background paragraph: asked instead when
     * the answer looks like it translated the background too.
     */
    private suspend fun generate(
        work: Work, message: String, plain: String?, text: String, to: Language, cached: File,
    ): String? = try {
        mutex.withLock {
            unload?.cancel()
            try {
                val h = withContext(engine) { open() }
                synchronized(inFlight) { work.running = h }
                val maxTokens = (text.length * 3 + 64).coerceAtMost(1536)
                val started = SystemClock.elapsedRealtime()
                var result = gate.translating {
                    withContext(engine) { NativeMt.generate(h, message, maxTokens, text.hashCode()) }
                }
                if (plain != null && result != null && overruns(text, result, to)) {
                    Log.w(TAG, "translation ran past its paragraph; asking again without background")
                    result = gate.translating {
                        withContext(engine) { NativeMt.generate(h, plain, maxTokens, text.hashCode()) }
                    }
                }
                Log.i(TAG, "translated ${text.length} chars in ${SystemClock.elapsedRealtime() - started} ms")
                result?.trim()?.takeIf { it.isNotEmpty() }?.also {
                    // A full disk costs the next look, not this one.
                    runCatching { cacheDir.mkdirs(); cached.writeText(it) }
                }
            } finally {
                // Also when the card was put away half way: the model would otherwise stay
                // in memory until the next translation, however long that is.
                synchronized(inFlight) { work.running = 0L }
                scheduleUnload()
            }
        }
    } finally {
        synchronized(inFlight) { inFlight.remove(message, work) }
    }

    private fun open(): Long {
        if (handle != 0L) return handle
        if (!DeviceProfile.supportsLocalModels) throw AppException(ErrorCode.ENGINE_UNSUPPORTED)
        val path = models.path(ModelFile.TRANSLATOR) ?: throw AppException(ErrorCode.MODEL_MISSING)
        val started = SystemClock.elapsedRealtime()
        val h = NativeMt.load(path.path, DeviceProfile.inferenceThreads)
        if (h == 0L) throw AppException(ErrorCode.TRANSLATION_FAILED, "load failed")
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
        const val MODEL_VERSION = 2
        const val ABANDON_GRACE_MS = 1_000L
    }
}

/**
 * Hy-MT3's own prompt wording, word for word from its model card ("Default Translation"
 * and, with background, "Structured Data 2"): a 1.8B model follows the phrasing it was
 * trained on far better than a paraphrase, and a paraphrased background prompt is how
 * the background ends up translated along with the text. Chinese instructions into
 * English, English instructions into Chinese, each naming the language in its own words.
 */
internal fun prompt(text: String, previous: String?, to: Language): String {
    val context = previous?.trim()?.takeIf { it.isNotEmpty() }
    return if (to == Language.EN) {
        if (context == null) "将以下文本翻译为英语，注意只需要输出翻译后的结果，不要额外解释：\n\n$text"
        else "【背景信息】\n$context\n\n请结合背景信息将以下文本翻译为英语。\n\n【待翻译文本】\n$text"
    } else {
        if (context == null) "Translate the following text into Chinese. Note that you should only output the translated result without any additional explanation:\n\n$text"
        else "[Background Information]\n$context\n\nPlease translate the following text into Chinese, " +
            "taking the provided background information into consideration.\n\n[Source Text]\n$text"
    }
}

/**
 * Whether a translation is far longer than [text] alone could come to: the sign that
 * the model translated the background paragraph as well. Translations into English
 * run about three letters to a Chinese character, into Chinese under a third of a
 * character to a letter; the bound allows 1.6 times that plus a line's slack, so a
 * wordy translation passes and an extra paragraph about as long as this one does not.
 * A wrong call costs only a second translation, without the background.
 */
internal fun overruns(text: String, translation: String, to: Language): Boolean {
    val (perChar, slack) = if (to == Language.EN) 3.0 to 30 else 0.3 to 10
    return translation.length > text.length * perChar * 1.6 + slack
}
