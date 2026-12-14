package com.example.readio.data.tts

import com.example.readio.domain.error.Codes
import com.example.readio.domain.error.ReadioException
import com.example.readio.domain.model.Language
import com.example.readio.domain.model.ServerConfig
import com.example.readio.domain.model.VoiceSpec
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * The protocol contract, verified without a server and without a device.
 *
 * This is the reason the synthesis client sits behind an interface at all: every shape
 * the server can answer with — including the failures that are awkward to provoke for
 * real — is reachable here in milliseconds.
 */
class SynthesisApiTest {

    private lateinit var server: MockWebServer
    private lateinit var api: SynthesisApi
    private lateinit var config: ServerConfig

    private val voice = VoiceSpec(voiceId = "laowang", language = Language.ZH)

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
        api = SynthesisApi(
            http = OkHttpClient.Builder()
                .connectTimeout(1, TimeUnit.SECONDS)
                .readTimeout(1, TimeUnit.SECONDS)
                .build(),
            json = Json { ignoreUnknownKeys = true; encodeDefaults = true },
        )
        config = ServerConfig(baseUrl = server.url("/").toString().trimEnd('/'), token = "secret")
    }

    @After
    fun tearDown() = server.shutdown()

    // ── Submitting ────────────────────────────────────────────────────────────

    @Test
    fun `submit sends the client-computed job id and the sentences`() = runBlocking {
        server.enqueue(json("""{"state":"queued","total":2}"""))

        val status = api.submit(config, "abc123", voice, listOf("第一句。", "第二句。"))

        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/v1/jobs", request.path)
        assertEquals("Bearer secret", request.getHeader("Authorization"))
        val body = request.body.readUtf8()
        assertTrue("job id must be in the body", body.contains(""""job_id":"abc123""""))
        assertTrue("voice must be in the body", body.contains(""""voice_id":"laowang""""))
        assertTrue("language must be in the body", body.contains(""""lang":"zh""""))
        assertTrue("sentences must be in the body", body.contains("第一句。"))
        // Paragraph indices are deliberately absent: the server knows nothing of chunks.
        assertFalse(body.contains("paragraph"))
        assertEquals(JobState.QUEUED, status.state)
    }

    @Test
    fun `status reports running with no durations yet`() = runBlocking {
        server.enqueue(json("""{"state":"running"}"""))
        val status = api.status(config, "abc123")
        assertEquals(JobState.RUNNING, status.state)
        assertTrue(status.durations.isEmpty())
    }

    @Test
    fun `a finished job carries one duration per sentence`() = runBlocking {
        server.enqueue(json("""{"state":"succeeded","durations":[1200,900,1500]}"""))
        val status = api.status(config, "abc123")
        assertEquals(JobState.DONE, status.state)
        assertEquals(listOf(1200L, 900L, 1500L), status.durations)
    }

    @Test
    fun `succeeded is accepted as a synonym for done`() = runBlocking {
        server.enqueue(json("""{"state":"succeeded","total":1,"durations":[500]}"""))
        assertEquals(JobState.DONE, api.status(config, "abc123").state)
    }

    @Test
    fun `an unknown state does not throw`() = runBlocking {
        server.enqueue(json("""{"state":"something-new"}"""))
        assertEquals(JobState.UNKNOWN, api.status(config, "abc123").state)
    }

    @Test
    fun `unknown fields from a newer server are ignored`() = runBlocking {
        server.enqueue(json("""{"state":"succeeded","durations":[10],"eta_seconds":42}"""))
        assertEquals(JobState.DONE, api.status(config, "abc123").state)
    }

    // ── Failures ──────────────────────────────────────────────────────────────

    @Test
    fun `a failed job surfaces the server's own error code`() = runBlocking {
        server.enqueue(json("""{"state":"failed","error":{"code":"SRV_VOICE_MISSING"}}"""))
        val status = api.status(config, "abc123")
        assertEquals(JobState.FAILED, status.state)
        assertEquals(Codes.SRV_VOICE_MISSING, status.failure)
    }

    @Test
    fun `401 becomes an auth code, not a raw message`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(401).setBody("Unauthorized: bad token"))
        val thrown = runCatching { api.status(config, "abc123") }.exceptionOrNull()
        assertEquals(Codes.NET_AUTH, (thrown as ReadioException).code)
        // The server's wording is kept for the log, never for the reader.
        assertTrue(thrown.detail!!.contains("Unauthorized"))
    }

    @Test
    fun `404 on a job route means the server forgot the job, not that the voice is gone`() = runBlocking {
        // The two are recoverable in different ways: a lost job is re-submitted, a lost
        // voice needs the reader to pick another.
        server.enqueue(MockResponse().setResponseCode(404))
        val thrown = runCatching { api.status(config, "gone") }.exceptionOrNull()
        assertEquals(Codes.SRV_JOB_MISSING, (thrown as ReadioException).code)
    }

    @Test
    fun `404 on a voice route becomes a missing-voice code`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(404))
        val thrown = runCatching { api.deleteVoice(config, "gone") }.exceptionOrNull()
        assertEquals(Codes.SRV_VOICE_MISSING, (thrown as ReadioException).code)
    }

    @Test
    fun `503 means busy rather than broken`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(503))
        val thrown = runCatching { api.status(config, "abc123") }.exceptionOrNull()
        assertEquals(Codes.SRV_BUSY, (thrown as ReadioException).code)
    }

    @Test
    fun `a structured error body wins over the status code`() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(500)
                .setBody("""{"error":{"code":"TTS_EMPTY_TEXT","message":"nothing to say"}}""")
                .setHeader("Content-Type", "application/json")
        )
        val thrown = runCatching { api.status(config, "abc123") }.exceptionOrNull()
        assertEquals(Codes.TTS_EMPTY_TEXT, (thrown as ReadioException).code)
    }

    @Test
    fun `a hung server times out instead of waiting forever`() = runBlocking {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        val thrown = runCatching { api.status(config, "abc123") }.exceptionOrNull()
        assertEquals(Codes.NET_TIMEOUT, (thrown as ReadioException).code)
    }

    @Test
    fun `an unreachable server is distinguished from a broken one`() = runBlocking {
        server.shutdown()
        val thrown = runCatching { api.status(config, "abc123") }.exceptionOrNull()
        assertEquals(Codes.NET_UNREACHABLE, (thrown as ReadioException).code)
    }

    // ── Audio ─────────────────────────────────────────────────────────────────

    @Test
    fun `audio is streamed to the destination file`() = runBlocking {
        val payload = ByteArray(4096) { (it % 251).toByte() }
        server.enqueue(MockResponse().setBody(Buffer().write(payload)))

        val destination = File.createTempFile("chapter", ".opus").also { it.delete() }
        api.downloadAudio(config, "abc123", destination)

        assertTrue(destination.exists())
        assertEquals(payload.size.toLong(), destination.length())
        assertEquals("/v1/jobs/abc123/audio", server.takeRequest().path)
        destination.delete()
        Unit
    }

    // ── Voices ────────────────────────────────────────────────────────────────

    @Test
    fun `voices come back sorted by display name`() = runBlocking {
        server.enqueue(
            json("""[{"voice_id":"b","display_name":"沈老师"},{"voice_id":"a","display_name":"老王"}]""")
        )
        val voices = api.listVoices(config)
        assertEquals(listOf("沈老师", "老王"), voices.map { it.displayName }.sorted())
        assertEquals(2, voices.size)
    }

    @Test
    fun `a voice without a display name falls back to its id`() = runBlocking {
        server.enqueue(json("""[{"voice_id":"raw"}]"""))
        assertEquals("raw", api.listVoices(config).single().displayName)
    }

    @Test
    fun `cancelling tells the server to stop`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(204))
        api.cancel(config, "abc123")
        val request = server.takeRequest()
        assertEquals("DELETE", request.method)
        assertEquals("/v1/jobs/abc123", request.path)
    }

    @Test
    fun `an uploaded recording is described as what it is`() = runBlocking {
        server.enqueue(json("""{"voice_id":"v1","display_name":"沈老师"}"""))
        api.uploadVoice(
            config, "沈老师", "zh", "你好", byteArrayOf(1, 2, 3),
            fileName = "sample.m4a", mimeType = "audio/mp4",
        )
        val body = server.takeRequest().body.readUtf8()
        assertTrue(body.contains("filename=\"sample.m4a\""))
        assertTrue(body.contains("Content-Type: audio/mp4"))
    }

    @Test
    fun `a download cut off halfway leaves nothing under the real name`() = runBlocking {
        server.enqueue(
            MockResponse()
                .setBody(Buffer().write(ByteArray(64 * 1024)))
                .setSocketPolicy(SocketPolicy.DISCONNECT_DURING_RESPONSE_BODY)
        )
        val destination = File.createTempFile("cut", ".opus").also { it.delete() }
        runCatching { api.downloadAudio(config, "abc123", destination) }
        assertFalse(destination.exists())
        assertFalse(File(destination.parentFile, "${destination.name}.part").exists())
    }

    private fun json(body: String) = MockResponse()
        .setHeader("Content-Type", "application/json")
        .setBody(body)
}
