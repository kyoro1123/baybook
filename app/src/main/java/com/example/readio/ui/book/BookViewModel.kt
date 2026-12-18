package com.example.readio.ui.book

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.readio.domain.model.EpubBook
import com.example.readio.domain.model.Language
import com.example.readio.domain.model.megabytes
import com.example.readio.domain.repository.EpubRepository
import com.example.readio.domain.usecase.BookAudio
import com.example.readio.domain.usecase.DeleteBookUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class BookUiState(
    val book: EpubBook? = null,
    /** What this book's audio weighs, on the button that offers to reclaim it. */
    val audioBytes: Long = 0,
    /** A one-off message for the snackbar; persistent state never travels this way. */
    val notice: String? = null,
)

/**
 * The decisions that belong to a book rather than to a moment of reading: what language
 * it is in, and whether to keep it and its audio.
 *
 * Chapters and the voice are not here. Moving between chapters and choosing who reads
 * are things a reader does while listening, so both live over the player.
 */
@HiltViewModel
class BookViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val epubRepository: EpubRepository,
    private val deleteBook: DeleteBookUseCase,
    private val bookAudio: BookAudio,
) : ViewModel() {

    private val bookId: String = checkNotNull(savedStateHandle["bookId"])

    private val _uiState = MutableStateFlow(BookUiState())
    val uiState = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            epubRepository.observeBook(bookId).filterNotNull().collect { book ->
                _uiState.update { it.copy(book = book) }
                measureAudio()
            }
        }
    }

    fun setLanguage(language: Language) {
        viewModelScope.launch { epubRepository.setLanguage(bookId, language) }
    }

    private fun measureAudio() {
        val book = _uiState.value.book ?: return
        viewModelScope.launch {
            val bytes = bookAudio.bytes(book)
            _uiState.update { it.copy(audioBytes = bytes) }
        }
    }

    /**
     * Reclaiming the space this book's audio takes, and nothing else.
     *
     * Without it, freeing three hundred megabytes meant either wiping every book's audio
     * or deleting the book and losing where you were. Progress, language and voice all
     * stay exactly as they were — the chapters simply need synthesising again.
     */
    fun clearAudio() {
        val book = _uiState.value.book ?: return
        viewModelScope.launch {
            val freed = _uiState.value.audioBytes.megabytes
            bookAudio.clear(book)
            _uiState.update { it.copy(audioBytes = 0, notice = "已清除本书音频 · 释放 $freed MB") }
        }
    }

    fun dismissNotice() = _uiState.update { it.copy(notice = null) }

    fun delete(onDone: () -> Unit) {
        val book = _uiState.value.book ?: return
        viewModelScope.launch { deleteBook(book); onDone() }
    }
}
