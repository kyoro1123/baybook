package com.example.readio.ui.book

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.readio.domain.model.EpubBook
import com.example.readio.domain.model.Language
import com.example.readio.domain.repository.EpubRepository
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
)

/**
 * The decisions that belong to a book rather than to a moment of reading: what language
 * it is in, and whether to keep it.
 *
 * Chapters and the voice are not here. Moving between chapters and choosing who reads
 * are things a reader does while listening, so both live over the player.
 */
@HiltViewModel
class BookViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val epubRepository: EpubRepository,
    private val deleteBook: DeleteBookUseCase,
) : ViewModel() {

    private val bookId: String = checkNotNull(savedStateHandle["bookId"])

    private val _uiState = MutableStateFlow(BookUiState())
    val uiState = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            epubRepository.observeBook(bookId).filterNotNull().collect { book ->
                _uiState.update { it.copy(book = book) }
            }
        }
    }

    fun setLanguage(language: Language) {
        viewModelScope.launch { epubRepository.setLanguage(bookId, language) }
    }

    fun delete(onDone: () -> Unit) {
        val book = _uiState.value.book ?: return
        viewModelScope.launch { deleteBook(book); onDone() }
    }
}
