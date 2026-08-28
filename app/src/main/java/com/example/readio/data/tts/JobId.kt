package com.example.readio.data.tts

import com.example.readio.domain.model.VoiceSpec
import java.security.MessageDigest

/**
 * A job is named by its content, not by the server.
 *
 * The same text in the same voice always produces the same id, so resuming after a
 * reinstall — or after the process was killed mid-wait — is simply sending the request
 * again. Nothing about the server's state has to be remembered locally, which removes
 * the whole class of "the client thinks the job is gone, the server is still working
 * on it" problems.
 */
object JobId {

    fun of(voice: VoiceSpec, sentences: List<String>): String {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(voice.voiceId.toByteArray())
        digest.update(SEPARATOR)
        digest.update(voice.language.code.toByteArray())
        sentences.forEach {
            digest.update(SEPARATOR)
            digest.update(it.toByteArray())
        }
        return digest.digest().take(BYTES).joinToString("") { "%02x".format(it) }
    }

    /** Long enough that collisions are not a practical concern, short enough to read. */
    private const val BYTES = 16
    private val SEPARATOR = byteArrayOf(0)
}
