package com.example.readio.ui.settings

import com.example.readio.domain.model.TtsProvider

data class VoiceOption(val id: String, val label: String)

object TtsVoiceCatalog {

    /** Per-provider voice options shown in the settings voice dropdown sections. */
    val byProvider: Map<TtsProvider, List<VoiceOption>> = mapOf(

        TtsProvider.LOCAL_ANDROID to listOf(
            VoiceOption("zh-CN", "普通话（大陆）"),
            VoiceOption("en-US", "English (US)"),
        ),

        // 精品长文本语音合成 v1 API 音色
        TtsProvider.VOLCENGINE to listOf(
            VoiceOption("BV406_V2_streaming", "梓梓 2.0 · 女 · 超自然（中文）"),
            VoiceOption("BV502_streaming",    "Amanda · 女 · 讲述（英文）"),
        )
        // GPT_SO_VITS: voice_id is user-entered (references/gpt/ folder names on the server).
        // No static catalog — see settings screen for the free-text Voice ID field.
    )

    fun defaultVoice(provider: TtsProvider): String =
        byProvider[provider]?.firstOrNull()?.id ?: ""

}
