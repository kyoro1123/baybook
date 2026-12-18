package com.example.readio.domain.model

import com.example.readio.ui.voice.voiceDetail
import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceTest {

    @Test
    fun `a book is offered only the voices of its own language`() {
        assertEquals(
            listOf(Speaker.SERENA, Speaker.VIVIAN, Speaker.UNCLE_FU, Speaker.DYLAN, Speaker.ERIC),
            Speaker.forLanguage(Language.ZH),
        )
        assertEquals(listOf(Speaker.RYAN, Speaker.AIDEN), Speaker.forLanguage(Language.EN))
    }

    @Test
    fun `a voice says what language and dialect it is for`() {
        assertEquals("北京话 · 清亮自然的北京青年男声", voiceDetail(Speaker.DYLAN))
        assertEquals("四川话（成都） · 活泼、略带沙哑的男声", voiceDetail(Speaker.ERIC))
    }

    @Test
    fun `a stored voice of the wrong language or an unknown one falls back`() {
        assertEquals(Speaker.DYLAN, Speaker.resolve("dylan", Language.ZH))
        assertEquals(Speaker.RYAN, Speaker.resolve("dylan", Language.EN))
        assertEquals(Speaker.VIVIAN, Speaker.resolve("my-clone", Language.ZH))
        assertEquals(Speaker.RYAN, Speaker.resolve("", Language.EN))
    }
}
