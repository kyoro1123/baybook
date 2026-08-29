package com.example.readio.domain.model

import com.example.readio.domain.text.ChapterText
import com.example.readio.domain.text.Grouping

data class EpubBook(
    val id: String,
    val title: String,
    val author: String?,
    val coverImagePath: String?,
    val chapters: List<ChapterIndex>,
    val importedAt: Long,
    /** Set by the user; the single source of language for synthesis and translation. */
    val language: Language,
    /** Empty means the built-in on-device voice. */
    val voiceId: String,
    /** Where "continue listening" lands. */
    val lastChapterId: String?,
) {
    val chapterCount: Int get() = chapters.size

    /** 1-based chapter to resume at, or 0 when the book has never been opened. */
    val chapterInProgress: Int
        get() = if (lastChapterId == null) 0
        else chapters.indexOfFirst { it.id == lastChapterId } + 1
    val voice: VoiceSpec get() = VoiceSpec(voiceId, language)
}

data class ChapterIndex(
    val id: String,
    val bookId: String,
    val title: String,
    val href: String,
    val indexInBook: Int,
    /** Zero means a spine entry with nothing speakable on it — a cover, a divider. */
    val sentenceCount: Int = 0,
)

data class Chapter(
    val id: String,
    val bookId: String,
    val title: String,
    val indexInBook: Int,
    /** Sentences — the synthesis, sync and progress unit. */
    val text: ChapterText,
    /** Display grouping over [text]; derived from the chunk-size preference. */
    val grouping: Grouping,
)

/** Reading position is a sentence: chunks move when the reader resizes them. */
data class ReadingPosition(
    val bookId: String,
    val chapterId: String,
    val sentenceIndex: Int,
)
