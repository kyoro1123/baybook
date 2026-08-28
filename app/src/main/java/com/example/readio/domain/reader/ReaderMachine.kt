package com.example.readio.domain.reader

/**
 * The reader's whole interaction model, as a pure function.
 *
 * Two facts live here: where the reader is, and whether audio is meant to be running.
 * Position has exactly one writer at any instant — the finger while it is down, the
 * player the rest of the time — and ownership changes on a physical event (touch
 * begins, touch ends) rather than on an inferred mode. That is what keeps the wheel
 * and the player from pushing each other around.
 *
 * Being a plain function, every transition is testable on the JVM, including the ones
 * that are awkward to reach by hand on a device.
 */
data class ReaderState(
    /** Sentence index. The only notion of position in the system. */
    val sentence: Int = 0,
    val playing: Boolean = false,
    /** True only while a finger is on the wheel. */
    val scrubbing: Boolean = false,
)

sealed interface ReaderEvent {
    /** The player moved on by itself. */
    data class PlaybackAdvanced(val sentence: Int) : ReaderEvent

    data object TouchDown : ReaderEvent
    data class Scrolled(val sentence: Int) : ReaderEvent
    data object TouchUp : ReaderEvent

    data object PlayPause : ReaderEvent
    data class LongPress(val chunk: Int) : ReaderEvent
    data object ChapterEnded : ReaderEvent
    data class ChapterLoaded(val sentence: Int) : ReaderEvent
}

sealed interface ReaderCommand {
    data object Play : ReaderCommand
    data object Pause : ReaderCommand
    /** Make the player be at this sentence, synthesising from there if necessary. */
    data class SeekTo(val sentence: Int) : ReaderCommand
    data class Translate(val chunk: Int) : ReaderCommand
    data class SaveProgress(val sentence: Int) : ReaderCommand
    data object NextChapter : ReaderCommand
}

data class Transition(val state: ReaderState, val commands: List<ReaderCommand> = emptyList())

fun ReaderState.on(event: ReaderEvent): Transition = when (event) {

    // While a finger owns the position, the player's own advance is discarded. This
    // single branch is the whole of "ownership transfers on touch".
    is ReaderEvent.PlaybackAdvanced ->
        if (scrubbing) Transition(this)
        else Transition(copy(sentence = event.sentence), listOf(ReaderCommand.SaveProgress(event.sentence)))

    // Reaching for the wheel is itself a request to stop and look.
    ReaderEvent.TouchDown ->
        Transition(copy(scrubbing = true, playing = false), listOf(ReaderCommand.Pause))

    is ReaderEvent.Scrolled ->
        if (scrubbing) Transition(copy(sentence = event.sentence)) else Transition(this)

    ReaderEvent.TouchUp -> Transition(
        copy(scrubbing = false),
        listOf(ReaderCommand.SeekTo(sentence), ReaderCommand.SaveProgress(sentence)),
    )

    ReaderEvent.PlayPause ->
        if (playing) {
            Transition(copy(playing = false), listOf(ReaderCommand.Pause))
        } else {
            // Seek first: after scrubbing the player sits wherever it was paused.
            Transition(copy(playing = true), listOf(ReaderCommand.SeekTo(sentence), ReaderCommand.Play))
        }

    // Translation costs a network round trip, so stopping is part of the gesture
    // rather than a side effect of it.
    is ReaderEvent.LongPress -> Transition(
        copy(playing = false),
        listOf(ReaderCommand.Pause, ReaderCommand.Translate(event.chunk)),
    )

    ReaderEvent.ChapterEnded -> Transition(copy(playing = false), listOf(ReaderCommand.NextChapter))

    is ReaderEvent.ChapterLoaded ->
        Transition(ReaderState(sentence = event.sentence, playing = false, scrubbing = false))
}
