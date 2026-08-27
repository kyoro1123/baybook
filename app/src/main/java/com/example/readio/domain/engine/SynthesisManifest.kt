package com.example.readio.domain.engine

/**
 * On-disk record of a completed synthesis.
 *
 * Deliberately knows nothing about display chunks: chunk size is a user preference,
 * so baking it into an audio artifact would silently invalidate the artifact the
 * moment the preference changed. The client derives chunk positions from sentence
 * index at read time instead.
 */
data class SynthesisManifest(
    val version: Int = 2,
    val format: AudioFormat,
    /** Which voice and language produced this, so the artifact declares what it is. */
    val audioKey: String = "",
    val timings: List<SentenceTiming>,
    /** File name inside the chapter cache directory; empty for per-sentence formats. */
    val audioFileName: String = "",
)

enum class AudioFormat {
    /** One file for the whole chapter; playback position maps to a sentence via timings. */
    SINGLE_FILE,

    /** One file per sentence: "0.wav", "1.wav", … Playlist index is the sentence index. */
    PER_SENTENCE,
}

data class SentenceTiming(
    val sentenceIndex: Int,
    val startMs: Long,
    val endMs: Long,
)

sealed class BatchSynthesisEvent {
    data class Progress(val done: Int, val total: Int, val label: String = "") : BatchSynthesisEvent()
    data object Complete : BatchSynthesisEvent()
    /** Submitted, server still working; [taskId] is persisted for resumption. */
    data class Submitted(val taskId: String) : BatchSynthesisEvent()
    data class Failed(val error: Throwable) : BatchSynthesisEvent()
}
