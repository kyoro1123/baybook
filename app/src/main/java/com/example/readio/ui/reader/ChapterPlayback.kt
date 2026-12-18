package com.example.readio.ui.reader

import android.content.ComponentName
import android.content.Context
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.example.readio.PlaybackService
import com.example.readio.domain.model.AudioSource
import com.example.readio.domain.model.Chapter
import com.example.readio.domain.model.VoiceSpec
import com.example.readio.domain.repository.AudioRepository
import com.example.readio.domain.repository.ChapterAudioState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import kotlin.coroutines.resume

/** What the player has to say for itself. Everything else it does, it is told to do. */
sealed interface PlaybackEvent {
    /** The player moved on by itself. */
    data class Advanced(val sentence: Int) : PlaybackEvent

    data object Ended : PlaybackEvent

    /** Started or stopped by something other than this screen: a call, the lock screen. */
    data class Toggled(val playing: Boolean) : PlaybackEvent

    /** Audio is being fetched or synthesised; there is nothing to hear yet. */
    data object Loading : PlaybackEvent

    /** Sound is available and the chapter is playing or ready to. */
    data object Ready : PlaybackEvent

    /** A cloned voice with nothing on disk: this chapter cannot be played at all. */
    data object NotCached : PlaybackEvent

    data class Failed(val message: String) : PlaybackEvent
}

/**
 * A chapter, turned into sound.
 *
 * All of this used to live in the reader's view model, where it was seven mutable flags
 * and a `lateinit` player among everything else the screen does. The flags are still
 * seven — they describe genuine states of a media session and none of them is spare —
 * but they are now in one place, with one thing to reason about: how a chapter becomes
 * audio, and what the audio then says about itself.
 *
 * The player is a constructor argument rather than a `lateinit`, which is the point of
 * moving it. A session that cannot be reached now produces no object at all, so there
 * is no instance whose methods are unsafe to call — the caller holds null and the
 * compiler asks about it, instead of the safety resting on which call path happens to
 * run first.
 *
 * Two shapes of audio arrive here and the difference runs through everything below. A
 * downloaded chapter is one file with a timeline, so a sentence is a position to seek
 * to. A chapter the device is speaking arrives one sentence at a time, so a sentence is
 * an item in a playlist that is still being written — and the player can reach the end
 * of what exists before synthesis has finished, which is not the end of the chapter.
 */
class ChapterPlayback private constructor(
    private val player: MediaController,
    private val audio: AudioRepository,
    private val scope: CoroutineScope,
    private val playing: () -> Boolean,
    private val emit: (PlaybackEvent) -> Unit,
) {
    /** Sentence starts for a single-file chapter. Empty while speaking on device. */
    private var sentenceStartsMs: LongArray = LongArray(0)

    /** Playlist item 0 is this sentence: synthesis may have started mid-chapter. */
    private var playlistOffset = 0

    /** True when a sentence is an item; false when it is a position in one file. */
    private var perSentence = true

    /** False while on-device synthesis is still appending to the playlist. */
    private var audioComplete = true
    private var drained = false

    /** What [load] was last asked for, so a failed on-device chapter can be made again. */
    private var loaded: Load? = null
    private var retried = false

    private class Load(val chapter: Chapter, val voice: VoiceSpec, val metadata: MediaMetadata)

    private var audioJob: Job? = null
    private var trackJob: Job? = null

    private val listener = object : Player.Listener {
        override fun onMediaItemTransition(item: MediaItem?, reason: Int) {
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) return
            if (perSentence) emit(PlaybackEvent.Advanced(player.currentMediaItemIndex + playlistOffset))
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            // Reaching the end of an item is the player's own business, not a decision.
            if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) return
            emit(PlaybackEvent.Toggled(playWhenReady))
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) startTracking() else trackJob?.cancel()
        }

        override fun onPlaybackStateChanged(state: Int) {
            if (state != Player.STATE_ENDED) return
            trackJob?.cancel()
            // On-device synthesis feeds the playlist as it goes, so running dry is not
            // the end of the chapter — only the end of what has been made so far.
            if (audioComplete) emit(PlaybackEvent.Ended) else drained = true
        }

        override fun onPlayerError(error: PlaybackException) {
            // ExoPlayer's text is for the log ("Source error: …"); the reader gets the
            // one thing they can do about a file that will not play.
            android.util.Log.w("ChapterPlayback", "player error ${error.errorCodeName}", error)
            val again = loaded
            // The built-in voice's audio is scratch, made on the spot and thrown away when
            // the chapter changes — and the player runs in another process, so it can
            // reach for a file a moment after a chapter switch deleted it. Nothing is
            // lost: make it again from where the player was, once, without a word. Only a
            // second failure is worth telling the reader about.
            if (perSentence && again != null && !retried) {
                retried = true
                val at = (player.currentMediaItemIndex + playlistOffset)
                    .coerceIn(0, (again.chapter.text.sentenceCount - 1).coerceAtLeast(0))
                start(again, at)
                return
            }
            emit(
                PlaybackEvent.Failed(
                    if (perSentence) "系统朗读出错了，再点一次播放试试"
                    else "这一章的音频无法播放，可以清除后重新缓存"
                )
            )
        }
    }

    init {
        player.addListener(listener)
    }

    // ── Told what to do ───────────────────────────────────────────────────────

    fun play() = player.play()

    fun pause() = player.pause()

    fun setSpeed(rate: Float) = player.setPlaybackSpeed(rate)

    /** Everything about the previous chapter, forgotten. */
    fun stop() {
        audioJob?.cancel()
        trackJob?.cancel()
        player.stop()
        player.clearMediaItems()
        sentenceStartsMs = LongArray(0)
        playlistOffset = 0
    }

    fun release() {
        stop()
        player.removeListener(listener)
        player.release()
    }

    /**
     * Where this sentence is, in whichever way the current chapter is addressed.
     *
     * Falls through to [load] when there is nothing here yet, which is how a jump into
     * an unprepared part of a chapter starts synthesis from the right place.
     */
    fun seekToSentence(sentence: Int, orPrepare: () -> Unit) {
        when {
            !perSentence && sentenceStartsMs.isNotEmpty() ->
                player.seekTo(0, sentenceStartsMs.getOrElse(sentence) { 0L })

            player.mediaItemCount > 0 && sentence - playlistOffset in 0 until player.mediaItemCount ->
                player.seekTo(sentence - playlistOffset, 0L)

            else -> orPrepare()
        }
    }

    /**
     * How much of this chapter is left, in milliseconds.
     *
     * Null for the built-in voice, whose audio does not exist yet to have a length —
     * the screen falls back to counting sentences rather than inventing a figure.
     */
    fun remainingMs(sentence: Int): Long? {
        if (sentenceStartsMs.isEmpty()) return null
        val total = sentenceStartsMs.last()
        return (total - sentenceStartsMs.getOrElse(sentence) { total }).coerceAtLeast(0)
    }

    /** Make this chapter audible from [from], by whatever route its voice requires. */
    fun load(chapter: Chapter, voice: VoiceSpec, from: Int, metadata: MediaMetadata) {
        retried = false
        start(Load(chapter, voice, metadata), from)
    }

    private fun start(request: Load, from: Int) {
        loaded = request
        val chapter = request.chapter
        val voice = request.voice
        val metadata = request.metadata
        audioJob?.cancel()
        player.stop()
        player.clearMediaItems()
        // The player remembers "play" across items; a chapter that is meant to open
        // paused would otherwise start talking as soon as its audio arrived.
        if (!playing()) player.pause()
        audioComplete = false
        drained = false
        emit(PlaybackEvent.Loading)

        audioJob = scope.launch {
            var started = false
            val pending = mutableListOf<MediaItem>()

            audio.getChapterAudio(chapter, voice, from).collect { state ->
                when (state) {
                    is ChapterAudioState.Generating -> Unit

                    is ChapterAudioState.SentenceReady -> {
                        val item = mediaItem(state.file, metadata)
                        if (started) {
                            player.addMediaItem(item)
                            // The player can outrun on-device synthesis and stop at the
                            // end of what exists so far. Landing on the new item revives
                            // it.
                            if (drained) {
                                drained = false
                                player.seekTo(player.mediaItemCount - 1, 0L)
                                player.prepare()
                                if (playing()) player.play()
                            }
                        } else {
                            pending += item
                            if (pending.size >= BUFFER_SENTENCES) {
                                perSentence = true
                                playlistOffset = from
                                player.setMediaItems(pending, 0, 0L)
                                player.prepare()
                                if (playing()) player.play()
                                started = true
                                emit(PlaybackEvent.Ready)
                            }
                        }
                    }

                    is ChapterAudioState.Ready -> {
                        when (val source = state.audio.source) {
                            is AudioSource.PerSentence -> {
                                perSentence = true
                                playlistOffset = state.audio.playlistOffset
                                if (!started) {
                                    player.setMediaItems(
                                        source.files.map { mediaItem(it, metadata) }, 0, 0L,
                                    )
                                }
                            }

                            is AudioSource.Whole -> {
                                perSentence = false
                                sentenceStartsMs = source.sentenceStartsMs
                                player.setMediaItems(listOf(mediaItem(source.audioFile, metadata)))
                                player.seekTo(0, sentenceStartsMs.getOrElse(from) { 0L })
                            }
                        }
                        // Set before play: an empty chapter reaches STATE_ENDED almost at
                        // once, and that has to read as "chapter over", not "ran dry".
                        audioComplete = true
                        if (!started) {
                            player.prepare()
                            if (playing()) player.play()
                        }
                        emit(PlaybackEvent.Ready)
                    }

                    ChapterAudioState.NotCached -> {
                        audioComplete = true
                        emit(PlaybackEvent.NotCached)
                    }

                    is ChapterAudioState.Error -> {
                        audioComplete = true
                        emit(PlaybackEvent.Failed(state.message))
                    }
                }
            }
        }
    }

    /** A single-file chapter has to recover the sentence from the playback position. */
    private fun startTracking() {
        if (perSentence || sentenceStartsMs.isEmpty()) return
        trackJob?.cancel()
        trackJob = scope.launch {
            while (true) {
                emit(PlaybackEvent.Advanced(sentenceAt(sentenceStartsMs, player.currentPosition)))
                delay(TRACK_INTERVAL_MS)
            }
        }
    }

    private fun mediaItem(file: File, metadata: MediaMetadata): MediaItem =
        MediaItem.Builder().setUri(file.toUri()).setMediaMetadata(metadata).build()

    companion object {
        /**
         * Null when the media session cannot be reached, so that the caller holds either
         * a working player or nothing — never an object that is unsafe to use.
         */
        @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
        suspend fun connect(
            context: Context,
            audio: AudioRepository,
            scope: CoroutineScope,
            playing: () -> Boolean,
            emit: (PlaybackEvent) -> Unit,
        ): ChapterPlayback? {
            val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
            val controller = suspendCancellableCoroutine<MediaController?> { cont ->
                val future = MediaController.Builder(context, token).buildAsync()
                future.addListener(
                    { cont.resume(runCatching { future.get() }.getOrNull()) },
                    ContextCompat.getMainExecutor(context),
                )
                cont.invokeOnCancellation { future.cancel(false) }
            } ?: return null
            return ChapterPlayback(controller, audio, scope, playing, emit)
        }

        private const val TRACK_INTERVAL_MS = 250L

        /** Start once there is enough made that the voice will not immediately run dry. */
        private const val BUFFER_SENTENCES = 2
    }
}

/** Last sentence starting at or before [positionMs]. Starts are ascending. */
internal fun sentenceAt(startsMs: LongArray, positionMs: Long): Int {
    var low = 0
    var high = startsMs.lastIndex
    var found = 0
    while (low <= high) {
        val mid = (low + high) ushr 1
        if (startsMs[mid] <= positionMs) {
            found = mid
            low = mid + 1
        } else {
            high = mid - 1
        }
    }
    return found
}
