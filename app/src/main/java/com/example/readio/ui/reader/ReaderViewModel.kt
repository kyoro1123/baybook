package com.example.readio.ui.reader

import android.content.ComponentName
import android.content.Context
import android.os.StatFs
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.SavedStateHandle
import com.example.readio.ui.common.persist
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
import com.example.readio.domain.translation.TranslationSource
import com.example.readio.domain.translation.Translator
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
    /** Which engine answered, for the caption under the translation. */
    val engine: TranslationSource? = null,
    /** Online had to be switched off on the way; said once, under the translation. */
    val notice: String? = null,
)

data class ReaderUiState(
    val bookTitle: String = "",
    val coverPath: String? = null,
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
     * How far the voice has got through the paragraph on screen, from 0 to 1.
     *
     * The wheel needs this because a paragraph takes half a minute to read aloud, and a
     * wheel that only moves when one ends does not turn — it sits still and then
     * teleports. With a fraction it can creep, which is what makes it a wheel rather
     * than a slideshow.
     */
    val withinChunk: Float
        get() {
            val range = chapter?.grouping?.sentenceRange(chunk) ?: return 0f
            val span = range.last - range.first + 1
            if (span <= 1) return 0f
            return ((reader.sentence - range.first).toFloat() / span).coerceIn(0f, 1f)
        }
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
    private val translator: Translator,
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
    private var translateJob: Job? = null
    private var sleepJob: Job? = null
    private var cacheJob: Job? = null

    /**
  * Null until the media session answers, and null for good if it never does.
  *
  * Not a `lateinit`: that made every use of it safe only by argument about which call
  * path runs first, and a foundation whose safety has to be traced is one the next
  * feature breaks.
  */
    private var playback: ChapterPlayback? = null

    init {
        viewModelScope.launch { observeChapters() }
        viewModelScope.launch {
            val connected = ChapterPlayback.connect(
                context = context,
                audio = audioRepository,
                scope = viewModelScope,
                playing = { _uiState.value.reader.playing },
                emit = ::onPlayback,
            )
            if (connected == null) {
                _uiState.update { it.copy(isLoading = false, error = "无法连接播放服务") }
                return@launch
            }
            playback = connected

            settings.speechRate
                .onEach { connected.setSpeed(it) }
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
                _uiState.update { it.copy(bookTitle = loaded.title, coverPath = loaded.coverImagePath) }
                when {
                    // Import refuses an empty spine, but a book indexed before that rule
                    // could still have none; it gets a sentence instead of a crash.
                    previous == null && loaded.chapters.isEmpty() -> _uiState.update {
                        it.copy(isLoading = false, error = "这本书没有可以朗读的章节")
                    }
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

    /** The saved chapter, if it still exists — a reindex may have renamed it away. */
    private suspend fun openingChapter(book: EpubBook): String {
        val wanted = startChapterId ?: progress.resumeChapter(bookId)
        return book.chapters.firstOrNull { it.id == wanted }?.id ?: book.chapters.first().id
    }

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

    fun setFontSize(size: Int) = persist { settings.setFontSize(size) }
    fun setChunkSize(size: Int) = persist { settings.setChunkSize(size) }
    fun setSpeechRate(rate: Float) = persist { settings.setSpeechRate(rate) }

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
     * What the player has to say, in the vocabulary the state machine speaks.
     *
     * The two things it reports about position and endings become reader events; the
     * rest is what the screen should be showing while it works.
     */
    private fun onPlayback(event: PlaybackEvent) = when (event) {
        is PlaybackEvent.Advanced -> send(ReaderEvent.PlaybackAdvanced(event.sentence))
        PlaybackEvent.Ended -> send(ReaderEvent.ChapterEnded)
        PlaybackEvent.Loading -> _uiState.update { it.copy(synthesising = true) }
        PlaybackEvent.Ready -> _uiState.update {
            it.copy(
                synthesising = false,
                needsCaching = false,
                remainingMs = playback?.remainingMs(it.reader.sentence),
            )
        }
        PlaybackEvent.NotCached -> _uiState.update {
            it.copy(synthesising = false, needsCaching = true)
        }
        is PlaybackEvent.Failed -> _uiState.update {
            it.copy(synthesising = false, error = event.message)
        }
    }

    private fun send(event: ReaderEvent) {
        // Events can arrive from the UI before the media session connection completes;
        // the reader is still showing its spinner then, so dropping them is safe.
        val player = playback ?: return
        val (next, commands) = _uiState.value.reader.on(event)
        _uiState.update { it.copy(reader = next, remainingMs = player.remainingMs(next.sentence)) }
        commands.forEach { run(it, player) }
    }

    // ── Commands out ──────────────────────────────────────────────────────────

    private fun run(command: ReaderCommand, player: ChapterPlayback) = when (command) {
        ReaderCommand.Play -> player.play()
        ReaderCommand.Pause -> player.pause()
        // Nothing loaded there yet: synthesise (or load) starting at that sentence.
        is ReaderCommand.SeekTo ->
            player.seekToSentence(command.sentence) { prepare(command.sentence) }
        is ReaderCommand.Translate -> translate(command.chunk)
        is ReaderCommand.SaveProgress -> saveProgress(command.sentence)
        ReaderCommand.NextChapter -> advance()
    }

    private fun saveProgress(sentence: Int) {
        val chapter = _uiState.value.chapter ?: return
        viewModelScope.launch { progress.save(ReadingPosition(bookId, chapter.id, sentence)) }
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
        playback?.stop()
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
            .onFailure { e -> _uiState.update { it.copy(error = e.describe(), isLoading = false) } }
    }

    /**
     * A chapter can become listenable while the reader is sitting on it — the download
     * finishes in the background and says so. Waiting here is what makes that "it just
     * starts working" rather than "back out and come in again".
     */
    /**
     * Hand this chapter to the player, with the labels a lock screen will show.
     *
     * The cover rides along so a lock screen and a car head unit show the book rather
     * than a grey square.
     */
    private fun prepare(from: Int) {
        val chapter = _uiState.value.chapter ?: return
        val player = playback ?: return
        player.load(
            chapter = chapter,
            voice = voice,
            from = from,
            metadata = MediaMetadata.Builder()
                .setTitle(_uiState.value.chapterTitle)
                .setArtist(_uiState.value.bookTitle)
                .setArtworkUri(book?.coverImagePath?.let { File(it).toUri() })
                .build(),
        )
    }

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
            val outcome = runCatching { translator.translate(text, from, from.translateTo) }
            val result = outcome.getOrNull()
            _uiState.update { state ->
                // A newer long press may have landed while this one was in flight.
                if (state.translation?.source != text) return@update state
                state.copy(
                    translation = state.translation.copy(
                        translated = result?.text,
                        loading = false,
                        engine = result?.source,
                        notice = result?.notice?.describe(),
                        failure = if (result != null) null
                        else outcome.exceptionOrNull()?.describe() ?: "这一段没有翻译结果",
                    )
                )
            }
        }
    }

    // ── Plumbing ──────────────────────────────────────────────────────────────

    override fun onCleared() {
        translateJob?.cancel()
        sleepJob?.cancel()
        cacheJob?.cancel()
        playback?.release()
    }

    private companion object {
        /** Within this many sentences of the top, ⏮ means "previous chapter". */
        const val NEAR_START_SENTENCES = 2
    }
}

private fun formatRemaining(ms: Long): String {
    val minutes = ms / 60_000L
    return if (minutes >= 1) "$minutes 分钟" else "${ms / 1000L} 秒"
}

