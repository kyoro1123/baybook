package app.baybook.ui.settings

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.baybook.BuildConfig
import app.baybook.R
import app.baybook.data.device.DeviceProfile
import app.baybook.data.model.ModelPack
import app.baybook.data.model.ModelStore
import app.baybook.data.speech.SpeechCache
import app.baybook.data.speech.SpeechEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Global settings: the models on the phone, the space spoken audio takes, and which
 * build this is. A book's language lives on that book; its voice, speed and type size
 * live in the reader, where their effect can be heard and seen.
 */
@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val models: ModelStore,
    private val cache: SpeechCache,
    private val engine: SpeechEngine,
) : ViewModel() {

    val packs = models.state
    val supported: Boolean = DeviceProfile.supportsLocalModels
    val version: String = BuildConfig.VERSION_NAME

    /** Null until measured: walking two gigabytes of small files is not instant. */
    private val _cacheBytes = MutableStateFlow<Long?>(null)
    val cacheBytes = _cacheBytes.asStateFlow()

    init {
        models.refresh()
        measure()
    }

    fun bytes(pack: ModelPack): Long = models.bytes(pack)

    fun download(pack: ModelPack) = models.download(listOf(pack))

    /** Which part of the phone is speaking, once the first sentence has found out. */
    @StringRes
    fun accelerator(): Int = when (engine.codecDevice) {
        null -> R.string.acceleration_pending
        SpeechEngine.CPU -> R.string.acceleration_cpu
        else -> R.string.acceleration_gpu
    }

    fun clearCache() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { cache.clear() }
            measure()
        }
    }

    private fun measure() {
        viewModelScope.launch {
            _cacheBytes.value = withContext(Dispatchers.IO) { cache.sizeBytes() }
        }
    }
}
