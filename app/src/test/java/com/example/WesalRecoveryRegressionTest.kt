package com.example

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import com.example.data.firestore.FirestoreProvider
import com.example.data.media.SupabaseConfigurationException
import com.example.data.media.SupabaseStorageConfig
import com.example.data.media.SupabaseStorageRepository
import com.example.data.model.PresenceStatus
import com.example.data.model.PrivateUser
import com.example.data.model.UiState
import com.example.data.notifications.WesalNotificationHelper
import com.example.data.repository.AuthRepository
import com.example.data.repository.CallRepository
import com.example.data.repository.ChatRepository
import com.example.data.repository.StatusRepository
import com.example.ui.navigation.Routes
import com.example.ui.screens.UserProfileContent
import com.example.ui.theme.WesalTheme
import com.example.ui.viewmodel.ActiveCallViewModel
import com.example.ui.viewmodel.ChatRoomViewModel
import com.example.ui.viewmodel.ContactProfileViewModel
import com.example.ui.viewmodel.UserProfileSaveState
import com.example.ui.viewmodel.UserProfileViewModel
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WesalRecoveryRegressionTest {

    private lateinit var appContext: Context

    @Before
    fun setUpFirebase() {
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

    private class FakeRecoveryAuthRepository(
        context: Context,
        private val profileFlow: MutableStateFlow<PrivateUser?>,
        private val onRecover: suspend (String) -> Result<Unit>,
    ) : AuthRepository(
        db = FirestoreProvider.getInstance(context),
        auth = FirebaseAuth.getInstance(),
    ) {
        var recoveryCalls = 0
            private set

        override fun observePrivateProfile(uid: String): Flow<PrivateUser?> = profileFlow

        override suspend fun recoverProfileForUid(expectedUid: String): Result<Unit> {
            recoveryCalls++
            return onRecover(expectedUid)
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `userProfileViewModel auto-recovers missing profile and exposes error plus retry`() = runBlocking {
        val recoveredUser = PrivateUser(
            uid = "uid_recovery_1",
            displayName = "أحمد",
            username = "ahmed_dev",
            normalizedUsername = "ahmed_dev",
            about = "متاح على وصال",
        )
        val profileFlow = MutableStateFlow<PrivateUser?>(null)
        var shouldFail = true

        val fakeRepo = FakeRecoveryAuthRepository(appContext, profileFlow) { uid ->
            if (shouldFail) {
                Result.failure(IllegalStateException("فشلت المزامنة مؤقتاً"))
            } else {
                profileFlow.value = recoveredUser.copy(uid = uid)
                Result.success(Unit)
            }
        }

        val vm = UserProfileViewModel(
            authRepository = fakeRepo,
            currentUserId = "uid_recovery_1",
            appContext = appContext,
        )

        val collectorJob = launch(Dispatchers.Unconfined) {
            vm.profileState.collect {}
        }

        withTimeout(3_000L) {
            val errState = vm.profileState.first { it is UiState.Error } as UiState.Error
            assertTrue(errState.message.contains("فشلت المزامنة"))
        }
        assertEquals(1, fakeRepo.recoveryCalls)

        shouldFail = false
        vm.retryProfileLoad()

        withTimeout(3_000L) {
            val successState = vm.profileState.first { it is UiState.Success && it.data != null } as UiState.Success
            assertEquals("uid_recovery_1", successState.data?.uid)
            assertEquals("ahmed_dev", successState.data?.username)
        }
        assertEquals(2, fakeRepo.recoveryCalls)
        collectorJob.cancel()
    }

    @Test
    fun `userProfileViewModel returns explicit error on blank currentUserId`() = runBlocking {
        val fakeRepo = FakeRecoveryAuthRepository(appContext, MutableStateFlow(null)) {
            Result.success(Unit)
        }
        val vm = UserProfileViewModel(
            authRepository = fakeRepo,
            currentUserId = "",
            appContext = appContext,
        )

        val collectJob = launch(Dispatchers.Unconfined) { vm.profileState.collect {} }
        val state = withTimeout(2_000L) {
            vm.profileState.first { it is UiState.Error }
        }
        assertTrue(state is UiState.Error)
        assertEquals(0, fakeRepo.recoveryCalls)
        collectJob.cancel()
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun `userProfileContent renders retry button on Error and Success null states`() = runComposeUiTest {
        var retryClicks = 0

        setContent {
            WesalTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    UserProfileContent(
                        profileState = UiState.Error("تعذر الوصول للبيانات"),
                        saveState = UserProfileSaveState.Idle,
                        onBack = {},
                        onSaveProfile = { _, _, _, _, _, _, _ -> },
                        onRetryLoad = { retryClicks++ },
                    )
                }
            }
        }

        onNodeWithTag("user_profile_retry_button").assertIsDisplayed().performClick()
        waitForIdle()
        assertEquals(1, retryClicks)
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun `userProfileContent renders retry button when profile is null`() = runComposeUiTest {
        var retryClicks = 0

        setContent {
            WesalTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    UserProfileContent(
                        profileState = UiState.Success(null),
                        saveState = UserProfileSaveState.Idle,
                        onBack = {},
                        onSaveProfile = { _, _, _, _, _, _, _ -> },
                        onRetryLoad = { retryClicks++ },
                    )
                }
            }
        }

        onNodeWithTag("user_profile_retry_button").assertIsDisplayed().performClick()
        waitForIdle()
        assertEquals(1, retryClicks)
    }

    @Test
    fun `repositories short-circuit blank document and user ids without throwing`() = runBlocking {
        val db = FirestoreProvider.getInstance(appContext)
        val auth = FirebaseAuth.getInstance()
        val authRepo = AuthRepository(db, auth)
        val chatRepo = ChatRepository(db, auth)
        val callRepo = CallRepository(db, auth)
        val statusRepo = StatusRepository(db, auth)

        assertNull(authRepo.observePrivateProfile("").first())
        assertTrue(authRepo.observeBackups("").first().isEmpty())
        assertTrue(authRepo.observeSessions("").first().isEmpty())
        assertTrue(authRepo.observeBookmarks("").first().isEmpty())
        assertTrue(authRepo.observeUserNotifications("").first().isEmpty())
        assertTrue(authRepo.observeRestoredMessages("").first().isEmpty())
        assertTrue(authRepo.observeRestoredMessagesForChat("", "c1").first().isEmpty())
        assertTrue(authRepo.observeRestoredMessagesForChat("u1", "").first().isEmpty())
        assertTrue(authRepo.observeContacts("").first().isEmpty())
        assertTrue(authRepo.observeIncomingContactRequests("").first().isEmpty())
        assertTrue(authRepo.observeOutgoingContactRequests("").first().isEmpty())

        assertTrue(chatRepo.observeUserChats("").first().isEmpty())
        assertTrue(chatRepo.observePublicChannels("").first().isEmpty())
        assertNull(chatRepo.observeChat("", "u1").first())
        assertNull(chatRepo.observeChat("c1", "").first())
        assertTrue(chatRepo.observeMessages("", "u1").first().isEmpty())
        assertTrue(chatRepo.observeMessages("c1", "").first().isEmpty())
        assertTrue(chatRepo.observeGroupActivities("", "u1").first().isEmpty())

        assertTrue(callRepo.observeCalls("").first().isEmpty())
        assertNull(callRepo.observeCall("", "u1").first())
        assertTrue(callRepo.observePeerSignals("", "u1").first().isEmpty())
        assertTrue(callRepo.observeIceCandidates("", "u1").first().isEmpty())

        assertTrue(statusRepo.observeActiveStatuses("").first().isEmpty())
        assertTrue(statusRepo.observeMyStoryArchive("").first().isEmpty())
    }

    @Test
    fun `viewModels handle blank chat, call, and peer ids safely`() = runBlocking {
        val db = FirestoreProvider.getInstance(appContext)
        val auth = FirebaseAuth.getInstance()
        val authRepo = AuthRepository(db, auth)
        val chatRepo = ChatRepository(db, auth)
        val callRepo = CallRepository(db, auth)
        val statusRepo = StatusRepository(db, auth)

        val chatVm = ChatRoomViewModel(
            chatRepository = chatRepo,
            authRepository = authRepo,
            callRepository = callRepo,
            chatId = "",
            currentUserId = "u1",
            appContext = appContext,
        )
        assertTrue(chatVm.chatState.value is UiState.Error)
        assertTrue(chatVm.groupActivitiesState.value is UiState.Success)

        val callVm = ActiveCallViewModel(
            appContext = appContext,
            callRepository = callRepo,
            callId = "",
            currentUserId = "u1",
            chatRepository = chatRepo,
        )
        assertTrue(callVm.callState.value is UiState.Error)

        val contactVm = ContactProfileViewModel(
            chatRepository = chatRepo,
            authRepository = authRepo,
            statusRepository = statusRepo,
            callRepository = callRepo,
            peerId = "",
            currentUserId = "u1",
        )
        assertNull(contactVm.peerUser.value)
        assertFalse(contactVm.isAcceptedContact.value)
    }

    @Test
    fun `routes encode special characters in navigation arguments safely`() {
        val chatRoute = Routes.chatRoute("chat/1?a=b", "msg#99")
        assertTrue(chatRoute.startsWith("chat/chat%2F1%3Fa%3Db"))
        assertTrue(chatRoute.contains("focusMessageId=msg%2399"))

        val peerRoute = Routes.contactInfoRoute("peer/42", "chat/9")
        assertEquals("contact/peer%2F42?chatId=chat%2F9", peerRoute)

        val groupRoute = Routes.groupInfoRoute("group/abc#1")
        assertEquals("group/group%2Fabc%231", groupRoute)

        val callRoute = Routes.callRoute("call/7?x", autoAccept = true)
        assertEquals("call/call%2F7%3Fx?autoAccept=true", callRoute)

        // All non-AVAILABLE PresenceStatus entries are valid non-blank enum tokens
        PresenceStatus.entries.forEach { status ->
            assertTrue(status.name.isNotBlank())
        }
    }

    @Test
    fun `tracked backend config supplies supabase URL and rejects blank publishable key cleanly`() {
        assertEquals("https://fdljfaohfwlqdcroxpen.supabase.co", BuildConfig.SUPABASE_URL)
        val missingKeyConfig = SupabaseStorageConfig(
            baseUrl = BuildConfig.SUPABASE_URL,
            anonKey = "",
        )
        assertFalse(missingKeyConfig.isConfigured())

        val repo = SupabaseStorageRepository(
            configProvider = { missingKeyConfig },
            firebaseTokenProvider = { "fake-token" },
            currentUidProvider = { "uid_1" },
        )
        val result = runBlocking {
            repo.createSignedDownloadUrl("chat_media/c1/test.jpg")
        }
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is SupabaseConfigurationException)
    }

    @Test
    fun `cancelAllNotifications clears active chat id on sign out`() {
        WesalNotificationHelper.activeChatId = "chat_isolation_test"
        WesalNotificationHelper.cancelAllNotifications(appContext)
        assertNull(WesalNotificationHelper.activeChatId)
    }

    @Test
    fun `session ViewModelStore clear disposes cached ViewModels across account switches`() {
        var cleared = false
        val sessionStore = ViewModelStore()
        val testVm = object : ViewModel() {
            override fun onCleared() {
                cleared = true
            }
        }
        val provider = androidx.lifecycle.ViewModelProvider(
            sessionStore,
            object : androidx.lifecycle.ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T = testVm as T
            },
        )
        provider["home_uid_a", testVm::class.java]
        assertFalse(cleared)
        sessionStore.clear()
        assertTrue(cleared)
    }
}
