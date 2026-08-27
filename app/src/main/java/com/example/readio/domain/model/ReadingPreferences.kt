package com.example.readio.domain.model

enum class ReadingTheme(val label: String) {
    DEFAULT("默认"),
    WARM("暖黄"),
    SEPIA("羊皮纸"),
    NIGHT("夜间")
}

/** Display-only. Never affects audio (architecture principle 3). */
data class ReadingPreferences(
    val chunkSize: Int = 150,
    val fontSize: Int = 16,
    val lineHeightMultiplier: Float = 1.5f,
    val readingTheme: ReadingTheme = ReadingTheme.DEFAULT,
)

/** Volcengine machine-translation credentials. Empty means "use on-device ML Kit". */
data class TranslationConfig(
    val appId: String = "",
    val accessKey: String = "",
) {
    val isConfigured: Boolean get() = appId.isNotBlank() && accessKey.isNotBlank()
}
