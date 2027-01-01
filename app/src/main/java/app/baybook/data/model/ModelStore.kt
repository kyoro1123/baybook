package app.baybook.data.model

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.annotation.StringRes
import androidx.core.content.edit
import androidx.core.net.toUri
import app.baybook.R
import app.baybook.data.PART
import app.baybook.data.find
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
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
    val revision: String,
    /** The same files' home on ModelScope, uploaded there by the model's own makers. */
    val modelScopeRepo: String = repo,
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
        revision = "02969629feae5b30a9c084179517a5de188f8862", modelScopeRepo = "Tencent-Hunyuan/Hy-MT3-1.8B-GGUF",
    );
}

private const val ZONOS3_REPO = "Zyphra/ZONOS3-Mini"
private const val ZONOS3_REVISION = "8843977b1f3340c2bd8d7082692809ad5189e33c"

/** How a download stands: a model, or a new version of the app. */
sealed interface DownloadState {
    data object Missing : DownloadState
    data class Downloading(val fraction: Float) : DownloadState {
        override val percent: Int get() = (fraction * 100).toInt()
    }
    data object Verifying : DownloadState {
        override val percent: Int get() = 100
    }
    data object Ready : DownloadState
    data object Failed : DownloadState

    /** How far a download under way has come, or null when there is none. */
    val percent: Int? get() = null
}

/**
 * Where the models live and how they get there: the reader picks a source, the system's
 * [DownloadManager] does the rest — carrying on after a lost connection or a closed app,
 * with its own notification. A model is downloaded once, so this stays small on purpose:
 * no pausing, no retrying behind the reader's back. It arrives, or is stopped, and then
 * it is offered again, from whichever source.
 *
 * Files go to the app-specific external directory: removed with the app, writable by the
 * download manager, and reachable by `adb push` during development. Mobile data is
 * allowed: the sizes are shown before the reader taps download, and the choice is theirs.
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

    /** The system's id for each file on its way, under the [ModelFile]'s name. */
    private val inFlight = context.getSharedPreferences("downloads", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var tracker: Job? = null

    /** Packs whose last download failed; cleared when tried again. */
    private val failures: MutableSet<ModelPack> = ConcurrentHashMap.newKeySet()

    private val _state = MutableStateFlow(ModelPack.entries.associateWith { packState(it) })
    val state: StateFlow<Map<ModelPack, DownloadState>> = _state.asStateFlow()

    init {
        // A download started before the app was last closed is still running in the system.
        if (inFlight.all.isNotEmpty()) track()
    }

    /**
     * The file, if it is fully present and readable. Verified once when it arrived, by
     * size thereafter. Readable, because a file the app may not open is as good as none,
     * and saying "not downloaded" beats a voice that fails without a reason.
     */
    fun path(file: ModelFile): File? = sequenceOf(File(dir, file.fileName), File(sideloaded, file.fileName))
        .firstOrNull { it.length() == file.bytes && it.canRead() }

    fun bytes(pack: ModelPack): Long = files(pack).sumOf { it.bytes }

    /** How fast [source] sends this pack right now, in bytes per second; 0 if it does not answer. */
    suspend fun speed(pack: ModelPack, source: ModelSource): Long = measureSpeed(source.url(files(pack).first()))

    fun download(pack: ModelPack, source: ModelSource) {
        failures -= pack
        files(pack).filter { path(it) == null && !inFlight.contains(it.name) }.forEach { enqueue(it, source) }
        refresh()
        track()
    }

    /** Gives up what is on its way; a file of the pack that has already arrived stays. */
    fun stop(pack: ModelPack) {
        scope.launch {
            // Not while it is being followed: a download gone missing there is one that failed.
            tracker?.cancelAndJoin()
            files(pack).filter { inFlight.contains(it.name) }.forEach {
                downloads.remove(inFlight.getLong(it.name, 0))
                clearParts(it)
                inFlight.edit { remove(it.name) }
            }
            refresh()
            track()
        }
    }

    fun refresh() {
        _state.value = ModelPack.entries.associateWith { packState(it) }
    }

    private fun files(pack: ModelPack) = ModelFile.entries.filter { it.pack == pack }

    private fun enqueue(file: ModelFile, source: ModelSource) {
        clearParts(file)
        val request = DownloadManager.Request(source.url(file).toUri())
            .setTitle("Baybook · ${context.getString(file.pack.label)}")
            .setDestinationUri(Uri.fromFile(File(dir, file.fileName + PART)))
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
        val id = downloads.enqueue(request)
        inFlight.edit { putLong(file.name, id) }
    }

    /** Polls the download manager while anything is in flight; it has no callback for progress. */
    private fun track() {
        if (tracker?.isActive == true) return
        tracker = scope.launch {
            while (inFlight.all.isNotEmpty()) {
                ModelFile.entries.filter { inFlight.contains(it.name) }.forEach(::poll)
                refresh()
                delay(1_000)
            }
        }
    }

    private fun poll(file: ModelFile) {
        val id = inFlight.getLong(file.name, 0)
        // No row means it was cancelled from the system's own list.
        val download = downloads.find(id)
        val arrived = when (download?.status) {
            DownloadManager.STATUS_SUCCESSFUL -> {
                // Only the last file: said of an earlier one, the figure would go to 100 and back.
                if (files(file.pack).all { it == file || path(it) != null }) _state.value += file.pack to DownloadState.Verifying
                download.file != null && finish(file, download.file)
            }
            null, DownloadManager.STATUS_FAILED -> false
            else -> return
        }
        if (!arrived) {
            Log.w(TAG, "${file.fileName} did not arrive, reason ${download?.reason}")
            downloads.remove(id)
            clearParts(file)
            failures += file.pack
        }
        inFlight.edit { remove(file.name) }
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
        if (digest.digest().toHexString() != file.sha256) {
            Log.w(TAG, "${file.fileName}: checksum mismatch")
            part.delete()
            return false
        }
        return part.renameTo(File(dir, file.fileName)).also { clearParts(file) }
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

    private fun packState(pack: ModelPack): DownloadState {
        val files = files(pack)
        if (files.all { path(it) != null }) return DownloadState.Ready
        if (files.none { inFlight.contains(it.name) }) {
            return if (pack in failures) DownloadState.Failed else DownloadState.Missing
        }
        // Progress in bytes across the pack, counting finished files as whole.
        val done = files.sumOf { file ->
            if (path(file) != null) file.bytes else downloads.find(inFlight.getLong(file.name, 0))?.bytes ?: 0
        }
        return DownloadState.Downloading((done.toFloat() / bytes(pack)).coerceIn(0f, 1f))
    }

    private companion object {
        const val TAG = "ModelStore"
    }
}
