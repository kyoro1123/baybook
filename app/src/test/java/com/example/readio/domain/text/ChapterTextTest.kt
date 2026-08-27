package com.example.readio.domain.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChapterTextTest {

    private fun cjk(vararg paragraphs: String) = ChapterText.of(paragraphs.toList(), latin = false)
    private fun latin(vararg paragraphs: String) = ChapterText.of(paragraphs.toList(), latin = true)

    // ── Splitting ─────────────────────────────────────────────────────────────

    @Test
    fun `splits CJK at terminal punctuation`() {
        val text = cjk("你好。世界！真的吗？")
        assertEquals(listOf("你好。", "世界！", "真的吗？"), text.sentences())
    }

    @Test
    fun `keeps quoted dialogue whole`() {
        val text = cjk("「甲说。乙答。」丙接道。")
        assertEquals(listOf("「甲说。乙答。」丙接道。"), text.sentences())
    }

    @Test
    fun `keeps a closing quote with the sentence it ends`() {
        val text = cjk("他喊道：「快跑！」然后消失了。")
        assertEquals(listOf("他喊道：「快跑！」然后消失了。"), text.sentences())
    }

    @Test
    fun `paragraph break always ends a sentence`() {
        val text = cjk("第一段没有句号", "第二段也没有")
        assertEquals(listOf("第一段没有句号", "第二段也没有"), text.sentences())
    }

    @Test
    fun `splits Latin on period followed by a capital`() {
        val text = latin("He went home. She stayed.")
        assertEquals(listOf("He went home.", "She stayed."), text.sentences())
    }

    @Test
    fun `does not split inside an abbreviation`() {
        val text = latin("Dr. Smith went home. Mr. Jones stayed.")
        assertEquals(listOf("Dr. Smith went home.", "Mr. Jones stayed."), text.sentences())
    }

    @Test
    fun `does not split a period followed by lowercase`() {
        val text = latin("The U.S. government said no. Then it changed.")
        assertEquals(listOf("The U.S. government said no.", "Then it changed."), text.sentences())
    }

    @Test
    fun `caps a pathologically long sentence`() {
        val runOn = "字".repeat(ChapterText.HARD_CAP_CHARS * 2 + 50)
        val text = cjk(runOn)
        assertTrue("expected the run-on to be split", text.sentenceCount >= 3)
        for (i in 0 until text.sentenceCount) {
            val length = text.sentenceStarts[i + 1] - text.sentenceStarts[i]
            assertTrue("sentence $i is $length chars", length <= ChapterText.HARD_CAP_CHARS)
        }
    }

    @Test
    fun `empty input yields no sentences`() {
        val text = cjk("", "   ")
        assertEquals(0, text.sentenceCount)
        assertEquals(0, text.group(150).chunkCount)
    }

    // ── Invariants ────────────────────────────────────────────────────────────

    @Test
    fun `sentences are contiguous and cover the whole text`() {
        val text = cjk("你好。世界！", "第二段。还有一句。")
        assertEquals(0, text.sentenceStarts.first())
        assertEquals(text.text.length, text.sentenceStarts.last())
        assertEquals(text.text, text.span(0, text.sentenceCount))
        for (i in 0 until text.sentenceCount) {
            assertTrue(text.sentenceStarts[i] < text.sentenceStarts[i + 1])
        }
    }

    @Test
    fun `a chunk is exactly the concatenation of its sentences`() {
        val text = cjk("一。二。三。四。五。六。七。八。")
        val grouping = text.group(4)
        for (chunk in 0 until grouping.chunkCount) {
            val range = grouping.sentenceRange(chunk)
            val expected = (range).joinToString("") { text.span(it, it + 1) }
            assertEquals(expected, grouping.chunkText(chunk))
        }
    }

    // ── Grouping ──────────────────────────────────────────────────────────────

    @Test
    fun `grouping covers every sentence exactly once`() {
        val text = cjk("一二三。四五六。七八九。十。")
        val grouping = text.group(6)
        assertEquals(0, grouping.chunkStarts.first())
        assertEquals(text.sentenceCount, grouping.chunkStarts.last())
        var seen = 0
        for (chunk in 0 until grouping.chunkCount) {
            val range = grouping.sentenceRange(chunk)
            assertTrue("chunk $chunk is empty", !range.isEmpty())
            assertEquals(seen, range.first)
            seen = range.last + 1
        }
        assertEquals(text.sentenceCount, seen)
    }

    @Test
    fun `chunkOf agrees with sentenceRange for every sentence`() {
        val text = cjk("一。二。三。四。五。六。七。八。九。十。")
        val grouping = text.group(5)
        for (sentence in 0 until text.sentenceCount) {
            val chunk = grouping.chunkOf(sentence)
            assertTrue(
                "sentence $sentence not inside chunk $chunk",
                sentence in grouping.sentenceRange(chunk)
            )
        }
    }

    @Test
    fun `a sentence larger than the chunk size still gets its own chunk`() {
        val text = cjk("短。" + "长".repeat(80) + "。")
        val grouping = text.group(10)
        assertEquals(text.sentenceCount, grouping.chunkStarts.last())
        for (chunk in 0 until grouping.chunkCount) {
            assertTrue(!grouping.sentenceRange(chunk).isEmpty())
        }
    }

    @Test
    fun `regrouping never changes the sentences`() {
        val text = cjk("一。二。三。四。五。六。")
        val before = text.sentences()
        text.group(10)
        text.group(200)
        assertEquals(before, text.sentences())
    }

    @Test
    fun `Latin words weigh more than CJK characters`() {
        val chinese = cjk("一二三四五六七八九十。")
        val english = latin("one two three four five six seven eight nine ten.")
        // Same visible density budget should produce a comparable number of chunks.
        assertEquals(chinese.group(20).chunkCount, english.group(20).chunkCount)
    }

    // ── Highlighting ──────────────────────────────────────────────────────────

    @Test
    fun `highlight range selects exactly the spoken sentence inside its chunk`() {
        val text = cjk("第一句。第二句。第三句。第四句。")
        val grouping = text.group(100)
        for (sentence in 0 until text.sentenceCount) {
            val chunk = grouping.chunkOf(sentence)
            val body = grouping.chunkText(chunk)
            val range = grouping.highlightRange(sentence)
            assertEquals(
                text.span(sentence, sentence + 1),
                body.substring(range.first, range.last + 1)
            )
        }
    }
}
