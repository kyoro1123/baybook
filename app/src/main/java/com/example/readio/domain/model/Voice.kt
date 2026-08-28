package com.example.readio.domain.model

/**
 * Identifies an audio artifact on disk: `audio/{audioKey}/{chapterId}/`.
 *
 * A value class rather than a bare String because this identifier crosses the cache,
 * the job table, the engines and the filesystem — four layers in which a raw String
 * would eventually be confused with a chapter id or a voice id.
 */
@JvmInline
value class AudioKey(val value: String) {
    companion object {
        fun of(voiceId: String, language: Language): AudioKey =
            AudioKey(if (voiceId.isEmpty()) "builtin-${language.code}" else "$voiceId-${language.code}")
    }
}

/** Where to reach the synthesis server. Comes from settings. */
data class ServerConfig(
    val baseUrl: String = "",
    val token: String = "",
) {
    val isConfigured: Boolean get() = baseUrl.isNotBlank()
}

/**
 * What to synthesise with. Comes from the book.
 *
 * An empty [voiceId] means the built-in on-device voice — there is no separate
 * "provider" field, because that would be a second way of saying the same thing.
 */
data class VoiceSpec(
    val voiceId: String = "",
    val language: Language = Language.ZH,
) {
    val isBuiltIn: Boolean get() = voiceId.isEmpty()
    val audioKey: AudioKey get() = AudioKey.of(voiceId, language)
}

/** A cloned voice installed on the server. */
data class ClonedVoice(
    val id: String,
    val displayName: String,
)
