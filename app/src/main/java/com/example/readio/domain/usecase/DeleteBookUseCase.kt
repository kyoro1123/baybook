package com.example.readio.domain.usecase

import com.example.readio.data.repository.ProgressStore
import com.example.readio.domain.model.EpubBook
import com.example.readio.domain.repository.EpubRepository
import javax.inject.Inject

/**
 * Removing a book removes everything that only existed because of it. Its spoken audio
 * is left to the cache: addressed by text, it may be shared with another copy of the
 * same book, and the size limit retires it soon enough when it is not.
 */
class DeleteBookUseCase @Inject constructor(
    private val epubRepository: EpubRepository,
    private val progress: ProgressStore,
) {
    suspend operator fun invoke(book: EpubBook) {
        progress.clearBook(book.id)
        epubRepository.deleteBook(book.id)
    }
}
