package com.example.performance

import android.app.ActivityManager
import android.content.Context
import android.os.PowerManager
import android.provider.Settings

enum class WesalRamTier {
    LOW,
    STANDARD,
    HIGH,
}

data class WesalMemoryProfile(
    val tier: WesalRamTier,
    val memoryClassMb: Int,
    val largeMemoryClassMb: Int,
    val maxHeapMb: Long,
    val isLowRamDevice: Boolean,
    val coilMemoryPercent: Double,
    val coilDiskCacheBytes: Long,
    val coilAllowRgb565: Boolean,
    val coilDecodeParallelism: Int,
    val mediaBitmapCacheKb: Int,
    val initialChatWindowSize: Int,
    val chatChunkIncrement: Int,
    val firestoreCacheSizeBytes: Long,
    val reduceContinuousAnimations: Boolean,
) {
    companion object {
        @Volatile
        private var cached: WesalMemoryProfile? = null

        val Default = resolveForMetrics(
            isLowRamDevice = false,
            memoryClassMb = 256,
            largeMemoryClassMb = 256,
            maxHeapMb = 256L,
            isPowerSaveMode = false,
        )

        fun resolve(context: Context): WesalMemoryProfile {
            cached?.let { return it }
            val appCtx = context.applicationContext ?: context
            val am = runCatching {
                appCtx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            }.getOrNull()
            val pm = runCatching {
                appCtx.getSystemService(Context.POWER_SERVICE) as? PowerManager
            }.getOrNull()
            val maxHeapMb = (Runtime.getRuntime().maxMemory() / (1024L * 1024L)).coerceAtLeast(64L)
            val resolved = resolveForMetrics(
                isLowRamDevice = am?.isLowRamDevice == true,
                memoryClassMb = am?.memoryClass ?: 256,
                largeMemoryClassMb = am?.largeMemoryClass ?: 256,
                maxHeapMb = maxHeapMb,
                isPowerSaveMode = pm?.isPowerSaveMode == true,
            )
            cached = resolved
            return resolved
        }

        fun resolveOrDefault(context: Context?): WesalMemoryProfile =
            if (context != null) resolve(context) else (cached ?: Default)

        fun isSystemAnimatorDisabled(context: Context?): Boolean {
            val resolver = context?.applicationContext?.contentResolver
                ?: context?.contentResolver
                ?: return false
            return runCatching {
                Settings.Global.getFloat(
                    resolver,
                    Settings.Global.ANIMATOR_DURATION_SCALE,
                    1f,
                ) == 0f
            }.getOrDefault(false)
        }

        fun shouldReduceContinuousAnimations(context: Context?): Boolean {
            if (isSystemAnimatorDisabled(context)) return true
            val profile = resolveOrDefault(context)
            if (profile.tier == WesalRamTier.LOW || profile.reduceContinuousAnimations) return true
            val pm = context?.applicationContext?.let {
                runCatching { it.getSystemService(Context.POWER_SERVICE) as? PowerManager }.getOrNull()
            }
            return pm?.isPowerSaveMode == true
        }

        fun resolveForMetrics(
            isLowRamDevice: Boolean,
            memoryClassMb: Int,
            largeMemoryClassMb: Int,
            maxHeapMb: Long,
            isPowerSaveMode: Boolean,
        ): WesalMemoryProfile {
            val tier = when {
                isLowRamDevice || memoryClassMb <= 192 || maxHeapMb <= 220L -> WesalRamTier.LOW
                largeMemoryClassMb >= 384 && maxHeapMb >= 384L -> WesalRamTier.HIGH
                else -> WesalRamTier.STANDARD
            }
            return when (tier) {
                WesalRamTier.LOW -> WesalMemoryProfile(
                    tier = tier,
                    memoryClassMb = memoryClassMb,
                    largeMemoryClassMb = largeMemoryClassMb,
                    maxHeapMb = maxHeapMb,
                    isLowRamDevice = isLowRamDevice,
                    coilMemoryPercent = 0.11,
                    coilDiskCacheBytes = 24L * 1024L * 1024L,
                    coilAllowRgb565 = true,
                    coilDecodeParallelism = 2,
                    mediaBitmapCacheKb = 4 * 1024,
                    initialChatWindowSize = 30,
                    chatChunkIncrement = 25,
                    firestoreCacheSizeBytes = 40L * 1024L * 1024L,
                    reduceContinuousAnimations = true,
                )
                WesalRamTier.STANDARD -> WesalMemoryProfile(
                    tier = tier,
                    memoryClassMb = memoryClassMb,
                    largeMemoryClassMb = largeMemoryClassMb,
                    maxHeapMb = maxHeapMb,
                    isLowRamDevice = isLowRamDevice,
                    coilMemoryPercent = 0.18,
                    coilDiskCacheBytes = 64L * 1024L * 1024L,
                    coilAllowRgb565 = false,
                    coilDecodeParallelism = 3,
                    mediaBitmapCacheKb = 12 * 1024,
                    initialChatWindowSize = 45,
                    chatChunkIncrement = 35,
                    firestoreCacheSizeBytes = 100L * 1024L * 1024L,
                    reduceContinuousAnimations = isPowerSaveMode,
                )
                WesalRamTier.HIGH -> WesalMemoryProfile(
                    tier = tier,
                    memoryClassMb = memoryClassMb,
                    largeMemoryClassMb = largeMemoryClassMb,
                    maxHeapMb = maxHeapMb,
                    isLowRamDevice = isLowRamDevice,
                    coilMemoryPercent = 0.22,
                    coilDiskCacheBytes = 96L * 1024L * 1024L,
                    coilAllowRgb565 = false,
                    coilDecodeParallelism = 4,
                    mediaBitmapCacheKb = 20 * 1024,
                    initialChatWindowSize = 60,
                    chatChunkIncrement = 50,
                    firestoreCacheSizeBytes = 100L * 1024L * 1024L,
                    reduceContinuousAnimations = isPowerSaveMode,
                )
            }
        }
    }
}
