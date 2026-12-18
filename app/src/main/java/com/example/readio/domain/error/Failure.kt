package com.example.readio.domain.error

/**
 * A stable identifier for what went wrong. The user never sees it: the message shown is
 * looked up from it in `ui/error/ErrorText.kt`, so wording lives in one place and no
 * exception text ever reaches the screen.
 */
@JvmInline
value class ErrorCode(val value: String)

/** Carries [detail] for the log and nothing else for the screen. */
class ReadioException(
    val code: ErrorCode,
    val detail: String? = null,
    cause: Throwable? = null,
) : Exception(buildString { append(code.value); detail?.let { append(": ").append(it) } }, cause)

object Codes {
    /** The model files for this feature are not on the phone yet. */
    val MODEL_MISSING = ErrorCode("MODEL_MISSING")
    /** The CPU lacks the instructions the native libraries are built for. */
    val ENGINE_UNSUPPORTED = ErrorCode("ENGINE_UNSUPPORTED")
    val TTS_FAILED = ErrorCode("TTS_FAILED")
    val TRN_FAILED = ErrorCode("TRN_FAILED")

    val EPUB_DRM = ErrorCode("EPUB_DRM")
    val EPUB_MALFORMED = ErrorCode("EPUB_MALFORMED")

    val DSK_FULL = ErrorCode("DSK_FULL")

    val UNKNOWN = ErrorCode("UNKNOWN")
}
