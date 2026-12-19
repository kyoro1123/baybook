package app.baybook.data.model

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.annotation.StringRes
import androidx.core.content.edit
import androidx.core.net.toUri
import app.baybook.R
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** The two things a reader can be missing: a voice, and a translator. */
enum class ModelPack(@param:StringRes val label: Int) {
    SPEECH(R.string.model_speech),
    TRANSLATION(R.string.model_translation),
}

/**
 * Every model file the app uses, pinned by size and SHA-256. Changing a row here is
 * changing the model; bump [app.baybook.data.speech.SpeechRequest.ENGINE_VERSION]
 * with any change to the speech files so stale audio is not served.
 */
enum class ModelFile(
    val fileName: String,
    val repo: String,
    val bytes: Long,
    val sha256: String,
    val pack: ModelPack,
    /** Where it sits in the repo, which may be a folder; it is stored as [fileName]. */
    val repoPath: String = fileName,
    /** A commit, so a re-upload upstream cannot change what the checksum was taken of. */
    val revision: String = "main",
) {
    // ZONOS3-Mini: the backbone and its codec. The voices come as ready speaker
    // embeddings, so the speaker encoder is not needed.
    BACKBONE(
        "backbone-ptq.gguf", ZONOS3_REPO, 663_150_624,
        "66fceb6d73a8c30bde80249e4112bb308380ab7f3384fa11c8e4048115e4ceec", ModelPack.SPEECH,
        repoPath = "gguf/backbone-ptq.gguf", revision = ZONOS3_REVISION,
    ),
    CODEC(
        "zac-keep2.gguf", ZONOS3_REPO, 452_325_440,
        "834e5b70b88294afc3c702a478487e0664dcc6b574c16fc6167d72444aabeafd", ModelPack.SPEECH,
        repoPath = "gguf/zac-keep2.gguf", revision = ZONOS3_REVISION,
    ),
    TRANSLATOR(
        "Hy-MT3-1.8B-Q4_K_M.gguf", "tencent/Hy-MT3-1.8B-GGUF", 1_348_432_160,
        "bae6e591103654ff43ef0de7d1492f6e6df1f955505f6bb2cc52e86fc399a942", ModelPack.TRANSLATION,
    );

    fun url(host: String) = "https://$host/$repo/resolve/$revision/$repoPath"
}

private const val ZONOS3_REPO = "Zyphra/ZONOS3-Mini"
private const val ZONOS3_REVISION = "8843977b1f3340c2bd8d7082692809ad5189e33c"

sealed interface PackState {
    data object Missing : PackState
    data class Downloading(val fraction: Float) : PackState
    data object Verifying : PackState
    data object Ready : PackState
    data object Failed : PackState
}

/**
 * Where the models live and how they get there.
 *
 * The app-specific external directory: removed with the app, writable by the system
 * download manager, and reachable by `adb push` during development. Downloads go
 * through [DownloadManager] — Wi-Fi only, resumed across restarts, with the system's own
 * progress notification — because two gigabytes is not something to fetch from a
 * coroutine that dies with the screen.
 */
@Singleton
class ModelStore @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    private val dir: File = context.getExternalFilesDir("models") ?: File(context.filesDir, "models")

    /**
     * Also looked in: app-private storage. Nothing downloads there — the download manager
     * cannot write to it — but `adb shell run-as` can, which is how a development build
     * gets its models without a 2 GB download. Shared storage refuses files placed by adb.
     */
    private val sideloaded = File(context.filesDir, "models")
    private val downloads = context.getSystemService(DownloadManager::class.java)
    private val prefs = context.getSharedPreferences("model_downloads", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var tracker: Job? = null

    /** Packs whose last download failed for good; cleared when they become ready. */
    private val failures = mutableSetOf<ModelPack>()

    private val _state = MutableStateFlow(ModelPack.entries.associateWith { packState(it) })
    val state: StateFlow<Map<ModelPack, PackState>> = _state.asStateFlow()

    init {
        // A download started before the app was last closed is still running in the system.
        if (ModelFile.entries.any { prefs.contains(it.name) }) track()
    }

    /**
     * The file, if it is fully present and readable. Verified once when it arrived, by
     * size thereafter. Readable, because a file the app may not open is as good as none,
     * and saying "not downloaded" beats a voice that fails without a reason.
     */
    fun path(file: ModelFile): File? = sequenceOf(File(dir, file.fileName), File(sideloaded, file.fileName))
        .firstOrNull { it.length() == file.bytes && it.canRead() }


    fun bytes(pack: ModelPack): Long = ModelFile.entries.filter { it.pack == pack }.sumOf { it.bytes }

    fun download(packs: Collection<ModelPack> = ModelPack.entries) {
        dir.mkdirs()
        failures -= packs.toSet()
        ModelFile.entries
            .filter { it.pack in packs && path(it) == null && !prefs.contains(it.name) }
            .forEach { enqueue(it, PRIMARY_HOST) }
        refresh()
        track()
    }

    private fun enqueue(file: ModelFile, host: String) {
        val part = File(dir, file.fileName + PART)
        clearParts(file)
        val request = DownloadManager.Request(file.url(host).toUri())
            .setTitle("Baybook · ${context.getString(file.pack.label)}")
            .setDestinationUri(Uri.fromFile(part))
            .setAllowedOverMetered(false)
            .setAllowedOverRoaming(false)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
        val id = downloads.enqueue(request)
        prefs.edit { putString(file.name, "$id|$host") }
    }

    /** Polls the download manager while anything is in flight; it has no callback for progress. */
    private fun track() {
        if (tracker?.isActive == true) return
        tracker = scope.launch {
            while (ModelFile.entries.any { prefs.contains(it.name) }) {
                ModelFile.entries.forEach { file -> poll(file) }
                refresh()
                delay(1_000)
            }
            refresh()
        }
    }

    private fun poll(file: ModelFile) {
        val entry = prefs.getString(file.name, null) ?: return
        val id = entry.substringBefore('|').toLong()
        val host = entry.substringAfter('|')
        val cursor = downloads.query(DownloadManager.Query().setFilterById(id)) ?: return
        // Where it actually landed: not always the name asked for (see clearParts).
        var landed: File? = null
        val status = cursor.use {
            if (!it.moveToFirst()) return@use DownloadManager.STATUS_FAILED
            landed = it.getString(it.getColumnIndexOrThrow(DownloadManager.COLUMN_LOCAL_URI))
                ?.toUri()?.path?.let(::File)
            it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
        }
        when (status) {
            DownloadManager.STATUS_SUCCESSFUL -> {
                prefs.edit { remove(file.name) }
                _state.value = _state.value + (file.pack to PackState.Verifying)
                if (!finish(file, landed ?: File(dir, file.fileName + PART))) failed(file)
            }
            DownloadManager.STATUS_FAILED -> {
                downloads.remove(id)
                prefs.edit { remove(file.name) }
                // Hugging Face is not reachable everywhere; its mirror usually is.
                if (host == PRIMARY_HOST) enqueue(file, MIRROR_HOST) else failed(file)
            }
        }
    }

    /** Size and SHA-256 before the file gets its real name: a truncated model loads and then crashes. */
    private fun finish(file: ModelFile, part: File): Boolean {
        if (part.length() != file.bytes) return false
        val digest = MessageDigest.getInstance("SHA-256")
        part.inputStream().buffered(1 shl 20).use { input ->
            val buffer = ByteArray(1 shl 20)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        val hex = digest.digest().joinToString("") { "%02x".format(it) }
        if (hex != file.sha256) {
            Log.w(TAG, "${file.fileName}: checksum mismatch")
            part.delete()
            return false
        }
        return part.renameTo(File(dir, file.fileName)).also { clearParts(file) }
    }

    private fun failed(file: ModelFile) {
        clearParts(file)
        failures += file.pack
    }

    /**
     * Every partial copy of [file], not just the one we named: when its destination
     * already exists, the download manager writes to "name-1.part" instead, and a
     * stray copy of a model is hundreds of megabytes nobody can see.
     */
    private fun clearParts(file: ModelFile) {
        dir.listFiles { f -> f.name.startsWith(file.fileName) && f.name.endsWith(PART) }
            ?.forEach { it.delete() }
    }

    fun refresh() {
        _state.value = ModelPack.entries.associateWith { packState(it) }
    }

    private fun packState(pack: ModelPack): PackState {
        val files = ModelFile.entries.filter { it.pack == pack }
        if (files.all { path(it) != null }) return PackState.Ready.also { failures -= pack }
        val active = files.filter { prefs.contains(it.name) }
        if (active.isEmpty()) return if (pack in failures) PackState.Failed else PackState.Missing
        // Progress in bytes across the pack, counting finished files as whole.
        var done = 0L
        files.forEach { file ->
            done += when {
                path(file) != null -> file.bytes
                else -> downloadedBytes(file)
            }
        }
        return PackState.Downloading((done.toFloat() / files.sumOf { it.bytes }).coerceIn(0f, 1f))
    }

    private fun downloadedBytes(file: ModelFile): Long {
        val id = prefs.getString(file.name, null)?.substringBefore('|')?.toLongOrNull() ?: return 0
        val cursor = downloads.query(DownloadManager.Query().setFilterById(id)) ?: return 0
        return cursor.use {
            if (!it.moveToFirst()) 0
            else it.getLong(it.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
        }
    }

    private companion object {
        const val TAG = "ModelStore"
        const val PART = ".part"
        const val PRIMARY_HOST = "huggingface.co"
        const val MIRROR_HOST = "hf-mirror.com"
    }
}
