package com.example.readio.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.example.readio.domain.model.ReadingPreferences
import com.example.readio.domain.model.ReadingTheme
import com.example.readio.domain.model.TranslationConfig
import com.example.readio.domain.model.TtsConfig
import com.example.readio.domain.model.TtsProvider
import com.example.readio.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SettingsRepositoryImpl @Inject constructor(
    private val dataStore: DataStore<Preferences>
) : SettingsRepository {

    override val tts: Flow<TtsConfig> = dataStore.data.map { it.tts() }.distinctUntilChanged()
    override val reading: Flow<ReadingPreferences> = dataStore.data.map { it.reading() }.distinctUntilChanged()
    override val translation: Flow<TranslationConfig> = dataStore.data.map { it.translation() }.distinctUntilChanged()

    override suspend fun tts() = dataStore.data.first().tts()
    override suspend fun reading() = dataStore.data.first().reading()
    override suspend fun translation() = dataStore.data.first().translation()

    override suspend fun setProvider(provider: TtsProvider) = put(K.PROVIDER, provider.name)
    override suspend fun setVoiceId(voiceId: String) = put(K.VOICE_ID, voiceId)
    override suspend fun setSpeechRate(rate: Float) = put(K.SPEECH_RATE, rate)
    override suspend fun setChunkSize(size: Int) = put(K.CHUNK_SIZE, size)
    override suspend fun setFontSize(size: Int) = put(K.FONT_SIZE, size)
    override suspend fun setLineHeight(multiplier: Float) = put(K.LINE_HEIGHT, multiplier)
    override suspend fun setReadingTheme(theme: ReadingTheme) = put(K.THEME, theme.name)

    override suspend fun setServer(url: String, token: String) {
        dataStore.edit { it[K.SERVER_URL] = url; it[K.SERVER_TOKEN] = token }
    }

    override suspend fun setTranslationCredentials(appId: String, accessKey: String) {
        dataStore.edit { it[K.TRANSLATE_APP_ID] = appId; it[K.TRANSLATE_ACCESS_KEY] = accessKey }
    }

    private suspend fun <T> put(key: Preferences.Key<T>, value: T) {
        dataStore.edit { it[key] = value }
    }

    // ── Mapping ─────────────────────────────────────────────────────────────

    private fun Preferences.tts() = TtsConfig(
        provider    = this[K.PROVIDER]?.let { runCatching { TtsProvider.valueOf(it) }.getOrNull() }
                      ?: TtsProvider.LOCAL_ANDROID,
        serverUrl   = this[K.SERVER_URL] ?: "",
        serverToken = this[K.SERVER_TOKEN] ?: "",
        voiceId     = this[K.VOICE_ID] ?: "",
        speechRate  = this[K.SPEECH_RATE] ?: 1.0f,
    )

    private fun Preferences.reading() = ReadingPreferences(
        chunkSize            = this[K.CHUNK_SIZE] ?: 150,
        fontSize             = this[K.FONT_SIZE] ?: 16,
        lineHeightMultiplier = this[K.LINE_HEIGHT] ?: 1.5f,
        readingTheme         = this[K.THEME]?.let { runCatching { ReadingTheme.valueOf(it) }.getOrNull() }
                               ?: ReadingTheme.DEFAULT,
    )

    private fun Preferences.translation() = TranslationConfig(
        appId     = this[K.TRANSLATE_APP_ID] ?: "",
        accessKey = this[K.TRANSLATE_ACCESS_KEY] ?: "",
    )

    private object K {
        val PROVIDER     = stringPreferencesKey("tts_provider")
        val SERVER_URL   = stringPreferencesKey("tts_gpt_so_vits_url")
        val SERVER_TOKEN = stringPreferencesKey("tts_gpt_so_vits_token")
        val VOICE_ID     = stringPreferencesKey("tts_gpt_so_vits_voice")
        val SPEECH_RATE  = floatPreferencesKey("tts_speech_rate")
        val CHUNK_SIZE   = intPreferencesKey("tts_chunk_size")
        val FONT_SIZE    = intPreferencesKey("reading_font_size")
        val LINE_HEIGHT  = floatPreferencesKey("reading_line_height")
        val THEME        = stringPreferencesKey("reading_theme")
        // Reuse the old TTS credential keys so existing Volcengine logins survive.
        val TRANSLATE_APP_ID     = stringPreferencesKey("tts_volc_app_id")
        val TRANSLATE_ACCESS_KEY = stringPreferencesKey("tts_volc_access_key")
    }
}
