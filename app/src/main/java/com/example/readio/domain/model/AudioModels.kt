package com.example.readio.domain.model

import com.example.readio.domain.engine.SentenceTiming
import java.io.File

sealed class AudioSource {
    /** Built-in voice: one file per sentence, synthesised on demand. */
    data class PerSentence(val files: List<File>) : AudioSource()

    /** Cloned voice: one file for the chapter plus per-sentence timings. */
    data class SingleFile(val audioFile: File, val timings: List<SentenceTiming>) : AudioSource()
}

/**
 * Audio ready for ExoPlayer. Which chunk a sentence appears in is derived from
 * [com.example.readio.domain.text.Grouping] at render time, never stored here.
 */
data class ChapterAudio(
    val chapterId: String,
    val source: AudioSource,
    /** Sentence index of playlist item 0; non-zero when synthesis starts mid-chapter. */
    val playlistOffset: Int = 0,
)
