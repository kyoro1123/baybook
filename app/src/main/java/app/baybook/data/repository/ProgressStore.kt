package app.baybook.data.repository

import app.baybook.data.db.dao.BookDao
import app.baybook.data.db.entity.toEntity
import app.baybook.domain.model.ReadingPosition
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** Progress is per chapter; the book separately remembers which chapter to resume. */
@Singleton
class ProgressStore @Inject constructor(
    private val dao: BookDao,
) {
    suspend fun positionIn(bookId: String, chapterId: String): Int =
        dao.progressIn(bookId, chapterId)?.sentenceIndex ?: 0

    /** How far into each chapter the reader got, for the chapter list. */
    suspend fun sentencesReadPerChapter(bookId: String): Map<String, Int> =
        dao.progressOf(bookId).associate { it.chapterId to it.sentenceIndex }

    suspend fun save(position: ReadingPosition) = dao.saveProgress(position.toEntity())

    /** Book id to (chapter id to sentence), kept current as the reader listens. */
    fun observePositions(): Flow<Map<String, Map<String, Int>>> = dao.observeProgress().map { rows ->
        rows.groupBy { it.bookId }.mapValues { (_, list) -> list.associate { it.chapterId to it.sentenceIndex } }
    }

    suspend fun markChapterOpened(bookId: String, chapterId: String) =
        dao.setLastChapter(bookId, chapterId, System.currentTimeMillis())
}
