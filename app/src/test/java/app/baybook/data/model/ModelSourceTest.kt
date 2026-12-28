package app.baybook.data.model

import org.junit.Assert.assertEquals
import org.junit.Test

class ModelSourceTest {
    @Test
    fun `each source points at the same file in its own layout`() {
        val codec = ModelFile.CODEC
        assertEquals(
            "https://modelscope.cn/models/Zyphra/ZONOS3-Mini/resolve/master/gguf/zac-keep2.gguf",
            ModelSource.MODELSCOPE.url(codec),
        )
        assertEquals(
            "https://huggingface.co/Zyphra/ZONOS3-Mini/resolve/${codec.revision}/gguf/zac-keep2.gguf",
            ModelSource.HUGGINGFACE.url(codec),
        )
        assertEquals(
            "https://hf-mirror.com/Zyphra/ZONOS3-Mini/resolve/${codec.revision}/gguf/zac-keep2.gguf",
            ModelSource.HF_MIRROR.url(codec),
        )
    }

    @Test
    fun `the translator lives under a different name on ModelScope`() {
        assertEquals(
            "https://modelscope.cn/models/Tencent-Hunyuan/Hy-MT3-1.8B-GGUF/resolve/master/Hy-MT3-1.8B-Q4_K_M.gguf",
            ModelSource.MODELSCOPE.url(ModelFile.TRANSLATOR),
        )
        assertEquals(
            "https://huggingface.co/tencent/Hy-MT3-1.8B-GGUF/resolve/02969629feae5b30a9c084179517a5de188f8862/Hy-MT3-1.8B-Q4_K_M.gguf",
            ModelSource.HUGGINGFACE.url(ModelFile.TRANSLATOR),
        )
    }
}
