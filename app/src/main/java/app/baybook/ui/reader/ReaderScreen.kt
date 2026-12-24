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
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.baybook.R
import app.baybook.ui.bookTitle
import app.baybook.ui.chapterTitle
import app.baybook.ui.design.BackButton
import app.baybook.ui.design.FeedbackOverlay
import app.baybook.ui.design.GlassScaffold
import app.baybook.ui.design.GlassSheet
import app.baybook.ui.design.GlassStyle
import app.baybook.ui.design.GlassTopBar
import app.baybook.ui.design.MOTION_MS
import app.baybook.ui.design.PANEL_MOTION_MS
import app.baybook.ui.design.panelEnter
import app.baybook.ui.design.panelExit
import app.baybook.ui.design.PanelInset
import app.baybook.ui.design.Section
import app.baybook.ui.design.SegmentedControl
import app.baybook.ui.design.Stepper
import app.baybook.ui.design.panel
import app.baybook.ui.design.pressable
import app.baybook.ui.design.rememberHaptics
import app.baybook.ui.design.Haptic
import app.baybook.ui.design.perform
import app.baybook.ui.design.rememberLastNonNull
import app.baybook.ui.theme.Palette
import app.baybook.ui.theme.proseStyle
import app.baybook.ui.theme.translationSize
import app.baybook.ui.voice.VoicePickerViewModel
import app.baybook.ui.voice.VoiceSection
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
    val chapters by viewModel.chapters.collectAsStateWithLifecycle()
    val sleep by viewModel.sleep.collectAsStateWithLifecycle()
    val sleepMinutes by viewModel.sleepMinutes.collectAsStateWithLifecycle()
    var sheet by remember { mutableStateOf<Sheet?>(null) }

    // Following along needs the page lit, and nobody touches it. With a sleep timer set the
    // reader is on the way to bed, and the screen goes dark as it always does.
    if (state.reader.playing && !state.reader.lastParagraph && sleep == SleepOption.OFF) KeepScreenOn()

    when (sheet) {
        Sheet.Playback -> PlaybackSheet(
            viewModel = viewModel,
            voices = voices,
            onDismiss = { sheet = null },
        )

        Sheet.Chapters -> ChapterSheet(
            chapters = chapters,
            currentId = state.chapter?.id,
            onOpen = viewModel::openChapter,
            onDismiss = { sheet = null },
        )

        null -> Unit
    }

    ReaderContent(
        state = state,
        fontSize = fontSize,
        sleepLeft = when {
            sleepMinutes > 0 -> pluralStringResource(R.plurals.sleep_minutes, sleepMinutes, sleepMinutes)
            sleep == SleepOption.CHAPTER -> stringResource(R.string.sleep_chapter)
            else -> null
        },
        onBack = onBack,
        onChapters = { viewModel.refreshChapters(); sheet = Sheet.Chapters },
        onFontSize = viewModel::setFontSize,
        onPlayback = { sheet = Sheet.Playback },
        onModels = onModels,
        onPlayPause = viewModel::onPlayPause,
        onToggleTranslation = viewModel::toggleTranslation,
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
    onChapters: () -> Unit,
    onFontSize: (Int) -> Unit,
    onPlayback: () -> Unit,
    onModels: () -> Unit,
    onPlayPause: () -> Unit,
    onToggleTranslation: () -> Unit,
    onTouchDown: () -> Unit,
    onTapChunk: (chunk: Int) -> Unit,
    onScrolledToChunk: (Int) -> Unit,
    /** The progress bar, dragged to this fraction of the chapter. */
    onScrub: (Float) -> Unit,
    onTouchUp: () -> Unit,
    onDismissError: () -> Unit,
    /** Whether the text size panel is open to begin with. */
    initialSizing: Boolean = false,
) {
    var sizing by remember { mutableStateOf(initialSizing) }
    BackHandler(sizing) { sizing = false }
    // While the voice is reading and nobody is touching anything, the top bar steps back
    // and leaves the page to the text. Any touch on the page or the bar brings it back;
    // pausing keeps it up, since pausing is when you go looking for something.
    var barAwake by remember { mutableStateOf(true) }
    val playing = state.reader.playing
    LaunchedEffect(barAwake, playing, sizing) {
        // The text size panel hangs from the bar, so the bar stays while it is open.
        if (!playing || sizing) barAwake = true
        else if (barAwake) {
            delay(BAR_IDLE_MS)
            barAwake = false
        }
    }

    GlassScaffold(
        topBar = {
            Column(Modifier.fillMaxWidth()) {
                GlassTopBar(
                    title = state.bookTitle?.let { bookTitle(it) }.orEmpty(),
                    // "Chapter 3 · 120/480": which chapter, and how far into it. A long
                    // chapter name is cut short, the position never.
                    subtitle = state.chapter?.let { chapterTitle(it.title, it.index) },
                    subtitleEnd = state.positionLabel,
                    navigation = { BackButton(onBack) },
                    action = { FontSizeButton(sizing) { sizing = !sizing } },
                    onTitleClick = { sizing = false; onChapters() },
                    titleClickLabel = stringResource(R.string.chapters),
                    quiet = !barAwake,
                    onWake = { barAwake = true },
                )
                // Out from under the button that asked for it, with the page lit behind it: the
                // text changes size as it is pressed, which is the only way to judge one.
                AnimatedVisibility(
                    visible = sizing,
                    modifier = Modifier.align(Alignment.End).zIndex(-1f),
                    enter = panelEnter(fromTop = true),
                    exit = panelExit(toTop = true),
                ) { FontSizePanel(fontSize, onFontSize) }
            }
        },
        bottomBar = {
            Column(Modifier.fillMaxWidth()) {
                // Up from the button that asked for it, and under the paragraph it translates.
                // The card is cleared the moment it is put away, but the fade-out still
                // needs something to fade: keep drawing the last translation until it is gone.
                val shown = rememberLastNonNull(state.translation)
                AnimatedVisibility(
                    visible = state.translation != null,
                    // Behind the player it comes out from.
                    modifier = Modifier.zIndex(-1f),
                    enter = panelEnter(fromTop = false),
                    exit = panelExit(toTop = false),
                ) {
                    shown?.let { TranslationCard(it, proseStyle(state.language.translateTo, translationSize(fontSize)), onModels) }
                }
                PlayerBar(
                    state = state,
                    sleepLeft = sleepLeft,
                    onPlayPause = onPlayPause,
                    onToggleTranslation = onToggleTranslation,
                    onPlayback = onPlayback,
                    onModels = onModels,
                    onScrubStart = { barAwake = true; onTouchDown() },
                    onScrub = onScrub,
                    onScrubEnd = onTouchUp,
                )
            }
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
            transitionSpec = { fadeIn(tween(MOTION_MS)) togetherWith fadeOut(tween(MOTION_MS)) },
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
        // A touch on the page puts the panel away and does nothing else: a tap that also
        // started reading from there would be a surprise.
        if (sizing) {
            Box(
                Modifier.fillMaxSize().pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown().consume()
                        sizing = false
                    }
                },
            )
        }
    }
}

/** What opens over the whole page. One at a time, never one over another. */
private enum class Sheet { Playback, Chapters }

// ── Player ────────────────────────────────────────────────────────────────────

/**
 * The player: a floating [panel] of glass, with the chapter's progress across its
 * top. Play is in the very middle, where the thumb finds it without looking; the
 * translation is on one side and the voice on the other, far enough not to be hit for it.
 *
 * The play button keeps its shape in every state — before the voice is downloaded it
 * is simply disabled, and the line above it says what to do instead. A control that
 * changes meaning is a control the reader has to relearn.
 */
@Composable
private fun PlayerBar(
    state: ReaderUiState,
    sleepLeft: String?,
    onPlayPause: () -> Unit,
    onToggleTranslation: () -> Unit,
    onPlayback: () -> Unit,
    onModels: () -> Unit,
    onScrubStart: () -> Unit,
    onScrub: (Float) -> Unit,
    onScrubEnd: () -> Unit,
) {
    val view = LocalView.current
    // A detent for each paragraph the bar passes, the same click the wheel makes.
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
        Column(
            Modifier
                .fillMaxWidth()
                .panel()
                .padding(horizontal = 12.dp)
                .padding(bottom = 10.dp),
        ) {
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
                    TranslateToggle(on = state.reader.translating, onClick = onToggleTranslation)
                }
                PlayButton(
                    playing = state.reader.playing,
                    busy = state.waiting,
                    enabled = !state.needsVoice,
                    onClick = onPlayPause,
                )
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    PlayerButton(
                        // The word, or what is left of a sleep timer: set and out of sight, it
                        // had to be looked up to be trusted. Not the speed: "1×" here made the
                        // button look like a speed control, one of several things inside.
                        icon = Icons.Rounded.RecordVoiceOver,
                        caption = sleepLeft ?: stringResource(R.string.listen),
                        description = listOfNotNull(stringResource(R.string.listen_description), sleepLeft).joinToString(" · "),
                        onClick = onPlayback,
                    )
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
 * The size of the text, across from the way back: seldom wanted, so not under the thumb.
 * Amber while its panel is open, as the translate button is while the card is.
 */
@Composable
private fun FontSizeButton(on: Boolean, onClick: () -> Unit) {
    val name = stringResource(R.string.font_size)
    val tint by animateColorAsState(if (on) Palette.Accent else Palette.Label, tween(MOTION_MS), label = "tint")
    Box(
        Modifier
            .size(44.dp)
            .pressable(label = name, onClick = onClick)
            .semantics { contentDescription = name },
        contentAlignment = Alignment.Center,
    ) {
        Text("Aa", style = MaterialTheme.typography.titleMedium, color = tint, maxLines = 1, softWrap = false)
    }
}

/**
 * Smaller or larger, and nothing else. Changing it moves nothing: the position is a
 * sentence, and a sentence does not care how it is laid out.
 */
@Composable
private fun FontSizePanel(fontSize: Int, onFontSize: (Int) -> Unit) {
    Row(
        Modifier
            .padding(end = PanelInset)
            .panel()
            .padding(start = 20.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.font_size), style = MaterialTheme.typography.bodyLarge)
        Text("$fontSize", style = MaterialTheme.typography.bodyLarge, color = Palette.SecondaryLabel)
        Stepper(
            onDecrease = { onFontSize(fontSize - 1) },
            onIncrease = { onFontSize(fontSize + 1) },
            canDecrease = fontSize > MIN_FONT,
            canIncrease = fontSize < MAX_FONT,
        )
    }
}

/** A button beside play: a glyph and the word for it. A bare glyph has to be learnt. */
@Composable
private fun PlayerButton(
    icon: ImageVector,
    caption: String,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    label: String = description,
    tint: Color = Palette.Label,
    captionTint: Color = Palette.SecondaryLabel,
) {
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

/**
 * The translation shown or put away. Glyph and word turn amber while it is: the colour of
 * what is chosen everywhere, and of the rule beside the card, which is itself on the page.
 */
@Composable
private fun TranslateToggle(on: Boolean, onClick: () -> Unit) {
    val haptic = rememberHaptics()
    val status = stringResource(if (on) R.string.translation_shown else R.string.translation_hidden)
    val tint by animateColorAsState(if (on) Palette.Accent else Palette.Label, tween(MOTION_MS), label = "tint")
    val captionTint by animateColorAsState(if (on) Palette.Accent else Palette.SecondaryLabel, tween(MOTION_MS), label = "caption")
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
        tint = tint,
        captionTint = captionTint,
    )
}

private enum class PlayGlyph { Play, Pause, Busy }

/** The one solid shape on the screen, and the only control found without looking. */
@Composable
private fun PlayButton(playing: Boolean, busy: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val label = stringResource(if (playing) R.string.pause else R.string.play)
    val haptic = rememberHaptics()
    Box(
        Modifier
            .size(60.dp)
            .clip(CircleShape)
            .background(if (enabled) Palette.Label else Palette.TertiaryFill)
            .pressable(
                enabled = enabled,
                label = label,
            ) {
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
                        tint = if (enabled) Palette.Background else Palette.TertiaryLabel,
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
    var dragging by remember { mutableStateOf(false) }
    val start by rememberUpdatedState(onStart)
    val scrub by rememberUpdatedState(onScrub)
    val end by rememberUpdatedState(onEnd)
    val current by rememberUpdatedState(progress)
    val thickness by animateDpAsState(if (dragging) 6.dp else 3.dp, tween(150), label = "rule")
    val knob by animateDpAsState(if (dragging) 16.dp else 10.dp, tween(150), label = "knob")
    val inset = 8.dp
    val description = stringResource(R.string.chapter_progress)

    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            // Taller than the line in it: play is just below, and a thumb is not exact.
            .height(40.dp)
            .semantics { contentDescription = description }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                val track = size.width - 2 * inset.toPx()
                var at = 0f
                detectHorizontalDragGestures(
                    onDragStart = { at = current; dragging = true; start() },
                    onDragEnd = { dragging = false; end() },
                    onDragCancel = { dragging = false; end() },
                ) { _, dx ->
                    at = (at + dx / track).coerceIn(0f, 1f)
                    scrub(at)
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        val track = maxWidth - inset * 2
        val done = progress.coerceIn(0f, 1f)
        Box(
            Modifier
                .padding(horizontal = inset)
                .fillMaxWidth()
                .height(thickness)
                .clip(CircleShape)
                .background(Palette.SecondaryFill),
        ) {
            Box(
                Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(done)
                    .background(Palette.SecondaryLabel),
            )
        }
        Box(
            Modifier
                .offset { IntOffset((inset + track * done - knob / 2).roundToPx(), 0) }
                .size(knob)
                .clip(CircleShape)
                .background(Palette.Label),
        )
    }
}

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
 * The translation of a paragraph, over the player while the paragraph itself stays in
 * the middle of the screen: the original above, its translation below. It comes and goes with the translate button, and goes by
 * itself when the reader moves elsewhere; it is not itself a button.
 *
 * Glass like the top bar and the player, a little softer ([GlassStyle.Soft]). An amber
 * rule down its side, as beside a quotation, says that these words belong to the paragraph
 * below, and answers the lit translate button. As tall as the translation needs, up to
 * most of the screen, and scrolling past that.
 */
@Composable
private fun TranslationCard(state: TranslationState, prose: TextStyle, onModels: () -> Unit) {
    // The window's height, not the configuration's: right in split screen and on foldables.
    val tallest = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() } * 0.6f
    val rule = Palette.Accent
    Column(
        Modifier
            .padding(horizontal = PanelInset)
            .padding(bottom = 4.dp)
            .fillMaxWidth()
            .panel(style = GlassStyle.Soft)
            .padding(start = 18.dp, end = 20.dp, top = 16.dp, bottom = 16.dp)
            .drawBehind {
                drawRoundRect(rule, size = Size(RuleWidth.toPx(), size.height), cornerRadius = CornerRadius(RuleWidth.toPx() / 2))
            }
            .padding(start = 15.dp),
    ) {
        // "Translating…" gives way to the translation by cross-fading while the card
        // grows to the new height, instead of the text and the card's size both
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
            Box(Modifier.heightIn(max = tallest).verticalScroll(rememberScrollState())) {
                val style = MaterialTheme.typography.bodyLarge
                when {
                    shown.loading -> Text(stringResource(R.string.translating), style = style, color = Palette.SecondaryLabel)
                    shown.needsModel -> ModelLink(
                        stringResource(R.string.translation_model_missing), stringResource(R.string.go_download), onModels,
                    )
                    shown.failure != null -> Text(stringResource(shown.failure), style = style, color = Palette.Destructive)
                    // The translation is prose; the messages around it are not.
                    else -> Text(shown.translated.orEmpty(), style = prose, color = Palette.Label)
                }
            }
        }
    }
}

// ── Sheets ────────────────────────────────────────────────────────────────────

/**
 * Everything about the voice, in one place: how fast, whose, and for how long. The voice
 * used to be three screens away on the book's page; it is what a listener most wants to
 * change and try while listening, so it sits here with speed.
 */
@Composable
private fun PlaybackSheet(
    viewModel: ReaderViewModel,
    voices: VoicePickerViewModel,
    onDismiss: () -> Unit,
) {
    val rate by viewModel.speechRate.collectAsStateWithLifecycle()
    val sleep by viewModel.sleep.collectAsStateWithLifecycle()

    GlassSheet(onDismiss = onDismiss, title = stringResource(R.string.listen)) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Section(header = stringResource(R.string.speed)) {
                SegmentedControl(
                    options = RATES.map(::rateLabel),
                    // Stored in permille, so compare there rather than on floats.
                    selected = RATES.indexOfFirst { (it * 1000).toInt() == (rate * 1000).toInt() },
                    onSelect = { viewModel.setSpeechRate(RATES[it]) },
                )
            }

            VoiceSection(voices)

            // One row of segments, like speed: as a list of five rows the sheet grew taller
            // than the screen, leaving nothing above it to tap or pull down.
            Section(header = stringResource(R.string.sleep_timer), modifier = Modifier.padding(bottom = 20.dp)) {
                val options = SleepOption.entries
                SegmentedControl(
                    options = options.map { it.label() },
                    selected = options.indexOf(sleep),
                    onSelect = { viewModel.setSleepTimer(options[it]) },
                )
            }
        }
    }
}

/** Slower for a foreign language, and the two faster steps a story can still be followed at. */
private val RATES = listOf(0.75f, 1f, 1.25f, 1.5f)

/** Long enough that a glance at the chapter name is never cut short. */
private const val BAR_IDLE_MS = 4_000L

/** The amber rule beside a translation, as wide as the bar beside the current chapter. */
private val RuleWidth = 3.dp

private const val MIN_FONT = 13
private const val MAX_FONT = 28
