package app.baybook.data.translation

import app.baybook.domain.model.Language
import org.junit.Assert.assertEquals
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
    fun `background prompts are the model card's own wording`() {
        assertEquals(
            "【背景信息】\n上一段。\n\n请结合背景信息将以下文本翻译为英语。\n\n【待翻译文本】\n这一段。",
            prompt("这一段。", "上一段。", Language.EN),
        )
        assertEquals(
            "[Background Information]\nFirst.\n\nPlease translate the following text into Chinese, " +
                "taking the provided background information into consideration.\n\n[Source Text]\nSecond.",
            prompt("Second.", "First.", Language.ZH),
        )
    }

    @Test
    fun `blank background is no background`() {
        assertFalse(prompt("你好。", "  ", Language.EN).contains("背景信息"))
    }

    @Test
    fun `a translation of the paragraph alone is not an overrun, one with the background too is`() {
        val zh = "他推开门，屋里一片漆黑，只有窗外的路灯投进一点昏黄的光。"
        val en = "He pushed the door open. The room was pitch dark, save for a little dim yellow light " +
            "thrown in by the street lamp outside the window."
        val background = "That night the rain had not stopped for a moment, and the whole town lay quiet " +
            "under it, as if holding its breath while it waited for something it could not name."
        assertFalse(overruns(zh, en, Language.EN))
        assertTrue(overruns(zh, "$background $en", Language.EN))

        val source = "He pushed the door open. The room was pitch dark, save for a little dim yellow light " +
            "thrown in by the street lamp outside the window."
        assertFalse(overruns(source, zh, Language.ZH))
        assertTrue(overruns(source, "那天夜里雨一刻也没有停过，整座小镇都静静地伏在雨里，像是屏住了呼吸，等待着某种说不出名字的东西。$zh", Language.ZH))
    }
}
