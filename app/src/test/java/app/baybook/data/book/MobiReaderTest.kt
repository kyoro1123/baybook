package app.baybook.data.book

import org.junit.Assert.assertEquals
import org.junit.Test

class MobiReaderTest {

    @Test
    fun `palmdoc literals, runs, space pairs and back-references`() {
        val compressed = byteArrayOf(
            'a'.code.toByte(), 'b'.code.toByte(), 'c'.code.toByte(),
            // a byte from 0xC0 up is a space followed by the byte xor 0x80
            (0x80 or 'd'.code).toByte(),
            // two literal bytes copied as they are
            2, 0x90.toByte(), 0x91.toByte(),
            // back-reference: distance 7, length 3 -> "abc"
            0x80.toByte(), (7 shl 3).toByte(),
        )
        val out = MobiReader.palmDoc(compressed)
        assertEquals(listOf('a', 'b', 'c', ' ', 'd').map { it.code.toByte() } + listOf(0x90.toByte(), 0x91.toByte()) +
            listOf('a', 'b', 'c').map { it.code.toByte() }, out.toList())
    }
}
