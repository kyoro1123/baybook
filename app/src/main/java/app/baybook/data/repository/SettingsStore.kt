package app.baybook.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Global settings only: things about this person, not about a book.
 *
 * Anything about a particular book (language, voice) lives on the book. Written one
 * field at a time — there is deliberately no `save(wholeObject)`, which is how one
 * screen ends up clobbering another screen's field.
 */
@Singleton
class SettingsStore @Inject constructor(
    private val dataStore: DataStore<Preferences>
) {
    /** The page's type size; display only, never affects audio. */
    val fontSize: Flow<Int> = dataStore.data.map { it[K.FONT_SIZE] ?: DEFAULT_FONT_SIZE }.distinctUntilChanged()

    /** Applied by the player, not the voice: one recording serves every speed. */
    val speechRate: Flow<Float> = dataStore.data.map { it[K.SPEECH_RATE_PERMILLE] ?: 1000 }
        .map { it / 1000f }.distinctUntilChanged()

    /** Reads only what was saved ahead of time, and makes nothing while reading. */
    val savedSpeechOnly: Flow<Boolean> = dataStore.data.map { it[K.SAVED_SPEECH_ONLY] ?: false }.distinctUntilChanged()

    /** The night mode chosen for the app, as the system numbers them; null until one is. */
    val nightMode: Flow<Int?> = dataStore.data.map { it[K.NIGHT_MODE] }.distinctUntilChanged()

    /** The shelf in the order of its books' names; otherwise the last one read comes first. */
    val shelfByTitle: Flow<Boolean> = dataStore.data.map { it[K.SHELF_BY_TITLE] ?: false }.distinctUntilChanged()

    /** Whether to use the phone's NPU; null until chosen, see [app.baybook.data.device.Npu]. */
    val npu: Flow<Boolean?> = dataStore.data.map { it[K.NPU] }.distinctUntilChanged()

    /** Whether [NEWS] is still to be shown. */
    val newsUnread: Flow<Boolean> = dataStore.data.map { (it[K.NEWS_READ] ?: 0) < NEWS }.distinctUntilChanged()

    suspend fun setNewsRead() = put(K.NEWS_READ, NEWS)
    suspend fun setSavedSpeechOnly(on: Boolean) = put(K.SAVED_SPEECH_ONLY, on)
    suspend fun setNpu(on: Boolean) = put(K.NPU, on)
    suspend fun setShelfByTitle(byTitle: Boolean) = put(K.SHELF_BY_TITLE, byTitle)
    suspend fun setNightMode(mode: Int) = put(K.NIGHT_MODE, mode)
    suspend fun setFontSize(size: Int) = put(K.FONT_SIZE, size)
    /** Stored in permille, a whole number. */
    suspend fun setSpeechRate(rate: Float) = put(K.SPEECH_RATE_PERMILLE, (rate * 1000).toInt())

    private suspend fun <T> put(key: Preferences.Key<T>, value: T) {
        dataStore.edit { it[key] = value }
    }

    companion object {
        const val DEFAULT_FONT_SIZE = 17

        /** Raised together with new words in `news_*`, when a version has something everyone must hear once. */
        private const val NEWS = 3
    }

    private object K {
        val SPEECH_RATE_PERMILLE = intPreferencesKey("speech_rate_permille")
        val NIGHT_MODE = intPreferencesKey("night_mode")
        val FONT_SIZE = intPreferencesKey("font_size")
        val NEWS_READ = intPreferencesKey("news_read")
        val NPU = booleanPreferencesKey("npu")
        val SAVED_SPEECH_ONLY = booleanPreferencesKey("saved_speech_only")
        val SHELF_BY_TITLE = booleanPreferencesKey("shelf_by_title")
    }
}
