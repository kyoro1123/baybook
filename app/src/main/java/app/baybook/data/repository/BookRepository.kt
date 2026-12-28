package app.baybook.data.repository

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import app.baybook.data.book.BookFiles
import app.baybook.data.db.dao.BookDao
import app.baybook.data.db.dao.ChapterDao
import app.baybook.data.db.entity.BookEntity
import app.baybook.data.db.entity.ChapterEntity
import app.baybook.data.db.entity.toDomain
import app.baybook.data.db.toDomain
import app.baybook.domain.book.BookCleaner
import app.baybook.domain.book.Cover
import app.baybook.domain.error.AppException
import app.baybook.domain.error.ErrorCode
import app.baybook.domain.model.Book
import app.baybook.domain.model.Chapter
import app.baybook.domain.model.Language
import app.baybook.domain.model.Star
import app.baybook.domain.text.ChapterText
import app.baybook.domain.text.TextPipeline
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The shelf: every book, whatever format it came in, as cleaned chapters on disk.
 *
 * Import reads the file ([BookFiles]), cleans it ([BookCleaner]) and writes each chapter's
 * paragraphs to a file of its own, so opening a chapter never parses a book again. The
 * original file is kept beside them: a newer text pipeline re-cleans from it, and the
 * reader's places move along.
 */
@Singleton
class BookRepository @Inject constructor(
    private val bookDao: BookDao,
    private val chapterDao: ChapterDao,
    @param:ApplicationContext private val context: Context,
) {
    private val cleaning = Mutex()

    /**
     * One book, watched rather than sampled: its voice and language are set on screens
     * the reader can reach and come back from. Emits null once the book is deleted.
     */
    fun observeBook(bookId: String): Flow<Book?> =
        bookDao.observeWithChapters(bookId).map { it?.toDomain() }

    fun observeBooks(): Flow<List<Book>> =
        bookDao.observeAllWithChapters().map { list -> list.map { it.toDomain() } }

    suspend fun importBook(sourceUri: Uri): Book = withContext(Dispatchers.IO) {
        val bookId = UUID.randomUUID().toString()
        val destFile = File(sourcesDir(), bookId)

        try {
            context.contentResolver.openInputStream(sourceUri)
                ?.use { input -> destFile.outputStream().use { input.copyTo(it) } }
                ?: throw AppException(ErrorCode.BOOK_MALFORMED, "cannot open $sourceUri")
            if (sourcesDir().listFiles().orEmpty().any { it != destFile && sameBytes(it, destFile) }) {
                throw AppException(ErrorCode.BOOK_DUPLICATE)
            }
            register(bookId, destFile, displayName(sourceUri))
        } catch (e: Exception) {
            // Nothing of a failed import may stay behind. A copied file with no row is
            // picked up by refreshLibrary on every launch and fails there again, forever;
            // a row with no chapters opens to a reader with nothing to show.
            discard(bookId)
            throw if (e is IOException && e.message.orEmpty().contains("ENOSPC")) AppException(ErrorCode.DISK_FULL, cause = e) else e
        }
    }

    private fun sameBytes(a: File, b: File): Boolean {
        if (a.length() != b.length()) return false
        a.inputStream().buffered().use { x ->
            b.inputStream().buffered().use { y ->
                while (true) {
                    val byte = x.read()
                    if (byte != y.read()) return false
                    if (byte < 0) return true
                }
            }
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
        File(sourcesDir(), bookId).delete()
        textDir(bookId).deleteRecursively()
        File(context.filesDir, "covers").listFiles { f -> f.nameWithoutExtension == bookId }
            ?.forEach { it.delete() }
    }

    /**
     * Putting the shelf right, once, when it is opened.
     *
     * Two things can be wrong with it. A book file may be on disk with no row to go with
     * it: left by an import that died halfway, or by a database rebuilt from scratch. And
     * a book may have been cleaned by an older text pipeline, which is worse for being
     * invisible: nothing fails, the sentence counts are simply off and the highlight no
     * longer lands on the words being spoken.
     */
    suspend fun refreshLibrary() = withContext(Dispatchers.IO) {
        val known = bookDao.allIds().toSet()
        sourcesDir().listFiles().orEmpty()
            .filter { it.isFile && it.name !in known }
            .forEach { file ->
                // A protected or broken file goes, rather than being retried on every
                // launch. Anything else (a full disk, the app being closed) says nothing
                // about the book, and it waits for the next time.
                try {
                    register(file.name, file, null)
                } catch (_: AppException) {
                    discard(file.name)
                }
            }
        bookDao.indexedBefore(TextPipeline.VERSION).forEach { bringUpToDate(it) }
    }

    /**
     * Cleans a book again if an older pipeline cleaned it; its places move along (see
     * [BookDao.replaceChapters]). The reader waits for this before it opens a book: one read
     * while its chapters were being replaced would write its place down against the old ones.
     * Spoken audio needs no clearing: it is addressed by the text it says.
     */
    suspend fun bringUpToDate(bookId: String) = withContext(Dispatchers.IO) {
        cleaning.withLock {
            if (bookId !in bookDao.indexedBefore(TextPipeline.VERSION)) return@withLock
            val file = File(sourcesDir(), bookId).takeIf { it.exists() } ?: return@withLock
            try {
                val clean = BookCleaner.clean(BookFiles.read(file, null))
                bookDao.replaceChapters(bookId, writeChapters(bookId, clean), TextPipeline.VERSION)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // It stays readable as it was, and the next launch tries again.
                Log.w(TAG, "cannot clean $bookId again", e)
            }
        }
    }

    suspend fun setVoice(bookId: String, voiceId: String) = bookDao.setVoice(bookId, voiceId)

    suspend fun setStar(bookId: String, star: Star?) = bookDao.setStar(bookId, star?.name)

    suspend fun setLanguage(bookId: String, language: Language) = bookDao.setLanguage(bookId, language.code)

    private suspend fun register(bookId: String, file: File, name: String?): Book {
        val source = BookFiles.read(file, name)
        val clean = BookCleaner.clean(source)
        if (clean.chapters.isEmpty()) throw AppException(ErrorCode.BOOK_MALFORMED, "nothing to read")
        val now = System.currentTimeMillis()
        val book = BookEntity(
            id = bookId,
            title = source.title,
            author = source.author,
            coverImagePath = source.cover?.let { saveCover(bookId, it) },
            importedAt = now,
            // From the text, not from what the file says of itself: conversion tools stamp
            // "en" on Chinese books, and an English voice cannot read those at all.
            language = guessLanguage(clean).code,
            voiceId = "",
            // Null until actually opened, so the shelf can tell "not started" from "chapter one".
            lastChapterId = null,
            lastOpenedAt = now,
            textVersion = TextPipeline.VERSION,
        )
        // Counted here, once, rather than asked for later: the chapter list needs every
        // chapter's length at the same moment. The files go first, so a row never points
        // at a chapter that is not on disk yet.
        val rows = writeChapters(bookId, clean)
        bookDao.insertWithChapters(book, rows)
        return book.toDomain(rows)
    }

    /** One file per chapter, one paragraph per line, named by the chapter's place in the book. */
    private fun writeChapters(bookId: String, clean: BookCleaner.CleanBook): List<ChapterEntity> {
        val dir = textDir(bookId)
        dir.deleteRecursively()
        dir.mkdirs()
        return clean.chapters.mapIndexed { index, chapter ->
            chapterFile(bookId, index).writeText(chapter.paragraphs.joinToString("\n"))
            ChapterEntity(
                id = "${bookId}_${chapter.id}",
                bookId = bookId,
                title = chapter.title,
                index = index,
                sentenceCount = ChapterText.of(chapter.paragraphs).sentenceCount,
            )
        }
    }

    private fun guessLanguage(clean: BookCleaner.CleanBook): Language {
        // Stops at the sample's length: joining the whole book first would copy every
        // paragraph of it to look at the first few pages.
        val sample = buildString {
            for (paragraph in clean.chapters.asSequence().flatMap { it.paragraphs }) {
                append(paragraph, 0, minOf(paragraph.length, LANGUAGE_SAMPLE - length))
                if (length >= LANGUAGE_SAMPLE) break
            }
        }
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
    }

    suspend fun loadChapter(bookId: String, chapterId: String): Chapter =
        withContext(Dispatchers.IO) {
            val entity = chapterDao.get(chapterId) ?: error("No chapter $chapterId")
            val text = ChapterText.of(readChapter(bookId, entity.index))
            Chapter(
                id = chapterId,
                bookId = bookId,
                title = entity.title,
                index = entity.index,
                text = text,
                grouping = text.group(),
            )
        }

    private fun readChapter(bookId: String, index: Int): List<String> {
        val file = chapterFile(bookId, index)
        if (!file.exists()) return emptyList()
        return file.readText().split('\n').filter { it.isNotEmpty() }
    }

    private fun saveCover(bookId: String, cover: Cover): String {
        val dir = File(context.filesDir, "covers").also { it.mkdirs() }
        return File(dir, "$bookId.${cover.extension}").apply { writeBytes(cover.bytes) }.absolutePath
    }

    /** Book files as imported, named by book id; the format is read from their bytes. */
    private fun sourcesDir(): File = File(context.filesDir, "sources").also { it.mkdirs() }

    private fun textDir(bookId: String): File = File(File(context.filesDir, "texts"), bookId)

    private fun chapterFile(bookId: String, index: Int): File = File(textDir(bookId), "$index.txt")

    private companion object {
        const val TAG = "BookRepository"
        const val LANGUAGE_SAMPLE = 5_000

        /** A Chinese character carries about as much as an English word of four or five letters. */
        const val CJK_WEIGHT = 4
    }
}
