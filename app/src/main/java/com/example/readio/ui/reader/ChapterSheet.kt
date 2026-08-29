package com.example.readio.ui.reader

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import com.example.readio.data.queue.ChapterCacheState
import com.example.readio.ui.error.describe

/** One chapter as the sheet shows it: a name and whether it can be listened to. */
data class ChapterRow(
    val id: String,
    val title: String,
    val cache: ChapterCacheState,
    /** Zero for a spine entry with nothing speakable on it — a cover, a divider. */
    val sentenceCount: Int,
    val sentencesRead: Int,
) {
    val isEmpty: Boolean get() = sentenceCount == 0

    /** 0f until started, 1f once finished. Null when there is nothing to be through. */
    val listened: Float?
        get() = if (isEmpty) null else (sentencesRead.toFloat() / sentenceCount).coerceIn(0f, 1f)
}

/**
 * Chapters, over the player rather than away from it.
 *
 * Jumping chapters is something readers do *while listening*, and leaving this screen
 * ends the session — so the list comes to the player instead of the player going to
 * the list. Caching sits at the top of the same sheet because "where am I" and "what
 * can I listen to next" are one question.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChapterSheet(
    chapters: List<ChapterRow>,
    currentId: String?,
    cacheCount: Int,
    cacheCeiling: Int,
    onCacheCount: (Int) -> Unit,
    onCache: () -> Unit,
    onOpen: (String) -> Unit,
    onCancel: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val listState = rememberLazyListState()

    // Opening onto chapter one of forty-eight when you are on twelve is not a list.
    LaunchedEffect(chapters.isNotEmpty()) {
        val index = chapters.indexOfFirst { it.id == currentId }
        if (index > 0) listState.scrollToItem(index)
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        if (cacheCeiling > 0) {
            CacheControl(cacheCount, cacheCeiling, onCacheCount, onCache)
            HorizontalDivider(Modifier.padding(top = 12.dp))
        }

        LazyColumn(state = listState, modifier = Modifier.fillMaxHeight()) {
            items(chapters, key = { it.id }) { row ->
                ChapterRowItem(
                    row = row,
                    current = row.id == currentId,
                    onClick = { onOpen(row.id); onDismiss() },
                    onCancel = { onCancel(row.id) },
                )
            }
        }
    }
}

/**
 * A number and a button. The stepper stops at the end of the book, and the button
 * reports how many chapters it actually had to add — the ones already cached or already
 * queued cost nothing and are not counted twice.
 */
@Composable
private fun CacheControl(count: Int, ceiling: Int, onCount: (Int) -> Unit, onCache: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        IconButton(onClick = { onCount(count - 1) }, enabled = count > 1) {
            Icon(Icons.Default.Remove, contentDescription = "减少")
        }
        Text("$count", style = MaterialTheme.typography.titleMedium)
        IconButton(onClick = { onCount(count + 1) }, enabled = count < ceiling) {
            Icon(Icons.Default.Add, contentDescription = "增加")
        }
        Button(onClick = onCache, modifier = Modifier.weight(1f)) {
            Text("缓存接下来 $count 章")
        }
    }
}

@Composable
private fun ChapterRowItem(
    row: ChapterRow,
    current: Boolean,
    onClick: () -> Unit,
    onCancel: () -> Unit,
) {
    val dim = MaterialTheme.colorScheme.onSurfaceVariant
    ListItem(
        leadingContent = {
            // The chapter being read is marked, not merely bolder: at a glance in a
            // list of fifty, weight alone does not carry.
            if (current) {
                Icon(
                    Icons.Default.VolumeUp,
                    contentDescription = "正在听",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
            }
        },
        headlineContent = {
            Text(
                row.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal,
                color = when {
                    // A cover or a divider page: there is nothing here to open, and
                    // saying so is kinder than letting the tap do nothing.
                    row.isEmpty -> dim
                    current -> MaterialTheme.colorScheme.primary
                    else -> Color.Unspecified
                },
            )
        },
        supportingContent = row.subtitle()?.let { text -> { Text(text, color = dim) } },
        trailingContent = { if (!row.isEmpty) CacheBadge(row.cache, onCancel) },
        modifier = if (row.isEmpty) Modifier else Modifier.clickable(onClick = onClick),
    )
}

/**
 * The one line a chapter row can afford under its title: what it is, or how far in the
 * reader got. A chapter never started says nothing rather than "0%".
 */
@Composable
private fun ChapterRow.subtitle(): String? {
    if (isEmpty) return "无正文"
    val listened = listened ?: return null
    return when {
        listened >= 0.99f -> "已听完"
        listened > 0f -> "已听 ${(listened * 100).roundToInt()}%"
        cache is ChapterCacheState.Working -> "合成中 · ${sinceLabel(cache.since)}"
        else -> null
    }
}

/** Relative, because the exact clock time of a submission is not a thing anyone needs. */
private fun sinceLabel(since: Long): String {
    val minutes = ((System.currentTimeMillis() - since) / 60_000L).coerceAtLeast(0)
    return when {
        minutes < 1 -> "刚刚提交"
        minutes < 60 -> "$minutes 分钟前"
        else -> "${minutes / 60} 小时前"
    }
}

/**
 * Four shapes and no percentage: the server takes hours over a chapter, so a bar that
 * crept forward would be a fiction. Queued and working can be cancelled; ready cannot,
 * because discarding audio that exists belongs with deleting the book.
 */
@Composable
private fun CacheBadge(state: ChapterCacheState, onCancel: () -> Unit) {
    val (icon, tint, label) = badge(state)
    when (state) {
        ChapterCacheState.Absent -> Unit

        ChapterCacheState.Queued, is ChapterCacheState.Working -> IconButton(onClick = onCancel) {
            Icon(icon, contentDescription = "$label · 点按取消", tint = tint)
        }

        else -> Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(24.dp))
    }
}

@Composable
private fun badge(state: ChapterCacheState): Triple<ImageVector, Color, String> = when (state) {
    ChapterCacheState.Absent ->
        Triple(Icons.Default.CloudDownload, MaterialTheme.colorScheme.onSurfaceVariant, "未缓存")

    ChapterCacheState.Queued ->
        Triple(Icons.Default.HourglassEmpty, MaterialTheme.colorScheme.onSurfaceVariant, "排队中")

    is ChapterCacheState.Working ->
        Triple(Icons.Default.HourglassEmpty, MaterialTheme.colorScheme.primary, "合成中")

    ChapterCacheState.Ready ->
        Triple(Icons.Default.Check, MaterialTheme.colorScheme.primary, "已缓存")

    is ChapterCacheState.Failed -> Triple(
        Icons.Default.ErrorOutline,
        MaterialTheme.colorScheme.error,
        state.code?.describe()?.message ?: "合成失败",
    )
}
