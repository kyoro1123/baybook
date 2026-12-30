package app.baybook.domain.reader

/*
 * The reader's whole interaction model, as a pure function.
 *
 * Three rules, and every control on the reading screen follows from them:
 *
 *  1. One position, two handles. The text and the progress bar both move it. While a
 *     finger is down the voice holds its breath; when it lifts, the voice carries on
 *     from the new place if it was speaking before. A tap on a paragraph reads it.
 *  2. One thing open at a time: the chapters, the translation or the settings. Its own
 *     button opens and closes it, another button puts its own in its place, and back, a
 *     touch on the page or a hand on the position only closes it. The voice moving on
 *     by itself closes nothing: the speed is set and a chapter looked up while listening.
 *  3. Translation and voice are never on together. Opened, the translation stops the
 *     voice; closed, in whatever way, it puts things back as they were — speaking again if
 *     it was speaking. The moment the voice starts or the position moves, it goes.
 *
 * The last is enforced once, in [on], after every transition — not by each control
 * remembering to do it. So "a card for one paragraph while the voice reads the next" cannot
 * be reached, and pressing translate twice always shows the same paragraph.
 *
 * A press is never lost to a page still coming to rest: play and translate answer when it has.
 *
 * Position has exactly one writer at any instant — the finger while it is down, the
 * player the rest of the time — and ownership changes on a physical event (touch
 * begins, touch ends) rather than on an inferred mode. That is what keeps the wheel
 * and the player from pushing each other around.
 *
 * Being a plain function, every transition is testable on the JVM, including the ones
 * that are awkward to reach by hand on a device.
 */

/** What the bars can open to hold: the top one the chapters, the player the other two. */
enum class Drawer { Chapters, Translation, Settings }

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
    val open: Drawer? = null,
    /** Translate was pressed while the page was still moving: it opens when that stops. */
    val asked: Boolean = false,
    /** The sleep timer has run out: the voice finishes the paragraph it is in, then stops. */
    val lastParagraph: Boolean = false,
) {
    /** Reading aloud, or only holding its breath for a finger or a translation. */
    val listening: Boolean get() = playing || resume

    /** A translation of the paragraph at [sentence] is on screen. */
    val translating: Boolean get() = open == Drawer.Translation
}

sealed interface ReaderEvent {
    /** The player moved on: by itself, or [skipped] there from the lock screen or headphones. */
    data class PlaybackAdvanced(val sentence: Int, val skipped: Boolean = false) : ReaderEvent

    data object TouchDown : ReaderEvent
    data class Scrolled(val sentence: Int) : ReaderEvent
    data object TouchUp : ReaderEvent

    /** A control moved the position — a tap while the voice is missing, say. Not a finger. */
    data class Jump(val sentence: Int) : ReaderEvent

    /** A tap on a sentence: read from here. */
    data class Tap(val sentence: Int) : ReaderEvent

    data object PlayPause : ReaderEvent

    /** The button of one of the drawers. */
    data class Toggle(val drawer: Drawer) : ReaderEvent

    /** Back, a touch on the page, a choice made: whatever is open is done with. */
    data object Close : ReaderEvent

    data object ChapterEnded : ReaderEvent

    /**
     * The player started or stopped on someone else's say-so — a phone call, headphones
     * pulled out, the lock-screen button. The player is already there; only the screen
     * has to catch up.
     */
    data class PlayerToggled(val playing: Boolean) : ReaderEvent

    /** The sleep timer ran out. */
    data object SleepReached : ReaderEvent

    /** The sleep timer was set again, or turned off: whatever the last one asked for is void. */
    data object SleepChanged : ReaderEvent

    /** [autoPlay] carries listening across a chapter boundary. */
    data class ChapterLoaded(val sentence: Int, val autoPlay: Boolean = false) : ReaderEvent
}

sealed interface ReaderCommand {
    data object Play : ReaderCommand
    data object Pause : ReaderCommand
    /** Make the player be at this sentence, synthesising from there if necessary. */
    data class SeekTo(val sentence: Int) : ReaderCommand
    data class SaveProgress(val sentence: Int) : ReaderCommand
    /** On to the next chapter, reading it aloud only if [play]. */
    data class NextChapter(val play: Boolean) : ReaderCommand
    /** Translate the paragraph at the current sentence and show it. */
    data object ShowTranslation : ReaderCommand
    data object HideTranslation : ReaderCommand
}

data class Transition(val state: ReaderState, val commands: List<ReaderCommand> = emptyList())

fun ReaderState.on(event: ReaderEvent): Transition {
    val (stepped, commands) = step(event)
    // Rule 3, for every event at once.
    val shows = stepped.translating && !stepped.playing && !stepped.scrubbing && stepped.sentence == sentence
    val next = stepped.copy(
        open = if (stepped.translating && !shows) null else stepped.open,
        // Each means something only while what it waits for lasts; left over, it would act
        // on some later, unrelated event.
        resume = stepped.resume && (shows || stepped.scrubbing),
        asked = stepped.asked && stepped.scrubbing,
        lastParagraph = stepped.lastParagraph && stepped.playing,
    )
    val hide = translating && !shows && ReaderCommand.HideTranslation !in commands
    return Transition(next, if (hide) commands + ReaderCommand.HideTranslation else commands)
}

private fun ReaderState.step(event: ReaderEvent): Transition = when (event) {

    // While a finger owns the position, the player's own advance is discarded. This
    // single branch is the whole of "ownership transfers on touch". So it is while a
    // translation holds the voice back: the player may have gone on just before the pause
    // reached it, and is taken back to this paragraph when the voice is.
    is ReaderEvent.PlaybackAdvanced -> when {
        scrubbing || (resume && !event.skipped) -> Transition(this)
        // The player answering a seek of ours: already there, nothing to write.
        event.sentence == sentence -> Transition(this)
        // The paragraph the timer let it finish is finished. The next one opens with a
        // moment of silence, so stopping here lets nothing of it out.
        lastParagraph && !event.skipped -> Transition(
            copy(sentence = event.sentence, playing = false),
            listOf(ReaderCommand.Pause, ReaderCommand.SaveProgress(event.sentence)),
        )
        else -> Transition(copy(sentence = event.sentence), listOf(ReaderCommand.SaveProgress(event.sentence)))
    }

    // The voice pauses under a moving finger rather than reading a place that is no
    // longer on screen, and remembers whether to go on — not past the sleep timer, though:
    // once that has run out, any stop is the last.
    ReaderEvent.TouchDown ->
        if (scrubbing) Transition(this)
        else Transition(copy(scrubbing = true, open = null, playing = false, resume = listening && !lastParagraph), listOf(ReaderCommand.Pause))

    is ReaderEvent.Scrolled ->
        if (scrubbing) Transition(copy(sentence = event.sentence)) else Transition(this)

    ReaderEvent.TouchUp ->
        if (!scrubbing) Transition(this)
        else if (asked) Transition(
            copy(scrubbing = false, open = Drawer.Translation),
            listOf(ReaderCommand.SeekTo(sentence), ReaderCommand.SaveProgress(sentence), ReaderCommand.ShowTranslation),
        )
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
            copy(sentence = event.sentence, open = null),
            listOf(ReaderCommand.SeekTo(event.sentence), ReaderCommand.SaveProgress(event.sentence)),
        )

    // Unlike a jump, a tap starts the voice: pointing at a paragraph is asking to hear it.
    // Seek before play, so not a syllable of the old position leaks out first.
    is ReaderEvent.Tap ->
        if (scrubbing) Transition(this)
        else Transition(
            copy(sentence = event.sentence, open = null, playing = true, lastParagraph = false),
            listOf(
                ReaderCommand.SeekTo(event.sentence),
                ReaderCommand.SaveProgress(event.sentence),
                ReaderCommand.Play,
            ),
        )

    ReaderEvent.PlayPause -> when {
        // Under a finger the button answers for the moment it lifts (rule 1): the voice
        // never runs beneath a drag, but the press is not lost either.
        // Of translate and play both pressed, the last one counts.
        scrubbing -> Transition(copy(resume = asked || !resume, asked = false))
        playing ->
            Transition(copy(playing = false), listOf(ReaderCommand.Pause))
        // No seek: whatever moved the position has already moved the player, and a pause on
        // its own is taken up mid-sentence, as the lock screen and headphones do.
        else -> Transition(copy(playing = true), listOf(ReaderCommand.Play))
    }

    is ReaderEvent.Toggle -> when {
        event.drawer == open -> closed()
        // Nothing to translate until the page has settled on a paragraph.
        event.drawer == Drawer.Translation && scrubbing -> Transition(copy(open = null, asked = !asked))
        event.drawer == Drawer.Translation -> Transition(
            copy(open = Drawer.Translation, playing = false, resume = playing && !lastParagraph),
            (if (playing) listOf(ReaderCommand.Pause) else emptyList()) + ReaderCommand.ShowTranslation,
        )
        else -> closed().let { it.copy(state = it.state.copy(open = event.drawer, asked = false)) }
    }

    ReaderEvent.Close -> closed()

    // Stopped in the very moment the chapter ran out, it stays where it was stopped: a
    // finger must not find the page changed under it.
    ReaderEvent.ChapterEnded ->
        if (!playing) Transition(this)
        else Transition(copy(playing = false), listOf(ReaderCommand.NextChapter(play = !lastParagraph)))

    // No commands: the player has already done it. Starting under a finger is refused —
    // the finger owns the wheel, and audio running under a drag would fight it.
    is ReaderEvent.PlayerToggled ->
        if (event.playing == playing || (event.playing && scrubbing)) Transition(this)
        else Transition(copy(playing = event.playing))

    // Not mid-sentence: that startles someone nearly asleep and is a poor place to pick up
    // from. The voice finishes its paragraph, half a minute at most. A voice only waiting to
    // go on just never does: no timer would be left to stop it.
    ReaderEvent.SleepReached -> Transition(copy(lastParagraph = playing, resume = false))
    ReaderEvent.SleepChanged -> Transition(copy(lastParagraph = false))

    // A fresh chapter is a fresh state, but for what is open: going over to saved speech
    // loads the chapter anew, and the settings must not vanish for it. Loading is what
    // issues the audio, so there is no Play command to give — `playing` is the instruction
    // the loader reads.
    is ReaderEvent.ChapterLoaded ->
        Transition(ReaderState(sentence = event.sentence, playing = event.autoPlay, open = open))
}

/** Rule 3: the translation gives back the voice it took. The others took nothing. */
private fun ReaderState.closed(): Transition =
    if (!translating) Transition(copy(open = null))
    else Transition(
        copy(open = null, playing = resume, resume = false),
        listOf(ReaderCommand.HideTranslation) +
            if (resume) listOf(ReaderCommand.SeekTo(sentence), ReaderCommand.Play) else emptyList(),
    )
