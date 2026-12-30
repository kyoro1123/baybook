package app.baybook.data.speech

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.runInterruptible
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

class InferenceGateTest {

    @Test(timeout = 10_000)
    fun `a translation given up while waiting for the voice does not silence it`() = runBlocking {
        val gate = InferenceGate()
        val speaking = CountDownLatch(1)
        val finish = CountDownLatch(1)
        thread { gate.take(Turn.LISTENING) { speaking.countDown(); finish.await() } }
        speaking.await()

        var translated = false
        val card = launch(Dispatchers.Default) { runInterruptible { gate.take(Turn.TRANSLATING) { translated = true } } }
        delay(100)
        card.cancelAndJoin()
        finish.countDown()

        val spokeAgain = CountDownLatch(1)
        thread(isDaemon = true) { gate.take(Turn.LISTENING) { spokeAgain.countDown() } }
        assertTrue(spokeAgain.await(3, TimeUnit.SECONDS))
        assertTrue(!translated)
    }

    @Test(timeout = 10_000)
    fun `the most urgent goes first, one at a time`() {
        val gate = InferenceGate()
        val order = CopyOnWriteArrayList<Turn>()
        val begun = CountDownLatch(1)
        val finish = CountDownLatch(1)
        val first = thread { gate.take(Turn.SAVING) { begun.countDown(); finish.await() } }
        begun.await()
        val others = Turn.entries.map { turn ->
            thread { gate.take(turn) { order += turn } }.also { while (it.state != Thread.State.WAITING) Thread.sleep(1) }
        }
        assertTrue(gate.isWantedBefore(Turn.LISTENING))
        assertTrue(!gate.isWantedBefore(Turn.TRANSLATING))
        finish.countDown()
        (others + first).forEach { it.join() }
        assertEquals(Turn.entries.reversed(), order)
    }
}
