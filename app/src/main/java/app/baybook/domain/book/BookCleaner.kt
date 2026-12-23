package app.baybook.domain.book

/**
 * Turns a [SourceBook] into what an audiobook narrator would read, laid out for the reader.
 *
 * The yardstick is audiobook practice. Read: the title, front matter like dedications
 * and epigraphs, the text, chapter headings, verse with its line breaks. Not read:
 * copyright pages, tables of contents, indexes, page numbers, notes (marker and body
 * alike), images and captions, links, and the credits and watermarks that scanners and
 * websites stamp on a book. A scene break is a pause, not a symbol.
 *
 * Every rule here is general: it holds for a whole kind of book (anything from Project
 * Gutenberg, Chinese web fiction, books with circled-number notes), never for one site
 * or one author's habit. When a rule cannot tell, the text stays. A narrator reading one
 * stray line costs a second, while a sentence of the story gone missing breaks it.
 *
 * Pure and deterministic: the same book always cleans the same way, which is what lets
 * the sentence index stay a valid reading position. Any change to what this produces
 * must bump [app.baybook.domain.text.TextPipeline.VERSION].
 */
object BookCleaner {

    /** INLINE: the paragraph stayed, with something taken out of it. */
    enum class Reason { SECTION, GUTENBERG, CONTENTS, NOTE, CREDIT, AD, WATERMARK, IMAGE, LINK, INLINE, EMPTY }

    /** What was taken out and why: for the import report the tests print, never shown in the app. */
    data class Removal(val chapter: String, val reason: Reason, val text: String)

    data class CleanChapter(val id: String, val title: String, val paragraphs: List<String>)

    data class CleanBook(val chapters: List<CleanChapter>, val removed: List<Removal>)

    fun clean(book: SourceBook): CleanBook {
        val log = mutableListOf<Removal>()
        // Gutenberg first: its start marker may sit on a page that is skipped as a table of contents.
        var chapters = cutGutenberg(book.chapters, log).filter { chapter ->
            val skip = chapter.skip || SKIP_TITLE.matches(chapter.title.trim())
            if (skip) log += Removal(chapter.title, Reason.SECTION, chapter.title)
            !skip
        }
        chapters = chapters.map { it.copy(blocks = cleanChapter(it, log)) }
        chapters = dropWatermarks(chapters, log)
        chapters = chapters.map { it.copy(blocks = tidyBreaks(dedupeOpening(it.blocks))) }
        chapters = mergeAndDropEmpty(chapters, log)
        return CleanBook(
            chapters.map { c -> CleanChapter(c.id, withoutAside(c.title).ifBlank { c.title }, c.blocks.map { it.text }) },
            log,
        )
    }

    // ── Whole book ────────────────────────────────────────────────────────────

    /**
     * Project Gutenberg wraps every book in a licence, between two marker lines that are
     * part of its format. Without both markers nothing is cut: guessing where a licence
     * ends is how the first page of a story goes missing.
     */
    private fun cutGutenberg(chapters: List<SourceChapter>, log: MutableList<Removal>): List<SourceChapter> {
        val start = locate(chapters, GUTENBERG_START) ?: return chapters
        val end = locate(chapters, GUTENBERG_END) ?: return chapters
        if (end.first < start.first || (end.first == start.first && end.second <= start.second)) return chapters
        return chapters.mapIndexedNotNull { c, chapter ->
            val keep = chapter.blocks.filterIndexed { b, block ->
                val inside = (c > start.first || (c == start.first && b > start.second)) &&
                    (c < end.first || (c == end.first && b < end.second))
                if (!inside) log += Removal(chapter.title, Reason.GUTENBERG, block.text)
                inside
            }
            if (keep.isEmpty() && (c < start.first || c > end.first)) null else chapter.copy(blocks = keep)
        }
    }

    private fun locate(chapters: List<SourceChapter>, marker: Regex): Pair<Int, Int>? {
        chapters.forEachIndexed { c, chapter ->
            chapter.blocks.forEachIndexed { b, block -> if (marker.containsMatchIn(block.text)) return c to b }
        }
        return null
    }

    /**
     * A line a website stamps on the book shows up identically at the top or bottom of
     * chapter after chapter. Counted only at the edges of chapters, and only past a share
     * of the book, so that a line of the story that happens to recur ("He nodded.") is
     * never mistaken for one.
     */
    private fun dropWatermarks(chapters: List<SourceChapter>, log: MutableList<Removal>): List<SourceChapter> {
        val seen = HashMap<String, Int>()
        for (chapter in chapters) {
            edges(chapter.blocks).filter { it is Block.Para && it.text.length >= WATERMARK_MIN_CHARS && !opensSpeech(it.text) }
                .map { it.text }.toSet()
                .forEach { seen[it] = (seen[it] ?: 0) + 1 }
        }
        val threshold = maxOf(WATERMARK_MIN_CHAPTERS, chapters.size / 5)
        val marks = seen.filterValues { it >= threshold }.keys
        if (marks.isEmpty()) return chapters
        return chapters.map { chapter ->
            chapter.copy(blocks = chapter.blocks.filter { block ->
                val mark = block is Block.Para && block.text in marks
                if (mark) log += Removal(chapter.title, Reason.WATERMARK, block.text)
                !mark
            })
        }
    }

    private fun edges(blocks: List<Block>): List<Block> =
        if (blocks.size <= 2 * EDGE) blocks else blocks.take(EDGE) + blocks.takeLast(EDGE)

    /**
     * A chapter that cleaned down to nothing is dropped. One holding only a heading or
     * two — a part title page, "Volume One" — is no chapter of its own: its heading
     * opens the chapter after it, which is where a narrator would say it.
     */
    private fun mergeAndDropEmpty(chapters: List<SourceChapter>, log: MutableList<Removal>): List<SourceChapter> {
        val out = mutableListOf<SourceChapter>()
        var carried = emptyList<Block>()
        for (chapter in chapters) {
            val blocks = carried + chapter.blocks
            carried = emptyList()
            val empty = chapter.blocks.none { it !is Block.Break }
            when {
                blocks.none { it !is Block.Break } -> log += Removal(chapter.title, Reason.EMPTY, chapter.title)
                // An emptied page (illustrations only) passes a title it was carrying on.
                (empty || isTitlePage(chapter.blocks)) && chapter !== chapters.last() -> {
                    if (empty) log += Removal(chapter.title, Reason.EMPTY, chapter.title)
                    carried = blocks
                }
                else -> out += chapter.copy(blocks = blocks)
            }
        }
        if (carried.isNotEmpty() && out.isNotEmpty()) {
            out[out.lastIndex] = out.last().let { it.copy(blocks = it.blocks + carried) }
        }
        return out
    }

    private fun isTitlePage(blocks: List<Block>): Boolean {
        val words = blocks.filter { it !is Block.Break }
        return words.isNotEmpty() && words.size <= 2 &&
            words.all { it is Block.Heading || (it.text.length <= TITLE_MAX_CHARS && !endsSentence(it.text)) }
    }

    // ── One chapter ───────────────────────────────────────────────────────────

    private fun cleanChapter(chapter: SourceChapter, log: MutableList<Removal>): List<Block> {
        val name = chapter.title
        fun drop(reason: Reason, block: Block) {
            log += Removal(name, reason, block.text)
        }

        // Circled numbers in the running text mark notes; a paragraph opening with one
        // of those same numbers is the note itself.
        val markersInText = chapter.blocks
            .flatMap { block -> block.text.drop(1).filter { it in CIRCLED }.toList() }
            .toSet()

        val out = mutableListOf<Block>()
        var contents = false
        chapter.blocks.forEachIndexed { index, block ->
            if (block is Block.Break) {
                contents = false
                out += block
                return@forEachIndexed
            }
            val raw = block.text
            // An embedded table of contents: its heading, then the run of entry-like lines.
            if (CONTENTS_TITLE.matches(raw.trim())) {
                contents = true
                drop(Reason.CONTENTS, block)
                return@forEachIndexed
            }
            if (contents) {
                if (looksLikeTitle(raw) && raw.length <= CONTENTS_ENTRY_CHARS) {
                    drop(Reason.CONTENTS, block)
                    return@forEachIndexed
                }
                contents = false
            }
            if (raw.isNotEmpty() && raw[0] in CIRCLED && raw[0] in markersInText) {
                drop(Reason.NOTE, block)
                return@forEachIndexed
            }
            if (IMAGE_PLACEHOLDER.matches(raw.trim())) {
                drop(Reason.IMAGE, block)
                return@forEachIndexed
            }
            val said = withoutAside(raw)
            if (said.isBlank() && block is Block.Para) {
                drop(Reason.AD, block)
                return@forEachIndexed
            }
            if (index < CREDIT_WINDOW && raw.length <= CREDIT_MAX_CHARS && CREDIT.containsMatchIn(raw)) {
                drop(Reason.CREDIT, block)
                return@forEachIndexed
            }
            if (isSymbols(raw)) {
                out += Block.Break
                return@forEachIndexed
            }

            val text = stripInline(said.ifBlank { raw })
            if (text.isBlank() || isSymbols(text)) {
                drop(if (LINK.containsMatchIn(raw) || BARE_DOMAIN.containsMatchIn(raw)) Reason.LINK else Reason.INLINE, block)
                return@forEachIndexed
            }
            if (text != raw) log += Removal(name, Reason.INLINE, raw)
            out += when (block) {
                is Block.Heading -> Block.Heading(text)
                else -> Block.Para(text)
            }
        }
        return out
    }

    /** Links, bracketed notes and note markers, taken out of a line that otherwise stays. */
    internal fun stripInline(text: String): String {
        var t = text
        t = INLINE_NOTE.replace(t, "")
        t = LINK.replace(t, "")
        t = BARE_DOMAIN.replace(t, "")
        t = t.filterNot { it in CIRCLED }
        t = SCRIPT_CALL.replace(t, "")
        // What a removed link leaves behind: "轻小说文库()" reads as an open bracket.
        t = EMPTY_BRACKETS.replace(t, "")
        return t.replace(SPACE_RUN, " ").trim()
    }

    /** The heading often appears twice: once from the table of contents' markup, once typed into the page. */
    private fun dedupeOpening(blocks: List<Block>): List<Block> {
        if (blocks.size < 2) return blocks
        val a = blocks[0].text.filterNot(Char::isWhitespace)
        val b = blocks[1].text.filterNot(Char::isWhitespace)
        return if (a.isNotEmpty() && a == b) listOf(blocks[0]) + blocks.drop(2) else blocks
    }

    /**
     * An author's or site's aside: a vote request, a "to be continued at …". Tacked onto
     * a story paragraph or a chapter heading in brackets, only the bracket goes;
     * unbracketed, a short paragraph is all aside. Returns what is left to read.
     */
    fun withoutAside(raw: String): String {
        // A site's ad is a short line of its own; the same words in a long one are the
        // story's ("免费阅读我们订的报纸"). An author's note between chapters runs longer.
        val (aside, limit) = VOTE.find(raw)?.let { it to NOTE_MAX_CHARS }
            ?: AD.find(raw)?.let { it to AD_MAX_CHARS }
            ?: return raw
        // The bracket the aside stands in, not one that closed before it.
        var closed = 0
        val open = (aside.range.first downTo 0).firstOrNull { i ->
            if (raw[i] in ASIDE_CLOSERS) closed++
            raw[i] in ASIDE_OPENERS && closed-- == 0
        } ?: -1
        return when {
            open > 0 -> raw.substring(0, open).trimEnd()
            raw.length <= limit -> ""
            else -> raw
        }
    }

    /** One pause between scenes, and none at the very start or end of a chapter. */
    private fun tidyBreaks(blocks: List<Block>): List<Block> {
        val out = mutableListOf<Block>()
        for (block in blocks) {
            // A break opening a chapter, or right under its heading, separates nothing.
            if (block is Block.Break && (out.isEmpty() || out.last() !is Block.Para)) continue
            out += block
        }
        while (out.lastOrNull() is Block.Break) out.removeAt(out.lastIndex)
        return out
    }

    // ── Tests on a line ───────────────────────────────────────────────────────

    /** Nothing in it a voice could say: "◇", "* * *", "——", "……". */
    private fun isSymbols(text: String): Boolean = text.none { it.isLetterOrDigit() }

    /** Short and without the punctuation that ends a sentence: a heading or a list entry, not prose. */
    private fun looksLikeTitle(text: String): Boolean =
        text.length <= TITLE_MAX_CHARS &&
            // "CHAPTER I." is a heading for all its full stop.
            (text.length <= SHORT_TITLE_CHARS || !endsSentence(text))

    private fun endsSentence(text: String): Boolean = text.trimEnd().lastOrNull()?.let { it in SENTENCE_END } ?: false

    private fun opensSpeech(text: String): Boolean = text.firstOrNull()?.let { it in QUOTES } ?: false

    // ── Constants ─────────────────────────────────────────────────────────────

    /** Sections an audiobook never reads, recognised by the title the book gives them. */
    private val SKIP_TITLE = Regex(
        "(?i)(目录|目次|目　录|contents|table of contents|版权(信息|页|声明)?|copyright( page)?|" +
            "索引|index|参考文献|参考书目|bibliography|注释|endnotes|notes|" +
            "制作信息|出版信息|书籍信息|关于本书|关于本电子书|about this e-?book|" +
            "(内容|书籍|作品)?简介|内容提要|编辑推荐|" +
            "(also|other books|more books|books) by .*)"
    )
    private val CONTENTS_TITLE = Regex("(?i)(目录|目次|目　录|contents|table of contents)")

    private val GUTENBERG_START = Regex("(?i)\\*{3}\\s*START\\s+OF\\s+(THE|THIS)\\s+PROJECT\\s+GUTENBERG")
    private val GUTENBERG_END = Regex("(?i)\\*{3}\\s*END\\s+OF\\s+(THE|THIS)\\s+PROJECT\\s+GUTENBERG")

    private const val ASIDE_OPENERS = "（(【["
    private const val ASIDE_CLOSERS = "）)】]"

    private const val CIRCLED = "①②③④⑤⑥⑦⑧⑨⑩⑪⑫⑬⑭⑮⑯⑰⑱⑲⑳"

    /** "（注：……）", "（译者注：……）", "[Translator's note: …]". */
    private val INLINE_NOTE = Regex(
        "[（(]\\s*(?:译者?注|编者?注|作者注|原注|校注|注)\\s*[:：][^（）()]*(?:[（(][^（）()]*[）)][^（）()]*)*[）)]|" +
            "(?i)\\[\\s*(?:translator|editor|author)['’]?s?\\s+note\\s*:[^\\]]*]"
    )
    private val LINK = Regex("(?i)(?:https?://|www\\.)[^\\s，。、；！？）)」』\"'”]+")
    /** The ending in one case throughout: "He left.Me too" is a missing space. */
    private val BARE_DOMAIN = Regex(
        "(?<![A-Za-z0-9.-])[A-Za-z0-9-]+(?:\\.[A-Za-z0-9-]+)*\\." +
            "(?:com|net|org|cn|cc|info|io|me|tv|xyz|top|la|COM|NET|ORG|CN|CC)(?:/[^\\s，。]*)?(?![A-Za-z0-9])"
    )
    /** `readx();`: script calls scraped along with a web page's text. */
    private val SCRIPT_CALL = Regex("[A-Za-z_][\\w.]*\\(\\)\\s*;")
    private val EMPTY_BRACKETS = Regex("[（(【\\[]\\s*[）)】\\]]")
    private val SPACE_RUN = Regex(" {2,}")

    /** "[Illustration]", "插图", "第一卷 上 插图": where a picture was, which a listener cannot see. */
    private val IMAGE_PLACEHOLDER =
        Regex("(?i)\\[\\s*(illustration|image|picture|插图|插画|图片)[^\\]]*]|.{0,20}(插图|插画|彩页|彩插)|图片")

    /** Scanning and typing credits, which open the chapters of fan-made e-books. */
    private val CREDIT = Regex(
        "^(?:扫图|扫描|录入|图源|来源|出处|校对|校正|修图|翻译|制作|整理|排版|嵌字|购入|作者|转载|本书由)\\s*[:：&＆]|" +
            "转自|录入组|扫图组|汉化组|轻之国度"
    )

    /** The furniture of book websites, pasted in with the text. */
    private val AD = Regex(
        "(?i)全文阅读|在线阅读|最新章节|免费阅读|返回书目|按回车|加入书签|txt下载|手机阅读|手机用户请|请记住本书|" +
            "本书首发|首发地址|最快更新|一秒记住|未完待续"
    )

    /**
     * A web-fiction author asking for votes between chapters. "月票" alone is also a
     * monthly travel pass in the story, so it counts only with the asking around it.
     */
    private val VOTE = Regex(
        "推荐票|保底月票|[求喊].{0,6}(月票|收藏|订阅|票)|投.{0,4}月票|月票(支持|榜|距离|排名|的位置|又掉)|(拜求|恳求|求)票"
    )

    private const val SENTENCE_END = "。！？…!?.;；:：”」』\"'’"
    private const val QUOTES = "「『“‘\"'（("

    private const val TITLE_MAX_CHARS = 40
    private const val SHORT_TITLE_CHARS = 12
    private const val CONTENTS_ENTRY_CHARS = 60
    private const val CREDIT_WINDOW = 8
    private const val CREDIT_MAX_CHARS = 40
    private const val AD_MAX_CHARS = 60
    private const val NOTE_MAX_CHARS = 300
    private const val EDGE = 5
    private const val WATERMARK_MIN_CHARS = 8
    private const val WATERMARK_MIN_CHAPTERS = 3
}
