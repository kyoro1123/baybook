package com.example.readio.ui.reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.readio.data.queue.ChapterCacheState
import com.example.readio.ui.design.AlertAction
import com.example.readio.ui.design.AlertRole
import com.example.readio.ui.design.GlassAlert
import com.example.readio.ui.design.GlassSheet
import com.example.readio.ui.design.PillButton
import com.example.readio.ui.design.RowDivider
import com.example.readio.ui.design.Stepper
import com.example.readio.ui.design.card
import com.example.readio.ui.design.pressable
import com.example.readio.ui.error.describe
import com.example.readio.ui.theme.Palette
import kotlin.math.roundToInt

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
@Composable
fun ChapterSheet(
    chapters: List<ChapterRow>,
    currentId: String?,
    cacheCount: Int,
    cacheCeiling: Int,
    cacheMegabytes: Long,
    onCacheCount: (Int) -> Unit,
    onCache: () -> Unit,
    onOpen: (String) -> Unit,
    onCancel: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val listState = rememberLazyListState()

    // Asked only for work the server has already started. A chapter still waiting its
    // turn costs nothing to drop; one being synthesised is hours of somebody's GPU.
    var pendingCancel by remember { mutableStateOf<ChapterRow?>(null) }

    pendingCancel?.let { row ->
        val since = (row.cache as? ChapterCacheState.Working)?.since
        GlassAlert(
            title = "取消这一章的合成？",
            message = "服务器${since?.let { "从${sinceLabel(it)}起" }.orEmpty()}一直在合成「${row.title}」。" +
                "取消会丢弃已经合成的部分，重新缓存要从头开始。",
            onDismiss = { pendingCancel = null },
            actions = listOf(
                AlertAction("继续合成", AlertRole.Cancel) { pendingCancel = null },
                AlertAction("取消合成", AlertRole.Destructive) { onCancel(row.id); pendingCancel = null },
            ),
        )
    }

    // Opening onto chapter one of forty-eight when you are on twelve is not a list.
    LaunchedEffect(chapters.isNotEmpty()) {
        val index = chapters.indexOfFirst { it.id == currentId }
        if (index > 2) listState.scrollToItem(index - 2)
    }

    GlassSheet(onDismiss = onDismiss, title = "章节", skipPartiallyExpanded = false) {
        if (cacheCeiling > 0) {
            CacheControl(cacheCount, cacheCeiling, cacheMegabytes, onCacheCount, onCache)
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxHeight()
                .padding(horizontal = 16.dp)
                .padding(top = 12.dp),
        ) {
            itemsIndexed(chapters, key = { _, row -> row.id }) { index, row ->
                if (index > 0) RowDivider(inset = 52.dp)
                ChapterRowItem(
                    row = row,
                    current = row.id == currentId,
                    onClick = { onOpen(row.id); onDismiss() },
                    onCancel = {
                        if (row.cache is ChapterCacheState.Working) pendingCancel = row
                        else onCancel(row.id)
                    },
                )
            }
        }
    }
}

/**
 * A number, a price, and a button.
 *
 * The size is on the button rather than in a message after it: spending two hundred
 * megabytes is a decision, and a decision needs its cost before the fact. It counts only
 * what would actually be fetched, so chapters already cached or queued cost nothing.
 */
@Composable
private fun CacheControl(
    count: Int,
    ceiling: Int,
    megabytes: Long,
    onCount: (Int) -> Unit,
    onCache: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .card(RoundedCornerShape(18.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("缓存接下来 $count 章", style = MaterialTheme.typography.titleMedium)
                Text(
                    if (megabytes > 0) "约 $megabytes MB · 完成后会通知你" else "这些章节都已缓存或在队列中",
                    style = MaterialTheme.typography.bodySmall,
                    color = Palette.SecondaryLabel,
                )
            }
            Stepper(
                onDecrease = { onCount(count - 1) },
                onIncrease = { onCount(count + 1) },
                canDecrease = count > 1,
                canIncrease = count < ceiling,
            )
        }
        PillButton("开始缓存", onCache, modifier = Modifier.fillMaxWidth(), enabled = megabytes > 0)
    }
}

@Composable
private fun ChapterRowItem(
    row: ChapterRow,
    current: Boolean,
    onClick: () -> Unit,
    onCancel: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .then(if (row.isEmpty) Modifier else Modifier.pressable(onClick = onClick))
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The chapter being read is marked, not merely bolder: in a list of fifty,
        // weight alone does not carry.
        Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
            if (current) {
                Icon(
                    Icons.AutoMirrored.Rounded.VolumeUp, "正在听",
                    tint = Palette.Accent, modifier = Modifier.size(20.dp),
                )
            }
        }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(
                row.title,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal,
                ),
                color = when {
                    // A cover or a divider: nothing here to open, and saying so is kinder
                    // than letting the tap do nothing.
                    row.isEmpty -> Palette.TertiaryLabel
                    current -> Palette.Accent
                    else -> Palette.Label
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            row.subtitle()?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = Palette.SecondaryLabel)
            }
        }
        if (!row.isEmpty) CacheBadge(row.cache, onCancel)
    }
}

/**
 * The one line a chapter row can afford under its title: what it is, or how far in the
 * reader got. A chapter never started says nothing rather than "0%".
 */
private fun ChapterRow.subtitle(): String? {
    if (isEmpty) return "无正文"
    val listened = listened ?: return null
    return when {
        cache is ChapterCacheState.Working -> "合成中 · ${sinceLabel(cache.since)}"
        cache is ChapterCacheState.Failed -> cache.code?.describe() ?: "合成失败，再缓存一次即可重试"
        listened >= 0.99f -> "已听完"
        listened > 0f -> "已听 ${(listened * 100).roundToInt()}%"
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
 * Four states, four silhouettes, and no percentage — the server takes hours over a
 * chapter, so a bar that crept forward would be a fiction.
 *
 *   排队中   a clock — time passing, nothing happening yet
 *   合成中   arrows turning — something is happening elsewhere
 *   已缓存   a waveform — there is sound here now
 *   失败     a circle with a mark in it, the one shape that already means stop
 *
 * Not cached draws nothing: a list where forty-five rows carry a download icon is a
 * list of icons. Queued and working can be tapped to cancel.
 */
@Composable
private fun CacheBadge(state: ChapterCacheState, onCancel: () -> Unit) {
    val (icon, tint, label) = when (state) {
        ChapterCacheState.Absent -> return
        ChapterCacheState.Queued -> Triple(Icons.Rounded.Schedule, Palette.SecondaryLabel, "排队中")
        is ChapterCacheState.Working -> Triple(Icons.Rounded.Autorenew, Palette.Accent, "合成中")
        ChapterCacheState.Ready -> Triple(Icons.Rounded.GraphicEq, Palette.Positive, "已缓存")
        is ChapterCacheState.Failed -> Triple(Icons.Rounded.ErrorOutline, Palette.Destructive, "合成失败")
    }
    val cancellable = state is ChapterCacheState.Queued || state is ChapterCacheState.Working
    Box(
        Modifier
            .size(44.dp)
            .then(if (cancellable) Modifier.pressable(label = "取消合成", onClick = onCancel) else Modifier)
            .semantics { contentDescription = if (cancellable) "$label · 点按取消" else label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
    }
}
