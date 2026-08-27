package com.example.readio.domain.model

/** The only two languages Readio supports (decision D8). */
enum class Language(val code: String) {
    ZH("zh"),
    EN("en");

    companion object {
        fun fromTag(tag: String): Language = if (tag.startsWith("zh")) ZH else EN

        /**
         * Detect from the text itself rather than EPUB metadata, which is frequently
         * missing or wrong. Latin when more than a third of sampled characters are
         * ASCII letters.
         */
        fun detect(sample: String): Language =
            if (sample.count { it in 'A'..'Z' || it in 'a'..'z' } > sample.length / 3) EN else ZH
    }
}
