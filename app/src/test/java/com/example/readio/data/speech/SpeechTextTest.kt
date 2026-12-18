package com.example.readio.data.speech

import com.example.readio.domain.model.Language
import com.example.readio.domain.model.Speaker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechTextTest {

    @Test
    fun `a request survives the trip through its uri`() {
        val request = SpeechRequest("他说：“A&B = 100%?” 然后走了。", Speaker.VIVIAN, Language.ZH)
        assertEquals(request, SpeechRequest.fromUri(request.toUri()))
    }

    @Test
    fun `foreign or broken uris are not requests`() {
        assertNull(SpeechRequest.fromUri("https://example.com/a.mp3"))
        assertNull(SpeechRequest.fromUri("speech://s?v=nobody&l=zh&t=x"))
        assertNull(SpeechRequest.fromUri("speech://s?v=serena&l=zh"))
    }

    @Test
    fun `the key and seed depend on voice, language and text and nothing else`() {
        val a = SpeechRequest("你好。", Speaker.SERENA, Language.ZH)
        assertEquals(a.key, SpeechRequest("你好。", Speaker.SERENA, Language.ZH).key)
        assertEquals(a.seed, SpeechRequest("你好。", Speaker.SERENA, Language.ZH).seed)
        assertNotEquals(a.key, a.copy(speaker = Speaker.VIVIAN).key)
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
        val text = clause.repeat(8) + "最后结束。"
        val pieces = speechPieces(text)
        assertTrue(pieces.size > 1)
        assertEquals(text, pieces.joinToString(""))
        pieces.dropLast(1).forEach { assertTrue(it.endsWith("，")) }
        pieces.forEach { assertTrue(units(it) <= 80) }
    }

    @Test
    fun `units weigh a latin word like four characters`() {
        assertEquals(3, units("你好吗？"))
        assertEquals(8, units("hello world"))
        assertEquals(6, units("我爱 Kotlin"))
    }

    @Test
    fun `a runaway is cut to seconds, ordinary speech is never cut`() {
        // "（1779）" once ran to 40 s; one frame is 80 ms.
        assertTrue(maxFrames("（1779）") * 0.08 < 5)
        // A full piece read slowly, at about three characters a second, still fits.
        val piece = "这".repeat(80)
        assertTrue(maxFrames(piece) * 0.08 > 80 / 3.0)
    }

    @Test
    fun `cleaning drops what only the eye reads`() {
        assertEquals("他说你好。", cleanForTts("他说：“你好。”".replace("：", "")))
        assertEquals("见网站。", cleanForTts("见 https://example.com/x?y=1 网站。"))
        assertEquals("真的吗？", cleanForTts("真的吗？？？"))
    }

    @Test
    fun `correlation tells identical, unrelated and silent apart`() {
        val wave = ShortArray(2400) { (8000 * kotlin.math.sin(it / 7.0)).toInt().toShort() }
        assertEquals(1.0, correlation(wave, wave.copyOf()), 1e-9)
        val noise = java.util.Random(1).let { r -> ShortArray(2400) { r.nextInt(16000).minus(8000).toShort() } }
        assertTrue(correlation(wave, noise) < 0.2)
        assertEquals(0.0, correlation(wave, ShortArray(2400)), 0.0)
    }
}
