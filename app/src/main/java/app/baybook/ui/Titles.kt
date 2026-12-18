package app.baybook.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.baybook.R

/*
 * A book or chapter without a name is stored with an empty one; what to call it is a
 * question for the screen, in whichever language the app is showing.
 */

@Composable
fun bookTitle(title: String): String = title.ifEmpty { stringResource(R.string.untitled_book) }

/** [index] is the chapter's place in the book, from zero. */
@Composable
fun chapterTitle(title: String, index: Int): String =
    title.ifEmpty { stringResource(R.string.untitled_chapter, index + 1) }

/** For the places outside Compose that need a name: the system's media controls. */
fun Context.bookTitle(title: String): String = title.ifEmpty { getString(R.string.untitled_book) }

fun Context.chapterTitle(title: String, index: Int): String =
    title.ifEmpty { getString(R.string.untitled_chapter, index + 1) }
