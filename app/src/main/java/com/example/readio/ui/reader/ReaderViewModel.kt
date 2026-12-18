package com.example.readio.ui.reader

import android.content.Context
import androidx.core.net.toUri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaMetadata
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
import com.example.readio.domain.model.ReadingPosition
import com.example.readio.domain.model.ReadingPreferences
import com.example.readio.domain.model.VoiceSpec
import com.example.readio.domain.reader.ReaderCommand
import com.example.readio.domain.reader.ReaderEvent
import com.example.readio.domain.reader.ReaderState
import com.example.readio.domain.reader.on
import com.example.readio.domain.repository.EpubRepository
import com.example.readio.ui.common.persist
import com.example.readio.ui.error.describe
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

/** What "读到这里就别念了" can mean: a span of minutes, or the end of what you are on. */
enum class SleepOption(val label: String, val minutes: Int?) {
    OFF("关闭", null),
    M15("15 分钟", 15),
    M30("30 分钟", 30),
    M60("60 分钟", 60),
    CHAPTER("本章结束", null),
}

data class TranslationState(
    val source: String,
    val translated: String? = null,
    val loading: Boolean = true,
    /** What went wrong, in words the reader can act on. Null while loading or on success. */
    val failure: String? = null,
)

data class ReaderUiState(
    val bookTitle: String = "",
    val coverPath: String? = null,
    val chapterTitle: String = "",
    val chapter: Chapter? = null,
    val reader: ReaderState = ReaderState(),
    val isLoading: Boolean = true,
    val error: String? = null,
    /** The voice's model is not on the phone yet: nothing can be heard until it is. */
    val needsVoice: Boolean = false,
    /** Listening to silence: the sentence wanted is still being spoken into existence. */
    val waiting: Boolean = false,
    val translation: TranslationState? = null,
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
    /**
     * The paragraph the translate button is about: set when it is first pressed, kept
     * while the card is put away and brought back, forgotten when the reader goes
     * somewhere else. The voice moving on does not move it.
     */
    private var translating: Pair<String, Int>? = null
    /** The translate button stopped the voice, so putting the card away starts it again. */
    private var resumeAfterTranslation = false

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
                _uiState.update { it.copy(isLoading = false, error = "无法连接播放服务") }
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
                _uiState.update { it.copy(bookTitle = loaded.title, coverPath = loaded.coverImagePath) }
                when {
                    // Import refuses an empty spine, but a book indexed before that rule
                    // could still have none; it gets a sentence instead of a crash.
                    previous == null && loaded.chapters.isEmpty() -> _uiState.update {
                        it.copy(isLoading = false, error = "这本书没有可以朗读的章节")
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

    // Going somewhere else yourself puts the translation away; the voice moving on does not.
    fun onTouchDown() {
        forgetTranslation()
        send(ReaderEvent.TouchDown)
    }
    fun onTouchUp() = send(ReaderEvent.TouchUp)
    fun onPlayPause() {
        // The reader has taken charge of the voice; putting the card away leaves it be.
        resumeAfterTranslation = false
        send(ReaderEvent.PlayPause)
    }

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
        forgetTranslation()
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
        forgetTranslation()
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

    /**
     * The translate button: the paragraph's translation, shown or put away. Checking a
     * detail means flipping between the two, so it keeps coming back to the same
     * paragraph; a different one only after the reader has gone somewhere else.
     *
     * Showing it stops the voice, and putting it away starts it again. A voice that read
     * on would move the page on under the card, and the translation would belong to a
     * paragraph that had left the middle of the screen. Stopping also leaves the model
     * the whole CPU, so the translation comes sooner.
     */
    fun toggleTranslation() {
        if (_uiState.value.translation != null) {
            dismissTranslation()
            if (resumeAfterTranslation && !_uiState.value.reader.playing) send(ReaderEvent.PlayPause)
            resumeAfterTranslation = false
        } else {
            if (_uiState.value.reader.playing) {
                resumeAfterTranslation = true
                send(ReaderEvent.PlayPause)
            }
            showTranslation()
        }
    }

    /** Going elsewhere: the card goes, and the voice stays as the reader now leaves it. */
    private fun forgetTranslation() {
        translating = null
        resumeAfterTranslation = false
        dismissTranslation()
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
        val (next, commands) = _uiState.value.reader.on(event)
        _uiState.update { it.copy(reader = next) }
        commands.forEach { run(it, player) }
    }

    // ── Commands out ──────────────────────────────────────────────────────────

    private fun run(command: ReaderCommand, player: ChapterPlayback) = when (command) {
        ReaderCommand.Play -> if (_uiState.value.needsVoice) Unit else player.play()
        ReaderCommand.Pause -> player.pause()
        is ReaderCommand.SeekTo -> player.seekToSentence(command.sentence)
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
     * cover rides along so a lock screen and a car head unit show the book rather than
     * a grey square.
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
                .setArtworkUri(book?.coverImagePath?.let { File(it).toUri() })
                .build(),
        )
    }

    // ── Translation ───────────────────────────────────────────────────────────

    private fun showTranslation() {
        val state = _uiState.value
        val chapter = state.chapter ?: return
        val chunk = translating?.takeIf { it.first == chapter.id }?.second ?: state.chunk
        translating = chapter.id to chunk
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

    override fun onCleared() {
        translateJob?.cancel()
        sleepJob?.cancel()
        playback?.release()
    }
}
