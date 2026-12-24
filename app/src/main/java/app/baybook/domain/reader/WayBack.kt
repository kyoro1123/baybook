package app.baybook.domain.reader

import kotlin.math.abs

/** A place in the book: [sentence] is the position, [chunk] the paragraph it lies in. */
data class Place(val chapterId: String, val sentence: Int, val chunk: Int)

/**
 * Where to offer to go back to, once the reader has moved [from] one place [to] another by
 * hand; null for nowhere. A place already on offer stays: looking for something takes
 * several moves, and it is the one before the first of them that is worth having. Short
 * moves are reading, not leaving: the place left is still in sight.
 */
fun wayBack(offered: Place?, from: Place, to: Place): Place? =
    (offered ?: from).takeIf { it.chapterId != to.chapterId || abs(it.chunk - to.chunk) > IN_SIGHT }

/** Paragraphs either way that are on the screen, or a flick from it. */
private const val IN_SIGHT = 5
