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
}
