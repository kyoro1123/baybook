package app.baybook.data.book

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

        val titles = navTitles(zip, navHref).ifEmpty { ncxTitles(zip, opf, opfDir) }
        val unspoken = landmarks(zip, navHref) + guide(opf, opfDir)

        val chapters = spine.mapNotNull { idref ->
            val path = manifest[idref]?.let { EpubPaths.resolve(opfDir, it) } ?: return@mapNotNull null
            val doc = parseXhtml(zip, path)
            val body = doc?.body()
            val skip = path == navHref || path in unspoken || body?.let(::declaresUnspoken) == true
            val blocks = body?.let { HtmlBlocks.of(it) }.orEmpty()
            SourceChapter(
                id = idref,
                title = titles[path] ?: blocks.firstOrNull()?.text?.take(TITLE_FALLBACK_CHARS) ?: "",
                blocks = blocks,
                skip = skip,
            )
        }
        if (chapters.isEmpty()) throw AppException(ErrorCode.BOOK_MALFORMED, "empty spine")

        return SourceBook(
            title = opf.selectFirst("metadata title")?.text().orEmpty(),
            author = opf.selectFirst("metadata creator")?.text()?.ifBlank { null },
            cover = cover(zip, opf, opfDir),
            chapters = chapters,
        )
    }

    // ── What the book says is not for reading aloud ───────────────────────────

    /** A page whose body or top section declares itself a table of contents, a copyright page, an index. */
    private fun declaresUnspoken(body: Element): Boolean {
        val types = (listOf(body) + body.children().take(1))
            .flatMap { it.attr("epub:type").split(' ') + it.attr("role").removePrefix("doc-").split(' ') }
        return types.any { it in UNSPOKEN_TYPES }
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

    /** EPUB 3 navigation document. Titles are keyed by zip path: two chapters in different folders may share a file name. */
    private fun navTitles(zip: ZipFile, navPath: String?): Map<String, String> {
        navPath ?: return emptyMap()
        val doc = parseXhtml(zip, navPath) ?: return emptyMap()
        val navDir = navPath.substringBeforeLast('/', "")
        val toc = doc.selectFirst("nav[epub:type~=toc]") ?: doc.selectFirst("nav") ?: return emptyMap()
        // A file holding several sections is named by its first entry, the chapter
        // heading, not by the last subsection listed under it.
        val titles = LinkedHashMap<String, String>()
        toc.select("a[href]").forEach {
            if (it.text().isNotBlank()) titles.putIfAbsent(EpubPaths.resolve(navDir, it.attr("href")), it.text())
        }
        return titles
    }

    /** EPUB 2 NCX, identified by its media type rather than its file extension. */
    private fun ncxTitles(zip: ZipFile, opf: Document, opfDir: String): Map<String, String> {
        val href = opf.selectFirst("manifest > item[media-type=application/x-dtbncx+xml]")?.attr("href")
            ?: opf.select("manifest > item").firstOrNull { it.attr("href").endsWith(".ncx") }?.attr("href")
            ?: return emptyMap()
        val ncxPath = EpubPaths.resolve(opfDir, href)
        val doc = parseXml(zip, ncxPath) ?: return emptyMap()
        val ncxDir = ncxPath.substringBeforeLast('/', "")
        val titles = LinkedHashMap<String, String>()
        doc.select("navPoint").forEach { point ->
            val src = point.selectFirst("content")?.attr("src").orEmpty()
            val label = point.selectFirst("navLabel > text")?.text().orEmpty()
            if (label.isNotBlank()) titles.putIfAbsent(EpubPaths.resolve(ncxDir, src), label)
        }
        return titles
    }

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

    private const val CONTAINER_ENTRY = "META-INF/container.xml"
    private const val ENCRYPTION_ENTRY = "META-INF/encryption.xml"
    private const val TITLE_FALLBACK_CHARS = 40
}
