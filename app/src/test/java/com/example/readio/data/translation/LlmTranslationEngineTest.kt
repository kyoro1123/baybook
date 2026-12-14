package com.example.readio.data.translation

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.example.readio.data.repository.SettingsStore
import com.example.readio.domain.error.Codes
import com.example.readio.domain.error.ReadioException
import com.example.readio.domain.model.Language
import com.example.readio.domain.model.TranslationConfig
import com.example.readio.domain.model.TranslationMode
import com.example.readio.domain.model.TranslationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.concurrent.TimeUnit

/**
 * The OpenAI-compatible contract every provider shares, and the split the router relies
 * on: settings that are wrong throw a code, anything passing returns null.
 */
class LlmTranslationEngineTest {

    private lateinit var server: MockWebServer
    private lateinit var engine: LlmTranslationEngine
    private lateinit var config: TranslationConfig
    private lateinit var dir: File
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
        dir = Files.createTempDirectory("llm").toFile()
        val store = PreferenceDataStoreFactory.create(scope = scope) { File(dir, "t.preferences_pb") }
        engine = LlmTranslationEngine(
            http = OkHttpClient.Builder().readTimeout(1, TimeUnit.SECONDS).build(),
            json = json,
            settings = SettingsStore(store),
        )
        config = TranslationConfig(
            mode = TranslationMode.ONLINE,
            provider = TranslationProvider.CUSTOM,
            apiKey = "sk-test",
            model = "test-model",
            customBaseUrl = server.url("/v1").toString(),
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
        scope.cancel()
        dir.deleteRecursively()
    }

    private fun reply(content: String) = MockResponse()
        .setHeader("Content-Type", "application/json")
        .setBody("""{"choices":[{"index":0,"message":{"role":"assistant","content":${json.encodeToString(kotlinx.serialization.serializer<String>(), content)}}}]}""")

    @Test
    fun `posts a chat completion to the configured endpoint`() = runBlocking {
        server.enqueue(reply("你好，世界。"))

        val result = engine.translateWith(config, "Hello, world.", Language.EN, Language.ZH)

        assertEquals("你好，世界。", result)
        val request = server.takeRequest()
        assertEquals("/v1/chat/completions", request.path)
        assertEquals("Bearer sk-test", request.getHeader("Authorization"))
        val body = json.parseToJsonElement(request.body.readUtf8()).jsonObject
        assertEquals("test-model", body["model"]!!.jsonPrimitive.content)
        val messages = body["messages"]!!.jsonArray
        assertEquals("system", messages[0].jsonObject["role"]!!.jsonPrimitive.content)
        assertTrue(messages[0].jsonObject["content"]!!.jsonPrimitive.content.contains("简体中文"))
        assertEquals("Hello, world.", messages[1].jsonObject["content"]!!.jsonPrimitive.content)
    }

    @Test
    fun `a provider preset supplies its own model when none is typed`() = runBlocking {
        server.enqueue(reply("ok"))
        val preset = config.copy(model = "")
        assertEquals("ok", engine.translateWith(preset.copy(provider = TranslationProvider.CUSTOM, model = "x"), "a", Language.EN, Language.ZH))
        assertEquals("deepseek-chat", TranslationConfig(provider = TranslationProvider.DEEPSEEK).effectiveModel)
        assertEquals("https://api.deepseek.com", TranslationConfig(provider = TranslationProvider.DEEPSEEK).baseUrl)
    }

    @Test
    fun `reasoning scratch work is stripped from the answer`() = runBlocking {
        server.enqueue(reply("<think>the user wants Chinese</think>\n\n你好"))
        assertEquals("你好", engine.translateWith(config, "Hello", Language.EN, Language.ZH))
    }

    @Test
    fun `a rejected key is reported as credentials`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":{"message":"bad key"}}"""))
        assertEquals(Codes.TRN_CREDENTIALS, failureOf { engine.translateWith(config, "Hello", Language.EN, Language.ZH) })
    }

    @Test
    fun `an empty balance is reported as quota`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(402))
        assertEquals(Codes.TRN_QUOTA, failureOf { engine.translateWith(config, "Hello", Language.EN, Language.ZH) })
    }

    @Test
    fun `an unknown model is reported as configuration`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(404).setBody("""{"error":{"message":"model not found"}}"""))
        assertEquals(Codes.TRN_CONFIG, failureOf { engine.translateWith(config, "Hello", Language.EN, Language.ZH) })
    }

    @Test
    fun `rate limits and server errors pass quietly`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(429))
        assertNull(engine.translateWith(config, "Hello", Language.EN, Language.ZH))
        server.enqueue(MockResponse().setResponseCode(503))
        assertNull(engine.translateWith(config, "Hello", Language.EN, Language.ZH))
    }

    @Test
    fun `a dropped connection passes quietly`() = runBlocking {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))
        assertNull(engine.translateWith(config, "Hello", Language.EN, Language.ZH))
    }

    @Test
    fun `a malformed body passes quietly`() = runBlocking {
        server.enqueue(MockResponse().setBody("<html>gateway</html>"))
        assertNull(engine.translateWith(config, "Hello", Language.EN, Language.ZH))
    }

    @Test
    fun `nothing is sent when there is nothing to translate`() = runBlocking {
        assertNull(engine.translateWith(config, "   ", Language.EN, Language.ZH))
        assertNull(engine.translateWith(config, "Hello", Language.EN, Language.EN))
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `settings without a key are never used online`() {
        assertTrue(!config.copy(apiKey = "").canUseOnline)
        assertTrue(!config.copy(mode = TranslationMode.ON_DEVICE).canUseOnline)
        assertTrue(!config.copy(customBaseUrl = "").canUseOnline)
        assertTrue(config.canUseOnline)
    }

    private suspend fun failureOf(block: suspend () -> Any?): Any? = try {
        block(); null
    } catch (e: ReadioException) {
        e.code
    }
}
