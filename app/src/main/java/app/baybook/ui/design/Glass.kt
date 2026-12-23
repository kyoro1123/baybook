package app.baybook.ui.design

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.Role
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
    longPressLabel: String? = null,
    onLongPress: (() -> Unit)? = null,
    onClick: () -> Unit,
): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val alpha by animateFloatAsState(
        targetValue = if (pressed) PRESSED_ALPHA else 1f,
        animationSpec = if (pressed) snap() else tween(PRESS_FADE_MS),
        label = "press",
    )
    combinedClickable(
        interactionSource = source,
        indication = null,
        enabled = enabled,
        onClickLabel = label,
        role = role,
        onLongClickLabel = longPressLabel,
        onLongClick = onLongPress,
        onClick = onClick,
    ).graphicsLayer { this.alpha = alpha }
}

private const val PRESSED_ALPHA = 0.45f
private const val PRESS_FADE_MS = 180

/**
 * How long things take, easing out, no springs. Within the 100-500 ms that NN/g gives for
 * interface motion, shorter for small things and longer for things that travel. What
 * changes in place takes the same time both ways; what floats in leaves by [panelExit].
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
private const val PANEL_EXIT_MS = 250

/** How far a floating panel travels as it fades in: a direction, not a journey. */
private val PanelTravel = 24.dp

/**
 * How a floating panel arrives: whole, from the edge it belongs to, slowing as it lands.
 * [fromTop] for one hanging under the top bar. [panelExit] is this played backwards.
 */
@Composable
fun panelEnter(fromTop: Boolean): EnterTransition {
    val travel = panelTravel(fromTop)
    return fadeIn(tween(PANEL_MOTION_MS, easing = LinearOutSlowInEasing)) +
        slideInVertically(tween(PANEL_MOTION_MS, easing = LinearOutSlowInEasing)) { travel }
}

@Composable
fun panelExit(toTop: Boolean): ExitTransition {
    val travel = panelTravel(toTop)
    return fadeOut(tween(PANEL_EXIT_MS, easing = FastOutLinearInEasing)) +
        slideOutVertically(tween(PANEL_EXIT_MS, easing = FastOutLinearInEasing)) { travel }
}

@Composable
private fun panelTravel(top: Boolean): Int =
    with(LocalDensity.current) { PanelTravel.roundToPx() }.let { if (top) -it else it }

/** What comes and goes on its own, unasked: the reader's bar dimming while you read. */
const val AMBIENT_MOTION_MS = 400

/**
 * A screen: black ground, content that the glass can see, and bars over it.
 *
 * The content gets padding equal to the measured bars, so the first row starts below
 * the top bar and the last can scroll clear of the bottom one — but it still runs
 * underneath both, which is what lets them be glass. [overlay] gets the same padding,
 * so a notice can sit just above the bottom bar on every screen.
 */
@Composable
fun GlassScaffold(
    modifier: Modifier = Modifier,
    topBar: @Composable () -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    overlay: @Composable BoxScope.(PaddingValues) -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    var top by remember { mutableIntStateOf(0) }
    var bottom by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val padding = with(density) { PaddingValues(top = top.toDp(), bottom = bottom.toDp()) }

    Box(modifier.fillMaxSize()) {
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
