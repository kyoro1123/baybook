package com.example.readio.domain.usecase

import com.example.readio.data.repository.ProgressStore
import com.example.readio.domain.model.EpubBook
import com.example.readio.domain.repository.EpubRepository
import javax.inject.Inject

/**
 * Removing a book removes everything that only existed because of it — including work
 * still queued for it, which would otherwise be synthesised for a book that is gone.
 *
 * The order matters: the audio and the queue go first, so the worker cannot pick a
 * chapter up while its text is being deleted underneath.
 */
class DeleteBookUseCase @Inject constructor(
    private val bookAudio: BookAudio,
    private val epubRepository: EpubRepository,
    private val progress: ProgressStore,
) {
    suspend operator fun invoke(book: EpubBook) {
        bookAudio.clear(book)
        progress.clearBook(book.id)
        epubRepository.deleteBook(book.id)
    }
}
