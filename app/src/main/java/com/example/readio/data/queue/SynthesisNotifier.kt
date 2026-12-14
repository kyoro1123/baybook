package com.example.readio.data.queue

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.readio.R
import com.example.readio.domain.error.ErrorCode
import com.example.readio.ui.error.describe
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The only thing the queue says out loud.
 *
 * There is no ongoing "synthesising…" notification: the work happens on another
 * machine over hours, and a permanent notification for it would be noise. One line
 * when a chapter becomes listenable, one line when it cannot.
 */
@Singleton
class SynthesisNotifier @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {

    fun chapterReady(chapterId: String, bookTitle: String, chapterTitle: String) {
        notify(
            id = chapterId.hashCode(),
            title = chapterTitle.ifBlank { "章节已就绪" },
            body = if (bookTitle.isBlank()) "可以离线收听了" else "《$bookTitle》· 可以离线收听了",
        )
    }

    fun chapterFailed(chapterId: String, bookTitle: String, chapterTitle: String, code: ErrorCode) {
        notify(
            id = chapterId.hashCode(),
            title = chapterTitle.ifBlank { "合成失败" },
            body = code.describe(),
        )
    }

    private fun notify(id: Int, title: String, body: String) {
        if (!permitted()) return
        ensureChannel()
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_readio)
            .setContentTitle(title)
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .build()
        // Checked above, but the reader can revoke it between the check and this line.
        try {
            NotificationManagerCompat.from(context).notify(id, notification)
        } catch (_: SecurityException) {
        }
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL) != null) return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "章节缓存", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "章节合成完成或失败时通知"
            }
        )
    }

    /** Silence is the right outcome when the reader has declined notifications. */
    private fun permitted(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    private companion object {
        const val CHANNEL = "synthesis"
    }
}
