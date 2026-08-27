package com.example.readio.ui.reader

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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

/** The sentence currently being spoken, expressed as an offset range inside its chunk. */
data class SpokenSentence(val chunk: Int, val range: IntRange)

/**
 * The drum-roller reading surface.
 *
 * Scrolling and playback never fight over the same state. While [following] is true the
 * wheel is a pure function of [playbackChunk] and reports nothing back; the first touch
 * flips [following] off via [onUserScroll], after which the wheel owns its own scroll
 * position and receives no scroll commands at all. Only an explicit tap sends anything
 * upward. That is why there is no "settled on item N" callback here: it would close a
 * loop between the two.
 */
@Composable
fun ChunkWheel(
    chunkCount: Int,
    chunkText: (Int) -> String,
    playbackChunk: Int,
    spoken: SpokenSentence?,
    following: Boolean,
    onUserScroll: () -> Unit,
    onChunkTap: (Int) -> Unit,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 16.sp,
    lineHeightMultiplier: Float = 1.5f,
) {
    if (chunkCount == 0) return

    val view = LocalView.current
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = maxOf(0, playbackChunk - 1))
    val snapBehavior = rememberSnapFlingBehavior(listState)

    // UserInput fires only for touch, never for animateScrollToItem, so audio-driven
    // scrolling cannot be mistaken for the reader browsing.
    val touchWatcher = remember(onUserScroll) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput) onUserScroll()
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (available.y != 0f) onUserScroll()
                return Velocity.Zero
            }
        }
    }

    LaunchedEffect(playbackChunk, following) {
        if (following) listState.animateScrollToItem(playbackChunk)
    }

    val centerIndex by remember(listState) {
        derivedStateOf {
            val info = listState.layoutInfo
            val center = (info.viewportStartOffset + info.viewportEndOffset) / 2f
            info.visibleItemsInfo.minByOrNull { abs(it.offset + it.size / 2f - center) }?.index ?: 0
        }
    }

    LaunchedEffect(Unit) {
        snapshotFlow { centerIndex }.collect {
            val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
                HapticFeedbackConstants.SEGMENT_TICK else HapticFeedbackConstants.CLOCK_TICK
            view.performHapticFeedback(constant)
        }
    }

    val surfaceColor = MaterialTheme.colorScheme.surface
    val onSurface = MaterialTheme.colorScheme.onSurface
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
    val accent = MaterialTheme.colorScheme.primary

    BoxWithConstraints(modifier = modifier) {
        val itemHeight = maxHeight / 3
        val verticalPadding = (maxHeight - itemHeight) / 2

        Box(Modifier.fillMaxSize()) {
            LazyColumn(
                state = listState,
                flingBehavior = snapBehavior,
                contentPadding = PaddingValues(vertical = verticalPadding),
                modifier = Modifier
                    .fillMaxSize()
                    .nestedScroll(touchWatcher)
            ) {
                items(chunkCount, key = { it }) { index ->
                    val isCenter = index == centerIndex
                    val effectiveFontSize = if (isCenter) fontSize else fontSize * 0.85f
                    val body = chunkText(index)

                    Box(
                        modifier = Modifier
                            .height(itemHeight)
                            .fillMaxWidth()
                            .clickable(
                                indication = null,
                                interactionSource = remember { MutableInteractionSource() },
                                onClick = { onChunkTap(index) }
                            )
                            .graphicsLayer {
                                // Read layout inside the draw scope: deferred, so scrolling
                                // never triggers recomposition and nothing is allocated per frame.
                                val info = listState.layoutInfo
                                val item = info.visibleItemsInfo.firstOrNull { it.index == index }
                                val distance = if (item == null) 1f else {
                                    val viewportCenter =
                                        (info.viewportStartOffset + info.viewportEndOffset) / 2f
                                    abs(item.offset + item.size / 2f - viewportCenter) / item.size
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
                                val highlight = spoken?.takeIf { it.chunk == index }
                                if (highlight == null) {
                                    append(body)
                                } else {
                                    val from = highlight.range.first.coerceIn(0, body.length)
                                    val to = (highlight.range.last + 1).coerceIn(from, body.length)
                                    append(body.substring(0, from))
                                    withStyle(SpanStyle(color = accent, fontWeight = FontWeight.SemiBold)) {
                                        append(body.substring(from, to))
                                    }
                                    append(body.substring(to))
                                }
                            },
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontSize = effectiveFontSize,
                                lineHeight = effectiveFontSize * lineHeightMultiplier
                            ),
                            color = if (isCenter) onSurface else onSurfaceVariant,
                            textAlign = if (isCenter) alignmentFor(body) else TextAlign.Center,
                            maxLines = if (isCenter) 10 else 3,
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
                            0.00f to surfaceColor,
                            0.20f to Color.Transparent,
                            0.80f to Color.Transparent,
                            1.00f to surfaceColor
                        )
                    )
            )
        }
    }
}

/** Justification works cleanly for CJK; for Latin it opens rivers, so start-align instead. */
private fun alignmentFor(text: String): TextAlign =
    if (text.count { it in 'A'..'Z' || it in 'a'..'z' } > text.length / 3) TextAlign.Start
    else TextAlign.Justify
