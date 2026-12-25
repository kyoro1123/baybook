package app.baybook.data.repository

import android.app.Application
import android.net.Uri
import androidx.room.Room
import app.baybook.data.db.AppDatabase
import app.baybook.domain.error.AppException
import app.baybook.domain.error.ErrorCode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ImportTest {
    @Test
    fun `the same file twice is one book, and leaves nothing behind`() = runBlocking {
        val context: Application = RuntimeEnvironment.getApplication()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val books = BookRepository(db.bookDao(), db.chapterDao(), context)
        fun file(name: String, text: String) = Uri.fromFile(File(context.cacheDir, name).apply { writeText(text) })
        val text = "那是最美好的时代，那是最糟糕的时代。\n".repeat(40)

        books.importBook(file("a.txt", text))
        val again = assertThrows(AppException::class.java) { runBlocking { books.importBook(file("b.txt", text)) } }
        assertEquals(ErrorCode.BOOK_DUPLICATE, again.code)
        // As long, but another book.
        books.importBook(file("c.txt", text.replace("糟糕", "平常")))

        assertEquals(2, books.observeBooks().first().size)
        assertEquals(2, File(context.filesDir, "sources").list()?.size)
        db.close()
    }
}
