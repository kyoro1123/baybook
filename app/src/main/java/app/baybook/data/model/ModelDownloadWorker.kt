package app.baybook.data.model

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import app.baybook.MainActivity
import app.baybook.R
import app.baybook.domain.model.megabytes
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException

/**
 * Downloads one [ModelPack], with a notification, for as long as it takes.
 *
 * WorkManager owns everything around the transfer: it waits for a network, survives the
 * app being closed or killed, and runs this again after a failure. Each run only has to
 * go on from the bytes already on disk ([ModelDownloader]).
 */
class ModelDownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Dependencies {
        fun models(): ModelStore
    }

    private val models = EntryPointAccessors.fromApplication(context, Dependencies::class.java).models()
    private val pack = ModelPack.valueOf(inputData.getString(PACK)!!)
    private val downloader = ModelDownloader(log = { Log.w(TAG, it) })
    private val notifications = context.getSystemService(NotificationManager::class.java)

    override suspend fun doWork(): Result {
        try {
            setForeground(getForegroundInfo())
        } catch (e: IllegalStateException) {
            // Started again from the background, where Android allows no foreground service.
            // Work without one is stopped after ten minutes and rescheduled: slower, same end.
            Log.i(TAG, "no foreground service: $e")
        }
        // Paused and resumed at once, the previous run may still be letting go of the file.
        return writing.getValue(pack).withLock { download() }
    }

    private suspend fun download(): Result {
        val before = models.bytesDone(pack)
        return try {
            val missing = models.files(pack).filter { models.path(it) == null }
            if (missing.isNotEmpty()) {
                val sources = downloader.fastestFirst(ModelSource.entries) { it.url(missing.first()) }
                Log.i(TAG, "$pack, sources fastest first: $sources")
                missing.forEach { file ->
                    downloader.fetch(sources.map { it.url(file) }, models.target(file), file.bytes, file.sha256, ::report)
                }
            }
            Result.success()
        } catch (_: NoSpaceException) {
            Result.failure(workDataOf(NO_SPACE to true))
        } catch (_: IOException) {
            // Every source failed. As long as bytes keep arriving it is worth going on.
            if (models.bytesDone(pack) > before || runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.failure()
        }
    }

    private suspend fun report(verifying: Boolean) {
        // The byte count is there to make each report differ, or watchers are not told.
        setProgress(workDataOf(VERIFYING to verifying, DONE to models.bytesDone(pack)))
        notifications.notify(notificationId, notification())
    }

    override suspend fun getForegroundInfo(): ForegroundInfo {
        notifications.createNotificationChannel(
            NotificationChannel(
                CHANNEL,
                applicationContext.getString(R.string.download_channel),
                NotificationManager.IMPORTANCE_LOW,
            )
        )
        return ForegroundInfo(notificationId, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    }

    private val notificationId get() = NOTIFICATION_ID + pack.ordinal

    private fun notification(): Notification {
        val context = applicationContext
        val done = models.bytesDone(pack).megabytes.toInt()
        val total = models.bytes(pack).megabytes.toInt()
        val open = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(context.getString(pack.label))
            .setContentText(context.getString(R.string.model_downloading, done, total))
            .setProgress(total, done, false)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(PendingIntent.getActivity(context, 0, open, PendingIntent.FLAG_IMMUTABLE))
            .addAction(0, context.getString(R.string.pause), WorkManager.getInstance(context).createCancelPendingIntent(id))
            .build()
    }

    companion object {
        const val PACK = "pack"
        const val VERIFYING = "verifying"
        const val NO_SPACE = "no_space"
        private const val DONE = "done"
        private const val TAG = "ModelDownload"
        private const val CHANNEL = "downloads"
        private const val NOTIFICATION_ID = 100
        private const val MAX_ATTEMPTS = 5
        private val writing = ModelPack.entries.associateWith { Mutex() }
    }
}
