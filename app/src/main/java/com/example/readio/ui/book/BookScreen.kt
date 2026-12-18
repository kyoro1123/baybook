package com.example.readio.ui.book

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.readio.domain.model.Language
import com.example.readio.domain.model.megabytes
import com.example.readio.ui.design.AlertAction
import com.example.readio.ui.design.AlertRole
import com.example.readio.ui.design.BackButton
import com.example.readio.ui.design.CoverArt
import com.example.readio.ui.design.Feedback
import com.example.readio.ui.design.FeedbackOverlay
import com.example.readio.ui.design.GlassAlert
import com.example.readio.ui.design.GlassIconButton
import com.example.readio.ui.design.GlassScaffold
import com.example.readio.ui.design.GlassTopBar
import com.example.readio.ui.design.ListRow
import com.example.readio.ui.design.RowDivider
import com.example.readio.ui.design.Section
import com.example.readio.ui.design.SegmentedControl
import com.example.readio.ui.theme.Palette

/**
 * What this book *is*: the language it is written in, the voice that reads it, and
 * whether to keep it at all.
 *
 * None of it is a global preference — a Chinese novel does not stop being Chinese
 * because the next book is English — and none of it is navigation. Chapters live in
 * the player, which is where a reader is when they want to move between them.
 */
@Composable
fun BookScreen(
    onBack: () -> Unit,
    viewModel: BookViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val book = state.book
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmClearAudio by remember { mutableStateOf(false) }
    var pendingVoice by remember { mutableStateOf<String?>(null) }

    if (confirmClearAudio) {
        GlassAlert(
            title = "清除本书的音频？",
            // What survives is the point of the sentence: this is how you get space back
            // without giving up the book or your place in it.
            message = "将释放 ${state.audioBytes.megabytes} MB。阅读进度、语言和音色都不受影响，重新缓存后即可继续收听。",
            onDismiss = { confirmClearAudio = false },
            actions = listOf(
                AlertAction("取消", AlertRole.Cancel) { confirmClearAudio = false },
                AlertAction("清除", AlertRole.Destructive) { confirmClearAudio = false; viewModel.clearAudio() },
            ),
        )
    }

    // Changing voice is not destructive — the old audio stays and comes back if they
    // switch back — but everything cached is suddenly the wrong voice, which is worth
    // one sentence before it happens rather than a silent surprise later.
    pendingVoice?.let { voiceId ->
        GlassAlert(
            title = "换成这个音色？",
            message = "已经缓存的章节属于原来的音色，换过之后需要重新缓存。原来的音频会保留，换回去就能直接听。",
            onDismiss = { pendingVoice = null },
            actions = listOf(
                AlertAction("取消", AlertRole.Cancel) { pendingVoice = null },
                AlertAction("更换") { pendingVoice = null; viewModel.setVoice(voiceId) },
            ),
        )
    }

    if (confirmDelete) {
        GlassAlert(
            title = "删除这本书？",
            // Named rather than counted: hours of synthesis is the part of this that
            // cannot be undone by importing the file again.
            message = "「${book?.title.orEmpty()}」及其全部阅读进度都会被移除。" +
                if (state.audioBytes > 0) "已缓存的 ${state.audioBytes.megabytes} MB 音频也会一并删除，需要重新合成。"
                else "",
            onDismiss = { confirmDelete = false },
            actions = listOf(
                AlertAction("取消", AlertRole.Cancel) { confirmDelete = false },
                AlertAction("删除", AlertRole.Destructive) { confirmDelete = false; viewModel.delete(onBack) },
            ),
        )
    }

    GlassScaffold(
        topBar = { GlassTopBar(navigation = { BackButton(onBack) }) },
        overlay = { padding ->
            FeedbackOverlay(state.notice?.let { Feedback(it) }, onDismiss = viewModel::dismissNotice, padding = padding)
        },
    ) { padding ->
        if (book == null) return@GlassScaffold
        LazyColumn(
            contentPadding = PaddingValues(
                top = padding.calculateTopPadding(),
                bottom = padding.calculateBottomPadding() + 40.dp,
            ),
            modifier = Modifier.fillMaxSize(),
        ) {
            item {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    CoverArt(
                        title = book.title,
                        path = book.coverImagePath,
                        modifier = Modifier.width(140.dp).height(210.dp),
                        elevation = 24.dp,
                    )
                    Spacer(Modifier.height(18.dp))
                    Text(book.title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                    book.author?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Palette.SecondaryLabel,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                    Text(
                        "${book.chapterCount} 章",
                        style = MaterialTheme.typography.bodySmall,
                        color = Palette.TertiaryLabel,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }

            // The language decides how the voice reads and which way a translation goes,
            // so the reader states it once, here.
            item {
                Section(header = "语言", footer = "决定朗读的语言和翻译的方向。") {
                    SegmentedControl(
                        options = Language.entries.map { it.label },
                        selected = Language.entries.indexOf(book.language),
                        onSelect = { viewModel.setLanguage(Language.entries[it]) },
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }

            item {
                Section(
                    header = "音色",
                    footer = if (!state.voicesReachable) "连不上朗读服务器，暂时只能列出这本书正在用的音色。"
                    else "克隆音色由朗读服务器合成，章节需要先缓存才能收听。",
                ) {
                    // The preview slot is held open only to line names up with rows that
                    // have a preview button. With no clone voices listed there is nothing to
                    // line up with, and the slot was just a hole before "系统朗读".
                    val aligned = state.voiceOptions.isNotEmpty()
                    VoiceRow(
                        name = "系统朗读",
                        detail = "随取随读，不占空间",
                        reserveSlot = aligned,
                        selected = book.voiceId.isEmpty(),
                        onClick = { if (book.voiceId.isNotEmpty()) pendingVoice = "" },
                    )
                    state.voiceOptions.forEach { voice ->
                        RowDivider()
                        VoiceRow(
                            name = voice.displayName,
                            detail = "克隆音色",
                            selected = book.voiceId == voice.id,
                            onClick = { if (book.voiceId != voice.id) pendingVoice = voice.id },
                            onPreview = { viewModel.previewVoice(voice.id) },
                            previewing = state.previewing == voice.id,
                        )
                    }
                }
            }

            // Reclaiming space and giving up the book are different sizes of decision,
            // so they are different groups — the mild one first.
            if (state.audioBytes > 0) {
                item {
                    Section(header = "存储") {
                        ListRow(
                            title = "清除本书音频",
                            titleColor = Palette.Accent,
                            value = "${state.audioBytes.megabytes} MB",
                            onClick = { confirmClearAudio = true },
                        )
                    }
                }
            }

            item {
                Section {
                    ListRow(
                        title = "删除本书",
                        titleColor = Palette.Destructive,
                        onClick = { confirmDelete = true },
                    )
                }
            }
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
