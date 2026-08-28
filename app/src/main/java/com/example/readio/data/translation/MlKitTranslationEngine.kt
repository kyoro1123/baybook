package com.example.readio.data.translation

import com.example.readio.domain.error.Codes
import com.example.readio.domain.error.ReadioException
import com.example.readio.domain.model.Language
import com.example.readio.domain.translation.TranslationEngine
import com.google.android.gms.tasks.Task
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * On-device translation, and the reason translation works on a plane.
 *
 * The first call for a direction downloads a model of roughly 15 MB; after that there
 * is no network involved at all. That first wait is the one thing worth saying out
 * loud, so it gets its own error code rather than arriving as "翻译失败".
 *
 * Two directions exist, so the two translators are built once and kept.
 */
@Singleton
class MlKitTranslationEngine @Inject constructor() : TranslationEngine {

    private val translators = mutableMapOf<String, Translator>()

    override suspend fun translate(text: String, from: Language, to: Language): String? {
        if (from == to) return null
        val translator = translatorFor(from, to)
        return try {
            withTimeout(DOWNLOAD_TIMEOUT_MS) { translator.downloadModelIfNeeded().await() }
            withTimeout(TRANSLATE_TIMEOUT_MS) { translator.translate(text).await() }
        } catch (e: TimeoutCancellationException) {
            throw ReadioException(Codes.TRN_MODEL_MISSING, "$from→$to timed out", e)
        } catch (e: Exception) {
            // Every failure here is the model not being present and not obtainable:
            // once it is on the device, translation is arithmetic.
            throw ReadioException(Codes.TRN_MODEL_MISSING, "$from→$to", e)
        }
    }

    private fun translatorFor(from: Language, to: Language): Translator =
        synchronized(translators) {
            translators.getOrPut("$from→$to") {
                Translation.getClient(
                    TranslatorOptions.Builder()
                        .setSourceLanguage(from.mlKit)
                        .setTargetLanguage(to.mlKit)
                        .build()
                )
            }
        }

    private val Language.mlKit: String
        get() = if (this == Language.ZH) TranslateLanguage.CHINESE else TranslateLanguage.ENGLISH

    private companion object {
        const val DOWNLOAD_TIMEOUT_MS = 120_000L
        const val TRANSLATE_TIMEOUT_MS = 15_000L
    }
}

/** `Task<Void>` delivers null on success, which Kotlin will not accept as a value. */
private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { cont ->
    @Suppress("UNCHECKED_CAST")
    addOnSuccessListener { result -> if (cont.isActive) cont.resume((result ?: Unit) as T) }
    addOnFailureListener { e -> if (cont.isActive) cont.resumeWithException(e) }
}
