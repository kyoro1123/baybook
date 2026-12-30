package app.baybook.data.speech

import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * One passage's PCM as it is being made: a growing buffer that readers block on.
 *
 * Readers read by absolute byte position, so the player can go on from where it stopped
 * when it opens the passage again.
 */
class SpeechStream internal constructor(val request: SpeechRequest) {
    private val lock = ReentrantLock()
    private val grew = lock.newCondition()
    private var data = ByteArray(INITIAL)
    private var size = 0
    private var finished = false
    private var error: Exception? = null

    /** Guarded by the synthesizer's lock, not this one. */
    internal var readers = 0

    internal fun append(pcm: ByteArray) = lock.withLock {
        if (size + pcm.size > data.size) data = data.copyOf(maxOf(size + pcm.size, data.size * 2))
        pcm.copyInto(data, size)
        size += pcm.size
        grew.signalAll()
    }

    internal fun finish() = lock.withLock { finished = true; grew.signalAll() }

    internal fun fail(cause: Exception) = lock.withLock { error = cause; grew.signalAll() }

    internal fun bytes(): ByteArray = lock.withLock { data.copyOf(size) }

    /** Blocks until there are bytes at [position]; -1 once the passage is complete. Throws what it failed with. */
    fun read(position: Long, buffer: ByteArray, offset: Int, length: Int): Int = lock.withLock {
        while (position >= size) {
            error?.let { throw it }
            if (finished) return -1
            grew.await()
        }
        val n = minOf(length.toLong(), size - position).toInt()
        System.arraycopy(data, position.toInt(), buffer, offset, n)
        n
    }

    private companion object {
        /** About three seconds of speech. */
        const val INITIAL = 256 * 1024
    }
}
