package app.baybook.ui.design

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
    onClick: () -> Unit,
): Modifier = composed {
    val source = remember { MutableInteractionSource() }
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
 * interface motion, shorter for small things and longer for things that travel. A pair of
 * opposite moves (open and close, show and hide) always takes the same time both ways.
 *
 * MOTION_MS: what changes in place — a fade, a glyph swapping, a tick, a colour.
 */
const val MOTION_MS = 200

/**
 * What grows, shrinks or slides in: the translation card, a row unfolding, a toast. The
 * same 300 ms Material's bottom sheet takes to rise and to fall, so every panel moves alike.
 */
const val PANEL_MOTION_MS = 300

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
