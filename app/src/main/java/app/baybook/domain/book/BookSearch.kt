package app.baybook.domain.book

import app.baybook.domain.model.Book
import app.baybook.domain.model.Star
import java.text.Normalizer
import java.util.Locale

/**
 * The shelf narrowed to what was typed: every word of [query] somewhere in the title or the
 * author. Case, full-width forms (ＡＢＣ, as Chinese keyboards often type them) and spacing
 * do not count, so "three body" finds "The Three-Body Problem" and "刘慈欣 三体" finds 三体
 * by its author. With a [star], only books marked with it. Order is kept: the shelf's
 * order is the reader's own.
 */
fun List<Book>.matching(query: String, star: Star? = null): List<Book> {
    val words = fold(query).split(' ').filter { it.isNotEmpty() }
    return filter { book ->
        if (star != null && book.star != star) return@filter false
        val text = fold(book.title + " " + book.author.orEmpty())
        words.all { it in text }
    }
}

/** Lower case, full width folded to half width, punctuation read as a space. */
private fun fold(text: String): String =
    Normalizer.normalize(text, Normalizer.Form.NFKC)
        .lowercase(Locale.ROOT)
        .map { if (it.isLetterOrDigit()) it else ' ' }
        .joinToString("")
