package app.baybook.ui.error

import androidx.annotation.StringRes
import app.baybook.R
import app.baybook.domain.error.AppException
import app.baybook.domain.error.ErrorCode

/**
 * The single place where an error code becomes something a person reads (the words
 * themselves are string resources, in the app's language). Each one says what the
 * reader can do about it, because a message that only names a failure leaves them
 * nowhere to go.
 */
@StringRes
fun ErrorCode.describe(): Int = when (this) {
    ErrorCode.MODEL_MISSING -> R.string.error_model_missing
    ErrorCode.ENGINE_UNSUPPORTED -> R.string.error_engine_unsupported
    ErrorCode.TTS_FAILED -> R.string.error_tts_failed
    ErrorCode.SPEECH_NOT_SAVED -> R.string.error_speech_not_saved
    ErrorCode.TRANSLATION_FAILED -> R.string.error_translation_failed
    ErrorCode.BOOK_DRM -> R.string.error_book_drm
    ErrorCode.BOOK_MALFORMED -> R.string.error_book_malformed
    ErrorCode.BOOK_UNSUPPORTED -> R.string.error_book_unsupported
    ErrorCode.BOOK_DUPLICATE -> R.string.error_book_duplicate
    ErrorCode.DISK_FULL -> R.string.error_disk_full
    ErrorCode.UNKNOWN -> R.string.error_unknown
}

/** Anything that is not an [AppException] still has to produce a next step. */
@StringRes
fun Throwable.describe(): Int = ((this as? AppException)?.code ?: ErrorCode.UNKNOWN).describe()
