package app.baybook.data.speech

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

class InferenceGateTest {

    @Test(timeout = 10_000)
    fun `a translation given up while waiting for the voice does not silence it`() = runBlocking {
        val gate = InferenceGate()
        val speaking = CountDownLatch(1)
        val finish = CountDownLatch(1)
        thread { gate.speaking { speaking.countDown(); finish.await() } }
        speaking.await()

        var translated = false
        val card = launch(Dispatchers.Default) { gate.translating { translated = true } }
        delay(100)
        card.cancelAndJoin()
        finish.countDown()

        val spokeAgain = CountDownLatch(1)
        thread(isDaemon = true) { gate.speaking { spokeAgain.countDown() } }
        assertTrue(spokeAgain.await(3, TimeUnit.SECONDS))
        assertTrue(!translated)
    }
}
