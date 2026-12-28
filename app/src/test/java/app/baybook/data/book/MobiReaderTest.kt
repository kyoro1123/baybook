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

    @Test
    fun `the contents index gives each line its place, its name and its volume`() {
        fun ints(vararg v: Int) = v.flatMap { n -> listOf(24, 16, 8, 0).map { (n shr it).toByte() } }.toByteArray()
        fun header(second: Int, fifth: Int, sixth: Int, labels: Int = 0) =
            "INDX".toByteArray() + ints(second, 0, 0, 0, fifth, sixth, 0, 0, 0, 0, 0, 0, labels)
        fun bytes(vararg v: Int) = v.map { it.toByte() }.toByteArray()
        // Position, label and parent, one bit each in one control byte.
        val head = header(56, 0, 1, labels = 1) + "TAGX".toByteArray() + ints(28, 1) + bytes(1, 1, 1, 0, 3, 1, 2, 0, 21, 1, 4, 0, 0, 0, 0, 1)
        // No name; 300 is two bytes; the second hangs under entry 0.
        val entries = bytes(0, 3, 0x85, 0x80) + bytes(0, 7, 2, 0xAC, 0x87, 0x80)
        val page = header(0, 56 + entries.size, 2) + entries + "IDXT".toByteArray() + bytes(0, 56, 0, 60)
        val first = "第一卷".toByteArray()
        assertEquals(9, first.size)
        // The first label takes ten bytes with its length, so the second is found at 10.
        val labels = bytes(0x80 or 9) + first + bytes(0x81, '1'.code)
        val fixed = page.copyOf().also { it[56 + 4 + 4] = (0x80 or 10).toByte() }
        val out = MobiReader.contents(Charsets.UTF_8) { listOf(head, fixed, labels)[it] }
        assertEquals(listOf(Triple(5, "第一卷", ""), Triple(300, "1", "第一卷")), out.map { Triple(it.at, it.title, it.part) })
    }
}
