package com.example.readio.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.readio.data.db.entity.SynthesisJobEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SynthesisJobDao {

    @Query("SELECT * FROM synthesis_jobs")
    fun observeAll(): Flow<List<SynthesisJobEntity>>

    @Query("SELECT * FROM synthesis_jobs WHERE phase = :phase ORDER BY queuedAt")
    suspend fun inPhase(phase: String): List<SynthesisJobEntity>

    @Query("SELECT * FROM synthesis_jobs WHERE chapterId = :chapterId AND audioKey = :audioKey")
    suspend fun forChapter(chapterId: String, audioKey: String): SynthesisJobEntity?

    @Query("SELECT COUNT(*) FROM synthesis_jobs WHERE phase IN ('QUEUED', 'SUBMITTED', 'CANCELLING')")
    suspend fun outstanding(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(job: SynthesisJobEntity)

    @Query("DELETE FROM synthesis_jobs WHERE chapterId = :chapterId AND audioKey = :audioKey")
    suspend fun delete(chapterId: String, audioKey: String)

    @Query("DELETE FROM synthesis_jobs WHERE bookId = :bookId")
    suspend fun deleteForBook(bookId: String)

    @Query("DELETE FROM synthesis_jobs WHERE audioKey = :audioKey")
    suspend fun deleteForVoice(audioKey: String)

    @Query("DELETE FROM synthesis_jobs")
    suspend fun deleteAll()
}
