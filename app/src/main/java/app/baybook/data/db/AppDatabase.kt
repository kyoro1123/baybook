package app.baybook.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import app.baybook.data.db.dao.BookDao
import app.baybook.data.db.dao.ChapterIndexDao
import app.baybook.data.db.dao.ReadingProgressDao
import app.baybook.data.db.entity.BookEntity
import app.baybook.data.db.entity.ChapterIndexEntity
import app.baybook.data.db.entity.ReadingProgressEntity

@Database(
    entities = [
        BookEntity::class,
        ChapterIndexEntity::class,
        ReadingProgressEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun bookDao(): BookDao
    abstract fun chapterIndexDao(): ChapterIndexDao
    abstract fun readingProgressDao(): ReadingProgressDao
}
