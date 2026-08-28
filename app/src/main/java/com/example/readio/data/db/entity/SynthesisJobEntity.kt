package com.example.readio.data.db.entity

import androidx.room.Entity

/** Where a chapter is on its way from text to audio. */
enum class JobPhase { QUEUED, SUBMITTED, READY, FAILED }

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
