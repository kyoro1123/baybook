package app.baybook.domain.error

/**
 * What went wrong, as the reader will be told it. The user never sees the code itself:
 * `ui/error/ErrorText.kt` maps each one to a sentence saying what they can do, so the
 * wording lives in one place and no exception text ever reaches the screen.
 */
enum class ErrorCode {
    /** The model files for this feature are not on the phone yet. */
    MODEL_MISSING,
    /** The CPU lacks the instructions the native libraries are built for. */
    ENGINE_UNSUPPORTED,
    TTS_FAILED,
    TRANSLATION_FAILED,
    BOOK_DRM,
    BOOK_MALFORMED,
    /** A PDF, a Word document, a picture: nothing the app can turn into reflowable text. */
    BOOK_UNSUPPORTED,
    /** The very same file is on the shelf. */
    BOOK_DUPLICATE,
    DISK_FULL,
    UNKNOWN,
}

/** Carries [detail] for the log and nothing else for the screen. */
class AppException(
    val code: ErrorCode,
    val detail: String? = null,
    cause: Throwable? = null,
) : Exception(if (detail == null) code.name else "${code.name}: $detail", cause)
