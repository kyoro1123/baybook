package com.example.readio.ui.book

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.readio.R
import com.example.readio.domain.model.Language
import com.example.readio.ui.design.AlertAction
import com.example.readio.ui.design.AlertRole
import com.example.readio.ui.design.BackButton
import com.example.readio.ui.design.CoverArt
import com.example.readio.ui.design.GlassAlert
import com.example.readio.ui.design.GlassScaffold
import com.example.readio.ui.design.GlassTopBar
import com.example.readio.ui.design.ListRow
import com.example.readio.ui.design.Section
import com.example.readio.ui.design.SegmentedControl
import com.example.readio.ui.theme.Palette

/**
 * What this book *is*: the language it is written in, and whether to keep it. The voice that reads it lives with the player, where it is changed while
 * listening.
 *
 * None of it is a global preference — a Chinese novel does not stop being Chinese
 * because the next book is English — and none of it is navigation. Chapters live in
 * the player, which is where a reader is when they want to move between them.
 */
@Composable
fun BookScreen(
    onBack: () -> Unit,
    viewModel: BookViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val book = state.book
    var confirmDelete by remember { mutableStateOf(false) }

    if (confirmDelete) {
        GlassAlert(
            title = stringResource(R.string.delete_book_title),
            message = stringResource(R.string.delete_book_message, book?.title.orEmpty()),
            onDismiss = { confirmDelete = false },
            actions = listOf(
                AlertAction(stringResource(R.string.cancel), AlertRole.Cancel) { confirmDelete = false },
                AlertAction(stringResource(R.string.delete), AlertRole.Destructive) { confirmDelete = false; viewModel.delete(onBack) },
            ),
        )
    }

    GlassScaffold(
        topBar = { GlassTopBar(navigation = { BackButton(onBack) }) },
    ) { padding ->
        if (book == null) return@GlassScaffold
        LazyColumn(
            contentPadding = PaddingValues(
                top = padding.calculateTopPadding(),
                bottom = padding.calculateBottomPadding() + 40.dp,
            ),
            modifier = Modifier.fillMaxSize(),
        ) {
            item {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    CoverArt(
                        title = book.title,
                        path = book.coverImagePath,
                        modifier = Modifier.width(140.dp).height(210.dp),
                        elevation = 24.dp,
                    )
                    Spacer(Modifier.height(18.dp))
                    Text(book.title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                    book.author?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Palette.SecondaryLabel,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                    Text(
                        pluralStringResource(R.plurals.chapter_count, book.chapterCount, book.chapterCount),
                        style = MaterialTheme.typography.bodySmall,
                        color = Palette.TertiaryLabel,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }

            // The language decides how the voice reads and which way a translation goes,
            // so the reader states it once, here.
            item {
                Section(header = stringResource(R.string.book_language), footer = stringResource(R.string.book_language_footer), bare = true) {
                    SegmentedControl(
                        options = Language.entries.map { it.label },
                        selected = Language.entries.indexOf(book.language),
                        onSelect = { viewModel.setLanguage(Language.entries[it]) },
                    )
                }
            }

            item {
                Section {
                    ListRow(
                        title = stringResource(R.string.delete_book),
                        titleColor = Palette.Destructive,
                        onClick = { confirmDelete = true },
                    )
                }
            }
        }
    }
}

