package com.example.readio.data.translation

import com.example.readio.domain.model.Language
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PromptTest {

    @Test
    fun `into english uses the chinese instruction and carries the text`() {
        val p = prompt("你好。", null, Language.EN)
        assertTrue(p.startsWith("将以下文本翻译为英语"))
        assertTrue(p.endsWith("你好。"))
    }

    @Test
    fun `background goes before the text and is marked as background`() {
        val p = prompt("Second.", "First.", Language.ZH)
        assertTrue(p.indexOf("First.") < p.indexOf("Second."))
        assertTrue(p.contains("[Context]"))
    }

    @Test
    fun `blank background is no background`() {
        assertFalse(prompt("你好。", "  ", Language.EN).contains("背景信息"))
    }
}
