package app.baybook.data.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import app.baybook.domain.model.ChapterInfo

/** A cleaned chapter. Its text is a file of its own, named by [index] (see BookRepository). */
@Entity(
    tableName = "chapters",
    foreignKeys = [ForeignKey(
        entity = BookEntity::class,
        parentColumns = ["id"],
        childColumns = ["bookId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index("bookId")],
)
data class ChapterEntity(
    @PrimaryKey val id: String,
    val bookId: String,
    val title: String,
    val index: Int,
    /**
     * Counted once at import, because it answers three questions the chapter list asks
     * of every chapter at once — whether there is anything here to read, how far through
     * it the reader is, and how much of the book it is — and none of them can wait for
     * the whole book to be read on demand.
     */
    val sentenceCount: Int,
)

fun ChapterEntity.toDomain() = ChapterInfo(id = id, title = title, index = index, sentenceCount = sentenceCount)
