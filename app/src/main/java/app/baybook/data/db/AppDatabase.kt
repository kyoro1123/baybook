package app.baybook.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import app.baybook.data.db.dao.BookDao
import app.baybook.data.db.dao.ChapterDao
import app.baybook.data.db.dao.ReadingProgressDao
import app.baybook.data.db.entity.BookEntity
import app.baybook.data.db.entity.ChapterEntity
import app.baybook.data.db.entity.ReadingProgressEntity

/**
 * Version 2 is the 2.0 baseline. Version 1 (1.x) is not migrated: its tables are dropped
 * and the shelf is rebuilt from the book files on disk (see BookRepository.refreshLibrary).
 * From 2 on, every schema change needs a written Migration, listed in [MIGRATIONS].
 */
@Database(
    entities = [BookEntity::class, ChapterEntity::class, ReadingProgressEntity::class],
    version = 3,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun bookDao(): BookDao
    abstract fun chapterDao(): ChapterDao
    abstract fun readingProgressDao(): ReadingProgressDao
}

val MIGRATIONS = arrayOf(
    // 3: a book's star.
    object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) = db.execSQL("ALTER TABLE books ADD COLUMN star TEXT")
    },
)
