package com.example.readio.di

import com.example.readio.data.audio.AudioRepositoryImpl
import com.example.readio.data.repository.EpubRepositoryImpl
import com.example.readio.data.repository.SettingsStore
import com.example.readio.data.translation.LlmTranslationEngine
import com.example.readio.data.translation.MlKitTranslationEngine
import com.example.readio.data.translation.OnlineSwitch
import com.example.readio.data.translation.SmartTranslator
import com.example.readio.domain.model.TranslationMode
import com.example.readio.domain.repository.AudioRepository
import com.example.readio.domain.repository.EpubRepository
import com.example.readio.domain.translation.OnDeviceEngine
import com.example.readio.domain.translation.OnlineEngine
import com.example.readio.domain.translation.TranslationEngine
import com.example.readio.domain.translation.Translator
import dagger.Binds
import dagger.Module
import dagger.Provides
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

    @Binds @OnlineEngine
    abstract fun bindOnlineEngine(impl: LlmTranslationEngine): TranslationEngine

    @Binds @OnDeviceEngine
    abstract fun bindOnDeviceEngine(impl: MlKitTranslationEngine): TranslationEngine

    /** Online when configured, on-device otherwise, with fallback and a session cache. */
    @Binds @Singleton
    abstract fun bindTranslator(impl: SmartTranslator): Translator

    companion object {
        @Provides
        fun provideOnlineSwitch(settings: SettingsStore): OnlineSwitch =
            OnlineSwitch { settings.setTranslationMode(TranslationMode.ON_DEVICE) }
    }
}
