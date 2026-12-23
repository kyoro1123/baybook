package app.baybook.domain.text

/** Whitespace and invisible characters in imported text. Sentence splitting lives in ChapterText. */
object TextNormalizer {

    /** BOM, zero-width and direction marks, soft hyphen, replacement and control characters. */
    private val STRIP = Regex("[\uFEFF\u200B-\u200F\u202A-\u202E\u2060-\u206F\u00AD\uFFFD\u0000-\u0008\u000E-\u001F\u007F]")

    /** \p{Z} covers NBSP, en/em space, ideographic space, the Unicode line separator, …; the rest added separately. */
    private val SPACES = Regex("""[\p{Z}\t\x0B\f\x85]""")
    private val RUNS = Regex(" {2,}")

    fun normalize(text: String): String =
        text.replace(STRIP, "")
            .replace(SPACES, " ")
            .replace(RUNS, " ")
            .trim()
}
