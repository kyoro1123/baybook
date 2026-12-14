package com.example.readio.domain.translation

import com.example.readio.domain.error.ErrorCode
import com.example.readio.domain.model.Language
import javax.inject.Qualifier

/**
 * One passage in, one passage out.
 *
 * Both languages are always known — the book states which one it is in, and the other
 * is where a translation goes — so there is no detection here and no ISO plumbing.
 *
 * Returns null when this engine cannot do the job and another might; throws a
 * ReadioException when the reader has to be told something specific. That distinction
 * is what the translator falls back on.
 */
interface TranslationEngine {
    suspend fun translate(text: String, from: Language, to: Language): String?
}

/** Where a translation came from, so the card can say so in its caption. */
enum class TranslationSource { ONLINE, ON_DEVICE }

/**
 * What the reader gets back from a long press.
 *
 * [notice] is set when online translation had to be switched off — a wrong key, an
 * empty balance — and the paragraph was translated on the device instead. The reader is
 * owed both: the translation they asked for, and one sentence about why it came from
 * somewhere else.
 */
data class Translation(
    val text: String,
    val source: TranslationSource,
    val notice: ErrorCode? = null,
)

/** The reader-facing entry point: routing, fallback and caching in one place. */
interface Translator {
    suspend fun translate(text: String, from: Language, to: Language): Translation
}

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class OnlineEngine

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class OnDeviceEngine
