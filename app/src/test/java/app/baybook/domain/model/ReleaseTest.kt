package app.baybook.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseTest {
    private fun newer(tag: String, installed: String) = Release.of(tag)!! > Release.of(installed)!!
    private fun announced(tag: String, installed: String) =
        Release.of(tag)!!.announced > Release.of(installed)!!.announced

    @Test
    fun `a new second or first number is announced`() {
        assertTrue(announced("v3.3.0", "3.2.1 (abc1234)"))
        assertTrue(announced("v3.10", "3.9.4 (abc1234)"))
        assertTrue(announced("v4.0.0", "3.9 (abc1234)"))
        // Someone who skipped 3.3 hears of it from its later fix.
        assertTrue(announced("v3.3.2", "3.2.1 (abc1234)"))
    }

    @Test
    fun `a small fix is newer but not announced`() {
        assertTrue(newer("v3.2.2", "3.2.1 (abc1234)"))
        assertTrue(newer("v3.2.10", "3.2.9 (abc1234)"))
        assertFalse(announced("v3.2.2", "3.2.1 (abc1234)"))
    }

    @Test
    fun `the same or an older release is neither`() {
        for (tag in listOf("v3.2.1", "v3.2.0", "v3.1.9", "v2.9")) {
            assertFalse(tag, newer(tag, "3.2.1 (abc1234)"))
            assertFalse(tag, announced(tag, "3.2.1 (abc1234)"))
        }
    }

    @Test
    fun `reads both spellings and refuses the rest`() {
        assertEquals("3.3.1", Release.of("v3.3.1").toString())
        assertEquals("3.3", Release.of("v3.3.0").toString())
        assertEquals("3.3", Release.of("3.3 (abc1234)").toString())
        assertNull(Release.of("nightly"))
        assertNull(Release.of("v3"))
        assertNull(Release.of(""))
    }
}
