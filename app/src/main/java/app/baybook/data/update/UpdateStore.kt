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
import app.baybook.data.model.DownloadState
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

/**
 * The newest release, when it is newer than the one installed. [onShelf] while the library
 * should say so: not for small fixes, nor once waved away; settings shows every one.
 * [download] is Ready while its package is in the Download folder.
 */
data class AppUpdate(val release: Release, val onShelf: Boolean, val download: DownloadState)

/**
 * Tells an installed app that a new [Release] is out, and fetches it. No server and no
 * background work: opening the app asks GitHub at most once a day, sending nothing about
 * the reader, and stays quiet when it cannot be reached.
 *
 * The package goes to the phone's own Download folder, by the system's download manager,
 * and that is where this ends: the reader opens it there when it suits them. Nothing
 * offers to install by itself, which could come up in the middle of a book. Installing
 * over the old version keeps everything.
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

    /**
     * Shows what is already known, then asks GitHub if the last answer is a day old. A new
     * answer is only written down, and shown the next time round: a notice turning up under
     * the reader's finger would push the books they are looking at down the page.
     */
    fun check() {
        scope.launch {
            track()
            if (System.currentTimeMillis() - prefs.getLong(CHECKED_AT, 0) < DAY_MS) return@launch
            val tag = latestTag() ?: return@launch
            val known = prefs.getString(TAG, null)
            // A package fetched earlier is of an older release.
            if (tag != known) discardPackage()
            prefs.edit {
                putLong(CHECKED_AT, System.currentTimeMillis())
                putString(TAG, tag)
            }
        }
    }

    /** Off the shelf until the next release worth announcing. */
    fun dismiss() {
        val release = _state.value?.release ?: return
        prefs.edit { putString(DISMISSED, release.announced.toString()) }
        refresh()
    }

    fun download() {
        val tag = prefs.getString(TAG, null) ?: return
        discardPackage()
        val request = DownloadManager.Request("$RELEASES/download/$tag/$ASSET".toUri())
            .setTitle("Baybook ${tag.removePrefix("v")}")
            .setMimeType(APK_TYPE)
            .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "Baybook-${tag.removePrefix("v")}.apk")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
        prefs.edit { putLong(DOWNLOAD, downloads.enqueue(request)) }
        track()
    }

    /** Only while it is coming: once here, the package is the reader's. */
    fun stop() {
        if (_state.value?.download is DownloadState.Downloading) discardPackage()
        refresh()
    }

    fun openFolder() {
        val folder = Intent(DownloadManager.ACTION_VIEW_DOWNLOADS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(folder) }.onFailure { Log.w("UpdateStore", "no app shows downloads", it) }
    }

    /** Takes the package we fetched out of the Download folder, and stops it if still coming. */
    private fun discardPackage() {
        if (!prefs.contains(DOWNLOAD)) return
        downloads.remove(prefs.getLong(DOWNLOAD, 0))
        prefs.edit { remove(DOWNLOAD) }
    }

    /** Follows a download under way; the download manager has no callback for progress. */
    private fun track() {
        refresh()
        if (tracker?.isActive == true) return
        tracker = scope.launch {
            while (_state.value?.download is DownloadState.Downloading) {
                delay(1_000)
                refresh()
            }
        }
    }

    private fun refresh() {
        val latest = prefs.getString(TAG, null)?.let(Release::of)
        val installed = Release.of(BuildConfig.VERSION_NAME)
        if (latest == null || installed == null) return
        if (latest <= installed) {
            // Installed: its package has done its work, and opened again it would only fail.
            discardPackage()
            _state.value = null
            return
        }
        _state.value = AppUpdate(
            release = latest,
            onShelf = latest.announced > installed.announced &&
                prefs.getString(DISMISSED, null) != latest.announced.toString(),
            download = downloadState(),
        )
    }

    private fun downloadState(): DownloadState {
        if (!prefs.contains(DOWNLOAD)) return DownloadState.Missing
        val id = prefs.getLong(DOWNLOAD, 0)
        val download = downloads.find(id) ?: return DownloadState.Missing
        return when (download.status) {
            DownloadManager.STATUS_FAILED -> DownloadState.Failed
            // The folder is the reader's: the package may have been deleted from it since.
            DownloadManager.STATUS_SUCCESSFUL ->
                if (runCatching { downloads.openDownloadedFile(id).close() }.isSuccess) DownloadState.Ready
                else DownloadState.Missing
            // The size is -1 until the server has said it.
            else -> DownloadState.Downloading(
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

    companion object {
        /** Where the app comes from, shown to the reader without the "https://". */
        const val HOME = "github.com/kyoro1123/baybook"
        private const val RELEASES = "https://$HOME/releases"

        /** What the release workflow uploads; renaming it there strands every older version. */
        private const val ASSET = "app-release.apk"
        private const val APK_TYPE = "application/vnd.android.package-archive"
        private const val DAY_MS = 24 * 60 * 60 * 1000L
        private const val TIMEOUT_MS = 10_000

        private const val TAG = "tag"
        private const val CHECKED_AT = "checked_at"
        private const val DISMISSED = "dismissed"
        private const val DOWNLOAD = "download"
    }
}
