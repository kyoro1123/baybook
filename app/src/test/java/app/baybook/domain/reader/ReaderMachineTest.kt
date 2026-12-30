package app.baybook.domain.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderMachineTest {

    private val playing = ReaderState(sentence = 10, playing = true)
    private val paused = ReaderState(sentence = 10, playing = false)
    private val translate = ReaderEvent.Toggle(Drawer.Translation)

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
        val (landed, moved) = paused
            .on(ReaderEvent.TouchDown).state
            .on(ReaderEvent.Scrolled(55)).state
            .on(ReaderEvent.TouchUp)
        assertTrue("the player is moved as the finger lifts", ReaderCommand.SeekTo(55) in moved)
        val (state, commands) = landed.on(ReaderEvent.PlayPause)
        assertTrue(state.playing)
        assertEquals(listOf(ReaderCommand.Play), commands)
    }

    @Test
    fun `a pause is taken up where it was left, not from the top of the paragraph`() {
        val commands = playing.on(ReaderEvent.PlayPause).state.on(ReaderEvent.PlayPause).commands
        assertEquals(listOf(ReaderCommand.Play), commands)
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
        assertEquals(listOf(ReaderCommand.NextChapter(play = true)), commands)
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
        assertEquals(listOf(ReaderCommand.NextChapter(play = true)), ended.commands)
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

    @Test
    fun `play pressed under a finger plays when the finger lifts`() {
        val held = paused.on(ReaderEvent.TouchDown).state
        val (pressed, none) = held.on(ReaderEvent.PlayPause)
        assertFalse(pressed.playing)
        assertTrue(none.isEmpty())
        assertTrue(pressed.on(ReaderEvent.TouchUp).state.playing)
    }

    // ── Translation ───────────────────────────────────────────────────────────

    @Test
    fun `translating while listening stops the voice, putting it away starts it again`() {
        val (looking, open) = playing.on(translate)
        assertTrue(looking.translating)
        assertFalse(looking.playing)
        assertEquals(listOf(ReaderCommand.Pause, ReaderCommand.ShowTranslation), open)

        val (back, close) = looking.on(translate)
        assertFalse(back.translating)
        assertTrue(back.playing)
        assertEquals(listOf(ReaderCommand.HideTranslation, ReaderCommand.SeekTo(10), ReaderCommand.Play), close)
    }

    @Test
    fun `translating while paused stays paused both ways`() {
        val looking = paused.on(translate).state
        val (back, close) = looking.on(translate)
        assertFalse(back.playing)
        assertEquals(listOf(ReaderCommand.HideTranslation), close)
    }

    @Test
    fun `moving on from a translation gives the voice back when the finger lifts`() {
        val dragged = playing.on(translate).state.on(ReaderEvent.TouchDown).state.on(ReaderEvent.Scrolled(30)).state
        val (state, commands) = dragged.on(ReaderEvent.TouchUp)
        assertTrue(state.playing)
        assertEquals(listOf(ReaderCommand.SeekTo(30), ReaderCommand.SaveProgress(30), ReaderCommand.Play), commands)
        assertFalse(paused.on(translate).state.on(ReaderEvent.TouchDown).state.on(ReaderEvent.TouchUp).state.playing)
    }

    @Test
    fun `pressing play while a translation shows puts it away`() {
        // The bug: play pressed by hand, the voice read on, the card stayed behind.
        val looking = playing.on(translate).state
        val (state, commands) = looking.on(ReaderEvent.PlayPause)
        assertTrue(state.playing)
        assertFalse(state.translating)
        assertTrue(ReaderCommand.HideTranslation in commands)
    }

    @Test
    fun `moving the position in any way puts the translation away`() {
        val looking = paused.on(translate).state
        listOf(
            ReaderEvent.TouchDown,
            ReaderEvent.Tap(3),
            ReaderEvent.Jump(3),
            ReaderEvent.PlaybackAdvanced(11),
            ReaderEvent.PlayerToggled(true),
            ReaderEvent.ChapterLoaded(0),
        ).forEach { event ->
            val (state, commands) = looking.on(event)
            assertFalse("$event", state.translating)
            assertTrue("$event", ReaderCommand.HideTranslation in commands)
        }
    }

    @Test
    fun `translate pressed just as the voice goes on to the next paragraph still opens`() {
        // The player had moved on before the pause reached it: no translation, and no voice either.
        val looking = playing.on(translate).state
        val (state, commands) = looking.on(ReaderEvent.PlaybackAdvanced(11))
        assertEquals(looking, state)
        assertTrue(commands.isEmpty())
        assertEquals(
            listOf(ReaderCommand.HideTranslation, ReaderCommand.SeekTo(10), ReaderCommand.Play),
            state.on(translate).commands,
        )
    }

    @Test
    fun `the sleep timer also stops a voice that was only waiting to go on`() {
        val dragging = playing.on(ReaderEvent.TouchDown).state.on(ReaderEvent.SleepReached).state
        val (lifted, commands) = dragging.on(ReaderEvent.TouchUp)
        assertFalse(lifted.playing)
        assertFalse(ReaderCommand.Play in commands)

        val looking = playing.on(translate).state.on(ReaderEvent.SleepReached).state
        assertFalse(looking.on(translate).state.playing)
    }

    @Test
    fun `the sleep timer lets the paragraph finish, then stops at the next`() {
        val (last, now) = playing.on(ReaderEvent.SleepReached)
        assertTrue(last.playing)
        assertTrue(now.isEmpty())

        val next = playing.sentence + 5
        val (stopped, commands) = last.on(ReaderEvent.PlaybackAdvanced(next))
        assertFalse(stopped.playing)
        assertEquals(next, stopped.sentence)
        assertEquals(listOf(ReaderCommand.Pause, ReaderCommand.SaveProgress(next)), commands)
        // Pressed again it reads on as ever: the timer has had its say.
        assertTrue(stopped.on(ReaderEvent.PlayPause).state.on(ReaderEvent.PlaybackAdvanced(next + 5)).state.playing)
    }

    @Test
    fun `run out in a chapter's last paragraph, the timer opens the next chapter in silence`() {
        val last = playing.on(ReaderEvent.SleepReached).state
        assertEquals(listOf(ReaderCommand.NextChapter(play = false)), last.on(ReaderEvent.ChapterEnded).commands)
    }

    @Test
    fun `after the timer any stop is the last, and any fresh start is a fresh start`() {
        val last = playing.on(ReaderEvent.SleepReached).state
        assertFalse(last.on(ReaderEvent.TouchDown).state.on(ReaderEvent.TouchUp).state.playing)
        val looking = last.on(translate).state
        assertFalse(looking.on(translate).state.playing)

        for (awake in listOf(ReaderEvent.Tap(3), ReaderEvent.SleepChanged)) {
            assertTrue("$awake", last.on(awake).state.on(ReaderEvent.PlaybackAdvanced(99)).state.playing)
        }
        // Skipping from the lock screen moves on; the paragraph skipped to is then the last.
        val skipped = last.on(ReaderEvent.PlaybackAdvanced(50, skipped = true)).state
        assertTrue(skipped.playing)
        assertFalse(skipped.on(ReaderEvent.PlaybackAdvanced(55)).state.playing)
    }

    @Test
    fun `a chapter running out just as a finger lands stays under the finger`() {
        val (state, commands) = playing.on(ReaderEvent.TouchDown).state.on(ReaderEvent.ChapterEnded)
        assertTrue(state.scrubbing)
        assertTrue(commands.isEmpty())
    }

    @Test
    fun `playing over a translation leaves nothing behind to resume`() {
        val paused = playing.on(translate).state.on(ReaderEvent.PlayPause).state.on(ReaderEvent.PlayPause).state
        assertFalse(paused.listening)
    }

    // ── One thing open ────────────────────────────────────────────────────────

    @Test
    fun `another button takes the place of what is open`() {
        val settings = playing.on(ReaderEvent.Toggle(Drawer.Settings)).state
        assertTrue("the speed is set while listening", settings.playing)
        val chapters = settings.on(ReaderEvent.Toggle(Drawer.Chapters)).state
        assertEquals(Drawer.Chapters, chapters.open)
        val (looking, commands) = chapters.on(translate)
        assertEquals(Drawer.Translation, looking.open)
        assertEquals(listOf(ReaderCommand.Pause, ReaderCommand.ShowTranslation), commands)
        val (back, given) = looking.on(ReaderEvent.Toggle(Drawer.Settings))
        assertEquals(Drawer.Settings, back.open)
        assertEquals(listOf(ReaderCommand.HideTranslation, ReaderCommand.SeekTo(10), ReaderCommand.Play), given)
    }

    @Test
    fun `going over to saved speech loads the chapter anew and leaves the settings open`() {
        val settings = playing.on(ReaderEvent.Toggle(Drawer.Settings)).state
        assertEquals(Drawer.Settings, settings.on(ReaderEvent.ChapterLoaded(10, autoPlay = true)).state.open)
    }

    @Test
    fun `translate pressed while the page still moves opens where it comes to rest`() {
        val coasting = playing.on(ReaderEvent.TouchDown).state.on(translate).state
        assertEquals(null, coasting.open)
        val (rested, commands) = coasting.on(ReaderEvent.Scrolled(30)).state.on(ReaderEvent.TouchUp)
        assertEquals(Drawer.Translation, rested.open)
        assertEquals(30, rested.sentence)
        assertEquals(listOf(ReaderCommand.SeekTo(30), ReaderCommand.SaveProgress(30), ReaderCommand.ShowTranslation), commands)
        assertTrue(rested.on(ReaderEvent.Close).state.playing)
        // Play pressed after it is what is wanted now.
        val (read, spoken) = coasting.on(ReaderEvent.PlayPause).state.on(ReaderEvent.TouchUp)
        assertTrue(read.playing)
        assertFalse(ReaderCommand.ShowTranslation in spoken)
        // Pressed twice, it was not wanted after all.
        assertTrue(coasting.on(translate).state.on(ReaderEvent.TouchUp).state.playing)
    }

    // ── Every state, every event ──────────────────────────────────────────────

    @Test
    fun `the rules hold for every event from every state`() {
        val states = buildList {
            for (playing in listOf(false, true)) for (scrubbing in listOf(false, true))
                for (resume in listOf(false, true)) for (open in listOf(null) + Drawer.entries)
                for (lastParagraph in listOf(false, true)) for (asked in listOf(false, true)) {
                    val translating = open == Drawer.Translation
                    // Only the states the rules themselves allow.
                    if (scrubbing && playing) continue
                    if (translating && (playing || scrubbing)) continue
                    if (resume && !translating && !scrubbing) continue
                    if (lastParagraph && !playing) continue
                    if (asked && !scrubbing) continue
                    add(ReaderState(10, playing, scrubbing, resume, open, asked, lastParagraph))
                }
        }
        val events = listOf(
            ReaderEvent.PlaybackAdvanced(10), ReaderEvent.PlaybackAdvanced(11),
            ReaderEvent.PlaybackAdvanced(11, skipped = true), ReaderEvent.SleepChanged,
            ReaderEvent.TouchDown, ReaderEvent.Scrolled(20), ReaderEvent.TouchUp,
            ReaderEvent.Jump(5), ReaderEvent.Tap(5), ReaderEvent.PlayPause,
            translate, ReaderEvent.Toggle(Drawer.Chapters), ReaderEvent.Toggle(Drawer.Settings), ReaderEvent.Close,
            ReaderEvent.ChapterEnded,
            ReaderEvent.PlayerToggled(true), ReaderEvent.PlayerToggled(false),
            ReaderEvent.SleepReached, ReaderEvent.ChapterLoaded(0, false), ReaderEvent.ChapterLoaded(0, true),
        )
        for (before in states) for (event in events) {
            val (after, commands) = before.on(event)
            val case = "$before + $event -> $after $commands"
            assertFalse("voice under a finger: $case", after.scrubbing && after.playing)
            assertFalse("translation with the voice on: $case", after.translating && after.playing)
            assertFalse("translation under a finger: $case", after.translating && after.scrubbing)
            assertFalse("resume with nothing to wait for: $case", after.resume && !after.scrubbing && !after.translating)
            assertFalse("a last paragraph nobody is reading: $case", after.lastParagraph && !after.playing)
            if (after.translating && before.translating) {
                assertEquals("translation of a paragraph that moved: $case", before.sentence, after.sentence)
            }
            if (ReaderCommand.Play in commands) assertTrue("play without playing: $case", after.playing)
            if (ReaderCommand.Pause in commands) assertFalse("pause while playing: $case", after.playing)
            if (ReaderCommand.ShowTranslation in commands) assertTrue("shown but not translating: $case", after.translating)
            if (before.translating && !after.translating) {
                assertEquals("card left behind: $case", 1, commands.count { it == ReaderCommand.HideTranslation })
            }
            assertFalse("asked for with the page at rest: $case", after.asked && !after.scrubbing)
            // One thing open: its button closes it, any other takes its place.
            if (event is ReaderEvent.Toggle) {
                val waits = event.drawer == Drawer.Translation && before.scrubbing
                assertEquals("its button: $case", event.drawer.takeIf { it != before.open && !waits }, after.open)
            }
            val hand = event is ReaderEvent.Close || event is ReaderEvent.Tap || event is ReaderEvent.Jump ||
                event == ReaderEvent.TouchDown
            if (hand && !before.scrubbing) assertEquals("left open: $case", null, after.open)
            // Nothing else touches the chapters or the settings, the voice least of all.
            if (!hand && event !is ReaderEvent.Toggle && before.open != Drawer.Translation && !before.asked) {
                assertEquals("closed unasked: $case", before.open, after.open)
            }
            // However the translation goes, a voice it stopped comes back; a finger hands it on, below.
            if (before.translating && before.resume && (event is ReaderEvent.Close || event is ReaderEvent.Toggle)) {
                assertTrue("voice not given back: $case", after.playing)
            }
            if (before.resume && event is ReaderEvent.PlaybackAdvanced && !event.skipped) {
                assertEquals("a voice held back moved something: $case", before, after)
            }
            if (event == ReaderEvent.TouchDown && !before.lastParagraph) {
                assertEquals("a finger only holds the voice: $case", before.listening, after.listening)
            }
            if (!before.translating) assertFalse("hide with nothing shown: $case", ReaderCommand.HideTranslation in commands)
        }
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
            translate,
        ).forEach {
            assertEquals("$it must not move the position", 10, paused.on(it).state.sentence)
        }
    }
}
