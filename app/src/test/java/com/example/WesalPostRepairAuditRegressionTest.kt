package com.example

import android.app.Application
import android.media.MediaPlayer
import android.os.Looper
import android.widget.VideoView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.test.core.app.ApplicationProvider
import com.example.data.firestore.FirestoreProvider
import com.example.data.media.PlaybackState
import com.example.data.media.SupabaseStorageConfig
import com.example.data.media.SupabaseStorageRepository
import com.example.data.model.Chat
import com.example.data.model.ChatType
import com.example.data.model.Message
import com.example.data.model.MessageType
import com.example.data.model.OutboxMessage
import com.example.data.model.OutboxStatus
import com.example.data.model.UiState
import com.example.data.repository.AuthRepository
import com.example.data.repository.CallRepository
import com.example.data.repository.ChatRepository
import com.example.ui.components.GlassMessageBubble
import com.example.ui.components.ManagedVideoPlayer
import com.example.ui.theme.WesalTheme
import com.example.ui.viewmodel.ChatRoomViewModel
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WesalPostRepairAuditRegressionTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var appContext: Application
    private lateinit var db: FirebaseFirestore
    private lateinit var auth: FirebaseAuth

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
        db = FirestoreProvider.getInstance(appContext)
        auth = FirebaseAuth.getInstance()
    }

    @Test
    fun `all 7 message types remain visible as FAILED when outbox doc is rolled back on server rejection and preserve ID on retry`() = runBlocking {
        val uidMe = "uid_sender_audit"
        val chatId = "chat_audit_all_types"
        val fakeChat = Chat(
            id = chatId,
            type = ChatType.DIRECT.name,
            title = "اختبار كل الأنواع",
            participantIds = listOf(uidMe, "uid_peer_audit"),
        )
        val liveMessagesFlow = MutableStateFlow<List<Message>>(emptyList())
        val outboxFlow = MutableStateFlow<List<OutboxMessage>>(emptyList())
        val dispatchedById = mutableMapOf<String, Int>()
        var rejectNextDispatch = true

        val fakeChatRepo = object : ChatRepository(db = db, auth = auth) {
            override fun observeChat(chatId: String, uid: String): Flow<Chat?> = MutableStateFlow(fakeChat)
            override fun observeMessages(
                chatId: String,
                uid: String,
                pageSize: Long,
                filterByParticipant: Boolean,
            ): Flow<List<Message>> = liveMessagesFlow

            override fun observeChatOutboxMessages(chatId: String, uid: String): Flow<List<OutboxMessage>> = outboxFlow

            override suspend fun enqueueOutboxMessage(
                chatId: String,
                chatTitle: String,
                type: MessageType,
                text: String,
                mediaBase64: String?,
                mediaUrl: String?,
                storagePath: String?,
                localFilePath: String?,
                thumbnailBase64: String?,
                thumbnailUrl: String?,
                thumbnailStoragePath: String?,
                localThumbnailPath: String?,
                width: Long?,
                height: Long?,
                fileName: String?,
                mimeType: String?,
                fileSizeBytes: Long?,
                durationMs: Long?,
                waveform: List<Long>?,
                replyToId: String?,
                replyPreview: String?,
                forwardedFrom: String?,
                pollQuestion: String?,
                pollOptions: List<String>?,
                pollAnonymous: Boolean?,
                pollMultiChoice: Boolean?,
                important: Boolean,
                ephemeral: Boolean,
                locationLat: Double?,
                locationLng: Double?,
                locationLabel: String?,
                expiresAtMillis: Long?,
                outboxIdOverride: String?,
            ): Result<OutboxMessage> {
                val id = outboxIdOverride ?: "msg_${type.name}_${dispatchedById.size}"
                val ob = OutboxMessage(
                    id = id,
                    chatId = chatId,
                    chatTitle = chatTitle,
                    type = type.name,
                    text = text,
                    mediaBase64 = mediaBase64,
                    localFilePath = localFilePath,
                    thumbnailBase64 = thumbnailBase64,
                    fileName = fileName,
                    mimeType = mimeType,
                    fileSizeBytes = fileSizeBytes,
                    durationMs = durationMs,
                    waveform = waveform,
                    pollQuestion = pollQuestion,
                    pollOptions = pollOptions ?: emptyList(),
                    pollAnonymous = pollAnonymous ?: false,
                    pollMultiChoice = pollMultiChoice ?: false,
                    locationLat = locationLat,
                    locationLng = locationLng,
                    locationLabel = locationLabel,
                    status = OutboxStatus.SENDING.name,
                    createdAt = Timestamp.now(),
                )
                // Simulate Firestore local-cache emission first, then server rollback on rejection
                outboxFlow.value = outboxFlow.value + ob
                return Result.success(ob)
            }

            override suspend fun dispatchSingleOutboxItem(
                item: OutboxMessage,
                cachedChat: Chat?,
                senderName: String,
            ): Result<Unit> {
                dispatchedById[item.id] = (dispatchedById[item.id] ?: 0) + 1
                if (rejectNextDispatch) {
                    // Server rejects write and local cache rolls back the outbox doc completely
                    outboxFlow.value = outboxFlow.value.filterNot { it.id == item.id }
                    return Result.failure(
                        FirebaseFirestoreException(
                            "PERMISSION_DENIED",
                            FirebaseFirestoreException.Code.PERMISSION_DENIED,
                        )
                    )
                }
                outboxFlow.value = outboxFlow.value.filterNot { it.id == item.id }
                val committed = Message(
                    id = item.id,
                    messageId = item.id,
                    chatId = item.chatId,
                    senderId = uidMe,
                    senderName = senderName,
                    type = item.type,
                    text = item.text,
                    fileName = item.fileName,
                    mimeType = item.mimeType,
                    durationMs = item.durationMs,
                    locationLat = item.locationLat,
                    locationLng = item.locationLng,
                    locationLabel = item.locationLabel,
                    pollQuestion = item.pollQuestion,
                    pollOptions = item.pollOptions.orEmpty(),
                    deliveryStatus = "SENT",
                    pendingSync = false,
                    createdAt = item.createdAt ?: Timestamp.now(),
                )
                liveMessagesFlow.value = liveMessagesFlow.value + committed
                return Result.success(Unit)
            }
        }

        val fakeAuthRepo = object : AuthRepository(db = db, auth = auth) {
            override fun observeRestoredMessagesForChat(uid: String, chatId: String): Flow<List<Message>> =
                MutableStateFlow(emptyList())
        }

        val vm = ChatRoomViewModel(
            chatRepository = fakeChatRepo,
            authRepository = fakeAuthRepo,
            callRepository = CallRepository(db = db, auth = auth),
            chatId = chatId,
            currentUserId = uidMe,
        )

        val collectorJob = launch { vm.messagesState.collect {} }
        try {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            withTimeout(3_000L) {
                while (vm.chatState.value !is UiState.Success) {
                    Shadows.shadowOf(Looper.getMainLooper()).idle()
                    kotlinx.coroutines.delay(15L)
                }
            }

            val voiceTemp = File(appContext.cacheDir, "audit_voice_test.m4a").apply {
                writeBytes(byteArrayOf(1, 2, 3, 4))
            }
            try {
                // Dispatch all 7 types while server rejects
                vm.sendText("رسالة نصية")
                vm.sendImage(base64 = "aGVsbG8=", caption = "صورة")
                vm.sendVideo(videoBase64 = "dmlk", thumbnailBase64 = "dGh1bWI=", durationMs = 2500L, caption = "فيديو")
                vm.sendFile(base64 = "ZG9j", fileName = "report.pdf", mimeType = "application/pdf", fileSizeBytes = 128L)
                vm.sendVoiceFile(localFilePath = voiceTemp.absolutePath, durationMs = 3100L, waveform = listOf(10L, 40L), fileSizeBytes = 4L)
                vm.sendLocation(lat = 24.7136, lng = 46.6753, label = "الرياض")
                vm.sendPoll(question = "هل الاختبار مكتمل؟", options = listOf("نعم", "لا"), anonymous = false, multiChoice = false)

                val failedMessages = withTimeout(5_000L) {
                    while (true) {
                        Shadows.shadowOf(Looper.getMainLooper()).idle()
                        val msgs = (vm.messagesState.value as? UiState.Success)?.data.orEmpty()
                        val failedTypes = msgs.filter { it.deliveryStatus == "FAILED" && !it.sendFailedError.isNullOrBlank() }
                            .map { it.resolvedType() }
                            .toSet()
                        if (failedTypes.containsAll(
                                setOf(
                                    MessageType.TEXT,
                                    MessageType.IMAGE,
                                    MessageType.VIDEO,
                                    MessageType.FILE,
                                    MessageType.AUDIO,
                                    MessageType.LOCATION,
                                    MessageType.POLL,
                                )
                            )
                        ) {
                            return@withTimeout msgs
                        }
                        kotlinx.coroutines.delay(20L)
                    }
                    @Suppress("UNREACHABLE_CODE")
                    emptyList()
                }

                assertEquals(7, failedMessages.size)
                failedMessages.forEach { msg ->
                    assertEquals("FAILED", msg.resolvedDeliveryStatus(uidMe))
                }

                // Retry each failed message; server now accepts and IDs must stay identical
                rejectNextDispatch = false
                val originalIdsByType = failedMessages.associate { it.resolvedType() to it.id }
                failedMessages.forEach { vm.retryMessageSend(it) }

                val committedMessages = withTimeout(5_000L) {
                    while (true) {
                        Shadows.shadowOf(Looper.getMainLooper()).idle()
                        val msgs = (vm.messagesState.value as? UiState.Success)?.data.orEmpty()
                        if (msgs.size == 7 && msgs.all { !it.pendingSync && it.resolvedDeliveryStatus(uidMe) == "SENT" }) {
                            return@withTimeout msgs
                        }
                        kotlinx.coroutines.delay(20L)
                    }
                    @Suppress("UNREACHABLE_CODE")
                    emptyList()
                }

                committedMessages.forEach { msg ->
                    assertEquals(originalIdsByType[msg.resolvedType()], msg.id)
                    assertEquals(2, dispatchedById[msg.id])
                }
            } finally {
                voiceTemp.delete()
            }
        } finally {
            collectorJob.cancel()
        }
    }

    @Test
    fun `snapshotExecutor recovers cleanly after shutdownSnapshotExecutor and still avoids Main thread`() {
        FirestoreProvider.shutdownSnapshotExecutor()
        val workerThread = AtomicReference<Thread>()
        val latch = CountDownLatch(1)

        FirestoreProvider.snapshotExecutor.execute {
            workerThread.set(Thread.currentThread())
            latch.countDown()
        }

        assertTrue(latch.await(3, TimeUnit.SECONDS))
        val thread = workerThread.get()
        assertNotNull(thread)
        assertNotEquals(Looper.getMainLooper().thread, thread)
        assertTrue(thread!!.isDaemon)
        assertTrue(thread.name.startsWith("wesal-fs-snap-"))
    }

    @Test
    fun `supabaseStorageRepository bounds signedDownloadCache size under heavy media browsing`() = runBlocking {
        val client = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val json = """{"signedUrl":"https://fdljfaohfwlqdcroxpen.supabase.co/storage/v1/object/sign/ok?token=t","expiresInSeconds":3600}"""
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(json.toResponseBody("application/json; charset=utf-8".toMediaType()))
                    .build()
            })
            .build()

        val repo = SupabaseStorageRepository(
            configProvider = {
                SupabaseStorageConfig(
                    baseUrl = "https://fdljfaohfwlqdcroxpen.supabase.co",
                    anonKey = "sb_publishable_test_key",
                )
            },
            okHttpClient = client,
            firebaseTokenProvider = { "valid-token" },
            currentUidProvider = { "uid_cache_test" },
        )

        val totalRequests = SupabaseStorageRepository.MAX_SIGNED_URL_CACHE_ENTRIES + 40
        for (i in 0 until totalRequests) {
            val res = repo.createSignedDownloadUrl(storagePath = "chat_media/c1/item_$i.jpg")
            assertTrue("Expected signed URL success at index $i", res.isSuccess)
        }

        assertTrue(
            "signedDownloadCache exceeded cap (${repo.signedDownloadCacheSizeForTest()})",
            repo.signedDownloadCacheSizeForTest() <= SupabaseStorageRepository.MAX_SIGNED_URL_CACHE_ENTRIES,
        )
    }

    @Test
    fun `managedVideoPlayer propagates playback errors via onError and audio bubble matches effectiveMessageId`() {
        var capturedVideoView: VideoView? = null
        val errorCount = AtomicInteger(0)
        val lastWhat = AtomicInteger(0)
        val lastExtra = AtomicInteger(0)

        val restoredAudioMessage = Message(
            id = "restored_doc_1",
            messageId = "msg_orig_audio_99",
            chatId = "chat_1",
            senderId = "uid_other",
            senderName = "خالد",
            type = MessageType.AUDIO.name,
            durationMs = 4200L,
            waveform = listOf(12L, 48L, 80L, 35L),
        )

        composeRule.setContent {
            WesalTheme {
                ManagedVideoPlayer(
                    videoKey = "story_err_test",
                    paused = false,
                    onVideoViewReady = { vv -> if (vv != null) capturedVideoView = vv },
                    onError = { what, extra ->
                        errorCount.incrementAndGet()
                        lastWhat.set(what)
                        lastExtra.set(extra)
                    },
                    configureSource = { vv -> vv.setVideoPath("/nonexistent/corrupt.mp4") },
                )
                GlassMessageBubble(
                    message = restoredAudioMessage,
                    isMine = false,
                    isGroupChat = false,
                    currentUserId = "uid_me",
                    selectionMode = false,
                    isSelected = false,
                    isHighlighted = false,
                    playbackState = PlaybackState(
                        playingMessageId = "msg_orig_audio_99",
                        isPlaying = true,
                        progress = 0.5f,
                    ),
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
        composeRule.waitForIdle()

        // Restored audio bubble must display Pause icon when playingMessageId matches effectiveMessageId()
        composeRule.onNodeWithContentDescription("إيقاف مؤقت").assertIsDisplayed()

        // Simulate MediaPlayer error on VideoView and assert onError callback runs
        val vv = capturedVideoView
        assertNotNull(vv)
        composeRule.runOnUiThread {
            val listener = Shadows.shadowOf(vv).onErrorListener
            assertNotNull("Expected VideoView OnErrorListener to be attached", listener)
            listener.onError(null, MediaPlayer.MEDIA_ERROR_UNKNOWN, MediaPlayer.MEDIA_ERROR_IO)
        }
        composeRule.waitForIdle()

        assertEquals(1, errorCount.get())
        assertEquals(MediaPlayer.MEDIA_ERROR_UNKNOWN, lastWhat.get())
        assertEquals(MediaPlayer.MEDIA_ERROR_IO, lastExtra.get())
    }
}
