package com.example.readio.ui.settings

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.readio.BuildConfig
import com.example.readio.data.queue.SynthesisWorker
import com.example.readio.data.repository.SettingsStore
import com.example.readio.data.translation.LlmTranslationEngine
import com.example.readio.data.tts.LanScanner
import com.example.readio.data.tts.SynthesisApi
import com.example.readio.domain.error.Codes
import com.example.readio.domain.error.ReadioException
import com.example.readio.domain.model.ClonedVoice
import com.example.readio.domain.model.Language
import com.example.readio.domain.model.ServerConfig
import com.example.readio.domain.model.TranslationConfig
import com.example.readio.domain.model.TranslationMode
import com.example.readio.domain.model.TranslationProvider
import com.example.readio.domain.repository.AudioRepository
import com.example.readio.domain.usecase.DeleteVoiceUseCase
import com.example.readio.domain.usecase.VoiceUsage
import com.example.readio.ui.common.persist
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

/**
 * Whether the server is actually there — asked, not assumed.
 *
 * The old screen said "已连接" whenever an address had been saved, which is exactly
 * when it is least useful: a wrong token or a machine that is switched off looked
 * identical to a working one until a chapter quietly failed to synthesise hours later.
 */
sealed interface ServerHealth {
    data object Unconfigured : ServerHealth
    data object Checking : ServerHealth
    data class Online(val voices: Int) : ServerHealth
    data object Unauthorized : ServerHealth
    data object Offline : ServerHealth
}

data class VoiceListState(
    val voices: List<ClonedVoice> = emptyList(),
    val health: ServerHealth = ServerHealth.Unconfigured,
    val uploading: Boolean = false,
)

/** The answer to "测试", kept beside the button that asked. */
sealed interface TranslationProbe {
    data object Idle : TranslationProbe
    data object Running : TranslationProbe
    data class Passed(val sample: String) : TranslationProbe
    data class Failed(val reason: String) : TranslationProbe
}

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val settings: SettingsStore,
    private val audioRepository: AudioRepository,
    private val api: SynthesisApi,
    private val deleteVoiceUseCase: DeleteVoiceUseCase,
    private val scanner: LanScanner,
    private val llm: LlmTranslationEngine,
) : ViewModel() {

    val server = settings.server.stateIn(viewModelScope, SharingStarted.Eagerly, ServerConfig())
    val translation = settings.translation.stateIn(viewModelScope, SharingStarted.Eagerly, TranslationConfig())

    val version: String = BuildConfig.VERSION_NAME

    private val _voices = MutableStateFlow(VoiceListState())
    val voices = _voices.asStateFlow()

    private val _clearing = MutableStateFlow(false)
    val clearing = _clearing.asStateFlow()

    private val _discovery = MutableStateFlow(PairingState())
    val discovery = _discovery.asStateFlow()

    private val _probe = MutableStateFlow<TranslationProbe>(TranslationProbe.Idle)
    val probe = _probe.asStateFlow()

    /** One-off messages for the feedback capsule. */
    private val _notice = MutableStateFlow<String?>(null)
    val notice = _notice.asStateFlow()

    // ── Server ────────────────────────────────────────────────────────────────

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
     * Picking a server is what puts the code on its terminal — only once the reader has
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
    fun setServer(url: String, token: String) = persist {
        settings.setServer(url.trim().trimEnd('/'), token.trim())
        SynthesisWorker.checkNow(context)
    }

    /**
     * The voice list doubles as the health check: it is authenticated, cheap, and the
     * screen needs it anyway, so one request answers "is it there", "does it know me"
     * and "what does it have".
     */
    fun refreshServer() {
        val config = server.value
        if (!config.isConfigured) {
            _voices.update { it.copy(voices = emptyList(), health = ServerHealth.Unconfigured) }
            return
        }
        if (_voices.value.health == ServerHealth.Checking) return
        _voices.update { it.copy(health = ServerHealth.Checking) }
        viewModelScope.launch {
            runCatching { api.listVoices(config) }
                .onSuccess { list -> _voices.update { it.copy(voices = list, health = ServerHealth.Online(list.size)) } }
                .onFailure { e ->
                    val health = if ((e as? ReadioException)?.code == Codes.NET_AUTH) ServerHealth.Unauthorized
                    else ServerHealth.Offline
                    _voices.update { it.copy(health = health) }
                }
        }
    }

    // ── Voices ────────────────────────────────────────────────────────────────

    fun uploadVoice(
        displayName: String,
        language: Language,
        transcript: String,
        audioUri: Uri,
        onDone: () -> Unit,
    ) {
        val config = server.value
        _voices.update { it.copy(uploading = true) }
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val resolver = context.contentResolver
                    val bytes = resolver.openInputStream(audioUri)?.use { it.readBytes() }
                        ?: throw ReadioException(Codes.UNKNOWN, "cannot read $audioUri")
                    // The server decodes by type, so it is told the truth about the file
                    // rather than that every recording is a WAV.
                    val name = displayName(audioUri) ?: "reference.wav"
                    val type = resolver.getType(audioUri) ?: "application/octet-stream"
                    api.uploadVoice(config, displayName, language.code, transcript, bytes, name, type)
                }
            }
                .onSuccess {
                    _voices.update { it.copy(uploading = false) }
                    _notice.value = "已添加音色 · $displayName"
                    refreshServer()
                    onDone()
                }
                .onFailure { e ->
                    _voices.update { it.copy(uploading = false) }
                    _notice.value = e.describe()
                }
        }
    }

    private fun displayName(uri: Uri): String? =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }

    /** What the confirmation has to state before the cascade runs. */
    suspend fun voiceUsage(voiceId: String): VoiceUsage = deleteVoiceUseCase.usage(voiceId)

    fun deleteVoice(voiceId: String) {
        viewModelScope.launch {
            runCatching { deleteVoiceUseCase(voiceId) }
                .onSuccess { refreshServer() }
                .onFailure { _notice.value = it.describe() }
        }
    }

    // ── Translation ───────────────────────────────────────────────────────────

    fun setTranslationMode(mode: TranslationMode) = persist { settings.setTranslationMode(mode) }

    fun setTranslationProvider(provider: TranslationProvider) {
        _probe.value = TranslationProbe.Idle
        persist {
            settings.setTranslationProvider(provider)
            // A model name belongs to the provider it was typed for.
            settings.setTranslationModel("")
        }
    }

    fun setTranslationKey(key: String) = edited { settings.setTranslationKey(key) }
    fun setTranslationModel(model: String) = edited { settings.setTranslationModel(model) }
    fun setTranslationBaseUrl(url: String) = edited { settings.setTranslationBaseUrl(url) }

    private fun edited(write: suspend () -> Unit) {
        _probe.value = TranslationProbe.Idle
        persist(write)
    }

    /**
     * One real request with the settings as they stand, so a wrong key is found now
     * rather than on the first long press in the middle of a chapter.
     */
    fun testTranslation() {
        val config = translation.value.copy(mode = TranslationMode.ONLINE)
        if (!config.canUseOnline) {
            _probe.value = TranslationProbe.Failed("先填写 API Key")
            return
        }
        _probe.value = TranslationProbe.Running
        viewModelScope.launch {
            runCatching { llm.translateWith(config, PROBE_TEXT, Language.EN, Language.ZH) }
                .onSuccess { result ->
                    _probe.value = if (result != null) TranslationProbe.Passed(result)
                    else TranslationProbe.Failed("服务暂时没有响应，检查网络或稍后再试")
                }
                .onFailure { _probe.value = TranslationProbe.Failed(it.describe()) }
        }
    }

    // ── Storage ───────────────────────────────────────────────────────────────

    fun clearAllAudio() {
        viewModelScope.launch {
            _clearing.value = true
            runCatching { audioRepository.clearAllAudio() }
                .onSuccess { _notice.value = "已清除所有音频缓存" }
                .onFailure { _notice.value = it.describe() }
            _clearing.value = false
        }
    }

    fun dismissNotice() { _notice.value = null }

    private companion object {
        const val PROBE_TEXT = "The quick brown fox jumps over the lazy dog."
    }
}
