package com.example

import android.app.Application
import android.media.MediaPlayer
import android.net.Uri
import android.os.Looper
import android.widget.VideoView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.data.firestore.FirestoreProvider
import com.example.data.model.Chat
import com.example.data.model.ChatType
import com.example.data.model.Message
import com.example.data.model.MessageType
import com.example.data.model.OutboxMessage
import com.example.data.model.OutboxStatus
import com.example.data.model.UiState
import com.example.data.repository.AuthRepository
import com.example.data.repository.ChatRepository
import com.example.ui.screens.StoryVideoTrimPreviewBox
import com.example.ui.theme.WesalTheme
import com.example.ui.viewmodel.ChatViewModel
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WesalReleaseAuditRegressionTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var appContext: Application
    private lateinit var db: FirebaseFirestore
    private lateinit var auth: FirebaseAuth

    @Before
    fun setUp() {
        appContext = ApplicationProvider.getApplicationContext()
        if (FirebaseApp.getApps(appContext).isEmpty()) {
            val options = FirebaseOptions.fromResource(appContext)
                ?: FirebaseOptions.Builder()
                    .setApplicationId("1:88281940418:android:09cc7d6eff5f30b85f965b")
                    .setApiKey("AIzaSyTestKeyForRobolectricUnitTests0000")
                    .setProjectId("wesal-ff549")
                    .build()
            FirebaseApp.initializeApp(appContext, options)
        }
        db = FirestoreProvider.getInstance(appContext)
        auth = FirebaseAuth.getInstance()
    }

    @Test
    fun `realtime ChatViewModel routes text sends through durable outbox, keeps failed bubble on rollback, and preserves ID on retry`() = runBlocking {
        val uidMe = "uid_rt_sender"
        val chatId = "chat_rt_outbox"
        val fakeChat = Chat(
            id = chatId,
            type = ChatType.DIRECT.name,
            title = "اختبار الدردشة الفورية",
            participantIds = listOf(uidMe, "uid_rt_peer"),
        )
        val liveMessagesFlow = MutableStateFlow<List<Message>>(emptyList())
        val outboxFlow = MutableStateFlow<List<OutboxMessage>>(emptyList())
        val enqueuedIds = mutableListOf<String>()
        val dispatchedIds = mutableListOf<String>()
        var rejectDispatch = true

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
                val id = outboxIdOverride ?: "out_${enqueuedIds.size}"
                enqueuedIds.add(id)
                val ob = OutboxMessage(
                    id = id,
                    chatId = chatId,
                    chatTitle = chatTitle,
                    type = type.name,
                    text = text,
                    status = OutboxStatus.SENDING.name,
                    createdAt = Timestamp.now(),
                )
                outboxFlow.value = listOf(ob)
                return Result.success(ob)
            }

            override suspend fun dispatchSingleOutboxItem(
                item: OutboxMessage,
                cachedChat: Chat?,
                senderName: String,
            ): Result<Unit> {
                dispatchedIds.add(item.id)
                if (rejectDispatch) {
                    // Simulate permanent Firestore rejection removing the outbox doc
                    outboxFlow.value = emptyList()
                    return Result.failure(
                        FirebaseFirestoreException(
                            "PERMISSION_DENIED",
                            FirebaseFirestoreException.Code.PERMISSION_DENIED,
                        )
                    )
                }
                outboxFlow.value = emptyList()
                liveMessagesFlow.value = listOf(
                    Message(
                        id = item.id,
                        messageId = item.id,
                        chatId = item.chatId,
                        senderId = uidMe,
                        senderName = senderName,
                        type = MessageType.TEXT.name,
                        text = item.text,
                        deliveryStatus = "SENT",
                        pendingSync = false,
                        createdAt = Timestamp.now(),
                    )
                )
                return Result.success(Unit)
            }
        }

        val fakeAuthRepo = AuthRepository(db = db, auth = auth)
        val vm = ChatViewModel(
            chatRepository = fakeChatRepo,
            authRepository = fakeAuthRepo,
            chatId = chatId,
            currentUserId = uidMe,
        )

        val collectorJob = launch { vm.messagesState.collect {} }
        try {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            withTimeout(3_000L) {
                while (vm.chatState.value !is UiState.Success) {
                    Shadows.shadowOf(Looper.getMainLooper()).idle()
                    delay(15L)
                }
            }

            var composerCleared = false
            vm.sendTextMessage("رسالة موثوقة عبر صندوق الصادر") { composerCleared = true }
            assertTrue("Expected composer callback on queue", composerCleared)

            val failedMsg = withTimeout<Message>(5_000L) {
                while (true) {
                    Shadows.shadowOf(Looper.getMainLooper()).idle()
                    val msgs = (vm.messagesState.value as? UiState.Success)?.data.orEmpty()
                    val failed = msgs.firstOrNull { it.deliveryStatus == "FAILED" }
                    if (failed != null) return@withTimeout failed
                    delay(20L)
                }
                @Suppress("UNREACHABLE_CODE")
                error("unreachable")
            }

            assertEquals("Expected ChatViewModel send to enqueue through Outbox", 1, enqueuedIds.size)
            assertEquals(enqueuedIds.first(), failedMsg.id)
            assertTrue("Failed message must stay visible", !failedMsg.sendFailedError.isNullOrBlank())

            // Retry after rejection clears and verify original ID is preserved
            rejectDispatch = false
            vm.retryMessageSend(failedMsg)

            val sentMsg = withTimeout<Message>(5_000L) {
                while (true) {
                    Shadows.shadowOf(Looper.getMainLooper()).idle()
                    val msgs = (vm.messagesState.value as? UiState.Success)?.data.orEmpty()
                    val committed = msgs.firstOrNull { !it.pendingSync && it.deliveryStatus == "SENT" }
                    if (committed != null) return@withTimeout committed
                    delay(20L)
                }
                @Suppress("UNREACHABLE_CODE")
                error("unreachable")
            }

            assertEquals("Retry must preserve original message ID", failedMsg.id, sentMsg.id)
            assertEquals("Expected 2 dispatches with the same ID", listOf(failedMsg.id, failedMsg.id), dispatchedIds)
        } finally {
            collectorJob.cancel()
        }
    }

    @Test
    fun `sendMessage and outbox dispatch keep unreadCounts strictly idempotent across retries and timeouts`() = runBlocking {
        val uidMe = "uid_sender_idem"
        val uidPeer = "uid_peer_idem"
        val chatId = "chat_idem_1"
        val serverMessages = ConcurrentHashMap<String, Boolean>()
        val peerUnreadCount = AtomicLong(0L)
        val transactionCalls = AtomicInteger(0)
        var simulateServerCheckTimeout = true

        val repo = object : ChatRepository(db = db, auth = auth) {
            override fun resolveAuthUid(): String? = uidMe

            override suspend fun checkMessageDeliveredOnServer(
                chatId: String,
                messageId: String,
            ): Result<Boolean>? {
                // First attempt simulates a transient 2.5s timeout on Source.SERVER; later check sees true.
                return if (simulateServerCheckTimeout) null else Result.success(serverMessages[messageId] == true)
            }

            override suspend fun commitIdempotentMessageTransaction(
                messageRef: DocumentReference,
                chatRef: DocumentReference,
                messagePayload: Map<String, Any?>,
                chatUpdates: Map<String, Any>,
            ): Boolean {
                transactionCalls.incrementAndGet()
                val alreadyExists = serverMessages.putIfAbsent(messageRef.id, true) != null
                if (alreadyExists) {
                    return false
                }
                if (chatUpdates["unreadCounts.$uidPeer"] != null) {
                    peerUnreadCount.incrementAndGet()
                }
                return true
            }
        }

        val chat = Chat(
            id = chatId,
            type = ChatType.DIRECT.name,
            title = "اختبار منع التكرار",
            participantIds = listOf(uidMe, uidPeer),
        )
        val msgId = "msg_idempotent_777"

        // Simulate initial delivery where sendMessage commits atomically
        val first = repo.sendMessage(
            chat = chat,
            senderName = "أحمد",
            type = MessageType.TEXT,
            text = "مرحبا",
            messageId = msgId,
            isOnline = true,
            requireServerCommit = true,
        )
        assertTrue(first.isSuccess)
        assertEquals(1L, peerUnreadCount.get())

        // Simulate retry after timeout/process death where Source.SERVER check timed out (null)
        val duplicateOutbox = OutboxMessage(
            id = msgId,
            chatId = chatId,
            chatTitle = chat.title,
            type = MessageType.TEXT.name,
            text = "مرحبا",
            status = OutboxStatus.QUEUED.name,
        )
        val secondViaOutbox = repo.dispatchSingleOutboxItem(
            item = duplicateOutbox,
            cachedChat = chat,
            senderName = "أحمد",
        )
        assertTrue(secondViaOutbox.isSuccess)
        assertEquals("Duplicate send with timed-out precheck must NOT increment unreadCounts twice", 1L, peerUnreadCount.get())
        assertEquals(2, transactionCalls.get())

        // Now Source.SERVER responds true and short-circuits before sendMessage transaction runs
        simulateServerCheckTimeout = false
        val thirdViaOutbox = repo.dispatchSingleOutboxItem(
            item = duplicateOutbox,
            cachedChat = chat,
            senderName = "أحمد",
        )
        assertTrue(thirdViaOutbox.isSuccess)
        assertEquals(1L, peerUnreadCount.get())
        assertEquals("Server-confirmed message should skip transaction completely", 2, transactionCalls.get())
    }

    @Test
    fun `story video trim preview displays error recovery overlay on playback failure and recovers on retry`() {
        var latestVideoView: VideoView? = null
        var retryCount by mutableIntStateOf(0)
        var previewError by mutableStateOf<String?>(null)
        var isPlaying by mutableStateOf(true)
        var pickedAnother by mutableStateOf(false)

        composeRule.setContent {
            WesalTheme {
                StoryVideoTrimPreviewBox(
                    videoUri = Uri.parse("file:///nonexistent/broken_story.mp4"),
                    trimStartMs = 0L,
                    trimEndMs = 8_000L,
                    isPreviewPlaying = isPlaying,
                    previewErrorMessage = previewError,
                    retryNonce = retryCount,
                    onTogglePlayPause = { isPlaying = !isPlaying },
                    onPrepared = { previewError = null },
                    onPlaybackError = { message ->
                        isPlaying = false
                        previewError = message
                    },
                    onRetry = {
                        previewError = null
                        isPlaying = true
                        retryCount += 1
                    },
                    onPickAnotherVideo = { pickedAnother = true },
                    onVideoViewReady = { vv -> if (vv != null) latestVideoView = vv },
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("story_trim_video_play_pause_button").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("story_trim_video_error").fetchSemanticsNodes().size)

        val vvBeforeError = latestVideoView
        assertNotNull("Expected VideoView reference to be initialized", vvBeforeError)

        composeRule.runOnUiThread {
            val errorListener = Shadows.shadowOf(vvBeforeError).onErrorListener
            assertNotNull("Expected OnErrorListener attached to trim VideoView", errorListener)
            errorListener.onError(null, MediaPlayer.MEDIA_ERROR_UNKNOWN, MediaPlayer.MEDIA_ERROR_IO)
        }
        composeRule.waitForIdle()

        assertFalse("Playback flag should pause on error", isPlaying)
        composeRule.onNodeWithTag("story_trim_video_error").assertIsDisplayed()
        composeRule.onNodeWithTag("story_trim_video_retry_button").assertIsDisplayed()
        composeRule.onNodeWithTag("story_trim_video_pick_another_button").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("story_trim_video_play_pause_button").fetchSemanticsNodes().size)

        // Clicking retry clears error state, increments retryNonce, and restores preview controls
        composeRule.onNodeWithTag("story_trim_video_retry_button").performClick()
        composeRule.waitForIdle()

        assertEquals(1, retryCount)
        assertTrue(isPlaying)
        composeRule.onNodeWithTag("story_trim_video_play_pause_button").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("story_trim_video_error").fetchSemanticsNodes().size)

        // Verify pick-another callback still fires when errored again
        composeRule.runOnUiThread {
            val vvAfterRetry = latestVideoView!!
            Shadows.shadowOf(vvAfterRetry).onErrorListener.onError(null, MediaPlayer.MEDIA_ERROR_UNKNOWN, -1)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("story_trim_video_pick_another_button").performClick()
        composeRule.waitForIdle()
        assertTrue(pickedAnother)
    }
}
