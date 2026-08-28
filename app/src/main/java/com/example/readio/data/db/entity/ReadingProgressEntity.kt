package com.example.readio.data.db.entity

import androidx.room.Entity
import com.example.readio.domain.model.ReadingPosition

/** One row per chapter: jumping between chapters must not lose where each one was. */
@Entity(tableName = "reading_progress", primaryKeys = ["bookId", "chapterId"])
data class ReadingProgressEntity(
    val bookId: String,
    val chapterId: String,
    /** Sentence index — stable across changes to the display chunk size. */
    val sentenceIndex: Int,
)

fun ReadingProgressEntity.toDomain() = ReadingPosition(bookId, chapterId, sentenceIndex)

fun ReadingPosition.toEntity() = ReadingProgressEntity(bookId, chapterId, sentenceIndex)
