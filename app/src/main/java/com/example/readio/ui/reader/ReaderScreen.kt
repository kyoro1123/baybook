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
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import com.example.readio.ui.common.SectionLabel
import com.example.readio.ui.common.BackButton
import com.example.readio.ui.common.FeedbackTone
import com.example.readio.ui.common.FeedbackOverlay
import com.example.readio.ui.common.Feedback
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
    var sheet by remember { mutableStateOf<Sheet?>(null) }

    // One channel. An error and a notice are the same thing to a reader — a sentence
    // that appears, is read, and goes away — so they arrive the same way and only the
    // colour distinguishes the rare one worth alarm.
    val feedback = state.error?.let { Feedback(it, FeedbackTone.Alarm) }
        ?: state.notice?.let { Feedback(it) }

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
            cacheMegabytes = state.cacheMegabytes,
            onCacheCount = viewModel::setCacheCount,
            onCache = viewModel::cacheNext,
            onOpen = viewModel::openChapter,
            onCancel = viewModel::cancelChapterCache,
            onDismiss = { sheet = null },
        )

        null -> Unit
    }

    Scaffold(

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
                navigationIcon = { BackButton(onBack) },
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
                    withinChunk = state.withinChunk,
                    // Shown whenever a finger is not on the wheel, not only while
                    // playing. Pausing to look at something is exactly when you need
                    // to see where the voice stopped; the mark going out at that
                    // moment is how you lose your place. It does go during a drag,
                    // where it would point at a sentence that is no longer under it.
                    spoken = if (state.reader.scrubbing) null else SpokenSentence(
                        state.chunk,
                        chapter.grouping.highlightRange(state.reader.sentence),
                    ),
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

            FeedbackOverlay(feedback, onDismiss = {
                viewModel.dismissError()
                viewModel.dismissNotice()
            })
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
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = onDismiss,
            )
            .padding(horizontal = 32.dp)
            .padding(top = 14.dp, bottom = 22.dp),
    ) {
        // A rule, not a container. A filled panel with its own edge announces a second
        // surface arriving over the page; a hairline is how a book has always marked a
        // gloss — the same paper, a line, and smaller type.
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        Box(
            Modifier
                .heightIn(max = 190.dp)
                .verticalScroll(rememberScrollState())
                .padding(top = 12.dp),
        ) {
            when {
                // No spinner and no "翻译中…". The paragraph it belongs to is directly
                // above and unchanged; a placeholder here would be a second thing to
                // read while waiting to read the first.
                state.loading -> Text(
                    "…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                state.failure != null -> Text(
                    state.failure,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )

                // Set in the muted ink a marginal note is written in, so the eye knows
                // at a glance which of the two blocks is the book.
                else -> Text(
                    state.translated.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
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
    onSheet: (Sheet) -> Unit,
) {
    // No bar. A filled container with its own edge cuts the page in two and announces
    // that the controls are a different thing from the book — but they are the same
    // thing, and the page should read as one surface with a few marks near the bottom.
    // What separates them is space, which costs nothing and never looks like a seam.
    Column(
        modifier = Modifier
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding()
            .padding(top = 4.dp, bottom = 6.dp),
    ) {
        ProgressRule(state.progress)

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PlainIcon(Icons.Default.TextFields, "排版") { onSheet(Sheet.Typography) }
            PlainIcon(Icons.Default.SkipPrevious, "本章开头或上一章", viewModel::onPrevious)

            // The one filled shape on the page, and the only one that needs to be found
            // without looking. Everything either side of it is an outline.
            FilledIconButton(
                onClick = viewModel::onPlayPause,
                enabled = !state.needsCaching,
                modifier = Modifier.size(58.dp),
            ) {
                Icon(
                    imageVector = if (state.reader.playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = if (state.reader.playing) "暂停" else "播放",
                    modifier = Modifier.size(26.dp),
                )
            }

            PlainIcon(Icons.Default.SkipNext, "下一章", viewModel::onNext)
            PlainIcon(Icons.Default.MoreHoriz, "语速与定时") { onSheet(Sheet.Playback) }
        }
    }
}

/** Quiet by default: these are found by position, not by contrast. */
@Composable
private fun PlainIcon(icon: ImageVector, label: String, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(icon, contentDescription = label, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * How far through the chapter, drawn as a rule in the margin rather than a bar across
 * the screen.
 *
 * Edge to edge and two pixels of accent colour is a progress bar from a download
 * manager: it draws the eye to a number nobody is waiting on. Inset, hairline, and in
 * the colour of a ruled line, it reads as part of the page — there when looked for,
 * invisible when not. Still read-only: the wheel is the one way to move, so a
 * draggable bar would be a second writer for the same position.
 */
@Composable
private fun ProgressRule(progress: Float) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 28.dp, vertical = 8.dp)
            .height(2.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.outlineVariant),
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(progress.coerceIn(0f, 1f))
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary),
        )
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
                        // No tick: it would slide in beside "1.5×" and push it sideways
                        // every time the speed changed.
                        icon = {},
                        // Stored in permille, so compare there rather than on floats.
                        selected = (rate * 1000).toInt() == (value * 1000).toInt(),
                        onClick = { viewModel.setSpeechRate(value) },
                        shape = SegmentedButtonDefaults.itemShape(index, RATES.size),
                    ) { Text("$value×") }
                }
            }

            Label("定时停止", start = 20.dp, top = 24.dp)
            SleepOption.entries.forEach { option ->
                val active = sleep == option
                ListItem(
                    headlineContent = { Text(option.label) },
                    colors = ListItemDefaults.colors(
                        containerColor =
                            if (active) MaterialTheme.colorScheme.secondaryContainer
                            else Color.Transparent,
                        headlineColor =
                            if (active) MaterialTheme.colorScheme.onSecondaryContainer
                            else MaterialTheme.colorScheme.onSurface,
                    ),
                    // Same treatment as the voice rows: inset and rounded, so the
                    // mark on a chosen option is a tint on that row rather than a band
                    // laid across the sheet.
                    modifier = Modifier
                        .padding(horizontal = 12.dp, vertical = 2.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .selectable(selected = active) {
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

/**
 * Four, at the intervals a listener actually reaches for. Five buttons in a row on a
 * phone are each too narrow to hit, and nobody has ever wanted the difference between
 * 1.0 and 1.25 badly enough to aim for it.
 */
private val RATES = listOf(0.5f, 1f, 1.5f, 2f)
private const val MIN_FONT = 12
private const val MAX_FONT = 24
private const val MIN_CHUNK = 50
private const val MAX_CHUNK = 300
private const val CHUNK_STEP = 10
