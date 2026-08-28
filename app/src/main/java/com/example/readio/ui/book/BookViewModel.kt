package com.example.readio.ui.book

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.readio.data.queue.ChapterCacheState
import com.example.readio.data.queue.SynthesisQueue
import com.example.readio.data.queue.SynthesisWorker
import com.example.readio.data.repository.ProgressStore
import com.example.readio.data.repository.SettingsStore
import com.example.readio.data.tts.SynthesisApi
import com.example.readio.domain.model.ClonedVoice
import com.example.readio.domain.model.EpubBook
import com.example.readio.domain.model.Language
import com.example.readio.domain.repository.EpubRepository
import com.example.readio.domain.usecase.DeleteBookUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ChapterRow(
    val id: String,
    val title: String,
    val cache: ChapterCacheState,
    /** The chapter the reader would land on if they opened the book now. */
    val resuming: Boolean,
)

data class BookUiState(
    val book: EpubBook? = null,
    /** Where opening the book would land — also where "cache the next N" starts. */
    val resumeChapterId: String? = null,
    /** Index of the chapter "cache the next N" counts from. */
    val cacheFrom: Int = 0,
    val chapters: List<ChapterRow> = emptyList(),
    /** What the server reports. Empty away from home, which is not the same as none. */
    val voices: List<ClonedVoice> = emptyList(),
    val voicesReachable: Boolean = true,
    val cacheCount: Int = DEFAULT_CACHE_AHEAD,
    /** Upper bound on the stepper: never more than is left to do. */
    val cacheCeiling: Int = 0,
    val notice: String? = null,
) {
    val canCache: Boolean get() = cacheCeiling > 0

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

const val DEFAULT_CACHE_AHEAD = 3
private const val MAX_CACHE_AHEAD = 10

/**
 * Everything about one book that is not reading it: which language it is in, which
 * voice reads it, what is cached, and how to get more cached.
 *
 * The reading screen deliberately has none of this. Settings that change what audio
 * means belong where the reader is not listening.
 */
@HiltViewModel
class BookViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    @param:ApplicationContext private val context: Context,
    private val epubRepository: EpubRepository,
    private val progress: ProgressStore,
    private val queue: SynthesisQueue,
    private val api: SynthesisApi,
    private val settings: SettingsStore,
    private val deleteBook: DeleteBookUseCase,
) : ViewModel() {

    private val bookId: String = checkNotNull(savedStateHandle["bookId"])

    private val _uiState = MutableStateFlow(BookUiState())
    val uiState = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            // collectLatest: changing the voice replaces the book, and the chapter states
            // still being watched belong to the voice it replaced.
            epubRepository.observeBook(bookId).filterNotNull().collectLatest(::watch)
        }
        viewModelScope.launch { loadVoices() }
    }

    private suspend fun watch(book: EpubBook) {
        val resumeId = progress.resumePoint(bookId)?.chapterId
        val from = book.chapters.indexOfFirst { it.id == resumeId }.coerceAtLeast(0)
        _uiState.update { it.copy(book = book, resumeChapterId = resumeId, cacheFrom = from) }
        queue.states(book).collectLatest { states ->
            // Bounded from where caching would actually start, so the stepper can never
            // promise more than the button will do.
            val ceiling = minOf(MAX_CACHE_AHEAD, queue.remainingUncached(book, from))
            _uiState.update { state ->
                state.copy(
                    chapters = book.chapters.map {
                        ChapterRow(
                            id = it.id,
                            title = it.title,
                            cache = states[it.id] ?: ChapterCacheState.Absent,
                            resuming = it.id == resumeId,
                        )
                    },
                    cacheCeiling = ceiling,
                    cacheCount = state.cacheCount.coerceAtMost(maxOf(1, ceiling)),
                )
            }
        }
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
                .onSuccess { list ->
                    _uiState.update { it.copy(voices = list, voicesReachable = true) }
                }
                .onFailure {
                    _uiState.update { it.copy(voicesReachable = false) }
                }
        }
    }

    fun setLanguage(language: Language) {
        viewModelScope.launch { epubRepository.setLanguage(bookId, language) }
    }

    /** Switching voice does not delete the old audio; it is still there if they switch back. */
    fun setVoice(voiceId: String) {
        viewModelScope.launch { epubRepository.setVoice(bookId, voiceId) }
    }

    fun setCacheCount(count: Int) = _uiState.update {
        it.copy(cacheCount = count.coerceIn(1, maxOf(1, it.cacheCeiling)))
    }

    /** From wherever reading left off, not from the top: that is what "next" means here. */
    fun cacheNext() {
        val state = _uiState.value
        val book = state.book ?: return
        viewModelScope.launch {
            val added = queue.enqueueNext(book, state.cacheFrom, state.cacheCount)
            SynthesisWorker.checkNow(context)
            _uiState.update {
                it.copy(notice = if (added > 0) "已加入队列 · $added 章" else "这些章节都已缓存或在队列中")
            }
        }
    }

    fun cancelChapter(chapterId: String) {
        val book = _uiState.value.book ?: return
        viewModelScope.launch { queue.cancel(chapterId, book.voice) }
    }

    fun delete(onDone: () -> Unit) {
        val book = _uiState.value.book ?: return
        viewModelScope.launch { deleteBook(book); onDone() }
    }

    fun dismissNotice() = _uiState.update { it.copy(notice = null) }
}
