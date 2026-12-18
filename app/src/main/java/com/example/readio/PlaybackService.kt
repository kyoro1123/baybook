package com.example.readio

import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaNotification
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.collect.ImmutableList

@UnstableApi
class PlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        // Speech, under the system's audio focus: a phone call or another app starting
        // to play pauses the reading, and pulling the headphones out stops it rather
        // than carrying on out of the speaker.
        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            .build()
        // Come back to the app that is already open, rather than starting a second
        // copy of it. Without this the notification launched a fresh MainActivity: the
        // new one began at the shelf while the old one stayed alive underneath, still
        // holding the reader and still driving the audio. Opening the book from the new
        // copy then built a second reader with its own controller, which had never been
        // told anything was playing — hence a play button over audio that would not
        // stop. Returning through the task switcher was fine precisely because it
        // resumed the existing task instead of delivering an intent.
        val activityIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        setMediaNotificationProvider(ThrottledNotificationProvider(DefaultMediaNotificationProvider(this)))
        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(activityIntent)
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = mediaSession

    // Stop the service when user swipes away the app and nothing is playing.
    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        mediaSession?.run { player.release(); release() }
        mediaSession = null
        super.onDestroy()
    }
}

// Debounces Media3 notification posts to avoid Android's rate-limiter (Shedding warnings).
// Each addMediaItem / timeline change fires EVENT_TIMELINE_CHANGED and triggers a notification
// post; batching the initial items helps, but this wrapper is a safety net for edge cases.
@UnstableApi
private class ThrottledNotificationProvider(
    private val delegate: DefaultMediaNotificationProvider,
    private val minIntervalMs: Long = 300L
) : MediaNotification.Provider {

    private val handler = Handler(Looper.getMainLooper())
    private var lastPostMs = 0L
    private var pending: Runnable? = null

    override fun createNotification(
        mediaSession: MediaSession,
        customLayout: ImmutableList<CommandButton>,
        actionFactory: MediaNotification.ActionFactory,
        onNotificationChangedCallback: MediaNotification.Provider.Callback
    ): MediaNotification = delegate.createNotification(
        mediaSession, customLayout, actionFactory
    ) { notification ->
        pending?.let { handler.removeCallbacks(it) }
        val delay = (lastPostMs + minIntervalMs - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
        val run = Runnable {
            lastPostMs = SystemClock.elapsedRealtime()
            onNotificationChangedCallback.onNotificationChanged(notification)
        }
        pending = run
        handler.postDelayed(run, delay)
    }

    override fun handleCustomCommand(
        session: MediaSession,
        action: String,
        extras: Bundle
    ): Boolean = delegate.handleCustomCommand(session, action, extras)
}
