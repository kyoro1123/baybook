package app.baybook.di

import android.content.Context
import androidx.room.Room
import app.baybook.data.db.AppDatabase
import app.baybook.data.db.dao.BookDao
import app.baybook.data.db.dao.ChapterIndexDao
import app.baybook.data.db.dao.ReadingProgressDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    /**
     * No destructive fallback: a schema change without a written Migration fails loudly
     * in development instead of quietly emptying someone's library.
     */
    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, "baybook.db")
            .build()

    @Provides
    fun provideBookDao(db: AppDatabase): BookDao = db.bookDao()

    @Provides
    fun provideChapterIndexDao(db: AppDatabase): ChapterIndexDao = db.chapterIndexDao()

    @Provides
    fun provideReadingProgressDao(db: AppDatabase): ReadingProgressDao = db.readingProgressDao()
}
