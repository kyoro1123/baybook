package app.baybook.di

import android.content.Context
import app.baybook.data.speech.SpeechCache
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import javax.inject.Singleton

/** The one dependency that needs constructing by hand; everything else is @Inject-constructed. */
@Module
@InstallIn(SingletonComponent::class)
object StorageModule {
    /** Spoken paragraphs, in app-private storage so the system never clears them mid-chapter. */
    @Provides @Singleton
    fun provideSpeechCache(@ApplicationContext context: Context): SpeechCache =
        SpeechCache(File(context.filesDir, "speech"))
}
