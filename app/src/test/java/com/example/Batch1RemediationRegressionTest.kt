package com.example

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import com.example.data.firestore.FirestoreProvider
import com.example.data.firestore.observeLatestNonBlocking
import com.example.data.media.MediaCompressor
import com.example.data.media.SupabaseStorageRepository
import com.example.data.model.AuthorStatusGroup
import com.example.data.model.DirectoryUser
import com.example.data.model.Message
import com.example.data.model.OutboxMessage
import com.example.data.model.PrivateUser
import com.example.data.model.StatusItem
import com.example.data.model.StatusType
import com.example.data.repository.auth.AuthProfileUsernameDelegate
import com.example.ui.screens.QrCodeUtils
import com.example.ui.screens.StatusStoryViewerDialog
import com.example.ui.screens.StoryPreviewBitmapManager
import com.example.ui.theme.WesalTheme
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Batch1RemediationRegressionTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var appContext: Context

    @Before
    fun setUp() {
        appContext = ApplicationProvider.getApplicationContext()
        if (FirebaseApp.getApps(appContext).isEmpty()) {
            FirebaseApp.initializeApp(
                appContext,
                FirebaseOptions.Builder()
                    .setApplicationId("1:88281940418:android:09cc7d6eff5f30b85f965b")
                    .setApiKey("AIzaSyTestKeyForRobolectricUnitTests0000")
                    .setProjectId("wesal-ff549")
                    .build(),
            )
        }
    }

    // --- B-01: Non-blocking Firestore snapshot flow ---

    @Test
    fun b01_slowCollectorDoesNotBlockSharedExecutor_preservesLatestAndErrors() = runBlocking {
        val singleThreadExecutor = Executors.newSingleThreadExecutor()
        try {
            val unregistered = AtomicBoolean(false)
            val allPublished = CountDownLatch(1)
            val received = mutableListOf<Int>()
            val gateFirst = CompletableDeferred<Unit>()

            val flow = observeLatestNonBlocking<Int>(singleThreadExecutor) { exec, onValue, _ ->
                exec.execute {
                    for (i in 1..250) {
                        onValue(i)
                    }
                    allPublished.countDown()
                }
                val remove: () -> Unit = { unregistered.set(true) }
                remove
            }

            val job = launch(Dispatchers.Default) {
                flow.collect { value ->
                    received.add(value)
                    if (value == 1) {
                        gateFirst.await()
                    }
                }
            }

            assertTrue(
                "Shared single-thread executor must finish publishing 250 snapshots without blocking on a slow collector",
                allPublished.await(2, TimeUnit.SECONDS),
            )
            // Prove the executor thread itself is immediately free to run unrelated work.
            val sideTaskRan = CountDownLatch(1)
            singleThreadExecutor.execute { sideTaskRan.countDown() }
            assertTrue("Executor must remain responsive while collector is stalled", sideTaskRan.await(1, TimeUnit.SECONDS))

            gateFirst.complete(Unit)
            withTimeout(2_000L) {
                while (received.lastOrNull() != 250) {
                    delay(10L)
                }
            }
            assertEquals("Latest state must be preserved under backpressure", 250, received.last())
            job.cancel()
            job.join()
            assertTrue("Listener must be unregistered upon cancellation", unregistered.get())

            // Verify error propagation
            val expectedError = IllegalStateException("snapshot_boom")
            var caught: Throwable? = null
            val errorFlow = observeLatestNonBlocking<Int>(singleThreadExecutor) { exec, _, onError ->
                exec.execute { onError(expectedError) }
                val remove: () -> Unit = {}
                remove
            }
            try {
                errorFlow.toList()
            } catch (t: Throwable) {
                caught = t
            }
            assertSame("Terminal error must propagate unchanged", expectedError, caught)
        } finally {
            singleThreadExecutor.shutdownNow()
        }
    }

    // --- A-02: QR bitmap memory handling ---

    @Test
    fun a02_qrInSampleSizeBoundsMassiveImagesAndDecodeFromUriWorks() {
        val sample4k = QrCodeUtils.calculateQrInSampleSize(4000, 3000)
        assertTrue("4000x3000 must be downsampled", sample4k >= 2)
        val decodedPixels4k = (4000L / sample4k) * (3000L / sample4k)
        assertTrue("4k pixel count must fit budget (was $decodedPixels4k)", decodedPixels4k <= 3_500_000L)

        val sample48mp = QrCodeUtils.calculateQrInSampleSize(8000, 6000)
        assertTrue("8000x6000 must be downsampled by >= 4", sample48mp >= 4)
        val decodedPixels48mp = (8000L / sample48mp) * (6000L / sample48mp)
        assertTrue("48MP pixel count must fit budget (was $decodedPixels48mp)", decodedPixels48mp <= 3_500_000L)

        // Generate a real QR bitmap (>1000px to verify intermediate scaled bitmap recycle without recycling caller bitmap)
        val qrBitmap = QrCodeUtils.generateQrBitmap("wesal://u/wesal_tester", sizePx = 1080)
        assertFalse(qrBitmap.isRecycled)
        val decodedDirect = QrCodeUtils.decodeQrFromBitmap(qrBitmap)
        assertEquals("wesal://u/wesal_tester", decodedDirect)
        assertFalse("Caller-owned QR bitmap must not be recycled by decodeQrFromBitmap", qrBitmap.isRecycled)

        val tempQrFile = File(appContext.cacheDir, "batch1_qr_test.png")
        try {
            tempQrFile.outputStream().use { out ->
                qrBitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            val decodedFromUri = QrCodeUtils.decodeQrFromUri(appContext, Uri.fromFile(tempQrFile))
            assertEquals("wesal://u/wesal_tester", decodedFromUri)
        } finally {
            tempQrFile.delete()
            qrBitmap.recycle()
        }
    }

    // --- A-03: Video Base64 size-check ordering ---

    @Test
    fun a03_oversizedVideoRejectedBeforeReadingFullStreamIntoRam() = runBlocking {
        val oversizeFile = File(appContext.cacheDir, "batch1_oversize_video.mp4")
        try {
            val size = (400 * 1024) + 2048
            oversizeFile.outputStream().use { out ->
                out.write(ByteArray(size) { 0x2A })
            }
            val result = MediaCompressor.encodeVideoToBase64WithThumb(appContext, Uri.fromFile(oversizeFile))
            assertTrue("Oversized video file must fail", result.isFailure)
            val message = result.exceptionOrNull()?.message.orEmpty()
            assertTrue("Expected Arabic 400KB size error, got: $message", message.contains("400"))

            // Also verify readStreamBytesWithLimit stops immediately past maxBytes without draining a 5MB stream.
            val totalRead = AtomicInteger(0)
            val trackingStream = object : InputStream() {
                private val totalBytes = 5 * 1024 * 1024
                private var remaining = totalBytes

                override fun read(): Int = throw UnsupportedOperationException()

                override fun read(b: ByteArray, off: Int, len: Int): Int {
                    if (remaining <= 0) return -1
                    val count = minOf(len, remaining)
                    java.util.Arrays.fill(b, off, off + count, 1.toByte())
                    remaining -= count
                    totalRead.addAndGet(count)
                    return count
                }
            }
            val bounded = MediaCompressor.readStreamBytesWithLimit(trackingStream, 400 * 1024)
            assertNull("Oversized stream must return null", bounded)
            assertTrue(
                "Stream reader must stop shortly after exceeding limit (read=${totalRead.get()})",
                totalRead.get() <= (400 * 1024) + (16 * 1024),
            )
        } finally {
            oversizeFile.delete()
        }
    }

    // --- B-05: Streaming status media operations ---

    @Test
    fun b05_streamCopyPreservesIntegrityAcrossZeroByteReadsAndAtomicWriteProtectsExistingFiles() {
        val payload = ByteArray(48 * 1024) { idx -> (idx * 31).toByte() }
        val flakyStream = object : InputStream() {
            private var pos = 0
            private var emitZero = true

            override fun read(): Int = if (pos < payload.size) payload[pos++].toInt() and 0xFF else -1

            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (pos >= payload.size) return -1
                if (emitZero) {
                    emitZero = false
                    return 0
                }
                emitZero = true
                val count = minOf(4096, len, payload.size - pos)
                System.arraycopy(payload, pos, b, off, count)
                pos += count
                return count
            }
        }
        val out = ByteArrayOutputStream()
        val copied = MediaCompressor.streamCopyWithCancellation(flakyStream, out)
        assertEquals(payload.size.toLong(), copied)
        assertArrayEquals("Streaming copy must be byte-for-byte identical", payload, out.toByteArray())

        // Verify atomic write preserves existing destination file on IO failure and on CancellationException
        val destDir = File(appContext.cacheDir, "batch1_atomic_test").apply { mkdirs() }
        val destFile = File(destDir, "existing_story.mp4")
        val originalContent = "ORIGINAL_GOOD_MEDIA".toByteArray()
        try {
            destFile.writeBytes(originalContent)

            val ioFail = MediaCompressor.writeStreamAtomicallyToFile(destFile) { target ->
                target.write("PARTIAL".toByteArray())
                throw IOException("disk full")
            }
            assertTrue(ioFail.isFailure)
            assertArrayEquals("Existing file must stay untouched after IO failure", originalContent, destFile.readBytes())
            assertEquals("No leftover .tmp files allowed", 1, destDir.listFiles()?.size ?: 0)

            var caughtCancel = false
            try {
                MediaCompressor.writeStreamAtomicallyToFile(destFile) { target ->
                    target.write("CANCEL_PARTIAL".toByteArray())
                    throw CancellationException("user cancelled")
                }
            } catch (_: CancellationException) {
                caughtCancel = true
            }
            assertTrue("CancellationException must propagate", caughtCancel)
            assertArrayEquals("Existing file must stay untouched after cancellation", originalContent, destFile.readBytes())
            assertEquals("No leftover .tmp files allowed after cancellation", 1, destDir.listFiles()?.size ?: 0)

            val successContent = "NEW_COMPLETE_MEDIA".toByteArray()
            val ok = MediaCompressor.writeStreamAtomicallyToFile(destFile) { target ->
                MediaCompressor.streamCopyWithCancellation(ByteArrayInputStream(successContent), target)
            }
            assertTrue(ok.isSuccess)
            assertArrayEquals(successContent, destFile.readBytes())
            assertEquals("No leftover .tmp files allowed after success", 1, destDir.listFiles()?.size ?: 0)
        } finally {
            destDir.deleteRecursively()
        }
    }

    // --- B-02: Story Studio preview scaling & safe deferred recycling ---

    @Test
    fun b02_previewSourceDownscalesAndManagerNeverRecyclesReferencedBitmaps() {
        val external = Bitmap.createBitmap(2400, 1800, Bitmap.Config.ARGB_8888)
        val previewSrc = MediaCompressor.createPreviewSourceBitmap(external, maxDimensionPx = 960)
        assertEquals(960, maxOf(previewSrc.width, previewSrc.height))
        assertFalse("External source must not be recycled", external.isRecycled)

        val manager = StoryPreviewBitmapManager(externalSource = external)
        assertNull(manager.setActiveSource(previewSrc))
        assertFalse("External source can never be recycled", manager.recycleIfSafe(external))
        assertFalse("Active preview source can never be recycled", manager.recycleIfSafe(previewSrc))

        val crop1 = Bitmap.createBitmap(previewSrc, 0, 0, 480, 480)
        val retired0 = manager.markDisplayed(crop1, previewSrc)
        assertNull("External source must never be retired", retired0)
        assertFalse("Currently displayed crop must never be recycled", manager.recycleIfSafe(crop1))

        val crop2 = Bitmap.createBitmap(previewSrc, 120, 120, 480, 480)
        val retired1 = manager.markDisplayed(crop2, previewSrc)
        assertSame("Superseded crop1 should be queued for retirement", crop1, retired1)
        assertFalse("Active crop2 must never be recycled", manager.recycleIfSafe(crop2))
        assertTrue("Superseded crop1 must be safe to recycle after frame handoff", manager.recycleIfSafe(crop1))
        assertTrue("crop1 should now be recycled", crop1.isRecycled)
        assertFalse("crop2 must remain valid", crop2.isRecycled)
        assertFalse("previewSrc must remain valid", previewSrc.isRecycled)
        assertFalse("external must remain valid", external.isRecycled)

        crop2.recycle()
        previewSrc.recycle()
        external.recycle()
    }

    // --- A-12: StatusStoryViewerDialog dismiss moved out of composition ---

    @Test
    fun a12_removingActiveStoryDismissesViaLaunchedEffectWithoutCompositionCrash() {
        val initialStatus = StatusItem(
            id = "story_1",
            authorId = "author_1",
            authorName = "سارة",
            type = StatusType.TEXT.name,
            caption = "مرحباً وصال",
        )
        var activeGroup by mutableStateOf(
            AuthorStatusGroup(
                authorId = "author_1",
                authorName = "سارة",
                authorColorIndex = 0,
                statuses = listOf(initialStatus),
                hasUnseen = true,
            )
        )
        val dismissCount = AtomicInteger(0)

        composeTestRule.setContent {
            WesalTheme {
                StatusStoryViewerDialog(
                    group = activeGroup,
                    currentUserId = "viewer_1",
                    onMarkViewed = {},
                    onDelete = {},
                    onDismiss = { dismissCount.incrementAndGet() },
                )
            }
        }
        composeTestRule.waitForIdle()
        assertEquals(0, dismissCount.get())

        // Remove the active story while the dialog is open.
        composeTestRule.runOnUiThread {
            activeGroup = activeGroup.copy(statuses = emptyList())
        }
        composeTestRule.waitForIdle()
        assertEquals("onDismiss must fire once via LaunchedEffect when active story disappears", 1, dismissCount.get())
    }

    // --- A-18: Null-safe collections & profile link validation preserving existing HTTP links ---

    @Test
    fun a18_nullableStatesDoNotCrashAndExistingHttpProfileLinksRemainReadableAndPreserved() {
        val messages = listOf(
            Message(id = "m1", replyToId = null, deleted = false),
            Message(id = "m2", replyToId = "", deleted = false),
            Message(id = "m3", replyToId = "m1", deleted = true),
            Message(id = "m4", replyToId = "m1", deleted = false),
            Message(id = "m5", replyToId = "m1", deleted = false),
        )
        val counts = messages
            .mapNotNull { msg -> msg.replyToId?.takeIf { !msg.deleted && it.isNotBlank() } }
            .groupingBy { it }
            .eachCount()
        assertEquals(mapOf("m1" to 2), counts)

        val outbox = OutboxMessage(id = "out_1", chatId = "c1", text = "hi")
        val payload = outbox.let {
            mapOf<String, Any?>(
                "id" to it.id,
                "mediaUrl" to null,
                "text" to it.text,
            ).entries.mapNotNull { (k, v) -> v?.let { k to it } }.toMap()
        }
        assertEquals(setOf("id", "text"), payload.keys)
        assertNotNull(payload["id"])

        val delegate = AuthProfileUsernameDelegate(
            db = FirestoreProvider.getInstance(appContext),
            auth = FirebaseAuth.getInstance(),
            storageRepository = SupabaseStorageRepository.getInstance(),
            requireUserId = { "uid_test" },
        )

        // Existing HTTP link stays readable on PrivateUser / DirectoryUser and preserved on unrelated save.
        val legacyHttp = "http://legacy.wesal.example"
        val privateUser = PrivateUser(uid = "uid_1", profileLinks = listOf(legacyHttp))
        val directoryUser = DirectoryUser(uid = "uid_1", profileLinks = listOf(legacyHttp))
        assertEquals(listOf(legacyHttp), privateUser.profileLinks)
        assertEquals(listOf(legacyHttp), directoryUser.profileLinks)

        val preserved = delegate.normalizeProfileLinksForSave(
            inputLinks = listOf(legacyHttp, "wesal.app/me", "https://docs.wesal.app", "https://ignored-4th.app"),
            existingLinks = listOf(legacyHttp),
        )
        assertTrue(preserved.isSuccess)
        assertEquals(
            listOf(legacyHttp, "https://wesal.app/me", "https://docs.wesal.app"),
            preserved.getOrThrow(),
        )

        // Newly added HTTP link must be rejected.
        val rejectedNewHttp = delegate.normalizeProfileLinksForSave(
            inputLinks = listOf("http://new-insecure.example"),
            existingLinks = listOf(legacyHttp),
        )
        assertTrue("New http:// links must be rejected", rejectedNewHttp.isFailure)

        // Dangerous/non-http schemes must be rejected.
        assertTrue(delegate.normalizeProfileLinksForSave(listOf("javascript:alert(1)")).isFailure)
        assertTrue(delegate.normalizeProfileLinksForSave(listOf("file:///etc/passwd")).isFailure)
    }
}
