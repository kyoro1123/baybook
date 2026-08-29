package com.example.readio.domain.model

/**
 * What "缓存接下来 N 章" is about to cost, worked out before it is asked for.
 *
 * Size only. A chapter takes the server hours and the queue may hold other books, so
 * any minute figure here would be a guess dressed as a fact — the same reason the
 * chapter states carry no percentage.
 */
data class CachePlan(
    val chapters: Int,
    val sentences: Int,
    val freeBytes: Long,
) {
    val bytes: Long get() = sentences * BYTES_PER_SENTENCE
    val megabytes: Long get() = bytes / (1024 * 1024)

    /** Room to spare beyond the download itself; a phone with nothing left is unusable. */
    val fits: Boolean get() = freeBytes - bytes > HEADROOM_BYTES

    companion object {
        /**
         * A spoken sentence runs about eight seconds, and the server publishes Opus at
         * 32 kbps — so roughly 32 KB each. Measured against real chapters rather than
         * derived: the server compresses what the model produced, not what was written.
         */
        const val BYTES_PER_SENTENCE = 32_000L
        const val HEADROOM_BYTES = 500L * 1024 * 1024
    }
}
