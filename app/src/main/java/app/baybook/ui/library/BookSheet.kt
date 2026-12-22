package app.baybook.ui.library

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import app.baybook.ui.bookTitle
import app.baybook.ui.design.AlertAction
import app.baybook.ui.design.AlertRole
import app.baybook.ui.design.ButtonKind
import app.baybook.ui.design.CoverArt
import app.baybook.ui.design.GlassAlert
import app.baybook.ui.design.GlassSheet
import app.baybook.ui.design.PillButton
import app.baybook.ui.design.Section
import app.baybook.ui.design.SegmentedControl
import app.baybook.ui.theme.Palette

/**
 * What a book *is*, over the shelf: the language it is written in, and whether to keep
 * it. A sheet rather than a page of its own — two settings are not worth leaving the
 * shelf for, and the shelf stays in sight behind them.
 */
@Composable
fun BookSheet(
    book: Book,
    onLanguage: (Language) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    var confirmDelete by remember { mutableStateOf(false) }
    GlassSheet(onDismiss = onDismiss) {
        BookDetails(book, onLanguage, onDelete = { confirmDelete = true })
        // Inside the sheet so deleting can slide the sheet away, not cut it off.
        if (confirmDelete) {
            GlassAlert(
                title = stringResource(R.string.delete_book_title),
                message = stringResource(R.string.delete_book_message, bookTitle(book.title)),
                onDismiss = { confirmDelete = false },
                actions = listOf(
                    AlertAction(stringResource(R.string.cancel), AlertRole.Cancel) { confirmDelete = false },
                    AlertAction(stringResource(R.string.delete), AlertRole.Destructive) {
                        confirmDelete = false
                        onDelete()
                        close()
                    },
                ),
            )
        }
    }
}

/** The sheet's contents, apart from the sheet, so they can be rendered without a device. */
@Composable
fun BookDetails(book: Book, onLanguage: (Language) -> Unit, onDelete: () -> Unit) {
    Column(Modifier.padding(bottom = 20.dp)) {
        Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            CoverArt(
                title = bookTitle(book.title),
                path = book.coverImagePath,
                modifier = Modifier.width(64.dp).height(96.dp),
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
                    color = Palette.TertiaryLabel,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }

        // The language decides how the voice reads and which way a translation goes.
        Section(header = stringResource(R.string.book_language), footer = stringResource(R.string.book_language_footer), bare = true) {
            SegmentedControl(
                options = Language.entries.map { it.label },
                selected = Language.entries.indexOf(book.language),
                onSelect = { onLanguage(Language.entries[it]) },
            )
        }

        // A capsule in the panel's own outline, red: the same kind of control as every
        // other button on glass, and not the primary one — that is never the destructive
        // action. A red word in a list row read as a setting, not as a button.
        PillButton(
            stringResource(R.string.delete_book),
            onDelete,
            kind = ButtonKind.Destructive,
            modifier = Modifier.padding(horizontal = 20.dp).padding(top = 8.dp).fillMaxWidth(),
        )
    }
}
