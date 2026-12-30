package app.baybook.data.speech

import app.baybook.data.PART
import app.baybook.data.writeWhole
import java.io.File

/**
 * What was heard lately, packed, addressed by [SpeechRequest.key], with a size ceiling. What
 * a reader asked to have kept is in [SavedSpeechFiles] instead.
 *
 * Content addressing means there is nothing to invalidate: another voice, an engine upgrade
 * or edited text is simply a different key, and the old files age out under [limitBytes] by
 * last use.
 */
class SpeechCache(
    private val root: File,
    private val limitBytes: Long = DEFAULT_LIMIT,
) {
    private val lock = Any()

    /**
     * The running total, counted from disk once and kept up to date after that. Twenty
     * thousand chunks is a long directory walk to repeat after every one of them.
     */
    private var total: Long = -1

    fun file(key: String): File = File(File(root, key.take(2)), key)

    /** The cached chunk, marked as just used; null when it has not been made yet. */
    fun get(key: String): File? {
        val file = file(key)
        if (!file.exists()) return null
        file.setLastModified(System.currentTimeMillis())
        return file
    }

    fun put(key: String, packed: ByteArray) = synchronized(lock) {
        val file = file(key)
        val replaced = file.length()
        file.writeWhole(packed)
        if (total >= 0) total += packed.size - replaced
        if (sizeLocked() > limitBytes) trimLocked()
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
        root.listFiles()?.flatMap { dir -> dir.listFiles { f -> !f.name.endsWith(PART) }?.toList().orEmpty() }
            .orEmpty()

    companion object {
        /** About seventeen hours of speech. */
        const val DEFAULT_LIMIT = 500L * 1024 * 1024
    }
}
