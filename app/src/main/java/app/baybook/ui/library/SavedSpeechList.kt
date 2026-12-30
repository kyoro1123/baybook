package app.baybook.ui.library

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.HourglassEmpty
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.baybook.R
import app.baybook.data.speech.SavedSpeech
import app.baybook.data.speech.Saving
import app.baybook.domain.book.finding
import app.baybook.domain.model.Speaker
import app.baybook.domain.model.megabytes
import app.baybook.ui.chapterTitle
import app.baybook.ui.design.AskInPlace
import app.baybook.ui.design.BackButton
import app.baybook.ui.design.MOTION_MS
import app.baybook.ui.design.PageInset
import app.baybook.ui.design.ProgressRing
import app.baybook.ui.design.RowDivider
import app.baybook.ui.design.TextAction
import app.baybook.ui.design.Tick
import app.baybook.ui.design.crossFade
import app.baybook.ui.design.drawerEnter
import app.baybook.ui.design.drawerExit
import app.baybook.ui.design.outset
import app.baybook.ui.design.pressable
import app.baybook.ui.design.scrolledTo
import app.baybook.ui.error.describe
import app.baybook.ui.reader.ChapterSearch
import app.baybook.ui.reader.chapterRow
import app.baybook.ui.reader.opensAt
import app.baybook.ui.theme.Palette
import app.baybook.ui.voice.title

/** One chapter and how much of it is on the phone as sound, in the book's present voice. */
data class SpeechRow(
    val id: String,
    val title: String,
    /** Place in the book, from zero; names the chapter when it has no title. */
    val index: Int,
    /** 0 to 1. Null for a chapter with nothing to say, which cannot be saved. */
    val saved: Float?,
) {
    val started get() = saved != null && saved > 0f
}

/** How many chapters are asked for in one go: an outing's worth of listening. */
private const val SOME = 10

/**
 * A book's chapters to be spoken ahead of time and kept. A row says how its chapter stands;
 * a tap on any of them unfolds the same three things under it ([chapterActions]), one chapter
 * at a time, so nothing starts and nothing goes by a tap alone. What is below the list is for the whole of it, and stays where
 * it is, dimmed, with nothing to do.
 */
@Composable
fun SavedSpeechList(
    chapters: List<SpeechRow>,
    currentId: String?,
    /** Whose voice is saved; changed on the book's sheet. */
    voice: Speaker,
    bookId: String,
    speech: SavedSpeech,
    onBack: () -> Unit,
    onSave: (List<String>) -> Unit,
    onRemove: (Set<String>) -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    modifier: Modifier = Modifier,
    initialQuery: String = "",
    initiallyOpen: String? = null,
) {
    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf(initialQuery) }
    var opened by rememberSaveable { mutableStateOf(initiallyOpen) }
    var deletingAll by remember { mutableStateOf(false) }
    val saving = speech.saving(bookId)
    val bytes = speech.bytes[bookId] ?: 0
    val asked = saving?.chapters.orEmpty().mapTo(mutableSetOf()) { it.id }
    val shown = remember(chapters, query) { chapters.finding(query) { context.chapterTitle(it.title, it.index) } }
    val here = opensAt(chapters.indexOfFirst { it.id == currentId })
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
                        speech.place, speech.total, speech.percent, bytes.megabytes,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (saving?.error != null) Palette.Destructive else Palette.SecondaryLabel,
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
                    row.id == speech.current?.id -> Sign.Doing
                    row.id in asked -> Sign.Waiting
                    else -> Sign.Missing
                }
                Column {
                    SpeechRowItem(row, sign, going = saving?.paused == false, current = row.id == currentId) {
                        opened = if (opened == row.id) null else row.id
                    }
                    AnimatedVisibility(row.id == opened, enter = drawerEnter(Alignment.Top), exit = drawerExit(Alignment.Top)) {
                        Actions(chapterActions(chapters, row, saving, onSave, onRemove)) { opened = null }
                    }
                }
                // None along the capsule, as in the reader's list.
                val beside = row.id == currentId || shown.getOrNull(index + 1)?.id == currentId
                if (index < shown.lastIndex && !beside) RowDivider()
            }
        }
        RowDivider()
        AskInPlace(
            asking = deletingAll,
            title = stringResource(R.string.delete_speech_all_title),
            message = if (saving != null) stringResource(R.string.delete_speech_all_message) else null,
            onConfirm = { onRemove(chapters.mapTo(mutableSetOf()) { it.id }) },
            onDismiss = { deletingAll = false },
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = PageInset).padding(top = 10.dp, bottom = 8.dp).heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextAction(
                    stringResource(R.string.delete_speech_all),
                    onClick = { deletingAll = true },
                    enabled = bytes > 0 || saving != null,
                    color = Palette.Destructive,
                    leading = true,
                    // By day the accent is a red too.
                    icon = Icons.Rounded.DeleteOutline,
                )
                Spacer(Modifier.weight(1f))
                AnimatedContent(
                    targetState = saving?.paused == true,
                    transitionSpec = { crossFade() },
                    contentAlignment = Alignment.CenterEnd,
                    label = "pause",
                ) { paused ->
                    TextAction(
                        stringResource(if (paused) R.string.resume else R.string.pause),
                        onClick = if (paused) onResume else onPause,
                        enabled = saving != null,
                        color = Palette.Label,
                        icon = if (paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                    )
                }
            }
        }
    }
}

/** One thing that can be done with a chapter. Not possible now, it is dimmed in its place. */
class ChapterAction(val label: String, val enabled: Boolean, val destroys: Boolean = false, val onClick: () -> Unit)

/** Set in from the chapter they belong to, and nothing drawn between them, or they would be three more chapters. */
@Composable
private fun Actions(actions: List<ChapterAction>, onDone: () -> Unit) {
    Column(Modifier.scrolledTo().padding(bottom = 8.dp)) {
        actions.forEach { action ->
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .pressable(enabled = action.enabled) { onDone(); action.onClick() }
                    .padding(start = PageInset + 20.dp, end = PageInset),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(
                    action.label,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (!action.enabled) Palette.TertiaryLabel else if (action.destroys) Palette.Destructive else Palette.Label,
                )
            }
        }
    }
}

/**
 * This one, this one and those after it, or none of it, which also calls off one that is
 * waiting or half done. Chapters saved already are counted
 * among the [SOME] and not made again: from the ninth on, it is the eighteenth that is last.
 * With everything paused, asking for any chapter sets the rest going too.
 */
@Composable
fun chapterActions(
    chapters: List<SpeechRow>,
    row: SpeechRow,
    saving: Saving?,
    onSave: (List<String>) -> Unit,
    onRemove: (Set<String>) -> Unit,
): List<ChapterAction> {
    val asked = saving?.chapters.orEmpty().map { it.id }
    fun canSave(it: SpeechRow) = it.saved != null && it.saved < 1f && (saving?.paused != false || it.id !in asked)
    val some = chapters.dropWhile { it.id != row.id }.filter { it.saved != null }.take(SOME)
    return listOf(
        ChapterAction(stringResource(R.string.save_chapter), canSave(row)) { onSave(listOf(row.id)) },
        ChapterAction(pluralStringResource(R.plurals.save_chapters_from, some.size, some.size), some.any(::canSave)) {
            onSave(some.filter(::canSave).map { it.id })
        },
        ChapterAction(
            stringResource(R.string.delete_chapter_speech),
            enabled = row.started || row.id in asked, destroys = true,
        ) { onRemove(setOf(row.id)) },
    )
}

/** How a chapter stands, at the end of its row, drawn as the downloads in the settings are. */
private enum class Sign { None, Missing, Waiting, Doing, Saved }

@Composable
private fun SpeechRowItem(row: SpeechRow, sign: Sign, going: Boolean, current: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .then(if (sign == Sign.None) Modifier else Modifier.pressable(onClick = onClick))
            .chapterRow(current),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            chapterTitle(row.title, row.index),
            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal),
            color = if (sign == Sign.None) Palette.TertiaryLabel else Palette.Label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Crossfade(sign, animationSpec = tween(MOTION_MS), label = "sign") {
            when (it) {
                Sign.None -> Text(
                    stringResource(R.string.chapter_no_text),
                    style = MaterialTheme.typography.bodySmall,
                    color = Palette.SecondaryLabel,
                )
                // Fainter than the rest, or a long book would be a column of arrows with the
                // ticks lost among them. As seen, both end on the line.
                Sign.Missing -> Icon(
                    Icons.Rounded.ArrowDownward, null, tint = Palette.TertiaryLabel,
                    modifier = Modifier.offset(x = 3.dp).size(20.dp),
                )
                Sign.Waiting -> Icon(
                    Icons.Rounded.HourglassEmpty, stringResource(R.string.speech_waiting), tint = Palette.SecondaryLabel,
                    modifier = Modifier.offset(x = 3.dp).size(20.dp),
                )
                Sign.Doing -> ProgressRing(row.saved ?: 0f, going)
                Sign.Saved -> Tick(stringResource(R.string.speech_saved), Palette.SecondaryLabel)
            }
        }
    }
}
