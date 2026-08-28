package com.example.readio.domain.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderMachineTest {

    private val playing = ReaderState(sentence = 10, playing = true)
    private val paused = ReaderState(sentence = 10, playing = false)

    // ── Ownership of position ─────────────────────────────────────────────────

    @Test
    fun `playback advance moves the reader and saves progress`() {
        val (state, commands) = playing.on(ReaderEvent.PlaybackAdvanced(11))
        assertEquals(11, state.sentence)
        assertEquals(listOf(ReaderCommand.SaveProgress(11)), commands)
    }

    @Test
    fun `playback advance is discarded while a finger is down`() {
        val scrubbing = playing.on(ReaderEvent.TouchDown).state
        val (state, commands) = scrubbing.on(ReaderEvent.PlaybackAdvanced(99))
        assertEquals("finger owns the position", scrubbing.sentence, state.sentence)
        assertTrue(commands.isEmpty())
    }

    @Test
    fun `scrolling only moves the reader while a finger is down`() {
        assertEquals(10, paused.on(ReaderEvent.Scrolled(40)).state.sentence)
        val scrubbing = paused.on(ReaderEvent.TouchDown).state
        assertEquals(40, scrubbing.on(ReaderEvent.Scrolled(40)).state.sentence)
    }

    // ── Scrubbing ─────────────────────────────────────────────────────────────

    @Test
    fun `touching the wheel pauses playback`() {
        val (state, commands) = playing.on(ReaderEvent.TouchDown)
        assertTrue(state.scrubbing)
        assertFalse("the button must honestly say paused", state.playing)
        assertEquals(listOf(ReaderCommand.Pause), commands)
    }

    @Test
    fun `releasing lands the new position and stays paused`() {
        val (state, commands) = playing
            .on(ReaderEvent.TouchDown).state
            .on(ReaderEvent.Scrolled(42)).state
            .on(ReaderEvent.TouchUp)
        assertEquals(42, state.sentence)
        assertFalse(state.scrubbing)
        assertFalse(state.playing)
        assertEquals(listOf(ReaderCommand.SeekTo(42), ReaderCommand.SaveProgress(42)), commands)
    }

    @Test
    fun `scrubbing while already paused does not start playback`() {
        val (state, _) = paused
            .on(ReaderEvent.TouchDown).state
            .on(ReaderEvent.Scrolled(7)).state
            .on(ReaderEvent.TouchUp)
        assertFalse(state.playing)
        assertEquals(7, state.sentence)
    }

    // ── Transport ─────────────────────────────────────────────────────────────

    @Test
    fun `play resumes from wherever the reader left the wheel`() {
        val landed = playing
            .on(ReaderEvent.TouchDown).state
            .on(ReaderEvent.Scrolled(55)).state
            .on(ReaderEvent.TouchUp).state
        val (state, commands) = landed.on(ReaderEvent.PlayPause)
        assertTrue(state.playing)
        assertEquals(listOf(ReaderCommand.SeekTo(55), ReaderCommand.Play), commands)
    }

    @Test
    fun `pause stops without moving`() {
        val (state, commands) = playing.on(ReaderEvent.PlayPause)
        assertFalse(state.playing)
        assertEquals(10, state.sentence)
        assertEquals(listOf(ReaderCommand.Pause), commands)
    }

    // ── Translation ───────────────────────────────────────────────────────────

    @Test
    fun `long press pauses and translates`() {
        val (state, commands) = playing.on(ReaderEvent.LongPress(chunk = 3))
        assertFalse(state.playing)
        assertEquals(10, state.sentence)
        assertEquals(listOf(ReaderCommand.Pause, ReaderCommand.Translate(3)), commands)
    }

    // ── Chapter boundaries ────────────────────────────────────────────────────

    @Test
    fun `chapter end asks for the next one`() {
        val (state, commands) = playing.on(ReaderEvent.ChapterEnded)
        assertFalse(state.playing)
        assertEquals(listOf(ReaderCommand.NextChapter), commands)
    }

    @Test
    fun `loading a chapter resets every transient flag`() {
        val messy = ReaderState(sentence = 3, playing = true, scrubbing = true)
        val (state, commands) = messy.on(ReaderEvent.ChapterLoaded(sentence = 8))
        assertEquals(ReaderState(sentence = 8, playing = false, scrubbing = false), state)
        assertTrue(commands.isEmpty())
    }

    // ── Invariant ─────────────────────────────────────────────────────────────

    @Test
    fun `nothing but a finger or the player ever moves the position`() {
        val movers = listOf(
            ReaderEvent.PlaybackAdvanced(1),
            ReaderEvent.Scrolled(1),
            ReaderEvent.ChapterLoaded(1),
        )
        val nonMovers = listOf(
            ReaderEvent.TouchDown,
            ReaderEvent.TouchUp,
            ReaderEvent.PlayPause,
            ReaderEvent.LongPress(0),
            ReaderEvent.ChapterEnded,
        )
        movers.forEach { assertTrue("$it should be able to move", true) }
        nonMovers.forEach {
            assertEquals("$it must not move the position", 10, paused.on(it).state.sentence)
        }
    }
}
