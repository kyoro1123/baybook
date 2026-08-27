package com.example.readio.data.audio.cache

import com.example.readio.domain.engine.SynthesisManifest
import java.io.File

/**
 * The batch-audio cache tree.
 *
 * ```
 * audio/
 *   $audioKey/            ← one directory per voice + language
 *     $chapterId/
 *       manifest.json
 *       audio.wav | 0.wav 1.wav …
 * ```
 *
 * The voice comes before the chapter deliberately: deleting one voice's audio is then
 * a single directory removal, and deleting one chapter cannot take the other voices
 * with it. The previous layout made the destructive case the easy one.
 */
interface AudioCache {

    /** Leaf directory for one chapter in one voice. Does not create it. */
    fun chapterDir(audioKey: String, chapterId: String): File

    /** True when a parseable manifest exists for this chapter in this voice. */
    fun isReady(audioKey: String, chapterId: String): Boolean

    fun readManifest(cacheDir: File): SynthesisManifest?

    fun writeManifest(cacheDir: File, manifest: SynthesisManifest)

    /** Remove one chapter's audio in one voice. */
    fun clearChapter(audioKey: String, chapterId: String)

    /** Remove a chapter's audio across every voice — used when a book is deleted. */
    fun clearChapterEverywhere(chapterId: String)

    fun clearAll()
}
