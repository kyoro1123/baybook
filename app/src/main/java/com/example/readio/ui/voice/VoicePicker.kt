package com.example.readio.ui.voice

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.example.readio.data.repository.SettingsStore
import com.example.readio.data.tts.SynthesisApi
import com.example.readio.data.tts.VoicePreview
import com.example.readio.domain.model.ClonedVoice
import com.example.readio.domain.repository.EpubRepository
import com.example.readio.ui.design.AlertAction
import com.example.readio.ui.design.AlertRole
import com.example.readio.ui.design.GlassAlert
import com.example.readio.ui.design.GlassIconButton
import com.example.readio.ui.design.ListRow
import com.example.readio.ui.design.RowDivider
import com.example.readio.ui.design.Section
import com.example.readio.ui.theme.Palette
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class VoiceUiState(
    /** The book's voice; empty is the built-in one. */
    val current: String = "",
    /** What the server reports. Empty away from home, which is not the same as none. */
    val voices: List<ClonedVoice> = emptyList(),
    val reachable: Boolean = true,
    /** The voice whose reference recording is being fetched or played. */
    val previewing: String? = null,
) {
    /**
     * The book keeps its voice whether or not the server can be reached, so the voice it
     * is set to always has a row — otherwise an unreachable server looks like a book
     * with nothing selected at all.
     */
    val options: List<ClonedVoice>
        get() {
            if (current.isEmpty() || voices.any { it.id == current }) return voices
            return voices + ClonedVoice(current, current)
        }
}

/**
 * Whose voice reads a book. It lives with the player, not on the book's detail page:
 * changing and trying voices is something done while listening, and three screens
 * away it was a setting nobody found.
 */
@HiltViewModel
class VoicePickerViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val epubRepository: EpubRepository,
    private val api: SynthesisApi,
    private val settings: SettingsStore,
    private val preview: VoicePreview,
) : ViewModel() {

    private val bookId: String = checkNotNull(savedStateHandle["bookId"])

    private val _state = MutableStateFlow(VoiceUiState())
    val state = _state.asStateFlow()

    init {
        viewModelScope.launch {
            epubRepository.observeBook(bookId).filterNotNull().collect { book ->
                _state.update { it.copy(current = book.voiceId) }
            }
        }
        // Re-read whenever the server address changes, so configuring one in settings and
        // coming back does not leave a list that is empty for no visible reason.
        viewModelScope.launch {
            settings.server.collect { server ->
                if (!server.isConfigured) {
                    _state.update { it.copy(voices = emptyList(), reachable = false) }
                    return@collect
                }
                runCatching { api.listVoices(server) }
                    .onSuccess { list -> _state.update { it.copy(voices = list, reachable = true) } }
                    .onFailure { _state.update { it.copy(reachable = false) } }
            }
        }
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
            _state.update { it.copy(previewing = voiceId) }
            runCatching { preview.play(server, voiceId) }
                .onFailure { _state.update { s -> s.copy(reachable = false) } }
            _state.update { it.copy(previewing = null) }
        }
    }

    override fun onCleared() = preview.stop()
}

/** The voice group, with its own "are you sure" for a change that makes cached audio stale. */
@Composable
fun VoiceSection(viewModel: VoicePickerViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var pending by remember { mutableStateOf<String?>(null) }

    // Changing voice is not destructive — the old audio stays and comes back if they
    // switch back — but a cloned voice has to be cached before it plays, which is worth
    // one sentence before it happens rather than a silent surprise later. Going back to
    // the built-in voice needs no warning: it reads at once.
    pending?.let { voiceId ->
        GlassAlert(
            title = "换成这个音色？",
            message = "克隆音色要先缓存章节才能收听。原来音色的音频会保留，换回去就能直接听。",
            onDismiss = { pending = null },
            actions = listOf(
                AlertAction("取消", AlertRole.Cancel) { pending = null },
                AlertAction("更换") { pending = null; viewModel.setVoice(voiceId) },
            ),
        )
    }

    Section(
        header = "音色",
        footer = if (!state.reachable) "连不上朗读服务器，暂时只能列出这本书正在用的音色。" else null,
    ) {
        // The preview slot is held open only to line names up with rows that have a
        // preview button. With no clone voices listed there is nothing to line up with.
        val aligned = state.options.isNotEmpty()
        VoiceRow(
            name = "系统朗读",
            detail = "随取随读，不占空间",
            reserveSlot = aligned,
            selected = state.current.isEmpty(),
            onClick = { if (state.current.isNotEmpty()) viewModel.setVoice("") },
        )
        state.options.forEach { voice ->
            RowDivider()
            VoiceRow(
                name = voice.displayName,
                detail = "克隆音色 · 需先缓存",
                selected = state.current == voice.id,
                onClick = { if (state.current != voice.id) pending = voice.id },
                onPreview = { viewModel.previewVoice(voice.id) },
                previewing = state.previewing == voice.id,
            )
        }
    }
}

/**
 * A voice. The tick on the right means "this one", and is used for nothing else in the
 * app; hearing the recording is the round button, since that is what the choice is
 * really about.
 */
@Composable
private fun VoiceRow(
    name: String,
    detail: String,
    selected: Boolean,
    onClick: () -> Unit,
    onPreview: (() -> Unit)? = null,
    previewing: Boolean = false,
    reserveSlot: Boolean = true,
) {
    val slot: @Composable () -> Unit = {
        Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) {
            when {
                onPreview == null -> Unit
                previewing -> CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Palette.Accent)
                else -> GlassIconButton(
                    Icons.Rounded.PlayArrow, "试听 $name", onPreview,
                    size = 32.dp, tint = Palette.Accent, filled = true,
                )
            }
        }
    }
    ListRow(
        title = name,
        subtitle = detail,
        leading = if (!reserveSlot && onPreview == null) null else slot,
        trailing = {
            Row(Modifier.width(24.dp), horizontalArrangement = Arrangement.End) {
                if (selected) Icon(Icons.Rounded.Check, "已选", tint = Palette.Accent, modifier = Modifier.size(20.dp))
            }
        },
        onClick = onClick,
    )
}
