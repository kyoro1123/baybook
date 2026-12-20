package app.baybook.data.speech

import app.baybook.domain.model.Language
import app.baybook.domain.model.Speaker
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest

/**
 * One sentence to be spoken, and everything needed to speak it.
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
) {
    /** SHA-1 of everything that decides the audio, including the engine version. */
    val key: String by lazy {
        val digest = MessageDigest.getInstance("SHA-1")
            .digest("$ENGINE_VERSION|${speaker.id}|${language.code}|$text".toByteArray())
        digest.joinToString("") { "%02x".format(it) }
    }

    /**
     * The sampling seed, derived from the content so a sentence sounds the same every
     * time it is made — which matters because a cancelled load is retried from the byte
     * it stopped at, and the retry has to produce the same bytes.
     */
    val seed: Long get() = key.take(12).toLong(16)

    fun toUri(): String =
        "$SCHEME://s?v=${speaker.id}&l=${language.code}&t=${URLEncoder.encode(text, "UTF-8")}"

    companion object {
        const val SCHEME = "speech"

        /**
         * Bumped whenever the model files or synthesis settings change, which retires the
         * cache. Never reset: a number used before would serve that engine's old audio.
         */
        const val ENGINE_VERSION = 5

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
            return SpeechRequest(text, speaker, language)
        }
    }
}

/**
 * Sanitise text before it reaches the voice.
 *
 * Kept: 。，！？；：、… drive pausing and rhythm; · appears in transliterated names
 * (哈利·波特); Latin letters and digits are untouched. Dropped: what only the eye reads —
 * links, brackets and quotation marks, emphasis marks, runs of repeated punctuation.
 */
private val URL_RE = Regex("""https?://[\w\-._~:/?#\[\]@!${'$'}&'*+,;=%]+""")
private val SPACES_RE = Regex("""\s+""")
private val CJK_GAP_RE = Regex("""(?<=[一-鿿぀-ヿ])\s+(?=[一-鿿぀-ヿ])""")
private val VISUAL_RE = Regex("""["“”‘’「」『』《》〈〉〔〕【】（）()\[\]{}*_—－]""")
private val REPEAT_RE = Regex("""([，。？！；：,.?!;:、])\1+""")

fun cleanForTts(text: String): String = text
    .replace(URL_RE, "")
    .replace(SPACES_RE, " ")
    .trim()
    .replace(CJK_GAP_RE, "")
    .replace(VISUAL_RE, "")
    .replace(REPEAT_RE, "$1")

/**
 * A long sentence, cut where a reader would breathe, for the voice only.
 *
 * The model's delivery drifts over a very long passage and the first sound takes longer
 * to arrive, so beyond about [MAX_PIECE_UNITS] a sentence is spoken as consecutive
 * pieces split at commas, semicolons and colons. The pieces join into one stream; the
 * highlight on screen still covers the whole sentence. A clause that is itself too long
 * is left whole rather than cut mid-phrase.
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
    if (current.isNotBlank()) pieces += current.toString().trim()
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
 * minute. Never above the model's own default of 2000, which its context is sized for.
 */
internal fun maxFrames(text: String): Int = minOf(30 + 7 * units(text), 2000)

private const val MAX_PIECE_UNITS = 80
private val CLAUSE_BREAKS = setOf('，', '；', '：', ',', ';', ':')
