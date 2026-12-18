package com.example.readio.data.speech

import javax.inject.Inject
import javax.inject.Singleton

/**
 * Translation and speech share the same big cores. A long press is the reader waiting
 * on the translation, while speech is working ahead of the reader, so speech is the one
 * that steps aside: it finishes the sentence in hand and starts no new one until every
 * translation in flight is done.
 */
@Singleton
class InferenceGate @Inject constructor() {
    private val lock = Object()
    private var translating = 0

    suspend fun <T> translating(block: suspend () -> T): T {
        synchronized(lock) { translating++ }
        try {
            return block()
        } finally {
            synchronized(lock) {
                translating--
                lock.notifyAll()
            }
        }
    }

    /** Blocks the speech thread while a translation runs. */
    fun awaitIdle() = synchronized(lock) {
        while (translating > 0) lock.wait()
    }
}
