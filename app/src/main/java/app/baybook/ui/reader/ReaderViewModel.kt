package app.baybook.ui.reader

import app.baybook.domain.reader.Drawer
import android.content.Context
import androidx.annotation.StringRes
import androidx.core.net.toUri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaMetadata
import app.baybook.R
import app.baybook.data.device.DeviceProfile
import app.baybook.data.model.ModelPack
import app.baybook.data.model.ModelStore
import app.baybook.data.model.DownloadState
import app.baybook.data.repository.BookRepository
import app.baybook.data.repository.ProgressStore
import app.baybook.data.repository.SettingsStore
import app.baybook.data.speech.SpeechSynthesizer
import app.baybook.data.translation.Translator
import app.baybook.domain.error.AppException
import app.baybook.domain.error.ErrorCode
import app.baybook.domain.model.Book
import app.baybook.domain.model.Chapter
import app.baybook.domain.model.Language
import app.baybook.domain.model.ReadingPosition
import app.baybook.domain.model.VoiceSpec
import app.baybook.domain.reader.ReaderCommand
import app.baybook.domain.reader.ReaderEvent
import app.baybook.domain.reader.ReaderState
import app.baybook.domain.reader.on
import app.baybook.ui.bookTitle
import app.baybook.ui.chapterTitle
import app.baybook.ui.design.generatedCoverFile
import app.baybook.ui.error.describe
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

/** When to stop reading: after a span of minutes, or at the end of the chapter. */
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
    /** It went wrong for want of the model, which is something to go and fetch. */
    val needsModel: Boolean = false,
)

data class ReaderUiState(
    /** Null until the book is read; empty when it has no name. */
    val bookTitle: String? = null,
    /** The book's language, which picks the face its text is set in. */
    val language: Language = Language.ZH,
    val chapter: Chapter? = null,
    val reader: ReaderState = ReaderState(),
    val isLoading: Boolean = true,
    @param:StringRes val error: Int? = null,
    /** The voice's model is not on the phone yet: nothing can be heard until it is. */
    val needsVoice: Boolean = false,
    /** Percent of the voice downloaded, while it is on its way. */
    val voiceDownload: Int? = null,
    /** Listening to silence: the chunk wanted is still being spoken into existence. */
    val waiting: Boolean = false,
    val translation: TranslationState? = null,
) {
    val chunk: Int get() = chapter?.grouping?.chunkOf(reader.sentence) ?: 0

    /**
     * Where in the chapter, by chunk — the steps the page and the voice move in. Not
     * minutes: the voice is made as it plays, so any time figure before it has spoken
     * would be invented.
     */
    val positionLabel: String
        get() {
            val total = chapter?.grouping?.chunkCount ?: 0
            return if (total == 0) "" else "${chunk + 1}/$total"
        }

    val progress: Float
        get() {
            val total = chapter?.grouping?.chunkCount ?: 0
            return if (total > 1) chunk.toFloat() / (total - 1) else 0f
        }
}

@HiltViewModel
class ReaderViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    @param:ApplicationContext private val context: Context,
    private val bookRepository: BookRepository,
    private val progress: ProgressStore,
    private val settings: SettingsStore,
    private val translator: Translator,
    private val synthesizer: SpeechSynthesizer,
    models: ModelStore,
) : ViewModel() {

    val bookId: String = checkNotNull(savedStateHandle["bookId"])

    private val _uiState = MutableStateFlow(ReaderUiState())
    val uiState = _uiState.asStateFlow()

    private val _chapters = MutableStateFlow<List<ChapterRow>>(emptyList())
    val chapters = _chapters.asStateFlow()

    private val _sleep = MutableStateFlow(SleepOption.OFF)
    val sleep = _sleep.asStateFlow()

    /** Minutes the timer has left, the one running out included; 0 when it is not counting. */
    private val _sleepMinutes = MutableStateFlow(0)
    val sleepMinutes = _sleepMinutes.asStateFlow()

    val speechRate = settings.speechRate
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 1f)

    val fontSize = settings.fontSize
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsStore.DEFAULT_FONT_SIZE)

    private var book: Book? = null
    private var voice: VoiceSpec? = null
    private var sleepJob: Job? = null
    private var translateJob: Job? = null
    private var loadJob: Job? = null

    /** Null until the media session answers, and null for good if it never does. */
    private var playback: ChapterPlayback? = null

    init {
        // Live, so that finishing the download in settings and coming back just works.
        models.state
            .map { it[ModelPack.SPEECH] }
            .onEach { voice ->
                val ready = DeviceProfile.supportsLocalModels && voice == DownloadState.Ready
                _uiState.update { it.copy(needsVoice = !ready, voiceDownload = voice?.percent) }
            }
            .launchIn(viewModelScope)
        models.state
            .map { it[ModelPack.TRANSLATION] == DownloadState.Ready }
            .distinctUntilChanged()
            .onEach { ready -> if (ready && _uiState.value.translation?.needsModel == true) showTranslation() }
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
     * The book is watched, not sampled: the voice is changed from this screen's own
     * sheet, and a value read once at open would go on playing the previous voice.
     */
    private suspend fun observeBook() {
        bookRepository.observeBook(bookId)
            .filterNotNull()
            .distinctUntilChanged()
            .collect { loaded ->
                val previous = book
                book = loaded
                voice = loaded.voice
                _uiState.update { it.copy(bookTitle = loaded.title, language = loaded.language) }
                refreshChapters()
                when {
                    // Import refuses a book with nothing to read; a re-clean could still
                    // leave one empty, and it gets a sentence instead of a crash.
                    previous == null && loaded.chapters.isEmpty() -> _uiState.update {
                        it.copy(isLoading = false, error = R.string.error_no_readable_chapters)
                    }
                    previous == null -> loadChapter(openingChapter(loaded))
                    // A different voice is a different playlist: reload in place, and keep
                    // listening if the reader was — trying voices is done by ear.
                    previous.voice != loaded.voice -> _uiState.value.chapter?.let {
                        loadChapter(it.id, autoPlay = _uiState.value.reader.listening, at = _uiState.value.reader.sentence)
                    }
                }
            }
    }

    /**
     * The chapter list, with how far into each one the reader got. Fresh figures each
     * time the list opens: progress moves as the reader listens.
     */
    private fun refreshChapters() {
        val chapters = book?.chapters ?: return
        viewModelScope.launch {
            val read = progress.sentencesReadPerChapter(bookId)
            _chapters.value = chapters.map { ChapterRow(it.id, it.title, it.index, it.sentenceCount, read[it.id] ?: 0) }
        }
    }

    /** The saved chapter, if it still exists — a re-clean may have dropped it. */
    private suspend fun openingChapter(book: Book): String {
        val wanted = progress.resumeChapter(bookId)
        return book.chapters.firstOrNull { it.id == wanted }?.id ?: book.chapters.first().id
    }

    // ── Events in ─────────────────────────────────────────────────────────────

    fun onTouchDown() = send(ReaderEvent.TouchDown)
    fun onTouchUp() = send(ReaderEvent.TouchUp)
    fun onPlayPause() = send(ReaderEvent.PlayPause)

    /** What opens and what gives way is the state machine's to say (rule 2). */
    fun toggle(drawer: Drawer) {
        // A page without words has nothing to translate.
        if (drawer == Drawer.Translation && _uiState.value.chapter?.grouping?.isEmpty != false) return
        // How far into each chapter moves as the reader listens.
        if (drawer == Drawer.Chapters) refreshChapters()
        send(ReaderEvent.Toggle(drawer))
    }

    fun close() = send(ReaderEvent.Close)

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
        val grouping = _uiState.value.chapter?.grouping ?: return
        if (grouping.isEmpty) return
        val chunk = Math.round(fraction.coerceIn(0f, 1f) * (grouping.chunkCount - 1))
        send(ReaderEvent.Scrolled(grouping.firstSentenceOf(chunk)))
    }

    /**
     * A tap on a paragraph: read it from its start, the smallest step the voice takes.
     * Without a voice the tap still moves the place, so listening starts there once it can.
     */
    fun onTapChunk(chunk: Int) {
        val grouping = _uiState.value.chapter?.grouping ?: return
        val sentence = grouping.firstSentenceOf(chunk)
        send(if (_uiState.value.needsVoice) ReaderEvent.Jump(sentence) else ReaderEvent.Tap(sentence))
    }

    /**
     * Running out of chapter is not a reason to stop listening — unless asked to be, and
     * then the next chapter is opened all the same, silent: that is where to pick up.
     */
    private fun advance(play: Boolean) {
        val chapter = _uiState.value.chapter ?: return
        // One past the last sentence: finished, which being in the last paragraph is not.
        saveProgress(chapter.text.sentenceCount)
        val stop = _sleep.value == SleepOption.CHAPTER
        if (stop) _sleep.value = SleepOption.OFF
        // Pages with nothing to say — a cover, a divider — are not places to stop at.
        val next = book?.chapters?.firstOrNull { it.index > chapter.index && it.sentenceCount > 0 }
        if (next == null) {
            // The end of the book. The player would still count itself as playing.
            playback?.pause()
            return
        }
        // From the top: having just finished the previous chapter, a saved position left
        // over from browsing this one earlier would be a strange place to land.
        loadChapter(next.id, autoPlay = play && !stop, at = 0)
    }

    /**
     * Chapter navigation keeps listening: jumping is not a request to stop. And it goes
     * back to where that chapter was left — every chapter keeps its own place, so
     * glancing at an earlier one and coming back loses nothing.
     */
    fun openChapter(chapterId: String) {
        close()
        loadChapter(chapterId, autoPlay = _uiState.value.reader.listening)
    }

    // ── Preferences reachable from the player ─────────────────────────────────

    fun setFontSize(size: Int) {
        viewModelScope.launch { settings.setFontSize(size) }
    }

    fun setSpeechRate(rate: Float) {
        viewModelScope.launch { settings.setSpeechRate(rate) }
    }

    /**
     * The timer lives with the reading screen, so leaving it cancels the countdown.
     * That matches what it is for: a decision made while listening, in the moment.
     */
    fun setSleepTimer(option: SleepOption) {
        sleepJob?.cancel()
        _sleep.value = option
        send(ReaderEvent.SleepChanged)
        _sleepMinutes.value = 0
        val minutes = option.minutes ?: return
        sleepJob = viewModelScope.launch {
            for (left in minutes downTo 1) {
                _sleepMinutes.value = left
                delay(60_000L)
            }
            _sleepMinutes.value = 0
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
        is PlaybackEvent.Advanced ->
            _uiState.value.chapter?.let { send(ReaderEvent.PlaybackAdvanced(it.grouping.firstSentenceOf(event.chunk), event.skipped)) }
        PlaybackEvent.Ended -> send(ReaderEvent.ChapterEnded)
        // This screen's own play and pause arrive here too; the machine ignores the
        // ones it already agrees with.
        is PlaybackEvent.Toggled -> send(ReaderEvent.PlayerToggled(event.playing))
        is PlaybackEvent.Waiting -> _uiState.update { it.copy(waiting = event.waiting) }
        // The player only knows that a read failed; the synthesizer knows why.
        PlaybackEvent.Failed -> {
            val reason = synthesizer.failure.value?.describe() ?: ErrorCode.TTS_FAILED.describe()
            _uiState.update { it.copy(waiting = false, error = reason) }
            send(ReaderEvent.PlayerToggled(false))
        }
    }

    private fun send(event: ReaderEvent) {
        // Events can arrive from the UI before the media session connection completes;
        // the reader is still showing its spinner then, so dropping them is safe.
        val player = playback ?: return
        val (next, commands) = _uiState.value.reader.on(event)
        _uiState.update { it.copy(reader = next) }
        commands.forEach { run(it, player) }
    }

    // ── Commands out ──────────────────────────────────────────────────────────

    private fun run(command: ReaderCommand, player: ChapterPlayback) = when (command) {
        ReaderCommand.Play -> if (_uiState.value.needsVoice) Unit else player.play()
        ReaderCommand.Pause -> player.pause()
        is ReaderCommand.SeekTo -> _uiState.value.chapter?.let { player.seekToChunk(it.grouping.chunkOf(command.sentence)) }
        is ReaderCommand.SaveProgress -> saveProgress(command.sentence)
        is ReaderCommand.NextChapter -> advance(command.play)
        ReaderCommand.ShowTranslation -> showTranslation()
        ReaderCommand.HideTranslation -> dismissTranslation()
    }

    private fun saveProgress(sentence: Int) {
        val chapter = _uiState.value.chapter ?: return
        viewModelScope.launch { progress.save(ReadingPosition(bookId, chapter.id, sentence)) }
    }

    // ── Chapters ──────────────────────────────────────────────────────────────

    /**
     * [at] is where to start instead of the chapter's saved place. Only the last chapter
     * asked for is opened: two loads side by side could finish in either order.
     */
    private fun loadChapter(chapterId: String, autoPlay: Boolean = false, at: Int? = null) {
        // The player keeps the old chapter until the new one takes its place. Emptied in
        // between, it stops being a foreground service, and with the screen off Android does
        // not let it become one again: the next chapter was then made too slowly to be heard.
        _uiState.update { it.copy(isLoading = true, error = null, waiting = false) }
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            try {
                val chapter = bookRepository.loadChapter(bookId, chapterId)
                show(chapter, at, autoPlay)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                playback?.stop()
                _uiState.update { it.copy(error = e.describe(), isLoading = false) }
            }
        }
    }

    private suspend fun show(chapter: Chapter, at: Int?, autoPlay: Boolean) {
        val count = chapter.text.sentenceCount
        val saved = at ?: progress.positionIn(bookId, chapter.id)
        // A chapter heard to its end is finished; opening it again means hearing it
        // again, not landing on its final line.
        val chunk = chapter.grouping.chunkOf(if (saved >= count) 0 else saved)
        // The voice starts at the top of a chunk, so the place does too.
        val start = chapter.grouping.firstSentenceOf(chunk)

        // A spine entry with nothing speakable on it — a cover, a divider — has nothing
        // to play; a voice that is not downloaded cannot play anything.
        val blank = count == 0
        val play = autoPlay && !blank && !_uiState.value.needsVoice

        // Decided before the state is published, so the reader never shows a pause
        // button for audio that was never going to start.
        send(ReaderEvent.ChapterLoaded(start, play))
        _uiState.update { it.copy(chapter = chapter, isLoading = false) }
        progress.markChapterOpened(bookId, chapter.id)
        // Opened from the list, a chapter keeps what it had: looking into a finished one
        // must not unfinish it.
        if (at != null) saveProgress(start)
        if (blank) playback?.stop() else prepare(chapter, chunk, play)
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
                .setTitle(context.chapterTitle(chapter.title, chapter.index))
                .setArtist(context.bookTitle(book?.title.orEmpty()))
                .setArtworkUri(artwork().toUri())
                .build(),
        )
    }

    private fun artwork(): File =
        book?.coverImagePath?.let(::File)?.takeIf { it.exists() }
            ?: generatedCoverFile(context.bookTitle(book?.title.orEmpty()), File(context.cacheDir, "covers"))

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
                        needsModel = (outcome.exceptionOrNull() as? AppException)?.code == ErrorCode.MODEL_MISSING,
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
        return translator.translate(text, previous, from.translateTo)
    }

    // ── Plumbing ──────────────────────────────────────────────────────────────

    /**
     * Leaving the reader ends the listening. This screen is what keeps the place, turns
     * the chapter and runs the timer; a voice going on without it would read past the
     * end of the chapter into silence and lose the place it had reached. Going to the
     * home screen or locking the phone does not clear this, so listening carries on there.
     */
    override fun onCleared() {
        translateJob?.cancel()
        sleepJob?.cancel()
        playback?.stop()
        playback?.release()
    }
}
