package app.baybook.ui.design

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.baybook.ui.theme.Palette

/*
 * Liquid glass, in two parts that share one edge:
 *
 *  - [panel]: what floats over the page. It bends the page at its rim, the way a thick
 *    piece of glass does, and softens it in the middle so words on top stay readable.
 *  - [glassControl]: what sits on a panel or in a list. Nothing behind it is worth
 *    bending (Apple keeps the lens out of the content layer for the same reason), so it
 *    is only a faint body and the same lit edge.
 *
 * The light is fixed, from the top left, and nothing moves by itself: this is a page
 * people read for an hour.
 */

/** The page as drawn, for the glass above it to bend. One per screen; see [BackdropHost]. */
class Backdrop internal constructor(internal val layer: GraphicsLayer) {
    /** On the screen rather than in the window: sheets and alerts are windows of their own. */
    internal var origin by mutableStateOf(Offset.Zero)
}

/** Null where there is nothing to bend, as in the JVM screenshots: glass is then a plain pane. */
val LocalBackdrop = staticCompositionLocalOf<Backdrop?> { null }

/** Around a whole screen, its sheets included, so that they are glass over the same page. */
@Composable
fun BackdropHost(content: @Composable () -> Unit) {
    val layer = rememberGraphicsLayer()
    CompositionLocalProvider(LocalBackdrop provides remember(layer) { Backdrop(layer) }, content = content)
}

/** Marks the page: what this draws is what [panel]s show through. */
internal fun Modifier.backdropSource(backdrop: Backdrop?): Modifier =
    if (backdrop == null) this
    else onGloballyPositioned { backdrop.origin = it.positionOnScreen() }
        .drawWithContent {
            backdrop.layer.record { this@drawWithContent.drawContent() }
            drawLayer(backdrop.layer)
        }

/** [tint] is laid over the softened page; [fallback] stands in where there is no lens. */
class GlassStyle private constructor(val blur: Dp, val tint: Color, val fallback: Color, val light: Color = Palette.Light) {
    companion object {
        /** Bars and the player: a few words, with the page showing through. */
        val Regular = GlassStyle(4.dp, Palette.GlassTint, Palette.GlassFallback)

        /** Sheets and alerts: lists to read, so the page is only light and shade behind them. */
        val Thick = GlassStyle(24.dp, Palette.ThickGlassTint, Palette.GlassFallback)

        /** The translation, and nothing else. */
        val Amber = GlassStyle(12.dp, Palette.AmberGlassTint, Palette.AmberGlassFallback, Palette.Accent)
    }
}

val PanelShape = RoundedCornerShape(28.dp)

/** How far a panel stands off the screen's edges. */
val PanelInset = 12.dp

/** The one shape of anything that floats: top bar, player, translation, notice, sheet, alert. */
fun Modifier.panel(shape: RoundedCornerShape = PanelShape, style: GlassStyle = GlassStyle.Regular): Modifier = composed {
    val backdrop = LocalBackdrop.current
    val pane = if (backdrop != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Modifier.lens(backdrop, shape, style)
    } else {
        Modifier.clip(shape).background(style.fallback)
    }
    pane.background(Sheen).border(1.dp, rim(style.light), shape)
}

/**
 * A control's own glass. [tone] colours body and edge together: red for a deletion, amber
 * for something to do.
 */
fun Modifier.glassControl(shape: RoundedCornerShape = CircleShape, tone: Color = Palette.Light, body: Float = 0.08f): Modifier =
    clip(shape)
        .background(Brush.verticalGradient(listOf(tone.copy(alpha = body * tone.alpha), tone.copy(alpha = body * tone.alpha * 0.4f))))
        .border(1.dp, rim(tone), shape)

/**
 * Light running along an edge: brightest where it falls, at the top left, nearly gone
 * along the sides, and caught again at the far corner as it leaves the glass.
 */
fun rim(light: Color): Brush = Brush.linearGradient(
    0f to light.copy(alpha = 0.90f * light.alpha),
    0.22f to light.copy(alpha = 0.22f * light.alpha),
    0.60f to light.copy(alpha = 0.08f * light.alpha),
    1f to light.copy(alpha = 0.60f * light.alpha),
)

private val Sheen = Brush.verticalGradient(
    0f to Palette.Light.copy(alpha = 0.07f),
    0.5f to Palette.Light.copy(alpha = 0.02f),
    1f to Palette.Light.copy(alpha = 0.035f),
)

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun Modifier.lens(backdrop: Backdrop, shape: RoundedCornerShape, style: GlassStyle): Modifier = composed {
    var origin by remember { mutableStateOf(Offset.Zero) }
    onGloballyPositioned { origin = it.positionOnScreen() }
        .clip(shape)
        .drawWithCache {
            val shader = RuntimeShader(LENS).apply {
                setFloatUniform("size", size.width, size.height)
                setFloatUniform("radius", shape.topStart.toPx(size, this@drawWithCache).coerceAtMost(size.minDimension / 2))
                setFloatUniform("depth", LensDepth.toPx())
                setFloatUniform("bend", LensBend.toPx())
                setFloatUniform("light", style.light.red, style.light.green, style.light.blue)
            }
            val blur = style.blur.toPx()
            val page = obtainGraphicsLayer().apply {
                renderEffect = RenderEffect.createChainEffect(
                    RenderEffect.createRuntimeShaderEffect(shader, "page"),
                    RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP),
                ).asComposeRenderEffect()
            }
            onDrawBehind {
                val offset = backdrop.origin - origin
                page.record { translate(offset.x, offset.y) { drawLayer(backdrop.layer) } }
                drawLayer(page)
                drawRect(style.tint)
            }
        }
}

/** How far in from the edge the glass is curved, and how far the page is pulled there. */
private val LensDepth = 18.dp
private val LensBend = 30.dp

/**
 * The curved rim of a slab of glass: flat in the middle, and toward the edge the page is
 * drawn from further and further inside, with red and blue parting slightly as they bend.
 * What is bright behind it, a white cover say, is turned down so that the cream words on
 * the glass stay readable; a page of text is dark already and is left alone. Then the
 * light, spilling a little way in from the two corners that catch it.
 * The rounded-rectangle distance and the circular profile follow Kyant's
 * AndroidLiquidGlass (Apache 2.0, see assets/licenses).
 */
private const val LENS = """
uniform shader page;
uniform float2 size;
uniform float radius;
uniform float depth;
uniform float bend;
uniform float3 light;

half4 dim(half4 c) {
    float luma = dot(c.rgb, half3(0.299, 0.587, 0.114));
    return half4(c.rgb * mix(1.0, 0.45, smoothstep(0.25, 0.9, luma)), c.a);
}

half4 main(float2 at) {
    float2 c = at - size * 0.5;
    float2 q = abs(c) - (size * 0.5 - radius);
    float inside = radius - length(max(q, 0.0)) - min(max(q.x, q.y), 0.0);
    if (inside >= depth) return dim(page.eval(at));
    float x = 1.0 - max(inside, 0.0) / depth;
    float2 corner = max(q, 0.0);
    float2 out_ = dot(corner, corner) > 0.0 ? normalize(corner) : (q.x > q.y ? float2(1.0, 0.0) : float2(0.0, 1.0));
    float2 pull = -sign(c) * out_ * (1.0 - sqrt(1.0 - x * x)) * bend;
    half4 mid = page.eval(at + pull);
    half4 bent = dim(half4(page.eval(at + pull * 1.12).r, mid.g, page.eval(at + pull * 0.88).b, mid.a));
    float facing = abs(dot(sign(c) * out_, float2(0.7071, 0.7071)));
    float corners = abs(at.x / size.x + at.y / size.y - 1.0);
    return bent + half4(half3(light) * x * x * x * facing * corners * 0.30, 0.0);
}
"""
