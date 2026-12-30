package app.baybook.ui.design

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import android.os.SystemClock
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.baybook.ui.theme.Palette
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.withTimeoutOrNull

/*
 * The drop of water a control's mark turns into under a finger. At rest every control on a
 * panel is flat; touched, its mark lifts off as clear glass, follows the finger, stretches
 * with speed and sinks back where it is let go. Apple makes the same one exception to "no
 * glass on glass": a slider's or a switch's own handle, for as long as it is held.
 *
 * It is drawn from the control's own pixels, so it costs nothing while nobody touches it.
 */

/** Before Android 13 there are no shaders, and the marks stay as they are. */
val DropsShown = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

/** Where a control's mark is, in whatever unit the control counts in, and how fast it goes. */
@Stable
class Mark(at: Float) {
    var at by mutableFloatStateOf(at)
        internal set
    var speed by mutableFloatStateOf(0f)
        internal set
}

/**
 * A mark that is under [finger] while there is one, and otherwise springs to [target]. Under
 * the finger there is no spring at all, or the drop would trail behind it. A new [key] starts
 * afresh, at the target.
 */
@Composable
fun rememberMark(target: Float, finger: () -> Float?, key: Any? = null, home: SpringSpec<Float> = spring(stiffness = 600f)): Mark {
    val mark = remember(key) { Mark(target) }
    val at by rememberUpdatedState(finger)
    val held by remember { derivedStateOf { at() != null } }
    LaunchedEffect(mark, held, target.takeUnless { held }) {
        if (held) {
            // It may be taken hold of from a little way off: that gap closes in a few frames.
            var gap = mark.at - (at() ?: mark.at)
            var last = withFrameNanos { it }
            while (true) withFrameNanos { now ->
                val seconds = ((now - last) / 1e9f).coerceAtLeast(0.001f)
                last = now
                gap *= exp(-seconds / 0.035f)
                val next = (at() ?: return@withFrameNanos) + gap
                mark.speed += ((next - mark.at) / seconds - mark.speed) * 0.25f
                mark.at = next
            }
        } else {
            animate(mark.at, target, mark.speed, home) { value, speed ->
                mark.at = value
                mark.speed = speed
            }
        }
    }
    return mark
}

/**
 * The drops, with the springs and the curve iOS gives each, all by the drop's height. A
 * slider's handle bobs a little and sinks slowly; what marks a choice comes up steadily and is
 * curved only at its very edge, so that the word in it stays a word.
 */
enum class Drop(
    internal val up: SpringSpec<Float>,
    internal val down: SpringSpec<Float>,
    internal val depth: Float,
    internal val bend: Float,
    /** How large it is as it starts to lift: as large as what it lifts from. */
    internal val rest: Float,
    /** How large what is under it looks through it. */
    internal val zoom: Float = 1.16f,
) {
    Handle(spring(0.625f, 541f), spring(0.7f, 158f), depth = 0.18f, bend = 0.30f, rest = 0.45f),
    /**
     * A switch's: a slider's handle, from a knob that is large already. The track looks smaller
     * through it, with clear glass all round; larger, it filled the drop with its one colour.
     */
    Knob(spring(0.625f, 541f), spring(0.7f, 158f), depth = 0.18f, bend = 0.30f, rest = 0.64f, zoom = 0.75f),
    Choice(spring(1f, 632f), spring(1f, 632f), depth = 0.10f, bend = 0.15f, rest = 0.82f),
}

/** 0 flat, 1 a whole drop. Up for a moment at least, or a quick tap would show nothing. */
@Composable
fun rememberLift(drop: Drop, lifted: Boolean): Animatable<Float, AnimationVector1D> {
    val lift = remember { Animatable(0f) }
    var since by remember { mutableLongStateOf(0L) }
    LaunchedEffect(lifted) {
        if (lifted) {
            since = SystemClock.uptimeMillis()
            lift.animateTo(1f, drop.up)
        } else if (lift.value > 0f || since > 0L) {
            withTimeoutOrNull(since + SHORTEST_MS - SystemClock.uptimeMillis()) {
                lift.animateTo(1f, drop.up)
                awaitCancellation()
            }
            lift.animateTo(0f, drop.down)
        }
    }
    return lift
}

private const val SHORTEST_MS = 220L

/** `at` kept to `range`, but for a little give past either end: less and less, never `most`. */
fun elastic(at: Float, range: ClosedFloatingPointRange<Float>, most: Float): Float {
    val held = at.coerceIn(range)
    val past = at - held
    return held + most * past / (abs(past) + most)
}

/**
 * Draws a drop of [size] over what this draws, round [centre], once [lift] leaves 0.
 * [speed] is in pixels a second. All three are read while drawing: nothing is laid out again.
 */
fun Modifier.droplet(drop: Drop, size: DpSize, lift: () -> Float, centre: () -> Offset, speed: () -> Float): Modifier =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) lensDrop(drop, size, lift, centre, speed) else this

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun Modifier.lensDrop(drop: Drop, whole: DpSize, lift: () -> Float, centre: () -> Offset, speed: () -> Float): Modifier = composed {
    // Compiled when first held.
    val shader by remember { lazy(LazyThreadSafetyMode.NONE) { RuntimeShader(DROP) } }
    val layer = rememberGraphicsLayer()
    val day = Palette.Background.luminance()
    drawWithContent {
        val up = lift()
        if (up < 0.01f) return@drawWithContent drawContent()
        // Room round the control: the drop and its shade are taller than it is.
        val margin = DropRoom.toPx()
        // By its height, whatever its width: a wide drop would otherwise grow out of the panel.
        val height = whole.height.toPx()
        val stretch = (abs(speed()) / 2200.dp.toPx()).coerceAtMost(0.3f)
        val grown = drop.rest + (1f - drop.rest) * up
        val at = centre()
        shader.setFloatUniform("centre", at.x + margin, at.y + margin)
        shader.setFloatUniform(
            "half_",
            whole.width.toPx() / 2 * grown + height / 2 * stretch,
            height / 2 * grown * (1 - stretch * 0.5f),
        )
        shader.setFloatUniform("lift", up.coerceIn(0f, 1f))
        shader.setFloatUniform("curve", drop.depth * height, drop.bend * height)
        shader.setFloatUniform("zoom", drop.zoom)
        shader.setFloatUniform("dp", density)
        shader.setFloatUniform("day", day)
        layer.record(size = IntSize(ceil(size.width + 2 * margin).toInt(), ceil(size.height + 2 * margin).toInt())) {
            translate(margin, margin) { this@drawWithContent.drawContent() }
        }
        // Made anew for each frame: an effect keeps the uniforms it was made with.
        layer.renderEffect = RenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect()
        translate(-margin, -margin) { drawLayer(layer) }
    }
}

/** Round the control on every side, for what of the drop and its shade reaches past it. */
private val DropRoom = 28.dp

/**
 * The content is transparent but for its words and lines; the panel shows between them. So
 * light and shade are laid over in white and black, and what the drop shows is the control
 * itself, a little larger or smaller, bent at the rim.
 */
private const val DROP = """
uniform shader content;
uniform float2 centre;
uniform float2 half_;
uniform float lift;
uniform float2 curve;
uniform float zoom;
uniform float dp;
uniform float day;
$SHAPE
half4 main(float2 at) {
    float2 c = at - centre;
    float r = min(half_.x, half_.y);
    float inside = within(c, half_, r);
    float4 own = float4(content.eval(at));
    float near = clamp(1.0 + within(c - float2(0.0, 5.0 * dp), half_, r) / (11.0 * dp), 0.0, 1.0);
    float shade = lift * near * near * mix(0.45, 0.22, day);
    own += float4(0.0, 0.0, 0.0, shade) * (1.0 - own.a);
    if (inside <= -0.5) return half4(own);

    float x = 1.0 - clamp(inside / curve.x, 0.0, 1.0);
    float2 n = outward(c, half_, r);
    float4 seen = float4(content.eval(centre + c / zoom - n * (1.0 - sqrt(1.0 - x * x)) * curve.y));
    seen = rim(seen, inside / dp, dot(n, LIGHT), day);
    return half4(mix(own, seen, clamp(inside + 0.5, 0.0, 1.0) * min(1.0, lift * 1.6)));
}
"""
