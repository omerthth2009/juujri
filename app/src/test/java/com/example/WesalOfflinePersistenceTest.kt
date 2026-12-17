package com.example

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.test.core.app.ApplicationProvider
import com.example.data.firestore.FirestoreProvider
import com.example.data.model.Chat
import com.example.data.model.Message
import com.example.data.model.OutboxMessage
import com.example.data.model.OutboxStatus
import com.example.data.network.NetworkConnectivityObserver
import com.google.firebase.firestore.Exclude
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.PersistentCacheSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import android.net.NetworkInfo
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetwork
import org.robolectric.shadows.ShadowNetworkCapabilities
import org.robolectric.shadows.ShadowNetworkInfo

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WesalOfflinePersistenceTest {

    @Test
    fun `firestoreProvider builds persistent disk cache settings with 100MB cache`() {
        val settings = FirestoreProvider.buildPersistentSettings()
        val cacheSettings = settings.cacheSettings
        assertTrue(cacheSettings is PersistentCacheSettings)
        val persistent = cacheSettings as PersistentCacheSettings
        assertEquals(FirestoreProvider.PERSISTENT_CACHE_SIZE_BYTES, persistent.sizeBytes)
        assertEquals(100L * 1024L * 1024L, persistent.sizeBytes)
    }

    @Test
    fun `firestoreProvider classifies offline and transient Firestore errors accurately`() {
        val unavailable = FirebaseFirestoreException(
            "offline",
            FirebaseFirestoreException.Code.UNAVAILABLE,
        )
        val deadline = FirebaseFirestoreException(
            "timeout",
            FirebaseFirestoreException.Code.DEADLINE_EXCEEDED,
        )
        val wrapped = RuntimeException("outer", unavailable)
        val permissionDenied = FirebaseFirestoreException(
            "denied",
            FirebaseFirestoreException.Code.PERMISSION_DENIED,
        )
        val invalidArg = FirebaseFirestoreException(
            "bad input",
            FirebaseFirestoreException.Code.INVALID_ARGUMENT,
        )

        assertTrue(FirestoreProvider.isOfflineOrTransient(unavailable))
        assertTrue(FirestoreProvider.isOfflineOrTransient(deadline))
        assertTrue(FirestoreProvider.isOfflineOrTransient(wrapped))
        assertFalse(FirestoreProvider.isOfflineOrTransient(permissionDenied))
        assertFalse(FirestoreProvider.isOfflineOrTransient(invalidArg))
        assertFalse(FirestoreProvider.isOfflineOrTransient(IllegalStateException("local")))
    }

    @Test
    fun `networkConnectivityObserver evaluates capabilities and tracks Robolectric active network transitions`() {
        assertTrue(NetworkConnectivityObserver.evaluateCapabilities(hasInternet = true, isValidated = true))
        assertFalse(NetworkConnectivityObserver.evaluateCapabilities(hasInternet = true, isValidated = false))
        assertFalse(NetworkConnectivityObserver.evaluateCapabilities(hasInternet = false, isValidated = true))
        assertFalse(NetworkConnectivityObserver.evaluateCapabilities(hasInternet = false, isValidated = false))

        val context = ApplicationProvider.getApplicationContext<Context>()
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val shadowCm = Shadows.shadowOf(cm)

        val networkInfo = ShadowNetworkInfo.newInstance(
            NetworkInfo.DetailedState.CONNECTED,
            ConnectivityManager.TYPE_WIFI,
            0,
            true,
            NetworkInfo.State.CONNECTED,
        )
        shadowCm.setActiveNetworkInfo(networkInfo)
        val activeNet = cm.activeNetwork ?: ShadowNetwork.newInstance(0)

        val validCaps = ShadowNetworkCapabilities.newInstance()
        Shadows.shadowOf(validCaps).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        Shadows.shadowOf(validCaps).addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        shadowCm.setNetworkCapabilities(activeNet, validCaps)
        assertTrue(NetworkConnectivityObserver.isCurrentlyOnline(context))

        val unvalidatedCaps = ShadowNetworkCapabilities.newInstance()
        Shadows.shadowOf(unvalidatedCaps).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        shadowCm.setNetworkCapabilities(activeNet, unvalidatedCaps)
        assertFalse(NetworkConnectivityObserver.isCurrentlyOnline(context))

        val stateFlow = NetworkConnectivityObserver.observeOnlineStatus(context)
        assertFalse(stateFlow.value)

        shadowCm.setNetworkCapabilities(activeNet, validCaps)
        assertTrue(NetworkConnectivityObserver.isCurrentlyOnline(context))
    }

    @Test
    fun `chat and message pendingSync defaults to false, triggers copy inequality, and is excluded from Firestore writes`() {
        val syncedMessage = Message(id = "m1", chatId = "c1", senderId = "u1", text = "مرحبا")
        assertFalse(syncedMessage.pendingSync)
        val pendingMessage = syncedMessage.copy(pendingSync = true)
        assertTrue(pendingMessage.pendingSync)
        assertNotEquals(syncedMessage, pendingMessage)

        val syncedChat = Chat(id = "c1", lastMessageText = "مرحبا")
        assertFalse(syncedChat.pendingSync)
        val pendingChat = syncedChat.copy(pendingSync = true)
        assertTrue(pendingChat.pendingSync)
        assertNotEquals(syncedChat, pendingChat)

        val msgGetter = Message::class.java.getDeclaredMethod("getPendingSync")
        val chatGetter = Chat::class.java.getDeclaredMethod("getPendingSync")
        assertNotNull(msgGetter.getAnnotation(Exclude::class.java))
        assertNotNull(chatGetter.getAnnotation(Exclude::class.java))
    }

    @Test
    fun `offline queued outbox message starts with zero retries and positive backoff schedule`() {
        val outbox = OutboxMessage(
            id = "out_1",
            chatId = "c1",
            status = OutboxStatus.QUEUED.name,
            retryCount = 0L,
            maxRetries = OutboxMessage.DEFAULT_MAX_RETRIES,
        )
        assertEquals(OutboxStatus.QUEUED, outbox.resolvedStatus())
        assertTrue(outbox.hasRemainingRetries())
        assertTrue(OutboxMessage.computeBackoffDelayMillis(0) > 0L)
        assertTrue(OutboxMessage.computeBackoffDelayMillis(2) > OutboxMessage.computeBackoffDelayMillis(0))
    }
}
