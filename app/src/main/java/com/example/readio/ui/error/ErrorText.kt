package com.example.readio.ui.error

import androidx.annotation.StringRes
import com.example.readio.R
import com.example.readio.domain.error.Codes
import com.example.readio.domain.error.ErrorCode
import com.example.readio.domain.error.ReadioException

/**
 * The single place where an error code becomes something a person reads (the words
 * themselves are string resources, in the app's language). Each one says what the
 * reader can do about it, because a message that only names a failure leaves them
 * nowhere to go.
 */
@StringRes
fun ErrorCode.describe(): Int = when (this) {
    Codes.MODEL_MISSING -> R.string.error_model_missing
    Codes.ENGINE_UNSUPPORTED -> R.string.error_engine_unsupported
    Codes.TTS_FAILED -> R.string.error_tts_failed
    Codes.TRN_FAILED -> R.string.error_translation_failed

    Codes.EPUB_DRM -> R.string.error_epub_drm
    Codes.EPUB_MALFORMED -> R.string.error_epub_malformed

    Codes.DSK_FULL -> R.string.error_disk_full

    else -> R.string.error_unknown
}

/** Anything that is not a [ReadioException] still has to produce a next step. */
@StringRes
fun Throwable.describe(): Int =
    (this as? ReadioException)?.code?.describe() ?: Codes.UNKNOWN.describe()
