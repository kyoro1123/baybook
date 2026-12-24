package app.baybook.domain.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChapterTextTest {

    private fun text(vararg paragraphs: String) = ChapterText.of(paragraphs.toList())

    private fun ChapterText.sentences() = List(sentenceCount) { sentence(it) }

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
    fun `straight quotation marks keep what is said with who said it`() {
        assertEquals(listOf("\"Stop! Wait.\" he said.", "Nobody did."), text("\"Stop! Wait.\" he said. Nobody did.").sentences())
        // One left open does not reach into the next paragraph.
        assertEquals(3, text("\"And then.", "He left. She stayed.").sentenceCount)
    }

    @Test
    fun `an apostrophe does not close a quotation`() {
        assertEquals(1, text("“I couldn’t go. He wouldn’t either,” she said.").sentenceCount)
        assertEquals(listOf("‘I couldn’t go. He did,’ she said.", "‘Oh.’"), text("‘I couldn’t go. He did,’ she said. ‘Oh.’").sentences())
    }

    @Test
    fun `a mark in the middle of a sentence does not end it`() {
        listOf("Oh! what fun it is.", "I… don’t know.", "Wait... what?", "那个……我想回家。", "Capt. Nemo came.", "圆周率是3.14左右。")
            .forEach { assertEquals(listOf(it), text(it).sentences()) }
        assertEquals(listOf("Really?!", "Yes."), text("Really?! Yes.").sentences())
        assertEquals(listOf("真的!", "他来了……"), text("真的!他来了……").sentences())
        assertEquals(listOf("He stopped…", "Then he ran."), text("He stopped… Then he ran.").sentences())
    }

    @Test
    fun `a long exchange in one paragraph is cut between speakers`() {
        val grouping = text("“Will you come with me to the river, and stay there until it is quite dark?” ".repeat(12)).group()
        for (chunk in 0 until grouping.chunkCount) assertTrue(grouping.chunkText(chunk).startsWith("“Will"))
    }

    @Test(timeout = 5_000)
    fun `a chapter that is one paragraph still opens at once`() {
        val prose = text("这是一句普通的话，后面还有。".repeat(40_000))
        val grouping = prose.group()
        assertEquals(prose.sentenceCount, grouping.chunkStarts.last())
        // Nor does one with no punctuation at all, and no character is cut in half.
        val run = text("字𠮷".repeat(100_000))
        assertTrue(run.sentenceStarts.dropLast(1).none { run.text[it].isLowSurrogate() })
    }

    @Test
    fun `caps a pathologically long sentence`() {
        val runOn = "字".repeat(ChapterText.SENTENCE_CAP * 2 + 50)
        val text = text(runOn)
        assertTrue("expected the run-on to be split", text.sentenceCount >= 3)
        for (i in 0 until text.sentenceCount) {
            val size = ChapterText.units(text.text, text.sentenceStarts[i], text.sentenceStarts[i + 1])
            assertTrue("sentence $i is $size units", size <= ChapterText.SENTENCE_CAP)
        }
    }

    @Test
    fun `a long quotation is cut at its own full stops, never inside a sentence`() {
        val gryphon = "“The reason is,” said the Gryphon, “that they would go with the lobsters to the dance. " +
            "So they got thrown out to sea. So they had to fall a long way. So they got their tails fast in " +
            "their mouths. So they couldn’t get them out again. That’s all.”"
        for (book in listOf(text(gryphon), text("“An opening with no end", gryphon), text("“" + "他们之间有一种极其庞大的关系网。".repeat(14) + "”他说。"))) {
            val grouping = book.group()
            for (chunk in 0 until grouping.chunkCount) {
                val said = grouping.chunkText(chunk).trim()
                assertTrue(said, said.last() in ".。”d")
            }
        }
    }

    @Test
    fun `one long sentence keeps a chunk to itself`() {
        val long = "He walked along the river, " + "and on, ".repeat(20) + "and then he slept."
        val text = text("It was late. $long " + "He woke again at dawn. ".repeat(12).trim())
        val grouping = text.group()
        assertEquals(1, (0 until grouping.chunkCount).count { "He walked along the river" in grouping.chunkText(it) })
        assertTrue((0 until grouping.chunkCount).any { grouping.chunkText(it).contains(long) })
    }

    @Test
    fun `a sentence too long for the screen is cut after a clause mark`() {
        val clause = "这一句话写得很长很长很长很长很长，"
        val text = text(clause.repeat(20) + "终于完了。")
        assertTrue(text.sentenceCount >= 2)
        assertEquals(text.text, text.span(0, text.sentenceCount))
        for (i in 0 until text.sentenceCount - 1) assertTrue(text.sentence(i).endsWith("，"))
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

    @Test
    fun `a chunk that ends a paragraph keeps the break, one inside a paragraph does not`() {
        // The voice gives a chunk that opens a paragraph a paragraph's pause (ChapterPlayback).
        val text = text("一。二。三。四。", "五。六。")
        val grouping = text.group(2)
        val ends = (0 until grouping.chunkCount).map { grouping.chunkText(it).endsWith('\n') }
        val last = grouping.chunkOf(3)
        assertTrue(ends[last])
        assertTrue((0 until last).none { ends[it] })
        assertTrue(!ends[grouping.chunkCount - 1])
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

    // ── Bounds: every chunk speakable, every chunk on one screen ─────────────

    private fun sizes(text: ChapterText, grouping: Grouping) = (0 until grouping.chunkCount).map {
        val range = grouping.sentenceRange(it)
        ChapterText.units(text.text, text.sentenceStarts[range.first], text.sentenceStarts[range.last + 1])
    }

    @Test
    fun `a short paragraph between two long ones joins a neighbour`() {
        // The case that made the voice echo "observer": one line alone between two
        // paragraphs too big to gather it.
        val long = "这是一个相当长的段落用来占满一整块的位置。".repeat(6)
        val text = text(long, "他是旁观者。", long)
        val grouping = text.group()
        assertEquals(2, grouping.chunkCount)
        sizes(text, grouping).forEach { assertTrue("$it units", it >= 40) }
    }

    @Test
    fun `a short paragraph too big to fold in shares a block out evenly`() {
        val long = "一二三四五六七八九。".repeat(15)
        val text = text(long, "一二三四五六七八九十一二三四五六七八九。", long)
        val sizes = sizes(text, text.group())
        sizes.forEach { assertTrue("$it units in $sizes", it in 40..160) }
    }

    @Test
    fun `no chunk is too short to speak or too long for the screen`() {
        val text = text(
            "第一章",
            "他来了。",
            "“好。”",
            "这是一个相当长的段落，用来占满一整块的位置，后面还有更多的字。".repeat(9),
            "He was an observer.",
            "It was a long walk home, and the night was cold. " .repeat(12).trim(),
            "完。",
        )
        val sizes = sizes(text, text.group())
        sizes.forEach { assertTrue("$it units in $sizes", it in 40..160) }
    }

    @Test
    fun `a chapter shorter than the minimum is still one chunk`() {
        val grouping = text("第一章").group()
        assertEquals(1, grouping.chunkCount)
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
        // whole chapter, or a chunk loses text.
        val chapter = text("你好。", "世界。", "Third one.")
        assertEquals(chapter.text, chapter.span(0, chapter.sentenceCount))
    }

    // ── Chapters with nothing in them ─────────────────────────────────────────

    @Test
    fun `a chapter with nothing speakable is empty rather than broken`() {
        // A cover page or a section divider parses to this, and the reader asks it for
        // a chunk index before it checks whether it is empty.
        val blank = ChapterText.of(emptyList())
        val grouping = blank.group(150)
        assertEquals(0, blank.sentenceCount)
        assertTrue(grouping.isEmpty)
        assertEquals(0, grouping.chunkOf(0))
        assertEquals("", grouping.chunkText(0))
        assertEquals(IntRange.EMPTY, grouping.sentenceRange(0))
    }

    @Test
    fun `a sentence past the end does not read off the array`() {
        val grouping = ChapterText.of(listOf("一句话。")).group(150)
        assertEquals(0, grouping.chunkOf(99))
        assertEquals(0, grouping.firstSentenceOf(99))
    }
}
