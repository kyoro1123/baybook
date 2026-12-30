package app.baybook.di

import android.content.Context
import app.baybook.data.speech.SavedSpeechFiles
import app.baybook.data.speech.SpeechCache
import app.baybook.data.speech.SpeechCodec
import app.baybook.data.speech.SpeechEngine
import app.baybook.data.speech.SpeechPacker
import app.baybook.data.speech.Voice
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import javax.inject.Singleton

/** What needs constructing by hand; everything else is @Inject-constructed. */
@Module
@InstallIn(SingletonComponent::class)
object StorageModule {
    /** Spoken paragraphs, in app-private storage so the system never clears them mid-chapter. */
    @Provides @Singleton
    fun provideSpeechCache(@ApplicationContext context: Context): SpeechCache =
        SpeechCache(File(context.filesDir, "speech"))

    @Provides @Singleton
    fun provideSavedSpeechFiles(@ApplicationContext context: Context): SavedSpeechFiles =
        SavedSpeechFiles(File(context.filesDir, "saved-speech"))

    @Provides
    fun provideVoice(engine: SpeechEngine): Voice = engine

    @Provides
    fun provideSpeechPacker(): SpeechPacker = SpeechCodec
}
