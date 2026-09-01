package com.example.readio.domain.model

/** Two settings, not four: this is a listening app, not a long-form reading app. */
/**
 * Two, and chosen rather than inherited.
 *
 * Following the system sounds obliging and behaves badly here: a phone that flips to
 * dark at sunset would swap the page out from under someone mid-chapter. Reading light
 * is a decision a reader makes about the room they are in, so it is theirs to make.
 */
enum class ReadingTheme(val label: String) {
    DAY("日间"),
    NIGHT("夜间"),
}

/** Display-only. Never affects audio. */
data class ReadingPreferences(
    val chunkSize: Int = 150,
    val fontSize: Int = 16,
    val readingTheme: ReadingTheme = ReadingTheme.DAY,
)

/** How translation is performed. The user chooses; this is a privacy tradeoff. */
enum class TranslationMode(val label: String) {
    ON_DEVICE("设备内翻译"),
    ONLINE("在线翻译"),
}

data class TranslationConfig(
    val mode: TranslationMode = TranslationMode.ON_DEVICE,
    val appId: String = "",
    val accessKey: String = "",
) {
    val canUseOnline: Boolean
        get() = mode == TranslationMode.ONLINE && appId.isNotBlank() && accessKey.isNotBlank()
}
