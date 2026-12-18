package app.baybook.data.repository

import android.content.Context
import android.net.Uri
import app.baybook.data.db.dao.BookDao
import app.baybook.data.db.dao.ChapterIndexDao
import app.baybook.data.db.entity.BookEntity
import app.baybook.data.db.entity.ChapterIndexEntity
import app.baybook.data.db.toDomain
import app.baybook.data.db.entity.toDomain
import app.baybook.data.epub.EpubParser
import app.baybook.domain.error.Codes
import app.baybook.domain.error.AppException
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

@Singleton
class EpubRepository @Inject constructor(
    private val bookDao: BookDao,
    private val chapterIndexDao: ChapterIndexDao,
    private val epubParser: EpubParser,
    @param:ApplicationContext private val context: Context
) {

    /** The last few chapters parsed: moving back and forth must not re-read the EPUB. */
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
        val destFile = epubFileFor(bookId)

        try {
            context.contentResolver.openInputStream(sourceUri)
                ?.use { input -> destFile.outputStream().use { input.copyTo(it) } }
                ?: throw AppException(Codes.EPUB_MALFORMED, "cannot open $sourceUri")
            register(bookId, destFile)
        } catch (e: Exception) {
            // Nothing of a failed import may stay behind. A copied file with no row is
            // picked up by refreshLibrary on every launch and fails there again, forever;
            // a row with no chapters opens to a reader with nothing to show.
            discard(bookId)
            throw e
        }
    }

    private suspend fun discard(bookId: String) {
        runCatching { bookDao.deleteById(bookId) }
        deleteFiles(bookId)
    }

    private fun deleteFiles(bookId: String) {
        epubFileFor(bookId).delete()
        File(context.filesDir, "covers").listFiles { f -> f.nameWithoutExtension == bookId }
            ?.forEach { it.delete() }
    }

    /**
     * Putting the shelf right, once, when it is opened.
     *
     * Two things can be wrong with it. An EPUB may be on disk with no row to go with
     * it, left by an import that died halfway. And a book may have been indexed by an
     * older text pipeline, which is worse for being invisible: nothing fails, the
     * sentence counts are simply off and the highlight no longer lands on the words
     * being spoken.
     */
    suspend fun refreshLibrary() = withContext(Dispatchers.IO) {
        val known = bookDao.allIds().toSet()
        File(context.filesDir, "epubs").listFiles { f -> f.extension == "epub" }
            ?.filter { it.nameWithoutExtension !in known }
            ?.forEach { file ->
                // A file that cannot be registered now never will be — it is protected
                // or broken — so it goes, rather than being retried on every launch.
                runCatching { register(file.nameWithoutExtension, file) }
                    .onFailure { discard(file.nameWithoutExtension) }
            }
        bookDao.indexedBefore(TextPipeline.VERSION)
            .forEach { book -> runCatching { reindex(book) } }
        Unit
    }

    /**
     * Counting a book's chapters again under the current pipeline. Spoken audio needs
     * no clearing: it is addressed by the text it says, so a sentence that changed is
     * simply a different sentence.
     */
    private suspend fun reindex(book: BookEntity) {
        val file = epubFileFor(book.id)
        if (!file.exists()) return
        val chapters = chapterIndexDao.getByBookId(book.id)
        val texts = epubParser.parseAllChapterTexts(file, chapters.map { it.href })
        chapterIndexDao.insertAll(
            chapters.mapIndexed { i, chapter ->
                chapter.copy(sentenceCount = ChapterText.of(texts[i]).sentenceCount)
            }
        )
        synchronized(cache) { cache.keys.removeIf { it.startsWith("${book.id}_") } }
        bookDao.setParseVersion(book.id, TextPipeline.VERSION)
    }

    suspend fun setVoice(bookId: String, voiceId: String) =
        withContext(Dispatchers.IO) { bookDao.setVoice(bookId, voiceId) }

    suspend fun setLanguage(bookId: String, language: Language) =
        withContext(Dispatchers.IO) { bookDao.setLanguage(bookId, language.code) }

    private suspend fun register(bookId: String, file: File): EpubBook {
        val metadata = epubParser.parseBookMetadata(file)
        if (metadata.chapters.isEmpty()) throw AppException(Codes.EPUB_MALFORMED, "empty spine")
        val now = System.currentTimeMillis()
        // Metadata is often wrong, but as an initial value the user can change it beats
        // the device locale — an English book on a Chinese phone would start out mute.
        val language = Language.fromTag(metadata.language) ?: deviceLanguage()
        val book = BookEntity(
            id = bookId,
            title = metadata.title,
            author = metadata.author,
            coverImagePath = metadata.cover?.let { saveCover(bookId, it) },
            importedAt = now,
            language = language.code,
            voiceId = "",
            // Null until actually opened, so the shelf can tell "not started" from "chapter one".
            lastChapterId = null,
            lastOpenedAt = now,
            parseVersion = TextPipeline.VERSION,
        )
        bookDao.insert(book)

        // Counted here, once, rather than asked for later: the chapter list needs every
        // chapter's length at the same moment, and parsing a five-hundred-chapter book
        // to draw a list would be a pause the reader would feel on every open.
        val texts = epubParser.parseAllChapterTexts(file, metadata.chapters.map { it.hrefInZip })
        val chapters = metadata.chapters.mapIndexed { index, chapter ->
            ChapterIndexEntity(
                id = "${bookId}_${chapter.id}",
                bookId = bookId,
                title = chapter.title,
                href = chapter.hrefInZip,
                indexInBook = chapter.indexInBook,
                sentenceCount = ChapterText.of(texts[index]).sentenceCount,
            )
        }
        chapterIndexDao.insertAll(chapters)
        return book.toDomain(chapters)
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
            val text = parsed(bookId, chapterId, entity.href)
            Chapter(
                id = chapterId,
                bookId = bookId,
                title = entity.title,
                indexInBook = entity.indexInBook,
                text = text,
                grouping = text.group(),
            )
        }

    private fun parsed(bookId: String, chapterId: String, href: String): ChapterText =
        synchronized(cache) { cache[chapterId] }
            ?: parse(bookId, href).also { synchronized(cache) { cache[chapterId] = it } }

    private fun parse(bookId: String, href: String): ChapterText =
        ChapterText.of(epubParser.parseChapterTexts(epubFileFor(bookId), href))

    private fun saveCover(bookId: String, cover: EpubParser.Cover): String {
        val dir = File(context.filesDir, "covers").also { it.mkdirs() }
        return File(dir, "$bookId.${cover.extension}").apply { writeBytes(cover.bytes) }.absolutePath
    }

    private fun deviceLanguage(): Language =
        if (java.util.Locale.getDefault().language == "zh") Language.ZH else Language.EN

    private fun epubFileFor(bookId: String): File {
        val dir = File(context.filesDir, "epubs").also { it.mkdirs() }
        return File(dir, "$bookId.epub")
    }
}
