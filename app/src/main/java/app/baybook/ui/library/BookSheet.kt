package app.baybook.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import app.baybook.ui.design.RowDivider
import app.baybook.ui.design.Section
import app.baybook.ui.design.SegmentedControl
import app.baybook.ui.design.StarRow
import app.baybook.ui.design.pressable
import app.baybook.ui.theme.Palette

/**
 * What a book *is*, over the shelf: the star it is marked with, the language it is written
 * in, and whether to keep it. A sheet rather than a page of its own — so few settings are
 * not worth leaving the shelf for, and the shelf stays in sight behind them.
 */
@Composable
fun BookSheet(
    book: Book,
    onStar: (Star?) -> Unit,
    onLanguage: (Language) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    var confirmDelete by remember { mutableStateOf(false) }
    GlassSheet(onDismiss = onDismiss) {
        BookDetails(book, onStar, onLanguage, onDelete = { confirmDelete = true })
        // Inside the sheet so deleting can slide the sheet away, not cut it off.
        if (confirmDelete) {
            GlassAlert(
                title = stringResource(R.string.delete_book_title),
                message = stringResource(R.string.delete_book_message, bookTitle(book.title)),
                confirm = stringResource(R.string.delete),
                onConfirm = { onDelete(); close() },
                onDismiss = { confirmDelete = false },
            )
        }
    }
}

/** The sheet's contents, apart from the sheet, so they can be rendered without a device. */
@Composable
fun BookDetails(book: Book, onStar: (Star?) -> Unit, onLanguage: (Language) -> Unit, onDelete: () -> Unit) {
    Column {
        Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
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
            // Each star has a full target around it: starting further out puts its points in line with the words.
            StarRow(book.star, onStar, Modifier.fillMaxWidth().padding(horizontal = 4.dp))
        }

        // The language decides how the voice reads and which way a translation goes.
        Section(header = stringResource(R.string.book_language), footer = stringResource(R.string.book_language_footer)) {
            SegmentedControl(
                options = Language.entries.map { it.label },
                selected = Language.entries.indexOf(book.language),
                onSelect = { onLanguage(Language.entries[it]) },
            )
        }

        // A row of its own under a hairline, red words and a bin: the bin is what makes it
        // an action rather than one more setting. No fill: a red patch on the glass
        // was the loudest thing in the sheet, for the thing least often wanted.
        Spacer(Modifier.height(12.dp))
        RowDivider(inset = 20.dp)
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .pressable(onClick = onDelete)
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // The bin is narrower than its box; moved over, it stands in line with the words above.
            Icon(
                Icons.Rounded.DeleteOutline, null, tint = Palette.Destructive,
                modifier = Modifier.offset(x = (-4).dp).size(22.dp),
            )
            Text(stringResource(R.string.delete_book), style = MaterialTheme.typography.bodyLarge, color = Palette.Destructive)
        }
    }
}
