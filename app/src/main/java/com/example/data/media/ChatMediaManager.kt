package com.example.data.media

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Base64
import android.webkit.MimeTypeMap
import androidx.compose.runtime.Immutable
import androidx.core.content.FileProvider
import com.example.data.model.Message
import com.example.data.model.MessageType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.Locale
import java.util.UUID

enum class MediaAttachmentKind {
    IMAGE,
    VIDEO,
}

data class StagedChatMedia(
    val localId: String,
    val sourceUri: Uri,
    val stagedFilePath: String,
    val thumbnailFilePath: String?,
    val kind: MediaAttachmentKind,
    val fileName: String,
    val mimeType: String,
    val fileSizeBytes: Long,
    val width: Int,
    val height: Int,
    val durationMs: Long,
    val originalFileSizeBytes: Long = fileSizeBytes,
    val wasCompressed: Boolean = false,
    val ownerUid: String = "",
)

data class StagedChatFile(
    val localId: String,
    val sourceUri: Uri,
    val stagedFilePath: String,
    val fileName: String,
    val mimeType: String,
    val fileSizeBytes: Long,
    val ownerUid: String = "",
)

enum class UploadPhase {
    PREPARING,
    HANDSHAKE,
    UPLOADING,
    FINALIZING,
}

@Immutable
data class MediaUploadProgress(
    val outboxId: String,
    val fraction: Float,
    val bytesTransferred: Long,
    val totalBytes: Long,
    val phaseLabel: String,
    val isIndeterminate: Boolean = false,
    val phase: UploadPhase = UploadPhase.UPLOADING,
) {
    companion object {
        fun computeHonestFraction(bytesTransferred: Long, totalBytes: Long): Float? {
            if (totalBytes <= 0L) return null
            return (bytesTransferred.toDouble() / totalBytes.toDouble())
                .toFloat()
                .coerceIn(0f, 1f)
        }

        fun handshake(
            outboxId: String,
            totalBytes: Long,
            phaseLabel: String,
        ): MediaUploadProgress = MediaUploadProgress(
            outboxId = outboxId,
            fraction = 0f,
            bytesTransferred = 0L,
            totalBytes = totalBytes.coerceAtLeast(0L),
            phaseLabel = phaseLabel,
            isIndeterminate = true,
            phase = UploadPhase.HANDSHAKE,
        )

        fun uploading(
            outboxId: String,
            bytesTransferred: Long,
            totalBytes: Long,
            phaseLabel: String,
        ): MediaUploadProgress {
            val safeTransferred = bytesTransferred.coerceAtLeast(0L)
            val safeTotal = totalBytes.coerceAtLeast(0L)
            val computed = computeHonestFraction(safeTransferred, safeTotal)
            return MediaUploadProgress(
                outboxId = outboxId,
                fraction = computed ?: 0f,
                bytesTransferred = safeTransferred,
                totalBytes = safeTotal,
                phaseLabel = phaseLabel,
                isIndeterminate = computed == null,
                phase = UploadPhase.UPLOADING,
            )
        }

        fun finalizing(
            outboxId: String,
            totalBytes: Long,
            phaseLabel: String = "جارٍ تأكيد الإرسال…",
        ): MediaUploadProgress = MediaUploadProgress(
            outboxId = outboxId,
            fraction = 1f,
            bytesTransferred = totalBytes.coerceAtLeast(0L),
            totalBytes = totalBytes.coerceAtLeast(0L),
            phaseLabel = phaseLabel,
            isIndeterminate = true,
            phase = UploadPhase.FINALIZING,
        )
    }
}

object ChatMediaManager {

    const val MAX_CHAT_MEDIA_BYTES: Long = 30L * 1024L * 1024L // 31,457,280 bytes (30 MB)

    val SUPPORTED_IMAGE_MIME_TYPES: Set<String> = setOf(
        "image/jpeg",
        "image/jpg",
        "image/png",
        "image/webp",
        "image/heic",
        "image/heif",
        "image/gif",
    )

    val SUPPORTED_VIDEO_MIME_TYPES: Set<String> = setOf(
        "video/mp4",
        "video/x-m4v",
        "video/3gpp",
        "video/webm",
        "video/quicktime",
        "video/x-matroska",
        "video/mpeg",
    )

    private val EXTENSION_TO_MIME: Map<String, String> = mapOf(
        "jpg" to "image/jpeg",
        "jpeg" to "image/jpeg",
        "png" to "image/png",
        "webp" to "image/webp",
        "heic" to "image/heic",
        "heif" to "image/heif",
        "gif" to "image/gif",
        "mp4" to "video/mp4",
        "m4v" to "video/x-m4v",
        "3gp" to "video/3gpp",
        "3gpp" to "video/3gpp",
        "webm" to "video/webm",
        "mov" to "video/quicktime",
        "mkv" to "video/x-matroska",
        "mpeg" to "video/mpeg",
        "mpg" to "video/mpeg",
    )

    fun formatReadableSize(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        return when {
            safe >= 1024L * 1024L -> {
                val mb = safe.toDouble() / (1024.0 * 1024.0)
                String.format(Locale.US, "%.1f MB", mb)
            }
            safe >= 1024L -> {
                val kb = (safe / 1024L).coerceAtLeast(1L)
                "$kb KB"
            }
            else -> "$safe B"
        }
    }

    fun formatDurationLabel(durationMs: Long): String {
        val totalSeconds = (durationMs / 1000L).coerceAtLeast(0L)
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    fun validateFileSizeBytes(sizeBytes: Long?): Result<Unit> {
        if (sizeBytes == null || sizeBytes < 0L) return Result.success(Unit)
        if (sizeBytes == 0L) {
            return Result.failure(IllegalArgumentException("الملف المختار فارغ أو غير قابل للقراءة"))
        }
        if (sizeBytes > MAX_CHAT_MEDIA_BYTES) {
            return Result.failure(
                IllegalArgumentException(
                    "حجم الملف (${formatReadableSize(sizeBytes)}) يتجاوز الحد الأقصى المسموح به وهو 30 MB لكل ملف"
                )
            )
        }
        return Result.success(Unit)
    }

    fun resolveMimeAndKind(
        rawMime: String?,
        fileName: String?,
        forcedKind: MediaAttachmentKind? = null,
    ): Pair<String, MediaAttachmentKind>? {
        val cleanedMime = rawMime?.trim()?.lowercase(Locale.US)?.takeIf { it.isNotBlank() && it != "*/*" }
        val ext = fileName
            ?.substringAfterLast('.', "")
            ?.trim()
            ?.lowercase(Locale.US)
            ?.takeIf { it.isNotBlank() }
        val candidateMime = when {
            cleanedMime != null && (cleanedMime.startsWith("image/") || cleanedMime.startsWith("video/")) ->
                if (cleanedMime == "image/jpg") "image/jpeg" else cleanedMime
            ext != null && EXTENSION_TO_MIME.containsKey(ext) -> EXTENSION_TO_MIME[ext]
            cleanedMime == "application/octet-stream" && ext != null -> EXTENSION_TO_MIME[ext]
            else -> null
        }

        if (candidateMime != null) {
            if (candidateMime == "image/svg+xml") return null
            if (candidateMime in SUPPORTED_IMAGE_MIME_TYPES || candidateMime.startsWith("image/")) {
                if (forcedKind == MediaAttachmentKind.VIDEO) return null
                return candidateMime to MediaAttachmentKind.IMAGE
            }
            if (candidateMime in SUPPORTED_VIDEO_MIME_TYPES || candidateMime.startsWith("video/")) {
                if (forcedKind == MediaAttachmentKind.IMAGE) return null
                return candidateMime to MediaAttachmentKind.VIDEO
            }
            return null
        }

        return when (forcedKind) {
            MediaAttachmentKind.IMAGE -> "image/jpeg" to MediaAttachmentKind.IMAGE
            MediaAttachmentKind.VIDEO -> "video/mp4" to MediaAttachmentKind.VIDEO
            null -> null
        }
    }

    fun extensionForMime(mimeType: String?, fallbackKind: MediaAttachmentKind? = null): String {
        val clean = mimeType?.trim()?.lowercase(Locale.US)
        return when (clean) {
            "image/jpeg", "image/jpg" -> "jpg"
            "image/png" -> "png"
            "image/webp" -> "webp"
            "image/heic" -> "heic"
            "image/heif" -> "heif"
            "image/gif" -> "gif"
            "video/mp4", "video/x-m4v" -> "mp4"
            "video/3gpp" -> "3gp"
            "video/webm" -> "webm"
            "video/quicktime" -> "mov"
            "video/x-matroska" -> "mkv"
            "video/mpeg" -> "mpeg"
            else -> {
                val mapped = clean?.let { MimeTypeMap.getSingleton().getExtensionFromMimeType(it) }
                mapped?.takeIf { it.isNotBlank() } ?: when (fallbackKind) {
                    MediaAttachmentKind.VIDEO -> "mp4"
                    else -> "jpg"
                }
            }
        }
    }

    fun sanitizeStorageFileName(rawName: String?, fallbackBase: String, ext: String): String {
        val cleaned = rawName
            ?.substringAfterLast('/')
            ?.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            ?.trim('_', '.')
            ?.take(80)
            .orEmpty()
        if (cleaned.isNotBlank() && cleaned.contains('.')) {
            return cleaned
        }
        val base = cleaned.ifBlank { fallbackBase }
        return "$base.$ext"
    }

    private val SAFE_OWNER_UID_REGEX = Regex("[^A-Za-z0-9_\\-]")

    fun stagedMediaDir(context: Context, ownerUid: String? = null): File {
        val baseDir = File(context.cacheDir, "staged_media")
        val cleanUid = ownerUid?.trim()?.replace(SAFE_OWNER_UID_REGEX, "_")?.take(64)?.takeIf { it.isNotEmpty() }
        val targetDir = if (cleanUid != null) File(baseDir, cleanUid) else baseDir
        targetDir.mkdirs()
        return targetDir
    }

    /**
     * Resolves the app cache root directory for both legacy flat `cache/staged_media/<file>` and
     * account-scoped `cache/staged_media/<uid>/<file>` paths.
     */
    fun resolveStagedCacheRoot(file: File, expectedDirNames: Set<String> = setOf("staged_media")): File? {
        val parent = file.parentFile ?: return null
        if (parent.name in expectedDirNames) return parent.parentFile
        val grandParent = parent.parentFile ?: return null
        if (grandParent.name in expectedDirNames) return grandParent.parentFile
        return null
    }

    fun isPathOwnedByAccount(
        filePath: String?,
        ownerUid: String?,
        allowLegacyFlat: Boolean = false,
    ): Boolean {
        if (filePath.isNullOrBlank()) return false
        val cleanUid = ownerUid?.trim()?.replace(SAFE_OWNER_UID_REGEX, "_")?.take(64)?.takeIf { it.isNotEmpty() }
            ?: return false
        val rawFile = File(filePath)
        val file = runCatching { rawFile.canonicalFile }.getOrElse { rawFile }
        val parent = file.parentFile ?: return false
        val grandParent = parent.parentFile
        if (grandParent?.name == "staged_media") {
            return parent.name == cleanUid
        }
        if (parent.name == "staged_media") {
            return allowLegacyFlat
        }
        return false
    }

    suspend fun inspectAndStageMediaUri(
        context: Context,
        uri: Uri,
        forcedKind: MediaAttachmentKind? = null,
        ownerUid: String? = null,
    ): Result<StagedChatMedia> = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            var queriedName: String? = null
            var queriedSize: Long? = null

            runCatching {
                resolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                    null,
                    null,
                    null,
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                            queriedName = cursor.getString(nameIdx)
                        }
                        if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                            queriedSize = cursor.getLong(sizeIdx)
                        }
                    }
                }
            }

            if (queriedName.isNullOrBlank()) {
                queriedName = uri.lastPathSegment?.substringAfterLast('/')
            }

            if (queriedSize.let { it == null || it < 0L }) {
                runCatching {
                    resolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                        if (afd.length >= 0L) queriedSize = afd.length
                    }
                }
            }
            if (queriedSize.let { it == null || it < 0L } && uri.scheme == "file") {
                uri.path?.let { path ->
                    val local = File(path)
                    if (local.exists()) queriedSize = local.length()
                }
            }

            val rawMime = resolver.getType(uri)
            val initialMimePair = resolveMimeAndKind(rawMime, queriedName, forcedKind)

            // Pre-validate declared size before reading/copying bytes so huge files fail fast.
            validateFileSizeBytes(queriedSize).getOrThrow()

            val localId = UUID.randomUUID().toString().replace("-", "").take(16)
            val cleanOwnerUid = ownerUid?.trim().orEmpty()
            val stagedDir = stagedMediaDir(context, cleanOwnerUid)
            val tempExt = initialMimePair?.let { extensionForMime(it.first, it.second) } ?: "bin"
            val initialStagedFile = File(stagedDir, "${localId}.$tempExt")

            val inputStream: InputStream = runCatching { resolver.openInputStream(uri) }.getOrNull()
                ?: throw IllegalStateException("تعذر فتح الملف المختار. قد يكون غير متاح محلياً")

            var totalBytes = 0L
            val callerContext = currentCoroutineContext()
            try {
                inputStream.use { input ->
                    FileOutputStream(initialStagedFile).use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var zeroReadCount = 0
                        while (true) {
                            callerContext.ensureActive()
                            val read = input.read(buffer)
                            if (read == -1) break
                            if (read == 0) {
                                zeroReadCount++
                                if (zeroReadCount > 32) {
                                    throw IOException("Media input stream stalled returning 0 bytes")
                                }
                                continue
                            }
                            zeroReadCount = 0
                            totalBytes += read
                            if (totalBytes > MAX_CHAT_MEDIA_BYTES) {
                                throw IllegalArgumentException(
                                    "حجم الملف يتجاوز الحد الأقصى المسموح به وهو 30 MB لكل ملف"
                                )
                            }
                            output.write(buffer, 0, read)
                        }
                        output.flush()
                    }
                }
            } catch (t: Throwable) {
                runCatching { initialStagedFile.delete() }
                throw t
            }

            if (totalBytes <= 0L || !initialStagedFile.exists() || initialStagedFile.length() <= 0L) {
                runCatching { initialStagedFile.delete() }
                throw IllegalArgumentException("الملف المختار فارغ أو تعذرت قراءته")
            }

            val (mimeType, kind) = initialMimePair ?: probeStagedMediaKind(initialStagedFile, forcedKind) ?: run {
                runCatching { initialStagedFile.delete() }
                throw IllegalArgumentException(
                    "صيغة الملف غير مدعومة. الصيغ المدعومة للصور (JPEG, PNG, WebP) وللفيديو (MP4)"
                )
            }

            val ext = extensionForMime(mimeType, kind)
            val stagedFile = if (tempExt != ext) {
                val renamed = File(stagedDir, "${localId}.$ext")
                if (initialStagedFile.renameTo(renamed)) renamed else initialStagedFile
            } else {
                initialStagedFile
            }
            val safeFileName = sanitizeStorageFileName(
                rawName = queriedName,
                fallbackBase = if (kind == MediaAttachmentKind.VIDEO) "video_$localId" else "image_$localId",
                ext = ext,
            )

            val authoritativeSize = stagedFile.length()
            validateFileSizeBytes(authoritativeSize).onFailure {
                runCatching { stagedFile.delete() }
            }.getOrThrow()

            val thumbFile = File(stagedDir, "thumb_${localId}.jpg")
            var finalStagedFile = stagedFile
            var finalMimeType = mimeType
            var finalFileName = safeFileName
            var finalSizeBytes = authoritativeSize
            var wasCompressed = false
            var width = 0
            var height = 0
            var durationMs = 0L

            if (kind == MediaAttachmentKind.IMAGE) {
                val compressed = MediaCompressor.compressImageFileForUpload(
                    sourceFile = stagedFile,
                    destDir = stagedDir,
                    fileBaseName = localId,
                    sourceMimeType = mimeType,
                    maxDimension = MediaCompressor.CHAT_IMAGE_MAX_DIMENSION,
                    initialQuality = MediaCompressor.CHAT_IMAGE_DEFAULT_QUALITY,
                    maxBytes = MAX_CHAT_MEDIA_BYTES,
                ).getOrElse { err ->
                    runCatching { stagedFile.delete() }
                    runCatching { thumbFile.delete() }
                    throw err
                }
                if (compressed.file.absolutePath != stagedFile.absolutePath) {
                    runCatching { stagedFile.delete() }
                }
                finalStagedFile = compressed.file
                finalMimeType = compressed.mimeType
                finalSizeBytes = compressed.compressedBytes
                val compressedExt = extensionForMime(finalMimeType, MediaAttachmentKind.IMAGE)
                val baseName = safeFileName.substringBeforeLast('.').ifBlank { "image_$localId" }
                finalFileName = sanitizeStorageFileName("$baseName.$compressedExt", "image_$localId", compressedExt)
                wasCompressed = compressed.wasDownscaled || compressed.compressedBytes < compressed.originalBytes

                extractImageDimensionsAndThumb(finalStagedFile, thumbFile)
                width = compressed.width
                height = compressed.height
                if (width <= 0 || height <= 0) {
                    runCatching { finalStagedFile.delete() }
                    runCatching { thumbFile.delete() }
                    throw IllegalArgumentException("تعذرت قراءة بيانات الصورة المختارة")
                }
            } else {
                val meta = extractVideoMetadataAndThumb(stagedFile, thumbFile)
                width = meta.first
                height = meta.second
                durationMs = meta.third
            }

            val validThumbPath = if (thumbFile.exists() && thumbFile.length() > 0L) {
                thumbFile.absolutePath
            } else {
                runCatching { thumbFile.delete() }
                null
            }

            StagedChatMedia(
                localId = localId,
                sourceUri = uri,
                stagedFilePath = finalStagedFile.absolutePath,
                thumbnailFilePath = validThumbPath,
                kind = kind,
                fileName = finalFileName,
                mimeType = finalMimeType,
                fileSizeBytes = finalSizeBytes,
                width = width,
                height = height,
                durationMs = durationMs,
                originalFileSizeBytes = authoritativeSize,
                wasCompressed = wasCompressed,
                ownerUid = cleanOwnerUid,
            )
        }
    }

    private fun extractImageDimensionsAndThumb(sourceFile: File, destThumbFile: File): Pair<Int, Int> {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(sourceFile.absolutePath, bounds)
        val rawW = bounds.outWidth
        val rawH = bounds.outHeight
        if (rawW <= 0 || rawH <= 0) return 0 to 0

        val orientation = runCatching {
            ExifInterface(sourceFile.absolutePath)
                .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        val rotatedDims = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90,
            ExifInterface.ORIENTATION_ROTATE_270,
            ExifInterface.ORIENTATION_TRANSPOSE,
            ExifInterface.ORIENTATION_TRANSVERSE -> rawH to rawW
            else -> rawW to rawH
        }

        // Generate bounded thumbnail (max 480px) without loading full multi-megapixel bitmap
        runCatching {
            val targetMax = 480
            var inSampleSize = 1
            while (maxOf(rawW / inSampleSize, rawH / inSampleSize) > targetMax * 2) {
                inSampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { this.inSampleSize = inSampleSize }
            val sampled = BitmapFactory.decodeFile(sourceFile.absolutePath, decodeOpts) ?: return@runCatching
            val oriented = applyExifRotation(sampled, orientation)
            val scaled = scaleBitmapDown(oriented, targetMax)
            if (scaled !== oriented) oriented.recycle()
            if (oriented !== sampled) sampled.recycle()
            FileOutputStream(destThumbFile).use { out ->
                scaled.compress(Bitmap.CompressFormat.JPEG, 78, out)
                out.flush()
            }
            scaled.recycle()
        }

        return rotatedDims
    }

    private fun applyExifRotation(bitmap: Bitmap, orientation: Int): Bitmap {
        val degrees = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> return bitmap
        }
        val matrix = Matrix().apply { postRotate(degrees) }
        return runCatching {
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        }.getOrDefault(bitmap)
    }

    private fun extractVideoMetadataAndThumb(sourceFile: File, destThumbFile: File): Triple<Int, Int, Long> {
        var width = 0
        var height = 0
        var durationMs = 0L
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(sourceFile.absolutePath)
            val rawW = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val rawH = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val rot = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L

            if (rot == 90 || rot == 270) {
                width = rawH
                height = rawW
            } else {
                width = rawW
                height = rawH
            }

            val frame = retriever.getFrameAtTime(500_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.getFrameAtTime(-1L)
            if (frame != null) {
                if (width <= 0 || height <= 0) {
                    width = frame.width
                    height = frame.height
                }
                val scaled = scaleBitmapDown(frame, 480)
                FileOutputStream(destThumbFile).use { out ->
                    scaled.compress(Bitmap.CompressFormat.JPEG, 78, out)
                    out.flush()
                }
                if (scaled !== frame) scaled.recycle()
                frame.recycle()
            }
        } catch (_: Throwable) {
            // Keep graceful defaults if codec metadata is partial
        } finally {
            runCatching { retriever.release() }
        }
        return Triple(width, height, durationMs)
    }

    private fun scaleBitmapDown(src: Bitmap, maxDimension: Int): Bitmap {
        val maxSide = maxOf(src.width, src.height)
        if (maxSide <= maxDimension || maxSide <= 0) return src
        val ratio = maxDimension.toFloat() / maxSide.toFloat()
        val w = (src.width * ratio).toInt().coerceAtLeast(1)
        val h = (src.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(src, w, h, true)
    }

    fun cleanupStagedFiles(stagedFilePath: String?, thumbnailFilePath: String?) {
        if (!stagedFilePath.isNullOrBlank()) {
            runCatching { File(stagedFilePath).delete() }
        }
        if (!thumbnailFilePath.isNullOrBlank()) {
            runCatching { File(thumbnailFilePath).delete() }
        }
    }

    /**
     * Idempotently deletes staged files only if they are not referenced by any active outbox
     * message, upload operation, or in-flight enqueue step.
     */
    fun cleanupStagedFilesIfUnreferenced(
        stagedFilePath: String?,
        thumbnailFilePath: String?,
        protectedPaths: Set<String>,
    ) {
        val normalizedProtected = if (protectedPaths.isEmpty()) {
            emptySet()
        } else {
            protectedPaths.flatMap { raw ->
                val f = File(raw)
                listOfNotNull(f.absolutePath, runCatching { f.canonicalPath }.getOrNull())
            }.toSet()
        }
        fun deleteIfSafe(path: String?) {
            if (path.isNullOrBlank()) return
            val file = File(path)
            val abs = file.absolutePath
            val canon = runCatching { file.canonicalPath }.getOrNull()
            if (abs in normalizedProtected || (canon != null && canon in normalizedProtected)) return
            runCatching { if (file.exists()) file.delete() }
        }
        deleteIfSafe(stagedFilePath)
        deleteIfSafe(thumbnailFilePath)
    }

    fun promoteStagedFileToMediaCache(
        context: Context,
        stagedFilePath: String,
        cacheKey: String,
        extension: String,
    ): File? = runCatching {
        val src = File(stagedFilePath)
        if (!src.exists() || src.length() <= 0L) return null
        val cacheDir = File(context.cacheDir, "media_cache").apply { mkdirs() }
        val safeKey = cacheKey.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val dest = File(cacheDir, "${safeKey}.${extension.ifBlank { "bin" }}")
        MediaCompressor.writeStreamAtomicallyToFile(dest) { out ->
            src.inputStream().use { input -> MediaCompressor.streamCopyWithCancellation(input, out, bufferSize = 32 * 1024) }
        }.getOrThrow()
    }.getOrNull()

    fun cachedMediaFileIfExists(
        context: Context,
        cacheKey: String,
        extension: String,
    ): File? {
        val cacheDir = File(context.cacheDir, "media_cache")
        val safeKey = cacheKey.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val candidate = File(cacheDir, "${safeKey}.${extension.ifBlank { "bin" }}")
        return if (candidate.exists() && candidate.length() > 0L) candidate else null
    }

    suspend fun resolvePlayableOrViewableFile(
        context: Context,
        cacheKey: String,
        mediaUrl: String?,
        storagePath: String?,
        fallbackBase64: String? = null,
        mimeType: String? = null,
        fallbackKind: MediaAttachmentKind = MediaAttachmentKind.IMAGE,
        storageRepository: SupabaseStorageRepository = SupabaseStorageRepository.getInstance(),
        chatId: String? = null,
        messageId: String? = null,
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val ext = extensionForMime(mimeType, fallbackKind)
            val cacheDir = File(context.cacheDir, "media_cache").apply { mkdirs() }
            val safeKey = cacheKey.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val targetFile = File(cacheDir, "${safeKey}.$ext")
            if (targetFile.exists() && targetFile.length() > 0L) {
                return@runCatching targetFile
            }

            var remoteError: Throwable? = null
            if (!mediaUrl.isNullOrBlank() || !storagePath.isNullOrBlank()) {
                val downloadResult = storageRepository.downloadToFile(
                    storagePath = storagePath,
                    mediaUrl = mediaUrl,
                    destFile = targetFile,
                    chatId = chatId,
                    messageId = messageId,
                )
                val downloaded = downloadResult.getOrNull()
                if (downloaded != null && downloaded.exists() && downloaded.length() > 0L) {
                    return@runCatching downloaded
                }
                remoteError = downloadResult.exceptionOrNull()
            }

            // Legacy Base64 fallback for historical messages only
            if (!fallbackBase64.isNullOrBlank()) {
                val bytes = Base64.decode(fallbackBase64, Base64.DEFAULT)
                if (bytes.isNotEmpty()) {
                    return@runCatching MediaCompressor.writeStreamAtomicallyToFile(targetFile) { out ->
                        out.write(bytes)
                    }.getOrThrow()
                }
            }

            throw (remoteError ?: IllegalStateException("تعذر تحميل الوسائط من التخزين السحابي"))
        }
    }

    suspend fun resolveFreshDownloadUrl(
        mediaUrl: String?,
        storagePath: String?,
        forceRefresh: Boolean = false,
        storageRepository: SupabaseStorageRepository = SupabaseStorageRepository.getInstance(),
        chatId: String? = null,
        messageId: String? = null,
    ): String? = withContext(Dispatchers.IO) {
        if (!forceRefresh && !mediaUrl.isNullOrBlank()) return@withContext mediaUrl
        val cleanPath = storagePath?.trim()?.takeIf { it.isNotBlank() }
        if (cleanPath != null) {
            return@withContext storageRepository.createSignedDownloadUrl(
                storagePath = cleanPath,
                forceRefresh = true,
                chatId = chatId,
                messageId = messageId,
            ).getOrNull()
        }
        mediaUrl?.takeIf { it.isNotBlank() }
    }

    suspend fun saveChatMediaToGallery(
        context: Context,
        message: Message,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val isVideo = message.resolvedType() == MessageType.VIDEO
            val kind = if (isVideo) MediaAttachmentKind.VIDEO else MediaAttachmentKind.IMAGE
            val cacheKey = "msg_${message.effectiveMessageId()}"
            val localFile = resolvePlayableOrViewableFile(
                context = context,
                cacheKey = cacheKey,
                mediaUrl = message.mediaUrl,
                storagePath = message.storagePath,
                fallbackBase64 = message.mediaBase64,
                mimeType = message.mimeType,
                fallbackKind = kind,
                chatId = message.chatId,
                messageId = message.effectiveMessageId(),
            ).getOrThrow()

            val ext = extensionForMime(message.mimeType, kind)
            val mime = message.mimeType?.takeIf { it.isNotBlank() }
                ?: if (isVideo) "video/mp4" else "image/jpeg"
            val displayName = sanitizeStorageFileName(
                rawName = message.fileName,
                fallbackBase = "wesal_${message.effectiveMessageId().take(12)}",
                ext = ext,
            )

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val collection = if (isVideo) {
                    MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                } else {
                    MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                }
                val relDir = if (isVideo) {
                    "${Environment.DIRECTORY_MOVIES}/Wesal"
                } else {
                    "${Environment.DIRECTORY_PICTURES}/Wesal"
                }
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                    put(MediaStore.MediaColumns.MIME_TYPE, mime)
                    put(MediaStore.MediaColumns.RELATIVE_PATH, relDir)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
                val itemUri = context.contentResolver.insert(collection, values)
                    ?: throw IllegalStateException("تعذر إنشاء ملف في معرض الجهاز")
                val callerContext = currentCoroutineContext()
                try {
                    context.contentResolver.openOutputStream(itemUri)?.use { out ->
                        localFile.inputStream().use { input ->
                            MediaCompressor.streamCopyWithCancellation(
                                input = input,
                                output = out,
                                bufferSize = 32 * 1024,
                                checkCancellation = { callerContext.ensureActive() },
                            )
                        }
                    } ?: throw IllegalStateException("تعذر الكتابة إلى معرض الجهاز")
                    values.clear()
                    values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                    context.contentResolver.update(itemUri, values, null, null)
                } catch (t: Throwable) {
                    runCatching { context.contentResolver.delete(itemUri, null, null) }
                    throw t
                }
                displayName
            } else {
                // On API < 29 avoid requesting broad legacy storage permissions; copy into shared cache and open share/save chooser
                val shareDir = File(context.cacheDir, "shared_files").apply { mkdirs() }
                val shareFile = File(shareDir, displayName)
                val callerContext = currentCoroutineContext()
                MediaCompressor.writeStreamAtomicallyToFile(shareFile) { out ->
                    localFile.inputStream().use { input ->
                        MediaCompressor.streamCopyWithCancellation(
                            input = input,
                            output = out,
                            bufferSize = 32 * 1024,
                            checkCancellation = { callerContext.ensureActive() },
                        )
                    }
                }.getOrThrow()
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", shareFile)
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = mime
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(Intent.createChooser(intent, "حفظ أو مشاركة الوسائط").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                })
                displayName
            }
        }
    }

    suspend fun buildShareIntentForChatMedia(
        context: Context,
        message: Message,
    ): Result<Intent> = withContext(Dispatchers.IO) {
        runCatching {
            val isVideo = message.resolvedType() == MessageType.VIDEO
            val kind = if (isVideo) MediaAttachmentKind.VIDEO else MediaAttachmentKind.IMAGE
            val cacheKey = "msg_${message.effectiveMessageId()}"
            val localFile = resolvePlayableOrViewableFile(
                context = context,
                cacheKey = cacheKey,
                mediaUrl = message.mediaUrl,
                storagePath = message.storagePath,
                fallbackBase64 = message.mediaBase64,
                mimeType = message.mimeType,
                fallbackKind = kind,
                chatId = message.chatId,
                messageId = message.effectiveMessageId(),
            ).getOrThrow()

            val ext = extensionForMime(message.mimeType, kind)
            val mime = message.mimeType?.takeIf { it.isNotBlank() }
                ?: if (isVideo) "video/mp4" else "image/jpeg"
            val shareName = sanitizeStorageFileName(
                rawName = message.fileName,
                fallbackBase = "wesal_share_${message.effectiveMessageId().take(10)}",
                ext = ext,
            )
            val shareDir = File(context.cacheDir, "shared_files").apply { mkdirs() }
            val shareFile = File(shareDir, shareName)
            val callerContext = currentCoroutineContext()
            MediaCompressor.writeStreamAtomicallyToFile(shareFile) { out ->
                localFile.inputStream().use { input ->
                    MediaCompressor.streamCopyWithCancellation(
                        input = input,
                        output = out,
                        bufferSize = 32 * 1024,
                        checkCancellation = { callerContext.ensureActive() },
                    )
                }
            }.getOrThrow()
            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                shareFile,
            )
            val baseIntent = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, contentUri)
                if (message.text.isNotBlank()) {
                    putExtra(Intent.EXTRA_TEXT, message.text)
                }
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            Intent.createChooser(baseIntent, "مشاركة الوسائط").apply {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
    }

    private fun probeStagedMediaKind(
        file: File,
        forcedKind: MediaAttachmentKind?,
    ): Pair<String, MediaAttachmentKind>? {
        if (forcedKind != MediaAttachmentKind.VIDEO) {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth > 0 && bounds.outHeight > 0) {
                val detected = bounds.outMimeType?.takeIf { it.startsWith("image/") } ?: "image/jpeg"
                return detected to MediaAttachmentKind.IMAGE
            }
        }
        if (forcedKind != MediaAttachmentKind.IMAGE) {
            val retriever = MediaMetadataRetriever()
            val isVideo = try {
                retriever.setDataSource(file.absolutePath)
                val hasVideo = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO)
                val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                hasVideo == "yes" || w > 0
            } catch (_: Throwable) {
                false
            } finally {
                runCatching { retriever.release() }
            }
            if (isVideo) return "video/mp4" to MediaAttachmentKind.VIDEO
        }
        return null
    }

    suspend fun inspectAndStageFileUri(
        context: Context,
        uri: Uri,
        ownerUid: String? = null,
    ): Result<StagedChatFile> = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            var queriedName: String? = null
            var queriedSize: Long? = null

            runCatching {
                resolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                    null,
                    null,
                    null,
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (nameIdx >= 0 && !cursor.isNull(nameIdx)) queriedName = cursor.getString(nameIdx)
                        if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) queriedSize = cursor.getLong(sizeIdx)
                    }
                }
            }

            if (queriedName.isNullOrBlank()) {
                queriedName = uri.lastPathSegment?.substringAfterLast('/') ?: "document"
            }
            if (queriedSize.let { it == null || it < 0L }) {
                runCatching {
                    resolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                        if (afd.length >= 0L) queriedSize = afd.length
                    }
                }
            }

            validateFileSizeBytes(queriedSize).getOrThrow()

            val rawMime = resolver.getType(uri)?.trim()?.lowercase(Locale.US)
                ?.takeIf { it.isNotBlank() && it != "*/*" }
            val extFromName = queriedName?.substringAfterLast('.', "")
                ?.lowercase(Locale.US)?.takeIf { it.isNotBlank() }
            val mimeType = rawMime
                ?: extFromName?.let { MimeTypeMap.getSingleton().getMimeTypeFromExtension(it) }
                ?: "application/octet-stream"
            val ext = extFromName
                ?: MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType)?.takeIf { it.isNotBlank() }
                ?: "bin"

            val localId = UUID.randomUUID().toString().replace("-", "").take(16)
            val safeFileName = sanitizeStorageFileName(
                rawName = queriedName,
                fallbackBase = "file_$localId",
                ext = ext,
            )
            val cleanOwnerUid = ownerUid?.trim().orEmpty()
            val stagedDir = stagedMediaDir(context, cleanOwnerUid)
            val stagedFile = File(stagedDir, "${localId}.$ext")

            val inputStream = runCatching { resolver.openInputStream(uri) }.getOrNull()
                ?: throw IllegalStateException("تعذر فتح الملف المختار. قد يكون غير متاح محلياً")

            var totalBytes = 0L
            val callerContext = currentCoroutineContext()
            try {
                inputStream.use { input ->
                    FileOutputStream(stagedFile).use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var zeroReadCount = 0
                        while (true) {
                            callerContext.ensureActive()
                            val read = input.read(buffer)
                            if (read == -1) break
                            if (read == 0) {
                                zeroReadCount++
                                if (zeroReadCount > 32) {
                                    throw IOException("Document input stream stalled returning 0 bytes")
                                }
                                continue
                            }
                            zeroReadCount = 0
                            totalBytes += read
                            if (totalBytes > MAX_CHAT_MEDIA_BYTES) {
                                throw IllegalArgumentException(
                                    "حجم الملف يتجاوز الحد الأقصى المسموح به وهو 30 MB"
                                )
                            }
                            output.write(buffer, 0, read)
                        }
                        output.flush()
                    }
                }
            } catch (t: Throwable) {
                runCatching { stagedFile.delete() }
                throw t
            }

            if (totalBytes <= 0L || !stagedFile.exists() || stagedFile.length() <= 0L) {
                runCatching { stagedFile.delete() }
                throw IllegalArgumentException("الملف المختار فارغ أو تعذرت قراءته")
            }

            val authoritativeSize = stagedFile.length()
            validateFileSizeBytes(authoritativeSize).onFailure {
                runCatching { stagedFile.delete() }
            }.getOrThrow()

            StagedChatFile(
                localId = localId,
                sourceUri = uri,
                stagedFilePath = stagedFile.absolutePath,
                fileName = safeFileName,
                mimeType = mimeType,
                fileSizeBytes = authoritativeSize,
                ownerUid = cleanOwnerUid,
            )
        }
    }

    suspend fun resolveAndBuildOpenFileIntent(
        context: Context,
        message: Message,
        storageRepository: SupabaseStorageRepository = SupabaseStorageRepository.getInstance(),
    ): Result<Intent> = withContext(Dispatchers.IO) {
        runCatching {
            val cacheDir = File(context.cacheDir, "media_cache").apply { mkdirs() }
            val extFromName = message.fileName?.substringAfterLast('.', "")
                ?.lowercase(Locale.US)?.takeIf { it.isNotBlank() }
            val mime = message.mimeType?.takeIf { it.isNotBlank() }
                ?: extFromName?.let { MimeTypeMap.getSingleton().getMimeTypeFromExtension(it) }
                ?: "application/octet-stream"
            val ext = extFromName
                ?: MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)?.takeIf { it.isNotBlank() }
                ?: "bin"
            val safeName = sanitizeStorageFileName(
                rawName = message.fileName,
                fallbackBase = "doc_${message.effectiveMessageId().take(12)}",
                ext = ext,
            )
            val cacheFile = File(cacheDir, "${message.effectiveMessageId().replace(Regex("[^a-zA-Z0-9._-]"), "_")}_$safeName")
            val localSourceFile = message.localFilePath
                ?.takeIf { it.isNotBlank() }
                ?.let(::File)
                ?.takeIf { it.exists() && it.length() > 0L }

            val callerContext = currentCoroutineContext()
            if (localSourceFile != null && (!cacheFile.exists() || cacheFile.length() <= 0L)) {
                MediaCompressor.writeStreamAtomicallyToFile(cacheFile) { out ->
                    localSourceFile.inputStream().use { input ->
                        MediaCompressor.streamCopyWithCancellation(
                            input = input,
                            output = out,
                            bufferSize = 32 * 1024,
                            checkCancellation = { callerContext.ensureActive() },
                        )
                    }
                }.getOrThrow()
            }

            if (!cacheFile.exists() || cacheFile.length() <= 0L) {
                var resolved = false
                var remoteError: Throwable? = null
                if (!message.mediaUrl.isNullOrBlank() || !message.storagePath.isNullOrBlank()) {
                    val downloadResult = storageRepository.downloadToFile(
                        storagePath = message.storagePath,
                        mediaUrl = message.mediaUrl,
                        destFile = cacheFile,
                        chatId = message.chatId,
                        messageId = message.effectiveMessageId(),
                    )
                    resolved = downloadResult.isSuccess && cacheFile.exists() && cacheFile.length() > 0L
                    remoteError = downloadResult.exceptionOrNull()
                }
                if (!resolved && !message.mediaBase64.isNullOrBlank()) {
                    val bytes = Base64.decode(message.mediaBase64, Base64.DEFAULT)
                    if (bytes.isNotEmpty()) {
                        MediaCompressor.writeStreamAtomicallyToFile(cacheFile) { out ->
                            out.write(bytes)
                        }.getOrThrow()
                        resolved = true
                    }
                }
                if (!resolved || !cacheFile.exists() || cacheFile.length() <= 0L) {
                    throw (remoteError ?: IllegalStateException("تعذر تنزيل أو فتح المستند"))
                }
            }

            val shareDir = File(context.cacheDir, "shared_files").apply { mkdirs() }
            val openFile = File(shareDir, safeName)
            MediaCompressor.writeStreamAtomicallyToFile(openFile) { out ->
                cacheFile.inputStream().use { input ->
                    MediaCompressor.streamCopyWithCancellation(
                        input = input,
                        output = out,
                        bufferSize = 32 * 1024,
                        checkCancellation = { callerContext.ensureActive() },
                    )
                }
            }.getOrThrow()

            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", openFile)
            val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (viewIntent.resolveActivity(context.packageManager) != null) {
                viewIntent
            } else {
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = mime
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                Intent.createChooser(shareIntent, "فتح أو مشاركة الملف").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
        }
    }
}
