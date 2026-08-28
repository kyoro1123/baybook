package com.example.readio.domain.translation

import com.example.readio.domain.model.Language

/**
 * One passage in, one passage out.
 *
 * Both languages are always known — the book states which one it is in, and the other
 * is where a translation goes — so there is no detection here and no ISO plumbing.
 *
 * Returns null when this engine cannot do the job and another might; throws a
 * ReadioException when the reader has to be told something specific. That distinction
 * is what SmartTranslationEngine falls back on.
 */
interface TranslationEngine {
    suspend fun translate(text: String, from: Language, to: Language): String?
}
