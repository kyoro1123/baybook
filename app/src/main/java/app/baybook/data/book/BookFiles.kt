package app.baybook.data.book

import app.baybook.domain.book.SourceBook
import app.baybook.domain.error.AppException
import app.baybook.domain.error.ErrorCode
import java.io.File
import java.util.zip.ZipFile

/**
 * Which reader a file needs, decided by what is in it rather than what it is called:
 * files reach the app through the system picker, which often hands over a name with no
 * extension, or `application/octet-stream` for an AZW3.
 */
object BookFiles {

    enum class Format { EPUB, MOBI, TXT }

    /**
     * [name] is the file name the reader chose, used as the title when the file carries
     * none. Whatever trips a parser on a damaged file is one answer: it cannot be read.
     */
    fun read(file: File, name: String?): SourceBook {
        val book = try {
            when (sniff(file)) {
                Format.EPUB -> EpubReader.read(file)
                Format.MOBI -> MobiReader.read(file)
                Format.TXT -> TxtReader.read(file)
            }
        } catch (e: AppException) {
            throw e
        } catch (e: Exception) {
            throw AppException(ErrorCode.BOOK_MALFORMED, e.message, e)
        }
        return if (book.title.isEmpty() && name != null) book.copy(title = titleFromName(name)) else book
    }

    /**
     * "《诡秘之主》作者：爱潜水的乌贼.txt" names the book with its author attached. Anything else
     * stays as the file is called: what stands before a dash is as often a site as the book.
     */
    internal fun titleFromName(name: String): String {
        val stem = name.replace(EXTENSION, "").trim()
        return (BOOK_QUOTE.find(stem)?.groupValues?.get(1) ?: stem.substringBefore("作者"))
            .trim(' ', '-', '_').ifEmpty { stem }
    }

    fun sniff(file: File): Format {
        // Not readNBytes: that is API 33.
        val head = file.inputStream().use { input ->
            val buf = ByteArray(HEAD_BYTES)
            var n = 0
            while (n < buf.size) {
                val r = input.read(buf, n, buf.size - n)
                if (r < 0) break
                n += r
            }
            buf.copyOf(n)
        }
        return when {
            head.size >= 4 && head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte() ->
                if (isEpub(file)) Format.EPUB else unsupported(file)
            head.size >= 68 && String(head, 60, 8, Charsets.ISO_8859_1) == MOBI_TYPE -> Format.MOBI
            looksLikeText(head) -> Format.TXT
            else -> unsupported(file)
        }
    }

    /** A zip is an EPUB when it says so; a Word document or a comic archive is a zip too. */
    private fun isEpub(file: File): Boolean = runCatching {
        ZipFile(file).use { it.getEntry("META-INF/container.xml") != null || it.getEntry("mimetype") != null }
    }.getOrDefault(false)

    /**
     * Text has no NUL bytes outside UTF-16, which announces itself with a byte order
     * mark. PDFs, images and other binaries all have them within the first few kilobytes.
     */
    private fun looksLikeText(head: ByteArray): Boolean {
        if (head.size >= 2 && ((head[0] == 0xFF.toByte() && head[1] == 0xFE.toByte()) ||
                (head[0] == 0xFE.toByte() && head[1] == 0xFF.toByte()))
        ) return true
        if (head.size >= 4 && String(head, 0, 4, Charsets.ISO_8859_1) == "%PDF") return false
        return head.isNotEmpty() && head.none { it == 0.toByte() }
    }

    private fun unsupported(file: File): Nothing = throw AppException(ErrorCode.BOOK_UNSUPPORTED, file.name)

    private val EXTENSION = Regex("\\.[A-Za-z0-9]{1,5}$")
    private val BOOK_QUOTE = Regex("《([^》]+)》")

    /** PalmDB type and creator: Mobipocket and Kindle (AZW, AZW3 and their combination). */
    private const val MOBI_TYPE = "BOOKMOBI"
    private const val HEAD_BYTES = 8192
}
