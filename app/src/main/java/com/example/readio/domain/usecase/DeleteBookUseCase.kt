package com.example.readio.domain.usecase

import com.example.readio.data.queue.SynthesisQueue
import com.example.readio.data.repository.ProgressStore
import com.example.readio.domain.model.EpubBook
import com.example.readio.domain.repository.AudioRepository
import com.example.readio.domain.repository.EpubRepository
import javax.inject.Inject

/**
 * Removing a book removes everything that only existed because of it — including work
 * still queued for it, which would otherwise be synthesised for a book that is gone.
 *
 * The order matters: cancel first so the worker cannot pick the chapter up while its
 * text is being deleted underneath.
 */
class DeleteBookUseCase @Inject constructor(
    private val queue: SynthesisQueue,
    private val epubRepository: EpubRepository,
    private val audioRepository: AudioRepository,
    private val progress: ProgressStore,
) {
    suspend operator fun invoke(book: EpubBook) {
        queue.cancelBook(book.id)
        book.chapters.forEach { audioRepository.clearChapterAudio(it.id) }
        progress.clearBook(book.id)
        epubRepository.deleteBook(book.id)
    }
}
