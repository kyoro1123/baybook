package com.example.readio.domain.model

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
    fun `a stored voice of the wrong language or an unknown one falls back`() {
        assertEquals(Speaker.DYLAN, Speaker.resolve("dylan", Language.ZH))
        assertEquals(Speaker.RYAN, Speaker.resolve("dylan", Language.EN))
        assertEquals(Speaker.VIVIAN, Speaker.resolve("my-clone", Language.ZH))
        assertEquals(Speaker.RYAN, Speaker.resolve("", Language.EN))
    }
}
