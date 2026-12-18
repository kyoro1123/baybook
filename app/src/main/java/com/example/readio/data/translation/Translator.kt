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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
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
 * The model is 1.35 GB, so it is loaded on the first long press and let go after
 * [IDLE_UNLOAD_MS] without one. Results are kept on disk: long-pressing the same
 * paragraph again — dismiss, then want it back — costs nothing.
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
    private val mutex = Mutex()
    private var handle = 0L
    private var unload: Job? = null

    /**
     * [previous] is the paragraph before this one, given to the model as background so
     * that names and forms of address come out the same way twice.
     */
    suspend fun translate(text: String, previous: String?, from: Language, to: Language): String {
        val message = prompt(text, previous, to)
        val cached = cacheFile(message)
        withContext(dispatcher) { cached.takeIf { it.exists() }?.readText() }?.let { return it }

        return mutex.withLock {
            unload?.cancel()
            val h = withContext(dispatcher) { open() }
            val maxTokens = (text.length * 3 + 64).coerceAtMost(1536)
            val work = scope.async {
                val started = SystemClock.elapsedRealtime()
                NativeMt.generate(h, message, maxTokens, text.hashCode()).also {
                    Log.i(TAG, "translated ${text.length} chars in ${SystemClock.elapsedRealtime() - started} ms")
                }
            }
            val result = try {
                gate.translating { work.await() }
            } catch (e: CancellationException) {
                // The reader let go of the paragraph; stop the model rather than finish it.
                NativeMt.cancel(h)
                throw e
            } finally {
                scheduleUnload()
            }
            val clean = result?.trim()?.takeIf { it.isNotEmpty() }
                ?: throw ReadioException(Codes.TRN_FAILED, "empty result")
            withContext(dispatcher) {
                cacheDir.mkdirs()
                cached.writeText(clean)
            }
            clean
        }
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
