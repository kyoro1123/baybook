package app.baybook.ui.reader

import app.baybook.ui.design.PanelShape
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
import androidx.compose.material.icons.rounded.Tune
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
import app.baybook.ui.design.GlassStyle
import app.baybook.ui.design.GlassTopBar
import app.baybook.ui.design.MOTION_MS
import app.baybook.ui.design.PANEL_MOTION_MS
import app.baybook.ui.design.ListRow
import app.baybook.ui.design.drawerEnter
import app.baybook.ui.design.drawerExit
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
        onChapters = viewModel::refreshChapters,
        onChapterOpen = viewModel::openChapter,
        settings = {
            val rate by viewModel.speechRate.collectAsStateWithLifecycle()
            ReadingSettings(
                fontSize = fontSize,
                onFontSize = viewModel::setFontSize,
                rate = rate,
                onRate = viewModel::setSpeechRate,
                sleep = sleep,
                onSleep = viewModel::setSleepTimer,
            ) { VoiceSection(voices) }
        },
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
    chapters: List<ChapterRow> = emptyList(),
    /** The chapter list is being opened. */
    onChapters: () -> Unit,
    onChapterOpen: (String) -> Unit,
    /** What the player holds when it is opened for them: [ReadingSettings]. */
    settings: @Composable () -> Unit = {},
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
    /** What is open to begin with. */
    initialDrawer: Drawer? = null,
) {
    var drawer by remember { mutableStateOf(initialDrawer) }
    BackHandler(drawer != null) { drawer = null }
    // While the voice is reading and nobody is touching anything, the top bar steps back
    // and leaves the page to the text. Any touch on the page or the bar brings it back;
    // pausing keeps it up, since pausing is when you go looking for something.
    var barAwake by remember { mutableStateOf(true) }
    val playing = state.reader.playing
    LaunchedEffect(barAwake, playing, drawer) {
        if (!playing || drawer != null) barAwake = true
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
                subtitle = state.chapter?.let { chapterTitle(it.title, it.index) },
                subtitleEnd = state.positionLabel,
                navigation = { BackButton(onBack) },
                onTitleClick = {
                    if (drawer != Drawer.Chapters) onChapters()
                    drawer = Drawer.Chapters.takeIf { drawer != it }
                },
                titleClickLabel = stringResource(R.string.chapters),
                quiet = !barAwake,
                onWake = { barAwake = true },
                open = drawer == Drawer.Chapters,
                drawer = {
                    ChapterList(chapters, state.chapter?.id, onOpen = { drawer = null; onChapterOpen(it) })
                },
            )
        },
        bottomBar = {
            PlayerBar(
                state = state,
                // One thing open at a time: a drawer sets the translation aside.
                translation = state.translation.takeIf { drawer == null },
                prose = proseStyle(state.language.translateTo, translationSize(fontSize)),
                sleepLeft = sleepLeft,
                onPlayPause = onPlayPause,
                onToggleTranslation = {
                    // Set aside, it is not to be seen: the button brings it back before it puts it away.
                    val aside = drawer != null && state.reader.translating
                    drawer = null
                    if (!aside) onToggleTranslation()
                },
                settingsOpen = drawer == Drawer.Settings,
                onSettings = { drawer = Drawer.Settings.takeIf { drawer != it } },
                settings = settings,
                onModels = onModels,
                onScrubStart = { barAwake = true; drawer = null; onTouchDown() },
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
        // A touch on the page puts away what is open and does nothing else: a tap that also
        // started reading from there would be a surprise.
        if (drawer != null) {
            Box(
                Modifier.fillMaxSize().pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown().consume()
                        drawer = null
                    }
                },
            )
        }
    }
}

/** What the bars can open to hold: the top one the chapters, the player the settings. */
enum class Drawer { Chapters, Settings }

// ── Player ────────────────────────────────────────────────────────────────────

/**
 * The player: a floating [panel] of glass, with the chapter's progress across its
 * top. Play is in the very middle, where the thumb finds it without looking; the
 * translation is on one side and the settings on the other, far enough not to be hit for it.
 *
 * It grows upward to hold the translation or the settings, as the top bar grows downward for the chapters: a
 * second panel rising behind it looked like something that had come out of nowhere.
 *
 * The play button keeps its shape in every state — before the voice is downloaded it
 * is simply disabled, and the line above it says what to do instead. A control that
 * changes meaning is a control the reader has to relearn.
 */
@Composable
private fun PlayerBar(
    state: ReaderUiState,
    translation: TranslationState?,
    prose: TextStyle,
    sleepLeft: String?,
    onPlayPause: () -> Unit,
    onToggleTranslation: () -> Unit,
    settingsOpen: Boolean,
    onSettings: () -> Unit,
    settings: @Composable () -> Unit,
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
        val glass = when {
            settingsOpen -> GlassStyle.Thick
            translation != null -> GlassStyle.Soft
            else -> GlassStyle.Regular
        }
        Column(Modifier.fillMaxWidth().panel(style = glass)) {
            // In one place, standing on the controls: going from one to the other, the panel is
            // as tall as the taller of the two and never as tall as both.
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                // Cleared the moment it is put away, but there must be something to fade.
                val shown = rememberLastNonNull(translation)
                this@Column.AnimatedVisibility(
                    visible = translation != null,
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
                            icon = Icons.Rounded.Tune,
                            caption = sleepLeft ?: stringResource(R.string.settings),
                            description = listOfNotNull(stringResource(R.string.reading_settings_description), sleepLeft).joinToString(" · "),
                            onClick = onSettings,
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
 * Both are amber while what it opens is open: the colour of what is chosen everywhere.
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
 * The translation of a paragraph, in the player, while the paragraph itself stays in the
 * middle of the screen: the original above, its translation below. It comes and goes with
 * the translate button, and goes by itself when the reader moves elsewhere.
 *
 * An amber rule down its side, as beside a quotation, parts it from the player's controls
 * and answers the lit translate button. As tall as the translation needs, up to half the
 * screen, and scrolling past that.
 */
@Composable
private fun Translation(state: TranslationState, prose: TextStyle, onModels: () -> Unit) {
    // The window's height, not the configuration's: right in split screen and on foldables.
    val tallest = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() } * 0.5f
    val rule = Palette.Accent
    Column(
        Modifier
            .fillMaxWidth()
            // In line with the progress bar under it.
            .padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 6.dp)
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
    sleep: SleepOption,
    onSleep: (SleepOption) -> Unit,
    voices: @Composable () -> Unit,
) {
    val tallest = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() } * 0.65f
    Column(
        Modifier
            .heightIn(max = tallest)
            // Kept inside the panel's upper corners.
            .clip(PanelShape)
            .verticalScroll(rememberScrollState())
            .padding(bottom = 4.dp),
    ) {
        Section(gap = SettingsGap) {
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
        }
        Section(header = stringResource(R.string.speed), gap = SettingsGap) {
            SegmentedControl(
                options = RATES.map(::rateLabel),
                // Stored in permille, so compare there rather than on floats.
                selected = RATES.indexOfFirst { (it * 1000).toInt() == (rate * 1000).toInt() },
                onSelect = { onRate(RATES[it]) },
            )
        }
        voices()
        // One row of segments, like speed: as a list of five rows it took half the panel.
        Section(header = stringResource(R.string.sleep_timer), gap = SettingsGap) {
            val options = SleepOption.entries
            SegmentedControl(
                options = options.map { it.label() },
                selected = options.indexOf(sleep),
                onSelect = { onSleep(options[it]) },
            )
        }
    }
}

/** Close enough that all four groups show at once on an ordinary phone. */
private val SettingsGap = 14.dp

/** Slower for a foreign language, and the two faster steps a story can still be followed at. */
private val RATES = listOf(0.75f, 1f, 1.25f, 1.5f)

/** Long enough that a glance at the chapter name is never cut short. */
private const val BAR_IDLE_MS = 4_000L

/** The amber rule beside a translation, as wide as the bar beside the current chapter. */
private val RuleWidth = 3.dp

private const val MIN_FONT = 13
private const val MAX_FONT = 28
