package com.example.readio.domain.model

import com.example.readio.domain.engine.SentenceTiming
import java.io.File

enum class TtsProvider(val displayName: String) {
    /** On-device fallback. Never offered as an explicit choice (decision D1). */
    LOCAL_ANDROID("内置音色"),
    GPT_SO_VITS("克隆音色"),
}

/**
 * Synthesis parameters.
 *
 * [language] is not persisted — the caller sets it from the chapter being read,
 * because the language is derived from content, never asked of the user (D8).
 */
data class TtsConfig(
    val provider: TtsProvider = TtsProvider.LOCAL_ANDROID,
    val serverUrl: String = "",
    val serverToken: String = "",
    val voiceId: String = "",
    val language: Language = Language.ZH,
    val speechRate: Float = 1.0f,
) {
    /**
     * Identifies the audio content on disk. Speech rate is excluded (applied locally
     * by ExoPlayer) and so is the token (it does not change the audio).
     */
    val cacheKey: String get() = when (provider) {
        TtsProvider.LOCAL_ANDROID -> "local|${language.code}"
        TtsProvider.GPT_SO_VITS   -> "gpt|$voiceId|${language.code}"
    }

    val isBatchProvider: Boolean get() = provider == TtsProvider.GPT_SO_VITS
}

sealed class AudioSource {
    /** Fallback engine: one WAV per sentence in a temporary directory. */
    data class PerSentence(val files: List<File>) : AudioSource()

    /** Server engine: one file for the whole chapter plus per-sentence timings. */
    data class SingleFile(val audioFile: File, val timings: List<SentenceTiming>) : AudioSource()
}

/**
 * Resolved audio for a chapter, ready for ExoPlayer.
 *
 * The bridge to the display is a single value: playlist index + [playlistOffset] is the
 * sentence index for PerSentence, and timings map position to sentence for SingleFile.
 * Which chunk that sentence appears in is derived from Grouping, never stored here.
 */
data class ChapterAudio(
    val chapterId: String,
    val source: AudioSource,
    val config: TtsConfig,
    /** Sentence index of playlist item 0; non-zero when synthesis starts mid-chapter. */
    val playlistOffset: Int = 0,
)
