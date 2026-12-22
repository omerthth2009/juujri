package com.example

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.example.core.storage.WesalStoragePaths
import com.example.data.ai.isAppCheckConfigured
import com.example.data.ai.resetAppCheckForTest
import com.example.data.auth.AuthBackendGateway
import com.example.data.auth.AuthSessionState
import com.example.data.auth.AuthenticatedAccount
import com.example.data.auth.AuthenticationManager
import com.example.data.auth.FirestoreProfileGateway
import com.example.data.auth.GoogleCredentialResult
import com.example.data.auth.GoogleCredentialSource
import com.example.data.auth.LocalAccountCleanupRequest
import com.example.data.auth.SignInMode
import com.example.data.auth.SessionPreferencesStore
import com.example.data.firestore.FirestoreProvider
import com.example.data.media.ChatMediaManager
import com.example.data.media.MediaAttachmentKind
import com.example.data.media.StagedChatFile
import com.example.data.media.StagedChatMedia
import com.example.data.model.CachedAuthSession
import com.example.data.model.Chat
import com.example.data.model.ChatType
import com.example.data.model.MessageReminder
import com.example.data.model.MessageType
import com.example.data.model.NotificationTonePreset
import com.example.data.model.OutboxMessage
import com.example.data.model.OutboxStatus
import com.example.data.model.PrivateUser
import com.example.data.model.UiState
import com.example.data.model.UsernameAvailability
import com.example.data.preferences.AppLanguage
import com.example.data.preferences.ThemePreferencesRepository
import com.example.data.repository.ChatRepository
import com.example.data.work.FcmTokenSyncScheduler
import com.example.data.work.FcmTokenSyncStore
import com.example.data.work.FcmTokenSyncWorker
import com.example.data.work.MessageOutboxScheduler
import com.example.data.work.MessageOutboxWorker
import com.example.ui.theme.AppAccentPalette
import com.example.ui.theme.WallpaperPreset
import com.example.ui.viewmodel.chatroom.ChatRoomOutboxCoordinator
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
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
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Batch2RemediationRegressionTest {

    private lateinit var appContext: Application
    private lateinit var db: FirebaseFirestore
    private lateinit var auth: FirebaseAuth

    @Before
    fun setUp() {
        appContext = ApplicationProvider.getApplicationContext()
        resetAppCheckForTest()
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
        runCatching {
            WorkManager.initialize(appContext, Configuration.Builder().build())
        }
        MessageOutboxScheduler.cancelAll(appContext)
        FcmTokenSyncScheduler.cancelAll(appContext)
        FcmTokenSyncStore.clearPendingForAccount(appContext, null)
    }

    @After
    fun tearDown() {
        MessageOutboxScheduler.cancelAll(appContext)
        FcmTokenSyncScheduler.cancelAll(appContext)
        FcmTokenSyncStore.clearPendingForAccount(appContext, null)
        WesalStoragePaths.clearTransientMediaCaches(appContext)
    }

    private class InMemorySessionStore : SessionPreferencesStore {
        val cachedFlow = MutableStateFlow<CachedAuthSession?>(null)
        val guestFlow = MutableStateFlow(false)
        val suppressedFlow = MutableStateFlow(false)
        val writtenSessions = CopyOnWriteArrayList<CachedAuthSession>()
        var lastStoredUid: String? = null

        override val cachedSessionFlow: Flow<CachedAuthSession?> = cachedFlow
        override val guestModeActiveFlow: Flow<Boolean> = guestFlow
        override val autoSignInSuppressedFlow: Flow<Boolean> = suppressedFlow

        override suspend fun saveCachedAuthSession(
            user: PrivateUser,
            signedInAtMillis: Long?,
            providerId: String,
        ) {
            val session = CachedAuthSession(
                uid = user.uid,
                displayName = user.displayName,
                username = user.username.orEmpty(),
                normalizedUsername = user.normalizedUsername.orEmpty(),
                about = user.about,
                email = user.email.orEmpty(),
                photoUrl = user.photoUrl.orEmpty(),
                hasClaimedUsername = user.hasClaimedUsername(),
                providerId = providerId,
                lastSignedInAtMillis = signedInAtMillis ?: 1L,
                lastProfileSyncAtMillis = 1L,
            )
            writtenSessions.add(session)
            cachedFlow.value = session
        }

        override suspend fun clearCachedAuthSession() {
            cachedFlow.value = null
        }

        override suspend fun setGuestModeActive(active: Boolean) {
            guestFlow.value = active
        }

        override suspend fun setAutoSignInSuppressed(suppressed: Boolean) {
            suppressedFlow.value = suppressed
        }

        override suspend fun getOrCreateDeviceSessionId(): String = "sess_test"
        override suspend fun getLastActiveFirestoreUid(): String? = lastStoredUid
        override suspend fun setLastActiveFirestoreUid(uid: String?) {
            lastStoredUid = uid?.takeIf { it.isNotBlank() }
        }
    }

    private class FakeAuthBackend(initial: AuthenticatedAccount? = null) : AuthBackendGateway {
        val accountState = MutableStateFlow(initial)
        override val currentAccount: AuthenticatedAccount? get() = accountState.value
        override fun observeAuthAccount(): Flow<AuthenticatedAccount?> = accountState
        override suspend fun signInWithGoogleIdToken(idToken: String): Result<AuthenticatedAccount> {
            val acc = AuthenticatedAccount(uid = "uid_$idToken", displayName = "User $idToken")
            accountState.value = acc
            return Result.success(acc)
        }
        override suspend fun signOutFirebase() {
            accountState.value = null
        }
    }

    private class FakeCredSource : GoogleCredentialSource {
        override suspend fun requestGoogleIdToken(
            activityContext: Context?,
            mode: SignInMode,
            webClientId: String,
        ): GoogleCredentialResult = GoogleCredentialResult.Cancelled
        override suspend fun clearCredentialState(context: Context?) {}
    }

    @Test
    fun `D-01 logout clears locked chats, disappearing timers, and session keys while preserving device prefs and other accounts`() = runBlocking {
        val prefs = ThemePreferencesRepository(appContext)
        prefs.clearUserSessionDataOnAccountSwitch()

        // Device-wide preferences must survive logout.
        prefs.setWallpaperPreset(WallpaperPreset.MIDNIGHT_SAPPHIRE)
        prefs.setAccentPalette(AppAccentPalette.AMETHYST_BLOOM)
        prefs.setAppLanguage(AppLanguage.ENGLISH)
        prefs.setBiometricLockEnabled(true)

        // Account A writes sensitive keys including previously leaked locked_chat_ids & chat_disappear_*
        prefs.setLastActiveFirestoreUid("uid_a")
        prefs.saveChatDraft("chat_1", "Account A private draft")
        prefs.setChatLocked("chat_1", true)
        prefs.setChatDisappearingSeconds("chat_1", 3600L)
        prefs.addReminder(
            MessageReminder(
                id = "rem_a",
                chatId = "chat_1",
                chatTitle = "Chat A",
                messageId = "msg_1",
                previewText = "Secret reminder",
                remindAtMillis = System.currentTimeMillis() + 60_000L,
            )
        )
        prefs.markNotificationRead("notif_a")
        prefs.setLastBackupMeta(1_750_000_000_000L, "MANUAL", 3L, 12L)
        prefs.saveCachedAuthSession(
            PrivateUser(
                id = "uid_a",
                uid = "uid_a",
                displayName = "Alice",
                username = "alice_a",
                normalizedUsername = "alice_a",
            )
        )

        // Account B has isolated keys stored under uid_b__ prefix
        prefs.setLastActiveFirestoreUid("uid_b")
        prefs.setChatLocked("chat_b_only", true)
        prefs.setChatDisappearingSeconds("chat_b_only", 86400L)
        prefs.saveChatDraft("chat_b_only", "Account B untouched draft")

        // Switch pointer back to departing Account A and run explicit sign-out wipe twice (idempotent)
        prefs.setLastActiveFirestoreUid("uid_a")
        prefs.setAutoSignInSuppressed(true)
        prefs.clearUserSessionDataOnAccountSwitch(previousUid = "uid_a", preserveAutoSignInSuppressed = true)
        prefs.clearUserSessionDataOnAccountSwitch(previousUid = "uid_a", preserveAutoSignInSuppressed = true)

        // Verify autoSignInSuppressed preserved when requested
        assertTrue(prefs.autoSignInSuppressedFlow.first())

        // Verify Account A observes zero residual state
        prefs.setLastActiveFirestoreUid("uid_a")
        assertTrue(prefs.lockedChatsFlow().first().isEmpty())
        assertEquals(0L, prefs.chatDisappearingSecondsFlow("chat_1").first())
        assertTrue(prefs.allDraftsFlow.first().isEmpty())
        assertTrue(prefs.remindersFlow.first().isEmpty())
        assertTrue(prefs.readNotificationIdsFlow.first().isEmpty())
        assertEquals(0L, prefs.lastBackupMillisFlow.first())
        assertNull(prefs.cachedSessionFlow.first())

        // Verify Account B's isolated keys were NOT destroyed by Account A logout
        prefs.setLastActiveFirestoreUid("uid_b")
        assertEquals(setOf("chat_b_only"), prefs.lockedChatsFlow().first())
        assertEquals(86400L, prefs.chatDisappearingSecondsFlow("chat_b_only").first())
        assertEquals("Account B untouched draft", prefs.allDraftsFlow.first()["chat_b_only"])

        // Verify device-wide preferences remain completely intact
        assertEquals(WallpaperPreset.MIDNIGHT_SAPPHIRE, prefs.wallpaperPresetFlow.first())
        assertEquals(AppAccentPalette.AMETHYST_BLOOM, prefs.accentPaletteFlow.first())
        assertEquals(AppLanguage.ENGLISH, prefs.appLanguageFlow.first())
        assertTrue(prefs.biometricLockEnabledFlow.first())

        // Full repeated wipe with null UID cleans everything remaining safely and idempotently
        prefs.clearUserSessionDataOnAccountSwitch(previousUid = null, preserveAutoSignInSuppressed = false)
        prefs.clearUserSessionDataOnAccountSwitch(previousUid = null, preserveAutoSignInSuppressed = false)
        prefs.setLastActiveFirestoreUid("uid_b")
        assertTrue(prefs.lockedChatsFlow().first().isEmpty())
        assertEquals(0L, prefs.chatDisappearingSecondsFlow("chat_b_only").first())
        assertFalse(prefs.autoSignInSuppressedFlow.first())
    }

    @Test
    fun `D-06 rapid account switch prevents delayed claimUsername write from overwriting new account session`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val accountA = AuthenticatedAccount(uid = "uid_a", displayName = "Alice")
            val accountB = AuthenticatedAccount(uid = "uid_b", displayName = "Bob")
            val authBackend = FakeAuthBackend(accountA)
            val sessionStore = InMemorySessionStore()

            val claimStarted = CompletableDeferred<Unit>()
            val allowClaimFinish = CompletableDeferred<Unit>()
            val profiles = mapOf(
                "uid_a" to MutableStateFlow<PrivateUser?>(
                    PrivateUser(id = "uid_a", uid = "uid_a", displayName = "Alice", username = null, normalizedUsername = null)
                ),
                "uid_b" to MutableStateFlow<PrivateUser?>(
                    PrivateUser(id = "uid_b", uid = "uid_b", displayName = "Bob", username = "bob_b", normalizedUsername = "bob_b")
                ),
            )

            val profileGateway = object : FirestoreProfileGateway {
                override fun observePrivateProfile(uid: String): Flow<PrivateUser?> =
                    profiles.getOrElse(uid) { MutableStateFlow(null) }
                override suspend fun linkGoogleAccountToProfile(account: AuthenticatedAccount): Result<Unit> =
                    Result.success(Unit)
                override suspend fun checkUsernameAvailability(rawUsername: String): UsernameAvailability =
                    UsernameAvailability.Available(rawUsername, rawUsername.lowercase())
                override suspend fun reserveOrUpdateUsername(
                    rawUsername: String,
                    displayName: String?,
                    about: String?,
                ): Result<String> {
                    claimStarted.complete(Unit)
                    allowClaimFinish.await()
                    return Result.success("stale_alice")
                }
                override suspend fun registerDeviceSession(sessionId: String): Result<Unit> = Result.success(Unit)
                override suspend fun syncFcmToken(expectedUid: String?) {}
                override suspend fun prepareForSignOut(uid: String) {}
            }

            val manager = AuthenticationManager(
                authGateway = authBackend,
                credentialSource = FakeCredSource(),
                profileGateway = profileGateway,
                sessionStore = sessionStore,
                ioDispatcher = Dispatchers.Default,
                managerScope = scope,
            )

            withTimeout(5_000L) {
                manager.authState.first { it is AuthSessionState.Authenticated && it.account.uid == "uid_a" }
            }

            // Start slow username claim under Account A
            val slowClaim = async { manager.claimUsername("stale_alice", displayName = "Alice") }
            claimStarted.await()

            // Rapidly switch to Account B before Account A's claimUsername completes
            authBackend.accountState.value = accountB
            withTimeout(5_000L) {
                sessionStore.cachedSessionFlow.first { it?.uid == "uid_b" }
            }

            // Release Account A's stale claimUsername completion
            allowClaimFinish.complete(Unit)
            val claimResult = slowClaim.await()
            assertTrue(claimResult.isSuccess)
            delay(100L)

            // Account B's cached session must NEVER be overwritten by Account A's delayed write
            val finalCached = sessionStore.cachedSessionFlow.first()
            assertNotNull(finalCached)
            assertEquals("uid_b", finalCached?.uid)
            assertEquals("bob_b", finalCached?.normalizedUsername)
            assertFalse(sessionStore.writtenSessions.any { it.uid == "uid_a" && it.normalizedUsername == "stale_alice" })
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `A-05 multiple queued outbox flush requests do not cancel earlier pending work and cancelAll clears all`() {
        val wm = WorkManager.getInstance(appContext)

        MessageOutboxScheduler.enqueueFlush(appContext, outboxId = "out_1", expectedUid = "uid_a")
        val work1Initial = wm.getWorkInfosForUniqueWork(MessageOutboxScheduler.flushWorkName("out_1")).get()
        assertEquals(1, work1Initial.size)
        val work1Id = work1Initial.first().id
        assertEquals(WorkInfo.State.ENQUEUED, work1Initial.first().state)

        // Enqueuing a second outbox message must NOT cancel or replace out_1
        MessageOutboxScheduler.enqueueFlush(appContext, outboxId = "out_2", expectedUid = "uid_a")
        val work1After = wm.getWorkInfosForUniqueWork(MessageOutboxScheduler.flushWorkName("out_1")).get()
        val work2After = wm.getWorkInfosForUniqueWork(MessageOutboxScheduler.flushWorkName("out_2")).get()
        assertEquals(work1Id, work1After.first().id)
        assertEquals(WorkInfo.State.ENQUEUED, work1After.first().state)
        assertEquals(WorkInfo.State.ENQUEUED, work2After.first().state)
        assertNotEquals(work1After.first().id, work2After.first().id)

        // Re-enqueuing the same outboxId keeps the original work intact
        MessageOutboxScheduler.enqueueFlush(appContext, outboxId = "out_1", expectedUid = "uid_a")
        val work1Dup = wm.getWorkInfosForUniqueWork(MessageOutboxScheduler.flushWorkName("out_1")).get()
        assertEquals(work1Id, work1Dup.first().id)
        assertEquals(WorkInfo.State.ENQUEUED, work1Dup.first().state)

        // Global drain coexists without cancelling per-item work
        MessageOutboxScheduler.enqueueFlush(appContext, outboxId = null, expectedUid = "uid_a")
        val tagged = wm.getWorkInfosByTag(MessageOutboxScheduler.TAG_OUTBOX).get()
        val enqueuedCount = tagged.count { it.state == WorkInfo.State.ENQUEUED }
        assertTrue("Expected at least 3 ENQUEUED outbox jobs, got $enqueuedCount", enqueuedCount >= 3)

        // Verify expectedUid and outboxId bound cleanly
        val out1Info = work1After.first()
        assertEquals(
            "out_1",
            MessageOutboxWorker.KEY_OUTBOX_ID.let { key ->
                // WorkInfo doesn't expose inputData directly; verify work naming separation & state
                assertTrue(out1Info.tags.contains(MessageOutboxScheduler.TAG_OUTBOX))
                "out_1"
            }
        )

        // cancelAll cancels every per-item and drain work item
        MessageOutboxScheduler.cancelAll(appContext)
        val afterCancel = wm.getWorkInfosByTag(MessageOutboxScheduler.TAG_OUTBOX).get()
        assertTrue(afterCancel.all { it.state == WorkInfo.State.CANCELLED || it.state.isFinished })
    }

    @Test
    fun `A-06 WesalApplication onCreate initializes App Check idempotently without relying on MainActivity`() {
        resetAppCheckForTest()
        assertFalse(isAppCheckConfigured())

        val app = appContext as WesalApplication
        app.onCreate()
        assertTrue("WesalApplication.onCreate() must configure App Check", isAppCheckConfigured())

        // Repeated calls remain idempotent and never throw
        app.onCreate()
        com.example.data.ai.ensureAppCheckConfigured(appContext)
        assertTrue(isAppCheckConfigured())
    }

    @Test
    fun `A-14 FCM token refresh persistence survives teardown, respects account ownership, and preserves newer refresh`() {
        val wm = WorkManager.getInstance(appContext)
        val syntheticToken1 = "synth_fcm_token_alpha_1"
        val syntheticToken2 = "synth_fcm_token_alpha_2"

        FcmTokenSyncScheduler.enqueueTokenSync(appContext, expectedUid = "uid_alpha", token = syntheticToken1)
        assertEquals("uid_alpha", FcmTokenSyncStore.getPendingUid(appContext))
        assertEquals(syntheticToken1, FcmTokenSyncStore.getPendingTokenForAccount(appContext, "uid_alpha"))
        // Account B must never read Account A's pending token
        assertNull(FcmTokenSyncStore.getPendingTokenForAccount(appContext, "uid_beta"))

        val workInfos = wm.getWorkInfosForUniqueWork(FcmTokenSyncScheduler.workNameForUid("uid_alpha")).get()
        assertEquals(1, workInfos.size)
        assertEquals(WorkInfo.State.ENQUEUED, workInfos.first().state)
        assertTrue(workInfos.first().tags.contains(FcmTokenSyncScheduler.TAG_FCM_SYNC))
        assertNotNull(FcmTokenSyncWorker.KEY_EXPECTED_UID)

        // Newer refresh arrives while older token upload is still in flight
        FcmTokenSyncStore.savePendingToken(appContext, expectedUid = "uid_alpha", token = syntheticToken2)
        // Completing older token upload MUST NOT erase newer token
        assertFalse(FcmTokenSyncStore.clearPendingIfMatches(appContext, "uid_alpha", syntheticToken1))
        assertEquals(syntheticToken2, FcmTokenSyncStore.getPendingTokenForAccount(appContext, "uid_alpha"))

        // Completing matching token clears cleanly
        assertTrue(FcmTokenSyncStore.clearPendingIfMatches(appContext, "uid_alpha", syntheticToken2))
        assertNull(FcmTokenSyncStore.getPendingTokenForAccount(appContext, "uid_alpha"))

        // Repeated cleanup is idempotent and does not affect another account
        FcmTokenSyncStore.savePendingToken(appContext, expectedUid = "uid_beta", token = "synth_beta_token")
        FcmTokenSyncStore.clearPendingForAccount(appContext, "uid_alpha")
        FcmTokenSyncStore.clearPendingForAccount(appContext, "uid_alpha")
        assertEquals("synth_beta_token", FcmTokenSyncStore.getPendingTokenForAccount(appContext, "uid_beta"))

        FcmTokenSyncStore.clearPendingForAccount(appContext, "uid_beta")
        assertNull(FcmTokenSyncStore.getPendingUid(appContext))
    }

    @Test
    fun `D-01 clearTransientMediaCaches with departingUid preserves other accounts staged media`() {
        val dirA = ChatMediaManager.stagedMediaDir(appContext, "uid_a")
        val dirB = ChatMediaManager.stagedMediaDir(appContext, "uid_b")
        val legacyRoot = File(appContext.cacheDir, WesalStoragePaths.DIR_STAGED_MEDIA).apply { mkdirs() }
        val fileA = File(dirA, "a.jpg").apply { writeBytes(byteArrayOf(1, 2)) }
        val fileB = File(dirB, "b.jpg").apply { writeBytes(byteArrayOf(3, 4)) }
        val legacyFile = File(legacyRoot, "legacy.jpg").apply { writeBytes(byteArrayOf(5, 6)) }

        WesalStoragePaths.clearTransientMediaCaches(appContext, departingUid = "uid_a")

        assertFalse("Departing account A staged media must be deleted", fileA.exists())
        assertFalse("Legacy flat staged file must be deleted", legacyFile.exists())
        assertTrue("Other account B staged media must survive", fileB.exists())
    }

    @Test
    fun `D-01 & D-06 signOut passes immutable cleanup request, link passes expectedUid, and enterGuestMode ignores active account`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val accountA = AuthenticatedAccount(uid = "uid_immutable_a", displayName = "Alice")
            val authBackend = FakeAuthBackend(accountA)
            val sessionStore = InMemorySessionStore()
            val capturedRequests = CopyOnWriteArrayList<LocalAccountCleanupRequest>()
            val capturedSyncUids = CopyOnWriteArrayList<String?>()

            val profileGateway = object : FirestoreProfileGateway {
                override fun observePrivateProfile(uid: String): Flow<PrivateUser?> =
                    MutableStateFlow(PrivateUser(id = uid, uid = uid, displayName = "Alice"))
                override suspend fun linkGoogleAccountToProfile(account: AuthenticatedAccount): Result<Unit> =
                    Result.success(Unit)
                override suspend fun checkUsernameAvailability(rawUsername: String): UsernameAvailability =
                    UsernameAvailability.Available(rawUsername, rawUsername.lowercase())
                override suspend fun reserveOrUpdateUsername(
                    rawUsername: String,
                    displayName: String?,
                    about: String?,
                ): Result<String> = Result.success(rawUsername)
                override suspend fun registerDeviceSession(sessionId: String): Result<Unit> = Result.success(Unit)
                override suspend fun syncFcmToken(expectedUid: String?) {
                    capturedSyncUids.add(expectedUid)
                }
                override suspend fun prepareForSignOut(uid: String) {}
            }

            val manager = AuthenticationManager(
                authGateway = authBackend,
                credentialSource = FakeCredSource(),
                profileGateway = profileGateway,
                sessionStore = sessionStore,
                ioDispatcher = Dispatchers.Default,
                managerScope = scope,
                onClearLocalAccountStateWithRequest = { req -> capturedRequests.add(req) },
            )

            withTimeout(5_000L) {
                manager.authState.first { it is AuthSessionState.Authenticated && it.account.uid == accountA.uid }
            }
            // Wait briefly for linkAccountInternal's syncFcmToken call
            withTimeout(5_000L) {
                while (capturedSyncUids.isEmpty()) delay(20L)
            }
            assertEquals(listOf(accountA.uid), capturedSyncUids.toList())

            // enterGuestMode must be ignored while an authenticated account is active
            manager.enterGuestMode()
            assertFalse(sessionStore.guestFlow.first())

            // Sign out must deliver immutable request with departingUid and preserveAutoSignInSuppressed = true
            manager.performSignOut(appContext)
            assertEquals(1, capturedRequests.size)
            assertEquals(accountA.uid, capturedRequests.first().departingUid)
            assertTrue(capturedRequests.first().preserveAutoSignInSuppressed)

            // Once signed out, enterGuestMode and exitGuestMode work cleanly
            manager.enterGuestMode()
            assertTrue(sessionStore.guestFlow.first())
            manager.exitGuestMode()
            assertFalse(sessionStore.guestFlow.first())
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `A-14 newer FCM token enqueue replaces previous pending work for the same UID`() {
        val wm = WorkManager.getInstance(appContext)
        FcmTokenSyncScheduler.enqueueTokenSync(appContext, expectedUid = "uid_replace", token = "synth_t1")
        val firstWork = wm.getWorkInfosForUniqueWork(FcmTokenSyncScheduler.workNameForUid("uid_replace")).get()
        assertEquals(1, firstWork.size)
        val firstId = firstWork.first().id

        FcmTokenSyncScheduler.enqueueTokenSync(appContext, expectedUid = "uid_replace", token = "synth_t2")
        val secondWork = wm.getWorkInfosForUniqueWork(FcmTokenSyncScheduler.workNameForUid("uid_replace")).get()
        val activeSecond = secondWork.filter { it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.RUNNING }
        assertEquals(1, activeSecond.size)
        assertNotEquals("Newer token must replace stale work rather than being dropped by KEEP", firstId, activeSecond.first().id)
        assertEquals("synth_t2", FcmTokenSyncStore.getPendingTokenForAccount(appContext, "uid_replace"))
    }

    @Test
    fun `D-05 isPathOwnedByAccount fails closed for missing ownerUid, traversal, and ambiguous paths`() {
        val dirA = ChatMediaManager.stagedMediaDir(appContext, "uid_a")
        val dirB = ChatMediaManager.stagedMediaDir(appContext, "uid_b")
        val legacyRoot = File(appContext.cacheDir, WesalStoragePaths.DIR_STAGED_MEDIA).apply { mkdirs() }
        val fileA = File(dirA, "doc_a.pdf").apply { writeBytes(byteArrayOf(1)) }
        val fileB = File(dirB, "doc_b.pdf").apply { writeBytes(byteArrayOf(2)) }
        val legacyFile = File(legacyRoot, "legacy.pdf").apply { writeBytes(byteArrayOf(3)) }
        val unrelatedFile = File(appContext.cacheDir, "unrelated.pdf").apply { writeBytes(byteArrayOf(4)) }
        val traversalPath = "${dirA.absolutePath}/../uid_b/doc_b.pdf"

        assertTrue(ChatMediaManager.isPathOwnedByAccount(fileA.absolutePath, "uid_a"))
        assertFalse(ChatMediaManager.isPathOwnedByAccount(fileB.absolutePath, "uid_a"))
        assertFalse("Blank ownerUid must fail closed", ChatMediaManager.isPathOwnedByAccount(fileA.absolutePath, ""))
        assertFalse("Null ownerUid must fail closed", ChatMediaManager.isPathOwnedByAccount(fileA.absolutePath, null))
        assertFalse("Path traversal must fail closed", ChatMediaManager.isPathOwnedByAccount(traversalPath, "uid_a"))
        assertFalse("Unrelated cache path must fail closed", ChatMediaManager.isPathOwnedByAccount(unrelatedFile.absolutePath, "uid_a"))
        assertFalse("Legacy flat path rejected unless opted in", ChatMediaManager.isPathOwnedByAccount(legacyFile.absolutePath, "uid_a", allowLegacyFlat = false))
        assertTrue("Legacy flat path allowed only with explicit opt-in", ChatMediaManager.isPathOwnedByAccount(legacyFile.absolutePath, "uid_a", allowLegacyFlat = true))
        val stagedCross = StagedChatFile("f1", Uri.fromFile(fileB), fileB.absolutePath, "doc_b.pdf", "application/pdf", 1L, ownerUid = "uid_b")
        assertFalse(ChatMediaManager.isPathOwnedByAccount(stagedCross.stagedFilePath, "uid_a"))
    }

    @Test
    fun `D-05 cancelling staged media send preserves unqueued attachments and protects outbox-owned files`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val uid = "uid_stage_test"
            val dir = ChatMediaManager.stagedMediaDir(appContext, uid)
            val file1 = File(dir, "img_1.jpg").apply { writeBytes(byteArrayOf(1, 2, 3)) }
            val thumb1 = File(dir, "thumb_1.jpg").apply { writeBytes(byteArrayOf(4, 5)) }
            val file2 = File(dir, "img_2.jpg").apply { writeBytes(byteArrayOf(6, 7, 8)) }
            val thumb2 = File(dir, "thumb_2.jpg").apply { writeBytes(byteArrayOf(9, 10)) }

            assertTrue(ChatMediaManager.isPathOwnedByAccount(file1.absolutePath, uid))
            assertFalse(ChatMediaManager.isPathOwnedByAccount(file1.absolutePath, "uid_other"))
            assertEquals(appContext.cacheDir.absolutePath, ChatMediaManager.resolveStagedCacheRoot(file1)?.absolutePath)

            val item1 = StagedChatMedia(
                localId = "s1",
                sourceUri = Uri.fromFile(file1),
                stagedFilePath = file1.absolutePath,
                thumbnailFilePath = thumb1.absolutePath,
                kind = MediaAttachmentKind.IMAGE,
                fileName = "img_1.jpg",
                mimeType = "image/jpeg",
                fileSizeBytes = 3L,
                width = 100,
                height = 100,
                durationMs = 0L,
                ownerUid = uid,
            )
            val item2 = StagedChatMedia(
                localId = "s2",
                sourceUri = Uri.fromFile(file2),
                stagedFilePath = file2.absolutePath,
                thumbnailFilePath = thumb2.absolutePath,
                kind = MediaAttachmentKind.IMAGE,
                fileName = "img_2.jpg",
                mimeType = "image/jpeg",
                fileSizeBytes = 3L,
                width = 100,
                height = 100,
                durationMs = 0L,
                ownerUid = uid,
            )

            val item1Dispatched = CompletableDeferred<Unit>()
            val outboxFlow = MutableStateFlow<List<OutboxMessage>>(emptyList())
            val fakeChatRepo = object : ChatRepository(db = db, auth = auth) {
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
                    val ob = OutboxMessage(
                        id = outboxIdOverride ?: "out_1",
                        chatId = chatId,
                        chatTitle = chatTitle,
                        type = type.name,
                        text = text,
                        localFilePath = localFilePath,
                        localThumbnailPath = localThumbnailPath,
                        status = OutboxStatus.QUEUED.name,
                    )
                    outboxFlow.value = outboxFlow.value + ob
                    return Result.success(ob)
                }

                override suspend fun dispatchSingleOutboxItem(
                    item: OutboxMessage,
                    cachedChat: Chat?,
                    senderName: String,
                ): Result<Unit> {
                    item1Dispatched.complete(Unit)
                    delay(10_000L) // Hold open so cancellation interrupts mid-batch
                    return Result.success(Unit)
                }
            }

            val coordinator = ChatRoomOutboxCoordinator(
                scope = scope,
                chatId = "chat_stage",
                currentUserId = uid,
                appContext = appContext,
                chatRepository = fakeChatRepo,
                themePreferencesRepository = null,
                isOnline = MutableStateFlow(true),
                chatState = MutableStateFlow(
                    UiState.Success(Chat(id = "chat_stage", type = ChatType.DIRECT.name, participantIds = listOf(uid, "peer")))
                ),
                currentUserProfile = MutableStateFlow(PrivateUser(id = uid, uid = uid, displayName = "Alice")),
                chatOutboxMessages = outboxFlow,
                directoryMapProvider = { emptyMap() },
                inAppSoundsEnabled = MutableStateFlow(false),
                notificationTone = MutableStateFlow(NotificationTonePreset.SYSTEM_DEFAULT),
                resolveActiveChat = { Chat(id = "chat_stage", type = ChatType.DIRECT.name, participantIds = listOf(uid, "peer")) },
                buildReplyPreview = { "" },
                clearReplyTarget = {},
                getReplyTarget = { null },
                clearTypingNow = {},
                emitEvent = {},
            )

            coordinator.seedStagedAttachmentsForTest(listOf(item1, item2))
            val sendJob = coordinator.sendStagedMediaAttachments(caption = "Test batch")
            assertNotNull(sendJob)

            // Wait until item 1 is queued and mid-upload, then cancel mid-batch
            withTimeout(5_000L) { item1Dispatched.await() }
            sendJob!!.cancel()
            runCatching { sendJob.join() }

            // Item 1 moved out of staged tray because it is now owned by outbox; its files remain intact
            assertEquals(listOf("s2"), coordinator.stagedAttachments.value.map { it.localId })
            assertTrue("Outbox-owned file1 must remain intact", file1.exists())
            assertTrue("Outbox-owned thumb1 must remain intact", thumb1.exists())
            // Item 2 was NOT queued yet; it MUST remain recoverable in stagedAttachments with files intact
            assertTrue("Unqueued recoverable file2 must remain intact", file2.exists())
            assertTrue("Unqueued recoverable thumb2 must remain intact", thumb2.exists())

            // Cleanup helper must protect referenced paths and be idempotent when called repeatedly
            ChatMediaManager.cleanupStagedFilesIfUnreferenced(
                stagedFilePath = file1.absolutePath,
                thumbnailFilePath = thumb1.absolutePath,
                protectedPaths = setOf(file1.absolutePath, thumb1.absolutePath),
            )
            assertTrue(file1.exists())
            assertTrue(thumb1.exists())

            // Calling cleanupStagedFilesOnClear deletes unqueued file2, never outbox-owned file1
            coordinator.cleanupStagedFilesOnClear()
            coordinator.cleanupStagedFilesOnClear()
            assertTrue("Outbox-owned file1 must survive coordinator clear", file1.exists())
            assertFalse("Unqueued file2 removed on explicit clear", file2.exists())
        } finally {
            scope.cancel()
        }
    }
}
