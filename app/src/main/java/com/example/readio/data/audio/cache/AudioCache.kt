package com.example.readio.data.audio.cache

import android.content.Context
import com.example.readio.domain.engine.AudioFormat
import com.example.readio.domain.model.AudioKey
import com.example.readio.domain.engine.SentenceTiming
import com.example.readio.domain.engine.SynthesisManifest
import dagger.hilt.android.qualifiers.ApplicationContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AudioCache @Inject constructor(
    @ApplicationContext private val context: Context
) {

    private val root = File(context.filesDir, "audio")

    fun chapterDir(audioKey: AudioKey, chapterId: String): File =
        File(root, "${audioKey.value.safe()}/${chapterId.safe()}")

    fun isReady(audioKey: AudioKey, chapterId: String): Boolean =
        readManifest(chapterDir(audioKey, chapterId)) != null

    fun readManifest(cacheDir: File): SynthesisManifest? {
        val file = File(cacheDir, "manifest.json")
        return if (file.exists()) parse(file.readText()) else null
    }

    fun writeManifest(cacheDir: File, manifest: SynthesisManifest) {
        cacheDir.mkdirs()
        File(cacheDir, "manifest.json").writeText(serialize(manifest))
    }

    fun clearChapter(audioKey: AudioKey, chapterId: String) {
        chapterDir(audioKey, chapterId).deleteRecursively()
    }

    fun clearVoice(audioKey: AudioKey) {
        File(root, audioKey.value.safe()).deleteRecursively()
    }

    fun clearChapterEverywhere(chapterId: String) {
        root.listFiles()?.forEach { voice -> File(voice, chapterId.safe()).deleteRecursively() }
    }

    fun clearAll() {
        root.deleteRecursively()
    }

    // ── JSON ──────────────────────────────────────────────────────────────────

    private fun serialize(m: SynthesisManifest): String = JSONObject().apply {
        put("version", m.version)
        put("format", m.format.name)
        put("audioKey", m.audioKey)
        put("audioFileName", m.audioFileName)
        put("timings", JSONArray().apply {
            m.timings.forEach {
                put(JSONObject().apply {
                    put("sentenceIndex", it.sentenceIndex)
                    put("startMs", it.startMs)
                    put("endMs", it.endMs)
                })
            }
        })
    }.toString()

    private fun parse(json: String): SynthesisManifest? = runCatching {
        val obj = JSONObject(json)
        val array = obj.getJSONArray("timings")
        SynthesisManifest(
            version = obj.optInt("version", 2),
            format = AudioFormat.valueOf(obj.getString("format")),
            audioKey = obj.optString("audioKey", ""),
            timings = List(array.length()) { i ->
                val t = array.getJSONObject(i)
                SentenceTiming(t.getInt("sentenceIndex"), t.getLong("startMs"), t.getLong("endMs"))
            },
            audioFileName = obj.optString("audioFileName", ""),
        )
    }.getOrNull()

    /** Keep path segments to characters every filesystem accepts. */
    private fun String.safe(): String = replace(Regex("[^A-Za-z0-9._-]"), "_")
}
