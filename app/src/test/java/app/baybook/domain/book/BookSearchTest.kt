package app.baybook.domain.book

import app.baybook.domain.model.Book
import app.baybook.domain.model.Language
import app.baybook.domain.model.Star
import org.junit.Assert.assertEquals
import org.junit.Test

class BookSearchTest {

    private fun book(title: String, author: String? = null) =
        Book(title, title, author, null, emptyList(), Language.ZH, "", null)

    private val shelf = listOf(
        book("三体", "刘慈欣"),
        book("The Three-Body Problem", "Liu Cixin"),
        book("活着", "余华"),
        book("Kafka on the Shore", "Haruki Murakami"),
    )

    private fun titles(query: String) = shelf.matching(query).map { it.title }

    @Test fun `blank query keeps the whole shelf in its order`() {
        assertEquals(shelf.map { it.title }, titles("  "))
    }

    @Test fun `matches part of a Chinese title`() {
        assertEquals(listOf("活着"), titles("活"))
    }

    @Test fun `a star narrows the shelf, together with the words`() {
        val marked = shelf.mapIndexed { i, book -> if (i < 2) book.copy(star = Star.BLUE) else book }
        assertEquals(marked.take(2), marked.matching("", Star.BLUE))
        assertEquals(listOf(marked[0]), marked.matching("刘慈欣", Star.BLUE))
        assertEquals(emptyList<Book>(), marked.matching("活着", Star.BLUE))
        assertEquals(emptyList<Book>(), marked.matching("", Star.RED))
    }

    @Test fun `chapters are found by words of their names`() {
        val names = listOf("第30章 夜行", "第300章 愚者", "第301章 女巫")
        assertEquals(listOf("第300章 愚者"), names.finding("300") { it })
        assertEquals(listOf("第301章 女巫"), names.finding("女巫") { it })
        assertEquals(names, names.finding(" ") { it })
    }

    @Test fun `matches the author`() {
        assertEquals(listOf("三体"), titles("刘慈"))
        assertEquals(listOf("Kafka on the Shore"), titles("murakami"))
    }

    @Test fun `ignores case, punctuation and full width letters`() {
        assertEquals(listOf("The Three-Body Problem"), titles("three body"))
        assertEquals(listOf("Kafka on the Shore"), titles("ＫＡＦＫＡ"))
    }

    @Test fun `every word must match, in title or author`() {
        assertEquals(listOf("三体"), titles("刘慈欣 三体"))
        assertEquals(emptyList<String>(), titles("三体 余华"))
    }
}
