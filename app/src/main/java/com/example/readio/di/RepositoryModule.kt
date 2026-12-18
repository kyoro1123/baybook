package com.example.readio.di

import android.content.Context
import com.example.readio.data.repository.EpubRepositoryImpl
import com.example.readio.data.speech.SpeechCache
import com.example.readio.domain.repository.EpubRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import javax.inject.Singleton

/**
 * Only interfaces that earn their keep are bound here: each has either a second
 * implementation or a test double. Concrete singletons (SettingsStore, ProgressStore,
 * SpeechEngine, Translator, ModelStore) are constructor-injected directly.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Binds @Singleton
    abstract fun bindEpubRepository(impl: EpubRepositoryImpl): EpubRepository

    companion object {
        /** Spoken sentences, in app-private storage so the system never clears them mid-chapter. */
        @Provides @Singleton
        fun provideSpeechCache(@ApplicationContext context: Context): SpeechCache =
            SpeechCache(File(context.filesDir, "speech"))
    }
}
