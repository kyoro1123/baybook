package app.baybook.ui.library

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.baybook.data.device.DeviceProfile
import app.baybook.data.model.DownloadState
import app.baybook.data.model.ModelPack
import app.baybook.data.model.ModelStore
import app.baybook.data.repository.BookRepository
import app.baybook.data.repository.ProgressStore
import app.baybook.data.repository.SettingsStore
import app.baybook.data.update.UpdateStore
import app.baybook.domain.error.AppException
import app.baybook.domain.error.ErrorCode
import app.baybook.domain.model.Book
import app.baybook.domain.model.Language
import app.baybook.domain.model.Star
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val bookRepository: BookRepository,
    progressStore: ProgressStore,
    models: ModelStore,
    private val updates: UpdateStore,
    private val settings: SettingsStore,
) : ViewModel() {

    /**
     * The voice is not on the phone yet. The shelf says so first thing — it is the
     * first screen of a fresh install, and nothing can be heard until this is done.
     */
    val needsVoice: StateFlow<Boolean> = models.state
        .map { DeviceProfile.supportsLocalModels && it[ModelPack.SPEECH] != DownloadState.Ready }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    /** Percent of the voice that has arrived, while it is on its way. */
    val voiceDownload: StateFlow<Int?> = models.state
        .map { it[ModelPack.SPEECH]?.percent }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Null until the first read from the database, so the empty state never flashes. */
    val books: StateFlow<List<Book>?> = bookRepository.observeBooks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** How far through each book, from where it resumes; follows the reader as it listens. */
    val progress: StateFlow<Map<String, Float>> =
        combine(books.filterNotNull(), progressStore.observePositions()) { books, positions ->
            books.associate { book ->
                val at = book.lastChapterId?.let { positions[book.id]?.get(it) } ?: 0
                book.id to book.progressAt(at)
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val byTitle: StateFlow<Boolean> = settings.shelfByTitle
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    /** Null while nothing is being imported. */
    private val _importing = MutableStateFlow<ImportProgress?>(null)
    val importing = _importing.asStateFlow()

    private val _notice = MutableStateFlow<ImportNotice?>(null)
    val notice = _notice.asStateFlow()

    init {
        // Books on disk without a row come back, and books cleaned by an older pipeline
        // are cleaned again, before the shelf is trusted.
        viewModelScope.launch { runCatching { bookRepository.refreshLibrary() } }
    }

    /** A release that is out and not installed. */
    val update = updates.state

    fun checkForUpdate() = updates.check()

    fun dismissUpdate() = updates.dismiss()

    fun setStar(bookId: String, star: Star?) {
        viewModelScope.launch { bookRepository.setStar(bookId, star) }
    }

    fun setLanguage(bookId: String, language: Language) {
        viewModelScope.launch { bookRepository.setLanguage(bookId, language) }
    }

    fun delete(bookId: String) {
        viewModelScope.launch { bookRepository.deleteBook(bookId) }
    }

    fun setByTitle(byTitle: Boolean) {
        viewModelScope.launch { settings.setShelfByTitle(byTitle) }
    }

    /** One after another; a file that cannot be read does not keep the rest from the shelf. */
    fun import(uris: List<Uri>) {
        viewModelScope.launch {
            val failures = mutableListOf<ErrorCode>()
            for ((index, uri) in uris.withIndex()) {
                _importing.value = ImportProgress(index + 1, uris.size)
                try {
                    bookRepository.importBook(uri)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failures += (e as? AppException)?.code ?: ErrorCode.UNKNOWN
                    // The rest would not fit either.
                    if (failures.last() == ErrorCode.DISK_FULL) break
                }
            }
            _importing.value = null
            _notice.value = importNotice(failures, uris.size)
        }
    }

    fun clearNotice() { _notice.value = null }
}
