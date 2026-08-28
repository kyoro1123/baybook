package com.example.readio.domain.usecase

import com.example.readio.data.queue.SynthesisQueue
import com.example.readio.data.repository.SettingsStore
import com.example.readio.data.tts.SynthesisApi
import com.example.readio.domain.model.Language
import com.example.readio.domain.model.VoiceSpec
import com.example.readio.domain.repository.AudioRepository
import com.example.readio.domain.repository.EpubRepository
import javax.inject.Inject

/** What deleting a voice will cost, so the confirmation can say it. */
data class VoiceUsage(val bookTitles: List<String>, val audioBytes: Long)

/**
 * Deleting a voice is a cascade, not a single removal: audio made with it becomes
 * unplayable the moment the voice is gone, so it goes too, and the books that used it
 * fall back to the built-in voice rather than pointing at nothing.
 */
class DeleteVoiceUseCase @Inject constructor(
    private val queue: SynthesisQueue,
    private val api: SynthesisApi,
    private val settings: SettingsStore,
    private val epubRepository: EpubRepository,
    private val audioRepository: AudioRepository,
) {

    /** Ask before doing: the dialog states what will be lost. */
    suspend fun usage(voiceId: String): VoiceUsage {
        val books = epubRepository.booksUsingVoice(voiceId)
        val bytes = Language.entries.sumOf { audioRepository.audioSize(VoiceSpec(voiceId, it)) }
        return VoiceUsage(books.map { it.title }, bytes)
    }

    suspend operator fun invoke(voiceId: String) {
        // A voice pairs with a language to form an audio key, and jobs or audio may exist
        // under either pairing — the book list only says which are in use right now.
        Language.entries.forEach {
            val spec = VoiceSpec(voiceId, it)
            queue.cancelVoice(spec)
            audioRepository.clearVoiceAudio(spec)
        }
        epubRepository.booksUsingVoice(voiceId).forEach { epubRepository.setVoice(it.id, "") }
        api.deleteVoice(settings.server(), voiceId)
    }
}
