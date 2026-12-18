package com.example.readio.data.repository

import com.example.readio.data.db.dao.BookDao
import com.example.readio.data.db.dao.ReadingProgressDao
import com.example.readio.data.db.entity.toEntity
import com.example.readio.domain.model.ReadingPosition
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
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

    /**
     * Which chapter opening the book should land in. Where inside it is a separate
     * question, asked by [positionIn] once the chapter is actually loaded — the two are
     * stored separately because they are true of different things.
     */
    suspend fun resumeChapter(bookId: String): String? = bookDao.getById(bookId)?.lastChapterId

    /** How far into each chapter the reader got, for the chapter list. */
    suspend fun sentencesReadPerChapter(bookId: String): Map<String, Int> =
        dao.allForBook(bookId).associate { it.chapterId to it.sentenceIndex }

    suspend fun save(position: ReadingPosition) = dao.upsert(position.toEntity())

    /** Book id to (chapter id to sentence), kept current as the reader listens. */
    fun observePositions(): Flow<Map<String, Map<String, Int>>> = dao.observeAll().map { rows ->
        rows.groupBy { it.bookId }.mapValues { (_, list) -> list.associate { it.chapterId to it.sentenceIndex } }
    }

    suspend fun markChapterOpened(bookId: String, chapterId: String) =
        bookDao.setLastChapter(bookId, chapterId, System.currentTimeMillis())

    suspend fun clearBook(bookId: String) = dao.deleteBook(bookId)
}
