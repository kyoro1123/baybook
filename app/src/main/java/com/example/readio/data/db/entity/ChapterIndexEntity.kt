package com.example.readio.data.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.readio.domain.model.ChapterIndex

@Entity(
    tableName = "chapter_indices",
    foreignKeys = [ForeignKey(
        entity = BookEntity::class,
        parentColumns = ["id"],
        childColumns = ["bookId"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index("bookId")]
)
data class ChapterIndexEntity(
    @PrimaryKey val id: String,
    val bookId: String,
    val title: String,
    val href: String,
    val indexInBook: Int,
    /**
     * Counted once at import, because it answers three questions the chapter list asks
     * of every chapter at once — whether there is anything here to read, how far through
     * it the reader is, and how much audio it would come to — and none of them can wait
     * for the whole book to be parsed on demand.
     */
    val sentenceCount: Int = 0,
)

fun ChapterIndexEntity.toDomain(): ChapterIndex = ChapterIndex(
    id = id,
    bookId = bookId,
    title = title,
    href = href,
    indexInBook = indexInBook,
    sentenceCount = sentenceCount,
)
