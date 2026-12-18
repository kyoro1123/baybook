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
    fun `an advance to the same sentence is not worth a write`() {
        val (state, commands) = playing.on(ReaderEvent.PlaybackAdvanced(10))
        assertEquals(10, state.sentence)
        assertTrue("polling four times a second must not write four times", commands.isEmpty())
    }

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
    fun `releasing while listening goes on listening from the new place`() {
        val (state, commands) = playing
            .on(ReaderEvent.TouchDown).state
            .on(ReaderEvent.Scrolled(42)).state
            .on(ReaderEvent.TouchUp)
        assertEquals(42, state.sentence)
        assertFalse(state.scrubbing)
        assertTrue("moving is not a request to stop", state.playing)
        assertEquals(
            listOf(ReaderCommand.SeekTo(42), ReaderCommand.SaveProgress(42), ReaderCommand.Play),
            commands,
        )
    }

    @Test
    fun `a second finger neither pauses twice nor forgets to resume`() {
        val down = playing.on(ReaderEvent.TouchDown).state
        val (again, commands) = down.on(ReaderEvent.TouchDown)
        assertTrue(commands.isEmpty())
        assertTrue(again.on(ReaderEvent.TouchUp).state.playing)
    }

    @Test
    fun `a stray release without a touch does nothing`() {
        assertTrue(playing.on(ReaderEvent.TouchUp).commands.isEmpty())
    }

    @Test
    fun `scrubbing while already paused does not start playback`() {
        val (state, commands) = paused
            .on(ReaderEvent.TouchDown).state
            .on(ReaderEvent.Scrolled(7)).state
            .on(ReaderEvent.TouchUp)
        assertFalse(state.playing)
        assertEquals(7, state.sentence)
        assertFalse(ReaderCommand.Play in commands)
    }

    // ── Transport ─────────────────────────────────────────────────────────────

    @Test
    fun `play resumes from wherever the reader left the wheel`() {
        val landed = paused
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

    @Test
    fun `tapping a sentence reads from it, even when paused`() {
        val (state, commands) = paused.on(ReaderEvent.Tap(3))
        assertEquals(3, state.sentence)
        assertTrue(state.playing)
        assertEquals(
            listOf(ReaderCommand.SeekTo(3), ReaderCommand.SaveProgress(3), ReaderCommand.Play),
            commands,
        )
    }

    @Test
    fun `a tap never moves the position out from under a finger`() {
        val scrubbing = playing.on(ReaderEvent.TouchDown).state
        val (state, commands) = scrubbing.on(ReaderEvent.Tap(3))
        assertEquals(scrubbing, state)
        assertTrue(commands.isEmpty())
    }

    @Test
    fun `a pause from outside the app is reflected without a command back`() {
        val (state, commands) = playing.on(ReaderEvent.PlayerToggled(false))
        assertFalse(state.playing)
        assertTrue("the player already paused itself", commands.isEmpty())
    }

    @Test
    fun `a play from outside never starts audio under a finger`() {
        val scrubbing = paused.on(ReaderEvent.TouchDown).state
        assertFalse(scrubbing.on(ReaderEvent.PlayerToggled(true)).state.playing)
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

    // ── Buttons that move the position ────────────────────────────────────────

    @Test
    fun `a jump seeks and saves without touching playback`() {
        val (state, commands) = playing.on(ReaderEvent.Jump(0))
        assertEquals(0, state.sentence)
        assertTrue("a button press is not a reason to stop listening", state.playing)
        assertEquals(listOf(ReaderCommand.SeekTo(0), ReaderCommand.SaveProgress(0)), commands)
    }

    @Test
    fun `a jump never moves the position out from under a finger`() {
        val scrubbing = playing.on(ReaderEvent.TouchDown).state
        val (state, commands) = scrubbing.on(ReaderEvent.Jump(0))
        assertEquals(scrubbing.sentence, state.sentence)
        assertTrue(commands.isEmpty())
    }

    // ── Chapter boundaries ────────────────────────────────────────────────────

    @Test
    fun `listening carries across a chapter boundary`() {
        val ended = playing.on(ReaderEvent.ChapterEnded)
        assertEquals(listOf(ReaderCommand.NextChapter), ended.commands)
        // Loading is what issues the audio; `playing` is the instruction it reads.
        assertTrue(ended.state.on(ReaderEvent.ChapterLoaded(0, autoPlay = true)).state.playing)
    }

    @Test
    fun `opening a chapter by hand starts paused at the saved sentence`() {
        val (state, commands) = playing.on(ReaderEvent.ChapterLoaded(7))
        assertEquals(7, state.sentence)
        assertFalse(state.playing)
        assertFalse(state.scrubbing)
        assertTrue(commands.isEmpty())
    }

    // ── Invariant ─────────────────────────────────────────────────────────────

    @Test
    fun `only a finger, the player or a button ever moves the position`() {
        val scrubbing = paused.on(ReaderEvent.TouchDown).state
        assertEquals(1, paused.on(ReaderEvent.PlaybackAdvanced(1)).state.sentence)
        assertEquals(1, scrubbing.on(ReaderEvent.Scrolled(1)).state.sentence)
        assertEquals(1, paused.on(ReaderEvent.Jump(1)).state.sentence)
        assertEquals(1, paused.on(ReaderEvent.Tap(1)).state.sentence)
        assertEquals(1, paused.on(ReaderEvent.ChapterLoaded(1)).state.sentence)

        listOf(
            ReaderEvent.TouchDown,
            ReaderEvent.TouchUp,
            ReaderEvent.PlayPause,
            ReaderEvent.ChapterEnded,
            ReaderEvent.PlayerToggled(true),
            ReaderEvent.SleepReached,
        ).forEach {
            assertEquals("$it must not move the position", 10, paused.on(it).state.sentence)
        }
    }
}
