package com.example

import android.content.Context
import android.content.Intent
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.example.data.firestore.FirestoreProvider
import com.example.data.firestore.OperationType
import com.example.data.firestore.handleFirestoreError
import com.example.data.media.MediaCompressor
import com.example.data.model.BackupRecord
import com.example.data.model.Chat
import com.example.data.model.ContactRecord
import com.example.data.model.DirectoryUser
import com.example.data.model.PrivateUser
import com.example.data.model.RestoredArchiveMessage
import com.example.data.model.SessionRecord
import com.example.data.model.StatusItem
import com.example.data.notifications.CallNotificationActionReceiver
import com.example.data.notifications.WesalNotificationHelper
import com.example.data.preferences.ThemePreferencesRepository
import com.example.data.repository.AuthRepository
import com.example.data.repository.ChatRepository
import com.example.data.repository.StatusRepository
import com.example.ui.viewmodel.SettingsViewModel
import com.example.ui.viewmodel.StatusViewModel
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WesalMasterHardeningRegressionTest {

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

    private fun pumpMainLooper(waitMs: Long = 100L) {
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(waitMs, TimeUnit.MILLISECONDS)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun firestoreErrorHandler_redactsEmailPiiAndPreservesNonPiiContext() {
        val ex = FirebaseFirestoreException(
            "Permission denied on document",
            FirebaseFirestoreException.Code.PERMISSION_DENIED,
        )
        val rawJson = handleFirestoreError(ex, OperationType.GET, "users/u123")
        val parsed = JSONObject(rawJson)

        assertEquals("get", parsed.getString("operationType"))
        assertEquals("users/u123", parsed.getString("path"))
        assertTrue(parsed.has("authInfo"))

        val authInfo = parsed.getJSONObject("authInfo")
        assertFalse("authInfo must not include raw email field", authInfo.has("email"))
        assertTrue(authInfo.has("providerInfo"))
        val providerArray = authInfo.getJSONArray("providerInfo")
        for (i in 0 until providerArray.length()) {
            assertFalse(
                "providerInfo entries must not leak email PII",
                providerArray.getJSONObject(i).has("email"),
            )
        }
    }

    @Test
    fun mainActivity_sanitizesLaunchIdsAndValidatesQrUsernames() {
        // Valid launch IDs
        assertEquals("chat_abc-123", MainActivity.sanitizeLaunchId("  chat_abc-123  "))
        assertEquals("call_01", MainActivity.sanitizeLaunchId("call_01"))

        // Malformed / unsafe launch IDs rejected
        assertEquals("", MainActivity.sanitizeLaunchId(null))
        assertEquals("", MainActivity.sanitizeLaunchId("   "))
        assertEquals("", MainActivity.sanitizeLaunchId("../users/secret"))
        assertEquals("", MainActivity.sanitizeLaunchId("chat id with spaces"))
        assertEquals("", MainActivity.sanitizeLaunchId("a".repeat(129)))

        // Valid QR deep link normalized
        assertEquals(
            "wesal_user",
            MainActivity.extractValidQrUsername("wesal://u/Wesal_User?ref=qr_share#top"),
        )

        // Reserved, malformed, or wrong-scheme QR URIs rejected
        assertEquals("", MainActivity.extractValidQrUsername(null))
        assertEquals("", MainActivity.extractValidQrUsername("https://example.com/u/wesal_user"))
        assertEquals("", MainActivity.extractValidQrUsername("wesal://u/admin"))
        assertEquals("", MainActivity.extractValidQrUsername("wesal://u/a<script>"))
        assertEquals("", MainActivity.extractValidQrUsername("wesal://u/ab"))
    }

    @Test
    fun callNotificationReceiver_sanitizesCallIdAndHandlesMalformedDeclineSafely() {
        assertEquals("call_99-AB", CallNotificationActionReceiver.sanitizeCallId(" call_99-AB "))
        assertEquals("", CallNotificationActionReceiver.sanitizeCallId(null))
        assertEquals("", CallNotificationActionReceiver.sanitizeCallId(""))
        assertEquals("", CallNotificationActionReceiver.sanitizeCallId("../calls/x"))
        assertEquals("", CallNotificationActionReceiver.sanitizeCallId("c".repeat(129)))

        val receiver = CallNotificationActionReceiver()

        // Blank callId exits cleanly
        receiver.onReceive(
            appContext,
            Intent(WesalNotificationHelper.ACTION_DECLINE_CALL).apply {
                putExtra(WesalNotificationHelper.EXTRA_CALL_ID, "   ")
            },
        )

        // Malformed callId exits cleanly
        receiver.onReceive(
            appContext,
            Intent(WesalNotificationHelper.ACTION_DECLINE_CALL).apply {
                putExtra(WesalNotificationHelper.EXTRA_CALL_ID, "../../bad_id")
            },
        )

        // Valid callId with signed-out FirebaseAuth cancels notification without crashing
        FirebaseAuth.getInstance().signOut()
        receiver.onReceive(
            appContext,
            Intent(WesalNotificationHelper.ACTION_DECLINE_CALL).apply {
                putExtra(WesalNotificationHelper.EXTRA_CALL_ID, "call_valid_123")
            },
        )
    }

    @Test
    fun mediaCompressor_calculateInSampleSize_returnsPowerOfTwoAndGuardsInvalidBounds() {
        assertEquals(1, MediaCompressor.calculateInSampleSize(0, 0, 1000))
        assertEquals(1, MediaCompressor.calculateInSampleSize(-400, 300, 1000))
        assertEquals(1, MediaCompressor.calculateInSampleSize(800, 600, 0))
        assertEquals(1, MediaCompressor.calculateInSampleSize(800, 600, 1000))
        assertEquals(2, MediaCompressor.calculateInSampleSize(4000, 3000, 1000))
        assertEquals(4, MediaCompressor.calculateInSampleSize(8000, 6000, 1000))
    }

    @Test
    fun settingsViewModel_lazilyDefersSecondaryObserversUntilExplicitlyRequested() = runBlocking {
        val db = FirestoreProvider.getInstance(appContext)
        val auth = FirebaseAuth.getInstance()
        val prefs = ThemePreferencesRepository(appContext)

        val backupObsCalls = AtomicInteger(0)
        val sessionObsCalls = AtomicInteger(0)
        val archiveObsCalls = AtomicInteger(0)
        val restoredObsCalls = AtomicInteger(0)

        val spyAuthRepo = object : AuthRepository(db = db, auth = auth) {
            override fun observePrivateProfile(uid: String): Flow<PrivateUser?> =
                MutableStateFlow(PrivateUser(uid = uid, displayName = "مستخدم"))

            override fun observeBackups(uid: String): Flow<List<BackupRecord>> {
                backupObsCalls.incrementAndGet()
                return flowOf(emptyList())
            }

            override fun observeSessions(uid: String): Flow<List<SessionRecord>> {
                sessionObsCalls.incrementAndGet()
                return flowOf(emptyList())
            }

            override fun observeRestoredMessages(uid: String): Flow<List<RestoredArchiveMessage>> {
                restoredObsCalls.incrementAndGet()
                return flowOf(emptyList())
            }

            override suspend fun registerDeviceSession(sessionId: String): Result<Unit> =
                Result.success(Unit)
        }

        val spyChatRepo = object : ChatRepository(db = db, auth = auth) {
            override fun observeDirectoryUsersByIdsList(
                uidsFlow: Flow<Set<String>>,
                currentUid: String,
            ): Flow<List<DirectoryUser>> = flowOf(emptyList())

            override fun observeUserChats(uid: String): Flow<List<Chat>> = flowOf(emptyList())
        }

        val spyStatusRepo = object : StatusRepository(db = db, auth = auth) {
            override fun observeMyStoryArchive(uid: String): Flow<List<StatusItem>> {
                archiveObsCalls.incrementAndGet()
                return flowOf(emptyList())
            }
        }

        val vm = SettingsViewModel(
            authRepository = spyAuthRepo,
            chatRepository = spyChatRepo,
            statusRepository = spyStatusRepo,
            themePreferencesRepository = prefs,
            currentUserId = "uid_settings_lazy",
            appContext = null,
        )

        val jobs = listOf(
            launch { vm.backupsState.collect {} },
            launch { vm.sessionsState.collect {} },
            launch { vm.userStories.collect {} },
            launch { vm.restoredMessagesCount.collect {} },
        )
        kotlinx.coroutines.yield()
        pumpMainLooper()
        kotlinx.coroutines.delay(50L)
        pumpMainLooper()

        assertEquals(0, backupObsCalls.get())
        assertEquals(0, sessionObsCalls.get())
        assertEquals(0, archiveObsCalls.get())
        assertEquals(0, restoredObsCalls.get())

        vm.ensureBackupsLoaded()
        kotlinx.coroutines.yield()
        pumpMainLooper()
        kotlinx.coroutines.delay(50L)
        pumpMainLooper()
        assertEquals(1, backupObsCalls.get())
        assertEquals(0, sessionObsCalls.get())

        vm.ensureSessionsLoaded()
        vm.ensureStoryArchiveLoaded()
        vm.ensureRestoredMessagesCountLoaded()
        kotlinx.coroutines.yield()
        pumpMainLooper()
        kotlinx.coroutines.delay(50L)
        pumpMainLooper()

        assertEquals(1, sessionObsCalls.get())
        assertEquals(1, archiveObsCalls.get())
        assertEquals(1, restoredObsCalls.get())

        jobs.forEach { it.cancel() }
    }

    @Test
    fun statusViewModel_gatesAudienceSyncBehindOwnActiveStoriesAndDeduplicatesPermutations() = runBlocking {
        val db = FirestoreProvider.getInstance(appContext)
        val auth = FirebaseAuth.getInstance()

        val profileFlow = MutableStateFlow<PrivateUser?>(
            PrivateUser(
                uid = "uid_me",
                displayName = "أنا",
                savedContactIds = listOf("peer_b", "peer_a"),
                blockedUserIds = listOf("blk_2", "blk_1"),
            )
        )
        val contactsFlow = MutableStateFlow(
            listOf(ContactRecord(uid = "peer_c"), ContactRecord(uid = "peer_a"))
        )
        val statusesFlow = MutableStateFlow(
            listOf(
                // Peer story only — must not trigger audience sync for current user
                StatusItem(id = "st_peer", authorId = "peer_a", active = true, archived = false)
            )
        )
        val syncCalls = AtomicInteger(0)
        val syncedPayloads = mutableListOf<Pair<Set<String>, Set<String>>>()

        val spyStatusRepo = object : StatusRepository(db = db, auth = auth) {
            override fun observeActiveStatuses(uid: String): Flow<List<StatusItem>> = statusesFlow

            override fun observeMyStoryArchive(uid: String): Flow<List<StatusItem>> = flowOf(emptyList())

            override suspend fun syncActiveStoriesAudience(
                contactIds: Set<String>,
                blockedIds: Set<String>,
            ) {
                syncCalls.incrementAndGet()
                syncedPayloads += (contactIds to blockedIds)
            }
        }

        val spyAuthRepo = object : AuthRepository(db = db, auth = auth) {
            override fun observePrivateProfile(uid: String): Flow<PrivateUser?> = profileFlow
            override fun observeContacts(uid: String): Flow<List<ContactRecord>> = contactsFlow
        }

        val spyChatRepo = object : ChatRepository(db = db, auth = auth) {
            override fun observeDirectoryUsersByIdsList(
                uidsFlow: Flow<Set<String>>,
                currentUid: String,
            ): Flow<List<DirectoryUser>> = flowOf(emptyList())

            override fun observeDirectoryUsersByIds(
                uidsFlow: Flow<Set<String>>,
                currentUid: String,
            ): Flow<Map<String, DirectoryUser>> = flowOf(emptyMap())
        }

        val vm = StatusViewModel(
            statusRepository = spyStatusRepo,
            authRepository = spyAuthRepo,
            chatRepository = spyChatRepo,
            currentUserId = "uid_me",
        )

        val collectJob = launch { vm.statusesState.collect {} }
        pumpMainLooper()

        // 0 own active stories -> 0 sync calls
        assertEquals(0, syncCalls.get())

        // Publish user's own active story -> triggers 1 sync
        statusesFlow.value = statusesFlow.value + StatusItem(
            id = "st_mine",
            authorId = "uid_me",
            active = true,
            archived = false,
        )
        pumpMainLooper()
        assertEquals(1, syncCalls.get())
        assertEquals(setOf("peer_a", "peer_b", "peer_c"), syncedPayloads.last().first)
        assertEquals(setOf("blk_1", "blk_2"), syncedPayloads.last().second)

        // Permuting same contact & blocked UIDs must NOT re-trigger syncActiveStoriesAudience
        profileFlow.value = profileFlow.value?.copy(
            savedContactIds = listOf("peer_a", "peer_b"),
            blockedUserIds = listOf("blk_1", "blk_2"),
        )
        contactsFlow.value = listOf(ContactRecord(uid = "peer_a"), ContactRecord(uid = "peer_c"))
        pumpMainLooper()
        assertEquals(1, syncCalls.get())

        // Adding a genuinely new contact DOES trigger a second sync
        contactsFlow.value = listOf(
            ContactRecord(uid = "peer_a"),
            ContactRecord(uid = "peer_c"),
            ContactRecord(uid = "peer_d"),
        )
        pumpMainLooper()
        assertEquals(2, syncCalls.get())
        assertTrue("peer_d" in syncedPayloads.last().first)

        collectJob.cancel()
    }
}
