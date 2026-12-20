package app.baybook.data.db

import androidx.room.Embedded
import androidx.room.Relation
import app.baybook.data.db.entity.BookEntity
import app.baybook.data.db.entity.ChapterEntity
import app.baybook.data.db.entity.toDomain
import app.baybook.domain.model.Book

data class BookWithChapters(
    @Embedded val book: BookEntity,
    @Relation(parentColumn = "id", entityColumn = "bookId")
    val chapters: List<ChapterEntity>,
)

fun BookWithChapters.toDomain(): Book = book.toDomain(chapters)
