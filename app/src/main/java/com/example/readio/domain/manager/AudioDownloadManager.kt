package com.example.readio.domain.manager

import android.util.Log
import com.example.readio.data.audio.cache.AudioCache
import com.example.readio.domain.engine.BatchSynthesisEvent
import com.example.readio.domain.engine.BatchTtsEngine
import com.example.readio.domain.model.Chapter
import com.example.readio.domain.model.ChapterAudioStatus
import com.example.readio.domain.model.TtsConfig
import com.example.readio.domain.model.TtsProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "AudioDownloadManager"

/**
 * Owns every in-flight chapter synthesis.
 *
 * Status is keyed by voice *and* chapter, because the same chapter can be synthesised
 * separately in each voice. Keying by chapter alone is what forced the old code to wipe
 * the whole table whenever the voice changed — which in turn killed running jobs.
 */
@Singleton
class AudioDownloadManager @Inject constructor(
    batchEngines: Set<@JvmSuppressWildcards BatchTtsEngine>,
    private val audioCache: AudioCache
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val engines: Map<TtsProvider, BatchTtsEngine> = batchEngines.associateBy { it.provider }

    private val statuses = MutableStateFlow<Map<String, ChapterAudioStatus>>(emptyMap())

    /** Callers arrive from any thread. */
    private val jobs = ConcurrentHashMap<String, Job>()

    /** Live status of one chapter in one voice. */
    fun status(config: TtsConfig, chapterId: String): Flow<ChapterAudioStatus> {
        val key = key(config, chapterId)
        return statuses.map { it[key] ?: ChapterAudioStatus.NotDownloaded }.distinctUntilChanged()
    }

    /**
     * Fill in the status by looking at disk, unless it is already known.
     *
     * Writes only into an empty slot, so a [clearChapter] racing this cannot have its
     * NotDownloaded overwritten by a stale "already downloaded" result.
     */
    fun ensureStatusChecked(chapterId: String, config: TtsConfig) {
        val key = key(config, chapterId)
        if (statuses.value[key] != null) return
        scope.launch {
            val engine = engines[config.provider]
            val status = when {
                engine == null -> ChapterAudioStatus.NotApplicable
                engine.hasChapter(chapterId, config) -> ChapterAudioStatus.Downloaded
                else -> engine.pendingTaskId(chapterId, config)
                    ?.let { ChapterAudioStatus.HasTaskId(it) }
                    ?: ChapterAudioStatus.NotDownloaded
            }
            statuses.update { if (it[key] == null) it + (key to status) else it }
        }
    }

    /** Start or resume synthesis. The chapter is already parsed, so no EPUB work happens here. */
    fun download(chapter: Chapter, config: TtsConfig) {
        val key = key(config, chapter.id)
        if (statuses.value[key] is ChapterAudioStatus.Downloading) return
        jobs[key]?.cancel()
        jobs[key] = scope.launch {
            val engine = engines[config.provider] ?: run {
                set(key, ChapterAudioStatus.Error("当前音色不支持预先合成"))
                return@launch
            }
            synthesise(chapter, engine, config, key)
        }
    }

    /**
     * Cancel any running synthesis and delete this chapter's audio in this voice.
     * Serves both "cancel" and "delete", which reach the same resting state.
     */
    fun clearChapter(chapterId: String, config: TtsConfig) {
        val key = key(config, chapterId)
        jobs.remove(key)?.cancel()
        set(key, ChapterAudioStatus.NotDownloaded)
        scope.launch { engines[config.provider]?.clearChapter(chapterId, config) }
    }

    private suspend fun synthesise(
        chapter: Chapter,
        engine: BatchTtsEngine,
        config: TtsConfig,
        key: String,
    ) {
        val dir = audioCache.chapterDir(config.audioKey, chapter.id)
        set(key, ChapterAudioStatus.Downloading(0f))
        engine.synthesize(chapter.text.sentences(), config, dir)
            .catch { e ->
                if (e is CancellationException) throw e
                Log.e(TAG, "Synthesis failed for ${chapter.id}", e)
                set(key, ChapterAudioStatus.Error(e.message ?: "合成失败"))
            }
            .collect { event ->
                set(
                    key,
                    when (event) {
                        is BatchSynthesisEvent.Progress -> ChapterAudioStatus.Downloading(
                            progress = if (event.total > 0) event.done.toFloat() / event.total else -1f,
                            label = event.label,
                        )

                        BatchSynthesisEvent.Complete -> ChapterAudioStatus.Downloaded

                        is BatchSynthesisEvent.Submitted -> ChapterAudioStatus.HasTaskId(event.taskId)

                        is BatchSynthesisEvent.Failed ->
                            ChapterAudioStatus.Error(event.error.message ?: "合成失败")
                    }
                )
            }
    }

    private fun set(key: String, status: ChapterAudioStatus) {
        statuses.update { it + (key to status) }
    }

    private fun key(config: TtsConfig, chapterId: String) = "${config.audioKey}|$chapterId"
}
