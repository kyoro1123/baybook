package app.baybook.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.baybook.BuildConfig
import app.baybook.data.device.DeviceProfile
import app.baybook.data.device.Npu
import app.baybook.data.device.NpuState
import app.baybook.data.model.ModelPack
import app.baybook.data.model.ModelSource
import app.baybook.data.model.ModelStore
import app.baybook.data.repository.SettingsStore
import app.baybook.data.speech.SpeechCache
import app.baybook.data.translation.Translator
import app.baybook.data.update.UpdateStore
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Global settings: the models on the phone, the space spoken audio takes, and which
 * build this is. A book's language and voice live on that book; speed and type size live
 * in the reader, where their effect can be heard and seen.
 */
@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val models: ModelStore,
    private val cache: SpeechCache,
    private val translator: Translator,
    private val settings: SettingsStore,
    private val npu: Npu,
    val updates: UpdateStore,
) : ViewModel() {

    val packs = models.state
    /** Null until read: the mark would start on the wrong choice and slide to the right one. */
    val appearance: StateFlow<Appearance?> = settings.nightMode.map(Appearance::of)
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    /** Null until the phone has been asked. */
    val npuState: StateFlow<NpuState?> = npu.state.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val supported: Boolean = DeviceProfile.supportsLocalModels
    val version: String = BuildConfig.VERSION_NAME

    /** Null until measured: walking thousands of small files is not instant. */
    private val _cacheBytes = MutableStateFlow<Long?>(null)
    val cacheBytes = _cacheBytes.asStateFlow()

    init {
        models.refresh()
        measure()
    }

    fun bytes(pack: ModelPack): Long = models.bytes(pack)

    suspend fun speed(pack: ModelPack, source: ModelSource): Long = models.speed(pack, source)

    fun download(pack: ModelPack, source: ModelSource) = models.download(pack, source)

    fun stopDownload(pack: ModelPack) = models.stop(pack)

    fun setAppearance(appearance: Appearance) {
        viewModelScope.launch { settings.setNightMode(appearance.mode) }
    }

    fun setNpu(on: Boolean) {
        viewModelScope.launch { npu.set(on) }
    }

    fun clearCache() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                cache.clear()
                translator.clearCache()
            }
            measure()
        }
    }

    private fun measure() {
        viewModelScope.launch {
            _cacheBytes.value = withContext(Dispatchers.IO) { cache.sizeBytes() + translator.cacheBytes() }
        }
    }
}
