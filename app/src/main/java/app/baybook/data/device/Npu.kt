package app.baybook.data.device

import app.baybook.data.repository.SettingsStore
import app.baybook.data.speech.NativeTts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.runBlocking
import javax.inject.Inject
import javax.inject.Singleton

/** The NPU as the settings page shows it. */
data class NpuState(
    /** What the reader chose. */
    val on: Boolean,
    /** Chosen, but it would not open, and the CPU is doing the work. */
    val failed: Boolean = false,
    /** Whether this phone has one we can use at all. */
    val supported: Boolean = true,
)

/**
 * Whether the models run on the phone's NPU: cooler and lighter on the battery than the CPU,
 * but new, and every generation of chip is a program of its own. So the reader can turn it
 * off, and where wrong results have been reported (8 Gen 2's generation, llama.cpp issues
 * 31645 and 33009) it is off until they turn it on.
 */
@Singleton
class Npu @Inject constructor(private val settings: SettingsStore) {
    private val generation: Int by lazy { if (DeviceProfile.supportsLocalModels) NativeTts.npuGeneration() else 0 }
    private val failed = MutableStateFlow(false)

    val state: Flow<NpuState> = combine(settings.npu, failed) { chosen, failed ->
        if (generation == 0) NpuState(on = false, supported = false)
        else (chosen ?: (generation >= 75)).let { NpuState(it, it && failed) }
    }.flowOn(Dispatchers.IO)

    /** For the engines, asked on their own threads each time they are about to work. */
    fun wanted(): Boolean = runBlocking { state.first().on }

    /** An engine has opened: did the NPU take it? */
    fun opened(wanted: Boolean, onNpu: Boolean) {
        failed.value = wanted && !onNpu
    }

    suspend fun set(on: Boolean) {
        failed.value = false
        settings.setNpu(on)
    }
}
