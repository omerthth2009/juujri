package com.example

import android.content.Context
import android.graphics.Bitmap
import android.util.Base64
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.core.app.ApplicationProvider
import com.example.data.media.MediaCompressor
import com.example.data.media.MediaUploadProgress
import com.example.data.media.PlaybackState
import com.example.data.media.SupabaseAccessDeniedException
import com.example.data.media.SupabaseNetworkException
import com.example.data.media.SupabaseStorageConfig
import com.example.data.media.SupabaseStorageRepository
import com.example.data.media.UploadPhase
import com.example.data.model.Message
import com.example.data.model.MessageType
import com.example.data.model.OutboxMessage
import com.example.data.model.OutboxStatus
import com.example.data.work.OutboxRetryClassifier
import com.example.ui.components.AuroraGlassBackground
import com.example.ui.components.GlassMessageBubble
import com.example.ui.components.LiquidGlassUploadProgressBar
import com.example.ui.components.formattedHeaderLabel
import com.example.ui.screens.OutboxQueueStrip
import com.example.ui.theme.AppAccentPalette
import com.example.ui.theme.WesalTheme
import com.google.firebase.Timestamp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WesalMediaUploadAndOptimizationTest {

    @get:Rule
    val composeRule = createComposeRule()

    private class FakeUploadTransport : Interceptor {
        val uploadedObjects = ConcurrentHashMap<String, ByteArray>()
        var handshakeLatch: CountDownLatch? = null
        var streamGateLatch: CountDownLatch? = null
        val handshakeStarted = CountDownLatch(1)
        val streamStarted = CountDownLatch(1)

        override fun intercept(chain: Interceptor.Chain): Response {
            val req = chain.request()
            val url = req.url.toString()
            return when {
                url.endsWith("/functions/v1/media-gate") -> {
                    val buf = Buffer()
                    req.body?.writeTo(buf)
                    val body = JSONObject(buf.readUtf8())
                    val action = body.optString("action")
                    val path = body.optString("storagePath")
                    if (action == "sign-upload") {
                        handshakeStarted.countDown()
                        handshakeLatch?.await(3, TimeUnit.SECONDS)
                        jsonResp(
                            req,
                            200,
                            JSONObject()
                                .put("signedUrl", "/object/upload/sign/chat_media/$path?token=tok1")
                                .put("bucket", "chat_media")
                                .put("path", path),
                        )
                    } else {
                        jsonResp(
                            req,
                            200,
                            JSONObject()
                                .put("signedUrl", "/object/sign/chat_media/$path?token=dl1")
                                .put("expiresInSeconds", 3600),
                        )
                    }
                }
                url.contains("/storage/v1/object/upload/sign/") -> {
                    streamStarted.countDown()
                    streamGateLatch?.await(3, TimeUnit.SECONDS)
                    val objectPath = url.substringAfter("/storage/v1/object/upload/sign/")
                        .substringBefore("?")
                        .substringAfter("/")
                    val buf = Buffer()
                    req.body?.writeTo(buf)
                    uploadedObjects[objectPath] = buf.readByteArray()
                    jsonResp(req, 200, JSONObject().put("Key", objectPath))
                }
                else -> jsonResp(req, 404, JSONObject().put("error", "not found"))
            }
        }

        private fun jsonResp(req: Request, code: Int, json: JSONObject): Response =
            Response.Builder()
                .request(req)
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message(if (code in 200..299) "OK" else "Error")
                .body(json.toString().toResponseBody("application/json; charset=utf-8".toMediaType()))
                .build()
    }

    private fun createUploadRepo(transport: FakeUploadTransport): SupabaseStorageRepository {
        val client = OkHttpClient.Builder()
            .addInterceptor(transport)
            .build()
        return SupabaseStorageRepository(
            configProvider = {
                SupabaseStorageConfig(
                    baseUrl = "https://fdljfaohfwlqdcroxpen.supabase.co",
                    anonKey = "sb_publishable_test_anon",
                )
            },
            okHttpClient = client,
            firebaseTokenProvider = { "firebase-jwt-uid_test" },
            currentUidProvider = { "uid_test" },
        )
    }

    @Test
    fun `honest upload progress fraction and formatted headers never fake percentages`() {
        assertNull(MediaUploadProgress.computeHonestFraction(0L, 0L))
        assertNull(MediaUploadProgress.computeHonestFraction(512L, -1L))
        assertEquals(0f, MediaUploadProgress.computeHonestFraction(0L, 1000L)!!, 0.0001f)
        assertEquals(0.42f, MediaUploadProgress.computeHonestFraction(420L, 1000L)!!, 0.0001f)
        assertEquals(1f, MediaUploadProgress.computeHonestFraction(1000L, 1000L)!!, 0.0001f)

        val handshake = MediaUploadProgress.handshake("o1", 200_000L, "جارٍ تجهيز رابط الرفع الآمن…")
        assertTrue(handshake.isIndeterminate)
        assertEquals(UploadPhase.HANDSHAKE, handshake.phase)
        assertFalse(handshake.formattedHeaderLabel().contains("%"))

        val unknownTotal = MediaUploadProgress.uploading("o1", 10_000L, 0L, "جارٍ رفع الوسائط…")
        assertTrue(unknownTotal.isIndeterminate)
        assertFalse(unknownTotal.formattedHeaderLabel().contains("%"))

        val determinate = MediaUploadProgress.uploading("o1", 42_000L, 100_000L, "جارٍ رفع الوسائط…")
        assertFalse(determinate.isIndeterminate)
        assertEquals(0.42f, determinate.fraction, 0.0001f)
        assertEquals("جارٍ رفع الوسائط… (42%)", determinate.formattedHeaderLabel())
    }

    @Test
    fun `multi-chunk upload emits real HANDSHAKE, intermediate byte progress, and FINALIZING phases`(): Unit = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val transport = FakeUploadTransport()
        val repo = createUploadRepo(transport)

        val totalSize = 160 * 1024
        val file = File(context.cacheDir, "upload_progress_sample.bin").apply {
            writeBytes(ByteArray(totalSize) { (it % 251).toByte() })
        }
        val phases = mutableListOf<UploadPhase>()
        val bytesEvents = mutableListOf<Pair<Long, Long>>()

        val res = repo.uploadFile(
            storagePath = "chat_media/c1/uid_test/sample.bin",
            file = file,
            contentType = "application/octet-stream",
            operationId = "op_multi_chunk",
            onPhaseChange = { phases.add(it) },
            onProgress = { uploaded, total -> bytesEvents.add(uploaded to total) },
        )

        assertTrue("Expected upload success: ${res.exceptionOrNull()}", res.isSuccess)
        assertEquals(
            listOf(UploadPhase.HANDSHAKE, UploadPhase.UPLOADING, UploadPhase.FINALIZING),
            phases,
        )
        assertEquals(0L, bytesEvents.first().first)
        assertTrue(
            "Expected intermediate progress chunks between 0 and $totalSize, got $bytesEvents",
            bytesEvents.any { (uploaded, _) -> uploaded in 1L until totalSize.toLong() },
        )
        assertEquals(totalSize.toLong(), bytesEvents.last().first)
        assertTrue(bytesEvents.zipWithNext().all { (a, b) -> a.first <= b.first })
        file.delete()
    }

    @Test
    fun `cancelTransfer aborts during handshake and stream upload cleanly`(): Unit = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val file = File(context.cacheDir, "upload_cancel_sample.bin").apply {
            writeBytes(ByteArray(64 * 1024) { 7 })
        }

        // 1. Cancel during HANDSHAKE
        val handshakeTransport = FakeUploadTransport().apply {
            handshakeLatch = CountDownLatch(1)
        }
        val repo1 = createUploadRepo(handshakeTransport)
        val job1 = async(Dispatchers.IO) {
            repo1.uploadFile(
                storagePath = "chat_media/c1/uid_test/cancel_handshake.bin",
                file = file,
                contentType = "application/octet-stream",
                operationId = "op_cancel_handshake",
            )
        }
        assertTrue(handshakeTransport.handshakeStarted.await(2, TimeUnit.SECONDS))
        repo1.cancelTransfer("op_cancel_handshake")
        handshakeTransport.handshakeLatch?.countDown()
        var handshakeCancelled = false
        try {
            val res = job1.await()
            handshakeCancelled = res.isFailure
        } catch (_: CancellationException) {
            handshakeCancelled = true
        }
        assertTrue("Handshake cancel should abort upload cleanly", handshakeCancelled)
        assertFalse(handshakeTransport.uploadedObjects.containsKey("c1/uid_test/cancel_handshake.bin"))

        // 2. Cancel during STREAMING upload
        val streamTransport = FakeUploadTransport().apply {
            streamGateLatch = CountDownLatch(1)
        }
        val repo2 = createUploadRepo(streamTransport)
        val job2 = async(Dispatchers.IO) {
            repo2.uploadFile(
                storagePath = "chat_media/c1/uid_test/cancel_stream.bin",
                file = file,
                contentType = "application/octet-stream",
                operationId = "op_cancel_stream",
            )
        }
        assertTrue(streamTransport.streamStarted.await(2, TimeUnit.SECONDS))
        repo2.cancelTransfer("op_cancel_stream")
        streamTransport.streamGateLatch?.countDown()
        var streamCancelled = false
        try {
            val res = job2.await()
            streamCancelled = res.isFailure
        } catch (_: CancellationException) {
            streamCancelled = true
        }
        assertTrue("Stream cancel should abort upload cleanly", streamCancelled)
        file.delete()

        // Verify error classification aligns with retry policy
        assertTrue(OutboxRetryClassifier.isRetryableFailure(SupabaseNetworkException(503, "Service Unavailable")))
        assertFalse(OutboxRetryClassifier.isRetryableFailure(SupabaseAccessDeniedException(403, "Forbidden")))
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    fun `LiquidGlassUploadProgressBar and OutboxQueueStrip expose accurate semantics, RTL palettes, retry and cancel`() {
        var progressState by mutableStateOf(
            MediaUploadProgress.handshake("out_1", 100_000L, "جارٍ تجهيز رابط الرفع الآمن…")
        )
        var palette by mutableStateOf(AppAccentPalette.SOFT_DARK_GLASS)
        var retryClicks = 0
        var cancelClicks = 0
        var showActiveProgress by mutableStateOf(true)
        val outboxItem = OutboxMessage(
            id = "out_1",
            chatId = "c1",
            type = MessageType.IMAGE.name,
            text = "صورة الاختبار",
            status = OutboxStatus.SENDING.name,
        )
        val failedItem = outboxItem.copy(
            status = OutboxStatus.FAILED.name,
            lastError = "انقطع الاتصال بالشبكة",
        )

        composeRule.setContent {
            WesalTheme(accentPalette = palette) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                    ) {
                        LiquidGlassUploadProgressBar(
                            progress = progressState.fraction,
                            isIndeterminate = progressState.isIndeterminate,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("standalone_liquid_bar"),
                        )
                        OutboxQueueStrip(
                            items = listOf(if (showActiveProgress) outboxItem else failedItem),
                            progressMap = if (showActiveProgress) mapOf("out_1" to progressState) else emptyMap(),
                            isOnline = true,
                            onRetry = { retryClicks++ },
                            onCancel = { cancelClicks++ },
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        // 1. Handshake phase must expose Indeterminate semantics and no fake percent
        composeRule.onNodeWithTag("standalone_liquid_bar")
            .assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo, ProgressBarRangeInfo.Indeterminate))
        composeRule.onNodeWithText("جارٍ تجهيز رابط الرفع الآمن…").assertIsDisplayed()

        // 2. Determinate 42% byte transfer in Dark Glass & Light Pearl RTL
        progressState = MediaUploadProgress.uploading("out_1", 42_000L, 100_000L, "جارٍ رفع الوسائط…")
        palette = AppAccentPalette.EMERALD_PEARL
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("standalone_liquid_bar")
            .assert(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.ProgressBarRangeInfo,
                    ProgressBarRangeInfo(current = 0.42f, range = 0f..1f),
                )
            )
        composeRule.onNodeWithText("جارٍ رفع الوسائط… (42%)").assertIsDisplayed()
        val barBounds = composeRule.onNodeWithTag("outbox_upload_progress_bar").assertIsDisplayed().getBoundsInRoot()
        assertTrue("Upload bar should span non-zero width", barBounds.width > 120.dp)

        // 3. Failed state exposes accessible 48dp Retry & Cancel buttons
        showActiveProgress = false
        composeRule.waitForIdle()

        val retryBtn = composeRule.onNodeWithTag("outbox_retry_button").assertIsDisplayed()
        retryBtn.assertWidthIsAtLeast(47.5.dp).assertHeightIsAtLeast(47.5.dp)
        retryBtn.performClick()

        val cancelBtn = composeRule.onNodeWithTag("outbox_cancel_button").assertIsDisplayed()
        cancelBtn.assertWidthIsAtLeast(47.5.dp).assertHeightIsAtLeast(47.5.dp)
        cancelBtn.performClick()

        composeRule.waitForIdle()
        assertEquals(1, retryClicks)
        assertEquals(1, cancelClicks)
    }

    @Test
    fun `lifecycle pause and memory trim clear caches cleanly without crashing infinite animations`() {
        val owner = object : LifecycleOwner {
            val registry = LifecycleRegistry(this).apply {
                currentState = Lifecycle.State.RESUMED
            }
            override val lifecycle: Lifecycle get() = registry
        }

        composeRule.setContent {
            WesalTheme(accentPalette = AppAccentPalette.SOFT_DARK_GLASS) {
                CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        AuroraGlassBackground {
                            LiquidGlassUploadProgressBar(
                                progress = 0.35f,
                                isIndeterminate = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("lifecycle_liquid_bar"),
                            )
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("lifecycle_liquid_bar").assertIsDisplayed()

        composeRule.runOnUiThread {
            owner.registry.currentState = Lifecycle.State.CREATED
        }
        composeRule.waitForIdle()

        composeRule.runOnUiThread {
            owner.registry.currentState = Lifecycle.State.RESUMED
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("lifecycle_liquid_bar").assertIsDisplayed()

        // Verify bitmap LruCache populates, trims, and clears cleanly
        val bmp = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        val baos = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, baos)
        val b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
        val decoded = MediaCompressor.decodeBase64ToBitmap(b64)
        assertTrue(decoded != null && MediaCompressor.getCachedBitmap(b64) != null)
        MediaCompressor.clearBitmapCache()
        assertNull(MediaCompressor.getCachedBitmap(b64))
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    fun `audio playback tick recomposes only matching audio bubble and skips text bubbles`() {
        val now = Timestamp.now()
        val textMsg = Message(
            id = "txt_isolated",
            chatId = "c1",
            senderId = "u_me",
            senderName = "أنا",
            type = MessageType.TEXT.name,
            text = "تمام",
            createdAt = now,
        )
        val audio1 = Message(
            id = "aud_1",
            chatId = "c1",
            senderId = "u_me",
            senderName = "أنا",
            type = MessageType.AUDIO.name,
            durationMs = 10_000L,
            waveform = listOf(20, 50, 80, 40),
            createdAt = now,
        )
        val audio2 = audio1.copy(id = "aud_2", senderId = "u_peer", senderName = "سارة")

        val playbackFlow = MutableStateFlow(
            PlaybackState(
                playingMessageId = "aud_1",
                isPlaying = true,
                progress = 0.1f,
                positionMs = 1_000L,
                durationMs = 10_000L,
            )
        )
        val textCompositions = AtomicInteger(0)
        val audio2Compositions = AtomicInteger(0)
        val audio1Compositions = AtomicInteger(0)
        val itemsList = listOf(textMsg, audio1, audio2)

        composeRule.setContent {
            WesalTheme(accentPalette = AppAccentPalette.SOFT_DARK_GLASS) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        items(itemsList, key = { it.id }) { item ->
                            val counter = when (item.id) {
                                textMsg.id -> textCompositions
                                audio1.id -> audio1Compositions
                                else -> audio2Compositions
                            }
                            ScopedCountedBubbleRow(
                                message = item,
                                playbackFlow = playbackFlow,
                                counter = counter,
                            )
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()

        val initialTextCount = textCompositions.get()
        val initialAudio2Count = audio2Compositions.get()
        val initialAudio1Count = audio1Compositions.get()

        // Emit 3 playback ticks for aud_1
        repeat(3) { step ->
            playbackFlow.value = playbackFlow.value.copy(
                progress = 0.25f + step * 0.2f,
                positionMs = 2_500L + step * 2_000L,
            )
            composeRule.waitForIdle()
        }

        assertEquals(
            "Text bubble must not recompose on audio playback progress ticks",
            initialTextCount,
            textCompositions.get(),
        )
        assertEquals(
            "Other audio bubble must not recompose when aud_1 progresses",
            initialAudio2Count,
            audio2Compositions.get(),
        )
        assertTrue(
            "Active audio bubble should update cleanly across ticks",
            audio1Compositions.get() > initialAudio1Count,
        )

        val shortBounds = composeRule.onNodeWithTag("isolated_bubble_txt_isolated").getBoundsInRoot()
        assertTrue("Short text row spans container, verify rendered height compact: ${shortBounds.height}", shortBounds.height <= 64.dp)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    fun `SaveableStateHolder preserves LazyList scroll offset across tab switch and handles 120 message bubbles`() {
        var activeTab by mutableIntStateOf(0)
        var chatsScrollIndex by mutableIntStateOf(0)
        val longMessages = List(120) { i ->
            Message(
                id = "m_$i",
                chatId = "c_long",
                senderId = if (i % 2 == 0) "u_me" else "u_peer",
                senderName = if (i % 2 == 0) "أنا" else "عمر",
                type = if (i % 7 == 0) MessageType.AUDIO.name else MessageType.TEXT.name,
                text = if (i % 7 == 0) "" else "رسالة رقم $i في اختبار التمرير الطويل السريع",
                durationMs = if (i % 7 == 0) 9_000L else null,
                waveform = if (i % 7 == 0) listOf(20, 60, 45, 75, 30) else null,
                createdAt = Timestamp.now(),
            )
        }

        composeRule.setContent {
            WesalTheme(accentPalette = AppAccentPalette.SOFT_DARK_GLASS) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    val holder = rememberSaveableStateHolder()
                    holder.SaveableStateProvider(key = activeTab) {
                        if (activeTab == 0) {
                            val listState = rememberLazyListState()
                            val scope = rememberCoroutineScope()
                            chatsScrollIndex = listState.firstVisibleItemIndex
                            Column(modifier = Modifier.fillMaxSize()) {
                                androidx.compose.material3.Button(
                                    onClick = { scope.launch { listState.scrollToItem(45) } },
                                    modifier = Modifier.testTag("scroll_tab_to_45"),
                                ) { Text("Scroll") }
                                LazyColumn(
                                    state = listState,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .testTag("long_messages_lazy_list"),
                                ) {
                                    items(longMessages, key = { it.id }) { msg ->
                                        GlassMessageBubble(
                                            message = msg,
                                            isMine = msg.senderId == "u_me",
                                            isGroupChat = false,
                                            currentUserId = "u_me",
                                            selectionMode = false,
                                            isSelected = false,
                                            isHighlighted = false,
                                            playbackState = PlaybackState(),
                                            onToggleAudio = {},
                                            onOpenFile = {},
                                            onReplySwipe = {},
                                            onReplyPreviewClick = {},
                                            onReactionClick = {},
                                            onLongClick = {},
                                            onSelectToggle = {},
                                        )
                                    }
                                }
                            }
                        } else {
                            Box(modifier = Modifier.fillMaxSize().testTag("secondary_tab_box")) {
                                Text("التحديثات")
                            }
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()

        // Scroll long 120-item list to 45 and to 119
        composeRule.onNodeWithTag("long_messages_lazy_list").performScrollToIndex(119)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("scroll_tab_to_45").performClick()
        composeRule.waitForIdle()
        assertEquals(45, chatsScrollIndex)

        // Switch away to tab 1 and back to tab 0
        activeTab = 1
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("secondary_tab_box").assertIsDisplayed()

        activeTab = 0
        composeRule.waitForIdle()
        assertEquals(
            "SaveableStateProvider must preserve scroll offset across tab navigation",
            45,
            chatsScrollIndex,
        )
    }
}

@Composable
private fun ScopedCountedBubbleRow(
    message: Message,
    playbackFlow: MutableStateFlow<PlaybackState>,
    counter: AtomicInteger,
) {
    val idleState = remember { PlaybackState() }
    val scopedPlayback by if (message.resolvedType() == MessageType.AUDIO) {
        val itemFlow = remember(message.id, playbackFlow) {
            playbackFlow
                .map { st -> if (st.playingMessageId == message.id) st else PlaybackState(speed = st.speed) }
                .distinctUntilChanged()
        }
        itemFlow.collectAsStateWithLifecycle(initialValue = idleState)
    } else {
        remember { mutableStateOf(idleState) }
    }
    SideEffect { counter.incrementAndGet() }
    GlassMessageBubble(
        message = message,
        isMine = message.senderId == "u_me",
        isGroupChat = false,
        currentUserId = "u_me",
        selectionMode = false,
        isSelected = false,
        isHighlighted = false,
        playbackState = scopedPlayback,
        onToggleAudio = {},
        onOpenFile = {},
        onReplySwipe = {},
        onReplyPreviewClick = {},
        onReactionClick = {},
        onLongClick = {},
        onSelectToggle = {},
        modifier = Modifier.testTag("isolated_bubble_${message.id}"),
    )
}

