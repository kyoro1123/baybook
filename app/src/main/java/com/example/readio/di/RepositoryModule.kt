package com.example.readio.di

import com.example.readio.data.audio.AudioRepositoryImpl
import com.example.readio.data.repository.EpubRepositoryImpl
import com.example.readio.data.translation.SmartTranslationEngine
import com.example.readio.domain.repository.AudioRepository
import com.example.readio.domain.repository.EpubRepository
import com.example.readio.domain.translation.TranslationEngine
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Only interfaces that earn their keep are bound here: each has either a second
 * implementation or a test double. Concrete singletons (SettingsStore, ProgressStore,
 * AudioCache, SystemTts) are constructor-injected directly and need no binding.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Binds @Singleton
    abstract fun bindEpubRepository(impl: EpubRepositoryImpl): EpubRepository

    @Binds @Singleton
    abstract fun bindAudioRepository(impl: AudioRepositoryImpl): AudioRepository

    /** Routes to the cloud engine when credentials exist, otherwise on-device. */
    @Binds @Singleton
    abstract fun bindTranslationEngine(impl: SmartTranslationEngine): TranslationEngine
}
