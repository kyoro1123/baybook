package com.example.readio.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.example.readio.domain.model.ReadingPreferences
import com.example.readio.domain.model.ServerConfig
import com.example.readio.domain.model.TranslationConfig
import com.example.readio.domain.model.TranslationMode
import com.example.readio.domain.model.TranslationProvider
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
    suspend fun setTranslationProvider(provider: TranslationProvider) =
        put(K.TRANSLATE_PROVIDER, provider.name)
    suspend fun setTranslationKey(key: String) = put(K.TRANSLATE_KEY, key.trim())
    suspend fun setTranslationModel(model: String) = put(K.TRANSLATE_MODEL, model.trim())
    suspend fun setTranslationBaseUrl(url: String) = put(K.TRANSLATE_BASE_URL, url.trim().trimEnd('/'))

    suspend fun setChunkSize(size: Int) = put(K.CHUNK_SIZE, size)
    suspend fun setFontSize(size: Int) = put(K.FONT_SIZE, size)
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
        chunkSize = this[K.CHUNK_SIZE] ?: ReadingPreferences().chunkSize,
        fontSize = this[K.FONT_SIZE] ?: ReadingPreferences().fontSize,
    )

    private fun Preferences.translation() = TranslationConfig(
        mode = enumOrNull<TranslationMode>(this[K.TRANSLATE_MODE]) ?: TranslationMode.ON_DEVICE,
        provider = enumOrNull<TranslationProvider>(this[K.TRANSLATE_PROVIDER]) ?: TranslationProvider.DEEPSEEK,
        apiKey = this[K.TRANSLATE_KEY] ?: "",
        model = this[K.TRANSLATE_MODEL] ?: "",
        customBaseUrl = this[K.TRANSLATE_BASE_URL] ?: "",
    )

    private inline fun <reified E : Enum<E>> enumOrNull(name: String?): E? =
        name?.let { runCatching { enumValueOf<E>(it) }.getOrNull() }

    private object K {
        val SERVER_URL = stringPreferencesKey("server_url")
        val SERVER_TOKEN = stringPreferencesKey("server_token")
        val SPEECH_RATE_PERMILLE = intPreferencesKey("speech_rate_permille")
        val CHUNK_SIZE = intPreferencesKey("chunk_size")
        val FONT_SIZE = intPreferencesKey("font_size")
        val TRANSLATE_MODE = stringPreferencesKey("translate_mode")
        val TRANSLATE_PROVIDER = stringPreferencesKey("translate_provider")
        val TRANSLATE_KEY = stringPreferencesKey("translate_api_key")
        val TRANSLATE_MODEL = stringPreferencesKey("translate_model")
        val TRANSLATE_BASE_URL = stringPreferencesKey("translate_base_url")
    }
}
