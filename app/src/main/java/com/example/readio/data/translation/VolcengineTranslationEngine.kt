package com.example.readio.data.translation

import com.example.readio.data.repository.SettingsStore
import com.example.readio.domain.error.Codes
import com.example.readio.domain.error.ReadioException
import com.example.readio.domain.model.Language
import com.example.readio.domain.translation.TranslationEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Volcengine 机器翻译大模型 v3, over the same client as everything else.
 *
 * That matters more than it looks: this used to open its own connection with no
 * timeouts, so a translation started on a bad network never came back and the card
 * said "翻译中…" forever. The shared client gives up in five seconds.
 *
 * Credentials are the reader's own; without them this engine declines and the
 * on-device model takes over.
 */
@Singleton
class VolcengineTranslationEngine @Inject constructor(
    private val http: OkHttpClient,
    private val json: Json,
    private val settings: SettingsStore,
) : TranslationEngine {

    override suspend fun translate(text: String, from: Language, to: Language): String? =
        withContext(Dispatchers.IO) {
            val config = settings.translation()
            if (!config.canUseOnline) return@withContext null

            val payload = json.encodeToString(
                TranslateRequest.serializer(),
                TranslateRequest(to.code, listOf(text), from.code),
            )
            val request = Request.Builder()
                .url(ENDPOINT)
                .header("X-Api-App-Key", config.appId.trim())
                .header("X-Api-Access-Key", config.accessKey.trim())
                .header("X-Api-Resource-Id", RESOURCE_ID)
                .header("X-Api-Request-Id", UUID.randomUUID().toString())
                .post(payload.toRequestBody(JSON_TYPE))
                .build()

            val body = try {
                http.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        throw ReadioException(Codes.NET_UNREACHABLE, "HTTP ${response.code}")
                    }
                    response.body?.string().orEmpty()
                }
            } catch (e: IOException) {
                throw ReadioException(Codes.NET_UNREACHABLE, ENDPOINT, e)
            }

            val reply = json.decodeFromString(TranslateResponse.serializer(), body)
            when {
                reply.code == SUCCESS -> reply.data?.translations?.firstOrNull()?.text
                    ?.takeIf { it.isNotBlank() }
                // Bad credentials are the reader's to fix, and saying so beats silently
                // producing a worse translation from the on-device model.
                reply.code in CREDENTIAL_CODES ->
                    throw ReadioException(Codes.TRN_CREDENTIALS, "code=${reply.code}")
                else -> null
            }
        }

    private companion object {
        const val ENDPOINT =
            "https://openspeech.bytedance.com/api/v3/machine_translation/matx_translate"
        const val RESOURCE_ID = "volc.speech.mt"
        const val SUCCESS = 20000000
        val CREDENTIAL_CODES = setOf(45000001, 45000002, 55000031)
        val JSON_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}

@Serializable
private data class TranslateRequest(
    @SerialName("target_language") val targetLanguage: String,
    @SerialName("text_list") val textList: List<String>,
    @SerialName("source_language") val sourceLanguage: String,
)

@Serializable
private data class TranslateResponse(
    val code: Int = -1,
    val message: String = "",
    val data: TranslateData? = null,
)

@Serializable
private data class TranslateData(
    @SerialName("translation_list") val translations: List<TranslationItem> = emptyList(),
)

@Serializable
private data class TranslationItem(
    @SerialName("translation") val text: String = "",
)
