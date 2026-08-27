package com.example.readio.domain.engine

import com.example.readio.domain.model.Sentence
import com.example.readio.domain.model.TtsConfig
import com.example.readio.domain.model.TtsProvider
import kotlinx.coroutines.flow.Flow
import java.io.File

/**
 * Pre-synthesis engine contract.
 *
 * IN:  sentences + config + cacheDir
 * OUT: cacheDir/manifest.json plus every audio file that manifest references.
 *
 * The returned Flow is cold and fully cancellable. Implementations resume from
 * partial state left in cacheDir rather than restarting.
 */
interface BatchTtsEngine {

    val provider: TtsProvider

    fun synthesize(sentences: List<Sentence>, config: TtsConfig, cacheDir: File): Flow<BatchSynthesisEvent>

    fun loadManifest(cacheDir: File): SynthesisManifest?

    fun hasChapter(chapterId: String, config: TtsConfig): Boolean

    /** Pending server-side task ID, or null when nothing is in flight. */
    fun pendingTaskId(chapterId: String, config: TtsConfig): String?

    /** Delete cached audio for [chapterId], including any server-side job for [config]. */
    fun clearChapter(chapterId: String, config: TtsConfig)

    fun clearAll()
}
