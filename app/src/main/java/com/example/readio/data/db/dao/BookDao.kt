package com.example.readio.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.example.readio.data.db.BookWithChapters
import com.example.readio.data.db.entity.BookEntity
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
    @Query("SELECT * FROM books WHERE parseVersion != :version")
    suspend fun indexedBefore(version: Int): List<BookEntity>

    @Query("SELECT * FROM books WHERE id = :id")
    suspend fun getById(id: String): BookEntity?

    @Query("SELECT * FROM books WHERE voiceId = :voiceId")
    suspend fun usingVoice(voiceId: String): List<BookEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(book: BookEntity)

    @Query("UPDATE books SET language = :language WHERE id = :bookId")
    suspend fun setLanguage(bookId: String, language: String)

    @Query("UPDATE books SET voiceId = :voiceId WHERE id = :bookId")
    suspend fun setVoice(bookId: String, voiceId: String)

    @Query("UPDATE books SET parseVersion = :version WHERE id = :bookId")
    suspend fun setParseVersion(bookId: String, version: Int)

    @Query("UPDATE books SET lastChapterId = :chapterId, lastOpenedAt = :at WHERE id = :bookId")
    suspend fun setLastChapter(bookId: String, chapterId: String, at: Long)

    @Query("DELETE FROM books WHERE id = :bookId")
    suspend fun deleteById(bookId: String)
}
