package com.example.data.media

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.ShareCompat
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import com.example.R
import com.example.lifecycle.ErrorDomain
import com.example.lifecycle.WesalCrashlytics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

object ApkShareHelper {
    private const val TAG = "ApkShareHelper"
    const val APK_MIME_TYPE = "application/vnd.android.package-archive"
    private const val SHARED_FILES_DIR = "shared_files"
    private const val APK_PREFIX = "Wesal_v"

    suspend fun prepareShareableApkFile(context: Context): Result<File> = withContext(Dispatchers.IO) {
        try {
            val appContext = context.applicationContext
            val sourcePath = appContext.applicationInfo?.sourceDir
                ?.takeIf { it.isNotBlank() }
                ?: return@withContext Result.failure(IllegalStateException("تعذر تحديد مسار ملف التطبيق."))

            val sourceFile = File(sourcePath)
            if (!sourceFile.exists() || !sourceFile.canRead() || sourceFile.length() <= 0L) {
                return@withContext Result.failure(IllegalStateException("ملف APK غير متاح للمشاركة حالياً."))
            }

            val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                appContext.packageManager.getPackageInfo(
                    appContext.packageName,
                    PackageManager.PackageInfoFlags.of(0),
                )
            } else {
                @Suppress("DEPRECATION")
                appContext.packageManager.getPackageInfo(appContext.packageName, 0)
            }

            val rawVersionName = pkgInfo.versionName?.takeIf { it.isNotBlank() } ?: "1.0"
            val safeVersionName = rawVersionName.replace(Regex("[^A-Za-z0-9._-]"), "_")
            val versionCode = PackageInfoCompat.getLongVersionCode(pkgInfo)

            val shareDir = File(appContext.cacheDir, SHARED_FILES_DIR).apply { mkdirs() }
            val targetName = "${APK_PREFIX}${safeVersionName}_b${versionCode}.apk"
            val targetFile = File(shareDir, targetName)

            // Remove stale cached APK versions so cache stays clean
            shareDir.listFiles()?.forEach { existing ->
                if (existing.isFile &&
                    existing.name.startsWith(APK_PREFIX) &&
                    existing.name.endsWith(".apk") &&
                    existing.name != targetName
                ) {
                    runCatching { existing.delete() }
                }
            }

            if (!targetFile.exists() || targetFile.length() != sourceFile.length()) {
                val tempFile = File(shareDir, "$targetName.tmp")
                runCatching { if (tempFile.exists()) tempFile.delete() }
                try {
                    sourceFile.inputStream().use { input ->
                        tempFile.outputStream().use { output ->
                            MediaCompressor.streamCopyWithCancellation(input, output, bufferSize = DEFAULT_BUFFER_SIZE * 8)
                        }
                    }
                    MediaCompressor.safeReplaceFile(tempFile, targetFile).getOrThrow()
                } catch (t: Throwable) {
                    runCatching { tempFile.delete() }
                    throw t
                }
            }

            Result.success(targetFile)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed to prepare APK for sharing", e)
            WesalCrashlytics.reportError(
                domain = ErrorDomain.SYSTEM,
                stage = "apk_share_prepare",
                throwable = e,
            )
            Result.failure(e)
        }
    }

    fun buildOfficialApkShareIntent(context: Context, apkFile: File): Intent {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile,
        )
        val appName = runCatching { context.getString(R.string.app_name) }.getOrDefault("وصال")
        val chooserTitle = runCatching {
            context.getString(R.string.share_app_apk_chooser_title, appName)
        }.getOrDefault("مشاركة ملف تطبيق $appName (APK)")

        val activity = context.findActivity()
        val builder = if (activity != null) {
            ShareCompat.IntentBuilder(activity)
        } else {
            ShareCompat.IntentBuilder(context)
        }

        return builder
            .setType(APK_MIME_TYPE)
            .setStream(uri)
            .setChooserTitle(chooserTitle)
            .createChooserIntent()
            .apply {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                if (activity == null) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
    }

    suspend fun shareAppApk(context: Context): Result<Unit> {
        val fileResult = prepareShareableApkFile(context)
        val apkFile = fileResult.getOrElse { return Result.failure(it) }
        return try {
            val chooserIntent = buildOfficialApkShareIntent(context, apkFile)
            context.startActivity(chooserIntent)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed to open Android Sharesheet for APK", e)
            WesalCrashlytics.reportError(
                domain = ErrorDomain.SYSTEM,
                stage = "apk_share_launch",
                throwable = e,
            )
            Result.failure(e)
        }
    }

    private tailrec fun Context.findActivity(): Activity? = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
}
