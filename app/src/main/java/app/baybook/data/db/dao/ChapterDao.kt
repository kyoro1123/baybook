package app.baybook.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import app.baybook.data.db.entity.ChapterEntity

@Dao
interface ChapterDao {
    @Query("SELECT * FROM chapters WHERE id = :id")
    suspend fun get(id: String): ChapterEntity?

    /** Chapters a re-clean no longer produces. */
    @Query("DELETE FROM chapters WHERE bookId = :bookId AND id NOT IN (:keep)")
    suspend fun deleteExcept(bookId: String, keep: List<String>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(chapters: List<ChapterEntity>)
}
