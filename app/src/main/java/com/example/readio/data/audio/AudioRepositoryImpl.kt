package com.example.readio.data.audio

import android.content.Context
import android.util.Log
import com.example.readio.data.audio.cache.AudioCache
import com.example.readio.data.queue.SynthesisQueue
import com.example.readio.domain.model.AudioSource
import com.example.readio.domain.model.Chapter
import com.example.readio.domain.model.ChapterAudio
import com.example.readio.domain.model.VoiceSpec
import com.example.readio.domain.repository.AudioRepository
import com.example.readio.domain.repository.ChapterAudioState
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "AudioRepo"
private const val SENTENCE_TIMEOUT_MS = 60_000L

/** On-device scratch audio, distinct from the synthesis engine's own temp files. */
private const val SCRATCH = "scratch_"

private fun scratchPrefix(chapterId: String) = "$SCRATCH${chapterId}_s"

@Singleton
class AudioRepositoryImpl @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val systemTts: SystemTts,
    private val cache: AudioCache,
    private val queue: SynthesisQueue,
) : AudioRepository {

    override fun getChapterAudio(
        chapter: Chapter,
        voice: VoiceSpec,
        startSentenceIndex: Int,
    ): Flow<ChapterAudioState> =
        if (voice.isBuiltIn) onDevice(chapter, voice, startSentenceIndex) else cached(chapter, voice)

    override suspend fun isPlayable(chapterId: String, voice: VoiceSpec): Boolean =
        voice.isBuiltIn || withContext(Dispatchers.IO) { cache.isReady(voice.audioKey, chapterId) }

    /**
     * Synthesises one file per sentence from [startFrom] onwards, emitting each as it
     * lands so playback can begin before the chapter finishes.
     *
     * Every sentence produces exactly one file, with no filtering, so playlist index +
     * [ChapterAudio.playlistOffset] is exactly the sentence index and the two sequences
     * cannot drift apart.
     */
    private fun onDevice(
        chapter: Chapter,
        voice: VoiceSpec,
        startFrom: Int,
    ): Flow<ChapterAudioState> = channelFlow {
        try {
            // Scratch WAV is uncompressed and there is one per sentence, so a chapter runs
            // to tens of megabytes. Only the chapter being read needs to exist.
            discardScratchExcept(chapter.id)
            val text = chapter.text
            if (text.sentenceCount == 0) {
                send(ChapterAudioState.Ready(ChapterAudio(chapter.id, AudioSource.PerSentence(emptyList()))))
                return@channelFlow
            }

            val start = startFrom.coerceIn(0, text.sentenceCount - 1)
            val total = text.sentenceCount - start
            send(ChapterAudioState.Generating(0, total))

            val files = mutableListOf<File>()
            for (index in start until text.sentenceCount) {
                // Android's engine refuses an empty string, so a sentence with nothing
                // to say becomes a beat of silence instead. The server needs no such
                // help: it recognises a sentence it cannot speak and returns silence
                // without troubling the model.
                val spoken = cleanForTts(text.sentence(index)).ifBlank { "，" }
                val bytes = try {
                    withTimeout(SENTENCE_TIMEOUT_MS) { systemTts.synthesize(spoken, voice.language) }
                } catch (e: TimeoutCancellationException) {
                    throw IOException("朗读合成超时（第 ${index + 1} 句）")
                }
                val file = File(context.cacheDir, "${scratchPrefix(chapter.id)}$index.wav")
                // Write beside it and swap in: coming back to a chapter regenerates files
                // under the same names, and the player may be reading one right then. A
                // half-written WAV is an "unrecognised format" error blamed on the chapter.
                val part = File(file.path + ".part")
                part.writeBytes(bytes)
                if (!part.renameTo(file)) { file.delete(); part.renameTo(file) }
                files += file
                send(ChapterAudioState.SentenceReady(index, file))
                send(ChapterAudioState.Generating(index - start + 1, total))
            }
            send(
                ChapterAudioState.Ready(
                    ChapterAudio(chapter.id, AudioSource.PerSentence(files), playlistOffset = start)
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "On-device synthesis failed", e)
            send(ChapterAudioState.Error(e.message ?: "朗读合成失败"))
        }
    }.flowOn(Dispatchers.IO)

    /** Serves what the queue already downloaded. Never reaches for the network. */
    private fun cached(chapter: Chapter, voice: VoiceSpec): Flow<ChapterAudioState> = channelFlow {
        try {
            val dir = cache.chapterDir(voice.audioKey, chapter.id)
            val manifest = cache.readManifest(dir)
                ?: return@channelFlow send(ChapterAudioState.NotCached)
            val source = AudioSource.Whole(
                audioFile = File(dir, manifest.audioFileName),
                sentenceStartsMs = manifest.sentenceStartsMs(),
            )
            send(ChapterAudioState.Ready(ChapterAudio(chapter.id, source)))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Loading cached audio failed", e)
            send(ChapterAudioState.Error(e.message ?: "读取缓存音频失败"))
        }
    }.flowOn(Dispatchers.IO)

    override suspend fun chapterAudioSize(chapterId: String): Long =
        withContext(Dispatchers.IO) { cache.chapterSizeEverywhere(chapterId) }

    override suspend fun clearChapterAudio(chapterId: String) = withContext(Dispatchers.IO) {
        cache.clearChapterEverywhere(chapterId)
        deleteOnDeviceFiles(scratchPrefix(chapterId))
    }

    override suspend fun clearVoiceAudio(voice: VoiceSpec) = withContext(Dispatchers.IO) {
        cache.clearVoice(voice.audioKey)
    }

    override suspend fun audioSize(voice: VoiceSpec): Long =
        withContext(Dispatchers.IO) { cache.sizeOf(voice.audioKey) }

    override suspend fun clearAllAudio() = withContext(Dispatchers.IO) {
        cache.clearAll()
        deleteOnDeviceFiles(SCRATCH)
        queue.cancelEverything()
    }

    private fun discardScratchExcept(chapterId: String) {
        val keep = scratchPrefix(chapterId)
        context.cacheDir.listFiles { f -> f.name.startsWith(SCRATCH) && !f.name.startsWith(keep) }
            ?.forEach { it.delete() }
    }

    private fun deleteOnDeviceFiles(prefix: String) {
        context.cacheDir.listFiles { f -> f.name.startsWith(prefix) }?.forEach { it.delete() }
    }
}
