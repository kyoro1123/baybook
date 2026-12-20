package app.baybook.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import app.baybook.data.db.dao.BookDao
import app.baybook.data.db.dao.ChapterDao
import app.baybook.data.db.dao.ReadingProgressDao
import app.baybook.data.db.entity.BookEntity
import app.baybook.data.db.entity.ChapterEntity
import app.baybook.data.db.entity.ReadingProgressEntity

/**
 * Version 2 is the 2.0 baseline. Version 1 (1.x) is not migrated: its tables are dropped
 * and the shelf is rebuilt from the book files on disk (see BookRepository.refreshLibrary).
 * From 2 on, every schema change needs a written Migration.
 */
@Database(
    entities = [BookEntity::class, ChapterEntity::class, ReadingProgressEntity::class],
    version = 2,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun bookDao(): BookDao
    abstract fun chapterDao(): ChapterDao
    abstract fun readingProgressDao(): ReadingProgressDao
}
