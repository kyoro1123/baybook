package app.baybook

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import app.baybook.data.repository.BookRepository
import app.baybook.data.speech.SavedSpeech
import app.baybook.data.speech.SavedSpeechStore
import app.baybook.ui.bookTitle
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Keeps the phone at it while chapters are being saved with the screen off, and says so in a
 * notification that can pause it. It decides nothing: it follows [SavedSpeechStore], and goes
 * when there is nothing running there.
 */
@AndroidEntryPoint
class SavingService : Service() {
    @Inject lateinit var store: SavedSpeechStore
    @Inject lateinit var books: BookRepository

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var following = false
    private val awake by lazy {
        getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "baybook:saving")
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == PAUSE) store.pause()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.saved_speech), NotificationManager.IMPORTANCE_LOW)
        )
        startForeground(NOTIFICATION, notification(store.state.value, null))
        if (!following) {
            following = true
            awake.acquire()
            scope.launch { follow() }
        }
        return START_NOT_STICKY
    }

    private suspend fun follow() {
        var bookId: String? = null
        var title: String? = null
        store.state.collect { state ->
            val saving = state.saving
            if (saving == null || saving.paused) {
                stopSelf()
                return@collect
            }
            val current = state.current?.bookId
            if (current != null && current != bookId) {
                bookId = current
                title = books.observeBook(current).first()?.title?.let(::bookTitle)
            }
            getSystemService(NotificationManager::class.java).notify(NOTIFICATION, notification(state, title))
        }
    }

    private fun notification(state: SavedSpeech, title: String?): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE,
        )
        val pause = PendingIntent.getService(
            this, 0, Intent(this, SavingService::class.java).setAction(PAUSE), PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(getString(R.string.saving_speech_short, state.place, state.total, state.percent))
            .setProgress(state.total * 100, (state.place - 1) * 100 + state.percent, false)
            .setContentIntent(open)
            .addAction(0, getString(R.string.pause), pause)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    override fun onDestroy() {
        scope.cancel()
        if (awake.isHeld) awake.release()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "saving"
        private const val NOTIFICATION = 2
        private const val PAUSE = "app.baybook.PAUSE_SAVING"

        fun start(context: Context) = ContextCompat.startForegroundService(context, Intent(context, SavingService::class.java))
    }
}
