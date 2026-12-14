package com.example.readio.di

import android.content.Context
import android.os.Build
import com.example.readio.BuildConfig
import com.example.readio.data.audio.cache.AudioRoot
import com.example.readio.data.tts.PreviewCache
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object StorageModule {

    @Provides
    @Singleton
    @PreviewCache
    fun providePreviewCache(@ApplicationContext context: Context): File =
        File(context.cacheDir, "voice-previews")

    @Provides
    @Singleton
    @AudioRoot
    fun provideAudioRoot(@ApplicationContext context: Context): File = File(context.filesDir, "audio")
}

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    /**
     * Explicit timeouts, because the server usually lives on the same LAN: when the
     * phone leaves the house the socket does not fail, it hangs, and without these the
     * spinner would never stop.
     */
    @Provides
    @Singleton
    fun provideHttpClient(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        // Names the build in every request, so a server log can tell which client sent
        // what — the first question when a behaviour differs between two phones.
        .addInterceptor { chain ->
            chain.proceed(
                chain.request().newBuilder()
                    .header("User-Agent", USER_AGENT)
                    .build()
            )
        }
        .build()

    private val USER_AGENT =
        "Readio/${BuildConfig.VERSION_NAME.substringBefore(' ')}+${BuildConfig.COMMIT} " +
            "(Android ${Build.VERSION.RELEASE}; SDK ${Build.VERSION.SDK_INT})"

    /** Unknown fields are ignored so a newer server does not break an older client. */
    @Provides
    @Singleton
    fun provideJson(): Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
}
