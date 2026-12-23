package app.baybook.data.model

import android.content.Context
import android.net.ConnectivityManager
import androidx.annotation.StringRes
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import app.baybook.R
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.io.File
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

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
        modelScopeRepo = "Tencent-Hunyuan/Hy-MT3-1.8B-GGUF",
    );
}

/**
 * Where a model can come from. The same bytes everywhere — checked in 2026-12: same size
 * and SHA-256 on all three — and checked again on arrival, so any of them is as good as
 * another and the fastest one wins.
 *
 * Hugging Face is mostly unreachable from China; ModelScope is its Chinese counterpart,
 * with a CDN inside the country, and carries both makers' own uploads; hf-mirror is a
 * volunteer mirror of Hugging Face, slow on big files but sometimes the only way.
 */
enum class ModelSource {
    MODELSCOPE,
    HUGGINGFACE,
    HF_MIRROR;

    /**
     * ModelScope is read at master rather than at our pinned commit: its commits are its
     * own. The checksum is what keeps a re-upload there from changing the model.
     */
    fun url(file: ModelFile): String = when (this) {
        MODELSCOPE -> "https://modelscope.cn/models/${file.modelScopeRepo}/resolve/master/${file.repoPath}"
        HUGGINGFACE -> "https://huggingface.co/${file.repo}/resolve/${file.revision}/${file.repoPath}"
        HF_MIRROR -> "https://hf-mirror.com/${file.repo}/resolve/${file.revision}/${file.repoPath}"
    }
}

private const val ZONOS3_REPO = "Zyphra/ZONOS3-Mini"
private const val ZONOS3_REVISION = "8843977b1f3340c2bd8d7082692809ad5189e33c"

/** Sizes are of the whole pack: [Downloading.done] bytes are on the phone already. */
sealed interface PackState {
    data object Missing : PackState
    data class Downloading(val done: Long) : PackState

    /** Offline, or every source just failed: it goes on by itself. */
    data class Waiting(val done: Long) : PackState
    data class Paused(val done: Long) : PackState
    data object Verifying : PackState
    data object Ready : PackState

    /** Given up until the reader says otherwise; what has arrived is kept. */
    data object Failed : PackState
    data class NoSpace(val needed: Long) : PackState
}

/**
 * Where the models live, and what state each pack is in.
 *
 * The app-specific external directory: removed with the app, and reachable by `adb push`
 * during development. A pack is downloaded by [ModelDownloadWorker], as unique work under
 * the pack's name. Nothing is recorded here: the state is what WorkManager says about
 * that work, and what is on disk — so there is no second account of it to fall out of
 * step when the app is killed. Mobile data is allowed: the sizes are shown before the
 * reader taps download, and the choice is theirs.
 */
@Singleton
class ModelStore @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    private val dir: File = context.getExternalFilesDir("models") ?: File(context.filesDir, "models")

    /**
     * Also looked in: app-private storage. Nothing downloads there, but `adb shell run-as`
     * can write to it, which is how a development build gets its models without a 2 GB
     * download. Shared storage refuses files placed by adb.
     */
    private val sideloaded = File(context.filesDir, "models")
    private val work = WorkManager.getInstance(context)

    /** Read afresh whenever a screen starts watching, so files that came or went are noticed. */
    val state: StateFlow<Map<ModelPack, PackState>> =
        combine(ModelPack.entries.map { pack ->
            work.getWorkInfosForUniqueWorkFlow(pack.name).map { pack to packState(pack, it.lastOrNull()) }
        }) { it.toMap() }
            .stateIn(
                CoroutineScope(SupervisorJob() + Dispatchers.IO),
                SharingStarted.WhileSubscribed(5_000),
                ModelPack.entries.associateWith { packState(it, null) },
            )

    /**
     * The file, if it is fully present and readable. Verified once when it arrived, by
     * size thereafter. Readable, because a file the app may not open is as good as none,
     * and saying "not downloaded" beats a voice that fails without a reason.
     */
    fun path(file: ModelFile): File? = sequenceOf(target(file), File(sideloaded, file.fileName))
        .firstOrNull { it.length() == file.bytes && it.canRead() }

    /** Where a download of [file] ends up. */
    fun target(file: ModelFile): File = File(dir, file.fileName)

    fun files(pack: ModelPack): List<ModelFile> = ModelFile.entries.filter { it.pack == pack }

    fun bytes(pack: ModelPack): Long = files(pack).sumOf { it.bytes }

    /** How much of [pack] has arrived, unfinished files included. */
    fun bytesDone(pack: ModelPack): Long =
        files(pack).sumOf { if (path(it) != null) it.bytes else partOf(target(it)).length() }

    /** Starts, or goes on from where it was paused or gave up. */
    fun download(pack: ModelPack) {
        val request = OneTimeWorkRequestBuilder<ModelDownloadWorker>()
            .setInputData(workDataOf(ModelDownloadWorker.PACK to pack.name))
            .setConstraints(Constraints(requiredNetworkType = NetworkType.CONNECTED))
            .setBackoffCriteria(BackoffPolicy.LINEAR, 10, TimeUnit.SECONDS)
            .build()
        work.enqueueUniqueWork(pack.name, ExistingWorkPolicy.KEEP, request)
    }

    /** Stops the work and keeps the bytes: [download] carries on from them. */
    fun pause(pack: ModelPack) {
        work.cancelUniqueWork(pack.name)
    }

    private fun packState(pack: ModelPack, info: WorkInfo?): PackState {
        if (files(pack).all { path(it) != null }) return PackState.Ready
        val done = bytesDone(pack)
        return when (info?.state) {
            WorkInfo.State.RUNNING ->
                if (info.progress.getBoolean(ModelDownloadWorker.VERIFYING, false)) PackState.Verifying
                else PackState.Downloading(done)
            // Queued for a moment before every start; only worth a word when it will last.
            WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED ->
                if (info.runAttemptCount > 0 || !online()) PackState.Waiting(done) else PackState.Downloading(done)
            WorkInfo.State.FAILED ->
                if (info.outputData.getBoolean(ModelDownloadWorker.NO_SPACE, false)) PackState.NoSpace(bytes(pack) - done)
                else PackState.Failed
            else -> if (done > 0) PackState.Paused(done) else PackState.Missing
        }
    }

    private fun online() = context.getSystemService(ConnectivityManager::class.java).activeNetwork != null
}
