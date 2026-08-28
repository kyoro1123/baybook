package com.example.readio.domain.repository

import android.net.Uri
import com.example.readio.domain.model.Chapter
import com.example.readio.domain.model.EpubBook
import kotlinx.coroutines.flow.Flow

interface EpubRepository {

    fun observeBooks(): Flow<List<EpubBook>>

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
     * 懒加载章节内容，以 [chunkSize] 为目标字数切分文本。
     * LRU 缓存由实现层管理（key = chapterId|chunkSize）。
     */
    suspend fun loadChapter(bookId: String, chapterId: String, chunkSize: Int): Chapter

    /** Just the sentences — the queue has no use for display grouping. */
    suspend fun chapterSentences(bookId: String, chapterId: String): List<String>
}
