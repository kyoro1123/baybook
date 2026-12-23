package app.baybook.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

class BookProgressTest {

    private fun book(last: String?, vararg sizes: Int) = Book(
        id = "b",
        title = "t",
        author = null,
        coverImagePath = null,
        chapters = sizes.mapIndexed { i, n -> ChapterInfo("c$i", "第${i + 1}章", i, n) },
        language = Language.entries.first(),
        voiceId = "",
        lastChapterId = last,
    )

    @Test
    fun `progress counts every sentence of the chapters before, then the place in this one`() {
        // 100 + 50 sentences behind, 25 into a 50-sentence third chapter: 175 of 300.
        assertEquals(175f / 300f, book("c2", 100, 50, 50, 100).progressAt(25), 1e-6f)
    }

    @Test
    fun `a long chapter weighs more than a short one`() {
        // Halfway through a short first chapter is far less of the book than halfway
        // through a long one.
        assertEquals(5f / 110f, book("c0", 10, 100).progressAt(5), 1e-6f)
        assertEquals(60f / 110f, book("c1", 10, 100).progressAt(50), 1e-6f)
    }

    @Test
    fun `heard to its last sentence, a book is whole`() {
        assertEquals(1f, book("c1", 10, 30).progressAt(30), 0f)
    }

    @Test
    fun `an unopened book, or one with nothing to read, is at the start`() {
        assertEquals(0f, book(null, 10, 10).progressAt(5), 0f)
        assertEquals(0f, book("c0", 0, 0).progressAt(5), 0f)
    }
}
