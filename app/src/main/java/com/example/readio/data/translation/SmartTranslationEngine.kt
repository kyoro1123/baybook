package com.example.readio.data.translation

import android.util.Log
import com.example.readio.domain.model.Language
import com.example.readio.domain.translation.TranslationEngine
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "SmartTranslation"

/**
 * The reader picks 设备内 or 在线; this picks up the pieces.
 *
 * Online without credentials is not online, and an online call that fails falls back
 * to the on-device model rather than surfacing an error — a translation that arrives a
 * little worse beats one that does not arrive. Only a credential problem is passed
 * through, because that one is the reader's to fix.
 */
@Singleton
class SmartTranslationEngine @Inject constructor(
    private val volcengine: VolcengineTranslationEngine,
    private val mlKit: MlKitTranslationEngine,
) : TranslationEngine {

    override suspend fun translate(text: String, from: Language, to: Language): String? =
        runCatching { volcengine.translate(text, from, to) }
            .onFailure { Log.w(TAG, "online translation failed, falling back: ${it.message}") }
            .getOrNull()
            ?: mlKit.translate(text, from, to)
}
