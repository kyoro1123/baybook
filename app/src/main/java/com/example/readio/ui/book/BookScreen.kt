package com.example.readio.ui.book

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import com.example.readio.domain.model.megabytes
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.material3.*
import com.example.readio.ui.common.SectionLabel
import com.example.readio.ui.common.BackButton
import com.example.readio.ui.common.FeedbackTone
import com.example.readio.ui.common.FeedbackOverlay
import com.example.readio.ui.common.Feedback
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.readio.domain.model.Language

/**
 * What this book *is*: the language it is written in, the voice that reads it, and
 * whether to keep it at all.
 *
 * None of it is a global preference — a Chinese novel does not stop being Chinese
 * because the next book is English — and none of it is navigation. Chapters live in
 * the player, which is where a reader is when they want to move between them.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookScreen(
    onBack: () -> Unit,
    viewModel: BookViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmClearAudio by remember { mutableStateOf(false) }

    if (confirmClearAudio) {
        AlertDialog(
            onDismissRequest = { confirmClearAudio = false },
            title = { Text("清除本书的音频？") },
            // What survives is the point of the sentence: this is how you get space
            // back without giving up the book or your place in it.
            text = {
                Text(
                    "将释放 ${state.audioBytes.megabytes} MB。阅读进度、语言和音色都不受影响，" +
                        "重新缓存后即可继续收听。"
                )
            },
            confirmButton = {
                TextButton(onClick = { confirmClearAudio = false; viewModel.clearAudio() }) {
                    Text("清除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmClearAudio = false }) { Text("取消") } },
        )
    }
    var pendingVoice by remember { mutableStateOf<String?>(null) }

    // Changing voice is not destructive — the old audio stays and comes back if they
    // switch back — but it does mean everything cached is suddenly the wrong voice, and
    // that is worth one sentence before it happens rather than a silent surprise later.
    pendingVoice?.let { voiceId ->
        AlertDialog(
            onDismissRequest = { pendingVoice = null },
            title = { Text("换成这个音色？") },
            text = { Text("已经缓存的章节属于原来的音色，换过之后需要重新缓存。原来的音频会保留，换回去就能直接听。") },
            confirmButton = {
                TextButton(onClick = { pendingVoice = null; viewModel.setVoice(voiceId) }) { Text("更换") }
            },
            dismissButton = { TextButton(onClick = { pendingVoice = null }) { Text("取消") } },
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("删除这本书？") },
            // Named rather than counted: hours of synthesis is the part of this that
            // cannot be undone by importing the file again.
            text = {
                Text(
                    "「${state.book?.title.orEmpty()}」及其全部阅读进度都会被移除。" +
                        if (state.audioBytes > 0) "已缓存的 ${state.audioBytes.megabytes} MB 音频也会一并删除，需要重新合成。"
                        else "这本书还没有缓存过音频。"
                )
            },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; viewModel.delete(onBack) }) {
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("取消") } },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(state.book?.title.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                navigationIcon = { BackButton(onBack) },
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize()) {
            LazyColumn(
                contentPadding = PaddingValues(
                    top = padding.calculateTopPadding(),
                    bottom = padding.calculateBottomPadding() + 24.dp,
                ),
            ) {
                // The language decides which voice can read the book and which way a
                // translation goes, so the reader states it once, here.
                item { SectionLabel("语言", Modifier.padding(horizontal = 20.dp)) }
                item {
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                        Language.entries.forEachIndexed { index, language ->
                            SegmentedButton(
                                icon = {},
                                selected = state.book?.language == language,
                                onClick = { viewModel.setLanguage(language) },
                                shape = SegmentedButtonDefaults.itemShape(index, Language.entries.size),
                            ) { Text(language.label) }
                        }
                    }
                }

                item { SectionLabel("音色", Modifier.padding(horizontal = 20.dp)) }
                item {
                    VoiceRow(
                        name = "系统朗读",
                        detail = "随取随读，不占空间",
                        selected = state.book?.voiceId.isNullOrEmpty(),
                        onClick = { pendingVoice = "" },
                    )
                }
                items(state.voiceOptions, key = { it.id }) { voice ->
                    VoiceRow(
                        name = voice.displayName,
                        detail = "需要先缓存章节",
                        selected = state.book?.voiceId == voice.id,
                        onClick = { pendingVoice = voice.id },
                        onPreview = { viewModel.previewVoice(voice.id) },
                        previewing = state.previewing == voice.id,
                    )
                }

                if (!state.voicesReachable) {
                    item {
                        Text(
                            "连不上朗读服务器，暂时只能列出这本书正在用的音色。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                        )
                    }
                }

                // Reclaiming space and giving up the book are different sizes of decision,
                // so they are different rows — the mild one first, and only offered when
                // there is actually something to reclaim.
                if (state.audioBytes > 0) {
                    item {
                        TextButton(
                            onClick = { confirmClearAudio = true },
                            modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                        ) {
                            Text("清除本书音频 · ${state.audioBytes.megabytes} MB")
                        }
                    }
                }

                item {
                    TextButton(
                        onClick = { confirmDelete = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = if (state.audioBytes > 0) 0.dp else 16.dp),
                    ) {
                        Text("删除本书", color = MaterialTheme.colorScheme.error)
                    }
                }
            }

            FeedbackOverlay(state.notice?.let { Feedback(it) }, onDismiss = { viewModel.dismissNotice() })
        }
    }
}

@Composable
private fun VoiceRow(
    name: String,
    detail: String,
    selected: Boolean,
    onClick: () -> Unit,
    onPreview: (() -> Unit)? = null,
    previewing: Boolean = false,
) {
    // Selection is a colour, not an extra glyph. A tick that appears and disappears
    // takes width with it, so choosing a different voice would shove every preview
    // button sideways — the list would flinch each time you touched it. The colour
    // carries no meaning on its own, so `selectable` is what tells a screen reader.
    ListItem(
        headlineContent = { Text(name) },
        supportingContent = { Text(detail) },
        trailingContent = {
            // Hearing the recording is what the choice is about; the built-in voice
            // has no recording to hear, so it has no button.
            if (onPreview != null) {
                IconButton(onClick = onPreview) {
                    if (previewing) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    else Icon(Icons.Default.PlayCircleOutline, contentDescription = "试听")
                }
            }
        },
        colors = ListItemDefaults.colors(
            containerColor =
                if (selected) MaterialTheme.colorScheme.secondaryContainer
                else Color.Transparent,
            headlineColor =
                if (selected) MaterialTheme.colorScheme.onSecondaryContainer
                else MaterialTheme.colorScheme.onSurface,
        ),
        // Inset and rounded, not a band across the screen. Nord names #3B4252 as its
        // selection colour and it is the right colour — but Nord uses it to highlight a
        // line in an editor, where the text is dense and the highlight has to reach both
        // edges to be seen. In a list this open, a full-bleed rectangle with square
        // corners reads as a slab dropped on the page. Pulled in from the margins and
        // given a radius, the same colour reads as "this row", which is all it is for.
        modifier = Modifier
            .padding(horizontal = 12.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(14.dp))
            .selectable(selected = selected, onClick = onClick),
    )
}

