package app.baybook.ui.design

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.baybook.ui.theme.Palette
import dev.chrisbanes.haze.HazeDefaults
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState

/**
 * The content a screen's glass blurs. Null outside a [GlassScaffold], in which case
 * glass falls back to a translucent fill.
 */
val LocalHazeState = staticCompositionLocalOf<HazeState?> { null }

/**
 * Off where real blur cannot render — the JVM screenshot tests — so glass is drawn with
 * its fallback tint instead. On a phone this is always on, and Haze itself turns blur
 * off on Android versions that cannot do it.
 */
val LocalBlurEnabled = staticCompositionLocalOf { true }

/**
 * Smoked glass: one material, used for everything that sits over the page.
 *
 * Deliberately plain. A small blur radius keeps the text underneath recognisable as text,
 * just soft; a large one smears thin strokes into flat grey and the glass reads as a slab. No edge
 * highlights, no tinted light behind it — glass that tries to catch the light is a
 * different look, and a busier one than a reading app wants.
 */
object GlassStyle {
    val Smoke = HazeStyle(
        backgroundColor = Palette.Background,
        tints = listOf(HazeTint(Palette.GlassTint)),
        blurRadius = 10.dp,
        noiseFactor = 0.04f,
        fallbackTint = HazeTint(Palette.GlassFallback),
    )

    /** The translation's glass: [Smoke] warmed with the accent, and thicker. Only there. */
    val Amber = HazeStyle(
        backgroundColor = Palette.Background,
        tints = listOf(HazeTint(Palette.AmberGlassTint)),
        blurRadius = 10.dp,
        noiseFactor = 0.04f,
        fallbackTint = HazeTint(Palette.AmberGlassFallback),
    )
}

/**
 * Real frosted glass: blurs whatever [state] captures behind this node.
 *
 * Only for things that sit over content — the bars, the translation, a notice. A group
 * that scrolls with the content has nothing behind it but black, which blurring does
 * not change; it gets only an outline (see [Section]).
 */
fun Modifier.glass(state: HazeState?, shape: Shape, style: HazeStyle = GlassStyle.Smoke): Modifier =
    clip(shape).then(
        if (state != null) Modifier.hazeEffect(state, style)
        else Modifier.background(style.fallbackTint.color)
    )

/**
 * The panel: the one shape for anything that floats over the page — the top bar, the
 * player, the translation, a notice, sheets and alerts. Inset from the screen's edges and
 * rounded, so it reads as something resting on the page rather than a strip cut off it,
 * and outlined by one even hairline so smoked glass keeps its edge against a dark page.
 * No catch-light, no gradient on the edge.
 */
val PanelShape = RoundedCornerShape(28.dp)

/** How far a panel stands off the screen's edges. */
val PanelInset = 12.dp

/** A floating panel of smoked glass; see [PanelShape]. */
fun Modifier.panel(
    state: HazeState?,
    shape: Shape = PanelShape,
    style: HazeStyle = GlassStyle.Smoke,
    edge: Color = Palette.GlassEdge,
): Modifier = glass(state, shape, style).border(1.dp, edge, shape)

/**
 * Press feedback, the one kind in the app: what the control shows — its words, its
 * glyph — dims while a finger is down and comes back as it lifts. Nothing is drawn over
 * it: a grey patch on smoked glass read as a separate rectangle under the finger (the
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
    val haze = rememberHazeState(blurEnabled = LocalBlurEnabled.current && HazeDefaults.blurEnabled())
    var top by remember { mutableIntStateOf(0) }
    var bottom by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val padding = with(density) { PaddingValues(top = top.toDp(), bottom = bottom.toDp()) }

    CompositionLocalProvider(LocalHazeState provides haze) {
        Box(modifier.fillMaxSize().background(Palette.Background)) {
            Box(Modifier.fillMaxSize().hazeSource(haze)) {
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
}
