package app.baybook.domain.book

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TxtStructureTest {

    // ── Paragraphs ────────────────────────────────────────────────────────────

    @Test
    fun `one indented paragraph per line, the way Chinese web fiction is typed`() {
        val text = "第一章 绯红\n\u3000\u3000痛！\n\u3000\u3000好痛！\n"
        assertEquals(listOf("第一章 绯红", "痛！", "好痛！"), TxtStructure.paragraphs(text))
    }

    @Test
    fun `prose wrapped at a fixed width is joined again, verse stays in lines`() {
        val prose = (1..10).joinToString("\n\n") {
            "Alice was beginning to get very tired of sitting by her\nsister on the bank, and of having nothing to do: once or\ntwice she had peeped."
        }
        val text = "$prose\n\n    How doth the little crocodile\n    Improve his shining tail,\n"
        val paragraphs = TxtStructure.paragraphs(text)
        assertEquals(
            "Alice was beginning to get very tired of sitting by her sister on the bank, and of having nothing to do: once or twice she had peeped.",
            paragraphs.first(),
        )
        assertEquals(listOf("How doth the little crocodile", "Improve his shining tail,"), paragraphs.takeLast(2))
    }

    @Test
    fun `underscores marking emphasis are not read`() {
        assertEquals(listOf("nothing so very remarkable"), TxtStructure.paragraphs("nothing so _very_ remarkable"))
    }

    @Test
    fun `a word broken at a hyphen is not given a space`() {
        val text = List(12) { "They will come to-\nmorrow, or so the old man\nsaid at the gate--\nif it does not rain." }.joinToString("\n\n")
        assertEquals("They will come to-morrow, or so the old man said at the gate--if it does not rain.", TxtStructure.paragraphs(text).first())
    }

    // ── Headings ──────────────────────────────────────────────────────────────

    @Test
    fun `chapter headings in both languages`() {
        listOf("正文 第九章 归来", "☆、第一章 初见", "【第一章】", "第 12 章 归来", "後記", "第一章 绯红", "第十二章　归来", "第3回", "序章", "楔子", "番外 一", "第三话 雨", "第十節", "卷一 青山", "CHAPTER I.", "Chapter Twenty-One", "Chapter 3 The Return", "PART TWO: HOME", "Chapter 12", "Part Two", "BOOK SECOND—THE FALL", "Epilogue")
            .forEach { assertTrue(it, TxtStructure.isHeading(it)) }
    }

    @Test
    fun `sentences that only start like headings are not`() {
        listOf(
            "第二部，我还没想好主角和切入，但我现在脑海里已经出现了一些剧情画面：",
            "Part of the problem was the rain.",
            "Book in hand, she left.",
            "Part two of the plan was simple.",
            "Introduction to the family was a trial.",
            "第一章的内容已经写完了",
            "第一回合他就输了",
            "第一次见面的时候，他就已经知道了这件事情的结局并且一直没有说出口",
        ).forEach { assertFalse(it, TxtStructure.isHeading(it)) }
    }

    // ── Chapters ──────────────────────────────────────────────────────────────

    @Test
    fun `chapters start at headings, with what comes before as an untitled opening`() {
        val book = TxtStructure.of("诡秘之主\n作者：乌贼\n第一章 绯红\n痛！\n第二章 情况\n好痛！\n", "诡秘之主")
        assertEquals(listOf("", "第一章 绯红", "第二章 情况"), book.chapters.map { it.title })
        assertEquals(listOf("第一章 绯红", "痛！"), book.chapters[1].blocks.map { it.text })
        assertTrue(book.chapters[1].blocks.first() is Block.Heading)
    }

    @Test
    fun `without a plain heading, glued ones and numbers that count up will do`() {
        fun titles(vararg heads: String) = TxtStructure.of(heads.joinToString("\n") { "$it\n痛！\n他有 3 个苹果。" }, "t").chapters.map { it.title }
        assertEquals(listOf("第1章归来", "第2章离开"), titles("第1章归来", "第2章离开"))
        assertEquals(listOf("1、归来", "2、离开", "3"), titles("1、归来", "2、离开", "3"))
        assertEquals(listOf(""), titles("1984", "7、归来"))
    }

    @Test
    fun `what a site puts before a heading is no part of the name`() {
        val book = TxtStructure.of("正文 第一章 归来\n痛！\n☆、第二章 离开\n好痛！", "t")
        assertEquals(listOf("第一章 归来", "第二章 离开"), book.chapters.map { it.title })
    }

    @Test
    fun `a numbered list is not chapters`() {
        assertEquals(1, TxtStructure.of("他写道：\n1、米\n2、盐\n3、油\n完了。", "t").chapters.size)
    }

    @Test
    fun `a run of headings with nothing between them is the file's own table of contents`() {
        val book = TxtStructure.of("目录\n第一章 甲\n第二章 乙\n第三章 丙\n第一章 甲\n正文一。\n第二章 乙\n正文二。\n第三章 丙\n正文三。", "t")
        assertTrue(book.chapters.first().skip)
        assertEquals(listOf("第一章 甲", "第二章 乙", "第三章 丙"), book.chapters.filter { !it.skip && it.title.isNotEmpty() }.map { it.title })
    }

    @Test
    fun `a table of contents is dropped to its last line, though a preface follows it`() {
        val book = TxtStructure.of("Chapter 1\nChapter 2\nEpilogue\nA preface.\nChapter 1\nOne.\nChapter 2\nTwo.\nEpilogue\nEnd.", "t")
        assertEquals(listOf("", "Chapter 1", "Chapter 2", "Epilogue"), book.chapters.filter { !it.skip }.map { it.title })
    }

    @Test
    fun `an e-book cut anywhere is cut again at its headings`() {
        fun file(id: String, vararg lines: String) = SourceChapter(id, "西遊記", lines.map { Block.Para(it) })
        val out = TxtStructure.recut(listOf(file("a", "第一回 靈根", "甲。", "第二回 悟徹", "乙。"), file("b", "丙。", "第三回 四海", "丁。")))
        assertEquals(listOf("第一回 靈根", "第二回 悟徹", "第三回 四海"), out.filter { it.blocks.isNotEmpty() }.map { it.title })
        assertEquals(listOf("第二回 悟徹", "乙。", "丙。"), out.first { it.title == "第二回 悟徹" }.blocks.map { it.text })
        val fine = listOf(file("a", "序章", "甲。"), file("b", "乙。"), file("c", "丙。"))
        assertEquals(fine, TxtStructure.recut(fine))
    }

    @Test
    fun `a file with no headings is cut into parts at paragraph boundaries`() {
        val paragraph = "这是一段没有章节标题的文字。".repeat(20)
        val book = TxtStructure.of(List(200) { paragraph }.joinToString("\n"), "t")
        assertTrue(book.chapters.size > 1)
        assertTrue(book.chapters.all { c -> c.blocks.all { it.text == paragraph } })
    }
}
