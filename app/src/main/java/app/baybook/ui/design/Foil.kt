package app.baybook.ui.design

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/*
 * A cover as a holographic card: a finger on it tips the card and moves the light over the
 * foil. Still until touched, and only where a book is looked at on its own.
 *
 * Ported from pokemon-cards-css by Simon Goellner (@simeydotme), GPL-3.0,
 * https://github.com/simeydotme/pokemon-cards-css: the "regular holo" layers and the tilt.
 */

/** Where the light falls on a card, as fractions of its size, and how far it is picked up. */
class FoilState internal constructor(private val scope: CoroutineScope) {
    private val lightAt = Animatable(RestingLight, Offset.VectorConverter)
    private val heldBy = Animatable(0f)

    internal val light: Offset get() = lightAt.value
    internal val held: Float get() = heldBy.value

    internal fun touch(at: Offset) {
        scope.launch { lightAt.animateTo(at, tween(FOLLOW_MS)) }
        if (heldBy.targetValue != 1f) scope.launch { heldBy.animateTo(1f, tween(MOTION_MS)) }
    }

    internal fun release() {
        scope.launch { lightAt.animateTo(RestingLight, tween(AMBIENT_MOTION_MS)) }
        scope.launch { heldBy.animateTo(0f, tween(AMBIENT_MOTION_MS)) }
    }
}

@Composable
fun rememberFoilState(): FoilState {
    val scope = rememberCoroutineScope()
    return remember(scope) { FoilState(scope) }
}

/** Tips the card toward the finger. Goes outside the card's shadow, so that tips with it. */
fun Modifier.tilt(state: FoilState): Modifier = pointerInput(state) {
    fun fraction(at: Offset) = Offset((at.x / size.width).coerceIn(0f, 1f), (at.y / size.height).coerceIn(0f, 1f))
    awaitEachGesture {
        val down = awaitFirstDown()
        // Taken from the first touch on, or the sheet the card lies on would slide away.
        down.consume()
        state.touch(fraction(down.position))
        try {
            do {
                val finger = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                finger.consume()
                state.touch(fraction(finger.position))
            } while (finger.pressed)
        } finally {
            state.release()
        }
    }
}.graphicsLayer {
    rotationY = -(state.light.x - 0.5f) * MAX_TILT * 2 * state.held
    rotationX = (state.light.y - 0.5f) * MAX_TILT * 2 * state.held
    cameraDistance = 14f
}

/** The foil over whatever this draws. Needs Android 13; below it the card only tips. */
fun Modifier.foil(state: FoilState): Modifier = composed {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return@composed this
    val shader = remember { RuntimeShader(FOIL) }
    graphicsLayer {
        shader.setFloatUniform("size", size.width, size.height)
        shader.setFloatUniform("light", state.light.x, state.light.y)
        shader.setFloatUniform("strength", RESTING_STRENGTH + (1f - RESTING_STRENGTH) * state.held)
        renderEffect = RenderEffect.createRuntimeShaderEffect(shader, "card").asComposeRenderEffect()
    }
}

/** Degrees at the card's edge. */
private const val MAX_TILT = 14.3f

/** Behind the finger by this much, which takes the jitter out of it. */
private const val FOLLOW_MS = 90

private const val RESTING_STRENGTH = 0.4f
private val RestingLight = Offset(0.3f, 0.2f)

/**
 * Three things over the cover: broad diagonal bands of colour, bars of foil that slide
 * against each other as the light moves, and a pool of light under the finger that decides
 * where the first two are seen. They burn into the cover (colour dodge), so its darks stay
 * dark and the picture still reads; then a soft glare on top.
 */
private const val FOIL = """
uniform shader card;
uniform float2 size;
uniform float2 light;
uniform float strength;

float luma(float3 c) { return dot(c, float3(0.299, 0.587, 0.114)); }
float3 contrast(float3 c, float by) { return clamp((c - 0.5) * by + 0.5, 0.0, 1.0); }
float3 screen(float3 a, float3 b) { return a + b - a * b; }
float3 overlay(float3 under, float3 over) {
    return mix(2.0 * under * over, 1.0 - 2.0 * (1.0 - under) * (1.0 - over), step(0.5, under));
}

float3 hue(float i) {
    i = mod(i, 5.0);
    if (i < 0.5) return float3(0.79, 0.16, 0.95);
    if (i < 1.5) return float3(0.05, 0.74, 0.91);
    if (i < 2.5) return float3(0.13, 0.91, 0.52);
    if (i < 3.5) return float3(0.93, 0.87, 0.06);
    return float3(0.97, 0.05, 0.21);
}

float3 rainbow(float2 at, float2 shift) {
    float2 whole = 4.0 * size;
    float2 p = at + 3.0 * size * ((0.5 - shift) * float2(2.6, 3.5) + 0.5) - 0.5 * whole;
    float2 along = float2(0.940, 0.342);
    float t = 14.0 * (0.5 + dot(p, along) / dot(whole, along));
    return mix(hue(floor(t)), hue(floor(t) + 1.0), fract(t));
}

// Two bright lines and a gap, over and over; "every" is the repeat in card widths.
float bars(float x, float every) {
    float t = mod(x, every) / 2.0;
    float first = smoothstep(0.0, 0.03, t) * (1.0 - smoothstep(0.03, 0.045, t));
    float second = smoothstep(0.045, 0.06, t) * (1.0 - smoothstep(0.06, 0.09, t));
    return 0.7 * (first + second);
}

half4 main(float2 at) {
    half4 cover = card.eval(at);
    float2 uv = at / size;
    float2 shift = float2(mix(0.37, 0.63, light.x), mix(0.33, 0.67, light.y));

    float3 colour = rainbow(at, shift);
    float a = bars(uv.x + (0.5 - shift.x) * 1.65 + 0.5 + shift.y * 0.5, 0.72);
    float b = bars(uv.x + (shift.x - 0.5) * 0.9 + 0.5 - shift.y * 0.75 + 2.0, 0.48);
    float3 foil = contrast(1.15 * screen(float3(a), float3(b)), 1.1);
    // Hard light: the bars let the colour through, between them it goes dark.
    float3 shine = overlay(foil, colour);

    float2 corner = max(light, 1.0 - light) * size;
    float away = distance(at, light * size) / length(corner);
    float pool = 1.0 - smoothstep(0.0, 0.9, away);
    shine = clamp(shine * pool * 1.3 + 0.18 * pool * pool, 0.0, 0.92);
    // A pale cover has no room to get brighter: there the foil dyes it instead, or the
    // whole of it, title and all, goes white.
    float pale = luma(cover.rgb);
    float3 lit = min(cover.rgb / (1.0 - shine * (1.0 - 0.8 * pale)), 1.0);
    lit *= mix(float3(1.0), 0.5 + 0.6 * colour, pale * pool * (0.35 + 0.65 * foil.r));

    float3 glare = mix(float3(0.78 - 0.2 * pale), float3(0.32), smoothstep(0.05, 1.0, away));
    lit = mix(lit, overlay(lit, glare), 0.6);
    return half4(half3(mix(float3(cover.rgb), lit, strength)), cover.a);
}
"""
