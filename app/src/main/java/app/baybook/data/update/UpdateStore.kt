package app.baybook.data.update

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.os.Environment
import android.util.Log
import androidx.core.content.edit
import androidx.core.net.toUri
import app.baybook.BuildConfig
import app.baybook.data.find
import app.baybook.domain.model.Release
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton

/** A newer release than the one installed. [dismissed] keeps it off the shelf; settings still shows it. */
data class AppUpdate(val release: Release, val dismissed: Boolean, val download: UpdateDownload)

sealed interface UpdateDownload {
    data object None : UpdateDownload
    data class Running(val fraction: Float) : UpdateDownload
    data object Ready : UpdateDownload
    data object Failed : UpdateDownload
}

/**
 * Tells an installed app that a new [Release] is out, and fetches it. No server and no
 * background work: opening the app asks GitHub at most once a day, sending nothing about
 * the reader, and stays quiet when it cannot be reached.
 *
 * The package goes to the phone's own Download folder, by the system's download manager,
 * so a reader who will not let Baybook install apps can open it from there. The system
 * checks its signature either way, and installing over the old version keeps everything.
 */
@Singleton
class UpdateStore @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    private val downloads = context.getSystemService(DownloadManager::class.java)
    private val prefs = context.getSharedPreferences("update", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var tracker: Job? = null

    private val _state = MutableStateFlow<AppUpdate?>(null)
    val state: StateFlow<AppUpdate?> = _state.asStateFlow()

    /** Shows what is already known, then asks GitHub if the last answer is a day old. */
    fun check() {
        scope.launch {
            track()
            if (System.currentTimeMillis() - prefs.getLong(CHECKED_AT, 0) < DAY_MS) return@launch
            val tag = latestTag() ?: return@launch
            val known = prefs.getString(TAG, null)
            prefs.edit {
                putLong(CHECKED_AT, System.currentTimeMillis())
                putString(TAG, tag)
                // A package fetched earlier is of the older release.
                if (tag != known) remove(DOWNLOAD)
            }
            refresh()
        }
    }

    /** Off the shelf until the next release. */
    fun dismiss() {
        prefs.edit { putString(DISMISSED, _state.value?.release.toString()) }
        refresh()
    }

    fun download() {
        val tag = prefs.getString(TAG, null) ?: return
        val request = DownloadManager.Request("$RELEASES/download/$tag/$ASSET".toUri())
            .setTitle("Baybook ${tag.removePrefix("v")}")
            .setMimeType(APK_TYPE)
            .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "Baybook-${tag.removePrefix("v")}.apk")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
        prefs.edit { putLong(DOWNLOAD, downloads.enqueue(request)) }
        track()
    }

    /** Hands the package to the system's installer, which asks for the permission itself. */
    fun install() {
        val uri = downloads.getUriForDownloadedFile(prefs.getLong(DOWNLOAD, 0)) ?: return refresh()
        open(Intent(Intent.ACTION_VIEW).setDataAndType(uri, APK_TYPE).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    }

    fun openFolder() = open(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS))

    private fun open(intent: Intent) {
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { Log.w("UpdateStore", "nothing opens ${intent.action}", it) }
    }

    /** Follows a download under way; the download manager has no callback for progress. */
    private fun track() {
        refresh()
        if (tracker?.isActive == true) return
        tracker = scope.launch {
            while (_state.value?.download is UpdateDownload.Running) {
                delay(1_000)
                refresh()
            }
        }
    }

    private fun refresh() {
        val latest = prefs.getString(TAG, null)?.let(Release::of)
        val installed = Release.of(BuildConfig.VERSION_NAME)
        _state.value = if (latest == null || installed == null || latest <= installed) null else {
            AppUpdate(latest, prefs.getString(DISMISSED, null) == latest.toString(), downloadState())
        }
    }

    private fun downloadState(): UpdateDownload {
        if (!prefs.contains(DOWNLOAD)) return UpdateDownload.None
        val id = prefs.getLong(DOWNLOAD, 0)
        val download = downloads.find(id) ?: return UpdateDownload.None
        return when (download.status) {
            DownloadManager.STATUS_FAILED -> UpdateDownload.Failed
            // The folder is the reader's: the package may have been deleted from it since.
            DownloadManager.STATUS_SUCCESSFUL ->
                if (runCatching { downloads.openDownloadedFile(id).close() }.isSuccess) UpdateDownload.Ready
                else UpdateDownload.None
            // The size is -1 until the server has said it.
            else -> UpdateDownload.Running(
                if (download.total > 0) (download.bytes.toFloat() / download.total).coerceIn(0f, 1f) else 0f
            )
        }
    }

    /**
     * The newest release's tag, read from where GitHub's "latest" page points. One small
     * answer, without the API's hourly limit, which a whole network shares.
     */
    private fun latestTag(): String? = try {
        val connection = (URL("$RELEASES/latest").openConnection() as HttpURLConnection).apply {
            requestMethod = "HEAD"
            instanceFollowRedirects = false
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
        }
        try {
            connection.getHeaderField("Location")?.substringAfter("/releases/tag/", "")?.takeIf { Release.of(it) != null }
        } finally {
            connection.disconnect()
        }
    } catch (_: IOException) {
        null
    }

    private companion object {
        const val RELEASES = "https://github.com/kyoro1123/baybook/releases"

        /** What the release workflow uploads; renaming it there strands every older version. */
        const val ASSET = "app-release.apk"
        const val APK_TYPE = "application/vnd.android.package-archive"
        const val DAY_MS = 24 * 60 * 60 * 1000L
        const val TIMEOUT_MS = 10_000

        const val TAG = "tag"
        const val CHECKED_AT = "checked_at"
        const val DISMISSED = "dismissed"
        const val DOWNLOAD = "download"
    }
}
