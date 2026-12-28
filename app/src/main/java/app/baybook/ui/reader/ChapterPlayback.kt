package app.baybook.ui.reader

import android.content.ComponentName
import android.content.Context
import android.util.Log
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import app.baybook.PlaybackService
import app.baybook.data.speech.SpeechRequest
import app.baybook.data.speech.cleanForTts
import app.baybook.domain.model.Chapter
import app.baybook.domain.model.VoiceSpec
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

/** What the player has to say for itself. Everything else it does, it is told to do. */
sealed interface PlaybackEvent {
    /** The player moved on to this chunk: by itself, or [skipped] there by a control. */
    data class Advanced(val chunk: Int, val skipped: Boolean) : PlaybackEvent

    data object Ended : PlaybackEvent

    /** Started or stopped by something other than this screen: a call, the lock screen. */
    data class Toggled(val playing: Boolean) : PlaybackEvent

    /** True while the voice is wanted but its audio is still being made. */
    data class Waiting(val waiting: Boolean) : PlaybackEvent

    data object Failed : PlaybackEvent
}

/**
 * A chapter as a playlist: one item per chunk, item i is chunk i.
 *
 * Each item's URI carries its chunk's text, voice and language; the playback
 * service's data source turns that into sound when the player reaches for it, so the
 * whole chapter is "loaded" at once without a byte of audio existing yet. A jump is a
 * seek to an item, the current chunk is the current item, the end of the playlist
 * is the end of the chapter. Nothing here knows the audio is made on the spot.
 */
class ChapterPlayback private constructor(
    private val player: MediaController,
    private val emit: (PlaybackEvent) -> Unit,
) {
    private var retried = false

    private val listener = object : Player.Listener {
        override fun onMediaItemTransition(item: MediaItem?, reason: Int) {
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) return
            retried = false
            emit(PlaybackEvent.Advanced(player.currentMediaItemIndex, skipped = reason != Player.MEDIA_ITEM_TRANSITION_REASON_AUTO))
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) return
            emit(PlaybackEvent.Toggled(playWhenReady))
        }

        override fun onPlaybackStateChanged(state: Int) {
            emit(PlaybackEvent.Waiting(state == Player.STATE_BUFFERING))
            if (state == Player.STATE_ENDED && player.mediaItemCount > 0) emit(PlaybackEvent.Ended)
        }

        override fun onPlayerError(error: PlaybackException) {
            Log.w(TAG, "player error ${error.errorCodeName}", error)
            // One quiet retry from where it stopped: a chunk cancelled at the wrong
            // moment, or the model reloading after a long pause, deserves another go
            // before the reader hears about it.
            if (!retried && player.mediaItemCount > 0) {
                retried = true
                player.prepare()
                return
            }
            emit(PlaybackEvent.Failed)
        }
    }

    init {
        player.addListener(listener)
    }

    fun play() {
        if (player.playbackState == Player.STATE_IDLE) player.prepare()
        // Heard to the end of the book: nothing to go on with, so the last paragraph again.
        if (player.playbackState == Player.STATE_ENDED) player.seekTo(player.currentMediaItemIndex, 0L)
        player.play()
    }

    fun pause() = player.pause()

    fun setSpeed(rate: Float) = player.setPlaybackSpeed(rate)

    fun stop() {
        player.stop()
        player.clearMediaItems()
    }

    fun release() {
        player.removeListener(listener)
        player.release()
    }

    fun seekToChunk(chunk: Int) {
        if (player.mediaItemCount == 0) return
        player.seekTo(chunk.coerceIn(0, player.mediaItemCount - 1), 0L)
    }

    /**
     * The whole chapter, positioned at chunk [from]. Unless [play], nothing is prepared
     * until the play button is pressed: a prepared player reads ahead, and that ran the
     * model flat out for a minute of speech for someone who only wanted to read.
     */
    fun load(chapter: Chapter, voice: VoiceSpec, from: Int, play: Boolean, metadata: MediaMetadata) {
        retried = false
        val texts = List(chapter.grouping.chunkCount, chapter.grouping::chunkText)
        val items = texts.mapIndexed { index, text ->
            // A chunk's text keeps the line break after its last paragraph, so a chunk
            // opens a paragraph when the one before it ended with one (or it is the first).
            val opens = index == 0 || texts[index - 1].endsWith('\n')
            val request = SpeechRequest(cleanForTts(text), voice.speaker, voice.language, opens)
            MediaItem.Builder()
                .setMediaId("${chapter.id}#$index")
                .setUri(request.toUri())
                .setMediaMetadata(metadata)
                .build()
        }
        player.playWhenReady = play
        if (!play) player.stop()
        player.setMediaItems(items, from.coerceIn(0, (items.size - 1).coerceAtLeast(0)), 0L)
        if (play) player.prepare()
    }

    companion object {
        private const val TAG = "ChapterPlayback"

        /**
         * Null when the media session cannot be reached, so that the caller holds either
         * a working player or nothing — never an object that is unsafe to use.
         */
        @OptIn(UnstableApi::class)
        suspend fun connect(context: Context, emit: (PlaybackEvent) -> Unit): ChapterPlayback? {
            val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
            val controller = suspendCancellableCoroutine<MediaController?> { cont ->
                val future = MediaController.Builder(context, token).buildAsync()
                future.addListener(
                    { cont.resume(runCatching { future.get() }.getOrNull()) },
                    ContextCompat.getMainExecutor(context),
                )
                // Also lets go of a controller that connected just as the screen was left.
                cont.invokeOnCancellation { MediaController.releaseFuture(future) }
            } ?: return null
            return ChapterPlayback(controller, emit)
        }
    }
}
