package com.example.readio.di

import com.example.readio.data.audio.GptSoVitsEngine
import com.example.readio.domain.engine.BatchTtsEngine
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * The cloud engine stays behind an interface so the protocol client can be swapped for
 * a MockWebServer-backed fake in tests. The on-device engine ([SystemTts]) does not:
 * there will never be a second one.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class TtsEngineModule {

    @Binds @Singleton
    abstract fun bindCloudTts(impl: GptSoVitsEngine): BatchTtsEngine
}
