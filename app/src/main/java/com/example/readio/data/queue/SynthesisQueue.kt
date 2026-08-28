package com.example.readio.data.queue

import com.example.readio.data.audio.cache.AudioCache
import com.example.readio.data.db.dao.SynthesisJobDao
import com.example.readio.data.db.entity.JobPhase
import com.example.readio.data.db.entity.SynthesisJobEntity
import com.example.readio.data.tts.JobId
import com.example.readio.domain.error.ErrorCode
import com.example.readio.domain.model.EpubBook
import com.example.readio.domain.model.VoiceSpec
import com.example.readio.domain.repository.EpubRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** What a chapter's audio looks like from the outside. Four shapes, no percentage. */
sealed interface ChapterCacheState {
    data object Absent : ChapterCacheState
    data object Queued : ChapterCacheState
    /** The server has it; [since] is when it was handed over. */
    data class Working(val since: Long) : ChapterCacheState
    data object Ready : ChapterCacheState
    data class Failed(val code: ErrorCode?) : ChapterCacheState
}

/**
 * The durable list of what still has to be synthesised.
 *
 * One queue for the whole library, because the server does one chapter at a time —
 * a queue per book would suggest a parallelism that does not exist. Ordering is by
 * the time each entry was added, so "cache the next 3" from two books interleaves in
 * the order the reader asked.
 *
 * Nothing here talks to the network. [SynthesisWorker] is what moves entries along;
 * this type only records intent and reports state.
 */
@Singleton
class SynthesisQueue @Inject constructor(
    private val dao: SynthesisJobDao,
    private val cache: AudioCache,
    private val epubRepository: EpubRepository,
) {

    /** Live state of one chapter in one voice, for the chapter list and the player. */
    fun state(chapterId: String, voice: VoiceSpec): Flow<ChapterCacheState> =
        dao.observeAll().map { jobs ->
            when {
                cache.isReady(voice.audioKey, chapterId) -> ChapterCacheState.Ready
                else -> jobs
                    .firstOrNull { it.chapterId == chapterId && it.audioKey == voice.audioKey.value }
                    ?.toState()
                    ?: ChapterCacheState.Absent
            }
        }

    /**
     * Ensures the [count] chapters starting at [fromIndex] end up cached, and returns
     * how many actually had to be added — so the caller can say "已加入 3 章" rather
     * than guessing.
     *
     * A window, not a tally. "缓存接下来 3 章" says which chapters should be available,
     * not that three more units of work are wanted, so asking twice queues nothing the
     * second time. The window moves forward on its own as the reader does.
     */
    suspend fun enqueueNext(book: EpubBook, fromIndex: Int, count: Int): Int {
        val voice = book.voice
        if (voice.isBuiltIn) return 0
        var added = 0
        val start = fromIndex.coerceAtLeast(0)
        for (index in start until minOf(start + count, book.chapters.size)) {
            val chapter = book.chapters[index]
            if (cache.isReady(voice.audioKey, chapter.id)) continue
            if (dao.forChapter(chapter.id, voice.audioKey.value) != null) continue

            val sentences = epubRepository.chapterSentences(book.id, chapter.id)
            if (sentences.isEmpty()) continue

            val now = System.currentTimeMillis()
            dao.upsert(
                SynthesisJobEntity(
                    chapterId = chapter.id,
                    audioKey = voice.audioKey.value,
                    jobId = JobId.of(voice, sentences),
                    bookId = book.id,
                    phase = JobPhase.QUEUED.name,
                    errorCode = null,
                    queuedAt = now,
                    submittedAt = null,
                    updatedAt = now,
                )
            )
            added++
        }
        return added
    }

    /** How many chapters could still be added — the ceiling on "cache the next N". */
    suspend fun remainingUncached(book: EpubBook, fromIndex: Int): Int {
        val voice = book.voice
        if (voice.isBuiltIn) return 0
        return book.chapters.drop(fromIndex.coerceAtLeast(0))
            .count { !cache.isReady(voice.audioKey, it.id) }
    }

    suspend fun cancel(chapterId: String, voice: VoiceSpec) {
        dao.delete(chapterId, voice.audioKey.value)
        cache.clearChapter(voice.audioKey, chapterId)
    }

    /** A deleted book must not leave work behind that no one will ever collect. */
    suspend fun cancelBook(bookId: String) = dao.deleteForBook(bookId)

    suspend fun cancelVoice(voice: VoiceSpec) = dao.deleteForVoice(voice.audioKey.value)

    suspend fun hasOutstandingWork(): Boolean = dao.outstanding() > 0

    private fun SynthesisJobEntity.toState(): ChapterCacheState = when (phase) {
        JobPhase.QUEUED.name -> ChapterCacheState.Queued
        JobPhase.SUBMITTED.name -> ChapterCacheState.Working(submittedAt ?: updatedAt)
        JobPhase.READY.name -> ChapterCacheState.Ready
        else -> ChapterCacheState.Failed(errorCode?.let(::ErrorCode))
    }
}
