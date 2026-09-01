package com.example.readio.data.translation

import android.util.Log
import com.example.readio.data.repository.SettingsStore
import com.example.readio.domain.error.Codes
import com.example.readio.domain.error.ReadioException
import com.example.readio.domain.model.Language
import com.example.readio.domain.model.TranslationMode
import com.example.readio.domain.translation.TranslationEngine
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "SmartTranslation"

/**
 * The reader picks 设备内 or 在线; this picks up the pieces.
 *
 * A failed online call falls back to the on-device model without saying anything — a
 * translation that arrives a little worse beats one that does not arrive, and the
 * network failing mid-paragraph is not news.
 *
 * Bad credentials are the exception, because they are not a passing failure but a
 * setting that is wrong and will stay wrong. Online is switched off once, so every
 * later paragraph goes straight to the device instead of paying for a round trip that
 * cannot succeed, and the reader is told this once rather than on every long press.
 */
@Singleton
class SmartTranslationEngine @Inject constructor(
    private val volcengine: VolcengineTranslationEngine,
    private val mlKit: MlKitTranslationEngine,
    private val settings: SettingsStore,
) : TranslationEngine {

    override suspend fun translate(text: String, from: Language, to: Language): String? {
        val online = try {
            volcengine.translate(text, from, to)
        } catch (e: ReadioException) {
            if (e.code == Codes.TRN_CREDENTIALS) {
                settings.setTranslationMode(TranslationMode.ON_DEVICE)
                throw e
            }
            Log.w(TAG, "online translation failed, falling back: ${e.message}")
            null
        }
        return online ?: mlKit.translate(text, from, to)
    }
}
