package com.example.readio.data.repository

import com.example.readio.data.db.dao.BookDao
import com.example.readio.data.db.dao.ReadingProgressDao
import com.example.readio.data.db.entity.toDomain
import com.example.readio.data.db.entity.toEntity
import com.example.readio.domain.model.ReadingPosition
import javax.inject.Inject
import javax.inject.Singleton

/** Progress is per chapter; the book separately remembers which chapter to resume. */
@Singleton
class ProgressStore @Inject constructor(
    private val dao: ReadingProgressDao,
    private val bookDao: BookDao,
) {
    suspend fun positionIn(bookId: String, chapterId: String): Int =
        dao.get(bookId, chapterId)?.sentenceIndex ?: 0

    /** Where opening the book should land: the last chapter, at its own position. */
    suspend fun resumePoint(bookId: String): ReadingPosition? {
        val chapterId = bookDao.getById(bookId)?.lastChapterId ?: return null
        return dao.get(bookId, chapterId)?.toDomain() ?: ReadingPosition(bookId, chapterId, 0)
    }

    /** How far into each chapter the reader got, for the chapter list. */
    suspend fun sentencesReadPerChapter(bookId: String): Map<String, Int> =
        dao.allForBook(bookId).associate { it.chapterId to it.sentenceIndex }

    suspend fun save(position: ReadingPosition) = dao.upsert(position.toEntity())

    suspend fun markChapterOpened(bookId: String, chapterId: String) =
        bookDao.setLastChapter(bookId, chapterId, System.currentTimeMillis())

    suspend fun clearBook(bookId: String) = dao.deleteBook(bookId)
}
