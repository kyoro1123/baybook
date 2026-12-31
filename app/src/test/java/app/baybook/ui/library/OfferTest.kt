package app.baybook.ui.library

import app.baybook.data.speech.Asked
import app.baybook.data.speech.Saving
import org.junit.Assert.assertEquals
import org.junit.Test

/** What can be done with a chapter picked out in the list, and what each of the three does. */
class OfferTest {

    /** Thirty chapters, the fourth a picture, the tenth saved. */
    private val chapters = List(30) { SpeechRow("${it + 1}", "", it, when (it + 1) { 4 -> null; 10 -> 1f; else -> 0f }) }

    private fun offer(chapter: Int, vararg asked: Int, paused: Boolean = false) = offer(
        chapters, chapters[chapter - 1],
        if (asked.isEmpty()) null else Saving(asked.map { Asked("b", "$it") }, paused),
    )

    private fun ids(vararg of: Int) = of.map { "$it" }

    @Test
    fun `the chapter being read is picked, or the next with words in it`() {
        assertEquals("9", goesOnAt(chapters, "9"))
        assertEquals("5", goesOnAt(chapters, "4"))
        assertEquals("1", goesOnAt(chapters, null))
        assertEquals(null, goesOnAt(emptyList(), null))
    }

    @Test
    fun `ten from here are ten in a row, less what is there`() {
        assertEquals(ids(9, 11, 12, 13, 14, 15, 16, 17, 18), offer(9).some)
        assertEquals(10, offer(9).span)
    }

    @Test
    fun `a chapter with nothing to say is not one of the ten`() =
        assertEquals(ids(1, 2, 3, 5, 6, 7, 8, 9, 11), offer(1).some)

    @Test
    fun `at the end of the book there are fewer`() {
        assertEquals(ids(29, 30), offer(29).some)
        assertEquals(2, offer(29).span)
    }

    @Test
    fun `not saved, it can be saved and not deleted`() {
        assertEquals(ids(9), offer(9).one)
        assertEquals(false, offer(9).removable)
    }

    @Test
    fun `saved, it can be deleted, or those after it saved`() {
        assertEquals(ids(), offer(10).one)
        assertEquals(ids(11, 12, 13, 14, 15, 16, 17, 18, 19), offer(10).some)
        assertEquals(true, offer(10).removable)
    }

    @Test
    fun `on its way, it can be called off, and what follows added`() {
        val offer = offer(9, 9, 11)
        assertEquals(ids(), offer.one)
        assertEquals(ids(12, 13, 14, 15, 16, 17, 18), offer.some)
        assertEquals(true, offer.removable)
    }

    @Test
    fun `paused, it can be gone on with`() {
        val offer = offer(9, 9, paused = true)
        assertEquals(ids(9), offer.one)
        assertEquals(true, offer.removable)
    }
}
