package app.baybook.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class VoiceTest {

    @Test
    fun `a book is offered only the voices of its own language`() {
        assertEquals(
            listOf(Speaker.ZH_MALE_1, Speaker.ZH_MALE_2, Speaker.ZH_FEMALE_1, Speaker.ZH_FEMALE_2),
            Speaker.forLanguage(Language.ZH),
        )
        assertEquals(
            listOf(Speaker.RUPERT, Speaker.WYATT, Speaker.IMOGEN, Speaker.SAVANNAH),
            Speaker.forLanguage(Language.EN),
        )
    }

    @Test
    fun `a stored voice of the wrong language or an unknown one falls back`() {
        assertEquals(Speaker.ZH_FEMALE_2, Speaker.resolve("zh_female_2", Language.ZH))
        assertEquals(Speaker.RUPERT, Speaker.resolve("zh_female_2", Language.EN))
        assertEquals(Speaker.ZH_MALE_1, Speaker.resolve("vivian", Language.ZH))
        assertEquals(Speaker.RUPERT, Speaker.resolve("", Language.EN))
    }

    @Test
    fun `every voice ships its embedding`() {
        // The engine reads assets/voices/<id>.npy; a missing one would fail only when picked.
        val dir = File("src/main/assets/voices")
        Speaker.entries.forEach { speaker ->
            assertEquals(speaker.id, 896L, File(dir, "${speaker.id}.npy").length())
        }
    }
}
