package com.example.readio.data.epub

import java.io.ByteArrayOutputStream

/**
 * Turning an EPUB href into a zip entry path.
 *
 * Pure functions, because both rules here are silent failures when they are wrong: an
 * undecoded `%20` makes the chapter come back empty, and an unresolved `../` points at
 * a path that does not exist. Neither raises anything — the chapter just goes blank.
 */
object EpubPaths {

    /** Resolves [href] against the directory that contained the document referencing it. */
    fun resolve(baseDir: String, href: String): String {
        val target = percentDecode(href.substringBefore('#'))
        val parts = ArrayDeque<String>()
        for (segment in baseDir.split('/') + target.split('/')) {
            when (segment) {
                "", "." -> Unit
                ".." -> parts.removeLastOrNull()
                else -> parts.addLast(segment)
            }
        }
        return parts.joinToString("/")
    }

    /** The file name a TOC entry points at, for matching against the spine. */
    fun fileName(href: String): String =
        percentDecode(href.substringBefore('#')).substringAfterLast('/')

    /**
     * Percent-decoding only.
     *
     * Deliberately not `URLDecoder`, which also turns `+` into a space — that is form
     * encoding, and it would corrupt a file genuinely named `a+b.xhtml`.
     */
    fun percentDecode(value: String): String {
        if ('%' !in value) return value
        val out = StringBuilder(value.length)
        val pending = ByteArrayOutputStream()

        fun flush() {
            if (pending.size() > 0) {
                out.append(String(pending.toByteArray(), Charsets.UTF_8))
                pending.reset()
            }
        }

        var i = 0
        while (i < value.length) {
            val byte = if (value[i] == '%' && i + 3 <= value.length) {
                value.substring(i + 1, i + 3).toIntOrNull(16)
            } else {
                null
            }
            if (byte != null) {
                pending.write(byte)
                i += 3
            } else {
                flush()
                out.append(value[i])
                i++
            }
        }
        flush()
        return out.toString()
    }
}
