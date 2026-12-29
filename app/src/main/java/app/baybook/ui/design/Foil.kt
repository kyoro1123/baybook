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
import androidx.compose.runtime.getValue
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
 * A cover as a card in the hand: a finger on it tips the card and moves the light over it.
 * Still until touched. Every card is foil, and each star has one of its own
 * (FoilShaders.kt).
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

/**
 * [star]'s foil, or the plain one without a star, over whatever this draws, and only while
 * touched: a cover lying still is its own picture. Needs Android 13; below it the card only tips.
 */
fun Modifier.foil(state: FoilState, star: Star?): Modifier = composed {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return@composed this
    // Compiled when first touched: a shelf shows many covers, and most are never tipped.
    val shader by remember(star) { lazy(LazyThreadSafetyMode.NONE) { RuntimeShader(foilShader(star)) } }
    graphicsLayer {
        if (state.held == 0f) return@graphicsLayer
        shader.setFloatUniform("size", size.width, size.height)
        shader.setFloatUniform("light", state.light.x, state.light.y)
        shader.setFloatUniform("strength", state.held)
        renderEffect = RenderEffect.createRuntimeShaderEffect(shader, "card").asComposeRenderEffect()
    }
}

/** Degrees at the card's edge. */
private const val MAX_TILT = 14.3f

/** Behind the finger by this much, which takes the jitter out of it. */
private const val FOLLOW_MS = 90

private val RestingLight = Offset(0.3f, 0.2f)
