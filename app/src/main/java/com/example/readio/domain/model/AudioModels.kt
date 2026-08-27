package com.example.readio.domain.model

import com.example.readio.domain.engine.SentenceTiming
import java.io.File

enum class TtsProvider(val displayName: String) {
    LOCAL_ANDROID("系统 TTS（实时）"),
    VOLCENGINE("火山引擎（云端）"),
    GPT_SO_VITS("GPT-SoVITS（本地推理）")
}

data class TtsConfig(
    val provider: TtsProvider = TtsProvider.LOCAL_ANDROID,
    // LOCAL_ANDROID
    val androidLocale: String = "zh-CN",
    // VOLCENGINE — 精品长文本 v1 API (cloud only)
    val volcAppId: String = "",
    val volcAccessKey: String = "",        // Bearer token
    val volcSpeaker: String = "",          // voice_type (e.g. "BV406_V2_streaming")
    // GPT_SO_VITS — local GPU inference server (readio-tts API)
    val gptSoVitsUrl: String = "",
    val gptSoVitsApiToken: String = "",    // Bearer token for Authorization header
    val gptSoVitsVoice: String = "",       // voice_id installed on the server
    /**
     * Default synthesis language sent as `text_language` in job submissions.
     * Overridden at synthesis time by the book's detected language when available.
     * Accepted values: "zh", "en", "ja", "ko", "yue".
     */
    val gptSoVitsTextLanguage: String = "zh",
    // Common
    val speechRate: Float = 1.0f
) {
    /**
     * Cache key encodes the synthesis parameters that affect audio content.
     * Speech rate is excluded — applied locally via ExoPlayer setPlaybackSpeed.
     * API token is excluded — it doesn't affect audio content.
     * text_language IS included for GPT-SoVITS: same voice + different language → different audio.
     */
    val cacheKey: String get() = when (provider) {
        TtsProvider.LOCAL_ANDROID -> "LOCAL|$androidLocale"
        TtsProvider.VOLCENGINE    -> "VOLC|$volcSpeaker"
        TtsProvider.GPT_SO_VITS   -> "GPT|$gptSoVitsVoice|$gptSoVitsTextLanguage"
    }

    /** True when the active TTS provider supports batch pre-download. */
    val isBatchProvider: Boolean
        get() = provider == TtsProvider.VOLCENGINE || provider == TtsProvider.GPT_SO_VITS
}

sealed class AudioSource {
    /**
     * Realtime TTS (LOCAL_ANDROID): one WAV per true sentence in a temporary directory.
     * [files][i] corresponds to ExoPlayer playlist item i.
     */
    data class PerSentence(val files: List<File>) : AudioSource()

    /**
     * Batch TTS (VOLCENGINE cloud or FISH_SPEECH local): single audio file for the entire
     * chapter plus per-sentence timings. Position-polling drives ChunkWheel sync.
     */
    data class SingleFile(
        val audioFile: File,
        val timings: List<SentenceTiming>
    ) : AudioSource()
}

/**
 * Resolved audio for a chapter, ready for ExoPlayer.
 *
 * [sentenceToChunk] unifies sync for both audio sources:
 *   - PerSentence:  sentenceToChunk[playlistIndex + playlistOffset] = chunkIndex
 *   - SingleFile:   sentenceToChunk[i] = timings[i].chunkIndex (from SynthesisManifest)
 */
data class ChapterAudio(
    val chapterId: String,
    val source: AudioSource,
    val sentenceToChunk: List<Int>,
    val config: TtsConfig,
    /**
     * Sentence index of playlist item 0 — non-zero when realtime synthesis starts mid-chapter.
     * sentenceIndex = playlistIndex + playlistOffset.
     */
    val playlistOffset: Int = 0
)
