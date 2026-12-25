package app.baybook.ui.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.baybook.domain.book.LETTERS
import app.baybook.ui.design.Haptic
import app.baybook.ui.design.MOTION_MS
import app.baybook.ui.design.PageInset
import app.baybook.ui.design.ShadeReach
import app.baybook.ui.design.panel
import app.baybook.ui.design.rememberHaptics
import app.baybook.ui.design.shadeRoom
import app.baybook.ui.theme.Palette

/**
 * The letters down the right edge, in the margin beside the covers, always all of them so
 * that each keeps its place. The shelf goes to whichever is under the finger, which hides
 * it, so a large one stands to its left.
 * Screen readers pass it by: they have the search, and the books themselves.
 */
@Composable
fun LetterBar(onLetter: (Int) -> Unit) {
    var touched by remember { mutableStateOf<Int?>(null) }
    // Where the large letter stands, also while it fades after the finger is gone.
    var last by remember { mutableIntStateOf(0) }
    var height by remember { mutableIntStateOf(0) }
    val haptic = rememberHaptics()
    val go by rememberUpdatedState(onLetter)

    Box(Modifier.clearAndSetSemantics {}, contentAlignment = Alignment.TopEnd) {
        Column(
            Modifier
                .onSizeChanged { height = it.height }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        var change = awaitFirstDown()
                        while (change.pressed) {
                            change.consume()
                            val at = (change.position.y / size.height * LETTERS.length).toInt().coerceIn(LETTERS.indices)
                            if (at != touched) {
                                touched = at
                                last = at
                                haptic(Haptic.Tick)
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
        AnimatedVisibility(
            touched != null,
            Modifier
                .offset {
                    val centre = height * (last + 0.5f) / LETTERS.length
                    IntOffset(-(PageInset + 28.dp).roundToPx(), (centre - 28.dp.toPx()).toInt())
                }
                .shadeRoom(),
            enter = fadeIn(tween(MOTION_MS)),
            exit = fadeOut(tween(MOTION_MS)),
        ) {
            Box(Modifier.padding(ShadeReach).size(56.dp).panel(CircleShape), contentAlignment = Alignment.Center) {
                Text(LETTERS[last].toString(), style = MaterialTheme.typography.displaySmall)
            }
        }
    }
}
