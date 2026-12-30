package app.baybook.data.speech

/** Receives what the voice says, as it says it: 16-bit little-endian mono PCM at [NativeTts.SAMPLE_RATE]. */
interface PcmSink {
    /** Asked before every frame, fifteen to a second of sound: the one way to stop it. */
    fun isWanted(): Boolean

    fun onPcm(pcm: ByteArray)

    /**
     * A passage is over: the next begins [end] bytes from the start. Known a few seconds after
     * it was said.
     */
    fun onPassage(end: Int) = Unit
}

/**
 * ZONOS3-Mini through Zyphra's own runtime (app/src/main/cpp/tts_jni.cpp). One handle is
 * one loaded model; it speaks one passage, or one run of passages, at a time.
 */
internal object NativeTts {
    const val SAMPLE_RATE = 44_100
    const val STATUS_OK = 0
    const val STATUS_CANCELLED = -5

    init {
        System.loadLibrary("baybook_tts")
    }

    /** Zero on failure. */
    external fun init(backbone: String, codec: String, threads: Int, npu: Boolean): Long

    /** 0 on a phone without an NPU we have a program for (npu.h). */
    external fun npuGeneration(): Int

    /** Whether it runs there, asked for or not. */
    external fun onNpu(handle: Long): Boolean

    /**
     * Blocks until the passages are spoken, no longer wanted, or failed. [voice] is a speaker
     * embedding file (.npy), [language] "zh" or "en" (how digits and symbols are read
     * out), [maxFrames] the cap in the model's 15 Hz frames, [leadFrames] the silence
     * the first passage opens with ([SpeechRequest.leadFrames]).
     */
    external fun synthesize(
        handle: Long,
        texts: Array<String>,
        voice: String,
        language: String,
        seed: Long,
        maxFrames: Int,
        leadFrames: Int,
        sink: PcmSink,
    ): Int

    external fun free(handle: Long)
}
