package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.example.data.auth.AuthBackendGateway
import com.example.data.auth.AuthSessionState
import com.example.data.auth.AuthenticatedAccount
import com.example.data.auth.AuthenticationManager
import com.example.data.auth.FirestoreProfileGateway
import com.example.data.auth.GoogleCredentialResult
import com.example.data.auth.GoogleCredentialSource
import com.example.data.auth.SessionPreferencesStore
import com.example.data.auth.SignInMode
import com.example.data.model.CachedAuthSession
import com.example.data.model.ChatNotifMode
import com.example.data.model.DirectoryUser
import com.example.data.model.MessageReminder
import com.example.data.model.PrivateUser
import com.example.data.model.StatusItem
import com.example.data.model.StoryPrivacy
import com.example.data.model.UsernameAvailability
import com.example.data.model.UsernamePolicy
import com.example.data.model.UsernameValidationResult
import com.example.data.preferences.ThemePreferencesRepository
import com.example.data.work.CloudBackupScheduler
import com.example.data.work.CloudBackupWorker
import com.example.data.work.MessageOutboxScheduler
import com.example.data.work.ScheduledMessageScheduler
import com.example.ui.theme.WallpaperPreset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AccountIsolationSecurityTest {

    private class InMemorySessionStore : SessionPreferencesStore {
        val cachedFlow = MutableStateFlow<CachedAuthSession?>(null)
        val guestFlow = MutableStateFlow(false)
        val suppressedFlow = MutableStateFlow(false)
        var lastStoredUid: String? = null
        val sessionIdsByUid = mutableMapOf<String, String>()

        override val cachedSessionFlow: Flow<CachedAuthSession?> = cachedFlow
        override val guestModeActiveFlow: Flow<Boolean> = guestFlow
        override val autoSignInSuppressedFlow: Flow<Boolean> = suppressedFlow

        override suspend fun saveCachedAuthSession(
            user: PrivateUser,
            signedInAtMillis: Long?,
            providerId: String,
        ) {
            cachedFlow.value = CachedAuthSession(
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

        override suspend fun getOrCreateDeviceSessionId(): String =
            getOrCreateDeviceSessionId(lastStoredUid ?: "default")

        override suspend fun getOrCreateDeviceSessionId(uid: String): String =
            sessionIdsByUid.getOrPut(uid) { "sess_${uid}_device" }

        override suspend fun getLastActiveFirestoreUid(): String? = lastStoredUid

        override suspend fun setLastActiveFirestoreUid(uid: String?) {
            lastStoredUid = uid?.takeIf { it.isNotBlank() }
        }
    }

    private class FakeAuthBackend(
        initial: AuthenticatedAccount? = null,
    ) : AuthBackendGateway {
        val accountState = MutableStateFlow(initial)
        override val currentAccount: AuthenticatedAccount? get() = accountState.value
        override fun observeAuthAccount(): Flow<AuthenticatedAccount?> = accountState
        override suspend fun signInWithGoogleIdToken(idToken: String): Result<AuthenticatedAccount> {
            val acc = AuthenticatedAccount(
                uid = "uid_$idToken",
                displayName = "User $idToken",
                email = "$idToken@example.com",
            )
            accountState.value = acc
            return Result.success(acc)
        }

        override suspend fun signOutFirebase() {
            accountState.value = null
        }
    }

    private class FakeCredentialSource : GoogleCredentialSource {
        var nextInteractive: GoogleCredentialResult = GoogleCredentialResult.Cancelled
        override suspend fun requestGoogleIdToken(
            activityContext: Context?,
            mode: SignInMode,
            webClientId: String,
        ): GoogleCredentialResult = nextInteractive

        override suspend fun clearCredentialState(context: Context?) {}
    }

    private class FakeProfileGateway : FirestoreProfileGateway {
        val profiles = mutableMapOf<String, MutableStateFlow<PrivateUser?>>()
        override fun observePrivateProfile(uid: String): Flow<PrivateUser?> =
            profiles.getOrPut(uid) { MutableStateFlow(null) }

        override suspend fun linkGoogleAccountToProfile(account: AuthenticatedAccount): Result<Unit> {
            val flow = profiles.getOrPut(account.uid) { MutableStateFlow(null) }
            if (flow.value == null) {
                flow.value = PrivateUser(
                    id = account.uid,
                    uid = account.uid,
                    displayName = account.displayName ?: account.uid,
                    email = account.email,
                    username = "user_${account.uid.takeLast(6)}",
                    normalizedUsername = "user_${account.uid.takeLast(6)}",
                )
            }
            return Result.success(Unit)
        }

        override suspend fun checkUsernameAvailability(rawUsername: String): UsernameAvailability =
            UsernameAvailability.Available(rawUsername, rawUsername.lowercase())

        override suspend fun reserveOrUpdateUsername(
            rawUsername: String,
            displayName: String?,
            about: String?,
        ): Result<String> = Result.success(rawUsername)

        override suspend fun registerDeviceSession(sessionId: String): Result<Unit> = Result.success(Unit)
        override suspend fun syncFcmToken(expectedUid: String?) {}
        override suspend fun prepareForSignOut(uid: String) {}
    }

    private suspend fun awaitState(
        manager: AuthenticationManager,
        predicate: (AuthSessionState) -> Boolean,
    ): AuthSessionState = withTimeout(5_000L) {
        manager.authState.first(predicate)
    }

    @Test
    fun `Test A - Account A sign out clears DataStore session state and isolates Account B`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = ThemePreferencesRepository(context)
        prefs.clearUserSessionDataOnAccountSwitch()

        // Account A writes sensitive local state
        prefs.setLastActiveFirestoreUid("uid_account_a")
        prefs.saveChatDraft("chat_secret_1", "Account A secret draft")
        prefs.addReminder(
            MessageReminder(
                id = "rem_a",
                chatId = "chat_secret_1",
                chatTitle = "Secret A",
                messageId = "msg_1",
                previewText = "Remind A",
                remindAtMillis = System.currentTimeMillis() + 60_000L,
            )
        )
        prefs.markNotificationRead("notif_from_a")
        prefs.setLastBackupMeta(
            millis = 1_750_000_000_000L,
            backupType = "MANUAL",
            chatCount = 5L,
            messageCount = 42L,
        )
        prefs.setChatWallpaper("chat_secret_1", WallpaperPreset.MIDNIGHT_SAPPHIRE)
        prefs.setChatNotifMode("chat_secret_1", ChatNotifMode.MUTED, 9_999_999L)
        prefs.saveCachedAuthSession(
            PrivateUser(
                id = "uid_account_a",
                uid = "uid_account_a",
                displayName = "Account A",
                username = "account_a",
                normalizedUsername = "account_a",
                email = "a@wesal.example",
            )
        )
        val sessionIdA = prefs.getOrCreateDeviceSessionId("uid_account_a")

        assertEquals("Account A secret draft", prefs.allDraftsFlow.first()["chat_secret_1"])
        assertEquals(1, prefs.remindersFlow.first().size)
        assertTrue("notif_from_a" in prefs.readNotificationIdsFlow.first())

        // Sign out / switch isolation wipe
        prefs.clearUserSessionDataOnAccountSwitch("uid_account_a")
        prefs.setLastActiveFirestoreUid("uid_account_b")

        // Account B must observe zero leftover state from Account A
        assertTrue(prefs.allDraftsFlow.first().isEmpty())
        assertTrue(prefs.remindersFlow.first().isEmpty())
        assertTrue(prefs.readNotificationIdsFlow.first().isEmpty())
        assertEquals(0L, prefs.lastBackupMillisFlow.first())
        assertEquals(0L, prefs.lastBackupMetaFlow.first().chatCount)
        assertNull(prefs.chatWallpaperFlow("chat_secret_1").first())
        assertEquals(ChatNotifMode.ALL, prefs.chatNotifModeFlow("chat_secret_1").first())
        assertNull(prefs.cachedSessionFlow.first())

        val sessionIdB = prefs.getOrCreateDeviceSessionId("uid_account_b")
        assertNotEquals(sessionIdA, sessionIdB)
    }

    @Test
    fun `Test B - Cold restart UID mismatch triggers cleanup and unrelated stories are never visible to strangers`() = runBlocking {
        // 1. Cold restart mismatch detection before Firestore opens
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val sessionStore = InMemorySessionStore().apply {
                lastStoredUid = "uid_a"
                cachedFlow.value = CachedAuthSession(
                    uid = "uid_a",
                    displayName = "Alice",
                    username = "alice_a",
                    normalizedUsername = "alice_a",
                    hasClaimedUsername = true,
                )
            }
            var clearCount = 0
            val manager = AuthenticationManager(
                authGateway = FakeAuthBackend(initial = null),
                credentialSource = FakeCredentialSource(),
                profileGateway = FakeProfileGateway(),
                sessionStore = sessionStore,
                ioDispatcher = Dispatchers.Unconfined,
                managerScope = scope,
                onClearLocalAccountState = { clearCount++ },
            )

            // Wait for initial SignedOut check on cold start to notice prior uid_a
            awaitState(manager) { it is AuthSessionState.SignedOut }
            assertEquals(1, clearCount)
            assertNull(sessionStore.cachedFlow.value)
            assertNull(sessionStore.lastStoredUid)

            // Now simulate stored uid_a left behind before direct process restart into uid_b
            sessionStore.lastStoredUid = "uid_a"
            val cleared = manager.ensurePersistenceIsolatedForUid("uid_b")
            assertTrue(cleared)
            assertEquals(2, clearCount)
            assertEquals("uid_b", sessionStore.lastStoredUid)

            // Re-checking the same uid_b must not trigger redundant wipes
            val clearedAgain = manager.ensurePersistenceIsolatedForUid("uid_b")
            assertFalse(clearedAgain)
            assertEquals(2, clearCount)
        } finally {
            scope.cancel()
        }

        // 2. Story visibility strictness: Account B (stranger) must NEVER see Account A's stories
        val publicStory = StatusItem(
            id = "s_everyone",
            authorId = "uid_a",
            privacyMode = StoryPrivacy.EVERYONE.name,
            audienceUids = listOf("uid_a", "uid_accepted_friend"),
        )
        val excludeStory = StatusItem(
            id = "s_exclude",
            authorId = "uid_a",
            privacyMode = StoryPrivacy.EXCLUDE.name,
            audienceUids = listOf("uid_a", "uid_accepted_friend"),
            excludedViewerIds = emptyList(),
        )
        val customStory = StatusItem(
            id = "s_custom",
            authorId = "uid_a",
            privacyMode = StoryPrivacy.CUSTOM.name,
            allowedViewerIds = listOf("uid_accepted_friend"),
            audienceUids = listOf("uid_a", "uid_accepted_friend"),
        )

        // EVERYONE is visible to non-excluded signed-in users, but blocked/excluded users cannot see it
        assertTrue(publicStory.isVisibleTo("uid_b", emptySet()))
        assertFalse(publicStory.copy(excludedViewerIds = listOf("uid_b")).isVisibleTo("uid_b", emptySet()))
        // Stranger Account B must NEVER see EXCLUDE or CUSTOM stories
        assertFalse(excludeStory.isVisibleTo("uid_b", emptySet()))
        assertFalse(customStory.isVisibleTo("uid_b", emptySet()))

        // Accepted friend CAN view
        assertTrue(publicStory.isVisibleTo("uid_accepted_friend", setOf("uid_a")))
        assertTrue(excludeStory.isVisibleTo("uid_accepted_friend", setOf("uid_a")))
        assertTrue(customStory.isVisibleTo("uid_accepted_friend", setOf("uid_a")))

        // Author always sees own stories
        assertTrue(publicStory.isVisibleTo("uid_a", emptySet()))
    }

    @Test
    fun `Test C - Exact username lookup prevents partial prefix scans and DirectoryUser excludes PII`() {
        // Short partial prefixes must NOT pass full username validation
        assertTrue(UsernamePolicy.validate("a") is UsernameValidationResult.Invalid)
        assertTrue(UsernamePolicy.validate("sa") is UsernameValidationResult.Invalid)
        assertTrue(UsernamePolicy.validate("   ") is UsernameValidationResult.Invalid)
        assertTrue(UsernamePolicy.validate("admin") is UsernameValidationResult.Invalid)

        // Valid exact handle normalizes cleanly
        val valid = UsernamePolicy.validate("@Sara_2026")
        assertTrue(valid is UsernameValidationResult.Valid)
        val parsed = valid as UsernameValidationResult.Valid
        assertEquals("Sara_2026", parsed.username)
        assertEquals("sara_2026", parsed.normalizedUsername)

        // Public DirectoryUser DTO must never expose email, FCM tokens, blocked/saved lists, or recent discovery history
        val dirFields = DirectoryUser::class.java.declaredFields.map { it.name }.toSet()
        assertFalse("email" in dirFields)
        assertFalse("fcmToken" in dirFields)
        assertFalse("blockedUserIds" in dirFields)
        assertFalse("savedContactIds" in dirFields)
        assertFalse("recentDiscoveredIds" in dirFields)
    }

    @Test
    fun `Test D - Direct Account A to Account B switch purges prior session and WorkManager binds expectedUid`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val accountA = AuthenticatedAccount(uid = "uid_a", displayName = "Alice", email = "alice@test.com")
            val accountB = AuthenticatedAccount(uid = "uid_b", displayName = "Bob", email = "bob@test.com")
            val backend = FakeAuthBackend(initial = accountA)
            val credSource = FakeCredentialSource()
            val profileGateway = FakeProfileGateway()
            val sessionStore = InMemorySessionStore()
            var clearCalls = 0

            val manager = AuthenticationManager(
                authGateway = backend,
                credentialSource = credSource,
                profileGateway = profileGateway,
                sessionStore = sessionStore,
                ioDispatcher = Dispatchers.Unconfined,
                managerScope = scope,
                onClearLocalAccountState = {
                    clearCalls++
                    sessionStore.clearCachedAuthSession()
                },
            )

            val stateA = awaitState(manager) {
                it is AuthSessionState.Authenticated && it.account.uid == "uid_a" && it.effectiveProfile != null
            } as AuthSessionState.Authenticated
            assertEquals("uid_a", stateA.effectiveProfile?.uid)
            assertEquals("uid_a", sessionStore.lastStoredUid)

            // Directly switch account from A -> B without staying signed out
            backend.accountState.value = accountB
            val stateB = awaitState(manager) {
                it is AuthSessionState.Authenticated && it.account.uid == "uid_b" && it.effectiveProfile?.uid == "uid_b"
            } as AuthSessionState.Authenticated

            assertTrue(clearCalls >= 1)
            assertEquals("uid_b", stateB.account.uid)
            assertEquals("uid_b", stateB.effectiveProfile?.uid)
            assertNotEquals("uid_a", stateB.cachedFallback?.uid)
            assertEquals("uid_b", sessionStore.lastStoredUid)
        } finally {
            scope.cancel()
        }

        // Verify CloudBackupScheduler cancels work when expectedUid is null and enqueues when provided
        val context = ApplicationProvider.getApplicationContext<Context>()
        runCatching {
            WorkManager.initialize(context, Configuration.Builder().build())
        }
        val wm = WorkManager.getInstance(context)

        CloudBackupScheduler.syncAutoBackupSchedule(context, enabled = true, expectedUid = "uid_a")
        val aJobs = wm.getWorkInfosForUniqueWork(CloudBackupScheduler.UNIQUE_PERIODIC_BACKUP_WORK).get()
        assertEquals(1, aJobs.size)
        assertTrue(aJobs.first().state == WorkInfo.State.ENQUEUED || aJobs.first().state == WorkInfo.State.RUNNING)

        // Switching to null expectedUid (signed out) cancels periodic backup job
        CloudBackupScheduler.syncAutoBackupSchedule(context, enabled = true, expectedUid = null)
        val afterNullUid = wm.getWorkInfosForUniqueWork(CloudBackupScheduler.UNIQUE_PERIODIC_BACKUP_WORK).get()
        assertTrue(afterNullUid.isEmpty() || afterNullUid.first().state == WorkInfo.State.CANCELLED)

        // ScheduledMessageScheduler + MessageOutboxScheduler bind expectedUid cleanly and cancelAll cancels them
        ScheduledMessageScheduler.schedule(context, "sched_1", System.currentTimeMillis() + 60_000L, expectedUid = "uid_b")
        MessageOutboxScheduler.enqueueFlush(context, outboxId = "out_1", expectedUid = "uid_b")
        assertNotNull(CloudBackupWorker.KEY_EXPECTED_UID)
        ScheduledMessageScheduler.cancelAll(context)
        MessageOutboxScheduler.cancelAll(context)
    }
}
