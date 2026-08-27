package com.example.readio.data.translation

import android.util.Log
import com.example.readio.domain.repository.SettingsRepository
import com.example.readio.domain.translation.TranslationEngine
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "SmartTranslation"

/**
 * Routes to Volcengine when credentials exist, otherwise to on-device ML Kit.
 * The user never picks an engine (decision D2) — a failed cloud call falls back
 * silently, so translation always produces a result if one is possible at all.
 */
@Singleton
class SmartTranslationEngine @Inject constructor(
    private val volcengine: VolcengineTranslationEngine,
    private val mlKit: MlKitTranslationEngine,
    private val settingsRepository: SettingsRepository
) : TranslationEngine {

    override suspend fun translate(text: String, targetLang: String, sourceLang: String?): String? {
        if (!settingsRepository.translation().isConfigured) {
            return mlKit.translate(text, targetLang, sourceLang)
        }
        return runCatching { volcengine.translate(text, targetLang, sourceLang) }
            .onFailure { Log.w(TAG, "Volcengine failed, falling back to ML Kit: ${it.message}") }
            .getOrNull()
            ?: mlKit.translate(text, targetLang, sourceLang)
    }
}
