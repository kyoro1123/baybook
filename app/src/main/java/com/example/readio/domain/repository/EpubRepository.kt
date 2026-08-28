package com.example.readio.domain.repository

import android.net.Uri
import com.example.readio.domain.model.Chapter
import com.example.readio.domain.model.EpubBook
import kotlinx.coroutines.flow.Flow

interface EpubRepository {

    fun observeBooks(): Flow<List<EpubBook>>

    /**
     * One book, watched rather than sampled: its voice and language are set on a screen
     * the reader can reach and come back from, so a snapshot goes stale in normal use.
     * Emits null once the book is deleted.
     */
    fun observeBook(bookId: String): Flow<EpubBook?>

    suspend fun importBook(sourceUri: Uri): EpubBook

    suspend fun deleteBook(bookId: String)

    /**
     * Re-registers EPUBs still on disk whose database rows are gone — after a schema
     * rebuild, the files survive even though the library does not.
     */
    suspend fun recoverOrphanedBooks()

    suspend fun booksUsingVoice(voiceId: String): List<EpubBook>

    suspend fun setVoice(bookId: String, voiceId: String)

    suspend fun setLanguage(bookId: String, language: com.example.readio.domain.model.Language)

    /**
     * Chapter text, grouped for display at [chunkSize]. Parsed text is cached by chapter
     * alone — grouping is derived, so changing the size costs an array, not a re-parse.
     */
    suspend fun loadChapter(bookId: String, chapterId: String, chunkSize: Int): Chapter

    /** Just the sentences — the queue has no use for display grouping. */
    suspend fun chapterSentences(bookId: String, chapterId: String): List<String>
}
