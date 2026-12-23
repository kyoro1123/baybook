package app.baybook.ui.reader

import android.os.Build
import androidx.compose.animation.core.EaseInOutCubic
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.baybook.R
import app.baybook.ui.design.Haptic
import app.baybook.ui.design.perform
import app.baybook.ui.theme.Palette
import kotlin.math.abs

/**
 * The reading surface, and the only way to move around a chapter.
 *
 * Position has one writer at a time. While no finger is down the wheel is a pure
 * function of [chunk] and reports nothing; the first touch hands ownership over via
 * [onTouchDown], after which the wheel drives the position and receives no scroll
 * commands. [onTouchUp] hands it back. Because the switch is a physical event rather
 * than an inferred mode, the two can never push each other around.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChunkWheel(
    chunkCount: Int,
    chunkText: (Int) -> String,
    chunk: Int,
    /** The chunk the voice is in, or null while a finger is on the page. */
    spoken: Int?,
    onTouchDown: () -> Unit,
    onScrolledTo: (Int) -> Unit,
    onTouchUp: () -> Unit,
    /** A tap on a paragraph: read it. */
    onTap: (Int) -> Unit,
    /** How the book's text is set: see [proseStyle]. */
    textStyle: TextStyle,
    modifier: Modifier = Modifier,
    /** Follow [chunk] without animating: something else is dragging the position fast. */
    instant: Boolean = false,
) {
    if (chunkCount == 0) return
    val readFromHere = stringResource(R.string.read_from_here)

    val view = LocalView.current
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = chunk)

    // The detent, and it is the framework's rather than ours. A fling decelerates into
    // the nearest paragraph's centre as one continuous motion — the drag, the coast and
    // the settle are the same gesture, which is what a wheel with notches feels like.
    //
    // Written out with SnapPosition.Center because the default is Start, and a wheel
    // that snaps a paragraph's top edge to the middle of the screen leaves it hanging
    // below centre. Correcting that afterwards ourselves is what made letting go feel
    // like being overruled.
    val snapBehavior = rememberSnapFlingBehavior(listState, SnapPosition.Center)
    // Ownership, in one boolean: on for a physical drag, off when the wheel comes to
    // rest. A scroll the app started itself never sets it, so playback moving the wheel
    // can never be mistaken for the reader taking over.
    var dragging by remember { mutableStateOf(false) }

    // UserInput fires for touch only, never for animateScrollToItem.
    val touch = remember(onTouchDown) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && !dragging) {
                    dragging = true
                    onTouchDown()
                }
                return Offset.Zero
            }
        }
    }

    val centre by remember(listState) {
        derivedStateOf {
            val info = listState.layoutInfo
            val middle = (info.viewportStartOffset + info.viewportEndOffset) / 2f
            info.visibleItemsInfo.minByOrNull { abs(it.offset + it.size / 2f - middle) }?.index ?: 0
        }
    }

    // Handing back happens on the transition to rest, not on a change of index — a drag
    // that ends where it began must still return ownership, or the wheel would keep
    // silently discarding the player's advances for the rest of the chapter.
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }.collect { scrolling ->
            if (!scrolling && dragging) {
                dragging = false
                onTouchUp()
            }
        }
    }

    // The wheel reports its centre only while it owns the position, and the tick is
    // part of that: haptics during playback would buzz once per chunk, unasked.
    LaunchedEffect(listState) {
        snapshotFlow { centre }.collect { index ->
            if (!dragging) return@collect
            onScrolledTo(index)
            view.perform(Haptic.Tick)
        }
    }

    // The one control that shows nothing as it is pressed, and the voice may take a second
    // to come: the tick says the tap was taken.
    val read = { index: Int ->
        view.perform(Haptic.Tick)
        onTap(index)
    }

    val bright = Palette.Label
    val dim = Palette.SecondaryLabel

    BoxWithConstraints(modifier = modifier) {
        // Half a viewport at each end, so the first and last paragraph can still reach
        // the middle. Paragraphs size themselves, so nothing here may assume a height.
        val edgePadding = maxHeight / 2

        // Playback owns the wheel whenever a finger does not.
        //
        // A paragraph sits centred while it is read and the wheel moves only when the
        // next one begins, in one unhurried glide.
        //
        // Only for the app's own moves. A finger's landing place is settled by the snap
        // above, which arrives at the same position by a nicer road.
        LaunchedEffect(chunk, dragging, instant) {
            if (dragging) return@LaunchedEffect

            // Before the first layout there is nothing to glide from: opening a chapter
            // lands on its place rather than sweeping in from a neighbour. And a finger on
            // the progress bar is followed without animation, which would only lag it.
            if (instant || listState.layoutInfo.visibleItemsInfo.isEmpty()) {
                return@LaunchedEffect listState.centreOn(chunk)
            }
            // A paragraph out of sight is first brought to just beyond the edge it
            // will come in from, so the jump happens off screen and the last stretch
            // is still a glide.
            if (listState.offCentre(chunk) == null) {
                val forward = chunk > listState.firstVisibleItemIndex
                listState.scrollToItem((if (forward) chunk - 1 else chunk + 1).coerceIn(0, chunkCount - 1))
            }
            val distance = listState.offCentre(chunk) ?: return@LaunchedEffect listState.scrollToItem(chunk)
            listState.animateScrollBy(distance, tween(GLIDE_MS, easing = EaseInOutCubic))
        }

        // A new text size makes every paragraph another height: once they are laid out
        // again, the one being read goes back to the middle.
        LaunchedEffect(textStyle, maxHeight) {
            if (dragging || listState.layoutInfo.visibleItemsInfo.isEmpty()) return@LaunchedEffect
            withFrameNanos { }
            listState.centreOn(chunk)
        }

        Box(Modifier.fillMaxSize()) {
            LazyColumn(
                state = listState,
                flingBehavior = snapBehavior,
                contentPadding = PaddingValues(vertical = edgePadding),
                modifier = Modifier
                    .fillMaxSize()
                    .nestedScroll(touch)
                    // Text dissolves toward the edges instead of being painted over. A
                    // gradient of the background colour would show as a band under the
                    // glass bars. This is an alpha mask, so whatever is behind the page
                    // shows through untouched.
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        drawRect(EdgeMask, blendMode = BlendMode.DstIn)
                    }
            ) {
                items(chunkCount, key = { it }) { index ->
                    // The paragraph in focus is the one the voice is in, while there is a
                    // voice; only without one is it whichever sits in the middle. During
                    // playback the wheel starts easing toward the next paragraph before
                    // the voice gets there, and lighting it on position alone made it
                    // flash bright before a word of it was spoken.
                    val focused = index == (spoken ?: centre)

                    // A change of emphasis fades rather than switches.
                    val focus by animateFloatAsState(
                        if (focused) 1f else 0f, tween(EMPHASIS_MS), label = "focus",
                    )
                    val paragraph = lerp(dim, bright, focus)

                    Box(
                        modifier = Modifier
                            // Sized by its text, not by a third of the screen. A fixed
                            // box had to be wrong for every paragraph that was not
                            // exactly that long: the default settings put nine lines in
                            // room for eight and ellipsised the paragraph being read,
                            // while a short paragraph floated in two thirds of nothing.
                            .fillMaxWidth()
                            .padding(vertical = GAP)
                            .graphicsLayer {
                                // Read layout inside the draw scope: deferred, so scrolling
                                // allocates nothing and triggers no recomposition.
                                val info = listState.layoutInfo
                                val item = info.visibleItemsInfo.firstOrNull { it.index == index }
                                // Measured against a fixed share of the screen rather
                                // than against each paragraph's own height — otherwise a
                                // short paragraph would fade out after travelling far
                                // less distance than a long one, and the wheel would
                                // dim unevenly as the lengths varied.
                                val viewport =
                                    (info.viewportEndOffset - info.viewportStartOffset).toFloat()
                                val distance = if (item == null) 1f else {
                                    val middle =
                                        (info.viewportStartOffset + info.viewportEndOffset) / 2f
                                    abs(item.offset + item.size / 2f - middle) / (viewport / 3f)
                                }
                                // Eased, not linear. A straight ramp spends its whole
                                // range in the middle ground, so the centre paragraph
                                // never looks decisively brighter than the ones either
                                // side of it. Squaring holds full emphasis around the
                                // centre and drops it away quickly past that, which is
                                // what makes one paragraph read as *the* paragraph.
                                val fade = (distance * distance).coerceAtMost(1f)
                                // A trace of scale, not a swell: a paragraph that grows as it nears the middle
                                // makes the page breathe under the eye. Brightness does the emphasis.
                                val scale = 1f - fade * 0.04f
                                scaleX = scale
                                scaleY = scale
                                // Floored rather than fading to nothing: this is a page,
                                // not a lyric sheet. The eye reads ahead and glances
                                // back, and a neighbour dimmed past legibility takes
                                // that away to buy an effect.
                                alpha = (1f - fade * 0.62f).coerceIn(0.30f, 1f)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = chunkText(index),
                            // One size for every paragraph. Setting the centre one
                            // larger would change how tall it measures, so a paragraph
                            // would grow and shrink as it passed through the middle and
                            // shove everything below it about. The emphasis comes from
                            // the scale in the draw layer, which changes nothing about
                            // layout.
                            style = textStyle,
                            color = paragraph,
                            // One alignment for every line in the column. Centring
                            // reads well for a lyric, which is one line long; a
                            // paragraph centred gives the eye a different starting
                            // point on every return sweep and nothing to aim at. The
                            // focal paragraph stands out by being larger and brighter,
                            // which is where that feeling comes from anyway.
                            textAlign = TextAlign.Start,
                            // No cap. A reader is entitled to the whole paragraph, and
                            // a different cap either side of the middle would resize the
                            // paragraph the moment it became the one being read.
                            modifier = Modifier
                                .padding(horizontal = 32.dp)
                                // The voice speaks a paragraph at a time, so a tap anywhere in
                                // one reads it from the top.
                                .pointerInput(index) { detectTapGestures(onTap = { read(index) }) }
                                .semantics {
                                    onClick(readFromHere) { read(index); true }
                                },
                        )
                    }
                }
            }
        }
    }
}

/**
 * Air between paragraphs, replacing the empty half of a fixed box.
 *
 * Enough that two paragraphs never read as one, small enough that a short paragraph is
 * not marooned. It is the only vertical spacing left, and it is the same whatever the
 * paragraph turns out to be.
 */
private val GAP = 30.dp

/**
 * One of the app's own moves: long enough, starting and ending gently, for the eye to
 * follow the old paragraph up and away.
 */
private const val GLIDE_MS = 1200

/** How long a change of emphasis takes: long enough to read as a fade, short enough to keep up with speech. */
private const val EMPHASIS_MS = 600

/**
 * Opaque almost to the edges, so the text runs on under both bars and the glass has
 * something to frost. Fading it out before the bars left them over plain black, where
 * glass cannot look like anything but a grey slab. Only the last sliver dissolves.
 */
private val EdgeMask = Brush.verticalGradient(
    0.00f to Color.Transparent,
    0.05f to Color.Black,
    0.95f to Color.Black,
    1.00f to Color.Transparent,
)

/** How far below the middle of the page a paragraph's own middle is, or null when it is out of sight. */
private fun LazyListState.offCentre(index: Int): Float? {
    val item = layoutInfo.visibleItemsInfo.firstOrNull { it.index == index } ?: return null
    return item.offset + item.size / 2f - (layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2f
}

private suspend fun LazyListState.centreOn(index: Int) {
    scrollToItem(index)
    offCentre(index)?.let { scrollBy(it) }
}
