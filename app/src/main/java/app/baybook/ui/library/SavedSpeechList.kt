package app.baybook.ui.library

import androidx.annotation.StringRes
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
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
import app.baybook.ui.design.MOTION_MS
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

/** The widest of what is said beside a row's sign, growing with the type. */
private val StateWidth = 40.sp

/** One chapter and how much of it is on the phone as sound, in the book's present voice. */
data class SpeechRow(
    val id: String,
    val title: String,
    /** Place in the book, from zero; names the chapter when it has no title. */
    val index: Int,
    /** 0 to 1. Null for a chapter with nothing to say, which cannot be saved. */
    val saved: Float?,
    /** The voice it is saved in, when that is not the one the book has now. */
    val other: Speaker? = null,
) {
    val started get() = saved != null && saved > 0f
}

/** What the reader is asked before it is done. */
private sealed interface Question {
    data class SaveAll(val chapters: List<String>) : Question
    data class Remove(val row: SpeechRow) : Question
    data object RemoveAll : Question
}

/**
 * A book's chapters to be spoken ahead of time and kept. A row is wanted or it is not, and a
 * tap turns the one into the other: there is nothing to choose first and act on after, so
 * nothing is left chosen, and no button waits for a choice. What the buttons below do, they do
 * to the whole book, and each is there only while it has something to do.
 */
@Composable
fun SavedSpeechList(
    chapters: List<SpeechRow>,
    currentId: String?,
    /** Whose voice is saved; changed on the book's sheet or in the reader. */
    voice: Speaker,
    /** What the book's saved speech takes, in every voice. */
    bytes: Long,
    saving: Saving?,
    /** The chapter being saved, or paused in. */
    doing: String?,
    onBack: () -> Unit,
    onSave: (List<String>) -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRemove: (Set<String>) -> Unit,
    modifier: Modifier = Modifier,
    initialQuery: String = "",
) {
    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf(initialQuery) }
    var question by remember { mutableStateOf<Question?>(null) }
    val asked = saving?.chapters?.toSet().orEmpty()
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
                    else {
                        val done = chapters.count { it.id in asked && it.saved == 1f }
                        stringResource(
                            if (saving.paused) R.string.saving_speech_paused else R.string.saving_speech,
                            minOf(done + 1, asked.size), asked.size,
                            ((chapters.firstOrNull { it.id == doing }?.saved ?: 0f) * 100).toInt(), bytes.megabytes,
                        )
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = Palette.SecondaryLabel,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        ChapterSearch(query, { query = it }, foundNone = shown.isEmpty())
        LazyColumn(state = listState, modifier = Modifier.weight(1f).fillMaxWidth()) {
            itemsIndexed(shown, key = { _, row -> row.id }) { index, row ->
                val sign = when {
                    row.saved == null -> Sign.None
                    row.saved >= 1f -> Sign.Saved
                    row.id == doing -> Sign.Doing
                    row.id in asked -> Sign.Waiting
                    else -> Sign.Missing
                }
                SpeechRowItem(row, sign) {
                    if (sign == Sign.Missing) onSave(listOf(row.id)) else question = Question.Remove(row)
                }
                if (index < shown.lastIndex) RowDivider()
            }
        }
        RowDivider()
        Row(
            Modifier.fillMaxWidth().padding(horizontal = PageInset).padding(top = 10.dp, bottom = 8.dp).heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (bytes > 0 || saving != null) TextAction(
                stringResource(R.string.delete_speech_all),
                onClick = { question = Question.RemoveAll },
                color = Palette.Destructive,
                leading = true,
                // By day the accent is a red too.
                icon = Icons.Rounded.DeleteOutline,
            )
            Spacer(Modifier.weight(1f))
            // What the list shows, no more: after a search that is what was found.
            val missing = shown.filter { it.saved != null && it.saved < 1f }.map { it.id }
            // As wide with any of its words, so that it does not jump from one to the next.
            val button = Modifier.widthIn(min = 148.dp)
            when {
                saving?.paused == false -> PillButton(stringResource(R.string.pause), onPause, button)
                saving != null -> PillButton(stringResource(R.string.resume), onResume, button)
                missing.isNotEmpty() -> PillButton(stringResource(R.string.save_speech_all), { question = Question.SaveAll(missing) }, button)
            }
        }
    }

    val dismiss = { question = null }
    when (val now = question) {
        null -> {}
        is Question.SaveAll -> GlassAlert(
            title = pluralStringResource(R.plurals.save_speech_title, now.chapters.size, now.chapters.size),
            confirm = stringResource(R.string.save_speech),
            destroys = false,
            onConfirm = { onSave(now.chapters) },
            onDismiss = dismiss,
        )
        is Question.Remove -> if (now.row.saved == 1f) GlassAlert(
            title = stringResource(R.string.delete_speech_title),
            confirm = stringResource(R.string.delete),
            onConfirm = { onRemove(setOf(now.row.id)) },
            onDismiss = dismiss,
        ) else GlassAlert(
            title = stringResource(R.string.stop_speech_title),
            message = if (now.row.started) stringResource(R.string.stop_speech_message) else null,
            confirm = stringResource(R.string.stop_speech),
            destroys = now.row.started,
            onConfirm = { onRemove(setOf(now.row.id)) },
            onDismiss = dismiss,
        )
        Question.RemoveAll -> GlassAlert(
            title = stringResource(R.string.delete_speech_all_title),
            message = if (saving != null) stringResource(R.string.delete_speech_all_message) else null,
            confirm = stringResource(R.string.delete),
            onConfirm = { onRemove(chapters.mapTo(mutableSetOf()) { it.id }) },
            onDismiss = dismiss,
        )
    }
}

/** How a chapter stands, and so what a tap on it does. */
private enum class Sign(val icon: ImageVector?, @param:StringRes val words: Int?) {
    None(null, null),
    Missing(Icons.Rounded.FileDownload, R.string.save_speech),
    Waiting(Icons.Rounded.Schedule, R.string.speech_waiting),
    Doing(null, null),
    Saved(Icons.Rounded.Check, R.string.speech_saved),
}

@Composable
private fun SpeechRowItem(row: SpeechRow, sign: Sign, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .then(if (sign == Sign.None) Modifier else Modifier.pressable(onClick = onClick))
            .padding(horizontal = PageInset, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            chapterTitle(row.title, row.index),
            style = MaterialTheme.typography.bodyLarge,
            color = if (sign == Sign.None) Palette.TertiaryLabel else Palette.Label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        // A column of its own, kept free where there is nothing to say: every title ends at the
        // same place, and what is saved can be told by running down the right-hand side.
        Text(
            when {
                sign == Sign.None -> stringResource(R.string.chapter_no_text)
                // Rounded down: 100% is not said before it is true.
                row.saved != null && row.started && row.saved < 1f -> "${(row.saved * 100).toInt()}%"
                row.other != null && sign != Sign.Saved -> stringResource(row.other.title)
                else -> ""
            },
            style = MaterialTheme.typography.bodySmall,
            color = Palette.SecondaryLabel,
            textAlign = TextAlign.End,
            maxLines = 1,
            modifier = Modifier.widthIn(min = with(LocalDensity.current) { StateWidth.toDp() }),
        )
        // The widest of the signs, as it is seen, ends on the line; the others are centred on it.
        if (sign != Sign.None) Crossfade(sign, Modifier.outset(end = 2.dp), tween(MOTION_MS), label = "sign") {
            Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
                if (it.icon != null) Icon(
                    it.icon, it.words?.let { words -> stringResource(words) },
                    tint = if (it == Sign.Saved) Palette.Label else Palette.SecondaryLabel,
                    modifier = Modifier.size(20.dp),
                ) else CircularProgressIndicator(
                    progress = { row.saved ?: 0f },
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = Palette.Accent,
                    trackColor = Palette.SecondaryFill,
                )
            }
        }
    }
}
