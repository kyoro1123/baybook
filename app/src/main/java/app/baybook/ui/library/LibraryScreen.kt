package app.baybook.ui.library

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.SwapVert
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.baybook.R
import app.baybook.domain.book.byTitle
import app.baybook.domain.book.matching
import app.baybook.domain.book.startOf
import app.baybook.domain.model.Book
import app.baybook.domain.model.Star
import app.baybook.ui.bookTitle
import app.baybook.ui.design.CornerButtons
import app.baybook.ui.design.CoverArt
import app.baybook.ui.design.FeedbackOverlay
import app.baybook.ui.design.GlassIconButton
import app.baybook.ui.design.GlassScaffold
import app.baybook.ui.design.GlassSearchBar
import app.baybook.ui.design.Haptic
import app.baybook.ui.design.LargeTitle
import app.baybook.ui.design.MOTION_MS
import app.baybook.ui.design.PageInset
import app.baybook.ui.design.PillButton
import app.baybook.ui.design.ShadeReach
import app.baybook.ui.design.StarRow
import app.baybook.ui.design.crossFade
import app.baybook.ui.design.outset
import app.baybook.ui.design.pressable
import app.baybook.ui.design.rememberHaptics
import app.baybook.ui.design.rememberLastNonNull
import app.baybook.ui.design.shadeRoom
import app.baybook.ui.theme.Palette
import app.baybook.ui.voice.VoicePickerViewModel
import app.baybook.ui.voice.VoiceList

/**
 * The shelf: covers in a grid, as a shelf of books looks.
 *
 * A cover is the fastest way to find a book — faster than reading titles down a list —
 * so covers are large and everything else is small. The card itself opens the book;
 * everything else about it is behind ⋯ ([BookSheet]), and only there.
 */
@Composable
fun LibraryScreen(
    onBookOpen: (String) -> Unit,
    onSettingsOpen: () -> Unit,
    viewModel: LibraryViewModel = hiltViewModel(),
    voices: VoicePickerViewModel = hiltViewModel(),
) {
    val shelf by viewModel.shelf.collectAsStateWithLifecycle()
    val importing by viewModel.importing.collectAsStateWithLifecycle()
    val notice by viewModel.notice.collectAsStateWithLifecycle()
    val needsVoice by viewModel.needsVoice.collectAsStateWithLifecycle()
    val voiceDownload by viewModel.voiceDownload.collectAsStateWithLifecycle()
    val update by viewModel.update.collectAsStateWithLifecycle()

    val newsUnread by viewModel.newsUnread.collectAsStateWithLifecycle()
    if (newsUnread) NewsSheet(onDismiss = viewModel::setNewsRead)

    // Every time the shelf comes into view: opening the app, or back from a book.
    LifecycleStartEffect(Unit) {
        viewModel.checkForUpdate()
        onStopOrDispose {}
    }

    val launcher = rememberLauncherForActivityResult(OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) viewModel.import(uris)
    }

    // Null while not searching; an empty string is the open field with nothing typed.
    var query by rememberSaveable { mutableStateOf<String?>(null) }
    var star by rememberSaveable { mutableStateOf<Star?>(null) }
    // Back undoes what narrows the shelf, last the star, before it leaves the app.
    BackHandler(enabled = query != null || star != null) { if (query != null) query = null else star = null }

    // By id, so the sheet shows the book as it is now. A deleted one is still drawn while its
    // sheet slides away.
    var detailsId by rememberSaveable { mutableStateOf<String?>(null) }
    val book = rememberLastNonNull(shelf?.books?.firstOrNull { it.id == detailsId })
    if (detailsId != null && book != null) {
        LaunchedEffect(book.id) { voices.show(book.id) }
        BookSheet(
            book = book,
            onStar = { viewModel.setStar(book.id, it) },
            onLanguage = { viewModel.setLanguage(book.id, it) },
            onDelete = { viewModel.delete(book.id) },
            onDismiss = { detailsId = null },
            voices = { onBack -> VoiceList(voices, onBack) },
            speechNow = {
                val speech by viewModel.savedSpeech.collectAsStateWithLifecycle()
                speech.saving(book.id)?.let {
                    stringResource(if (it.paused) R.string.speech_paused_at else R.string.speech_saving_at, speech.place, speech.total)
                }
            },
        ) { onBack ->
            // Collected here, not above: it changes with every passage saved.
            val speech by viewModel.savedSpeech.collectAsStateWithLifecycle()
            LaunchedEffect(book.id, book.voice) { viewModel.lookAtSpeech(book) }
            // Asked for with the first chapters to be saved: only then is there something to show.
            val notify = rememberLauncherForActivityResult(RequestPermission()) {}
            SavedSpeechList(
                chapters = book.chapters.map {
                    SpeechRow(
                        it.id, it.title, it.index, if (it.sentenceCount == 0) null else speech.parts[it.id] ?: 0f,
                    )
                },
                currentId = book.lastChapterId,
                voice = book.voice.speaker,
                bookId = book.id,
                speech = speech,
                onBack = onBack,
                onSave = {
                    if (Build.VERSION.SDK_INT >= 33) notify.launch(Manifest.permission.POST_NOTIFICATIONS)
                    viewModel.saveSpeech(book, it)
                },
                onRemove = { viewModel.removeSpeech(book, it) },
                onPause = viewModel::pauseSpeech,
                onResume = viewModel::resumeSpeech,
            )
        }
    }

    LibraryContent(
        books = shelf?.books,
        progress = shelf?.progress.orEmpty(),
        importing = importing,
        error = notice?.let { stringResource(it.text, *it.args.toTypedArray()) },
        needsVoice = needsVoice,
        voiceDownload = voiceDownload,
        newVersion = update?.takeIf { it.onShelf }?.release?.toString(),
        onUpdateDismiss = viewModel::dismissUpdate,
        query = query,
        onQuery = { query = it },
        star = star,
        onStar = { star = it },
        byTitle = shelf?.byTitle == true,
        onByTitle = viewModel::setByTitle,
        // Importing shows the whole shelf again: the new books may not match, and seeming
        // not to arrive is worse than the field closing.
        onImport = { if (importing == null) { query = null; star = null; launcher.launch(BOOK_TYPES) } },
        onBookOpen = onBookOpen,
        onBookDetails = { detailsId = it },
        onSettingsOpen = onSettingsOpen,
        onDismissError = viewModel::clearNotice,
    )
}

/** The shelf as a function of its state, so it can be rendered without a device. */
@Composable
fun LibraryContent(
    books: List<Book>?,
    /** Book id to how far through the whole book, 0 to 1. */
    progress: Map<String, Float> = emptyMap(),
    importing: ImportProgress?,
    error: String?,
    needsVoice: Boolean = false,
    /** Percent of the voice downloaded, while it is on its way. */
    voiceDownload: Int? = null,
    /** The release to announce, if there is one. */
    newVersion: String? = null,
    onUpdateDismiss: () -> Unit = {},
    /** What is typed in the search field; null while the field is closed. */
    query: String? = null,
    onQuery: (String?) -> Unit = {},
    /** The star the shelf is narrowed to. */
    star: Star? = null,
    onStar: (Star?) -> Unit = {},
    /** In the order of the names, rather than the last one read first. */
    byTitle: Boolean = false,
    onByTitle: (Boolean) -> Unit = {},
    onImport: () -> Unit,
    onBookOpen: (String) -> Unit,
    onBookDetails: (String) -> Unit,
    onSettingsOpen: () -> Unit,
    onDismissError: () -> Unit,
) {
    val grid = rememberLazyGridState()
    val view = remember(books, query, star, byTitle) { ShelfView.of(books, query, star, byTitle) }
    GlassScaffold(
        topBar = {
            // The bar and the search field fade into each other rather than swapping.
            AnimatedContent(
                targetState = query != null,
                modifier = Modifier.shadeRoom(),
                transitionSpec = { crossFade() },
                label = "search",
            ) { searching ->
                Box(Modifier.padding(ShadeReach)) {
                    if (searching) {
                        GlassSearchBar(
                            query = query.orEmpty(),
                            // What was looked for is read from the top, however far down the search began.
                            onQuery = { grid.requestScrollToItem(0); onQuery(it) },
                            placeholder = stringResource(R.string.search_books_hint),
                            onClose = { onQuery(null) },
                        )
                    } else {
                        CornerButtons(
                            actions = {
                                GlassIconButton(Icons.Rounded.Search, stringResource(R.string.search_books), { onQuery("") })
                                // From the top, where the newest book goes, however far down the shelf is.
                                ImportButton(importing, onClick = { grid.requestScrollToItem(0); onImport() })
                                GlassIconButton(Icons.Outlined.Settings, stringResource(R.string.settings), onSettingsOpen)
                            },
                        )
                    }
                }
            }
        },
        overlay = { padding ->
            AnimatedVisibility(
                visible = byTitle && query == null && view.kind == ShelfKind.Books,
                modifier = Modifier.align(Alignment.CenterEnd)
                    .padding(top = padding.calculateTopPadding()).navigationBarsPadding(),
                enter = fadeIn(tween(MOTION_MS)),
                exit = fadeOut(tween(MOTION_MS)),
            ) {
                LetterBar { letter ->
                    // The very first books are shown with the title and the stars above them.
                    val at = view.books.startOf(letter)
                    grid.requestScrollToItem(if (at == 0) 0 else grid.layoutInfo.totalItemsCount - view.books.size + at)
                }
            }
            FeedbackOverlay(error, onDismiss = onDismissError, padding = padding)
        },
    ) { padding ->
        AnimatedContent(
            targetState = view,
            contentKey = { it.kind },
            transitionSpec = { crossFade() },
            label = "shelf",
        ) { shown ->
            val shelf = shown.books
            when (shown.kind) {
                ShelfKind.Loading -> Box(Modifier.fillMaxSize())
                ShelfKind.Empty -> EmptyLibrary(
                    newVersion = newVersion,
                    onUpdateDismiss = onUpdateDismiss,
                    needsVoice = needsVoice,
                    voiceDownload = voiceDownload,
                    onImport = onImport,
                    onSetup = onSettingsOpen,
                    modifier = Modifier.padding(padding),
                )
                ShelfKind.Books -> LazyVerticalGrid(
                    state = grid,
                    columns = GridCells.Adaptive(minSize = 150.dp),
                    contentPadding = PaddingValues(
                        start = PageInset, end = PageInset,
                        top = padding.calculateTopPadding(),
                        bottom = padding.calculateBottomPadding() + 40.dp,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalArrangement = Arrangement.spacedBy(28.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    // Searching, the field is the heading: a large title would push the
                    // results down under the keyboard. Keyed and animated like the books, so
                    // opening the search fades the title out and the covers slide up after it.
                    item(key = if (query == null) "title" else "search", span = { GridItemSpan(maxLineSpan) }) {
                        Column(Modifier.animateItem()) {
                            if (query == null) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    LargeTitle(stringResource(R.string.library), Modifier.weight(1f))
                                    OrderToggle(byTitle, onByTitle)
                                }
                            } else {
                                Spacer(Modifier.height(4.dp))
                            }
                            // All seven, always: the row looks the same whichever books have one.
                            StarRow(star, onStar, Modifier.widthIn(max = 400.dp))
                        }
                    }
                    if (newVersion != null && query == null) {
                        item(key = "update", span = { GridItemSpan(maxLineSpan) }) {
                            UpdateRow(newVersion, onSettingsOpen, onUpdateDismiss, Modifier.animateItem())
                        }
                    }
                    if (needsVoice && query == null) {
                        item(key = "voice", span = { GridItemSpan(maxLineSpan) }) {
                            VoiceSetupRow(voiceDownload, onSettingsOpen, Modifier.animateItem())
                        }
                    }
                    // On the same page as the books, so the stars stay under the finger.
                    if (shelf.isEmpty()) {
                        item(key = "none", span = { GridItemSpan(maxLineSpan) }) { NoMatch(shown.query, Modifier.animateItem()) }
                    }
                    items(shelf, key = { it.id }) { book ->
                        // Narrowing the shelf, books fade out and the rest slide into the gaps;
                        // an imported book fades in rather than appearing.
                        BookTile(
                            modifier = Modifier.animateItem(),
                            book = book,
                            progress = progress[book.id] ?: 0f,
                            onOpen = { onBookOpen(book.id) },
                            onDetails = { onBookDetails(book.id) },
                        )
                    }
                }
            }
        }
    }
}

/** What the shelf area shows; [ShelfView.kind] decides when it cross-fades. */
private enum class ShelfKind { Loading, Books, Empty }

private data class ShelfView(val kind: ShelfKind, val books: List<Book>, val query: String) {
    companion object {
        fun of(books: List<Book>?, query: String?, star: Star?, byTitle: Boolean): ShelfView {
            val q = query.orEmpty()
            val kind = when {
                books == null -> ShelfKind.Loading
                books.isEmpty() -> ShelfKind.Empty
                else -> ShelfKind.Books
            }
            val shown = books.orEmpty().matching(q, star)
            return ShelfView(kind, if (byTitle) shown.byTitle() else shown, q)
        }
    }
}

/** How the shelf is ordered; a tap changes to the other way. */
@Composable
private fun OrderToggle(byTitle: Boolean, onByTitle: (Boolean) -> Unit) {
    val haptic = rememberHaptics()
    Row(
        Modifier.heightIn(min = 44.dp).pressable { haptic(Haptic.Tick); onByTitle(!byTitle) },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(Icons.Rounded.SwapVert, stringResource(R.string.shelf_order), Modifier.size(18.dp), tint = Palette.Accent)
        AnimatedContent(byTitle, transitionSpec = { crossFade() }, contentAlignment = Alignment.CenterEnd, label = "order") {
            Text(
                stringResource(if (it) R.string.shelf_by_title else R.string.shelf_recent),
                style = MaterialTheme.typography.bodyMedium,
                color = Palette.Accent,
                maxLines = 1,
            )
        }
    }
}

/** While several books come in, which of them: "3/12". A single one just turns. */
@Composable
private fun ImportButton(importing: ImportProgress?, onClick: () -> Unit) {
    AnimatedContent(importing, transitionSpec = { crossFade() }, contentKey = { it != null }, label = "import") { busy ->
        if (busy == null) {
            GlassIconButton(Icons.Rounded.Add, stringResource(R.string.import_book), onClick)
        } else {
            val label = stringResource(R.string.importing)
            Box(
                Modifier.height(44.dp).widthIn(min = 44.dp).padding(horizontal = 4.dp)
                    .semantics { contentDescription = label },
                contentAlignment = Alignment.Center,
            ) {
                if (busy.total == 1) {
                    CircularProgressIndicator(Modifier.size(20.dp), color = Palette.Label, strokeWidth = 2.dp)
                } else {
                    Text("${busy.at}/${busy.total}", style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BookTile(book: Book, progress: Float, onOpen: () -> Unit, onDetails: () -> Unit, modifier: Modifier = Modifier) {
    // The name answers a finger just as the cover does.
    val opens = Modifier.pressable(label = stringResource(R.string.start_listening), onClick = onOpen)
    // Each line is held to its style's line height. Left to itself a line is as tall as
    // its font, and a Latin title and a Chinese one are a few pixels apart, so a row of
    // cards would not end level.
    val titleStyle = MaterialTheme.typography.titleSmall
    val captionStyle = MaterialTheme.typography.bodySmall
    val titleLine = with(LocalDensity.current) { titleStyle.lineHeight.toDp() }
    val captionLine = with(LocalDensity.current) { captionStyle.lineHeight.toDp() }
    Column(modifier) {
        CoverArt(
            title = bookTitle(book.title),
            path = book.coverImagePath,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .then(opens),
            star = book.star,
        )
        Spacer(Modifier.height(10.dp))
        // On top, so that the dots have their whole target and the line below does not take half of it.
        Row(Modifier.zIndex(1f), verticalAlignment = Alignment.CenterVertically) {
            // One line, so every card in a row ends at the same height whatever its
            // title; a title too long for it scrolls through once instead of being cut
            // to "…". Once: every frame of it draws the whole shelf again, glass and all.
            Text(
                bookTitle(book.title),
                style = titleStyle,
                maxLines = 1,
                modifier = Modifier
                    .weight(1f)
                    .then(opens)
                    .height(titleLine)
                    .wrapContentHeight(Alignment.CenterVertically, unbounded = true)
                    .basicMarquee(iterations = 1, initialDelayMillis = 1_500),
            )
            GlassIconButton(
                Icons.Rounded.MoreHoriz, stringResource(R.string.book_details), onDetails,
                // No taller than the title it stands beside, though a finger has the full 44dp.
                Modifier.padding(start = 8.dp).outset(end = 3.dp).size(20.dp).wrapContentSize(unbounded = true),
                tint = Palette.SecondaryLabel, iconSize = 20.dp,
            )
        }
        // Where the book was left is the one thing worth saying on a shelf: how far through
        // the whole of it, and which chapter that is. The card's full width, under the dots
        // as well: with large type the chapter was cut off.
        Text(
            if (book.chapterInProgress > 0) {
                stringResource(R.string.book_progress, (progress * 100).toInt(), book.chapterInProgress, book.chapterCount)
            } else {
                pluralStringResource(R.plurals.book_not_started, book.chapterCount, book.chapterCount)
            },
            style = captionStyle,
            color = Palette.SecondaryLabel,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .padding(top = 2.dp)
                .fillMaxWidth()
                .then(opens)
                .height(captionLine)
                .wrapContentHeight(Alignment.CenterVertically, unbounded = true),
        )
    }
}

/**
 * The one step before anything can be heard. A row, not a wizard: the shelf stays
 * usable, and the download goes on in the system's hands while the reader imports.
 */
@Composable
private fun VoiceSetupRow(downloaded: Int?, onSetup: () -> Unit, modifier: Modifier = Modifier) {
    ShelfNotice(
        title = if (downloaded == null) stringResource(R.string.get_voice_model)
        else stringResource(R.string.voice_model_downloading, downloaded),
        hint = stringResource(R.string.voice_model_hint),
        onClick = onSetup,
        modifier = modifier,
    )
}

/** Where to get the new version, which is settings; the cross means not this one. */
@Composable
private fun UpdateRow(version: String, onSetup: () -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    ShelfNotice(
        title = stringResource(R.string.update_title, version),
        hint = stringResource(R.string.update_hint),
        onClick = onSetup,
        modifier = modifier,
        onDismiss = onDismiss,
    )
}

/** Something to do that is not a book, above the covers. With [onDismiss] it can be waved away. */
@Composable
private fun ShelfNotice(
    title: String,
    hint: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onDismiss: (() -> Unit)? = null,
) {
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Palette.TertiaryFill)
            .pressable(label = title, onClick = onClick)
            .padding(horizontal = PageInset),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(vertical = 14.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = Palette.Accent)
            Text(
                hint,
                style = MaterialTheme.typography.bodySmall,
                color = Palette.SecondaryLabel,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        if (onDismiss != null) {
            GlassIconButton(
                Icons.Rounded.Close, stringResource(R.string.update_dismiss), onDismiss,
                Modifier.outset(end = 17.dp), tint = Palette.SecondaryLabel, iconSize = 18.dp,
            )
        }
    }
}

@Composable
private fun NoMatch(query: String, modifier: Modifier = Modifier) {
    Text(
        if (query.isBlank()) stringResource(R.string.star_none) else stringResource(R.string.search_books_none, query.trim()),
        style = MaterialTheme.typography.bodyMedium,
        color = Palette.SecondaryLabel,
        textAlign = TextAlign.Center,
        modifier = modifier.fillMaxWidth().padding(vertical = 48.dp),
    )
}

@Composable
private fun EmptyLibrary(
    newVersion: String?,
    onUpdateDismiss: () -> Unit,
    needsVoice: Boolean,
    voiceDownload: Int?,
    onImport: () -> Unit,
    onSetup: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize().padding(horizontal = PageInset)) {
        LargeTitle(stringResource(R.string.library))
        if (newVersion != null) UpdateRow(newVersion, onSetup, onUpdateDismiss, Modifier.padding(bottom = 12.dp))
        if (needsVoice) VoiceSetupRow(voiceDownload, onSetup)
        Column(
            Modifier.fillMaxWidth().weight(1f),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                Icons.AutoMirrored.Rounded.MenuBook, null,
                tint = Palette.TertiaryLabel,
                modifier = Modifier.size(56.dp),
            )
            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.library_empty), style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(6.dp))
            Text(
                stringResource(R.string.library_empty_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = Palette.SecondaryLabel,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(24.dp))
            PillButton(stringResource(R.string.import_book), onImport, modifier = Modifier.width(200.dp))
            Spacer(Modifier.height(80.dp))
        }
    }
}

/**
 * What the picker offers. Kindle files rarely carry a type of their own — providers hand
 * an AZW3 over as `application/octet-stream` — so that is allowed too; the importer
 * reads the bytes and refuses what it cannot read with a sentence saying so.
 */
private val BOOK_TYPES = arrayOf(
    "application/epub+zip",
    "application/x-mobipocket-ebook",
    "application/vnd.amazon.ebook",
    "application/vnd.amazon.mobi8-ebook",
    "text/plain",
    "application/octet-stream",
)
