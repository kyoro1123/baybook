package app.baybook.ui.design

import android.graphics.BlurMaskFilter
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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.baybook.ui.theme.Palette
import app.baybook.ui.theme.Pane

/*
 * Frosted glass, smoked by night and clear by day, that bends the page at its rim.
 *
 * Only for what floats over the page, and never glass on glass: what sits on a panel is
 * flat, a thin overlay that belongs to it (Apple's own rule for Liquid Glass). The light
 * is fixed and nothing moves by itself: this is a page people read for an hour.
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

/** Which glass: how soft the page is behind it. Its colours are the theme's, see [Pane]. */
enum class GlassStyle(val blur: Dp, private val clearBlur: Dp = blur) {
    /**
     * Bars and the player: a few words, with the page showing through. Sharper by day, when
     * dark type softened as far as by night is only a grey smudge.
     */
    Regular(8.dp, clearBlur = 4.dp),

    /** Sheets and alerts: lists to read, so the page is only light and shade behind them. */
    Thick(24.dp),

    /** The translation, and nothing else. */
    Amber(12.dp),
    ;

    internal fun softness(dark: Boolean): Dp = if (dark) blur else clearBlur

    internal val pane: Pane
        @Composable get() = when (this) {
            Regular -> Palette.Glass
            Thick -> Palette.ThickGlass
            Amber -> Palette.AmberGlass
        }
}

val PanelShape = RoundedCornerShape(28.dp)

/** How far a panel stands off the screen's edges. */
val PanelInset = 12.dp

/** The one shape of anything that floats: top bar, player, translation, notice, sheet, alert. */
fun Modifier.panel(shape: RoundedCornerShape = PanelShape, style: GlassStyle = GlassStyle.Regular): Modifier = composed {
    val backdrop = LocalBackdrop.current
    val pane = style.pane
    val glass = if (backdrop != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Modifier.lens(backdrop, shape, style.softness(Palette.isDark), pane.tint, Palette.isDark)
    } else {
        Modifier.clip(shape).background(pane.fallback)
    }
    val lifted = if (Palette.isDark) Modifier else Modifier.shade(shape)
    lifted.then(glass).border(1.dp, rim(pane, Palette.isDark), shape)
}

/**
 * The soft shade clear glass throws on paper. Only outside the panel: an ordinary shadow
 * also lies under it, and would show through as a grey smudge.
 */
private fun Modifier.shade(shape: RoundedCornerShape): Modifier = drawWithCache {
    val radius = shape.topStart.toPx(size, this).coerceAtMost(size.minDimension / 2)
    val panel = Path().apply { addRoundRect(RoundRect(size.toRect(), CornerRadius(radius))) }
    val paint = Paint().apply {
        color = Color(0xFF2C2925).copy(alpha = 0.16f)
        asFrameworkPaint().maskFilter = BlurMaskFilter(ShadeBlur.toPx(), BlurMaskFilter.Blur.NORMAL)
    }
    onDrawBehind {
        clipPath(panel, ClipOp.Difference) {
            translate(0f, ShadeDrop.toPx()) {
                drawContext.canvas.drawRoundRect(0f, 0f, size.width, size.height, radius, radius, paint)
            }
        }
    }
}

private val ShadeBlur = 10.dp
private val ShadeDrop = 3.dp

/**
 * An even hairline, with a short stretch of light where it falls, at the top left. Clear
 * glass catches it again as it leaves, at the bottom right.
 */
private fun rim(pane: Pane, dark: Boolean): Brush = Brush.linearGradient(
    0f to pane.glint,
    0.22f to pane.edge,
    0.78f to pane.edge,
    1f to if (dark) pane.edge else pane.glint,
)

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun Modifier.lens(backdrop: Backdrop, shape: RoundedCornerShape, softness: Dp, tint: Color, dark: Boolean): Modifier = composed {
    var origin by remember { mutableStateOf(Offset.Zero) }
    onGloballyPositioned { origin = it.positionOnScreen() }
        .clip(shape)
        .drawWithCache {
            val shader = RuntimeShader(LENS).apply {
                setFloatUniform("size", size.width, size.height)
                setFloatUniform("radius", shape.topStart.toPx(size, this@drawWithCache).coerceAtMost(size.minDimension / 2))
                setFloatUniform("depth", (if (dark) LensDepth else ClearDepth).toPx())
                setFloatUniform("bend", (if (dark) LensBend else ClearBend).toPx())
                setFloatUniform("dark", if (dark) 1f else 0f)
            }
            val blur = softness.toPx()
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
                drawRect(tint)
            }
        }
}

/** How far in from the edge the glass is curved, and how far the page is pulled there. */
private val LensDepth = 18.dp
private val LensBend = 30.dp

/** By day the glass is clear, and has to be told by its rim: a wider curve that bends more. */
private val ClearDepth = 24.dp
private val ClearBend = 48.dp

/**
 * The curved rim of a slab of glass: flat in the middle, and toward the edge the page is
 * drawn from further and further inside.
 * What would drown the words on the glass is calmed: something bright behind dark glass, a
 * white cover say, is turned down, and something dark behind light glass is turned up.
 * The rounded-rectangle distance and the circular profile follow Kyant's
 * AndroidLiquidGlass (Apache 2.0, see assets/licenses).
 */
private const val LENS = """
uniform shader page;
uniform float2 size;
uniform float radius;
uniform float depth;
uniform float bend;
uniform float dark;

half4 calm(half4 c) {
    float luma = dot(c.rgb, half3(0.299, 0.587, 0.114));
    half3 lowered = c.rgb * mix(1.0, 0.45, smoothstep(0.25, 0.9, luma));
    half3 raised = mix(c.rgb, half3(1.0), 0.7 * (1.0 - smoothstep(0.1, 0.6, luma)));
    return half4(mix(raised, lowered, dark), c.a);
}

half4 main(float2 at) {
    float2 c = at - size * 0.5;
    float2 q = abs(c) - (size * 0.5 - radius);
    float inside = radius - length(max(q, 0.0)) - min(max(q.x, q.y), 0.0);
    if (inside >= depth) return calm(page.eval(at));
    float x = 1.0 - max(inside, 0.0) / depth;
    float2 corner = max(q, 0.0);
    float2 out_ = dot(corner, corner) > 0.0 ? normalize(corner) : (q.x > q.y ? float2(1.0, 0.0) : float2(0.0, 1.0));
    float2 pull = -sign(c) * out_ * (1.0 - sqrt(1.0 - x * x)) * bend;
    half4 seen = calm(page.eval(at + pull));
    // Clear glass is modelled at the rim: lit where it faces the light, shaded where it turns away.
    float facing = dot(sign(c) * out_, normalize(float2(-0.6, -0.8)));
    half3 lit = mix(seen.rgb, half3(1.0), 0.8 * x * x * max(facing, 0.0));
    lit *= 1.0 - 0.07 * x * x * x * max(-facing, 0.0) - 0.03 * x * x * x;
    return half4(mix(lit, seen.rgb, dark), seen.a);
}
"""
