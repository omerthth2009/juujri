package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.data.media.ChatMediaManager
import com.example.data.media.MediaAttachmentKind
import com.example.data.media.MediaCompressor
import com.example.data.model.Chat
import com.example.data.model.ChatType
import com.example.data.model.DirectoryUser
import com.example.data.model.Message
import com.example.data.model.MessageType
import com.google.firebase.Timestamp
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.util.Date
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WesalMediaMessagingTest {

    @Test
    fun `validateFileSizeBytes enforces exact 30 MB boundary and reports actual readable size`() {
        assertEquals(31_457_280L, ChatMediaManager.MAX_CHAT_MEDIA_BYTES)

        assertTrue(ChatMediaManager.validateFileSizeBytes(null).isSuccess)
        assertTrue(ChatMediaManager.validateFileSizeBytes(-1L).isSuccess)
        assertTrue(ChatMediaManager.validateFileSizeBytes(1L).isSuccess)
        assertTrue(ChatMediaManager.validateFileSizeBytes(ChatMediaManager.MAX_CHAT_MEDIA_BYTES).isSuccess)

        val zeroFailure = ChatMediaManager.validateFileSizeBytes(0L)
        assertTrue(zeroFailure.isFailure)

        val overBytes = ChatMediaManager.MAX_CHAT_MEDIA_BYTES + 1L
        val overFailure = ChatMediaManager.validateFileSizeBytes(overBytes)
        assertTrue(overFailure.isFailure)
        val overMsg = overFailure.exceptionOrNull()?.message.orEmpty()
        assertTrue(overMsg.contains("30.0 MB"))
        assertTrue(overMsg.contains("30 MB"))

        val largeFailure = ChatMediaManager.validateFileSizeBytes(45L * 1024L * 1024L)
        assertTrue(largeFailure.exceptionOrNull()?.message.orEmpty().contains("45.0 MB"))
    }

    @Test
    fun `formatReadableSize and formatDurationLabel format metrics consistently`() {
        assertEquals("512 B", ChatMediaManager.formatReadableSize(512L))
        assertEquals("1 KB", ChatMediaManager.formatReadableSize(1024L))
        assertEquals("24 KB", ChatMediaManager.formatReadableSize(24L * 1024L))
        assertEquals("1.5 MB", ChatMediaManager.formatReadableSize(1_572_864L))
        assertEquals("30.0 MB", ChatMediaManager.formatReadableSize(ChatMediaManager.MAX_CHAT_MEDIA_BYTES))

        assertEquals("00:00", ChatMediaManager.formatDurationLabel(0L))
        assertEquals("00:09", ChatMediaManager.formatDurationLabel(9_400L))
        assertEquals("01:05", ChatMediaManager.formatDurationLabel(65_000L))
        assertEquals("1:01:05", ChatMediaManager.formatDurationLabel(3_665_000L))
    }

    @Test
    fun `resolveMimeAndKind resolves supported image and video types and rejects unsupported files`() {
        assertEquals("image/jpeg" to MediaAttachmentKind.IMAGE, ChatMediaManager.resolveMimeAndKind("image/jpg", "pic.jpg"))
        assertEquals("image/png" to MediaAttachmentKind.IMAGE, ChatMediaManager.resolveMimeAndKind("image/png", "shot.png"))
        assertEquals("image/webp" to MediaAttachmentKind.IMAGE, ChatMediaManager.resolveMimeAndKind("image/webp", "sticker.webp"))
        assertEquals("video/mp4" to MediaAttachmentKind.VIDEO, ChatMediaManager.resolveMimeAndKind("video/mp4", "clip.mp4"))
        assertEquals(
            "video/mp4" to MediaAttachmentKind.VIDEO,
            ChatMediaManager.resolveMimeAndKind("application/octet-stream", "holiday_clip.mp4"),
        )

        assertNull(ChatMediaManager.resolveMimeAndKind("application/pdf", "contract.pdf"))
        assertNull(ChatMediaManager.resolveMimeAndKind("text/plain", "notes.txt"))
        assertNull(ChatMediaManager.resolveMimeAndKind("image/jpeg", "pic.jpg", forcedKind = MediaAttachmentKind.VIDEO))
        assertNull(ChatMediaManager.resolveMimeAndKind("video/mp4", "clip.mp4", forcedKind = MediaAttachmentKind.IMAGE))
    }

    @Test
    fun `compressImageFileForUpload downscales 4K images to 1920px max dimension and compresses quality under 30 MB`(): Unit = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val srcDir = File(context.cacheDir, "test_compress_src").apply { mkdirs() }
        val dstDir = File(context.cacheDir, "test_compress_dst").apply { mkdirs() }
        val largeJpg = File(srcDir, "huge_4k_photo.jpg")
        val smallJpg = File(srcDir, "small_photo.jpg")

        // Generate a 3840x2160 high-detail JPEG so quality=100 has realistic compressible payload
        val largeBmp = Bitmap.createBitmap(3840, 2160, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(largeBmp)
        val paint = Paint()
        for (i in 0 until 24) {
            paint.color = Color.rgb((i * 37) % 255, (i * 73) % 255, (i * 113) % 255)
            canvas.drawRect((i * 160).toFloat(), 0f, ((i + 1) * 160).toFloat(), 2160f, paint)
        }
        FileOutputStream(largeJpg).use { out ->
            largeBmp.compress(Bitmap.CompressFormat.JPEG, 100, out)
        }
        largeBmp.recycle()

        val smallBmp = Bitmap.createBitmap(800, 600, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.rgb(30, 64, 175))
        }
        FileOutputStream(smallJpg).use { out ->
            smallBmp.compress(Bitmap.CompressFormat.JPEG, 95, out)
        }
        smallBmp.recycle()

        try {
            val largeResult = MediaCompressor.compressImageFileForUpload(
                sourceFile = largeJpg,
                destDir = dstDir,
                fileBaseName = "out_4k",
                sourceMimeType = "image/jpeg",
            )
            assertTrue(largeResult.isSuccess)
            val compressedLarge = largeResult.getOrThrow()
            assertEquals(1920, compressedLarge.width)
            assertEquals(1080, compressedLarge.height)
            assertEquals(3840, compressedLarge.originalWidth)
            assertEquals(2160, compressedLarge.originalHeight)
            assertEquals("image/jpeg", compressedLarge.mimeType)
            assertTrue(compressedLarge.wasDownscaled)
            assertTrue(compressedLarge.compressedBytes in 1L..MediaCompressor.MAX_CHAT_MEDIA_BYTES)
            assertTrue(compressedLarge.compressedBytes < compressedLarge.originalBytes)
            assertTrue(compressedLarge.file.exists())

            // Smaller images (< 1920px) are NOT upscaled
            val smallResult = MediaCompressor.compressImageFileForUpload(
                sourceFile = smallJpg,
                destDir = dstDir,
                fileBaseName = "out_small",
                sourceMimeType = "image/jpeg",
            )
            assertTrue(smallResult.isSuccess)
            val compressedSmall = smallResult.getOrThrow()
            assertEquals(800, compressedSmall.width)
            assertEquals(600, compressedSmall.height)
            assertFalse(compressedSmall.wasDownscaled)
            assertTrue(compressedSmall.compressedBytes in 1L..MediaCompressor.MAX_CHAT_MEDIA_BYTES)
        } finally {
            srcDir.deleteRecursively()
            dstDir.deleteRecursively()
        }
    }

    @Test
    fun `inspectAndStageMediaUri downscales oversized images to 1920px, creates thumbnail, promotes to cache, and cleans up`(): Unit = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val sourceFile = File(context.cacheDir, "test_sample_photo.png")
        val bmp = Bitmap.createBitmap(2400, 1200, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.rgb(16, 185, 129))
        }
        FileOutputStream(sourceFile).use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        bmp.recycle()

        try {
            val stagedResult = ChatMediaManager.inspectAndStageMediaUri(
                context = context,
                uri = Uri.fromFile(sourceFile),
                forcedKind = MediaAttachmentKind.IMAGE,
            )
            assertTrue(stagedResult.isSuccess)
            val staged = stagedResult.getOrThrow()
            assertEquals(MediaAttachmentKind.IMAGE, staged.kind)
            assertTrue(staged.mimeType in setOf("image/jpeg", "image/webp"))
            assertEquals(1920, staged.width)
            assertEquals(960, staged.height)
            assertTrue(staged.wasCompressed)
            assertTrue(staged.fileSizeBytes in 1L..ChatMediaManager.MAX_CHAT_MEDIA_BYTES)
            assertTrue(File(staged.stagedFilePath).exists())
            assertNotNull(staged.thumbnailFilePath)
            val thumbPath = staged.thumbnailFilePath!!
            assertTrue(File(thumbPath).exists())

            val ext = ChatMediaManager.extensionForMime(staged.mimeType, MediaAttachmentKind.IMAGE)
            val cachedFile = ChatMediaManager.promoteStagedFileToMediaCache(
                context = context,
                stagedFilePath = staged.stagedFilePath,
                cacheKey = "msg_test_media_1",
                extension = ext,
            )
            assertNotNull(cachedFile)
            assertTrue(cachedFile!!.exists())
            assertEquals(
                cachedFile.absolutePath,
                ChatMediaManager.cachedMediaFileIfExists(context, "msg_test_media_1", ext)?.absolutePath,
            )

            ChatMediaManager.cleanupStagedFiles(staged.stagedFilePath, thumbPath)
            assertFalse(File(staged.stagedFilePath).exists())
            assertFalse(File(thumbPath).exists())
            cachedFile.delete()
        } finally {
            sourceFile.delete()
        }
    }

    @Test
    fun `inspectAndStageMediaUri aborts files exceeding 30 MB and handles unreadable uri`(): Unit = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()

        val missingResult = ChatMediaManager.inspectAndStageMediaUri(
            context = context,
            uri = Uri.fromFile(File(context.cacheDir, "does_not_exist_12345.mp4")),
            forcedKind = MediaAttachmentKind.VIDEO,
        )
        assertTrue(missingResult.isFailure)

        val oversizedSparseFile = File(context.cacheDir, "oversized_test_clip.mp4")
        RandomAccessFile(oversizedSparseFile, "rw").use { raf ->
            raf.setLength(ChatMediaManager.MAX_CHAT_MEDIA_BYTES + 1024L)
        }
        try {
            val stagedDirBefore = File(context.cacheDir, "staged_media").listFiles()?.size ?: 0
            val result = ChatMediaManager.inspectAndStageMediaUri(
                context = context,
                uri = Uri.fromFile(oversizedSparseFile),
                forcedKind = MediaAttachmentKind.VIDEO,
            )
            assertTrue(result.isFailure)
            assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("30 MB"))
            val stagedDirAfter = File(context.cacheDir, "staged_media").listFiles()?.size ?: 0
            assertEquals(stagedDirBefore, stagedDirAfter)
        } finally {
            oversizedSparseFile.delete()
        }
    }

    @Test
    fun `message media helpers clamp aspect ratios and resolve delivery states cleanly`() {
        val wideImg = Message(
            id = "doc_1",
            messageId = "stable_1",
            chatId = "c1",
            senderId = "alice",
            participantIds = listOf("alice", "bob"),
            type = MessageType.IMAGE.name,
            mediaUrl = "https://storage.example/pic.jpg",
            width = 4000L,
            height = 1000L,
            deliveryStatus = "SENT",
            deliveredTo = listOf("alice"),
            readBy = listOf("alice"),
        )
        assertEquals("stable_1", wideImg.effectiveMessageId())
        assertEquals(1.85f, wideImg.resolvedAspectRatio(), 0.001f)
        assertTrue(wideImg.hasRenderableMedia())
        assertEquals("SENT", wideImg.resolvedDeliveryStatus("alice"))

        val tallVid = wideImg.copy(
            messageId = null,
            width = 500L,
            height = 2000L,
            deliveredTo = listOf("alice", "bob"),
        )
        assertEquals("doc_1", tallVid.effectiveMessageId())
        assertEquals(0.68f, tallVid.resolvedAspectRatio(), 0.001f)
        assertEquals("DELIVERED", tallVid.resolvedDeliveryStatus("alice"))

        val readVid = tallVid.copy(readBy = listOf("alice", "bob"))
        assertEquals("READ", readVid.resolvedDeliveryStatus("alice"))
    }

    @Test
    fun `chat typing status helpers exclude self, auto-expire by TTL, and format summaries`() {
        val now = 1_700_000_000_000L
        val directory = mapOf(
            "bob" to DirectoryUser(uid = "bob", displayName = "سارة"),
            "carol" to DirectoryUser(uid = "carol", displayName = "عمر"),
        )
        val groupChat = Chat(
            id = "grp_1",
            type = ChatType.GROUP.name,
            participantIds = listOf("alice", "bob", "carol", "dave"),
            participantNames = mapOf("dave" to "ليلى"),
            typingUsers = mapOf(
                "alice" to Timestamp(Date(now - 500L)), // Self: must be excluded
                "bob" to Timestamp(Date(now - 2_000L)), // Active
                "carol" to Timestamp(Date(now - 1_000L)), // Active & newer
                "dave" to Timestamp(Date(now - Chat.TYPING_TTL_MS - 500L)), // Expired
            ),
        )

        val active = groupChat.activeTypingNames("alice", nowMillis = now, directoryMap = directory)
        assertEquals(listOf("عمر", "سارة"), active)
        assertEquals("عمر وسارة يكتبان…", Chat.formatTypingSummary(active, isGroup = true))
        assertEquals("يكتب الآن…", Chat.formatTypingSummary(active, isGroup = false))
        assertEquals("أحمد و2 آخرين يكتبون…", Chat.formatTypingSummary(listOf("أحمد", "سارة", "عمر"), isGroup = true))
        assertEquals("", Chat.formatTypingSummary(emptyList(), isGroup = false))

        // Earliest expiry is Bob (2,000ms elapsed out of 7,500ms TTL -> ~5,550ms remaining)
        val nextDelay = groupChat.nextTypingExpiryDelayMillis("alice", nowMillis = now)
        assertNotNull(nextDelay)
        assertTrue(nextDelay!! in 5_400L..5_650L)

        // Once clock advances past TTL, all entries expire and delay returns null
        val afterExpiry = now + Chat.TYPING_TTL_MS + 100L
        assertTrue(groupChat.activeTypingNames("alice", nowMillis = afterExpiry, directoryMap = directory).isEmpty())
        assertNull(groupChat.nextTypingExpiryDelayMillis("alice", nowMillis = afterExpiry))
    }
}
