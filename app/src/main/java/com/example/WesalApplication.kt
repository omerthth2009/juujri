package com.example

import android.app.Application
import android.content.ComponentCallbacks2
import android.content.res.Configuration
import androidx.profileinstaller.ProfileInstaller
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import coil.request.CachePolicy
import com.example.core.storage.WesalStoragePaths
import com.example.data.ai.ensureAppCheckConfigured
import com.example.data.config.BackendConfigValidator
import com.example.data.firestore.FirestoreProvider
import com.example.data.media.MediaCompressor
import com.example.data.network.WesalHttpClients
import com.example.lifecycle.ErrorDomain
import com.example.lifecycle.WesalActivityLifecycleLogger
import com.example.lifecycle.WesalCrashlytics
import com.example.performance.WesalMemoryProfile
import java.util.concurrent.Executors

class WesalApplication : Application(), ImageLoaderFactory {

    @Volatile
    private var cachedImageLoader: ImageLoader? = null

    override fun onCreate() {
        super.onCreate()
        WesalCrashlytics.initialize(this)
        ensureAppCheckConfigured(this)
        val memProfile = WesalMemoryProfile.resolve(this)
        MediaCompressor.configureBitmapCacheForTier(
            maxKb = memProfile.mediaBitmapCacheKb,
            preferRgb565 = memProfile.coilAllowRgb565,
        )
        FirestoreProvider.configureRecommendedCacheSize(memProfile.firestoreCacheSizeBytes)

        registerActivityLifecycleCallbacks(WesalActivityLifecycleLogger)
        WesalActivityLifecycleLogger.installUncaughtExceptionLogger()

        // Offload XML/JSON startup validation & ART Baseline Profile installation off cold-start Main thread
        Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "wesal-app-warm").apply {
                isDaemon = true
                priority = Thread.MIN_PRIORITY
            }
        }.also { executor ->
            executor.execute {
                try {
                    val startupValidation = BackendConfigValidator.validateStartup(this@WesalApplication)
                    if (!startupValidation.isValid) {
                        WesalCrashlytics.logWarning(
                            domain = ErrorDomain.SYSTEM,
                            stage = "backend_config_startup",
                            message = startupValidation.errors.joinToString(separator = "; "),
                        )
                    }
                    runCatching {
                        ProfileInstaller.writeProfile(this@WesalApplication)
                    }
                    runCatching {
                        WesalStoragePaths.pruneTransientMediaCaches(this@WesalApplication)
                    }
                } finally {
                    executor.shutdown()
                }
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        WesalActivityLifecycleLogger.logApplicationConfigurationChange(newConfig)
    }

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        when {
            level >= ComponentCallbacks2.TRIM_MEMORY_MODERATE -> {
                MediaCompressor.clearBitmapCache()
                cachedImageLoader?.memoryCache?.clear()
            }
            level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL -> {
                MediaCompressor.clearBitmapCache()
                cachedImageLoader?.memoryCache?.trimMemory(level)
            }
            level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN ||
                level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> {
                MediaCompressor.trimBitmapCache()
                cachedImageLoader?.memoryCache?.trimMemory(level)
            }
        }
    }

    @Suppress("DEPRECATION")
    override fun onLowMemory() {
        super.onLowMemory()
        MediaCompressor.clearBitmapCache()
        cachedImageLoader?.memoryCache?.clear()
    }

    override fun newImageLoader(): ImageLoader {
        val memProfile = WesalMemoryProfile.resolve(this)
        return ImageLoader.Builder(this)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(memProfile.coilMemoryPercent)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(WesalStoragePaths.imageCacheDir(this))
                    .maxSizeBytes(memProfile.coilDiskCacheBytes)
                    .build()
            }
            .allowRgb565(memProfile.coilAllowRgb565)
            .bitmapFactoryMaxParallelism(memProfile.coilDecodeParallelism)
            .okHttpClient { WesalHttpClients.imageLoaderClient(BuildConfig.SUPABASE_URL) }
            .memoryCachePolicy(CachePolicy.ENABLED)
            .diskCachePolicy(CachePolicy.ENABLED)
            .respectCacheHeaders(false)
            .crossfade(160)
            .build()
            .also { cachedImageLoader = it }
    }
}
