package app.baybook.data.translation

import app.baybook.domain.model.Language
import org.junit.Assert.assertEquals
import org.junit.Test

class PromptTest {

    @Test
    fun `the prompts are the model card's own wording`() {
        assertEquals("将以下文本翻译为英语，注意只需要输出翻译后的结果，不要额外解释：\n\n你好。", prompt("你好。", Language.EN))
        assertEquals(
            "Translate the following text into Chinese. Note that you should only output the translated result " +
                "without any additional explanation:\n\nHello.",
            prompt("Hello.", Language.ZH),
        )
    }
}
