package app.baybook.data.speech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechTimelineTest {

    @Test fun `chinese is timed by characters, english by words`() {
        // 36 characters at 3.6 a second; 32 words at 3.2 a second.
        assertEquals(10_000L, SpeechTimeline.estimateMs("一".repeat(36)))
        assertEquals(10_000L, SpeechTimeline.estimateMs(List(32) { "word" }.joinToString(" ")))
    }

    @Test fun `punctuation and empty text still take a moment`() {
        assertEquals(500L, SpeechTimeline.estimateMs("……"))
    }

    private val timeline = SpeechTimeline(listOf(1_000L, 2_000L, 3_000L))

    @Test fun `chunks lie end to end`() {
        assertEquals(6_000L, timeline.durationMs)
        assertEquals(3_000L, timeline.startOf(2))
        assertEquals(3_500L, timeline.position(2, 500))
    }

    @Test fun `position never passes the end`() {
        assertEquals(6_000L, timeline.position(2, 10_000))
    }

    @Test fun `a point on the clock finds its chunk`() {
        assertEquals(0, timeline.chunkAt(0))
        assertEquals(0, timeline.chunkAt(999))
        assertEquals(1, timeline.chunkAt(1_000))
        assertEquals(2, timeline.chunkAt(5_999))
        assertEquals(2, timeline.chunkAt(60_000))
        assertEquals(0, timeline.chunkAt(-5))
    }

    @Test fun `every chunk start maps back to itself`() {
        val t = SpeechTimeline.of(listOf("短", "一段中文文字。", "Some English words here.", ""))
        for (i in 0 until t.chunkCount) assertEquals(i, t.chunkAt(t.startOf(i)))
        assertTrue(t.durationMs > 0)
    }
}
