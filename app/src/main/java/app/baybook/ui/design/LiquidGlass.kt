package app.baybook.ui.design

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.baybook.ui.theme.Palette
import kotlin.math.ceil

/*
 * Glass with no colour of its own: it softens the page behind it, draws its light and dark
 * together so that words on top can be read, and bends it at the rim. Both themes are the
 * same glass; only the page behind differs.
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

/** Which glass: how soft the page is behind it, and how much of it comes through. */
enum class GlassStyle(internal val blur: Dp, internal val clarity: Float) {
    /** Bars and the player: a few words, with the page showing through. */
    Regular(6.dp, 1f),

    /**
     * The player with a translation in it: it often lies over the very paragraph being read, the darkest text on
     * the page, whose letters must not show between its own. Still glass, not a plain card.
     */
    Soft(14.dp, 0.7f),

    /** Sheets, alerts and the chapter list: lists to read, so the page is only light and shade behind them. */
    Thick(24.dp, 0.4f),
}

val PanelShape = RoundedCornerShape(28.dp)

/** How far a panel stands off the screen's edges. */
val PanelInset = 12.dp

/** How far in from the edge of a page or a panel everything on it starts: words, covers, hairlines, glyphs. */
val PageInset = 20.dp

/** The one shape of anything that floats: top bar, player, translation, notice, sheet, alert. */
fun Modifier.panel(shape: RoundedCornerShape = PanelShape, style: GlassStyle = GlassStyle.Regular): Modifier = composed {
    val backdrop = LocalBackdrop.current
    val glass = if (backdrop != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        // A panel that opens onto more words softens as it grows, not in one frame.
        val blur by animateDpAsState(style.blur, tween(PANEL_MOTION_MS), label = "blur")
        val clarity by animateFloatAsState(style.clarity, tween(PANEL_MOTION_MS), label = "clarity")
        Modifier.lens(backdrop, shape, blur, clarity, Palette.Glass, Palette.Background).clip(shape)
    } else {
        Modifier.clip(shape).background(Palette.Glass)
    }
    glass.border(1.dp, rim(Palette.Label.copy(alpha = 0.10f)), shape)
}

/** An even hairline, lit where the light falls, at the top left, and faintly where it leaves. */
private fun rim(edge: Color): Brush = Brush.linearGradient(
    0f to Color.White.copy(alpha = 0.42f),
    0.22f to edge,
    0.78f to edge,
    1f to Color.White.copy(alpha = 0.22f),
)

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun Modifier.lens(backdrop: Backdrop, shape: RoundedCornerShape, blurred: Dp, clarity: Float, face: Color, ground: Color): Modifier = composed {
    var origin by remember { mutableStateOf(Offset.Zero) }
    // Compiled once: a panel changing size comes back through the cache below every frame.
    val shader = remember { RuntimeShader(LENS) }
    onGloballyPositioned { origin = it.positionOnScreen() }
        .drawWithCache {
            // Room around the panel for the shade it throws.
            val margin = ShadeReach.toPx()
            shader.apply {
                setFloatUniform("size", size.width, size.height)
                setFloatUniform("margin", margin)
                setFloatUniform("radius", shape.topStart.toPx(size, this@drawWithCache).coerceAtMost(size.minDimension / 2))
                setFloatUniform("depth", LensDepth.toPx().coerceAtMost(size.minDimension / 2))
                setFloatUniform("bend", LensBend.toPx())
                setFloatUniform("drop", ShadeDrop.toPx())
                setFloatUniform("clarity", clarity)
                setFloatUniform("face", face.red, face.green, face.blue)
                setFloatUniform("ground", ground.red, ground.green, ground.blue)
            }
            val blur = blurred.toPx()
            val page = obtainGraphicsLayer().apply {
                renderEffect = RenderEffect.createChainEffect(
                    RenderEffect.createRuntimeShaderEffect(shader, "page"),
                    RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP),
                ).asComposeRenderEffect()
            }
            val area = IntSize(ceil(size.width + 2 * margin).toInt(), ceil(size.height + 2 * margin).toInt())
            onDrawBehind {
                val offset = backdrop.origin - origin
                page.record(size = area) {
                    translate(offset.x + margin, offset.y + margin) { drawLayer(backdrop.layer) }
                }
                translate(-margin, -margin) { drawLayer(page) }
            }
        }
}

/** How far in from the edge the glass is curved, and how far the page is pulled there. */
private val LensDepth = 22.dp
private val LensBend = 40.dp

/** How far a panel's shade falls outside it; see [shadeRoom]. */
internal val ShadeReach = 16.dp
private val ShadeDrop = 3.dp

/**
 * The curved rim of a slab of glass: flat in the middle, and toward the edge the page is
 * drawn from further and further inside.
 *
 * `through` is the material. It measures how far what is behind differs from the empty page,
 * and lets that much through: brightness squeezed, the more the further off it is, so a white
 * cover behind dark glass or a black one behind light glass cannot drown the words; colour
 * kept nearly whole. Laying a tint over the page instead would only fog it.
 *
 * The shade is drawn here too, since it depends on the page: faint over empty paper, deeper
 * where something is behind. It lies only outside the panel, or it would show through.
 *
 * The rounded-rectangle distance and the circular profile follow Kyant's
 * AndroidLiquidGlass (Apache 2.0, see assets/licenses).
 */
private const val LENS = """
uniform shader page;
uniform float2 size;
uniform float margin;
uniform float radius;
uniform float depth;
uniform float bend;
uniform float drop;
uniform float clarity;
uniform float3 face;
uniform float3 ground;

float luma(float3 c) { return dot(c, float3(0.299, 0.587, 0.114)); }

float3 through(float3 c) {
    float light = luma(c) - luma(ground);
    float3 colour = c - ground - light;
    return clamp(face + clarity * (0.5 * light / (1.0 + 2.3 * abs(light)) + 0.6 * colour), 0.0, 1.0);
}

float within(float2 c) {
    float2 q = abs(c) - (size * 0.5 - radius);
    return radius - length(max(q, 0.0)) - min(max(q.x, q.y), 0.0);
}

float shade(float2 at, float2 c) {
    float away = clamp(1.0 + within(c - float2(0.0, drop)) / (margin - drop), 0.0, 1.0);
    // Looked for within the panel's own width: past the edge of the screen all is black.
    float busy = 0.0;
    for (int i = -2; i <= 2; i++) {
        float x = clamp(at.x + float(i) * margin, margin, margin + size.x);
        busy += abs(luma(page.eval(float2(x, at.y)).rgb) - luma(ground));
    }
    return away * away * mix(0.10, 0.20, smoothstep(0.0, 1.0, busy));
}

half4 main(float2 at) {
    float2 c = at - margin - size * 0.5;
    float inside = within(c);
    if (inside <= -0.5) return half4(0.0, 0.0, 0.0, shade(at, c));
    float x = 1.0 - clamp(inside / depth, 0.0, 1.0);
    float2 q = abs(c) - (size * 0.5 - radius);
    float2 corner = max(q, 0.0);
    float2 out_ = sign(c) * (dot(corner, corner) > 0.0 ? normalize(corner) : (q.x > q.y ? float2(1.0, 0.0) : float2(0.0, 1.0)));
    float3 seen = through(page.eval(at - out_ * (1.0 - sqrt(1.0 - x * x)) * bend).rgb);
    // Lit where the rim faces the light, a little darker where it turns away.
    float facing = dot(out_, normalize(float2(-0.6, -0.8)));
    seen = mix(seen, float3(1.0), 0.06 * x * x * max(facing, 0.0));
    seen *= 1.0 - 0.07 * x * x * x * max(-facing, 0.0);
    float cover = clamp(inside + 0.5, 0.0, 1.0);
    return half4(half3(seen * cover), cover + (1.0 - cover) * shade(at, c));
}
"""
