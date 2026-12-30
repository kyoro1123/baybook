package app.baybook.ui.design

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import app.baybook.ui.theme.Palette

/**
 * Press feedback, the one kind in the app: what the control shows — its words, its
 * glyph — dims while a finger is down and comes back as it lifts. Nothing is drawn over
 * it: a grey patch on glass read as a separate rectangle under the finger (the
 * chapter title, the segmented controls), so the dimming that title already used is now
 * every control's. Nothing moves and nothing bounces either — a control that shrinks and
 * springs back feels like it is resisting the finger.
 *
 * Only what comes after it in the chain dims, so a button's own fill and outline, put
 * before it, stay as they are: the solid play disc stays solid and its glyph dims.
 */
fun Modifier.pressable(
    enabled: Boolean = true,
    role: Role? = Role.Button,
    label: String? = null,
    /** Given by a control that shows the press in a way of its own as well. */
    interactions: MutableInteractionSource? = null,
    onClick: () -> Unit,
): Modifier = composed {
    val source = interactions ?: remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val alpha by animateFloatAsState(
        targetValue = if (pressed) PRESSED_ALPHA else 1f,
        animationSpec = if (pressed) snap() else tween(PRESS_FADE_MS),
        label = "press",
    )
    clickable(
        interactionSource = source,
        indication = null,
        enabled = enabled,
        onClickLabel = label,
        role = role,
        onClick = onClick,
    ).graphicsLayer { this.alpha = alpha }
}

private const val PRESSED_ALPHA = 0.45f
private const val PRESS_FADE_MS = 180

/**
 * How long things take, easing out, no springs. Within the 100-500 ms that NN/g gives for
 * interface motion, shorter for small things and longer for things that travel. What
 * changes in place takes the same time both ways; what floats in leaves quicker, see [FloatingPanel].
 *
 * MOTION_MS: what changes in place — a fade, a glyph swapping, a tick, a colour.
 */
const val MOTION_MS = 200

/**
 * What grows, slides in or replaces the page: the translation card, a toast, a row
 * unfolding, a new screen. As long as Material's bottom sheet, so every panel moves alike.
 */
const val PANEL_MOTION_MS = 300

/** Leaving is a little quicker than arriving: there is nothing left to look at. */
internal const val PANEL_EXIT_MS = 250

/** How far a floating panel travels as it fades in: a direction, not a journey. */
private val PanelTravel = 24.dp

/**
 * A panel that comes and goes: whole, from below, slowing as it lands, and
 * back the same way.
 */
@Composable
fun FloatingPanel(visible: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val travel = with(LocalDensity.current) { PanelTravel.roundToPx() }
    AnimatedVisibility(
        visible = visible,
        modifier = modifier.shadeRoom(),
        enter = fadeIn(tween(PANEL_MOTION_MS, easing = LinearOutSlowInEasing)) +
            slideInVertically(tween(PANEL_MOTION_MS, easing = LinearOutSlowInEasing)) { travel },
        exit = fadeOut(tween(PANEL_EXIT_MS, easing = FastOutLinearInEasing)) +
            slideOutVertically(tween(PANEL_EXIT_MS, easing = FastOutLinearInEasing)) { travel },
    ) { Box(Modifier.padding(ShadeReach)) { content() } }
}

/**
 * Around anything that fades glass in or out, with [ShadeReach] of padding inside it. What
 * is half transparent is drawn into a rectangle its own size first, which cut the panel's
 * shade square until the fade was over. This makes the rectangle larger and nothing else:
 * everything stays where it was.
 */
internal fun Modifier.shadeRoom(): Modifier = layout { measurable, constraints ->
    val edge = ShadeReach.roundToPx()
    val placed = measurable.measure(constraints.offset(2 * edge, 2 * edge))
    layout((placed.width - 2 * edge).coerceAtLeast(0), (placed.height - 2 * edge).coerceAtLeast(0)) {
        placed.place(-edge, -edge)
    }
}

/**
 * How a panel makes room inside itself, growing [from] the edge that stays where it is. The
 * words stand still while the glass opens over them. [drawerExit] is this played backwards.
 */
fun drawerEnter(from: Alignment.Vertical): EnterTransition =
    fadeIn(tween(PANEL_MOTION_MS)) + expandVertically(tween(PANEL_MOTION_MS, easing = LinearOutSlowInEasing), expandFrom = from)

fun drawerExit(from: Alignment.Vertical): ExitTransition =
    fadeOut(tween(PANEL_EXIT_MS)) + shrinkVertically(tween(PANEL_EXIT_MS, easing = FastOutSlowInEasing), shrinkTowards = from)

/** One thing giving way to another in the same place. */
fun crossFade(): ContentTransform = fadeIn(tween(MOTION_MS)) togetherWith fadeOut(tween(MOTION_MS))

/** What comes and goes on its own, unasked: the reader's bar dimming while you read. */
const val AMBIENT_MOTION_MS = 400

/**
 * Lets this reach past its place at either side. A glyph has air round it, in its own box and
 * in the target a finger needs; let out by that much, it lines up with the words by what is
 * seen of it, and the target stays whole. The same goes for [bottom]: what comes next is
 * spaced from the glyph, not from its target.
 */
fun Modifier.outset(start: Dp = 0.dp, end: Dp = 0.dp, bottom: Dp = 0.dp): Modifier = layout { measurable, constraints ->
    val before = start.roundToPx()
    val both = before + end.roundToPx()
    val placed = measurable.measure(constraints.offset(horizontal = both))
    layout((placed.width - both).coerceAtLeast(0), (placed.height - bottom.roundToPx()).coerceAtLeast(0)) { placed.place(-before, 0) }
}

/** This much of the window's height. The window's, not the configuration's: right in split screen and on foldables. */
@Composable
fun windowHeight(share: Float): Dp =
    with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() } * share

/**
 * A screen: the ground, content that the glass can see, and bars over it.
 *
 * The content gets padding equal to the measured bars, so the first row starts below
 * the top bar and the last can scroll clear of the bottom one — but it still runs
 * underneath both, which is what lets them be glass. [overlay] gets the same padding,
 * so a notice can sit just above the bottom bar on every screen.
 */
@Composable
fun GlassScaffold(
    topBar: @Composable () -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    overlay: @Composable BoxScope.(PaddingValues) -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    var top by remember { mutableIntStateOf(0) }
    var bottom by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val padding = with(density) { PaddingValues(top = top.toDp(), bottom = bottom.toDp()) }

    Box(Modifier.fillMaxSize()) {
        // The ground is part of what the glass sees: without it there is nothing behind the
        // text for the blur to mix with.
        Box(Modifier.fillMaxSize().backdropSource(LocalBackdrop.current).background(Palette.Background)) {
            content(padding)
        }
        Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().onSizeChanged { top = it.height }) {
            topBar()
        }
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().onSizeChanged { bottom = it.height }) {
            bottomBar()
        }
        overlay(padding)
    }
}
