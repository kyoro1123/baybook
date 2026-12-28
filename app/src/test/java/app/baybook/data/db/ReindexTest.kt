package app.baybook.data.db

import androidx.room.Room
import app.baybook.data.db.entity.BookEntity
import app.baybook.data.db.entity.ChapterEntity
import app.baybook.data.db.entity.ReadingProgressEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class ReindexTest {

    @Test
    fun `a place moves in proportion when a chapter is counted anew, and finished stays finished`() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), AppDatabase::class.java)
            .allowMainThreadQueries().build()
        val book = BookEntity("b", "t", null, null, 0, "zh", "", null, 0, textVersion = 1)
        fun chapter(id: String, count: Int) = ChapterEntity(id, "b", id, 0, count)
        db.bookDao().insertWithChapters(book, listOf(chapter("half", 1000), chapter("done", 40), chapter("blank", 0)))
        for ((id, at) in listOf("half" to 500, "done" to 40, "blank" to 0)) {
            db.readingProgressDao().upsert(ReadingProgressEntity("b", id, at))
        }

        db.bookDao().replaceChapters("b", listOf(chapter("half", 900), chapter("done", 30), chapter("blank", 5)), textVersion = 2)

        val places = db.readingProgressDao().allForBook("b").associate { it.chapterId to it.sentenceIndex }
        assertEquals(mapOf("half" to 450, "done" to 30, "blank" to 0), places)
        db.close()
    }

    @Test
    fun `when the chapter being read is gone, the book opens as far in as it was`() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), AppDatabase::class.java)
            .allowMainThreadQueries().build()
        val book = BookEntity("b", "t", null, null, 0, "zh", "", null, 0, textVersion = 1)
        fun chapter(id: String, index: Int, count: Int) = ChapterEntity(id, "b", id, index, count)
        db.bookDao().insertWithChapters(book, listOf(chapter("f0", 0, 1000), chapter("f1", 1, 1000)))
        db.bookDao().setLastChapter("b", "f1", 7)
        db.readingProgressDao().upsert(ReadingProgressEntity("b", "f1", 250))

        // Two files of ten chapters each, cut at their headings: sentence 1250 of 2000.
        db.bookDao().replaceChapters("b", List(20) { chapter("c$it", it, 100) }, textVersion = 2)

        val now = db.bookDao().observeWithChapters("b").first()!!.book
        assertEquals("c12" to 7L, now.lastChapterId to now.lastOpenedAt)
        assertEquals(50, db.readingProgressDao().get("b", "c12")?.sentenceIndex)
        db.close()
    }

    @Test
    fun `places follow their chapters when one more is found among them`() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), AppDatabase::class.java)
            .allowMainThreadQueries().build()
        val book = BookEntity("b", "t", null, null, 0, "zh", "", null, 0, textVersion = 1)
        fun chapters(vararg of: Pair<String, Int>) = of.mapIndexed { i, (title, count) -> ChapterEntity("t$i", "b", title, i, count) }
        db.bookDao().insertWithChapters(book, chapters("one" to 100, "two and three" to 200, "four" to 100, "five" to 100))
        // The last one open was never moved in, so it has no place of its own.
        db.bookDao().setLastChapter("b", "t3", 7)
        db.readingProgressDao().upsert(ReadingProgressEntity("b", "t2", 30))

        db.bookDao().replaceChapters("b", chapters("one" to 100, "two" to 90, "three" to 110, "four" to 100, "five" to 100), textVersion = 2)

        assertEquals("t4", db.bookDao().lastChapter("b"))
        assertEquals(mapOf("t3" to 30), db.readingProgressDao().allForBook("b").associate { it.chapterId to it.sentenceIndex })
        db.close()
    }

    @Test
    fun `a file now cut into chapters opens at the one being read`() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), AppDatabase::class.java)
            .allowMainThreadQueries().build()
        val book = BookEntity("b", "t", null, null, 0, "zh", "", null, 0, textVersion = 1)
        db.bookDao().insertWithChapters(book, listOf(ChapterEntity("f", "b", "The book", 0, 1000)))
        db.bookDao().setLastChapter("b", "f", 7)
        db.readingProgressDao().upsert(ReadingProgressEntity("b", "f", 730))

        // The first piece keeps the file's id.
        val pieces = List(10) { ChapterEntity(if (it == 0) "f" else "f#$it", "b", "c$it", it, 100) }
        db.bookDao().replaceChapters("b", pieces, textVersion = 2)

        assertEquals("f#7", db.bookDao().lastChapter("b"))
        assertEquals(mapOf("f#7" to 30), db.readingProgressDao().allForBook("b").associate { it.chapterId to it.sentenceIndex })
        db.close()
    }
}
