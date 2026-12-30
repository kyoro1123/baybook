package app.baybook.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import app.baybook.data.db.BookWithChapters
import app.baybook.data.db.entity.BookEntity
import app.baybook.data.db.entity.ChapterEntity
import app.baybook.data.db.entity.ReadingProgressEntity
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
    @Query("SELECT id FROM books WHERE textVersion != :version")
    suspend fun indexedBefore(version: Int): List<String>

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
     * A re-cleaned book's chapters for its old ones, in one step, and every place in them
     * moved along. A chapter is known again by its name, or by its id where the name does not
     * tell: a plain text's ids only count its chapters, so one more heading found shifts all
     * that follow. One cut to less than half its size is not the same chapter any more. A
     * reader who was in one that is gone finds the book open as far in as it was.
     */
    @Transaction
    suspend fun replaceChapters(bookId: String, chapters: List<ChapterEntity>, textVersion: Int) {
        val old = chaptersOf(bookId)
        val places = progressOf(bookId).associate { it.chapterId to it.sentenceIndex }
        val byTitle = chapters.groupBy { it.title }
        val byId = chapters.associateBy { it.id }
        fun now(was: ChapterEntity): ChapterEntity? =
            (byTitle[was.title]?.singleOrNull() ?: byId[was.id])?.takeIf { it.sentenceCount * 2 >= was.sentenceCount }

        deleteProgress(bookId)
        deleteChapters(bookId)
        insertChapters(chapters)
        for (was in old) {
            val at = places[was.id] ?: continue
            val now = now(was) ?: continue
            saveProgress(ReadingProgressEntity(bookId, now.id, at * now.sentenceCount / was.sentenceCount.coerceAtLeast(1)))
        }

        val last = lastChapter(bookId)
        val index = old.indexOfFirst { it.id == last }
        val now = old.getOrNull(index)?.let(::now)
        if (now != null) {
            resumeAt(bookId, now.id)
        } else if (index >= 0) {
            val read = old.take(index).sumOf { it.sentenceCount } + (places[last] ?: 0)
            var left = (read.toLong() * chapters.sumOf { it.sentenceCount } / old.sumOf { it.sentenceCount }.coerceAtLeast(1)).toInt()
            chapters.firstOrNull { c -> (left < c.sentenceCount).also { if (!it) left -= c.sentenceCount } }?.let {
                saveProgress(ReadingProgressEntity(bookId, it.id, left))
                resumeAt(bookId, it.id)
            }
        }
        setTextVersion(bookId, textVersion)
    }

    @Query("SELECT * FROM chapters WHERE bookId = :bookId ORDER BY `index`")
    suspend fun chaptersOf(bookId: String): List<ChapterEntity>

    @Query("SELECT * FROM chapters WHERE id = :id")
    suspend fun chapter(id: String): ChapterEntity?

    @Query("SELECT * FROM reading_progress WHERE bookId = :bookId")
    suspend fun progressOf(bookId: String): List<ReadingProgressEntity>

    @Query("SELECT * FROM reading_progress WHERE bookId = :bookId AND chapterId = :chapterId")
    suspend fun progressIn(bookId: String, chapterId: String): ReadingProgressEntity?

    /** Every position, live — for the shelf's per-book progress. */
    @Query("SELECT * FROM reading_progress")
    fun observeProgress(): Flow<List<ReadingProgressEntity>>

    @Query("SELECT lastChapterId FROM books WHERE id = :bookId")
    suspend fun lastChapter(bookId: String): String?

    @Query("DELETE FROM chapters WHERE bookId = :bookId")
    suspend fun deleteChapters(bookId: String)

    @Query("DELETE FROM reading_progress WHERE bookId = :bookId")
    suspend fun deleteProgress(bookId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveProgress(place: ReadingProgressEntity)

    @Query("UPDATE books SET lastChapterId = :chapterId WHERE id = :bookId")
    suspend fun resumeAt(bookId: String, chapterId: String)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(book: BookEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChapters(chapters: List<ChapterEntity>)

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
