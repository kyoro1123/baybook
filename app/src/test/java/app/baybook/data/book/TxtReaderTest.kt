package app.baybook.data.book

import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.charset.Charset

class TxtReaderTest {

    private val chinese = "萧炎深吸一口气，望着测验魔石碑上面闪亮的五个大字，少年面无表情。"

    @Test
    fun `utf-8 with and without a byte order mark`() {
        assertEquals(chinese, TxtReader.decode(chinese.toByteArray()))
        assertEquals(chinese, TxtReader.decode(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + chinese.toByteArray()))
    }

    @Test
    fun `gbk, the usual encoding of Chinese txt files`() {
        assertEquals(chinese, TxtReader.decode(chinese.toByteArray(Charset.forName("GB18030"))))
    }

    @Test
    fun `big5, for traditional characters`() {
        val traditional = "蕭炎深吸一口氣，望著測驗魔石碑上面閃亮的五個大字，少年面無表情。"
        assertEquals(traditional, TxtReader.decode(traditional.toByteArray(Charset.forName("Big5"))))
    }

    @Test
    fun `utf-16 announces itself`() {
        assertEquals(chinese, TxtReader.decode(byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + chinese.toByteArray(Charsets.UTF_16LE)))
    }
}
