package app.baybook.domain.book

import app.baybook.domain.book.Block.Heading
import app.baybook.domain.book.Block.Para
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What a narrator would read. Each case is a kind of book, not one book: the rules may
 * only ever be general, and when one cannot tell, the text stays.
 */
class BookCleanerTest {

    // ── Whole sections ────────────────────────────────────────────────────────

    @Test
    fun `sections the book marks or names as apparatus are not read`() {
        val out = clean(
            chapter("Contents", Para("Chapter 1")),
            chapter("版权信息", Para("ISBN 978-7")),
            chapter("图书在版编目（CIP）数据", Para("ISBN 978-7")),
            chapter("版權頁", Para("ISBN 978-7")),
            chapter("Chapter 1", Para("Story.")),
            SourceChapter("x", "Map", listOf(Para("A list.")), skip = true),
        )
        assertEquals(listOf("Chapter 1"), out.chapters.map { it.title })
    }

    @Test
    fun `a heading right above the first of the repeated chapters is their volume`() {
        fun of(vararg heads: String) = SourceChapter(heads.joinToString(), heads.last(), heads.map { Block.Heading(it) } + Para("雪停了。"))
        val out = clean(
            of("罪与罚", "PART I", "CHAPTER I"), of("CHAPTER II"),
            SourceChapter("p", "PART II", listOf(Block.Heading("PART II"))), of("CHAPTER I"), of("CHAPTER II"),
        )
        assertEquals(
            listOf("PART I · CHAPTER I", "PART I · CHAPTER II", "PART II · CHAPTER I", "PART II · CHAPTER II"),
            out.chapters.map { it.title },
        )
    }

    @Test
    fun `chapters of the same name say which volume they are in`() {
        fun part(volume: String, title: String) = SourceChapter("$volume$title", title, listOf(Para("雪停了。")), part = volume)
        val out = clean(part("第一卷", "1"), part("第一卷", "跋"), part("第二卷", "1"))
        assertEquals(listOf("第一卷 · 1", "跋", "第二卷 · 1"), out.chapters.map { it.title })
    }

    @Test
    fun `the Project Gutenberg licence is cut at its markers`() {
        val out = clean(
            chapter(
                "front",
                Para("The Project Gutenberg eBook of Alice"),
                Para("*** START OF THE PROJECT GUTENBERG EBOOK ALICE ***"),
                Heading("CHAPTER I."),
                Para("Alice was beginning."),
            ),
            chapter("back", Para("THE END"), Para("*** END OF THE PROJECT GUTENBERG EBOOK ALICE ***"), Para("Licence.")),
        )
        assertEquals(listOf("CHAPTER I.", "Alice was beginning.", "THE END"), out.chapters.flatMap { it.paragraphs })
    }

    @Test
    fun `without both Gutenberg markers nothing is cut`() {
        val out = clean(chapter("c", Para("*** START OF THE PROJECT GUTENBERG EBOOK X ***"), Para("Story.")))
        assertEquals(2, out.chapters.single().paragraphs.size)
    }

    @Test
    fun `an embedded table of contents goes with its heading and stops at the prose`() {
        val out = clean(
            chapter("c", Heading("目录"), Para("第一章 中国窃贼传奇"), Para("德清县的石匠们"), Para("1768年，中国悲剧性近代的前夜。")),
        )
        assertEquals(listOf("1768年，中国悲剧性近代的前夜。"), out.chapters.single().paragraphs)
    }

    // ── Notes ─────────────────────────────────────────────────────────────────

    @Test
    fun `circled-number notes lose their marker and their body`() {
        val out = clean(
            chapter(
                "c",
                Para("稳定的社会。①然而，妖术的阴影蔓延开来。②"),
                Para("①韩书瑞：《十八世纪中国社会》。"),
                Para("②同上，第100页。"),
                Para("确实如此。"),
            ),
        )
        assertEquals(listOf("稳定的社会。然而，妖术的阴影蔓延开来。", "确实如此。"), out.chapters.single().paragraphs)
    }

    @Test
    fun `a paragraph opening with a circled number that marks nothing stays`() {
        val out = clean(chapter("c", Para("①首先，准备材料。"), Para("②然后，开始。")))
        assertEquals(listOf("首先，准备材料。", "然后，开始。"), out.chapters.single().paragraphs)
    }

    @Test
    fun `bracketed notes are taken out of the sentence`() {
        val out = clean(
            chapter(
                "c",
                Para("即使是009也会落败吧（注：为漫画《人造人009》中登场角色。）。"),
                Para("小的回家（译者注：此处为阴历），往北走。"),
                Para("He left [Translator's note: in French] at once."),
            ),
        )
        assertEquals(
            listOf("即使是009也会落败吧。", "小的回家，往北走。", "He left at once."),
            out.chapters.single().paragraphs,
        )
    }

    // ── Web furniture ─────────────────────────────────────────────────────────

    @Test
    fun `links go wherever they are, and lines that were only a link go whole`() {
        val out = clean(
            chapter(
                "c",
                Para("http://pic.wkcdn.com/pictures/0/112/5838/68932.jpg"),
                Para("故事开始了，详见 www.example.com 。"),
                Para("（记于二○○七年十月） 轻小说文库(http://www.wenku8.com)"),
            ),
        )
        assertEquals(listOf("故事开始了，详见 。", "（记于二○○七年十月） 轻小说文库"), out.chapters.single().paragraphs)
    }

    @Test
    fun `scanning credits are dropped only near the top of a chapter`() {
        val body = (1..10).map { Para("正文第${it}句。") }
        val out = clean(
            chapter("c", *(listOf(Para("台版 转自 轻之国度"), Para("扫图：anzu"), Para("录入：chenlunno1")) + body +
                listOf(Para("录入：这一行在正文深处，不动。"))).toTypedArray()),
        )
        assertEquals(body.map { it.text } + "录入：这一行在正文深处，不动。", out.chapters.single().paragraphs)
    }

    @Test
    fun `a narrator's line that merely mentions tidying stays`() {
        val out = clean(chapter("c", Para("我一边想着这些事情一边整理房间。")))
        assertEquals(1, out.chapters.single().paragraphs.size)
    }

    @Test
    fun `site furniture and requests for votes are not the story`() {
        val out = clean(
            chapter(
                "c",
                Para("斗破苍穹全文阅读,斗破苍穹为爱好者提供斗破苍穹在线阅读"),
                Para("求保底月票，感谢大家！！"),
                Para("萧炎深吸一口气。"),
            ),
        )
        assertEquals(listOf("萧炎深吸一口气。"), out.chapters.single().paragraphs)
    }

    @Test
    fun `a vote request tacked onto a story paragraph goes, the story stays`() {
        val out = clean(
            chapter(
                "c",
                Para("萧炎深吸一口气，转身离去。（今天三更，求月票支持！）"),
                Para("毕竟当手头只剩下电车月票和零钱的时候，我只能走路回家。"),
            ),
        )
        assertEquals(
            listOf("萧炎深吸一口气，转身离去。", "毕竟当手头只剩下电车月票和零钱的时候，我只能走路回家。"),
            out.chapters.single().paragraphs,
        )
    }

    @Test
    fun `a site's sign-off in brackets goes, the line it hangs on stays`() {
        val out = clean(chapter("c", Para("“报复。就从现在开始吧…”(未完待续。如欲知后事如何，请登陆某某网)"), Para("下一段。")))
        assertEquals(listOf("“报复。就从现在开始吧…”", "下一段。"), out.chapters.single().paragraphs)
    }

    @Test
    fun `a bracket that closed before the aside is part of the story`() {
        assertEquals("他（萧炎）转身离去。", BookCleaner.withoutAside("他（萧炎）转身离去。（今天三更（真的），求月票！）"))
    }

    @Test
    fun `a site's name goes, a missing space does not make one`() {
        assertEquals("看", BookCleaner.stripInline("看sobooks.cc"))
        assertEquals("He left.Me too.", BookCleaner.stripInline("He left.Me too."))
    }

    @Test
    fun `a line stamped at the edge of chapter after chapter is a watermark`() {
        val mark = "本文来自 轻小说文库"
        val chapters = (1..6).map { n ->
            chapter("第${n}章", Para(mark), Para("第${n}章的故事，很长很长。"), Para("他点点头。"))
        }
        val out = BookCleaner.clean(SourceBook("t", null, null, chapters))
        assertTrue(out.chapters.all { mark !in it.paragraphs })
        // A short line of the story recurring in every chapter is not one.
        assertTrue(out.chapters.all { "他点点头。" in it.paragraphs })
    }

    @Test
    fun `a picture's placeholder is not read`() {
        val out = clean(chapter("c", Para("[Illustration]"), Para("插图"), Para("第一卷 上 插图"), Para("正文。")))
        assertEquals(listOf("正文。"), out.chapters.single().paragraphs)
    }

    // ── Layout ────────────────────────────────────────────────────────────────

    @Test
    fun `any run of symbols is one scene break, never at a chapter's edge`() {
        val out = clean(chapter("c", Para("◇"), Para("一。"), Para("★ ★ ★"), Para("* * *"), Para("二。"), Para("——")))
        assertEquals(listOf("一。", Block.SCENE_BREAK, "二。"), out.chapters.single().paragraphs)
    }

    @Test
    fun `a heading typed twice is read once`() {
        val out = clean(chapter("c", Heading("第一章 绯红"), Para("第一章　绯红"), Para("痛！")))
        assertEquals(listOf("第一章 绯红", "痛！"), out.chapters.single().paragraphs)
    }

    @Test
    fun `a part title page opens the chapter after it and empty chapters disappear`() {
        val out = clean(
            chapter("cover"),
            chapter("第一部 小丑", Heading("第一部 小丑")),
            chapter("第一章 绯红", Heading("第一章 绯红"), Para("痛！")),
            chapter("blank", Para("◇")),
        )
        assertEquals(listOf("第一章 绯红"), out.chapters.map { it.title })
        assertEquals(listOf("第一部 小丑", "第一章 绯红", "痛！"), out.chapters.single().paragraphs)
    }

    @Test
    fun `a scanner's credit is not read`() {
        val out = clean(chapter("c", Para("扫图：anzu"), Para("正文。")))
        assertEquals(listOf("正文。"), out.chapters.single().paragraphs)
    }

    private fun chapter(title: String, vararg blocks: Block) = SourceChapter(title, title, blocks.toList())

    private fun clean(vararg chapters: SourceChapter) =
        BookCleaner.clean(SourceBook("t", null, null, chapters.toList()))
}
