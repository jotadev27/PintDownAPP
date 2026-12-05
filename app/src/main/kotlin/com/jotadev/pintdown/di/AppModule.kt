package com.jotadev.pintdown.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.Room
import androidx.work.WorkManager
import coil.ImageLoader
import coil.disk.DiskCache
import coil.decode.VideoFrameDecoder
import coil.memory.MemoryCache
import com.jotadev.pintdown.core.net.MediaDownloader
import com.jotadev.pintdown.core.net.Limits
import com.jotadev.pintdown.core.net.PinterestClient
import com.jotadev.pintdown.core.net.SafeHttp
import com.jotadev.pintdown.core.url.Hosts
import com.jotadev.pintdown.data.history.AppDatabase
import com.jotadev.pintdown.data.history.HistoryDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import java.util.concurrent.TimeUnit
import javax.inject.Qualifier
import javax.inject.Singleton

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class AppScope

private val Context.settingsStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides @Singleton @AppScope
    fun appScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Provides @Singleton
    fun okHttp(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    @Provides @Singleton
    fun safeHttp(client: OkHttpClient): SafeHttp = SafeHttp(client)

    @Provides @Singleton
    fun pinterestClient(http: SafeHttp): PinterestClient = PinterestClient(http)

    @Provides @Singleton
    fun mediaDownloader(http: SafeHttp): MediaDownloader = MediaDownloader(http)

    /**
     * Coil for previews and history thumbnails. Network loads may only reach i.pinimg.com (any other
     * host gets a local 403 before a socket opens); local loads are the app's own MediaStore files
     * (a frame of a saved video for its thumbnail).
     */
    @Provides @Singleton
    fun imageLoader(@ApplicationContext context: Context, http: SafeHttp): ImageLoader {
        val onlyPinimg = Interceptor { chain ->
            val url = chain.request().url
            if (url.isHttps && Hosts.isImage(url.host)) {
                chain.proceed(chain.request().newBuilder().header("User-Agent", Limits.USER_AGENT).build())
            } else {
                Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(403).message("Blocked")
                    .body(ByteArray(0).toResponseBody()).build()
            }
        }
        val client = http.client.newBuilder().addInterceptor(onlyPinimg).build()
        return ImageLoader.Builder(context)
            .okHttpClient(client)
            .components { add(VideoFrameDecoder.Factory()) }
            .memoryCache { MemoryCache.Builder(context).maxSizePercent(0.20).build() }
            .diskCache { DiskCache.Builder().directory(context.cacheDir.resolve("previews")).maxSizeBytes(64L * 1024 * 1024).build() }
            .respectCacheHeaders(false)
            .crossfade(150)
            .build()
    }

    @Provides @Singleton
    fun database(@ApplicationContext context: Context): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, "pintdown.db").build()

    @Provides
    fun historyDao(db: AppDatabase): HistoryDao = db.history()

    @Provides @Singleton
    fun settingsStore(@ApplicationContext context: Context): DataStore<Preferences> = context.settingsStore

    @Provides @Singleton
    fun workManager(@ApplicationContext context: Context): WorkManager = WorkManager.getInstance(context)
}
