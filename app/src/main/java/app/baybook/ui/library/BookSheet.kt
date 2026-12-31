package app.baybook.ui.library

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.baybook.R
import app.baybook.domain.model.Book
import app.baybook.domain.model.Language
import app.baybook.domain.model.Star
import app.baybook.ui.bookTitle
import app.baybook.ui.design.CoverArt
import app.baybook.ui.design.GlassAlert
import app.baybook.ui.design.GlassSheet
import app.baybook.ui.design.Glyphs
import app.baybook.ui.design.ListRow
import app.baybook.ui.design.PANEL_MOTION_MS
import app.baybook.ui.design.PageInset
import app.baybook.ui.design.RowDivider
import app.baybook.ui.design.Section
import app.baybook.ui.design.SegmentedControl
import app.baybook.ui.design.StarRow
import app.baybook.ui.design.crossFade
import app.baybook.ui.design.outset
import app.baybook.ui.design.pressable
import app.baybook.ui.theme.Palette
import app.baybook.ui.voice.title

/**
 * What a book *is*, over the shelf: the star it is marked with, the language it is written
 * in, who reads it, what of it is saved as speech, and whether to keep it. A sheet rather
 * than a page of its own — so few settings are not worth leaving the shelf for, and the
 * shelf stays in sight behind them.
 */
@Composable
fun BookSheet(
    book: Book,
    onStar: (Star?) -> Unit,
    onLanguage: (Language) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
    /** Who can read it, given the way back. */
    voices: @Composable (onBack: () -> Unit) -> Unit,
    /** How the saving of its speech is going, in a word or two; null when it is not. */
    speechNow: @Composable () -> String?,
    /** The book's chapters to be saved as speech, given the way back. */
    speech: @Composable (onBack: () -> Unit) -> Unit,
) {
    var deleting by remember { mutableStateOf(false) }
    var page by rememberSaveable { mutableStateOf(Page.Book) }
    val back = { page = Page.Book }
    // Clear while it is a few settings, for the look of it; thick once it is a list to be read.
    val thickness by animateFloatAsState(if (page == Page.Speech) 1f else 0f, tween(PANEL_MOTION_MS), label = "glass")
    GlassSheet(onDismiss = onDismiss, scrolls = false, thickness = { thickness }) {
        BackHandler(page != Page.Book, back)
        // The same panel, turned to what a row leads to and grown to hold it: a second
        // sheet over this one would be glass on glass.
        AnimatedContent(
            targetState = page,
            transitionSpec = { crossFade() using SizeTransform(clip = false) { _, _ -> tween(PANEL_MOTION_MS) } },
            label = "book sheet",
        ) { shown ->
            // The chapters scroll by themselves, between their search and their keys.
            if (shown == Page.Speech) speech(back)
            else Box(Modifier.verticalScroll(rememberScrollState())) {
                if (shown == Page.Voices) voices(back)
                else BookDetails(
                    book, onStar, onLanguage, speechNow,
                    onVoices = { page = Page.Voices }, onSpeech = { page = Page.Speech }, onDelete = { deleting = true },
                )
            }
        }
        // Inside the sheet so deleting can slide the sheet away, not cut it off.
        if (deleting) {
            GlassAlert(
                title = stringResource(R.string.delete_book_title),
                message = stringResource(R.string.delete_book_message, bookTitle(book.title)),
                onConfirm = { onDelete(); close() },
                onDismiss = { deleting = false },
            )
        }
    }
}

/** What the sheet shows: the book, or what one of its rows leads to. */
private enum class Page { Book, Voices, Speech }

/** The sheet's contents, apart from the sheet, so they can be rendered without a device. */
@Composable
fun BookDetails(
    book: Book,
    onStar: (Star?) -> Unit,
    onLanguage: (Language) -> Unit,
    speechNow: @Composable () -> String?,
    onVoices: () -> Unit,
    onSpeech: () -> Unit,
    onDelete: () -> Unit,
) {
    Column {
        Row(Modifier.padding(horizontal = PageInset, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            CoverArt(
                title = bookTitle(book.title),
                path = book.coverImagePath,
                modifier = Modifier.width(144.dp).height(216.dp),
                star = book.star,
                grab = true,
            )
            Spacer(Modifier.width(16.dp))
            Column {
                Text(
                    bookTitle(book.title),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                book.author?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = Palette.SecondaryLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(
                    pluralStringResource(R.plurals.chapter_count, book.chapterCount, book.chapterCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = Palette.SecondaryLabel,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }

        Section(header = stringResource(R.string.book_star)) {
            StarRow(book.star, onStar, Modifier.padding(horizontal = PageInset))
        }

        // The language decides how the voice reads and which way a translation goes.
        Section(header = stringResource(R.string.book_language), footer = stringResource(R.string.book_language_footer)) {
            SegmentedControl(
                options = Language.entries.map { it.label },
                selected = Language.entries.indexOf(book.language),
                onSelect = { onLanguage(Language.entries[it]) },
            )
        }

        Spacer(Modifier.height(12.dp))
        RowDivider()
        LeadingRow(stringResource(R.string.voices), stringResource(book.voice.speaker.title), onVoices)
        RowDivider()
        LeadingRow(stringResource(R.string.saved_speech), speechNow(), onSpeech)

        // A row of its own under a hairline, red words and a bin: the bin is what makes it
        // an action rather than one more setting. No fill: a red patch on the glass
        // was the loudest thing in the sheet, for the thing least often wanted.
        RowDivider()
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .pressable(onClick = onDelete)
                .padding(horizontal = PageInset),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                Glyphs.Bin, null, tint = Palette.Destructive,
                modifier = Modifier.outset(start = 4.dp).size(22.dp),
            )
            Text(stringResource(R.string.delete_book), style = MaterialTheme.typography.bodyLarge, color = Palette.Destructive)
        }
    }
}

/** A row that turns the panel to something of its own, saying how that stands. */
@Composable
private fun LeadingRow(title: String, value: String?, onClick: () -> Unit) {
    ListRow(
        title = title,
        value = value,
        trailing = {
            Icon(
                Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Palette.SecondaryLabel,
                modifier = Modifier.outset(end = 8.dp).size(24.dp),
            )
        },
        onClick = onClick,
    )
}
