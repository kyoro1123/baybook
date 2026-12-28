package app.baybook.data.book

import app.baybook.domain.book.Block

/**
 * What to call the chapters of a book that carries a table of contents (EPUB, Kindle),
 * asked in reading order: what the contents say, else the heading the chapter opens with,
 * else the volume it stands in. Never its first sentence.
 */
internal class ChapterNames(bookTitle: String) {
    private var part = bookTitle
    private var untitled = 0

    fun of(listed: String?, blocks: List<Block>): String =
        listed ?: opening(blocks) ?: if (++untitled == 1) part else "$part · $untitled"

    /** The contents have led into another volume. */
    fun enter(name: String) {
        if (name == part) return
        part = name
        untitled = 0
    }

    /** The headings on top ("CHAPTER I." over "Down the Rabbit-Hole"), or a first line that stands like one: short, and not a sentence. */
    private fun opening(blocks: List<Block>): String? {
        val headings = blocks.takeWhile { it is Block.Heading }.take(2)
        if (headings.isNotEmpty()) return headings.joinToString(" ") { it.text }.take(HEADING_CHARS)
        return blocks.first().text.takeIf { it.length <= LINE_CHARS && (it.last().isLetterOrDigit() || it.last() in CLOSERS) }
    }

    private companion object {
        const val HEADING_CHARS = 80
        const val LINE_CHARS = 40
        const val CLOSERS = "）)》」』】]"
    }
}
