package app.baybook.data.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import app.baybook.domain.model.ReadingPosition

/** One row per chapter: jumping between chapters must not lose where each one was. */
@Entity(
    tableName = "reading_progress",
    primaryKeys = ["bookId", "chapterId"],
    // Goes with its book: deleting the row is all deleting a book's progress takes.
    foreignKeys = [ForeignKey(
        entity = BookEntity::class,
        parentColumns = ["id"],
        childColumns = ["bookId"],
        onDelete = ForeignKey.CASCADE,
    )],
)
data class ReadingProgressEntity(
    val bookId: String,
    val chapterId: String,
    /** Sentence index: the one position unit, independent of how text is laid out. */
    val sentenceIndex: Int,
)


fun ReadingPosition.toEntity() = ReadingProgressEntity(bookId, chapterId, sentenceIndex)
