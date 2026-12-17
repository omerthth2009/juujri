package com.example

import android.app.Application
import android.content.Context
import android.os.Looper
import android.widget.VideoView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import com.example.data.WesalAppContainer
import com.example.data.firestore.BoundedLruCache
import com.example.data.firestore.FirestoreProvider
import com.example.data.firestore.shareWhileSubscribedResult
import com.example.data.firestore.unwrapResultFlow
import com.example.data.media.SupabaseStorageConfig
import com.example.data.model.CallRecord
import com.example.data.model.CallStatus
import com.example.data.model.CallType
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
import com.example.data.webrtc.IceServerConfigBuilder
import com.example.data.webrtc.IceServerRepository
import com.example.data.webrtc.WebRtcCallManager
import com.example.data.webrtc.WebRtcConnectionState
import com.example.lifecycle.WesalCrashlytics
import com.example.ui.components.ManagedVideoPlayer
import com.example.ui.components.releaseVideoViewResources
import com.example.ui.theme.WesalTheme
import com.example.ui.viewmodel.ActiveCallViewModel
import com.example.ui.viewmodel.ChatRoomViewModel
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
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
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WesalStabilityRepairRegressionTest {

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
    fun `snapshotExecutor executes callbacks off Main thread with bounded daemon pool`() {
        val executedThreadRef = AtomicReference<Thread>()
        val latch = CountDownLatch(1)

        FirestoreProvider.snapshotExecutor.execute {
            executedThreadRef.set(Thread.currentThread())
            latch.countDown()
        }

        assertTrue("Snapshot executor task timed out", latch.await(3, TimeUnit.SECONDS))
        val worker = executedThreadRef.get()
        assertNotNull(worker)
        assertNotEquals(Looper.getMainLooper().thread, worker)
        assertTrue(worker!!.isDaemon)
        assertTrue(worker.name.startsWith("wesal-fs-snap-"))
    }

    @Test
    fun `shareWhileSubscribedResult deduplicates concurrent collectors and evicts failed stream on error`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val upstreamSubscriptions = AtomicInteger(0)
            val evictedCount = AtomicInteger(0)
            var currentFlowRef: Any? = null

            val coldSource = flow {
                val attempt = upstreamSubscriptions.incrementAndGet()
                if (attempt == 1) {
                    delay(40L)
                    throw IOException("Transient Firestore stream failure")
                }
                emit("recovered-value-$attempt")
                delay(5_000L)
            }

            fun getOrCreateShared() = (currentFlowRef as? kotlinx.coroutines.flow.SharedFlow<Result<String>>)
                ?: coldSource.shareWhileSubscribedResult(
                    scope = scope,
                    stopTimeoutMillis = 100L,
                    onErrorEvict = {
                        evictedCount.incrementAndGet()
                        currentFlowRef = null
                    },
                ).also { currentFlowRef = it }

            val d1 = async {
                runCatching { getOrCreateShared().unwrapResultFlow().first() }
            }
            val d2 = async {
                runCatching { getOrCreateShared().unwrapResultFlow().first() }
            }
            val r1 = d1.await()
            val r2 = d2.await()

            assertTrue(r1.isFailure)
            assertTrue(r2.isFailure)
            assertEquals("Concurrent collectors should share a single upstream subscription", 1, upstreamSubscriptions.get())
            assertEquals("Error should evict cached shared stream", 1, evictedCount.get())
            assertNull(currentFlowRef)

            // Retry must open a fresh upstream and succeed
            val recovered = withTimeout(2_000L) {
                getOrCreateShared().unwrapResultFlow().first()
            }
            assertEquals("recovered-value-2", recovered)
            assertEquals(2, upstreamSubscriptions.get())
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `boundedLruCache enforces maxEntries eviction and clears cleanly`() {
        val cache = BoundedLruCache<String, Int>(maxEntries = 3)
        cache["a"] = 1
        cache["b"] = 2
        cache["c"] = 3
        // Touch "a" so "b" becomes least recently used
        assertEquals(1, cache["a"])
        cache["d"] = 4

        assertNull("Oldest unused key 'b' should be evicted", cache["b"])
        assertEquals(1, cache["a"])
        assertEquals(3, cache["c"])
        assertEquals(4, cache["d"])

        cache.clear()
        assertNull(cache["a"])
        assertNull(cache["d"])
    }

    @Test
    fun `wesalAppContainer shares singleton repositories per session and clears caches on account switch`() {
        val c1 = WesalAppContainer.getOrCreate(db, auth)
        val c2 = WesalAppContainer.getOrCreate(db, auth)
        assertSame(c1, c2)
        assertSame(c1.authRepository, c2.authRepository)
        assertSame(c1.chatRepository, c2.chatRepository)
        assertSame(c1.callRepository, c2.callRepository)
        assertSame(c1.statusRepository, c2.statusRepository)

        WesalAppContainer.clearSessionCaches()
        assertNull(c1.chatRepository.getCachedChat("nonexistent"))
        assertTrue(c1.chatRepository.getCachedMessages("nonexistent").isEmpty())
    }

    @Test
    fun `message resolvedDeliveryStatus preserves FAILED and SENDING precedence over pendingSync`() {
        val failedWithPending = Message(
            id = "m_fail",
            pendingSync = true,
            deliveryStatus = "FAILED",
            sendFailedError = "تم رفض الإرسال",
        )
        assertEquals("FAILED", failedWithPending.resolvedDeliveryStatus("uid_me"))

        val failedByErrorOnly = Message(
            id = "m_fail_err",
            pendingSync = true,
            deliveryStatus = "SENT",
            sendFailedError = "انتهت مهلة الاتصال",
        )
        assertEquals("FAILED", failedByErrorOnly.resolvedDeliveryStatus("uid_me"))

        val sendingPending = Message(
            id = "m_sending",
            pendingSync = true,
            deliveryStatus = "SENDING",
        )
        assertEquals("PENDING", sendingPending.resolvedDeliveryStatus("uid_me"))

        val queuedPending = Message(
            id = "m_pending",
            pendingSync = true,
            deliveryStatus = "SENT",
        )
        assertEquals("PENDING", queuedPending.resolvedDeliveryStatus("uid_me"))
    }

    @Test
    fun `chatRoomViewModel keeps failed messages visible, survives uncommitted pendingSync echo, and preserves id on retry`() = runBlocking {
        val uidMe = "uid_sender_1"
        val chatId = "chat_reliability_1"
        val fakeChat = Chat(
            id = chatId,
            type = ChatType.DIRECT.name,
            title = "اختبار الاعتمادية",
            participantIds = listOf(uidMe, "uid_peer_2"),
        )
        val chatFlow = MutableStateFlow<Chat?>(fakeChat)
        val liveMessagesFlow = MutableStateFlow<List<Message>>(emptyList())
        val outboxFlow = MutableStateFlow<List<OutboxMessage>>(emptyList())
        val dispatchedIds = mutableListOf<String>()
        var failNextDispatch = true

        val fakeChatRepo = object : ChatRepository(db = db, auth = auth) {
            override fun observeChat(chatId: String, uid: String): Flow<Chat?> = chatFlow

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
                val id = outboxIdOverride ?: "msg_generated_1"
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

            override suspend fun retryOutboxMessageNow(outboxId: String): Result<Unit> {
                outboxFlow.value = outboxFlow.value.map {
                    if (it.id == outboxId) it.copy(status = OutboxStatus.SENDING.name, lastError = "") else it
                }
                return Result.success(Unit)
            }

            override suspend fun dispatchSingleOutboxItem(
                item: OutboxMessage,
                cachedChat: Chat?,
                senderName: String,
            ): Result<Unit> {
                dispatchedIds.add(item.id)
                if (failNextDispatch) {
                    val denied = FirebaseFirestoreException(
                        "PERMISSION_DENIED",
                        FirebaseFirestoreException.Code.PERMISSION_DENIED,
                    )
                    outboxFlow.value = listOf(
                        item.copy(
                            status = OutboxStatus.FAILED.name,
                            lastError = "تم رفض الإرسال حسب قواعد الصلاحيات",
                        )
                    )
                    return Result.failure(denied)
                }
                // Simulate uncommitted local cache echo first (pendingSync = true) before server ack
                liveMessagesFlow.value = listOf(
                    Message(
                        id = item.id,
                        messageId = item.id,
                        chatId = item.chatId,
                        senderId = uidMe,
                        senderName = senderName,
                        text = item.text,
                        deliveryStatus = "SENT",
                        pendingSync = true,
                        createdAt = Timestamp.now(),
                    )
                )
                kotlinx.coroutines.withContext(Dispatchers.Default) {
                    delay(40L)
                }
                outboxFlow.value = emptyList()
                liveMessagesFlow.value = listOf(
                    Message(
                        id = item.id,
                        messageId = item.id,
                        chatId = item.chatId,
                        senderId = uidMe,
                        senderName = senderName,
                        text = item.text,
                        deliveryStatus = "SENT",
                        pendingSync = false,
                        createdAt = Timestamp.now(),
                    )
                )
                return Result.success(Unit)
            }
        }

        val fakeAuthRepo = object : AuthRepository(db = db, auth = auth) {
            override fun observeRestoredMessagesForChat(uid: String, chatId: String): Flow<List<Message>> =
                MutableStateFlow(emptyList())
        }
        val fakeCallRepo = CallRepository(db = db, auth = auth)
        val vm = ChatRoomViewModel(
            chatRepository = fakeChatRepo,
            authRepository = fakeAuthRepo,
            callRepository = fakeCallRepo,
            chatId = chatId,
            currentUserId = uidMe,
        )

        val collectorJob = launch { vm.messagesState.collect {} }
        try {
            org.robolectric.Shadows.shadowOf(Looper.getMainLooper()).idle()
            withTimeout(3_000L) {
                while (vm.chatState.value !is UiState.Success) {
                    org.robolectric.Shadows.shadowOf(Looper.getMainLooper()).idle()
                    delay(15L)
                }
            }
            vm.sendText("مرحباً بك في الاختبار")

            val failedMsg = withTimeout(5_000L) {
                while (true) {
                    org.robolectric.Shadows.shadowOf(Looper.getMainLooper()).idle()
                    val msgs = (vm.messagesState.value as? UiState.Success)?.data.orEmpty()
                    val match = msgs.firstOrNull { it.text == "مرحباً بك في الاختبار" && it.deliveryStatus == "FAILED" }
                    if (match != null) return@withTimeout match
                    delay(20L)
                }
                @Suppress("UNREACHABLE_CODE")
                error("unreachable")
            }

            assertEquals("FAILED", failedMsg.resolvedDeliveryStatus(uidMe))
            assertNotNull(failedMsg.sendFailedError)
            val originalId = failedMsg.id
            assertEquals(1, dispatchedIds.size)

            // Retry same failed message: ID must be preserved and uncommitted pendingSync echo must not drop it early
            failNextDispatch = false
            vm.retryMessageSend(failedMsg)

            val committedMsg = withTimeout(5_000L) {
                while (true) {
                    org.robolectric.Shadows.shadowOf(Looper.getMainLooper()).idle()
                    val msgs = (vm.messagesState.value as? UiState.Success)?.data.orEmpty()
                    val match = msgs.firstOrNull { it.id == originalId && !it.pendingSync }
                    if (match != null) return@withTimeout match
                    delay(20L)
                }
                @Suppress("UNREACHABLE_CODE")
                error("unreachable")
            }

            assertEquals(originalId, committedMsg.id)
            assertEquals("SENT", committedMsg.resolvedDeliveryStatus(uidMe))
            assertEquals(listOf(originalId, originalId), dispatchedIds)
        } finally {
            collectorJob.cancel()
        }
    }

    @Test
    fun `activeCallViewModel call termination survives immediate viewModelScope cancellation and is idempotent`() = runBlocking {
        val callId = "call_term_1"
        val uidCaller = "uid_caller_1"
        val activeRecord = CallRecord(
            id = callId,
            callerId = uidCaller,
            callerName = "أحمد",
            calleeId = "uid_callee_2",
            calleeName = "سارة",
            participantIds = listOf(uidCaller, "uid_callee_2"),
            activeParticipantIds = listOf(uidCaller, "uid_callee_2"),
            groupCall = false,
            callType = CallType.AUDIO.name,
            status = CallStatus.ACTIVE.name,
        )
        val transitionCount = AtomicInteger(0)
        val recordedTargetStatus = AtomicReference<CallStatus?>()
        val recordedDuration = AtomicInteger(-1)
        val transitionCompleted = CompletableDeferred<Unit>()

        val fakeCallRepo = object : CallRepository(db = db, auth = auth) {
            override fun observeCall(callId: String, uid: String): Flow<CallRecord?> =
                MutableStateFlow(activeRecord)

            override suspend fun transitionCallStatus(
                callId: String,
                nextStatus: CallStatus,
                durationSeconds: Long,
                answerSdp: String?,
                videoEnabled: Boolean?,
            ): Result<CallStatus> {
                delay(120L) // Longer than immediate UI pop / onCleared
                transitionCount.incrementAndGet()
                recordedTargetStatus.set(nextStatus)
                recordedDuration.set(durationSeconds.toInt())
                transitionCompleted.complete(Unit)
                return Result.success(nextStatus)
            }
        }

        val vm = ActiveCallViewModel(
            appContext = appContext,
            callRepository = fakeCallRepo,
            callId = callId,
            currentUserId = uidCaller,
            iceServerRepository = IceServerRepository(
                configProvider = { SupabaseStorageConfig(baseUrl = "", anonKey = "") },
                firebaseTokenProvider = { "" },
            ),
        )
        val collectJob = launch { vm.callState.collect {} }
        withTimeout(2_000L) {
            while ((vm.callState.value as? UiState.Success)?.data == null) {
                delay(10L)
            }
        }

        // End call twice AND immediately clear ViewModel (simulating instant back navigation)
        vm.endCall(durationSeconds = 37L, wasAnswered = true, isCaller = true)
        vm.endCall(durationSeconds = 37L, wasAnswered = true, isCaller = true)
        vm.onCleared()
        collectJob.cancel()

        withTimeout(3_000L) {
            transitionCompleted.await()
        }
        assertEquals("Idempotent endCall must trigger transition once", 1, transitionCount.get())
        assertEquals(CallStatus.ENDED, recordedTargetStatus.get())
        assertEquals(37, recordedDuration.get())
        assertEquals(WebRtcConnectionState.ENDED, vm.connectionState.value)

        // Second scenario: unexpected onCleared() while call is still ACTIVE automatically terminates it
        val autoTermTransition = CompletableDeferred<CallStatus>()
        val autoRepo = object : CallRepository(db = db, auth = auth) {
            override fun observeCall(callId: String, uid: String): Flow<CallRecord?> =
                MutableStateFlow(activeRecord)

            override suspend fun transitionCallStatus(
                callId: String,
                nextStatus: CallStatus,
                durationSeconds: Long,
                answerSdp: String?,
                videoEnabled: Boolean?,
            ): Result<CallStatus> {
                autoTermTransition.complete(nextStatus)
                return Result.success(nextStatus)
            }
        }
        val vmAuto = ActiveCallViewModel(
            appContext = appContext,
            callRepository = autoRepo,
            callId = callId,
            currentUserId = uidCaller,
            iceServerRepository = IceServerRepository(
                configProvider = { SupabaseStorageConfig(baseUrl = "", anonKey = "") },
                firebaseTokenProvider = { "" },
            ),
        )
        val autoCollect = launch { vmAuto.callState.collect {} }
        withTimeout(2_000L) {
            while ((vmAuto.callState.value as? UiState.Success)?.data == null) {
                delay(10L)
            }
        }
        vmAuto.updateElapsedSeconds(19L)
        vmAuto.onCleared()
        autoCollect.cancel()

        val resultingStatus = withTimeout(3_000L) { autoTermTransition.await() }
        assertEquals(CallStatus.ENDED, resultingStatus)
    }

    @Test
    fun `webRtcCallManager prepareForDisposal clears state before idempotent dispose`() {
        val manager = WebRtcCallManager(
            context = appContext,
            isVideoCall = false,
            onLocalIceCandidate = {},
        )
        manager.prepareForDisposal()
        assertEquals(WebRtcConnectionState.ENDED, manager.connectionState.value)
        assertNull(manager.localVideoTrack.value)
        assertNull(manager.remoteVideoTrack.value)
        assertTrue(manager.groupRemoteVideoTracks.value.isEmpty())

        manager.dispose()
        manager.dispose()
    }

    @Test
    fun `managedVideoPlayer disposes cleanly without crashes and releaseVideoViewResources stops playback safely`() {
        var showPlayer by mutableStateOf(true)
        var capturedVideoView: VideoView? = null

        composeRule.setContent {
            WesalTheme {
                if (showPlayer) {
                    ManagedVideoPlayer(
                        videoKey = "story_vid_1",
                        paused = false,
                        onVideoViewReady = { vv ->
                            if (vv != null) capturedVideoView = vv
                        },
                        configureSource = { vv ->
                            vv.setVideoPath("/nonexistent/test_story.mp4")
                        },
                    )
                }
            }
        }
        composeRule.waitForIdle()
        assertNotNull(capturedVideoView)

        showPlayer = false
        composeRule.waitForIdle()

        // Explicit release helper must remain idempotent and safe even after View disposal
        releaseVideoViewResources(capturedVideoView)
        releaseVideoViewResources(null)
    }

    @Test
    fun `group call skips unsupported turn-ice 403 endpoint and translates 403 group policy cleanly`() = runBlocking {
        WesalCrashlytics.clearEventsForTest()
        val httpCallCount = AtomicInteger(0)
        val client = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                httpCallCount.incrementAndGet()
                val errBody = """{"error":"Group calls are not supported for TURN issuance"}"""
                    .toResponseBody("application/json; charset=utf-8".toMediaType())
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(403)
                    .message("Forbidden")
                    .body(errBody)
                    .build()
            })
            .build()

        val iceRepo = IceServerRepository(
            configProvider = {
                SupabaseStorageConfig(
                    baseUrl = "https://fdljfaohfwlqdcroxpen.supabase.co",
                    anonKey = "sb_publishable_test_key",
                )
            },
            okHttpClient = client,
            firebaseTokenProvider = { "valid-token" },
        )

        val groupResult = iceRepo.fetchIceServersForCall("group_call_1", isGroupCall = true)
        assertEquals("Group calls should skip turn-ice endpoint", 0, httpCallCount.get())
        assertFalse(groupResult.hasTurnRelay)
        assertFalse(groupResult.fromServer)
        assertEquals(IceServerConfigBuilder.defaultStunSpecs().size, groupResult.specs.size)
        assertEquals(IceServerRepository.GROUP_CALL_STUN_ONLY_NOTICE_AR, groupResult.failureReason)

        // Direct fallback (e.g. HTTP 403 from server) must localize English error & skip Crashlytics warning
        val server403Result = iceRepo.fetchIceServersForCall("group_call_unknown", isGroupCall = false)
        assertEquals(1, httpCallCount.get())
        assertFalse(server403Result.hasTurnRelay)
        assertEquals(403, server403Result.httpStatusCode)
        assertEquals(IceServerRepository.GROUP_CALL_STUN_ONLY_NOTICE_AR, server403Result.failureReason)
        val turnHttpWarnings = WesalCrashlytics.recentEvents()
            .filter { it.message.contains("turn-ice HTTP 403") }
        assertTrue("Expected no Crashlytics HTTP 403 warning for group policy", turnHttpWarnings.isEmpty())

        // Verify ActiveCallViewModel uses isGroupCall=true when initializing media engine
        val groupCallRecord = CallRecord(
            id = "group_call_vm_1",
            callerId = "uid_a",
            callerName = "أحمد",
            calleeId = "chat_grp_1",
            calleeName = "مجموعة الأصدقاء",
            participantIds = listOf("uid_a", "uid_b", "uid_c"),
            activeParticipantIds = listOf("uid_a"),
            groupCall = true,
            chatId = "chat_grp_1",
            chatTitle = "مجموعة الأصدقاء",
            callType = CallType.AUDIO.name,
            status = CallStatus.RINGING.name,
        )
        val groupCallRepo = object : CallRepository(db = db, auth = auth) {
            override fun observeCall(callId: String, uid: String): Flow<CallRecord?> =
                MutableStateFlow(groupCallRecord)
        }
        val groupVm = ActiveCallViewModel(
            appContext = appContext,
            callRepository = groupCallRepo,
            callId = "group_call_vm_1",
            currentUserId = "uid_a",
            iceServerRepository = iceRepo,
        )
        val vmCollect = launch { groupVm.callState.collect {} }
        try {
            withTimeout(3_000L) {
                while ((groupVm.callState.value as? UiState.Success)?.data == null) {
                    org.robolectric.Shadows.shadowOf(Looper.getMainLooper()).idle()
                    delay(10L)
                }
            }
            groupVm.ensureMediaEngineReady(isVideoCall = false)
            withTimeout(5_000L) {
                while (groupVm.iceRelayNotice.value == null) {
                    org.robolectric.Shadows.shadowOf(Looper.getMainLooper()).idle()
                    delay(15L)
                }
            }
            assertEquals(1, httpCallCount.get()) // still only the 1 call from server403Result above, 0 for groupVm
            assertFalse(groupVm.isTurnRelayActive.value)
            assertEquals(IceServerRepository.GROUP_CALL_STUN_ONLY_NOTICE_AR, groupVm.iceRelayNotice.value)
        } finally {
            groupVm.endCall(durationSeconds = 0L, wasAnswered = false, isCaller = true)
            groupVm.onCleared()
            vmCollect.cancel()
        }
    }
}
