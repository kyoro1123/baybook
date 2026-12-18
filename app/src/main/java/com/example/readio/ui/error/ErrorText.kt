package com.example.readio.ui.error

import com.example.readio.domain.error.Codes
import com.example.readio.domain.error.ErrorCode
import com.example.readio.domain.error.ReadioException

/**
 * The single place where an error code becomes something a person reads. Each line says
 * what the reader can do about it, because a message that only names a failure leaves
 * them nowhere to go.
 */
fun ErrorCode.describe(): String = when (this) {
    Codes.MODEL_MISSING -> "模型还没下载，去设置里下载"
    Codes.ENGINE_UNSUPPORTED -> "这台手机的处理器不支持本地朗读和翻译"
    Codes.TTS_FAILED -> "朗读出错了，再点一次播放试试"
    Codes.TRN_FAILED -> "这一段没有翻译出来，再长按一次试试"

    Codes.EPUB_DRM -> "这本书有版权保护，无法导入"
    Codes.EPUB_MALFORMED -> "这个文件不是有效的 EPUB"

    Codes.DSK_FULL -> "存储空间不足，去设置清理朗读缓存"

    else -> "出了点问题，可以重试"
}

/** Anything that is not a [ReadioException] still has to produce a next step. */
fun Throwable.describe(): String =
    (this as? ReadioException)?.code?.describe() ?: Codes.UNKNOWN.describe()
