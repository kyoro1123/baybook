package app.baybook.data.book

import app.baybook.domain.book.Block
import app.baybook.domain.book.SourceBook
import app.baybook.domain.error.AppException
import app.baybook.domain.error.ErrorCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * What the parser is allowed to hand downstream.
 *
 * Every case here is a real shape found in published EPUBs, and most of them are
 * invisible in the markup's own terms: a page number and a footnote marker are just
 * inline elements, so nothing but the `epub:type` says they are not prose. Read
 * literally they land in the middle of a sentence, which is the difference between a
 * book and a book with numbers shouted into it.
 */
class EpubReaderTest {

    // ── Structure that must never be spoken ───────────────────────────────────

    @Test
    fun `a printed page number does not land in the middle of a sentence`() {
        val text = paragraphs("""<p>他转过身<span epub:type="pagebreak" title="123">123</span>看着窗外。</p>""")
        assertEquals(listOf("他转过身看着窗外。"), text)
    }

    @Test
    fun `a page number marked the DPUB-ARIA way goes too`() {
        // EPUB 3.3 books commonly carry the role instead of, or as well as, epub:type.
        val text = paragraphs("""<p>他转过身<span role="doc-pagebreak">123</span>看着窗外。</p>""")
        assertEquals(listOf("他转过身看着窗外。"), text)
    }

    @Test
    fun `a footnote marker is not read as a number`() {
        val text = paragraphs(
            """<p>正文<a epub:type="noteref" href="#fn1"><sup>1</sup></a>继续。</p>"""
        )
        assertEquals(listOf("正文继续。"), text)
    }

    @Test
    fun `a footnote body does not interrupt the narration`() {
        // A reading system shows it in a popup on demand. Read where it sits, it is a
        // digression spliced into the middle of the chapter.
        val text = paragraphs(
            """<p>第一段。</p>""" +
                """<aside epub:type="footnote" id="fn1"><p>注：某某考据。</p></aside>""" +
                """<p>第二段。</p>"""
        )
        assertEquals(listOf("第一段。", "第二段。"), text)
    }

    @Test
    fun `ruby readings are not spoken over the characters they gloss`() {
        val text = paragraphs(
            """<p><ruby>漢<rp>(</rp><rt>かん</rt><rp>)</rp><rtc>Han</rtc></ruby>字</p>"""
        )
        assertEquals(listOf("漢字"), text)
    }

    @Test
    fun `content the reading system hides is not spoken`() {
        val text = paragraphs("""<p>看得见。</p><p hidden="hidden">看不见。</p>""")
        assertEquals(listOf("看得见。"), text)
    }

    @Test
    fun `an embedded table of contents is not spoken`() {
        val text = paragraphs("""<nav epub:type="toc"><ol><li><a href="a.xhtml">第一章</a></li></ol></nav><p>正文。</p>""")
        assertEquals(listOf("正文。"), text)
    }

    // ── Paragraph boundaries ──────────────────────────────────────────────────

    @Test
    fun `block elements become separate paragraphs and a line break splits one`() {
        val text = paragraphs("""<p>一</p><div>二</div><blockquote>三</blockquote><p>四<br/>五</p>""")
        assertEquals(listOf("一", "二", "三", "四", "五"), text)
    }

    @Test
    fun `inline elements neither run latin words together nor pad CJK`() {
        assertEquals(listOf("two words here"), paragraphs("""<p>two <i>words</i> here</p>"""))
        assertEquals(listOf("强调的字"), paragraphs("""<p>强调<em>的</em>字</p>"""))
    }

    @Test
    fun `a paragraph holding only spacing is dropped`() {
        // How EPUBs write a blank line. Java does not agree with Python about whether
        // U+00A0 is whitespace, so this one has to be settled before the text leaves.
        val text = paragraphs("""<p>&#160;&#160;</p><p>&#8203;</p><p>正文。</p>""")
        assertEquals(listOf("正文。"), text)
    }

    @Test
    fun `a chapter with nothing readable in it yields nothing`() {
        assertTrue(paragraphs("""<div><span epub:type="pagebreak">7</span></div>""").isEmpty())
    }

    // ── Notes made without EPUB 3 markup ──────────────────────────────────────

    @Test
    fun `a superscript holding only a marker is a note reference`() {
        // The circled number is left for the cleaner, which uses it to find the note's body.
        assertEquals(
            listOf("社会。①然而。"),
            paragraphs("""<p>社会。<sup class="c5"><small><span>①</span></small></sup>然而<sup>[2]</sup>。</p>"""),
        )
    }

    @Test
    fun `a superscript with words in it stays`() {
        // A lone superscript digit is read as a note marker even where it is an exponent:
        // in books, notes are by far the commoner of the two.
        assertEquals(listOf("the 1st of May"), paragraphs("""<p>the 1<sup>st</sup> of May</p>"""))
    }

    @Test
    fun `a link into the book shaped like a marker is a note reference`() {
        assertEquals(listOf("正文继续。"), paragraphs("""<p>正文<a href="notes.xhtml#n3">[3]</a>继续。</p>"""))
    }

    // ── Structure kept for layout ─────────────────────────────────────────────

    @Test
    fun `headings and rules come through as such`() {
        val blocks = book(chapter("""<h1>第一章</h1><p>一。</p><hr/><p>二。</p>""")).chapters.single().blocks
        assertEquals(
            listOf(Block.Heading("第一章"), Block.Para("一。"), Block.Break, Block.Para("二。")),
            blocks,
        )
    }

    @Test
    fun `pictures tables and captions are not text`() {
        assertEquals(
            listOf("正文。"),
            paragraphs("""<figure><img src="a.jpg"/><figcaption>图一</figcaption></figure><table><tr><td>1</td></tr></table><p>正文。</p>"""),
        )
    }

    @Test
    fun `a page that declares itself a copyright page is marked to skip`() {
        val result = book(
            chapter("""<section epub:type="copyright-page"><p>版权所有。</p></section>"""),
            chapter("""<p>正文。</p>"""),
        )
        assertEquals(listOf(true, false), result.chapters.map { it.skip })
    }

    @Test
    fun `obfuscated fonts are not copy protection`() {
        val result = book(
            chapter("""<p>正文。</p>"""),
            extra = arrayOf("META-INF/encryption.xml" to OBFUSCATED_FONT),
        )
        assertEquals("正文。", result.chapters.single().blocks.single().text)
    }

    @Test
    fun `self-closed tags do not swallow the page`() {
        val page = """<html><head><title/><script src="a.js"/><style type="text/css"/></head>
            <body><p>他转过身<span epub:type="pagebreak" title="12"/>看着<a id="x"/>窗外。</p></body></html>"""
        assertEquals("他转过身看着窗外。", book(page).chapters.single().blocks.single().text)
    }

    @Test
    fun `words keep their space before a curly quote in markup`() {
        assertEquals(listOf("said, “hello” to"), paragraphs("""<p>said, <i>“hello”</i> to</p>"""))
    }

    @Test
    fun `a package written with namespace prefixes is the same package`() {
        val opf = opf(1).replace(Regex("<(/?)(package|metadata|manifest|item|spine|itemref)\\b"), "<$1opf:$2")
        val result = EpubReader.read(
            zip("META-INF/container.xml" to CONTAINER, "OEBPS/content.opf" to opf, "OEBPS/c0.xhtml" to chapter("<p>正文。</p>")),
        )
        assertEquals("书", result.title)
        assertEquals("正文。", result.chapters.single().blocks.single().text)
    }

    @Test
    fun `a guide pointing inside a file does not silence the whole of it`() {
        val opf = opf(1).replace("</spine>", """</spine><guide><reference type="toc" href="c0.xhtml#toc"/></guide>""")
        val result = EpubReader.read(
            zip("META-INF/container.xml" to CONTAINER, "OEBPS/content.opf" to opf, "OEBPS/c0.xhtml" to chapter("<p>正文。</p>")),
        )
        assertEquals(listOf(false), result.chapters.map { it.skip })
    }

    // ── Several chapters in one file ──────────────────────────────────────────

    @Test
    fun `a file holding several chapters is cut where the contents point at their headings`() {
        val result = listed(
            "c0.xhtml#t" to "Moby Dick", "c0.xhtml#a" to "One", "c0.xhtml#s" to "A section",
            "c0.xhtml#p" to "A paragraph", "c0.xhtml#b" to "Two", "c1.xhtml" to "Three",
            pages = arrayOf(
                """<h1 id="t">Moby Dick</h1><p>By H.</p><h2><a id="a"/>1</h2><p>a</p><h3 id="s">S</h3><p>s</p>
                   <p id="p">p</p><div id="b"><h2>2</h2><p>b</p></div>""",
                "<h2>3</h2><p>c</p>",
            ),
        )
        assertEquals(listOf("c0", "c0#a", "c0#b", "c1"), result.chapters.map { it.id })
        assertEquals(listOf("Moby Dick", "One", "Two", "Three"), result.chapters.map { it.title })
        assertEquals(listOf("1", "a", "S", "s", "p"), result.chapters[1].blocks.map { it.text })
    }

    @Test
    fun `the sections of a chapter stay in it, and a part's title stays with its first chapter`() {
        val result = listed(
            "c0.xhtml#p" to "Book One", "c0.xhtml#a" to "Chapter 1", "c1.xhtml#b" to "Chapter 2", "c1.xhtml#s" to "Section",
            pages = arrayOf("""<h1 id="p">I</h1><h1 id="a">1</h1><p>a</p>""", """<h1 id="b">2</h1><p>b</p><h2 id="s">S</h2><p>s</p>"""),
        )
        assertEquals(listOf("Book One", "Chapter 2"), result.chapters.map { it.title })
    }

    // ── Refusing what it cannot read ──────────────────────────────────────────

    @Test
    fun `a file nobody named is numbered after its place in the contents, not called by its first sentence`() {
        val book = listed(
            "c0.xhtml" to "第一部", "c3.xhtml" to "第二部",
            pages = arrayOf("<p>他走了。</p>", "<p>没有人说话，</p><p>一夜。</p>", "<h4>02</h4><p>天亮了。</p>", "<p>雪停了。</p>", "<p>“好。”她说。</p>"),
        )
        assertEquals(listOf("第一部", "第一部", "02", "第二部", "第二部"), book.chapters.map { it.title })
    }

    @Test
    fun `a page of links to the rest of the book is its contents, and only its title stays`() {
        val links = (1..3).joinToString("") { """<p><a href="c$it.xhtml">第${it}章 起风</a></p>""" }
        val book = book(chapter("<h2>沙丘</h2>$links"), chapter("<p>正文<a href=\"c0.xhtml#a\">在这里</a>开始。</p>"))
        assertEquals(listOf(listOf("沙丘"), listOf("正文在这里开始。")), book.chapters.map { c -> c.blocks.map { it.text } })
    }

    @Test
    fun `a note goes with its marker, in black brackets too`() {
        val marked = """<p>海森堡<a href="n.xhtml#z1"><sup>【14】</sup></a>之前的时光。</p>"""
        val note = """<p><a href="c0.xhtml#z1">【14】</a> 德国物理学家。</p>"""
        assertEquals(listOf("海森堡之前的时光。"), paragraphs(marked + note))
    }

    @Test
    fun `a picture standing in the spine is not text`() {
        val opf = opf(2).replace(Regex("""(<item [^>]*href="c1.xhtml"[^>]*?)media-type="[^"]*\""""), "$1media-type=\"image/png\"")
        assertTrue("image/png" in opf)
        val book = EpubReader.read(
            zip("META-INF/container.xml" to CONTAINER, "OEBPS/content.opf" to opf, "OEBPS/c0.xhtml" to chapter("<p>雪停了。</p>"), "OEBPS/c1.xhtml" to "PNG noise")
        )
        assertEquals(1, book.chapters.size)
    }

    @Test
    fun `a chapter knows the volume the contents file it under`() {
        val nav = """<nav epub:type="toc"><ol><li><a href="c0.xhtml">第一卷</a><ol><li><a href="c1.xhtml">1</a></li></ol></li></ol></nav>"""
        val opf = opf(2).replace("</manifest>", """<item id="nav" href="nav.xhtml" properties="nav"/></manifest>""")
        val book = EpubReader.read(
            zip(
                "META-INF/container.xml" to CONTAINER, "OEBPS/content.opf" to opf, "OEBPS/nav.xhtml" to chapter(nav),
                "OEBPS/c0.xhtml" to chapter("<h1>第一卷</h1>"), "OEBPS/c1.xhtml" to chapter("<p>雪停了。</p>"),
            )
        )
        assertEquals(listOf("第一卷" to "", "1" to "第一卷"), book.chapters.map { it.title to it.part })
    }

    @Test
    fun `a bare number linked to a note that links back is a note reference`() {
        val body = """<p>每位貝尼<a id="b1" href="#f1">1</a>女修，見第<a id="x" href="#top">3</a>章。</p>""" +
            """<p id="f1" epub:type="footnote"><a href="#b1">1</a> 良好。</p><p id="top">完。</p>"""
        assertEquals(listOf("每位貝尼女修，見第3章。", "完。"), paragraphs(body))
    }

    @Test
    fun `an encrypted book is refused by name rather than parsed into nonsense`() {
        val epub = zip(
            "META-INF/container.xml" to CONTAINER,
            "META-INF/encryption.xml" to ENCRYPTED_TEXT,
        )
        try {
            EpubReader.read(epub)
            fail("expected a DRM refusal")
        } catch (e: AppException) {
            assertEquals(ErrorCode.BOOK_DRM, e.code)
        }
    }

    @Test
    fun `a damaged file is malformed, not a crash`() {
        val broken = listOf(
            File.createTempFile("baybook-test", ".mobi").apply {
                deleteOnExit()
                writeBytes(ByteArray(200) { -1 }.also { "BOOKMOBI".toByteArray().copyInto(it, 60) })
            },
        )
        for (file in broken) {
            try {
                BookFiles.read(file, "x.mobi")
                fail("expected a malformed refusal")
            } catch (e: AppException) {
                assertEquals(ErrorCode.BOOK_MALFORMED, e.code)
            }
        }
    }

    @Test
    fun `a book with no container is refused as malformed`() {
        try {
            EpubReader.read(zip("OEBPS/chapter.xhtml" to "<html/>"))
            fail("expected a malformed refusal")
        } catch (e: AppException) {
            assertEquals(ErrorCode.BOOK_MALFORMED, e.code)
        }
    }

    // ── Building a book to read ───────────────────────────────────────────────

    private fun paragraphs(body: String): List<String> =
        book(chapter(body)).chapters.single().blocks.map { it.text }

    private fun book(vararg chapters: String, extra: Array<Pair<String, String>> = emptyArray()) = EpubReader.read(
        zip(
            "META-INF/container.xml" to CONTAINER,
            "OEBPS/content.opf" to opf(chapters.size),
            *chapters.mapIndexed { i, c -> "OEBPS/c$i.xhtml" to c }.toTypedArray(),
            *extra,
        )
    )

    /** A book whose table of contents has the given [entries], place to title. */
    private fun listed(vararg entries: Pair<String, String>, pages: Array<String>): SourceBook {
        val opf = opf(pages.size).replace("</manifest>", """<item id="nav" href="nav.xhtml" properties="nav"/></manifest>""")
        val nav = entries.joinToString("", """<nav epub:type="toc"><ol>""", "</ol></nav>") { (href, title) ->
            """<li><a href="$href">$title</a></li>"""
        }
        return EpubReader.read(
            zip(
                "META-INF/container.xml" to CONTAINER, "OEBPS/content.opf" to opf, "OEBPS/nav.xhtml" to chapter(nav),
                *pages.mapIndexed { i, page -> "OEBPS/c$i.xhtml" to chapter(page) }.toTypedArray(),
            )
        )
    }

    private fun opf(n: Int) = """<?xml version="1.0"?>
        <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
          <metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:title>书</dc:title></metadata>
          <manifest>${(0 until n).joinToString("") { """<item id="c$it" href="c$it.xhtml" media-type="application/xhtml+xml"/>""" }}</manifest>
          <spine>${(0 until n).joinToString("") { """<itemref idref="c$it"/>""" }}</spine>
        </package>"""

    private fun chapter(body: String) =
        """<?xml version="1.0" encoding="utf-8"?>
           <html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">
           <head><title>t</title></head><body>$body</body></html>"""

    private fun zip(vararg entries: Pair<String, String>): File =
        File.createTempFile("baybook-test", ".epub").apply {
            deleteOnExit()
            ZipOutputStream(outputStream()).use { out ->
                entries.forEach { (path, content) ->
                    out.putNextEntry(ZipEntry(path))
                    out.write(content.toByteArray())
                    out.closeEntry()
                }
            }
        }

    private companion object {
        const val OBFUSCATED_FONT = """<encryption xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
            <EncryptedData xmlns="http://www.w3.org/2001/04/xmlenc#">
              <EncryptionMethod Algorithm="http://www.idpf.org/2008/embedding"/>
              <CipherData><CipherReference URI="OEBPS/font.otf"/></CipherData>
            </EncryptedData></encryption>"""
        const val ENCRYPTED_TEXT = """<encryption xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
            <EncryptedData xmlns="http://www.w3.org/2001/04/xmlenc#">
              <EncryptionMethod Algorithm="http://www.w3.org/2001/04/xmlenc#aes128-cbc"/>
              <CipherData><CipherReference URI="OEBPS/c0.xhtml"/></CipherData>
            </EncryptedData></encryption>"""
        const val CONTAINER = """<?xml version="1.0"?>
            <container xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
              <rootfiles><rootfile full-path="OEBPS/content.opf"/></rootfiles>
            </container>"""
    }
}
