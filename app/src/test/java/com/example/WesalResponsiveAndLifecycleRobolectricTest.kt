package com.example

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import com.example.data.firestore.FirestoreProvider
import com.example.data.model.Chat
import com.example.data.model.ChatType
import com.example.data.model.Message
import com.example.data.model.MessageType
import com.example.data.model.UiState
import com.example.data.preferences.ThemePreferencesRepository
import com.example.data.repository.AuthRepository
import com.example.data.repository.CallRepository
import com.example.data.repository.ChatRepository
import com.example.data.repository.StatusRepository
import com.example.ui.auth.AuthScreen
import com.example.ui.components.FloatingGlassComposer
import com.example.ui.components.LocationMapPreviewBox
import com.example.ui.components.MessageContextOverlay
import com.example.ui.screens.ChatScreenContent
import com.example.ui.screens.HomeTabsShell
import com.example.ui.theme.AppAccentPalette
import com.example.ui.theme.WesalTheme
import com.example.ui.viewmodel.CallsViewModel
import com.example.ui.viewmodel.HomeViewModel
import com.example.ui.viewmodel.SettingsViewModel
import com.example.ui.viewmodel.StatusViewModel
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WesalResponsiveAndLifecycleRobolectricTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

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

    private fun assertWithinViewportWidth(bounds: DpRect, maxWidthDp: Dp, label: String) {
        assertTrue(
            "$label clipped on start/left: left=${bounds.left}",
            bounds.left >= (-1).dp,
        )
        assertTrue(
            "$label overflows viewport right: right=${bounds.right} > maxWidth=$maxWidthDp",
            bounds.right <= maxWidthDp + 1.dp,
        )
        assertTrue(
            "$label has zero/negative width: width=${bounds.width}",
            bounds.width > 0.dp,
        )
    }

    private fun assertWithinViewportBounds(
        bounds: DpRect,
        maxWidthDp: Dp,
        maxHeightDp: Dp,
        label: String,
    ) {
        assertWithinViewportWidth(bounds, maxWidthDp, label)
        assertTrue(
            "$label clipped on top: top=${bounds.top}",
            bounds.top >= (-1).dp,
        )
        assertTrue(
            "$label overflows viewport bottom: bottom=${bounds.bottom} > maxHeight=$maxHeightDp",
            bounds.bottom <= maxHeightDp + 1.dp,
        )
    }

    private fun assertNoOverlap(a: DpRect, b: DpRect, labelA: String, labelB: String) {
        val horizontalDisjoint = a.right <= b.left + 0.5.dp || b.right <= a.left + 0.5.dp
        val verticalDisjoint = a.bottom <= b.top + 0.5.dp || b.bottom <= a.top + 0.5.dp
        assertTrue(
            "$labelA ($a) overlaps $labelB ($b)",
            horizontalDisjoint || verticalDisjoint,
        )
    }

    private fun buildHomeViewModels(): QuadViewModels {
        val db = FirestoreProvider.getInstance(appContext)
        val auth = FirebaseAuth.getInstance()
        val authRepo = AuthRepository(db = db, auth = auth)
        val chatRepo = ChatRepository(db = db, auth = auth)
        val statusRepo = StatusRepository(db = db, auth = auth)
        val callRepo = CallRepository(db = db, auth = auth)
        val prefs = ThemePreferencesRepository(appContext)
        return QuadViewModels(
            authRepo = authRepo,
            homeVm = HomeViewModel(
                chatRepository = chatRepo,
                authRepository = authRepo,
                callRepository = callRepo,
                currentUserId = "test_uid_responsive",
                themePreferencesRepository = prefs,
                appContext = appContext,
            ),
            statusVm = StatusViewModel(
                statusRepository = statusRepo,
                authRepository = authRepo,
                chatRepository = chatRepo,
                currentUserId = "test_uid_responsive",
            ),
            callsVm = CallsViewModel(
                callRepository = callRepo,
                chatRepository = chatRepo,
                authRepository = authRepo,
                currentUserId = "test_uid_responsive",
                themePreferencesRepository = prefs,
            ),
            settingsVm = SettingsViewModel(
                authRepository = authRepo,
                chatRepository = chatRepo,
                statusRepository = statusRepo,
                themePreferencesRepository = prefs,
                currentUserId = "test_uid_responsive",
                appContext = appContext,
            ),
        )
    }

    private data class QuadViewModels(
        val authRepo: AuthRepository,
        val homeVm: HomeViewModel,
        val statusVm: StatusViewModel,
        val callsVm: CallsViewModel,
        val settingsVm: SettingsViewModel,
    )

    @Test
    @Config(qualifiers = "w320dp-h568dp-mdpi")
    fun `small 320dp phone at 1_4x fontScale keeps composer buttons and context reactions unclipped in RTL`() {
        var draft by mutableStateOf("")
        val message = Message(
            id = "ctx_320",
            chatId = "c_320",
            senderId = "u_me",
            senderName = "أنا",
            type = MessageType.TEXT.name,
            text = "تجربة شاشة صغيرة بمقاس خط كبير",
            createdAt = Timestamp.now(),
        )
        var showContext by mutableStateOf(false)

        composeRule.setContent {
            WesalTheme(accentPalette = AppAccentPalette.SOFT_DARK_GLASS, fontScale = 1.4f) {
                val baseDensity = LocalDensity.current
                CompositionLocalProvider(
                    LocalLayoutDirection provides LayoutDirection.Rtl,
                    LocalDensity provides Density(baseDensity.density, fontScale = 1.4f),
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        Column(modifier = Modifier.fillMaxSize()) {
                            LocationMapPreviewBox(
                                lat = 24.7136,
                                lng = 46.6753,
                                label = "الرياض",
                                modifier = Modifier.testTag("small_map_preview"),
                            )
                            FloatingGlassComposer(
                                text = draft,
                                onTextChange = { draft = it },
                                replyingTo = null,
                                editingMessage = null,
                                onCancelReplyOrEdit = {},
                                showEmojiDrawer = false,
                                onToggleEmojiDrawer = {},
                                onEmojiSelected = {},
                                onAttachClick = {},
                                onSendOrSaveClick = {},
                                onMicClick = {},
                                onScheduleClick = {},
                            )
                        }
                        if (showContext) {
                            MessageContextOverlay(
                                message = message,
                                currentUserId = "u_me",
                                isPinned = false,
                                onReact = {},
                                onReply = {},
                                onCopy = {},
                                onForward = {},
                                onEdit = {},
                                onPinToggle = {},
                                onSelect = {},
                                onDelete = {},
                                onDismiss = { showContext = false },
                            )
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()

        val mapBounds = composeRule.onNodeWithTag("small_map_preview").assertIsDisplayed().getBoundsInRoot()
        assertWithinViewportWidth(mapBounds, 320.dp, "small_map_preview")

        val emojiBtn = composeRule.onNodeWithTag("emoji_drawer_button").assertIsDisplayed()
        val attachBtn = composeRule.onNodeWithTag("attach_media_button").assertIsDisplayed()
        val micBtn = composeRule.onNodeWithTag("record_voice_button").assertIsDisplayed()
        val inputNode = composeRule.onNodeWithTag("message_text_input").assertIsDisplayed()

        emojiBtn.assertWidthIsAtLeast(47.5.dp).assertHeightIsAtLeast(47.5.dp)
        attachBtn.assertWidthIsAtLeast(47.5.dp).assertHeightIsAtLeast(47.5.dp)
        micBtn.assertWidthIsAtLeast(47.5.dp).assertHeightIsAtLeast(47.5.dp)

        val eb = emojiBtn.getBoundsInRoot().also { assertWithinViewportWidth(it, 320.dp, "emoji_320") }
        val ab = attachBtn.getBoundsInRoot().also { assertWithinViewportWidth(it, 320.dp, "attach_320") }
        val mb = micBtn.getBoundsInRoot().also { assertWithinViewportWidth(it, 320.dp, "mic_320") }
        val ib = inputNode.getBoundsInRoot().also { assertWithinViewportWidth(it, 320.dp, "input_320") }

        assertTrue("Message input crushed on 320dp: width=${ib.width}", ib.width >= 72.dp)
        assertNoOverlap(eb, ab, "emoji_320", "attach_320")
        assertNoOverlap(ab, mb, "attach_320", "mic_320")

        // Switch into typing state and ensure Send/Schedule remain accessible and visible
        inputNode.performTextInput("نص طويل على شاشة صغيرة")
        composeRule.waitForIdle()
        val sendBounds = composeRule.onNodeWithTag("send_message_button")
            .assertIsDisplayed()
            .assertWidthIsAtLeast(47.5.dp)
            .assertHeightIsAtLeast(47.5.dp)
            .getBoundsInRoot()
        assertWithinViewportWidth(sendBounds, 320.dp, "send_320")

        // Open MessageContextOverlay and verify quick reactions + expandable emojis + menu items fit cleanly on 320dp
        showContext = true
        composeRule.waitForIdle()
        composeRule.onNodeWithText("❤️").assertIsDisplayed()
        composeRule.onNodeWithText("🙏").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("المزيد من التفاعلات").performClick()
        composeRule.waitForIdle()
        val fireNode = composeRule.onNodeWithText("🔥").assertIsDisplayed()
        assertWithinViewportWidth(fireNode.getBoundsInRoot(), 320.dp, "extra_reaction_fire_320")
        composeRule.onNodeWithText("رد").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    fun `homeTabsShell survives repeated tab navigation and lifecycle stop resume transitions`() {
        val vms = buildHomeViewModels()

        composeRule.setContent {
            WesalTheme(accentPalette = AppAccentPalette.EMERALD_PEARL) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    HomeTabsShell(
                        homeViewModel = vms.homeVm,
                        statusViewModel = vms.statusVm,
                        callsViewModel = vms.callsVm,
                        settingsViewModel = vms.settingsVm,
                        authRepository = vms.authRepo,
                        onOpenChat = {},
                        onOpenContacts = {},
                        onOpenCall = {},
                        onAcceptCall = {},
                        onOpenContactInfo = {},
                        onOpenGlobalSearch = {},
                        onOpenBookmarks = {},
                        onOpenNotifications = {},
                        onOpenStoryArchive = {},
                        onOpenAccountBackup = {},
                        onOpenPrivacySecurity = {},
                        onOpenStorageData = {},
                        onOpenAboutLanguage = {},
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Repeated rapid tab transitions across 3 full cycles
        repeat(3) {
            composeRule.onNodeWithTag("tab_status").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("add_photo_status_fab").assertIsDisplayed()

            composeRule.onNodeWithTag("tab_communities").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("new_community_fab").assertIsDisplayed()

            composeRule.onNodeWithTag("tab_settings").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("مستخدم وصال").assertIsDisplayed()

            composeRule.onNodeWithTag("tab_chats").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("new_chat_fab").assertIsDisplayed()
        }

        // Background (CREATED) -> Foreground (STARTED -> RESUMED) cycles
        repeat(2) {
            composeRule.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
            composeRule.waitForIdle()
            composeRule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
            composeRule.waitForIdle()
            composeRule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
            composeRule.waitForIdle()
            repeat(4) {
                composeRule.mainClock.advanceTimeByFrame()
                composeRule.waitForIdle()
            }
        }

        composeRule.onNodeWithTag("tab_chats").assertIsDisplayed()
        composeRule.onNodeWithTag("tab_status").assertIsDisplayed()
        composeRule.onNodeWithTag("tab_communities").assertIsDisplayed()
        composeRule.onNodeWithTag("tab_settings").assertIsDisplayed()
        composeRule.onNodeWithTag("new_chat_fab").assertIsDisplayed()
        composeRule.onNodeWithTag("topbar_search_button").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w720dp-h960dp-xhdpi")
    fun `large 720dp tablet switches HomeTabsShell to NavigationRail cleanly`() {
        val vms = buildHomeViewModels()

        composeRule.setContent {
            WesalTheme(accentPalette = AppAccentPalette.SOFT_DARK_GLASS) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    HomeTabsShell(
                        homeViewModel = vms.homeVm,
                        statusViewModel = vms.statusVm,
                        callsViewModel = vms.callsVm,
                        settingsViewModel = vms.settingsVm,
                        authRepository = vms.authRepo,
                        onOpenChat = {},
                        onOpenContacts = {},
                        onOpenCall = {},
                        onAcceptCall = {},
                        onOpenContactInfo = {},
                        onOpenGlobalSearch = {},
                        onOpenBookmarks = {},
                        onOpenNotifications = {},
                        onOpenStoryArchive = {},
                        onOpenAccountBackup = {},
                        onOpenPrivacySecurity = {},
                        onOpenStorageData = {},
                        onOpenAboutLanguage = {},
                    )
                }
            }
        }
        composeRule.waitForIdle()

        val railTags = listOf("tab_chats", "tab_status", "tab_communities", "tab_settings")
        val railBounds = railTags.map { tag ->
            composeRule.onNodeWithTag(tag)
                .assertIsDisplayed()
                .assertWidthIsAtLeast(47.5.dp)
                .assertHeightIsAtLeast(47.5.dp)
                .getBoundsInRoot()
                .also { assertWithinViewportBounds(it, 720.dp, 960.dp, tag) }
        }
        for (i in 0 until railBounds.lastIndex) {
            assertNoOverlap(railBounds[i], railBounds[i + 1], railTags[i], railTags[i + 1])
            assertTrue(
                "Expected NavigationRail vertical stacking for ${railTags[i]} -> ${railTags[i + 1]}",
                railBounds[i].bottom <= railBounds[i + 1].top + 1.dp,
            )
        }

        composeRule.onNodeWithTag("tab_settings").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("مستخدم وصال").assertIsDisplayed()

        composeRule.onNodeWithTag("tab_chats").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("new_chat_fab").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w640dp-h360dp-land-xhdpi")
    fun `compact landscape 640x360 renders AuthScreen scrollable without clipped CTAs`() {
        composeRule.setContent {
            WesalTheme(accentPalette = AppAccentPalette.SOFT_DARK_GLASS) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    AuthScreen(
                        onAuthSuccess = {},
                        onGuestSignIn = {},
                        allowAutoSignIn = false,
                    )
                }
            }
        }
        composeRule.waitForIdle()

        val googleNode = composeRule.onNodeWithTag("google_sign_in_button")
        googleNode.performScrollTo().assertIsDisplayed()
        googleNode.assertWidthIsAtLeast(47.5.dp).assertHeightIsAtLeast(47.5.dp)
        assertWithinViewportBounds(googleNode.getBoundsInRoot(), 640.dp, 360.dp, "google_sign_in_land")

        val guestNode = composeRule.onNodeWithTag("guest_sign_in_button")
        guestNode.performScrollTo().assertIsDisplayed()
        guestNode.assertWidthIsAtLeast(47.5.dp).assertHeightIsAtLeast(47.5.dp)
        assertWithinViewportBounds(guestNode.getBoundsInRoot(), 640.dp, 360.dp, "guest_sign_in_land")
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    fun `long 100-message chat scrolls cleanly and keeps composer visible under simulated IME insets`() {
        val now = Timestamp.now()
        val chat = Chat(
            id = "long_chat_1",
            type = ChatType.DIRECT.name,
            participantIds = listOf("u_me", "u_peer"),
            participantNames = mapOf("u_me" to "أنا", "u_peer" to "ليلى"),
        )
        val longMessages = (0 until 100).map { idx ->
            when {
                idx % 7 == 0 -> Message(
                    id = "m_$idx",
                    chatId = "long_chat_1",
                    senderId = if (idx % 2 == 0) "u_me" else "u_peer",
                    senderName = if (idx % 2 == 0) "أنا" else "ليلى",
                    type = MessageType.AUDIO.name,
                    mediaBase64 = "ZmFrZV9hdWRpbw==",
                    durationMs = 9_000L,
                    waveform = listOf(20, 45, 70, 35, 80, 50, 30, 65),
                    createdAt = now,
                )
                idx % 11 == 0 -> Message(
                    id = "m_$idx",
                    chatId = "long_chat_1",
                    senderId = "u_peer",
                    senderName = "ليلى",
                    type = MessageType.LOCATION.name,
                    locationLat = 24.7136,
                    locationLng = 46.6753,
                    locationLabel = "الرياض",
                    createdAt = now,
                )
                else -> Message(
                    id = "m_$idx",
                    chatId = "long_chat_1",
                    senderId = if (idx % 2 == 0) "u_me" else "u_peer",
                    senderName = if (idx % 2 == 0) "أنا" else "ليلى",
                    type = MessageType.TEXT.name,
                    text = "رسالة اختبار رقم $idx للتأكد من سلاسة التمرير وعدم اختفاء العناصر.",
                    createdAt = now,
                )
            }
        }
        var simulatedImeBottom by mutableStateOf(0.dp)

        composeRule.setContent {
            WesalTheme(accentPalette = AppAccentPalette.SOFT_DARK_GLASS) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .windowInsetsPadding(WindowInsets(bottom = simulatedImeBottom)),
                    ) {
                        ChatScreenContent(
                            currentUserId = "u_me",
                            chatState = UiState.Success(chat),
                            messagesState = UiState.Success(longMessages),
                            onBack = {},
                            onSendMessage = { _, _ -> },
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        val listNode = composeRule.onNodeWithTag("chat_screen_messages_list").assertIsDisplayed()
        listNode.performScrollToIndex(50)
        composeRule.waitForIdle()
        listNode.performScrollToIndex(97)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("رسالة اختبار رقم 97 للتأكد من سلاسة التمرير وعدم اختفاء العناصر.")
            .assertIsDisplayed()
        listNode.performScrollToIndex(99)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("chat_screen_message_m_99").assertIsDisplayed()

        // Simulate IME keyboard appearing (shrinks available bottom space by 280dp)
        simulatedImeBottom = 280.dp
        composeRule.waitForIdle()

        val titleBounds = composeRule.onNodeWithTag("chat_screen_title")
            .assertIsDisplayed()
            .getBoundsInRoot()
        assertWithinViewportBounds(titleBounds, 411.dp, 891.dp, "chat_title_with_ime")

        val composerBounds = composeRule.onNodeWithTag("chat_screen_composer")
            .assertIsDisplayed()
            .getBoundsInRoot()
        assertWithinViewportBounds(composerBounds, 411.dp, 891.dp - 280.dp, "chat_composer_with_ime")

        composeRule.onNodeWithTag("chat_screen_input").performTextInput("رسالة مع لوحة المفاتيح")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("رسالة مع لوحة المفاتيح").assertIsDisplayed()

        // Dismiss simulated IME keyboard and verify full layout remains stable
        simulatedImeBottom = 0.dp
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("chat_screen_composer").assertIsDisplayed()
        composeRule.onNodeWithTag("chat_screen_title").assertIsDisplayed()
    }
}
