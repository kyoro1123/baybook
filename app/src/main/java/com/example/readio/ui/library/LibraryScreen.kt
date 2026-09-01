package com.example.readio.ui.library

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.GetContent
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.material3.*
import com.example.readio.ui.common.FeedbackTone
import com.example.readio.ui.common.FeedbackOverlay
import com.example.readio.ui.common.Feedback
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.readio.domain.model.EpubBook
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    onBookOpen: (String) -> Unit,
    onBookDetails: (String) -> Unit,
    onSettingsOpen: () -> Unit,
    viewModel: LibraryViewModel = hiltViewModel()
) {
    val books     by viewModel.books.collectAsStateWithLifecycle()
    val importing by viewModel.importing.collectAsStateWithLifecycle()
    val error     by viewModel.error.collectAsStateWithLifecycle()

    val launcher = rememberLauncherForActivityResult(GetContent()) { uri ->
        uri?.let { viewModel.import(it) }
    }


    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Readio") },
                actions = {
                    IconButton(onClick = onSettingsOpen) {
                        Icon(Icons.Default.Settings, contentDescription = "设置")
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { if (!importing) launcher.launch("application/epub+zip") }) {
                if (importing) {
                    CircularProgressIndicator(
                        modifier    = Modifier.size(24.dp),
                        strokeWidth = 2.dp,
                        color       = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                } else {
                    Icon(Icons.Default.Add, contentDescription = "导入书籍")
                }
            }
        }
    ) { padding ->
        Box(Modifier.fillMaxSize()) {
            if (books.isEmpty()) {
                EmptyLibrary(modifier = Modifier.padding(padding))
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(
                        start  = 16.dp, end    = 16.dp,
                        top    = padding.calculateTopPadding() + 8.dp,
                        bottom = padding.calculateBottomPadding() + 80.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(books, key = { it.id }) { book ->
                        BookCard(
                            book        = book,
                            onClick     = { onBookOpen(book.id) },
                            onDetails   = { onBookDetails(book.id) },
                        )
                    }
                }
            }

            FeedbackOverlay(error?.let { Feedback(it, FeedbackTone.Alarm) }, onDismiss = { viewModel.clearError() })
        }
    }
}

@Composable
private fun BookCard(
    book: EpubBook,
    onClick: () -> Unit,
    onDetails: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape    = RoundedCornerShape(12.dp)
    ) {
        Row(
            modifier              = Modifier.padding(12.dp),
            verticalAlignment     = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Cover(book)

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text       = book.title,
                    style      = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines   = 2,
                    overflow   = TextOverflow.Ellipsis
                )
                book.author?.let {
                    Text(
                        text     = it,
                        style    = MaterialTheme.typography.bodyMedium,
                        color    = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                // Where the book was left is the one thing worth saying on a shelf.
                Text(
                    text  = if (book.chapterInProgress > 0)
                        "第 ${book.chapterInProgress} 章 · 共 ${book.chapterCount} 章"
                    else "${book.chapterCount} 章 · 未开始",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Everything about the book lives one tap away; the card itself just reads.
            IconButton(onClick = onDetails) {
                Icon(
                    Icons.Default.MoreHoriz,
                    contentDescription = "本书详情",
                    tint               = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/** Decodes on IO and caches per path; the library is small enough not to need a loader. */
@Composable
private fun Cover(book: EpubBook) {
    val bitmap by produceState<ImageBitmap?>(null, book.coverImagePath) {
        val path = book.coverImagePath ?: return@produceState
        value = withContext(Dispatchers.IO) {
            runCatching { BitmapFactory.decodeFile(path)?.asImageBitmap() }.getOrNull()
        }
    }
    Box(
        modifier = Modifier
            .size(56.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center
    ) {
        val image = bitmap
        if (image != null) {
            Image(
                bitmap = image,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(
                text = book.title.firstOrNull()?.uppercaseChar()?.toString() ?: "?",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
    }
}

@Composable
private fun EmptyLibrary(modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("还没有书", style = MaterialTheme.typography.titleMedium)
            Text(
                "点击 + 导入 EPUB 文件",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
