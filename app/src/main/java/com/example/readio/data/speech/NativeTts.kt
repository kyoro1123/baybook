package com.example.readio.data.speech

/** Receives 16-bit mono PCM at [NativeTts.SAMPLE_RATE] as the model produces it. Return false to stop. */
fun interface PcmSink {
    fun onPcm(pcm: ShortArray, count: Int): Boolean
}

/**
 * The JNI surface of libreadio_tts.so, and nothing more. Lifetimes, threads and failure
 * handling belong to [SpeechEngine].
 */
internal object NativeTts {
    const val SAMPLE_RATE = 24_000
    const val STATUS_OK = 0
    const val STATUS_CANCELLED = -5

    init {
        System.loadLibrary("readio_tts")
    }

    /** Zero on failure. [codecDevice] null keeps the codec on the CPU with the talker. */
    external fun init(talker: String, codec: String, codecDevice: String?, threads: Int): Long

    /**
     * Blocks until done. With [stream] the audio arrives in small pieces from the engine's
     * own thread, the first within about 0.3 s; without it, in one piece at the end,
     * sooner overall.
     */
    external fun synthesize(
        handle: Long,
        text: String,
        speaker: String,
        language: String,
        seed: Long,
        stream: Boolean,
        /** The most audio frames (80 ms each) the text may become. */
        maxFrames: Int,
        sink: PcmSink,
    ): Int

    /** Safe from any thread; the running synthesis stops within about one audio frame. */
    external fun cancel(handle: Long)

    external fun free(handle: Long)
}
