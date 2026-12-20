package app.baybook.data.book

import app.baybook.domain.book.Block
import app.baybook.domain.book.Cover
import app.baybook.domain.book.SourceBook
import app.baybook.domain.book.SourceChapter
import app.baybook.domain.error.AppException
import app.baybook.domain.error.ErrorCode
import org.jsoup.Jsoup
import java.io.File
import java.io.ByteArrayOutputStream
import java.nio.charset.Charset

/**
 * Kindle books: MOBI (version 6), AZW3/KF8 (version 8), and the combination files that
 * carry both. Ported in part from foliate-js `mobi.js` (MIT, see assets/licenses):
 * the PalmDB layout, the EXTH metadata, both compression schemes (PalmDOC LZ77 and
 * HUFF/CDIC) and the trailing bytes each text record carries.
 *
 * Only the text is wanted, which spares most of a full reader:
 * - MOBI 6 is one HTML document cut into chapters at `<mbp:pagebreak>`.
 * - KF8 stores each original XHTML file as a skeleton followed by the fragments that
 *   fill it. A full reader splices fragments into skeletons to rebuild the markup; the
 *   text, though, is already in reading order, and a lenient HTML parser keeps what
 *   follows a skeleton's `</html>` as body text. So each skeleton and its fragments are
 *   parsed as one document, one chapter each, like the files they came from.
 * Encrypted books (Kindle DRM) are refused.
 */
object MobiReader {

    fun read(file: File): SourceBook {
        val pdb = Pdb(file.readBytes())
        var start = 0
        var header = Header(pdb, 0)
        if (header.version < 8) {
            header.exth[EXTH_BOUNDARY]?.let(::uint)?.takeIf { it in 1 until pdb.count }?.let { boundary ->
                runCatching { Header(pdb, boundary) }.getOrNull()?.let {
                    start = boundary
                    header = it
                }
            }
        }
        if (header.encryption != 0) throw AppException(ErrorCode.BOOK_DRM, file.name)

        val decompress = decompressor(pdb, start, header)
        val text = ByteArrayOutputStream()
        for (i in 1..header.textRecords) {
            if (start + i >= pdb.count) break
            text.write(decompress(header.stripTrailing(pdb.record(start + i))))
        }
        var raw = text.toByteArray()
        if (header.version >= 8) header.firstFlowEnd(pdb, start)?.let { end -> raw = raw.copyOf(minOf(end, raw.size)) }
        val html = String(raw, header.charset)

        val sections = if (header.version >= 8) splitKf8(html) else splitMobi6(html)
        val chapters = sections.mapIndexedNotNull { i, section ->
            val body = Jsoup.parse(section.html).body()
            val blocks = HtmlBlocks.of(body)
            if (blocks.isEmpty()) return@mapIndexedNotNull null
            // "CHAPTER I." over "Down the Rabbit-Hole": both lines are the title.
            val heading = blocks.takeWhile { it is Block.Heading }.take(2).joinToString(" ") { it.text }
            SourceChapter(
                id = "m$i",
                title = heading.ifEmpty { blocks.first().text }.take(TITLE_FALLBACK_CHARS),
                blocks = blocks,
                skip = section.skip,
            )
        }
        if (chapters.isEmpty()) throw AppException(ErrorCode.BOOK_MALFORMED, "no text")

        val exthTitle = header.exth[EXTH_TITLE]?.let { String(it, header.charset) }
        return SourceBook(
            title = Jsoup.parse(exthTitle ?: header.title).text().ifBlank { file.nameWithoutExtension },
            author = header.exth[EXTH_CREATOR]?.let { Jsoup.parse(String(it, header.charset)).text() }?.ifBlank { null },
            language = header.exth[EXTH_LANGUAGE]?.let { String(it, header.charset) } ?: header.language,
            cover = cover(pdb, header),
            chapters = chapters,
        )
    }

    private class Section(val html: String, val skip: Boolean = false)

    /** MOBI 6: pagebreaks cut chapters; the guide's `filepos` names the table of contents. */
    private fun splitMobi6(html: String): List<Section> {
        val bytesBefore = { s: String -> s.toByteArray(Charsets.UTF_8).size }
        val tocPos = GUIDE_TOC.find(html)?.groupValues?.get(1)?.toIntOrNull()
        val parts = PAGEBREAK.split(html)
        var offset = 0
        return parts.map { part ->
            // filepos counts bytes; an approximation in characters would misplace it in UTF-8 text.
            val from = offset
            offset += bytesBefore(part)
            Section(part, skip = tocPos != null && tocPos in from until offset && TOC_LINKS.findAll(part).count() > 3)
        }
    }

    /** KF8: each skeleton opens with its own `<?xml …>` or `<html …>`. */
    private fun splitKf8(html: String): List<Section> {
        val starts = SKELETON.findAll(html).map { it.range.first }.toMutableList()
        if (starts.isEmpty() || starts.first() != 0) starts.add(0, 0)
        return starts.mapIndexed { i, s -> Section(html.substring(s, starts.getOrElse(i + 1) { html.length })) }
    }

    private fun cover(pdb: Pdb, header: Header): Cover? {
        val offset = (header.exth[EXTH_COVER] ?: header.exth[EXTH_THUMB])?.let(::uint) ?: return null
        val index = header.firstResource + offset
        if (header.firstResource <= 0 || index >= pdb.count) return null
        val bytes = pdb.record(index)
        val ext = when {
            bytes.size > 3 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() -> "jpg"
            bytes.size > 3 && bytes[0] == 0x89.toByte() && bytes[1] == 'P'.code.toByte() -> "png"
            bytes.size > 3 && bytes[0] == 'G'.code.toByte() && bytes[1] == 'I'.code.toByte() -> "gif"
            else -> return null
        }
        return Cover(bytes, ext)
    }

    // ── PalmDB and headers ────────────────────────────────────────────────────

    private class Pdb(val bytes: ByteArray) {
        val count = u16(bytes, 76)
        private val offsets = IntArray(count) { u32(bytes, 78 + it * 8).toInt() }

        fun record(i: Int): ByteArray {
            val from = offsets[i]
            val to = if (i + 1 < count) offsets[i + 1] else bytes.size
            return bytes.copyOfRange(from, maxOf(from, minOf(to, bytes.size)))
        }
    }

    private class Header(pdb: Pdb, index: Int) {
        private val rec = pdb.record(index)
        val compression = u16(rec, 0)
        val textRecords = u16(rec, 8)
        val encryption = u16(rec, 12)

        init {
            if (rec.size < 24 || String(rec, 16, 4, Charsets.ISO_8859_1) != "MOBI") {
                throw AppException(ErrorCode.BOOK_MALFORMED, "missing MOBI header")
            }
        }

        private val length = u32(rec, 20).toInt()
        val charset: Charset = if (u32(rec, 28) == 65001L) Charsets.UTF_8 else Charset.forName("windows-1252")
        val version = u32(rec, 36).toInt()
        val title: String = run {
            val off = u32(rec, 84).toInt()
            val len = u32(rec, 88).toInt()
            if (off in 0..rec.size && off + len <= rec.size) String(rec, off, len, charset) else ""
        }
        val language: String? = when (rec.getOrNull(95)?.toInt()?.and(0xFF)) {
            4 -> "zh"
            9 -> "en"
            else -> null
        }
        val firstResource = u32(rec, 108).toInt()
        val huffRecord = u32(rec, 112).toInt()
        val huffCount = u32(rec, 116).toInt()
        private val exthFlag = u32(rec, 128)
        private val trailingFlags = if (length >= 0xE4 && rec.size >= 0xF4) u16(rec, 0xF2) else 0
        private val fdst = if (rec.size >= 196) u32(rec, 192).toInt() else -1

        val exth: Map<Int, ByteArray> = if (exthFlag and 0x40L == 0L) emptyMap() else readExth(rec, 16 + length)

        /** Each text record may end with extra data (multibyte overlap, indexing) that is not text. */
        fun stripTrailing(record: ByteArray): ByteArray {
            var size = record.size
            var flags = trailingFlags shr 1
            while (flags != 0) {
                if (flags and 1 == 1) size -= varLenFromEnd(record, size)
                flags = flags shr 1
            }
            if (trailingFlags and 1 == 1 && size > 0) size -= (record[size - 1].toInt() and 0x3) + 1
            return record.copyOf(size.coerceIn(0, record.size))
        }

        /** KF8 keeps stylesheets and SVG after the text in later "flows"; only flow 0 is the book. */
        fun firstFlowEnd(pdb: Pdb, start: Int): Int? {
            if (fdst <= 0 || start + fdst >= pdb.count) return null
            val rec = pdb.record(start + fdst)
            if (rec.size < 20 || String(rec, 0, 4, Charsets.ISO_8859_1) != "FDST") return null
            return u32(rec, 16).toInt()
        }
    }

    private fun readExth(rec: ByteArray, at: Int): Map<Int, ByteArray> {
        if (at + 12 > rec.size || String(rec, at, 4, Charsets.ISO_8859_1) != "EXTH") return emptyMap()
        val out = HashMap<Int, ByteArray>()
        var pos = at + 12
        repeat(u32(rec, at + 8).toInt()) {
            if (pos + 8 > rec.size) return out
            val type = u32(rec, pos).toInt()
            val len = u32(rec, pos + 4).toInt()
            if (len < 8 || pos + len > rec.size) return out
            out.putIfAbsent(type, rec.copyOfRange(pos + 8, pos + len))
            pos += len
        }
        return out
    }

    // ── Decompression ─────────────────────────────────────────────────────────

    private fun decompressor(pdb: Pdb, start: Int, header: Header): (ByteArray) -> ByteArray = when (header.compression) {
        1 -> { b -> b }
        2 -> ::palmDoc
        17480 -> Huff(pdb, start, header)::decompress
        else -> throw AppException(ErrorCode.BOOK_MALFORMED, "compression ${header.compression}")
    }

    /** PalmDOC: LZ77 with literals, back-references and space+character pairs. */
    internal fun palmDoc(input: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(input.size * 2)
        var buf = ByteArray(0)
        var n = 0
        fun push(b: Int) {
            if (n == buf.size) buf = buf.copyOf(maxOf(64, buf.size * 2))
            buf[n++] = b.toByte()
        }
        var i = 0
        while (i < input.size) {
            val c = input[i].toInt() and 0xFF
            when {
                c == 0 -> push(0)
                c <= 8 -> {
                    for (k in 1..c) if (i + k < input.size) push(input[i + k].toInt())
                    i += c
                }
                c <= 0x7F -> push(c)
                c <= 0xBF -> {
                    val next = if (i + 1 < input.size) input[i + 1].toInt() and 0xFF else 0
                    i++
                    val pair = (c shl 8) or next
                    val distance = (pair and 0x3FFF) ushr 3
                    val length = (pair and 0x7) + 3
                    repeat(length) { push(if (distance in 1..n) buf[n - distance].toInt() else 0) }
                }
                else -> {
                    push(0x20)
                    push(c xor 0x80)
                }
            }
            i++
        }
        out.write(buf, 0, n)
        return out.toByteArray()
    }

    /** HUFF/CDIC: Huffman codes into a dictionary whose entries may themselves be compressed. */
    private class Huff(pdb: Pdb, start: Int, header: Header) {
        private val found = BooleanArray(256)
        private val codeLen = IntArray(256)
        private val value1 = LongArray(256)
        private val minCode = LongArray(33)
        private val maxCode = LongArray(33)
        private val dictionary = mutableListOf<ByteArray>()
        private val done = mutableListOf<Boolean>()

        init {
            val huff = pdb.record(start + header.huffRecord)
            if (String(huff, 0, 4, Charsets.ISO_8859_1) != "HUFF") throw AppException(ErrorCode.BOOK_MALFORMED, "HUFF")
            val off1 = u32(huff, 8).toInt()
            val off2 = u32(huff, 12).toInt()
            for (i in 0 until 256) {
                val x = u32(huff, off1 + i * 4)
                found[i] = x and 0x80 != 0L
                codeLen[i] = (x and 0x1F).toInt()
                value1[i] = x ushr 8
            }
            for (len in 1..32) {
                minCode[len] = u32(huff, off2 + (len - 1) * 8)
                maxCode[len] = u32(huff, off2 + (len - 1) * 8 + 4)
            }
            for (r in 1 until header.huffCount) {
                val rec = pdb.record(start + header.huffRecord + r)
                if (String(rec, 0, 4, Charsets.ISO_8859_1) != "CDIC") throw AppException(ErrorCode.BOOK_MALFORMED, "CDIC")
                val headerLen = u32(rec, 4).toInt()
                val total = u32(rec, 8).toInt()
                val bits = u32(rec, 12).toInt()
                val n = minOf(1 shl bits, total - dictionary.size)
                for (k in 0 until n) {
                    val entry = headerLen + u16(rec, headerLen + k * 2)
                    val x = u16(rec, entry)
                    dictionary += rec.copyOfRange(entry + 2, entry + 2 + (x and 0x7FFF))
                    done += x and 0x8000 != 0
                }
            }
        }

        fun decompress(input: ByteArray): ByteArray {
            val out = ByteArrayOutputStream()
            val bitLength = input.size.toLong() * 8
            var i = 0L
            while (i < bitLength) {
                val bits = read32(input, i)
                val top = (bits ushr 24).toInt()
                var len = codeLen[top]
                var value = value1[top]
                if (!found[top]) {
                    while (len < 32 && (bits ushr (32 - len)) < minCode[len]) len++
                    value = maxCode[len]
                }
                i += len
                if (i > bitLength) break
                val code = (value - (bits ushr (32 - len))).toInt()
                if (code !in dictionary.indices) break
                if (!done[code]) {
                    dictionary[code] = decompress(dictionary[code])
                    done[code] = true
                }
                out.write(dictionary[code])
            }
            return out.toByteArray()
        }

        private fun read32(b: ByteArray, from: Long): Long {
            val startByte = (from ushr 3).toInt()
            val end = from + 32
            val endByte = (end ushr 3).toInt()
            var bits = 0L
            for (k in startByte..endByte) bits = (bits shl 8) or (b.getOrNull(k)?.toLong()?.and(0xFF) ?: 0L)
            return (bits ushr (8 - (end and 7).toInt())) and 0xFFFFFFFFL
        }
    }

    // ── Bytes ─────────────────────────────────────────────────────────────────

    private fun u16(b: ByteArray, at: Int): Int =
        if (at + 2 > b.size || at < 0) 0 else ((b[at].toInt() and 0xFF) shl 8) or (b[at + 1].toInt() and 0xFF)

    private fun u32(b: ByteArray, at: Int): Long =
        if (at + 4 > b.size || at < 0) 0 else
            ((b[at].toLong() and 0xFF) shl 24) or ((b[at + 1].toLong() and 0xFF) shl 16) or
                ((b[at + 2].toLong() and 0xFF) shl 8) or (b[at + 3].toLong() and 0xFF)

    private fun uint(b: ByteArray): Int = when (b.size) {
        4 -> u32(b, 0).let { if (it == 0xFFFFFFFFL) -1 else it.toInt() }
        2 -> u16(b, 0)
        1 -> b[0].toInt() and 0xFF
        else -> -1
    }

    /** A variable-length size stored backwards from [end]: the last up-to-four bytes, the one with its high bit set starting it. */
    private fun varLenFromEnd(b: ByteArray, end: Int): Int {
        var value = 0
        for (k in maxOf(0, end - 4) until end) {
            val x = b[k].toInt() and 0xFF
            if (x and 0x80 != 0) value = 0
            value = (value shl 7) or (x and 0x7F)
        }
        return value
    }

    private val PAGEBREAK = Regex("(?i)<\\s*(?:mbp:)?pagebreak[^>]*>")
    private val GUIDE_TOC = Regex("(?i)<reference[^>]*type=\"toc\"[^>]*filepos=\"?(\\d+)")
    private val TOC_LINKS = Regex("(?i)filepos=")
    private val SKELETON = Regex("(?i)<\\?xml|<html[\\s>]")

    private const val EXTH_CREATOR = 100
    private const val EXTH_BOUNDARY = 121
    private const val EXTH_COVER = 201
    private const val EXTH_THUMB = 202
    private const val EXTH_TITLE = 503
    private const val EXTH_LANGUAGE = 524
    private const val TITLE_FALLBACK_CHARS = 40
}
