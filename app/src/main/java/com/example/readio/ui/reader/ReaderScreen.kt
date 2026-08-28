package com.example.readio.ui.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(
    onBack: () -> Unit,
    onBookDetails: () -> Unit,
    viewModel: ReaderViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val prefs by viewModel.readingPrefs.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(state.error) {
        state.error?.let {
            snackbar.showSnackbar(it, duration = SnackbarDuration.Long)
            viewModel.dismissError()
        }
    }

    LaunchedEffect(state.notice) {
        state.notice?.let {
            snackbar.showSnackbar(it)
            viewModel.dismissNotice()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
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
                    IconButton(onClick = onBookDetails) {
                        Icon(Icons.AutoMirrored.Filled.List, contentDescription = "本书与章节")
                    }
                }
            )
        },
        bottomBar = { PlayerBar(state, viewModel, viewModel::onCacheFromHere) }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            val chapter = state.chapter
            when {
                state.isLoading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                chapter != null -> ChunkWheel(
                    chunkCount = chapter.grouping.chunkCount,
                    chunkText = { chapter.grouping.chunkText(it) },
                    chunk = state.chunk,
                    spoken = if (state.reader.playing) {
                        SpokenSentence(state.chunk, chapter.grouping.highlightRange(state.reader.sentence))
                    } else null,
                    onTouchDown = viewModel::onTouchDown,
                    onScrolledTo = viewModel::onScrolledToChunk,
                    onTouchUp = viewModel::onTouchUp,
                    onLongPress = viewModel::onLongPressChunk,
                    fontSize = prefs.fontSize.sp,
                    modifier = Modifier.fillMaxSize()
                )
            }

            AnimatedVisibility(
                visible = state.translation != null,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                state.translation?.let { TranslationCard(it, viewModel::dismissTranslation) }
            }
        }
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
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                state.source,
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

/**
 * Five controls in one row. The play button keeps its shape in every state — when a
 * chapter is not cached it is simply disabled, and the line above says what to do
 * instead. A control that changes meaning is a control the reader has to learn.
 */
@Composable
private fun PlayerBar(state: ReaderUiState, viewModel: ReaderViewModel, onCacheHere: () -> Unit) {
    Column {
        if (state.needsCaching) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    "本章尚未缓存 · 去缓存",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .clickable(onClick = onCacheHere)
                        .padding(horizontal = 24.dp, vertical = 12.dp)
                )
            }
        } else {
            LinearProgressIndicator(
                progress = { state.progress },
                modifier = Modifier.fillMaxWidth().height(2.dp),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
            )
        }

        BottomAppBar(contentPadding = PaddingValues(horizontal = 12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = {}) {
                    Icon(Icons.Default.TextFields, contentDescription = "排版")
                }
                IconButton(onClick = viewModel::onPrevious) {
                    Icon(Icons.Default.SkipPrevious, contentDescription = "本章开头或上一章")
                }
                FilledIconButton(
                    onClick = viewModel::onPlayPause,
                    enabled = !state.needsCaching,
                    modifier = Modifier.size(56.dp)
                ) {
                    Icon(
                        imageVector = if (state.reader.playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = if (state.reader.playing) "暂停" else "播放",
                        modifier = Modifier.size(28.dp)
                    )
                }
                IconButton(onClick = viewModel::onNext) {
                    Icon(Icons.Default.SkipNext, contentDescription = "下一章")
                }
                IconButton(onClick = {}) {
                    Icon(Icons.Default.MoreHoriz, contentDescription = "语速与定时")
                }
            }
        }
    }
}
