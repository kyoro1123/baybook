package com.example.readio.ui.reader

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.EaseInOutCubic
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.draw.drawWithContent
import com.example.readio.ui.theme.Palette
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit

import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalDensity
import kotlin.math.roundToInt
import kotlin.math.abs

/** The sentence being spoken, as an offset range inside its chunk. */
data class SpokenSentence(val chunk: Int, val range: IntRange)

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
    /** How far the voice is through [chunk], 0 to 1. Turns the wheel between paragraphs. */
    withinChunk: Float,
    spoken: SpokenSentence?,
    onTouchDown: () -> Unit,
    onScrolledTo: (Int) -> Unit,
    onTouchUp: () -> Unit,
    /** A tap at a character of a paragraph's text: chunk, then offset into it. */
    onTap: (Int, Int) -> Unit,
    /** Follow [chunk] without animating: something else is dragging the position fast. */
    instant: Boolean = false,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 16.sp,
) {
    if (chunkCount == 0) return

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
            view.performHapticFeedback(TICK)
        }
    }

    val bright = Palette.Label
    val dim = Palette.SecondaryLabel

    BoxWithConstraints(modifier = modifier) {
        // Half a viewport at each end, so the first and last paragraph can still reach
        // the middle. Paragraphs size themselves, so nothing here may assume a height.
        val edgePadding = maxHeight / 2

        // Playback owns the wheel whenever a finger does not.
        //
        // Driven by the sentence rather than the paragraph. Moving only at paragraph
        // boundaries meant the wheel stood still for half a minute and then jumped a
        // whole item — the one motion a wheel never makes. Now it holds the paragraph
        // centred while most of it is being read and then eases into the next, so by
        // the time the paragraph changes the wheel has already gone most of the way.
        // Only for playback. A finger's landing place is settled by the snap above,
        // which arrives at the same position by a nicer road; running this as well would
        // be a second opinion delivered a moment too late.
        LaunchedEffect(chunk, withinChunk, dragging, instant) {
            if (dragging) return@LaunchedEffect
            val drift = ((withinChunk - HOLD) / (1f - HOLD)).coerceIn(0f, 1f)

            // Where the paragraph's top must sit for it to be centred, drift included.
            // Item offsets are measured so that the middle of the viewport is the
            // midpoint of its two ends — zero, with half a viewport of padding each side.
            fun wanted(height: Int): Int {
                val info = listState.layoutInfo
                val middle = (info.viewportStartOffset + info.viewportEndOffset) / 2
                return middle - height / 2 - (drift * height).roundToInt()
            }
            fun measured() = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == chunk }

            // Before the first layout there is nothing to glide from: opening a chapter
            // lands on its place rather than sweeping in from a neighbour.
            if (instant || listState.layoutInfo.visibleItemsInfo.isEmpty()) {
                // A finger on the progress bar: keep up with it, no animation to lag behind.
                listState.scrollToItem(chunk)
                measured()?.let { listState.scrollToItem(chunk, -wanted(it.size)) }
                return@LaunchedEffect
            }
            // Everything else — the voice moving on, a tap, a jump — glides there the way
            // a flick of the finger does, rather than cutting. A paragraph out of sight is
            // first brought to just beyond the edge it will come in from, so the jump
            // happens off screen and the last stretch is still a glide.
            if (measured() == null) {
                val forward = chunk > listState.firstVisibleItemIndex
                listState.scrollToItem((if (forward) chunk - 1 else chunk + 1).coerceIn(0, chunkCount - 1))
            }
            val item = measured() ?: return@LaunchedEffect listState.scrollToItem(chunk)
            listState.animateScrollBy(
                (item.offset - wanted(item.size)).toFloat(),
                tween(GLIDE_MS, easing = EaseInOutCubic),
            )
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
                    // gradient of the background colour only works on a flat background;
                    // over the ambient light it showed as a dark band. This is an alpha
                    // mask, so whatever is behind the page shows through untouched.
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        drawRect(EdgeMask, blendMode = BlendMode.DstIn)
                    }
            ) {
                items(chunkCount, key = { it }) { index ->
                    val body = chunkText(index)
                    val layout = remember { mutableStateOf<TextLayoutResult?>(null) }
                    val lit = spoken?.takeIf { it.chunk == index }
                    // The paragraph in focus is the one the voice is in, while there is a
                    // voice; only without one is it whichever sits in the middle. During
                    // playback the wheel starts easing toward the next paragraph before
                    // the voice gets there, and lighting it on position alone made it
                    // flash fully bright for a moment and then collapse to one sentence.
                    val focused = index == (spoken?.chunk ?: centre)

                    // Every change of emphasis fades rather than switches: a paragraph
                    // coming into focus, and the sentence inside it lighting up or going
                    // out. The last lit range is held so it can fade out, not vanish.
                    val focus by animateFloatAsState(
                        if (focused) 1f else 0f, tween(EMPHASIS_MS), label = "focus",
                    )
                    val sentence by animateFloatAsState(
                        if (lit != null) 1f else 0f, tween(EMPHASIS_MS), label = "sentence",
                    )
                    val heldRange = remember { arrayOfNulls<IntRange>(1) }
                    if (lit != null) heldRange[0] = lit.range
                    val range = heldRange[0]

                    val paragraph = lerp(dim, bright, focus)
                    val rest = lerp(paragraph, bright.copy(alpha = SENTENCE_REST), sentence)

                    Box(
                        modifier = Modifier
                            // Sized by its text, not by a third of the screen. A fixed
                            // box had to be wrong for every paragraph that was not
                            // exactly that long: the default settings put nine lines in
                            // room for eight and ellipsised the sentence being read,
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
                            text = buildAnnotatedString {
                                if (range == null || sentence == 0f) {
                                    append(body)
                                } else {
                                    // As lyrics are lit: the line being sung at full
                                    // brightness, the rest of the verse stepped back.
                                    // Brightness alone, not weight — weight cannot fade,
                                    // and a bolder sentence re-wraps its lines, which is
                                    // a jump of its own. The accent colour stays reserved
                                    // for things that can be pressed.
                                    val from = range.first.coerceIn(0, body.length)
                                    val to = (range.last + 1).coerceIn(from, body.length)
                                    withStyle(SpanStyle(color = rest)) {
                                        append(body.substring(0, from))
                                    }
                                    withStyle(SpanStyle(color = paragraph)) {
                                        append(body.substring(from, to))
                                    }
                                    withStyle(SpanStyle(color = rest)) {
                                        append(body.substring(to))
                                    }
                                }
                            },
                            // One size for every paragraph. Setting the centre one
                            // larger would change how tall it measures, so a paragraph
                            // would grow and shrink as it passed through the middle and
                            // shove everything below it about. The emphasis comes from
                            // the scale in the draw layer, which changes nothing about
                            // layout.
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontSize = fontSize,
                                lineHeight = fontSize * LINE_HEIGHT
                            ),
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
                                // A tap reads from the sentence under the finger. Inside
                                // the padding, so a tap position is already in the text's
                                // own coordinates.
                                .pointerInput(index) {
                                    detectTapGestures(
                                        onTap = { at ->
                                            layout.value?.let { onTap(index, it.getOffsetForPosition(at)) }
                                        },
                                    )
                                }
                                .semantics {
                                    onClick("从这一段朗读") { onTap(index, 0); true }
                                },
                            onTextLayout = { layout.value = it },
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
 * A programmatic move. Most paragraphs are a sentence or two, so the creep above rarely
 * has room and the whole move falls on the change of paragraph. At 600ms with a
 * front-loaded curve that still read as a cut; this long, starting and ending gently,
 * the eye follows the old paragraph up and away. Still well under the shortest
 * sentence, so one glide finishes before the next is asked for.
 */
private const val GLIDE_MS = 1200

/** How long a change of emphasis takes: long enough to read as a fade, short enough to keep up with speech. */
private const val EMPHASIS_MS = 600

/** The rest of the paragraph while one sentence in it is lit. */
private const val SENTENCE_REST = 0.5f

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

/**
 * How much of a paragraph is read before the wheel starts moving on.
 *
 * Below this the paragraph sits centred, which is what the reader is looking at; above
 * it the wheel eases toward the next one. Too low and the text drifts while you are
 * still reading it; too high and there is not enough of the paragraph left to spread
 * the movement over, and the jump comes back.
 */
private const val HOLD = 0.55f

/** Fixed rather than adjustable: one slider fewer, and 1.6 reads well at every size. */
private const val LINE_HEIGHT = 1.6f

/**
 * SEGMENT_TICK is the picker detent, but it only exists from Android 14. The check used
 * to read Q, which handed Android 10–13 a constant they do not know — and the wheel
 * turned without a single click on those phones. CLOCK_TICK is the detent they have.
 */
private val TICK: Int
    get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
        HapticFeedbackConstants.SEGMENT_TICK else HapticFeedbackConstants.CLOCK_TICK
