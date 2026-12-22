package com.example

import com.example.core.error.AppErrorCategory
import com.example.core.error.ErrorAlertDeduplicator
import com.example.core.error.WesalErrorMapper
import com.example.data.model.CallStatus
import com.example.data.model.MediaTransferState
import com.example.data.model.MediaTransferTask
import com.example.data.model.Message
import com.example.data.model.MessageDeliveryState
import com.example.data.model.UsernamePolicy
import com.example.data.model.UsernameValidationResult
import com.example.data.network.NetworkErrorKind
import com.example.data.network.WesalHttpClients
import com.example.data.notifications.CallNotificationActionReceiver
import com.example.data.notifications.WesalNotificationHelper
import com.example.data.repository.ChatRepository
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLPeerUnverifiedException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Phase2BackendReliabilityTest {

    @Test
    fun `message delivery state enforces monotonic progression and retry rules`() {
        assertTrue(MessageDeliveryState.DRAFT.canTransitionTo(MessageDeliveryState.QUEUED))
        assertTrue(MessageDeliveryState.QUEUED.canTransitionTo(MessageDeliveryState.SENDING))
        assertTrue(MessageDeliveryState.SENDING.canTransitionTo(MessageDeliveryState.SENT_TO_SERVER))
        assertTrue(MessageDeliveryState.SENT_TO_SERVER.canTransitionTo(MessageDeliveryState.DELIVERED_TO_RECIPIENT))
        assertTrue(MessageDeliveryState.DELIVERED_TO_RECIPIENT.canTransitionTo(MessageDeliveryState.READ))

        // Failure and retry transitions
        assertTrue(MessageDeliveryState.SENDING.canTransitionTo(MessageDeliveryState.FAILED))
        assertTrue(MessageDeliveryState.FAILED.canTransitionTo(MessageDeliveryState.QUEUED))
        assertTrue(MessageDeliveryState.FAILED.canTransitionTo(MessageDeliveryState.SENDING))

        // Never regress already acknowledged messages
        assertFalse(MessageDeliveryState.SENT_TO_SERVER.canTransitionTo(MessageDeliveryState.SENDING))
        assertFalse(MessageDeliveryState.DELIVERED_TO_RECIPIENT.canTransitionTo(MessageDeliveryState.SENT_TO_SERVER))
        assertFalse(MessageDeliveryState.READ.canTransitionTo(MessageDeliveryState.DELIVERED_TO_RECIPIENT))
        assertFalse(MessageDeliveryState.READ.canTransitionTo(MessageDeliveryState.FAILED))

        assertEquals(
            MessageDeliveryState.READ,
            MessageDeliveryState.mergeMonotonic(MessageDeliveryState.READ, MessageDeliveryState.SENT_TO_SERVER),
        )
        assertEquals(
            MessageDeliveryState.DELIVERED_TO_RECIPIENT,
            MessageDeliveryState.mergeMonotonic(MessageDeliveryState.FAILED, MessageDeliveryState.DELIVERED_TO_RECIPIENT),
        )
    }

    @Test
    fun `chat repository merges stale remote snapshots without downgrading delivery state or duplicating IDs`() {
        val local = Message(
            id = "msg_1",
            messageId = "msg_1",
            senderId = "u1",
            participantIds = listOf("u1", "u2"),
            deliveryStatus = "READ",
            deliveredTo = listOf("u1", "u2"),
            readBy = listOf("u1", "u2"),
            createdAt = Timestamp(1000L, 0),
        )
        val staleRemote = Message(
            id = "msg_1",
            messageId = "msg_1",
            senderId = "u1",
            participantIds = listOf("u1", "u2"),
            deliveryStatus = "SENT",
            deliveredTo = listOf("u1"),
            readBy = listOf("u1"),
            pendingSync = true,
            createdAt = Timestamp(1000L, 0),
        )

        val merged = ChatRepository.mergeMessagePreservingMonotonicState(local, staleRemote, currentUserId = "u1")
        assertEquals("READ", merged.deliveryStatus)
        assertFalse(merged.pendingSync)
        assertNull(merged.sendFailedError)
        assertTrue(merged.deliveredTo.containsAll(listOf("u1", "u2")))
        assertTrue(merged.readBy.containsAll(listOf("u1", "u2")))

        val msg2 = Message(id = "msg_2", messageId = "msg_2", senderId = "u2", createdAt = Timestamp(900L, 0))
        val ordered = ChatRepository.deduplicateAndOrderMessages(
            messages = listOf(local, msg2, staleRemote),
            currentUserId = "u1",
        )
        assertEquals(listOf("msg_2", "msg_1"), ordered.map { it.effectiveMessageId() })
        assertEquals("READ", ordered.last().deliveryStatus)
    }

    @Test
    fun `http client classifies TLS failures as non-retryable and transient DNS or 503 as retryable`() {
        assertEquals(
            NetworkErrorKind.SSL_TLS,
            WesalHttpClients.classifyNetworkError(SSLPeerUnverifiedException("cert mismatch")),
        )
        assertFalse(WesalHttpClients.isRetryableFailure(SSLPeerUnverifiedException("cert mismatch")))
        assertTrue(WesalHttpClients.isRetryableFailure(UnknownHostException("dns down")))
        assertTrue(WesalHttpClients.isRetryableFailure(SocketTimeoutException("timeout")))
        assertTrue(WesalHttpClients.isRetryableHttpCode(429))
        assertTrue(WesalHttpClients.isRetryableHttpCode(503))
        assertFalse(WesalHttpClients.isRetryableHttpCode(401))
        assertFalse(WesalHttpClients.isRetryableHttpCode(403))
        assertFalse(WesalHttpClients.isRetryableHttpCode(404))
        assertEquals("turn-ice:call_123", WesalHttpClients.sanitizeIdempotencyKey(" turn-ice:call_123\r\n "))
    }

    @Test
    fun `executeWithBackoff retries transient failures and propagates cancellation or SSL immediately`() = runBlocking {
        var attempts = 0
        val sleeps = mutableListOf<Long>()
        val result = WesalHttpClients.executeWithBackoff(
            maxRetries = 2,
            initialDelayMs = 100L,
            maxDelayMs = 500L,
            shouldRetryResult = { it == 503 },
            sleeper = { sleeps.add(it) },
        ) {
            attempts++
            if (attempts < 3) 503 else 200
        }
        assertEquals(200, result)
        assertEquals(3, attempts)
        assertEquals(2, sleeps.size)

        var sslAttempts = 0
        try {
            WesalHttpClients.executeWithBackoff(maxRetries = 3, sleeper = {}) {
                sslAttempts++
                throw SSLPeerUnverifiedException("pin mismatch")
            }
        } catch (_: SSLPeerUnverifiedException) {
            // Expected
        }
        assertEquals(1, sslAttempts)

        var cancelAttempts = 0
        try {
            WesalHttpClients.executeWithBackoff(maxRetries = 3, sleeper = {}) {
                cancelAttempts++
                throw CancellationException("stop")
            }
        } catch (_: CancellationException) {
            // Expected
        }
        assertEquals(1, cancelAttempts)
    }

    @Test
    fun `error mapper returns safe bilingual errors and deduplicates repeated alerts`() {
        val tlsError = WesalErrorMapper.map(SSLPeerUnverifiedException("javax.net.ssl raw detail"))
        assertEquals(AppErrorCategory.SECURITY_TLS, tlsError.category)
        assertTrue(tlsError.isSecurityFailure)
        assertFalse(tlsError.retryable)
        assertFalse(tlsError.messageAr.contains("javax.net.ssl"))
        assertFalse(tlsError.messageEn.contains("javax.net.ssl"))

        val permError = WesalErrorMapper.map(
            FirebaseFirestoreException("raw rule stack", FirebaseFirestoreException.Code.PERMISSION_DENIED),
        )
        assertEquals(AppErrorCategory.PERMISSION_DENIED, permError.category)
        assertTrue(permError.isSecurityFailure)
        assertFalse(permError.messageAr.contains("raw rule stack"))

        var now = 1_000L
        val dedup = ErrorAlertDeduplicator(cooldownMs = 5_000L, clock = { now })
        assertTrue(dedup.shouldShow("offline"))
        assertFalse(dedup.shouldShow("offline"))
        now = 6_500L
        assertTrue(dedup.shouldShow("offline"))
    }

    @Test
    fun `username policy enforces 4-char new claims, reserved words, and preserves legacy 3-char handles`() {
        assertEquals(4, UsernamePolicy.MIN_LENGTH)
        assertTrue(UsernamePolicy.validate("ali") is UsernameValidationResult.Invalid)
        assertTrue(UsernamePolicy.validate("admin") is UsernameValidationResult.Invalid)
        assertTrue(UsernamePolicy.validate("alix") is UsernameValidationResult.Valid)
        assertTrue(UsernamePolicy.validateExisting("ali") is UsernameValidationResult.Valid)
        assertFalse(UsernamePolicy.isValidExistingUsername("ab"))
    }

    @Test
    fun `media transfer ownership and notification account isolation helpers block cross-account actions`() {
        val task = MediaTransferTask(
            id = "up_1",
            ownerUid = "uid_alpha",
            destination = "chats/c1",
            localUriOrPath = "/cache/voice.m4a",
            state = MediaTransferState.UPLOADING,
            progress = 0.5f,
        )
        assertTrue(task.isOwnedBy("uid_alpha"))
        assertFalse(task.isOwnedBy("uid_beta"))
        assertFalse(task.isOwnedBy(null))
        assertFalse(task.isTerminal())

        assertTrue(CallNotificationActionReceiver.isExpectedAccountMatch("uid_alpha", "uid_alpha"))
        assertFalse(CallNotificationActionReceiver.isExpectedAccountMatch("uid_alpha", "uid_beta"))
        assertFalse(CallNotificationActionReceiver.isExpectedAccountMatch("uid_alpha", null))
        assertTrue(CallNotificationActionReceiver.isExpectedAccountMatch(null, "uid_beta"))

        WesalNotificationHelper.clearSeenMessageIds()
        assertTrue(WesalNotificationHelper.markMessageSeenIfNew("m_dup_1"))
        assertFalse(WesalNotificationHelper.markMessageSeenIfNew("m_dup_1"))
        WesalNotificationHelper.clearSeenMessageIds()
        assertTrue(WesalNotificationHelper.markMessageSeenIfNew("m_dup_1"))

        assertEquals(CallStatus.ENDED, CallStatus.fromRaw("ENDED"))
    }
}
