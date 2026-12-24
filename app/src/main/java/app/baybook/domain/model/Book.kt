package app.baybook.domain.model

import app.baybook.domain.text.ChapterText
import app.baybook.domain.text.Grouping

/** A book on the shelf, with its chapters' names and lengths but none of their text. */
data class Book(
    val id: String,
    val title: String,
    val author: String?,
    val coverImagePath: String?,
    val chapters: List<ChapterInfo>,
    /** Set by the reader; the single source of language for synthesis and translation. */
    val language: Language,
    /** The speaker's id; blank or unknown means the language's default voice. */
    val voiceId: String,
    /** Where "continue listening" lands; null until the book is first opened. */
    val lastChapterId: String?,
    val star: Star? = null,
) {
    val chapterCount: Int get() = chapters.size

    /** 1-based chapter to resume at, or 0 when the book has never been opened. */
    val chapterInProgress: Int
        get() = if (lastChapterId == null) 0 else chapters.indexOfFirst { it.id == lastChapterId } + 1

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

/** A chapter as the shelf and the chapter list know it: its name, place and length. */
data class ChapterInfo(
    val id: String,
    val title: String,
    /** Place in the book, from zero; also names the chapter's text file. */
    val index: Int,
    val sentenceCount: Int,
)

/** A chapter opened for reading: its sentences, and how they are grouped on the page. */
data class Chapter(
    val id: String,
    val bookId: String,
    val title: String,
    val index: Int,
    /** Sentences: the synthesis, sync and progress unit. */
    val text: ChapterText,
    /** Display grouping over [text]. */
    val grouping: Grouping,
)

/** Reading position is a sentence: chunks are only how the page groups them. */
data class ReadingPosition(
    val bookId: String,
    val chapterId: String,
    val sentenceIndex: Int,
)
