package com.example.readio.domain.model

/**
 * The preset voices built into the Qwen3-TTS CustomVoice model. Nothing is cloned and
 * nothing is downloaded per voice: choosing one is choosing a row in the model.
 *
 * [id] is the model's own speaker name and is what a book stores. [native] is the
 * language the voice was recorded in and [accent] what the reader hears in it; every
 * voice can read every language, with its own accent when it is not its native one.
 * The two dialect voices speak their dialect when reading Chinese.
 */
enum class Speaker(
    val id: String,
    val label: String,
    val native: Language?,
    /** Language, and dialect where there is one: the first thing a listener wants to know. */
    val accent: String,
    val description: String,
) {
    SERENA("serena", "Serena", Language.ZH, "普通话", "温柔的年轻女声"),
    VIVIAN("vivian", "Vivian", Language.ZH, "普通话", "明亮、有个性的年轻女声"),
    UNCLE_FU("uncle_fu", "福叔", Language.ZH, "普通话", "低沉醇厚的成熟男声"),
    DYLAN("dylan", "Dylan", Language.ZH, "北京话", "清亮自然的北京青年男声"),
    ERIC("eric", "Eric", Language.ZH, "四川话（成都）", "活泼、略带沙哑的男声"),
    RYAN("ryan", "Ryan", Language.EN, "英语", "节奏感强的男声"),
    AIDEN("aiden", "Aiden", Language.EN, "美式英语", "阳光、清亮的男声"),
    ONO_ANNA("ono_anna", "小野安奈", null, "日语", "俏皮的年轻女声"),
    SOHEE("sohee", "Sohee", null, "韩语", "温暖的女声");

    companion object {
        /** The voices recorded in this language first, then everyone else, who read it with an accent. */
        fun forLanguage(language: Language): List<Speaker> =
            entries.filter { it.native == language } + entries.filter { it.native != language }

        /** Vivian, not Serena: on rare characters Serena more often loses her way. */
        fun default(language: Language): Speaker = if (language == Language.ZH) VIVIAN else RYAN

        /**
         * What a book's stored voice means now. A blank or an unknown name (a cloned voice
         * from before 3.0) falls back to the language's default rather than failing.
         */
        fun resolve(id: String, language: Language): Speaker =
            entries.firstOrNull { it.id == id } ?: default(language)
    }
}

/** What to synthesise with. Comes from the book. */
data class VoiceSpec(
    val speaker: Speaker,
    val language: Language,
)
