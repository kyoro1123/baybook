package com.example.readio.ui.settings

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.readio.data.audio.GptSoVitsEngine
import com.example.readio.data.repository.SettingsStore
import com.example.readio.domain.model.ClonedVoice
import com.example.readio.domain.model.ReadingPreferences
import com.example.readio.domain.model.ReadingTheme
import com.example.readio.domain.model.ServerConfig
import com.example.readio.domain.model.TranslationConfig
import com.example.readio.domain.model.TranslationMode
import com.example.readio.domain.repository.AudioRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class VoiceListState(
    val voices: List<ClonedVoice> = emptyList(),
    val loading: Boolean = false,
    val uploading: Boolean = false,
    val error: String? = null,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: SettingsStore,
    private val audioRepository: AudioRepository,
    private val engine: GptSoVitsEngine,
) : ViewModel() {

    val server = settings.server.stateIn(viewModelScope, SharingStarted.Eagerly, ServerConfig())
    val reading = settings.reading.stateIn(viewModelScope, SharingStarted.Eagerly, ReadingPreferences())
    val translation = settings.translation.stateIn(viewModelScope, SharingStarted.Eagerly, TranslationConfig())
    val speechRate = settings.speechRate.stateIn(viewModelScope, SharingStarted.Eagerly, 1f)

    private val _voices = MutableStateFlow(VoiceListState())
    val voices = _voices.asStateFlow()

    private val _clearing = MutableStateFlow(false)
    val clearing = _clearing.asStateFlow()

    fun setServer(url: String, token: String) = edit { settings.setServer(url.trimEnd('/'), token) }
    fun setTranslationMode(mode: TranslationMode) = edit { settings.setTranslationMode(mode) }
    fun setTranslationCredentials(appId: String, key: String) =
        edit { settings.setTranslationCredentials(appId.trim(), key.trim()) }
    fun setSpeechRate(rate: Float) = edit { settings.setSpeechRate(rate) }
    fun setChunkSize(size: Int) = edit { settings.setChunkSize(size) }
    fun setFontSize(size: Int) = edit { settings.setFontSize(size) }
    fun setTheme(theme: ReadingTheme) = edit { settings.setTheme(theme) }

    private fun edit(block: suspend () -> Unit) { viewModelScope.launch { block() } }

    // ── Voice management ──────────────────────────────────────────────────────

    fun fetchVoices() {
        if (_voices.value.loading) return
        val config = server.value
        if (!config.isConfigured) return
        _voices.value = _voices.value.copy(loading = true, error = null)
        viewModelScope.launch {
            runCatching { withContext(Dispatchers.IO) { engine.listVoices(config.baseUrl, config.token) } }
                .onSuccess { _voices.value = VoiceListState(voices = it) }
                .onFailure { _voices.value = _voices.value.copy(loading = false, error = it.message) }
        }
    }

    fun uploadVoice(displayName: String, referenceLanguage: String, transcript: String, audioUri: Uri) {
        val config = server.value
        _voices.value = _voices.value.copy(uploading = true, error = null)
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val bytes = context.contentResolver.openInputStream(audioUri)?.use { it.readBytes() }
                        ?: throw IllegalStateException("无法读取所选音频文件")
                    engine.uploadVoice(
                        displayName, referenceLanguage, transcript, bytes, config.baseUrl, config.token
                    )
                }
            }
                .onSuccess { _voices.value = _voices.value.copy(uploading = false); fetchVoices() }
                .onFailure { _voices.value = _voices.value.copy(uploading = false, error = it.message) }
        }
    }

    fun deleteVoice(voiceId: String) {
        val config = server.value
        viewModelScope.launch {
            runCatching { withContext(Dispatchers.IO) { engine.deleteVoice(voiceId, config.baseUrl, config.token) } }
                .onSuccess { fetchVoices() }
                .onFailure { _voices.value = _voices.value.copy(error = it.message) }
        }
    }

    fun dismissVoiceError() { _voices.value = _voices.value.copy(error = null) }

    fun clearAllAudio() {
        viewModelScope.launch {
            _clearing.value = true
            runCatching { audioRepository.clearAllAudio() }
            _clearing.value = false
        }
    }
}
