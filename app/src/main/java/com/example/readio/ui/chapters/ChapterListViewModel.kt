package com.example.readio.ui.chapters

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.readio.domain.model.ChapterIndex
import com.example.readio.domain.repository.EpubRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

data class ChapterListUiState(
    val bookTitle: String = "",
    val chapters: List<ChapterIndex> = emptyList(),
    val isLoading: Boolean = true,
)

@HiltViewModel
class ChapterListViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    epubRepository: EpubRepository,
) : ViewModel() {

    private val bookId: String = checkNotNull(savedStateHandle["bookId"])

    val uiState: StateFlow<ChapterListUiState> = epubRepository.observeBooks()
        .map { books ->
            val book = books.find { it.id == bookId }
            ChapterListUiState(
                bookTitle = book?.title ?: "",
                chapters = book?.chapters ?: emptyList(),
                isLoading = book == null,
            )
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ChapterListUiState())
}
