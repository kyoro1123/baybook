package com.example.readio

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.work.Configuration
import com.example.readio.data.queue.SynthesisPolling
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class ReadioApplication : Application(), Configuration.Provider {

    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject lateinit var polling: SynthesisPolling

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    override fun onCreate() {
        super.onCreate()
        // One place asks the server for news, and it asks for as long as somebody is
        // there to read it — including right now, since the app coming to the front is
        // the first thing this observer hears about.
        ProcessLifecycleOwner.get().lifecycle.addObserver(polling)
    }
}
