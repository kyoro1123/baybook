package com.example.readio.data.translation

import android.util.Log
import com.example.readio.data.repository.SettingsStore
import com.example.readio.domain.translation.TranslationEngine
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "SmartTranslation"

/**
 * The reader picks 设备内 or 在线; this picks up the pieces.
 *
 * Online without credentials is not online, and an online call that fails falls back
 * to the on-device model rather than surfacing an error — a translation that arrives
 * a little worse beats one that does not arrive.
 */
@Singleton
class SmartTranslationEngine @Inject constructor(
    private val volcengine: VolcengineTranslationEngine,
    private val mlKit: MlKitTranslationEngine,
    private val settingsRepository: SettingsStore
) : TranslationEngine {

    override suspend fun translate(text: String, targetLang: String, sourceLang: String?): String? {
        if (!settingsRepository.translation().canUseOnline) {
            return mlKit.translate(text, targetLang, sourceLang)
        }
        return runCatching { volcengine.translate(text, targetLang, sourceLang) }
            .onFailure { Log.w(TAG, "Volcengine failed, falling back to ML Kit: ${it.message}") }
            .getOrNull()
            ?: mlKit.translate(text, targetLang, sourceLang)
    }
}
