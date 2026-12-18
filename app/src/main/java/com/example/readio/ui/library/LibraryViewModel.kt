package com.example.readio.ui.library

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.readio.domain.repository.EpubRepository
import com.example.readio.ui.error.describe
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.combine
import com.example.readio.data.device.DeviceProfile
import com.example.readio.data.model.ModelPack
import com.example.readio.data.model.ModelStore
import com.example.readio.data.model.PackState
import com.example.readio.data.repository.ProgressStore
import kotlinx.coroutines.flow.map
import com.example.readio.domain.model.EpubBook
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val epubRepository: EpubRepository,
    progressStore: ProgressStore,
    models: ModelStore,
) : ViewModel() {

    /**
     * The voice is not on the phone yet. The shelf says so first thing — it is the
     * first screen of a fresh install, and nothing can be heard until this is done.
     */
    val needsVoice: StateFlow<Boolean> = models.state
        .map { DeviceProfile.supportsLocalModels && it[ModelPack.SPEECH] != PackState.Ready }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    /** Null until the first read from the database, so the empty state never flashes. */
    val books: StateFlow<List<EpubBook>?> = epubRepository.observeBooks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** How far through each book, from where it resumes; follows the reader as it listens. */
    val progress: StateFlow<Map<String, Float>> =
        combine(epubRepository.observeBooks(), progressStore.observePositions()) { books, positions ->
            books.associate { book ->
                val at = book.lastChapterId?.let { positions[book.id]?.get(it) } ?: 0
                book.id to book.progressAt(at)
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    private val _importing = MutableStateFlow(false)
    val importing = _importing.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()

    init {
        // A schema rebuild drops the library rows but leaves the EPUB files; bring them back.
        viewModelScope.launch { runCatching { epubRepository.refreshLibrary() } }
    }

    fun import(uri: Uri) {
        viewModelScope.launch {
            _importing.value = true
            try {
                epubRepository.importBook(uri)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Through the code table, never the exception text: "EPUB_DRM: 4f1c….epub"
                // is a log line, not something to put in front of a reader.
                _error.value = e.describe()
            } finally {
                _importing.value = false
            }
        }
    }

    fun clearError() { _error.value = null }
}
