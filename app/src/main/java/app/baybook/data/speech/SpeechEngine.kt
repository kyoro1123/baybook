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
import app.baybook.domain.model.Speaker
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What speaks. One at a time: see [InferenceGate]. */
fun interface Voice {
    /**
     * Says [passages], which follow one another in one voice, in one go. False when it stopped
     * before the end: no longer wanted, or lost among several. Throws when the reader has to
     * be told something.
     */
    fun say(passages: List<SpeechRequest>, sink: PcmSink): Boolean
}

/**
 * The loaded ZONOS3-Mini model: opened when there is something to say, let go of after a few
 * minutes of silence. The part that thinks runs on the CPU, the part that turns it into sound
 * on the [Npu] where there is one.
 */
@Singleton
class SpeechEngine @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val models: ModelStore,
    private val npu: Npu,
) : Voice {
    private var handle = 0L
    private var askedNpu = false
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var idle: Job? = null

    @Synchronized
    override fun say(passages: List<SpeechRequest>, sink: PcmSink): Boolean {
        val first = passages.first()
        if (units(first.text) == 0) {
            // Punctuation only, or nothing at all: a beat of silence, not a model run that might wander.
            sink.onPcm(ByteArray(SILENCE_BYTES))
            sink.onPassage(SILENCE_BYTES)
            return true
        }
        idle?.cancel()
        try {
            val texts = passages.map { it.text }
            val status = NativeTts.synthesize(
                open(), texts.toTypedArray(), voiceFile(first.speaker).path, first.language.code, first.seed,
                maxFrames(texts.joinToString("\n")), first.leadFrames, sink,
            )
            return when (status) {
                NativeTts.STATUS_OK -> true
                NativeTts.STATUS_CANCELLED -> false
                else -> throw AppException(ErrorCode.TTS_FAILED, "status $status")
            }
        } finally {
            idle = scope.launch {
                delay(IDLE_RELEASE_MS)
                release()
            }
        }
    }

    /** Gives about 1.1 GB back to the system. */
    @Synchronized
    private fun release() {
        if (handle != 0L) NativeTts.free(handle)
        handle = 0L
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
        const val IDLE_RELEASE_MS = 5 * 60_000L

        /** 0.3 s. */
        const val SILENCE_BYTES = NativeTts.SAMPLE_RATE * 3 / 10 * 2
    }
}
