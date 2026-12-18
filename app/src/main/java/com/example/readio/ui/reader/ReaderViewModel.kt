package com.example.readio.ui.reader

import android.content.Context
import androidx.annotation.StringRes
import androidx.core.net.toUri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaMetadata
import com.example.readio.R
import com.example.readio.data.device.DeviceProfile
import com.example.readio.data.model.ModelPack
import com.example.readio.data.model.ModelStore
import com.example.readio.data.model.PackState
import com.example.readio.data.repository.ProgressStore
import com.example.readio.data.repository.SettingsStore
import com.example.readio.data.speech.SpeechSynthesizer
import com.example.readio.data.translation.Translator
import com.example.readio.domain.error.Codes
import com.example.readio.domain.model.Chapter
import com.example.readio.domain.model.EpubBook
import com.example.readio.domain.model.Language
import com.example.readio.domain.model.ReadingPosition
import com.example.readio.domain.model.ReadingPreferences
import com.example.readio.domain.model.VoiceSpec
import com.example.readio.domain.reader.ReaderCommand
import com.example.readio.domain.reader.ReaderEvent
import com.example.readio.domain.reader.ReaderState
import com.example.readio.domain.reader.on
import com.example.readio.domain.repository.EpubRepository
import com.example.readio.ui.common.persist
import com.example.readio.ui.design.generatedCoverFile
import com.example.readio.ui.error.describe
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** What "读到这里就别念了" can mean: a span of minutes, or the end of what you are on. */
enum class SleepOption(val minutes: Int?) {
    OFF(null),
    M15(15),
    M30(30),
    M60(60),
    CHAPTER(null),
}

data class TranslationState(
    val source: String,
    val translated: String? = null,
    val loading: Boolean = true,
    /** What went wrong, in words the reader can act on. Null while loading or on success. */
    @param:StringRes val failure: Int? = null,
)

data class ReaderUiState(
    val bookTitle: String = "",
    val coverPath: String? = null,
    /** The book's language, which picks the face its text is set in. */
    val language: Language = Language.ZH,
    val chapterTitle: String = "",
    val chapter: Chapter? = null,
    val reader: ReaderState = ReaderState(),
    val isLoading: Boolean = true,
    @param:StringRes val error: Int? = null,
    /** The voice's model is not on the phone yet: nothing can be heard until it is. */
    val needsVoice: Boolean = false,
    /** Listening to silence: the sentence wanted is still being spoken into existence. */
    val waiting: Boolean = false,
    val translation: TranslationState? = null,
) {
    val chunk: Int get() = chapter?.grouping?.chunkOf(reader.sentence) ?: 0

    /**
     * Where in the chapter, by sentence. Not minutes: the voice is made as it plays, so
     * any time figure before it has spoken would be invented.
     */
    val positionLabel: String
        get() {
            val total = chapter?.text?.sentenceCount ?: 0
            return if (total == 0) "" else "${reader.sentence + 1}/$total"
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
    private val translator: Translator,
    private val synthesizer: SpeechSynthesizer,
    models: ModelStore,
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
    private var voice: VoiceSpec? = null
    private var sleepJob: Job? = null
    private var translateJob: Job? = null
    /** The voice has just carried the page into a new paragraph, and the page is to follow it. */
    private var turning = false
    /** Ends a turn the wheel never finished — the screen was off, so nothing drew. */
    private var turnJob: Job? = null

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
        // Live, so that finishing the download in settings and coming back just works.
        models.state
            .map { DeviceProfile.supportsLocalModels && it[ModelPack.SPEECH] == PackState.Ready }
            .distinctUntilChanged()
            .onEach { ready -> _uiState.update { it.copy(needsVoice = !ready) } }
            .launchIn(viewModelScope)
        viewModelScope.launch {
            val connected = ChapterPlayback.connect(context, ::onPlayback)
            if (connected == null) {
                _uiState.update { it.copy(isLoading = false, error = R.string.error_playback_unavailable) }
                return@launch
            }
            playback = connected

            settings.speechRate
                .onEach { connected.setSpeed(it) }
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
                _uiState.update {
                    it.copy(bookTitle = loaded.title, coverPath = loaded.coverImagePath, language = loaded.language)
                }
                when {
                    // Import refuses an empty spine, but a book indexed before that rule
                    // could still have none; it gets a sentence instead of a crash.
                    previous == null && loaded.chapters.isEmpty() -> _uiState.update {
                        it.copy(isLoading = false, error = R.string.error_no_readable_chapters)
                    }
                    previous == null -> loadChapter(openingChapter(loaded))
                    // A different voice is a different playlist: reload in place, and keep
                    // listening if the reader was — trying voices is done by ear.
                    previous.voice != loaded.voice -> _uiState.value.chapter?.let {
                        loadChapter(it.id, autoPlay = _uiState.value.reader.playing, at = _uiState.value.reader.sentence)
                    }
                }
            }
    }

    /** The chapter list, with how far into each one the reader got. */
    private suspend fun observeChapters() {
        epubRepository.observeBook(bookId).filterNotNull().collect { loaded ->
            val read = progress.sentencesReadPerChapter(bookId)
            _chapters.value = loaded.chapters.map {
                ChapterRow(
                    id = it.id,
                    title = it.title,
                    sentenceCount = it.sentenceCount,
                    sentencesRead = read[it.id] ?: 0,
                )
            }
        }
    }

    /** Fresh figures each time the sheet opens: progress moves as the reader listens. */
    fun refreshChapters() {
        viewModelScope.launch {
            val read = progress.sentencesReadPerChapter(bookId)
            _chapters.update { rows -> rows.map { it.copy(sentencesRead = read[it.id] ?: 0) } }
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

    /** The rules for what it does to the voice live in the state machine (rule 2). */
    fun toggleTranslation() = send(ReaderEvent.ToggleTranslation)

    fun onScrolledToChunk(chunk: Int) {
        val grouping = _uiState.value.chapter?.grouping ?: return
        send(ReaderEvent.Scrolled(grouping.firstSentenceOf(chunk)))
    }

    /**
     * The progress bar, dragged: a fraction of the chapter, between a [onTouchDown] and an
     * [onTouchUp] exactly as on the wheel — the bar is a second handle on the same
     * position, not a second position.
     */
    fun onScrub(fraction: Float) {
        val total = _uiState.value.chapter?.text?.sentenceCount ?: return
        if (total == 0) return
        send(ReaderEvent.Scrolled(Math.round(fraction.coerceIn(0f, 1f) * (total - 1))))
    }

    /**
     * A tap on the page: read from the sentence under the finger. Without a voice the
     * tap still moves the place, so listening starts there once it can.
     */
    fun onTapText(chunk: Int, offset: Int) {
        val grouping = _uiState.value.chapter?.grouping ?: return
        val sentence = grouping.sentenceAt(chunk, offset)
        send(if (_uiState.value.needsVoice) ReaderEvent.Jump(sentence) else ReaderEvent.Tap(sentence))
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
     * Chapter navigation keeps listening: jumping is not a request to stop. And it goes
     * back to where that chapter was left — every chapter keeps its own place, so
     * glancing at an earlier one and coming back loses nothing.
     */
    fun openChapter(chapterId: String) {
        val playing = _uiState.value.reader.playing
        viewModelScope.launch { loadChapter(chapterId, autoPlay = playing) }
    }

    // ── Preferences reachable from the player ─────────────────────────────────

    fun setFontSize(size: Int) = persist { settings.setFontSize(size) }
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

    /** Putting the card away also stops the model, if it was still working on it. */
    private fun dismissTranslation() {
        translateJob?.cancel()
        translateJob = null
        _uiState.update { it.copy(translation = null) }
    }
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
        // This screen's own play and pause arrive here too; the machine ignores the
        // ones it already agrees with.
        is PlaybackEvent.Toggled -> send(ReaderEvent.PlayerToggled(event.playing))
        is PlaybackEvent.Waiting -> _uiState.update { it.copy(waiting = event.waiting) }
        // The player only knows that a read failed; the synthesizer knows why.
        PlaybackEvent.Failed -> {
            val reason = synthesizer.failure.value?.describe() ?: Codes.TTS_FAILED.describe()
            _uiState.update { it.copy(waiting = false, error = reason) }
            send(ReaderEvent.PlayerToggled(false))
        }
    }

    private fun send(event: ReaderEvent) {
        // Events can arrive from the UI before the media session connection completes;
        // the reader is still showing its spinner then, so dropping them is safe.
        val player = playback ?: return
        val before = _uiState.value.chunk
        val (next, commands) = _uiState.value.reader.on(event)
        _uiState.update { it.copy(reader = next) }
        // Only the voice's own turn of the page waits for the GPU. After a tap or a jump
        // the voice is waiting on that very synthesis, and holding it back would be a
        // silence of seconds instead of a glide.
        when {
            event is ReaderEvent.PlaybackAdvanced && next.playing && _uiState.value.chunk != before -> {
                turning = true
                turnJob?.cancel()
                turnJob = viewModelScope.launch { delay(TURN_MAX_MS); afterGlide() }
            }
            // The next sentence within the glide is still the same turn; anything else ends it.
            event !is ReaderEvent.PlaybackAdvanced || !next.playing -> turning = false
        }
        commands.forEach { run(it, player) }
        updateHold()
    }

    // ── The page turn ─────────────────────────────────────────────────────────

    /**
     * Keeps the GPU free for the page to move. On a paragraph's last sentence nothing new
     * starts, so the GPU is idle by the time the voice reaches the next one; while the
     * page glides there, nothing at all. Holding back costs at most a short pause
     * before the next paragraph — a breath where one belongs.
     */
    private fun updateHold() {
        val state = _uiState.value
        val range = state.chapter?.grouping?.sentenceRange(state.chunk)
        val lastSentence = range != null && state.reader.sentence == range.last
        synthesizer.hold(
            when {
                turning -> SpeechSynthesizer.Hold.All
                state.reader.playing && lastSentence -> SpeechSynthesizer.Hold.UnlessWaiting
                else -> SpeechSynthesizer.Hold.None
            }
        )
    }

    /**
     * The wheel, about to glide: if this is the voice turning the page, wait for the
     * piece already on the GPU to finish. Capped, so a long piece costs a rougher glide
     * rather than a longer silence.
     */
    suspend fun beforeGlide() {
        if (!turning) return
        withTimeoutOrNull(TURN_WAIT_MS) { synthesizer.busy.first { !it } }
    }

    /** The glide is over, or was overtaken: the GPU is the voice's again. */
    fun afterGlide() {
        turnJob?.cancel()
        if (!turning) return
        turning = false
        updateHold()
    }

    // ── Commands out ──────────────────────────────────────────────────────────

    private fun run(command: ReaderCommand, player: ChapterPlayback) = when (command) {
        ReaderCommand.Play -> if (_uiState.value.needsVoice) Unit else player.play()
        ReaderCommand.Pause -> player.pause()
        is ReaderCommand.SeekTo -> player.seekToSentence(command.sentence)
        is ReaderCommand.SaveProgress -> saveProgress(command.sentence)
        ReaderCommand.NextChapter -> advance()
        ReaderCommand.ShowTranslation -> showTranslation()
        ReaderCommand.HideTranslation -> dismissTranslation()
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

    /** [at] overrides the chapter's saved place; [fromStart] starts it from the top. */
    private suspend fun loadChapter(
        chapterId: String,
        autoPlay: Boolean = false,
        fromStart: Boolean = false,
        at: Int? = null,
    ) {
        playback?.stop()
        _uiState.update { it.copy(isLoading = true, error = null, waiting = false) }

        val chunkSize = ReadingPreferences().chunkSize
        runCatching { epubRepository.loadChapter(bookId, chapterId, chunkSize) }
            .onSuccess { chapter ->
                val last = (chapter.text.sentenceCount - 1).coerceAtLeast(0)
                val saved = at ?: if (fromStart) 0 else progress.positionIn(bookId, chapterId)
                // A chapter heard to its last sentence is finished; opening it again
                // means hearing it again, not landing on its final line.
                val start = if (at == null && saved >= last) 0 else saved.coerceIn(0, last)

                // A spine entry with nothing speakable on it — a cover, a divider — has
                // nothing to play; a voice that is not downloaded cannot play anything.
                val blank = chapter.text.sentenceCount == 0
                val play = autoPlay && !blank && !_uiState.value.needsVoice

                // Decided before the state is published, so the reader never shows a
                // pause button for audio that was never going to start.
                send(ReaderEvent.ChapterLoaded(start, play))
                _uiState.update {
                    it.copy(chapterTitle = chapter.title, chapter = chapter, isLoading = false)
                }
                progress.markChapterOpened(bookId, chapterId)

                if (blank) {
                    // A blank page is not a place to stop listening.
                    if (autoPlay) advance()
                } else {
                    prepare(chapter, start, play)
                }
            }
            .onFailure { e -> _uiState.update { it.copy(error = e.describe(), isLoading = false) } }
    }

    /**
     * Hand this chapter to the player, with the labels a lock screen will show. The
     * cover rides along so the island, the lock screen and a car show the book rather
     * than an empty space — the made-up one too, for a book that came without: the
     * system cannot draw our Compose cover, only a file.
     */
    private fun prepare(chapter: Chapter, from: Int, play: Boolean) {
        val player = playback ?: return
        val voice = voice ?: return
        player.load(
            chapter = chapter,
            voice = voice,
            from = from,
            play = play,
            metadata = MediaMetadata.Builder()
                .setTitle(chapter.title)
                .setArtist(_uiState.value.bookTitle)
                .setArtworkUri(artwork().toUri())
                .build(),
        )
    }

    private fun artwork(): File =
        book?.coverImagePath?.let(::File)?.takeIf { it.exists() }
            ?: generatedCoverFile(_uiState.value.bookTitle, File(context.cacheDir, "covers"))

    // ── Translation ───────────────────────────────────────────────────────────

    private fun showTranslation() {
        val state = _uiState.value
        val chapter = state.chapter ?: return
        // Nothing can move while the card is up (rule 3), so this is the paragraph on screen.
        val chunk = state.chunk
        val text = paragraph(chapter, chunk) ?: return
        _uiState.update { it.copy(translation = TranslationState(source = text)) }
        translateJob = viewModelScope.launch {
            val outcome = try {
                Result.success(translate(chapter, chunk, text))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
            _uiState.update { current ->
                // Put away, or replaced, while the model was working.
                if (current.translation?.source != text) return@update current
                current.copy(
                    translation = TranslationState(
                        source = text,
                        translated = outcome.getOrNull(),
                        loading = false,
                        failure = outcome.exceptionOrNull()?.describe(),
                    )
                )
            }
        }
    }

    private fun paragraph(chapter: Chapter, chunk: Int): String? {
        val range = chapter.grouping.sentenceRange(chunk)
        return chapter.text.span(range.first, range.last + 1).trim().takeIf { it.isNotBlank() }
    }

    /** The paragraph before rides along as background: names come out the same way twice. */
    private suspend fun translate(chapter: Chapter, chunk: Int, text: String): String {
        val from = book?.language ?: throw IllegalStateException("no book")
        val previous = if (chunk > 0) chapter.grouping.chunkText(chunk - 1) else null
        return translator.translate(text, previous, from, from.translateTo)
    }

    // ── Plumbing ──────────────────────────────────────────────────────────────

    /**
     * Leaving the reader ends the listening. This screen is what keeps the place, turns
     * the chapter and runs the timer; a voice going on without it would read past the
     * end of the chapter into silence and lose the place it had reached. Going to the
     * home screen or locking the phone does not clear this, so listening carries on there.
     */
    override fun onCleared() {
        synthesizer.hold(SpeechSynthesizer.Hold.None)
        translateJob?.cancel()
        sleepJob?.cancel()
        playback?.stop()
        playback?.release()
    }
}

/** The longest the page waits for the GPU before gliding anyway. */
private const val TURN_WAIT_MS = 4_000L

/** The longest a page turn may hold the voice back, whatever happens to the screen. */
private const val TURN_MAX_MS = 7_000L
