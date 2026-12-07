package com.example.nhentai

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.request.crossfade
import com.example.nhentai.di.AppStartup
import dagger.hilt.android.HiltAndroidApp
import okhttp3.OkHttpClient
import okio.Path.Companion.toOkioPath
import javax.inject.Inject
import javax.inject.Named

/**
 * Application entry point.
 *
 * Implements [SingletonImageLoader.Factory] so Coil uses the media [OkHttpClient]
 * (sharing the base connection pool and carrying `User-Agent`, without API auth
 * credentials or per-path rate-limit tracking).
 */
@HiltAndroidApp
class NhentaiApplication :
    Application(),
    SingletonImageLoader.Factory,
    Configuration.Provider {

    @Inject
    @Named("mediaHttp")
    lateinit var mediaHttpClient: OkHttpClient

    @Inject
    lateinit var appStartup: AppStartup

    /**
     * Builds the download workers with Hilt.
     *
     * `@HiltWorker` constructor injection only works if WorkManager is told to ask
     * Hilt for the instances; without this the workers are instantiated reflectively
     * and their injected dependencies are null at runtime.
     */
    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .setMinimumLoggingLevel(if (BuildConfig.DEBUG) android.util.Log.DEBUG else android.util.Log.WARN)
            .build()

    override fun onCreate() {
        super.onCreate()
        appStartup.initialize()
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components {
                add(
                    coil3.network.okhttp.OkHttpNetworkFetcherFactory(
                        callFactory = { mediaHttpClient },
                    ),
                )
            }
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(context, MEMORY_CACHE_FRACTION)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(java.io.File(cacheDir, IMAGE_CACHE_DIR).toOkioPath())
                    .maxSizePercent(DISK_CACHE_FRACTION)
                    .build()
            }
            .crossfade(true)
            .build()

    private companion object {
        /** Thumbnails dominate; 25% of the app heap is plenty and leaves room for the reader. */
        const val MEMORY_CACHE_FRACTION = 0.25

        const val DISK_CACHE_FRACTION = 0.02

        const val IMAGE_CACHE_DIR = "image_cache"
    }
}
