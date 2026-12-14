package com.example.readio.data.translation

import com.example.readio.data.repository.SettingsStore
import com.example.readio.domain.error.Codes
import com.example.readio.domain.error.ReadioException
import com.example.readio.domain.model.Language
import com.example.readio.domain.model.TranslationConfig
import com.example.readio.domain.translation.TranslationEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Translation by a large language model, over the OpenAI chat-completions protocol.
 *
 * One engine for every provider, because they all speak the same wire format: DeepSeek,
 * SiliconFlow, DashScope, and anything self-hosted behind an OpenAI-compatible gateway.
 * Choosing a provider only changes a base URL and a model name.
 *
 * A model rather than a dedicated MT service because what is being translated is prose
 * from a book — dialogue, idiom, names that recur — and that is what general models do
 * noticeably better, at a price low enough that a reader never has to think about it.
 *
 * Failure splits two ways, and [SmartTranslator] depends on the split:
 *  - the reader's settings are wrong (key, balance, model) → [ReadioException], because
 *    that will stay wrong until they fix it and they should be told once;
 *  - anything passing (network, rate limit, a server having a bad minute) → null, and
 *    the on-device model answers instead without a word.
 */
@Singleton
class LlmTranslationEngine @Inject constructor(
    http: OkHttpClient,
    private val json: Json,
    private val settings: SettingsStore,
) : TranslationEngine {

    /**
     * A model writes its answer before sending it, so a long paragraph can take longer
     * than the LAN server's thirty-second read budget. The connection pool is shared.
     */
    private val http = http.newBuilder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .build()

    override suspend fun translate(text: String, from: Language, to: Language): String? {
        val config = settings.translation()
        if (!config.canUseOnline) return null
        return translateWith(config, text, from, to)
    }

    /** With explicit settings — what "测试连接" uses before anything is saved as working. */
    suspend fun translateWith(
        config: TranslationConfig,
        text: String,
        from: Language,
        to: Language,
    ): String? = withContext(Dispatchers.IO) {
        if (from == to || text.isBlank()) return@withContext null

        val payload = json.encodeToString(
            ChatRequest.serializer(),
            ChatRequest(
                model = config.effectiveModel,
                messages = listOf(
                    ChatMessage("system", systemPrompt(from, to)),
                    ChatMessage("user", text),
                ),
                temperature = TEMPERATURE,
            ),
        )
        val request = Request.Builder()
            .url("${config.baseUrl.trimEnd('/')}/chat/completions")
            .header("Authorization", "Bearer ${config.apiKey.trim()}")
            .post(payload.toRequestBody(JSON_TYPE))
            .build()

        val body = try {
            http.newCall(request).execute().use { response ->
                when (response.code) {
                    in 200..299 -> response.body?.string().orEmpty()
                    401, 403 -> throw ReadioException(Codes.TRN_CREDENTIALS, "HTTP ${response.code}")
                    402 -> throw ReadioException(Codes.TRN_QUOTA, "HTTP 402")
                    // The request itself is wrong — almost always a model name the
                    // provider does not have, or a custom URL that is not the API root.
                    400, 404, 422 -> throw ReadioException(
                        Codes.TRN_CONFIG,
                        "HTTP ${response.code} ${response.body?.string().orEmpty().take(300)}",
                    )
                    else -> return@withContext null
                }
            }
        } catch (e: IOException) {
            return@withContext null
        }

        val reply = runCatching { json.decodeFromString(ChatResponse.serializer(), body) }.getOrNull()
        reply?.choices?.firstOrNull()?.message?.content?.let(::clean)?.takeIf { it.isNotBlank() }
    }

    private companion object {
        val JSON_TYPE = "application/json; charset=utf-8".toMediaType()

        /**
         * DeepSeek's own guidance for translation. Literary text reads stilted when a
         * model is pinned near zero; this keeps it fluent without letting it wander.
         */
        const val TEMPERATURE = 1.3

        /**
         * Reasoning models (deepseek-reasoner, qwen3 in thinking mode) may put their
         * scratch work inline. It is never part of the translation.
         */
        val THINKING = Regex("(?s)<think>.*?</think>")

        fun clean(content: String): String = content.replace(THINKING, "").trim()

        fun systemPrompt(from: Language, to: Language): String =
            "你是一位出版级的文学译者。把用户发来的${from.prose}段落翻译成${to.prose}。" +
                "要求：忠实原意，保留语气、修辞和人名；译文自然流畅，读起来像正式出版的译本；" +
                "保持原有的分行。只输出译文本身，不要解释，不要加引号，不要重复原文。"

        val Language.prose: String
            get() = when (this) {
                Language.ZH -> "简体中文"
                Language.EN -> "英文"
            }
    }
}

// ── Wire format ───────────────────────────────────────────────────────────────

@Serializable
private data class ChatRequest(
    val model: String,
    val messages: List<ChatMessage>,
    val temperature: Double,
    val stream: Boolean = false,
)

@Serializable
private data class ChatMessage(val role: String, val content: String)

@Serializable
private data class ChatResponse(val choices: List<Choice> = emptyList())

@Serializable
private data class Choice(val message: ChatMessage? = null)
