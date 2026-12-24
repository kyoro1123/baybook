package app.baybook.ui.design

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import app.baybook.domain.model.Star
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/*
 * A starred book's cover as a holographic card: a finger on it tips the card and moves the
 * light over the foil. Still until touched. Each star has a foil of its own.
 *
 * After pokemon-cards-css by Simon Goellner (@simeydotme), GPL-3.0,
 * https://github.com/simeydotme/pokemon-cards-css: the tilt, how a foil burns into the
 * picture, and the patterns, which are drawn here by arithmetic instead of from images.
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

/**
 * Tips the card toward the finger. Goes outside the card's shadow, so that tips with it.
 *
 * On the shelf a finger does three things and none may get in another's way: a tap opens
 * the book, moving up or down scrolls, and moving sideways, which does nothing else there,
 * plays with the card. With [grab] the card has the finger to itself from the first touch.
 */
fun Modifier.tilt(state: FoilState, grab: Boolean): Modifier = pointerInput(state, grab) {
    fun fraction(at: Offset) = Offset((at.x / size.width).coerceIn(0f, 1f), (at.y / size.height).coerceIn(0f, 1f))
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val start = if (grab) down else awaitHorizontalTouchSlopOrCancellation(down.id) { move, _ -> move.consume() }
        if (start == null) return@awaitEachGesture
        // Taken, so that the sheet or shelf under the card does not move with it.
        start.consume()
        state.touch(fraction(start.position))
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

/** [star]'s foil over whatever this draws. Needs Android 13; below it the card only tips. */
fun Modifier.foil(state: FoilState, star: Star): Modifier = composed {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return@composed this
    val shader = remember(star) { RuntimeShader(FOIL_TOOLS + pattern(star) + FOIL) }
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

private const val FOIL_TOOLS = """
uniform shader card;
uniform float2 size;
uniform float2 light;
uniform float strength;

float luma(float3 c) { return dot(c, float3(0.299, 0.587, 0.114)); }
float3 overlay(float3 under, float3 over) {
    return mix(2.0 * under * over, 1.0 - 2.0 * (1.0 - under) * (1.0 - over), step(0.5, under));
}
float wave(float x) { return 0.5 + 0.5 * sin(6.2832 * x); }
float rand(float2 p) {
    p = fract(p * float2(0.1031, 0.1030));
    p += dot(p, p.yx + 33.33);
    return fract((p.x + p.y) * p.x * 7.13);
}
"""

/**
 * What tells one foil from another: `foil(p, l)`, its colour and, in alpha, how much of it
 * there is at a point. `p` counts in card widths from the top left; `l` is where the light
 * is, from the middle, -0.5 to 0.5. Colour alone would not do: on a red cover a red and a
 * pink foil look alike, so every one has a figure of its own too.
 */
private fun pattern(star: Star): String = when (star) {
    // Slashes of polished metal in two layers that cross as the light moves ("V full art").
    Star.RED -> """
float slash(float x) {
    float t = fract(x);
    return smoothstep(0.0, 0.32, t) * (1.0 - smoothstep(0.42, 0.8, t));
}
float4 foil(float2 p, float2 l) {
    float d = 0.73 * p.x + 0.68 * p.y;
    float a = slash(2.8 * d - 1.6 * l.x - 0.6 * l.y);
    float b = slash(4.3 * d + 1.1 * l.x + 0.8 * l.y);
    float3 c = mix(float3(1.0, 0.10, 0.10), float3(1.0, 0.52, 0.10), wave(0.7 * p.y - 0.9 * l.y));
    return float4(c, 0.85 * (a + b - 2.0 * a * b));
}
"""
    // Gold leaf with fine glitter, every grain catching the light at its own angle ("secret rare").
    Star.GOLD -> """
float grain(float2 p, float2 l, float many) {
    float2 cell = floor(p * many);
    float turn = rand(cell) + dot(l, float2(rand(cell + 17.0), rand(cell + 41.0)) * 3.0 - 1.0);
    float2 at = float2(rand(cell + 5.0), rand(cell + 23.0)) * 0.4 + 0.3;
    float dot_ = 1.0 - smoothstep(0.12, 0.42, distance(fract(p * many), at));
    return dot_ * pow(wave(turn), 6.0);
}
float4 foil(float2 p, float2 l) {
    float sheen = wave(0.45 * (p.x + p.y) - 0.8 * (l.x + l.y));
    float glitter = max(grain(p, l, 46.0), grain(p + 3.7, l, 74.0));
    float3 c = mix(float3(0.95, 0.60, 0.08), float3(1.0, 0.88, 0.40), sheen);
    return float4(mix(c, float3(1.0, 0.97, 0.80), glitter), 0.28 + 0.20 * sheen + 0.52 * glitter);
}
"""
    // Curtains of light that bend and slide ("V max").
    Star.GREEN -> """
float4 foil(float2 p, float2 l) {
    float bend = 0.16 * sin(5.0 * p.x + 5.0 * l.x) + 0.07 * sin(11.0 * p.x - 4.0 * l.y + 1.3);
    float y = p.y + bend + 0.25 * p.x;
    float a = pow(wave(2.6 * y - 1.4 * l.y), 3.0);
    float b = pow(wave(4.1 * y + 1.7 * l.x + 0.3), 5.0);
    float3 c = mix(float3(0.10, 0.95, 0.38), float3(0.05, 0.80, 0.78), wave(0.8 * p.x + y + l.x));
    return float4(c, 0.80 * max(a, 0.8 * b));
}
"""
    // Points and discs in three depths, each changing at its own pace ("cosmos").
    Star.BLUE -> """
float4 discs(float2 p, float2 l, float many, float pace) {
    float2 cell = floor(p * many);
    float2 at = float2(rand(cell + 5.0), rand(cell + 23.0)) * 0.4 + 0.3;
    float r = mix(0.08, 0.30, pow(rand(cell + 61.0), 2.0));
    float d = distance(fract(p * many), at);
    float disc = 1.0 - smoothstep(r * 0.75, r, d);
    float halo = 0.35 * (1.0 - smoothstep(r, r + 0.14, d));
    float turn = rand(cell) + pace * (l.x + 0.7 * l.y);
    float3 c = mix(float3(0.08, 0.35, 1.0), float3(0.15, 0.90, 1.0), wave(turn));
    c = mix(c, float3(0.60, 0.35, 1.0), 0.6 * pow(wave(turn + 0.4), 4.0));
    return float4(c, max(disc, halo) * mix(0.25, 1.0, wave(1.3 * turn)));
}
float4 foil(float2 p, float2 l) {
    float4 far = discs(p, l, 17.0, 1.0);
    float4 mid = discs(p + 1.7, l, 9.0, 1.7);
    float4 near = discs(p + 4.1, l, 4.5, 2.4);
    float4 most = far.a > mid.a ? far : mid;
    most = near.a > most.a ? near : most;
    return float4(most.rgb, 0.22 + 0.70 * most.a);
}
"""
    // Two sets of steps crossing into cut gems, each facet flashing in its turn ("radiant").
    Star.PURPLE -> """
float4 foil(float2 p, float2 l) {
    float2 q = float2(p.x + p.y, p.x - p.y) * 4.6 + 0.5 * l;
    float2 cell = floor(q);
    float2 edge = 1.0 - 2.0 * abs(fract(q) - 0.5);
    float steps = floor(5.0 * min(edge.x, edge.y) + 0.35) / 5.0;
    float turn = rand(cell + 9.0) + 1.5 * l.x + 1.1 * l.y;
    float2 side = fract(q) - 0.5;
    float facet = wave(turn + 0.25 * step(abs(side.x), abs(side.y)) + 0.12 * steps);
    float3 c = mix(float3(0.45, 0.15, 1.0), float3(0.85, 0.45, 1.0), wave(turn + 0.3));
    return float4(c, (0.15 + 0.75 * facet) * (0.35 + 0.65 * steps));
}
"""
    // No figure at all: the slow, soft colours of oil on water ("trainer gallery").
    Star.PINK -> """
float4 foil(float2 p, float2 l) {
    float2 q = p + 0.22 * float2(sin(3.1 * p.y + 3.0 * l.x), sin(2.7 * p.x - 3.0 * l.y));
    q += 0.12 * float2(sin(6.3 * q.y + 1.0), sin(5.7 * q.x + 2.0));
    float film = q.x + 0.8 * q.y + 0.9 * l.x + 0.7 * l.y;
    float3 c = mix(float3(1.0, 0.25, 0.60), float3(1.0, 0.62, 0.50), wave(film));
    c = mix(c, float3(0.70, 0.50, 1.0), 0.65 * pow(wave(1.4 * film + 0.35), 2.0));
    return float4(c, 0.42 + 0.30 * wave(1.9 * film + 0.2));
}
"""
    // Bars that slide against each other over broad diagonal bands of colour ("regular holo").
    Star.RAINBOW -> """
float3 hue(float i) {
    i = mod(i, 5.0);
    if (i < 0.5) return float3(0.79, 0.16, 0.95);
    if (i < 1.5) return float3(0.05, 0.74, 0.91);
    if (i < 2.5) return float3(0.13, 0.91, 0.52);
    if (i < 3.5) return float3(0.93, 0.87, 0.06);
    return float3(0.97, 0.05, 0.21);
}
// Two bright lines and a gap, over and over; "every" is the repeat in card widths.
float bars(float x, float every) {
    float t = mod(x, every) / 2.0;
    float first = smoothstep(0.0, 0.03, t) * (1.0 - smoothstep(0.03, 0.045, t));
    float second = smoothstep(0.045, 0.06, t) * (1.0 - smoothstep(0.06, 0.09, t));
    return 0.7 * (first + second);
}
float4 foil(float2 p, float2 l) {
    float2 along = float2(0.940, 0.342);
    float2 whole = float2(1.0, size.y / size.x);
    float t = 7.0 + 3.5 * dot(p - whole * (0.5 + l * float2(2.03, 3.57)), along) / dot(whole, along);
    float a = bars(p.x - 0.43 * l.x + 0.17 * l.y + 0.75, 0.72);
    float b = bars(p.x + 0.23 * l.x - 0.26 * l.y + 2.13, 0.48);
    return float4(mix(hue(floor(t)), hue(floor(t) + 1.0), fract(t)), clamp(1.26 * (a + b - a * b) - 0.05, 0.0, 1.0));
}
"""
}

/**
 * The foil on the cover, and a pool of light under the finger that decides where it is
 * seen. It burns in (colour dodge), so the cover's darks stay dark and the picture still
 * reads; then a soft glare on top.
 */
private const val FOIL = """
half4 main(float2 at) {
    half4 cover = card.eval(at);
    float4 f = foil(at / size.x, light - 0.5);

    float2 corner = max(light, 1.0 - light) * size;
    float away = distance(at, light * size) / length(corner);
    float pool = 1.0 - smoothstep(0.0, 0.9, away);
    // Hard light: where there is foil its colour shows, between it goes dark.
    float3 shine = overlay(float3(f.a), f.rgb);
    shine = clamp(shine * pool * 1.3 + 0.18 * pool * pool, 0.0, 0.92);

    // A pale cover has no room to get brighter: there the foil dyes it instead, or the
    // whole of it, title and all, goes white.
    float pale = luma(cover.rgb);
    float3 lit = min(cover.rgb / (1.0 - shine * (1.0 - 0.8 * pale)), 1.0);
    lit *= mix(float3(1.0), 0.5 + 0.6 * f.rgb, pale * pool * (0.35 + 0.65 * f.a));

    float3 glare = mix(float3(0.78 - 0.2 * pale), float3(0.32), smoothstep(0.05, 1.0, away));
    lit = mix(lit, overlay(lit, glare), 0.6);
    return half4(half3(mix(float3(cover.rgb), lit, strength)), cover.a);
}
"""
