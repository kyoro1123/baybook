package com.example.readio.ui.voice

import android.content.Context
import androidx.annotation.OptIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.example.readio.data.speech.SpeechRequest
import com.example.readio.data.speech.SpeechSynthesizer
import com.example.readio.data.speech.speechMediaSourceFactory
import com.example.readio.domain.model.Language
import com.example.readio.domain.model.Speaker
import com.example.readio.domain.repository.EpubRepository
import com.example.readio.ui.design.GlassIconButton
import com.example.readio.ui.design.ListRow
import com.example.readio.ui.design.RowDivider
import com.example.readio.ui.design.Section
import com.example.readio.ui.theme.Palette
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
    private val epubRepository: EpubRepository,
    private val synthesizer: SpeechSynthesizer,
) : ViewModel() {

    private val bookId: String = checkNotNull(savedStateHandle["bookId"])

    private val _state = MutableStateFlow(VoiceUiState())
    val state = _state.asStateFlow()

    /** Made on the first sample: most visits to the sheet never ask for one. */
    private var player: ExoPlayer? = null

    init {
        viewModelScope.launch {
            epubRepository.observeBook(bookId).filterNotNull().collect { book ->
                _state.update { it.copy(language = book.language, current = book.voice.speaker) }
            }
        }
    }

    fun setVoice(speaker: Speaker) {
        stopPreview()
        viewModelScope.launch { epubRepository.setVoice(bookId, speaker.id) }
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

                    override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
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

    Section(header = "音色") {
        state.options.forEachIndexed { index, speaker ->
            if (index > 0) RowDivider()
            VoiceRow(
                speaker = speaker,
                detail = voiceDetail(speaker),
                selected = state.current == speaker,
                previewing = state.previewing == speaker,
                onClick = { if (state.current != speaker) viewModel.setVoice(speaker) },
                onPreview = { viewModel.preview(speaker) },
            )
        }
    }
}

/** What a voice is for, concretely: the language (and dialect) it was recorded in, then how it sounds. */
internal fun voiceDetail(speaker: Speaker): String = "${speaker.accent} · ${speaker.description}"

/**
 * A voice. The tick on the right means "this one", and is used for nothing else in the
 * app; hearing it is the round button on the left, since that is what the choice is
 * really about.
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
    ListRow(
        title = speaker.label,
        subtitle = detail,
        leading = {
            Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) {
                GlassIconButton(
                    if (previewing) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                    if (previewing) "停止试听" else "试听 ${speaker.label}",
                    onPreview,
                    size = 32.dp, tint = Palette.Accent, filled = true,
                )
            }
        },
        trailing = {
            Row(Modifier.width(24.dp), horizontalArrangement = Arrangement.End) {
                if (selected) Icon(Icons.Rounded.Check, "已选", tint = Palette.Accent, modifier = Modifier.size(20.dp))
            }
        },
        onClick = onClick,
    )
}
