package com.example

import com.example.data.model.Message
import com.example.data.model.OutboxMessage
import com.example.ui.screens.buildChatMessageDisplayMetadata
import com.example.ui.screens.isSameDay
import com.example.ui.viewmodel.mergeChatMessagesForDisplay
import com.google.firebase.Timestamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.Date

class ChatDisplayAndMergeRegressionTest {

    private fun dayMillis(year: Int, month: Int, day: Int, hour: Int, minute: Int = 0): Long {
        return Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month)
            set(Calendar.DAY_OF_MONTH, day)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    @Test
    fun `isSameDay treats null timestamp as current day rather than wildcard`() {
        val now = dayMillis(2026, Calendar.DECEMBER, 24, 15, 30)
        val todayMsg = Message(id = "t1", createdAt = Timestamp(Date(dayMillis(2026, Calendar.DECEMBER, 24, 9, 0))))
        val yesterdayMsg = Message(id = "y1", createdAt = Timestamp(Date(dayMillis(2026, Calendar.DECEMBER, 23, 22, 0))))
        val pendingNull = Message(id = "p1", createdAt = null, pendingSync = true)

        assertTrue(isSameDay(todayMsg, pendingNull, nowMillis = now))
        assertFalse(isSameDay(yesterdayMsg, pendingNull, nowMillis = now))
    }

    @Test
    fun `buildChatMessageDisplayMetadata produces single date header per day including pending null`() {
        val now = dayMillis(2026, Calendar.DECEMBER, 24, 15, 30)
        val messages = listOf(
            Message(id = "y1", senderId = "u1", createdAt = Timestamp(Date(dayMillis(2026, Calendar.DECEMBER, 23, 18, 0)))),
            Message(id = "y2", senderId = "u1", createdAt = Timestamp(Date(dayMillis(2026, Calendar.DECEMBER, 23, 18, 5)))),
            Message(id = "t1", senderId = "u2", createdAt = Timestamp(Date(dayMillis(2026, Calendar.DECEMBER, 24, 10, 0)))),
            Message(id = "t2", senderId = "u2", createdAt = Timestamp(Date(dayMillis(2026, Calendar.DECEMBER, 24, 11, 0)))),
            Message(id = "p1", senderId = "u2", createdAt = null, pendingSync = true),
        )

        val meta = buildChatMessageDisplayMetadata(messages, firstUnreadId = null, unreadBannerCountAfterFirst = 0, nowMillis = now)
        assertEquals(listOf(true, false, true, false, false), meta.map { it.showDateHeader })
        assertTrue(meta[0].isFirstInCluster && !meta[0].isLastInCluster)
        assertTrue(!meta[1].isFirstInCluster && meta[1].isLastInCluster)
        assertTrue(meta[2].isFirstInCluster && !meta[2].isLastInCluster)
        assertTrue(!meta[4].isFirstInCluster && meta[4].isLastInCluster)
    }

    @Test
    fun `mergeChatMessagesForDisplay deduplicates outbox, preserves failed optimistic, and keeps unsent at bottom`() {
        val serverMsg = Message(
            id = "srv_1",
            messageId = "srv_1",
            senderId = "peer",
            text = "server latest",
            createdAt = Timestamp(Date(2_000L)),
            pendingSync = false,
            deliveryStatus = "DELIVERED",
        )
        val skewedPendingOptimistic = Message(
            id = "opt_failed",
            messageId = "opt_failed",
            senderId = "me",
            text = "my failed text",
            createdAt = Timestamp(Date(500L)), // Clock skewed behind server
            pendingSync = true,
            deliveryStatus = "FAILED",
            sendFailedError = "فشل الإرسال",
        )
        val staleQueuedOutbox = OutboxMessage(
            id = "opt_failed",
            chatId = "c1",
            text = "my failed text",
            status = "QUEUED",
            createdAt = Timestamp(Date(500L)),
        )
        val committedOutboxDuplicate = OutboxMessage(
            id = "srv_1",
            chatId = "c1",
            text = "stale outbox copy",
            status = "SENDING",
            createdAt = Timestamp(Date(1_900L)),
        )

        val merged = mergeChatMessagesForDisplay(
            older = emptyList(),
            live = listOf(serverMsg),
            restored = emptyList(),
            optimistic = listOf(skewedPendingOptimistic),
            outbox = listOf(staleQueuedOutbox, committedOutboxDuplicate),
            currentUserId = "me",
            senderDisplay = "أنا",
            activeParticipants = listOf("me", "peer"),
        )

        assertEquals(2, merged.size)
        assertEquals("srv_1", merged[0].id)
        assertEquals("server latest", merged[0].text)
        assertEquals("opt_failed", merged[1].id)
        assertEquals("FAILED", merged[1].deliveryStatus)
        assertEquals("فشل الإرسال", merged[1].sendFailedError)
    }
}
