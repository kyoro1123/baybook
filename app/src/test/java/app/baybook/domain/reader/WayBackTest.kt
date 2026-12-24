package app.baybook.domain.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WayBackTest {
    private fun at(chunk: Int, chapter: String = "a") = Place(chapter, chunk * 3, chunk)

    @Test fun `reading on, a few paragraphs at a time, offers nothing`() {
        assertNull(wayBack(null, at(10), at(11)))
        assertNull(wayBack(null, at(10), at(15)))
        assertNull(wayBack(null, at(10), at(5)))
    }

    @Test fun `a far move offers the place it left`() {
        assertEquals(at(10), wayBack(null, at(10), at(60)))
        assertEquals(at(60), wayBack(null, at(60), at(0)))
    }

    @Test fun `another chapter is always far`() {
        assertEquals(at(0), wayBack(null, at(0), at(0, "b")))
    }

    @Test fun `of several moves, the place before the first is kept`() {
        assertEquals(at(10), wayBack(at(10), at(60), at(80)))
        assertEquals(at(10), wayBack(at(10), at(60), at(61)))
        assertEquals(at(10), wayBack(at(10), at(3, "b"), at(9, "c")))
    }

    @Test fun `finding the way back by hand ends the offer`() {
        assertNull(wayBack(at(10), at(60), at(12)))
        assertNull(wayBack(at(10), at(3, "b"), at(10)))
    }
}
