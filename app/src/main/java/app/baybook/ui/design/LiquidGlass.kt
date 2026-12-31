package app.baybook.ui.design

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.util.lerp
import app.baybook.ui.theme.Palette
import kotlin.math.ceil

/*
 * Glass with no colour of its own: it softens the page behind it, draws its light and dark
 * together so that words on top can be read, and bends it at the rim. Both themes are the
 * same glass; only the page behind differs.
 *
 * Only for what floats over the page, and never glass on glass but for an alert, which dims
 * everything under it: what sits on a panel is flat, a thin overlay that belongs to it
 * (Apple's own rule for Liquid Glass), but for the drop a mark turns into while it is held,
 * see Droplet.kt. The light is fixed and nothing moves by itself: this is a page people read
 * for an hour.
 */

/**
 * What is behind a pane as drawn, for its glass to bend: the page (one per screen, see
 * [BackdropHost]), and for an alert the sheet it was called from too, which lies on the page
 * [under] it. An alert that showed the page alone looked like a hole cut in the sheet.
 */
class Backdrop internal constructor(internal val layer: GraphicsLayer, private val under: Backdrop? = null) {
    /** On the screen rather than in the window: sheets and alerts are windows of their own. */
    internal var origin by mutableStateOf(Offset.Zero)

    /** All of it, for a pane whose own corner is at [pane] on the screen. */
    internal fun DrawScope.drawFor(pane: Offset) {
        under?.run { drawFor(pane) }
        translate(origin.x - pane.x, origin.y - pane.y) { drawLayer(layer) }
    }
}

/** Null where there is nothing to bend, as in the JVM screenshots: glass is then a plain pane. */
val LocalBackdrop = staticCompositionLocalOf<Backdrop?> { null }

/** Around a whole screen, its sheets included, so that they are glass over the same page. */
@Composable
fun BackdropHost(content: @Composable () -> Unit) {
    val layer = rememberGraphicsLayer()
    CompositionLocalProvider(LocalBackdrop provides remember(layer) { Backdrop(layer) }, content = content)
}

/** The page with a sheet over it, for what comes up over the sheet. */
@Composable
internal fun rememberSheetBackdrop(): Backdrop? {
    val page = LocalBackdrop.current ?: return null
    val layer = rememberGraphicsLayer()
    return remember(page, layer) { Backdrop(layer, page) }
}

/** Marks the page: what this draws is what [panel]s show through. */
internal fun Modifier.backdropSource(backdrop: Backdrop?): Modifier =
    if (backdrop == null) this
    else onGloballyPositioned { backdrop.origin = it.positionOnScreen() }
        .drawWithContent {
            backdrop.layer.record { this@drawWithContent.drawContent() }
            drawLayer(backdrop.layer)
        }

/**
 * How much a pane lets through: how far it blurs, how much of the light and of the colour behind
 * it keeps, and how hard it holds down what is far lighter or darker than the page ([squeeze]).
 */
internal class Body(val blur: Dp, val light: Float, val squeeze: Float, val colour: Float) {
    fun toward(other: Body, share: Float) = Body(
        lerp(blur, other.blur, share),
        lerp(light, other.light, share),
        lerp(squeeze, other.squeeze, share),
        lerp(colour, other.colour, share),
    )
}

/**
 * One glass, thicker the larger the pane, as on iOS: there a bar keeps 60% of a white page behind
 * it, a large pane 35%, a sidebar half the range and little of the colour, blurred further. A bar
 * holds a few glyphs and can be clear; a sheet is a list to be read, over covers of any colour.
 * Thick glass keeps a third of the colour: with more, a yellow cover turned to mud. Every word on it
 * can be read over a white cover or a black one (`PaletteTest`).
 */
internal val ThinGlass = Body(blur = 8.dp, light = 0.9f, squeeze = 2.2f, colour = 0.9f)
internal val ThickGlass = Body(blur = 28.dp, light = 0.6f, squeeze = 12f, colour = 0.35f)

/**
 * By height, since every pane is about as wide as the screen: the bars are below the first, the
 * sheets above the second, the translation and the alerts between. No steps, so that a bar
 * opening into a list thickens as it grows.
 */
private val ThinUpTo = 120.dp
private val ThickFrom = 440.dp

private fun thicknessAt(height: Dp): Float = ((height - ThinUpTo) / (ThickFrom - ThinUpTo)).coerceIn(0f, 1f)

/** For what is small but there to be read rather than pressed, and over covers: a notice, a search, an alert. */
internal const val WORDY = 0.5f

val PanelShape = RoundedCornerShape(28.dp)

/** How far a panel stands off the screen's edges. */
val PanelInset = 12.dp

/** How far in from the edge of a page or a panel everything on it starts: words, covers, hairlines, glyphs. */
val PageInset = 20.dp

/**
 * And the second line, for words that come after a glyph on [PageInset] or belong to the row above:
 * one place for them all, or a panel with an arrow, a magnifier and a bin has three.
 */
val WordInset = PageInset + 28.dp

/**
 * The one shape of anything that floats: top bar, player, translation, notice, sheet, alert.
 * A touch between its controls stops here: it went through to the page, and the voice jumped
 * to whatever paragraph lay under the player.
 *
 * [thickness], from thin at 0 to thick at 1, where its height is not what should decide.
 */
fun Modifier.panel(shape: RoundedCornerShape = PanelShape, thickness: (() -> Float)? = null): Modifier = pointerInput(Unit) {}.composed {
    val backdrop = LocalBackdrop.current
    if (backdrop != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Modifier.lens(backdrop, shape, Palette.Glass, Palette.Background, thickness).clip(shape)
    } else {
        Modifier.clip(shape).background(Palette.Glass).border(1.dp, rim(Palette.Label.copy(alpha = 0.10f)), shape)
    }
}

/** A drop of the same glass on its way out of something: a round body, still joined to its root. In pixels. */
class Bead(val body: Offset, val bodyRadius: Float, val root: Offset, val rootRadius: Float)

/** Glass in the shape of [bead], read again for every frame it changes in. Older phones see the body alone. */
fun Modifier.bead(bead: Density.() -> Bead): Modifier = composed {
    val backdrop = LocalBackdrop.current
    val face = Palette.Glass
    if (backdrop != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Modifier.lens(backdrop, PanelShape, face, Palette.Background, { 0f }, bead)
    } else {
        Modifier.drawBehind { bead().let { drawCircle(face, it.bodyRadius, it.body) } }
    }
}

/** The edge of a plain pane: a hairline, lit where the light falls, at the top left, and faintly where it leaves. */
private fun rim(edge: Color): Brush = Brush.linearGradient(
    0f to Color.White.copy(alpha = 0.42f),
    0.22f to edge,
    0.78f to edge,
    1f to Color.White.copy(alpha = 0.22f),
)

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun Modifier.lens(backdrop: Backdrop, shape: RoundedCornerShape, face: Color, ground: Color, thickness: (() -> Float)?, bead: (Density.() -> Bead)? = null): Modifier = composed {
    var origin by remember { mutableStateOf(Offset.Zero) }
    // Compiled once: a panel changing size comes back through the cache below every frame.
    val shader = remember { RuntimeShader(LENS) }
    onGloballyPositioned { origin = it.positionOnScreen() }
        .drawWithCache {
            // Room around the panel for the shade it throws.
            val margin = ShadeReach.toPx()
            val glass = ThinGlass.toward(ThickGlass, thickness?.invoke() ?: thicknessAt(size.height.toDp()))
            shader.apply {
                setFloatUniform("size", size.width, size.height)
                setFloatUniform("margin", margin)
                setFloatUniform("radius", shape.topStart.toPx(size, this@drawWithCache).coerceAtMost(size.minDimension / 2))
                val drawn = bead?.invoke(this@drawWithCache)
                setFloatUniform("body", drawn?.body?.x ?: 0f, drawn?.body?.y ?: 0f, drawn?.bodyRadius?.coerceAtLeast(0.01f) ?: 0f)
                setFloatUniform("root", drawn?.root?.x ?: 0f, drawn?.root?.y ?: 0f, drawn?.rootRadius ?: 0f)
                setFloatUniform("dp", density)
                setFloatUniform("face", face.red, face.green, face.blue)
                setFloatUniform("ground", ground.red, ground.green, ground.blue)
                setFloatUniform("glass", glass.light, glass.squeeze, glass.colour)
            }
            val blur = glass.blur.toPx()
            val page = obtainGraphicsLayer().apply {
                // Softened first and bent after, so that all of the glass shows one picture. A
                // clear one in the rim over a soft one in the middle left a seam between them.
                renderEffect = RenderEffect.createChainEffect(
                    RenderEffect.createRuntimeShaderEffect(shader, "page"),
                    RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP),
                ).asComposeRenderEffect()
            }
            val area = IntSize(ceil(size.width + 2 * margin).toInt(), ceil(size.height + 2 * margin).toInt())
            onDrawBehind {
                page.record(size = area) {
                    translate(margin, margin) { with(backdrop) { drawFor(origin) } }
                }
                translate(-margin, -margin) { drawLayer(page) }
            }
        }
}

/** How far a panel's shade falls outside it; see [shadeRoom]. */
internal val ShadeReach = 18.dp

/**
 * A rounded shape as the shaders see it, `c` from its middle and `h` half its size: how far
 * inside it a point is, and which way is out. The distance follows Kyant's AndroidLiquidGlass
 * (Apache 2.0, see assets/licenses).
 */
internal const val SHAPE = """
const float2 LIGHT = float2(-0.6, -0.8);

float within(float2 c, float2 h, float r) {
    float2 q = abs(c) - (h - r);
    return r - length(max(q, 0.0)) - min(max(q.x, q.y), 0.0);
}

float2 outward(float2 c, float2 h, float r) {
    float2 q = abs(c) - (h - r);
    float2 corner = max(q, 0.0);
    return sign(c) * (dot(corner, corner) > 0.0 ? normalize(corner) : (q.x > q.y ? float2(1.0, 0.0) : float2(0.0, 1.0)));
}

float4 lighten(float4 c, float a) { return c * (1.0 - a) + a; }
float4 darken(float4 c, float a) { return c * (1.0 - a) + float4(0.0, 0.0, 0.0, a); }

// The one light on the glass: a hairline at the rim, `d` dp from it, bright where it faces the
// light and again where the light leaves. On a light page a breath of shade draws the same line.
float4 rim(float4 c, float d, float facing, float day) {
    float line = exp(-(d - 0.6) * (d - 0.6) / 0.5);
    float toward = max(facing, 0.0);
    float away = max(-facing, 0.0);
    c = darken(c, 0.10 * day * exp(-d * d / 0.4));
    return lighten(c, line * (0.10 + 0.50 * toward * toward + 0.32 * away * away * away));
}
"""

/**
 * A slab of glass: flat in the middle, curved toward the edge, where the page is drawn from
 * further and further inside. How deep the curve is and how far it pulls go by the panel's
 * shorter side, as measured on iOS (a quarter of it and a half, to a limit). That bend, the
 * hairline of light and one soft shade below are all there is: shading painted on the curve
 * as well looked like frames inside the glass.
 *
 * `through` is the material. It measures how far what is behind differs from the empty page,
 * and lets that much through: brightness squeezed, the more the further off it is, so a white
 * cover behind dark glass or a black one behind light glass cannot drown the words; the colour
 * is only thinned. Laying a tint over the page instead would only fog it.
 *
 * `day` is how light the page is: shade shows sooner on paper than on black.
 */
private const val LENS = """
uniform shader page;
uniform float2 size;
uniform float margin;
uniform float radius;
uniform float3 body;  // a bead's; no radius, no bead
uniform float3 root;
uniform float dp;
uniform float3 face;
uniform float3 ground;
uniform float3 glass;  // its light, squeeze and colour, see Body
$SHAPE
float luma(float3 c) { return dot(c, float3(0.299, 0.587, 0.114)); }

float3 through(float3 c) {
    float light = luma(c) - luma(ground);
    float3 colour = c - ground - light;
    return clamp(face + glass.x * light / (1.0 + glass.y * abs(light)) + glass.z * colour, 0.0, 1.0);
}

// How far inside a bead: a round body and a thin neck to its root, running into each other as
// water does (Inigo Quilez's polynomial smooth minimum).
float bead(float2 p) {
    float2 line = root.xy - body.xy;
    float2 q = p - body.xy;
    float neck = length(q - line * clamp(dot(q, line) / max(dot(line, line), 1.0), 0.0, 1.0)) - root.z;
    float round_ = length(q) - body.z;
    float reach = 1.1 * body.z;
    float close = max(reach - abs(round_ - neck), 0.0) / reach;
    return close * close * reach * 0.25 - min(round_, neck);
}

float inner(float2 c, float2 h) { return body.z > 0.0 ? bead(c + h) : within(c, h, radius); }

// Which way is out. Of a bead, as measured over a step wide enough that the two sides of its
// neck, which pull opposite ways, do not meet in a crease.
float2 out_(float2 c, float2 h) {
    if (body.z <= 0.0) return outward(c, h, radius);
    float2 e = float2(3.0 * dp, 0.0);
    return float2(inner(c - e.xy, h) - inner(c + e.xy, h), inner(c - e.yx, h) - inner(c + e.yx, h)) / (2.0 * e.x);
}

half4 main(float2 at) {
    float2 h = size * 0.5;
    float2 c = at - margin - h;
    float inside = inner(c, h);
    float day = luma(ground);
    float near = clamp(1.0 + inner(c - float2(0.0, 5.0 * dp), h) / (13.0 * dp), 0.0, 1.0);
    float shade = near * near * mix(0.38, 0.13, day);
    if (inside <= -0.5) return half4(0.0, 0.0, 0.0, shade);

    float side = body.z > 0.0 ? 2.0 * body.z : min(size.x, size.y);
    float depth = min(side * 0.25, 20.0 * dp);
    float bend = min(side * 0.5, 60.0 * dp);
    float x = 1.0 - clamp(inside / depth, 0.0, 1.0);
    float2 n = out_(c, h);
    float3 seen = through(page.eval(at - n * (1.0 - sqrt(1.0 - x * x)) * bend).rgb);
    float3 lit = rim(float4(seen, 1.0), inside / dp, dot(n, LIGHT), day).rgb;
    float cover = clamp(inside + 0.5, 0.0, 1.0);
    return half4(half3(lit * cover), cover + (1.0 - cover) * shade);
}
"""
