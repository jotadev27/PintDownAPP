package com.jotadev.pintdown

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import coil.ImageLoader
import coil.ImageLoaderFactory
import com.jotadev.pintdown.data.download.DownloadScheduler
import com.jotadev.pintdown.data.settings.AppLocale
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import javax.inject.Provider

@HiltAndroidApp
class PintDownApp : Application(), Configuration.Provider, ImageLoaderFactory {
    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject lateinit var imageLoader: Provider<ImageLoader>
    // A Provider: WorkManager is created on first use and needs workerFactory injected first.
    @Inject lateinit var downloads: Provider<DownloadScheduler>

    override fun onCreate() {
        super.onCreate()
        // A fresh install starts in English, whatever the phone's language.
        AppLocale.initialize(this)
        downloads.get().start()
    }

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .setMinimumLoggingLevel(android.util.Log.ERROR)
            .build()

    override fun newImageLoader(): ImageLoader = imageLoader.get()
}
