package com.example.readio.data.speech

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Speech and translation take turns on the big cores, never share them. Both engines keep
 * their worker threads spinning, and side by side each slowed the other several times over.
 *
 * A translation is someone waiting to read, so it goes first: speech finishes the piece in
 * hand, then starts no new one until every translation in flight is done.
 */
@Singleton
class InferenceGate @Inject constructor() {
    private val lock = Object()
    private var translating = 0
    private var speaking = false

    suspend fun <T> translating(block: suspend () -> T): T {
        withContext(Dispatchers.IO) {
            synchronized(lock) {
                translating++
                while (speaking) lock.wait()
            }
        }
        try {
            return block()
        } finally {
            synchronized(lock) {
                translating--
                lock.notifyAll()
            }
        }
    }

    /** Runs one piece of speech on the speech thread, once no translation is waiting or running. */
    fun <T> speaking(block: () -> T): T {
        synchronized(lock) {
            while (translating > 0) lock.wait()
            speaking = true
        }
        try {
            return block()
        } finally {
            synchronized(lock) {
                speaking = false
                lock.notifyAll()
            }
        }
    }
}
