package com.example.readio.data.queue

import android.content.Context
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.readio.data.audio.cache.AudioCache
import com.example.readio.data.db.dao.BookDao
import com.example.readio.data.db.dao.ChapterIndexDao
import com.example.readio.data.db.dao.SynthesisJobDao
import com.example.readio.data.db.entity.JobPhase
import com.example.readio.data.db.entity.SynthesisJobEntity
import com.example.readio.data.repository.SettingsStore
import com.example.readio.data.tts.JobState
import com.example.readio.data.tts.SynthesisApi
import com.example.readio.domain.engine.SynthesisManifest
import com.example.readio.domain.error.Codes
import com.example.readio.domain.error.ErrorCode
import com.example.readio.domain.error.ReadioException
import com.example.readio.domain.model.AudioKey
import com.example.readio.domain.model.Language
import com.example.readio.domain.model.ServerConfig
import com.example.readio.domain.model.VoiceSpec
import com.example.readio.domain.repository.EpubRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

private const val TAG = "SynthesisWorker"

/**
 * Moves the queue along, then goes away.
 *
 * A chapter takes the server hours, so the phone must not sit and watch it. The app
 * submits and forgets; this worker wakes roughly every half hour, asks what finished,
 * downloads it, and tells the reader. It owns that schedule: started when work is
 * outstanding, cancelled when none is, so no caller has to remember either.
 *
 * Deliberately not a foreground service: a three-hour ongoing notification for work
 * happening on another machine is hostile, and the actual on-device work here is a
 * couple of HTTP calls and a file write.
 */
@HiltWorker
class SynthesisWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val dao: SynthesisJobDao,
    private val bookDao: BookDao,
    private val chapterDao: ChapterIndexDao,
    private val api: SynthesisApi,
    private val cache: AudioCache,
    private val settings: SettingsStore,
    private val epubRepository: EpubRepository,
    private val notifier: SynthesisNotifier,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val server = settings.server()
        if (!server.isConfigured) return idle()

        return try {
            dao.inPhase(JobPhase.CANCELLING.name).forEach { passOnCancellation(it, server) }
            dao.inPhase(JobPhase.SUBMITTED.name).forEach { collect(it, server) }
            submitNextIfIdle(server)
            Result.success()
        } catch (e: ReadioException) {
            // Unreachable is the normal state away from home: keep the queue and wait
            // for the next window rather than burning retries.
            if (e.code == Codes.NET_UNREACHABLE || e.code == Codes.NET_TIMEOUT) {
                Log.i(TAG, "server not reachable, will try again later")
                Result.success()
            } else {
                Log.w(TAG, "queue step failed", e)
                Result.retry()
            }
        } catch (e: IOException) {
            // The connection dropped mid-download. The row is still SUBMITTED and the
            // partial file was never published, so the next window simply asks again.
            Log.i(TAG, "connection lost mid-transfer, will try again later", e)
            Result.success()
        } finally {
            syncSchedule()
        }
    }

    private suspend fun collect(job: SynthesisJobEntity, server: ServerConfig) {
        val status = try {
            api.status(server, job.jobId)
        } catch (e: ReadioException) {
            // The server forgot the job — a restart, or its own cleanup. The durable
            // queue is here, not there, so put the chapter back rather than fail it.
            if (e.code == Codes.SRV_JOB_MISSING) return requeue(job) else throw e
        }
        when (status.state) {
            JobState.DONE -> {
                val voice = job.voice() ?: return drop(job)

                // One duration per sentence is the whole contract: the client derives
                // every sentence boundary from them by prefix sum. A mismatch would not
                // fail loudly later, it would just silently freeze the wheel on the
                // first sentence for this chapter — so it is caught here instead.
                val expected = epubRepository.chapterSentences(job.bookId, job.chapterId).size
                if (status.durations.size != expected) {
                    Log.w(TAG, "${job.chapterId}: ${status.durations.size} durations for $expected sentences")
                    return fail(job, Codes.SRV_INTERNAL)
                }

                val dir = cache.chapterDir(voice.audioKey, job.chapterId)
                val audio = File(dir, AUDIO_FILE)
                api.downloadAudio(server, job.jobId, audio)
                cache.writeManifest(
                    dir,
                    SynthesisManifest(
                        audioKey = job.audioKey,
                        audioFileName = AUDIO_FILE,
                        durations = status.durations,
                    ),
                )
                dao.delete(job.chapterId, job.audioKey)
                notifier.chapterReady(job.chapterId, bookTitle(job.bookId), chapterTitle(job.chapterId))
            }

            JobState.FAILED -> fail(job, status.failure ?: Codes.SRV_INTERNAL)

            JobState.QUEUED, JobState.RUNNING, JobState.UNKNOWN -> Unit
        }
    }

    /**
     * Passing on a cancellation the reader made, possibly while out of range.
     *
     * The row goes either way: a server that never hears about it will drop the job on
     * its own retention sweep, and holding the row open forever to keep trying would be
     * worse than letting one chapter finish unwanted.
     */
    private suspend fun passOnCancellation(job: SynthesisJobEntity, server: ServerConfig) {
        runCatching { api.cancel(server, job.jobId) }
            .onFailure { Log.w(TAG, "could not cancel ${job.jobId} on the server", it) }
        dao.delete(job.chapterId, job.audioKey)
    }

    /** One at a time: the server synthesises serially, so pipelining would only queue. */
    private suspend fun submitNextIfIdle(server: ServerConfig) {
        if (dao.inPhase(JobPhase.SUBMITTED.name).isNotEmpty()) return
        val next = dao.inPhase(JobPhase.QUEUED.name).firstOrNull() ?: return
        val voice = next.voice() ?: return drop(next)
        val sentences = epubRepository.chapterSentences(next.bookId, next.chapterId)
        if (sentences.isEmpty()) return fail(next, Codes.TTS_EMPTY_TEXT)

        api.submit(server, next.jobId, voice, sentences)
        val now = System.currentTimeMillis()
        dao.upsert(next.copy(phase = JobPhase.SUBMITTED.name, submittedAt = now, updatedAt = now))
    }

    /**
     * Work nobody wants any more — the book moved to another voice, or the book is gone.
     * Silently forgotten rather than reported: nothing failed, the reader changed their
     * mind, and a notification saying otherwise would be a lie.
     */
    private suspend fun drop(job: SynthesisJobEntity) = dao.delete(job.chapterId, job.audioKey)

    /** Putting a chapter back in the queue, ready to be submitted again. */
    private suspend fun requeue(job: SynthesisJobEntity) {
        val now = System.currentTimeMillis()
        dao.upsert(job.copy(phase = JobPhase.QUEUED.name, submittedAt = null, updatedAt = now))
    }

    private suspend fun fail(job: SynthesisJobEntity, code: ErrorCode) {
        dao.upsert(
            job.copy(
                phase = JobPhase.FAILED.name,
                errorCode = code.value,
                updatedAt = System.currentTimeMillis(),
            )
        )
        notifier.chapterFailed(job.chapterId, bookTitle(job.bookId), chapterTitle(job.chapterId), code)
    }

    /**
     * The worker owns its own schedule. Nothing outstanding means nothing to wake up
     * for; anything outstanding means the half-hourly check must exist — which also
     * repairs it after a reboot or an upgrade without any caller having to remember.
     */
    private suspend fun syncSchedule() {
        if (dao.outstanding() > 0) schedule(applicationContext) else cancelSchedule(applicationContext)
    }

    private fun idle(): Result {
        cancelSchedule(applicationContext)
        return Result.success()
    }

    /**
     * The voice this job was made for, or null once the book has moved to a different
     * one — which is a normal thing for a reader to do while a chapter is synthesising.
     */
    private suspend fun SynthesisJobEntity.voice(): VoiceSpec? {
        val book = bookDao.getById(bookId) ?: return null
        return VoiceSpec(book.voiceId, Language.fromTag(book.language) ?: Language.ZH)
            .takeIf { it.audioKey == AudioKey(audioKey) }
    }

    private suspend fun bookTitle(bookId: String) = bookDao.getById(bookId)?.title.orEmpty()
    private suspend fun chapterTitle(chapterId: String) = chapterDao.getById(chapterId)?.title.orEmpty()

    companion object {
        private const val AUDIO_FILE = "audio.opus"
        private const val PERIODIC = "synthesis-poll"
        private const val IMMEDIATE = "synthesis-now"

        /**
         * Every fifteen minutes is the platform floor; half an hour is plenty when the
         * thing being waited on takes hours.
         */
        fun schedule(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                PERIODIC,
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<SynthesisWorker>(30, TimeUnit.MINUTES)
                    .setConstraints(networkRequired)
                    .build(),
            )
        }

        /**
         * Act on something the reader just did, rather than waiting for the next window.
         *
         * KEEP, not REPLACE: a run already in flight may be halfway through downloading
         * a chapter, and replacing it would cancel that download to ask a question it
         * was already going to answer. Whoever is polling comes back in a moment anyway.
         */
        fun checkNow(context: Context) {
            WorkManager.getInstance(context).enqueueUniqueWork(
                IMMEDIATE,
                ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<SynthesisWorker>()
                    .setConstraints(networkRequired)
                    .build(),
            )
        }

        fun cancelSchedule(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(PERIODIC)
        }

        private val networkRequired: Constraints
            get() = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
    }
}
