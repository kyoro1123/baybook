package app.baybook.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import app.baybook.data.db.BookWithChapters
import app.baybook.data.db.entity.BookEntity
import app.baybook.data.db.entity.ChapterEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface BookDao {

    @Transaction
    @Query("SELECT * FROM books ORDER BY lastOpenedAt DESC, importedAt DESC")
    fun observeAllWithChapters(): Flow<List<BookWithChapters>>

    @Transaction
    @Query("SELECT * FROM books WHERE id = :id")
    fun observeWithChapters(id: String): Flow<BookWithChapters?>

    @Query("SELECT id FROM books")
    suspend fun allIds(): List<String>

    /** Books the current text pipeline has not counted, and so cannot be trusted about. */
    @Query("SELECT * FROM books WHERE textVersion != :version")
    suspend fun indexedBefore(version: Int): List<BookEntity>

    @Query("SELECT * FROM books WHERE id = :id")
    suspend fun getById(id: String): BookEntity?

    /**
     * A new book and its chapters, together or not at all: the shelf must never show a
     * book that has no chapters yet. Abort rather than replace on a clash, since replacing
     * a book row would cascade away its chapters and progress.
     */
    @Transaction
    suspend fun insertWithChapters(book: BookEntity, chapters: List<ChapterEntity>) {
        insert(book)
        insertChapters(chapters)
    }

    /**
     * A re-cleaned book's chapters, in one step: those the new rules no longer produce
     * go, the rest are rewritten under their old ids, and the book is marked current.
     */
    @Transaction
    suspend fun replaceChapters(bookId: String, chapters: List<ChapterEntity>, textVersion: Int) {
        deleteChaptersExcept(bookId, chapters.map { it.id })
        // While the old rows still say how many sentences there were.
        chapters.forEach { rescaleProgress(it.id, it.sentenceCount) }
        insertChapters(chapters)
        setTextVersion(bookId, textVersion)
    }

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(book: BookEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChapters(chapters: List<ChapterEntity>)

    @Query("DELETE FROM chapters WHERE bookId = :bookId AND id NOT IN (:keep)")
    suspend fun deleteChaptersExcept(bookId: String, keep: List<String>)

    @Query(
        "UPDATE reading_progress SET sentenceIndex = sentenceIndex * :count / " +
            "(SELECT sentenceCount FROM chapters WHERE id = :chapterId) WHERE chapterId = :chapterId " +
            "AND (SELECT sentenceCount FROM chapters WHERE id = :chapterId) > 0"
    )
    suspend fun rescaleProgress(chapterId: String, count: Int)

    @Query("UPDATE books SET language = :language WHERE id = :bookId")
    suspend fun setLanguage(bookId: String, language: String)

    @Query("UPDATE books SET star = :star WHERE id = :bookId")
    suspend fun setStar(bookId: String, star: String?)

    @Query("UPDATE books SET voiceId = :voiceId WHERE id = :bookId")
    suspend fun setVoice(bookId: String, voiceId: String)

    @Query("UPDATE books SET textVersion = :version WHERE id = :bookId")
    suspend fun setTextVersion(bookId: String, version: Int)

    @Query("UPDATE books SET lastChapterId = :chapterId, lastOpenedAt = :at WHERE id = :bookId")
    suspend fun setLastChapter(bookId: String, chapterId: String, at: Long)

    @Query("DELETE FROM books WHERE id = :bookId")
    suspend fun deleteById(bookId: String)
}
