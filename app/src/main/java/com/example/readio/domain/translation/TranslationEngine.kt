package com.example.readio.domain.translation

/**
 * One string in, one string out. Two languages only — 中文 and English — because the
 * book states which one it is in and the other is where a translation goes.
 *
 * Returns null when this engine cannot do it, and throws only on something genuinely
 * broken. That distinction is what lets [SmartTranslationEngine] fall back quietly.
 */
interface TranslationEngine {
    suspend fun translate(text: String, targetLang: String, sourceLang: String? = null): String?
}
