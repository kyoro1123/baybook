package app.baybook.domain.text

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * A chapter's text plus the sentence boundaries inside it.
 *
 * Sentences are stored as offsets rather than separate strings because they are
 * contiguous: any run of them — and therefore any display chunk — is one substring.
 *
 * The sentence is the unit reading progress is stored in, because it does not move
 * when the grouping does. What is shown and what is spoken is the chunk (see
 * [Grouping]): a run of sentences, derived on load and never stored. The voice gets a
 * whole chunk at a time because the model mishandles very short input, trailing off
 * into echoes of its last word.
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
     * The text of sentences `[from, toExclusive)`, with the breaks between them and the
     * one after the last.
     */
    fun span(from: Int, toExclusive: Int): String =
        text.substring(sentenceStarts[from], sentenceStarts[toExclusive])

    /**
     * Groups sentences into blocks of about [target] units, following the book's own
     * paragraphs. A block is what the wheel shows, what the voice speaks in one go and
     * what 译 translates, so it should read as a whole: never half of one paragraph
     * glued to half of the next.
     *
     * - A paragraph up to [STRETCH] times the target stays whole — cutting a 140-unit
     *   paragraph in two to hit 100 makes two fragments of one thought. That is also the
     *   most a block may hold, unless it is one sentence longer than that: a sentence is
     *   never shared between blocks.
     * - Short paragraphs in a row (dialogue, mostly) are gathered up to the target, so a
     *   page of one-line exchanges does not become a wheel of slivers.
     * - A long paragraph is cut into blocks of nearly equal size at sentence ends — not
     *   greedily, which leaves a stub at the end.
     * - A block still under [MIN_SHARE] of the target joins a neighbour, because the
     *   voice cannot be trusted with a few words on their own (see the class comment).
     *   If the two together would be too big, they are shared out again as two.
     *
     * A unit is one CJK character or a quarter of a Latin word, so both scripts get a
     * comparable visual density. Sentences are never touched: only where blocks begin.
     */
    fun group(target: Int = BLOCK_TARGET): Grouping {
        if (sentenceCount == 0) return Grouping(this, intArrayOf(0))
        val most = (target * STRETCH).toInt()
        val sizes = IntArray(sentenceCount) { units(text, sentenceStarts[it], sentenceStarts[it + 1]) }
        val starts = ArrayList<Int>()
        // A run of whole short paragraphs still open for more.
        var openUnits = -1

        for ((first, end) in paragraphs()) {
            val total = (first until end).sumOf { sizes[it] }
            when {
                total <= target && openUnits >= 0 && openUnits + total <= target -> openUnits += total
                total <= most -> {
                    starts.add(first)
                    openUnits = if (total < target) total else -1
                }
                else -> {
                    val paragraph = sizes.copyOfRange(first, end)
                    var parts = maxOf((total.toFloat() / target).roundToInt(), (total + most - 1) / most)
                    var cuts = balancedCuts(paragraph, parts)
                    // Even shares can still leave one over the limit when the sentences
                    // are lumpy; one more block is always enough eventually, down to a
                    // long sentence with a block of its own.
                    while (parts < paragraph.size && overfull(paragraph, cuts, most)) {
                        cuts = balancedCuts(paragraph, ++parts)
                    }
                    cuts.forEach { starts.add(first + it) }
                    openUnits = -1
                }
            }
        }
        starts.add(sentenceCount)
        mergeShort(starts, sizes, (target * MIN_SHARE).toInt(), most)
        return Grouping(this, starts.toIntArray())
    }

    /**
     * Folds every block under [least] units into whichever neighbour makes the smaller
     * result. Where that would pass [most], the pair is cut again into two even blocks;
     * if the sentences are too lumpy for that to help, the two are joined all the same as
     * long as they fit the screen, and otherwise the short block is left alone.
     * Only a chapter shorter than [least] altogether ends with one under it.
     */
    private fun mergeShort(starts: MutableList<Int>, sizes: IntArray, least: Int, most: Int) {
        val prefix = IntArray(sizes.size + 1).also { for (i in sizes.indices) it[i + 1] = it[i] + sizes[i] }
        fun size(block: Int) = prefix[starts[block + 1]] - prefix[starts[block]]
        var block = 0
        while (block < starts.size - 1) {
            val blocks = starts.size - 1
            if (blocks == 1 || size(block) >= least) {
                block++
                continue
            }
            // Each neighbour, as the index of the pair's first block: the smaller pair
            // first, the one before on a tie.
            val pairs = listOfNotNull((block - 1).takeIf { block > 0 }, block.takeIf { block < blocks - 1 })
                .sortedBy { size(it) + size(it + 1) }
            val merge = pairs.firstOrNull { size(it) + size(it + 1) <= most }
            if (merge != null) {
                starts.removeAt(merge + 1)
                block = merge
                continue
            }
            // Both halves at least [least] out of under [least] + [most] keeps each
            // within [most] as well.
            val recut = pairs.any { pair ->
                val from = starts[pair]
                val to = starts[pair + 2]
                val cut = from + balancedCuts(sizes.copyOfRange(from, to), 2)[1]
                val even = cut != starts[pair + 1] && prefix[cut] - prefix[from] >= least && prefix[to] - prefix[cut] >= least
                if (even) starts[pair + 1] = cut
                even
            }
            val fits = pairs.firstOrNull { size(it) + size(it + 1) <= SENTENCE_CAP }
            if (!recut && fits != null) {
                starts.removeAt(fits + 1)
                block = fits
            } else {
                block++
            }
        }
    }

    /** Whether some block of several sentences is over [most]. */
    private fun overfull(sizes: IntArray, cuts: List<Int>, most: Int): Boolean =
        (cuts + sizes.size).zipWithNext().any { (a, b) -> b - a > 1 && (a until b).sumOf { sizes[it] } > most }

    /**
     * Sentence ranges `[first, end)` of each paragraph, in order. One of hundreds of
     * sentences (some novels are a single paragraph) is taken a stretch at a time, which
     * keeps [balancedCuts] quick and shows nowhere.
     */
    private fun paragraphs(): List<Pair<Int, Int>> {
        val out = ArrayList<Pair<Int, Int>>()
        var first = 0
        for (i in 0 until sentenceCount) {
            if (i == sentenceCount - 1 || i + 1 - first == PARAGRAPH_SENTENCES || endsParagraph(i)) {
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
     * dynamic programming, over at most [PARAGRAPH_SENTENCES] sentences.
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

    companion object {
        /**
         * About a hundred units per block: a comfortable paragraph in Chinese and English
         * alike. Fixed rather than a setting — a layout detail nobody could name.
         */
        const val BLOCK_TARGET = 100

        /** One English word occupies roughly four CJK character widths on screen. */
        const val LATIN_WORD_WEIGHT = 4

        /**
         * How far past the target a paragraph may run before it is cut, and so the
         * largest a block may be: 160 units is about eight lines of Chinese on a phone,
         * comfortably one screen, and about forty seconds of speech.
         */
        const val STRETCH = 1.6f

        /**
         * The smallest a block may be, as a share of the target: 40 units, about ten
         * English words or two seconds of speech and more. Below that the voice tends to
         * repeat the tail of its last word.
         */
        const val MIN_SHARE = 0.4f

        /**
         * The longest a quotation is kept as one sentence, in units: past it, the full
         * stops inside the quotation marks count too. As much as a block holds, but a
         * constant, so sentence boundaries never depend on layout.
         */
        const val QUOTE_CAP = (BLOCK_TARGET * STRETCH).toInt()

        /**
         * The longest a sentence may be, in units: about a screenful. Only a run-on past
         * this is cut inside, because there is no showing it whole.
         */
        const val SENTENCE_CAP = 240

        /** Past any paragraph someone wrote. */
        private const val PARAGRAPH_SENTENCES = 200

        /** Where a sentence too long for the screen may be cut. */
        private const val CLAUSE_MARKS = "，；：、,;:…"

        private const val ENDERS = "。！？…!?."
        private const val OPENERS = "「『“（("
        private const val CLOSERS = "」』”）)"

        /** What may stand right after a sentence and still belong to it. */
        private const val TRAILERS = "$ENDERS$CLOSERS’\""

        /** Ideographs, kana, hangul, CJK punctuation and fullwidth forms occupy one square. */
        private fun isSquare(c: Char): Boolean =
            c.code in 0x2E80..0xA4CF || c.code in 0xAC00..0xD7AF ||
                c.code in 0xF900..0xFAFF || c.code in 0xFF00..0xFFEF

        /**
         * Splits [paragraphs] into sentences in one left-to-right scan.
         *
         * A paragraph break always ends a sentence. Terminal punctuation inside
         * quotation marks or brackets does not, so quoted dialogue stays whole; outside
         * them, [endsAt] tells.
         */
        fun of(paragraphs: List<String>): ChapterText {
            val text = paragraphs.asSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .joinToString("\n")
            if (text.isEmpty()) return ChapterText("", intArrayOf(0))

            val starts = ArrayList<Int>()
            starts.add(0)
            val quotes = Quotes()
            var i = 0
            while (i < text.length) {
                quotes.pass(text, i)
                val boundary = text[i] == '\n' || (!quotes.open && endsAt(text, i))
                i++
                if (!boundary) continue

                while (i < text.length && text[i] in TRAILERS) i++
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

        /**
         * Whether a scan is inside quotation marks or brackets. Never past the end of a
         * paragraph: a quotation over several opens each of them and closes only the last.
         */
        private class Quotes {
            private var depth = 0
            private var single = false
            private var straight = false

            val open: Boolean get() = depth > 0 || single || straight

            fun pass(text: String, i: Int) {
                when (val c = text[i]) {
                    '\n' -> { depth = 0; single = false; straight = false }
                    '‘' -> single = true
                    // Between letters it is an apostrophe: "couldn’t".
                    '’' -> if (text.getOrNull(i - 1)?.isLetter() != true || text.getOrNull(i + 1)?.isLetter() != true) single = false
                    // Typed the same at both ends. The straight single quote is left
                    // alone: it is an apostrophe far more often.
                    '"' -> straight = !straight
                    in OPENERS -> depth++
                    in CLOSERS -> if (depth > 0) depth--
                }
            }
        }

        /**
         * Whether the mark at [i] ends a sentence. "。" always does; the others also stand
         * inside one, and what comes next tells: "Oh! what fun" and "那个……我想" go on,
         * "Dr. Smith", "U.S." and "3.14" were never an end.
         */
        private fun endsAt(text: String, i: Int): Boolean {
            val mark = text[i]
            if (mark !in ENDERS) return false
            if (mark == '。' || mark == '！' || mark == '？') return true
            if (mark == '.' && precedesAbbreviation(text, i)) return false
            var next = i + 1
            while (next < text.length && text[next] in ENDERS) next++
            val gap = next
            while (next < text.length && text[next].isWhitespace()) {
                if (text[next] == '\n') return true
                next++
            }
            if (next == text.length) return true
            if (mark == '!' || mark == '?') return !text[next].isLowerCase()
            return (next > gap || mark == '…') && (text[next].isUpperCase() || (next > gap && text[next] in "“‘「『（(\"'"))
        }

        /** Visual size of `text[from, to)`, counting both scripts, without allocating. */
        internal fun units(text: String, from: Int, to: Int): Int {
            val units = Units()
            for (i in from until to) units.add(text[i])
            return units.total
        }

        private class Units {
            var total = 0
                private set
            private var inWord = false

            fun add(c: Char) {
                when {
                    isSquare(c) -> { total++; inWord = false }
                    // Quotes and dashes are not words: a line of dialogue in curly quotes
                    // would otherwise weigh eight units more than the same line without.
                    !c.isLetterOrDigit() -> inWord = false
                    !inWord -> { inWord = true; total += LATIN_WORD_WEIGHT }
                }
            }
        }

        private fun capLongSentences(text: String, starts: List<Int>): IntArray {
            if (starts.size < 2) return starts.toIntArray()
            val out = ArrayList<Int>(starts.size)
            out.add(starts[0])
            for (k in 1 until starts.size) {
                halve(text, starts[k - 1], starts[k], out)
                out.add(starts[k])
            }
            return out.toIntArray()
        }

        /**
         * Cuts `text[from, to)` where it is too long, each time as near the middle as the
         * text allows. Past [QUOTE_CAP] that is where a sentence ends inside the quotation
         * marks. Only past [SENTENCE_CAP] is one sentence cut in two: after a clause mark
         * if there is one, else after a space, else wherever the middle falls.
         */
        private fun halve(text: String, from: Int, to: Int, out: MutableList<Int>) {
            val total = units(text, from, to)
            if (total <= QUOTE_CAP) return
            var end = to
            while (end > from && text[end - 1].isWhitespace()) end--
            // Every place's distance from the middle, counted in one pass.
            val off = IntArray(end - from)
            val counter = Units()
            for (i in from until end) {
                off[i - from] = abs(counter.total - total / 2)
                counter.add(text[i])
            }
            fun nearest(isCut: (Int) -> Boolean): Int? = (from + 1 until end).filter(isCut).minByOrNull { off[it - from] }

            var cut = nearest { endsInside(text, it) }
            if (cut == null && total > SENTENCE_CAP) {
                cut = nearest { text[it - 1] in CLAUSE_MARKS && text[it] !in TRAILERS }
                    ?: nearest { text[it - 1] == ' ' }
                    ?: nearest { !text[it].isLowSurrogate() }
            }
            if (cut == null) return
            // Spaces after the mark belong to the piece before, as they do after a full stop.
            var start = cut
            while (text[start].isWhitespace()) start++
            halve(text, from, start, out)
            out.add(start)
            halve(text, start, to, out)
        }

        /**
         * Whether a sentence ends just before [i], quotation marks aside. Not where the
         * quotation itself closes: what follows is usually "said Alice", its other half —
         * unless it is the next speaker's quotation.
         */
        private fun endsInside(text: String, i: Int): Boolean {
            if (text[i] in TRAILERS) return false
            if (text[i - 1] !in CLOSERS) return endsAt(text, i - 1)
            var next = i
            while (next < text.length && text[next] == ' ') next++
            return i >= 2 && text[i - 2] in ENDERS && text.getOrNull(next)?.let { it in "“「『" } == true
        }

        /** Not "no.": "He said no." is commoner in a story than "No. 5". */
        private val ABBREVIATIONS = setOf(
            "mr", "mrs", "ms", "mme", "mlle", "messrs", "dr", "prof", "rev", "hon", "st", "mt", "jr", "sr",
            "capt", "col", "gen", "lt", "sgt", "vs", "etc", "fig", "vol", "pp", "cf",
        )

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
 * Sentences grouped into chunks: what the wheel shows and the voice speaks. Derived from
 * a [ChapterText]; grouping allocates one array and touches no strings. Regrouping
 * changes which audio is wanted, but never the reading position, which is a sentence.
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
     * screen reads a chunk index before it gets to check whether
     * there is anything to show, so out-of-range has to mean "nothing", not a crash.
     */
    val isEmpty: Boolean get() = chunkCount == 0

    fun sentenceRange(chunk: Int): IntRange =
        if (chunk !in 0 until chunkCount) IntRange.EMPTY
        else chunkStarts[chunk] until chunkStarts[chunk + 1]

    /** As it is shown, spoken and translated: without the line break the book has after it. */
    fun chunkText(chunk: Int): String =
        if (chunk !in 0 until chunkCount) ""
        else source.span(chunkStarts[chunk], chunkStarts[chunk + 1]).trim()

    /** Whether [chunk] starts a paragraph of the book, rather than going on with one. */
    fun opensParagraph(chunk: Int): Boolean =
        chunk == 0 || source.text[source.sentenceStarts[chunkStarts[chunk]] - 1] == '\n'

    fun chunkOf(sentence: Int): Int {
        if (isEmpty) return 0
        val hit = chunkStarts.binarySearch(sentence.coerceIn(0, source.sentenceCount - 1), 0, chunkCount)
        return if (hit >= 0) hit else -hit - 2
    }

    /** First sentence of [chunk] — where playback resumes when the reader lands there. */
    fun firstSentenceOf(chunk: Int): Int = chunkStarts[chunk.coerceIn(0, (chunkCount - 1).coerceAtLeast(0))]
}
