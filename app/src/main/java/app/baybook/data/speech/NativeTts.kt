package app.baybook.data.speech

/** Receives 16-bit mono PCM at [NativeTts.SAMPLE_RATE] as the model produces it. Return false to stop. */
fun interface PcmSink {
    fun onPcm(pcm: ShortArray, count: Int): Boolean
}

/**
 * ZONOS3-Mini through Zyphra's own runtime (app/src/main/cpp/tts_jni.cpp). One handle is
 * one loaded model; it speaks one passage at a time.
 */
internal object NativeTts {
    const val SAMPLE_RATE = 44_100
    const val STATUS_OK = 0
    const val STATUS_CANCELLED = -5

    init {
        System.loadLibrary("baybook_tts")
    }

    /** Zero on failure. */
    external fun init(backbone: String, codec: String, threads: Int): Long

    /**
     * Blocks until the passage is spoken, cancelled or failed. [voice] is a speaker
     * embedding file (.npy), [language] "zh" or "en" (how digits and symbols are read
     * out), [maxFrames] the cap in the model's 15 Hz frames.
     */
    external fun synthesize(
        handle: Long,
        text: String,
        voice: String,
        language: String,
        seed: Long,
        maxFrames: Int,
        sink: PcmSink,
    ): Int

    /** Stops the running [synthesize] within one frame. Any thread. */
    external fun cancel(handle: Long)

    external fun free(handle: Long)
}
