package app.baybook.domain.book

import android.app.Application
import app.baybook.domain.model.Book
import app.baybook.domain.model.Language
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** On Robolectric for Android's own collation. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class BookOrderTest {
    private fun book(title: String, author: String? = null) =
        Book(title + author, title, author, null, emptyList(), Language.ZH, "", null)

    private fun assertOrder(vararg titles: String) {
        for (seed in 1..5) {
            assertEquals(titles.toList(), titles.toList().shuffled(java.util.Random(seed.toLong())).map { book(it) }.byTitle().map { it.title })
        }
    }

    @Test fun `books sharing a prefix stand together, then follow what comes after it`() =
        assertOrder("书香门第", "[书香网]白夜行", "[书香网]活着", "[书香网]三体", "无职转生～到了异世界", "无职转生～蛇足篇～")

    @Test fun `marks around a name do not count`() =
        assertOrder("活着", "《三体》", "三体2", "【三体】全集", "围城")

    @Test fun `numbers go by their size`() =
        assertOrder("斗破苍穹 第2部", "斗破苍穹 第10部", "Vol 9", "Vol 11")

    @Test fun `books of one name go by author, then as they were`() {
        val shelf = listOf(book("选集", "鲁迅"), book("选集", "巴金"), book("选集", "鲁迅").copy(id = "again"))
        assertEquals(listOf(shelf[1], shelf[0], shelf[2]), shelf.byTitle())
    }

    @Test fun `Chinese and English share the letters`() {
        assertOrder("白夜行", "斗破苍穹", "Dracula", "《三体》", "三体2", "The Count of Monte Cristo", "围城", "1984", "ノルウェイの森")
    }

    @Test fun `a letter with no books leads to the next one that has some`() {
        val shelf = listOf("斗破苍穹", "Dracula", "【三体】", "1984").map { book(it) }
        assertEquals(listOf(0, 0, 2, 2, 3, 3), "ADESZ#".map { shelf.startOf(LETTERS.indexOf(it)) })
        // Nothing after it: the end.
        assertEquals(3, shelf.take(3).startOf(LETTERS.indexOf('T')))
    }
}
