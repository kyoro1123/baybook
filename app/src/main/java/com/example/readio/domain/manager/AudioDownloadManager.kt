package com.example.readio.domain.manager

import android.util.Log
import com.example.readio.data.audio.cache.AudioCache
import com.example.readio.domain.engine.BatchSynthesisEvent
import com.example.readio.domain.engine.BatchTtsEngine
import com.example.readio.domain.model.Chapter
import com.example.readio.domain.model.ChapterAudioStatus
import com.example.readio.domain.model.ServerConfig
import com.example.readio.domain.model.VoiceSpec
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

private const val TAG = "SynthesisQueue"

/**
 * Interim in-memory queue. Step 7 replaces it with a Room-backed queue driven by a
 * periodic worker; the surface kept here is what the UI already talks to.
 *
 * Status is keyed by voice *and* chapter, because the same chapter is a different
 * artifact in each voice.
 */
@Singleton
class AudioDownloadManager @Inject constructor(
    private val engine: BatchTtsEngine,
    private val cache: AudioCache,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val statuses = MutableStateFlow<Map<String, ChapterAudioStatus>>(emptyMap())
    private val jobs = ConcurrentHashMap<String, Job>()

    fun status(voice: VoiceSpec, chapterId: String): Flow<ChapterAudioStatus> {
        val key = key(voice, chapterId)
        return statuses.map { it[key] ?: ChapterAudioStatus.NotDownloaded }.distinctUntilChanged()
    }

    /** Fills the status from disk unless it is already known. */
    fun ensureStatusChecked(voice: VoiceSpec, chapterId: String) {
        val key = key(voice, chapterId)
        if (statuses.value[key] != null) return
        scope.launch {
            val status = if (cache.isReady(voice.audioKey, chapterId)) {
                ChapterAudioStatus.Downloaded
            } else {
                ChapterAudioStatus.NotDownloaded
            }
            statuses.update { if (it[key] == null) it + (key to status) else it }
        }
    }

    fun download(chapter: Chapter, server: ServerConfig, voice: VoiceSpec) {
        val key = key(voice, chapter.id)
        if (statuses.value[key] is ChapterAudioStatus.Downloading) return
        jobs[key]?.cancel()
        jobs[key] = scope.launch { synthesise(chapter, server, voice, key) }
    }

    fun clearChapter(chapterId: String, server: ServerConfig, voice: VoiceSpec) {
        val key = key(voice, chapterId)
        jobs.remove(key)?.cancel()
        set(key, ChapterAudioStatus.NotDownloaded)
        scope.launch { engine.clearChapter(chapterId, server, voice) }
    }

    private suspend fun synthesise(
        chapter: Chapter,
        server: ServerConfig,
        voice: VoiceSpec,
        key: String,
    ) {
        val dir = cache.chapterDir(voice.audioKey, chapter.id)
        set(key, ChapterAudioStatus.Downloading(0f))
        engine.synthesize(chapter.text.sentences(), server, voice, dir)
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

    private fun key(voice: VoiceSpec, chapterId: String) = "${voice.audioKey.value}|$chapterId"
}
