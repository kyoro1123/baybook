package com.example.readio.data.db.entity

import androidx.room.Entity

/** Where a chapter is on its way from text to audio. */
/**
 * Where a chapter is on its way from text to audio.
 *
 * CANCELLING is a chapter the reader dropped after the server had already been told
 * about it: the row outlives the cancellation just long enough for the worker to pass
 * it on, because doing that over HTTP at the moment of the tap would lose it whenever
 * the server is out of reach.
 */
enum class JobPhase { QUEUED, SUBMITTED, CANCELLING, READY, FAILED }

/**
 * The queue's durable state.
 *
 * Identity is the chapter and the voice, not [jobId]. The job id is a content hash —
 * the server's name for the work — and two chapters that happen to hold identical text
 * legitimately share one. Keying the table by it would let the second chapter erase
 * the first, which is the sort of thing that only shows up months later as a chapter
 * that never downloads.
 */
@Entity(tableName = "synthesis_jobs", primaryKeys = ["chapterId", "audioKey"])
data class SynthesisJobEntity(
    val chapterId: String,
    val audioKey: String,
    val jobId: String,
    val bookId: String,
    val phase: String,
    val errorCode: String?,
    val queuedAt: Long,
    val submittedAt: Long?,
    val updatedAt: Long,
)
