package com.example.readio.domain.error

/**
 * A stable identifier shared with the server and with the log.
 *
 * The user never sees this, and never sees the server's own message either: the server
 * returns `{ code, message, detail }` and the client keeps only `code` and `detail`.
 * Otherwise a backend release would silently change what the user reads, and English
 * technical text would end up on screen.
 */
@JvmInline
value class ErrorCode(val value: String)

/** Every error offers a next step. "None" has to be chosen deliberately. */
sealed interface Action {
    data object Retry : Action
    data object OpenSettings : Action
    data object OpenVoices : Action
    data object OpenStorage : Action
    data object None : Action
}

/**
 * Carries [detail] for the log and nothing else for the screen — the message shown to
 * the reader is looked up from [code] at the UI layer.
 */
class ReadioException(
    val code: ErrorCode,
    val detail: String? = null,
    cause: Throwable? = null,
) : Exception(buildString { append(code.value); detail?.let { append(": ").append(it) } }, cause)

object Codes {
    val NET_UNREACHABLE = ErrorCode("NET_UNREACHABLE")
    val NET_TIMEOUT = ErrorCode("NET_TIMEOUT")
    val NET_AUTH = ErrorCode("NET_AUTH")

    val SRV_VOICE_MISSING = ErrorCode("SRV_VOICE_MISSING")
    /** The server has no record of this job — restarted, or cleaned up. Recoverable. */
    val SRV_JOB_MISSING = ErrorCode("SRV_JOB_MISSING")
    val SRV_INTERNAL = ErrorCode("SRV_INTERNAL")
    val SRV_BUSY = ErrorCode("SRV_BUSY")

    val TTS_EMPTY_TEXT = ErrorCode("TTS_EMPTY_TEXT")
    val TTS_CHAPTER_TOO_LARGE = ErrorCode("TTS_CHAPTER_TOO_LARGE")

    val EPUB_DRM = ErrorCode("EPUB_DRM")
    val EPUB_MALFORMED = ErrorCode("EPUB_MALFORMED")

    val TRN_MODEL_MISSING = ErrorCode("TRN_MODEL_MISSING")
    val TRN_CREDENTIALS = ErrorCode("TRN_CREDENTIALS")

    val DSK_FULL = ErrorCode("DSK_FULL")

    val UNKNOWN = ErrorCode("UNKNOWN")
}
