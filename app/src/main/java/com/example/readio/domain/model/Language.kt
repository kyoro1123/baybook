package com.example.readio.domain.model

/**
 * The only two languages Readio supports. Set by the user on each book — never
 * detected from the text — and from there it decides the synthesis language and the
 * translation direction.
 */
enum class Language(val code: String, val label: String) {
    ZH("zh", "中文"),
    EN("en", "English");

    /** The direction translation runs in, given this is the book's language. */
    val translateTo: Language get() = if (this == ZH) EN else ZH

    companion object {
        fun fromTag(tag: String?): Language? = when {
            tag == null -> null
            tag.startsWith("zh") -> ZH
            tag.startsWith("en") -> EN
            else -> null
        }
    }
}
