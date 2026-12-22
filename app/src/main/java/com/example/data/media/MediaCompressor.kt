package com.example.data.media

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Base64
import android.util.LruCache
import androidx.core.content.FileProvider
import com.example.data.model.StatusItem
import com.example.data.model.StatusType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class EncodedDocument(
    val base64: String,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
)

data class EncodedVideo(
    val videoBase64: String,
    val thumbnailBase64: String,
    val durationMs: Long,
    val sizeBytes: Long,
)

data class PreparedMediaFile(
    val file: File,
    val thumbnailBase64: String,
    val durationMs: Long,
    val sizeBytes: Long,
)

data class CompressedMediaImage(
    val file: File,
    val mimeType: String,
    val width: Int,
    val height: Int,
    val originalWidth: Int,
    val originalHeight: Int,
    val originalBytes: Long,
    val compressedBytes: Long,
    val qualityUsed: Int,
    val wasDownscaled: Boolean,
)

data class PreparedAvatarMedia(
    val file: File,
    val mimeType: String,
    val sizeBytes: Long,
    val previewBase64: String?,
)

enum class StoryCropAspect(val labelAr: String, val ratio: Float?) {
    ORIGINAL("الأصلي", null),
    STORY_9_16("9:16", 9f / 16f),
    SQUARE_1_1("1:1", 1f),
    STANDARD_4_3("4:3", 4f / 3f),
}

object MediaCompressor {
    const val CHAT_IMAGE_MAX_DIMENSION: Int = 1920
    const val CHAT_IMAGE_DEFAULT_QUALITY: Int = 84
    const val CHAT_IMAGE_MIN_QUALITY: Int = 45
    const val MAX_CHAT_MEDIA_BYTES: Long = 30L * 1024L * 1024L // 31,457,280 bytes (30 MB)

    // Keep base64 strings comfortably below the 600,000-char Firestore rule cap (~420KB raw)
    private const val MAX_IMAGE_BYTES = 320 * 1024
    private const val MAX_FILE_BYTES = 400 * 1024
    private const val MAX_THUMB_BYTES = 80 * 1024
    private const val MAX_IMAGE_DIMENSION = 960

    suspend fun compressImageFileForUpload(
        sourceFile: File,
        destDir: File,
        fileBaseName: String,
        sourceMimeType: String? = null,
        maxDimension: Int = CHAT_IMAGE_MAX_DIMENSION,
        initialQuality: Int = CHAT_IMAGE_DEFAULT_QUALITY,
        maxBytes: Long = MAX_CHAT_MEDIA_BYTES,
    ): Result<CompressedMediaImage> = withContext(Dispatchers.IO) {
        runCatching {
            if (!sourceFile.exists() || sourceFile.length() <= 0L) {
                throw IllegalArgumentException("تعذر قراءة الصورة المختارة أو أن الملف فارغ")
            }
            val originalBytes = sourceFile.length()
            if (originalBytes > maxBytes) {
                throw IllegalArgumentException(
                    "حجم الصورة يتجاوز الحد الأقصى المسموح به وهو 30 MB"
                )
            }

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(sourceFile.absolutePath, bounds)
            val rawW = bounds.outWidth
            val rawH = bounds.outHeight
            if (rawW <= 0 || rawH <= 0) {
                throw IllegalArgumentException("تعذرت قراءة أبعاد الصورة المختارة")
            }

            val orientation = runCatching {
                ExifInterface(sourceFile.absolutePath)
                    .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

            val (orientedOrigW, orientedOrigH) = when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90,
                ExifInterface.ORIENTATION_ROTATE_270,
                ExifInterface.ORIENTATION_TRANSPOSE,
                ExifInterface.ORIENTATION_TRANSVERSE -> rawH to rawW
                else -> rawW to rawH
            }

            val cleanSourceMime = sourceMimeType?.trim()?.lowercase()
            destDir.mkdirs()

            // Preserve animated GIF frames cleanly without raster flattening
            if (cleanSourceMime == "image/gif") {
                val gifTarget = File(destDir, "$fileBaseName.gif")
                if (sourceFile.absolutePath != gifTarget.absolutePath) {
                    sourceFile.copyTo(gifTarget, overwrite = true)
                }
                return@runCatching CompressedMediaImage(
                    file = gifTarget,
                    mimeType = "image/gif",
                    width = orientedOrigW,
                    height = orientedOrigH,
                    originalWidth = orientedOrigW,
                    originalHeight = orientedOrigH,
                    originalBytes = originalBytes,
                    compressedBytes = gifTarget.length(),
                    qualityUsed = 100,
                    wasDownscaled = false,
                )
            }

            // Compute power-of-2 subsampling factor before decoding to avoid OOM on large camera photos
            var inSampleSize = 1
            while (max(rawW / (inSampleSize * 2), rawH / (inSampleSize * 2)) >= maxDimension) {
                inSampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply {
                this.inSampleSize = inSampleSize
                this.inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val sampled = BitmapFactory.decodeFile(sourceFile.absolutePath, decodeOpts)
                ?: throw IllegalArgumentException("تعذر فك ترميز الصورة المختارة")

            var rotated: Bitmap? = null
            var scaled: Bitmap? = null
            try {
                rotated = rotateAndFlipBitmap(sampled, orientation)
                if (rotated !== sampled) {
                    sampled.recycle()
                }

                val currentMaxSide = max(rotated.width, rotated.height)
                val wasDownscaled = currentMaxSide > maxDimension ||
                    max(orientedOrigW, orientedOrigH) > maxDimension
                scaled = if (currentMaxSide > maxDimension && currentMaxSide > 0) {
                    val ratio = maxDimension.toFloat() / currentMaxSide.toFloat()
                    val targetW = max(1, (rotated.width * ratio).roundToInt())
                    val targetH = max(1, (rotated.height * ratio).roundToInt())
                    Bitmap.createScaledBitmap(rotated, targetW, targetH, true)
                } else {
                    rotated
                }
                if (scaled !== rotated) {
                    rotated.recycle()
                }

                val preserveAlpha = scaled.hasAlpha() &&
                    (cleanSourceMime == "image/png" || cleanSourceMime == "image/webp")
                val compressFormat = if (preserveAlpha) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        Bitmap.CompressFormat.WEBP_LOSSY
                    } else {
                        @Suppress("DEPRECATION")
                        Bitmap.CompressFormat.WEBP
                    }
                } else {
                    Bitmap.CompressFormat.JPEG
                }
                val outMime = if (preserveAlpha) "image/webp" else "image/jpeg"
                val outExt = if (preserveAlpha) "webp" else "jpg"
                val outFile = File(destDir, "${fileBaseName}_compressed.$outExt")

                var quality = initialQuality.coerceIn(CHAT_IMAGE_MIN_QUALITY, 95)
                var wroteOk = false
                while (quality >= CHAT_IMAGE_MIN_QUALITY) {
                    outFile.outputStream().use { output ->
                        val ok = scaled.compress(compressFormat, quality, output)
                        output.flush()
                        wroteOk = ok
                    }
                    if (wroteOk && outFile.exists() && outFile.length() in 1L..maxBytes) {
                        break
                    }
                    if (quality == CHAT_IMAGE_MIN_QUALITY) break
                    quality = (quality - 10).coerceAtLeast(CHAT_IMAGE_MIN_QUALITY)
                }

                if (!wroteOk || !outFile.exists() || outFile.length() <= 0L) {
                    runCatching { outFile.delete() }
                    throw IllegalStateException("تعذر ضغط الصورة قبل الرفع")
                }
                if (outFile.length() > maxBytes) {
                    runCatching { outFile.delete() }
                    throw IllegalArgumentException(
                        "حجم الصورة يتجاوز الحد الأقصى المسموح به وهو 30 MB حتى بعد الضغط"
                    )
                }

                CompressedMediaImage(
                    file = outFile,
                    mimeType = outMime,
                    width = scaled.width,
                    height = scaled.height,
                    originalWidth = orientedOrigW,
                    originalHeight = orientedOrigH,
                    originalBytes = originalBytes,
                    compressedBytes = outFile.length(),
                    qualityUsed = quality,
                    wasDownscaled = wasDownscaled,
                )
            } finally {
                if (scaled != null && !scaled.isRecycled) {
                    scaled.recycle()
                } else {
                    if (!sampled.isRecycled) sampled.recycle()
                    if (rotated != null && !rotated.isRecycled) rotated.recycle()
                }
            }
        }
    }

    private fun rotateAndFlipBitmap(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            else -> return bitmap
        }
        return runCatching {
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        }.getOrDefault(bitmap)
    }

    suspend fun compressImageToBase64(context: Context, uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        try {
            val bitmap = decodeScaledBitmap(context, uri)
                ?: return@withContext Result.failure(IllegalArgumentException("تعذر قراءة الصورة المختارة"))
            val result = compressBitmapToBase64(bitmap)
            bitmap.recycle()
            result
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun compressAvatarToBase64(context: Context, uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        try {
            val source = decodeScaledBitmap(context, uri)
                ?: return@withContext Result.failure(IllegalArgumentException("تعذر قراءة الصورة المختارة"))
            val maxDim = 360
            val scale = min(1f, maxDim.toFloat() / max(source.width, source.height).coerceAtLeast(1))
            val scaled = if (scale < 0.99f) {
                Bitmap.createScaledBitmap(
                    source,
                    max(1, (source.width * scale).roundToInt()),
                    max(1, (source.height * scale).roundToInt()),
                    true
                )
            } else source
            val stream = ByteArrayOutputStream()
            var quality = 85
            scaled.compress(Bitmap.CompressFormat.JPEG, quality, stream)
            while (stream.size() > 110 * 1024 && quality > 35) {
                stream.reset()
                quality -= 10
                scaled.compress(Bitmap.CompressFormat.JPEG, quality, stream)
            }
            if (scaled != source) scaled.recycle()
            source.recycle()
            val encoded = Base64.encodeToString(stream.toByteArray(), Base64.NO_WRAP)
            if (encoded.length > 175_000) {
                return@withContext Result.failure(IllegalArgumentException("حجم الصورة الشخصية كبير جداً"))
            }
            Result.success(encoded)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun prepareAvatarForStorageUpload(
        context: Context,
        uri: Uri,
    ): Result<PreparedAvatarMedia> = withContext(Dispatchers.IO) {
        try {
            val source = decodeScaledBitmap(context, uri)
                ?: return@withContext Result.failure(IllegalArgumentException("تعذر قراءة الصورة المختارة"))

            val maxStorageDim = 720
            val storageScale = min(1f, maxStorageDim.toFloat() / max(source.width, source.height).coerceAtLeast(1))
            val storageBitmap = if (storageScale < 0.99f) {
                Bitmap.createScaledBitmap(
                    source,
                    max(1, (source.width * storageScale).roundToInt()),
                    max(1, (source.height * storageScale).roundToInt()),
                    true,
                )
            } else {
                source
            }

            val avatarDir = File(context.cacheDir, "avatar_uploads").apply { mkdirs() }
            val outFile = File(avatarDir, "avatar_${System.currentTimeMillis()}.jpg")
            val maxStorageBytes = 4L * 1024L * 1024L
            var quality = 90
            var wroteOk = false
            while (quality >= 45) {
                outFile.outputStream().use { output ->
                    wroteOk = storageBitmap.compress(Bitmap.CompressFormat.JPEG, quality, output)
                    output.flush()
                }
                if (wroteOk && outFile.exists() && outFile.length() in 1L..maxStorageBytes) {
                    break
                }
                quality -= 10
            }

            // Build compact thumbnail Base64 (<= 175k chars) for instant offline/cache fallback
            val thumbDim = 256
            val thumbScale = min(1f, thumbDim.toFloat() / max(storageBitmap.width, storageBitmap.height).coerceAtLeast(1))
            val thumbBitmap = if (thumbScale < 0.99f) {
                Bitmap.createScaledBitmap(
                    storageBitmap,
                    max(1, (storageBitmap.width * thumbScale).roundToInt()),
                    max(1, (storageBitmap.height * thumbScale).roundToInt()),
                    true,
                )
            } else {
                storageBitmap
            }
            val thumbStream = ByteArrayOutputStream()
            var thumbQ = 80
            thumbBitmap.compress(Bitmap.CompressFormat.JPEG, thumbQ, thumbStream)
            while (thumbStream.size() > 95 * 1024 && thumbQ > 35) {
                thumbStream.reset()
                thumbQ -= 10
                thumbBitmap.compress(Bitmap.CompressFormat.JPEG, thumbQ, thumbStream)
            }
            val thumbBase64 = Base64.encodeToString(thumbStream.toByteArray(), Base64.NO_WRAP)
                .takeIf { it.length <= 175_000 }

            if (thumbBitmap !== storageBitmap && !thumbBitmap.isRecycled) thumbBitmap.recycle()
            if (storageBitmap !== source && !storageBitmap.isRecycled) storageBitmap.recycle()
            if (!source.isRecycled) source.recycle()

            if (!wroteOk || !outFile.exists() || outFile.length() <= 0L) {
                runCatching { outFile.delete() }
                return@withContext Result.failure(IllegalStateException("تعذر تجهيز الصورة الشخصية للرفع"))
            }
            if (outFile.length() > maxStorageBytes) {
                runCatching { outFile.delete() }
                return@withContext Result.failure(IllegalArgumentException("حجم الصورة يتجاوز الحد المسموح به (5 MB)"))
            }

            Result.success(
                PreparedAvatarMedia(
                    file = outFile,
                    mimeType = "image/jpeg",
                    sizeBytes = outFile.length(),
                    previewBase64 = thumbBase64,
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun compressCoverToBase64(context: Context, uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        try {
            val source = decodeScaledBitmap(context, uri)
                ?: return@withContext Result.failure(IllegalArgumentException("تعذر قراءة صورة الغلاف المختارة"))
            val maxDim = 800
            val scale = min(1f, maxDim.toFloat() / max(source.width, source.height).coerceAtLeast(1))
            val scaled = if (scale < 0.99f) {
                Bitmap.createScaledBitmap(
                    source,
                    max(1, (source.width * scale).roundToInt()),
                    max(1, (source.height * scale).roundToInt()),
                    true
                )
            } else source
            val stream = ByteArrayOutputStream()
            var quality = 82
            scaled.compress(Bitmap.CompressFormat.JPEG, quality, stream)
            while (stream.size() > 145 * 1024 && quality > 35) {
                stream.reset()
                quality -= 10
                scaled.compress(Bitmap.CompressFormat.JPEG, quality, stream)
            }
            if (scaled != source) scaled.recycle()
            source.recycle()
            val encoded = Base64.encodeToString(stream.toByteArray(), Base64.NO_WRAP)
            if (encoded.length > 220_000) {
                return@withContext Result.failure(IllegalArgumentException("حجم صورة الغلاف كبير جداً"))
            }
            Result.success(encoded)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun decodeUriToBitmap(context: Context, uri: Uri): Result<Bitmap> = withContext(Dispatchers.IO) {
        try {
            val bmp = decodeScaledBitmap(context, uri)
                ?: return@withContext Result.failure(IllegalArgumentException("تعذر فتح الصورة"))
            Result.success(bmp)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun compressBitmapToBase64(bitmap: Bitmap): Result<String> {
        return try {
            val stream = ByteArrayOutputStream()
            var quality = 86
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality, stream)
            while (stream.size() > MAX_IMAGE_BYTES && quality > 30) {
                stream.reset()
                quality -= 10
                bitmap.compress(Bitmap.CompressFormat.JPEG, quality, stream)
            }
            var working = bitmap
            if (stream.size() > MAX_IMAGE_BYTES) {
                working = Bitmap.createScaledBitmap(
                    bitmap,
                    max(1, (bitmap.width * 0.65f).toInt()),
                    max(1, (bitmap.height * 0.65f).toInt()),
                    true
                )
                stream.reset()
                working.compress(Bitmap.CompressFormat.JPEG, 72, stream)
                if (working != bitmap) working.recycle()
            }
            val bytes = stream.toByteArray()
            if (bytes.size > MAX_FILE_BYTES) {
                return Result.failure(IllegalArgumentException("حجم الصورة كبير جداً حتى بعد الضغط"))
            }
            Result.success(Base64.encodeToString(bytes, Base64.NO_WRAP))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun compressImageFileToBoundedBase64(file: File): String? = withContext(Dispatchers.IO) {
        if (!file.exists() || file.length() <= 0L) return@withContext null
        runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
            var inSample = 1
            while (max(bounds.outWidth / inSample, bounds.outHeight / inSample) > MAX_IMAGE_DIMENSION * 2) {
                inSample *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = inSample }
            val decoded = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return@runCatching null
            val maxSide = max(decoded.width, decoded.height)
            val scaled = if (maxSide > MAX_IMAGE_DIMENSION && maxSide > 0) {
                val ratio = MAX_IMAGE_DIMENSION.toFloat() / maxSide.toFloat()
                Bitmap.createScaledBitmap(
                    decoded,
                    max(1, (decoded.width * ratio).roundToInt()),
                    max(1, (decoded.height * ratio).roundToInt()),
                    true,
                )
            } else {
                decoded
            }
            val res = compressBitmapToBase64(scaled).getOrNull()
            if (scaled !== decoded) scaled.recycle()
            decoded.recycle()
            res
        }.getOrNull()
    }

    fun createPreviewSourceBitmap(
        sourceBitmap: Bitmap,
        maxDimensionPx: Int = 960,
    ): Bitmap {
        if (sourceBitmap.isRecycled) return sourceBitmap
        val maxSide = max(sourceBitmap.width, sourceBitmap.height)
        if (maxSide <= maxDimensionPx || maxDimensionPx <= 0) return sourceBitmap
        val ratio = maxDimensionPx.toFloat() / maxSide.toFloat()
        val targetW = max(1, (sourceBitmap.width * ratio).roundToInt())
        val targetH = max(1, (sourceBitmap.height * ratio).roundToInt())
        return Bitmap.createScaledBitmap(sourceBitmap, targetW, targetH, true)
    }

    fun cropBitmapForPreview(
        sourceBitmap: Bitmap,
        aspect: StoryCropAspect,
        panXFraction: Float = 0.5f,
        panYFraction: Float = 0.5f,
    ): Bitmap {
        val targetRatio = aspect.ratio ?: return sourceBitmap
        val srcW = sourceBitmap.width
        val srcH = sourceBitmap.height
        val srcRatio = srcW.toFloat() / max(1, srcH).toFloat()
        val cropW: Int
        val cropH: Int
        if (srcRatio > targetRatio) {
            cropH = srcH
            cropW = (srcH * targetRatio).roundToInt().coerceIn(1, srcW)
        } else {
            cropW = srcW
            cropH = (srcW / targetRatio).roundToInt().coerceIn(1, srcH)
        }
        val maxOffsetX = (srcW - cropW).coerceAtLeast(0)
        val maxOffsetY = (srcH - cropH).coerceAtLeast(0)
        val x = (maxOffsetX * panXFraction.coerceIn(0f, 1f)).roundToInt()
        val y = (maxOffsetY * panYFraction.coerceIn(0f, 1f)).roundToInt()
        return Bitmap.createBitmap(sourceBitmap, x, y, cropW, cropH)
    }

    suspend fun cropBitmapAndEncode(
        sourceBitmap: Bitmap,
        aspect: StoryCropAspect,
        panXFraction: Float = 0.5f,
        panYFraction: Float = 0.5f,
    ): Result<String> = withContext(Dispatchers.Default) {
        try {
            val cropped = cropBitmapForPreview(sourceBitmap, aspect, panXFraction, panYFraction)
            val encoded = compressBitmapToBase64(cropped)
            if (cropped != sourceBitmap) cropped.recycle()
            encoded
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun cropBitmapToFile(
        context: Context,
        sourceBitmap: Bitmap,
        aspect: StoryCropAspect,
        panXFraction: Float = 0.5f,
        panYFraction: Float = 0.5f,
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            val cropped = cropBitmapForPreview(sourceBitmap, aspect, panXFraction, panYFraction)
            val maxSide = max(cropped.width, cropped.height)
            val finalBitmap = if (maxSide > CHAT_IMAGE_MAX_DIMENSION && maxSide > 0) {
                val ratio = CHAT_IMAGE_MAX_DIMENSION.toFloat() / maxSide.toFloat()
                Bitmap.createScaledBitmap(
                    cropped,
                    max(1, (cropped.width * ratio).roundToInt()),
                    max(1, (cropped.height * ratio).roundToInt()),
                    true,
                )
            } else {
                cropped
            }
            val dir = File(context.cacheDir, "story_uploads").apply { mkdirs() }
            val outFile = File(dir, "story_img_${System.currentTimeMillis()}.jpg")
            outFile.outputStream().use { stream ->
                finalBitmap.compress(Bitmap.CompressFormat.JPEG, CHAT_IMAGE_DEFAULT_QUALITY, stream)
            }
            if (finalBitmap != cropped && finalBitmap != sourceBitmap) finalBitmap.recycle()
            if (cropped != sourceBitmap) cropped.recycle()
            Result.success(outFile)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun trimVideoUriToMp4(
        context: Context,
        uri: Uri,
        startMs: Long,
        endMs: Long,
        outFile: File,
    ): Result<Unit> {
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        return try {
            extractor.setDataSource(context, uri, null)
            val trackCount = extractor.trackCount
            if (trackCount <= 0) {
                return Result.failure(IllegalArgumentException("تعذر قراءة مسارات الفيديو لقص المقطع"))
            }
            outFile.parentFile?.mkdirs()
            val tempOut = File(outFile.parentFile, "${outFile.name}.${System.nanoTime()}.trim.tmp")
            try {
                muxer = MediaMuxer(tempOut.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                val trackIndexMap = HashMap<Int, Int>()
                var videoSrcTrack: Int? = null
                var maxBufferSize = 256 * 1024
                var rotationDegrees = 0
                for (i in 0 until trackCount) {
                    val format = extractor.getTrackFormat(i)
                    val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                    if (mime.startsWith("video/") || mime.startsWith("audio/")) {
                        extractor.selectTrack(i)
                        trackIndexMap[i] = muxer.addTrack(format)
                        if (mime.startsWith("video/") && videoSrcTrack == null) {
                            videoSrcTrack = i
                        }
                        if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                            maxBufferSize = max(maxBufferSize, format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE))
                        }
                        if (mime.startsWith("video/") && format.containsKey(MediaFormat.KEY_ROTATION)) {
                            rotationDegrees = format.getInteger(MediaFormat.KEY_ROTATION)
                        }
                    }
                }
                if (trackIndexMap.isEmpty()) {
                    return Result.failure(IllegalArgumentException("لا توجد مسارات فيديو أو صوت صالحة للقص"))
                }
                if (rotationDegrees != 0) runCatching { muxer.setOrientationHint(rotationDegrees) }
                muxer.start()

                val startUs = startMs * 1000L
                val endUs = endMs * 1000L
                // Seek to the sync keyframe AT or BEFORE startUs so decoding always starts from a valid IDR frame.
                extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                val buffer = ByteBuffer.allocate(maxBufferSize)
                val bufferInfo = MediaCodec.BufferInfo()
                var basePtsUs: Long? = null
                var seenVideoSync = (videoSrcTrack == null)
                var wroteVideoSample = false
                var wroteAnySample = false

                while (true) {
                    bufferInfo.offset = 0
                    val sampleSize = extractor.readSampleData(buffer, 0)
                    if (sampleSize < 0) break
                    val sampleTime = extractor.sampleTime
                    if (endUs > 0L && sampleTime > endUs) break
                    val srcTrack = extractor.sampleTrackIndex
                    val dstTrack = trackIndexMap[srcTrack]
                    val sampleFlags = extractor.sampleFlags

                    if (!seenVideoSync) {
                        val isSync = (sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0
                        if (srcTrack == videoSrcTrack && isSync) {
                            seenVideoSync = true
                            basePtsUs = sampleTime
                        } else {
                            extractor.advance()
                            continue
                        }
                    }

                    if (dstTrack != null) {
                        val anchorUs = basePtsUs ?: sampleTime.also { basePtsUs = it }
                        val relPtsUs = sampleTime - anchorUs
                        if (relPtsUs < 0L) {
                            // Drop any leading audio/aux frames from earlier than the anchor keyframe.
                            extractor.advance()
                            continue
                        }
                        bufferInfo.size = sampleSize
                        bufferInfo.presentationTimeUs = relPtsUs
                        bufferInfo.flags = mapExtractorFlagsToCodecFlags(sampleFlags)
                        muxer.writeSampleData(dstTrack, buffer, bufferInfo)
                        wroteAnySample = true
                        if (srcTrack == videoSrcTrack) wroteVideoSample = true
                    }
                    extractor.advance()
                }

                muxer.stop()
                muxer.release()
                muxer = null

                if (!wroteAnySample || (videoSrcTrack != null && !wroteVideoSample) ||
                    !tempOut.exists() || tempOut.length() <= 0L
                ) {
                    runCatching { tempOut.delete() }
                    return Result.failure(IllegalArgumentException("تعذر قص المقطع ضمن النطاق الزمني المحدد"))
                }

                safeReplaceFile(tempOut, outFile).getOrElse { err ->
                    runCatching { tempOut.delete() }
                    return Result.failure(err)
                }
                Result.success(Unit)
            } catch (t: Throwable) {
                runCatching { tempOut.delete() }
                throw t
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(IllegalArgumentException("تعذر قص الفيديو بالمقطع المحدد: ${e.localizedMessage ?: "خطأ غير متوقع"}", e))
        } finally {
            runCatching { muxer?.release() }
            runCatching { extractor.release() }
        }
    }

    suspend fun trimVideoToFileWithThumb(
        context: Context,
        uri: Uri,
        startMs: Long,
        endMs: Long,
    ): Result<PreparedMediaFile> = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "story_uploads").apply { mkdirs() }
        val totalDuration = readVideoDurationMs(context, uri)
        val safeStart = startMs.coerceAtLeast(0L)
        val safeEnd = if (endMs > safeStart + 400L) endMs else totalDuration
        val needTrim = if (totalDuration > 0L) {
            safeStart > 250L || (safeEnd in 1 until (totalDuration - 250L))
        } else {
            safeStart > 250L || safeEnd > 0L
        }
        val outFile = File(dir, "story_vid_${System.currentTimeMillis()}.mp4")

        val prepared = if (!needTrim) {
            copyUriToTempMp4(context, uri, outFile)
        } else {
            val trimResult = trimVideoUriToMp4(
                context = context,
                uri = uri,
                startMs = safeStart,
                endMs = safeEnd,
                outFile = outFile,
            )
            if (trimResult.isFailure) {
                runCatching { outFile.delete() }
                return@withContext Result.failure(
                    trimResult.exceptionOrNull()
                        ?: IllegalArgumentException("تعذر قص الفيديو بالمقطع المحدد")
                )
            }
            true
        }

        if (!prepared || !outFile.exists() || outFile.length() <= 0L) {
            runCatching { outFile.delete() }
            return@withContext Result.failure(IllegalArgumentException("تعذر تجهيز ملف الفيديو"))
        }
        val maxStorageVideoBytes = 25L * 1024L * 1024L
        if (outFile.length() > maxStorageVideoBytes) {
            runCatching { outFile.delete() }
            return@withContext Result.failure(IllegalArgumentException("الحد الأقصى لحجم فيديو القصة 25 ميجابايت"))
        }

        val retriever = MediaMetadataRetriever()
        var durationMs = 0L
        var thumbB64 = ""
        try {
            retriever.setDataSource(outFile.absolutePath)
            durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val frame = retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            if (frame != null) {
                val thumbStream = ByteArrayOutputStream()
                val scaled = Bitmap.createScaledBitmap(frame, 320, max(180, (320f * frame.height / max(1, frame.width)).toInt()), true)
                scaled.compress(Bitmap.CompressFormat.JPEG, 70, thumbStream)
                val tb = thumbStream.toByteArray()
                if (tb.size <= 55 * 1024) {
                    thumbB64 = Base64.encodeToString(tb, Base64.NO_WRAP)
                }
                if (scaled != frame) scaled.recycle()
                frame.recycle()
            }
        } catch (_: Exception) {
        } finally {
            runCatching { retriever.release() }
        }

        Result.success(
            PreparedMediaFile(
                file = outFile,
                thumbnailBase64 = thumbB64,
                durationMs = durationMs.coerceIn(0L, 300_000L),
                sizeBytes = outFile.length(),
            )
        )
    }

    private fun mapExtractorFlagsToCodecFlags(sampleFlags: Int): Int {
        var bufferFlags = 0
        if ((sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
            bufferFlags = bufferFlags or MediaCodec.BUFFER_FLAG_KEY_FRAME
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            (sampleFlags and MediaExtractor.SAMPLE_FLAG_PARTIAL_FRAME) != 0
        ) {
            bufferFlags = bufferFlags or MediaCodec.BUFFER_FLAG_PARTIAL_FRAME
        }
        return bufferFlags
    }

    private fun copyUriToTempMp4(context: Context, uri: Uri, dest: File): Boolean {
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                writeStreamAtomicallyToFile(dest) { out ->
                    streamCopyWithCancellation(input, out, bufferSize = 32 * 1024)
                }.getOrThrow()
            } ?: return false
            dest.exists() && dest.length() > 0L
        }.getOrDefault(false)
    }

    suspend fun readVideoDurationMs(context: Context, uri: Uri): Long = withContext(Dispatchers.IO) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: Exception) {
            0L
        } finally {
            runCatching { retriever.release() }
        }
    }

    suspend fun trimVideoToClipAndEncode(
        context: Context,
        uri: Uri,
        startMs: Long,
        endMs: Long,
    ): Result<EncodedVideo> = withContext(Dispatchers.IO) {
        val totalDuration = readVideoDurationMs(context, uri)
        val safeStart = startMs.coerceAtLeast(0L)
        val safeEnd = if (endMs > safeStart + 400L) endMs else totalDuration
        val needTrim = if (totalDuration > 0L) {
            safeStart > 250L || (safeEnd in 1 until (totalDuration - 250L))
        } else {
            safeStart > 250L || safeEnd > 0L
        }

        if (!needTrim) {
            return@withContext encodeVideoToBase64WithThumb(context, uri)
        }

        val trimmedFile = File(context.cacheDir, "trim_${System.currentTimeMillis()}.mp4")
        try {
            trimVideoUriToMp4(
                context = context,
                uri = uri,
                startMs = safeStart,
                endMs = safeEnd,
                outFile = trimmedFile,
            ).getOrElse { err ->
                return@withContext Result.failure(err)
            }
            encodeVideoToBase64WithThumb(context, Uri.fromFile(trimmedFile))
        } finally {
            runCatching { trimmedFile.delete() }
        }
    }

    internal fun queryUriDeclaredSizeBytes(context: Context, uri: Uri): Long? {
        if (uri.scheme == "file") {
            val path = uri.path
            if (!path.isNullOrBlank()) {
                val f = File(path)
                if (f.exists() && f.isFile) return f.length()
            }
        }
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                            cursor.getLong(sizeIdx).takeIf { it > 0L }
                        } else {
                            null
                        }
                    } else {
                        null
                    }
                }
        }.getOrNull()
    }

    internal fun readStreamBytesWithLimit(input: InputStream, maxBytes: Int): ByteArray? {
        val out = ByteArrayOutputStream(minOf(maxBytes, 16 * 1024).coerceAtLeast(1024))
        val buffer = ByteArray(8 * 1024)
        var total = 0
        while (true) {
            val read = input.read(buffer)
            if (read == -1) break
            if (read == 0) continue
            total += read
            if (total > maxBytes) return null
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    suspend fun encodeVideoToBase64WithThumb(context: Context, uri: Uri): Result<EncodedVideo> = withContext(Dispatchers.IO) {
        try {
            val oversizeMessage = "الحد الأقصى لحجم الفيديو للمزامنة السحابية 400 كيلوبايت — قصّ المقطع لمدة أقصر"
            val declaredSize = queryUriDeclaredSizeBytes(context, uri)
            if (declaredSize != null && declaredSize > MAX_FILE_BYTES.toLong()) {
                return@withContext Result.failure(IllegalArgumentException(oversizeMessage))
            }
            val bytes = context.contentResolver.openInputStream(uri)?.use { stream ->
                readStreamBytesWithLimit(stream, MAX_FILE_BYTES)
            } ?: return@withContext Result.failure(
                IllegalArgumentException(
                    if (declaredSize != null && declaredSize <= MAX_FILE_BYTES.toLong()) {
                        "تعذر قراءة ملف الفيديو"
                    } else {
                        oversizeMessage
                    }
                )
            )

            val retriever = MediaMetadataRetriever()
            var durationMs = 0L
            var thumbB64 = ""
            try {
                retriever.setDataSource(context, uri)
                durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                val frame = retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                if (frame != null) {
                    val thumbStream = ByteArrayOutputStream()
                    val scaled = Bitmap.createScaledBitmap(frame, 360, max(200, (360f * frame.height / max(1, frame.width)).toInt()), true)
                    scaled.compress(Bitmap.CompressFormat.JPEG, 72, thumbStream)
                    val tb = thumbStream.toByteArray()
                    if (tb.size <= MAX_THUMB_BYTES) {
                        thumbB64 = Base64.encodeToString(tb, Base64.NO_WRAP)
                    }
                    if (scaled != frame) scaled.recycle()
                    frame.recycle()
                }
            } finally {
                runCatching { retriever.release() }
            }

            Result.success(
                EncodedVideo(
                    videoBase64 = Base64.encodeToString(bytes, Base64.NO_WRAP),
                    thumbnailBase64 = thumbB64,
                    durationMs = durationMs.coerceIn(0L, 300_000L),
                    sizeBytes = bytes.size.toLong(),
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun writeBase64VideoToTempFile(context: Context, base64: String, cacheKey: String): File? = withContext(Dispatchers.IO) {
        try {
            val dir = File(context.cacheDir, "video_cache").apply { mkdirs() }
            val safeKey = cacheKey.replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
            val file = File(dir, "$safeKey.mp4")
            if (!file.exists() || file.length() == 0L) {
                val bytes = Base64.decode(base64, Base64.DEFAULT)
                writeStreamAtomicallyToFile(file) { out -> out.write(bytes) }.getOrThrow()
            }
            file
        } catch (_: Exception) {
            null
        }
    }

    suspend fun downloadRemoteMediaToCacheFile(
        context: Context,
        mediaUrl: String?,
        cacheKey: String,
        extension: String,
        storagePath: String? = null,
        storageRepository: SupabaseStorageRepository = SupabaseStorageRepository.getInstance(),
    ): File? = withContext(Dispatchers.IO) {
        val cleanUrl = mediaUrl?.trim().orEmpty()
        if (cleanUrl.isBlank() && storagePath.isNullOrBlank()) return@withContext null
        val dir = File(context.cacheDir, "media_cache").apply { mkdirs() }
        val keySeed = cleanUrl.ifBlank { storagePath.orEmpty() }
        val safeKey = cacheKey.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").ifBlank { "${keySeed.hashCode()}" }
        val ext = extension.trimStart('.').ifBlank { "bin" }
        val dest = File(dir, "$safeKey.$ext")
        if (dest.exists() && dest.length() > 0L) return@withContext dest

        storageRepository.downloadToFile(
            storagePath = storagePath,
            mediaUrl = cleanUrl.takeIf { it.isNotBlank() },
            destFile = dest,
        ).getOrNull()
    }

    internal sealed interface StatusMediaSource {
        data class CachedFile(val file: File) : StatusMediaSource
        data class DecodedBytes(val bytes: ByteArray) : StatusMediaSource

        fun openStream(): InputStream = when (this) {
            is CachedFile -> FileInputStream(file)
            is DecodedBytes -> ByteArrayInputStream(bytes)
        }
    }

    internal fun streamCopyWithCancellation(
        input: InputStream,
        output: OutputStream,
        bufferSize: Int = 8 * 1024,
        checkCancellation: () -> Unit = {},
    ): Long {
        val buffer = ByteArray(bufferSize.coerceAtLeast(1024))
        var totalBytes = 0L
        var zeroReadCount = 0
        while (true) {
            checkCancellation()
            val read = input.read(buffer)
            if (read == -1) break
            if (read == 0) {
                zeroReadCount++
                if (zeroReadCount > 32) {
                    throw java.io.IOException("Stream stalled returning 0 bytes")
                }
                continue
            }
            zeroReadCount = 0
            output.write(buffer, 0, read)
            totalBytes += read
        }
        output.flush()
        return totalBytes
    }

    internal fun safeReplaceFile(tempFile: File, destFile: File): Result<File> {
        val parent = destFile.parentFile ?: return Result.failure(IllegalArgumentException("مسار الوجهة غير صالح"))
        if (!parent.exists()) parent.mkdirs()
        if (!tempFile.exists()) {
            return Result.failure(IllegalStateException("الملف المؤقت غير موجود"))
        }
        if (tempFile.renameTo(destFile)) {
            return Result.success(destFile)
        }
        if (!destFile.exists()) {
            return try {
                tempFile.copyTo(destFile, overwrite = false)
                runCatching { tempFile.delete() }
                Result.success(destFile)
            } catch (t: Throwable) {
                runCatching { if (destFile.exists() && destFile.length() == 0L) destFile.delete() }
                Result.failure(t)
            }
        }
        val backup = File(parent, "${destFile.name}.${System.nanoTime()}.bak")
        val movedToBackup = destFile.renameTo(backup)
        if (!movedToBackup) {
            return Result.failure(IllegalStateException("تعذر استبدال الملف الحالي دون المخاطرة بفقدانه"))
        }
        return try {
            if (!tempFile.renameTo(destFile)) {
                tempFile.copyTo(destFile, overwrite = false)
                runCatching { tempFile.delete() }
            }
            runCatching { backup.delete() }
            Result.success(destFile)
        } catch (t: Throwable) {
            // Roll back original file if replacement failed.
            runCatching { if (!destFile.exists() || destFile.length() == 0L) backup.renameTo(destFile) }
            Result.failure(t)
        }
    }

    internal fun writeStreamAtomicallyToFile(
        destFile: File,
        writeTo: (OutputStream) -> Unit,
    ): Result<File> {
        val parent = destFile.parentFile ?: return Result.failure(IllegalArgumentException("مسار الوجهة غير صالح"))
        if (!parent.exists()) parent.mkdirs()
        val tempFile = File(parent, "${destFile.name}.${System.nanoTime()}.tmp")
        return try {
            FileOutputStream(tempFile).use { out ->
                writeTo(out)
                out.flush()
            }
            safeReplaceFile(tempFile, destFile).also { res ->
                if (res.isFailure) runCatching { tempFile.delete() }
            }
        } catch (ce: CancellationException) {
            runCatching { tempFile.delete() }
            throw ce
        } catch (t: Throwable) {
            runCatching { tempFile.delete() }
            Result.failure(t)
        }
    }

    private suspend fun resolveStatusMediaSource(context: Context, status: StatusItem): StatusMediaSource? {
        val mediaUrl = status.mediaUrl?.takeIf { it.isNotBlank() }
        val storagePath = status.storagePath?.takeIf { it.isNotBlank() }
        if (mediaUrl != null || storagePath != null) {
            val ext = if (status.resolvedType() == StatusType.VIDEO) "mp4" else "jpg"
            val file = downloadRemoteMediaToCacheFile(
                context = context,
                mediaUrl = mediaUrl.orEmpty(),
                cacheKey = "story_${status.id}",
                extension = ext,
                storagePath = storagePath,
            )
            if (file != null && file.exists() && file.length() > 0L) {
                return StatusMediaSource.CachedFile(file)
            }
        }
        val rawBase64 = status.mediaBase64?.takeIf { it.isNotBlank() } ?: return null
        val decoded = runCatching { Base64.decode(rawBase64, Base64.DEFAULT) }.getOrNull() ?: return null
        return StatusMediaSource.DecodedBytes(decoded)
    }

    suspend fun saveStatusMediaToDevice(context: Context, status: StatusItem): Result<String> = withContext(Dispatchers.IO) {
        val source = resolveStatusMediaSource(context, status)
            ?: return@withContext Result.failure(IllegalArgumentException("لا توجد وسائط للحفظ"))
        val isVideo = status.resolvedType() == StatusType.VIDEO
        val ext = if (isVideo) "mp4" else "jpg"
        val mime = if (isVideo) "video/mp4" else "image/jpeg"
        val fileName = "Wesal_${System.currentTimeMillis()}.$ext"
        val callerContext = currentCoroutineContext()
        return@withContext try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val collection = if (isVideo) {
                    MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                } else {
                    MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                }
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                    put(MediaStore.MediaColumns.MIME_TYPE, mime)
                    put(
                        MediaStore.MediaColumns.RELATIVE_PATH,
                        if (isVideo) Environment.DIRECTORY_MOVIES + "/Wesal" else Environment.DIRECTORY_PICTURES + "/Wesal"
                    )
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val itemUri = resolver.insert(collection, values)
                    ?: return@withContext Result.failure(IllegalStateException("تعذر إنشاء ملف الحفظ"))
                try {
                    val output = resolver.openOutputStream(itemUri)
                        ?: throw IllegalStateException("تعذر فتح ملف الحفظ")
                    output.use { out ->
                        source.openStream().use { input ->
                            streamCopyWithCancellation(
                                input = input,
                                output = out,
                                checkCancellation = { callerContext.ensureActive() },
                            )
                        }
                    }
                    values.clear()
                    values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                    resolver.update(itemUri, values, null, null)
                } catch (t: Throwable) {
                    runCatching { resolver.delete(itemUri, null, null) }
                    if (t is CancellationException) throw t
                    throw t
                }
                Result.success("تم حفظ القصة في المعرض")
            } else {
                // Zero-permission export via Android Share / Save Sheet on older Android versions
                val dir = File(context.cacheDir, "shared_files").apply { mkdirs() }
                val destFile = File(dir, fileName)
                val written = writeStreamAtomicallyToFile(destFile) { out ->
                    source.openStream().use { input ->
                        streamCopyWithCancellation(
                            input = input,
                            output = out,
                            checkCancellation = { callerContext.ensureActive() },
                        )
                    }
                }.getOrElse { err ->
                    return@withContext Result.failure(err)
                }
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", written)
                val share = Intent(Intent.ACTION_SEND).apply {
                    type = mime
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                val chooser = Intent.createChooser(share, "حفظ أو مشاركة القصة").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(chooser)
                Result.success("اختر مكان حفظ أو مشاركة القصة")
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun shareStatusMediaAsync(context: Context, status: StatusItem): Result<Unit> = withContext(Dispatchers.IO) {
        val source = resolveStatusMediaSource(context, status)
            ?: return@withContext Result.failure(IllegalArgumentException("لا توجد وسائط للمشاركة"))
        val isVideo = status.resolvedType() == StatusType.VIDEO
        val ext = if (isVideo) "mp4" else "jpg"
        val mime = if (isVideo) "video/mp4" else "image/jpeg"
        val callerContext = currentCoroutineContext()
        return@withContext try {
            val dir = File(context.cacheDir, "shared_files").apply { mkdirs() }
            val destFile = File(dir, "wesal_story_${status.id.ifBlank { "media" }}.$ext")
            val written = writeStreamAtomicallyToFile(destFile) { out ->
                source.openStream().use { input ->
                    streamCopyWithCancellation(
                        input = input,
                        output = out,
                        checkCancellation = { callerContext.ensureActive() },
                    )
                }
            }.getOrElse { err ->
                return@withContext Result.failure(err)
            }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", written)
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri)
                if (!status.caption.isNullOrBlank()) {
                    putExtra(Intent.EXTRA_TEXT, status.caption)
                }
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(shareIntent, "مشاركة القصة").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun shareStatusMedia(context: Context, status: StatusItem): Result<Unit> {
        val rawBase64 = status.mediaBase64 ?: return Result.failure(IllegalArgumentException("لا توجد وسائط للمشاركة"))
        val isVideo = status.resolvedType() == StatusType.VIDEO
        val ext = if (isVideo) "mp4" else "jpg"
        val mime = if (isVideo) "video/mp4" else "image/jpeg"
        return try {
            val bytes = Base64.decode(rawBase64, Base64.DEFAULT)
            val dir = File(context.cacheDir, "shared_files").apply { mkdirs() }
            val file = File(dir, "wesal_story_${status.id.ifBlank { "media" }}.$ext")
            writeStreamAtomicallyToFile(file) { out -> out.write(bytes) }.getOrThrow()
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri)
                if (!status.caption.isNullOrBlank()) {
                    putExtra(Intent.EXTRA_TEXT, status.caption)
                }
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(shareIntent, "مشاركة القصة").apply {
                if (context !is android.app.Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            context.startActivity(chooser)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun readFileToBase64(context: Context, uri: Uri): Result<EncodedDocument> = withContext(Dispatchers.IO) {
        try {
            val resolver = context.contentResolver
            val mimeType = resolver.getType(uri) ?: "application/octet-stream"
            var fileName = "document"
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (nameIdx >= 0) {
                            fileName = cursor.getString(nameIdx) ?: "document"
                        }
                    }
                }

            val bytes = resolver.openInputStream(uri)?.use { it.readBytes() }
                ?: return@withContext Result.failure(IllegalArgumentException("تعذر قراءة الملف المختار"))

            if (bytes.size > MAX_FILE_BYTES) {
                return@withContext Result.failure(
                    IllegalArgumentException("الحد الأقصى لحجم الملف للمزامنة السحابية هو 400 كيلوبايت")
                )
            }

            val base64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
            Result.success(
                EncodedDocument(
                    base64 = base64,
                    fileName = fileName.take(150),
                    mimeType = mimeType.take(90),
                    sizeBytes = bytes.size.toLong(),
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private val bitmapCache = object : LruCache<String, Bitmap>(16 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            (value.allocationByteCount / 1024).coerceAtLeast(1)
    }

    @Volatile
    private var preferCompactBitmapConfig: Boolean = false

    fun configureBitmapCacheForTier(maxKb: Int, preferRgb565: Boolean) {
        preferCompactBitmapConfig = preferRgb565
        runCatching { bitmapCache.resize(maxKb.coerceIn(2 * 1024, 32 * 1024)) }
    }

    fun bitmapCacheMaxSizeKb(): Int = bitmapCache.maxSize()

    fun clearBitmapCache() {
        runCatching { bitmapCache.evictAll() }
    }

    fun trimBitmapCache() {
        runCatching { bitmapCache.trimToSize(bitmapCache.maxSize() / 2) }
    }

    private fun cacheKeyFor(base64: String, maxDimensionPx: Int = 0): String =
        if (maxDimensionPx > 0) {
            "${base64.length}:${base64.hashCode()}:$maxDimensionPx"
        } else {
            "${base64.length}:${base64.hashCode()}"
        }

    fun getCachedBitmap(base64: String?, maxDimensionPx: Int = 0): Bitmap? {
        if (base64.isNullOrBlank()) return null
        return bitmapCache.get(cacheKeyFor(base64, maxDimensionPx))
            ?: if (maxDimensionPx > 0) bitmapCache.get(cacheKeyFor(base64, 0)) else null
    }

    fun decodeBase64ToBitmap(base64: String?, maxDimensionPx: Int = 0): Bitmap? {
        if (base64.isNullOrBlank()) return null
        getCachedBitmap(base64, maxDimensionPx)?.let { return it }
        val key = cacheKeyFor(base64, maxDimensionPx)
        return try {
            val bytes = Base64.decode(base64, Base64.DEFAULT)
            val decoded = if (maxDimensionPx > 0) {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                val sample = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxDimensionPx)
                val opts = BitmapFactory.Options().apply {
                    inSampleSize = sample
                    if (preferCompactBitmapConfig) {
                        inPreferredConfig = Bitmap.Config.RGB_565
                    }
                }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            } else {
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }
            decoded?.also { bmp ->
                bitmapCache.put(key, bmp)
            }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun decodeBase64ToBitmapAsync(base64: String?, maxDimensionPx: Int = 0): Bitmap? {
        if (base64.isNullOrBlank()) return null
        getCachedBitmap(base64, maxDimensionPx)?.let { return it }
        return withContext(Dispatchers.Default) {
            decodeBase64ToBitmap(base64, maxDimensionPx)
        }
    }

    suspend fun openBase64FileAsync(
        context: Context,
        base64: String,
        fileName: String,
        mimeType: String,
    ): Result<Unit> {
        return runCatching {
            val uri = withContext(Dispatchers.IO) {
                val bytes = Base64.decode(base64, Base64.DEFAULT)
                val dir = File(context.cacheDir, "shared_files").apply { mkdirs() }
                val safeName = fileName.replace(Regex("[^a-zA-Z0-9._\\-\\u0600-\\u06FF]"), "_")
                val file = File(dir, safeName.ifBlank { "file.bin" })
                writeStreamAtomicallyToFile(file) { out -> out.write(bytes) }.getOrThrow()
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            }
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mimeType.ifBlank { "*/*" })
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(intent, fileName).apply {
                if (context !is android.app.Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            withContext(Dispatchers.Main) {
                context.startActivity(chooser)
            }
        }
    }

    fun openBase64File(context: Context, base64: String, fileName: String, mimeType: String): Result<Unit> {
        return try {
            val bytes = Base64.decode(base64, Base64.DEFAULT)
            val dir = File(context.cacheDir, "shared_files").apply { mkdirs() }
            val safeName = fileName.replace(Regex("[^a-zA-Z0-9._\\-\\u0600-\\u06FF]"), "_")
            val file = File(dir, safeName.ifBlank { "file.bin" })
            writeStreamAtomicallyToFile(file) { out -> out.write(bytes) }.getOrThrow()
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mimeType.ifBlank { "*/*" })
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(intent, fileName).apply {
                if (context !is android.app.Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            context.startActivity(chooser)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun calculateCacheSizeBytes(context: Context): Long = withContext(Dispatchers.IO) {
        fun folderSize(dir: File?): Long {
            if (dir == null || !dir.exists()) return 0L
            return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        }
        folderSize(context.cacheDir)
    }

    suspend fun clearAppCache(context: Context): Long = withContext(Dispatchers.IO) {
        val before = calculateCacheSizeBytes(context)
        context.cacheDir.listFiles()?.forEach { child ->
            runCatching { child.deleteRecursively() }
        }
        before
    }

    internal fun calculateInSampleSize(
        rawWidth: Int,
        rawHeight: Int,
        maxDimension: Int = MAX_IMAGE_DIMENSION,
    ): Int {
        if (rawWidth <= 0 || rawHeight <= 0 || maxDimension <= 0) return 1
        var inSampleSize = 1
        while (max(rawWidth / inSampleSize, rawHeight / inSampleSize) > maxDimension * 2) {
            inSampleSize *= 2
        }
        return inSampleSize.coerceAtLeast(1)
    }

    private fun decodeScaledBitmap(context: Context, uri: Uri): Bitmap? {
        val rawBitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                val width = info.size.width
                val height = info.size.height
                val maxSide = max(width, height)
                if (maxSide > MAX_IMAGE_DIMENSION) {
                    val ratio = MAX_IMAGE_DIMENSION.toFloat() / maxSide.toFloat()
                    decoder.setTargetSize(
                        max(1, (width * ratio).toInt()),
                        max(1, (height * ratio).toInt())
                    )
                }
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
            val inSample = calculateInSampleSize(bounds.outWidth, bounds.outHeight, MAX_IMAGE_DIMENSION)
            val orientation = context.contentResolver.openInputStream(uri)?.use { exifStream ->
                runCatching {
                    ExifInterface(exifStream).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL,
                    )
                }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
            } ?: ExifInterface.ORIENTATION_NORMAL

            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = inSample }
            val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: return null

            val rotated = rotateAndFlipBitmap(decoded, orientation)
            if (rotated !== decoded && !decoded.isRecycled) {
                decoded.recycle()
            }
            rotated
        } ?: return null

        val maxSide = max(rawBitmap.width, rawBitmap.height)
        if (maxSide <= MAX_IMAGE_DIMENSION) return rawBitmap
        val scale = MAX_IMAGE_DIMENSION.toFloat() / maxSide.toFloat()
        val scaled = Bitmap.createScaledBitmap(
            rawBitmap,
            max(1, (rawBitmap.width * scale).toInt()),
            max(1, (rawBitmap.height * scale).toInt()),
            true
        )
        if (scaled != rawBitmap) rawBitmap.recycle()
        return scaled
    }
}
