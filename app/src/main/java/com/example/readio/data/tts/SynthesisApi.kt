package com.example.readio.data.tts

import com.example.readio.domain.error.Codes
import com.example.readio.domain.error.ErrorCode
import com.example.readio.domain.error.ReadioException
import com.example.readio.domain.model.ClonedVoice
import com.example.readio.domain.model.ServerConfig
import com.example.readio.domain.model.VoiceSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.net.SocketTimeoutException
import javax.inject.Inject
import javax.inject.Singleton

/** What the server is doing with one chapter. */
enum class JobState { QUEUED, RUNNING, DONE, FAILED, UNKNOWN }

/**
 * One status reading.
 *
 * [durations] arrives only once the job is done: one entry per sentence, in order.
 * Durations rather than absolute timestamps, so the client derives positions by prefix
 * sum and there is no second copy of the timeline to drift out of step.
 */
data class JobStatus(
    val state: JobState,
    val durations: List<Long> = emptyList(),
    val failure: ErrorCode? = null,
)

/**
 * The synthesis server: three endpoints for jobs, four for voices.
 *
 * Every failure becomes a [ReadioException] carrying a code from the shared table. The
 * server's own message goes to the log and never to the screen, so a backend release
 * cannot silently change what the reader is told.
 */
@Singleton
class SynthesisApi @Inject constructor(
    private val http: OkHttpClient,
    private val json: Json,
) {

    suspend fun submit(
        server: ServerConfig,
        jobId: String,
        voice: VoiceSpec,
        sentences: List<String>,
    ): JobStatus = withContext(Dispatchers.IO) {
        val payload = json.encodeToString(
            SubmitRequest.serializer(),
            SubmitRequest(jobId, voice.voiceId, voice.language.code, sentences),
        )
        val request = server.request("v1/jobs").post(payload.toRequestBody(JSON_TYPE)).build()
        call(request) { it.readStatus() }
    }

    suspend fun status(server: ServerConfig, jobId: String): JobStatus = withContext(Dispatchers.IO) {
        call(server.request("v1/jobs/$jobId").get().build()) { it.readStatus() }
    }

    /** Streams straight to [destination]; a whole chapter never sits in memory. */
    suspend fun downloadAudio(server: ServerConfig, jobId: String, destination: File) {
        withContext(Dispatchers.IO) {
            call(server.request("v1/jobs/$jobId/audio").get().build()) { response ->
                val stream = response.body?.byteStream()
                    ?: throw ReadioException(Codes.SRV_INTERNAL, "empty audio body")
                stream.use { it.writeAtomically(destination) }
            }
        }
    }

    suspend fun listVoices(server: ServerConfig): List<ClonedVoice> = withContext(Dispatchers.IO) {
        call(server.request("v1/voices").get().build()) { response ->
            json.decodeFromString(VOICE_LIST, response.text())
                .map { ClonedVoice(it.id, it.displayName ?: it.id) }
                .sortedBy { it.displayName }
        }
    }

    suspend fun uploadVoice(
        server: ServerConfig,
        displayName: String,
        referenceLanguage: String,
        transcript: String,
        audio: ByteArray,
        /** The recording's real name and type: the server decodes by them. */
        fileName: String = "reference.wav",
        mimeType: String = "audio/wav",
    ): ClonedVoice = withContext(Dispatchers.IO) {
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("display_name", displayName)
            .addFormDataPart("reference_language", referenceLanguage)
            .addFormDataPart("transcript", transcript)
            .addFormDataPart("audio", fileName, audio.toRequestBody(mimeType.toMediaType()))
            .build()
        call(server.request("v1/voices").post(body).build()) { response ->
            val dto = json.decodeFromString(VoiceDto.serializer(), response.text())
            ClonedVoice(dto.id, dto.displayName ?: dto.id)
        }
    }

    suspend fun deleteVoice(server: ServerConfig, voiceId: String) {
        withContext(Dispatchers.IO) {
            call(server.request("v1/voices/$voiceId").delete().build()) { }
        }
    }

    /** The voice's own reference recording, for previewing it before choosing it. */
    suspend fun voiceAudio(server: ServerConfig, voiceId: String, destination: File) {
        withContext(Dispatchers.IO) {
            call(server.request("v1/voices/$voiceId/audio").get().build()) { response ->
                val stream = response.body?.byteStream()
                    ?: throw ReadioException(Codes.SRV_VOICE_MISSING, "empty preview body")
                stream.use { it.writeAtomically(destination) }
            }
        }
    }

    /**
     * Ask the chosen server to put a pairing code on its own terminal.
     *
     * Nothing comes back. The code travels to the screen sitting next to the server,
     * which is the one place someone else on this network cannot read it from.
     */
    suspend fun announcePairing(baseUrl: String) {
        withContext(Dispatchers.IO) {
            val request = Request.Builder()
                .url("${baseUrl.trimEnd('/')}/pair/announce")
                .post(EMPTY_BODY)
                .build()
            call(request) { }
        }
    }

    /** Six digits from the server's terminal, in exchange for the token it will not print. */
    suspend fun pair(baseUrl: String, code: String): String = withContext(Dispatchers.IO) {
        val body = json.encodeToString(PairRequest.serializer(), PairRequest(code))
        val request = Request.Builder()
            .url("${baseUrl.trimEnd('/')}/pair")
            .post(body.toRequestBody(JSON_TYPE))
            .build()
        call(request) { json.decodeFromString(PairResponse.serializer(), it.text()).token }
    }

    /** Cancelling on the server too, so a chapter nobody wants stops occupying the model. */
    suspend fun cancel(server: ServerConfig, jobId: String) {
        withContext(Dispatchers.IO) {
            call(server.request("v1/jobs/$jobId").delete().build()) { }
        }
    }

    // ── Plumbing ──────────────────────────────────────────────────────────────

    private fun ServerConfig.request(path: String): Request.Builder =
        Request.Builder()
            .url("${baseUrl.trimEnd('/')}/$path")
            .apply { if (token.isNotBlank()) header("Authorization", "Bearer $token") }

    private fun <T> call(request: Request, read: (Response) -> T): T {
        val response = try {
            http.newCall(request).execute()
        } catch (e: SocketTimeoutException) {
            throw ReadioException(Codes.NET_TIMEOUT, request.url.toString(), e)
        } catch (e: IOException) {
            throw ReadioException(Codes.NET_UNREACHABLE, request.url.toString(), e)
        }
        response.use {
            if (!it.isSuccessful) throw it.toFailure()
            return read(it)
        }
    }

    private fun Response.toFailure(): ReadioException {
        val body = runCatching { body?.string().orEmpty() }.getOrDefault("")
        // A server that names its own code wins; otherwise the status maps to one.
        val declared = runCatching {
            json.decodeFromString(ErrorEnvelope.serializer(), body).error?.code
        }.getOrNull()
        val mapped = declared?.let(::ErrorCode) ?: when (code) {
            401, 403 -> Codes.NET_AUTH
            // 404 answers "I have no such job / voice"; which one depends on the path,
            // and both are recoverable in different ways.
            404 -> if ("/v1/jobs/" in request.url.encodedPath) Codes.SRV_JOB_MISSING else Codes.SRV_VOICE_MISSING
            429, 503 -> Codes.SRV_BUSY
            else -> Codes.SRV_INTERNAL
        }
        return ReadioException(mapped, "HTTP $code ${request.url} $body")
    }

    private fun Response.text(): String =
        body?.string() ?: throw ReadioException(Codes.SRV_INTERNAL, "empty body")

    private fun Response.readStatus(): JobStatus {
        val dto = json.decodeFromString(StatusDto.serializer(), text())
        return JobStatus(
            state = when (dto.state.lowercase()) {
                "queued" -> JobState.QUEUED
                "running" -> JobState.RUNNING
                "succeeded" -> JobState.DONE
                "failed" -> JobState.FAILED
                else -> JobState.UNKNOWN
            },
            durations = dto.durations.orEmpty(),
            failure = dto.error?.code?.let(::ErrorCode),
        )
    }

    private companion object {
        val JSON_TYPE = "application/json; charset=utf-8".toMediaType()
        val EMPTY_BODY = ByteArray(0).toRequestBody()
        val VOICE_LIST = ListSerializer(VoiceDto.serializer())
    }
}

/**
 * Streamed to a sibling file and renamed into place, so [destination] either holds the
 * whole download or does not exist. A connection dropped halfway through a chapter used
 * to leave a truncated file under the real name; the manifest gate kept it from playing,
 * but it sat there, full-size and useless, until something happened to overwrite it.
 */
private fun java.io.InputStream.writeAtomically(destination: File) {
    destination.parentFile?.mkdirs()
    val part = File(destination.parentFile, "${destination.name}.part")
    try {
        part.outputStream().use { copyTo(it) }
        if (destination.exists()) destination.delete()
        if (!part.renameTo(destination)) throw IOException("could not move ${part.name} into place")
    } finally {
        part.delete()
    }
}

// ── Wire format ───────────────────────────────────────────────────────────────

@Serializable
private data class SubmitRequest(
    @SerialName("job_id") val jobId: String,
    @SerialName("voice_id") val voiceId: String,
    val lang: String,
    val sentences: List<String>,
)

@Serializable
private data class StatusDto(
    val state: String,
    val durations: List<Long>? = null,
    val error: ErrorDto? = null,
)

@Serializable
private data class ErrorDto(
    val code: String? = null,
    val message: String? = null,
    val detail: String? = null,
)

@Serializable
private data class ErrorEnvelope(val error: ErrorDto? = null)

@Serializable
private data class PairRequest(val code: String)

@Serializable
private data class PairResponse(val token: String)

@Serializable
private data class VoiceDto(
    @SerialName("voice_id") val id: String,
    @SerialName("display_name") val displayName: String? = null,
)
