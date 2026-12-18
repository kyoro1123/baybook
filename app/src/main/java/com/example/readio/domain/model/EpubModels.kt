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
    /** The model's speaker name; blank or unknown means the language's default voice. */
    val voiceId: String,
    /** Where "continue listening" lands. */
    val lastChapterId: String?,
) {
    val chapterCount: Int get() = chapters.size

    /** 1-based chapter to resume at, or 0 when the book has never been opened. */
    val chapterInProgress: Int
        get() = if (lastChapterId == null) 0
        else chapters.indexOfFirst { it.id == lastChapterId } + 1
    val voice: VoiceSpec get() = VoiceSpec(Speaker.resolve(voiceId, language), language)

    /**
     * How far through the whole book the resume point is, 0 to 1: every sentence of the
     * chapters before the one being read, plus [position] sentences into it. Measured
     * in sentences rather than chapters, so a long chapter weighs what it should.
     */
    fun progressAt(position: Int): Float {
        val total = chapters.sumOf { it.sentenceCount }
        val index = chapters.indexOfFirst { it.id == lastChapterId }
        if (total == 0 || index < 0) return 0f
        val before = chapters.take(index).sumOf { it.sentenceCount }
        return ((before + position.coerceIn(0, chapters[index].sentenceCount)).toFloat() / total).coerceIn(0f, 1f)
    }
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
