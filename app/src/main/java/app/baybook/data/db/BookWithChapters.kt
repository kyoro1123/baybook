package app.baybook.data.db

import androidx.room.Embedded
import androidx.room.Relation
import app.baybook.data.db.entity.BookEntity
import app.baybook.data.db.entity.ChapterIndexEntity
import app.baybook.data.db.entity.toDomain
import app.baybook.domain.model.EpubBook

data class BookWithChapters(
    @Embedded val book: BookEntity,
    @Relation(parentColumn = "id", entityColumn = "bookId")
    val chapters: List<ChapterIndexEntity>
)

fun BookWithChapters.toDomain(): EpubBook = book.toDomain(chapters)
