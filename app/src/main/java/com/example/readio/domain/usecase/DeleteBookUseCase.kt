package com.example.readio.domain.usecase

import com.example.readio.domain.model.EpubBook
import com.example.readio.domain.repository.AudioRepository
import com.example.readio.domain.repository.EpubRepository
import com.example.readio.data.repository.ProgressStore
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import javax.inject.Inject

class DeleteBookUseCase @Inject constructor(
    private val epubRepository: EpubRepository,
    private val audioRepository: AudioRepository,
    private val progressStore: ProgressStore
) {
    suspend operator fun invoke(book: EpubBook) {
        coroutineScope {
            book.chapters.forEach { launch { audioRepository.clearChapterAudio(it.id) } }
        }
        progressStore.clearBook(book.id)
        epubRepository.deleteBook(book.id)
    }
}
