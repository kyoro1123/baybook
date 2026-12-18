package app.baybook.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceTest {

    @Test
    fun `a book is offered only the voices of its own language`() {
        assertEquals(
            listOf(Speaker.VIVIAN, Speaker.UNCLE_FU, Speaker.DYLAN, Speaker.ERIC),
            Speaker.forLanguage(Language.ZH),
        )
        assertEquals(listOf(Speaker.AIDEN), Speaker.forLanguage(Language.EN))
    }

    @Test
    fun `a stored voice of the wrong language or an unknown one falls back`() {
        assertEquals(Speaker.DYLAN, Speaker.resolve("dylan", Language.ZH))
        assertEquals(Speaker.AIDEN, Speaker.resolve("dylan", Language.EN))
        assertEquals(Speaker.VIVIAN, Speaker.resolve("my-clone", Language.ZH))
        assertEquals(Speaker.AIDEN, Speaker.resolve("", Language.EN))
    }

    @Test
    fun `a book that had a withheld voice falls back to the default`() {
        assertEquals(Speaker.AIDEN, Speaker.resolve("ryan", Language.EN))
        assertEquals(Speaker.VIVIAN, Speaker.resolve("serena", Language.ZH))
    }
}
