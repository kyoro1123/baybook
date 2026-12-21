package app.baybook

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
import app.baybook.data.speech.SpeechRequest
import app.baybook.data.speech.SpeechSynthesizer
import app.baybook.data.speech.SpeechTimeline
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
        mediaSession = MediaSession.Builder(this, ChapterClock(player))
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
 * What the system's own controls offer — the island, the lock screen, the notification,
 * headphones: play and pause, the previous and next paragraph, and the chapter's
 * progress (see [ChapterClock]). The ten-second skips are left out: a paragraph is the
 * unit everything else moves by, and half a sentence is not a place.
 * The app's own controller keeps every command.
 */
@UnstableApi
private object SystemControls : MediaSession.Callback {
    override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
        if (!session.isMediaNotificationController(controller)) {
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session).build()
        }
        val commands = MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS.buildUpon()
            .removeAll(Player.COMMAND_SEEK_BACK, Player.COMMAND_SEEK_FORWARD)
            .build()
        return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
            .setAvailablePlayerCommands(commands)
            .build()
    }
}

/**
 * The player as the system's controls see it: the chapter as one stretch of time rather
 * than a playlist of paragraphs whose lengths nobody knows yet (which showed as 00:00 and
 * a bar that never moved). Position and duration come from [SpeechTimeline]'s estimate;
 * a drag on the bar goes to the paragraph under it, from its start; previous and next
 * are always the neighbouring paragraph, never "back to the start of this one" as a
 * music player does after three seconds.
 *
 * The reader's own controller sees the same player but only ever asks for item
 * indices, so nothing in the app depends on this clock.
 */
@UnstableApi
private class ChapterClock(player: Player) : ForwardingPlayer(player) {

    private var timeline = SpeechTimeline(emptyList())
    private var timelineKey: Any? = null

    /** Rebuilt only when the playlist itself changes: a chapter is hundreds of items. */
    private fun timeline(): SpeechTimeline {
        val count = wrappedPlayer.mediaItemCount
        val key = if (count == 0) null else Triple(count, wrappedPlayer.getMediaItemAt(0).mediaId, wrappedPlayer.getMediaItemAt(count - 1).mediaId)
        if (key != timelineKey) {
            timelineKey = key
            timeline = SpeechTimeline.of(
                (0 until count).map { i ->
                    val uri = wrappedPlayer.getMediaItemAt(i).localConfiguration?.uri?.toString()
                    uri?.let(SpeechRequest::fromUri)?.text.orEmpty()
                }
            )
        }
        return timeline
    }

    private val active get() = wrappedPlayer.mediaItemCount > 0

    override fun getDuration(): Long = if (active) timeline().durationMs else super.getDuration()
    override fun getContentDuration(): Long = duration

    override fun getCurrentPosition(): Long =
        if (active) timeline().position(wrappedPlayer.currentMediaItemIndex, wrappedPlayer.currentPosition)
        else super.getCurrentPosition()
    override fun getContentPosition(): Long = currentPosition

    // What is buffered beyond this paragraph is not on this clock; say the position, so
    // no bar draws a buffered stretch behind the playhead.
    override fun getBufferedPosition(): Long = if (active) currentPosition else super.getBufferedPosition()
    override fun getContentBufferedPosition(): Long = bufferedPosition
    override fun getTotalBufferedDuration(): Long = if (active) 0 else super.getTotalBufferedDuration()

    // A paragraph still being spoken cannot seek inside itself, but the chapter can:
    // every seek lands on a paragraph's start.
    override fun isCurrentMediaItemSeekable(): Boolean = active || super.isCurrentMediaItemSeekable()

    override fun getAvailableCommands(): Player.Commands {
        val base = super.getAvailableCommands()
        return if (active) base.buildUpon().add(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM).build() else base
    }

    override fun isCommandAvailable(command: Int): Boolean =
        (active && command == Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM) || super.isCommandAvailable(command)

    override fun seekTo(positionMs: Long) {
        if (!active) return super.seekTo(positionMs)
        wrappedPlayer.seekTo(timeline().chunkAt(positionMs), 0L)
    }

    override fun seekToPrevious() {
        if (!active) return super.seekToPrevious()
        wrappedPlayer.seekTo((wrappedPlayer.currentMediaItemIndex - 1).coerceAtLeast(0), 0L)
    }

    override fun seekToNext() {
        if (active && wrappedPlayer.hasNextMediaItem()) wrappedPlayer.seekToNextMediaItem()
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
