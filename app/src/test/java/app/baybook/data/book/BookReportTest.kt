package app.baybook.data.book

import app.baybook.domain.book.BookCleaner
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Not a check but a report: every book in the repository's `books/` folder (real books,
 * never committed) imported and cleaned, written to `app/build/reports/books/` for a
 * person to read — what was kept, and everything taken out, with the reason.
 * Skipped where the folder is absent, as on CI.
 */
class BookReportTest {

    @Test
    fun `report on the books folder`() {
        val dir = File("../books")
        val files = dir.listFiles()?.filter { it.isFile }?.sortedBy { it.name }.orEmpty()
        assumeTrue("no books folder", files.isNotEmpty())
        val out = File("build/reports/books").apply { deleteRecursively(); mkdirs() }
        val summary = StringBuilder()
        for (file in files) {
            val report = StringBuilder()
            val started = System.nanoTime()
            val result = runCatching {
                val source = BookFiles.read(file, file.name)
                source to BookCleaner.clean(source)
            }
            val ms = (System.nanoTime() - started) / 1_000_000
            result.onFailure { e ->
                summary.appendLine("${file.name}: FAILED ${e.message}")
                return@onFailure
            }
            val (source, clean) = result.getOrNull() ?: continue
            val chars = clean.chapters.sumOf { c -> c.paragraphs.sumOf { it.length } }
            summary.appendLine(
                "${file.name}: ${BookFiles.sniff(file)} \"${source.title}\" / ${source.author}, " +
                    "${source.chapters.size} -> ${clean.chapters.size} chapters, $chars chars, " +
                    "${clean.removed.size} removals, $ms ms",
            )
            report.appendLine("${source.title} / ${source.author} / ${source.language}").appendLine()
            report.appendLine("== Removed, by reason")
            clean.removed.groupBy { it.reason }.forEach { (reason, items) ->
                report.appendLine("-- $reason (${items.size})")
                items.take(REMOVAL_SAMPLES).forEach { report.appendLine("   [${it.chapter.take(20)}] ${it.text.take(120)}") }
            }
            report.appendLine().appendLine("== Chapters")
            clean.chapters.forEachIndexed { i, c ->
                report.appendLine("#$i ${c.title} (${c.paragraphs.size} paragraphs)")
                if (i < DETAIL_CHAPTERS || i >= clean.chapters.size - 2) {
                    c.paragraphs.take(OPENING_LINES).forEach { report.appendLine("   | ${it.take(100)}") }
                }
            }
            File(out, file.nameWithoutExtension.take(40) + "." + file.extension + ".txt").writeText(report.toString())
        }
        File(out, "_summary.txt").writeText(summary.toString())
        println(summary)
    }

    private companion object {
        const val REMOVAL_SAMPLES = 40
        const val DETAIL_CHAPTERS = 6
        const val OPENING_LINES = 8
    }
}
