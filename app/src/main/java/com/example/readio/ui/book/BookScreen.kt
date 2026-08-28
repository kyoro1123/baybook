package com.example.readio.ui.book

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.readio.data.queue.ChapterCacheState
import com.example.readio.domain.model.Language
import com.example.readio.ui.error.describe

/**
 * One book, and every decision about it in one place: what language it is in, who
 * reads it, and which chapters are ready to listen to offline.
 *
 * None of this is a global preference. Language and voice belong to the book because
 * that is where they are true — a Chinese novel does not stop being Chinese when the
 * next book is English.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookScreen(
    onBack: () -> Unit,
    /** Distinct from [onBack]: the screen below this one is showing the deleted book. */
    onDeleted: () -> Unit,
    onRead: (chapterId: String) -> Unit,
    viewModel: BookViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var confirmDelete by remember { mutableStateOf(false) }

    LaunchedEffect(state.notice) {
        state.notice?.let { snackbar.showSnackbar(it); viewModel.dismissNotice() }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("删除这本书？") },
            text = { Text("「${state.book?.title.orEmpty()}」及其全部缓存音频与阅读进度都会被移除。") },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; viewModel.delete(onDeleted) }) {
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("取消") } },
        )
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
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

            if (state.canCache) {
                item { SectionTitle("缓存") }
                item {
                    CacheControl(
                        count = state.cacheCount,
                        ceiling = state.cacheCeiling,
                        onCount = viewModel::setCacheCount,
                        onCache = viewModel::cacheNext,
                    )
                }
            }

            item { SectionTitle("章节 · ${state.chapters.size}") }
            items(state.chapters, key = { it.id }) { row ->
                ChapterRowItem(
                    row = row,
                    onClick = { onRead(row.id) },
                    onCancel = { viewModel.cancelChapter(row.id) },
                )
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

/**
 * A number and a button. The stepper cannot be pushed past what is left to do, so
 * "缓存接下来 N 章" is always a promise the app can keep.
 */
@Composable
private fun CacheControl(count: Int, ceiling: Int, onCount: (Int) -> Unit, onCache: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        IconButton(onClick = { onCount(count - 1) }, enabled = count > 1) {
            Icon(Icons.Default.Remove, contentDescription = "减少")
        }
        Text("$count", style = MaterialTheme.typography.titleMedium)
        IconButton(onClick = { onCount(count + 1) }, enabled = count < ceiling) {
            Icon(Icons.Default.Add, contentDescription = "增加")
        }
        Button(onClick = onCache, modifier = Modifier.weight(1f)) {
            Text("缓存接下来 $count 章")
        }
    }
}

@Composable
private fun ChapterRowItem(row: ChapterRow, onClick: () -> Unit, onCancel: () -> Unit) {
    ListItem(
        headlineContent = {
            Text(
                row.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontWeight = if (row.resuming) FontWeight.SemiBold else FontWeight.Normal,
            )
        },
        supportingContent = if (row.resuming) {
            { Text("上次读到这里") }
        } else null,
        trailingContent = { CacheBadge(row.cache, onCancel) },
        modifier = Modifier.clickable(onClick = onClick),
    )
}

/**
 * Four shapes and no percentage: the server takes hours over a chapter, so a bar that
 * crept forward would be a fiction. Queued and working can be cancelled; ready cannot,
 * because discarding audio that exists belongs with deleting the book.
 */
@Composable
private fun CacheBadge(state: ChapterCacheState, onCancel: () -> Unit) {
    val (icon, tint, label) = badge(state)
    when (state) {
        ChapterCacheState.Absent -> Unit

        ChapterCacheState.Queued, is ChapterCacheState.Working -> IconButton(onClick = onCancel) {
            Icon(icon, contentDescription = "$label · 点按取消", tint = tint)
        }

        else -> Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(24.dp))
    }
}

@Composable
private fun badge(state: ChapterCacheState): Triple<ImageVector, Color, String> = when (state) {
    ChapterCacheState.Absent ->
        Triple(Icons.Default.CloudDownload, MaterialTheme.colorScheme.onSurfaceVariant, "未缓存")

    ChapterCacheState.Queued ->
        Triple(Icons.Default.HourglassEmpty, MaterialTheme.colorScheme.onSurfaceVariant, "排队中")

    is ChapterCacheState.Working ->
        Triple(Icons.Default.HourglassEmpty, MaterialTheme.colorScheme.primary, "合成中")

    ChapterCacheState.Ready ->
        Triple(Icons.Default.Check, MaterialTheme.colorScheme.primary, "已缓存")

    is ChapterCacheState.Failed -> Triple(
        Icons.Default.ErrorOutline,
        MaterialTheme.colorScheme.error,
        state.code?.describe()?.message ?: "合成失败",
    )
}
