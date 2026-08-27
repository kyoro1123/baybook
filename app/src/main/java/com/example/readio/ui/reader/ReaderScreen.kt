package com.example.readio.ui.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.readio.domain.model.ChapterAudioStatus

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(
    onBack: () -> Unit,
    onChapterList: (bookId: String) -> Unit = {},
    viewModel: ReaderViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val prefs by viewModel.readingPrefs.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var pendingConfirm by remember { mutableStateOf<Confirm?>(null) }

    pendingConfirm?.let { confirm ->
        AlertDialog(
            onDismissRequest = { pendingConfirm = null },
            title = { Text(confirm.title) },
            text = { Text(confirm.body) },
            confirmButton = {
                TextButton(onClick = { pendingConfirm = null; viewModel.onClearChapterAudio() }) {
                    Text(confirm.action, color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { pendingConfirm = null }) { Text("取消") } }
        )
    }

    LaunchedEffect(state.audioError) {
        state.audioError?.let {
            snackbarHostState.showSnackbar(it, duration = SnackbarDuration.Long)
            viewModel.dismissAudioError()
        }
    }

    val progress by remember(state.playbackSentence, state.chapter) {
        derivedStateOf {
            val total = state.chapter?.text?.sentenceCount ?: 0
            if (total > 1) state.playbackSentence.toFloat() / (total - 1) else 0f
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(state.bookTitle, style = MaterialTheme.typography.titleSmall)
                        if (state.chapterTitle.isNotEmpty()) {
                            Text(
                                state.chapterTitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    IconButton(onClick = { onChapterList(viewModel.bookId) }) {
                        Icon(Icons.AutoMirrored.Filled.List, contentDescription = "章节列表")
                    }
                }
            )
        },
        bottomBar = {
            Column {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth().height(2.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
                PlayerBar(
                    isPlaying = state.isPlaying,
                    generating = state.audioGenerating,
                    generationProgress = state.audioProgress,
                    batchStatus = state.batchStatus,
                    onPlayPause = viewModel::onPlayPause,
                    onCacheChapter = viewModel::onCacheChapter,
                    onShowStatus = viewModel::onShowStatusCard,
                    onLongPress = { pendingConfirm = it },
                )
            }
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            val chapter = state.chapter
            when {
                state.isLoading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                state.error != null -> Text(
                    text = state.error ?: "",
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.align(Alignment.Center)
                )
                chapter != null -> ChunkWheel(
                    chunkCount = chapter.grouping.chunkCount,
                    chunkText = { chapter.grouping.chunkText(it) },
                    playbackChunk = state.playbackChunk,
                    spoken = if (state.isPlaying) {
                        SpokenSentence(state.playbackChunk, chapter.grouping.highlightRange(state.playbackSentence))
                    } else null,
                    following = state.following,
                    onUserScroll = viewModel::onUserScroll,
                    onChunkTap = viewModel::onChunkTap,
                    fontSize = prefs.fontSize.sp,
                    lineHeightMultiplier = prefs.lineHeightMultiplier,
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Browsing never stops playback; this offers the way back instead.
            AnimatedVisibility(
                visible = !state.following && state.chapter != null,
                enter = scaleIn(initialScale = 0.85f) + fadeIn(),
                exit = scaleOut(targetScale = 0.85f) + fadeOut(),
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp)
            ) {
                FollowPill(onClick = viewModel::onFollowAgain)
            }

            AnimatedVisibility(
                visible = state.translation != null,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                state.translation?.let { TranslationCard(it, viewModel::dismissTranslation) }
            }

            AnimatedVisibility(
                visible = state.showStatusCard && state.batchStatus != null,
                enter = slideInVertically { -it } + fadeIn(),
                exit = slideOutVertically { -it } + fadeOut(),
                modifier = Modifier.align(Alignment.TopCenter)
            ) {
                state.batchStatus?.let { StatusCard(it, viewModel::dismissStatusCard) }
            }
        }
    }
}

private data class Confirm(val title: String, val body: String, val action: String)

@Composable
private fun FollowPill(onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
        shadowElevation = 6.dp,
    ) {
        Text(
            "回到播放位置",
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
        )
    }
}

@Composable
private fun TranslationCard(state: TranslationState, onDismiss: () -> Unit) {
    Surface(
        tonalElevation = 8.dp,
        shadowElevation = 4.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = onDismiss
            )
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 20.dp, vertical = 14.dp)
                .heightIn(max = 220.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = state.source,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
            when {
                state.loading -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 1.5.dp)
                    Text(
                        "翻译中…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                state.failed -> Text(
                    "翻译失败，请检查网络后重试",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error
                )

                else -> Text(state.translated ?: "", style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun StatusCard(status: ChapterAudioStatus, onDismiss: () -> Unit) {
    Surface(
        tonalElevation = 8.dp,
        shadowElevation = 4.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = onDismiss
            )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when (status) {
                is ChapterAudioStatus.Downloading -> {
                    val determinate = status.progress in 0.01f..0.99f
                    if (determinate) {
                        CircularProgressIndicator(
                            progress = { status.progress },
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    }
                    Column {
                        Text(
                            status.label.ifBlank {
                                if (determinate) "合成中 ${(status.progress * 100).toInt()}%" else "处理中…"
                            },
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            "点击关闭，长按按钮取消",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                is ChapterAudioStatus.HasTaskId -> {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    Column {
                        Text("服务器正在合成…", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "再次点击沙漏查询最新状态",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                is ChapterAudioStatus.Error -> {
                    Icon(
                        Icons.Default.Warning,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        "合成失败：${status.message}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                else -> Unit
            }
        }
    }
}

/**
 * One button whose meaning follows the chapter's audio state: play/pause once audio
 * exists, download when it does not, progress while it is being made.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PlayerBar(
    isPlaying: Boolean,
    generating: Boolean,
    generationProgress: Float,
    batchStatus: ChapterAudioStatus?,
    onPlayPause: () -> Unit,
    onCacheChapter: () -> Unit,
    onShowStatus: () -> Unit,
    onLongPress: (Confirm) -> Unit,
) {
    BottomAppBar(contentPadding = PaddingValues(horizontal = 4.dp)) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                when (batchStatus) {
                    null, ChapterAudioStatus.NotApplicable ->
                        if (generating) {
                            GenerationRing(generationProgress)
                        } else {
                            IconButton(onClick = onPlayPause) { PlayPauseIcon(isPlaying) }
                        }

                    ChapterAudioStatus.NotDownloaded -> IconButton(
                        onClick = onCacheChapter,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            Icons.Default.CloudDownload,
                            contentDescription = "合成本章音频",
                            modifier = Modifier.size(30.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    is ChapterAudioStatus.Error -> HoldableButton(
                        onClick = onCacheChapter,
                        onLongClick = {
                            onLongPress(Confirm("清除失败记录？", "将删除本地失败记录及服务器任务，之后可重新合成。", "清除"))
                        }
                    ) {
                        Icon(
                            Icons.Default.CloudDownload,
                            contentDescription = "重试合成，长按清除失败记录",
                            modifier = Modifier.size(30.dp),
                            tint = MaterialTheme.colorScheme.error
                        )
                    }

                    is ChapterAudioStatus.HasTaskId -> HoldableButton(
                        onClick = onCacheChapter,
                        onLongClick = {
                            onLongPress(Confirm("取消合成？", "正在进行的合成任务将被取消，服务器任务记录也会被清除。", "取消任务"))
                        }
                    ) {
                        Icon(
                            Icons.Default.HourglassEmpty,
                            contentDescription = "合成中，点击查询状态",
                            modifier = Modifier.size(28.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }

                    is ChapterAudioStatus.Downloading -> HoldableButton(
                        onClick = onShowStatus,
                        onLongClick = {
                            onLongPress(Confirm("取消合成？", "正在进行的合成任务将被取消，服务器任务记录也会被清除。", "取消任务"))
                        }
                    ) { GenerationRing(batchStatus.progress) }

                    ChapterAudioStatus.Downloaded -> HoldableButton(
                        onClick = onPlayPause,
                        onLongClick = {
                            onLongPress(Confirm("删除音频？", "本章缓存音频将被删除，下次播放需重新合成。", "删除"))
                        }
                    ) { PlayPauseIcon(isPlaying) }
                }
            }
        }
    }
}

@Composable
private fun PlayPauseIcon(isPlaying: Boolean) {
    Icon(
        imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
        contentDescription = if (isPlaying) "暂停" else "播放",
        modifier = Modifier.size(32.dp)
    )
}

@Composable
private fun GenerationRing(progress: Float) {
    if (progress in 0.01f..0.99f) {
        CircularProgressIndicator(
            progress = { progress },
            modifier = Modifier.size(36.dp),
            strokeWidth = 3.dp
        )
        Text("${(progress * 100).toInt()}%", style = MaterialTheme.typography.labelSmall)
    } else {
        CircularProgressIndicator(Modifier.size(36.dp), strokeWidth = 3.dp)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HoldableButton(
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = Modifier.size(48.dp).combinedClickable(onClick = onClick, onLongClick = onLongClick),
        contentAlignment = Alignment.Center,
        content = content
    )
}
