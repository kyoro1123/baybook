package app.baybook.ui.library

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.baybook.domain.book.LETTERS
import app.baybook.ui.design.Bead
import app.baybook.ui.design.Haptic
import app.baybook.ui.design.PageInset
import app.baybook.ui.design.bead
import app.baybook.ui.design.rememberHaptics
import app.baybook.ui.theme.Palette
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first

/**
 * The letters down the right edge, in the margin beside the covers, always all of them so
 * that each keeps its place. The shelf goes to whichever is under the finger, which hides
 * it, so a drop with a large one in it comes out of the letter, and goes back into it.
 * Screen readers pass it by: they have the search, and the books themselves.
 */
@Composable
fun LetterBar(onLetter: (Int) -> Unit) {
    var touched by remember { mutableStateOf<Int?>(null) }
    // Where the drop comes from and what it says, also while it goes back after the finger is gone.
    var from by remember { mutableFloatStateOf(0f) }
    var last by remember { mutableIntStateOf(0) }
    var touches by remember { mutableIntStateOf(0) }
    val haptic = rememberHaptics()
    val go by rememberUpdatedState(onLetter)

    Box(Modifier.clearAndSetSemantics {}, contentAlignment = Alignment.TopEnd) {
        Column(
            Modifier
                .pointerInput(Unit) {
                    awaitEachGesture {
                        var change = awaitFirstDown()
                        touches++
                        while (change.pressed) {
                            change.consume()
                            val at = (change.position.y / size.height * LETTERS.length).toInt().coerceIn(LETTERS.indices)
                            if (at != touched) {
                                touched = at
                                last = at
                                from = size.height * (at + 0.5f) / LETTERS.length
                                haptic(Haptic.Pass)
                                go(at)
                            }
                            change = awaitPointerEvent().changes.firstOrNull { it.id == change.id } ?: break
                        }
                        touched = null
                    }
                }
                // Exactly the margin: any wider and it would take the taps meant for a book's ⋯.
                .width(PageInset),
        ) {
            val row = with(LocalDensity.current) { 18.sp.toDp() }
            LETTERS.forEachIndexed { i, letter ->
                // Closer together where they would not all fit, on a phone lying down; none is cut off.
                Box(Modifier.weight(1f, fill = false).height(row).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(
                        letter.toString(),
                        Modifier.wrapContentHeight(unbounded = true),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (i == touched) Palette.Accent else Palette.SecondaryLabel,
                    )
                }
            }
        }
        LetterDrop(LETTERS[last], shown = touched != null, at = from, touch = touches)
    }
}

/**
 * The letter in a drop of water, drawn out of the bar at [at]. It comes out with a little
 * bounce and is taken back in. Its neck slips from letter to letter, always pointing at the
 * chosen one, and the body trails behind.
 */
@Composable
private fun LetterDrop(letter: Char, shown: Boolean, at: Float, touch: Int) {
    val out = remember { Animatable(0f) }
    LaunchedEffect(shown) {
        if (shown) out.animateTo(1f, spring(0.55f, 420f)) else out.animateTo(0f, spring(1f, 700f))
    }
    val gone by remember { derivedStateOf { out.value < 0.01f } }
    val chosen by rememberUpdatedState(at)
    var neck by remember(touch) { mutableFloatStateOf(at) }
    var body by remember(touch) { mutableFloatStateOf(at) }
    LaunchedEffect(touch) {
        // A little nearer every frame. A spring begun again at each letter never gets going
        // under a quick finger, which passes one letter a frame.
        while (true) {
            snapshotFlow { neck != chosen || body != chosen }.first { it }
            var last = withFrameNanos { it }
            while (neck != chosen || body != chosen) withFrameNanos { now ->
                val seconds = (now - last) / 1e9f
                last = now
                neck = nearer(neck, chosen, seconds / 0.025f)
                body = nearer(body, chosen, seconds / 0.08f)
            }
        }
    }
    if (gone && !shown) return

    // From its root, at the right edge half way down.
    fun Density.middle() = Offset(
        Room.width.toPx() - (Reach * out.value).toPx(),
        Room.height.toPx() / 2 + (body - neck).coerceIn(-Trail.toPx(), Trail.toPx()) * out.value,
    )
    Box(
        Modifier
            .offset { IntOffset(-(PageInset + 4.dp).roundToPx(), (neck - Room.height.toPx() / 2).roundToInt()) }
            .size(Room)
            .bead {
                val grown = out.value.coerceAtLeast(0f)
                Bead(
                    middle(), (Body * grown).toPx(),
                    Offset(Room.width.toPx(), Room.height.toPx() / 2), (Neck * (grown * 4).coerceAtMost(1f)).toPx(),
                )
            },
    ) {
        Text(
            letter.toString(),
            Modifier.graphicsLayer {
                val middle = middle()
                translationX = middle.x - size.width / 2
                translationY = middle.y - size.height / 2
                scaleX = out.value
                scaleY = out.value
                alpha = out.value.coerceIn(0f, 1f)
            },
            style = MaterialTheme.typography.displaySmall,
        )
    }
}

/** Part of the way from here to [to], and all of it once there is under a pixel to go. */
private fun nearer(at: Float, to: Float, time: Float): Float =
    (to + (at - to) * exp(-time)).let { if (abs(it - to) < 0.5f) to else it }

private val Body = 28.dp
private val Neck = 4.dp

/** How far out the body hangs, and how far it may fall behind the finger. */
private val Reach = 52.dp
private val Trail = 24.dp
private val Room = DpSize(Reach + Body * 1.3f, (Body + Trail) * 2)
