package com.example.readio.ui.book

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PlayArrow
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
import com.example.readio.ui.design.GlassScaffold
import com.example.readio.ui.design.GlassTopBar
import com.example.readio.ui.design.ListRow
import com.example.readio.ui.design.Section
import com.example.readio.ui.design.SegmentedControl
import com.example.readio.ui.theme.Palette

/**
 * What this book *is*: the language it is written in, and whether to keep it and its
 * audio. The voice that reads it lives with the player, where it is changed while
 * listening.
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
                Section(header = "语言", footer = "决定朗读的语言和翻译的方向。", bare = true) {
                    SegmentedControl(
                        options = Language.entries.map { it.label },
                        selected = Language.entries.indexOf(book.language),
                        onSelect = { viewModel.setLanguage(Language.entries[it]) },
                    )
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

