package com.example.readio.data.translation

import com.example.readio.domain.error.Codes
import com.example.readio.domain.error.ErrorCode
import com.example.readio.domain.error.ReadioException
import com.example.readio.domain.model.Language
import com.example.readio.domain.translation.OnDeviceEngine
import com.example.readio.domain.translation.OnlineEngine
import com.example.readio.domain.translation.Translation
import com.example.readio.domain.translation.TranslationEngine
import com.example.readio.domain.translation.TranslationSource
import com.example.readio.domain.translation.Translator
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The reader picks 设备内 or 在线; this picks up the pieces.
 *
 * Online first when configured. A passing failure — the network, a rate limit — falls
 * back to the on-device model without a word: a slightly worse translation beats none,
 * and the train going into a tunnel is not news.
 *
 * A failure that will not pass by itself — the key is wrong, the balance is gone, the
 * model name does not exist — is different. Online is switched off through [disable], so
 * every later paragraph goes straight to the device instead of paying for a round trip
 * that cannot succeed, and the reader is told once, alongside the translation they asked
 * for.
 *
 * Finished translations are remembered for the session. Long-pressing the same
 * paragraph twice is common (dismiss, then want it back), and the second time should
 * cost neither a request nor a wait.
 */
@Singleton
class SmartTranslator @Inject constructor(
    @param:OnlineEngine private val online: TranslationEngine,
    @param:OnDeviceEngine private val onDevice: TranslationEngine,
    private val disable: OnlineSwitch,
) : Translator {

    private val memory = object : LinkedHashMap<String, Translation>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, Translation>) = size > MEMORY
    }

    override suspend fun translate(text: String, from: Language, to: Language): Translation {
        val key = "$from>$to\u0000$text"
        synchronized(memory) { memory[key] }?.let { return it }

        var notice: ErrorCode? = null
        val remote = try {
            online.translate(text, from, to)
        } catch (e: ReadioException) {
            if (e.code !in STANDING_FAILURES) throw e
            disable.turnOffOnline()
            notice = e.code
            null
        }

        val result = if (remote != null) {
            Translation(remote, TranslationSource.ONLINE)
        } else {
            val local = onDevice.translate(text, from, to)
                ?: throw ReadioException(Codes.UNKNOWN, "no engine produced a translation")
            Translation(local, TranslationSource.ON_DEVICE, notice)
        }
        // The notice is for this moment only; a cached hit later has nothing to report.
        synchronized(memory) { memory[key] = result.copy(notice = null) }
        return result
    }

    private companion object {
        const val MEMORY = 64

        /** Failures that will still be failures on the next paragraph. */
        val STANDING_FAILURES = setOf(Codes.TRN_CREDENTIALS, Codes.TRN_QUOTA, Codes.TRN_CONFIG)
    }
}

/** Turning online translation off. An interface only so the router can be tested. */
fun interface OnlineSwitch {
    suspend fun turnOffOnline()
}
