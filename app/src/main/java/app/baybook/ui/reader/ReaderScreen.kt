package app.baybook.ui.reader

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.baybook.R
import app.baybook.domain.error.ErrorCode
import app.baybook.domain.reader.Drawer
import app.baybook.ui.bookTitle
import app.baybook.ui.chapterTitle
import app.baybook.ui.design.Drop
import app.baybook.ui.design.DropsShown
import app.baybook.ui.design.FeedbackOverlay
import app.baybook.ui.design.GlassScaffold
import app.baybook.ui.design.GlassTopBar
import app.baybook.ui.design.Haptic
import app.baybook.ui.design.ListRow
import app.baybook.ui.design.MOTION_MS
import app.baybook.ui.design.PANEL_MOTION_MS
import app.baybook.ui.design.PageInset
import app.baybook.ui.design.PanelInset
import app.baybook.ui.design.PanelShape
import app.baybook.ui.design.RowDivider
import app.baybook.ui.design.Section
import app.baybook.ui.design.SegmentedControl
import app.baybook.ui.design.Stepper
import app.baybook.ui.design.TightSectionGap
import app.baybook.ui.design.crossFade
import app.baybook.ui.design.drawerEnter
import app.baybook.ui.design.drawerExit
import app.baybook.ui.design.droplet
import app.baybook.ui.design.elastic
import app.baybook.ui.design.panel
import app.baybook.ui.design.perform
import app.baybook.ui.design.outset
import app.baybook.ui.design.pressable
import app.baybook.ui.design.rememberHaptics
import app.baybook.ui.design.rememberLastNonNull
import app.baybook.ui.design.rememberLift
import app.baybook.ui.design.rememberMark
import app.baybook.ui.design.windowHeight
import app.baybook.ui.error.describe
import app.baybook.ui.theme.Palette
import app.baybook.ui.theme.proseStyle
import app.baybook.ui.theme.translationSize
import app.baybook.ui.voice.VoicePickerViewModel
import app.baybook.ui.voice.VoiceSection
import kotlin.math.abs
import kotlinx.coroutines.delay

@Composable
fun ReaderScreen(
    onBack: () -> Unit,
    onModels: () -> Unit,
    viewModel: ReaderViewModel = hiltViewModel(),
    voices: VoicePickerViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val fontSize by viewModel.fontSize.collectAsStateWithLifecycle()
    // Here rather than in the drawer, which would open on the default and slide to the real one.
    val rate by viewModel.speechRate.collectAsStateWithLifecycle()
    val chapters by viewModel.chapters.collectAsStateWithLifecycle()
    val savedOnly by viewModel.savedSpeechOnly.collectAsStateWithLifecycle()
    val sleep by viewModel.sleep.collectAsStateWithLifecycle()
    val sleepMinutes by viewModel.sleepMinutes.collectAsStateWithLifecycle()

    // Following along needs the page lit, and nobody touches it. With a sleep timer set the
    // reader is on the way to bed, and the screen goes dark as it always does.
    if (state.reader.playing && !state.reader.lastParagraph && sleep == SleepOption.OFF) KeepScreenOn()

    ReaderContent(
        state = state,
        fontSize = fontSize,
        sleepLeft = when {
            sleepMinutes > 0 -> pluralStringResource(R.plurals.sleep_minutes, sleepMinutes, sleepMinutes)
            sleep == SleepOption.CHAPTER -> stringResource(R.string.sleep_chapter)
            else -> null
        },
        onBack = onBack,
        chapters = chapters,
        onChapterOpen = viewModel::openChapter,
        settings = {
            ReadingSettings(
                fontSize = fontSize,
                onFontSize = viewModel::setFontSize,
                rate = rate,
                onRate = viewModel::setSpeechRate,
                savedOnly = savedOnly,
                onSavedOnly = viewModel::setSavedSpeechOnly,
                sleep = sleep,
                onSleep = viewModel::setSleepTimer,
            ) { VoiceSection(voices) }
        },
        onModels = onModels,
        onPlayPause = viewModel::onPlayPause,
        onToggle = viewModel::toggle,
        onClose = viewModel::close,
        onTouchDown = viewModel::onTouchDown,
        onTapChunk = viewModel::onTapChunk,
        onScrolledToChunk = viewModel::onScrolledToChunk,
        onScrub = viewModel::onScrub,
        onTouchUp = viewModel::onTouchUp,
        onDismissError = viewModel::dismissError,
    )
}

@Composable
private fun KeepScreenOn() {
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
}

/** The reading screen as a function of its state, so it can be rendered without a device. */
@Composable
fun ReaderContent(
    state: ReaderUiState,
    fontSize: Int,
    /** What is left of the sleep timer, in words; null when none is set. */
    sleepLeft: String? = null,
    onBack: () -> Unit,
    chapters: List<ChapterRow> = emptyList(),
    onChapterOpen: (String) -> Unit,
    /** What the player holds when it is opened for them: [ReadingSettings]. */
    settings: @Composable () -> Unit = {},
    onModels: () -> Unit,
    onPlayPause: () -> Unit,
    /** The button of a drawer. */
    onToggle: (Drawer) -> Unit,
    onClose: () -> Unit,
    onTouchDown: () -> Unit,
    onTapChunk: (chunk: Int) -> Unit,
    onScrolledToChunk: (Int) -> Unit,
    /** The progress bar, dragged to this fraction of the chapter. */
    onScrub: (Float) -> Unit,
    onTouchUp: () -> Unit,
    onDismissError: () -> Unit,
) {
    val open = state.reader.open
    BackHandler(open != null) { onClose() }
    // While the voice is reading and nobody is touching anything, the top bar steps back
    // and leaves the page to the text. Any touch on the page or the bar brings it back;
    // pausing keeps it up, since pausing is when you go looking for something.
    var barAwake by remember { mutableStateOf(true) }
    val playing = state.reader.playing
    LaunchedEffect(barAwake, playing, open) {
        if (!playing || open != null) barAwake = true
        else if (barAwake) {
            delay(BAR_IDLE_MS)
            barAwake = false
        }
    }

    GlassScaffold(
        topBar = {
            GlassTopBar(
                title = state.bookTitle?.let { bookTitle(it) }.orEmpty(),
                // "Chapter 3 · 120/480": which chapter, and how far into it. A long
                // chapter name is cut short, the position never.
                subtitle = state.chapter?.let { chapterTitle(it.title, it.index) }.orEmpty(),
                subtitleEnd = state.positionLabel,
                // As the back gesture does: out of what is open first, then out of the book.
                onBack = if (open != null) onClose else onBack,
                onTitleClick = { onToggle(Drawer.Chapters) },
                titleClickLabel = stringResource(R.string.chapters),
                quiet = !barAwake,
                onWake = { barAwake = true },
                open = open == Drawer.Chapters,
                drawer = { ChapterList(chapters, state.chapter?.id, onOpen = onChapterOpen) },
            )
        },
        bottomBar = {
            PlayerBar(
                state = state,
                prose = proseStyle(state.language.translateTo, translationSize(fontSize)),
                sleepLeft = sleepLeft,
                onPlayPause = onPlayPause,
                onToggle = onToggle,
                settings = settings,
                onModels = onModels,
                onScrubStart = { barAwake = true; onTouchDown() },
                onScrub = onScrub,
                onScrubEnd = onTouchUp,
            )
        },
        overlay = { padding ->
            FeedbackOverlay(state.error?.let { stringResource(it) }, onDismiss = onDismissError, padding = padding)
        },
    ) { _ ->
        // The page runs under both bars on purpose: they are glass, and glass over
        // nothing is just grey. The wheel's centre is the screen's centre either way.
        // Loading, and one chapter giving way to another, cross-fade: the page used to
        // swap in a single frame, the one place in the reader that jumped.
        AnimatedContent(
            targetState = if (state.isLoading) null else state.chapter,
            // By id: comparing whole chapters, text and all, on every frame would be waste.
            contentKey = { it?.id },
            transitionSpec = { crossFade() },
            label = "chapter",
            modifier = Modifier.fillMaxSize(),
        ) { chapter ->
            Box(Modifier.fillMaxSize()) {
                if (chapter == null) {
                    if (state.isLoading) {
                        CircularProgressIndicator(
                            Modifier.align(Alignment.Center).size(28.dp),
                            color = Palette.SecondaryLabel,
                            strokeWidth = 2.5.dp,
                        )
                    }
                } else {
                    ChunkWheel(
                        chunkCount = chapter.grouping.chunkCount,
                        chunkText = { chapter.grouping.chunkText(it) },
                        chunk = state.chunk,
                        // Held whenever a finger is not on the wheel, not only while
                        // playing: pausing to look at something is exactly when you need
                        // to see where the voice stopped.
                        spoken = if (state.reader.scrubbing) null else state.chunk,
                        onTouchDown = { barAwake = true; onTouchDown() },
                        onScrolledTo = onScrolledToChunk,
                        onTouchUp = onTouchUp,
                        onTap = onTapChunk,
                        textStyle = proseStyle(state.language, fontSize.sp),
                        // A finger on the progress bar: the page keeps up with it at once
                        // rather than animating toward each place the finger has already left.
                        instant = state.reader.scrubbing,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
        // A touch on the page puts away what is open and does nothing else: a tap that also
        // started reading from there would be a surprise.
        if (open != null) {
            Box(
                Modifier.fillMaxSize().pointerInput(onClose) {
                    awaitEachGesture {
                        awaitFirstDown().consume()
                        onClose()
                    }
                },
            )
        }
    }
}

// ── Player ────────────────────────────────────────────────────────────────────

/**
 * The player: a floating [panel] of glass, with the chapter's progress across its
 * top. Play is in the very middle, where the thumb finds it without looking; the
 * translation is on one side and the settings on the other, far enough not to be hit for it.
 *
 * It grows upward to hold the translation or the settings, as the top bar grows downward for the chapters: a
 * second panel rising behind it looked like something that had come out of nowhere.
 *
 * The play button looks the same in every state. Before the voice is downloaded the line
 * above it says what to do, and pressing play says it again.
 */
@Composable
private fun PlayerBar(
    state: ReaderUiState,
    prose: TextStyle,
    sleepLeft: String?,
    onPlayPause: () -> Unit,
    onToggle: (Drawer) -> Unit,
    settings: @Composable () -> Unit,
    onModels: () -> Unit,
    onScrubStart: () -> Unit,
    onScrub: (Float) -> Unit,
    onScrubEnd: () -> Unit,
) {
    val settingsOpen = state.reader.open == Drawer.Settings
    val view = LocalView.current
    // A detent for each paragraph a finger passes, whichever of the two handles it is on.
    LaunchedEffect(state.chunk) {
        if (state.reader.scrubbing) view.perform(Haptic.Tick)
    }
    Box(
        Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = PanelInset)
            .padding(bottom = PanelInset),
    ) {
        Column(Modifier.fillMaxWidth().panel()) {
            // In one place, standing on the controls: going from one to the other, the panel is
            // as tall as the taller of the two and never as tall as both.
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                // Cleared the moment it is put away, but there must be something to fade.
                val shown = rememberLastNonNull(state.translation)
                this@Column.AnimatedVisibility(
                    visible = state.translation != null,
                    enter = drawerEnter(Alignment.Bottom),
                    exit = drawerExit(Alignment.Bottom),
                ) { shown?.let { Translation(it, prose, onModels) } }
                this@Column.AnimatedVisibility(
                    visible = settingsOpen,
                    enter = drawerEnter(Alignment.Bottom),
                    exit = drawerExit(Alignment.Bottom),
                ) { settings() }
            }
            Column(Modifier.padding(horizontal = 12.dp).padding(bottom = 10.dp)) {
                ScrubBar(
                    progress = state.progress,
                    enabled = state.chapter != null,
                    onStart = onScrubStart,
                    onScrub = onScrub,
                    onEnd = onScrubEnd,
                )
                AnimatedVisibility(
                    visible = state.needsVoice,
                    enter = fadeIn(tween(PANEL_MOTION_MS)) + expandVertically(tween(PANEL_MOTION_MS)),
                    exit = fadeOut(tween(PANEL_MOTION_MS)) + shrinkVertically(tween(PANEL_MOTION_MS)),
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                ) {
                    val downloaded = state.voiceDownload
                    ModelLink(
                        if (downloaded == null) stringResource(R.string.voice_model_missing)
                        else stringResource(R.string.voice_model_downloading, downloaded),
                        // On its way there is nothing to do about it, only somewhere to look.
                        action = if (downloaded == null) stringResource(R.string.go_download) else null,
                        onClick = onModels,
                        modifier = Modifier.padding(horizontal = 10.dp),
                    )
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        TranslateToggle(on = state.reader.translating || state.reader.asked, onClick = { onToggle(Drawer.Translation) })
                    }
                    PlayButton(
                        playing = state.reader.playing,
                        busy = state.waiting,
                        onClick = onPlayPause,
                    )
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        PlayerButton(
                            // The word, or what is left of a sleep timer: set and out of sight, it
                            // had to be looked up to be trusted. Not the speed: "1×" here made the
                            // button look like a speed control, one of several things inside.
                            icon = Icons.Rounded.Tune,
                            caption = sleepLeft ?: stringResource(R.string.settings),
                            description = listOfNotNull(stringResource(R.string.reading_settings_description), sleepLeft).joinToString(" · "),
                            onClick = { onToggle(Drawer.Settings) },
                            on = settingsOpen,
                        )
                    }
                }
            }
        }
    }
}

/** What is missing and where to get it, in one line that can be tapped. */
@Composable
private fun ModelLink(text: String, action: String?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .heightIn(min = 44.dp)
            .pressable(onClick = onClick),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val style = MaterialTheme.typography.bodySmall
        Text(text, style = style, color = Palette.SecondaryLabel)
        if (action != null) Text(action, style = style, color = Palette.Accent)
    }
}

/**
 * A button beside play: a glyph and the word for it, since a bare glyph has to be learnt.
 * Both are in the accent while what it opens is open.
 */
@Composable
private fun PlayerButton(
    icon: ImageVector,
    caption: String,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    label: String = description,
    on: Boolean = false,
) {
    val tint by animateColorAsState(if (on) Palette.Accent else Palette.Label, tween(MOTION_MS), label = "tint")
    val captionTint by animateColorAsState(if (on) Palette.Accent else Palette.SecondaryLabel, tween(MOTION_MS), label = "captionTint")
    Column(
        modifier
            .widthIn(min = 72.dp)
            .pressable(label = label, onClick = onClick)
            .semantics { contentDescription = description }
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.height(26.dp), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
        }
        Crossfade(caption, animationSpec = tween(MOTION_MS), label = "caption") {
            Text(it, style = MaterialTheme.typography.labelSmall, color = captionTint, maxLines = 1)
        }
    }
}

/** The translation shown or put away. */
@Composable
private fun TranslateToggle(on: Boolean, onClick: () -> Unit) {
    val haptic = rememberHaptics()
    val status = stringResource(if (on) R.string.translation_shown else R.string.translation_hidden)
    PlayerButton(
        icon = Icons.Rounded.Translate,
        caption = stringResource(R.string.translation),
        description = stringResource(R.string.translation),
        onClick = {
            haptic(if (on) Haptic.ToggleOff else Haptic.ToggleOn)
            onClick()
        },
        modifier = Modifier.semantics { stateDescription = status },
        label = stringResource(if (on) R.string.hide_translation else R.string.show_translation),
        on = on,
    )
}

private enum class PlayGlyph { Play, Pause, Busy }

/** Light on the rounded edge of the play button, from the same side as on the glass. */
private val PlayEdge = Brush.linearGradient(
    0f to Color.White.copy(alpha = 0.75f),
    0.35f to Color.Transparent,
    0.65f to Color.Transparent,
    1f to Color.Black.copy(alpha = 0.30f),
)

/** The one solid shape on the screen, and the only control found without looking. */
@Composable
private fun PlayButton(playing: Boolean, busy: Boolean, onClick: () -> Unit) {
    val label = stringResource(if (playing) R.string.pause else R.string.play)
    val haptic = rememberHaptics()
    Box(
        Modifier
            .size(60.dp)
            .shadow(6.dp, CircleShape)
            .background(Palette.Label, CircleShape)
            .border(1.5.dp, PlayEdge, CircleShape)
            .pressable(label = label) {
                // The same pair as the translate button: both are switched on and off by hand.
                haptic(if (playing) Haptic.ToggleOff else Haptic.ToggleOn)
                onClick()
            }
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        // Play, pause and "making the voice" fade into one another: the button is pressed
        // and watched, and a glyph that swaps in one frame reads as a flicker.
        Crossfade(
            targetState = when {
                busy && playing -> PlayGlyph.Busy
                playing -> PlayGlyph.Pause
                else -> PlayGlyph.Play
            },
            animationSpec = tween(MOTION_MS),
            label = "play",
        ) { glyph ->
            Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) {
                if (glyph == PlayGlyph.Busy) {
                    CircularProgressIndicator(Modifier.size(24.dp), color = Palette.Background, strokeWidth = 2.5.dp)
                } else {
                    Icon(
                        if (glyph == PlayGlyph.Pause) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = Palette.Background,
                        modifier = Modifier.size(32.dp),
                    )
                }
            }
        }
    }
}

/**
 * How far through the chapter, and a handle for going elsewhere in it. Dragging it is
 * the same act as turning the wheel — one position, two handles: the page follows the
 * finger, the voice waits, and on letting go it carries on from there if it was reading.
 *
 * It moves by as much as the finger does, from wherever the finger takes hold, and a
 * touch alone does nothing: the bar lies just above the play button, and a bar that
 * jumped to every touch lost the listener's place to a thumb that missed.
 */
@Composable
private fun ScrubBar(
    progress: Float,
    enabled: Boolean,
    onStart: () -> Unit,
    onScrub: (Float) -> Unit,
    onEnd: () -> Unit,
) {
    // Where the finger has it, which is between paragraphs; the place itself goes by whole ones.
    var finger by remember { mutableStateOf<Float?>(null) }
    val held by remember { derivedStateOf { finger != null } }
    val start by rememberUpdatedState(onStart)
    val scrub by rememberUpdatedState(onScrub)
    val end by rememberUpdatedState(onEnd)
    val current by rememberUpdatedState(progress)
    // From its place at once when a chapter opens, gliding after that.
    val mark = rememberMark(progress.coerceIn(0f, 1f), { finger }, key = enabled)
    val lift = rememberLift(Drop.Handle, held)
    // The line's round end, 1.5dp past where it is drawn from, is in line with the words above.
    val inset = 9.5.dp
    val description = stringResource(R.string.chapter_progress)
    val (trackColor, doneColor, knobColor) = Triple(Palette.SecondaryFill, Palette.SecondaryLabel, Palette.Label)

    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            // Taller than the line in it, and reaching down round play, which comes first where
            // the two meet: a thumb is not exact.
            .outset(bottom = 8.dp)
            .height(48.dp)
            .semantics { contentDescription = description }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                val track = size.width - 2 * inset.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val from = current
                    var moving = false
                    // The knob goes with the finger from the first pixel; the page only once it is
                    // clearly a drag, so a thumb that merely touches the bar loses no place.
                    finger = from
                    try {
                        do {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            val moved = change.position.x - down.position.x
                            val at = from + moved / track
                            change.consume()
                            finger = elastic(at, 0f..1f, ScrubGive.toPx() / track)
                            if (!moving && abs(moved) > viewConfiguration.touchSlop) {
                                moving = true
                                start()
                            }
                            if (moving) scrub(at.coerceIn(0f, 1f))
                        } while (change.pressed)
                    } finally {
                        finger = null
                        if (moving) end()
                    }
                }
            },
    ) {
        val edge = with(LocalDensity.current) { inset.toPx() }
        val track = constraints.maxWidth - 2 * edge
        val middle = with(LocalDensity.current) { 20.dp.toPx() }
        // The knob stops where its own edge meets the line's end. Held, it keeps in by as much
        // as the ends can be pulled: the drop is wide, and the panel would cut it off.
        val (resting, room) = with(LocalDensity.current) { 3.5.dp.toPx() to ScrubGive.toPx() }
        fun knobAt(): Offset {
            val within = resting + (room - resting) * lift.value.coerceIn(0f, 1f)
            return Offset(edge + within + (track - 2 * within) * mark.at, middle)
        }
        Canvas(
            Modifier
                .fillMaxSize()
                .droplet(
                    Drop.Handle,
                    DropSize,
                    lift = { lift.value },
                    centre = ::knobAt,
                    speed = { mark.speed * track },
                ),
        ) {
            val up = lift.value.coerceIn(0f, 1f)
            val thick = (3.dp + 3.dp * up).toPx()
            val knob = knobAt()
            // Pulled past an end, the line is drawn out with the knob.
            val first = Offset(edge + track * minOf(mark.at, 0f), middle)
            val last = Offset(edge + track * maxOf(mark.at, 1f), middle)
            drawLine(trackColor, first, last, thick, StrokeCap.Round)
            if (mark.at > 0f) drawLine(doneColor, first, knob, thick, StrokeCap.Round)
            // The knob becomes the drop; where there are none, it only grows.
            if (DropsShown) drawCircle(knobColor, 5.dp.toPx(), knob, alpha = (1f - up * 1.5f).coerceAtLeast(0f))
            else drawCircle(knobColor, (5.dp + 3.dp * up).toPx(), knob)
        }
    }
}

/** The knob's drop: at either end of the bar it just reaches the panel's edge. */
private val DropSize = DpSize(40.dp, 29.dp)

/** How far the bar can be pulled past either end. */
private val ScrubGive = 8.dp

/** A sleep option in words. */
@Composable
private fun SleepOption.label(): String =
    minutes?.let { pluralStringResource(R.plurals.sleep_minutes, it, it) }
        ?: stringResource(if (this == SleepOption.CHAPTER) R.string.sleep_chapter else R.string.sleep_off)

private fun rateLabel(rate: Float): String {
    val text = if (rate % 1f == 0f) rate.toInt().toString() else rate.toString().trimEnd('0')
    return "$text×"
}

// ── Translation ───────────────────────────────────────────────────────────────

/**
 * The translation of a paragraph, in the player, while the paragraph itself stays in the
 * middle of the screen: the original above, its translation below. It comes and goes with
 * the translate button, and goes by itself when the reader moves elsewhere.
 *
 * A rule in the accent down its side, as beside a quotation, parts it from the player's controls
 * and answers the lit translate button. As tall as the translation needs, up to half the
 * screen, and scrolling past that.
 */
@Composable
private fun Translation(state: TranslationState, prose: TextStyle, onModels: () -> Unit) {
    val rule = Palette.Accent
    Column(
        Modifier
            .fillMaxWidth()
            // In line with the progress bar under it.
            .padding(horizontal = PageInset).padding(top = 18.dp, bottom = 6.dp)
            .drawBehind {
                drawRoundRect(rule, size = Size(RuleWidth.toPx(), size.height), cornerRadius = CornerRadius(RuleWidth.toPx() / 2))
            }
            .padding(start = 15.dp),
    ) {
        // "Translating…" gives way to the translation by cross-fading while the player
        // grows to the new height, instead of the text and the player's size both
        // jumping in one frame when the model finishes.
        AnimatedContent(
            targetState = state,
            contentKey = { if (it.loading) 0 else if (it.failure != null) 1 else 2 },
            transitionSpec = {
                (fadeIn(tween(MOTION_MS, delayMillis = MOTION_MS / 2)) togetherWith fadeOut(tween(MOTION_MS / 2)))
                    .using(SizeTransform(clip = false) { _, _ -> tween(PANEL_MOTION_MS) })
            },
            label = "translation",
        ) { shown ->
            Box(Modifier.heightIn(max = drawerHeight(0.5f)).verticalScroll(rememberScrollState())) {
                val style = MaterialTheme.typography.bodyLarge
                when {
                    shown.loading -> Text(stringResource(R.string.translating), style = style, color = Palette.SecondaryLabel)
                    shown.failure == ErrorCode.MODEL_MISSING -> ModelLink(
                        stringResource(R.string.translation_model_missing), stringResource(R.string.go_download), onModels,
                    )
                    shown.failure != null -> Text(stringResource(shown.failure.describe()), style = style, color = Palette.Destructive)
                    // The translation is prose; the messages around it are not.
                    else -> Text(shown.translated.orEmpty(), style = prose, color = Palette.Label)
                }
            }
        }
    }
}

// ── Settings ──────────────────────────────────────────────────────────────────

/**
 * Everything about reading this book, in one place: how large the words are, how fast they
 * are read, by whom, and for how long. In the player, so that play stays under the thumb: a
 * voice is changed and tried while listening. Changing the size moves nothing: the position
 * is a sentence, and a sentence does not care how it is laid out.
 */
@Composable
fun ReadingSettings(
    fontSize: Int,
    onFontSize: (Int) -> Unit,
    rate: Float,
    onRate: (Float) -> Unit,
    /** Read what was saved ahead of time and nothing else, or make it as it is heard. */
    savedOnly: Boolean,
    onSavedOnly: (Boolean) -> Unit,
    sleep: SleepOption,
    onSleep: (SleepOption) -> Unit,
    voices: @Composable () -> Unit,
) {
    Column(
        Modifier
            .heightIn(max = drawerHeight(0.65f))
            // Kept inside the panel's upper corners.
            .clip(PanelShape)
            .verticalScroll(rememberScrollState())
            .padding(bottom = 4.dp),
    ) {
        Section(gap = TightSectionGap) {
            ListRow(
                title = stringResource(R.string.font_size),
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
            voices()
        }
        Section(header = stringResource(R.string.speed), gap = TightSectionGap) {
            SegmentedControl(
                options = RATES.map(::rateLabel),
                selected = RATES.indexOf(rate),
                onSelect = { onRate(RATES[it]) },
            )
        }
        // One row of segments, like speed: as a list of five rows it took half the panel.
        Section(header = stringResource(R.string.sleep_timer), gap = TightSectionGap) {
            val options = SleepOption.entries
            SegmentedControl(
                options = options.map { it.label() },
                selected = options.indexOf(sleep),
                onSelect = { onSleep(options[it]) },
            )
        }
        Section(header = stringResource(R.string.speech_source), gap = TightSectionGap) {
            SegmentedControl(
                options = listOf(stringResource(R.string.speech_live), stringResource(R.string.speech_saved_only)),
                selected = if (savedOnly) 1 else 0,
                onSelect = { onSavedOnly(it == 1) },
            )
        }
    }
}

/**
 * As tall as the player may grow for what it holds: this much of the window, but on a phone
 * lying down only what its own controls and the status bar leave.
 */
@Composable
private fun drawerHeight(share: Float): Dp = minOf(windowHeight(share), windowHeight(1f) - 240.dp)

/** Slower for a foreign language; faster for a story, and 2× for those used to it. */
private val RATES = listOf(0.75f, 1f, 1.25f, 1.5f, 2f)

/** Long enough that a glance at the chapter name is never cut short. */
private const val BAR_IDLE_MS = 4_000L

/** The rule beside a translation. */
private val RuleWidth = 3.dp

private const val MIN_FONT = 13
private const val MAX_FONT = 28
