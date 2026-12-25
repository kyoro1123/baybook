package app.baybook.domain.book

import android.icu.text.Collator
import android.icu.text.RuleBasedCollator
import android.icu.util.ULocale
import app.baybook.domain.model.Book

/**
 * The shelf by name, letter after letter to the end, so that files named alike stand
 * together however long the part they share: a site's prefix, a series' name. Nothing is
 * cut off as a prefix, because the words alone do not tell one of those from the other.
 */
fun List<Book>.byTitle(): List<Book> =
    sortedWith(compareBy<Book, String>(names) { it.title }.thenBy(names) { it.author.orEmpty() })

/**
 * Chinese by its pinyin, "2" before "10", and brackets, dashes and spaces not counted:
 * 《三体》, 三体2 and 【三体】全集 are neighbours. One order for both languages of the app, as
 * a shelf holds books in both.
 */
private val names: Comparator<String> = (Collator.getInstance(ULocale.SIMPLIFIED_CHINESE) as RuleBasedCollator).apply {
    numericCollation = true
    isAlternateHandlingShifted = true
    // "～" and "|" are symbols, not punctuation.
    maxVariable = Collator.ReorderCodes.SYMBOL
}.freeze().let { collator -> Comparator { a, b -> collator.compare(a, b) } }
