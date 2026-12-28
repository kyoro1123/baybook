package app.baybook.domain.book

import app.baybook.domain.text.TextNormalizer

/**
 * Plain text into chapters and paragraphs: the structure a TXT file only implies.
 *
 * Paragraphs. Most files put one paragraph on a line, marked by an indent or a blank
 * line between. Some (Project Gutenberg's among them) wrap prose at a fixed width and
 * separate paragraphs with blank lines; there the lines of a block are joined again,
 * except a line that starts indented, which is how such files set verse. The choice is
 * made once for the whole file from what most of its lines do, as calibre does.
 *
 * Chapters. A line is a heading when it reads like one in either language ("第十二章
 * 归来", "序章", "CHAPTER IV.", "Epilogue"). Three or more headings with no text between
 * them are the file's own table of contents, not chapters. A file with no headings at
 * all is cut into parts of about [PART_CHARS] at paragraph boundaries, so no chapter is
 * so long that the chapter list stops being a way around the book.
 */
object TxtStructure {

    fun of(text: String, title: String): SourceBook {
        val paragraphs = paragraphs(text)
        return SourceBook(
            title = title,
            author = null,
            cover = null,
            chapters = chapters(paragraphs),
        )
    }

    /**
     * An e-book without a table of contents, cut wherever its files happened to end: when
     * its lines name more chapters than it has, it is cut at those, as plain text would be.
     */
    fun recut(chapters: List<SourceChapter>): List<SourceChapter> {
        fun isHead(block: Block) = block !is Block.Break && isHeading(block.text)
        if (chapters.sumOf { it.blocks.count(::isHead) } <= chapters.size) return chapters
        val out = mutableListOf<SourceChapter>()
        for (chapter in chapters) {
            val heads = chapter.blocks.indices.filter { isHead(chapter.blocks[it]) }
            if (chapter.skip || out.isEmpty()) out += chapter.copy(blocks = chapter.blocks.take(heads.firstOrNull() ?: chapter.blocks.size))
            // What comes before a file's first heading ends the chapter of the file before.
            else out[out.lastIndex] = out.last().let { it.copy(blocks = it.blocks + chapter.blocks.take(heads.firstOrNull() ?: chapter.blocks.size)) }
            if (chapter.skip) continue
            (heads + chapter.blocks.size).zipWithNext { from, to ->
                val title = chapter.blocks[from].text
                out += SourceChapter("${chapter.id}#$from", title, listOf(Block.Heading(title)) + chapter.blocks.subList(from + 1, to))
            }
        }
        return out
    }

    // ── Paragraphs ────────────────────────────────────────────────────────────

    internal fun paragraphs(text: String): List<String> {
        val lines = text.split(LINE_END)
        val out = if (isWrapped(lines)) unwrap(lines) else lines
        return out.map { tidy(it) }.filter { it.isNotEmpty() }
    }

    /**
     * Wrapped prose: lines of a fixed, modest width in blank-line separated blocks that
     * mostly run to several lines, few of them indented. An indented file has a paragraph
     * per line however long its blocks are; a file with no blank lines has nothing to
     * mark where a wrapped paragraph would end.
     */
    private fun isWrapped(lines: List<String>): Boolean {
        val nonBlank = lines.filter { it.isNotBlank() }
        if (nonBlank.size < MIN_LINES) return false
        val blocks = lines.count { it.isBlank() }
        if (blocks < nonBlank.size * MIN_BLANK_SHARE) return false
        val median = nonBlank.map { it.length }.sorted()[nonBlank.size / 2]
        val indented = nonBlank.count { it.first() == '\u3000' || it.startsWith("  ") || it.first() == '\t' }
        return median <= WRAP_WIDTH_MAX &&
            nonBlank.size.toFloat() / blocks >= WRAPPED_LINES_PER_BLOCK &&
            indented < nonBlank.size * INDENTED_SHARE
    }

    private fun unwrap(lines: List<String>): List<String> {
        val out = mutableListOf<String>()
        val current = StringBuilder()
        fun flush() {
            if (current.isNotBlank()) out += current.toString()
            current.clear()
        }
        for (line in lines) {
            when {
                line.isBlank() -> flush()
                line.first().isWhitespace() -> {
                    flush()
                    current.append(line.trim())
                }
                else -> {
                    if (current.isNotEmpty()) joinInto(current, line.trim()) else current.append(line.trim())
                }
            }
        }
        flush()
        return out
    }

    /** Words wrapped across a line need their space back; Chinese never had one, nor does "to-" before "morrow". */
    private fun joinInto(current: StringBuilder, next: String) {
        val a = current.last()
        val b = next.first()
        if (a !in "-—" && (a.code in LATIN_RANGE || b.code in LATIN_RANGE)) current.append(' ')
        current.append(next)
    }

    /** `_emphasis_` is how plain text italicises; the underscores are not words. */
    private fun tidy(line: String): String =
        TextNormalizer.normalize(EMPHASIS.replace(line, "$1"))

    // ── Chapters ──────────────────────────────────────────────────────────────

    private fun chapters(paragraphs: List<String>): List<SourceChapter> {
        val heads = paragraphs.indices.filter { isHeading(paragraphs[it]) }
            .let { if (it.size < MIN_HEADINGS) looseHeadings(paragraphs) else it }.toMutableList()
        // Scraped files often print a chapter's heading twice ("第一百零三章 假期",
        // "第一百零三章 请假"): the same number twice in a row is one chapter.
        val repeated = heads.zipWithNext().filter { (a, b) -> b == a + 1 && number(paragraphs[a]) == number(paragraphs[b]) }
            .map { it.first }.toSet()
        heads.removeAll(repeated)
        val contents = contentsRuns(heads, paragraphs)
        heads.removeAll(contents)
        if (heads.size < MIN_HEADINGS) return parts(paragraphs, contents)

        val out = mutableListOf<SourceChapter>()
        if (contents.isNotEmpty()) {
            out += SourceChapter("toc", "", contents.sorted().map { Block.Para(paragraphs[it]) }, skip = true)
        }
        val bounds = listOf(0) + heads + paragraphs.size
        for (k in 0 until bounds.size - 1) {
            val from = bounds[k]
            val to = bounds[k + 1]
            if (from >= to) continue
            val isHead = k > 0
            val blocks = (from until to).filter { it !in contents && it !in repeated }.map { i ->
                if (isHead && i == from) Block.Heading(paragraphs[i]) else Block.Para(paragraphs[i])
            }
            if (blocks.isEmpty()) continue
            out += SourceChapter(id = "t$k", title = if (isHead) HEADING_PREFIX.replace(paragraphs[from], "") else "", blocks = blocks)
        }
        return out
    }

    /**
     * For a file without a single plain heading: "第12章归来" with nothing after the 章, else
     * bare numbers ("1", "2、归来"), which must count up through the book one by one. Lines
     * right under each other are a list, not chapters.
     */
    private fun looseHeadings(paragraphs: List<String>): List<Int> {
        paragraphs.indices.filter { GLUED_HEADING.matches(paragraphs[it]) }.takeIf { it.size >= MIN_HEADINGS }?.let { return it }
        var last = 0
        val numbered = paragraphs.indices.filter { i ->
            (NUMBERED.matchEntire(paragraphs[i])?.groupValues?.get(1)?.toInt() == last + 1).also { if (it) last++ }
        }
        return numbered.takeIf { it.size >= CONTENTS_RUN && it.zipWithNext().none { (a, b) -> b == a + 1 } }.orEmpty()
    }

    /**
     * Headings standing three or more in a row, with nothing between them: the file's own
     * table of contents. The last of the run is the first real chapter, whose text follows it,
     * unless it comes again later: then it only ends the list, with a preface after it.
     */
    private fun contentsRuns(heads: List<Int>, paragraphs: List<String>): Set<Int> {
        val out = mutableSetOf<Int>()
        var run = mutableListOf<Int>()
        fun close() {
            if (run.size >= CONTENTS_RUN) {
                val last = paragraphs[run.last()]
                val listed = run.dropLast(1).none { paragraphs[it] == last } && heads.any { it > run.last() && paragraphs[it] == last }
                out += if (listed) run else run.dropLast(1)
            }
            run = mutableListOf()
        }
        for (h in heads) {
            if (run.isNotEmpty() && h != run.last() + 1) close()
            run += h
        }
        close()
        return out
    }

    private fun parts(paragraphs: List<String>, contents: Set<Int>): List<SourceChapter> {
        val out = mutableListOf<SourceChapter>()
        var current = mutableListOf<Block>()
        var size = 0
        paragraphs.forEachIndexed { i, p ->
            if (i in contents) return@forEachIndexed
            current += Block.Para(p)
            size += p.length
            if (size >= PART_CHARS) {
                out += SourceChapter("p${out.size}", "", current)
                current = mutableListOf()
                size = 0
            }
        }
        if (current.isNotEmpty()) out += SourceChapter("p${out.size}", "", current)
        return out
    }

    /** "第一百零三章" of "第一百零三章 假期", "CHAPTER I." of "CHAPTER I. Down the Rabbit-Hole". */
    private fun number(heading: String): String =
        CN_NUMBER.find(heading)?.value?.filterNot(Char::isWhitespace)
            ?: heading.split(' ', ':', '：').take(if (EN_HEADING.containsMatchIn(heading)) 2 else 1).joinToString(" ").trimEnd('.', ':')

    /** A comma or colon at the end means the line goes on: "第二部，我还没想好……：" is a sentence. */
    internal fun isHeading(line: String): Boolean =
        (line.last() !in CONTINUES && line.length <= CN_HEADING_MAX && CN_HEADING.containsMatchIn(line)) ||
            (line.length <= EN_HEADING_MAX && EN_HEADING.containsMatchIn(line))

    private const val CN_DIGITS = "[0-9０-９零一二三四五六七八九十百千万两〇○]+"
    private val CN_NUMBER = Regex("第 ?$CN_DIGITS ?[章节節回卷部集篇幕话話]")
    /** Sites put "正文" or "☆、" before a heading, or set it in brackets: "【第一章】". */
    private const val PREFIX = "^(?:正文 |[☆★]、? ?)?"
    private val HEADING_PREFIX = Regex(PREFIX)
    private val CN_HEADING = Regex(
        "$PREFIX[【〔\\[]?(?:(?:$CN_NUMBER|卷[0-9零一二三四五六七八九十百]+)(?:[\\s\u3000:：,，、·.\\-—】〕\\]]|$)|" +
            "(?:序章|序言|序幕|楔子|引子|前言|尾声|尾聲|终章|終章|后记|後記|番外|外传|外傳)(?:[\\s\u3000:：·\\-—】〕\\]]|$))"
    )
    private val GLUED_HEADING = Regex("第${CN_DIGITS}章[^。]{0,30}")
    private val NUMBERED = Regex("([0-9]{1,4})(?:[.、:： ][^。]{0,30})?")

    /**
     * Roman numerals only in capitals: "Part mild…" is a sentence. Number words, not any
     * word: "Book in hand, she…" is one too, and so is "Part two of the plan was simple."
     */
    private val EN_HEADING = Regex(
        "^(?:(?i:chapter|part|book|volume)\\s+(?:[0-9]+|[IVXLCDM]+|(?i:one|two|three|four|five|six|seven|eight|nine|ten|" +
            "eleven|twelve|thirteen|fourteen|fifteen|sixteen|seventeen|eighteen|nineteen|twenty|thirty|forty|fifty|" +
            "sixty|seventy|eighty|ninety|(?:the )?(?:first|last)|second|third|fourth|fifth|sixth|seventh|eighth|ninth|tenth|" +
            "eleventh|twelfth|thirteenth|fourteenth|fifteenth))|(?i:prologue|epilogue|preface|introduction|afterword))" +
            "(?=\\s*$|\\s*[.:\\-–—]|\\s+[\"“‘']?\\p{Lu})"
    )
    private val LINE_END = Regex("\\R")
    private const val CONTINUES = "，,：:；;、"
    private val EMPHASIS = Regex("(?<![\\p{L}\\p{N}])_([^_\\n]+)_(?![\\p{L}\\p{N}])")

    private val LATIN_RANGE = 0x0021..0x024F
    private const val MIN_LINES = 20
    private const val WRAPPED_LINES_PER_BLOCK = 2.5f
    private const val MIN_BLANK_SHARE = 0.05f
    private const val WRAP_WIDTH_MAX = 100
    private const val INDENTED_SHARE = 0.3f
    private const val MIN_HEADINGS = 2
    private const val CONTENTS_RUN = 3
    private const val CN_HEADING_MAX = 40
    private const val EN_HEADING_MAX = 100
    const val PART_CHARS = 10_000
}
