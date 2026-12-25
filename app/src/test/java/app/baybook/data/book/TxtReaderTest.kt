package app.baybook.data.book

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
    fun `a damaged byte or a cut-off end does not change the encoding`() {
        for (charset in listOf(Charsets.UTF_8, Charset.forName("GB18030"))) {
            val bytes = chinese.repeat(20).toByteArray(charset)
            bytes[bytes.size / 2] = 0xFF.toByte()
            val text = TxtReader.decode(bytes.copyOf(bytes.size - 4))
            assertTrue(charset.name(), text.startsWith(chinese.repeat(9)))
        }
    }

    @Test
    fun `western text is not taken for Chinese`() {
        val french = "“Où est le café?” demanda-t-il. Après l’été, la fenêtre était fermée – déjà."
        assertEquals(french, TxtReader.decode(french.toByteArray(Charset.forName("windows-1252"))))
    }

    @Test
    fun `the title comes from the file's name`() {
        assertEquals("诡秘之主", BookFiles.titleFromName("《诡秘之主》作者：爱潜水的乌贼.txt"))
        assertEquals("Mr. Fox", BookFiles.titleFromName("Mr. Fox"))
        assertEquals("书香网 - 三体", BookFiles.titleFromName("书香网 - 三体.txt"))
        assertEquals("三体", BookFiles.titleFromName("三体 - 作者：刘慈欣.txt"))
        assertEquals("作者不详", BookFiles.titleFromName("作者不详.txt"))
    }

    @Test
    fun `utf-16 announces itself`() {
        assertEquals(chinese, TxtReader.decode(byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + chinese.toByteArray(Charsets.UTF_16LE)))
    }
}
