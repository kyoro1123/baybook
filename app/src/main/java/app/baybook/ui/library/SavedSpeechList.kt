package app.baybook.ui.library

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material.icons.rounded.KeyboardDoubleArrowDown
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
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
import app.baybook.ui.design.BackButton
import app.baybook.ui.design.GlassAlert
import app.baybook.ui.design.GlassIconButton
import app.baybook.ui.design.Haptic
import app.baybook.ui.design.KeyButton
import app.baybook.ui.design.MOTION_MS
import app.baybook.ui.design.PageInset
import app.baybook.ui.design.ProgressRing
import app.baybook.ui.design.RowDivider
import app.baybook.ui.design.Tick
import app.baybook.ui.design.outset
import app.baybook.ui.design.pressable
import app.baybook.ui.design.rememberHaptics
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
 * A book's chapters to be spoken ahead of time and kept. A tap on a row only picks it out; what
 * can be done with it is always in the same place, under the list ([Offer]), so nothing starts
 * and nothing goes by touching the list. What is for the whole queue is in the corner. All of it
 * stays where it is, dimmed, with nothing to do.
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
    initiallyPicked: String? = null,
) {
    val context = LocalContext.current
    val haptic = rememberHaptics()
    var query by rememberSaveable { mutableStateOf(initialQuery) }
    // Until something is tapped, the chapter being read.
    var picked by rememberSaveable { mutableStateOf(initiallyPicked) }
    var deletingAll by remember { mutableStateOf(false) }
    val saving = speech.saving(bookId)
    val bytes = speech.bytes[bookId] ?: 0
    val asked = saving?.chapters.orEmpty().mapTo(mutableSetOf()) { it.id }
    val shown = remember(chapters, query) { chapters.finding(query) { context.chapterTitle(it.title, it.index) } }
    // Only one that a search has left in sight: a key is not to act on what cannot be seen.
    val row = shown.firstOrNull { it.id == (picked ?: currentId) && it.saved != null }
    val here = opensAt(chapters.indexOfFirst { it.id == currentId })
    val listState = rememberLazyListState(if (query.isBlank()) here else 0)
    LaunchedEffect(chapters.isNotEmpty(), query) { listState.scrollToItem(if (query.isBlank()) here else 0) }

    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = PageInset),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // The arrow, as it is seen, on the line everything else begins on.
            Box(Modifier.outset(start = 17.dp)) { BackButton(onBack) }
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
            Crossfade(saving?.paused == true, animationSpec = tween(MOTION_MS), label = "pause") { paused ->
                GlassIconButton(
                    if (paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                    stringResource(if (paused) R.string.resume else R.string.pause),
                    onClick = {
                        haptic(if (paused) Haptic.ToggleOn else Haptic.ToggleOff)
                        if (paused) onResume() else onPause()
                    },
                    enabled = saving != null,
                )
            }
            // The bin, as it is seen, ends where the rows end.
            Box(Modifier.outset(end = 15.dp)) {
                GlassIconButton(
                    Icons.Rounded.DeleteOutline,
                    stringResource(R.string.delete_speech_all),
                    onClick = { deletingAll = true },
                    tint = Palette.Destructive,
                    enabled = bytes > 0 || saving != null,
                )
            }
        }
        ChapterSearch(query, { query = it }, foundNone = shown.isEmpty())
        LazyColumn(state = listState, modifier = Modifier.weight(1f).fillMaxWidth()) {
            itemsIndexed(shown, key = { _, it -> it.id }) { index, it ->
                val sign = when {
                    it.saved == null -> Sign.None
                    it.saved >= 1f -> Sign.Saved
                    it.id == speech.current?.id -> Sign.Doing
                    it.id in asked -> Sign.Waiting
                    else -> Sign.Missing
                }
                SpeechRowItem(it, sign, going = saving?.paused == false, current = it.id == currentId, picked = it.id == row?.id) {
                    if (it.id != row?.id) haptic(Haptic.Tick)
                    picked = it.id
                }
                // None along the capsule, as in the reader's list.
                val beside = row != null && (it.id == row.id || shown.getOrNull(index + 1)?.id == row.id)
                if (index < shown.lastIndex && !beside) RowDivider()
            }
        }
        RowDivider()
        Keys(row?.let { offer(chapters, it, saving) }, onSave, onRemove)
    }

    if (deletingAll) GlassAlert(
        title = stringResource(R.string.delete_speech_all_title),
        message = if (saving != null) stringResource(R.string.delete_speech_all_message) else null,
        onConfirm = { onRemove(chapters.mapTo(mutableSetOf()) { it.id }) },
        onDismiss = { deletingAll = false },
    )
}

/** What can be done with a chapter: what saving it, or it and those after it, would add, and whether there is any of it to delete. */
data class Offer(val id: String, val one: List<String>, val some: List<String>, val span: Int, val removable: Boolean)

/**
 * This one, this one and those after it, or none of it, which also calls off one that is
 * waiting or half done. Chapters saved already are counted among the [SOME] and not made
 * again: from the ninth on, it is the eighteenth that is last.
 * With everything paused, asking for any chapter sets the rest going too.
 */
fun offer(chapters: List<SpeechRow>, row: SpeechRow, saving: Saving?): Offer {
    val asked = saving?.chapters.orEmpty().mapTo(mutableSetOf()) { it.id }
    fun List<SpeechRow>.toSave() =
        filter { it.saved != null && it.saved < 1f && (saving?.paused != false || it.id !in asked) }.map { it.id }
    val some = chapters.dropWhile { it.id != row.id }.filter { it.saved != null }.take(SOME)
    return Offer(row.id, listOf(row).toSave(), some.toSave(), some.size, removable = row.started || row.id in asked)
}

/** The three keys under the list, for the chapter picked out in it; none picked, all are dimmed. */
@Composable
private fun Keys(offer: Offer?, onSave: (List<String>) -> Unit, onRemove: (Set<String>) -> Unit) {
    val haptic = rememberHaptics()
    val span = offer?.span ?: SOME
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(top = 10.dp, bottom = 4.dp)) {
        KeyButton(
            Icons.Rounded.ArrowDownward,
            stringResource(R.string.save_chapter_key),
            stringResource(R.string.save_chapter),
            onClick = { haptic(Haptic.Confirm); offer?.let { onSave(it.one) } },
            Modifier.weight(1f),
            enabled = !offer?.one.isNullOrEmpty(),
        )
        KeyButton(
            Icons.Rounded.KeyboardDoubleArrowDown,
            stringResource(R.string.save_chapters_key, span),
            pluralStringResource(R.plurals.save_chapters_from, span, span),
            onClick = { haptic(Haptic.Confirm); offer?.let { onSave(it.some) } },
            Modifier.weight(1f),
            enabled = !offer?.some.isNullOrEmpty(),
        )
        KeyButton(
            Icons.Rounded.DeleteOutline,
            stringResource(R.string.delete_chapter_speech_key),
            stringResource(R.string.delete_chapter_speech),
            onClick = { haptic(Haptic.Confirm); offer?.let { onRemove(setOf(it.id)) } },
            Modifier.weight(1f),
            enabled = offer?.removable == true,
            destroys = true,
        )
    }
}

/** How a chapter stands, at the end of its row, drawn as the downloads in the settings are. */
private enum class Sign { None, Missing, Waiting, Doing, Saved }

@Composable
private fun SpeechRowItem(row: SpeechRow, sign: Sign, going: Boolean, current: Boolean, picked: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .then(if (sign == Sign.None) Modifier else Modifier.pressable(role = Role.RadioButton, onClick = onClick))
            .semantics { selected = picked }
            .chapterRow(current, picked),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            chapterTitle(row.title, row.index),
            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal),
            color = if (sign == Sign.None) Palette.TertiaryLabel else if (current) Palette.Accent else Palette.Label,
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
                    modifier = Modifier.offset(x = 5.dp).size(20.dp),
                )
                Sign.Doing -> ProgressRing(row.saved ?: 0f, going)
                Sign.Saved -> Tick(stringResource(R.string.speech_saved), Palette.SecondaryLabel)
            }
        }
    }
}
