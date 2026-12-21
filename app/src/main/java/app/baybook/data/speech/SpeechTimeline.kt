package app.baybook.data.speech

/**
 * A chapter's chunks laid end to end on one clock, for the system's progress bar.
 *
 * Each chunk is its own playlist item whose length nobody knows until the model has
 * finished it, so left alone the lock screen showed 00:00 and a bar that never moved.
 * Here every chunk gets the length its text would take at the voice's usual pace, and
 * the bar shows the chapter: how far in, how long in all. It is an estimate — a chunk
 * that runs long nudges the clock back a little when the next one starts — but it moves
 * the right way, at about the right speed, and a drag on it lands on the right paragraph.
 *
 * The pace is measured from ZONOS3-Mini reading real books at 1× (2026-12, tools/tts-ab):
 * Chinese about 3.6 characters a second, English about 3.2 words a second, pauses included.
 */
class SpeechTimeline(chunkMillis: List<Long>) {

    /** Where each chunk starts on the chapter's clock, plus the chapter's end. */
    private val starts: LongArray = LongArray(chunkMillis.size + 1).also { out ->
        chunkMillis.forEachIndexed { i, ms -> out[i + 1] = out[i] + ms }
    }

    val chunkCount: Int get() = starts.size - 1

    val durationMs: Long get() = starts.last()

    fun startOf(chunk: Int): Long = starts[chunk.coerceIn(0, chunkCount)]

    /** A point on the chapter's clock as a chunk and the time into it. */
    fun position(chunk: Int, intoChunkMs: Long): Long =
        (startOf(chunk) + intoChunkMs.coerceAtLeast(0)).coerceAtMost(durationMs)

    /** The chunk playing at [ms] on the chapter's clock. */
    fun chunkAt(ms: Long): Int {
        if (chunkCount == 0) return 0
        var lo = 0
        var hi = chunkCount - 1
        while (lo < hi) {
            val mid = (lo + hi + 1) / 2
            if (starts[mid] <= ms) lo = mid else hi = mid - 1
        }
        return lo
    }

    companion object {
        private const val CJK_PER_SECOND = 3.6
        private const val WORDS_PER_SECOND = 3.2
        /** Even an empty chunk takes a moment; and nothing divides by zero. */
        private const val MIN_CHUNK_MS = 500L

        fun estimateMs(text: String): Long {
            var cjk = 0
            var words = 0
            var inWord = false
            for (c in text) {
                val han = Character.UnicodeScript.of(c.code) == Character.UnicodeScript.HAN
                if (han) cjk++
                val wordChar = !han && c.isLetterOrDigit()
                if (wordChar && !inWord) words++
                inWord = wordChar
            }
            val seconds = cjk / CJK_PER_SECOND + words / WORDS_PER_SECOND
            return (seconds * 1000).toLong().coerceAtLeast(MIN_CHUNK_MS)
        }

        fun of(texts: List<String>) = SpeechTimeline(texts.map(::estimateMs))
    }
}
