package app.baybook.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import app.baybook.data.db.entity.ChapterIndexEntity

@Dao
interface ChapterIndexDao {

    @Query("SELECT * FROM chapter_indices WHERE bookId = :bookId ORDER BY indexInBook ASC")
    suspend fun getByBookId(bookId: String): List<ChapterIndexEntity>

    @Query("SELECT * FROM chapter_indices WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): ChapterIndexEntity?

    /** Chapters a re-clean no longer produces. */
    @Query("DELETE FROM chapter_indices WHERE bookId = :bookId AND id NOT IN (:keep)")
    suspend fun deleteExcept(bookId: String, keep: List<String>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(chapters: List<ChapterIndexEntity>)
}
