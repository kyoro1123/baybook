package com.example.readio.data.audio.cache

import com.example.readio.domain.engine.SynthesisManifest
import com.example.readio.domain.model.AudioKey
import kotlinx.serialization.json.Json
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The cache tree: `audio/{audioKey}/{chapterId}/`.
 *
 * Voice before chapter is deliberate. Removing one voice's audio is then a single
 * directory deletion, and removing one chapter cannot take the other voices with it —
 * the previous layout made the destructive case the easy one to write.
 *
 * The root is injected rather than derived from a Context, which is what lets the
 * queue's rules be tested against a temporary directory instead of a device.
 */
@Singleton
class AudioCache @Inject constructor(
    @param:AudioRoot private val root: File,
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    /** Does not create the directory: asking a question should not change the disk. */
    fun chapterDir(audioKey: AudioKey, chapterId: String): File =
        File(root, "${audioKey.value.safe()}/${chapterId.safe()}")

    /**
     * Existence, not content: the manifest is written atomically, so its presence is
     * already the proof that the audio beside it is complete. This gets asked once per
     * chapter for a whole book at a time, and parsing each one would make that a
     * noticeable pause.
     */
    fun isReady(audioKey: AudioKey, chapterId: String): Boolean =
        File(chapterDir(audioKey, chapterId), MANIFEST).exists()

    /**
     * Which of [chapterIds] this voice already has, as one question rather than one per
     * chapter.
     *
     * The chapter list asks about every chapter at once, and a book has far more
     * chapters than any reader caches — probing each of five hundred to find the three
     * that are there is five hundred syscalls for three answers. Walking what exists
     * costs one listing plus one check per directory that is actually present.
     */
    fun readyAmong(audioKey: AudioKey, chapterIds: List<String>): Set<String> {
        val present = File(root, audioKey.value.safe()).listFiles()
            ?.filterTo(mutableSetOf()) { File(it, MANIFEST).exists() }
            ?.mapTo(mutableSetOf()) { it.name }
            ?: return emptySet()
        return chapterIds.filterTo(mutableSetOf()) { it.safe() in present }
    }

    fun readManifest(cacheDir: File): SynthesisManifest? {
        val file = File(cacheDir, MANIFEST)
        if (!file.exists()) return null
        return runCatching {
            json.decodeFromString(SynthesisManifest.serializer(), file.readText())
        }.getOrNull()
    }

    /**
     * Written to one side and renamed, so the file never exists half-written. A process
     * killed mid-download leaves audio with no manifest, which reads as "not cached" and
     * gets fetched again — the safe direction.
     */
    fun writeManifest(cacheDir: File, manifest: SynthesisManifest) {
        cacheDir.mkdirs()
        val temp = File(cacheDir, "$MANIFEST.part")
        temp.writeText(json.encodeToString(SynthesisManifest.serializer(), manifest))
        if (!temp.renameTo(File(cacheDir, MANIFEST))) {
            temp.delete()
            error("could not publish manifest in $cacheDir")
        }
    }

    fun sizeOf(audioKey: AudioKey): Long = File(root, audioKey.value.safe()).sizeOnDisk()


    fun clearChapter(audioKey: AudioKey, chapterId: String) {
        chapterDir(audioKey, chapterId).deleteRecursively()
    }

    fun clearVoice(audioKey: AudioKey) {
        File(root, audioKey.value.safe()).deleteRecursively()
    }

    /** Every voice's copy of one chapter, weighed rather than removed. */
    fun chapterSizeEverywhere(chapterId: String): Long =
        root.listFiles().orEmpty().sumOf { voice -> File(voice, chapterId.safe()).sizeOnDisk() }

    /** Every voice's copy of one chapter — used when a book is deleted. */
    fun clearChapterEverywhere(chapterId: String) {
        root.listFiles()?.forEach { voice -> File(voice, chapterId.safe()).deleteRecursively() }
    }

    fun clearAll() {
        root.deleteRecursively()
    }

    private fun File.sizeOnDisk(): Long =
        if (!exists()) 0L else walkBottomUp().filter { it.isFile }.sumOf { it.length() }

    /** Keep path segments to characters every filesystem accepts. */
    private fun String.safe(): String = replace(Regex("[^A-Za-z0-9._-]"), "_")

    private companion object {
        const val MANIFEST = "manifest.json"
    }
}
