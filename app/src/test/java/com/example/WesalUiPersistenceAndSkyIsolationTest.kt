package com.example

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.DonutLarge
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.DonutLarge
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import com.example.data.firestore.FirestoreProvider
import com.example.data.media.PlaybackState
import com.example.data.model.Message
import com.example.data.model.MessageType
import com.example.data.preferences.ThemePreferencesRepository
import com.example.data.repository.AuthRepository
import com.example.data.repository.CallRepository
import com.example.data.repository.ChatRepository
import com.example.data.repository.StatusRepository
import com.example.ui.components.AuroraGlassBackground
import com.example.ui.components.DockTabItem
import com.example.ui.components.FloatingGlassBottomDock
import com.example.ui.components.FloatingReactionBurstHost
import com.example.ui.components.FrostedGlassSurface
import com.example.ui.components.LocalWesalInsideSkySource
import com.example.ui.components.MessageContextOverlay
import com.example.ui.components.MiniVoicePlayerBanner
import com.example.ui.components.QuickDarkModeToggleButton
import com.example.ui.components.ReactionBurstEvent
import com.example.ui.components.ThemeModeSegmentedBar
import com.example.ui.components.WesalActionIconButton
import com.example.ui.components.WesalSectionTopBar
import com.example.ui.components.WesalSkyProvider
import com.example.ui.components.WesalSkySourceContainer
import com.example.ui.screens.HomeTabsShell
import com.example.ui.theme.AppAccentPalette
import com.example.ui.theme.WesalTheme
import com.example.ui.theme.WesalThemeMode
import com.example.ui.theme.WesalThemeTokens
import com.example.ui.viewmodel.CallsViewModel
import com.example.ui.viewmodel.HomeViewModel
import com.example.ui.viewmodel.SettingsViewModel
import com.example.ui.viewmodel.StatusViewModel
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WesalUiPersistenceAndSkyIsolationTest {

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

    @Test
    @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    fun homeTabsShell_keepsForegroundUiVisibleAcrossTabsFramesAndLifecycleResume() {
        val db = FirestoreProvider.getInstance(appContext)
        val auth = FirebaseAuth.getInstance()
        val authRepo = AuthRepository(db = db, auth = auth)
        val chatRepo = ChatRepository(db = db, auth = auth)
        val statusRepo = StatusRepository(db = db, auth = auth)
        val callRepo = CallRepository(db = db, auth = auth)
        val prefs = ThemePreferencesRepository(appContext)

        val homeVm = HomeViewModel(
            chatRepository = chatRepo,
            authRepository = authRepo,
            callRepository = callRepo,
            currentUserId = "test_uid_shell",
            themePreferencesRepository = prefs,
            appContext = appContext,
        )
        val statusVm = StatusViewModel(
            statusRepository = statusRepo,
            authRepository = authRepo,
            chatRepository = chatRepo,
            currentUserId = "test_uid_shell",
        )
        val callsVm = CallsViewModel(
            callRepository = callRepo,
            chatRepository = chatRepo,
            authRepository = authRepo,
            currentUserId = "test_uid_shell",
            themePreferencesRepository = prefs,
        )
        val settingsVm = SettingsViewModel(
            authRepository = authRepo,
            chatRepository = chatRepo,
            statusRepository = statusRepo,
            themePreferencesRepository = prefs,
            currentUserId = "test_uid_shell",
            appContext = appContext,
        )

        composeRule.setContent {
            WesalTheme(accentPalette = AppAccentPalette.SOFT_DARK_GLASS) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    HomeTabsShell(
                        homeViewModel = homeVm,
                        statusViewModel = statusVm,
                        callsViewModel = callsVm,
                        settingsViewModel = settingsVm,
                        authRepository = authRepo,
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
        repeat(5) {
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
        }

        // Dock tabs, top bar, and FAB must stay visible after initial frames
        composeRule.onNodeWithTag("tab_chats").assertIsDisplayed()
        composeRule.onNodeWithTag("tab_status").assertIsDisplayed()
        composeRule.onNodeWithTag("tab_communities").assertIsDisplayed()
        composeRule.onNodeWithTag("tab_settings").assertIsDisplayed()
        composeRule.onNodeWithTag("new_chat_fab").assertIsDisplayed()
        composeRule.onNodeWithTag("topbar_search_button").assertIsDisplayed()

        // Navigate across every tab and verify UI elements remain rendered
        composeRule.onNodeWithTag("tab_status").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("add_photo_status_fab").assertIsDisplayed()

        composeRule.onNodeWithTag("tab_communities").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("new_community_fab").assertIsDisplayed()

        composeRule.onNodeWithTag("tab_settings").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("مستخدم وصال").assertIsDisplayed()
        composeRule.onNodeWithText("خلفية المحادثة").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("لوحة الألوان").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("font_scale_slider").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("tab_chats").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("new_chat_fab").assertIsDisplayed()

        // Simulate permission prompt / background & resume lifecycle transitions
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        composeRule.waitForIdle()
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        composeRule.waitForIdle()
        repeat(3) {
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
        }

        composeRule.onNodeWithTag("tab_chats").assertIsDisplayed()
        composeRule.onNodeWithTag("tab_status").assertIsDisplayed()
        composeRule.onNodeWithTag("tab_communities").assertIsDisplayed()
        composeRule.onNodeWithTag("tab_settings").assertIsDisplayed()
        composeRule.onNodeWithTag("new_chat_fab").assertIsDisplayed()
        composeRule.onNodeWithTag("topbar_search_button").assertIsDisplayed()
    }

    @Test
    fun wesalSkyIsolation_foregroundTopBarCardMiniPlayerAndDock_neverEnterSkySourceSubtree() {
        var insideBgSource = false
        var insideTopBar = true
        var insideFrostedCard = true
        var insideMiniPlayer = true
        var insideBottomDock = true
        var selectedTab by mutableIntStateOf(0)

        composeRule.setContent {
            WesalTheme(accentPalette = AppAccentPalette.EMERALD_PEARL) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    WesalSkyProvider(modifier = Modifier.fillMaxSize()) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            WesalSkySourceContainer(modifier = Modifier.fillMaxSize()) {
                                AuroraGlassBackground {
                                    insideBgSource = LocalWesalInsideSkySource.current
                                }
                            }

                            Column(modifier = Modifier.fillMaxSize()) {
                                WesalSectionTopBar(
                                    title = "وصال",
                                    isBrandTitle = true,
                                    searchEnabled = true,
                                    actions = {
                                        insideTopBar = LocalWesalInsideSkySource.current
                                        WesalActionIconButton(
                                            icon = Icons.Rounded.Notifications,
                                            contentDescription = "الإشعارات",
                                            onClick = {},
                                            modifier = Modifier.testTag("isolation_notif_btn"),
                                        )
                                    },
                                )

                                MiniVoicePlayerBanner(
                                    playbackState = PlaybackState(
                                        playingMessageId = "msg_voice_1",
                                        title = "ملاحظة صوتية",
                                        isPlaying = true,
                                        positionMs = 3_000L,
                                        durationMs = 12_000L,
                                        progress = 0.25f,
                                    ),
                                    onTogglePlay = {},
                                    onCycleSpeed = {},
                                    onStop = {},
                                    modifier = Modifier.testTag("isolation_mini_player"),
                                ).also {
                                    insideMiniPlayer = LocalWesalInsideSkySource.current
                                }

                                FrostedGlassSurface(
                                    enableBackdropBlur = true,
                                    modifier = Modifier
                                        .padding(16.dp)
                                        .testTag("isolation_frosted_card"),
                                ) {
                                    insideFrostedCard = LocalWesalInsideSkySource.current
                                    Text(
                                        text = "محتوى البطاقة الزجاجية",
                                        modifier = Modifier.padding(16.dp),
                                    )
                                }
                            }

                            Box(modifier = Modifier.align(Alignment.BottomCenter)) {
                                insideBottomDock = LocalWesalInsideSkySource.current
                                FloatingGlassBottomDock(
                                    items = listOf(
                                        DockTabItem("الدردشات", Icons.Rounded.ChatBubble, Icons.Outlined.ChatBubbleOutline, 3, "tab_chats"),
                                        DockTabItem("التحديثات", Icons.Rounded.DonutLarge, Icons.Outlined.DonutLarge, 0, "tab_status"),
                                        DockTabItem("المجتمعات", Icons.Rounded.Groups, Icons.Outlined.Groups, 0, "tab_communities"),
                                        DockTabItem("الإعدادات", Icons.Rounded.Settings, Icons.Outlined.Settings, 0, "tab_settings"),
                                    ),
                                    selectedIndex = selectedTab,
                                    onSelect = { selectedTab = it },
                                )
                            }
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
        repeat(4) {
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
        }

        assertTrue("Background gradient must be inside WesalSkySourceContainer", insideBgSource)
        assertFalse("TopBar must NOT be inside WesalSkySourceContainer", insideTopBar)
        assertFalse("FrostedGlassSurface must NOT be inside WesalSkySourceContainer", insideFrostedCard)
        assertFalse("MiniVoicePlayerBanner must NOT be inside WesalSkySourceContainer", insideMiniPlayer)
        assertFalse("FloatingGlassBottomDock must NOT be inside WesalSkySourceContainer", insideBottomDock)

        composeRule.onNodeWithTag("isolation_notif_btn").assertIsDisplayed()
        composeRule.onNodeWithTag("isolation_mini_player").assertIsDisplayed()
        composeRule.onNodeWithText("ملاحظة صوتية").assertIsDisplayed()
        composeRule.onNodeWithTag("isolation_frosted_card").assertIsDisplayed()
        composeRule.onNodeWithText("محتوى البطاقة الزجاجية").assertIsDisplayed()
        composeRule.onNodeWithTag("tab_chats").assertIsDisplayed()
        composeRule.onNodeWithTag("tab_settings").assertIsDisplayed()
    }

    @Test
    fun messageContextOverlay_selectedReactionEmojiRemainsVisible() {
        val msg = Message(
            id = "m_react_1",
            chatId = "c_1",
            senderId = "u_me",
            senderName = "أنا",
            type = MessageType.TEXT.name,
            text = "اختبار التفاعلات",
            reactions = mapOf("u_me" to "❤️"),
            createdAt = Timestamp.now(),
        )
        composeRule.setContent {
            WesalTheme(accentPalette = AppAccentPalette.SOFT_DARK_GLASS) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    MessageContextOverlay(
                        message = msg,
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
                        onDismiss = {},
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("❤️").assertIsDisplayed()
        composeRule.onNodeWithText("رد").assertIsDisplayed()
    }

    @Test
    fun optionalDarkMode_harmonizesTokensAcrossModeSwitchAndQuickToggle() {
        var activeMode by androidx.compose.runtime.mutableStateOf(WesalThemeMode.LIGHT)
        var observedIsDark = false
        val bursts = androidx.compose.runtime.mutableStateListOf<ReactionBurstEvent>()

        composeRule.setContent {
            WesalTheme(
                accentPalette = AppAccentPalette.EMERALD_PEARL,
                themeMode = activeMode,
            ) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    val tokens = WesalThemeTokens.colors
                    observedIsDark = tokens.isDark
                    Box(modifier = Modifier.fillMaxSize()) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            QuickDarkModeToggleButton(
                                isDark = tokens.isDark,
                                onToggle = {
                                    activeMode = if (tokens.isDark) WesalThemeMode.LIGHT else WesalThemeMode.DARK
                                },
                            )
                            ThemeModeSegmentedBar(
                                selectedMode = activeMode,
                                onSelectMode = { activeMode = it },
                            )
                        }
                        FloatingReactionBurstHost(
                            bursts = bursts,
                            onBurstFinished = { id -> bursts.removeAll { it.id == id } },
                        )
                    }
                }
            }
        }

        composeRule.waitForIdle()
        assertFalse("Light mode must start with isDark == false", observedIsDark)
        composeRule.onNodeWithTag("quick_theme_toggle_button").assertIsDisplayed()
        composeRule.onNodeWithTag("theme_mode_light").assertIsDisplayed()
        composeRule.onNodeWithTag("theme_mode_auto").assertIsDisplayed()
        composeRule.onNodeWithTag("theme_mode_dark").assertIsDisplayed()

        // Tap Dark mode segment
        composeRule.onNodeWithTag("theme_mode_dark").performClick()
        composeRule.waitForIdle()
        repeat(6) {
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
        }
        assertTrue("Dark mode segment must set isDark == true", observedIsDark)

        // Tap quick toggle back to Light mode
        composeRule.onNodeWithTag("quick_theme_toggle_button").performClick()
        composeRule.waitForIdle()
        repeat(6) {
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
        }
        assertFalse("Quick toggle must switch back to isDark == false", observedIsDark)

        // Emit a reaction burst and verify animation completes cleanly
        bursts.add(ReactionBurstEvent(id = 1L, emoji = "🔥", fromMine = true))
        composeRule.mainClock.advanceTimeBy(1200L)
        composeRule.waitForIdle()
        assertTrue("Reaction burst should auto-clear after animation finishes", bursts.isEmpty())
    }
}
