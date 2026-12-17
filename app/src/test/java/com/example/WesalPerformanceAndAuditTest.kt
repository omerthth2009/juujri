package com.example

import android.content.Context
import android.content.pm.PackageManager
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.test.core.app.ApplicationProvider
import com.example.data.firestore.FirestoreProvider
import com.example.data.media.SupabaseAccessDeniedException
import com.example.data.media.SupabaseStorageConfig
import com.example.data.media.SupabaseStorageRepository
import com.example.data.model.Chat
import com.example.data.model.ChatType
import com.example.data.model.Message
import com.example.data.model.MessageReminder
import com.example.data.model.PrivateUser
import com.example.data.network.NetworkConnectivityObserver
import com.example.data.notifications.WesalNotificationHelper
import com.example.data.preferences.ThemePreferencesRepository
import com.example.data.repository.AuthRepository
import com.example.data.repository.CallRepository
import com.example.data.repository.ChatRepository
import com.example.data.webrtc.IceServerRepository
import com.example.ui.viewmodel.ChatRoomViewModel
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.system.measureTimeMillis

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WesalPerformanceAndAuditTest {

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

    @Test
    fun themePreferences_draftEditsDoNotTriggerSpuriousReminderOrSessionEmissions() = runBlocking {
        val prefs = ThemePreferencesRepository(appContext)
        try {
            prefs.setLastActiveFirestoreUid("uid_perf_test")
            prefs.addReminder(
                MessageReminder(
                    id = "rem_1",
                    chatId = "chat_1",
                    chatTitle = "اختبار",
                    messageId = "msg_1",
                    previewText = "تذكير مهم",
                    remindAtMillis = System.currentTimeMillis() + 60_000L,
                )
            )
            prefs.saveCachedAuthSession(
                user = PrivateUser(uid = "uid_perf_test", displayName = "أحمد", username = "ahmed"),
                signedInAtMillis = 1_700_000_000_000L,
                providerId = "google.com",
            )

            val reminderEmissions = AtomicInteger(0)
            val sessionEmissions = AtomicInteger(0)

            val job1 = launch { prefs.remindersFlow.collect { reminderEmissions.incrementAndGet() } }
            val job2 = launch { prefs.cachedSessionFlow.collect { sessionEmissions.incrementAndGet() } }
            delay(120L)

            val initialReminders = reminderEmissions.get()
            val initialSessions = sessionEmissions.get()

            val writeElapsedMs = measureTimeMillis {
                repeat(25) { i ->
                    prefs.saveChatDraft("chat_perf", "مسودة رسالة رقم $i")
                }
            }
            delay(150L)

            job1.cancel()
            job2.cancel()

            assertEquals(
                "Writing chat drafts must not re-emit remindersFlow or re-parse reminders JSON",
                initialReminders,
                reminderEmissions.get(),
            )
            assertEquals(
                "Writing chat drafts must not re-emit cachedSessionFlow or re-parse session JSON",
                initialSessions,
                sessionEmissions.get(),
            )
            assertTrue("25 draft updates completed in reasonable time (${writeElapsedMs}ms)", writeElapsedMs < 5_000L)
            println("BENCHMARK themePreferences_draftEdits_25x_ms=$writeElapsedMs reminderEmissions=${reminderEmissions.get()} sessionEmissions=${sessionEmissions.get()}")
        } finally {
            prefs.clearUserSessionDataOnAccountSwitch("uid_perf_test")
        }
    }

    @Test
    fun chatRoomViewModel_deduplicatesInFlightReceiptsAndRetriesOnFailure() = runBlocking {
        fun pumpMainLooper(waitMs: Long = 160L) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(waitMs, TimeUnit.MILLISECONDS)
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }

        val db = FirestoreProvider.getInstance(appContext)
        val auth = FirebaseAuth.getInstance()
        val deliveredCalls = AtomicInteger(0)
        val readCalls = AtomicInteger(0)
        var failDeliveredMode: String? = null
        var failReadWithResult = false

        val spyChatRepo = object : ChatRepository(db = db, auth = auth) {
            override suspend fun markMessagesDelivered(chatId: String, messages: List<Message>): Result<Unit> {
                deliveredCalls.incrementAndGet()
                delay(40L)
                return when (failDeliveredMode) {
                    "throw" -> {
                        failDeliveredMode = null
                        throw IllegalStateException("Transient write failure")
                    }
                    "result" -> {
                        failDeliveredMode = null
                        Result.failure(IllegalStateException("Result failure"))
                    }
                    else -> Result.success(Unit)
                }
            }

            override suspend fun markChatAsRead(
                chat: Chat,
                unreadMessages: List<Message>,
                sendReadReceipts: Boolean,
            ): Result<Unit> {
                readCalls.incrementAndGet()
                delay(40L)
                if (failReadWithResult) {
                    failReadWithResult = false
                    return Result.failure(IllegalStateException("Read receipt failed"))
                }
                return Result.success(Unit)
            }
        }
        val stubAuthRepo = object : AuthRepository(db = db, auth = auth) {
            override fun observePrivateProfile(uid: String): Flow<PrivateUser?> =
                MutableStateFlow(PrivateUser(uid = uid, displayName = "مختبر", readReceiptsEnabled = true))
        }

        val vm = ChatRoomViewModel(
            chatRepository = spyChatRepo,
            authRepository = stubAuthRepo,
            callRepository = CallRepository(db = db, auth = auth),
            chatId = "chat_dedupe",
            currentUserId = "uid_me",
            themePreferencesRepository = null,
            appContext = null,
        )

        val chat = Chat(
            id = "chat_dedupe",
            type = ChatType.DIRECT.name,
            participantIds = listOf("uid_me", "uid_peer"),
            unreadCounts = mapOf("uid_me" to 2L),
        )
        val messages = listOf(
            Message(id = "m1", chatId = "chat_dedupe", senderId = "uid_peer", text = "مرحباً"),
            Message(id = "m2", chatId = "chat_dedupe", senderId = "uid_peer", text = "كيف الحال؟"),
        )

        repeat(5) {
            vm.markMessagesDelivered(chat, messages)
            vm.markMessagesAsRead(chat, messages)
        }
        pumpMainLooper(120L)

        assertEquals("Concurrent/repeated triggers must execute only 1 delivered batch", 1, deliveredCalls.get())
        assertEquals("Concurrent/repeated triggers must execute only 1 read batch", 1, readCalls.get())

        failDeliveredMode = "throw"
        val retryMsg = listOf(
            Message(id = "m3", chatId = "chat_dedupe", senderId = "uid_peer", text = "رسالة جديدة"),
        )
        vm.markMessagesDelivered(chat, retryMsg)
        pumpMainLooper(120L)
        assertEquals(2, deliveredCalls.get())

        // Retry with Result.failure to verify Result.isFailure also rolls back submittedDeliveredIds
        failDeliveredMode = "result"
        vm.markMessagesDelivered(chat, retryMsg)
        pumpMainLooper(120L)
        assertEquals("Failed delivery IDs (thrown) must remain eligible for retry", 3, deliveredCalls.get())

        vm.markMessagesDelivered(chat, retryMsg)
        pumpMainLooper(120L)
        assertEquals("Failed delivery IDs (Result.failure) must remain eligible for retry", 4, deliveredCalls.get())

        // Verify markMessagesAsRead also rolls back submittedReadIds on Result.failure
        failReadWithResult = true
        val retryReadMsg = listOf(
            Message(id = "m4", chatId = "chat_dedupe", senderId = "uid_peer", text = "قراءة لاحقة"),
        )
        vm.markMessagesAsRead(chat, retryReadMsg)
        pumpMainLooper(120L)
        assertEquals(2, readCalls.get())

        vm.markMessagesAsRead(chat, retryReadMsg)
        pumpMainLooper(120L)
        assertEquals("Failed read IDs (Result.failure) must remain eligible for retry", 3, readCalls.get())
    }

    @Test
    fun networkConnectivityObserver_evaluatesCapabilitiesAndReturnsSharedFlow() {
        assertTrue(NetworkConnectivityObserver.evaluateCapabilities(hasInternet = true, isValidated = true))
        assertFalse(NetworkConnectivityObserver.evaluateCapabilities(hasInternet = true, isValidated = false))
        assertFalse(NetworkConnectivityObserver.evaluateCapabilities(hasInternet = false, isValidated = true))

        val flowA = NetworkConnectivityObserver.observeOnlineStatus(appContext)
        val flowB = NetworkConnectivityObserver.observeOnlineStatus(appContext)
        assertSame(flowA, flowB)
    }

    @Test
    fun boundedParallelBatch_significantlyBeatsSequentialExecution() = runBlocking {
        val items = (1..24).toList()
        val parallelElapsedMs = measureTimeMillis {
            val collected = mutableListOf<Int>()
            items.chunked(6).forEach { batch ->
                val batchRes = coroutineScope {
                    batch.map { item ->
                        async {
                            delay(25L)
                            item * 2
                        }
                    }.awaitAll()
                }
                collected.addAll(batchRes)
            }
            assertEquals(24, collected.size)
        }
        // 4 chunks * ~25ms should be well under 24 * 25ms = 600ms
        assertTrue("Bounded parallel execution took ${parallelElapsedMs}ms (expected < 350ms)", parallelElapsedMs < 350L)
        println("BENCHMARK boundedParallel24x25ms_ms=$parallelElapsedMs")
    }

    @Test
    fun supabaseStorageRepository_loopbackHttpUploadDownloadAnd401RefreshWorkEndToEnd() = runBlocking {
        val objects = ConcurrentHashMap<String, ByteArray>()
        val gateAuthAttempts = AtomicInteger(0)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val executor = Executors.newCachedThreadPool()
        server.executor = executor

        server.createContext("/functions/v1/media-gate") { ex ->
            val firebaseHdr = ex.requestHeaders.getFirst("X-Firebase-Auth").orEmpty()
            val reqBytes = ex.requestBody.readBytes()
            val attempt = gateAuthAttempts.incrementAndGet()
            if (firebaseHdr != "Bearer fresh-token-2") {
                val err = JSONObject().put("error", "Token expired (attempt=$attempt)").toString().toByteArray()
                ex.responseHeaders.add("Content-Type", "application/json")
                ex.sendResponseHeaders(401, err.size.toLong())
                ex.responseBody.use { it.write(err) }
                return@createContext
            }
            val json = JSONObject(String(reqBytes))
            val action = json.getString("action")
            val path = json.getString("storagePath")
            val bucket = SupabaseStorageRepository.resolveBucketForPath(path)
            val resp = when (action) {
                "sign-upload" -> JSONObject()
                    .put("signedUrl", "/object/upload/sign/$bucket/$path?token=up1")
                    .put("bucket", bucket)
                    .put("path", path)
                "sign-download" -> JSONObject()
                    .put("signedUrl", "/object/sign/$bucket/$path?token=dl_fresh")
                    .put("expiresInSeconds", 3600)
                else -> JSONObject().put("error", "bad action")
            }.toString().toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, resp.size.toLong())
            ex.responseBody.use { it.write(resp) }
        }

        server.createContext("/storage/v1/object/upload/sign/") { ex ->
            val pathAfter = ex.requestURI.path.substringAfter("/storage/v1/object/upload/sign/")
            val objectPath = pathAfter.substringAfter("/")
            objects[objectPath] = ex.requestBody.readBytes()
            val resp = JSONObject().put("Key", objectPath).toString().toByteArray()
            ex.sendResponseHeaders(200, resp.size.toLong())
            ex.responseBody.use { it.write(resp) }
        }

        server.createContext("/storage/v1/object/sign/") { ex ->
            val query = ex.requestURI.rawQuery.orEmpty()
            if (query.contains("stale")) {
                val err = JSONObject().put("error", "expired").toString().toByteArray()
                ex.sendResponseHeaders(403, err.size.toLong())
                ex.responseBody.use { it.write(err) }
                return@createContext
            }
            val objectPath = ex.requestURI.path.substringAfter("/storage/v1/object/sign/").substringAfter("/")
            val data = objects[objectPath] ?: ByteArray(0)
            ex.sendResponseHeaders(200, data.size.toLong())
            ex.responseBody.use { it.write(data) }
        }

        server.start()
        val tempIn = File.createTempFile("wesal_http_in_", ".bin", appContext.cacheDir)
        val tempOut = File(appContext.cacheDir, "wesal_http_out_${System.nanoTime()}.bin")
        try {
            val payload = ByteArray(16_384) { idx -> (idx % 251).toByte() }
            tempIn.writeBytes(payload)

            val port = server.address.port
            val repo = SupabaseStorageRepository(
                configProvider = {
                    SupabaseStorageConfig(
                        baseUrl = "http://127.0.0.1:$port",
                        anonKey = "sb_publishable_test_anon",
                        allowHttpForTest = true,
                    )
                },
                firebaseTokenProvider = { forceRefresh ->
                    if (forceRefresh) "fresh-token-2" else "stale-token-1"
                },
                currentUidProvider = { "uid_http_test" },
            )

            var progressCallbackCount = 0
            val uploadResult = repo.uploadFile(
                storagePath = "chats/chat_1/uid_http_test/photo.jpg",
                file = tempIn,
                contentType = "image/jpeg",
                onProgress = { _, _ -> progressCallbackCount++ },
            ).getOrThrow()

            assertTrue("Expected progress updates during HTTP PUT", progressCallbackCount > 0)
            assertEquals("chats/chat_1/uid_http_test/photo.jpg", uploadResult.storagePath)
            assertEquals(payload.size.toLong(), uploadResult.fileSizeBytes)
            // sign-upload (401 -> refresh 200) + sign-download (401 -> refresh 200) = 4 media-gate requests
            assertEquals(4, gateAuthAttempts.get())

            val downloaded = repo.downloadToFile(
                storagePath = uploadResult.storagePath,
                mediaUrl = "http://127.0.0.1:$port/storage/v1/object/sign/${uploadResult.bucket}/${uploadResult.storagePath}?token=stale",
                destFile = tempOut,
            ).getOrThrow()

            assertArrayEquals(payload, downloaded.readBytes())
            // Stale 403 signed URL refreshed via sign-download (401 -> refresh 200) = 6 total requests
            assertEquals(6, gateAuthAttempts.get())

            // Signed-out user must fail cleanly with 401 SupabaseAccessDeniedException
            val signedOutRepo = SupabaseStorageRepository(
                configProvider = {
                    SupabaseStorageConfig(
                        baseUrl = "http://127.0.0.1:$port",
                        anonKey = "sb_publishable_test_anon",
                        allowHttpForTest = true,
                    )
                },
                firebaseTokenProvider = { "fresh-token-2" },
                currentUidProvider = { null },
            )
            val signedOutRes = signedOutRepo.createSignedDownloadUrl(uploadResult.storagePath)
            assertTrue(signedOutRes.isFailure)
            assertTrue(signedOutRes.exceptionOrNull() is SupabaseAccessDeniedException)
        } finally {
            tempIn.delete()
            tempOut.delete()
            server.stop(0)
            executor.shutdownNow()
        }
    }

    @Test
    fun iceServerRepository_loopbackHttpTurnIceAnd401RefreshWorkEndToEnd() = runBlocking {
        val attempts = AtomicInteger(0)
        var capturedApiKey = ""
        var capturedAuthorization: String? = "present"
        var capturedCallId = ""

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val executor = Executors.newCachedThreadPool()
        server.executor = executor
        server.createContext("/functions/v1/turn-ice") { ex ->
            attempts.incrementAndGet()
            capturedApiKey = ex.requestHeaders.getFirst("apikey").orEmpty()
            capturedAuthorization = ex.requestHeaders.getFirst("Authorization")
            val firebaseHdr = ex.requestHeaders.getFirst("X-Firebase-Auth").orEmpty()
            capturedCallId = JSONObject(String(ex.requestBody.readBytes())).optString("callId")

            if (firebaseHdr != "Bearer fresh-firebase-token") {
                val err = JSONObject().put("error", "expired").toString().toByteArray()
                ex.responseHeaders.add("Content-Type", "application/json")
                ex.sendResponseHeaders(401, err.size.toLong())
                ex.responseBody.use { it.write(err) }
                return@createContext
            }

            val iceArray = org.json.JSONArray()
                .put(JSONObject().put("urls", org.json.JSONArray().put("stun:stun.relay.metered.ca:80")))
                .put(
                    JSONObject()
                        .put("urls", org.json.JSONArray().put("turn:global.relay.metered.ca:80").put("turns:global.relay.metered.ca:443?transport=tcp"))
                        .put("username", "ephemeral_turn_user")
                        .put("credential", "ephemeral_turn_cred")
                )
            val resp = JSONObject()
                .put("configured", true)
                .put("iceServers", iceArray)
                .toString()
                .toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, resp.size.toLong())
            ex.responseBody.use { it.write(resp) }
        }
        server.start()
        try {
            val port = server.address.port
            val repo = IceServerRepository(
                configProvider = {
                    SupabaseStorageConfig(
                        baseUrl = "http://127.0.0.1:$port",
                        anonKey = "sb_publishable_test_anon",
                        allowHttpForTest = true,
                    )
                },
                firebaseTokenProvider = { forceRefresh ->
                    if (forceRefresh) "fresh-firebase-token" else "stale-firebase-token"
                },
            )
            val result = repo.fetchIceServersForCall("call_loopback_1")
            assertEquals(2, attempts.get())
            assertEquals("sb_publishable_test_anon", capturedApiKey)
            assertEquals(null, capturedAuthorization)
            assertEquals("call_loopback_1", capturedCallId)
            assertTrue(result.fromServer)
            assertTrue(result.hasTurnRelay)
            assertTrue(result.specs.any { spec ->
                spec.username == "ephemeral_turn_user" &&
                    spec.credential == "ephemeral_turn_cred" &&
                    spec.urls.contains("turns:global.relay.metered.ca:443?transport=tcp")
            })
        } finally {
            server.stop(0)
            executor.shutdownNow()
        }
    }

    @Test
    fun wesalNotificationHelper_skipsNotifyGracefullyWithoutPostNotificationsPermission() {
        val shadowApp = Shadows.shadowOf(appContext as android.app.Application)
        shadowApp.denyPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        assertEquals(
            PackageManager.PERMISSION_DENIED,
            ContextCompat.checkSelfPermission(appContext, android.Manifest.permission.POST_NOTIFICATIONS),
        )
        assertFalse(WesalNotificationHelper.hasNotificationPermission(appContext))

        WesalNotificationHelper.showMessageNotification(
            context = appContext,
            title = "اختبار",
            body = "رسالة",
            chatId = "chat_perm_test",
        )
        WesalNotificationHelper.showIncomingCallNotification(
            context = appContext,
            callerName = "أحمد",
            isVideo = false,
            callId = "call_perm_test",
        )
        WesalNotificationHelper.showVoicePlaybackNotification(
            context = appContext,
            title = "صوتية",
            isPlaying = true,
            speedLabel = "1.0x",
            chatId = "chat_perm_test",
            messageId = "msg_1",
        )
    }
}
