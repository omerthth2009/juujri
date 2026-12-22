package com.example.core.storage

import android.content.Context
import java.io.File

/**
 * Core storage path registry and bounded transient cache hygiene utilities.
 *
 * Package `com.example.core.storage` owns canonical app cache subdirectory names and safe
 * startup/logout cleanup routines shared across `data` and `ui/viewmodel`.
 */
object WesalStoragePaths {
    const val DIR_VOICE_RECORDINGS = "voice_recordings"
    const val DIR_VOICE_CACHE = "voice_cache"
    const val DIR_STAGED_MEDIA = "staged_media"
    const val DIR_MEDIA_CACHE = "media_cache"
    const val DIR_VIDEO_CACHE = "video_cache"
    const val DIR_AVATAR_UPLOADS = "avatar_uploads"
    const val DIR_STORY_UPLOADS = "story_uploads"
    const val DIR_SHARED_FILES = "shared_files"
    const val DIR_IMAGE_CACHE = "wesal_image_cache"
    const val FILE_VOICE_PREVIEW_TEMP = "voice_preview_temp.m4a"

    private const val STALE_TEMP_AGE_MS = 24L * 60L * 60L * 1000L
    private const val STALE_PREVIEW_AGE_MS = 60L * 60L * 1000L
    private const val VOICE_CACHE_MAX_FILES = 40
    private const val VOICE_CACHE_KEEP_COUNT = 30

    private val transientCacheSubdirs = listOf(
        DIR_VOICE_CACHE,
        DIR_VOICE_RECORDINGS,
        DIR_STAGED_MEDIA,
        DIR_MEDIA_CACHE,
        DIR_VIDEO_CACHE,
        DIR_AVATAR_UPLOADS,
        DIR_STORY_UPLOADS,
        DIR_SHARED_FILES,
    )

    private val ephemeralUploadSubdirs = listOf(
        DIR_VOICE_RECORDINGS,
        DIR_STAGED_MEDIA,
        DIR_SHARED_FILES,
        DIR_AVATAR_UPLOADS,
        DIR_STORY_UPLOADS,
    )

    fun voiceRecordingsDir(context: Context): File =
        File(context.cacheDir, DIR_VOICE_RECORDINGS).apply { mkdirs() }

    fun voiceCacheDir(context: Context): File =
        File(context.cacheDir, DIR_VOICE_CACHE).apply { mkdirs() }

    fun voicePreviewTempFile(context: Context): File =
        File(context.cacheDir, FILE_VOICE_PREVIEW_TEMP)

    fun sharedFilesDir(context: Context): File =
        File(context.cacheDir, DIR_SHARED_FILES).apply { mkdirs() }

    fun mediaCacheDir(context: Context): File =
        File(context.cacheDir, DIR_MEDIA_CACHE).apply { mkdirs() }

    fun imageCacheDir(context: Context): File =
        File(context.cacheDir, DIR_IMAGE_CACHE)

    /**
     * Removes orphaned temporary upload/share files older than 24h and trims voice note cache
     * to a bounded file count without disturbing active in-session caches.
     */
    fun pruneTransientMediaCaches(
        context: Context,
        nowMs: Long = System.currentTimeMillis(),
    ): Int {
        var deletedCount = 0
        val cacheRoot = context.cacheDir ?: return 0

        val previewFile = File(cacheRoot, FILE_VOICE_PREVIEW_TEMP)
        if (previewFile.isFile && (nowMs - previewFile.lastModified()) > STALE_PREVIEW_AGE_MS) {
            if (runCatching { previewFile.delete() }.getOrDefault(false)) deletedCount++
        }

        ephemeralUploadSubdirs.forEach { dirName ->
            val dir = File(cacheRoot, dirName)
            if (dir.isDirectory) {
                dir.listFiles()?.forEach { entry ->
                    if (entry.isFile && (nowMs - entry.lastModified()) > STALE_TEMP_AGE_MS) {
                        if (runCatching { entry.delete() }.getOrDefault(false)) deletedCount++
                    } else if (entry.isDirectory) {
                        entry.listFiles()?.forEach { nested ->
                            if (nested.isFile && (nowMs - nested.lastModified()) > STALE_TEMP_AGE_MS) {
                                if (runCatching { nested.delete() }.getOrDefault(false)) deletedCount++
                            }
                        }
                    }
                }
            }
        }

        val mediaDir = File(cacheRoot, DIR_MEDIA_CACHE)
        if (mediaDir.isDirectory) {
            mediaDir.listFiles()?.forEach { file ->
                if (file.isFile && file.name.endsWith(".tmp") && (nowMs - file.lastModified()) > STALE_TEMP_AGE_MS) {
                    if (runCatching { file.delete() }.getOrDefault(false)) deletedCount++
                }
            }
        }

        deletedCount += capDirectoryFileCount(
            dir = File(cacheRoot, DIR_VOICE_CACHE),
            maxFiles = VOICE_CACHE_MAX_FILES,
            keepNewestCount = VOICE_CACHE_KEEP_COUNT,
        )
        return deletedCount
    }

    fun capDirectoryFileCount(
        dir: File,
        maxFiles: Int = VOICE_CACHE_MAX_FILES,
        keepNewestCount: Int = VOICE_CACHE_KEEP_COUNT,
    ): Int {
        if (!dir.isDirectory) return 0
        val files = dir.listFiles()?.filter { it.isFile } ?: return 0
        if (files.size <= maxFiles) return 0
        var removed = 0
        files.sortedBy { it.lastModified() }
            .take((files.size - keepNewestCount).coerceAtLeast(0))
            .forEach { file ->
                if (runCatching { file.delete() }.getOrDefault(false)) removed++
            }
        return removed
    }

    /**
     * Deletes transient user-session media caches on account switch or account deletion.
     * When [departingUid] is supplied, only legacy flat files and that account's scoped
     * `staged_media/<uid>/` subdirectory are deleted so other accounts' staged media survive.
     */
    fun clearTransientMediaCaches(context: Context, departingUid: String? = null) {
        val cacheRoot = context.cacheDir ?: return
        val safeUid = departingUid?.trim()
            ?.replace(Regex("[^A-Za-z0-9_\\-]"), "_")
            ?.take(64)
            ?.takeIf { it.isNotEmpty() }
        transientCacheSubdirs.forEach { dirName ->
            if (dirName == DIR_STAGED_MEDIA && safeUid != null) {
                val stagedRoot = File(cacheRoot, DIR_STAGED_MEDIA)
                if (stagedRoot.isDirectory) {
                    stagedRoot.listFiles()?.forEach { entry ->
                        when {
                            entry.isFile -> runCatching { entry.delete() }
                            entry.isDirectory && entry.name == safeUid -> runCatching { entry.deleteRecursively() }
                        }
                    }
                }
            } else {
                runCatching { File(cacheRoot, dirName).deleteRecursively() }
            }
        }
        runCatching { File(cacheRoot, FILE_VOICE_PREVIEW_TEMP).delete() }
    }
}
