package com.example.readio.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.readio.data.db.dao.BookDao
import com.example.readio.data.db.dao.ChapterIndexDao
import com.example.readio.data.db.dao.ReadingProgressDao
import com.example.readio.data.db.entity.BookEntity
import com.example.readio.data.db.entity.ChapterIndexEntity
import com.example.readio.data.db.entity.ReadingProgressEntity

@Database(
    entities = [
        BookEntity::class,
        ChapterIndexEntity::class,
        ReadingProgressEntity::class,
    ],
    version = 7,
    exportSchema = true,
)
abstract class ReadioDatabase : RoomDatabase() {
    abstract fun bookDao(): BookDao
    abstract fun chapterIndexDao(): ChapterIndexDao
    abstract fun readingProgressDao(): ReadingProgressDao

    companion object {
        /**
         * 3.0 synthesises on the phone: the server's job table has nothing left to say.
         * Books, chapters and progress are untouched. A book's voiceId keeps its value
         * and is reinterpreted — an old clone name resolves to the default voice.
         */
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DROP TABLE IF EXISTS synthesis_jobs")
            }
        }
    }
}
