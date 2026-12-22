package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.auth.AccountDeletionSagaState
import com.example.data.auth.AccountDeletionStage
import com.example.data.auth.InMemoryAccountDeletionSagaStore
import com.example.data.auth.SharedPrefsAccountDeletionSagaStore
import com.example.data.preferences.ThemePreferencesRepository
import com.example.data.repository.AuthRepository
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Batch4RemediationRegressionTest {

    private lateinit var appContext: Context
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
        db = FirebaseFirestore.getInstance()
        auth = FirebaseAuth.getInstance()
    }

    private fun readSource(relativePath: String): String {
        val candidates = listOf(
            File(relativePath),
            File("app/$relativePath"),
            File("../$relativePath"),
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: error("Could not locate source file $relativePath from ${File(".").absolutePath}")
        return file.readText()
    }

    // --- C-07: Resumable Idempotent Account Deletion Saga ---

    @Test
    fun c07_accountDeletionSagaStore_persistsProgressAndMetadataAcrossInstances() {
        val store1 = SharedPrefsAccountDeletionSagaStore(appContext)
        store1.clear("user_alpha")
        store1.clear("user_beta")

        val initial = AccountDeletionSagaState(
            uid = "user_alpha",
            completedStages = setOf(
                AccountDeletionStage.PRECHECK_REAUTH,
                AccountDeletionStage.CLEAN_AVATAR_STORAGE,
                AccountDeletionStage.CLEAN_STATUSES,
            ),
            cachedNormalizedUsername = "ahmed_dev",
            cachedAvatarStoragePath = "avatars/user_alpha/avatar.jpg",
            pendingReauth = false,
            lastFailedStage = AccountDeletionStage.CLEAN_BACKUPS,
            lastErrorMessage = "Network timeout",
        )
        assertFalse(initial.hasCompletedAllCleanupBeforeAuthDelete())
        store1.save(initial)

        val store2 = SharedPrefsAccountDeletionSagaStore(appContext)
        val loadedAlpha = store2.load("user_alpha")
        assertEquals("ahmed_dev", loadedAlpha.cachedNormalizedUsername)
        assertEquals("avatars/user_alpha/avatar.jpg", loadedAlpha.cachedAvatarStoragePath)
        assertEquals(AccountDeletionStage.CLEAN_BACKUPS, loadedAlpha.lastFailedStage)
        assertEquals("Network timeout", loadedAlpha.lastErrorMessage)
        assertTrue(AccountDeletionStage.CLEAN_STATUSES in loadedAlpha.completedStages)
        assertTrue(store2.load("user_beta").completedStages.isEmpty())
        assertNull(store2.load("user_beta").cachedNormalizedUsername)

        // Advance through remaining pre-auth stages and verify invariant check
        val readyForAuthDelete = loadedAlpha.copy(
            completedStages = loadedAlpha.completedStages + AccountDeletionStage.REQUIRED_BEFORE_AUTH_DELETE
        )
        assertTrue(readyForAuthDelete.hasCompletedAllCleanupBeforeAuthDelete())

        store2.clear("user_alpha")
        assertTrue(store1.load("user_alpha").completedStages.isEmpty())
        assertNull(store1.load("user_alpha").cachedNormalizedUsername)
    }

    @Test
    fun c07_inMemorySagaStore_isolatesPerUid() {
        val store = InMemoryAccountDeletionSagaStore()
        val s1 = AccountDeletionSagaState(uid = "uid_1", cachedNormalizedUsername = "one")
        val s2 = AccountDeletionSagaState(uid = "uid_2", cachedNormalizedUsername = "two")
        store.save(s1)
        store.save(s2)

        assertEquals("one", store.load("uid_1").cachedNormalizedUsername)
        assertEquals("two", store.load("uid_2").cachedNormalizedUsername)

        store.clear("uid_1")
        assertNull(store.load("uid_1").cachedNormalizedUsername)
        assertEquals("two", store.load("uid_2").cachedNormalizedUsername)
    }

    @Test
    fun c07_authRepository_usesIdempotentSagaWithPrecheckAndNeverDeletesAuthPrematurely() {
        val repo = AuthRepository(db, auth)
        assertTrue(repo.getAccountDeletionState("").completedStages.isEmpty())
        assertFalse(repo.hasPendingAccountDeletion("uid_missing"))

        val src = readSource("src/main/java/com/example/data/repository/AuthRepository.kt")
        assertTrue(
            "AuthRepository must guard deleteAccount with accountDeletionMutex",
            src.contains("accountDeletionMutex.withLock"),
        )
        assertTrue(
            "AuthRepository must enforce all cleanup stages before deleting Firebase Auth user",
            src.contains("if (!sagaState.hasCompletedAllCleanupBeforeAuthDelete())"),
        )
        assertTrue(
            "AuthRepository must handle FirebaseAuthRecentLoginRequiredException explicitly",
            src.contains("FirebaseAuthRecentLoginRequiredException"),
        )
        assertTrue(
            "AuthRepository must atomically batch delete users/{uid} and directory/{uid}",
            src.contains("DELETE_PROFILE_AND_DIRECTORY"),
        )
        assertTrue(
            "AuthRepository must paginate status/backup/session cleanup instead of deleting a single hardcoded batch",
            src.contains("userRef.collection(subCol).limit(200L)"),
        )
        assertTrue(
            "AuthRepository must rethrow CancellationException during deleteAccount",
            src.contains("catch (e: CancellationException) {\n                    throw e"),
        )
    }

    @Test
    fun c07_settingsViewModel_clearsSchedulersAndCachesOnlyAfterDeletionSucceeds() {
        val src = readSource("src/main/java/com/example/ui/viewmodel/SettingsViewModel.kt")
        val fnStart = src.indexOf("fun deleteUserAccount(")
        assertTrue(fnStart >= 0)
        val fnBody = src.substring(fnStart)
        val callIdx = fnBody.indexOf("authRepository.deleteAccount(")
        val onSuccessIdx = fnBody.indexOf(".onSuccess {")
        val cancelIdx = fnBody.indexOf("CloudBackupScheduler.cancelAll(")
        assertTrue(callIdx in 0 until onSuccessIdx)
        assertTrue(
            "Background workers must only be cancelled inside .onSuccess after saga completes",
            cancelIdx > onSuccessIdx,
        )
    }

    // --- C-14: Atomic Dual Writes Between users/{uid} and directory/{uid} ---

    @Test
    fun c14_authProfileUsernameDelegate_usesAtomicBatchesForUserAndDirectoryWrites() {
        val src = readSource("src/main/java/com/example/data/repository/auth/AuthProfileUsernameDelegate.kt")
        // Verify sequential split await calls between userRef and directoryRef were eliminated
        assertFalse(
            "ensureUserProfileSynced must not perform sequential unbatched await calls across userRef/directoryRef",
            src.contains("userRef.set(userPayload, SetOptions.merge()).await()"),
        )
        assertFalse(
            "updateProfile must not perform sequential unbatched await calls across users/directory",
            src.contains("db.collection(\"users\").document(uid).update(\n                mapOf(\n                    \"displayName\""),
        )
        val atomicBatchCount = Regex("db\\.batch\\(\\)").findAll(src).count()
        assertTrue(
            "AuthProfileUsernameDelegate should use atomic db.batch() commits for dual writes (found $atomicBatchCount)",
            atomicBatchCount >= 6,
        )
    }

    // --- C-12: Transactional Array/Map Updates Across Delegates & ChatRepository ---

    @Test
    fun c12_authProfileUsernameDelegate_updateChatPreferenceList_isTransactional() {
        val src = readSource("src/main/java/com/example/data/repository/auth/AuthProfileUsernameDelegate.kt")
        val fnStart = src.indexOf("suspend fun updateChatPreferenceList(")
        assertTrue(fnStart >= 0)
        val fnEnd = src.indexOf("suspend fun ", fnStart + 20).let { if (it < 0) src.length else it }
        val fnBody = src.substring(fnStart, fnEnd)
        assertTrue(
            "updateChatPreferenceList must read live list inside db.runTransaction",
            fnBody.contains("db.runTransaction"),
        )
        assertTrue(
            "updateChatPreferenceList must read live field inside transaction",
            fnBody.contains("transaction.get(userRef)"),
        )
    }

    @Test
    fun c12_chatGroupAdminDelegate_mutationsUseTransactionsWithLiveState() {
        val src = readSource("src/main/java/com/example/data/repository/chat/ChatGroupAdminDelegate.kt")
        val methods = listOf(
            "suspend fun subscribeToChannel(",
            "suspend fun joinByInviteCode(",
            "suspend fun leaveChatOrChannel(",
            "suspend fun regenerateInviteCode(",
            "suspend fun toggleMemberAdmin(",
            "suspend fun addGroupMember(",
            "suspend fun removeGroupMember(",
        )
        for (sig in methods) {
            val start = src.indexOf(sig)
            assertTrue("Method $sig missing", start >= 0)
            val nextMethod = src.indexOf("suspend fun ", start + sig.length)
            val body = src.substring(start, if (nextMethod < 0) src.length else nextMethod)
            assertTrue(
                "$sig must use db.runTransaction rather than overwriting from stale Chat snapshot",
                body.contains("db.runTransaction"),
            )
            assertTrue(
                "$sig must read live document inside transaction.get",
                body.contains("transaction.get("),
            )
        }
    }

    @Test
    fun c12_chatScheduledAndActivitiesDelegate_usesTransactionalRsvpAndTaskToggle() {
        val src = readSource("src/main/java/com/example/data/repository/chat/ChatScheduledAndActivitiesDelegate.kt")
        val rsvpStart = src.indexOf("suspend fun rsvpGroupActivity(")
        val toggleStart = src.indexOf("suspend fun toggleGroupActivityTask(")
        assertTrue(rsvpStart >= 0 && toggleStart > rsvpStart)

        val rsvpBody = src.substring(rsvpStart, toggleStart)
        assertTrue(rsvpBody.contains("db.runTransaction"))
        assertTrue(
            "rsvpGroupActivity must mutate only own rsvps.\$uid key instead of overwriting entire rsvps map",
            rsvpBody.contains("\"rsvps.\$uid\""),
        )
        assertFalse(rsvpBody.contains("activity.rsvps.toMutableMap()"))

        val deleteStart = src.indexOf("suspend fun deleteGroupActivity(", toggleStart)
        val toggleBody = src.substring(toggleStart, deleteStart)
        assertTrue(toggleBody.contains("db.runTransaction"))
        assertTrue(toggleBody.contains("snap.getBoolean(\"completed\")"))
        assertTrue(toggleBody.contains("snap.get(\"completedBy\")"))
    }

    @Test
    fun c12_chatRepository_editTextMessage_usesOnlineTransactionReadingLiveHistory() {
        val src = readSource("src/main/java/com/example/data/repository/ChatRepository.kt")
        val start = src.indexOf("suspend fun editTextMessage(")
        assertTrue(start >= 0)
        val next = src.indexOf("suspend fun ", start + 25)
        val body = src.substring(start, if (next < 0) src.length else next)
        assertTrue(
            "editTextMessage must read live message text & editHistory in db.runTransaction when online",
            body.contains("db.runTransaction"),
        )
        assertTrue(
            "editTextMessage must preserve offline awaitTaskOfflineAware path",
            body.contains("awaitTaskOfflineAware("),
        )
    }
}
