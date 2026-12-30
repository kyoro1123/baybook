package app.baybook.data.speech

import app.baybook.domain.model.Speaker
import java.io.File

/**
 * The speech a reader asked to have kept, apart from the [SpeechCache] of what was merely
 * heard: nothing here goes until it is deleted by hand, or with its book.
 *
 * A folder for each book, in it one for each chapter, in it a file for each passage. The
 * files are all there is to know: what is saved is counted from them, never written down
 * somewhere else that could come to disagree.
 */
class SavedSpeechFiles(private val root: File) {
    fun get(request: SpeechRequest): File? = file(request)?.takeIf { it.exists() }

    /** Written beside its place and moved there: a reader never sees half a file. */
    fun put(request: SpeechRequest, packed: ByteArray) {
        val file = checkNotNull(file(request)) { "not a passage of a book" }
        file.parentFile?.mkdirs()
        val part = File(file.path + PART)
        try {
            part.writeBytes(packed)
            part.renameTo(file)
        } finally {
            part.delete()
        }
    }

    /** The names of the passages kept of a chapter, in every voice: see [SpeechRequest.keptAs]. */
    fun names(bookId: String, chapterId: String): Set<String> =
        File(root, shelfOf(bookId, chapterId)).list()?.filterNot { it.endsWith(PART) }.orEmpty().toSet()

    fun bytes(bookId: String): Long = File(root, bookId).walk().filter { it.isFile }.sumOf { it.length() }

    fun delete(bookId: String, chapterId: String) {
        File(root, shelfOf(bookId, chapterId)).deleteRecursively()
    }

    fun deleteBook(bookId: String) {
        File(root, bookId).deleteRecursively()
    }

    private fun file(request: SpeechRequest) = request.shelf?.let { File(File(root, it), request.keptAs) }

    companion object {
        private const val PART = ".part"

        /** Whose voice a passage by this name is in. */
        fun speakerOf(name: String): Speaker? = Speaker.entries.firstOrNull { it.id == name.substringBefore('.') }
    }
}
