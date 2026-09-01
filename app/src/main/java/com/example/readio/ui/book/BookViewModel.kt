package com.example.readio.ui.book

import androidx.lifecycle.SavedStateHandle
import com.example.readio.domain.model.megabytes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.readio.data.repository.SettingsStore
import com.example.readio.data.tts.SynthesisApi
import com.example.readio.data.tts.VoicePreview
import com.example.readio.domain.model.ClonedVoice
import com.example.readio.domain.model.EpubBook
import com.example.readio.domain.model.Language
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
    /** What the server reports. Empty away from home, which is not the same as none. */
    val voices: List<ClonedVoice> = emptyList(),
    val voicesReachable: Boolean = true,
    /** The voice whose reference recording is being fetched or played. */
    val previewing: String? = null,
    /** What this book's audio weighs, on the button that offers to reclaim it. */
    val audioBytes: Long = 0,
    /** A one-off message for the snackbar; persistent state never travels this way. */
    val notice: String? = null,
) {
    /**
     * The book keeps its voice whether or not the server can be reached, so the voice it
     * is set to always has a row — otherwise an unreachable server looks like a book
     * with nothing selected at all.
     */
    val voiceOptions: List<ClonedVoice>
        get() {
            val current = book?.voiceId.orEmpty()
            if (current.isEmpty() || voices.any { it.id == current }) return voices
            return voices + ClonedVoice(current, current)
        }
}

/**
 * The three decisions that belong to a book rather than to a moment of reading: what
 * language it is in, whose voice reads it, and whether to keep it.
 *
 * Chapters are not here. Moving between them is something a reader does while
 * listening, so that list lives over the player.
 */
@HiltViewModel
class BookViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val epubRepository: EpubRepository,
    private val api: SynthesisApi,
    private val settings: SettingsStore,
    private val deleteBook: DeleteBookUseCase,
    private val bookAudio: BookAudio,
    private val preview: VoicePreview,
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
        viewModelScope.launch { loadVoices() }
    }

    /**
     * Re-read whenever the server address changes, so configuring one in settings and
     * coming back here does not leave a list that is empty for no visible reason.
     */
    private suspend fun loadVoices() {
        settings.server.collect { server ->
            if (!server.isConfigured) {
                _uiState.update { it.copy(voices = emptyList(), voicesReachable = false) }
                return@collect
            }
            runCatching { api.listVoices(server) }
                .onSuccess { list -> _uiState.update { it.copy(voices = list, voicesReachable = true) } }
                .onFailure { _uiState.update { it.copy(voicesReachable = false) } }
        }
    }

    fun setLanguage(language: Language) {
        viewModelScope.launch { epubRepository.setLanguage(bookId, language) }
    }

    /** Switching voice does not delete the old audio; it is still there if they switch back. */
    fun setVoice(voiceId: String) {
        preview.stop()
        viewModelScope.launch { epubRepository.setVoice(bookId, voiceId) }
    }

    /** A few seconds of the reference recording — the thing the choice is actually about. */
    fun previewVoice(voiceId: String) {
        viewModelScope.launch {
            val server = settings.server()
            if (!server.isConfigured) return@launch
            _uiState.update { it.copy(previewing = voiceId) }
            runCatching { preview.play(server, voiceId) }
                .onFailure { _uiState.update { s -> s.copy(voicesReachable = false) } }
            _uiState.update { it.copy(previewing = null) }
        }
    }

    override fun onCleared() = preview.stop()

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
     * The one thing missing until now: without it, freeing three hundred megabytes meant
     * either wiping every book's audio or deleting the book and losing where you were.
     * Progress, language and voice all stay exactly as they were — the chapters simply
     * need synthesising again before they will play.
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
