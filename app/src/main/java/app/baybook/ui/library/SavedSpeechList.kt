package app.baybook.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.baybook.R
import app.baybook.data.speech.Saving
import app.baybook.domain.book.finding
import app.baybook.domain.model.Speaker
import app.baybook.domain.model.megabytes
import app.baybook.ui.chapterTitle
import app.baybook.ui.design.BackButton
import app.baybook.ui.design.GlassAlert
import app.baybook.ui.design.PageInset
import app.baybook.ui.design.PillButton
import app.baybook.ui.design.RowDivider
import app.baybook.ui.design.TextAction
import app.baybook.ui.design.outset
import app.baybook.ui.design.pressable
import app.baybook.ui.error.describe
import app.baybook.ui.reader.ChapterSearch
import app.baybook.ui.theme.Palette
import app.baybook.ui.voice.title

/** The widest of what is said at the end of a row, growing with the type. */
private val StateWidth = 46.sp

/** One chapter and how much of it is on the phone as sound, in the book's present voice. */
data class SpeechRow(
    val id: String,
    val title: String,
    /** Place in the book, from zero; names the chapter when it has no title. */
    val index: Int,
    /** 0 to 1. Null for a chapter with nothing to say, which cannot be chosen. */
    val saved: Float?,
    /** The voice it is saved in, when that is not the one the book has now. */
    val other: Speaker? = null,
)

/**
 * A book's chapters to be spoken ahead of time and kept, or thrown away again: one list for
 * both, since what is there and what is missing are the same question. Rows are chosen by
 * tapping, the two buttons below act on what is chosen.
 *
 * While [saving] runs, its chapters are what is marked and nothing else can be chosen. Paused,
 * what was left stays chosen, so that going on is one tap.
 */
@Composable
fun SavedSpeechList(
    chapters: List<SpeechRow>,
    currentId: String?,
    /** Whose voice is saved; changed in the reader, where it can be heard. */
    voice: Speaker,
    /** What the book's saved speech takes, in every voice. */
    bytes: Long,
    saving: Saving?,
    onBack: () -> Unit,
    onSave: (Set<String>) -> Unit,
    onPause: () -> Unit,
    onDelete: (Set<String>) -> Unit,
    modifier: Modifier = Modifier,
    initialQuery: String = "",
    initialChosen: Set<String> = emptySet(),
) {
    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf(initialQuery) }
    // What is still to be done of what was asked for.
    val left = saving?.chapters?.toSet().orEmpty().let { asked ->
        chapters.filter { it.id in asked && it.saved != null && it.saved < 1f }
    }
    var chosen by remember {
        mutableStateOf(if (saving?.paused == true) left.mapTo(mutableSetOf()) { it.id } else initialChosen)
    }
    var deleting by remember { mutableStateOf(emptySet<String>()) }
    val running = saving?.paused == false
    val shown = remember(chapters, query) { chapters.finding(query) { context.chapterTitle(it.title, it.index) } }
    val here = (chapters.indexOfFirst { it.id == currentId } - 1).coerceAtLeast(0)
    val listState = rememberLazyListState(if (query.isBlank()) here else 0)
    LaunchedEffect(chapters.isNotEmpty(), query) { listState.scrollToItem(if (query.isBlank()) here else 0) }

    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = PageInset),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // The arrow, as it is seen, on the line everything else begins on.
            Box(Modifier.outset(start = 17.dp, end = 5.dp)) { BackButton(onBack) }
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.saved_speech_title, stringResource(voice.title)),
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                // Always this one line, whatever is going on: a line that came and went would
                // push the whole list about.
                Text(
                    if (saving == null) stringResource(R.string.saved_speech_size, bytes.megabytes)
                    else if (saving.error != null) stringResource(saving.error.describe())
                    else stringResource(
                        if (saving.paused) R.string.saving_speech_paused else R.string.saving_speech,
                        minOf(saving.chapters.size - left.size + 1, saving.chapters.size), saving.chapters.size,
                        ((left.firstOrNull()?.saved ?: 1f) * 100).toInt(), bytes.megabytes,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = Palette.SecondaryLabel,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            // What the list shows, no more: after a search that is what was found.
            val all = shown.filter { it.saved != null }.map { it.id }
            val every = all.isNotEmpty() && chosen.containsAll(all)
            TextAction(
                stringResource(if (every) R.string.select_none else R.string.select_all),
                onClick = { if (!running) chosen = if (every) chosen - all.toSet() else chosen + all },
            )
        }
        ChapterSearch(query, { query = it }, foundNone = shown.isEmpty())
        LazyColumn(state = listState, modifier = Modifier.weight(1f).fillMaxWidth()) {
            itemsIndexed(shown, key = { _, row -> row.id }) { index, row ->
                SpeechRowItem(
                    row = row,
                    chosen = if (running) row in left else row.id in chosen,
                    enabled = !running && row.saved != null,
                    onClick = { chosen = if (row.id in chosen) chosen - row.id else chosen + row.id },
                )
                if (index < shown.lastIndex) RowDivider()
            }
        }
        RowDivider()
        Row(
            Modifier.fillMaxWidth().padding(horizontal = PageInset).padding(top = 10.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            val picked = chapters.filter { it.id in chosen }
            val missing = picked.filter { it.saved != null && it.saved < 1f }.mapTo(mutableSetOf()) { it.id }
            val there = picked.filter { it.other != null || (it.saved ?: 0f) > 0f }.mapTo(mutableSetOf()) { it.id }
            TextAction(
                stringResource(R.string.delete),
                onClick = { deleting = there },
                color = Palette.Destructive,
                leading = true,
                // By day the accent is a red too, and "select all" is in it.
                icon = Icons.Rounded.DeleteOutline,
            )
            // As wide with any of its words, so that it does not jump from one to the next.
            val button = Modifier.widthIn(min = 148.dp)
            when {
                running -> PillButton(stringResource(R.string.pause), modifier = button, onClick = { chosen = left.mapTo(mutableSetOf()) { it.id }; onPause() })
                // Nothing chosen, nothing happens: a button that greyed and lit with every tap
                // on the list was more to look at than the list.
                missing.isEmpty() -> PillButton(stringResource(R.string.save_speech), onClick = {}, modifier = button)
                else -> PillButton(
                    pluralStringResource(R.plurals.save_speech_chapters, missing.size, missing.size),
                    onClick = { onSave(missing); chosen = emptySet() },
                    modifier = button,
                )
            }
        }
    }

    if (deleting.isNotEmpty()) {
        val doomed = deleting
        GlassAlert(
            title = pluralStringResource(R.plurals.delete_speech_title, deleting.size, deleting.size),
            confirm = stringResource(R.string.delete),
            onConfirm = { onDelete(doomed); chosen = chosen - doomed },
            onDismiss = { deleting = emptySet() },
        )
    }
}

@Composable
private fun SpeechRowItem(row: SpeechRow, chosen: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .then(if (enabled) Modifier.pressable(role = Role.Checkbox, onClick = onClick) else Modifier)
            .semantics { selected = chosen }
            .padding(horizontal = PageInset, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Mark(chosen, visible = row.saved != null)
        Text(
            chapterTitle(row.title, row.index),
            style = MaterialTheme.typography.bodyLarge,
            color = if (row.saved == null) Palette.TertiaryLabel else Palette.Label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        val state = when {
            row.saved == null -> stringResource(R.string.chapter_no_text)
            row.saved >= 1f -> stringResource(R.string.speech_saved)
            // Rounded down: 100% is not said before it is true.
            row.other != null -> stringResource(row.other.title)
            row.saved > 0f -> "${(row.saved * 100).toInt().coerceAtLeast(1)}%"
            else -> null
        }
        // A column of its own, kept free where there is nothing to say: every title ends at the
        // same place, and what is saved can be told by running down the right-hand side.
        Text(
            state.orEmpty(),
            style = MaterialTheme.typography.bodySmall,
            color = Palette.SecondaryLabel,
            textAlign = TextAlign.End,
            maxLines = 1,
            modifier = Modifier.widthIn(min = with(LocalDensity.current) { StateWidth.toDp() }),
        )
    }
}

/**
 * Whether a row is chosen: a ring, or a pale disc with a tick, as what is chosen looks
 * everywhere. Not a solid one: a column of those outshone the one button that is solid.
 */
@Composable
private fun Mark(chosen: Boolean, visible: Boolean) {
    Box(
        Modifier
            .size(22.dp)
            .then(
                when {
                    !visible -> Modifier
                    chosen -> Modifier.background(Palette.SecondaryFill, CircleShape)
                    else -> Modifier.border(1.5.dp, Palette.TertiaryLabel, CircleShape)
                }
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (chosen && visible) Icon(Icons.Rounded.Check, null, tint = Palette.Accent, modifier = Modifier.size(16.dp))
    }
}
