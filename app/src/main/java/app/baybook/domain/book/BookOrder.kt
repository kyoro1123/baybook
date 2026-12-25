package app.baybook.domain.book

import android.icu.text.AlphabeticIndex
import android.icu.text.Collator
import android.icu.text.RuleBasedCollator
import android.icu.util.ULocale
import app.baybook.domain.model.Book
import java.util.Locale

/** What names are filed under; # is for those with no letter: numbers, kana. */
const val LETTERS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ#"

/**
 * The shelf by name: under [LETTERS], Chinese by its pinyin, so that one row of letters
 * serves both languages. Within a letter the names are compared to their end, so that files
 * named alike stand together however long the part they share: a site's prefix, a series'
 * name. Nothing is cut off as a prefix, because the words alone do not tell one of those
 * from the other.
 */
fun List<Book>.byTitle(): List<Book> = groupBy { letterOf(it.title) }.toSortedMap().flatMap { (_, books) -> books.sortedWith(byName) }

/** Where a letter's books begin on a shelf [byTitle]; with none, where the next letter's do, or the end. */
fun List<Book>.startOf(letter: Int): Int = indexOfFirst { letterOf(it.title) >= letter }.let { if (it < 0) size else it }

/** The place in [LETTERS]. */
private fun letterOf(title: String): Int =
    LETTERS.indexOf(index.getBucket(index.getBucketIndex(title)).label).let { if (it < 0) LETTERS.lastIndex else it }

/**
 * "2" before "10", and brackets, dashes and spaces not counted: 《三体》, 三体2 and 【三体】全集
 * are neighbours.
 */
private val collator = (Collator.getInstance(ULocale.SIMPLIFIED_CHINESE) as RuleBasedCollator).apply {
    numericCollation = true
    isAlternateHandlingShifted = true
    // "～" and "|" are symbols, not punctuation.
    maxVariable = Collator.ReorderCodes.SYMBOL
}

private val byName = compareBy<Book, String>(collator::compare) { it.title }.thenBy(collator::compare) { it.author.orEmpty() }

private val index: AlphabeticIndex.ImmutableIndex<Any> =
    AlphabeticIndex<Any>(collator).addLabels(Locale.SIMPLIFIED_CHINESE).addLabels(Locale.ENGLISH).buildImmutableIndex()
