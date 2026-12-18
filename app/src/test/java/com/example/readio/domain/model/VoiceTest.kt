package com.example.readio.domain.model

import com.example.readio.ui.voice.voiceDetail
import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceTest {

    @Test
    fun `every voice is offered for every book, native ones first`() {
        val zh = Speaker.forLanguage(Language.ZH)
        assertEquals(Speaker.entries.toSet(), zh.toSet())
        assertEquals(Language.ZH, zh.first().native)
        assertEquals(Language.EN, Speaker.forLanguage(Language.EN).first().native)
    }

    @Test
    fun `a voice says what language and dialect it is for`() {
        assertEquals("北京话 · 清亮自然的北京青年男声", voiceDetail(Speaker.DYLAN, Language.ZH))
        assertEquals("日语 · 俏皮的年轻女声 · 读中文带口音", voiceDetail(Speaker.ONO_ANNA, Language.ZH))
    }

    @Test
    fun `a stored voice from any language survives, an unknown one falls back`() {
        assertEquals(Speaker.DYLAN, Speaker.resolve("dylan", Language.EN))
        assertEquals(Speaker.VIVIAN, Speaker.resolve("my-clone", Language.ZH))
        assertEquals(Speaker.RYAN, Speaker.resolve("", Language.EN))
    }
}
