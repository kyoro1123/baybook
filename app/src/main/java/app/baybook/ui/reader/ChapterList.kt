package app.baybook.ui.reader

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.baybook.R
import app.baybook.domain.book.finding
import app.baybook.ui.chapterTitle
import app.baybook.ui.design.MOTION_MS
import app.baybook.ui.design.PageInset
import app.baybook.ui.design.PanelInset
import app.baybook.ui.design.RowDivider
import app.baybook.ui.design.SearchField
import app.baybook.ui.design.outset
import app.baybook.ui.design.pressable
import app.baybook.ui.theme.Palette
import kotlin.math.roundToInt

/** One chapter as the list shows it: a name and how far into it the reader got. */
data class ChapterRow(
    val id: String,
    val title: String,
    /** Place in the book, from zero; names the chapter when it has no title. */
    val index: Int,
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
 * The chapters, in the top bar grown to hold them. Going to another is something done while
 * listening, and leaving the page would end that, so the list comes to the page, and
 * can be searched.
 */
@Composable
fun ChapterList(
    chapters: List<ChapterRow>,
    currentId: String?,
    onOpen: (String) -> Unit,
    initialQuery: String = "",
) {
    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf(initialQuery) }
    val shown = remember(chapters, query) { chapters.finding(query) { context.chapterTitle(it.title, it.index) } }
    val here = opensAt(chapters.indexOfFirst { it.id == currentId })
    val listState = rememberLazyListState(if (query.isBlank()) here else 0)

    // What was looked for is read from the top.
    LaunchedEffect(chapters.isNotEmpty(), query) { listState.scrollToItem(if (query.isBlank()) here else 0) }

    // The same height whatever a search finds: a panel that jumped at every letter would be worse.
    Column(Modifier.fillMaxWidth().height(roomForList())) {
        ChapterSearch(query, { query = it }, foundNone = shown.isEmpty())
        LazyColumn(
            state = listState,
            // The last row ends above the panel's round corners, which cut into its capsule.
            contentPadding = PaddingValues(bottom = 12.dp),
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
            itemsIndexed(shown, key = { _, row -> row.id }) { index, row ->
                ChapterRowItem(row = row, current = row.id == currentId, onClick = { onOpen(row.id) })
                // Under the row, not over it: the list opens on a row, right below the field's own line.
                // None along the current chapter's capsule, which has an edge of its own.
                val beside = row.id == currentId || shown.getOrNull(index + 1)?.id == currentId
                if (index < shown.lastIndex && !beside) RowDivider()
            }
        }
    }
}

/**
 * Where a list of chapters opens: on the one before the current. Opening onto chapter one of
 * forty-eight when you are on twelve is not a list; the one above says there are more that
 * way, and the rest of the room goes to what comes next.
 */
fun opensAt(current: Int): Int = (current - 1).coerceAtLeast(0)

/** The field over a list of chapters, and what stands in the list's place when a search finds none. */
@Composable
fun ChapterSearch(query: String, onQuery: (String) -> Unit, foundNone: Boolean) {
    Row(Modifier.padding(horizontal = PageInset).padding(top = 6.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.Search, null, tint = Palette.SecondaryLabel, modifier = Modifier.outset(start = 2.5.dp).size(20.dp))
        SearchField(query, onQuery, stringResource(R.string.search_chapters_hint), Modifier.padding(start = 10.dp))
    }
    RowDivider()
    if (foundNone && query.isNotBlank()) {
        Text(
            stringResource(R.string.search_books_none, query.trim()),
            style = MaterialTheme.typography.bodyMedium,
            color = Palette.SecondaryLabel,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = PageInset, vertical = 48.dp),
        )
    }
}

/** Down to just above the player, or to the keyboard while there is one. */
@Composable
private fun roomForList(): Dp {
    val density = LocalDensity.current
    val window = LocalWindowInfo.current.containerSize.height
    val status = WindowInsets.statusBars.getTop(density)
    val keyboard = WindowInsets.ime.getBottom(density)
    return with(density) {
        val below = maxOf(keyboard.toFloat(), PlayerRoom.toPx())
        minOf(window * 0.6f, window - below - status - (BarHeight + PanelInset * 2).toPx()).coerceAtLeast(0f).toDp()
    }
}

/** The bar the list hangs from. */
private val BarHeight = 60.dp

/** The player with the navigation bar under it: on a phone lying down the list would run beneath it. */
private val PlayerRoom = 166.dp

@Composable
private fun ChapterRowItem(
    row: ChapterRow,
    current: Boolean,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .then(if (row.isEmpty) Modifier else Modifier.pressable(onClick = onClick))
            .chapterRow(current),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                chapterTitle(row.title, row.index),
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal,
                ),
                color = when {
                    // A cover or a divider: nothing here to open, and saying so is kinder
                    // than letting the tap do nothing.
                    row.isEmpty -> Palette.TertiaryLabel
                    current -> Palette.Chosen
                    else -> Palette.Label
                },
                // One line: rows of one height are what the eye runs down in a list of hundreds.
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            row.subtitle()?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = if (current) Palette.Chosen else Palette.SecondaryLabel)
            }
        }
    }
}

/**
 * The chapter being read is in the accent on a capsule of it, as whatever is chosen is: in a list of
 * fifty, bold alone does not carry. Where another can be picked out, the capsule is on that one.
 */
@Composable
fun Modifier.chapterRow(current: Boolean, picked: Boolean = current): Modifier {
    val listening = stringResource(R.string.now_listening)
    val fill by animateColorAsState(if (picked) Palette.ChosenFill else Palette.ChosenFill.copy(alpha = 0f), tween(MOTION_MS), label = "row")
    return semantics { if (current) stateDescription = listening }
        .padding(horizontal = ChosenInset)
        .background(fill, RoundedCornerShape(20.dp))
        .padding(horizontal = PageInset - ChosenInset, vertical = 8.dp)
}

/** How far the current chapter's capsule keeps from the panel's edge. */
private val ChosenInset = 8.dp

/**
 * The one line a chapter row can afford under its title: what it is, or how far in the
 * reader got. A chapter never started says nothing rather than "0%".
 */
@Composable
private fun ChapterRow.subtitle(): String? {
    if (isEmpty) return stringResource(R.string.chapter_no_text)
    val listened = listened ?: return null
    return when {
        listened >= 0.99f -> stringResource(R.string.chapter_finished)
        listened > 0f -> stringResource(R.string.chapter_listened, (listened * 100).roundToInt())
        else -> null
    }
}
