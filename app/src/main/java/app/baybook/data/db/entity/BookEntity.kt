package app.baybook.data.db.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import app.baybook.domain.model.Book
import app.baybook.domain.model.Language
import app.baybook.domain.model.Star

@Entity(tableName = "books")
data class BookEntity(
    @PrimaryKey val id: String,
    val title: String,
    val author: String?,
    val coverImagePath: String?,
    val importedAt: Long,
    val language: String,
    val voiceId: String,
    val lastChapterId: String?,
    val lastOpenedAt: Long,
    /** The [app.baybook.domain.text.TextPipeline] version its chapters were cleaned with. */
    val textVersion: Int,
    /** A [Star]'s name, or null for a book without one. */
    val star: String? = null,
)

fun BookEntity.toDomain(chapters: List<ChapterEntity>) = Book(
    id = id,
    title = title,
    author = author,
    coverImagePath = coverImagePath,
    chapters = chapters.sortedBy { it.index }.map { it.toDomain() },
    language = Language.fromTag(language) ?: Language.ZH,
    voiceId = voiceId,
    lastChapterId = lastChapterId,
    star = Star.entries.firstOrNull { it.name == star },
)
