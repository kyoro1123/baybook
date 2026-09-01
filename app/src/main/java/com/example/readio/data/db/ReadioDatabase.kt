package com.example.readio.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import com.example.readio.data.db.dao.BookDao
import com.example.readio.data.db.dao.ChapterIndexDao
import com.example.readio.data.db.dao.ReadingProgressDao
import com.example.readio.data.db.dao.SynthesisJobDao
import com.example.readio.data.db.entity.BookEntity
import com.example.readio.data.db.entity.ChapterIndexEntity
import com.example.readio.data.db.entity.ReadingProgressEntity
import com.example.readio.data.db.entity.SynthesisJobEntity

@Database(
    entities = [
        BookEntity::class,
        ChapterIndexEntity::class,
        ReadingProgressEntity::class,
        SynthesisJobEntity::class,
    ],
    version = 6,
    exportSchema = true,
)
abstract class ReadioDatabase : RoomDatabase() {
    abstract fun bookDao(): BookDao
    abstract fun chapterIndexDao(): ChapterIndexDao
    abstract fun readingProgressDao(): ReadingProgressDao
    abstract fun synthesisJobDao(): SynthesisJobDao
}
