package app.baybook.domain.book

import app.baybook.domain.model.Book
import app.baybook.domain.model.Language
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
