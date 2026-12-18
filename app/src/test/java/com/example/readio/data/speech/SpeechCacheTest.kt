package com.example.readio.data.speech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SpeechCacheTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun key(i: Int) = "%040x".format(i)

    @Test
    fun `what is put can be got back`() {
        val cache = SpeechCache(tmp.root, limitBytes = 10_000)
        assertNull(cache.get(key(1)))
        cache.put(key(1), ByteArray(100) { 7 }, 60)
        val file = cache.get(key(1))!!
        assertEquals(60L, file.length())
        assertEquals(60L, cache.sizeBytes())
    }

    @Test
    fun `over the limit the least recently used go first`() {
        val cache = SpeechCache(tmp.root, limitBytes = 1_000)
        for (i in 0 until 5) {
            cache.put(key(i), ByteArray(200), 200)
            cache.file(key(i)).setLastModified(1_000_000L + i * 1000)
        }
        // Listening to the oldest again makes it the newest.
        cache.get(key(0))
        cache.put(key(5), ByteArray(200), 200)

        assertTrue(cache.sizeBytes() <= 900)
        assertNotNull(cache.get(key(0)))
        assertNotNull(cache.get(key(5)))
        assertNull(cache.get(key(1)))
    }

    @Test
    fun `the total survives a restart and a clear`() {
        SpeechCache(tmp.root).put(key(1), ByteArray(300), 300)
        val reopened = SpeechCache(tmp.root)
        assertEquals(300L, reopened.sizeBytes())
        reopened.clear()
        assertEquals(0L, reopened.sizeBytes())
        assertNull(reopened.get(key(1)))
    }
}
