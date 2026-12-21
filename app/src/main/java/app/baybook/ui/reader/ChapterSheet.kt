package app.baybook.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.baybook.R
import app.baybook.ui.chapterTitle
import app.baybook.ui.design.GlassSheet
import app.baybook.ui.design.RowDivider
import app.baybook.ui.design.pressable
import app.baybook.ui.theme.Palette
import kotlin.math.roundToInt

/** One chapter as the sheet shows it: a name and how far into it the reader got. */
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
 * Chapters, over the player rather than away from it.
 *
 * Jumping chapters is something readers do *while listening*, and leaving this screen
 * ends the session — so the list comes to the player instead of the player going to
 * the list. Every chapter can be listened to at once: the voice is made as it plays.
 */
@Composable
fun ChapterSheet(
    chapters: List<ChapterRow>,
    currentId: String?,
    onOpen: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val listState = rememberLazyListState()

    // Opening onto chapter one of forty-eight when you are on twelve is not a list.
    LaunchedEffect(chapters.isNotEmpty()) {
        val index = chapters.indexOfFirst { it.id == currentId }
        if (index > 2) listState.scrollToItem(index - 2)
    }

    GlassSheet(onDismiss = onDismiss, title = stringResource(R.string.chapters)) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxHeight(SHEET_HEIGHT).fillMaxWidth(),
        ) {
            itemsIndexed(chapters, key = { _, row -> row.id }) { index, row ->
                if (index > 0) RowDivider(inset = 20.dp)
                ChapterRowItem(
                    row = row,
                    current = row.id == currentId,
                    onClick = { onOpen(row.id); onDismiss() },
                )
            }
        }
    }
}

/** Tall enough for a dozen chapters; short enough that the page still shows above it. */
private const val SHEET_HEIGHT = 0.78f

@Composable
private fun ChapterRowItem(
    row: ChapterRow,
    current: Boolean,
    onClick: () -> Unit,
) {
    val listening = stringResource(R.string.now_listening)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .then(if (row.isEmpty) Modifier else Modifier.pressable(onClick = onClick))
            .semantics { if (current) stateDescription = listening }
            .padding(end = 20.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The chapter being read is marked, not merely bolder: in a list of fifty,
        // weight alone does not carry. A bar at the edge marks it without adding a
        // column of icons every other row leaves empty.
        Box(
            Modifier
                .width(3.dp)
                .height(24.dp)
                .clip(RoundedCornerShape(topEnd = 2.dp, bottomEnd = 2.dp))
                .background(if (current) Palette.Accent else Color.Transparent),
        )
        Column(Modifier.weight(1f).padding(start = 17.dp)) {
            Text(
                chapterTitle(row.title, row.index),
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
                // Two lines: a list need not line up the way a shelf does, and the end of a
                // long chapter name is often the part that tells it apart.
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            row.subtitle()?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = Palette.SecondaryLabel)
            }
        }
    }
}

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
