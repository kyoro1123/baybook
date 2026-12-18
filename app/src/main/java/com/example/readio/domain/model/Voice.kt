package com.example.readio.domain.model

/**
 * The preset voices built into the Qwen3-TTS CustomVoice model. Nothing is cloned and
 * nothing is downloaded per voice: choosing one is choosing a row in the model.
 *
 * [id] is the model's own speaker name and is what a book stores. [native] is the
 * language the voice was recorded in. What each is called and sounds like is said in
 * the app's language, by the voice picker. A book
 * is offered only the voices recorded in its language: any voice can read any language,
 * but with an accent nobody picks on purpose. The Japanese and Korean voices are kept
 * for the books in those languages Readio does not read yet. The two dialect voices
 * speak their dialect when reading Chinese.
 */
enum class Speaker(
    val id: String,
    val native: Language?,
) {
    SERENA("serena", Language.ZH),
    VIVIAN("vivian", Language.ZH),
    UNCLE_FU("uncle_fu", Language.ZH),
    DYLAN("dylan", Language.ZH),
    ERIC("eric", Language.ZH),
    RYAN("ryan", Language.EN),
    AIDEN("aiden", Language.EN),
    ONO_ANNA("ono_anna", null),
    SOHEE("sohee", null);

    companion object {
        /** The voices recorded in this language. */
        fun forLanguage(language: Language): List<Speaker> = entries.filter { it.native == language }

        /** Vivian, not Serena: on rare characters Serena more often loses her way. */
        fun default(language: Language): Speaker = if (language == Language.ZH) VIVIAN else RYAN

        /**
         * What a book's stored voice means now. A blank, an unknown name (a cloned voice
         * from before 3.0) or a voice of the other language — the book's language was
         * changed — falls back to the language's default rather than failing.
         */
        fun resolve(id: String, language: Language): Speaker =
            forLanguage(language).firstOrNull { it.id == id } ?: default(language)
    }
}

/** What to synthesise with. Comes from the book. */
data class VoiceSpec(
    val speaker: Speaker,
    val language: Language,
)
