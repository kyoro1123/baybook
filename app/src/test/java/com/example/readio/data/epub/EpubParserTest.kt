package com.example.readio.data.epub

import com.example.readio.domain.error.Codes
import com.example.readio.domain.error.ReadioException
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
class EpubParserTest {

    private val parser = EpubParser()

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

    // ── Refusing what it cannot read ──────────────────────────────────────────

    @Test
    fun `an encrypted book is refused by name rather than parsed into nonsense`() {
        val epub = zip(
            "META-INF/container.xml" to CONTAINER,
            "META-INF/encryption.xml" to "<encryption/>",
        )
        try {
            parser.parseBookMetadata(epub)
            fail("expected a DRM refusal")
        } catch (e: ReadioException) {
            assertEquals(Codes.EPUB_DRM, e.code)
        }
    }

    @Test
    fun `a book with no container is refused as malformed`() {
        try {
            parser.parseBookMetadata(zip("OEBPS/chapter.xhtml" to "<html/>"))
            fail("expected a malformed refusal")
        } catch (e: ReadioException) {
            assertEquals(Codes.EPUB_MALFORMED, e.code)
        }
    }

    // ── Building a book to read ───────────────────────────────────────────────

    private fun paragraphs(body: String): List<String> =
        parser.parseChapterTexts(zip(CHAPTER_PATH to chapter(body)), CHAPTER_PATH)

    private fun chapter(body: String) =
        """<?xml version="1.0" encoding="utf-8"?>
           <html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">
           <head><title>t</title></head><body>$body</body></html>"""

    private fun zip(vararg entries: Pair<String, String>): File =
        File.createTempFile("readio-test", ".epub").apply {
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
        const val CHAPTER_PATH = "OEBPS/chapter.xhtml"
        const val CONTAINER = """<?xml version="1.0"?>
            <container xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
              <rootfiles><rootfile full-path="OEBPS/content.opf"/></rootfiles>
            </container>"""
    }
}
