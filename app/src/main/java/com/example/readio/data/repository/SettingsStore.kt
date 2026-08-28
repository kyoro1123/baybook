package com.example.readio.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.example.readio.domain.model.ReadingPreferences
import com.example.readio.domain.model.ReadingTheme
import com.example.readio.domain.model.ServerConfig
import com.example.readio.domain.model.TranslationConfig
import com.example.readio.domain.model.TranslationMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Global settings only: things about this person and their machine.
 *
 * Anything about a particular book (language, voice) lives on the book. Written one
 * field at a time — there is deliberately no `save(wholeObject)`, which is how one
 * screen ends up clobbering another screen's field.
 */
@Singleton
class SettingsStore @Inject constructor(
    private val dataStore: DataStore<Preferences>
) {
    val server: Flow<ServerConfig> = dataStore.data.map { it.server() }.distinctUntilChanged()
    val reading: Flow<ReadingPreferences> = dataStore.data.map { it.reading() }.distinctUntilChanged()
    val translation: Flow<TranslationConfig> = dataStore.data.map { it.translation() }.distinctUntilChanged()
    val speechRate: Flow<Float> = dataStore.data.map { it[K.SPEECH_RATE_PERMILLE] ?: 1000 }
        .map { it / 1000f }.distinctUntilChanged()

    suspend fun server(): ServerConfig = dataStore.data.first().server()
    suspend fun reading(): ReadingPreferences = dataStore.data.first().reading()
    suspend fun translation(): TranslationConfig = dataStore.data.first().translation()

    suspend fun setServer(url: String, token: String) {
        dataStore.edit { it[K.SERVER_URL] = url; it[K.SERVER_TOKEN] = token }
    }

    suspend fun setTranslationMode(mode: TranslationMode) = put(K.TRANSLATE_MODE, mode.name)
    suspend fun setTranslationCredentials(appId: String, key: String) {
        dataStore.edit { it[K.TRANSLATE_APP_ID] = appId; it[K.TRANSLATE_ACCESS_KEY] = key }
    }

    suspend fun setChunkSize(size: Int) = put(K.CHUNK_SIZE, size)
    suspend fun setFontSize(size: Int) = put(K.FONT_SIZE, size)
    suspend fun setTheme(theme: ReadingTheme) = put(K.THEME, theme.name)
    /** Stored in permille so the whole store needs only two key types. */
    suspend fun setSpeechRate(rate: Float) = put(K.SPEECH_RATE_PERMILLE, (rate * 1000).toInt())

    private suspend fun <T> put(key: Preferences.Key<T>, value: T) {
        dataStore.edit { it[key] = value }
    }

    private fun Preferences.server() = ServerConfig(
        baseUrl = this[K.SERVER_URL] ?: "",
        token = this[K.SERVER_TOKEN] ?: "",
    )

    private fun Preferences.reading() = ReadingPreferences(
        chunkSize = this[K.CHUNK_SIZE] ?: 150,
        fontSize = this[K.FONT_SIZE] ?: 16,
        readingTheme = this[K.THEME]?.let { runCatching { ReadingTheme.valueOf(it) }.getOrNull() }
            ?: ReadingTheme.SYSTEM,
    )

    private fun Preferences.translation() = TranslationConfig(
        mode = this[K.TRANSLATE_MODE]?.let { runCatching { TranslationMode.valueOf(it) }.getOrNull() }
            ?: TranslationMode.ON_DEVICE,
        appId = this[K.TRANSLATE_APP_ID] ?: "",
        accessKey = this[K.TRANSLATE_ACCESS_KEY] ?: "",
    )

    private object K {
        val SERVER_URL = stringPreferencesKey("server_url")
        val SERVER_TOKEN = stringPreferencesKey("server_token")
        val SPEECH_RATE_PERMILLE = intPreferencesKey("speech_rate_permille")
        val CHUNK_SIZE = intPreferencesKey("chunk_size")
        val FONT_SIZE = intPreferencesKey("font_size")
        val THEME = stringPreferencesKey("reading_theme")
        val TRANSLATE_MODE = stringPreferencesKey("translate_mode")
        val TRANSLATE_APP_ID = stringPreferencesKey("translate_app_id")
        val TRANSLATE_ACCESS_KEY = stringPreferencesKey("translate_access_key")
    }
}
