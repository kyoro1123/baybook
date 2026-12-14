package com.example.readio.ui.design

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.example.readio.ui.theme.Palette
import dev.chrisbanes.haze.HazeDefaults
import dev.chrisbanes.haze.HazeProgressive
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

object GlassStyle {
    /** Panes that float over content: the player, toasts, round buttons. */
    val Pane = HazeStyle(
        backgroundColor = Palette.Background,
        tints = listOf(HazeTint(Palette.GlassTint)),
        blurRadius = 28.dp,
        noiseFactor = 0.05f,
        fallbackTint = HazeTint(Palette.GlassFallback),
    )

    /** The band under a top bar: blur that fades out downward, darker at the very top. */
    val Band = HazeStyle(
        backgroundColor = Palette.Background,
        tints = listOf(HazeTint(Color(0x99000000))),
        blurRadius = 22.dp,
        noiseFactor = 0f,
        fallbackTint = HazeTint(Color(0xE6000000)),
    )

    /** Light catching the top edge of a pane, falling off toward the bottom. */
    val Edge = Brush.verticalGradient(listOf(Color(0x38FFFFFF), Palette.GlassEdge, Color(0x0AFFFFFF)))
}

/**
 * Real frosted glass: blurs whatever [state] captures behind this node.
 *
 * Only for things that float over content. A card that scrolls with the content has
 * nothing interesting behind it but the ambient gradient, which blurring does not
 * change — that is what [card] is for, at a fraction of the cost.
 */
fun Modifier.glass(state: HazeState?, shape: Shape, edge: Boolean = true): Modifier =
    clip(shape)
        .then(
            if (state != null) Modifier.hazeEffect(state, GlassStyle.Pane)
            else Modifier.background(Palette.GlassFallback)
        )
        .then(if (edge) Modifier.border(0.5.dp, GlassStyle.Edge, shape) else Modifier)

/** A pane within the content: translucent, edged, and free to draw. */
fun Modifier.card(shape: Shape, fill: Color = CardFill): Modifier =
    clip(shape)
        .background(fill)
        .border(0.5.dp, GlassStyle.Edge, shape)

val CardFill = Color(0xB81C1C1E)

/**
 * Press feedback the way iOS gives it: the control dims and gives a little, rather than
 * sending a ripple across itself. Ripples announce a surface; these are objects.
 */
fun Modifier.pressable(
    enabled: Boolean = true,
    role: Role? = Role.Button,
    label: String? = null,
    onClick: () -> Unit,
): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 700f),
        label = "press",
    )
    graphicsLayer {
        scaleX = scale
        scaleY = scale
        alpha = if (pressed) 0.75f else 1f
    }.clickable(
        interactionSource = source,
        indication = null,
        enabled = enabled,
        onClickLabel = label,
        role = role,
        onClick = onClick,
    )
}

/**
 * The light in the room.
 *
 * Pure black is right for text and wrong for glass: there is nothing behind a pane to
 * frost, so it reads as a grey box. Two soft pools of colour give the blur something to
 * work with. In the reader they take the hue of the book's cover, so each book has its
 * own light without anything on the page competing with the words.
 */
@Composable
fun Ambient(tint: Color?, modifier: Modifier = Modifier) {
    val primary = tint ?: DefaultAmbient
    val secondary = remember(primary) { primary.rotateHue(38f) }
    Canvas(modifier.fillMaxSize()) {
        drawRect(Palette.Background)
        drawRect(
            Brush.radialGradient(
                colors = listOf(primary.copy(alpha = 0.42f), Color.Transparent),
                center = Offset(size.width * 0.12f, size.height * 0.02f),
                radius = size.maxDimension * 0.62f,
            )
        )
        drawRect(
            Brush.radialGradient(
                colors = listOf(secondary.copy(alpha = 0.26f), Color.Transparent),
                center = Offset(size.width * 0.95f, size.height * 0.98f),
                radius = size.maxDimension * 0.55f,
            )
        )
    }
}

private val DefaultAmbient = Color(0xFF2D3F8F)

private fun Color.rotateHue(degrees: Float): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.RGBToHSV((red * 255).toInt(), (green * 255).toInt(), (blue * 255).toInt(), hsv)
    hsv[0] = (hsv[0] + degrees) % 360f
    return Color(android.graphics.Color.HSVToColor(hsv))
}

/**
 * A screen: ambient light, content that the glass can see, and bars floating over it.
 *
 * The content gets padding equal to the measured bars, so the first row starts below
 * the top bar and the last can scroll clear of the bottom one — but it still runs
 * underneath both, which is what lets them be glass.
 */
@Composable
fun GlassScaffold(
    modifier: Modifier = Modifier,
    ambient: Color? = null,
    topBar: @Composable () -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    overlay: @Composable BoxScope.() -> Unit = {},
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
                Ambient(ambient)
                content(padding)
            }
            Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().onSizeChanged { top = it.height }) {
                topBar()
            }
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().onSizeChanged { bottom = it.height }) {
                bottomBar()
            }
            overlay()
        }
    }
}

/** The fading blur band behind a top bar. */
fun Modifier.topBand(state: HazeState?): Modifier =
    if (state == null) background(Brush.verticalGradient(listOf(Color(0xF2000000), Color.Transparent)))
    else hazeEffect(state, GlassStyle.Band) {
        progressive = HazeProgressive.verticalGradient(startIntensity = 1f, endIntensity = 0f)
    }

/** The same, rising from the bottom edge. */
fun Modifier.bottomBand(state: HazeState?): Modifier =
    if (state == null) background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xF2000000))))
    else hazeEffect(state, GlassStyle.Band) {
        progressive = HazeProgressive.verticalGradient(startIntensity = 0f, endIntensity = 1f)
    }
