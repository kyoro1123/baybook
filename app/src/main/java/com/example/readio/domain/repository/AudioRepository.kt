package com.example.readio.domain.repository

import com.example.readio.domain.model.Chapter
import com.example.readio.domain.model.ChapterAudio
import com.example.readio.domain.model.VoiceSpec
import kotlinx.coroutines.flow.Flow
import java.io.File

sealed class ChapterAudioState {
    data class Generating(val done: Int, val total: Int) : ChapterAudioState()

    /** One sentence finished; [index] is its absolute sentence index. */
    data class SentenceReady(val index: Int, val file: File) : ChapterAudioState()

    data class Ready(val audio: ChapterAudio) : ChapterAudioState()

    /** Cloned voice only: nothing is cached, so playback cannot start. */
    data object NotCached : ChapterAudioState()

    data class Error(val message: String) : ChapterAudioState()
}

interface AudioRepository {

    /**
     * Audio for playback from [startSentenceIndex].
     *
     * The built-in voice synthesises on demand, so any chapter plays immediately.
     * A cloned voice serves only what has already been cached and otherwise reports
     * [ChapterAudioState.NotCached] — listening must never depend on the server being
     * reachable at that moment.
     */
    fun getChapterAudio(
        chapter: Chapter,
        voice: VoiceSpec,
        startSentenceIndex: Int = 0,
    ): Flow<ChapterAudioState>

    /** True when this chapter can be played right now in this voice. */
    suspend fun isPlayable(chapterId: String, voice: VoiceSpec): Boolean

    /** Every voice's copy of one chapter, which is what deleting a book takes with it. */
    suspend fun chapterAudioSize(chapterId: String): Long

    suspend fun clearChapterAudio(chapterId: String)

    suspend fun clearVoiceAudio(voice: VoiceSpec)

    suspend fun audioSize(voice: VoiceSpec): Long

    suspend fun clearAllAudio()
}
