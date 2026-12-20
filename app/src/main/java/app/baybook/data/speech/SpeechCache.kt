package app.baybook.data.speech

import java.io.File

/**
 * Finished sentences on disk, addressed by [SpeechRequest.key], with a size ceiling.
 *
 * Raw 16-bit PCM, the same bytes the live stream carries, so a cached sentence and a
 * freshly made one go through the same extractor. Content addressing means there is
 * nothing to invalidate: another voice, an engine upgrade or edited text is simply a
 * different key, and the old files age out under [limitBytes] by last use.
 */
class SpeechCache(
    private val root: File,
    private val limitBytes: Long = DEFAULT_LIMIT,
) {
    private val lock = Any()

    /**
     * The running total, counted from disk once and kept up to date after that. Twenty
     * thousand sentences is a long directory walk to repeat after every one of them.
     */
    private var total: Long = -1

    fun file(key: String): File = File(File(root, key.take(2)), "$key.pcm")

    /** The cached sentence, marked as just used; null when it has not been made yet. */
    fun get(key: String): File? {
        val file = file(key)
        if (!file.exists()) return null
        file.setLastModified(System.currentTimeMillis())
        return file
    }

    /** Written beside the target and renamed into place: a reader never sees half a file. */
    fun put(key: String, pcm: ByteArray, length: Int) {
        val file = file(key)
        file.parentFile?.mkdirs()
        val part = File(file.path + ".part")
        part.outputStream().use { it.write(pcm, 0, length) }
        synchronized(lock) {
            val replaced = file.length()
            if (!part.renameTo(file)) {
                file.delete()
                part.renameTo(file)
            }
            if (total >= 0) total += length - replaced
            if (sizeLocked() > limitBytes) trimLocked()
        }
    }

    fun sizeBytes(): Long = synchronized(lock) { sizeLocked() }

    fun clear() = synchronized(lock) {
        root.deleteRecursively()
        total = 0
    }

    private fun sizeLocked(): Long {
        if (total < 0) total = files().sumOf { it.length() }
        return total
    }

    /** Least recently used first, down to nine tenths, so the next write does not trim again. */
    private fun trimLocked() {
        var left = sizeLocked()
        for (file in files().sortedBy { it.lastModified() }) {
            if (left <= limitBytes * 9 / 10) break
            left -= file.length()
            file.delete()
        }
        total = left
    }

    private fun files(): List<File> =
        root.listFiles()?.flatMap { dir -> dir.listFiles { f -> f.name.endsWith(".pcm") }?.toList().orEmpty() }
            .orEmpty()

    companion object {
        /** About six and a half hours of speech at 44.1 kHz, 16-bit mono. */
        const val DEFAULT_LIMIT = 2L * 1024 * 1024 * 1024
    }
}
