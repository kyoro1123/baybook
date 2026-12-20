package app.baybook.domain.text

/** Whitespace and invisible characters in imported text. Sentence splitting lives in ChapterText. */
object TextNormalizer {

    /** BOM, ZWSP, ZWNJ, ZWJ, soft hyphen, replacement char. */
    private val STRIP = Regex("[\uFEFF\u200B\u200C\u200D\u00AD\uFFFD]")

    /** \p{Zs} covers NBSP, en/em space, ideographic space, thin space, …; tab added separately. */
    private val SPACES = Regex("""[\p{Zs}\t]""")
    private val RUNS = Regex(" {2,}")

    fun normalize(text: String): String =
        text.replace(STRIP, "")
            .replace(SPACES, " ")
            .replace(RUNS, " ")
            .trim()
}
