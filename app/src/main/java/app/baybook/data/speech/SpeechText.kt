package app.baybook.data.speech

import app.baybook.domain.book.Block
import app.baybook.data.sha1
import app.baybook.domain.model.Chapter
import app.baybook.domain.model.Language
import app.baybook.domain.model.Speaker
import app.baybook.domain.model.VoiceSpec
import java.net.URLDecoder
import java.net.URLEncoder

/**
 * One chunk to be spoken, and everything needed to speak it.
 *
 * It travels to the player as a URI ([toUri]) so the data source that turns it into
 * sound needs nothing but the URI — no shared state, no lookup of which book or chapter
 * it belongs to. The same text in the same voice is the same audio wherever it occurs,
 * which is what makes [key] a sound cache key.
 */
data class SpeechRequest(
    val text: String,
    val speaker: Speaker,
    val language: Language,
    /** The chunk starts a paragraph of the book, so it opens with a paragraph's pause. */
    val opensParagraph: Boolean = false,
    /** Which chapter of which book it is from, and so where a kept copy would be; see [shelfOf]. */
    val shelf: String? = null,
) {
    /** SHA-1 of everything that decides the audio, including the engine version. */
    val key: String by lazy {
        sha1("$ENGINE_VERSION|${speaker.id}|${language.code}|${if (opensParagraph) "p" else ""}|$text")
    }

    /**
     * Its name among the [SavedSpeechFiles]. Without the engine's version: what a reader spent
     * an evening saving still plays after the voice model is updated.
     */
    val keptAs: String by lazy {
        "${speaker.id}.${sha1("${language.code}|${if (opensParagraph) "p" else ""}|$text")}"
    }

    /**
     * The sampling seed, derived from the content so a chunk sounds the same every
     * time it is made — which matters because a cancelled load is retried from the byte
     * it stopped at, and the retry has to produce the same bytes.
     */
    val seed: Long get() = key.take(12).toLong(16)

    fun toUri(): String =
        "$SCHEME://s?v=${speaker.id}&l=${language.code}${if (opensParagraph) "&p=1" else ""}" +
            (shelf?.let { "&b=$it" } ?: "") + "&t=${URLEncoder.encode(text, "UTF-8")}"

    companion object {
        const val SCHEME = "speech"

        /**
         * Bumped whenever the model files or synthesis settings change, which retires the
         * cache. Never reset: a number used before would serve that engine's old audio.
         */
        const val ENGINE_VERSION = 9

        fun fromUri(uri: String): SpeechRequest? {
            if (!uri.startsWith("$SCHEME://")) return null
            val query = uri.substringAfter('?', "")
            val params = query.split('&').mapNotNull {
                val eq = it.indexOf('=')
                if (eq <= 0) null else it.substring(0, eq) to URLDecoder.decode(it.substring(eq + 1), "UTF-8")
            }.toMap()
            val language = Language.entries.firstOrNull { it.code == params["l"] } ?: return null
            val speaker = Speaker.entries.firstOrNull { it.id == params["v"] } ?: return null
            val text = params["t"] ?: return null
            return SpeechRequest(text, speaker, language, opensParagraph = params["p"] == "1", shelf = params["b"])
        }
    }
}

/**
 * A chapter as the voice gets it, a request for each passage. The one place this is worked
 * out: a passage saved ahead is only found again if it was asked for in the same words.
 */
fun Chapter.speech(voice: VoiceSpec): List<SpeechRequest> = List(grouping.chunkCount) { i ->
    SpeechRequest(
        cleanForTts(grouping.chunkText(i)), voice.speaker, voice.language, grouping.opensParagraph(i), shelfOf(bookId, id),
    )
}

/**
 * The passages from [first] on that are said in one go when they are saved.
 *
 * Every time the model starts speaking it settles anew on how it sounds, and that is the
 * small jump heard between passages. Said in one go they join as a reader would join them,
 * but the longer the model goes on the further it drifts from the voice, and the bigger the
 * jump back when it starts again; [takeUnits] is where the two were best balanced. It stops
 * at a paragraph of the book if there is one in the second half, where a pause belongs anyway.
 */
fun List<SpeechRequest>.takeFrom(first: Int): List<SpeechRequest> {
    val limit = takeUnits(this[first].language)
    var end = first + 1
    var length = units(this[first].text)
    var paragraph = 0
    while (length > 0 && end < size) {
        val next = units(this[end].text)
        if (length >= limit / 2 && this[end].opensParagraph) paragraph = end
        // One with nothing in it to say is a silence of its own.
        if (next == 0 || length + next > limit) return subList(first, if (paragraph > 0) paragraph else end)
        length += next
        end++
    }
    return subList(first, end)
}

/** A chapter's folder. Its id may hold a path from inside the book, so it goes in as a hash. */
fun shelfOf(bookId: String, chapterId: String): String = "$bookId/${sha1(chapterId)}"

private val URL_RE = Regex("""https?://[\w\-._~:/?#\[\]@!${'$'}&'*+,;=%]+""")
private val SPACES_RE = Regex("""\s+""")
private val BARE_BREAK_RE = Regex("""([^\s\p{P}])[ \t]*(?:\n|\z)""")

/**
 * A layout space with Chinese on at least one side and Chinese or a dash, ellipsis or
 * curly quote (U+2010–U+206F) on the other: "押花。 ——大概". Between two Latin words, or
 * a quote and a Latin word, the space is a word break and stays.
 */
private val CJK_GAP_RE = Regex(
    """(?<=[一-鿿぀-ヿ　-〿＀-￯])\s+(?=[一-鿿぀-ヿ　-〿＀-￯\u2010-\u206F])""" +
        """|(?<=[\u2010-\u206F])\s+(?=[一-鿿぀-ヿ　-〿＀-￯])"""
)

/**
 * The text as the voice gets it: the book's own words and punctuation, untouched where
 * the model can make sense of them. Dashes, ellipses, quotation marks and brackets are
 * how a book marks a pause, a trailing-off or a voice changing, and the model was
 * trained on text that has them; deleting them ran "他说——我不去" together as
 * "他说我不去". So the pauses are the model's to judge, and only three things change:
 * a link and our own scene-break mark go (they are not words), a paragraph that ends
 * without punctuation gets a full stop, and layout spaces between Chinese characters go.
 */
fun cleanForTts(text: String): String = text
    .replace(URL_RE, "")
    .replace(Block.SCENE_BREAK, "")
    // A chunk can span paragraphs, and one ending without punctuation (a heading, a
    // line of verse) would otherwise run straight into the next with no pause at all.
    .replace(BARE_BREAK_RE) { m ->
        val last = m.groupValues[1]
        last + if (last[0].code in 0x2E80..0x9FFF) "。" else ". "
    }
    .replace(SPACES_RE, " ")
    .trim()
    .replace(CJK_GAP_RE, "")

/**
 * An overlong passage, cut where a reader would breathe, for the voice only.
 *
 * Chunks are sized to be spoken whole, all but a rare long sentence's: beyond
 * [MAX_PIECE_UNITS] the text is spoken as consecutive pieces split at commas, semicolons
 * and colons, joined into one stream. A clause that is itself too long is left whole
 * rather than cut mid-phrase, and a last piece too short to be spoken safely (see
 * [MIN_PIECE_UNITS]) rides with the one before.
 */
fun speechPieces(text: String): List<String> {
    if (units(text) <= MAX_PIECE_UNITS) return listOf(text)
    val clauses = mutableListOf<String>()
    var start = 0
    text.forEachIndexed { i, c ->
        if (c in CLAUSE_BREAKS) {
            clauses += text.substring(start, i + 1)
            start = i + 1
        }
    }
    if (start < text.length) clauses += text.substring(start)

    val pieces = mutableListOf<String>()
    val current = StringBuilder()
    for (clause in clauses) {
        if (current.isNotEmpty() && units(current.toString() + clause) > MAX_PIECE_UNITS) {
            pieces += current.toString().trim()
            current.clear()
        }
        current.append(clause)
    }
    if (current.isNotBlank()) {
        val tail = current.toString().trim()
        if (pieces.isNotEmpty() && units(tail) < MIN_PIECE_UNITS) pieces[pieces.lastIndex] += tail
        else pieces += tail
    }
    return pieces.filter { it.isNotBlank() }
}

/** CJK characters count one each, Latin words four — about the time each takes to say. */
internal fun units(text: String): Int {
    var cjk = 0
    var words = 0
    var inWord = false
    for (c in text) {
        when {
            c.code in 0x3400..0x9FFF || c.code in 0x3040..0x30FF -> { cjk++; inWord = false }
            c.isLetterOrDigit() -> { if (!inWord) words++; inWord = true }
            else -> inWord = false
        }
    }
    return cjk + words * 4
}

/**
 * The longest a piece may sound, in the model's 15 Hz frames. Ordinary speech uses about
 * three and a half frames per Chinese character; twice that and a margin is still well
 * short of what a runaway produces, and a runaway is cut to a few seconds instead of a
 * minute. Never above what a whole take needs: the model sets memory aside for every frame.
 */
internal fun maxFrames(text: String): Int = minOf(30 + 7 * units(text), 2400)

/**
 * A minute or two of speech. Measured 2026-12 on Chinese passages of 60 units, one, three,
 * five and ten to a take, and on English in two lengths: see docs/design.md. English says
 * its units three times as fast.
 */
private fun takeUnits(language: Language) = if (language == Language.ZH) 330 else 1000

/** As long as a chunk is, but for one holding a single longer sentence: see `ChapterText.STRETCH`. */
private const val MAX_PIECE_UNITS = 160

/** Given a few words alone, the model tends to echo the tail of the last one. */
private const val MIN_PIECE_UNITS = 40
private val CLAUSE_BREAKS = setOf('，', '；', '：', ',', ';', ':')
