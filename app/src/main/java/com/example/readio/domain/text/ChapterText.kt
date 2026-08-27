package com.example.readio.domain.text

/**
 * A chapter's text plus the sentence boundaries inside it.
 *
 * Sentences are stored as offsets rather than as separate strings because they are
 * contiguous: any run of sentences — and therefore any display chunk — is a single
 * substring of [text]. Nothing needs to be joined back together.
 *
 * Sentences are the only atom in the system. They are the synthesis unit, the sync
 * unit, and the unit reading progress is stored in. Display chunks are a grouping
 * over them (see [Grouping]) and are derived, never stored.
 */
class ChapterText(
    val text: String,
    /** Size [sentenceCount] + 1; the last entry is `text.length`. */
    val sentenceStarts: IntArray,
    val latin: Boolean,
) {
    val sentenceCount: Int get() = sentenceStarts.size - 1

    /** Trimmed — this is what gets spoken. */
    fun sentence(index: Int): String = span(index, index + 1).trim()

    /**
     * The text of sentences `[from, toExclusive)` — one substring, no joining.
     * Not trimmed, so that offsets into the result stay exact for highlighting.
     */
    fun span(from: Int, toExclusive: Int): String =
        text.substring(sentenceStarts[from], sentenceStarts[toExclusive])

    fun sentences(): List<String> = List(sentenceCount) { sentence(it) }

    /**
     * Groups sentences into display chunks of roughly [maxUnits] each, where a unit is
     * one CJK character or one quarter of a Latin word — so a single slider gives both
     * languages a comparable visual density.
     *
     * Greedy: a chunk takes sentences until the next one would overflow, and always
     * takes at least one.
     */
    fun group(maxUnits: Int): Grouping {
        if (sentenceCount == 0) return Grouping(this, intArrayOf(0))
        val starts = ArrayList<Int>()
        starts.add(0)
        var used = 0
        for (i in 0 until sentenceCount) {
            val size = units(sentenceStarts[i], sentenceStarts[i + 1])
            if (used > 0 && used + size > maxUnits) {
                starts.add(i)
                used = 0
            }
            used += size
        }
        starts.add(sentenceCount)
        return Grouping(this, starts.toIntArray())
    }

    /** Visual size of `text[from, to)` without allocating a substring. */
    private fun units(from: Int, to: Int): Int {
        if (!latin) return to - from
        var words = 0
        var inWord = false
        for (i in from until to) {
            if (text[i].isWhitespace()) {
                inWord = false
            } else if (!inWord) {
                inWord = true
                words++
            }
        }
        return words * LATIN_WORD_WEIGHT
    }

    companion object {
        /** One English word occupies roughly four CJK character widths on screen. */
        const val LATIN_WORD_WEIGHT = 4

        /**
         * Guard against pathological input (a "sentence" with no terminal punctuation
         * for thousands of characters). Deliberately a constant rather than a function
         * of the display chunk size, so that sentence boundaries never depend on a
         * user preference.
         */
        const val HARD_CAP_CHARS = 400

        private const val ENDERS = "。！？…!?"
        private const val OPENERS = "「『“‘（("
        private const val CLOSERS = "」』”’）)"

        /**
         * Splits [paragraphs] into sentences in a single left-to-right scan.
         *
         * Paragraph breaks are always sentence boundaries. Terminal punctuation inside
         * a bracket pair is not, so quoted dialogue stays whole. For Latin text a period
         * only ends a sentence when followed by whitespace and a capital or an opening
         * quote, which leaves most abbreviations intact.
         */
        fun of(paragraphs: List<String>, latin: Boolean): ChapterText {
            val text = paragraphs.asSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .joinToString("\n")
            if (text.isEmpty()) return ChapterText("", intArrayOf(0), latin)

            val starts = ArrayList<Int>()
            starts.add(0)
            var depth = 0
            var i = 0
            while (i < text.length) {
                val c = text[i]
                if (c in OPENERS) depth++ else if (c in CLOSERS && depth > 0) depth--

                val isBoundary = when {
                    c == '\n' -> true
                    depth > 0 -> false
                    c in ENDERS -> true
                    latin && c == '.' -> endsLatinSentence(text, i)
                    else -> false
                }
                i++
                if (!isBoundary) continue

                // Keep runs of punctuation and any closing quote with the sentence they end.
                while (i < text.length &&
                    (text[i] in ENDERS || text[i] in CLOSERS || (latin && text[i] == '.'))
                ) i++
                // Trailing spaces belong to the sentence that just ended, so that
                // consecutive sentences remain exactly contiguous.
                while (i < text.length && (text[i] == ' ' || text[i] == '\t')) i++
                if (i > starts.last()) starts.add(i)
            }
            if (starts.last() != text.length) starts.add(text.length)

            return ChapterText(text, capLongSentences(text, starts, latin), latin)
        }

        /** Splits any sentence longer than [HARD_CAP_CHARS] at a word or character boundary. */
        private fun capLongSentences(text: String, starts: List<Int>, latin: Boolean): IntArray {
            if (starts.size < 2) return starts.toIntArray()
            val out = ArrayList<Int>(starts.size)
            out.add(starts[0])
            for (k in 1 until starts.size) {
                var from = starts[k - 1]
                val to = starts[k]
                while (to - from > HARD_CAP_CHARS) {
                    var cut = from + HARD_CAP_CHARS
                    if (latin) {
                        val space = text.lastIndexOf(' ', cut)
                        if (space > from) cut = space + 1
                    }
                    out.add(cut)
                    from = cut
                }
                out.add(to)
            }
            return out.toIntArray()
        }

        /** Titles and common abbreviations are followed by a capital but do not end a sentence. */
        private val ABBREVIATIONS =
            setOf("mr", "mrs", "ms", "dr", "prof", "st", "jr", "sr", "vs", "etc", "fig")

        private fun endsLatinSentence(text: String, dot: Int): Boolean {
            if (precedesAbbreviation(text, dot)) return false
            var j = dot + 1
            while (j < text.length && text[j] == '.') j++
            if (j >= text.length) return true
            if (!text[j].isWhitespace()) return false
            while (j < text.length && text[j].isWhitespace()) j++
            if (j >= text.length) return true
            val next = text[j]
            return next.isUpperCase() || next == '"' || next == '“' || next == '\''
        }

        private fun precedesAbbreviation(text: String, dot: Int): Boolean {
            var start = dot
            while (start > 0 && text[start - 1].isLetter()) start--
            val word = text.substring(start, dot)
            // A lone letter before a period is an initial — "U.S.", "J. R. R. Tolkien".
            return word.length == 1 || word.lowercase() in ABBREVIATIONS
        }
    }
}

/**
 * A grouping of sentences into display chunks.
 *
 * Derived from a [ChapterText] and the user's chunk-size preference, and recomputed
 * whenever that preference changes. Because it holds only offsets, regrouping costs
 * one array allocation and touches no strings — and it can never invalidate audio,
 * which is addressed by sentence index alone.
 */
class Grouping(
    private val source: ChapterText,
    /** Size [chunkCount] + 1; the last entry is `source.sentenceCount`. */
    val chunkStarts: IntArray,
) {
    val chunkCount: Int get() = chunkStarts.size - 1

    fun sentenceRange(chunk: Int): IntRange = chunkStarts[chunk] until chunkStarts[chunk + 1]

    fun chunkText(chunk: Int): String = source.span(chunkStarts[chunk], chunkStarts[chunk + 1])

    /** Which chunk a sentence is displayed in. */
    fun chunkOf(sentence: Int): Int {
        val hit = chunkStarts.binarySearch(sentence, 0, chunkCount)
        return if (hit >= 0) hit else -hit - 2
    }

    /** First sentence of [chunk] — where playback resumes when the user taps it. */
    fun firstSentenceOf(chunk: Int): Int = chunkStarts[chunk]

    /** Where [sentence] sits inside the rendered text of its chunk, for highlighting. */
    fun highlightRange(sentence: Int): IntRange {
        val chunkStart = source.sentenceStarts[chunkStarts[chunkOf(sentence)]]
        return (source.sentenceStarts[sentence] - chunkStart) until
            (source.sentenceStarts[sentence + 1] - chunkStart)
    }
}
