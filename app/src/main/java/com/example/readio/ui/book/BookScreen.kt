package com.example.readio.ui.book

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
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

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("删除这本书？") },
            text = { Text("「${state.book?.title.orEmpty()}」及其全部缓存音频与阅读进度都会被移除。") },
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
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(
                top = padding.calculateTopPadding(),
                bottom = padding.calculateBottomPadding() + 24.dp,
            ),
        ) {
            // The language decides which voice can read the book and which way a
            // translation goes, so the reader states it once, here.
            item { SectionTitle("语言") }
            item {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                    Language.entries.forEachIndexed { index, language ->
                        SegmentedButton(
                            selected = state.book?.language == language,
                            onClick = { viewModel.setLanguage(language) },
                            shape = SegmentedButtonDefaults.itemShape(index, Language.entries.size),
                        ) { Text(language.label) }
                    }
                }
            }

            item { SectionTitle("音色") }
            item {
                VoiceRow(
                    name = "系统朗读",
                    detail = "随取随读，不占空间",
                    selected = state.book?.voiceId.isNullOrEmpty(),
                    onClick = { viewModel.setVoice("") },
                )
            }
            items(state.voiceOptions, key = { it.id }) { voice ->
                VoiceRow(
                    name = voice.displayName,
                    detail = "需要先缓存章节",
                    selected = state.book?.voiceId == voice.id,
                    onClick = { viewModel.setVoice(voice.id) },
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

            item {
                TextButton(
                    onClick = { confirmDelete = true },
                    modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                ) {
                    Text("删除本书", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 8.dp),
    )
}

@Composable
private fun VoiceRow(name: String, detail: String, selected: Boolean, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(name) },
        supportingContent = { Text(detail) },
        trailingContent = { if (selected) Icon(Icons.Default.Check, contentDescription = "已选择") },
        modifier = Modifier.clickable(onClick = onClick),
    )
}

