package com.example.readio.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.readio.BuildConfig
import com.example.readio.data.device.DeviceProfile
import com.example.readio.data.model.ModelPack
import com.example.readio.data.model.ModelStore
import com.example.readio.data.speech.SpeechCache
import com.example.readio.data.speech.SpeechEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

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
    fun accelerator(): String = when (engine.codecDevice) {
        null -> "首次朗读时检测"
        SpeechEngine.CPU -> "处理器"
        else -> "处理器 + 图形芯片"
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
