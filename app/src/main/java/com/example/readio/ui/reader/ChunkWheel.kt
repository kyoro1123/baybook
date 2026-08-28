package com.example.readio.ui.reader

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
    spoken: SpokenSentence?,
    onTouchDown: () -> Unit,
    onScrolledTo: (Int) -> Unit,
    onTouchUp: () -> Unit,
    onLongPress: (Int) -> Unit,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 16.sp,
) {
    if (chunkCount == 0) return

    val view = LocalView.current
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = maxOf(0, chunk - 1))
    val snapBehavior = rememberSnapFlingBehavior(listState)

    // UserInput fires for touch only, never for animateScrollToItem, so a scroll driven
    // by playback can never be mistaken for the reader taking over.
    val touch = remember(onTouchDown) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput) onTouchDown()
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (available.y != 0f) onTouchDown()
                return Velocity.Zero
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

    // While the finger is down the centre item is the position; when it lifts, that is
    // where playback resumes.
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress to centre }.collect { (scrolling, index) ->
            if (scrolling) onScrolledTo(index) else if (index != chunk) onTouchUp()
        }
    }

    LaunchedEffect(chunk) {
        if (!listState.isScrollInProgress) listState.animateScrollToItem(chunk)
    }

    LaunchedEffect(Unit) {
        snapshotFlow { centre }.collect {
            val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
                HapticFeedbackConstants.SEGMENT_TICK else HapticFeedbackConstants.CLOCK_TICK
            view.performHapticFeedback(constant)
        }
    }

    val surface = MaterialTheme.colorScheme.surface
    val onSurface = MaterialTheme.colorScheme.onSurface
    val dim = MaterialTheme.colorScheme.onSurfaceVariant
    val accent = MaterialTheme.colorScheme.primary

    BoxWithConstraints(modifier = modifier) {
        val itemHeight = maxHeight / 3
        val verticalPadding = (maxHeight - itemHeight) / 2

        Box(Modifier.fillMaxSize()) {
            LazyColumn(
                state = listState,
                flingBehavior = snapBehavior,
                contentPadding = PaddingValues(vertical = verticalPadding),
                modifier = Modifier.fillMaxSize().nestedScroll(touch)
            ) {
                items(chunkCount, key = { it }) { index ->
                    val isCentre = index == centre
                    val size = if (isCentre) fontSize else fontSize * 0.85f
                    val body = chunkText(index)

                    Box(
                        modifier = Modifier
                            .height(itemHeight)
                            .fillMaxWidth()
                            // Tapping does nothing on purpose; only the long press acts.
                            .combinedClickable(
                                indication = null,
                                interactionSource = remember { MutableInteractionSource() },
                                onClick = {},
                                onLongClick = { onLongPress(index) },
                                onLongClickLabel = "翻译这一段",
                            )
                            .graphicsLayer {
                                // Read layout inside the draw scope: deferred, so scrolling
                                // allocates nothing and triggers no recomposition.
                                val info = listState.layoutInfo
                                val item = info.visibleItemsInfo.firstOrNull { it.index == index }
                                val distance = if (item == null) 1f else {
                                    val middle =
                                        (info.viewportStartOffset + info.viewportEndOffset) / 2f
                                    abs(item.offset + item.size / 2f - middle) / item.size
                                }
                                val scale = (1.05f - distance * 0.15f).coerceIn(0.75f, 1.05f)
                                scaleX = scale
                                scaleY = scale
                                alpha = (1f - distance * 0.55f).coerceAtLeast(0f)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = buildAnnotatedString {
                                val lit = spoken?.takeIf { it.chunk == index }
                                if (lit == null) {
                                    append(body)
                                } else {
                                    val from = lit.range.first.coerceIn(0, body.length)
                                    val to = (lit.range.last + 1).coerceIn(from, body.length)
                                    append(body.substring(0, from))
                                    withStyle(SpanStyle(color = accent, fontWeight = FontWeight.SemiBold)) {
                                        append(body.substring(from, to))
                                    }
                                    append(body.substring(to))
                                }
                            },
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontSize = size,
                                lineHeight = size * LINE_HEIGHT
                            ),
                            color = if (isCentre) onSurface else dim,
                            textAlign = if (isCentre) alignmentFor(body) else TextAlign.Center,
                            maxLines = if (isCentre) 10 else 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 32.dp)
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.00f to surface,
                            0.20f to Color.Transparent,
                            0.80f to Color.Transparent,
                            1.00f to surface
                        )
                    )
            )
        }
    }
}

/** Fixed rather than adjustable: one slider fewer, and 1.6 reads well at every size. */
private const val LINE_HEIGHT = 1.6f

/** Justification suits CJK; for Latin it opens rivers, so start-align instead. */
private fun alignmentFor(text: String): TextAlign =
    if (text.count { it in 'A'..'Z' || it in 'a'..'z' } > text.length / 3) TextAlign.Start
    else TextAlign.Justify
