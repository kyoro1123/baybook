package com.example.readio.domain.model

/**
 * A reference voice installed on the readio-tts server.
 * [referenceLanguage] is the language of the uploaded audio; it does not restrict
 * synthesis language — cross-lingual narration is supported.
 */
data class GptSoVitsVoice(
    val id: String,
    val displayName: String,
    val referenceLanguage: String,
)
