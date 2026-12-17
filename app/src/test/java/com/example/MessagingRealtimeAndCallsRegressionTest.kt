package com.example

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import com.example.data.firestore.FirestoreProvider
import com.example.data.model.CallStatus
import com.example.data.model.Chat
import com.example.data.model.ChatType
import com.example.data.model.ContactRequest
import com.example.data.model.ContactRequestStatus
import com.example.data.model.DirectoryUser
import com.example.data.model.Message
import com.example.data.model.MessageType
import com.example.data.model.OutboxMessage
import com.example.data.model.OutboxStatus
import com.example.data.model.UiState
import com.example.data.model.UsernameLookupState
import com.example.data.notifications.CallNotificationActionReceiver
import com.example.data.notifications.WesalNotificationHelper
import com.example.data.repository.ChatRepository
import com.example.data.repository.StatusRepository
import com.example.data.webrtc.AudioRoute
import com.example.data.webrtc.WebRtcCallManager
import com.example.ui.screens.ChatScreenContent
import com.example.ui.screens.UsernameLookupResultPanel
import com.example.ui.theme.WesalTheme
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MessagingRealtimeAndCallsRegressionTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `outboxMessage maps to renderable optimistic message with local media preview and deterministic id`() {
        val outbox = OutboxMessage(
            id = "msg_client_101",
            chatId = "chat_1",
            type = MessageType.IMAGE.name,
            text = "صورة جديدة",
            localFilePath = "/tmp/staged_photo.jpg",
            status = OutboxStatus.SENDING.name,
        )

        val pending = outbox.toPendingChatMessage(
            senderId = "uid_sender",
            senderName = "علي",
            participantIds = listOf("uid_sender", "uid_peer"),
        )
        assertEquals("msg_client_101", pending.id)
        assertEquals("msg_client_101", pending.effectiveMessageId())
        assertTrue(pending.pendingSync)
        assertEquals("SENDING", pending.deliveryStatus)
        assertEquals("/tmp/staged_photo.jpg", pending.localFilePath)
        assertTrue(pending.hasRenderableMedia())
        assertNull(pending.sendFailedError)

        val failedPending = outbox.copy(
            status = OutboxStatus.FAILED.name,
            lastError = "تعذر الرفع",
        ).toPendingChatMessage(
            senderId = "uid_sender",
            senderName = "علي",
        )
        assertEquals("FAILED", failedPending.deliveryStatus)
        assertEquals("تعذر الرفع", failedPending.sendFailedError)
    }

    @Test
    fun `message hasRenderableMedia detects local video thumbnail and local file path before remote upload completes`() {
        val localPhoto = Message(
            id = "m_local_1",
            type = MessageType.IMAGE.name,
            localFilePath = "/cache/img.webp",
        )
        assertTrue(localPhoto.hasRenderableMedia())

        val localVideo = Message(
            id = "m_local_2",
            type = MessageType.VIDEO.name,
            localThumbnailPath = "/cache/thumb.jpg",
        )
        assertTrue(localVideo.hasRenderableMedia())

        val plainText = Message(
            id = "m_text_1",
            type = MessageType.TEXT.name,
            text = "مرحبا",
        )
        assertFalse(plainText.hasRenderableMedia())
    }

    @Test
    fun `callStatus finite state machine enforces valid transitions and terminal immutability`() {
        assertTrue(CallStatus.INITIATING.canTransitionTo(CallStatus.RINGING))
        assertTrue(CallStatus.INITIATING.canTransitionTo(CallStatus.CANCELLED))
        assertTrue(CallStatus.RINGING.canTransitionTo(CallStatus.ACCEPTED))
        assertTrue(CallStatus.RINGING.canTransitionTo(CallStatus.CONNECTING))
        assertTrue(CallStatus.RINGING.canTransitionTo(CallStatus.REJECTED))
        assertTrue(CallStatus.RINGING.canTransitionTo(CallStatus.MISSED))
        assertTrue(CallStatus.RINGING.canTransitionTo(CallStatus.CANCELLED))
        assertTrue(CallStatus.ACCEPTED.canTransitionTo(CallStatus.CONNECTING))
        assertTrue(CallStatus.CONNECTING.canTransitionTo(CallStatus.ACTIVE))
        assertTrue(CallStatus.CONNECTING.canTransitionTo(CallStatus.FAILED))
        assertTrue(CallStatus.ACTIVE.canTransitionTo(CallStatus.ENDED))

        val terminalStates = listOf(
            CallStatus.REJECTED,
            CallStatus.DECLINED,
            CallStatus.MISSED,
            CallStatus.CANCELLED,
            CallStatus.ENDED,
            CallStatus.FAILED,
        )
        terminalStates.forEach { terminal ->
            assertTrue("${terminal.name} must be terminal", terminal.isTerminal())
            CallStatus.entries.forEach { target ->
                assertFalse(
                    "Terminal state ${terminal.name} must not transition to ${target.name}",
                    terminal.canTransitionTo(target),
                )
            }
        }
    }

    @Test
    fun `incoming call notification posts CallStyle actions and clears cleanly with activeChatId on signout`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val shadowNm = shadowOf(nm)

        WesalNotificationHelper.activeChatId = "chat_abc"
        WesalNotificationHelper.showIncomingCallNotification(
            context = app,
            callId = "call_vid_42",
            callerName = "سارة",
            isVideo = true,
        )

        val notifId = WesalNotificationHelper.callNotificationId("call_vid_42")
        assertNotEquals(0, notifId)
        val posted = shadowNm.getNotification(notifId)
        assertTrue(posted != null)
        assertEquals(Notification.CATEGORY_CALL, posted?.category)
        assertTrue(
            posted?.extras?.containsKey(Notification.EXTRA_ANSWER_INTENT) == true ||
                (posted?.actions?.size ?: 0) >= 2
        )

        val acceptActionIntent = Intent(app, CallNotificationActionReceiver::class.java).apply {
            action = WesalNotificationHelper.ACTION_ACCEPT_CALL
            putExtra(WesalNotificationHelper.EXTRA_CALL_ID, "call_vid_42")
        }
        assertEquals(WesalNotificationHelper.ACTION_ACCEPT_CALL, acceptActionIntent.action)

        WesalNotificationHelper.cancelAllNotifications(app)
        assertNull(WesalNotificationHelper.activeChatId)
        assertEquals(0, shadowNm.allNotifications.size)
    }

    @Test
    fun `usernameLookupResultPanel renders relationship badges for saved, outgoing, incoming, and blocked peers`() {
        val peer = DirectoryUser(
            uid = "uid_peer_9",
            displayName = "نور",
            username = "noor_99",
            normalizedUsername = "noor_99",
            about = "متاح",
        )

        var savedIds by mutableStateOf(setOf("uid_peer_9"))
        var outgoingMap by mutableStateOf(emptyMap<String, ContactRequest>())
        var incomingMap by mutableStateOf(emptyMap<String, ContactRequest>())
        var blockedIds by mutableStateOf(emptySet<String>())

        composeRule.setContent {
            WesalTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    UsernameLookupResultPanel(
                        state = UsernameLookupState.Found(user = peer, normalizedQuery = "noor_99"),
                        currentUserId = "uid_me",
                        savedIds = savedIds,
                        incomingByUid = incomingMap,
                        outgoingByUid = outgoingMap,
                        blockedIds = blockedIds,
                        onOpenProfile = {},
                        onStartChat = {},
                        onToggleSave = {},
                        onRetry = {},
                    )
                }
            }
        }

        composeRule.onNodeWithText("في جهاتك").assertIsDisplayed()

        savedIds = emptySet()
        outgoingMap = mapOf(
            "uid_peer_9" to ContactRequest(
                id = "req_1",
                fromUid = "uid_me",
                toUid = "uid_peer_9",
                status = ContactRequestStatus.PENDING.name,
            )
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithText("تم إرسال الطلب").assertIsDisplayed()

        outgoingMap = emptyMap()
        incomingMap = mapOf(
            "uid_peer_9" to ContactRequest(
                id = "req_2",
                fromUid = "uid_peer_9",
                toUid = "uid_me",
                status = ContactRequestStatus.PENDING.name,
            )
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithText("طلب وارد").assertIsDisplayed()

        incomingMap = emptyMap()
        blockedIds = setOf("uid_peer_9")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("محظور").assertIsDisplayed()
        composeRule.onNodeWithTag("username_lookup_message_button").assertIsNotEnabled()
    }

    @Test
    fun `chatScreenContent displays per-message retry affordance on failed send and invokes callback`() {
        val failedMsg = Message(
            id = "msg_fail_1",
            messageId = "msg_fail_1",
            chatId = "chat_retry_1",
            senderId = "uid_me",
            senderName = "أنا",
            text = "رسالة لم تصل",
            pendingSync = true,
            deliveryStatus = "FAILED",
            sendFailedError = "تعذر الإرسال",
        )
        var retriedId: String? = null

        composeRule.setContent {
            WesalTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    ChatScreenContent(
                        currentUserId = "uid_me",
                        chatState = UiState.Success(
                            Chat(
                                id = "chat_retry_1",
                                type = ChatType.DIRECT.name,
                                participantIds = listOf("uid_me", "uid_peer"),
                            )
                        ),
                        messagesState = UiState.Success(listOf(failedMsg)),
                        onBack = {},
                        onSendMessage = { _, _ -> },
                        onRetryMessage = { retriedId = it.id },
                    )
                }
            }
        }

        composeRule.onNodeWithText("فشل الإرسال • إعادة").assertIsDisplayed().performClick()
        assertEquals("msg_fail_1", retriedId)
    }

    @Test
    fun `chatRepository isolates session caches cleanly and statusRepository computes audience and server time`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        if (FirebaseApp.getApps(app).isEmpty()) {
            val opts = FirebaseOptions.fromResource(app)
                ?: FirebaseOptions.Builder()
                    .setApplicationId("1:88281940418:android:09cc7d6eff5f30b85f965b")
                    .setApiKey("AIzaSyTestKeyForRobolectricUnitTests0000")
                    .setProjectId("wesal-ff549")
                    .build()
            FirebaseApp.initializeApp(app, opts)
        }
        val db = FirestoreProvider.getInstance(app)
        val auth = FirebaseAuth.getInstance()
        val chatRepo = ChatRepository(db = db, auth = auth)
        chatRepo.clearSessionCaches()
        assertNull(chatRepo.getCachedChat("any_chat"))
        assertTrue(chatRepo.getCachedMessages("any_chat").isEmpty())

        val statusRepo = StatusRepository(db = db, auth = auth)
        assertTrue(statusRepo.estimatedServerNowMillis() > 0L)
        val audience = StatusRepository.computeAudienceUids(
            authorUid = "uid_author",
            privacyMode = com.example.data.model.StoryPrivacy.EXCLUDE,
            contactIds = setOf("uid_c1", "uid_c2", "uid_blocked"),
            blockedIds = setOf("uid_blocked"),
            allowedViewerIds = emptyList(),
            excludedViewerIds = listOf("uid_c2"),
        )
        assertEquals(listOf("uid_author", "uid_c1"), audience)
    }

    @Test
    fun `webRtcCallManager enforces BLUETOOTH_CONNECT guard on Android 12 plus and disposes idempotently`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).denyPermissions(Manifest.permission.BLUETOOTH_CONNECT)

        val manager = WebRtcCallManager(
            context = app,
            isVideoCall = false,
            onLocalIceCandidate = {},
        )
        assertFalse(manager.hasBluetoothConnectPermission())
        manager.selectAudioRoute(AudioRoute.BLUETOOTH)
        assertEquals(AudioRoute.EARPIECE, manager.audioRoute.value)

        shadowOf(app).grantPermissions(Manifest.permission.BLUETOOTH_CONNECT)
        assertTrue(manager.hasBluetoothConnectPermission())
        manager.refreshBluetoothAvailability()
        manager.selectAudioRoute(AudioRoute.SPEAKER)
        assertEquals(AudioRoute.SPEAKER, manager.audioRoute.value)

        manager.dispose()
        manager.dispose()
    }
}
