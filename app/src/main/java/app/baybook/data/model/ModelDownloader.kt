package app.baybook.data.model

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** An unfinished download sits beside its [target] and is where the next attempt goes on. */
fun partOf(target: File) = File(target.path + ".part")

/** Not something another source can help with. */
class NoSpaceException : Exception()

/**
 * Fetches one large file that several sources hold byte for byte.
 *
 * Because the bytes are the same, what has arrived is good whoever sent it: every
 * request asks for the rest of the file, so a dropped connection, a change of source and
 * a restart of the app are all the same case. The checksum at the end vouches for the whole.
 */
class ModelDownloader(
    private val timeoutMs: Int = 15_000,
    /** Below [minBytesPerSecond] for [patienceMs], a source is left for the next one. */
    private val minBytesPerSecond: Long = 50 * 1024,
    private val patienceMs: Long = 20_000,
    private val log: (String) -> Unit = {},
) {
    /**
     * Each of [urls] in turn until [target] is there; throws the last failure if none
     * could finish it. [onProgress] is called about once a second, and with true when the
     * last byte is in and only the checksum is left.
     */
    suspend fun fetch(
        urls: List<String>,
        target: File,
        bytes: Long,
        sha256: String,
        onProgress: suspend (verifying: Boolean) -> Unit = {},
    ) = withContext(Dispatchers.IO) {
        val part = partOf(target)
        target.parentFile?.mkdirs()
        var failure = IOException("no sources")
        for ((i, url) in urls.withIndex()) {
            try {
                // The last source has nobody to hand over to, so it may be as slow as it likes.
                if (part.length() < bytes) append(url, part, bytes, mayGiveUp = i < urls.lastIndex, onProgress)
                onProgress(true)
                if (sha256(part) != sha256) {
                    part.delete()
                    throw IOException("checksum mismatch")
                }
                if (!part.renameTo(target)) throw IOException("cannot rename $part")
                return@withContext
            } catch (e: IOException) {
                log("${target.name} from $url: $e")
                failure = e
            }
        }
        throw failure
    }

    private suspend fun append(
        url: String,
        part: File,
        bytes: Long,
        mayGiveUp: Boolean,
        onProgress: suspend (Boolean) -> Unit,
    ) {
        val have = part.length()
        if (part.absoluteFile.parentFile!!.usableSpace < bytes - have) throw NoSpaceException()
        val connection = open(url, "bytes=$have-", timeoutMs)
        try {
            val resumed = connection.responseCode == HttpURLConnection.HTTP_PARTIAL
            val total = when (connection.responseCode) {
                HttpURLConnection.HTTP_PARTIAL ->
                    connection.getHeaderField("Content-Range")?.substringAfter('/')?.toLongOrNull()
                // The whole file again, from a server that does not do ranges.
                HttpURLConnection.HTTP_OK -> connection.contentLengthLong
                else -> throw IOException("HTTP ${connection.responseCode}")
            }
            // A different size is a different model: better found out now than by the checksum.
            if (total != bytes) throw IOException("size is $total, not $bytes")

            FileOutputStream(part, resumed).use { output ->
                val input = connection.inputStream
                val buffer = ByteArray(64 * 1024)
                var reported = now()
                var windowStart = reported
                var windowBytes = 0L
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val n = input.read(buffer)
                    if (n < 0) break
                    output.write(buffer, 0, n)
                    windowBytes += n
                    val now = now()
                    if (now - reported >= 1_000) {
                        reported = now
                        onProgress(false)
                    }
                    if (now - windowStart >= patienceMs) {
                        if (mayGiveUp && windowBytes * 1000 / (now - windowStart) < minBytesPerSecond) {
                            throw IOException("too slow")
                        }
                        windowStart = now
                        windowBytes = 0
                    }
                }
            }
            if (part.length() < bytes) throw IOException("cut short at ${part.length()}")
        } finally {
            connection.disconnect()
        }
    }

    /**
     * [sources] by how fast each sends the first [PROBE_BYTES], all asked at once; those
     * that did not answer go last, in the order given. A few seconds spent here saves a
     * download that would have crawled for an hour.
     */
    suspend fun <T> fastestFirst(sources: List<T>, url: (T) -> String): List<T> = withContext(Dispatchers.IO) {
        sources.map { async { it to probe(url(it)) } }.awaitAll()
            .sortedByDescending { it.second }.map { it.first }
    }

    /** Bytes per second, or 0 when the source does not answer. */
    private fun probe(url: String): Double = try {
        val started = now()
        val connection = open(url, "bytes=0-${PROBE_BYTES - 1}", PROBE_TIMEOUT_MS)
        try {
            var read = 0
            if (connection.responseCode in 200..299) {
                val buffer = ByteArray(64 * 1024)
                while (read < PROBE_BYTES && now() - started < PROBE_TIMEOUT_MS) {
                    val n = connection.inputStream.read(buffer)
                    if (n < 0) break
                    read += n
                }
            }
            read * 1000.0 / (now() - started).coerceAtLeast(1)
        } finally {
            connection.disconnect()
        }
    } catch (_: IOException) {
        0.0
    }

    private fun open(url: String, range: String, timeoutMs: Int) = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = timeoutMs
        readTimeout = timeoutMs
        setRequestProperty("Range", range)
        // Compressed on the way, the sizes would not be the file's.
        setRequestProperty("Accept-Encoding", "identity")
    }

    private suspend fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(1 shl 20)
            while (true) {
                currentCoroutineContext().ensureActive()
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun now() = System.nanoTime() / 1_000_000

    private companion object {
        const val PROBE_BYTES = 512 * 1024
        const val PROBE_TIMEOUT_MS = 6_000
    }
}
