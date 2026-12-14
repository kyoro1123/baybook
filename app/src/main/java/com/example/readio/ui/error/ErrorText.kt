package com.example.readio.ui.error

import com.example.readio.domain.error.Codes
import com.example.readio.domain.error.ErrorCode
import com.example.readio.domain.error.ReadioException

/**
 * The single place where an error code becomes something a person reads. Keeping the
 * table here means the layers that raise errors never have to think about wording, and
 * the wording never has to travel over the wire.
 *
 * Each line says what the reader can do about it, because a message that only names a
 * failure leaves them nowhere to go.
 */
fun ErrorCode.describe(): String = when (this) {
    Codes.NET_UNREACHABLE -> "连不上朗读服务器，去设置检查地址"
    Codes.NET_TIMEOUT -> "服务器响应超时，稍后重试"
    Codes.NET_AUTH -> "API Token 不正确，去设置检查"

    Codes.SRV_VOICE_MISSING -> "这个音色在服务器上已不存在，请重新选择"
    Codes.SRV_JOB_MISSING -> "服务器上的任务已丢失，正在重新排队"
    Codes.SRV_INTERNAL -> "服务器合成时出错，可以重试"
    Codes.SRV_BUSY -> "服务器正忙，任务已排队"

    Codes.TTS_EMPTY_TEXT -> "这一章没有可朗读的正文"
    Codes.TTS_CHAPTER_TOO_LARGE -> "这一章太长，服务器无法合成"

    Codes.EPUB_DRM -> "这本书有版权保护，无法导入"
    Codes.EPUB_MALFORMED -> "这个文件不是有效的 EPUB"

    Codes.TRN_MODEL_MISSING ->
        "首次翻译需联网下载语言包（约 15 MB），联网后重试"
    Codes.TRN_CREDENTIALS ->
        "在线翻译的 API Key 无效，已改用设备内翻译"
    Codes.TRN_QUOTA ->
        "在线翻译账户余额不足，已改用设备内翻译"
    Codes.TRN_CONFIG ->
        "在线翻译的模型名或地址不对，已改用设备内翻译"

    Codes.DSK_FULL -> "存储空间不足，去设置清理缓存"

    else -> "出了点问题，可以重试"
}

/** Anything that is not a [ReadioException] still has to produce a next step. */
fun Throwable.describe(): String =
    (this as? ReadioException)?.code?.describe() ?: Codes.UNKNOWN.describe()
