package app.baybook.domain.model

/**
 * The voices a book can be read in. Each is a ZONOS3 speaker embedding — 192 numbers
 * that fix who is speaking — shipped in the app as `assets/voices/<id>.npy`, so a voice
 * costs under a kilobyte and nothing is downloaded per voice.
 *
 * The Chinese voices are taken from recordings in the CSEMOTIONS dataset, the English
 * ones are ZONOS3-Mini's own presets (both Apache 2.0; see assets/licenses). A book is
 * offered only the voices of its language: any voice can read any language, but with an
 * accent nobody picks on purpose.
 *
 * [id] is what a book stores and names the embedding file.
 */
enum class Speaker(
    val id: String,
    val native: Language,
) {
    ZH_MALE_1("zh_male_1", Language.ZH),
    ZH_MALE_2("zh_male_2", Language.ZH),
    ZH_FEMALE_1("zh_female_1", Language.ZH),
    ZH_FEMALE_2("zh_female_2", Language.ZH),
    RUPERT("en_rupert", Language.EN),
    WYATT("en_wyatt", Language.EN),
    IMOGEN("en_imogen", Language.EN),
    SAVANNAH("en_savannah", Language.EN);

    companion object {
        fun forLanguage(language: Language): List<Speaker> = entries.filter { it.native == language }

        fun default(language: Language): Speaker = if (language == Language.ZH) ZH_MALE_1 else RUPERT

        /**
         * What a book's stored voice means now. A blank, an unknown id or a voice of the
         * other language — the book's language was changed — falls back to the
         * language's default rather than failing.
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
