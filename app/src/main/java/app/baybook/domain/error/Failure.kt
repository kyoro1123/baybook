package app.baybook.domain.error

/**
 * A stable identifier for what went wrong. The user never sees it: the message shown is
 * looked up from it in `ui/error/ErrorText.kt`, so wording lives in one place and no
 * exception text ever reaches the screen.
 */
@JvmInline
value class ErrorCode(val value: String)

/** Carries [detail] for the log and nothing else for the screen. */
class AppException(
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

    val BOOK_DRM = ErrorCode("BOOK_DRM")
    val BOOK_MALFORMED = ErrorCode("BOOK_MALFORMED")
    /** A PDF, a Word document, a picture: nothing the app can turn into reflowable text. */
    val BOOK_UNSUPPORTED = ErrorCode("BOOK_UNSUPPORTED")

    val DSK_FULL = ErrorCode("DSK_FULL")

    val UNKNOWN = ErrorCode("UNKNOWN")
}
