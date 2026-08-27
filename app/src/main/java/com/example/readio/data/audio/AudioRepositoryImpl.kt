package com.example.readio.data.audio

import android.content.Context
import android.util.Log
import com.example.readio.data.audio.cache.AudioCache
import com.example.readio.domain.engine.AudioFormat
import com.example.readio.domain.engine.BatchTtsEngine
import com.example.readio.domain.engine.RealtimeTtsEngine
import com.example.readio.domain.engine.SynthesisManifest
import com.example.readio.domain.model.AudioSource
import com.example.readio.domain.model.Chapter
import com.example.readio.domain.model.ChapterAudio
import com.example.readio.domain.model.TtsConfig
import com.example.readio.domain.model.TtsProvider
import com.example.readio.domain.repository.AudioRepository
import com.example.readio.domain.repository.ChapterAudioState
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "AudioRepo"
private const val SENTENCE_TIMEOUT_MS = 60_000L

@Singleton
class AudioRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    realtimeEngines: Set<@JvmSuppressWildcards RealtimeTtsEngine>,
    batchEngines: Set<@JvmSuppressWildcards BatchTtsEngine>,
    private val audioCache: AudioCache
) : AudioRepository {

    private val realtime: Map<TtsProvider, RealtimeTtsEngine> = realtimeEngines.associateBy { it.provider }
    private val batch: Map<TtsProvider, BatchTtsEngine> = batchEngines.associateBy { it.provider }

    override fun getChapterAudio(
        chapter: Chapter,
        ttsConfig: TtsConfig,
        startSentenceIndex: Int
    ): Flow<ChapterAudioState> = when (ttsConfig.provider) {
        in realtime -> realtimeFlow(chapter, ttsConfig, startSentenceIndex)
        in batch -> cachedFlow(chapter, ttsConfig)
        else -> flow { emit(ChapterAudioState.Error("未知的朗读引擎: ${ttsConfig.provider}")) }
    }

    /**
     * Synthesises one file per sentence from [startFrom] onwards, emitting each as soon
     * as it is ready so playback can begin before the chapter is finished.
     *
     * Playlist index + [ChapterAudio.playlistOffset] is exactly the sentence index —
     * every sentence produces exactly one file, with no filtering, so the two sequences
     * can never drift apart.
     */
    private fun realtimeFlow(
        chapter: Chapter,
        config: TtsConfig,
        startFrom: Int
    ): Flow<ChapterAudioState> = channelFlow {
        try {
            val text = chapter.text
            if (text.sentenceCount == 0) {
                send(ChapterAudioState.Ready(ChapterAudio(chapter.id, AudioSource.PerSentence(emptyList()), config)))
                return@channelFlow
            }
            val engine = realtime[config.provider]
                ?: throw IOException("未知的本地朗读引擎: ${config.provider}")

            val start = startFrom.coerceIn(0, text.sentenceCount - 1)
            val total = text.sentenceCount - start
            send(ChapterAudioState.Generating(0, total))

            val files = mutableListOf<File>()
            for (index in start until text.sentenceCount) {
                // A pause mark keeps the file count aligned with the sentence count when a
                // sentence carries no speakable content (a bare URL, for example).
                val spoken = cleanForTts(text.sentence(index)).ifBlank { "，" }
                val bytes = try {
                    withTimeout(SENTENCE_TIMEOUT_MS) { engine.synthesize(spoken, config) }
                } catch (e: TimeoutCancellationException) {
                    throw IOException("朗读合成超时（第 ${index + 1} 句）")
                }
                val file = File(context.cacheDir, "tts_${chapter.id}_s$index.wav")
                file.writeBytes(bytes)
                files += file
                send(ChapterAudioState.SentenceReady(index, file))
                send(ChapterAudioState.Generating(index - start + 1, total))
            }
            send(ChapterAudioState.Ready(
                ChapterAudio(chapter.id, AudioSource.PerSentence(files), config, playlistOffset = start)
            ))
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Realtime synthesis failed", e)
            send(ChapterAudioState.Error(e.message ?: "朗读合成失败"))
        }
    }.flowOn(Dispatchers.IO)

    /** Serves already-downloaded audio. Synthesis is started from the player, not here. */
    private fun cachedFlow(chapter: Chapter, config: TtsConfig): Flow<ChapterAudioState> = channelFlow {
        try {
            val engine = batch[config.provider]
                ?: return@channelFlow send(ChapterAudioState.Error("未知的朗读引擎: ${config.provider}"))
            val dir = audioCache.chapterDir(config.audioKey, chapter.id)
            val manifest = engine.loadManifest(dir)
                ?: return@channelFlow send(ChapterAudioState.Error("本章尚未合成"))
            send(ChapterAudioState.Ready(build(chapter.id, manifest, dir, config)))
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Loading cached audio failed", e)
            send(ChapterAudioState.Error(e.message ?: "读取缓存音频失败"))
        }
    }.flowOn(Dispatchers.IO)

    private fun build(
        chapterId: String,
        manifest: SynthesisManifest,
        dir: File,
        config: TtsConfig
    ): ChapterAudio {
        val source = when (manifest.format) {
            AudioFormat.SINGLE_FILE ->
                AudioSource.SingleFile(File(dir, manifest.audioFileName), manifest.timings)
            AudioFormat.PER_SENTENCE ->
                AudioSource.PerSentence(manifest.timings.map { File(dir, "${it.sentenceIndex}.wav") })
        }
        return ChapterAudio(chapterId, source, config)
    }

    override suspend fun clearChapterAudio(chapterId: String) = withContext(Dispatchers.IO) {
        audioCache.clearChapterEverywhere(chapterId)
        deleteRealtimeFiles("tts_${chapterId}_")
    }

    override suspend fun clearAllAudio() = withContext(Dispatchers.IO) {
        audioCache.clearAll()
        deleteRealtimeFiles("tts_")
    }

    private fun deleteRealtimeFiles(prefix: String) {
        context.cacheDir.listFiles { f -> f.name.startsWith(prefix) }?.forEach { it.delete() }
    }
}
