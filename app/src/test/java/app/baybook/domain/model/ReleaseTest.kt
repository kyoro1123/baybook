package app.baybook.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseTest {
    private fun newer(tag: String, installed: String) = Release.of(tag)!! > Release.of(installed)!!

    @Test
    fun `a new second or first number is worth telling`() {
        assertTrue(newer("v3.3.0", "3.2.1 (abc1234)"))
        assertTrue(newer("v3.10", "3.9.4 (abc1234)"))
        assertTrue(newer("v4.0.0", "3.9 (abc1234)"))
        // Someone who skipped 3.3 hears of it from its later fix.
        assertTrue(newer("v3.3.2", "3.2.1 (abc1234)"))
    }

    @Test
    fun `small fixes and older releases are not`() {
        assertFalse(newer("v3.2.2", "3.2.1 (abc1234)"))
        assertFalse(newer("v3.2.1", "3.2.1 (abc1234)"))
        assertFalse(newer("v3.1.9", "3.2.0 (abc1234)"))
        assertFalse(newer("v2.9", "3.0 (abc1234)"))
    }

    @Test
    fun `reads both spellings and refuses the rest`() {
        assertEquals("3.3", Release.of("v3.3.1").toString())
        assertEquals("3.3", Release.of("3.3 (abc1234)").toString())
        assertNull(Release.of("nightly"))
        assertNull(Release.of("v3"))
        assertNull(Release.of(""))
    }
}
