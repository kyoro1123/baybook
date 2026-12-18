package app.baybook.domain.text

import kotlin.math.roundToInt

/**
 * A chapter's text plus the sentence boundaries inside it.
 *
 * Sentences are stored as offsets rather than separate strings because they are
 * contiguous: any run of them — and therefore any display chunk — is one substring.
 *
 * The sentence is the system's only atom: the synthesis unit, the sync unit, and the
 * unit reading progress is stored in. Chunks are a grouping over sentences (see
 * [Grouping]), derived on load and never stored.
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
     * Groups sentences into blocks of about [target] units for the wheel, following the
     * book's own paragraphs.
     *
     * A block is what the eye takes in at once and what 译 translates, so it
     * should read as a whole: never half of one paragraph glued to half of the next.
     *
     * - A paragraph up to [STRETCH] times the target stays whole — cutting a 140-unit
     *   paragraph in two to hit 100 makes two fragments of one thought.
     * - Short paragraphs in a row (dialogue, mostly) are gathered up to the target, so a
     *   page of one-line exchanges does not become a wheel of slivers.
     * - A long paragraph is cut into round(size / target) blocks of nearly equal size,
     *   at sentence ends — not greedily, which leaves a stub at the end.
     *
     * A unit is one CJK character or a quarter of a Latin word, so both scripts get a
     * comparable visual density. Sentences are never touched: only where blocks begin.
     */
    fun group(target: Int = BLOCK_TARGET): Grouping {
        if (sentenceCount == 0) return Grouping(this, intArrayOf(0))
        val starts = ArrayList<Int>()
        // A run of whole short paragraphs still open for more.
        var openUnits = -1

        for ((first, end) in paragraphs()) {
            val sizes = IntArray(end - first) { units(sentenceStarts[first + it], sentenceStarts[first + it + 1]) }
            val total = sizes.sum()
            when {
                total <= target && openUnits >= 0 && openUnits + total <= target -> openUnits += total
                total <= target * STRETCH -> {
                    starts.add(first)
                    openUnits = if (total < target) total else -1
                }
                else -> {
                    balancedCuts(sizes, (total.toFloat() / target).roundToInt())
                        .forEach { starts.add(first + it) }
                    openUnits = -1
                }
            }
        }
        starts.add(sentenceCount)
        return Grouping(this, starts.toIntArray())
    }

    /** Sentence ranges `[first, end)` of each paragraph, in order. */
    private fun paragraphs(): List<Pair<Int, Int>> {
        val out = ArrayList<Pair<Int, Int>>()
        var first = 0
        for (i in 0 until sentenceCount) {
            if (i == sentenceCount - 1 || endsParagraph(i)) {
                out.add(first to i + 1)
                first = i + 1
            }
        }
        return out
    }

    /** The paragraph break is absorbed into the trailing whitespace of its last sentence. */
    private fun endsParagraph(sentence: Int): Boolean {
        var i = sentenceStarts[sentence + 1] - 1
        val from = sentenceStarts[sentence]
        while (i >= from && text[i].isWhitespace()) {
            if (text[i] == '\n') return true
            i--
        }
        return false
    }

    /**
     * Where to start each of [parts] blocks over sentences of [sizes], so that block
     * sizes are as even as they can be: least squared distance from the mean, by
     * dynamic programming. Paragraphs are tens of sentences, so this is instant.
     */
    private fun balancedCuts(sizes: IntArray, parts: Int): List<Int> {
        val n = sizes.size
        val k = parts.coerceIn(1, n)
        val prefix = IntArray(n + 1).also { for (i in 0 until n) it[i + 1] = it[i] + sizes[i] }
        val mean = prefix[n].toDouble() / k
        fun cost(from: Int, to: Int): Double = (prefix[to] - prefix[from] - mean).let { it * it }

        // best[j][i]: least cost of the first i sentences as j blocks.
        val best = Array(k + 1) { DoubleArray(n + 1) { Double.POSITIVE_INFINITY } }
        val cut = Array(k + 1) { IntArray(n + 1) }
        best[0][0] = 0.0
        for (j in 1..k) {
            for (i in j..n) {
                for (m in j - 1 until i) {
                    val c = best[j - 1][m] + cost(m, i)
                    if (c < best[j][i]) {
                        best[j][i] = c
                        cut[j][i] = m
                    }
                }
            }
        }
        val starts = IntArray(k)
        var i = n
        for (j in k downTo 1) {
            starts[j - 1] = cut[j][i]
            i = cut[j][i]
        }
        return starts.toList()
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
                // Quotes and dashes are not words: a line of dialogue in curly quotes
                // would otherwise weigh eight units more than the same line without.
                !c.isLetterOrDigit() -> inWord = false
                !inWord -> { inWord = true; words++ }
            }
        }
        return squares + words * LATIN_WORD_WEIGHT
    }

    companion object {
        /**
         * About a hundred units per block: a comfortable paragraph in Chinese and English
         * alike. Fixed rather than a setting — a layout detail nobody could name.
         */
        const val BLOCK_TARGET = 100

        /** One English word occupies roughly four CJK character widths on screen. */
        const val LATIN_WORD_WEIGHT = 4

        /** How far past the target a paragraph may run before it is cut. */
        const val STRETCH = 1.6f

        /**
         * Guard against pathological input — a "sentence" running thousands of
         * characters without terminal punctuation. A constant, deliberately not a
         * function of the block size, so sentence boundaries never depend on layout.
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
                // paragraph that ends in punctuation, which the voice cannot speak.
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
 * Sentences grouped into display chunks. Derived from a [ChapterText]; grouping allocates
 * one array and touches no strings, so it can never invalidate audio or move the reading position — both are addressed by sentence index.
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
