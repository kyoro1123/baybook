package com.example.readio.domain.model

/**
 * The preset voices built into the Qwen3-TTS CustomVoice model. Nothing is cloned and
 * nothing is downloaded per voice: choosing one is choosing a row in the model.
 *
 * [id] is the model's own speaker name and is what a book stores. [native] is the
 * language the voice was recorded in; the two dialect voices force their dialect onto
 * whatever they read, so they are offered for Chinese books only.
 */
enum class Speaker(
    val id: String,
    val label: String,
    val description: String,
    val native: Language,
    val dialect: Boolean = false,
) {
    SERENA("serena", "Serena", "温柔的年轻女声", Language.ZH),
    VIVIAN("vivian", "Vivian", "明亮、略带俏皮的女声", Language.ZH),
    UNCLE_FU("uncle_fu", "福叔", "低沉醇厚的成熟男声", Language.ZH),
    DYLAN("dylan", "Dylan", "北京口音的年轻男声", Language.ZH, dialect = true),
    ERIC("eric", "Eric", "四川口音的男声", Language.ZH, dialect = true),
    RYAN("ryan", "Ryan", "节奏感强的男声", Language.EN),
    AIDEN("aiden", "Aiden", "清亮的美式男声", Language.EN);

    companion object {
        /** Native voices first; then the others that can read this language without an accent. */
        fun forLanguage(language: Language): List<Speaker> =
            entries.filter { it.native == language } +
                entries.filter { it.native != language && !it.dialect }

        fun default(language: Language): Speaker = if (language == Language.ZH) SERENA else RYAN

        /**
         * What a book's stored voice means now. A blank, an unknown name (a cloned voice
         * from before 3.0) or a voice that cannot read this language falls back to the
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
