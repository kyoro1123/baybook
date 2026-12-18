package com.example.readio.domain.text

/**
 * A chapter's text plus the sentence boundaries inside it.
 *
 * Sentences are stored as offsets rather than separate strings because they are
 * contiguous: any run of them — and therefore any display chunk — is one substring.
 *
 * The sentence is the system's only atom: the synthesis unit, the sync unit, and the
 * unit reading progress is stored in. Chunks are a grouping over sentences (see
 * [Grouping]), derived from a display preference and never stored.
 *
 * Nothing here knows what language the text is in. Sizing counts CJK characters and
 * Latin words in the same pass, and the sentence rules apply to both scripts, so mixed
 * Chinese/English prose is handled correctly without ever labelling it.
 */
class ChapterText(
    val text: String,
    /** Size [sentenceCount] + 1; the last entry is `text.length`. */
    val sentenceStarts: IntArray,
) {
    val sentenceCount: Int get() = sentenceStarts.size - 1

    /** Trimmed — this is what gets spoken. */
    fun sentence(index: Int): String = span(index, index + 1).trim()

    /**
     * The text of sentences `[from, toExclusive)`. Not trimmed, so offsets into the
     * result stay exact for highlighting.
     */
    fun span(from: Int, toExclusive: Int): String =
        text.substring(sentenceStarts[from], sentenceStarts[toExclusive])

    fun sentences(): List<String> = List(sentenceCount) { sentence(it) }

    /**
     * Groups sentences into chunks of roughly [maxUnits], greedily, always taking at
     * least one. A unit is one CJK character or a quarter of a Latin word, so a single
     * slider gives both scripts a comparable visual density.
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

    /** Visual size of `text[from, to)`, counting both scripts, without allocating. */
    private fun units(from: Int, to: Int): Int {
        var squares = 0
        var words = 0
        var inWord = false
        for (i in from until to) {
            val c = text[i]
            when {
                isSquare(c) -> { squares++; inWord = false }
                c.isWhitespace() -> inWord = false
                !inWord -> { inWord = true; words++ }
            }
        }
        return squares + words * LATIN_WORD_WEIGHT
    }

    companion object {
        /** One English word occupies roughly four CJK character widths on screen. */
        const val LATIN_WORD_WEIGHT = 4

        /**
         * Guard against pathological input — a "sentence" running thousands of
         * characters without terminal punctuation. A constant, deliberately not a
         * function of the display chunk size, so sentence boundaries never depend on
         * a user preference.
         */
        const val HARD_CAP_CHARS = 400

        private const val ENDERS = "。！？…!?"
        private const val OPENERS = "「『“‘（("
        private const val CLOSERS = "」』”’）)"

        /** Ideographs, kana, hangul, CJK punctuation and fullwidth forms occupy one square. */
        private fun isSquare(c: Char): Boolean =
            c.code in 0x2E80..0xA4CF || c.code in 0xAC00..0xD7AF ||
                c.code in 0xF900..0xFAFF || c.code in 0xFF00..0xFFEF

        /**
         * Splits [paragraphs] into sentences in one left-to-right scan.
         *
         * A paragraph break always ends a sentence. Terminal punctuation inside a
         * bracket pair does not, so quoted dialogue stays whole. A period ends a
         * sentence only when it follows neither an abbreviation nor a lone initial and
         * is followed by whitespace and a capital or opening quote — which keeps
         * "Dr. Smith", "U.S." and Chinese decimals intact.
         */
        fun of(paragraphs: List<String>): ChapterText {
            val text = paragraphs.asSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .joinToString("\n")
            if (text.isEmpty()) return ChapterText("", intArrayOf(0))

            val starts = ArrayList<Int>()
            starts.add(0)
            var depth = 0
            var i = 0
            while (i < text.length) {
                val c = text[i]
                if (c in OPENERS) depth++ else if (c in CLOSERS && depth > 0) depth--

                val boundary = when {
                    c == '\n' -> true
                    depth > 0 -> false
                    c in ENDERS -> true
                    c == '.' -> endsSentence(text, i)
                    else -> false
                }
                i++
                if (!boundary) continue

                while (i < text.length && (text[i] in ENDERS || text[i] in CLOSERS || text[i] == '.')) i++
                // Trailing whitespace belongs to the sentence that just ended, keeping
                // consecutive sentences exactly contiguous. The paragraph break counts:
                // it was already consumed as a boundary above, and leaving it behind
                // makes it the whole of the next sentence — a blank one, after every
                // paragraph that ends in punctuation, which the server rightly refuses.
                while (i < text.length && text[i].isWhitespace()) i++
                if (i > starts.last()) starts.add(i)
            }
            if (starts.last() != text.length) starts.add(text.length)

            return ChapterText(text, capLongSentences(text, starts))
        }

        private fun capLongSentences(text: String, starts: List<Int>): IntArray {
            if (starts.size < 2) return starts.toIntArray()
            val out = ArrayList<Int>(starts.size)
            out.add(starts[0])
            for (k in 1 until starts.size) {
                var from = starts[k - 1]
                val to = starts[k]
                while (to - from > HARD_CAP_CHARS) {
                    var cut = from + HARD_CAP_CHARS
                    val space = text.lastIndexOf(' ', cut)
                    if (space > from) cut = space + 1
                    out.add(cut)
                    from = cut
                }
                out.add(to)
            }
            return out.toIntArray()
        }

        private val ABBREVIATIONS =
            setOf("mr", "mrs", "ms", "dr", "prof", "st", "jr", "sr", "vs", "etc", "fig")

        private fun endsSentence(text: String, dot: Int): Boolean {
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
 * Sentences grouped into display chunks. Derived from a [ChapterText] and the chunk-size
 * preference; regrouping allocates one array and touches no strings, so it can never
 * invalidate audio or move the reading position — both are addressed by sentence index.
 */
class Grouping(
    private val source: ChapterText,
    /** Size [chunkCount] + 1; the last entry is `source.sentenceCount`. */
    val chunkStarts: IntArray,
) {
    val chunkCount: Int get() = chunkStarts.size - 1

    /**
     * Every lookup is total.
     *
     * An EPUB spine routinely contains pages with nothing speakable on them — a cover,
     * a section divider — and those parse to a chapter with no sentences at all. The
     * screen reads a chunk index and a highlight range before it gets to check whether
     * there is anything to show, so out-of-range has to mean "nothing", not a crash.
     */
    val isEmpty: Boolean get() = chunkCount == 0

    fun sentenceRange(chunk: Int): IntRange =
        if (chunk !in 0 until chunkCount) IntRange.EMPTY
        else chunkStarts[chunk] until chunkStarts[chunk + 1]

    fun chunkText(chunk: Int): String =
        if (chunk !in 0 until chunkCount) ""
        else source.span(chunkStarts[chunk], chunkStarts[chunk + 1])

    fun chunkOf(sentence: Int): Int {
        if (isEmpty) return 0
        val hit = chunkStarts.binarySearch(sentence.coerceIn(0, source.sentenceCount - 1), 0, chunkCount)
        return if (hit >= 0) hit else -hit - 2
    }

    /**
     * The sentence under a character of [chunk]'s rendered text — where a tap landed.
     * Offsets past the end belong to the last sentence: a tap in the slack after a short
     * final line still means that line.
     */
    fun sentenceAt(chunk: Int, offset: Int): Int {
        val range = sentenceRange(chunk)
        if (range.isEmpty()) return 0
        val base = source.sentenceStarts[range.first]
        return range.lastOrNull { source.sentenceStarts[it] - base <= offset } ?: range.first
    }

    /** First sentence of [chunk] — where playback resumes when the reader lands there. */
    fun firstSentenceOf(chunk: Int): Int = chunkStarts[chunk.coerceIn(0, chunkCount)]

    /** Where [sentence] sits inside the rendered text of its chunk, for highlighting. */
    fun highlightRange(sentence: Int): IntRange {
        if (sentence !in 0 until source.sentenceCount) return IntRange.EMPTY
        val chunkStart = source.sentenceStarts[chunkStarts[chunkOf(sentence)]]
        return (source.sentenceStarts[sentence] - chunkStart) until
            (source.sentenceStarts[sentence + 1] - chunkStart)
    }
}
