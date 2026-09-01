package com.example.readio.data.audio

/**
 * Sanitize text before sending to a TTS engine.
 *
 * Kept: 。，！？；：、… drive pausing and rhythm; · appears in transliterated names
 * (哈利·波特); Latin letters and digits are untouched.
 */
private val URL_RE      = Regex("""https?://[\w\-._~:/?#\[\]@!${'$'}&'*+,;=%]+""")
private val SPACES_RE   = Regex("""\s+""")
private val CJK_GAP_RE  = Regex("""(?<=[一-鿿぀-ヿ])\s+(?=[一-鿿぀-ヿ])""")
private val VISUAL_RE   = Regex("""[""''「」『』《》〈〉〔〕【】（）()\[\]{}\*_—－]""")
private val REPEAT_RE   = Regex("""([，。？！；：,.?!;:、])\1+""")

internal fun cleanForTts(text: String): String = text
    .replace(URL_RE, "")
    .replace(SPACES_RE, " ")
    .trim()
    .replace(CJK_GAP_RE, "")
    .replace(VISUAL_RE, "")
    .replace(REPEAT_RE, "$1")

