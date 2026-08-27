package com.example.readio.domain.repository

import com.example.readio.domain.model.Chapter
import com.example.readio.domain.model.ChapterAudio
import com.example.readio.domain.model.TtsConfig
import kotlinx.coroutines.flow.Flow
import java.io.File

sealed class ChapterAudioState {
    data class Generating(val done: Int, val total: Int) : ChapterAudioState()
    /** One sentence finished; [index] is its absolute sentence index. */
    data class SentenceReady(val index: Int, val file: File) : ChapterAudioState()
    data class Ready(val audio: ChapterAudio) : ChapterAudioState()
    data class Error(val message: String) : ChapterAudioState()
}

interface AudioRepository {

    /**
     * Audio for playback starting at [startSentenceIndex].
     * The on-device engine synthesises on demand; the server engine serves what has
     * already been downloaded and reports an error when nothing has been.
     */
    fun getChapterAudio(
        chapter: Chapter,
        ttsConfig: TtsConfig,
        startSentenceIndex: Int = 0
    ): Flow<ChapterAudioState>

    suspend fun clearChapterAudio(chapterId: String)

    suspend fun clearAllAudio()
}
