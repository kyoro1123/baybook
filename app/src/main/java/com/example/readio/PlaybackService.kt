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
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaNotification
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.example.readio.data.speech.SpeechSynthesizer
import com.example.readio.data.speech.speechMediaSourceFactory
import com.google.common.collect.ImmutableList
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Where the voice lives: the player, its media session, and — through the synthesizer
 * behind its data source — the model that makes the sound. Running all of it here, in
 * a foreground media service, is what keeps reading going with the screen off.
 */
@UnstableApi
@AndroidEntryPoint
class PlaybackService : MediaSessionService() {

    @Inject lateinit var synthesizer: SpeechSynthesizer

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
            // Each sentence is a playlist item whose audio is made when the player
            // opens it. Reading ahead is therefore what drives synthesis ahead.
            .setMediaSourceFactory(speechMediaSourceFactory(synthesizer))
            .setLoadControl(
                DefaultLoadControl.Builder()
                    // Up to a minute ahead, about fifteen sentences. Starting needs only a
                    // quarter second in hand: the model streams faster than real time, so
                    // waiting for more is only waiting.
                    .setBufferDurationsMs(30_000, 60_000, 250, 1_000)
                    .build()
            )
            .build()
        // Tell the synthesizer whether anyone is waiting on silence right now: that
        // decides between streaming a sentence (first sound sooner) and making it whole
        // (faster overall). Buffering counts even while paused: a jump made while paused
        // is followed by play a moment later, and a long sentence begun whole then kept
        // the reader waiting fifteen seconds for it.
        player.addListener(object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                synthesizer.listenerWaiting = player.playbackState == Player.STATE_BUFFERING
            }
        })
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
        mediaSession = MediaSession.Builder(this, JumpAware(player, synthesizer))
            .setCallback(SystemControls)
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

/**
 * Tells the synthesizer that someone is about to wait, the moment a jump is asked for —
 * before the player starts loading the new place, because the buffering event that
 * also says so arrives after the first sentence has already been started whole.
 */
@UnstableApi
private class JumpAware(player: Player, private val synthesizer: SpeechSynthesizer) : ForwardingPlayer(player) {
    override fun seekTo(mediaItemIndex: Int, positionMs: Long) {
        synthesizer.listenerWaiting = true
        super.seekTo(mediaItemIndex, positionMs)
    }
}

/**
 * What the system's own controls offer — the island, the lock screen, the notification,
 * headphones: play and pause, nothing else. A playlist item is a sentence a few seconds
 * long, so a progress bar or a skip there moves through one sentence, which nobody can
 * aim with; moving through the book is the reader's job, on its own screen.
 * The app's own controller keeps every command.
 */
@UnstableApi
private object SystemControls : MediaSession.Callback {
    override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
        if (!session.isMediaNotificationController(controller)) {
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session).build()
        }
        val commands = MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS.buildUpon()
            .removeAll(
                Player.COMMAND_SEEK_TO_PREVIOUS,
                Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                Player.COMMAND_SEEK_TO_NEXT,
                Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
                Player.COMMAND_SEEK_BACK,
                Player.COMMAND_SEEK_FORWARD,
            )
            .build()
        return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
            .setAvailablePlayerCommands(commands)
            .build()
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
