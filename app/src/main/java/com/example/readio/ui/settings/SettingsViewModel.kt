package com.example.readio.ui.settings

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.readio.data.queue.SynthesisWorker
import com.example.readio.data.tts.LanScanner
import com.example.readio.data.tts.SynthesisApi
import com.example.readio.data.repository.SettingsStore
import com.example.readio.domain.model.ClonedVoice
import com.example.readio.domain.model.ReadingPreferences
import com.example.readio.domain.model.ReadingTheme
import com.example.readio.domain.model.ServerConfig
import com.example.readio.domain.model.TranslationConfig
import com.example.readio.domain.model.TranslationMode
import com.example.readio.domain.repository.AudioRepository
import com.example.readio.domain.usecase.DeleteVoiceUseCase
import com.example.readio.domain.usecase.VoiceUsage
import com.example.readio.ui.error.describe
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Getting connected, as the reader experiences it: look for the server, then prove
 * you are standing next to it.
 */
data class PairingState(
    val scanning: Boolean = false,
    val found: List<String> = emptyList(),
    val searched: Boolean = false,
    val chosen: String? = null,
    val pairing: Boolean = false,
    val error: String? = null,
)

data class VoiceListState(
    val voices: List<ClonedVoice> = emptyList(),
    val loading: Boolean = false,
    val uploading: Boolean = false,
    val error: String? = null,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val settings: SettingsStore,
    private val audioRepository: AudioRepository,
    private val api: SynthesisApi,
    private val deleteVoiceUseCase: DeleteVoiceUseCase,
    private val scanner: LanScanner,
) : ViewModel() {

    val server = settings.server.stateIn(viewModelScope, SharingStarted.Eagerly, ServerConfig())
    val reading = settings.reading.stateIn(viewModelScope, SharingStarted.Eagerly, ReadingPreferences())
    val translation = settings.translation.stateIn(viewModelScope, SharingStarted.Eagerly, TranslationConfig())

    private val _voices = MutableStateFlow(VoiceListState())
    val voices = _voices.asStateFlow()

    private val _clearing = MutableStateFlow(false)
    val clearing = _clearing.asStateFlow()

    private val _discovery = MutableStateFlow(PairingState())
    val discovery = _discovery.asStateFlow()

    fun findServers() {
        if (_discovery.value.scanning) return
        _discovery.value = PairingState(scanning = true)
        viewModelScope.launch {
            val found = scanner.scan()
            _discovery.value = PairingState(found = found, searched = true)
            // One server is the ordinary case; making the reader tap it is a step for nothing.
            found.singleOrNull()?.let(::choose)
        }
    }

    /**
     * Picking a server is what puts the code on its terminal.
     *
     * It happens here rather than during the sweep because the sweep touches every
     * address on the subnet, and a code is only worth printing once the reader has
     * settled on a machine and is looking at the screen it will appear on.
     */
    fun choose(baseUrl: String) {
        _discovery.update { it.copy(chosen = baseUrl, error = null) }
        viewModelScope.launch {
            runCatching { api.announcePairing(baseUrl) }
                .onFailure { e -> _discovery.update { it.copy(error = e.describe()) } }
        }
    }

    /** Trades the six digits for the token, then saves both halves at once. */
    fun pair(baseUrl: String, code: String, onDone: () -> Unit) {
        _discovery.update { it.copy(pairing = true, error = null) }
        viewModelScope.launch {
            runCatching { api.pair(baseUrl, code) }
                .onSuccess { token ->
                    settings.setServer(baseUrl, token)
                    SynthesisWorker.checkNow(context)
                    _discovery.value = PairingState()
                    onDone()
                }
                .onFailure { e ->
                    _discovery.update { it.copy(pairing = false, error = e.describe()) }
                }
        }
    }

    fun dismissDiscovery() { _discovery.value = PairingState() }

    /** Saving a server address is also the moment a queue stalled without one can resume. */
    fun setServer(url: String, token: String) = edit {
        settings.setServer(url.trimEnd('/'), token)
        SynthesisWorker.checkNow(context)
    }
    fun setTranslationMode(mode: TranslationMode) = edit { settings.setTranslationMode(mode) }
    fun setTranslationCredentials(appId: String, key: String) =
        edit { settings.setTranslationCredentials(appId.trim(), key.trim()) }
    fun setTheme(theme: ReadingTheme) = edit { settings.setTheme(theme) }

    private fun edit(block: suspend () -> Unit) { viewModelScope.launch { block() } }

    // ── Voice management ──────────────────────────────────────────────────────

    fun fetchVoices() {
        if (_voices.value.loading) return
        val config = server.value
        if (!config.isConfigured) return
        _voices.value = _voices.value.copy(loading = true, error = null)
        viewModelScope.launch {
            runCatching { withContext(Dispatchers.IO) { api.listVoices(config) } }
                .onSuccess { _voices.value = VoiceListState(voices = it) }
                .onFailure { _voices.value = _voices.value.copy(loading = false, error = it.describe()) }
        }
    }

    fun uploadVoice(
        displayName: String,
        referenceLanguage: String,
        transcript: String,
        audioUri: Uri,
        onDone: () -> Unit,
    ) {
        val config = server.value
        _voices.value = _voices.value.copy(uploading = true, error = null)
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val bytes = context.contentResolver.openInputStream(audioUri)?.use { it.readBytes() }
                        ?: throw IllegalStateException("无法读取所选音频文件")
                    api.uploadVoice(config, displayName, referenceLanguage, transcript, bytes)
                }
            }
                .onSuccess { _voices.value = _voices.value.copy(uploading = false); fetchVoices(); onDone() }
                .onFailure { _voices.value = _voices.value.copy(uploading = false, error = it.describe()) }
        }
    }

    /** What the confirmation has to state before the cascade runs. */
    suspend fun voiceUsage(voiceId: String): VoiceUsage = deleteVoiceUseCase.usage(voiceId)

    fun deleteVoice(voiceId: String) {
        viewModelScope.launch {
            runCatching { deleteVoiceUseCase(voiceId) }
                .onSuccess { fetchVoices() }
                .onFailure { _voices.value = _voices.value.copy(error = it.describe()) }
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
