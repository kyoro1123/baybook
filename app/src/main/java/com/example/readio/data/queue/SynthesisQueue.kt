package com.example.readio.data.queue

import com.example.readio.data.audio.cache.AudioCache
import com.example.readio.data.db.dao.SynthesisJobDao
import com.example.readio.data.db.entity.JobPhase
import com.example.readio.data.db.entity.SynthesisJobEntity
import com.example.readio.data.db.entity.isOutstanding
import com.example.readio.data.tts.JobId
import com.example.readio.domain.error.ErrorCode
import com.example.readio.domain.model.CachePlan
import com.example.readio.domain.model.EpubBook
import com.example.readio.domain.model.VoiceSpec
import com.example.readio.domain.repository.EpubRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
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

    /**
     * Every chapter of one book, in one pass. The table is the trigger and the disk is
     * the truth: a finished download deletes its row, which re-runs this and finds the
     * audio, so nothing has to notify anything.
     */
    fun states(book: EpubBook): Flow<Map<String, ChapterCacheState>> {
        val voice = book.voice
        return dao.observeAll().map { jobs ->
            val rows = jobs.filter { it.audioKey == voice.audioKey.value }.associateBy { it.chapterId }
            val ready = cache.readyAmong(voice.audioKey, book.chapters.map { it.id })
            book.chapters.associate { it.id to stateOf(it.id in ready, rows[it.id]) }
        }.flowOn(Dispatchers.IO)
    }

    /** Live state of one chapter in one voice, for the player. */
    fun state(chapterId: String, voice: VoiceSpec): Flow<ChapterCacheState> =
        dao.observeAll()
            .map { jobs ->
                stateOf(
                    cache.isReady(voice.audioKey, chapterId),
                    jobs.firstOrNull {
                        it.chapterId == chapterId && it.audioKey == voice.audioKey.value
                    },
                )
            }
            .flowOn(Dispatchers.IO)

    /**
     * Disk wins, then the queue, then nothing.
     *
     * One rule, written once. Audio on disk is a fact; a row is only a promise about
     * one; a chapter with neither is not cached. The two callers differ solely in how
     * they ask the disk — about one chapter, or about a book's worth in a single
     * listing — so that answer is all they pass in.
     */
    private fun stateOf(ready: Boolean, row: SynthesisJobEntity?): ChapterCacheState =
        if (ready) ChapterCacheState.Ready else row?.toState() ?: ChapterCacheState.Absent

    /**
     * Ensures the [count] chapters starting at [fromIndex] end up cached, and returns
     * how many actually had to be added — so the caller can say "已加入 3 章" rather
     * than guessing.
     *
     * A window, not a tally. "缓存接下来 3 章" says which chapters should be available,
     * not that three more units of work are wanted, so asking twice queues nothing the
     * second time. The window moves forward on its own as the reader does.
     */
    suspend fun enqueueNext(book: EpubBook, fromIndex: Int, count: Int): Int = withContext(Dispatchers.IO) {
        val voice = book.voice
        if (voice.isBuiltIn) return@withContext 0
        var added = 0
        val start = fromIndex.coerceAtLeast(0)
        for (index in start until minOf(start + count, book.chapters.size)) {
            val chapter = book.chapters[index]
            // The count was taken at import, so a cover page costs nothing to skip; only
            // chapters that will actually be submitted are parsed for their text.
            if (chapter.sentenceCount == 0) continue
            if (cache.isReady(voice.audioKey, chapter.id)) continue
            // A row that is still owed work is left alone; one that failed is not. The
            // reader asking again is the retry — there is nowhere else in the app to ask
            // for one, and a chapter that can never be tried twice is a chapter lost to
            // a moment of bad wifi.
            if (dao.forChapter(chapter.id, voice.audioKey.value)?.isOutstanding == true) continue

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
        added
    }

    /**
     * What the next [count] chapters would come to, without queueing anything.
     *
     * Counts only what would actually be fetched, so a window that is already half
     * cached reports half the size — the number has to match what the button will do.
     */
    suspend fun plan(book: EpubBook, fromIndex: Int, count: Int, freeBytes: Long): CachePlan =
        withContext(Dispatchers.IO) {
            val voice = book.voice
            if (voice.isBuiltIn) return@withContext CachePlan(0, 0, freeBytes)
            var chapters = 0
            var sentences = 0
            val start = fromIndex.coerceAtLeast(0)
            for (index in start until minOf(start + count, book.chapters.size)) {
                val chapter = book.chapters[index]
                if (chapter.sentenceCount == 0) continue
                if (cache.isReady(voice.audioKey, chapter.id)) continue
                if (dao.forChapter(chapter.id, voice.audioKey.value)?.isOutstanding == true) continue
                chapters++
                sentences += chapter.sentenceCount
            }
            CachePlan(chapters, sentences, freeBytes)
        }

    /**
     * Dropping a chapter. Audio and disk go at once; the server is told by the worker.
     *
     * A chapter the server has already started would otherwise hold the model for hours
     * for nobody, and the cancellation cannot be an HTTP call made here — the reader is
     * as likely to change their mind away from home as at it.
     */
    suspend fun cancel(chapterId: String, voice: VoiceSpec) = withContext(Dispatchers.IO) {
        val row = dao.forChapter(chapterId, voice.audioKey.value)
        cache.clearChapter(voice.audioKey, chapterId)
        when (row?.phase) {
            JobPhase.SUBMITTED.name ->
                dao.upsert(row.copy(phase = JobPhase.CANCELLING.name, updatedAt = System.currentTimeMillis()))
            else -> dao.delete(chapterId, voice.audioKey.value)
        }
    }

    /** A deleted book must not leave work behind that no one will ever collect. */
    suspend fun cancelBook(bookId: String) = dao.deleteForBook(bookId)

    suspend fun cancelVoice(voice: VoiceSpec) = dao.deleteForVoice(voice.audioKey.value)

    /**
     * Forgetting every chapter the queue was still working on.
     *
     * Paired with wiping the audio, because the two together are what "cached" means.
     * Leaving the rows would make the emptied cache un-refillable: a chapter with a row
     * is a chapter the queue believes is already spoken for, so the reader would press
     * the button and be told it is already in hand, about audio that is no longer there.
     */
    suspend fun cancelEverything() = dao.deleteAll()


    private fun SynthesisJobEntity.toState(): ChapterCacheState = when (phase) {
        JobPhase.QUEUED.name -> ChapterCacheState.Queued
        // Already gone as far as the reader is concerned; the row is only owed a message.
        JobPhase.CANCELLING.name -> ChapterCacheState.Absent
        JobPhase.SUBMITTED.name -> ChapterCacheState.Working(submittedAt ?: updatedAt)
        else -> ChapterCacheState.Failed(errorCode?.let(::ErrorCode))
    }
}
