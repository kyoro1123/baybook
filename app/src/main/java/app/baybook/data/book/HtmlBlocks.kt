package app.baybook.data.book

import app.baybook.domain.book.Block
import app.baybook.domain.text.TextNormalizer
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import org.jsoup.select.NodeVisitor

/**
 * The text of an (X)HTML body as [Block]s: what EPUB chapters and the HTML inside a
 * MOBI/AZW3 file both come down to.
 *
 * Markup that declares itself unspoken goes here, because only here is the markup still
 * visible: page numbers, ruby readings, note references and note bodies, pictures and
 * their captions, tables. Judging the words themselves is left to
 * [app.baybook.domain.book.BookCleaner], which sees every format alike.
 */
object HtmlBlocks {

    /** [atHeading] hears of each heading on the way, and how many blocks stand before it. */
    fun of(body: Element, atHeading: (Element, Int) -> Unit = { _, _ -> }): List<Block> {
        // First, while the notes they lead to are still there to tell them by.
        body.select("a[href^=#]").filter { isPairedMarker(body, it) }.forEach { it.remove() }
        body.select(UNSPEAKABLE).remove()
        body.select("sup").filter { isNoteMarker(it) }.forEach { it.remove() }
        body.select("a[href]").filter { isNoteLink(it) }.forEach { link ->
            // Opening a paragraph, it leads back from the note to its place: that is the note itself.
            val note = link.closest("p, li")?.takeIf { it.text().startsWith(link.text().trim()) && it.text() != link.text() }
            (note ?: link).remove()
        }

        val blocks = mutableListOf<Block>()
        val current = StringBuilder()
        var heading = false
        var spaced = false
        var inHeading = 0

        fun flush() {
            val text = TextNormalizer.normalize(current.toString())
            if (text.isNotBlank()) blocks += if (heading) Block.Heading(text) else Block.Para(text)
            current.clear()
            heading = false
            spaced = false
        }

        body.traverse(object : NodeVisitor {
            override fun head(node: Node, depth: Int) {
                when {
                    node is TextNode -> {
                        val raw = node.wholeText
                        val text = collapse(raw.trim())
                        if (text.isBlank() || text.all { it == '\u00A0' }) {
                            if (raw.isNotEmpty()) spaced = true
                            return
                        }
                        // Words separated by markup keep their space ("two <i>words</i>"),
                        // a superscript stays attached ("1<sup>st</sup>"), and the line
                        // breaks of the source never pad Chinese with spaces.
                        if (current.isNotEmpty() && (spaced || raw.first().isWhitespace()) &&
                            isWordGap(current.last(), text.first())
                        ) current.append(' ')
                        current.append(text)
                        spaced = raw.last().isWhitespace()
                        if (inHeading > 0) heading = true
                    }

                    node is Element && node.tagName() in HEADINGS -> {
                        flush()
                        atHeading(node, blocks.size)
                        inHeading++
                    }

                    node is Element && node.tagName() == "hr" -> {
                        flush()
                        blocks += Block.Break
                    }

                    node is Element && node.breaksLine() -> flush()
                }
            }

            override fun tail(node: Node, depth: Int) {
                if (node is Element && node.breaksLine()) flush()
                if (node is Element && node.tagName() in HEADINGS) inHeading--
            }
        })
        flush()
        return blocks
    }

    /**
     * Source markup wraps its lines wherever the author's editor did. A line break there is
     * a space between words and nothing between Chinese characters; a space someone typed
     * ("第一卷 上") stays one space.
     */
    private fun collapse(text: String): String =
        WHITESPACE.replace(text) { m ->
            val before = text.getOrNull(m.range.first - 1)
            val after = text.getOrNull(m.range.last + 1)
            val latin = before != null && after != null && isWordGap(before, after)
            if (latin || m.value.none { it == '\n' || it == '\r' }) " " else ""
        }

    /** One side is enough: in `said, “hello”` the other is a curly quote. */
    private fun isWordGap(before: Char, after: Char): Boolean = before.code in LATIN_RANGE || after.code in LATIN_RANGE

    private val WHITESPACE = Regex("\\s+")

    private fun Element.breaksLine(): Boolean = isBlock || tagName() == "br"

    /**
     * A superscript that is only a marker — "1", "[2]", "*" — points at a note. Books
     * made without EPUB 3's note markup still set their markers this way.
     *
     * Circled numbers stay in the text: they are the one marker that also opens the
     * note's own paragraph ("①见……"), and the cleaner matches the two to find that
     * paragraph, in TXT files as much as here.
     */
    private fun isNoteMarker(sup: Element): Boolean {
        val text = sup.text().trim()
        return NOTE_MARKER.matches(text) && text.none { it in '①'..'⑳' }
    }

    /**
     * A link into the book whose text is a marker, or that sits in a superscript: the
     * same note reference, made with a link instead (the way foliate-js recognises them).
     */
    private fun isNoteLink(a: Element): Boolean {
        val href = a.attr("href")
        if (href.startsWith("http", ignoreCase = true) || !href.contains('#')) return false
        val text = a.text().trim()
        return NOTE_MARKER.matches(text) && (a.parents().any { it.tagName() == "sup" } || a.selectFirst("sup") != null ||
            text.startsWith("[") || text.startsWith("【") || text.firstOrNull()?.let { it in "①②③④⑤⑥⑦⑧⑨⑩*†‡" } == true)
    }

    /**
     * A bare "1" in the running text, linked to a place that links back to it. Opening its
     * paragraph it is the note's own number, and stays with the note.
     */
    private fun isPairedMarker(body: Element, a: Element): Boolean {
        val text = a.text().trim()
        if (a.id().isEmpty() || !NOTE_MARKER.matches(text) || a.closest("p, li")?.text().orEmpty().startsWith(text)) return false
        val note = body.getElementById(a.attr("href").drop(1)) ?: return false
        return note.select("a[href]").any { it.attr("href") == "#${a.id()}" }
    }

    private val NOTE_MARKER = Regex("[\\[［【(（]?\\s*(\\d{1,3}|[a-z]|[①-⑳]|\\*{1,3}|[†‡])\\s*[\\]］】)）]?")

    private val HEADINGS = setOf("h1", "h2", "h3", "h4", "h5", "h6")

    /**
     * What the markup contains but nobody should ever hear.
     *
     * Most of it sits inline, so leaving it in does not add a stray paragraph but lands
     * mid-sentence: a printed page number becomes "he turned around 123 and looked".
     * EPUB 3 spells these with `epub:type`, DPUB-ARIA with `role`; books carry either.
     * Written `[epub:type=…]` with the colon: Jsoup keeps the attribute name verbatim.
     *
     * Pictures go with their captions and tables with their cells: a listener cannot
     * see what they describe.
     */
    private val UNSPEAKABLE = listOf(
        "rt", "rp", "rtc",
        "nav",
        "[hidden]",
        "script", "style",
        "img", "svg", "figure", "figcaption", "table", "math",
        "[epub:type~=pagebreak]", "[role~=doc-pagebreak]",
        "[epub:type~=noteref]", "[role~=doc-noteref]",
        "[epub:type~=footnote]", "[epub:type~=endnote]", "[epub:type~=rearnote]",
        "[epub:type~=footnotes]", "[epub:type~=endnotes]", "[epub:type~=rearnotes]",
        "[role~=doc-footnote]", "[role~=doc-endnote]", "[role~=doc-endnotes]",
    ).joinToString(", ")

    /** Basic Latin through Latin Extended-B: the scripts that use inter-word spaces. */
    private val LATIN_RANGE = 0x0021..0x024F
}
