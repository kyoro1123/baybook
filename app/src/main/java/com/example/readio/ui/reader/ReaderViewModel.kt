package com.example.readio.ui.reader

import android.content.ComponentName
import android.content.Context
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.example.readio.PlaybackService
import com.example.readio.domain.engine.SentenceTiming
import com.example.readio.domain.manager.AudioDownloadManager
import com.example.readio.domain.model.AudioSource
import com.example.readio.domain.model.Chapter
import com.example.readio.domain.model.ChapterAudioStatus
import com.example.readio.domain.model.EpubBook
import com.example.readio.domain.model.Language
import com.example.readio.domain.model.ReadingPosition
import com.example.readio.domain.model.ReadingPreferences
import com.example.readio.domain.model.TtsConfig
import com.example.readio.domain.repository.AudioRepository
import com.example.readio.domain.repository.ChapterAudioState
import com.example.readio.domain.repository.EpubRepository
import com.example.readio.domain.repository.ReadingProgressRepository
import com.example.readio.domain.repository.SettingsRepository
import com.example.readio.domain.translation.TranslationEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import javax.inject.Inject
import kotlin.coroutines.resume

data class TranslationState(
    val source: String,
    val translated: String? = null,
    val loading: Boolean = true,
    val failed: Boolean = false,
)

data class ReaderUiState(
    val bookTitle: String = "",
    val chapterTitle: String = "",
    val chapter: Chapter? = null,
    /** Where the voice is. Written only by [setPlaybackSentence]. */
    val playbackSentence: Int = 0,
    /** Whether the wheel tracks playback. Written only by gestures and explicit commands. */
    val following: Boolean = true,
    val isLoading: Boolean = true,
    val isPlaying: Boolean = false,
    val error: String? = null,
    val audioGenerating: Boolean = false,
    val audioProgress: Float = 0f,
    val audioError: String? = null,
    val translation: TranslationState? = null,
    /** Non-null only for the server engine; drives the download button. */
    val batchStatus: ChapterAudioStatus? = null,
    val showStatusCard: Boolean = false,
) {
    val playbackChunk: Int get() = chapter?.grouping?.chunkOf(playbackSentence) ?: 0
}

@HiltViewModel
class ReaderViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    @ApplicationContext private val context: Context,
    private val epubRepository: EpubRepository,
    private val progressRepository: ReadingProgressRepository,
    private val settingsRepository: SettingsRepository,
    private val audioRepository: AudioRepository,
    private val translationEngine: TranslationEngine,
    private val downloadManager: AudioDownloadManager,
) : ViewModel() {

    val bookId: String = checkNotNull(savedStateHandle["bookId"])
    private val startChapterId: String? = savedStateHandle["startChapterId"]

    private val _uiState = MutableStateFlow(ReaderUiState())
    val uiState = _uiState.asStateFlow()

    val readingPrefs = settingsRepository.reading
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ReadingPreferences())

    /**
     * What the player is currently fed. Only the two facts the view model needs to turn a
     * playback position into a sentence — not the audio itself.
     */
    private sealed interface Playing {
        /** One file per sentence; playlist index + [offset] is the sentence index. */
        data class Sentences(val offset: Int) : Playing

        /** One file for the chapter; position maps to a sentence through [timings]. */
        data class Whole(val timings: List<SentenceTiming>) : Playing
    }

    private var playing: Playing? = null
    private var audioJob: Job? = null
    private var trackJob: Job? = null
    private var statusJob: Job? = null
    private var translateJob: Job? = null

    private lateinit var player: MediaController

    private val playerListener = object : Player.Listener {
        override fun onMediaItemTransition(item: MediaItem?, reason: Int) {
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) return
            val current = playing
            if (current is Playing.Sentences) {
                setPlaybackSentence(player.currentMediaItemIndex + current.offset)
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _uiState.update { it.copy(isPlaying = isPlaying) }
            if (isPlaying) startPositionTracking() else trackJob?.cancel()
        }

        override fun onPlaybackStateChanged(state: Int) {
            if (state == Player.STATE_ENDED) {
                trackJob?.cancel()
                _uiState.update { it.copy(isPlaying = false) }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            _uiState.update { it.copy(isPlaying = false, audioError = error.message) }
        }
    }

    init {
        viewModelScope.launch {
            player = connectToService()
            player.addListener(playerListener)

            settingsRepository.tts
                .map { it.speechRate }
                .distinctUntilChanged()
                .onEach { player.setPlaybackSpeed(it) }
                .launchIn(viewModelScope)

            // Chunk size only regroups the display. It never reloads the chapter, never
            // touches audio, and never moves the reading position.
            readingPrefs
                .map { it.chunkSize }
                .distinctUntilChanged()
                .onEach { size -> regroup(size) }
                .launchIn(viewModelScope)

            val book = epubRepository.observeBooks()
                .mapNotNull { list -> list.find { it.id == bookId } }
                .first()

            val position = startChapterId?.let { ReadingPosition(bookId, it, 0) }
                ?: progressRepository.getPosition(bookId)
                ?: ReadingPosition(bookId, book.chapters.first().id, 0)
            loadChapter(book, position)
        }
    }

    // ── Wheel ─────────────────────────────────────────────────────────────────

    /** The first touch on the wheel hands scroll ownership to the reader. */
    fun onUserScroll() {
        if (_uiState.value.following) _uiState.update { it.copy(following = false) }
    }

    /** The "back to playing" pill. */
    fun onFollowAgain() = _uiState.update { it.copy(following = true) }

    /**
     * Tapping the chunk being spoken translates it; tapping any other chunk seeks
     * there and resumes following.
     */
    fun onChunkTap(chunk: Int) {
        val state = _uiState.value
        if (state.following && chunk == state.playbackChunk) {
            translate(chunk)
            return
        }
        val chapter = state.chapter ?: return
        _uiState.update { it.copy(following = true, translation = null) }
        seekToSentence(chapter.grouping.firstSentenceOf(chunk))
    }

    // ── Transport ─────────────────────────────────────────────────────────────

    fun onPlayPause() {
        when {
            player.isPlaying -> player.pause()
            player.mediaItemCount > 0 -> player.play()
            else -> play(from = _uiState.value.playbackSentence)
        }
    }

    private fun seekToSentence(sentence: Int) {
        setPlaybackSentence(sentence)
        when (val current = playing) {
            is Playing.Whole -> {
                player.seekTo(0, current.timings.getOrNull(sentence)?.startMs ?: 0L)
                if (!player.isPlaying) player.play()
            }

            is Playing.Sentences -> {
                val item = sentence - current.offset
                if (item in 0 until player.mediaItemCount) {
                    player.seekTo(item, 0L)
                    if (!player.isPlaying) player.play()
                } else {
                    play(from = sentence)   // outside the synthesised window
                }
            }

            null -> Unit   // nothing loaded yet; the next play() starts here
        }
    }

    private fun play(from: Int) {
        val chapter = _uiState.value.chapter ?: return
        val metadata = MediaMetadata.Builder()
            .setTitle(_uiState.value.chapterTitle)
            .setArtist(_uiState.value.bookTitle)
            .build()

        audioJob?.cancel()
        stopPlayback()
        _uiState.update { it.copy(audioGenerating = true, audioProgress = 0f) }

        audioJob = viewModelScope.launch {
            val config = effectiveTtsConfig()
            var started = false
            val pending = mutableListOf<MediaItem>()

            audioRepository.getChapterAudio(chapter, config, from).collect { state ->
                when (state) {
                    is ChapterAudioState.Generating ->
                        if (!started) _uiState.update {
                            it.copy(audioProgress = state.done.toFloat() / state.total.coerceAtLeast(1))
                        }

                    is ChapterAudioState.SentenceReady -> {
                        val item = mediaItem(state.file, metadata)
                        if (started) {
                            player.addMediaItem(item)
                        } else {
                            pending += item
                            // Start on a small buffer so the reader hears something within
                            // a couple of seconds rather than after the whole chapter.
                            if (pending.size >= BUFFER_SENTENCES) {
                                playing = Playing.Sentences(offset = from)
                                player.setMediaItems(pending, 0, 0L)
                                player.prepare()
                                player.play()
                                started = true
                                _uiState.update { it.copy(audioGenerating = false) }
                            }
                        }
                    }

                    is ChapterAudioState.Ready -> {
                        when (val source = state.audio.source) {
                            is AudioSource.PerSentence -> {
                                playing = Playing.Sentences(state.audio.playlistOffset)
                                if (!started) {
                                    player.setMediaItems(source.files.map { mediaItem(it, metadata) }, 0, 0L)
                                }
                            }

                            is AudioSource.SingleFile -> {
                                playing = Playing.Whole(source.timings)
                                if (!started) {
                                    player.setMediaItems(listOf(mediaItem(source.audioFile, metadata)))
                                    player.seekTo(0, source.timings.getOrNull(from)?.startMs ?: 0L)
                                }
                            }
                        }
                        if (!started) {
                            player.prepare()
                            player.play()
                        }
                        _uiState.update { it.copy(audioGenerating = false) }
                    }

                    is ChapterAudioState.Error ->
                        _uiState.update { it.copy(audioGenerating = false, audioError = state.message) }
                }
            }
        }
    }

    /**
     * For a single-file chapter the sentence has to be recovered from the playback
     * position. Timings are sorted, so this is a binary search on a 250 ms tick that
     * only runs while audio is actually playing.
     */
    private fun startPositionTracking() {
        val current = playing as? Playing.Whole ?: return
        trackJob?.cancel()
        trackJob = viewModelScope.launch {
            while (true) {
                setPlaybackSentence(sentenceAt(current.timings, player.currentPosition))
                delay(TRACK_INTERVAL_MS)
            }
        }
    }

    /** The single writer of playback position — nothing else may set it. */
    private fun setPlaybackSentence(sentence: Int) {
        val state = _uiState.value
        if (sentence == state.playbackSentence) return
        val chapter = state.chapter ?: return
        _uiState.update { it.copy(playbackSentence = sentence, translation = null) }
        viewModelScope.launch {
            progressRepository.savePosition(ReadingPosition(bookId, chapter.id, sentence))
        }
    }

    // ── Synthesis ─────────────────────────────────────────────────────────────

    fun onCacheChapter() {
        val chapter = _uiState.value.chapter ?: return
        _uiState.update { it.copy(showStatusCard = true, translation = null) }
        viewModelScope.launch { downloadManager.download(chapter, effectiveTtsConfig()) }
    }

    fun onShowStatusCard() = _uiState.update { it.copy(showStatusCard = true, translation = null) }

    fun dismissStatusCard() = _uiState.update { it.copy(showStatusCard = false) }

    fun onClearChapterAudio() {
        val chapter = _uiState.value.chapter ?: return
        stopPlayback()
        viewModelScope.launch { downloadManager.clearChapter(chapter.id, effectiveTtsConfig()) }
        _uiState.update { it.copy(showStatusCard = false) }
    }

    fun dismissAudioError() = _uiState.update { it.copy(audioError = null) }

    // ── Translation ───────────────────────────────────────────────────────────

    private fun translate(chunk: Int) {
        val chapter = _uiState.value.chapter ?: return
        val range = chapter.grouping.sentenceRange(chunk)
        val text = chapter.text.span(range.first, range.last + 1).trim()
        if (text.isBlank()) return

        if (_uiState.value.translation?.source == text) {
            _uiState.update { it.copy(translation = null) }
            return
        }

        translateJob?.cancel()
        _uiState.update { it.copy(translation = TranslationState(source = text), showStatusCard = false) }
        translateJob = viewModelScope.launch {
            // With only two languages the direction is fully determined by the book.
            val source = chapter.language
            val target = if (source == Language.EN) Language.ZH else Language.EN
            val result = runCatching { translationEngine.translate(text, target.code, source.code) }
            _uiState.update { state ->
                if (state.translation?.source != text) return@update state
                state.copy(
                    translation = state.translation.copy(
                        translated = result.getOrNull(),
                        loading = false,
                        failed = result.getOrNull() == null,
                    )
                )
            }
        }
    }

    fun dismissTranslation() = _uiState.update { it.copy(translation = null) }

    // ── Chapter lifecycle ─────────────────────────────────────────────────────

    private suspend fun loadChapter(book: EpubBook, position: ReadingPosition) {
        audioJob?.cancel()
        statusJob?.cancel()
        stopPlayback()
        _uiState.update {
            it.copy(
                isLoading = true, error = null, following = true,
                translation = null, batchStatus = null, showStatusCard = false,
            )
        }
        val chunkSize = settingsRepository.reading().chunkSize
        runCatching { epubRepository.loadChapter(position.bookId, position.chapterId, chunkSize) }
            .onSuccess { chapter ->
                _uiState.update {
                    it.copy(
                        bookTitle = book.title,
                        chapterTitle = chapter.title,
                        chapter = chapter,
                        playbackSentence = position.sentenceIndex
                            .coerceIn(0, (chapter.text.sentenceCount - 1).coerceAtLeast(0)),
                        isLoading = false,
                    )
                }
                progressRepository.savePosition(position)
                observeBatchStatus(chapter)
            }
            .onFailure { e -> _uiState.update { it.copy(error = e.message, isLoading = false) } }
    }

    /** Regrouping is pure: same sentences, new chunk boundaries, same reading position. */
    private fun regroup(chunkSize: Int) {
        val chapter = _uiState.value.chapter ?: return
        _uiState.update { it.copy(chapter = chapter.copy(grouping = chapter.text.group(chunkSize))) }
    }

    private fun observeBatchStatus(chapter: Chapter) {
        statusJob?.cancel()
        statusJob = viewModelScope.launch {
            val config = effectiveTtsConfig()
            if (!config.isBatchProvider) {
                _uiState.update { it.copy(batchStatus = null) }
                return@launch
            }
            downloadManager.ensureStatusChecked(chapter.id, config)
            downloadManager.status(config, chapter.id).collect { status ->
                _uiState.update {
                    it.copy(
                        batchStatus = status,
                        showStatusCard =
                            if (status is ChapterAudioStatus.Downloaded) false else it.showStatusCard
                    )
                }
            }
        }
    }

    /** Language comes from the chapter, never from a setting (decision D8). */
    private suspend fun effectiveTtsConfig(): TtsConfig {
        val config = settingsRepository.tts()
        val language = _uiState.value.chapter?.language ?: return config
        return config.copy(language = language)
    }

    // ── Player plumbing ───────────────────────────────────────────────────────

    private fun mediaItem(file: File, metadata: MediaMetadata): MediaItem =
        MediaItem.Builder().setUri(file.toUri()).setMediaMetadata(metadata).build()

    private fun stopPlayback() {
        trackJob?.cancel()
        if (::player.isInitialized) {
            player.stop()
            player.clearMediaItems()
        }
        playing = null
        _uiState.update { it.copy(isPlaying = false, audioGenerating = false) }
    }

    private suspend fun connectToService(): MediaController {
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        return suspendCancellableCoroutine { cont ->
            val future = MediaController.Builder(context, token).buildAsync()
            future.addListener({ cont.resume(future.get()) }, ContextCompat.getMainExecutor(context))
            cont.invokeOnCancellation { future.cancel(false) }
        }
    }

    override fun onCleared() {
        audioJob?.cancel()
        trackJob?.cancel()
        statusJob?.cancel()
        translateJob?.cancel()
        if (::player.isInitialized) {
            player.stop()
            player.clearMediaItems()
            player.release()
        }
    }

    private companion object {
        const val TRACK_INTERVAL_MS = 250L
        /** Sentences to synthesise before starting playback. */
        const val BUFFER_SENTENCES = 2
    }
}

/** Last timing whose start is at or before [positionMs]. Timings are sorted. */
internal fun sentenceAt(timings: List<SentenceTiming>, positionMs: Long): Int {
    var low = 0
    var high = timings.lastIndex
    var found = 0
    while (low <= high) {
        val mid = (low + high) ushr 1
        if (timings[mid].startMs <= positionMs) {
            found = mid
            low = mid + 1
        } else {
            high = mid - 1
        }
    }
    return found
}
