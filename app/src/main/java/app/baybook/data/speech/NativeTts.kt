package app.baybook.data.speech

/** Receives 16-bit mono PCM at [NativeTts.SAMPLE_RATE] as the model produces it. Return false to stop. */
fun interface PcmSink {
    fun onPcm(pcm: ShortArray, count: Int): Boolean

    /**
     * Of several passages spoken in one go, one is over: the next begins at [end], counted in
     * samples from the start. Known a few seconds after it was said, and not told of the last.
     */
    fun onPassage(end: Int) = Unit
}

/**
 * The quiet a passage opens with, in the model's 15 Hz frames: the silence the model is
 * given to start from (its "silence prefill"), kept in the sound. The model itself ends a
 * passage with barely 0.3 s of quiet and starts the next after about 0.25 s, while it
 * pauses 0.5-0.7 s between sentences inside one (measured 2026-12). Narration leaves a
 * paragraph break longer than a sentence break, about a second (Adobe's default pause,
 * Google Play Books' 0.5-2 s range), so a passage that opens a paragraph starts with ten
 * frames, and one that continues a paragraph with the model's default three, which
 * brings the break to a sentence's length. NONE: the default three, dropped, as the
 * official server does, for a piece joined onto the one before it.
 */
enum class Lead(val frames: Int) {
    NONE(0),
    SENTENCE(3),
    PARAGRAPH(10),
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
     * Blocks until the passages are spoken, cancelled or failed. [voice] is a speaker
     * embedding file (.npy), [language] "zh" or "en" (how digits and symbols are read
     * out), [maxFrames] the cap in the model's 15 Hz frames, [leadFrames] the silence
     * the first passage opens with ([Lead]).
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

    /** Stops the running [synthesize] within one frame. Any thread. */
    external fun cancel(handle: Long)

    external fun free(handle: Long)
}
