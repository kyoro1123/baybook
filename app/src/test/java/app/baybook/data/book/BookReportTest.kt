package app.baybook.data.book

import app.baybook.data.speech.cleanForTts
import app.baybook.domain.book.BookCleaner
import app.baybook.domain.text.ChapterText
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Not a check but a report: every book in the repository's `books/` folder (real books,
 * never committed) imported and cleaned, written to `app/build/reports/books/` for a
 * person to read — what was kept, and everything taken out or changed.
 * BAYBOOK_BOOKS names another folder. Skipped where the folder is absent, as on CI.
 */
class BookReportTest {

    @Test
    fun `report on the books folder`() {
        val dir = File(System.getenv("BAYBOOK_BOOKS") ?: "../books")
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
            val kept = clean.chapters.flatMap { it.paragraphs }.toSet()
            val removed = source.chapters.flatMap { c -> c.blocks.map { it.text }.filter { it !in kept }.map { c.title to it } }
            val chars = clean.chapters.sumOf { c -> c.paragraphs.sumOf { it.length } }
            // Every chunk as the voice will get it, with its size in units.
            val chunks = clean.chapters.flatMap { c ->
                val text = ChapterText.of(c.paragraphs)
                val grouping = text.group()
                (0 until grouping.chunkCount).map { k ->
                    val range = grouping.sentenceRange(k)
                    val size = ChapterText.units(text.text, text.sentenceStarts[range.first], text.sentenceStarts[range.last + 1])
                    size to grouping.chunkText(k)
                }
            }
            val short = chunks.filter { it.first < SHORTEST }
            val long = chunks.filter { it.first > LONGEST }
            summary.appendLine(
                "${file.name}: ${BookFiles.sniff(file)} \"${source.title}\" / ${source.author}, " +
                    "${source.chapters.size} -> ${clean.chapters.size} chapters, $chars chars, " +
                    "${removed.size} removals, ${chunks.size} chunks " +
                    "(${short.size} under $SHORTEST, ${long.size} over $LONGEST), $ms ms",
            )
            report.appendLine("${source.title} / ${source.author}").appendLine()
            report.appendLine("== Removed or changed")
            removed.take(REMOVAL_SAMPLES).forEach { (chapter, text) -> report.appendLine("   [${chapter.take(20)}] ${text.take(120)}") }
            report.appendLine().appendLine("== Chunks under $SHORTEST or over $LONGEST units")
            (short + long).take(REMOVAL_SAMPLES).forEach { (size, text) ->
                report.appendLine("   [$size] ${text.replace('\n', '/').take(120)}")
            }
            report.appendLine().appendLine("== Chapters")
            clean.chapters.forEachIndexed { i, c ->
                report.appendLine("#$i ${c.title} (${c.paragraphs.size} paragraphs)")
                if (i < DETAIL_CHAPTERS || i >= clean.chapters.size - 2) {
                    c.paragraphs.take(OPENING_LINES).forEach { report.appendLine("   | ${it.take(100)}") }
                }
            }
            File(out, file.nameWithoutExtension.take(40) + "." + file.extension + ".txt").writeText(report.toString())
            // The opening chunks exactly as the voice receives them, one per line, for
            // listening tests of the speech engine on real text.
            File(out, file.nameWithoutExtension.take(40) + "." + file.extension + ".spoken.txt").writeText(
                chunks.take(SPOKEN_SAMPLES).joinToString("\n") { cleanForTts(it.second).replace('\n', ' ') },
            )
        }
        File(out, "_summary.txt").writeText(summary.toString())
        println(summary)
    }

    private companion object {
        const val REMOVAL_SAMPLES = 200
        const val DETAIL_CHAPTERS = 6
        const val OPENING_LINES = 8
        const val SHORTEST = 40
        const val LONGEST = 160
        const val SPOKEN_SAMPLES = 200
    }
}
