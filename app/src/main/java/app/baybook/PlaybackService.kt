package app.baybook

import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaNotification
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import app.baybook.data.speech.SpeechSynthesizer
import app.baybook.data.speech.speechMediaSourceFactory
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
            // With the screen off the phone may doze whenever no sound is coming out, and
            // between chapters none is until the model has made some.
            .setWakeMode(C.WAKE_MODE_LOCAL)
            // Each chunk is a playlist item whose audio is made when the player
            // opens it. Reading ahead is therefore what drives synthesis ahead.
            .setMediaSourceFactory(speechMediaSourceFactory(synthesizer))
            .setLoadControl(
                DefaultLoadControl.Builder()
                    // Up to a minute ahead, two or three chunks. Starting needs only a
                    // quarter second in hand: the model streams faster than real time, so
                    // waiting for more is only waiting.
                    .setBufferDurationsMs(30_000, 60_000, 250, 1_000)
                    .build()
            )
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
        mediaSession = MediaSession.Builder(this, ParagraphSkips(player))
            .setCallback(SystemControls)
            .setSessionActivity(activityIntent)
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = mediaSession

    // Swiping the app away ends the service unless it is still reading aloud.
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
 * What the system's own controls offer — the island, the lock screen, the notification,
 * headphones: play and pause, and the previous and next paragraph. No progress bar: a
 * paragraph's length is not known until the model has finished it, and a chapter-long
 * bar built from estimates (tried in 2026-12) could be dragged on the island and then
 * landed somewhere other than where the finger left it. With no seek command and no
 * duration there is nothing to drag. The ten-second skips are left out too: half a
 * sentence is not a place. The app's own controller keeps every command.
 */
@UnstableApi
private object SystemControls : MediaSession.Callback {
    override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
        if (!session.isMediaNotificationController(controller)) {
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session).build()
        }
        val commands = MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS.buildUpon()
            .removeAll(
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

/**
 * Previous and next are always the neighbouring paragraph. A music player's "previous"
 * goes back to the start of the same track after three seconds; here that would read
 * the same paragraph again, which is not what the button says.
 */
@UnstableApi
private class ParagraphSkips(player: Player) : ForwardingPlayer(player) {
    override fun seekToPrevious() {
        if (wrappedPlayer.mediaItemCount == 0) return
        wrappedPlayer.seekTo((wrappedPlayer.currentMediaItemIndex - 1).coerceAtLeast(0), 0L)
    }

    override fun seekToNext() {
        if (wrappedPlayer.hasNextMediaItem()) wrappedPlayer.seekToNextMediaItem()
    }
}

/**
 * At most one notification update per [MIN_INTERVAL_MS]. Loading a chapter changes the
 * timeline once per paragraph, and each change asks for a new notification; posted as
 * fast as that, the system's rate limiter starts dropping them ("Shedding"), and the
 * one it drops may be the last, leaving the notification stale. Only the latest waits.
 */
@UnstableApi
private class ThrottledNotificationProvider(
    private val delegate: DefaultMediaNotificationProvider,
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
        val delay = (lastPostMs + MIN_INTERVAL_MS - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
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

    private companion object {
        const val MIN_INTERVAL_MS = 300L
    }
}
