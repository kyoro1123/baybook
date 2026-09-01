package com.example.readio.ui.reader

import android.content.ComponentName
import android.content.Context
import android.os.StatFs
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
import com.example.readio.data.queue.ChapterCacheState
import com.example.readio.data.queue.SynthesisQueue
import com.example.readio.data.queue.SynthesisWorker
import com.example.readio.data.repository.ProgressStore
import com.example.readio.data.repository.SettingsStore
import com.example.readio.domain.model.AudioSource
import com.example.readio.domain.model.Chapter
import com.example.readio.domain.model.EpubBook
import com.example.readio.domain.model.ReadingPosition
import com.example.readio.domain.model.ReadingPreferences
import com.example.readio.domain.model.VoiceSpec
import com.example.readio.domain.reader.ReaderCommand
import com.example.readio.domain.reader.ReaderEvent
import com.example.readio.domain.reader.ReaderState
import com.example.readio.domain.reader.on
import com.example.readio.domain.repository.AudioRepository
import com.example.readio.domain.repository.ChapterAudioState
import com.example.readio.domain.repository.EpubRepository
import com.example.readio.domain.translation.TranslationEngine
import com.example.readio.ui.error.describe
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import javax.inject.Inject
import kotlin.coroutines.resume

/** What "读到这里就别念了" can mean: a span of minutes, or the end of what you are on. */
enum class SleepOption(val label: String, val minutes: Int?) {
    OFF("关闭", null),
    M15("15 分钟", 15),
    M30("30 分钟", 30),
    M60("60 分钟", 60),
    CHAPTER("本章结束", null),
}

/**
 * One by default, ten at most.
 *
 * A chapter costs the server hours, so the default is the smallest thing that is still
 * useful: the next one. Asking for more is a deliberate act — the stepper is right
 * there, and the button says what it will cost before it is pressed.
 */
private const val DEFAULT_CACHE_AHEAD = 1
private const val MAX_CACHE_AHEAD = 10

data class TranslationState(
    val source: String,
    val translated: String? = null,
    val loading: Boolean = true,
    /** What went wrong, in words the reader can act on. Null while loading or on success. */
    val failure: String? = null,
)

data class ReaderUiState(
    val bookTitle: String = "",
    val chapterTitle: String = "",
    val chapter: Chapter? = null,
    val reader: ReaderState = ReaderState(),
    val isLoading: Boolean = true,
    val error: String? = null,
    /** Cloned voice with nothing cached: playback is unavailable until it is. */
    val needsCaching: Boolean = false,
    val synthesising: Boolean = false,
    val translation: TranslationState? = null,
    /** Milliseconds left in this chapter, when the audio timeline is known. */
    val remainingMs: Long? = null,
    /** A one-off message for the snackbar; persistent state never travels this way. */
    val notice: String? = null,
    /** How many chapters "cache the next N" would take, and the most it may take. */
    val cacheCount: Int = DEFAULT_CACHE_AHEAD,
    val cacheCeiling: Int = 0,
    /** What that many chapters would cost, worked out before the button is pressed. */
    val cacheMegabytes: Long = 0,
) {
    val chunk: Int get() = chapter?.grouping?.chunkOf(reader.sentence) ?: 0
    /**
     * How much of this chapter is left.
     *
     * Time when the timeline is known — a downloaded chapter carries one — and the
     * sentence count when it is not, because the built-in voice makes the audio as it
     * goes and any minute figure before then would be invented. Never elapsed-of-total:
     * what a listener wants to know is whether there is time to finish.
     */
    val positionLabel: String
        get() {
            val total = chapter?.text?.sentenceCount ?: 0
            if (total == 0) return ""
            // Why the play button is grey. Said here rather than in a band of its own:
            // the play button must not change shape, so something has to explain it,
            // and this line is already on screen saying what state the chapter is in.
            if (needsCaching) return "尚未缓存"
            remainingMs?.let { return "剩余 ${formatRemaining(it)}" }
            return "${reader.sentence + 1}/$total"
        }

    val progress: Float
        get() {
            val total = chapter?.text?.sentenceCount ?: 0
            return if (total > 1) reader.sentence.toFloat() / (total - 1) else 0f
        }
}

@HiltViewModel
class ReaderViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    @param:ApplicationContext private val context: Context,
    private val epubRepository: EpubRepository,
    private val progress: ProgressStore,
    private val settings: SettingsStore,
    private val audioRepository: AudioRepository,
    private val translationEngine: TranslationEngine,
    private val queue: SynthesisQueue,
) : ViewModel() {

    val bookId: String = checkNotNull(savedStateHandle["bookId"])
    private val startChapterId: String? = savedStateHandle["startChapterId"]

    private val _uiState = MutableStateFlow(ReaderUiState())
    val uiState = _uiState.asStateFlow()

    private val _chapters = MutableStateFlow<List<ChapterRow>>(emptyList())
    val chapters = _chapters.asStateFlow()

    private val _sleep = MutableStateFlow(SleepOption.OFF)
    val sleep = _sleep.asStateFlow()

    val speechRate = settings.speechRate
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 1f)

    val readingPrefs = settings.reading
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ReadingPreferences())

    private var book: EpubBook? = null
    private var voice: VoiceSpec = VoiceSpec()
    private var sentenceStartsMs: LongArray = LongArray(0)
    private var playlistOffset = 0
    private var perSentence = true

    /** False while on-device synthesis is still appending to the playlist. */
    private var audioComplete = true
    private var drained = false

    private var audioJob: Job? = null
    private var trackJob: Job? = null
    private var translateJob: Job? = null
    private var sleepJob: Job? = null
    private var cacheJob: Job? = null

    private lateinit var player: MediaController

    private val playerListener = object : Player.Listener {
        override fun onMediaItemTransition(item: MediaItem?, reason: Int) {
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) return
            if (perSentence) send(ReaderEvent.PlaybackAdvanced(player.currentMediaItemIndex + playlistOffset))
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) startTracking() else trackJob?.cancel()
        }

        override fun onPlaybackStateChanged(state: Int) {
            if (state != Player.STATE_ENDED) return
            trackJob?.cancel()
            // On-device synthesis feeds the playlist as it goes, so running dry is not
            // the end of the chapter — only the end of what has been made so far.
            if (audioComplete) send(ReaderEvent.ChapterEnded) else drained = true
        }

        override fun onPlayerError(error: PlaybackException) {
            _uiState.update { it.copy(error = error.message) }
        }
    }

    init {
        viewModelScope.launch { observeChapters() }
        viewModelScope.launch {
            val controller = connectToService()
            if (controller == null) {
                _uiState.update { it.copy(isLoading = false, error = "无法连接播放服务") }
                return@launch
            }
            player = controller
            player.addListener(playerListener)

            settings.speechRate
                .onEach { player.setPlaybackSpeed(it) }
                .launchIn(viewModelScope)

            // Chunk size only regroups the display: same sentences, same position.
            readingPrefs
                .map { it.chunkSize }
                .distinctUntilChanged()
                .onEach(::regroup)
                .launchIn(viewModelScope)

            observeBook()
        }
    }

    /**
     * The book is watched, not sampled. Voice and language live on the book and are set
     * on the detail screen, which is one tap away and comes straight back here — a value
     * read once at open would leave this screen playing the previous voice and
     * translating in the previous direction.
     */
    private suspend fun observeBook() {
        epubRepository.observeBook(bookId)
            .filterNotNull()
            .distinctUntilChanged()
            .collect { loaded ->
                val previous = book
                book = loaded
                voice = loaded.voice
                _uiState.update { it.copy(bookTitle = loaded.title) }
                when {
                    previous == null -> loadChapter(openingChapter(loaded))
                    // A different voice is different audio; the chapter has to be reloaded
                    // for it, and whatever was playing belonged to the old one.
                    previous.voice != loaded.voice ->
                        _uiState.value.chapter?.let { loadChapter(it.id) }
                }
            }
    }

    /**
     * The chapter list, kept live independently of what is being read: a download
     * finishing has to show up in the sheet whether or not it is this chapter.
     */
    private suspend fun observeChapters() {
        epubRepository.observeBook(bookId).filterNotNull().collectLatest { loaded ->
            queue.states(loaded).collect { states ->
                // Read here rather than watched: progress changes as this reader listens,
                // and the sheet is built fresh each time it opens.
                val read = progress.sentencesReadPerChapter(bookId)
                _chapters.value = loaded.chapters.map {
                    ChapterRow(
                        id = it.id,
                        title = it.title,
                        cache = states[it.id] ?: ChapterCacheState.Absent,
                        sentenceCount = it.sentenceCount,
                        sentencesRead = read[it.id] ?: 0,
                    )
                }
            }
        }
    }

    private suspend fun openingChapter(book: EpubBook): String =
        startChapterId ?: progress.resumeChapter(bookId) ?: book.chapters.first().id

    // ── Events in ─────────────────────────────────────────────────────────────

    fun onTouchDown() = send(ReaderEvent.TouchDown)
    fun onTouchUp() = send(ReaderEvent.TouchUp)
    fun onPlayPause() = send(ReaderEvent.PlayPause)

    fun onScrolledToChunk(chunk: Int) {
        val grouping = _uiState.value.chapter?.grouping ?: return
        send(ReaderEvent.Scrolled(grouping.firstSentenceOf(chunk)))
    }

    fun onLongPressChunk(chunk: Int) = send(ReaderEvent.LongPress(chunk))

    /** ⏮ restarts the chapter, or steps back when already near its start. */
    fun onPrevious() {
        val chapter = _uiState.value.chapter ?: return
        if (_uiState.value.reader.sentence > NEAR_START_SENTENCES) {
            send(ReaderEvent.Jump(0))
        } else {
            moveChapter(chapter.indexInBook - 1, autoPlay = _uiState.value.reader.playing)
        }
    }

    fun onNext() {
        val chapter = _uiState.value.chapter ?: return
        moveChapter(chapter.indexInBook + 1, autoPlay = _uiState.value.reader.playing)
    }

    /** Running out of chapter is not a reason to stop listening — unless asked to be. */
    private fun advance() {
        if (_sleep.value == SleepOption.CHAPTER) {
            _sleep.value = SleepOption.OFF
            return
        }
        val chapter = _uiState.value.chapter ?: return
        // From the top: having just finished the previous chapter, a saved position left
        // over from browsing this one earlier would be a strange place to land.
        moveChapter(chapter.indexInBook + 1, autoPlay = true, fromStart = true)
    }

    /**
     * How far ahead caching may reach: to the end of the book, capped. Deliberately not
     * "how many are still uncached" — that would mean stat-ing every chapter to draw a
     * stepper, and the badges in the list already say which ones are there.
     */
    private fun cacheCeiling(fromIndex: Int): Int =
        if (voice.isBuiltIn) 0
        else minOf(MAX_CACHE_AHEAD, (book?.chapters?.size ?: 0) - fromIndex)

    /** Chapter navigation keeps listening: jumping is not a request to stop. */
    fun openChapter(chapterId: String) {
        val playing = _uiState.value.reader.playing
        viewModelScope.launch { loadChapter(chapterId, autoPlay = playing, fromStart = true) }
    }

    /**
     * Dropping a chapter, and saying so.
     *
     * The badge going quiet is not an answer — it looks the same as a tap that missed.
     * Cancelling is a one-off event, which is what the snackbar layer is for, and the
     * estimate is redrawn because a chapter just left the queue.
     */
    fun cancelChapterCache(chapterId: String) {
        viewModelScope.launch {
            queue.cancel(chapterId, voice)
            val title = _chapters.value.firstOrNull { it.id == chapterId }?.title
            _uiState.update { it.copy(notice = "已取消合成 · ${title ?: "该章"}") }
            estimate()
        }
    }

    fun setCacheCount(count: Int) {
        _uiState.update { it.copy(cacheCount = count.coerceIn(1, maxOf(1, it.cacheCeiling))) }
        estimate()
    }

    /**
     * The cost of the button, kept current beside it.
     *
     * Deciding to spend two hundred megabytes is a decision the reader should get to
     * make before pressing, not read in a message afterwards. It counts only chapters
     * that would actually be fetched, so it drops to nothing once they are all cached —
     * which is also the honest answer to "what would this do".
     */
    private fun estimate() {
        val book = book ?: return
        val chapter = _uiState.value.chapter ?: return
        viewModelScope.launch {
            val plan = queue.plan(book, chapter.indexInBook, _uiState.value.cacheCount, freeBytes())
            _uiState.update { it.copy(cacheMegabytes = plan.megabytes) }
        }
    }

    /** From the chapter being read: that is what "next" means with a player open. */
    fun cacheNext() {
        val book = book ?: return
        val chapter = _uiState.value.chapter ?: return
        val count = _uiState.value.cacheCount
        viewModelScope.launch {
            val plan = queue.plan(book, chapter.indexInBook, count, freeBytes())
            if (!plan.fits) {
                // Refused before anything is queued: discovering there is no room after
                // hours of server time would waste the server's work as well as the wait.
                _uiState.update { it.copy(notice = "存储空间不足，需要约 ${plan.megabytes} MB") }
                return@launch
            }
            val added = queue.enqueueNext(book, chapter.indexInBook, count)
            SynthesisWorker.checkNow(context)
            _uiState.update {
                it.copy(
                    notice = if (added > 0) "已加入队列 · $added 章"
                    else "这些章节都已缓存或在队列中",
                )
            }
            estimate()
        }
    }

    private fun freeBytes(): Long =
        runCatching { StatFs(context.filesDir.path).availableBytes }.getOrDefault(Long.MAX_VALUE)

    // ── Preferences reachable from the player ─────────────────────────────────

    fun setFontSize(size: Int) = edit { settings.setFontSize(size) }
    fun setChunkSize(size: Int) = edit { settings.setChunkSize(size) }
    fun setSpeechRate(rate: Float) = edit { settings.setSpeechRate(rate) }

    private fun edit(block: suspend () -> Unit) { viewModelScope.launch { block() } }

    /**
     * The timer lives with the reading screen, so leaving it cancels the countdown.
     * That matches what it is for: a decision made while listening, in the moment.
     */
    fun setSleepTimer(option: SleepOption) {
        sleepJob?.cancel()
        _sleep.value = option
        val minutes = option.minutes ?: return
        sleepJob = viewModelScope.launch {
            delay(minutes * 60_000L)
            _sleep.value = SleepOption.OFF
            send(ReaderEvent.SleepReached)
        }
    }

    fun dismissNotice() = _uiState.update { it.copy(notice = null) }

    fun dismissTranslation() = _uiState.update { it.copy(translation = null) }
    fun dismissError() = _uiState.update { it.copy(error = null) }

    /**
     * Recomputed whenever the position moves, from the timeline the manifest carried.
     * Null for the built-in voice, whose audio does not exist yet to have a length.
     */
    private fun remainingMs(sentence: Int): Long? {
        if (sentenceStartsMs.isEmpty()) return null
        val total = sentenceStartsMs.last()
        return (total - sentenceStartsMs.getOrElse(sentence) { total }).coerceAtLeast(0)
    }

    private fun send(event: ReaderEvent) {
        // Events can arrive from the UI before the media session connection completes;
        // the reader is still showing its spinner then, so dropping them is safe.
        if (!::player.isInitialized) return
        val (next, commands) = _uiState.value.reader.on(event)
        _uiState.update { it.copy(reader = next, remainingMs = remainingMs(next.sentence)) }
        commands.forEach(::run)
    }

    // ── Commands out ──────────────────────────────────────────────────────────

    private fun run(command: ReaderCommand) = when (command) {
        ReaderCommand.Play -> player.play()
        ReaderCommand.Pause -> player.pause()
        is ReaderCommand.SeekTo -> seekTo(command.sentence)
        is ReaderCommand.Translate -> translate(command.chunk)
        is ReaderCommand.SaveProgress -> saveProgress(command.sentence)
        ReaderCommand.NextChapter -> advance()
    }

    private fun seekTo(sentence: Int) {
        when {
            !perSentence && sentenceStartsMs.isNotEmpty() ->
                player.seekTo(0, sentenceStartsMs.getOrElse(sentence) { 0L })

            player.mediaItemCount > 0 && sentence - playlistOffset in 0 until player.mediaItemCount ->
                player.seekTo(sentence - playlistOffset, 0L)

            // Nothing loaded here yet: synthesise (or load) starting at this sentence.
            else -> prepare(sentence)
        }
    }

    private fun saveProgress(sentence: Int) {
        val chapter = _uiState.value.chapter ?: return
        viewModelScope.launch { progress.save(ReadingPosition(bookId, chapter.id, sentence)) }
    }

    // ── Audio ─────────────────────────────────────────────────────────────────

    private fun prepare(from: Int) {
        val chapter = _uiState.value.chapter ?: return
        // The cover rides along so the lock screen and Bluetooth head unit show the book
        // rather than a grey square.
        val metadata = MediaMetadata.Builder()
            .setTitle(_uiState.value.chapterTitle)
            .setArtist(_uiState.value.bookTitle)
            .setArtworkUri(book?.coverImagePath?.let { File(it).toUri() })
            .build()

        audioJob?.cancel()
        player.stop()
        player.clearMediaItems()
        audioComplete = false
        drained = false
        _uiState.update { it.copy(synthesising = true) }

        audioJob = viewModelScope.launch {
            var started = false
            val pending = mutableListOf<MediaItem>()

            audioRepository.getChapterAudio(chapter, voice, from).collect { state ->
                when (state) {
                    is ChapterAudioState.Generating -> Unit

                    is ChapterAudioState.SentenceReady -> {
                        val item = mediaItem(state.file, metadata)
                        if (started) {
                            player.addMediaItem(item)
                            // The player can outrun on-device synthesis and stop at the end
                            // of what exists so far. Landing on the new item revives it.
                            if (drained) {
                                drained = false
                                player.seekTo(player.mediaItemCount - 1, 0L)
                                player.prepare()
                                if (_uiState.value.reader.playing) player.play()
                            }
                        } else {
                            pending += item
                            if (pending.size >= BUFFER_SENTENCES) {
                                perSentence = true
                                playlistOffset = from
                                player.setMediaItems(pending, 0, 0L)
                                player.prepare()
                                if (_uiState.value.reader.playing) player.play()
                                started = true
                                _uiState.update { it.copy(synthesising = false) }
                            }
                        }
                    }

                    is ChapterAudioState.Ready -> {
                        when (val source = state.audio.source) {
                            is AudioSource.PerSentence -> {
                                perSentence = true
                                playlistOffset = state.audio.playlistOffset
                                if (!started) {
                                    player.setMediaItems(source.files.map { mediaItem(it, metadata) }, 0, 0L)
                                }
                            }
                            is AudioSource.Whole -> {
                                perSentence = false
                                sentenceStartsMs = source.sentenceStartsMs
                                _uiState.update {
                                    it.copy(remainingMs = remainingMs(it.reader.sentence))
                                }
                                player.setMediaItems(listOf(mediaItem(source.audioFile, metadata)))
                                player.seekTo(0, sentenceStartsMs.getOrElse(from) { 0L })
                            }
                        }
                        // Set before play: an empty chapter reaches STATE_ENDED almost
                        // at once, and that has to read as "chapter over", not "ran dry".
                        audioComplete = true
                        if (!started) {
                            player.prepare()
                            if (_uiState.value.reader.playing) player.play()
                        }
                        _uiState.update { it.copy(synthesising = false, needsCaching = false) }
                    }

                    ChapterAudioState.NotCached -> {
                        audioComplete = true
                        _uiState.update { it.copy(synthesising = false, needsCaching = true) }
                    }

                    is ChapterAudioState.Error -> {
                        audioComplete = true
                        _uiState.update { it.copy(synthesising = false, error = state.message) }
                    }
                }
            }
        }
    }

    /** A single-file chapter has to recover the sentence from the playback position. */
    private fun startTracking() {
        if (perSentence || sentenceStartsMs.isEmpty()) return
        trackJob?.cancel()
        trackJob = viewModelScope.launch {
            while (true) {
                send(ReaderEvent.PlaybackAdvanced(sentenceAt(sentenceStartsMs, player.currentPosition)))
                delay(TRACK_INTERVAL_MS)
            }
        }
    }

    // ── Chapters ──────────────────────────────────────────────────────────────

    private fun moveChapter(index: Int, autoPlay: Boolean, fromStart: Boolean = false) {
        val chapters = book?.chapters ?: return
        val target = chapters.getOrNull(index) ?: return
        viewModelScope.launch { loadChapter(target.id, autoPlay, fromStart) }
    }

    private suspend fun loadChapter(
        chapterId: String,
        autoPlay: Boolean = false,
        fromStart: Boolean = false,
    ) {
        cacheJob?.cancel()
        audioJob?.cancel()
        trackJob?.cancel()
        if (::player.isInitialized) {
            player.stop()
            player.clearMediaItems()
        }
        sentenceStartsMs = LongArray(0)
        playlistOffset = 0
        _uiState.update {
            it.copy(isLoading = true, error = null, translation = null, remainingMs = null)
        }

        val chunkSize = settings.reading().chunkSize
        runCatching { epubRepository.loadChapter(bookId, chapterId, chunkSize) }
            .onSuccess { chapter ->
                val at = (if (fromStart) 0 else progress.positionIn(bookId, chapterId))
                    .coerceIn(0, (chapter.text.sentenceCount - 1).coerceAtLeast(0))

                // A spine entry with nothing speakable on it — a cover, a divider — is
                // not "not cached yet"; there is simply nothing here to read.
                val blank = chapter.text.sentenceCount == 0
                val playable = !blank && audioRepository.isPlayable(chapterId, voice)

                // Decided before the state is published, so the reader never shows a
                // pause button for audio that was never going to start.
                send(ReaderEvent.ChapterLoaded(at, autoPlay && playable))
                _uiState.update {
                    it.copy(
                        chapterTitle = chapter.title,
                        chapter = chapter,
                        isLoading = false,
                        needsCaching = !playable && !blank,
                        cacheCeiling = cacheCeiling(chapter.indexInBook),
                        cacheCount = it.cacheCount.coerceAtMost(
                            maxOf(1, cacheCeiling(chapter.indexInBook)),
                        ),
                    )
                }
                estimate()
                progress.markChapterOpened(bookId, chapterId)

                when {
                    playable -> prepare(at)
                    // A blank page is not a place to stop listening.
                    blank && autoPlay -> advance()
                    else -> awaitCache(chapterId, at)
                }
            }
            .onFailure { e -> _uiState.update { it.copy(error = e.message, isLoading = false) } }
    }

    /**
     * A chapter can become listenable while the reader is sitting on it — the download
     * finishes in the background and says so. Waiting here is what makes that "it just
     * starts working" rather than "back out and come in again".
     */
    private fun awaitCache(chapterId: String, at: Int) {
        cacheJob = viewModelScope.launch {
            queue.state(chapterId, voice).first { it == ChapterCacheState.Ready }
            _uiState.update { it.copy(needsCaching = false) }
            prepare(at)
        }
    }

    /** Regrouping is pure: same sentences, new chunk boundaries, same position. */
    private fun regroup(chunkSize: Int) {
        val chapter = _uiState.value.chapter ?: return
        _uiState.update { it.copy(chapter = chapter.copy(grouping = chapter.text.group(chunkSize))) }
    }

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
        _uiState.update { it.copy(translation = TranslationState(source = text)) }
        translateJob = viewModelScope.launch {
            val from = book?.language ?: return@launch
            val outcome = runCatching { translationEngine.translate(text, from, from.translateTo) }
            val translated = outcome.getOrNull()
            _uiState.update { state ->
                // A newer long press may have landed while this one was in flight.
                if (state.translation?.source != text) return@update state
                state.copy(
                    translation = state.translation.copy(
                        translated = translated,
                        loading = false,
                        failure = if (translated != null) null else outcome.failureMessage(),
                    )
                )
            }
        }
    }

    /** The first translation on a new device downloads a model; that is worth saying. */
    private fun Result<String?>.failureMessage(): String =
        exceptionOrNull()?.describe() ?: "这一段没有翻译结果"

    // ── Plumbing ──────────────────────────────────────────────────────────────

    private fun mediaItem(file: File, metadata: MediaMetadata): MediaItem =
        MediaItem.Builder().setUri(file.toUri()).setMediaMetadata(metadata).build()

    /** Null when the session cannot be reached — the screen says so rather than crashing. */
    private suspend fun connectToService(): MediaController? {
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        return suspendCancellableCoroutine { cont ->
            val future = MediaController.Builder(context, token).buildAsync()
            future.addListener(
                { cont.resume(runCatching { future.get() }.getOrNull()) },
                ContextCompat.getMainExecutor(context),
            )
            cont.invokeOnCancellation { future.cancel(false) }
        }
    }

    override fun onCleared() {
        audioJob?.cancel()
        trackJob?.cancel()
        translateJob?.cancel()
        sleepJob?.cancel()
        cacheJob?.cancel()
        if (::player.isInitialized) {
            player.stop()
            player.clearMediaItems()
            player.release()
        }
    }

    private companion object {
        const val TRACK_INTERVAL_MS = 250L
        const val BUFFER_SENTENCES = 2
        /** Within this many sentences of the top, ⏮ means "previous chapter". */
        const val NEAR_START_SENTENCES = 2
    }
}

private fun formatRemaining(ms: Long): String {
    val minutes = ms / 60_000L
    return if (minutes >= 1) "$minutes 分钟" else "${ms / 1000L} 秒"
}

/** Last sentence starting at or before [positionMs]. Starts are ascending. */
internal fun sentenceAt(startsMs: LongArray, positionMs: Long): Int {
    var low = 0
    var high = startsMs.lastIndex
    var found = 0
    while (low <= high) {
        val mid = (low + high) ushr 1
        if (startsMs[mid] <= positionMs) {
            found = mid
            low = mid + 1
        } else {
            high = mid - 1
        }
    }
    return found
}
