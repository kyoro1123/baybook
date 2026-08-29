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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(
    onBack: () -> Unit,
    viewModel: ReaderViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val prefs by viewModel.readingPrefs.collectAsStateWithLifecycle()
    val chapters by viewModel.chapters.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var sheet by remember { mutableStateOf<Sheet?>(null) }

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

    when (sheet) {
        Sheet.Typography -> TypographySheet(
            fontSize = prefs.fontSize,
            chunkSize = prefs.chunkSize,
            onFontSize = viewModel::setFontSize,
            onChunkSize = viewModel::setChunkSize,
            onDismiss = { sheet = null },
        )

        Sheet.Playback -> PlaybackSheet(viewModel, onDismiss = { sheet = null })

        Sheet.Chapters -> ChapterSheet(
            chapters = chapters,
            currentId = state.chapter?.id,
            cacheCount = state.cacheCount,
            cacheCeiling = state.cacheCeiling,
            onCacheCount = viewModel::setCacheCount,
            onCache = viewModel::cacheNext,
            onOpen = viewModel::openChapter,
            onCancel = viewModel::cancelChapterCache,
            onDismiss = { sheet = null },
        )

        null -> Unit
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
                                // "第三章 · 12/87" — position in the unit the whole app
                                // counts in, which is also the one the wheel moves in.
                                listOfNotNull(state.chapterTitle, state.positionLabel.ifEmpty { null })
                                    .joinToString(" · "),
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
                    IconButton(onClick = { sheet = Sheet.Chapters }) {
                        Icon(Icons.AutoMirrored.Filled.List, contentDescription = "章节")
                    }
                }
            )
        },
        bottomBar = {
            PlayerBar(
                state = state,
                viewModel = viewModel,
                onCacheHere = viewModel::cacheNext,
                onSheet = { sheet = it },
            )
        }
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

/** What the player can open over itself. One at a time, never one over another. */
private enum class Sheet { Typography, Playback, Chapters }

/**
 * The translation, attached under the paragraph it belongs to rather than floating
 * over the page.
 *
 * The wheel centres the paragraph being read, so the third of the screen below it is
 * where this lands — beneath its own text, covering only the next paragraph, which is
 * dimmed anyway. No shadow and no elevation: it is part of the page, not a layer on it.
 */
@Composable
private fun TranslationCard(state: TranslationState, onDismiss: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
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
                .padding(horizontal = 32.dp, vertical = 16.dp)
                .heightIn(max = 200.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // The source is here only to say which paragraph this belongs to; the
            // paragraph itself is on screen directly above.
            Text(
                state.source,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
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

                state.failure != null -> Text(
                    state.failure,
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
private fun PlayerBar(
    state: ReaderUiState,
    viewModel: ReaderViewModel,
    onCacheHere: () -> Unit,
    onSheet: (Sheet) -> Unit,
) {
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
            // Read-only on purpose: the wheel is the one way to move, so a draggable
            // bar would be a second writer for the same position.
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
                IconButton(onClick = { onSheet(Sheet.Typography) }) {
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
                IconButton(onClick = { onSheet(Sheet.Playback) }) {
                    Icon(Icons.Default.MoreHoriz, contentDescription = "语速与定时")
                }
            }
        }
    }
}

/**
 * Type is display only. Changing it regroups the text in memory and moves nothing:
 * the position is a sentence, and a sentence does not care how it is laid out. This
 * is the setting that used to drift the audio out from under the text.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TypographySheet(
    fontSize: Int,
    chunkSize: Int,
    onFontSize: (Int) -> Unit,
    onChunkSize: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 32.dp)) {
            Stepper("字号", "$fontSize", fontSize > MIN_FONT, fontSize < MAX_FONT) {
                onFontSize(fontSize + it)
            }
            Stepper("每段字数", "约 $chunkSize", chunkSize > MIN_CHUNK, chunkSize < MAX_CHUNK) {
                onChunkSize(chunkSize + it * CHUNK_STEP)
            }
        }
    }
}

/** Speed and the sleep timer: the two things you reach for without looking up. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlaybackSheet(viewModel: ReaderViewModel, onDismiss: () -> Unit) {
    val rate by viewModel.speechRate.collectAsStateWithLifecycle()
    val sleep by viewModel.sleep.collectAsStateWithLifecycle()

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(bottom = 32.dp)) {
            Label("语速", start = 20.dp)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                RATES.forEachIndexed { index, value ->
                    SegmentedButton(
                        // Stored in permille, so compare there rather than on floats.
                        selected = (rate * 1000).toInt() == (value * 1000).toInt(),
                        onClick = { viewModel.setSpeechRate(value) },
                        shape = SegmentedButtonDefaults.itemShape(index, RATES.size),
                    ) { Text("$value×") }
                }
            }

            Label("定时停止", start = 20.dp, top = 24.dp)
            SleepOption.entries.forEach { option ->
                ListItem(
                    headlineContent = { Text(option.label) },
                    trailingContent = {
                        if (sleep == option) Icon(Icons.Default.Check, contentDescription = "生效中")
                    },
                    modifier = Modifier.clickable {
                        viewModel.setSleepTimer(option)
                        onDismiss()
                    },
                )
            }
        }
    }
}

@Composable
private fun Label(text: String, start: Dp = 0.dp, top: Dp = 8.dp) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = start, top = top, bottom = 8.dp),
    )
}

/** A number the reader can nudge. Fine tuning by numbers beats a slider they cannot hit. */
@Composable
private fun Stepper(
    label: String,
    value: String,
    canDecrease: Boolean,
    canIncrease: Boolean,
    onStep: (Int) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        IconButton(onClick = { onStep(-1) }, enabled = canDecrease) {
            Icon(Icons.Default.Remove, contentDescription = "减小")
        }
        Text(
            value,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(min = 64.dp),
        )
        IconButton(onClick = { onStep(1) }, enabled = canIncrease) {
            Icon(Icons.Default.Add, contentDescription = "增大")
        }
    }
}

private val RATES = listOf(0.75f, 1f, 1.25f, 1.5f, 2f)
private const val MIN_FONT = 12
private const val MAX_FONT = 24
private const val MIN_CHUNK = 50
private const val MAX_CHUNK = 300
private const val CHUNK_STEP = 10
