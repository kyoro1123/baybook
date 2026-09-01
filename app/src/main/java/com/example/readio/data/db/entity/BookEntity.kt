package com.example.readio.data.db.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.readio.domain.model.EpubBook
import com.example.readio.domain.model.Language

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
    /** See [com.example.readio.domain.text.TextPipeline]. Zero means "before this was tracked". */
    val parseVersion: Int = 0,
)

fun BookEntity.toDomain(chapters: List<ChapterIndexEntity>): EpubBook = EpubBook(
    id = id,
    title = title,
    author = author,
    coverImagePath = coverImagePath,
    chapters = chapters.sortedBy { it.indexInBook }.map { it.toDomain() },
    importedAt = importedAt,
    language = Language.fromTag(language) ?: Language.ZH,
    voiceId = voiceId,
    lastChapterId = lastChapterId,
)
