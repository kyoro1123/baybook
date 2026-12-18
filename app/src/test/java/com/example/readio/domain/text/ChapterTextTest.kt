package com.example.readio.domain.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChapterTextTest {

    private fun text(vararg paragraphs: String) = ChapterText.of(paragraphs.toList())

    // ── Splitting ─────────────────────────────────────────────────────────────

    @Test
    fun `splits CJK at terminal punctuation`() {
        val text = text("你好。世界！真的吗？")
        assertEquals(listOf("你好。", "世界！", "真的吗？"), text.sentences())
    }

    @Test
    fun `keeps quoted dialogue whole`() {
        val text = text("「甲说。乙答。」丙接道。")
        assertEquals(listOf("「甲说。乙答。」丙接道。"), text.sentences())
    }

    @Test
    fun `keeps a closing quote with the sentence it ends`() {
        val text = text("他喊道：「快跑！」然后消失了。")
        assertEquals(listOf("他喊道：「快跑！」然后消失了。"), text.sentences())
    }

    @Test
    fun `paragraph break always ends a sentence`() {
        val text = text("第一段没有句号", "第二段也没有")
        assertEquals(listOf("第一段没有句号", "第二段也没有"), text.sentences())
    }

    @Test
    fun `splits Latin on period followed by a capital`() {
        val text = text("He went home. She stayed.")
        assertEquals(listOf("He went home.", "She stayed."), text.sentences())
    }

    @Test
    fun `does not split inside an abbreviation`() {
        val text = text("Dr. Smith went home. Mr. Jones stayed.")
        assertEquals(listOf("Dr. Smith went home.", "Mr. Jones stayed."), text.sentences())
    }

    @Test
    fun `does not split a period followed by lowercase`() {
        val text = text("The U.S. government said no. Then it changed.")
        assertEquals(listOf("The U.S. government said no.", "Then it changed."), text.sentences())
    }

    @Test
    fun `caps a pathologically long sentence`() {
        val runOn = "字".repeat(ChapterText.HARD_CAP_CHARS * 2 + 50)
        val text = text(runOn)
        assertTrue("expected the run-on to be split", text.sentenceCount >= 3)
        for (i in 0 until text.sentenceCount) {
            val length = text.sentenceStarts[i + 1] - text.sentenceStarts[i]
            assertTrue("sentence $i is $length chars", length <= ChapterText.HARD_CAP_CHARS)
        }
    }

    @Test
    fun `empty input yields no sentences`() {
        val text = text("", "   ")
        assertEquals(0, text.sentenceCount)
        assertEquals(0, text.group(150).chunkCount)
    }

    // ── Invariants ────────────────────────────────────────────────────────────

    @Test
    fun `sentences are contiguous and cover the whole text`() {
        val text = text("你好。世界！", "第二段。还有一句。")
        assertEquals(0, text.sentenceStarts.first())
        assertEquals(text.text.length, text.sentenceStarts.last())
        assertEquals(text.text, text.span(0, text.sentenceCount))
        for (i in 0 until text.sentenceCount) {
            assertTrue(text.sentenceStarts[i] < text.sentenceStarts[i + 1])
        }
    }

    @Test
    fun `a chunk is exactly the concatenation of its sentences`() {
        val text = text("一。二。三。四。五。六。七。八。")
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
        val text = text("一二三。四五六。七八九。十。")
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
        val text = text("一。二。三。四。五。六。七。八。九。十。")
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
        val text = text("短。" + "长".repeat(80) + "。")
        val grouping = text.group(10)
        assertEquals(text.sentenceCount, grouping.chunkStarts.last())
        for (chunk in 0 until grouping.chunkCount) {
            assertTrue(!grouping.sentenceRange(chunk).isEmpty())
        }
    }

    @Test
    fun `regrouping never changes the sentences`() {
        val text = text("一。二。三。四。五。六。")
        val before = text.sentences()
        text.group(10)
        text.group(200)
        assertEquals(before, text.sentences())
    }

    @Test
    fun `Latin words weigh more than CJK characters`() {
        val chinese = text("一二三四五六七八九十。")
        val english = text("one two three four five six seven eight nine ten.")
        // Same visible density budget should produce a comparable number of chunks.
        assertEquals(chinese.group(20).chunkCount, english.group(20).chunkCount)
    }

    @Test
    fun `a paragraph a little over the target stays whole`() {
        val text = text("一二三四五六七八九十。一二三四五六七八九十。一二三四五六七八九十。")
        // 33 units against a target of 25: under 1.6 times, so one block.
        assertEquals(1, text.group(25).chunkCount)
    }

    @Test
    fun `blocks never straddle a paragraph break`() {
        val text = text("一二三四五六七八。九十一二三四五六。", "七八九十一二三四。五六七八九十一二。")
        val grouping = text.group(20)
        assertEquals(2, grouping.chunkCount)
        assertEquals(0..1, grouping.sentenceRange(0))
        assertEquals(2..3, grouping.sentenceRange(1))
    }

    @Test
    fun `short paragraphs in a row are gathered up to the target`() {
        val lines = List(10) { "“好的。”" }
        val grouping = text(*lines.toTypedArray()).group(20)
        assertTrue(grouping.chunkCount in 2..4)
        // Never a sliver of one line at a time.
        for (chunk in 0 until grouping.chunkCount - 1) {
            assertTrue(grouping.sentenceRange(chunk).count() >= 2)
        }
    }

    @Test
    fun `a long paragraph is cut into nearly equal blocks`() {
        // Eleven sentences of ten units: greedily at 30 that is 30/30/30/20 with a
        // stub; balanced it is four blocks within one sentence of each other.
        val text = text(List(11) { "一二三四五六七八九。" }.joinToString(""))
        val grouping = text.group(30)
        assertEquals(4, grouping.chunkCount)
        val sizes = (0 until grouping.chunkCount).map { grouping.sentenceRange(it).count() }
        assertTrue(sizes.max() - sizes.min() <= 1)
    }

    // ── Highlighting ──────────────────────────────────────────────────────────

    @Test
    fun `highlight range selects exactly the spoken sentence inside its chunk`() {
        val text = text("第一句。第二句。第三句。第四句。")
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

    @Test
    fun `a tap anywhere inside a sentence finds that sentence`() {
        val text = text("第一句。第二句。第三句。第四句。")
        val grouping = text.group(100)
        for (sentence in 0 until text.sentenceCount) {
            val chunk = grouping.chunkOf(sentence)
            val range = grouping.highlightRange(sentence)
            assertEquals(sentence, grouping.sentenceAt(chunk, range.first))
            assertEquals(sentence, grouping.sentenceAt(chunk, range.last))
        }
        // The slack after the last line still belongs to the last sentence.
        val last = text.sentenceCount - 1
        assertEquals(last, grouping.sentenceAt(grouping.chunkOf(last), 10_000))
    }

    // ── No sentence is ever blank ─────────────────────────────────────────────

    @Test
    fun `a paragraph break does not become a sentence of its own`() {
        // It did, after every paragraph that ended in punctuation — which is most of
        // them — because the newline was left for the next sentence to start on. The
        // server refuses a blank sentence, so whole chapters failed to synthesise.
        assertEquals(listOf("Hello there.", "World again."), text("Hello there.", "World again.").sentences())
        assertEquals(listOf("你好。", "世界。"), text("你好。", "世界。").sentences())
    }

    @Test
    fun `no sentence is blank, whatever the paragraphs look like`() {
        // The invariant the server depends on, and the reason it belongs here rather
        // than at submission: dropping a blank sentence on the way out would shift
        // every sentence index out from under the durations that come back.
        val awkward = text(
            "A title",
            "Then prose. And more.",
            "Line one\n\nLine two",
            "…",
            "「你去哪？」他问。",
            "Dr. Smith went to the U.S. today.",
            "第一句。Second sentence.",
        )
        assertTrue(awkward.sentenceCount > 0)
        awkward.sentences().forEachIndexed { i, sentence ->
            assertTrue("sentence $i is blank", sentence.isNotBlank())
        }
    }

    @Test
    fun `sentences stay exactly contiguous once the newline is absorbed`() {
        // Absorbing it must not lose a character: the spans still have to tile the
        // whole chapter, or highlighting drifts away from the audio.
        val chapter = text("你好。", "世界。", "Third one.")
        assertEquals(chapter.text, chapter.span(0, chapter.sentenceCount))
    }

    // ── Chapters with nothing in them ─────────────────────────────────────────

    @Test
    fun `a chapter with nothing speakable is empty rather than broken`() {
        // A cover page or a section divider parses to this, and the reader asks it for
        // a chunk index and a highlight range before it checks whether it is empty.
        val blank = ChapterText.of(emptyList())
        val grouping = blank.group(150)
        assertEquals(0, blank.sentenceCount)
        assertTrue(grouping.isEmpty)
        assertEquals(0, grouping.chunkOf(0))
        assertEquals(IntRange.EMPTY, grouping.highlightRange(0))
        assertEquals("", grouping.chunkText(0))
        assertEquals(IntRange.EMPTY, grouping.sentenceRange(0))
    }

    @Test
    fun `a sentence past the end does not read off the array`() {
        val grouping = ChapterText.of(listOf("一句话。")).group(150)
        assertEquals(0, grouping.chunkOf(99))
        assertEquals(IntRange.EMPTY, grouping.highlightRange(99))
    }
}
