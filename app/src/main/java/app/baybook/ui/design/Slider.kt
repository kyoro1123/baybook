package app.baybook.ui.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import app.baybook.R
import app.baybook.ui.theme.Palette
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * A line with a handle on it, [middle] down from its top: flat until held, then the handle is a
 * drop. The gestures are the caller's: how far through a chapter one is, and how large its
 * words are, are not taken hold of alike.
 */
@Composable
fun SliderTrack(mark: Mark, lift: Animatable<Float, AnimationVector1D>, middle: Dp, modifier: Modifier = Modifier) {
    val (trackColor, doneColor, knobColor) = Triple(Palette.SecondaryFill, Palette.SecondaryLabel, Palette.Label)
    BoxWithConstraints(modifier) {
        val edge = with(LocalDensity.current) { TrackInset.toPx() }
        val track = constraints.maxWidth - 2 * edge
        val high = with(LocalDensity.current) { middle.toPx() }
        // The knob stops where its own edge meets the line's end. Held, it keeps in by as much
        // as the ends can be pulled: the drop is wide, and the panel would cut it off.
        val (resting, room) = with(LocalDensity.current) { 3.5.dp.toPx() to TrackGive.toPx() }
        fun knobAt(): Offset {
            val within = resting + (room - resting) * lift.value.coerceIn(0f, 1f)
            return Offset(edge + within + (track - 2 * within) * mark.at, high)
        }
        Canvas(
            Modifier
                .fillMaxSize()
                .droplet(
                    Drop.Handle,
                    HandleDrop,
                    lift = { lift.value },
                    centre = ::knobAt,
                    speed = { mark.speed * track },
                ),
        ) {
            val up = lift.value.coerceIn(0f, 1f)
            val thick = (3.dp + 3.dp * up).toPx()
            val knob = knobAt()
            // Pulled past an end, the line is drawn out with the knob.
            val first = Offset(edge + track * minOf(mark.at, 0f), high)
            val last = Offset(edge + track * maxOf(mark.at, 1f), high)
            drawLine(trackColor, first, last, thick, StrokeCap.Round)
            if (mark.at > 0f) drawLine(doneColor, first, knob, thick, StrokeCap.Round)
            // The knob becomes the drop; where there are none, it only grows.
            if (DropsShown) drawCircle(knobColor, 5.dp.toPx(), knob, alpha = (1f - up * 1.5f).coerceAtLeast(0f))
            else drawCircle(knobColor, (5.dp + 3.dp * up).toPx(), knob)
        }
    }
}

/** The line's round end, 1.5dp past where it is drawn from, is in line with the words above. */
val TrackInset = 9.5.dp

/** How far the line can be pulled past either end. */
val TrackGive = 8.dp

/** The handle's drop: at either end of the player's bar it just reaches the panel's edge. */
private val HandleDrop = DpSize(40.dp, 29.dp)

/**
 * The size of the words, by eye: dragged, or sent to where it is touched, with the page behind
 * following at every step. The small letter and the large one are also buttons for a single
 * step, since a finger cannot be trusted to stop on one of sixteen.
 */
@Composable
fun SizeSlider(size: Int, sizes: IntRange, onSize: (Int) -> Unit, label: String) {
    val haptic = rememberHaptics()
    val now by rememberUpdatedState(size)
    val change by rememberUpdatedState(onSize)
    val steps = sizes.last - sizes.first
    fun go(to: Int) {
        if (to == now || to !in sizes) return
        haptic(Haptic.Tick)
        change(to)
    }
    // 0 is the smallest, 1 the largest.
    var finger by remember { mutableStateOf<Float?>(null) }
    var pressed by remember { mutableStateOf(false) }
    val mark = rememberMark((size - sizes.first).toFloat() / steps, { finger })
    val lift = rememberLift(Drop.Handle, pressed || finger != null)

    Row(Modifier.fillMaxWidth().height(44.dp).padding(horizontal = PageInset), verticalAlignment = Alignment.CenterVertically) {
        val letter = MaterialTheme.typography
        // The large one is wider: with this the line is as far from the one as from the other.
        Letter(30.dp, letter.bodyMedium, stringResource(R.string.decrease), size > sizes.first, Alignment.CenterStart) { go(now - 1) }
        SliderTrack(
            mark, lift, middle = 22.dp,
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .semantics {
                    contentDescription = label
                    progressBarRangeInfo = ProgressBarRangeInfo(size.toFloat(), sizes.first.toFloat()..sizes.last.toFloat(), steps - 1)
                    setProgress { go(it.roundToInt()); true }
                }
                .pointerInput(sizes) {
                    val edge = TrackInset.toPx()
                    val track = this.size.width - 2 * edge
                    // Where on the handle the finger is; taken hold of beside it, it comes over.
                    var hold = 0f
                    var sent = now
                    detectHorizontalDragGestures(
                        onDragStart = {
                            val at = (it.x - edge) / track
                            hold = (at - mark.at).takeIf { off -> abs(off) * track <= 24.dp.toPx() } ?: 0f
                            sent = now
                            finger = at - hold
                        },
                        onDragEnd = { finger = null },
                        onDragCancel = { finger = null },
                    ) { moved, _ ->
                        val at = (moved.position.x - edge) / track - hold
                        finger = elastic(at, 0f..1f, TrackGive.toPx() / track)
                        val to = sizes.first + (at.coerceIn(0f, 1f) * steps).roundToInt()
                        // Not against [now], which comes back by way of the disk.
                        if (to != sent) {
                            sent = to
                            haptic(Haptic.Tick)
                            change(to)
                        }
                    }
                }
                .pointerInput(sizes) {
                    val edge = TrackInset.toPx()
                    detectTapGestures(
                        onPress = {
                            pressed = true
                            tryAwaitRelease()
                            pressed = false
                        },
                        onTap = { go(sizes.first + (((it.x - edge) / (this.size.width - 2 * edge)).coerceIn(0f, 1f) * steps).roundToInt()) },
                    )
                },
        )
        Letter(34.dp, letter.headlineSmall, stringResource(R.string.increase), size < sizes.last, Alignment.CenterEnd) { go(now + 1) }
    }
}

/** An A as small, or as large, as its end of the line makes the words. */
@Composable
private fun Letter(width: Dp, style: TextStyle, label: String, enabled: Boolean, at: Alignment, onClick: () -> Unit) {
    Box(
        Modifier
            .width(width)
            .fillMaxHeight()
            .pressable(enabled = enabled, label = label, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = at,
    ) {
        Text("A", style = style.copy(fontWeight = FontWeight.Medium), color = if (enabled) Palette.Label else Palette.TertiaryLabel)
    }
}
