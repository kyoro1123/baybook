package app.baybook.data.repository

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import app.baybook.data.book.BookFiles
import app.baybook.data.db.dao.BookDao
import app.baybook.data.db.dao.ChapterIndexDao
import app.baybook.data.db.entity.BookEntity
import app.baybook.data.db.entity.ChapterIndexEntity
import app.baybook.data.db.entity.toDomain
import app.baybook.data.db.toDomain
import app.baybook.domain.book.BookCleaner
import app.baybook.domain.book.Cover
import app.baybook.domain.error.AppException
import app.baybook.domain.error.Codes
import app.baybook.domain.model.Chapter
import app.baybook.domain.model.EpubBook
import app.baybook.domain.model.Language
import app.baybook.domain.text.ChapterText
import app.baybook.domain.text.TextPipeline
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The shelf: every book, whatever format it came in, as cleaned chapters on disk.
 *
 * Import reads the file ([BookFiles]), cleans it ([BookCleaner]) and writes each chapter's
 * paragraphs to a file of its own, so opening a chapter never parses a book again. The
 * original file is kept beside them: a newer text pipeline re-cleans from it, and the
 * reader's progress, stored against stable chapter ids, survives that.
 */
@Singleton
class BookRepository @Inject constructor(
    private val bookDao: BookDao,
    private val chapterIndexDao: ChapterIndexDao,
    @param:ApplicationContext private val context: Context
) {

    /** The last few chapters opened: moving back and forth must not read them from disk again. */
    private val cache = object : LinkedHashMap<String, ChapterText>(4, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, ChapterText>) = size > 3
    }

    /**
     * One book, watched rather than sampled: its voice and language are set on screens
     * the reader can reach and come back from. Emits null once the book is deleted.
     */
    fun observeBook(bookId: String): Flow<EpubBook?> =
        bookDao.observeWithChapters(bookId).map { it?.toDomain() }

    fun observeBooks(): Flow<List<EpubBook>> =
        bookDao.observeAllWithChapters().map { list -> list.map { it.book.toDomain(it.chapters) } }

    suspend fun importBook(sourceUri: Uri): EpubBook = withContext(Dispatchers.IO) {
        val bookId = UUID.randomUUID().toString()
        val destFile = File(sourcesDir(), bookId)

        try {
            context.contentResolver.openInputStream(sourceUri)
                ?.use { input -> destFile.outputStream().use { input.copyTo(it) } }
                ?: throw AppException(Codes.BOOK_MALFORMED, "cannot open $sourceUri")
            register(bookId, destFile, displayName(sourceUri))
        } catch (e: Exception) {
            // Nothing of a failed import may stay behind. A copied file with no row is
            // picked up by refreshLibrary on every launch and fails there again, forever;
            // a row with no chapters opens to a reader with nothing to show.
            discard(bookId)
            throw e
        }
    }

    /** The name the reader sees in the file picker: a TXT has no other title. */
    private fun displayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    private suspend fun discard(bookId: String) {
        runCatching { bookDao.deleteById(bookId) }
        deleteFiles(bookId)
    }

    private fun deleteFiles(bookId: String) {
        sourceFor(bookId)?.delete()
        textDir(bookId).deleteRecursively()
        File(context.filesDir, "covers").listFiles { f -> f.nameWithoutExtension == bookId }
            ?.forEach { it.delete() }
    }

    /**
     * Putting the shelf right, once, when it is opened.
     *
     * Two things can be wrong with it. A book file may be on disk with no row to go with
     * it, left by an import that died halfway. And a book may have been cleaned by an
     * older text pipeline, which is worse for being invisible: nothing fails, the
     * sentence counts are simply off and the highlight no longer lands on the words
     * being spoken.
     */
    suspend fun refreshLibrary() = withContext(Dispatchers.IO) {
        val known = bookDao.allIds().toSet()
        (sourcesDir().listFiles().orEmpty().toList() + legacyDir().listFiles().orEmpty())
            .filter { it.isFile && it.nameWithoutExtension !in known }
            .forEach { file ->
                // A file that cannot be registered now never will be — it is protected
                // or broken — so it goes, rather than being retried on every launch.
                runCatching { register(file.nameWithoutExtension, file, null) }
                    .onFailure { discard(file.nameWithoutExtension) }
            }
        bookDao.indexedBefore(TextPipeline.VERSION)
            .forEach { book -> runCatching { reindex(book) } }
        Unit
    }

    /**
     * Cleaning a book again under the current pipeline. Chapters keep their ids, so
     * progress carries over; ones the new rules leave empty disappear with their rows.
     * Spoken audio needs no clearing: it is addressed by the text it says.
     */
    private suspend fun reindex(book: BookEntity) {
        val file = sourceFor(book.id) ?: return
        val clean = BookCleaner.clean(BookFiles.read(file, null))
        val rows = writeChapters(book.id, clean)
        chapterIndexDao.deleteExcept(book.id, rows.map { it.id })
        chapterIndexDao.insertAll(rows)
        synchronized(cache) { cache.keys.removeIf { it.startsWith("${book.id}_") } }
        bookDao.setParseVersion(book.id, TextPipeline.VERSION)
    }

    suspend fun setVoice(bookId: String, voiceId: String) =
        withContext(Dispatchers.IO) { bookDao.setVoice(bookId, voiceId) }

    suspend fun setLanguage(bookId: String, language: Language) =
        withContext(Dispatchers.IO) { bookDao.setLanguage(bookId, language.code) }

    private suspend fun register(bookId: String, file: File, name: String?): EpubBook {
        val source = BookFiles.read(file, name)
        val clean = BookCleaner.clean(source)
        if (clean.chapters.isEmpty()) throw AppException(Codes.BOOK_MALFORMED, "nothing to read")
        val now = System.currentTimeMillis()
        val book = BookEntity(
            id = bookId,
            title = source.title,
            author = source.author,
            coverImagePath = source.cover?.let { saveCover(bookId, it) },
            importedAt = now,
            // What the file says, else what its text is written in: an English book on a
            // Chinese phone must not start out read by a Chinese voice.
            language = (Language.fromTag(source.language) ?: guessLanguage(clean)).code,
            voiceId = "",
            // Null until actually opened, so the shelf can tell "not started" from "chapter one".
            lastChapterId = null,
            lastOpenedAt = now,
            parseVersion = TextPipeline.VERSION,
        )
        bookDao.insert(book)
        // Counted here, once, rather than asked for later: the chapter list needs every
        // chapter's length at the same moment.
        val rows = writeChapters(bookId, clean)
        chapterIndexDao.insertAll(rows)
        return book.toDomain(rows)
    }

    /** One file per chapter, one paragraph per line; the row points at it by position. */
    private fun writeChapters(bookId: String, clean: BookCleaner.CleanBook): List<ChapterIndexEntity> {
        val dir = textDir(bookId)
        dir.deleteRecursively()
        dir.mkdirs()
        return clean.chapters.mapIndexed { index, chapter ->
            File(dir, "$index.txt").writeText(chapter.paragraphs.joinToString("\n"))
            ChapterIndexEntity(
                id = "${bookId}_${chapter.id}",
                bookId = bookId,
                title = chapter.title,
                href = index.toString(),
                indexInBook = index,
                sentenceCount = ChapterText.of(chapter.paragraphs).sentenceCount,
            )
        }
    }

    private fun guessLanguage(clean: BookCleaner.CleanBook): Language {
        val sample = clean.chapters.asSequence().flatMap { it.paragraphs }.joinToString("").take(LANGUAGE_SAMPLE)
        val cjk = sample.count { it.code in 0x4E00..0x9FFF }
        val latin = sample.count { it in 'a'..'z' || it in 'A'..'Z' }
        return if (cjk * CJK_WEIGHT >= latin) Language.ZH else Language.EN
    }

    /**
     * Removing a book removes everything that only existed because of it; its chapters
     * and progress go with the row. Spoken audio is left to the cache: addressed by text,
     * it may be shared with another copy of the same book, and the size limit retires it.
     */
    suspend fun deleteBook(bookId: String) = withContext(Dispatchers.IO) {
        deleteFiles(bookId)
        bookDao.deleteById(bookId)
        synchronized(cache) { cache.keys.removeIf { it.startsWith("${bookId}_") } }
    }

    suspend fun loadChapter(bookId: String, chapterId: String): Chapter =
        withContext(Dispatchers.IO) {
            val entity = chapterIndexDao.getById(chapterId) ?: error("No chapter $chapterId")
            val text = synchronized(cache) { cache[chapterId] }
                ?: ChapterText.of(readChapter(bookId, entity.href))
                    .also { synchronized(cache) { cache[chapterId] = it } }
            Chapter(
                id = chapterId,
                bookId = bookId,
                title = entity.title,
                indexInBook = entity.indexInBook,
                text = text,
                grouping = text.group(),
            )
        }

    private fun readChapter(bookId: String, href: String): List<String> {
        val file = File(textDir(bookId), "$href.txt")
        if (!file.exists()) return emptyList()
        return file.readText().split('\n').filter { it.isNotEmpty() }
    }

    private fun saveCover(bookId: String, cover: Cover): String {
        val dir = File(context.filesDir, "covers").also { it.mkdirs() }
        return File(dir, "$bookId.${cover.extension}").apply { writeBytes(cover.bytes) }.absolutePath
    }

    /** Book files as imported, named by book id; the format is read from their bytes. */
    private fun sourcesDir(): File = File(context.filesDir, "sources").also { it.mkdirs() }

    /** Where EPUBs lived before other formats came: books imported then stay there. */
    private fun legacyDir(): File = File(context.filesDir, "epubs")

    private fun sourceFor(bookId: String): File? =
        File(sourcesDir(), bookId).takeIf { it.exists() }
            ?: File(legacyDir(), "$bookId.epub").takeIf { it.exists() }

    private fun textDir(bookId: String): File = File(File(context.filesDir, "texts"), bookId)

    private companion object {
        const val LANGUAGE_SAMPLE = 5_000

        /** A Chinese character carries about as much as an English word of four or five letters. */
        const val CJK_WEIGHT = 4
    }
}
