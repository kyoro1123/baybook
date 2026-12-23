package app.baybook.ui.voice

import android.content.Context
import androidx.annotation.OptIn
import androidx.annotation.StringRes
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import app.baybook.R
import app.baybook.data.repository.BookRepository
import app.baybook.data.speech.SpeechRequest
import app.baybook.data.speech.SpeechSynthesizer
import app.baybook.data.speech.speechMediaSourceFactory
import app.baybook.domain.model.Language
import app.baybook.domain.model.Speaker
import app.baybook.ui.design.ChosenTick
import app.baybook.ui.design.GlassIconButton
import app.baybook.ui.design.Haptic
import app.baybook.ui.design.ListRow
import app.baybook.ui.design.MOTION_MS
import app.baybook.ui.design.RowDivider
import app.baybook.ui.design.Section
import app.baybook.ui.design.rememberHaptics
import app.baybook.ui.theme.Palette
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class VoiceUiState(
    val language: Language = Language.ZH,
    val current: Speaker = Speaker.default(Language.ZH),
    /** The voice whose sample is playing, or being made to play. */
    val previewing: Speaker? = null,
) {
    val options: List<Speaker> get() = Speaker.forLanguage(language)
}

/**
 * Whose voice reads a book. It lives with the player, not on the book's detail page:
 * changing and trying voices is something done while listening.
 *
 * A sample is one sentence in the book's language, made by the same engine and cached
 * like any other, so the second listen is instant and costs nothing.
 */
@OptIn(UnstableApi::class)
@HiltViewModel
class VoicePickerViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    @param:ApplicationContext private val context: Context,
    private val bookRepository: BookRepository,
    private val synthesizer: SpeechSynthesizer,
) : ViewModel() {

    private val bookId: String = checkNotNull(savedStateHandle["bookId"])

    private val _state = MutableStateFlow(VoiceUiState())
    val state = _state.asStateFlow()

    /** Made on the first sample: most visits to the sheet never ask for one. */
    private var player: ExoPlayer? = null

    init {
        viewModelScope.launch {
            bookRepository.observeBook(bookId).filterNotNull().collect { book ->
                _state.update { it.copy(language = book.language, current = book.voice.speaker) }
            }
        }
    }

    fun setVoice(speaker: Speaker) {
        stopPreview()
        viewModelScope.launch { bookRepository.setVoice(bookId, speaker.id) }
    }

    /** Tapping the sample that is playing stops it. */
    fun preview(speaker: Speaker) {
        if (_state.value.previewing == speaker) return stopPreview()
        val language = _state.value.language
        val request = SpeechRequest(SAMPLE.getValue(language), speaker, language)
        val p = player ?: ExoPlayer.Builder(context)
            .setMediaSourceFactory(speechMediaSourceFactory(synthesizer))
            // One voice at a time, by the system's own rule: taking audio focus pauses
            // the book if it is being read, exactly as another app's sound would.
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            .build()
            .also { created ->
                created.addListener(object : Player.Listener {
                    override fun onPlaybackStateChanged(state: Int) {
                        if (state == Player.STATE_ENDED) _state.update { it.copy(previewing = null) }
                    }

                    // Another sound took over, the book itself included: the sample is not
                    // coming back, so its button must not go on offering to stop it.
                    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                        if (!playWhenReady) _state.update { it.copy(previewing = null) }
                    }

                    override fun onPlayerError(error: PlaybackException) {
                        _state.update { it.copy(previewing = null) }
                    }
                })
                player = created
            }
        _state.update { it.copy(previewing = speaker) }
        p.setMediaItem(MediaItem.fromUri(request.toUri()))
        p.prepare()
        p.play()
    }

    private fun stopPreview() {
        player?.stop()
        _state.update { it.copy(previewing = null) }
    }

    override fun onCleared() {
        player?.release()
        player = null
    }

    private companion object {
        val SAMPLE = mapOf(
            Language.ZH to "你好，接下来由我为你朗读这本书。",
            Language.EN to "Hello, I'll be reading this book to you.",
        )
    }
}

@Composable
fun VoiceSection(viewModel: VoicePickerViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    Section(header = stringResource(R.string.voices)) {
        state.options.forEachIndexed { index, speaker ->
            if (index > 0) RowDivider()
            VoiceRow(
                speaker = speaker,
                detail = voiceDetail(speaker),
                selected = state.current == speaker,
                previewing = state.previewing == speaker,
                onClick = { viewModel.setVoice(speaker) },
                onPreview = { viewModel.preview(speaker) },
            )
        }
    }
}

/** A voice in words: its name, the accent it speaks with, and what it is. */
private class VoiceWords(@param:StringRes val name: Int, @param:StringRes val accent: Int, @param:StringRes val sound: Int)

private val Speaker.words: VoiceWords get() = when (this) {
    Speaker.ZH_MALE_1 -> VoiceWords(R.string.speaker_zh_male_1, R.string.accent_mandarin, R.string.voice_from_literary)
    Speaker.ZH_MALE_2 -> VoiceWords(R.string.speaker_zh_male_2, R.string.accent_mandarin, R.string.voice_from_announcing)
    Speaker.ZH_FEMALE_1 -> VoiceWords(R.string.speaker_zh_female_1, R.string.accent_mandarin, R.string.voice_from_literary)
    Speaker.ZH_FEMALE_2 -> VoiceWords(R.string.speaker_zh_female_2, R.string.accent_mandarin, R.string.voice_from_announcing)
    Speaker.RUPERT -> VoiceWords(R.string.speaker_rupert, R.string.accent_british, R.string.voice_male)
    Speaker.WYATT -> VoiceWords(R.string.speaker_wyatt, R.string.accent_american, R.string.voice_male)
    Speaker.IMOGEN -> VoiceWords(R.string.speaker_imogen, R.string.accent_british, R.string.voice_female)
    Speaker.SAVANNAH -> VoiceWords(R.string.speaker_savannah, R.string.accent_american, R.string.voice_female)
}

/** What a voice is, concretely: its accent, then what it is. */
@Composable
private fun voiceDetail(speaker: Speaker): String =
    stringResource(R.string.voice_detail, stringResource(speaker.words.accent), stringResource(speaker.words.sound))

/**
 * A voice: chosen with the row, marked by the tick; heard with the round button on the
 * left, since how it sounds is what the choice is really about.
 */
@Composable
private fun VoiceRow(
    speaker: Speaker,
    detail: String,
    selected: Boolean,
    previewing: Boolean,
    onClick: () -> Unit,
    onPreview: () -> Unit,
) {
    val name = stringResource(speaker.words.name)
    val haptic = rememberHaptics()
    ListRow(
        title = name,
        subtitle = detail,
        leading = {
            // Takes the disc's room in the row, while the button round it is a fingertip wide.
            Box(Modifier.size(32.dp).wrapContentSize(unbounded = true)) {
                // Play and stop fade into each other; the ring around them stays put.
                Crossfade(previewing, animationSpec = tween(MOTION_MS), label = "preview") { on ->
                    GlassIconButton(
                        if (on) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                        if (on) stringResource(R.string.stop_preview) else stringResource(R.string.preview_voice, name),
                        {
                            haptic(if (on) Haptic.ToggleOff else Haptic.ToggleOn)
                            onPreview()
                        },
                        tint = Palette.Accent, disc = 32.dp,
                    )
                }
            }
        },
        trailing = {
            ChosenTick(selected)
        },
        onClick = {
            if (!selected) {
                haptic(Haptic.Tick)
                onClick()
            }
        },
    )
}
