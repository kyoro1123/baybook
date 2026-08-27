package com.example.readio.ui.settings

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.readio.data.audio.GptSoVitsEngine
import com.example.readio.domain.model.GptSoVitsVoice
import com.example.readio.domain.model.ReadingPreferences
import com.example.readio.domain.model.ReadingTheme
import com.example.readio.domain.model.TranslationConfig
import com.example.readio.domain.model.TtsConfig
import com.example.readio.domain.model.TtsProvider
import com.example.readio.domain.repository.AudioRepository
import com.example.readio.domain.repository.SettingsRepository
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
    val voices: List<GptSoVitsVoice> = emptyList(),
    val loading: Boolean = false,
    val uploading: Boolean = false,
    val error: String? = null,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: SettingsRepository,
    private val audioRepository: AudioRepository,
    private val engine: GptSoVitsEngine,
) : ViewModel() {

    // Eagerly so text fields render stored values on first composition, no blank flash.
    val tts = settings.tts.stateIn(viewModelScope, SharingStarted.Eagerly, TtsConfig())
    val reading = settings.reading.stateIn(viewModelScope, SharingStarted.Eagerly, ReadingPreferences())
    val translation = settings.translation.stateIn(viewModelScope, SharingStarted.Eagerly, TranslationConfig())

    private val _voices = MutableStateFlow(VoiceListState())
    val voices = _voices.asStateFlow()

    private val _clearingAudio = MutableStateFlow(false)
    val clearingAudio = _clearingAudio.asStateFlow()

    // ── Settings writes — one field each ──────────────────────────────────────

    fun setServer(url: String, token: String) = edit { settings.setServer(url.trimEnd('/'), token) }
    fun setVoiceId(id: String) = edit {
        settings.setVoiceId(id)
        settings.setProvider(if (id.isBlank()) TtsProvider.LOCAL_ANDROID else TtsProvider.GPT_SO_VITS)
    }
    fun setSpeechRate(rate: Float) = edit { settings.setSpeechRate(rate) }
    fun setChunkSize(size: Int) = edit { settings.setChunkSize(size) }
    fun setFontSize(size: Int) = edit { settings.setFontSize(size) }
    fun setLineHeight(v: Float) = edit { settings.setLineHeight(v) }
    fun setReadingTheme(theme: ReadingTheme) = edit { settings.setReadingTheme(theme) }
    fun setTranslationCredentials(appId: String, key: String) =
        edit { settings.setTranslationCredentials(appId.trim(), key.trim()) }

    private fun edit(block: suspend () -> Unit) { viewModelScope.launch { block() } }

    // ── Voice management ──────────────────────────────────────────────────────

    /** Uses the live text-field values so the user can verify a server before saving it. */
    fun fetchVoices(url: String, token: String) {
        if (_voices.value.loading) return
        _voices.value = _voices.value.copy(loading = true, error = null)
        viewModelScope.launch {
            runCatching { withContext(Dispatchers.IO) { engine.listVoices(url.trimEnd('/'), token) } }
                .onSuccess { _voices.value = VoiceListState(voices = it) }
                .onFailure { _voices.value = _voices.value.copy(loading = false, error = it.message ?: "获取音色列表失败") }
        }
    }

    fun uploadVoice(
        displayName: String, referenceLanguage: String, transcript: String,
        audioUri: Uri, url: String, token: String,
    ) {
        _voices.value = _voices.value.copy(uploading = true, error = null)
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val bytes = context.contentResolver.openInputStream(audioUri)?.use { it.readBytes() }
                        ?: throw IllegalStateException("无法读取所选音频文件")
                    engine.uploadVoice(displayName, referenceLanguage, transcript, bytes, url.trimEnd('/'), token)
                }
            }
                .onSuccess { _voices.value = _voices.value.copy(uploading = false); fetchVoices(url, token) }
                .onFailure { _voices.value = _voices.value.copy(uploading = false, error = it.message ?: "音色上传失败") }
        }
    }

    fun deleteVoice(voiceId: String, url: String, token: String) {
        viewModelScope.launch {
            runCatching { withContext(Dispatchers.IO) { engine.deleteVoice(voiceId, url.trimEnd('/'), token) } }
                .onSuccess {
                    if (tts.value.voiceId == voiceId) setVoiceId("")
                    fetchVoices(url, token)
                }
                .onFailure { _voices.value = _voices.value.copy(error = it.message ?: "删除音色失败") }
        }
    }

    fun dismissVoiceError() { _voices.value = _voices.value.copy(error = null) }

    // ── Storage ───────────────────────────────────────────────────────────────

    fun clearAllAudio() {
        viewModelScope.launch {
            _clearingAudio.value = true
            runCatching { audioRepository.clearAllAudio() }
            _clearingAudio.value = false
        }
    }
}
