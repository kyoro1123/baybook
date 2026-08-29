package com.example.readio.ui.error

import com.example.readio.domain.error.Action
import com.example.readio.domain.error.Codes
import com.example.readio.domain.error.ErrorCode
import com.example.readio.domain.error.ReadioException

data class UserFacingError(val message: String, val action: Action)

/**
 * The single place where an error code becomes something a person reads. Keeping the
 * table here means the layers that raise errors never have to think about wording, and
 * the wording never has to travel over the wire.
 */
fun ErrorCode.describe(): UserFacingError = when (this) {
    Codes.NET_UNREACHABLE -> UserFacingError("连不上朗读服务器", Action.OpenSettings)
    Codes.NET_TIMEOUT -> UserFacingError("服务器响应超时", Action.Retry)
    Codes.NET_AUTH -> UserFacingError("API Token 不正确", Action.OpenSettings)

    Codes.SRV_VOICE_MISSING -> UserFacingError("这个音色在服务器上已不存在", Action.OpenVoices)
    Codes.SRV_JOB_MISSING -> UserFacingError("服务器上的任务已丢失，正在重新排队", Action.None)
    Codes.SRV_INTERNAL -> UserFacingError("服务器合成时出错", Action.Retry)
    Codes.SRV_BUSY -> UserFacingError("服务器正忙，任务已排队", Action.None)

    Codes.TTS_EMPTY_TEXT -> UserFacingError("这一章没有可朗读的正文", Action.None)
    Codes.TTS_CHAPTER_TOO_LARGE -> UserFacingError("这一章太长，服务器无法合成", Action.None)

    Codes.EPUB_DRM -> UserFacingError("这本书有版权保护，无法导入", Action.None)
    Codes.EPUB_MALFORMED -> UserFacingError("这个文件不是有效的 EPUB", Action.None)

    Codes.TRN_MODEL_MISSING ->
        UserFacingError("首次翻译需联网下载语言包（约 15 MB）", Action.Retry)
    Codes.TRN_CREDENTIALS ->
        UserFacingError("在线翻译凭据无效，已改用设备内翻译", Action.OpenSettings)

    Codes.DSK_FULL -> UserFacingError("存储空间不足", Action.OpenStorage)

    else -> UserFacingError("出了点问题", Action.Retry)
}

/** Anything that is not a [ReadioException] still has to produce a next step. */
fun Throwable.describe(): UserFacingError =
    (this as? ReadioException)?.code?.describe() ?: Codes.UNKNOWN.describe()
