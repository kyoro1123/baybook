package app.baybook.data.epub

import app.baybook.domain.error.Codes
import app.baybook.domain.error.AppException
import app.baybook.domain.service.TextNormalizer
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import org.jsoup.parser.Parser
import org.jsoup.select.NodeVisitor
import java.io.File
import java.util.zip.ZipFile
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Reads what the EPUB specification allows, and refuses what it does not.
 *
 * The line is deliberate: every shape the spec permits has to work, but a file that
 * breaks the spec gets a plain sentence rather than a parser that grows a special case
 * for it. Not supported on purpose: Media Overlays (they carry their own narration,
 * which is the opposite of this app), fixed-layout comics, and vertical/RTL text.
 */
@Singleton
class EpubParser @Inject constructor() {

    data class BookMetadata(
        val title: String,
        val author: String?,
        val language: String?,
        val chapters: List<ChapterMeta>,
        val cover: Cover?,
    )

    data class Cover(val bytes: ByteArray, val extension: String)

    data class ChapterMeta(
        val id: String,
        val title: String,
        val hrefInZip: String,
        val indexInBook: Int,
    )

    /** Metadata, chapter titles and the cover, in one pass over the archive. */
    fun parseBookMetadata(epubFile: File): BookMetadata =
        ZipFile(epubFile).use { zip ->
            if (zip.getEntry(ENCRYPTION_ENTRY) != null) {
                throw AppException(Codes.EPUB_DRM, epubFile.name)
            }
            val opfPath = rootFilePath(zip)
            parseOpf(zip, opfPath, opfPath.substringBeforeLast('/', ""))
        }

    fun parseChapterTexts(epubFile: File, hrefInZip: String): List<String> =
        ZipFile(epubFile).use { zip -> readParagraphs(zip, hrefInZip) }

    /**
     * Every chapter in one pass over the archive.
     *
     * Opening the zip re-reads its central directory, so asking chapter by chapter costs
     * that once per chapter — five hundred times for a long book, at import, for text
     * that is all being read anyway.
     */
    fun parseAllChapterTexts(epubFile: File, hrefs: List<String>): List<List<String>> =
        ZipFile(epubFile).use { zip ->
            hrefs.map { runCatching { readParagraphs(zip, it) }.getOrDefault(emptyList()) }
        }

    // ── Chapter text ──────────────────────────────────────────────────────────

    private fun readParagraphs(zip: ZipFile, hrefInZip: String): List<String> {
        val document = parseXhtml(zip, hrefInZip) ?: return emptyList()
        document.select(UNSPEAKABLE).remove()
        val body = document.body() ?: return emptyList()
        return textBlocks(body)
            .map { TextNormalizer.normalize(it) }
            .filter { it.isNotBlank() }
    }

    /**
     * Walks the document once, flushing the accumulated text at every block boundary.
     *
     * Which tags are block-level comes from Jsoup's own tag table rather than a list
     * maintained here — that table follows the HTML specification and already covers
     * `table`, `figure`, `details` and everything else an EPUB might use. Only `<br>`
     * needs saying explicitly: it is inline by nature but breaks the line visually.
     */
    private fun textBlocks(body: Element): List<String> {
        val blocks = mutableListOf<String>()
        val current = StringBuilder()

        fun flush() {
            val text = current.toString().trim()
            if (text.isNotBlank()) blocks += text
            current.clear()
        }

        body.traverse(object : NodeVisitor {
            override fun head(node: Node, depth: Int) {
                when {
                    node is TextNode -> {
                        val text = node.text().trimStart(' ', ' ', '\t')
                        if (text.isBlank()) return
                        // Two Latin fragments joined across an inline element would
                        // otherwise run together as "wordsfrom".
                        if (current.isNotEmpty() &&
                            current.last().code in LATIN_RANGE &&
                            text.first().code in LATIN_RANGE
                        ) current.append(' ')
                        current.append(text.trimEnd())
                    }

                    node is Element && node.breaksLine() -> flush()
                }
            }

            override fun tail(node: Node, depth: Int) {
                if (node is Element && node.breaksLine()) flush()
            }
        })
        flush()
        return blocks
    }

    private fun Element.breaksLine(): Boolean = isBlock || tagName() == "br"

    /** The first readable line, used when the table of contents has no title. */
    private fun firstLine(zip: ZipFile, hrefInZip: String): String? =
        readParagraphs(zip, hrefInZip).firstOrNull()?.take(TITLE_FALLBACK_CHARS)

    // ── Package document ──────────────────────────────────────────────────────

    private fun rootFilePath(zip: ZipFile): String {
        val entry = zip.getEntry(CONTAINER_ENTRY)
            ?: throw AppException(Codes.EPUB_MALFORMED, "missing $CONTAINER_ENTRY")
        val doc = zip.getInputStream(entry).use { Jsoup.parse(it, null, "", Parser.xmlParser()) }
        return doc.selectFirst("rootfile")?.attr("full-path")
            ?: throw AppException(Codes.EPUB_MALFORMED, "no rootfile in container.xml")
    }

    private fun parseOpf(zip: ZipFile, opfPath: String, opfDir: String): BookMetadata {
        val entry = zip.getEntry(opfPath)
            ?: throw AppException(Codes.EPUB_MALFORMED, "missing $opfPath")
        val opf = zip.getInputStream(entry).use { Jsoup.parse(it, null, "", Parser.xmlParser()) }

        val manifest = opf.select("manifest > item")
            .associate { it.attr("id") to it.attr("href") }

        val spine = opf.select("spine > itemref")
            .filter { it.attr("linear") != "no" }
            .mapNotNull { it.attr("idref").takeIf(String::isNotEmpty) }

        val titles = navTitles(zip, opf, opfDir).ifEmpty { ncxTitles(zip, opf, opfDir) }

        val chapters = spine.mapIndexedNotNull { index, idref ->
            val href = manifest[idref] ?: return@mapIndexedNotNull null
            val hrefInZip = EpubPaths.resolve(opfDir, href)
            val title = titles[hrefInZip]
                ?: firstLine(zip, hrefInZip)
                // Empty, not a made-up name: the screen names it in the reader's language.
                ?: ""
            ChapterMeta(idref, title, hrefInZip, index)
        }

        return BookMetadata(
            title = opf.getElementsByTag("dc:title").first()?.text()?.ifBlank { null } ?: "",
            author = opf.getElementsByTag("dc:creator").first()?.text()?.ifBlank { null },
            language = opf.getElementsByTag("dc:language").first()?.text()?.ifBlank { null },
            chapters = chapters,
            cover = cover(zip, opf, opfDir),
        )
    }

    /**
     * EPUB 3 marks the cover with `properties="cover-image"`; EPUB 2 points at it
     * through a `<meta name="cover">` naming a manifest id.
     */
    private fun cover(zip: ZipFile, opf: Document, opfDir: String): Cover? {
        val href = opf.selectFirst("manifest > item[properties~=cover-image]")?.attr("href")
            // Looked up by attribute rather than a CSS id selector: EPUB ids are XML
            // names and may contain a dot, which a selector would read as a class.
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

    /** EPUB 3 navigation document: the manifest item carrying `properties="nav"`. */
    private fun navTitles(zip: ZipFile, opf: Document, opfDir: String): Map<String, String> {
        // Titles are keyed by the zip path they resolve to, not by file name: two
        // chapters in different directories may well share one.
        val href = opf.selectFirst("manifest > item[properties~=nav]")?.attr("href")
            ?: return emptyMap()
        val navPath = EpubPaths.resolve(opfDir, href)
        val doc = parseXhtml(zip, navPath) ?: return emptyMap()
        val navDir = navPath.substringBeforeLast('/', "")
        val toc = doc.selectFirst("nav[epub:type~=toc]") ?: doc.selectFirst("nav") ?: return emptyMap()
        return toc.select("a[href]")
            .associate { EpubPaths.resolve(navDir, it.attr("href")) to it.text() }
            .filterValues { it.isNotBlank() }
    }

    /** EPUB 2 NCX, identified by its media type rather than its file extension. */
    private fun ncxTitles(zip: ZipFile, opf: Document, opfDir: String): Map<String, String> {
        val href = opf.selectFirst("manifest > item[media-type=application/x-dtbncx+xml]")?.attr("href")
            ?: opf.select("manifest > item").firstOrNull { it.attr("href").endsWith(".ncx") }?.attr("href")
            ?: return emptyMap()
        val ncxPath = EpubPaths.resolve(opfDir, href)
        val entry = zip.getEntry(ncxPath) ?: return emptyMap()
        val ncxDir = ncxPath.substringBeforeLast('/', "")
        val doc = zip.getInputStream(entry).use { Jsoup.parse(it, null, "", Parser.xmlParser()) }
        return doc.select("navPoint").associate { point ->
            val src = point.selectFirst("content")?.attr("src").orEmpty()
            EpubPaths.resolve(ncxDir, src) to (point.selectFirst("navLabel > text")?.text().orEmpty())
        }.filterValues { it.isNotBlank() }
    }

    // ── Shared ────────────────────────────────────────────────────────────────

    /**
     * Charset is left to Jsoup, which reads the BOM and the meta declaration — the
     * specification allows UTF-16 as well as UTF-8, and forcing UTF-8 turns such a book
     * into mojibake.
     */
    private fun parseXhtml(zip: ZipFile, entryPath: String): Document? {
        val entry = zip.getEntry(entryPath) ?: return null
        return zip.getInputStream(entry).use { Jsoup.parse(it, null, "") }
    }

    private companion object {
        /**
         * What the markup contains but nobody should ever hear.
         *
         * All of it is structure rather than prose, and most of it sits inline, so
         * leaving it in does not add a stray paragraph — it lands in the middle of a
         * sentence. A printed page number becomes "he turned around 123 and looked";
         * a footnote marker becomes a bare "1". Both are the classic way an EPUB read
         * aloud stops sounding like a book.
         *
         * EPUB 3 spells these with `epub:type` and DPUB-ARIA says the same thing with
         * `role`; books in the wild carry either, and newer ones carry both.
         *
         * Written `[epub:type=…]`, with the colon: Jsoup keeps the attribute name
         * verbatim, and its `ns|attr` form addresses element namespaces instead — it
         * parses happily here and matches nothing at all.
         *
         * Footnote bodies go too. A reading system shows them in a popup on demand,
         * not in the flow, so reading them where they sit interrupts the narration
         * with a digression the author put at the bottom of the page.
         */
        val UNSPEAKABLE = listOf(
            // Ruby readings, printed above the characters they gloss.
            "rt", "rp", "rtc",
            // An embedded table of contents.
            "nav",
            // The reading system does not show it; we should not say it.
            "[hidden]",
            // Print page numbers.
            "[epub:type~=pagebreak]", "[role~=doc-pagebreak]",
            // The superscript marker, not the note it points at.
            "[epub:type~=noteref]", "[role~=doc-noteref]",
            // The note itself, which belongs in a popup rather than in the narration.
            "aside[epub:type~=footnote]", "aside[epub:type~=endnote]",
            "aside[epub:type~=rearnote]",
            "aside[role~=doc-footnote]", "aside[role~=doc-endnote]",
        ).joinToString(", ")

        const val CONTAINER_ENTRY = "META-INF/container.xml"
        const val ENCRYPTION_ENTRY = "META-INF/encryption.xml"
        const val TITLE_FALLBACK_CHARS = 40

        /** Basic Latin through Latin Extended-B: the scripts that use inter-word spaces. */
        val LATIN_RANGE = 0x0021..0x024F
    }
}
