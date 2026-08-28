package com.example.readio.data.epub

import org.junit.Assert.assertEquals
import org.junit.Test

class EpubPathsTest {

    @Test
    fun `joins a plain href to its directory`() {
        assertEquals("OEBPS/Text/ch1.xhtml", EpubPaths.resolve("OEBPS", "Text/ch1.xhtml"))
    }

    @Test
    fun `works when the OPF sits at the archive root`() {
        assertEquals("ch1.xhtml", EpubPaths.resolve("", "ch1.xhtml"))
    }

    @Test
    fun `climbs out of the directory with dot dot`() {
        assertEquals("Text/ch1.xhtml", EpubPaths.resolve("OEBPS", "../Text/ch1.xhtml"))
        assertEquals("a/d.xhtml", EpubPaths.resolve("a/b/c", "../../d.xhtml"))
    }

    @Test
    fun `ignores single dot segments`() {
        assertEquals("OEBPS/ch1.xhtml", EpubPaths.resolve("OEBPS", "./ch1.xhtml"))
    }

    @Test
    fun `drops the fragment`() {
        assertEquals("OEBPS/ch1.xhtml", EpubPaths.resolve("OEBPS", "ch1.xhtml#section2"))
    }

    @Test
    fun `decodes a percent-escaped space`() {
        assertEquals("OEBPS/chapter 1.xhtml", EpubPaths.resolve("OEBPS", "chapter%201.xhtml"))
    }

    @Test
    fun `decodes multi-byte UTF-8 escapes`() {
        assertEquals("OEBPS/第一章.xhtml", EpubPaths.resolve("OEBPS", "%E7%AC%AC%E4%B8%80%E7%AB%A0.xhtml"))
    }

    @Test
    fun `leaves a plus sign alone`() {
        // URLDecoder would turn this into a space; in a path a plus is just a plus.
        assertEquals("OEBPS/a+b.xhtml", EpubPaths.resolve("OEBPS", "a+b.xhtml"))
    }

    @Test
    fun `leaves a stray percent alone rather than throwing`() {
        assertEquals("OEBPS/100%.xhtml", EpubPaths.resolve("OEBPS", "100%.xhtml"))
    }

    @Test
    fun `a toc href resolves against the toc document, not the package document`() {
        // The nav doc lives in Text/, so its "ch1.xhtml" is Text/ch1.xhtml — matching
        // by file name alone would confuse two chapters that share one.
        assertEquals("OEBPS/Text/ch1.xhtml", EpubPaths.resolve("OEBPS/Text", "ch1.xhtml#part2"))
    }
}
