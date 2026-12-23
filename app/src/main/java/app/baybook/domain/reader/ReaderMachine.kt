package app.baybook.domain.reader

/**
 * The reader's whole interaction model, as a pure function.
 *
 * Three rules, and every control on the reading screen follows from them:
 *
 *  1. One position, two handles. The text and the progress bar both move it. While a
 *     finger is down the voice holds its breath; when it lifts, the voice carries on
 *     from the new place if it was speaking before. A tap on a paragraph reads it.
 *  2. Translation and voice are never on together. The translate button stops the
 *     voice and shows the paragraph's translation; pressed again it puts the card away
 *     and puts things back as they were — speaking again if it was speaking.
 *  3. The moment the voice starts or the position moves, by any control at all, the
 *     translation goes. Enforced once, in [on], after every transition — not by each
 *     control remembering to do it.
 *
 * So "a card for one paragraph while the voice reads the next" cannot be reached, and
 * pressing translate twice always shows the same paragraph: nothing can move while
 * the card is up.
 *
 * The facts: where the reader is, whether audio is meant to be running, and whether a
 * translation is showing.
 * Position has exactly one writer at any instant — the finger while it is down, the
 * player the rest of the time — and ownership changes on a physical event (touch
 * begins, touch ends) rather than on an inferred mode. That is what keeps the wheel
 * and the player from pushing each other around.
 *
 * There are two places a finger can move the position — the text itself and the
 * progress bar under it — and one rule for both: while the finger is down the voice
 * holds its breath, and when it lifts the voice carries on from wherever the finger
 * left the page, if it was speaking before. Moving is never also a request to stop.
 *
 * Being a plain function, every transition is testable on the JVM, including the ones
 * that are awkward to reach by hand on a device.
 */
data class ReaderState(
    /**
     * Sentence index, the only notion of position in the system. The screen and the
     * voice move a chunk at a time, so in practice it is the first sentence of one.
     */
    val sentence: Int = 0,
    val playing: Boolean = false,
    /** True only while a finger is on the wheel or the progress bar. */
    val scrubbing: Boolean = false,
    /**
     * Whether the voice was speaking before a finger or the translate button stopped it,
     * and so goes on when the finger lifts or the card is put away.
     */
    val resume: Boolean = false,
    /** A translation of the paragraph at [sentence] is on screen. */
    val translating: Boolean = false,
)

sealed interface ReaderEvent {
    /** The player moved on by itself. */
    data class PlaybackAdvanced(val sentence: Int) : ReaderEvent

    data object TouchDown : ReaderEvent
    data class Scrolled(val sentence: Int) : ReaderEvent
    data object TouchUp : ReaderEvent

    /** A control moved the position — a tap while the voice is missing, say. Not a finger. */
    data class Jump(val sentence: Int) : ReaderEvent

    /** A tap on a sentence: read from here. */
    data class Tap(val sentence: Int) : ReaderEvent

    data object PlayPause : ReaderEvent
    data object ToggleTranslation : ReaderEvent
    data object ChapterEnded : ReaderEvent

    /**
     * The player started or stopped on someone else's say-so — a phone call, headphones
     * pulled out, the lock-screen button. The player is already there; only the screen
     * has to catch up.
     */
    data class PlayerToggled(val playing: Boolean) : ReaderEvent

    /** The sleep timer ran out. */
    data object SleepReached : ReaderEvent

    /** [autoPlay] carries listening across a chapter boundary. */
    data class ChapterLoaded(val sentence: Int, val autoPlay: Boolean = false) : ReaderEvent
}

sealed interface ReaderCommand {
    data object Play : ReaderCommand
    data object Pause : ReaderCommand
    /** Make the player be at this sentence, synthesising from there if necessary. */
    data class SeekTo(val sentence: Int) : ReaderCommand
    data class SaveProgress(val sentence: Int) : ReaderCommand
    data object NextChapter : ReaderCommand
    /** Translate the paragraph at the current sentence and show it. */
    data object ShowTranslation : ReaderCommand
    data object HideTranslation : ReaderCommand
}

data class Transition(val state: ReaderState, val commands: List<ReaderCommand> = emptyList())

fun ReaderState.on(event: ReaderEvent): Transition {
    val (next, commands) = step(event)
    // Rule 3, for every event at once.
    val stale = next.translating && (next.playing || next.scrubbing || next.sentence != sentence)
    return when {
        stale -> Transition(next.copy(translating = false), commands + ReaderCommand.HideTranslation)
        translating && !next.translating && ReaderCommand.HideTranslation !in commands ->
            Transition(next, commands + ReaderCommand.HideTranslation)
        else -> Transition(next, commands)
    }
}

private fun ReaderState.step(event: ReaderEvent): Transition = when (event) {

    // While a finger owns the position, the player's own advance is discarded. This
    // single branch is the whole of "ownership transfers on touch".
    is ReaderEvent.PlaybackAdvanced -> when {
        scrubbing -> Transition(this)
        // A single-file chapter is polled several times a second; only a real change
        // is worth a write.
        event.sentence == sentence -> Transition(this)
        else -> Transition(copy(sentence = event.sentence), listOf(ReaderCommand.SaveProgress(event.sentence)))
    }

    // The voice pauses under a moving finger rather than reading a place that is no
    // longer on screen, and remembers whether to go on.
    ReaderEvent.TouchDown ->
        if (scrubbing) Transition(this)
        else Transition(copy(scrubbing = true, playing = false, resume = playing), listOf(ReaderCommand.Pause))

    is ReaderEvent.Scrolled ->
        if (scrubbing) Transition(copy(sentence = event.sentence)) else Transition(this)

    ReaderEvent.TouchUp ->
        if (!scrubbing) Transition(this)
        else Transition(
            copy(scrubbing = false, playing = resume, resume = false),
            listOf(ReaderCommand.SeekTo(sentence), ReaderCommand.SaveProgress(sentence)) +
                if (resume) listOf(ReaderCommand.Play) else emptyList(),
        )

    // A button may move the position, but never out from under a finger, and never
    // changes whether audio is running.
    is ReaderEvent.Jump ->
        if (scrubbing) Transition(this)
        else Transition(
            copy(sentence = event.sentence),
            listOf(ReaderCommand.SeekTo(event.sentence), ReaderCommand.SaveProgress(event.sentence)),
        )

    // Unlike a jump, a tap starts the voice: pointing at a paragraph is asking to hear it.
    // Seek before play, so not a syllable of the old position leaks out first.
    is ReaderEvent.Tap ->
        if (scrubbing) Transition(this)
        else Transition(
            copy(sentence = event.sentence, playing = true),
            listOf(
                ReaderCommand.SeekTo(event.sentence),
                ReaderCommand.SaveProgress(event.sentence),
                ReaderCommand.Play,
            ),
        )

    ReaderEvent.PlayPause -> when {
        // Under a finger the button answers for the moment it lifts (rule 1): the voice
        // never runs beneath a drag, but the press is not lost either.
        scrubbing -> Transition(copy(resume = !resume))
        playing ->
            Transition(copy(playing = false), listOf(ReaderCommand.Pause))
        // Seek first: after scrubbing the player sits wherever it was paused.
        else -> Transition(copy(playing = true), listOf(ReaderCommand.SeekTo(sentence), ReaderCommand.Play))
    }

    // Rule 2. Put away, the card restores what showing it took away; a finger cannot be
    // reading a translation and scrubbing at once.
    ReaderEvent.ToggleTranslation -> when {
        scrubbing -> Transition(this)
        translating -> Transition(
            copy(translating = false, playing = resume, resume = false),
            listOf(ReaderCommand.HideTranslation) +
                if (resume) listOf(ReaderCommand.SeekTo(sentence), ReaderCommand.Play) else emptyList(),
        )
        else -> Transition(
            copy(translating = true, playing = false, resume = playing),
            (if (playing) listOf(ReaderCommand.Pause) else emptyList()) + ReaderCommand.ShowTranslation,
        )
    }

    ReaderEvent.ChapterEnded -> Transition(copy(playing = false), listOf(ReaderCommand.NextChapter))

    // No commands: the player has already done it. Starting under a finger is refused —
    // the finger owns the wheel, and audio running under a drag would fight it.
    is ReaderEvent.PlayerToggled ->
        if (event.playing == playing || (event.playing && scrubbing)) Transition(this)
        else Transition(copy(playing = event.playing))

    // Stopping, not seeking: the position stays where the listener fell asleep. Nothing
    // is left to resume either: a finger lifting or a card put away after the timer ran
    // out would otherwise start a voice that no timer is left to stop.
    ReaderEvent.SleepReached -> Transition(copy(playing = false, resume = false), listOf(ReaderCommand.Pause))

    // A fresh chapter is a fresh state; loading is what issues the audio, so there is
    // no Play command to give — `playing` is the instruction the loader reads.
    is ReaderEvent.ChapterLoaded ->
        Transition(ReaderState(sentence = event.sentence, playing = event.autoPlay))
}
