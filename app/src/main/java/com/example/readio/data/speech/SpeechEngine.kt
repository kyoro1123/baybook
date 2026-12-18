package com.example.readio.data.speech

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.core.content.edit
import com.example.readio.data.device.DeviceProfile
import com.example.readio.data.model.ModelFile
import com.example.readio.data.model.ModelStore
import com.example.readio.domain.error.Codes
import com.example.readio.domain.error.ReadioException
import com.example.readio.domain.model.Language
import com.example.readio.domain.model.Speaker
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.sqrt

/**
 * The loaded Qwen3-TTS model: open it, speak with it, close it.
 *
 * Not thread-safe by design — [SpeechSynthesizer] calls it from its one worker thread.
 * Only [cancel] may come from elsewhere.
 *
 * The first time it opens on a phone (and again after a system update, which can change
 * the GPU driver) it checks the GPU against the CPU: the same sentence with the same
 * seed, once with the codec on each. The GPU is used only if the two agree and the GPU
 * is faster. ggml's Vulkan kernels have been wrong on some GPUs before — that is how
 * the Q8_0 codec produced pure noise on this very phone — and a check by numbers costs a
 * few seconds once, where a check by ear costs the reader an evening of static.
 */
@Singleton
class SpeechEngine @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val models: ModelStore,
) {
    @Volatile private var handle = 0L
    private val prefs = context.getSharedPreferences("speech_engine", Context.MODE_PRIVATE)

    /** Where the codec ended up, for the about screen. Null until the engine has opened once. */
    val codecDevice: String?
        get() = prefs.getString(KEY_DEVICE, null)?.takeIf { prefs.getString(KEY_FOR, null) == calibrationId }

    /** True when finished, false when cancelled. Throws when the reader has to be told something. */
    fun synthesize(
        text: String,
        speaker: Speaker,
        language: Language,
        seed: Long,
        stream: Boolean,
        sink: PcmSink,
    ): Boolean {
        val h = open()
        val status = NativeTts.synthesize(h, text, speaker.id, language.modelName, seed, stream, maxFrames(text), sink)
        return when (status) {
            NativeTts.STATUS_OK -> true
            NativeTts.STATUS_CANCELLED -> false
            else -> throw ReadioException(Codes.TTS_FAILED, "status $status")
        }
    }

    fun cancel() {
        val h = handle
        if (h != 0L) NativeTts.cancel(h)
    }

    fun isOpen(): Boolean = handle != 0L

    /** Gives back the ~1 GB the model holds. The next [synthesize] opens it again. */
    fun release() {
        val h = handle
        handle = 0L
        if (h != 0L) NativeTts.free(h)
    }

    private fun open(): Long {
        handle.takeIf { it != 0L }?.let { return it }
        if (!DeviceProfile.supportsLocalModels) throw ReadioException(Codes.ENGINE_UNSUPPORTED)
        val talker = models.path(ModelFile.TALKER) ?: throw ReadioException(Codes.MODEL_MISSING)
        val codec = models.path(ModelFile.CODEC) ?: throw ReadioException(Codes.MODEL_MISSING)
        val threads = DeviceProfile.inferenceThreads

        val device = codecDevice ?: calibrate(talker.path, codec.path, threads)
        val started = SystemClock.elapsedRealtime()
        val h = NativeTts.init(talker.path, codec.path, device.takeIf { it != CPU }, threads)
        if (h == 0L) throw ReadioException(Codes.TTS_FAILED, "init failed on $device")
        Log.i(TAG, "opened in ${SystemClock.elapsedRealtime() - started} ms, codec on $device, $threads threads")
        handle = h
        return h
    }

    private fun calibrate(talker: String, codec: String, threads: Int): String {
        val cpu = trial(talker, codec, null, threads)
        val gpu = trial(talker, codec, GPU, threads)
        val choice = when {
            cpu == null -> throw ReadioException(Codes.TTS_FAILED, "calibration failed on CPU")
            gpu == null -> CPU
            else -> {
                val similarity = correlation(cpu.pcm, gpu.pcm)
                // Warning level: some phones (MIUI) drop an app's info logs, and this line
                // is the one that explains a slow voice.
                Log.w(TAG, "calibration: cpu ${cpu.ms} ms, gpu ${gpu.ms} ms, correlation $similarity")
                if (similarity >= MIN_CORRELATION && gpu.ms < cpu.ms) GPU else CPU
            }
        }
        prefs.edit { putString(KEY_DEVICE, choice); putString(KEY_FOR, calibrationId) }
        return choice
    }

    private class Trial(val pcm: ShortArray, val ms: Long)

    private fun trial(talker: String, codec: String, device: String?, threads: Int): Trial? {
        val h = NativeTts.init(talker, codec, device, threads)
        if (h == 0L) return null
        try {
            // Untimed first: the GPU compiles its shaders on its first run, and timing that
            // once-only cost made the GPU look slower than the CPU and lose every time.
            if (NativeTts.synthesize(h, WARM_UP, Speaker.SERENA.id, Language.ZH.modelName, PROBE_SEED, false, maxFrames(WARM_UP)) { _, _ -> true }
                != NativeTts.STATUS_OK) return null
            val out = ByteArrayOutputStream()
            val started = SystemClock.elapsedRealtime()
            val status = NativeTts.synthesize(h, PROBE, Speaker.SERENA.id, Language.ZH.modelName, PROBE_SEED, false, maxFrames(PROBE)) { pcm, n ->
                for (i in 0 until n) { out.write(pcm[i].toInt() and 0xff); out.write(pcm[i].toInt() shr 8 and 0xff) }
                true
            }
            if (status != NativeTts.STATUS_OK) return null
            val bytes = out.toByteArray()
            val pcm = ShortArray(bytes.size / 2) { (bytes[2 * it].toInt() and 0xff or (bytes[2 * it + 1].toInt() shl 8)).toShort() }
            return Trial(pcm, SystemClock.elapsedRealtime() - started)
        } finally {
            NativeTts.free(h)
        }
    }

    /**
     * The run is invalidated by a new engine version, a new system build (new GPU driver)
     * or a change to the test itself.
     */
    private val calibrationId: String
        get() = "${SpeechRequest.ENGINE_VERSION}.$CALIBRATION_VERSION|${Build.FINGERPRINT}"

    companion object {
        const val CPU = "CPU"
        private const val TAG = "SpeechEngine"
        private const val GPU = "Vulkan0"
        private const val KEY_DEVICE = "codec_device"
        private const val KEY_FOR = "calibrated_for"
        private const val PROBE = "这是一段用来检查声音是否正确的测试。"
        private const val PROBE_SEED = 42L
        private const val WARM_UP = "你好。"
        /** 2: warm-up before timing. */
        private const val CALIBRATION_VERSION = 2
        /** A correct GPU run measured 0.9995; the broken one was about zero. */
        private const val MIN_CORRELATION = 0.98
    }
}

private val Language.modelName: String get() = if (this == Language.ZH) "chinese" else "english"

/** Pearson correlation over the common length; 0 when either side is silent or empty. */
internal fun correlation(a: ShortArray, b: ShortArray): Double {
    val n = minOf(a.size, b.size)
    if (n == 0) return 0.0
    var ma = 0.0
    var mb = 0.0
    for (i in 0 until n) { ma += a[i]; mb += b[i] }
    ma /= n; mb /= n
    var sab = 0.0
    var saa = 0.0
    var sbb = 0.0
    for (i in 0 until n) {
        val x = a[i] - ma
        val y = b[i] - mb
        sab += x * y; saa += x * x; sbb += y * y
    }
    if (saa == 0.0 || sbb == 0.0) return 0.0
    return sab / sqrt(saa * sbb)
}
