package com.example

import com.example.data.model.StatusItem
import com.example.data.model.StoryPrivacy
import com.example.data.network.NetworkErrorKind
import com.example.data.network.WesalHttpClients
import com.example.data.notifications.WesalNotificationHelper
import com.example.data.preferences.AppLanguage
import com.example.data.repository.StatusRepository
import com.example.ui.components.formatDateSeparator
import com.example.ui.components.formatLastSeen
import com.google.firebase.Timestamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Calendar
import java.util.Locale
import javax.net.ssl.SSLHandshakeException

class Phase2RemediationTest {

    @Test
    fun `appLanguage defaults to English and maps Arabic explicitly`() {
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromRaw(null))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromRaw(""))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromRaw("unknown"))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromRaw("en"))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromRaw("english"))
        assertEquals(AppLanguage.ARABIC, AppLanguage.fromRaw("ar"))
        assertEquals(AppLanguage.ARABIC, AppLanguage.fromRaw("AR"))
        assertEquals(AppLanguage.ARABIC, AppLanguage.fromRaw("arabic"))
    }

    @Test
    fun `date and presence formatters dynamically follow active locale`() {
        val prev = Locale.getDefault()
        try {
            val nowTs = Timestamp(Calendar.getInstance().time)
            Locale.setDefault(Locale.ENGLISH)
            assertEquals("Today", formatDateSeparator(nowTs))
            assertEquals("Online now", formatLastSeen(online = true, lastSeenAt = null))

            Locale.setDefault(Locale.forLanguageTag("ar"))
            assertEquals("اليوم", formatDateSeparator(nowTs))
            assertEquals("متصل الآن", formatLastSeen(online = true, lastSeenAt = null))
        } finally {
            Locale.setDefault(prev)
        }
    }

    @Test
    fun `status everyone privacy allows non-excluded users and enforces excludedViewerIds`() {
        val story = StatusItem(
            id = "s_public",
            authorId = "author_1",
            privacyMode = StoryPrivacy.EVERYONE.name,
            excludedViewerIds = listOf("blocked_1"),
            active = true,
            archived = false,
        )
        assertTrue(story.isVisibleTo("author_1", emptySet()))
        assertTrue(story.isVisibleTo("random_user", emptySet()))
        assertFalse(story.isVisibleTo("blocked_1", setOf("author_1")))
        assertFalse(story.copy(active = false).isVisibleTo("random_user", emptySet()))
        assertFalse(story.copy(archived = true).isVisibleTo("random_user", emptySet()))

        val excluded = StatusRepository.computeExcludedViewerIds(
            privacyMode = StoryPrivacy.EVERYONE,
            blockedIds = setOf("b1", "b2"),
            excludedViewerIds = listOf("e1", "b1"),
        )
        assertEquals(setOf("b1", "b2", "e1"), excluded.toSet())
    }

    @Test
    fun `status contacts privacy stays strictly scoped to audience or contacts`() {
        val story = StatusItem(
            id = "s_contacts",
            authorId = "author_1",
            privacyMode = StoryPrivacy.CONTACTS.name,
            audienceUids = listOf("author_1", "friend_1"),
            active = true,
            archived = false,
        )
        assertTrue(story.isVisibleTo("friend_1", emptySet()))
        assertFalse(story.isVisibleTo("stranger_1", emptySet()))
        assertFalse(story.isVisibleTo("late_friend", setOf("author_1")))
    }

    @Test
    fun `network error classification separates DNS timeout offline SSL auth rate-limit server and client`() {
        assertEquals(NetworkErrorKind.DNS, WesalHttpClients.classifyNetworkError(UnknownHostException("bad host")))
        assertEquals(NetworkErrorKind.TIMEOUT, WesalHttpClients.classifyNetworkError(SocketTimeoutException("timeout")))
        assertEquals(NetworkErrorKind.OFFLINE, WesalHttpClients.classifyNetworkError(ConnectException("refused")))
        assertEquals(NetworkErrorKind.OFFLINE, WesalHttpClients.classifyNetworkError(IOException("io")))
        assertEquals(NetworkErrorKind.SSL_TLS, WesalHttpClients.classifyNetworkError(SSLHandshakeException("cert")))
        assertEquals(NetworkErrorKind.AUTH, WesalHttpClients.classifyNetworkError(null, httpCode = 401))
        assertEquals(NetworkErrorKind.AUTH, WesalHttpClients.classifyNetworkError(null, httpCode = 403))
        assertEquals(NetworkErrorKind.RATE_LIMIT, WesalHttpClients.classifyNetworkError(null, httpCode = 429))
        assertEquals(NetworkErrorKind.SERVER, WesalHttpClients.classifyNetworkError(null, httpCode = 503))
        assertEquals(NetworkErrorKind.CLIENT, WesalHttpClients.classifyNetworkError(null, httpCode = 400))

        // Security invariant: never retry TLS, auth, or client validation errors.
        assertFalse(WesalHttpClients.isRetryableFailure(SSLHandshakeException("cert")))
        assertFalse(WesalHttpClients.isRetryableFailure(null, httpCode = 401))
        assertFalse(WesalHttpClients.isRetryableFailure(null, httpCode = 400))
        assertTrue(WesalHttpClients.isRetryableFailure(UnknownHostException("dns")))
        assertTrue(WesalHttpClients.isRetryableFailure(SocketTimeoutException("timeout")))
        assertTrue(WesalHttpClients.isRetryableFailure(null, httpCode = 429))
        assertTrue(WesalHttpClients.isRetryableFailure(null, httpCode = 503))
    }

    @Test
    fun `video call notification detection relies strictly on structured payload fields`() {
        // Arabic word "فيديو" in body must NOT trigger video call classification.
        assertFalse(WesalNotificationHelper.isVideoCallPayload(mapOf("body" to "فيديو", "callType" to "AUDIO")))
        assertFalse(WesalNotificationHelper.isVideoCallPayload(mapOf("body" to "مكالمة فيديو واردة")))

        assertTrue(WesalNotificationHelper.isVideoCallPayload(mapOf("callType" to "VIDEO")))
        assertTrue(WesalNotificationHelper.isVideoCallPayload(mapOf("callType" to "video")))
        assertTrue(WesalNotificationHelper.isVideoCallPayload(mapOf("isVideo" to "true")))
        assertTrue(WesalNotificationHelper.isVideoCallPayload(mapOf("isVideo" to "TRUE")))
        assertFalse(WesalNotificationHelper.isVideoCallPayload(mapOf("isVideo" to "false", "callType" to "AUDIO")))
    }
}
