package app.baybook.data.speech

import app.baybook.domain.model.Language
import app.baybook.domain.model.Speaker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechTextTest {

    @Test
    fun `a request survives the trip through its uri`() {
        val request = SpeechRequest("他说：“A&B = 100%?” 然后走了。", Speaker.ZH_FEMALE_1, Language.ZH)
        assertEquals(request, SpeechRequest.fromUri(request.toUri()))
        val opening = request.copy(opensParagraph = true)
        assertEquals(opening, SpeechRequest.fromUri(opening.toUri()))
        assertNotEquals(request.key, opening.key)
        val shelved = request.copy(shelf = shelfOf("book", "book_text/第1章.html#a&b"))
        assertEquals(shelved, SpeechRequest.fromUri(shelved.toUri()))
        // Where it is from is no part of what it sounds like.
        assertEquals(request.key, shelved.key)
    }

    @Test
    fun `foreign or broken uris are not requests`() {
        assertNull(SpeechRequest.fromUri("https://example.com/a.mp3"))
        assertNull(SpeechRequest.fromUri("speech://s?v=nobody&l=zh&t=x"))
        assertNull(SpeechRequest.fromUri("speech://s?v=zh_male_1&l=zh"))
    }

    @Test
    fun `the key and seed depend on voice, language and text and nothing else`() {
        val a = SpeechRequest("你好。", Speaker.ZH_MALE_1, Language.ZH)
        assertEquals(a.key, SpeechRequest("你好。", Speaker.ZH_MALE_1, Language.ZH).key)
        assertEquals(a.seed, SpeechRequest("你好。", Speaker.ZH_MALE_1, Language.ZH).seed)
        assertNotEquals(a.key, a.copy(speaker = Speaker.ZH_FEMALE_1).key)
        assertNotEquals(a.key, a.copy(text = "你好！").key)
        assertTrue(a.seed >= 0)
    }

    @Test
    fun `short sentences are spoken whole`() {
        assertEquals(listOf("今天天气很好，我们去公园吧。"), speechPieces("今天天气很好，我们去公园吧。"))
    }

    @Test
    fun `long sentences split at clause marks and lose nothing`() {
        val clause = "这是一个相当长的分句用来测试切分逻辑是否正常工作，"
        val text = clause.repeat(14) + "最后结束。"
        val pieces = speechPieces(text)
        assertTrue(pieces.size > 1)
        assertEquals(text, pieces.joinToString(""))
        pieces.dropLast(1).forEach { assertTrue(it.endsWith("，")) }
        pieces.forEach { assertTrue(units(it) <= 160) }
    }

    @Test
    fun `a short last piece rides with the one before`() {
        val clause = "这是一个相当长的分句用来测试切分逻辑是否正常工作，"
        val text = clause.repeat(7) + "完了。"
        val pieces = speechPieces(text)
        assertEquals(text, pieces.joinToString(""))
        pieces.forEach { assertTrue("$it", units(it) >= 40) }
    }

    @Test
    fun `a paragraph ending without punctuation still gets a pause`() {
        assertEquals("第一章。他来了。", cleanForTts("第一章\n他来了。"))
        assertEquals("Chapter One. He came.", cleanForTts("Chapter One\nHe came."))
        assertEquals("他走了。她来了。", cleanForTts("他走了。\n她来了。"))
        assertEquals("第一章。", cleanForTts("第一章"))
    }

    @Test
    fun `units weigh a latin word like four characters`() {
        assertEquals(3, units("你好吗？"))
        assertEquals(8, units("hello world"))
        assertEquals(6, units("我爱 Kotlin"))
    }

    @Test
    fun `a runaway is cut to seconds, ordinary speech is never cut`() {
        // "（1779）" once ran to 40 s; the model makes 15 frames a second.
        assertTrue(maxFrames("（1779）") / 15.0 < 5)
        // A full piece read slowly, at about three characters a second, still fits.
        val piece = "这".repeat(160)
        assertTrue(maxFrames(piece) / 15.0 > 160 / 3.0)
    }

    @Test
    fun `punctuation reaches the voice as the book has it`() {
        // Dashes, ellipses, quotes and brackets are where the model pauses or changes voice.
        assertEquals("他说——我不去……", cleanForTts("他说——我不去……"))
        assertEquals("他说：“你好。”（笑）", cleanForTts("他说：“你好。”（笑）"))
        assertEquals("真的吗？？？", cleanForTts("真的吗？？？"))
        assertEquals("\"Well—\" she said.", cleanForTts("\"Well—\" she said."))
    }

    @Test
    fun `layout spaces go next to Chinese, word spaces stay`() {
        assertEquals("押花。——大概。", cleanForTts("押花。 ——大概。"))
        assertEquals("他说……好。", cleanForTts("他说 …… 好。"))
        assertEquals("“Yes,” she said. “No.”", cleanForTts("“Yes,” she said. “No.”"))
        assertEquals("a — b.", cleanForTts("a — b."))
    }

    @Test
    fun `a link is not words`() {
        assertEquals("见网站。", cleanForTts("见 https://example.com/x?y=1 网站。"))
    }

    /** Passages of these lengths; a minus marks one that goes on with a paragraph. */
    private fun chapter(vararg lengths: Int) = lengths.map {
        SpeechRequest("字".repeat(kotlin.math.abs(it)), Speaker.ZH_FEMALE_1, Language.ZH, opensParagraph = it >= 0)
    }

    @Test
    fun `passages are said together up to two minutes or so`() {
        assertEquals(3, chapter(100, 100, 100, 100, 100).takeFrom(0).size)
        assertEquals(5, chapter(60, 60, 60, 60, 60, 60, 60).takeFrom(1).size)
        // To the end of the chapter, and one that is too long already by itself.
        assertEquals(2, chapter(100, 100, 100).takeFrom(1).size)
        assertEquals(1, chapter(400, 100).takeFrom(0).size)
        // English words take less time than what they count for.
        val english = List(12) { SpeechRequest("word ".repeat(25), Speaker.RUPERT, Language.EN, opensParagraph = true) }
        assertEquals(10, english.takeFrom(0).size)
    }

    @Test
    fun `they part at a paragraph if one is not far back`() {
        assertEquals(2, chapter(100, -100, 100, -100, -100).takeFrom(0).size)
        // One this early would leave too little; one long paragraph is parted where it must be.
        assertEquals(3, chapter(100, 100, -100, -100, -100).takeFrom(0).size)
        assertEquals(3, chapter(100, -100, -100, -100).takeFrom(0).size)
    }

    @Test
    fun `a passage with nothing to say stands alone`() {
        val passages = chapter(60, 60, 0, 60)
        assertEquals(2, passages.takeFrom(0).size)
        assertEquals(1, passages.takeFrom(2).size)
    }
}
