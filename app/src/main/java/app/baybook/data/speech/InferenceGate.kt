package app.baybook.data.speech

import javax.inject.Inject
import javax.inject.Singleton

/** What the models are wanted for, the most urgent last: someone waits to read, to listen, or not at all. */
enum class Turn { SAVING, LISTENING, TRANSLATING }

/**
 * Who has the big cores. One at a time: the models keep their worker threads spinning, and
 * side by side each slowed the other several times over. The most urgent goes first; one under
 * way is asked to stop only if it chooses to look ([isWantedBefore]).
 */
@Singleton
class InferenceGate @Inject constructor() {
    private val lock = Object()
    private val waiting = IntArray(Turn.entries.size)
    private var busy = false

    /** Runs [work] on this thread once it is its [turn]. The wait can be interrupted. */
    fun <T> take(turn: Turn, work: () -> T): T {
        synchronized(lock) {
            waiting[turn.ordinal]++
            try {
                while (busy || isWantedBefore(turn)) lock.wait()
                busy = true
            } finally {
                waiting[turn.ordinal]--
                // Given up, it may have been all the others waited for.
                lock.notifyAll()
            }
        }
        try {
            return work()
        } finally {
            synchronized(lock) {
                busy = false
                lock.notifyAll()
            }
        }
    }

    /** Whether something more urgent than [turn] is waiting. */
    fun isWantedBefore(turn: Turn): Boolean =
        synchronized(lock) { (turn.ordinal + 1..waiting.lastIndex).any { waiting[it] > 0 } }
}
