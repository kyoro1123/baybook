package com.example.readio.domain.repository

import com.example.readio.domain.model.ReadingPreferences
import com.example.readio.domain.model.ReadingTheme
import com.example.readio.domain.model.TranslationConfig
import com.example.readio.domain.model.TtsConfig
import com.example.readio.domain.model.TtsProvider
import kotlinx.coroutines.flow.Flow

/**
 * Settings are written one field at a time. There is deliberately no
 * `save(wholeObject)` — read-modify-write of a whole blob is how one screen ends up
 * clobbering another screen's field (style rule 8).
 */
interface SettingsRepository {

    val tts: Flow<TtsConfig>
    val reading: Flow<ReadingPreferences>
    val translation: Flow<TranslationConfig>

    suspend fun tts(): TtsConfig
    suspend fun reading(): ReadingPreferences
    suspend fun translation(): TranslationConfig

    suspend fun setProvider(provider: TtsProvider)
    suspend fun setServer(url: String, token: String)
    suspend fun setVoiceId(voiceId: String)
    suspend fun setSpeechRate(rate: Float)

    suspend fun setChunkSize(size: Int)
    suspend fun setFontSize(size: Int)
    suspend fun setLineHeight(multiplier: Float)
    suspend fun setReadingTheme(theme: ReadingTheme)

    suspend fun setTranslationCredentials(appId: String, accessKey: String)
}
