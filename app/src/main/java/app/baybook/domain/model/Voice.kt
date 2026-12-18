package app.baybook.domain.model

/**
 * The preset voices built into the Qwen3-TTS CustomVoice model. Nothing is cloned and
 * nothing is downloaded per voice: choosing one is choosing a row in the model.
 *
 * [id] is the model's own speaker name and is what a book stores. [native] is the
 * language the voice was recorded in. What each is called and sounds like is said in
 * the app's language, by the voice picker. A book
 * is offered only the voices recorded in its language: any voice can read any language,
 * but with an accent nobody picks on purpose. The Japanese and Korean voices are kept
 * for the books in those languages Baybook does not read yet. The two dialect voices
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
        /**
         * Not offered for now: listening on the phone, these two sometimes slip into a
         * strange, unnatural delivery mid-sentence that the same line in another voice
         * does not. They stay in the enum so the engine's probe and old ids still parse;
         * a book that had one falls back to its language's default through [resolve].
         */
        private val WITHHELD = setOf(SERENA, RYAN)

        /** The voices recorded in this language that the app offers. */
        fun forLanguage(language: Language): List<Speaker> =
            entries.filter { it.native == language && it !in WITHHELD }

        fun default(language: Language): Speaker = if (language == Language.ZH) VIVIAN else AIDEN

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
