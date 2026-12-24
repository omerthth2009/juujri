package com.example

import android.content.Context
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.DonutLarge
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Contacts
import androidx.compose.material.icons.rounded.DonutLarge
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.airbnb.lottie.LottieCompositionFactory
import com.example.data.backup.BackupPayloadCodec
import com.example.data.media.PlaybackState
import com.example.data.model.AppNotification
import com.example.data.model.AppNotificationType
import com.example.data.model.AuthorStatusGroup
import com.example.data.model.AvatarFramePreset
import com.example.data.model.BackupProgressState
import com.example.data.model.BackupRecord
import com.example.data.model.BookmarkedMessage
import com.example.data.model.CallStatus
import com.example.data.model.CallType
import com.example.data.model.Chat
import com.example.data.model.ChatType
import com.example.data.model.ContactRecord
import com.example.data.model.DirectoryUser
import com.example.data.model.Message
import com.example.data.model.MessageTranslationUiState
import com.example.data.model.MessageType
import com.example.data.model.PresenceStatus
import com.example.data.model.PrivateUser
import com.example.data.model.ProfileBadgePreset
import com.example.data.model.ProfileThemePreset
import com.example.data.model.StatusItem
import com.example.data.model.StatusType
import com.example.data.model.UiState
import com.example.data.model.UsernameAvailability
import com.example.data.model.UsernameLookupState
import com.example.data.model.VoiceTranscriptUiState
import com.example.data.preferences.ThemePreferencesRepository
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.UsernameSetupScreen
import com.example.ui.components.DockTabItem
import com.example.ui.components.FloatingGlassBottomDock
import com.example.ui.components.FullscreenAvatarViewerDialog
import com.example.ui.components.GlassMessageBubble
import com.example.ui.components.TopBarOverflowAction
import com.example.ui.components.WesalActionIconButton
import com.example.ui.components.WesalAvatar
import com.example.ui.components.WesalConversationHeader
import com.example.ui.components.WesalLottieChatLoadingBadge
import com.example.ui.components.WesalLottieLoadingIndicator
import com.example.ui.components.WesalLottieStatusPill
import com.example.ui.components.WesalLottieSuccessBadge
import com.example.ui.components.WesalProfileBadgeIcon
import com.example.ui.components.WesalSectionTopBar
import com.example.ui.components.WesalSubScreenTopBar
import com.example.ui.components.formatTimeShort
import com.example.ui.screens.ChatScreenContent
import com.example.ui.screens.CloudBackupProgressBanner
import com.example.ui.screens.CloudBackupRecordCard
import com.example.ui.screens.GuestAppShell
import com.example.ui.screens.RestoreBackupConfirmDialog
import com.example.ui.screens.ScheduleMessageDialog
import com.example.ui.screens.StatusStoryViewerDialog
import com.example.ui.screens.UserProfileContent
import com.example.ui.screens.UsernameLookupResultPanel
import com.example.ui.theme.WesalTheme
import com.example.ui.viewmodel.CallFilter
import com.example.ui.viewmodel.ChatSendState
import com.example.ui.viewmodel.UserProfileSaveState
import com.google.firebase.Timestamp
import java.util.Date
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WesalUiRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    @Config(qualifiers = "ar")
    fun `bottom dock renders all 5 WhatsApp 2026 tabs and switches selection in RTL`() {
        var selectedIndex by mutableIntStateOf(0)
        val context = ApplicationProvider.getApplicationContext<Context>()
        val items = listOf(
            DockTabItem(context.getString(R.string.tab_chats), Icons.Rounded.ChatBubble, Icons.Outlined.ChatBubbleOutline, 3, "tab_chats"),
            DockTabItem(context.getString(R.string.tab_status), Icons.Rounded.DonutLarge, Icons.Outlined.DonutLarge, 0, "tab_status"),
            DockTabItem(context.getString(R.string.tab_communities), Icons.Rounded.Groups, Icons.Outlined.Groups, 0, "tab_communities"),
            DockTabItem(context.getString(R.string.tab_calls), Icons.Rounded.Call, Icons.Outlined.Call, 0, "tab_calls"),
            DockTabItem(context.getString(R.string.tab_settings), Icons.Rounded.Settings, Icons.Outlined.Settings, 0, "tab_settings"),
        )

        composeRule.setContent {
            WesalTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    FloatingGlassBottomDock(
                        items = items,
                        selectedIndex = selectedIndex,
                        onSelect = { selectedIndex = it },
                    )
                }
            }
        }

        composeRule.onNodeWithTag("tab_chats").assertIsDisplayed()
        composeRule.onNodeWithTag("tab_status").assertIsDisplayed()
        composeRule.onNodeWithTag("tab_communities").assertIsDisplayed()
        composeRule.onNodeWithTag("tab_calls").assertIsDisplayed()
        composeRule.onNodeWithTag("tab_settings").assertIsDisplayed()

        composeRule.onNodeWithText("الدردشات").assertIsDisplayed()
        composeRule.onNodeWithText("التحديثات").assertIsDisplayed()
        composeRule.onNodeWithText("المجتمعات").assertIsDisplayed()
        composeRule.onNodeWithText("المكالمات").assertIsDisplayed()
        composeRule.onNodeWithText("الإعدادات").assertIsDisplayed()

        composeRule.onNodeWithTag("tab_communities").performClick()
        assertEquals(2, selectedIndex)

        composeRule.onNodeWithTag("tab_calls").performClick()
        assertEquals(3, selectedIndex)
    }

    @Test
    fun `redesigned chat list section top bar has single expandable search, overflow menu, and zero camera or bell clutter`() {
        var contactsTriggered = false
        var searchExpanded by mutableStateOf(false)
        var query by mutableStateOf("")

        composeRule.setContent {
            WesalTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    WesalSectionTopBar(
                        title = "وصال",
                        isBrandTitle = true,
                        searchEnabled = true,
                        isSearchExpanded = searchExpanded,
                        onSearchExpandedChange = { searchExpanded = it },
                        searchQuery = query,
                        onSearchQueryChange = { query = it },
                        searchPlaceholder = "بحث في الدردشات…",
                        searchTestTag = "chats_search_input",
                        overflowActions = listOf(
                            TopBarOverflowAction("جهات الاتصال", Icons.Rounded.Contacts) {
                                contactsTriggered = true
                            }
                        ),
                    )
                }
            }
        }

        composeRule.onNodeWithText("وصال").assertIsDisplayed()
        composeRule.onNodeWithTag("topbar_camera_button").assertDoesNotExist()
        composeRule.onNodeWithTag("topbar_notifications_button").assertDoesNotExist()
        composeRule.onNodeWithTag("chats_search_input").assertDoesNotExist()

        composeRule.onNodeWithTag("topbar_overflow_button").performClick()
        composeRule.onNodeWithText("جهات الاتصال").performClick()
        assertTrue(contactsTriggered)

        composeRule.onNodeWithTag("topbar_search_button").performClick()
        assertTrue(searchExpanded)
        composeRule.onNodeWithTag("chats_search_input").assertIsDisplayed()
        composeRule.onNodeWithTag("chats_search_input").performTextInput("أحمد")
        assertEquals("أحمد", query)

        composeRule.onNodeWithTag("wesal_search_clear_button").performClick()
        assertEquals("", query)

        composeRule.onNodeWithTag("topbar_search_collapse_button").performClick()
        assertFalse(searchExpanded)
        composeRule.onNodeWithTag("topbar_search_button").assertIsDisplayed()
    }

    @Test
    fun `settings and subscreen toolbars enforce back navigation and clean context actions`() {
        var settingsBackClicked = false
        var subScreenBackClicked = false
        var createStoryClicked = false
        var convSearchExpanded by mutableStateOf(false)
        var convQuery by mutableStateOf("")
        var selectionMode by mutableStateOf(false)

        composeRule.setContent {
            WesalTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    androidx.compose.foundation.layout.Column {
                        WesalSectionTopBar(
                            title = "الإعدادات",
                            onBack = { settingsBackClicked = true },
                        )
                        WesalSectionTopBar(
                            title = "التحديثات",
                            actions = {
                                WesalActionIconButton(
                                    icon = Icons.Rounded.AddCircleOutline,
                                    contentDescription = "إضافة قصة",
                                    onClick = { createStoryClicked = true },
                                    modifier = Modifier.testTag("status_create_button"),
                                )
                            },
                            overflowActions = listOf(
                                TopBarOverflowAction("أرشيف القصص", Icons.Rounded.Archive) {}
                            ),
                        )
                        WesalSubScreenTopBar(
                            title = "جهات الاتصال",
                            onBack = { subScreenBackClicked = true },
                        )
                        WesalConversationHeader(
                            isSelectionMode = selectionMode,
                            isSearchExpanded = convSearchExpanded,
                            searchQuery = convQuery,
                            onSearchQueryChange = { convQuery = it },
                            onCollapseSearch = { convSearchExpanded = false },
                            selectionContent = { Text("1 محدد") },
                            normalContent = { Text("سارة") },
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithTag("topbar_back_button").performClick()
        assertTrue(settingsBackClicked)

        composeRule.onNodeWithTag("status_create_button").performClick()
        assertTrue(createStoryClicked)

        composeRule.onNodeWithTag("subscreen_back_button").performClick()
        assertTrue(subScreenBackClicked)

        composeRule.onNodeWithText("سارة").assertIsDisplayed()
        convSearchExpanded = true
        composeRule.onNodeWithTag("in_chat_search_input").assertIsDisplayed()
        selectionMode = true
        composeRule.onNodeWithText("1 محدد").assertIsDisplayed()
    }

    @Test
    fun `stories support text, photo, and video types and render text story viewer`() {
        assertEquals(listOf(StatusType.TEXT, StatusType.IMAGE, StatusType.VIDEO), StatusType.entries.toList())
        assertEquals(StatusType.TEXT, StatusType.fromRaw("TEXT"))
        assertEquals(StatusType.IMAGE, StatusType.fromRaw("UNKNOWN_TYPE"))
        assertEquals(CallType.VIDEO, CallType.fromRaw("VIDEO"))
        assertEquals(CallStatus.ACTIVE, CallStatus.fromRaw("ACTIVE"))
        assertEquals(6, CallFilter.entries.size)

        val group = AuthorStatusGroup(
            authorId = "u1",
            authorName = "أحمد",
            authorColorIndex = 0,
            statuses = listOf(
                StatusItem(
                    id = "s1",
                    authorId = "u1",
                    authorName = "أحمد",
                    type = StatusType.TEXT.name,
                    caption = "صباح الخير جميعاً",
                    backgroundPreset = "EMERALD",
                    createdAt = Timestamp.now(),
                )
            ),
            hasUnseen = true,
        )

        composeRule.setContent {
            WesalTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    StatusStoryViewerDialog(
                        group = group,
                        currentUserId = "u1",
                        onMarkViewed = {},
                        onDelete = {},
                        onDismiss = {},
                    )
                }
            }
        }

        composeRule.onNodeWithText("أحمد").assertIsDisplayed()
        composeRule.onNodeWithText("صباح الخير جميعاً").assertIsDisplayed()
    }

    @Test
    fun `guest shell navigates all 4 active tabs and opens local text status composer`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = ThemePreferencesRepository(context)
        runBlocking { prefs.saveGuestState("") }

        composeRule.setContent {
            WesalTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    GuestAppShell(
                        themePreferencesRepository = prefs,
                        onExitGuest = {},
                        onGoogleSignInSuccess = {},
                    )
                }
            }
        }

        composeRule.onNodeWithText("الرسائل المحفوظة").assertIsDisplayed()
        composeRule.onNodeWithTag("guest_chats_search_input").assertDoesNotExist()
        composeRule.onNodeWithTag("topbar_search_button").performClick()
        composeRule.onNodeWithTag("guest_chats_search_input").assertIsDisplayed()
        composeRule.onNodeWithTag("topbar_search_collapse_button").performClick()

        composeRule.onNodeWithTag("tab_status").performClick()
        composeRule.onNodeWithText("نشر حالة نصية").assertIsDisplayed()
        composeRule.onNodeWithText("نشر حالة نصية").performClick()
        composeRule.onNodeWithText("حالة نصية محلية جديدة").assertIsDisplayed()
        composeRule.onNodeWithText("إلغاء").performClick()

        composeRule.onNodeWithTag("tab_communities").performClick()
        composeRule.onNodeWithText("المجتمعات والقنوات").assertIsDisplayed()
        composeRule.onNodeWithTag("tab_calls").assertDoesNotExist()
        composeRule.onNodeWithTag("tab_settings").performClick()
        composeRule.onNodeWithText("ضيف وصال").assertIsDisplayed()
    }

    @Test
    fun `live directory name overrides stale chat name and respects photo privacy`() {
        val visiblePeer = DirectoryUser(
            uid = "u2",
            displayName = "سارة المحمد",
            photoBase64 = "abc123",
            showPhoto = true,
        )
        val hiddenPeer = DirectoryUser(
            uid = "u3",
            displayName = "خالد",
            photoBase64 = "secret_img",
            showPhoto = false,
        )
        val chat = Chat(
            id = "c1",
            type = ChatType.DIRECT.name,
            participantIds = listOf("u1", "u2"),
            participantNames = mapOf("u1" to "أنا", "u2" to "اسم قديم"),
        )
        assertEquals("سارة المحمد", chat.displayTitle("u1", mapOf("u2" to visiblePeer)))
        assertEquals("abc123", visiblePeer.visiblePhotoBase64())
        assertNull(hiddenPeer.visiblePhotoBase64())
    }

    @Test
    fun `datastore saves and clears chat drafts and tracks read notifications`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = ThemePreferencesRepository(context)

        prefs.saveChatDraft("chat_42", "مسودة رسالة تجربة")
        assertEquals("مسودة رسالة تجربة", prefs.allDraftsFlow.first()["chat_42"])

        prefs.clearChatDraft("chat_42")
        assertFalse(prefs.allDraftsFlow.first().containsKey("chat_42"))

        prefs.markNotificationRead("notif_1")
        prefs.markAllNotificationsRead(listOf("notif_2", "notif_3"))
        val readIds = prefs.readNotificationIdsFlow.first()
        assertTrue("notif_1" in readIds)
        assertTrue("notif_2" in readIds)
        assertTrue("notif_3" in readIds)
    }

    @Test
    fun `bookmark and notification models parse types and timestamps cleanly`() {
        assertEquals(AppNotificationType.CALL, AppNotificationType.fromRaw("CALL"))
        assertEquals(AppNotificationType.STORY, AppNotificationType.fromRaw("STORY"))
        assertEquals(AppNotificationType.SYSTEM, AppNotificationType.fromRaw("UNKNOWN"))

        val notif = AppNotification(
            id = "n1",
            type = AppNotificationType.MESSAGE.name,
            title = "أحمد",
            body = "مرحباً",
            timestampMillis = 1730000000000L,
        )
        assertEquals(1730000000000L, notif.effectiveTimeMillis())

        val bookmark = BookmarkedMessage(
            id = "chat1_msg1",
            chatId = "chat1",
            messageId = "msg1",
            senderName = "أحمد",
            previewText = "موعدنا غداً",
        )
        assertEquals("chat1", bookmark.chatId)
        assertEquals("msg1", bookmark.messageId)
    }

    @Test
    fun `username setup screen validates short, taken, and available handles and triggers callbacks`() {
        var reservedUsername = ""
        var signOutClicked = false
        var completed = false

        composeRule.setContent {
            WesalTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    UsernameSetupScreen(
                        initialDisplayName = "أحمد العراقي",
                        initialAbout = "متاح على وصال",
                        onCheckAvailability = { candidate ->
                            if (candidate.equals("taken_user", ignoreCase = true)) {
                                UsernameAvailability.Taken("taken_user")
                            } else {
                                UsernameAvailability.Available(candidate, candidate.lowercase())
                            }
                        },
                        onReserveProfile = { username, _, _ ->
                            reservedUsername = username
                            Result.success(username)
                        },
                        onSignOut = { signOutClicked = true },
                        onCompleted = { completed = true },
                    )
                }
            }
        }

        // Initially disabled
        composeRule.onNodeWithTag("username_setup_submit_button").assertIsNotEnabled()

        // Short invalid input
        composeRule.onNodeWithTag("username_setup_input").performTextInput("ab")
        composeRule.onNodeWithTag("username_availability_invalid").assertIsDisplayed()
        composeRule.onNodeWithTag("username_setup_submit_button").assertIsNotEnabled()

        // Taken username keeps submit disabled
        composeRule.onNodeWithTag("username_setup_input").performTextClearance()
        composeRule.onNodeWithTag("username_setup_input").performTextInput("taken_user")
        composeRule.mainClock.advanceTimeBy(450L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("username_availability_taken").assertIsDisplayed()
        composeRule.onNodeWithTag("username_setup_submit_button").assertIsNotEnabled()

        // Available username enables submit and reserves handle
        composeRule.onNodeWithTag("username_setup_input").performTextClearance()
        composeRule.onNodeWithTag("username_setup_input").performTextInput("ahmed_iraq")
        composeRule.mainClock.advanceTimeBy(450L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("username_availability_available").assertIsDisplayed()
        composeRule.onNodeWithTag("username_setup_submit_button").performScrollTo()
        composeRule.onNodeWithTag("username_setup_submit_button").assertIsEnabled()
        composeRule.onNodeWithTag("username_setup_submit_button").performClick()
        composeRule.waitForIdle()
        assertEquals("ahmed_iraq", reservedUsername)
        assertTrue(completed)

        // Sign out button
        composeRule.onNodeWithTag("username_setup_signout_button").performScrollTo()
        composeRule.onNodeWithTag("username_setup_signout_button").performClick()
        assertTrue(signOutClicked)
    }

    @Test
    fun `username lookup result panel renders not found, error retry, and found actions cleanly`() {
        var lookupState by mutableStateOf<UsernameLookupState>(UsernameLookupState.NotFound("unknown_user"))
        var retried = false
        var messagedUid = ""
        var profiledUid = ""
        var savedUid = ""

        val samplePeer = DirectoryUser(
            uid = "uid_ahmed",
            displayName = "أحمد",
            username = "ahmed_iraq",
            normalizedUsername = "ahmed_iraq",
            about = "مطور تطبيقات",
        )

        composeRule.setContent {
            WesalTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    UsernameLookupResultPanel(
                        state = lookupState,
                        currentUserId = "uid_me",
                        savedIds = emptySet(),
                        onOpenProfile = { profiledUid = it.uid },
                        onStartChat = { messagedUid = it.uid },
                        onToggleSave = { savedUid = it.uid },
                        onRetry = { retried = true },
                    )
                }
            }
        }

        composeRule.onNodeWithTag("username_lookup_not_found").assertIsDisplayed()

        lookupState = UsernameLookupState.Error("فشل الاتصال", "ahmed_iraq")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("username_lookup_error").assertIsDisplayed()
        composeRule.onNodeWithText("إعادة").performClick()
        assertTrue(retried)

        lookupState = UsernameLookupState.Found(
            user = samplePeer,
            normalizedQuery = "ahmed_iraq",
            suggestions = listOf(
                DirectoryUser(
                    uid = "uid_ahmed_2",
                    displayName = "أحمد الثاني",
                    username = "ahmed_dev",
                    normalizedUsername = "ahmed_dev",
                    about = "مهندس برمجيات",
                )
            ),
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("username_lookup_result_card").assertIsDisplayed()
        composeRule.onNodeWithText("@ahmed_iraq").assertIsDisplayed()
        composeRule.onNodeWithText("@ahmed_dev").assertIsDisplayed()
        composeRule.onNodeWithTag("username_lookup_message_button").performClick()
        assertEquals("uid_ahmed", messagedUid)
        composeRule.onNodeWithTag("username_lookup_profile_button").performClick()
        assertEquals("uid_ahmed", profiledUid)
        composeRule.onNodeWithTag("username_lookup_save_button").performClick()
        assertEquals("uid_ahmed", savedUid)

        lookupState = UsernameLookupState.Suggestions(
            users = listOf(samplePeer),
            normalizedQuery = "ah",
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("username_lookup_suggestions_list").assertIsDisplayed()
        composeRule.onNodeWithText("@ahmed_iraq").assertIsDisplayed()
    }

    @Test
    fun `glassMessageBubble displays inline translation separately while preserving original text`() {
        var selectedLang = "العربية"
        var copiedText = ""
        var dismissed = false
        val msg = Message(
            id = "m_tr_1",
            chatId = "c1",
            senderId = "u2",
            senderName = "سارة",
            type = MessageType.TEXT.name,
            text = "Hello team, meeting is at 4 PM",
            createdAt = Timestamp.now(),
        )

        composeRule.setContent {
            WesalTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    GlassMessageBubble(
                        message = msg,
                        isMine = false,
                        isGroupChat = false,
                        currentUserId = "u1",
                        selectionMode = false,
                        isSelected = false,
                        isHighlighted = false,
                        playbackState = PlaybackState(),
                        onToggleAudio = {},
                        onOpenImage = {},
                        onOpenFile = {},
                        onReplySwipe = {},
                        onReplyPreviewClick = {},
                        onReactionClick = {},
                        onLongClick = {},
                        onSelectToggle = {},
                        translationState = MessageTranslationUiState(
                            targetLang = "العربية",
                            translatedText = "مرحباً بالفريق، الاجتماع الساعة ٤ مساءً",
                            isLoading = false,
                        ),
                        onChangeTranslationLang = { selectedLang = it },
                        onCopyTranslation = { copiedText = it },
                        onDismissTranslation = { dismissed = true },
                    )
                }
            }
        }

        // Original text stays untouched inside its bubble
        composeRule.onNodeWithText("Hello team, meeting is at 4 PM").assertIsDisplayed()
        // Separate inline translation sub-card renders below
        composeRule.onNodeWithTag("translated_bubble_m_tr_1").assertIsDisplayed()
        composeRule.onNodeWithText("مرحباً بالفريق، الاجتماع الساعة ٤ مساءً").assertIsDisplayed()

        composeRule.onNodeWithTag("translate_lang_chip_الفرنسية").performClick()
        assertEquals("الفرنسية", selectedLang)

        composeRule.onNodeWithTag("copy_translation_m_tr_1").performClick()
        assertEquals("مرحباً بالفريق، الاجتماع الساعة ٤ مساءً", copiedText)

        composeRule.onNodeWithTag("dismiss_translation_m_tr_1").performClick()
        assertTrue(dismissed)
    }

    @Test
    fun `audio bubble renders playback controls and gates smart transcription behind ai opt-in`() {
        var aiOptIn by mutableStateOf(false)
        var speedClicked = false
        var transcribeClicked = false
        val audioMsg = Message(
            id = "m_aud_1",
            chatId = "c1",
            senderId = "u2",
            senderName = "سارة",
            type = MessageType.AUDIO.name,
            mediaBase64 = "ZmFrZV9hdWRpbw==",
            durationMs = 8_500L,
            waveform = listOf(12, 34, 65, 90, 48, 22),
            createdAt = Timestamp.now(),
        )

        composeRule.setContent {
            WesalTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    GlassMessageBubble(
                        message = audioMsg,
                        isMine = false,
                        isGroupChat = false,
                        currentUserId = "u1",
                        selectionMode = false,
                        isSelected = false,
                        isHighlighted = false,
                        playbackState = PlaybackState(playingMessageId = "m_aud_1", isPlaying = true, speed = 1.5f),
                        onToggleAudio = {},
                        onOpenImage = {},
                        onOpenFile = {},
                        onReplySwipe = {},
                        onReplyPreviewClick = {},
                        onReactionClick = {},
                        onLongClick = {},
                        onSelectToggle = {},
                        onCycleAudioSpeed = { speedClicked = true },
                        voiceTranscriptState = null,
                        aiOptInEnabled = aiOptIn,
                        onTranscribeAudio = { transcribeClicked = true },
                    )
                }
            }
        }

        composeRule.onNodeWithTag("audio_play_button_m_aud_1").assertIsDisplayed()
        composeRule.onNodeWithTag("audio_speed_button_m_aud_1").assertIsDisplayed().performClick()
        assertTrue(speedClicked)
        composeRule.onNodeWithTag("audio_download_button_m_aud_1").assertIsDisplayed()
        composeRule.onNodeWithTag("audio_transcribe_button_m_aud_1").assertDoesNotExist()

        aiOptIn = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("audio_transcribe_button_m_aud_1").assertIsDisplayed().performClick()
        assertTrue(transcribeClicked)
    }

    @Test
    fun `scheduleMessageDialog includes custom date time option alongside quick presets`() {
        var scheduledText = ""
        composeRule.setContent {
            WesalTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    ScheduleMessageDialog(
                        initialText = "موعد المراجعة غداً",
                        onSchedule = { txt, _ -> scheduledText = txt },
                        onDismiss = {},
                    )
                }
            }
        }

        composeRule.onNodeWithTag("schedule_custom_datetime_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("confirm_schedule_message_button").performScrollTo().performClick()
        assertEquals("موعد المراجعة غداً", scheduledText)
    }

    @Test
    fun `datastore persists call settings preferences`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = ThemePreferencesRepository(context)

        assertFalse(prefs.callDefaultVideoFlow.first())
        assertTrue(prefs.callAlertsEnabledFlow.first())
        assertFalse(prefs.callSpeakerDefaultFlow.first())

        prefs.setCallDefaultVideo(true)
        prefs.setCallAlertsEnabled(false)
        prefs.setCallSpeakerDefault(true)

        assertTrue(prefs.callDefaultVideoFlow.first())
        assertFalse(prefs.callAlertsEnabledFlow.first())
        assertTrue(prefs.callSpeakerDefaultFlow.first())
    }

    @Test
    fun `section top bar organizes section overflow items cleanly in RTL`() {
        var callSettingsClicked = false
        var missedFilterClicked = false

        composeRule.setContent {
            WesalTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    WesalSectionTopBar(
                        title = "المكالمات",
                        searchEnabled = true,
                        isSearchExpanded = false,
                        onSearchExpandedChange = {},
                        searchQuery = "",
                        onSearchQueryChange = {},
                        overflowActions = listOf(
                            TopBarOverflowAction("المكالمات الفائتة", Icons.Rounded.Call) {
                                missedFilterClicked = true
                            },
                            TopBarOverflowAction("إعدادات المكالمات", Icons.Rounded.Settings) {
                                callSettingsClicked = true
                            },
                        ),
                    )
                }
            }
        }

        composeRule.onNodeWithText("المكالمات").assertIsDisplayed()
        composeRule.onNodeWithTag("topbar_overflow_button").performClick()
        composeRule.onNodeWithText("المكالمات الفائتة").performClick()
        assertTrue(missedFilterClicked)

        composeRule.onNodeWithTag("topbar_overflow_button").performClick()
        composeRule.onNodeWithText("إعدادات المكالمات").performClick()
        assertTrue(callSettingsClicked)
    }

    @Test
    fun `auth screen displays brand hero, capability pills, google sign-in, and guest mode`() {
        var guestEntered = false
        composeRule.setContent {
            WesalTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    AuthScreen(
                        onAuthSuccess = {},
                        onGuestSignIn = { guestEntered = true },
                        allowAutoSignIn = false,
                    )
                }
            }
        }

        composeRule.onNodeWithText("مراسلة فورية").assertIsDisplayed()
        composeRule.onNodeWithText("رسائل صوتية نقية").assertIsDisplayed()
        composeRule.onNodeWithText("معرّف @username").assertIsDisplayed()
        composeRule.onNodeWithTag("google_sign_in_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("guest_sign_in_button").performScrollTo().assertIsDisplayed().performClick()
        assertTrue(guestEntered)
    }

    @Test
    fun `profile badge icon and framed avatar render active presets and fullscreen viewer closes cleanly`() {
        var activeBadge by mutableStateOf(ProfileBadgePreset.VERIFIED_CHECK)
        var showViewer by mutableStateOf(true)

        composeRule.setContent {
            WesalTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    androidx.compose.foundation.layout.Column {
                        WesalAvatar(
                            name = "سارة العلي",
                            size = 64.dp,
                            online = true,
                            framePreset = AvatarFramePreset.AURORA_PRISM,
                            modifier = Modifier.testTag("framed_avatar_sample"),
                        )
                        WesalProfileBadgeIcon(
                            badge = activeBadge,
                            badgeTestTag = "active_profile_badge",
                        )
                        if (showViewer) {
                            FullscreenAvatarViewerDialog(
                                displayName = "سارة العلي",
                                username = "sara_ali",
                                photoBase64 = null,
                                badge = ProfileBadgePreset.PREMIUM_STAR,
                                frame = AvatarFramePreset.ROYAL_GOLD,
                                onDismiss = { showViewer = false },
                            )
                        }
                    }
                }
            }
        }

        composeRule.onNodeWithTag("framed_avatar_sample").assertIsDisplayed()
        composeRule.onNodeWithTag("active_profile_badge").assertIsDisplayed()
        composeRule.onNodeWithText("سارة العلي").assertIsDisplayed()
        composeRule.onNodeWithText("@sara_ali").assertIsDisplayed()

        // Close fullscreen viewer via its close button
        composeRule.onNodeWithTag("fullscreen_avatar_close_button").performClick()
        composeRule.waitForIdle()
        assertFalse(showViewer)

        // Switching to NONE removes the badge cleanly
        activeBadge = ProfileBadgePreset.NONE
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("active_profile_badge").assertDoesNotExist()
    }

    @Test
    fun `datastore persists cached auth session, guest mode snapshot, and last backup metadata`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = ThemePreferencesRepository(context)

        val user = PrivateUser(
            uid = "uid_persist_1",
            displayName = "ليلى",
            username = "layla_k",
            normalizedUsername = "layla_k",
            email = "layla@example.com",
            profileBadge = ProfileBadgePreset.VERIFIED_CHECK.name,
            avatarFrame = AvatarFramePreset.ROYAL_GOLD.name,
            profileTheme = ProfileThemePreset.MIDNIGHT_AURORA.name,
        )
        prefs.saveCachedAuthSession(user)
        val cached = prefs.cachedSessionFlow.first()
        assertEquals("uid_persist_1", cached?.uid)
        assertEquals("layla_k", cached?.normalizedUsername)
        assertEquals(ProfileBadgePreset.VERIFIED_CHECK.name, cached?.profileBadge)

        prefs.setGuestModeActive(true)
        prefs.saveGuestState("""{"chats":[{"id":"g1","title":"مفكرتي"}],"messages":[],"statuses":[]}""")
        assertTrue(prefs.guestModeActiveFlow.first())
        assertTrue(prefs.guestStateFlow.first().contains("مفكرتي"))

        prefs.setLastBackupMeta(millis = 1_700_000_000_000L, backupType = "AUTO", chatCount = 4, messageCount = 92)
        val meta = prefs.lastBackupMetaFlow.first()
        assertEquals("AUTO", meta.backupType)
        assertEquals(4, meta.chatCount)
        assertEquals(92, meta.messageCount)

        prefs.clearCachedAuthSession()
        prefs.setGuestModeActive(false)
        prefs.saveGuestState("")
        assertEquals(null, prefs.cachedSessionFlow.first())
    }

    @Test
    fun `backupPayloadCodec chunks large payloads under limit and roundtrips guest snapshot`() {
        val contacts = listOf(
            ContactRecord(uid = "peer1", displayName = "سارة", username = "sara", normalizedUsername = "sara")
        )
        val chats = listOf(
            Chat(
                id = "alice_peer1",
                type = ChatType.DIRECT.name,
                title = "سارة",
                participantIds = listOf("alice", "peer1"),
                participantNames = mapOf("alice" to "أحمد", "peer1" to "سارة"),
                lastMessageText = "مرحباً",
            )
        )
        val messages = (1..25).map { idx ->
            Message(
                id = "m_$idx",
                chatId = "alice_peer1",
                senderId = if (idx % 2 == 0) "alice" else "peer1",
                senderName = if (idx % 2 == 0) "أحمد" else "سارة",
                participantIds = listOf("alice", "peer1"),
                type = MessageType.TEXT.name,
                text = "رسالة اختبار رقم $idx " + "محتوى ".repeat(15),
                createdAt = Timestamp(1_700_000_000L + idx, 0),
            )
        }
        val chunks = BackupPayloadCodec.buildChunks(
            contacts = contacts,
            chats = chats,
            messagesByChat = mapOf("alice_peer1" to messages),
            maxChunkChars = 2_000,
        )
        assertTrue(chunks.size > 1)
        chunks.forEach { chunk ->
            assertTrue(chunk.payloadJson.length <= 2_100)
        }

        val decoded = BackupPayloadCodec.decodeChunks(chunks.map { it.payloadJson })
        assertEquals(1, decoded.contacts.size)
        assertEquals("sara", decoded.contacts.first().username)
        assertEquals(1, decoded.chats.size)
        assertEquals("alice_peer1", decoded.chats.first().id)
        assertEquals(25, decoded.messages.size)
        assertEquals("m_1", decoded.messages.first().id)
        assertEquals("m_25", decoded.messages.last().id)

        val guestStatuses = listOf(
            StatusItem(
                id = "gs_1",
                authorId = "local_guest",
                authorName = "ضيف",
                type = StatusType.IMAGE.name,
                caption = "قصة محلية",
            )
        )
        val encodedGuest = BackupPayloadCodec.encodeGuestState(chats, messages.take(2), guestStatuses)
        val decodedGuest = BackupPayloadCodec.decodeGuestState(encodedGuest)
        assertEquals(1, decodedGuest.chats.size)
        assertEquals(2, decodedGuest.messages.size)
        assertEquals(1, decodedGuest.statuses.size)
        assertEquals("قصة محلية", decodedGuest.statuses.first().caption)
    }

    @Test
    fun `cloud backup cards, progress banner, and non-destructive merge dialog display full backup metadata`() {
        var showConfirm by mutableStateOf(false)
        var confirmedMerge = false
        var dismissedBanner = false

        val backup = BackupRecord(
            id = "bk_auto_1",
            backupType = "AUTO",
            chatCount = 6,
            messageCount = 148,
            contactCount = 9,
            folderCount = 3,
            chunkCount = 2,
            profileBadge = ProfileBadgePreset.PREMIUM_STAR.name,
            profileTheme = ProfileThemePreset.EMERALD_GOLD.name,
        )

        composeRule.setContent {
            WesalTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    androidx.compose.foundation.layout.Column {
                        CloudBackupProgressBanner(
                            state = BackupProgressState.BackingUp("جاري حفظ الرسائل…", 3, 5),
                            onDismiss = { dismissedBanner = true },
                        )
                        CloudBackupRecordCard(
                            backup = backup,
                            busy = false,
                            onRestoreClick = { showConfirm = true },
                            onDeleteClick = {},
                        )
                        if (showConfirm) {
                            RestoreBackupConfirmDialog(
                                backup = backup,
                                onConfirm = { confirmedMerge = true; showConfirm = false },
                                onDismiss = { showConfirm = false },
                            )
                        }
                    }
                }
            }
        }

        composeRule.onNodeWithTag("backup_progress_card").assertIsDisplayed()
        composeRule.onNodeWithText("جاري حفظ الرسائل…").assertIsDisplayed()
        composeRule.onNodeWithText("تلقائية").assertIsDisplayed()
        composeRule.onNodeWithText("6 محادثات • 148 رسالة • 9 جهة • 3 مجلد").assertIsDisplayed()

        composeRule.onNodeWithTag("restore_backup_bk_auto_1").performClick()
        composeRule.onNodeWithTag("restore_confirm_button").assertIsDisplayed().performClick()
        assertTrue(confirmedMerge)
        assertFalse(dismissedBanner)
    }

    @Test
    fun `userProfileContent displays avatar, display name, and status and saves edits`() {
        var savedName = ""
        var savedStatus = ""
        var savedPresence: PresenceStatus? = null
        var savedCustomStatus = ""
        var savedClearAvatar = false

        val sampleUser = PrivateUser(
            uid = "uid_profile_1",
            displayName = "نور الهدى",
            username = "noor_huda",
            normalizedUsername = "noor_huda",
            about = "متصلة دائماً",
            photoUrl = "https://firebasestorage.googleapis.com/v0/b/demo/o/avatars%2Fuid_profile_1%2Favatar.jpg",
            presenceStatus = PresenceStatus.AVAILABLE.name,
            customStatusText = "في المكتب",
            profileBadge = ProfileBadgePreset.VERIFIED_CHECK.name,
            avatarFrame = AvatarFramePreset.AURORA_PRISM.name,
        )

        composeRule.setContent {
            WesalTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    UserProfileContent(
                        profileState = UiState.Success(sampleUser),
                        saveState = UserProfileSaveState.Idle,
                        onBack = {},
                        onSaveProfile = { name, statusBio, presence, customStatus, _, clearAvatar, onSaved ->
                            savedName = name
                            savedStatus = statusBio
                            savedPresence = presence
                            savedCustomStatus = customStatus
                            savedClearAvatar = clearAvatar
                            onSaved()
                        },
                    )
                }
            }
        }

        composeRule.onNodeWithTag("user_profile_hero_card").assertIsDisplayed()
        composeRule.onNodeWithTag("user_profile_avatar_preview").assertIsDisplayed()
        composeRule.onNodeWithTag("user_profile_display_name_text").assertIsDisplayed()
        composeRule.onNodeWithText("@noor_huda").assertIsDisplayed()
        composeRule.onNodeWithTag("user_profile_status_bio_text").assertIsDisplayed()

        // Blank display name disables Save and displays validation error
        composeRule.onNodeWithTag("user_profile_display_name_input").performScrollTo().performTextClearance()
        composeRule.onNodeWithText("الاسم الظاهر مطلوب").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("user_profile_save_button").performScrollTo().assertIsNotEnabled()

        // Update display name, status bio, presence, custom note, and remove avatar
        composeRule.onNodeWithTag("user_profile_display_name_input").performScrollTo().performTextInput("نور العلي")
        composeRule.onNodeWithTag("user_profile_status_input").performScrollTo().performTextClearance()
        composeRule.onNodeWithTag("user_profile_status_input").performScrollTo().performTextInput("أعمل على تطبيق جديد")
        composeRule.onNodeWithTag("user_profile_presence_BUSY").performScrollTo().performClick()
        composeRule.onNodeWithTag("user_profile_custom_status_input").performScrollTo().performTextClearance()
        composeRule.onNodeWithTag("user_profile_custom_status_input").performScrollTo().performTextInput("اجتماع حتى 4")
        composeRule.onNodeWithTag("user_profile_remove_avatar_button").performScrollTo().performClick()

        composeRule.onNodeWithTag("user_profile_save_button").performScrollTo().assertIsEnabled().performClick()
        composeRule.waitForIdle()

        assertEquals("نور العلي", savedName)
        assertEquals("أعمل على تطبيق جديد", savedStatus)
        assertEquals(PresenceStatus.BUSY, savedPresence)
        assertEquals("اجتماع حتى 4", savedCustomStatus)
        assertTrue(savedClearAvatar)
    }

    @Test
    fun `userProfileContent shows live cloud storage upload progress, success, and error states`() {
        var saveState by mutableStateOf<UserProfileSaveState>(UserProfileSaveState.UploadingAvatar(0.6f))
        val sampleUser = PrivateUser(
            uid = "uid_profile_2",
            displayName = "طارق",
            username = "tariq_dev",
            normalizedUsername = "tariq_dev",
            about = "متاح على وصال",
        )

        composeRule.setContent {
            WesalTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    UserProfileContent(
                        profileState = UiState.Success(sampleUser),
                        saveState = saveState,
                        onBack = {},
                        onSaveProfile = { _, _, _, _, _, _, _ -> },
                    )
                }
            }
        }

        composeRule.onNodeWithTag("user_profile_upload_progress_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("جارٍ رفع الصورة إلى التخزين السحابي (60%)…").assertIsDisplayed()
        composeRule.onNodeWithTag("user_profile_save_button").performScrollTo().assertIsNotEnabled()

        saveState = UserProfileSaveState.Success("تم تحديث الملف الشخصي وحفظه بنجاح")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("user_profile_success_banner").performScrollTo().assertIsDisplayed()

        saveState = UserProfileSaveState.Error("تعذر رفع الصورة إلى التخزين السحابي")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("user_profile_error_banner").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `chatScreenContent renders real-time text messages with timestamps and sends new messages`() {
        val ts1 = Timestamp(Date(1730000000000L))
        val ts2 = Timestamp(Date(1730000120000L))
        val chat = Chat(
            id = "chat_rt_1",
            type = ChatType.DIRECT.name,
            participantIds = listOf("u_me", "u_peer"),
            participantNames = mapOf("u_me" to "أنا", "u_peer" to "ليلى"),
        )
        val peer = DirectoryUser(
            uid = "u_peer",
            displayName = "ليلى أحمد",
            online = true,
            showOnlineStatus = true,
        )
        var messages by mutableStateOf(
            listOf(
                Message(
                    id = "m1",
                    chatId = "chat_rt_1",
                    senderId = "u_peer",
                    senderName = "ليلى أحمد",
                    type = MessageType.TEXT.name,
                    text = "أهلاً بك في وصال!",
                    createdAt = ts1,
                    deliveredTo = listOf("u_me"),
                ),
                Message(
                    id = "m2",
                    chatId = "chat_rt_1",
                    senderId = "u_me",
                    senderName = "أنا",
                    type = MessageType.TEXT.name,
                    text = "مرحباً ليلى، كيف حالك؟",
                    createdAt = ts2,
                    deliveredTo = listOf("u_peer"),
                    readBy = listOf("u_peer"),
                ),
            ),
        )
        val sentTexts = mutableListOf<String>()
        var draftObserved = ""

        composeRule.setContent {
            WesalTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    ChatScreenContent(
                        currentUserId = "u_me",
                        chatState = UiState.Success(chat),
                        messagesState = UiState.Success(messages),
                        peerUser = peer,
                        onBack = {},
                        onDraftChanged = { draftObserved = it },
                        onSendMessage = { text, onSent ->
                            sentTexts += text
                            messages = messages + Message(
                                id = "m3",
                                chatId = "chat_rt_1",
                                senderId = "u_me",
                                senderName = "أنا",
                                type = MessageType.TEXT.name,
                                text = text,
                                createdAt = Timestamp.now(),
                            )
                            onSent()
                        },
                    )
                }
            }
        }

        composeRule.onNodeWithTag("chat_screen_title").assertIsDisplayed()
        composeRule.onNodeWithText("ليلى أحمد").assertIsDisplayed()
        composeRule.onNodeWithText("Online now").assertIsDisplayed()
        composeRule.onNodeWithTag("chat_screen_message_m1").assertIsDisplayed()
        composeRule.onNodeWithText("أهلاً بك في وصال!").assertIsDisplayed()
        composeRule.onNodeWithTag("chat_screen_time_m1").assertIsDisplayed()
        composeRule.onNodeWithText(formatTimeShort(ts1)).assertIsDisplayed()
        composeRule.onNodeWithTag("chat_screen_message_m2").assertIsDisplayed()
        composeRule.onNodeWithText("مرحباً ليلى، كيف حالك؟").assertIsDisplayed()
        composeRule.onNodeWithTag("chat_screen_time_m2").assertIsDisplayed()
        composeRule.onNodeWithText(formatTimeShort(ts2)).assertIsDisplayed()

        // Blank draft disables send button
        composeRule.onNodeWithTag("chat_screen_send_button").assertIsNotEnabled()

        // Typing text enables send button and dispatches message
        composeRule.onNodeWithTag("chat_screen_input").performTextInput("رسالة فورية جديدة")
        assertEquals("رسالة فورية جديدة", draftObserved)
        composeRule.onNodeWithTag("chat_screen_send_button").assertIsEnabled().performClick()
        composeRule.waitForIdle()

        assertEquals(listOf("رسالة فورية جديدة"), sentTexts)
        composeRule.onNodeWithTag("chat_screen_message_m3").assertIsDisplayed()
        composeRule.onNodeWithText("رسالة فورية جديدة").assertIsDisplayed()
    }

    @Test
    fun `chatScreenContent displays loading, empty, error, typing indicator, and send error states`() {
        var chatState by mutableStateOf<UiState<Chat?>>(UiState.Loading)
        var messagesState by mutableStateOf<UiState<List<Message>>>(UiState.Loading)
        var typingNames by mutableStateOf<List<String>>(emptyList())
        var sendState by mutableStateOf<ChatSendState>(ChatSendState.Idle)

        composeRule.setContent {
            WesalTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    ChatScreenContent(
                        currentUserId = "u_me",
                        chatState = chatState,
                        messagesState = messagesState,
                        typingNames = typingNames,
                        sendState = sendState,
                        onBack = {},
                        onSendMessage = { _, _ -> },
                    )
                }
            }
        }

        composeRule.onNodeWithTag("chat_screen_loading").assertIsDisplayed()

        chatState = UiState.Success(
            Chat(
                id = "chat_rt_empty",
                type = ChatType.DIRECT.name,
                participantIds = listOf("u_me", "u_peer"),
                participantNames = mapOf("u_me" to "أنا", "u_peer" to "عمر"),
            ),
        )
        messagesState = UiState.Success(emptyList())
        typingNames = listOf("عمر")
        sendState = ChatSendState.Error("تعذر إرسال الرسالة")
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("chat_screen_empty").assertIsDisplayed()
        composeRule.onNodeWithTag("chat_screen_typing_indicator").assertIsDisplayed()
        composeRule.onNodeWithTag("chat_screen_send_error").assertIsDisplayed()

        messagesState = UiState.Error("فشل الاتصال بـ Firestore")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("chat_screen_error").assertIsDisplayed()
    }

    @Test
    fun `lottie raw compositions parse cleanly and status pills render without errors`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        listOf(
            R.raw.lottie_wesal_loading,
            R.raw.lottie_wesal_success,
            R.raw.lottie_wesal_chat_loading,
        ).forEach { resId ->
            val result = LottieCompositionFactory.fromRawResSync(context, resId)
            assertNull("Unexpected Lottie parse error for $resId", result.exception)
            assertTrue("Lottie composition should parse for $resId", result.value != null)
        }

        composeRule.setContent {
            WesalTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    androidx.compose.foundation.layout.Column {
                        WesalLottieLoadingIndicator()
                        WesalLottieSuccessBadge()
                        WesalLottieChatLoadingBadge()
                        WesalLottieStatusPill(label = "جارٍ تحميل المحادثة…", isSuccess = false)
                        WesalLottieStatusPill(label = "تم إرسال الرسالة", isSuccess = true)
                    }
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("جارٍ تحميل المحادثة…").assertIsDisplayed()
        composeRule.onNodeWithText("تم إرسال الرسالة").assertIsDisplayed()
    }
}




