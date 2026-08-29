package com.example.readio.data.tts

import android.media.MediaPlayer
import com.example.readio.domain.model.ServerConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Hearing a voice before giving a book to it.
 *
 * Deliberately not the reading player: this is a few seconds of someone else's
 * reference recording, and routing it through the media session would put it on the
 * lock screen, interrupt what is playing, and leave the book's metadata behind it.
 * A plain [MediaPlayer] on a cached file is the whole of what this needs.
 */
@Singleton
class VoicePreview @Inject constructor(
    private val api: SynthesisApi,
    @param:PreviewCache private val cacheDir: File,
) {
    private var player: MediaPlayer? = null

    /** Downloads once per voice, then plays from disk. Cancels whatever was playing. */
    suspend fun play(server: ServerConfig, voiceId: String) {
        stop()
        val file = withContext(Dispatchers.IO) {
            File(cacheDir, "$voiceId.wav").also { if (!it.exists()) api.voiceAudio(server, voiceId, it) }
        }
        player = MediaPlayer().apply {
            setDataSource(file.absolutePath)
            setOnCompletionListener { stop() }
            prepare()
            start()
        }
    }

    fun stop() {
        player?.runCatching { stop(); release() }
        player = null
    }

    fun discard(voiceId: String) {
        File(cacheDir, "$voiceId.wav").delete()
    }
}
