package com.example.readio.ui.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import com.example.readio.domain.translation.TranslationSource
import com.example.readio.ui.design.BackButton
import com.example.readio.ui.design.Feedback
import com.example.readio.ui.design.FeedbackOverlay
import com.example.readio.ui.design.FeedbackTone
import com.example.readio.ui.design.GlassSheet
import com.example.readio.ui.design.GlassTextButton
import com.example.readio.ui.design.GlassTopBar
import com.example.readio.ui.design.GlassScaffold
import com.example.readio.ui.design.ListRow
import com.example.readio.ui.design.LocalHazeState
import com.example.readio.ui.design.RowDivider
import com.example.readio.ui.design.Section
import com.example.readio.ui.design.SegmentedControl
import com.example.readio.ui.design.Stepper
import com.example.readio.ui.design.glass
import com.example.readio.ui.design.pressable
import com.example.readio.ui.theme.Palette

@Composable
fun ReaderScreen(
    onBack: () -> Unit,
    onBookDetails: (String) -> Unit,
    viewModel: ReaderViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val prefs by viewModel.readingPrefs.collectAsStateWithLifecycle()
    val chapters by viewModel.chapters.collectAsStateWithLifecycle()
    val rate by viewModel.speechRate.collectAsStateWithLifecycle()
    var sheet by remember { mutableStateOf<Sheet?>(null) }

    // One channel. An error and a notice are the same thing to a reader — a sentence
    // that appears, is read, and goes away — so they arrive the same way and only the
    // dot distinguishes the rare one worth alarm.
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

        Sheet.Playback -> PlaybackSheet(
            viewModel = viewModel,
            onBookDetails = { sheet = null; onBookDetails(viewModel.bookId) },
            onDismiss = { sheet = null },
        )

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

    ReaderContent(
        state = state,
        feedback = feedback,
        fontSize = prefs.fontSize,
        rate = rate,
        onBack = onBack,
        onChapters = { sheet = Sheet.Chapters },
        onTypography = { sheet = Sheet.Typography },
        onPlayback = { sheet = Sheet.Playback },
        onPrevious = viewModel::onPrevious,
        onPlayPause = viewModel::onPlayPause,
        onNext = viewModel::onNext,
        onTouchDown = viewModel::onTouchDown,
        onScrolledToChunk = viewModel::onScrolledToChunk,
        onTouchUp = viewModel::onTouchUp,
        onLongPressChunk = viewModel::onLongPressChunk,
        onDismissTranslation = viewModel::dismissTranslation,
        onDismissFeedback = {
            viewModel.dismissError()
            viewModel.dismissNotice()
        },
    )
}

/** The reading screen as a function of its state, so it can be rendered without a device. */
@Composable
fun ReaderContent(
    state: ReaderUiState,
    feedback: Feedback?,
    fontSize: Int,
    rate: Float,
    onBack: () -> Unit,
    onChapters: () -> Unit,
    onTypography: () -> Unit,
    onPlayback: () -> Unit,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onTouchDown: () -> Unit,
    onScrolledToChunk: (Int) -> Unit,
    onTouchUp: () -> Unit,
    onLongPressChunk: (Int) -> Unit,
    onDismissTranslation: () -> Unit,
    onDismissFeedback: () -> Unit,
) {
    // While the voice is reading and nobody is touching anything, the top bar steps back
    // and leaves the page to the text. Any touch on the page or the bar brings it back;
    // pausing keeps it up, since pausing is when you go looking for something.
    var barAwake by remember { mutableStateOf(true) }
    val playing = state.reader.playing
    LaunchedEffect(barAwake, playing) {
        if (!playing) barAwake = true
        else if (barAwake) {
            delay(BAR_IDLE_MS)
            barAwake = false
        }
    }

    GlassScaffold(
        topBar = {
            GlassTopBar(
                title = state.bookTitle,
                // "第三章 · 剩余 12 分钟": where, and whether there is time to finish.
                subtitle = listOf(state.chapterTitle, state.positionLabel)
                    .filter { it.isNotEmpty() }
                    .joinToString(" · "),
                navigation = { BackButton(onBack) },
                onTitleClick = onChapters,
                quiet = !barAwake,
                onWake = { barAwake = true },
            )
        },
        bottomBar = {
            Column(Modifier.fillMaxWidth()) {
                AnimatedVisibility(
                    visible = state.translation != null,
                    enter = fadeIn(tween(200)) + expandVertically(tween(200), expandFrom = Alignment.Bottom),
                    exit = fadeOut(tween(200)) + shrinkVertically(tween(200), shrinkTowards = Alignment.Bottom),
                ) {
                    state.translation?.let { TranslationCard(it, onDismissTranslation) }
                }
                PlayerBar(
                    state = state,
                    rate = rate,
                    onTypography = onTypography,
                    onPrevious = onPrevious,
                    onPlayPause = onPlayPause,
                    onNext = onNext,
                    onPlayback = onPlayback,
                    onCache = onChapters,
                )
            }
        },
        overlay = { padding ->
            FeedbackOverlay(feedback, onDismiss = onDismissFeedback, padding = padding)
        },
    ) { _ ->
        // The page runs under both bars on purpose: they are glass, and glass over
        // nothing is just grey. The wheel's centre is the screen's centre either way.
        Box(Modifier.fillMaxSize()) {
            val chapter = state.chapter
            when {
                state.isLoading -> CircularProgressIndicator(
                    Modifier.align(Alignment.Center).size(28.dp),
                    color = Palette.SecondaryLabel,
                    strokeWidth = 2.5.dp,
                )

                chapter != null -> ChunkWheel(
                    chunkCount = chapter.grouping.chunkCount,
                    chunkText = { chapter.grouping.chunkText(it) },
                    chunk = state.chunk,
                    withinChunk = state.withinChunk,
                    // Shown whenever a finger is not on the wheel, not only while
                    // playing. Pausing to look at something is exactly when you need
                    // to see where the voice stopped. It does go during a drag, where
                    // it would point at a sentence that is no longer under it.
                    spoken = if (state.reader.scrubbing) null else SpokenSentence(
                        state.chunk,
                        chapter.grouping.highlightRange(state.reader.sentence),
                    ),
                    onTouchDown = { barAwake = true; onTouchDown() },
                    onScrolledTo = onScrolledToChunk,
                    onTouchUp = onTouchUp,
                    onLongPress = onLongPressChunk,
                    fontSize = fontSize.sp,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

/** What the player can open over itself. One at a time, never one over another. */
private enum class Sheet { Typography, Playback, Chapters }

// ── Player ────────────────────────────────────────────────────────────────────

/**
 * The player: a floating pane of smoked glass (see [PlayerShape]), with the chapter's
 * progress across its top.
 *
 * The play button keeps its shape in every state — when a chapter is not cached it is
 * simply disabled, and the line above it says what to do instead. A control that
 * changes meaning is a control the reader has to relearn.
 */
@Composable
private fun PlayerBar(
    state: ReaderUiState,
    rate: Float,
    onTypography: () -> Unit,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPlayback: () -> Unit,
    onCache: () -> Unit,
) {
    Box(
        Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 12.dp)
            .padding(bottom = 8.dp),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .glass(LocalHazeState.current, PlayerShape)
                .border(1.dp, Palette.GlassEdge, PlayerShape)
                .padding(horizontal = 12.dp)
                .padding(top = 14.dp, bottom = 10.dp),
        ) {
            ProgressRule(state.progress, Modifier.padding(horizontal = 8.dp))
            Spacer(Modifier.height(10.dp))
            if (state.needsCaching) {
                Row(
                    Modifier
                        .align(Alignment.CenterHorizontally)
                        .clip(RoundedCornerShape(8.dp))
                        .pressable(label = "缓存这一章", onClick = onCache)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("尚未缓存 · ", style = MaterialTheme.typography.labelMedium, color = Palette.SecondaryLabel)
                    Text("去缓存", style = MaterialTheme.typography.labelMedium, color = Palette.Accent)
                }
                Spacer(Modifier.height(6.dp))
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassTextButton("Aa", "排版", onTypography)
                PlainControl(Icons.Rounded.SkipPrevious, "本章开头或上一章", onPrevious)
                PlayButton(
                    playing = state.reader.playing,
                    busy = state.synthesising,
                    enabled = !state.needsCaching,
                    onClick = onPlayPause,
                )
                PlainControl(Icons.Rounded.SkipNext, "下一章", onNext)
                GlassTextButton(rateLabel(rate), "语速与定时", onPlayback)
            }
        }
    }
}

/** The one solid shape on the screen, and the only control found without looking. */
@Composable
private fun PlayButton(playing: Boolean, busy: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(60.dp)
            .clip(CircleShape)
            .background(if (enabled) Palette.Label else Palette.TertiaryFill)
            .pressable(
                enabled = enabled,
                label = if (playing) "暂停" else "播放",
                // A white wash on a white disc shows nothing; darken it instead.
                highlight = Color.Black.copy(alpha = 0.16f),
                onClick = onClick,
            )
            .semantics { contentDescription = if (playing) "暂停" else "播放" },
        contentAlignment = Alignment.Center,
    ) {
        if (busy && playing) {
            CircularProgressIndicator(Modifier.size(24.dp), color = Palette.Background, strokeWidth = 2.5.dp)
        } else {
            Icon(
                if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = null,
                tint = if (enabled) Palette.Background else Palette.TertiaryLabel,
                modifier = Modifier.size(32.dp),
            )
        }
    }
}

@Composable
private fun PlainControl(icon: ImageVector, label: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(48.dp)
            .clip(CircleShape)
            .pressable(label = label, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = Palette.Label, modifier = Modifier.size(30.dp))
    }
}

/**
 * How far through the chapter, across the top of the player. Read-only: the wheel is
 * the one way to move, so a draggable bar would be a second writer for the same position.
 */
@Composable
private fun ProgressRule(progress: Float, modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .height(3.dp)
            .clip(CircleShape)
            .background(Palette.SecondaryFill),
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(progress.coerceIn(0f, 1f))
                .clip(CircleShape)
                .background(Palette.SecondaryLabel),
        )
    }
}

/**
 * The player floats: inset from the edges and rounded, so it reads as a thing resting on
 * the page rather than a strip cut off the bottom of it. Plain smoked glass with one even
 * hairline to hold its outline against black — no catch-light, no spring.
 */
private val PlayerShape = RoundedCornerShape(28.dp)

private fun rateLabel(rate: Float): String {
    val text = if (rate % 1f == 0f) rate.toInt().toString() else rate.toString().trimEnd('0')
    return "$text×"
}

// ── Translation ───────────────────────────────────────────────────────────────

/**
 * The translation, rising above the player while the paragraph it belongs to stays in
 * the middle of the screen. Tap to put it away.
 */
@Composable
private fun TranslationCard(state: TranslationState, onDismiss: () -> Unit) {
    Column(
        Modifier
            .padding(horizontal = 12.dp)
            .padding(bottom = 10.dp)
            .fillMaxWidth()
            .glass(LocalHazeState.current, RoundedCornerShape(16.dp))
            .pressable(label = "收起译文", onClick = onDismiss)
            .padding(horizontal = 18.dp, vertical = 14.dp),
    ) {
        Box(Modifier.heightIn(max = 200.dp).verticalScroll(rememberScrollState())) {
            when {
                // The paragraph is still on screen above; a placeholder would be a
                // second thing to read while waiting to read the first.
                state.loading -> Text("…", style = MaterialTheme.typography.bodyMedium, color = Palette.SecondaryLabel)
                state.failure != null -> Text(
                    state.failure,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Palette.Destructive,
                )
                else -> Text(state.translated.orEmpty(), style = MaterialTheme.typography.bodyMedium)
            }
        }
        val caption = when {
            state.notice != null -> state.notice
            state.engine == TranslationSource.ONLINE -> "在线翻译"
            state.engine == TranslationSource.ON_DEVICE -> "设备内翻译"
            else -> null
        }
        if (caption != null) {
            Text(
                caption,
                style = MaterialTheme.typography.labelMedium,
                color = if (state.notice != null) Palette.Caution else Palette.TertiaryLabel,
                modifier = Modifier.padding(top = 10.dp),
            )
        }
    }
}

// ── Sheets ────────────────────────────────────────────────────────────────────

/**
 * Type is display only. Changing it regroups the text in memory and moves nothing:
 * the position is a sentence, and a sentence does not care how it is laid out.
 */
@Composable
private fun TypographySheet(
    fontSize: Int,
    chunkSize: Int,
    onFontSize: (Int) -> Unit,
    onChunkSize: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    GlassSheet(onDismiss = onDismiss, title = "排版") {
        Section(Modifier.padding(bottom = 28.dp)) {
            ListRow(
                title = "字号",
                value = "$fontSize",
                trailing = {
                    Stepper(
                        onDecrease = { onFontSize(fontSize - 1) },
                        onIncrease = { onFontSize(fontSize + 1) },
                        canDecrease = fontSize > MIN_FONT,
                        canIncrease = fontSize < MAX_FONT,
                    )
                },
            )
            RowDivider()
            ListRow(
                title = "每段字数",
                value = "约 $chunkSize",
                trailing = {
                    Stepper(
                        onDecrease = { onChunkSize(chunkSize - CHUNK_STEP) },
                        onIncrease = { onChunkSize(chunkSize + CHUNK_STEP) },
                        canDecrease = chunkSize > MIN_CHUNK,
                        canIncrease = chunkSize < MAX_CHUNK,
                    )
                },
            )
        }
    }
}

/** Speed and the sleep timer: the two things you reach for without looking up. */
@Composable
private fun PlaybackSheet(viewModel: ReaderViewModel, onBookDetails: () -> Unit, onDismiss: () -> Unit) {
    val rate by viewModel.speechRate.collectAsStateWithLifecycle()
    val sleep by viewModel.sleep.collectAsStateWithLifecycle()

    GlassSheet(onDismiss = onDismiss, title = "播放") {
        Text(
            "语速",
            style = MaterialTheme.typography.bodySmall,
            color = Palette.SecondaryLabel,
            modifier = Modifier.padding(start = 36.dp, top = 6.dp, bottom = 8.dp),
        )
        SegmentedControl(
            options = RATES.map(::rateLabel),
            // Stored in permille, so compare there rather than on floats.
            selected = RATES.indexOfFirst { (it * 1000).toInt() == (rate * 1000).toInt() },
            onSelect = { viewModel.setSpeechRate(RATES[it]) },
            modifier = Modifier.padding(horizontal = 20.dp),
        )

        Section(header = "定时停止") {
            SleepOption.entries.forEachIndexed { index, option ->
                if (index > 0) RowDivider()
                ListRow(
                    title = option.label,
                    trailing = {
                        // A tick means "chosen", and is used for nothing else.
                        if (sleep == option) {
                            Icon(Icons.Rounded.Check, "已选", tint = Palette.Accent, modifier = Modifier.size(20.dp))
                        }
                    },
                    onClick = {
                        viewModel.setSleepTimer(option)
                        onDismiss()
                    },
                )
            }
        }

        Section(Modifier.padding(bottom = 28.dp)) {
            ListRow(title = "书籍详情", subtitle = "语言 · 音色 · 存储", chevron = true, onClick = onBookDetails)
        }
    }
}

/**
 * Four, at the intervals a listener actually reaches for. Five segments on a phone are
 * each too narrow to hit.
 */
private val RATES = listOf(0.75f, 1f, 1.5f, 2f)
/** Long enough that a glance at the chapter name is never cut short. */
private const val BAR_IDLE_MS = 4_000L
private const val MIN_FONT = 13
private const val MAX_FONT = 28
private const val MIN_CHUNK = 50
private const val MAX_CHUNK = 300
private const val CHUNK_STEP = 10
