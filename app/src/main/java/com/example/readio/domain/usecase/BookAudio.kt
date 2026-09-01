package com.example.readio.domain.usecase

import com.example.readio.data.queue.SynthesisQueue
import com.example.readio.domain.model.EpubBook
import com.example.readio.domain.repository.AudioRepository
import javax.inject.Inject

/**
 * A book's audio: how much of it there is, and getting rid of it.
 *
 * Every voice's copy of every chapter, not merely the one the book is set to now.
 * Switching voice leaves the old audio on disk so it is there on switching back, which
 * means "this book's audio" is always more than what is playable at this moment — and
 * both the figure quoted to the reader and the removal have to agree about that, or the
 * dialog promises to free less than it takes.
 *
 * Progress is not here, and that is the point. Reclaiming space is not forgetting where
 * you were; the two are separate acts and only one of them is destructive.
 */
class BookAudio @Inject constructor(
    private val queue: SynthesisQueue,
    private val audioRepository: AudioRepository,
) {
    suspend fun bytes(book: EpubBook): Long =
        book.chapters.sumOf { audioRepository.chapterAudioSize(it.id) }

    /**
     * Queue first: a chapter the worker is about to collect would otherwise write its
     * audio back moments after the reader watched it disappear.
     */
    suspend fun clear(book: EpubBook) {
        queue.cancelBook(book.id)
        book.chapters.forEach { audioRepository.clearChapterAudio(it.id) }
    }
}
