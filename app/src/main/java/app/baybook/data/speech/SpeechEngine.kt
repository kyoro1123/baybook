package app.baybook.data.speech

import android.content.Context
import android.os.SystemClock
import android.util.Log
import app.baybook.data.device.DeviceProfile
import app.baybook.data.device.Npu
import app.baybook.data.model.ModelFile
import app.baybook.data.model.ModelStore
import app.baybook.domain.error.AppException
import app.baybook.domain.error.ErrorCode
import app.baybook.domain.model.Language
import app.baybook.domain.model.Speaker
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** What the [SpeechSynthesizer] speaks with. */
interface Voice {
    /**
     * Says [texts], which follow one another, in one go. True when finished, false when
     * cancelled, or when it lost its way among several. Throws when the reader has to be told
     * something.
     */
    fun synthesize(texts: List<String>, speaker: Speaker, language: Language, seed: Long, lead: Lead, sink: PcmSink): Boolean

    /** The only call that may come from another thread. */
    fun cancel()

    /** Gives back what it holds. The next [synthesize] opens it again. */
    fun release()
}

/**
 * The loaded ZONOS3-Mini model: open it, speak with it, close it. The part that thinks
 * runs on the CPU, the part that turns it into sound on the [Npu] where there is one.
 *
 * Not thread-safe by design — [SpeechSynthesizer] calls it from its one worker thread.
 * Only [cancel] may come from elsewhere.
 */
@Singleton
class SpeechEngine @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val models: ModelStore,
    private val npu: Npu,
) : Voice {
    @Volatile private var handle = 0L
    private var askedNpu = false

    override fun synthesize(texts: List<String>, speaker: Speaker, language: Language, seed: Long, lead: Lead, sink: PcmSink): Boolean {
        val h = open()
        val status = NativeTts.synthesize(
            h, texts.toTypedArray(), voiceFile(speaker).path, language.code, seed, maxFrames(texts.joinToString("\n")),
            lead.frames, sink,
        )
        return when (status) {
            NativeTts.STATUS_OK -> true
            NativeTts.STATUS_CANCELLED -> false
            else -> throw AppException(ErrorCode.TTS_FAILED, "status $status")
        }
    }

    override fun cancel() {
        val h = handle
        if (h != 0L) NativeTts.cancel(h)
    }

    /** About 1.1 GB. */
    override fun release() {
        val h = handle
        handle = 0L
        if (h != 0L) NativeTts.free(h)
    }

    private fun open(): Long {
        val wanted = npu.wanted()
        if (handle != 0L && wanted == askedNpu) return handle
        release()
        if (!DeviceProfile.supportsLocalModels) throw AppException(ErrorCode.ENGINE_UNSUPPORTED)
        val backbone = models.path(ModelFile.BACKBONE) ?: throw AppException(ErrorCode.MODEL_MISSING)
        val codec = models.path(ModelFile.CODEC) ?: throw AppException(ErrorCode.MODEL_MISSING)
        val threads = DeviceProfile.inferenceThreads
        val started = SystemClock.elapsedRealtime()
        val h = NativeTts.init(backbone.path, codec.path, threads, wanted)
        if (h == 0L) throw AppException(ErrorCode.TTS_FAILED, "init failed")
        // Warning level: some phones (MIUI) drop an app's info logs.
        Log.w(TAG, "opened in ${SystemClock.elapsedRealtime() - started} ms, $threads threads")
        askedNpu = wanted
        npu.opened(wanted, NativeTts.onNpu(h))
        handle = h
        return h
    }

    /**
     * The voice's embedding as a file, which is how the runtime takes it: copied out of
     * the APK once, and again only if the copy is not the asset (an app update).
     */
    private fun voiceFile(speaker: Speaker): File {
        val name = "voices/${speaker.id}.npy"
        val bytes = context.assets.open(name).use { it.readBytes() }
        val file = File(context.filesDir, name)
        if (!file.exists() || !file.readBytes().contentEquals(bytes)) {
            file.parentFile?.mkdirs()
            file.writeBytes(bytes)
        }
        return file
    }

    private companion object {
        const val TAG = "SpeechEngine"
    }
}
