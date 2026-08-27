package com.example.readio.domain.model

import com.example.readio.domain.text.ChapterText
import com.example.readio.domain.text.Grouping

data class EpubBook(
    val id: String,
    val title: String,
    val author: String?,
    val language: Language,
    val coverImagePath: String?,
    val chapters: List<ChapterIndex>,
    val importedAt: Long = System.currentTimeMillis(),
) {
    val chapterCount: Int get() = chapters.size
}

data class ChapterIndex(
    val id: String,
    val bookId: String,
    val title: String,
    val href: String,
    val indexInBook: Int
)

data class Chapter(
    val id: String,
    val bookId: String,
    val title: String,
    val indexInBook: Int,
    val language: Language,
    /** Sentences — the synthesis, sync and progress unit. */
    val text: ChapterText,
    /** Display grouping over [text]; derived from the chunk-size preference. */
    val grouping: Grouping,
)

/** Reading position is a sentence, not a chunk: chunks move when the user resizes them. */
data class ReadingPosition(
    val bookId: String,
    val chapterId: String,
    val sentenceIndex: Int,
)
