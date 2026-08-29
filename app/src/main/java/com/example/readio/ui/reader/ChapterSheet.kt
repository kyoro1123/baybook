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
import com.example.readio.data.queue.ChapterCacheState
import com.example.readio.ui.error.describe

/** One chapter as the sheet shows it: a name and whether it can be listened to. */
data class ChapterRow(
    val id: String,
    val title: String,
    val cache: ChapterCacheState,
)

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
                color = if (current) MaterialTheme.colorScheme.primary else Color.Unspecified,
            )
        },
        trailingContent = { CacheBadge(row.cache, onCancel) },
        modifier = Modifier.clickable(onClick = onClick),
    )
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
