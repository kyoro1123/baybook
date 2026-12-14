package com.example.readio.data.translation

import com.example.readio.domain.error.Codes
import com.example.readio.domain.error.ReadioException
import com.example.readio.domain.model.Language
import com.example.readio.domain.translation.TranslationEngine
import com.example.readio.domain.translation.TranslationSource
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Routing, fallback and the session cache, with two fake engines. */
class SmartTranslatorTest {

    private class Fake(var answer: () -> String?) : TranslationEngine {
        var calls = 0
        override suspend fun translate(text: String, from: Language, to: Language): String? {
            calls++
            return answer()
        }
    }

    private val online = Fake { "online" }
    private val device = Fake { "device" }
    private var switchedOff = false
    private val translator = SmartTranslator(online, device) { switchedOff = true }

    @Test
    fun `online answers when it can`() = runBlocking {
        val result = translator.translate("a", Language.EN, Language.ZH)
        assertEquals("online", result.text)
        assertEquals(TranslationSource.ONLINE, result.source)
        assertEquals(0, device.calls)
    }

    @Test
    fun `a passing failure falls back without a word`() = runBlocking {
        online.answer = { null }
        val result = translator.translate("a", Language.EN, Language.ZH)
        assertEquals("device", result.text)
        assertEquals(TranslationSource.ON_DEVICE, result.source)
        assertNull(result.notice)
        assertFalse(switchedOff)
    }

    @Test
    fun `a standing failure switches online off and says so once`() = runBlocking {
        online.answer = { throw ReadioException(Codes.TRN_QUOTA) }
        val result = translator.translate("a", Language.EN, Language.ZH)
        assertEquals("device", result.text)
        assertEquals(Codes.TRN_QUOTA, result.notice)
        assertTrue(switchedOff)
    }

    @Test
    fun `the same paragraph twice costs one request`() = runBlocking {
        translator.translate("a", Language.EN, Language.ZH)
        val again = translator.translate("a", Language.EN, Language.ZH)
        assertEquals("online", again.text)
        assertEquals(1, online.calls)
    }

    @Test
    fun `a cached answer carries no stale notice`() = runBlocking {
        online.answer = { throw ReadioException(Codes.TRN_CREDENTIALS) }
        translator.translate("a", Language.EN, Language.ZH)
        assertNull(translator.translate("a", Language.EN, Language.ZH).notice)
    }

    @Test
    fun `direction is part of what is remembered`() = runBlocking {
        translator.translate("a", Language.EN, Language.ZH)
        translator.translate("a", Language.ZH, Language.EN)
        assertEquals(2, online.calls)
    }

    @Test
    fun `when nothing can translate the reader is told`() = runBlocking {
        online.answer = { null }
        device.answer = { null }
        val failure = runCatching { translator.translate("a", Language.EN, Language.ZH) }.exceptionOrNull()
        assertTrue(failure is ReadioException)
    }
}
