package com.example.readio.domain.model

/**
 * Display-only. Never affects audio.
 *
 * There is no theme here any more: the app has one look, dark glass, chosen so that the
 * page is equally comfortable at noon and in a dark bedroom — which is when an
 * audiobook is most often opened.
 */
data class ReadingPreferences(
    /**
     * About how many characters each block of the wheel holds. Fixed rather than a
     * setting: it is a layout detail nobody could name, and about a hundred characters
     * is a comfortable paragraph in Chinese and English alike.
     */
    val chunkSize: Int = 100,
    val fontSize: Int = 17,
)

/** How translation is performed. The user chooses; this is a privacy tradeoff. */
enum class TranslationMode(val label: String) {
    ON_DEVICE("设备内"),
    ONLINE("在线大模型"),
}

/**
 * Services that speak the OpenAI chat-completions protocol, preset so that choosing one
 * is a tap rather than two URLs to copy off a web page.
 *
 * Every one of them is the same wire format, which is the whole reason the app supports
 * "any" of them: a new provider is a new row here, not a new engine. [CUSTOM] is the
 * escape hatch for a self-hosted or less common endpoint.
 */
enum class TranslationProvider(
    val label: String,
    val baseUrl: String,
    val defaultModel: String,
    /** Where to get a key, shown beside the field. */
    val console: String,
) {
    DEEPSEEK("DeepSeek", "https://api.deepseek.com", "deepseek-chat", "platform.deepseek.com"),
    SILICONFLOW("硅基流动", "https://api.siliconflow.cn/v1", "deepseek-ai/DeepSeek-V3", "cloud.siliconflow.cn"),
    DASHSCOPE("通义千问", "https://dashscope.aliyuncs.com/compatible-mode/v1", "qwen-plus", "bailian.console.aliyun.com"),
    CUSTOM("自定义", "", "", "");
}

data class TranslationConfig(
    val mode: TranslationMode = TranslationMode.ON_DEVICE,
    val provider: TranslationProvider = TranslationProvider.DEEPSEEK,
    val apiKey: String = "",
    /** Blank means the provider's default. */
    val model: String = "",
    /** Only read for [TranslationProvider.CUSTOM]. */
    val customBaseUrl: String = "",
) {
    val baseUrl: String
        get() = if (provider == TranslationProvider.CUSTOM) customBaseUrl.trim() else provider.baseUrl

    val effectiveModel: String
        get() = model.trim().ifEmpty { provider.defaultModel }

    val canUseOnline: Boolean
        get() = mode == TranslationMode.ONLINE &&
            apiKey.isNotBlank() && baseUrl.isNotBlank() && effectiveModel.isNotBlank()
}
