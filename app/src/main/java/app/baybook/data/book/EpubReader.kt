package app.baybook.data.book

import app.baybook.domain.book.Block
import app.baybook.domain.book.Cover
import app.baybook.domain.book.SourceBook
import app.baybook.domain.book.SourceChapter
import app.baybook.domain.error.AppException
import app.baybook.domain.error.ErrorCode
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser
import java.io.File
import java.util.zip.ZipFile

/**
 * Reads what the EPUB specification allows, and refuses what it does not.
 *
 * The line is deliberate: every shape the spec permits has to work, but a file that
 * breaks the spec gets a plain sentence rather than a parser that grows a special case
 * for it. Not supported on purpose: Media Overlays (they carry their own narration,
 * which is the opposite of this app), fixed-layout comics, and vertical/RTL text.
 */
object EpubReader {

    fun read(file: File): SourceBook =
        ZipFile(file).use { zip ->
            if (isProtected(zip)) throw AppException(ErrorCode.BOOK_DRM, file.name)
            val opfPath = rootFilePath(zip)
            readPackage(zip, opfPath, opfPath.substringBeforeLast('/', ""))
        }

    /**
     * `encryption.xml` also turns up in books that only obfuscate their embedded fonts —
     * common, and no obstacle to reading the text. Only something else encrypted is DRM.
     */
    private fun isProtected(zip: ZipFile): Boolean {
        val doc = parseXml(zip, ENCRYPTION_ENTRY) ?: return false
        val methods = doc.getElementsByTag("EncryptedData")
            .map { it.getElementsByTag("EncryptionMethod").firstOrNull()?.attr("Algorithm").orEmpty() }
        // Declared but unreadable, or encrypting nothing we can name: refuse rather than show noise.
        if (methods.isEmpty()) return doc.text().isNotBlank() || doc.children().any { it.childrenSize() > 0 }
        return methods.any { it !in FONT_OBFUSCATION }
    }

    private fun rootFilePath(zip: ZipFile): String {
        val doc = parseXml(zip, CONTAINER_ENTRY)
            ?: throw AppException(ErrorCode.BOOK_MALFORMED, "missing $CONTAINER_ENTRY")
        return doc.selectFirst("rootfile")?.attr("full-path")
            ?: throw AppException(ErrorCode.BOOK_MALFORMED, "no rootfile in container.xml")
    }

    private fun readPackage(zip: ZipFile, opfPath: String, opfDir: String): SourceBook {
        val opf = parseXml(zip, opfPath) ?: throw AppException(ErrorCode.BOOK_MALFORMED, "missing $opfPath")

        val manifest = opf.select("manifest > item").associate { it.attr("id") to it.attr("href") }
        val navHref = opf.selectFirst("manifest > item[properties~=nav]")?.attr("href")
            ?.let { EpubPaths.resolve(opfDir, it) }
        val spine = opf.select("spine > itemref")
            .filter { it.attr("linear") != "no" }
            .mapNotNull { it.attr("idref").takeIf(String::isNotEmpty) }

        val contents = navEntries(zip, navHref).ifEmpty { ncxEntries(zip, opf, opfDir) }.groupBy { it.path }
        val unspoken = landmarks(zip, navHref) + guide(opf, opfDir)

        val bookTitle = opf.selectFirst("metadata title")?.text().orEmpty()
        var part = bookTitle
        var untitled = 0
        val pages = spine.mapNotNull { idref ->
            val path = manifest[idref]?.let { EpubPaths.resolve(opfDir, it) } ?: return@mapNotNull null
            val doc = parseXhtml(zip, path)
            val body = doc?.body()
            val skip = path == navHref || path in unspoken || body?.let(::declaresUnspoken) == true
            // Only the list goes: the title of the book, or of a part, often stands above it.
            val list = body?.let(::contentsLinks).orEmpty()
            list.forEach { it.remove() }
            val entries = contents[path].orEmpty()
            val listed = body?.let { entries.associateBy { entry -> heading(it, entry) } }.orEmpty()
            val marks = mutableListOf<Mark>()
            val blocks = body?.let {
                HtmlBlocks.of(it) { heading, at ->
                    listed[heading]?.let { entry -> marks += Mark(entry, heading.tagName(), at) }
                }
            }.orEmpty()
            // A file holding several sections is named by its first entry, the chapter
            // heading, not by the last subsection listed under it.
            val title = entries.firstOrNull()?.title ?: blocks.firstOrNull()?.let(::openingTitle)
                // Named after where the contents say we are: a sentence of the story is no name.
                ?: if (skip || blocks.isEmpty()) "" else if (++untitled == 1) part else "$part · $untitled"
            entries.lastOrNull()?.takeIf { list.isEmpty() }?.let { it.part.ifEmpty { it.title } }?.takeIf { it != part }?.let {
                part = it
                untitled = 0
            }
            Page(SourceChapter(idref, title, blocks, skip, entries.firstOrNull()?.part.orEmpty()), marks)
        }
        if (pages.isEmpty()) throw AppException(ErrorCode.BOOK_MALFORMED, "empty spine")

        return SourceBook(
            title = bookTitle,
            author = opf.selectFirst("metadata creator")?.text()?.ifBlank { null },
            cover = cover(zip, opf, opfDir),
            chapters = chapters(pages),
        )
    }

    /** The first line, if it is a heading or stands like one: short, and not a sentence. */
    private fun openingTitle(first: Block): String? = first.text.take(TITLE_FALLBACK_CHARS).takeIf {
        first is Block.Heading || (first.text.length <= TITLE_FALLBACK_CHARS && (it.last().isLetterOrDigit() || it.last() in CLOSERS))
    }

    // ── Several chapters in one file ──────────────────────────────────────────

    /** A line of the table of contents, under [part] or at the top; [anchor] is the place inside the file, or empty. */
    private class Entry(val path: String, val anchor: String, val title: String, val part: String)

    /** A heading the table of contents lists, with [at] blocks of its file before it. */
    private class Mark(val entry: Entry, val level: String, val at: Int)

    private class Page(val chapter: SourceChapter, val marks: List<Mark>)

    private fun heading(body: Element, entry: Entry): Element? =
        if (entry.anchor.isEmpty()) body.selectFirst(HEADING)
        else body.getElementById(entry.anchor)?.let { it.closest(HEADING) ?: it.selectFirst(HEADING) }

    /**
     * Files are often cut by size (Project Gutenberg's are), a dozen chapters to each, and
     * the table of contents points inside them. It may list a chapter's sections too, so a
     * chapter is a listed heading of the highest level listed more than once: the title of
     * the book stands alone above it, sections below.
     */
    private fun chapters(pages: List<Page>): List<SourceChapter> {
        val level = pages.flatMap { it.marks }.groupingBy { it.level }.eachCount().filterValues { it > 1 }.keys.minOrNull()
            ?: return pages.map { it.chapter }
        return pages.flatMap { page ->
            val whole = page.chapter
            val out = mutableListOf<SourceChapter>()
            var from = 0
            var next = whole
            for (mark in page.marks.filter { it.level <= level }) {
                val before = whole.blocks.subList(from, mark.at)
                // "BOOK ONE" right above "CHAPTER I" is that chapter's title too.
                if (before.all { it is Block.Heading }) continue
                out += next.copy(blocks = before)
                from = mark.at
                next = whole.copy(id = "${whole.id}#${mark.entry.anchor}", title = mark.entry.title, part = mark.entry.part)
            }
            out + next.copy(blocks = whole.blocks.drop(from))
        }
    }

    // ── What the book says is not for reading aloud ───────────────────────────

    /** A page whose body or top section declares itself a table of contents, a copyright page, an index. */
    private fun declaresUnspoken(body: Element): Boolean {
        val types = (listOf(body) + body.children().take(1))
            .flatMap { it.attr("epub:type").split(' ') + it.attr("role").removePrefix("doc-").split(' ') }
        return types.any { it in UNSPOKEN_TYPES }
    }

    /** The links of a contents page made by hand: under its headings, next to nothing but links into the book. */
    private fun contentsLinks(body: Element): List<Element> {
        fun letters(text: String) = text.count(Char::isLetterOrDigit)
        val links = body.select("a[href]").filterNot { it.attr("href").startsWith("http", ignoreCase = true) }
        val words = letters(body.text()) - body.select(HEADING).sumOf { letters(it.text()) }
        return links.takeIf { it.size > 1 && it.sumOf { link -> letters(link.text()) } >= words * 0.8 }.orEmpty()
    }

    /** EPUB 3 landmarks: the nav document's own list of what each part of the book is. */
    private fun landmarks(zip: ZipFile, navPath: String?): Set<String> {
        navPath ?: return emptySet()
        val doc = parseXhtml(zip, navPath) ?: return emptySet()
        val dir = navPath.substringBeforeLast('/', "")
        return doc.select("nav[epub:type~=landmarks] a[href]")
            .filter { it.attr("epub:type").split(' ').any { t -> t in UNSPOKEN_TYPES } }
            .mapNotNull { wholeFile(dir, it.attr("href")) }
            .toSet()
    }

    /** EPUB 2's equivalent of landmarks. */
    private fun guide(opf: Document, opfDir: String): Set<String> =
        opf.select("guide > reference[href]")
            .filter { it.attr("type").lowercase() in UNSPOKEN_TYPES }
            .mapNotNull { wholeFile(opfDir, it.attr("href")) }
            .toSet()

    /** The file [href] names, unless it names a place inside one: "book.xhtml#notes" is not the whole book. */
    private fun wholeFile(dir: String, href: String): String? =
        if ('#' in href) null else EpubPaths.resolve(dir, href)

    // ── Cover ─────────────────────────────────────────────────────────────────

    /**
     * EPUB 3 marks the cover with `properties="cover-image"`; EPUB 2 points at it
     * through a `<meta name="cover">` naming a manifest id.
     */
    private fun cover(zip: ZipFile, opf: Document, opfDir: String): Cover? {
        val href = opf.selectFirst("manifest > item[properties~=cover-image]")?.attr("href")
            ?: opf.selectFirst("metadata > meta[name=cover]")?.attr("content")
                // Looked up by attribute rather than a CSS id selector: EPUB ids are XML
                // names and may contain a dot, which a selector would read as a class.
                ?.let { id -> opf.select("manifest > item").firstOrNull { it.attr("id") == id }?.attr("href") }
            ?: return null
        val entry = zip.getEntry(EpubPaths.resolve(opfDir, href)) ?: return null
        val bytes = zip.getInputStream(entry).use { it.readBytes() }
        if (bytes.isEmpty()) return null
        return Cover(bytes, href.substringAfterLast('.', "jpg").lowercase())
    }

    // ── Table of contents ─────────────────────────────────────────────────────

    /** EPUB 3 navigation document. */
    private fun navEntries(zip: ZipFile, navPath: String?): List<Entry> {
        navPath ?: return emptyList()
        val doc = parseXhtml(zip, navPath) ?: return emptyList()
        val navDir = navPath.substringBeforeLast('/', "")
        val toc = doc.selectFirst("nav[epub:type~=toc]") ?: doc.selectFirst("nav") ?: return emptyList()
        return toc.select("a[href]").mapNotNull {
            val above = it.closest("li")?.parent()?.closest("li")?.selectFirst("a, span")
            entry(navDir, it.attr("href"), it.text(), above?.text())
        }
    }

    /** EPUB 2 NCX, identified by its media type rather than its file extension. */
    private fun ncxEntries(zip: ZipFile, opf: Document, opfDir: String): List<Entry> {
        val href = opf.selectFirst("manifest > item[media-type=application/x-dtbncx+xml]")?.attr("href")
            ?: opf.select("manifest > item").firstOrNull { it.attr("href").endsWith(".ncx") }?.attr("href")
            ?: return emptyList()
        val ncxPath = EpubPaths.resolve(opfDir, href)
        val doc = parseXml(zip, ncxPath) ?: return emptyList()
        val ncxDir = ncxPath.substringBeforeLast('/', "")
        return doc.select("navPoint").mapNotNull { point ->
            entry(ncxDir, point.selectFirst("content")?.attr("src").orEmpty(), label(point).orEmpty(), point.parent()?.closest("navPoint")?.let(::label))
        }
    }

    private fun label(point: Element): String? = point.selectFirst("navLabel > text")?.text()

    /** Known by its whole path: two chapters in different folders may share a file name. */
    private fun entry(dir: String, href: String, title: String, part: String?): Entry? =
        if (title.isBlank()) null
        else Entry(EpubPaths.resolve(dir, href), EpubPaths.percentDecode(href.substringAfter('#', "")), title, part.orEmpty())

    /** Tags without their namespace prefix, which is each file's own choice: `item` or `opf:item`. */
    private fun parseXml(zip: ZipFile, entryPath: String): Document? {
        val entry = zip.getEntry(entryPath) ?: return null
        val doc = zip.getInputStream(entry).use { Jsoup.parse(it, null, "", Parser.xmlParser()) }
        doc.allElements.drop(1).filter { ':' in it.tagName() }.forEach { it.tagName(it.tagName().substringAfter(':')) }
        return doc
    }

    /**
     * Charset is left to Jsoup, which reads the BOM and the meta declaration — the
     * specification allows UTF-16 as well as UTF-8, and forcing UTF-8 turns such a book
     * into mojibake.
     *
     * XHTML may write an empty element as `<title/>`; read as HTML that tag stays open and
     * swallows the page, so those are closed first — byte for byte, whatever the charset.
     */
    private fun parseXhtml(zip: ZipFile, entryPath: String): Document? {
        val entry = zip.getEntry(entryPath) ?: return null
        val bytes = zip.getInputStream(entry).use { it.readBytes() }
        val closed = SELF_CLOSED.replace(String(bytes, Charsets.ISO_8859_1), "<$1$2></$1>").toByteArray(Charsets.ISO_8859_1)
        return Jsoup.parse(closed.inputStream(), null, "")
    }

    /** The tags whose content HTML reads as raw text up to the closing tag. */
    private val SELF_CLOSED = Regex("(?i)<(title|script|style|textarea|iframe|noscript|noframes)\\b([^<>]*)/>")

    /** `epub:type` / DPUB-ARIA values (and EPUB 2 guide types) naming parts no narrator reads. */
    private val UNSPOKEN_TYPES = setOf(
        "toc", "copyright-page", "index", "bibliography", "loi", "lot", "lov",
        "footnotes", "endnotes", "rearnotes", "notes", "glossary",
    )

    private val FONT_OBFUSCATION = setOf(
        "http://www.idpf.org/2008/embedding",
        "http://ns.adobe.com/pdf/enc#RC",
    )

    private const val HEADING = "h1, h2, h3, h4, h5, h6"
    private const val CONTAINER_ENTRY = "META-INF/container.xml"
    private const val ENCRYPTION_ENTRY = "META-INF/encryption.xml"
    private const val TITLE_FALLBACK_CHARS = 40
    private const val CLOSERS = "）)》」』】]"
}
