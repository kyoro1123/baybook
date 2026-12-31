package app.baybook.ui.design

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.ArrowBackIosNew
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.baybook.R
import app.baybook.ui.theme.Palette
import kotlin.math.abs
import kotlin.math.roundToInt

// ── Bars ──────────────────────────────────────────────────────────────────────

/**
 * The top bar of a screen with a title: a floating capsule of glass under the status bar,
 * a [panel] like the reader's player, so a screen has one kind of floating thing rather
 * than a band at the top and an island at the bottom. Without a title see [CornerButtons].
 *
 * [onTitleClick] makes the title a control — in the reader it is the way to the chapter
 * list, since "where am I" and "go somewhere else" are the same question.
 *
 * [quiet] lets the bar step back while the reader is listening. It draws in to a short
 * pill around the title alone: fading the glass away left the title bare over the
 * scrolling page, two lines of text printed on top of each other. The buttons
 * and the subtitle go; the first touch on what is left ([onWake]) brings them back
 * rather than landing on a button nobody could see.
 */
@Composable
fun GlassTopBar(
    title: String,
    subtitle: String = "",
    /** Said after [subtitle] and never cut short, however long the subtitle: a position. */
    subtitleEnd: String = "",
    onBack: () -> Unit,
    onTitleClick: () -> Unit = {},
    /** What tapping the title does, for TalkBack: "Chapters". */
    titleClickLabel: String? = null,
    quiet: Boolean = false,
    onWake: () -> Unit = {},
    /** Whether the bar has grown downward to hold [drawer]: what tapping the title opens. */
    open: Boolean = false,
    drawer: @Composable () -> Unit = {},
) {
    val presence by animateFloatAsState(
        targetValue = if (quiet) 0f else 1f,
        animationSpec = tween(AMBIENT_MOTION_MS),
        label = "bar",
    )
    val thickness by animateFloatAsState(if (open) 1f else 0f, tween(PANEL_MOTION_MS), label = "glass")
    var barWidth by remember { mutableIntStateOf(0) }
    var titleWidth by remember { mutableIntStateOf(0) }
    // How far each side of the glass draws in: all the way to the title's own
    // width plus a margin when quiet, nothing when awake.
    val inset = with(LocalDensity.current) {
        val pill = titleWidth + (PillMargin * 2).roundToPx()
        (((barWidth - pill) / 2).coerceAtLeast(0) * (1f - presence)).toDp()
    }
    // At least 56dp, and taller when a large system font needs it: fixed, the
    // title and the chapter line under it were clipped at the bottom.
    Box(Modifier.barPlace().heightIn(min = 56.dp).onSizeChanged { barWidth = it.width }) {
        val glass = Modifier
            .matchParentSize()
            .padding(horizontal = inset, vertical = PillShrink * (1f - presence))
        Box(glass.panel { thickness })
        Column {
            BarContent(title, subtitle, subtitleEnd, onBack, onTitleClick, titleClickLabel, presence, quiet, open) { titleWidth = it }
            AnimatedVisibility(open, enter = drawerEnter(Alignment.Top), exit = drawerExit(Alignment.Top)) {
                // Kept inside the panel's lower corners.
                Box(Modifier.clip(PanelShape)) { drawer() }
            }
        }
        // While the bar is quiet a touch only wakes it: its buttons are not there to press.
        if (quiet) {
            Box(
                glass.clickable(
                    interactionSource = null, indication = null,
                    onClickLabel = stringResource(R.string.show_controls), onClick = onWake,
                )
            )
        }
    }
}

/**
 * The top of a screen whose title scrolls with the page: the back button a small round
 * panel in one corner, [actions] a small capsule in the other. A full-width bar around one
 * button looked like a strip of button that mostly did nothing when pressed.
 */
@Composable
fun CornerButtons(onBack: (() -> Unit)? = null, actions: (@Composable RowScope.() -> Unit)? = null) {
    Row(Modifier.barPlace(), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) {
            Box(Modifier.size(SmallPanel).panel(CircleShape), contentAlignment = Alignment.Center) { BackButton(onBack) }
        }
        Spacer(Modifier.weight(1f))
        if (actions != null) {
            Row(
                Modifier.height(SmallPanel).panel(CircleShape).padding(horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                content = actions,
            )
        }
    }
}

/** Where whatever floats at the top of a screen floats. */
private fun Modifier.barPlace(): Modifier =
    fillMaxWidth().statusBarsPadding().padding(horizontal = PanelInset, vertical = 4.dp)

/**
 * The top bar while searching: one capsule, laid out as the reader's bar is — the way
 * out on the left, then the field, and a cross that clears it once there is something to
 * clear. A second capsule beside it for leaving looked like a stray part. The field
 * takes the keyboard as it appears, so one tap on the magnifier is enough to type.
 */
@Composable
fun GlassSearchBar(
    query: String,
    onQuery: (String) -> Unit,
    placeholder: String,
    onClose: () -> Unit,
) {
    val focus = remember { FocusRequester() }
    // Only when the field first opens. Coming back from a book found through it, the
    // results are what is wanted, not the keyboard over them.
    var opened by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!opened) {
            opened = true
            focus.requestFocus()
        }
    }
    Row(
        Modifier
            .barPlace()
            .height(SmallPanel)
            .panel(CircleShape)
            .padding(start = BackInset, end = PageInset),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BackButton(onClose)
        SearchField(query, onQuery, placeholder, Modifier.weight(1f).padding(start = 4.dp), Modifier.focusRequester(focus))
    }
}

/** The words being looked for, and a cross that clears them once there are any. Flat: it lies on a panel. */
@Composable
fun SearchField(
    query: String,
    onQuery: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    fieldModifier: Modifier = Modifier,
) {
    val keyboard = LocalSoftwareKeyboardController.current
    Row(modifier.heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
        BasicTextField(
            value = query,
            onValueChange = onQuery,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = Palette.Label),
            cursorBrush = SolidColor(Palette.Accent),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
            modifier = Modifier.weight(1f).padding(end = 10.dp).then(fieldModifier),
            decorationBox = { field ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) {
                        Text(
                            placeholder,
                            style = MaterialTheme.typography.bodyLarge,
                            color = Palette.SecondaryLabel,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    field()
                }
            },
        )
        // The clear button fades in with the first letter and out with the last.
        AnimatedVisibility(query.isNotEmpty(), enter = fadeIn(tween(MOTION_MS)), exit = fadeOut(tween(MOTION_MS))) {
            GlassIconButton(
                Icons.Rounded.Close, stringResource(R.string.clear), { onQuery("") },
                Modifier.outset(end = 15.dp), size = 40.dp, tint = Palette.SecondaryLabel, iconSize = 18.dp,
            )
        }
    }
}

/** Room either side of the title in the quiet pill. */
private val PillMargin = 20.dp

/** How much shorter the quiet pill is at top and bottom: 56dp becomes 40dp. */
private val PillShrink = 8.dp

/** Puts the back arrow, as it is seen, on [PageInset], in line with whatever the bar holds or lies over. */
private val BackInset = 3.dp

/** A standalone control's panel: just larger than its 44dp button, so the whole disc is the button. */
private val SmallPanel = 48.dp

@Composable
private fun BarContent(
    title: String,
    subtitle: String,
    subtitleEnd: String,
    onBack: () -> Unit,
    onTitleClick: () -> Unit,
    titleClickLabel: String?,
    presence: Float,
    quiet: Boolean,
    open: Boolean,
    onTitleWidth: (Int) -> Unit,
) {
    Box(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = BackInset)) {
        Box(Modifier.align(Alignment.CenterStart).graphicsLayer { alpha = presence }) { BackButton(onBack) }
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                // Clear of the back button, and as much on the other side to stay centred.
                .padding(horizontal = 46.dp)
                .pressable(label = titleClickLabel, onClick = onTitleClick)
                .padding(horizontal = 6.dp, vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .onSizeChanged { onTitleWidth(it.width) }
                    .graphicsLayer { alpha = 0.75f + 0.25f * presence },
            )
            // Folds away rather than only fading, so the title settles into the middle of
            // the shorter pill.
            AnimatedVisibility(
                visible = subtitle.isNotEmpty() && !quiet,
                // In step with the bar's own dimming.
                enter = fadeIn(tween(AMBIENT_MOTION_MS)) + expandVertically(tween(AMBIENT_MOTION_MS)),
                exit = fadeOut(tween(AMBIENT_MOTION_MS)) + shrinkVertically(tween(AMBIENT_MOTION_MS)),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = Palette.SecondaryLabel,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (subtitleEnd.isNotEmpty()) {
                        Text(
                            " · $subtitleEnd",
                            style = MaterialTheme.typography.bodySmall,
                            color = Palette.SecondaryLabel,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                    val turn by animateFloatAsState(if (open) 180f else 0f, tween(PANEL_MOTION_MS), label = "chevron")
                    Icon(
                        Icons.Rounded.KeyboardArrowDown, null,
                        tint = Palette.SecondaryLabel,
                        // Without the air in its box, which pushed the whole line off the middle.
                        modifier = Modifier.padding(start = 2.dp).outset(end = 4.dp).size(16.dp).graphicsLayer { rotationZ = turn },
                    )
                }
            }
        }
    }
}

/** The title that sits in the scroll, as iOS does, rather than in the bar. Out by the air large letters have beside them. */
@Composable
fun LargeTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.displaySmall, modifier = modifier.outset(start = 1.5.dp).padding(top = 4.dp, bottom = 8.dp))
}

/**
 * Back. ArrowBackIosNew rather than ArrowBackIos: the older glyph sits off-centre in its
 * own box and needed a hand-tuned nudge, which drifted as soon as the rounded variant
 * was swapped in. This one is centred as drawn, so the button needs no correction.
 */
@Composable
fun BackButton(onClick: () -> Unit) {
    GlassIconButton(Icons.Rounded.ArrowBackIosNew, stringResource(R.string.back), onClick, iconSize = 20.dp)
}

/** An icon button: a glyph with nothing behind it; [size] is what a finger can hit. */
@Composable
fun GlassIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    tint: Color = Palette.Label,
    iconSize: Dp = 24.dp,
    enabled: Boolean = true,
) {
    Box(
        modifier = modifier
            .size(size)
            .pressable(enabled = enabled, label = contentDescription, onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (enabled) tint else Palette.TertiaryLabel,
            modifier = Modifier.size(iconSize),
        )
    }
}

/**
 * One of a few keys side by side at the foot of a panel: a glyph and the word for it, since a
 * bare glyph has to be learnt. Both are in the accent while what it opens is open.
 */
@Composable
fun KeyButton(
    icon: ImageVector,
    caption: String,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    label: String = description,
    on: Boolean = false,
    enabled: Boolean = true,
    destroys: Boolean = false,
) {
    @Composable fun ink(plain: Color) = when {
        !enabled -> Palette.TertiaryLabel
        destroys -> Palette.Destructive
        on -> Palette.Accent
        else -> plain
    }
    val tint by animateColorAsState(ink(Palette.Label), tween(MOTION_MS), label = "tint")
    val captionTint by animateColorAsState(ink(Palette.SecondaryLabel), tween(MOTION_MS), label = "captionTint")
    Column(
        modifier
            .widthIn(min = 72.dp)
            .pressable(enabled = enabled, label = label, onClick = onClick)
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

// ── Buttons ───────────────────────────────────────────────────────────────────

/**
 * The one primary action on a page: a solid capsule in the ink of the play button. Everything
 * lesser is a [TextAction].
 */
@Composable
fun PillButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(CircleShape)
            .background(Palette.Label)
            .pressable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = Palette.Background, textAlign = TextAlign.Center)
    }
}

/**
 * An action inside a list or on a panel: its word in the accent and nothing behind it, the way
 * iOS sets one at the end of a row. A faint fill left a grey patch on the glass, and next
 * to the row's own words it was the loudest thing there. The word ends where the row's
 * other endings do; what a finger can hit is a full 48dp.
 */
@Composable
fun TextAction(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    Box(
        Modifier
            .heightIn(min = 48.dp)
            .widthIn(min = 48.dp)
            .pressable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.CenterEnd,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
            color = if (enabled) Palette.Accent else Palette.TertiaryLabel,
            maxLines = 1,
        )
    }
}

// ── Choice ────────────────────────────────────────────────────────────────────

/**
 * On or off, at the end of a row. Flat at rest; held, its knob lifts into the same drop of
 * glass as the other controls' marks and goes with the finger, and what it is over when let go
 * is what it becomes. A tap sends it across. Sizes and springs are iOS 27's, as measured by Glasmio.
 */
@Composable
fun Toggle(on: Boolean, onChange: (Boolean) -> Unit, label: String, enabled: Boolean = true) {
    val haptic = rememberHaptics()
    val change by rememberUpdatedState(onChange)
    // Ahead of [on], which comes back by way of the disk: the knob would start for home meanwhile.
    var wanted by remember { mutableStateOf(on) }
    LaunchedEffect(on) { wanted = on }
    fun turn(to: Boolean) {
        if (to == wanted) return
        wanted = to
        haptic(if (to) Haptic.ToggleOn else Haptic.ToggleOff)
        change(to)
    }
    // 0 is off, 1 is on.
    var finger by remember { mutableStateOf<Float?>(null) }
    val press = remember { MutableInteractionSource() }
    val pressed by press.collectIsPressedAsState()
    val target = if (wanted) 1f else 0f
    val mark = rememberMark(target, { finger }, home = KnobSpring)
    val travelling by remember(mark, target) { derivedStateOf { abs(mark.at - target) > 0.04f } }
    val lift = rememberLift(Drop.Knob, finger != null || pressed || travelling)
    val density = LocalDensity.current
    val (off, working, knob) = Triple(Palette.TertiaryLabel, Palette.Working, Palette.Knob)

    Canvas(
        Modifier
            .size(ToggleWidth, 48.dp)
            .graphicsLayer { alpha = if (enabled) 1f else 0.4f }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                var at = 0f
                detectHorizontalDragGestures(
                    onDragStart = {
                        at = mark.at
                        finger = at
                    },
                    onDragEnd = {
                        turn(at >= 0.5f)
                        finger = null
                    },
                    onDragCancel = { finger = null },
                ) { _, by ->
                    at += by / KnobTravel.toPx()
                    finger = elastic(at, 0f..1f, 0.2f)
                }
            }
            .toggleable(wanted, press, indication = null, enabled = enabled, role = Role.Switch) { turn(it) }
            .semantics { contentDescription = label }
            .droplet(
                Drop.Knob,
                DpSize(58.dp, 38.dp),
                lift = { lift.value },
                centre = { with(density) { Offset((KnobInset + KnobWidth / 2 + KnobTravel * mark.at).toPx(), 24.dp.toPx()) } },
                speed = { with(density) { mark.speed * KnobTravel.toPx() } },
            ),
    ) {
        val top = (size.height - ToggleHeight.toPx()) / 2
        drawRoundRect(
            lerp(off, working, mark.at.coerceIn(0f, 1f)),
            Offset(0f, top),
            Size(size.width, ToggleHeight.toPx()),
            CornerRadius(ToggleHeight.toPx() / 2),
        )
        val high = ToggleHeight - KnobInset * 2
        drawRoundRect(
            knob,
            Offset((KnobInset + KnobTravel * mark.at).toPx(), top + KnobInset.toPx()),
            Size(KnobWidth.toPx(), high.toPx()),
            CornerRadius(high.toPx() / 2),
            // The knob is what the drop is made of: one gives way to the other.
            alpha = if (DropsShown) (1f - lift.value * 1.6f).coerceIn(0f, 1f) else 1f,
        )
    }
}

private val ToggleWidth = 63.dp
private val ToggleHeight = 28.dp
private val KnobWidth = 37.dp
private val KnobInset = 2.dp
private val KnobTravel = ToggleWidth - KnobWidth - KnobInset * 2

/** Goes a hair past the end and back, as something with a weight does. */
private val KnobSpring = spring<Float>(0.75f, 438.6f)

/**
 * A segmented control: the options lie straight on the surface, the chosen one in the
 * accent on a capsule of it, as the chapter being read is in its list. Held, the capsule
 * lifts into a drop of glass ([droplet]) of its own shape, slid along by wherever it was
 * taken hold of; a tap elsewhere sends it there. What it passes over lights up and ticks; it
 * is chosen when the finger lets go, since some choices redraw the whole screen.
 */
@Composable
fun SegmentedControl(
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
) {
    val haptic = rememberHaptics()
    val select by rememberUpdatedState(onSelect)
    val chosen by rememberUpdatedState(selected)
    // Counted in segments: 0.5 is the middle of the first.
    var finger by remember { mutableStateOf<Float?>(null) }
    val presses = remember(options.size) { List(options.size) { MutableInteractionSource() } }
    val pressed = presses.map { it.collectIsPressedAsState().value }.indexOf(true)
    // Only what changes with the segment, not with every pixel, is composed again.
    val under by remember { derivedStateOf { finger?.toInt() } }
    val shown = under ?: selected
    val target = selected.coerceAtLeast(0) + 0.5f
    val mark = rememberMark(target, { finger })
    // Up until it has arrived.
    val travelling by remember(mark, target) { derivedStateOf { abs(mark.at - target) > 0.04f } }
    val lift = rememberLift(Drop.Choice, under != null || pressed == selected && pressed >= 0 || travelling)

    BoxWithConstraints(Modifier.fillMaxWidth().height(44.dp).padding(horizontal = PageInset)) {
        val segment = constraints.maxWidth.toFloat() / options.size
        val middle = constraints.maxHeight / 2f
        // Wider than its segment and as tall as the row, so that it stands out over both.
        val drop = DpSize(maxWidth / options.size + 20.dp, 44.dp)
        val give = with(LocalDensity.current) { 8.dp.toPx() } / segment
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(options.size, segment, mark) {
                    // Where on the drop the finger is; taken hold of beside it, it comes over.
                    var hold = 0f
                    fun at(x: Float) = elastic(x / segment - hold, 0.5f..options.size - 0.5f, give)
                    detectHorizontalDragGestures(
                        onDragStart = {
                            hold = (it.x / segment - mark.at).takeIf { off -> abs(off) <= 0.5f } ?: 0f
                            finger = at(it.x)
                        },
                        onDragEnd = {
                            finger?.toInt()?.coerceIn(options.indices)?.let { if (it != chosen) select(it) }
                            finger = null
                        },
                        onDragCancel = { finger = null },
                    ) { change, _ ->
                        val now = at(change.position.x)
                        if (now.toInt() != finger?.toInt()) haptic(Haptic.Tick)
                        finger = now
                    }
                }
                .droplet(
                    Drop.Choice,
                    drop,
                    lift = { lift.value },
                    centre = { Offset(mark.at * segment, middle) },
                    speed = { mark.speed * segment },
                ),
        ) {
            if (selected in options.indices) {
                Box(
                    Modifier
                        .align(Alignment.CenterStart)
                        .offset { IntOffset(((mark.at - 0.5f) * segment).roundToInt(), 0) }
                        // The capsule is what the drop is made of: one gives way to the other.
                        .graphicsLayer { alpha = if (DropsShown) (1f - lift.value * 1.6f).coerceIn(0f, 1f) else 1f }
                        .size(this@BoxWithConstraints.maxWidth / options.size, CapsuleHeight)
                        .background(Palette.ChosenFill, CircleShape),
                )
            }
            Row(Modifier.fillMaxSize()) {
                options.forEachIndexed { index, label ->
                    val color by animateColorAsState(
                        if (index == shown) Palette.Chosen else Palette.SecondaryLabel, tween(MOTION_MS), label = "label",
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .pressable(role = Role.Tab, interactions = presses[index]) {
                                if (index != selected) haptic(Haptic.Tick)
                                onSelect(index)
                            }
                            .semantics { this.selected = index == selected },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            label,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = if (index == shown) FontWeight.SemiBold else FontWeight.Medium,
                            ),
                            color = color,
                            maxLines = 1,
                            // Five options on a narrow phone: a label may use the air beside it.
                            softWrap = false,
                            overflow = TextOverflow.Visible,
                        )
                    }
                }
            }
        }
    }
}

/** The chosen one's capsule at rest; the drop it lifts into is as tall as the row. */
private val CapsuleHeight = 36.dp

/**
 * "This one": the tick at the end of a row in a single-choice list, and nothing else. It
 * fades out of one row as it fades into the next, in a fixed slot so the row never shifts.
 */
@Composable
fun ChosenTick(chosen: Boolean) {
    Box(Modifier.width(20.dp)) {
        AnimatedVisibility(chosen, enter = fadeIn(tween(MOTION_MS)), exit = fadeOut(tween(MOTION_MS))) {
            Tick(stringResource(R.string.chosen), Palette.Accent)
        }
    }
}

/** So much of something done, at the end of its row. Grey while it stands still. */
@Composable
fun ProgressRing(fraction: Float, going: Boolean = true) {
    val shown by animateFloatAsState(fraction, tween(MOTION_MS * 2), label = "progress")
    CircularProgressIndicator(
        progress = { shown },
        modifier = Modifier.size(20.dp),
        strokeWidth = 1.7.dp,
        gapSize = 0.dp,
        color = if (going) Palette.Accent else Palette.SecondaryLabel,
        trackColor = Palette.SecondaryFill,
    )
}

/** A tick at the end of a row, ending where the row's words do. */
@Composable
fun Tick(description: String, tint: Color) {
    Icon(Icons.Rounded.Check, description, tint = tint, modifier = Modifier.offset(x = 2.5.dp).size(20.dp))
}

// ── Grouped lists ─────────────────────────────────────────────────────────────

/**
 * A group: a caption above, rows parted by hairlines, an optional note below. Nothing is
 * drawn round it: inside a sheet an outline is a box in a box, and space does the grouping,
 * so a caption always stands nearer to its own rows than to the group above.
 */
@Composable
fun Section(
    modifier: Modifier = Modifier,
    header: String? = null,
    /** What is chosen, at the end of the caption, where the rows do not say it. */
    value: String? = null,
    footer: String? = null,
    /** The space that parts it from the group above; less where a panel has to fit the screen. */
    gap: Dp = SectionGap,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.fillMaxWidth()) {
        if (header != null) {
            Row(Modifier.padding(horizontal = PageInset).padding(top = gap, bottom = 4.dp)) {
                Text(header, style = MaterialTheme.typography.titleSmall, color = Palette.SecondaryLabel, modifier = Modifier.weight(1f).alignByBaseline())
                if (value != null) Text(value, style = MaterialTheme.typography.bodyMedium, color = Palette.SecondaryLabel, modifier = Modifier.alignByBaseline())
            }
        } else {
            Spacer(Modifier.height(gap - 11.dp))
        }
        Column(Modifier.fillMaxWidth(), content = content)
        if (footer != null) {
            Text(
                footer,
                style = MaterialTheme.typography.bodySmall,
                color = Palette.SecondaryLabel,
                modifier = Modifier.padding(horizontal = PageInset).padding(top = 7.dp),
            )
        }
    }
}

private val SectionGap = 26.dp

/** Between the groups in the player: close enough that all of them show at once on an ordinary phone. */
val TightSectionGap = 19.dp

/** The hairline between rows, as wide as their words. */
@Composable
fun RowDivider() {
    Box(
        Modifier
            .padding(horizontal = PageInset)
            .fillMaxWidth()
            .height(0.5.dp)
            .background(Palette.Separator)
    )
}

/** One row, as tall as its words and never shorter than a finger needs. [onClick] makes it pressable. */
@Composable
fun ListRow(
    title: String,
    /** Plain, or an [AnnotatedString] with a word in it styled as a link. */
    subtitle: CharSequence? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    value: String? = null,
    onClick: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .then(if (onClick != null) Modifier.pressable(onClick = onClick) else Modifier)
            .padding(horizontal = PageInset),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        leading?.invoke()
        Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrEmpty()) {
                Text(
                    subtitle as? AnnotatedString ?: AnnotatedString(subtitle.toString()),
                    style = MaterialTheme.typography.bodySmall,
                    color = Palette.SecondaryLabel,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (value != null) {
            Text(value, style = MaterialTheme.typography.bodyLarge, color = Palette.SecondaryLabel, maxLines = 1)
        }
        trailing?.invoke()
    }
}

/** A row that leads somewhere else, saying in a word how that stands or where it is. */
@Composable
fun LeadingRow(title: String, value: String?, onClick: () -> Unit) {
    ListRow(
        title = title,
        value = value,
        trailing = {
            Icon(
                Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Palette.SecondaryLabel,
                modifier = Modifier.outset(end = 8.dp).size(24.dp),
            )
        },
        onClick = onClick,
    )
}
