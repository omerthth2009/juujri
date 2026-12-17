package com.example

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.DonutLarge
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.DonutLarge
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.test.core.app.ApplicationProvider
import com.example.data.media.PlaybackState
import com.example.data.media.SupabaseStorageRepository
import com.example.data.media.VoiceNoteManager
import com.example.data.model.AvatarFramePreset
import com.example.data.model.Chat
import com.example.data.model.ChatType
import com.example.data.model.DirectoryUser
import com.example.data.model.Message
import com.example.data.model.MessageType
import com.example.data.model.PresenceStatus
import com.example.data.model.PrivateUser
import com.example.data.model.ProfileBadgePreset
import com.example.data.model.UiState
import com.example.data.preferences.ThemePreferencesRepository
import com.example.ui.auth.AuthScreen
import com.example.ui.components.AppearanceSettingsCard
import com.example.ui.components.DockTabItem
import com.example.ui.components.FloatingGlassBottomDock
import com.example.ui.components.FloatingGlassComposer
import com.example.ui.components.GlassMessageBubble
import com.example.ui.screens.ChatScreenContent
import com.example.ui.screens.GuestAppShell
import com.example.ui.screens.UserProfileContent
import com.example.ui.theme.AppAccentPalette
import com.example.ui.theme.BubbleStylePreset
import com.example.ui.theme.WallpaperPreset
import com.example.ui.theme.WesalTheme
import com.example.ui.viewmodel.UserProfileSaveState
import com.google.firebase.Timestamp
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WesalRedesignLayoutRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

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

    private fun assertNoOverlap(a: DpRect, b: DpRect, labelA: String, labelB: String) {
        val horizontalDisjoint = a.right <= b.left + 0.5.dp || b.right <= a.left + 0.5.dp
        val verticalDisjoint = a.bottom <= b.top + 0.5.dp || b.bottom <= a.top + 0.5.dp
        assertTrue(
            "$labelA ($a) overlaps $labelB ($b)",
            horizontalDisjoint || verticalDisjoint,
        )
    }

    private fun SemanticsNodeInteraction.assertAccessibleTouchTarget(label: String) {
        assertWidthIsAtLeast(47.5.dp)
        assertHeightIsAtLeast(47.5.dp)
        val b = getBoundsInRoot()
        assertTrue("$label touch width ${b.width} < 48dp", b.width >= 47.5.dp)
        assertTrue("$label touch height ${b.height} < 48dp", b.height >= 47.5.dp)
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp-xxhdpi")
    fun `narrow phone 320dp renders 4 bottom dock tabs cleanly in RTL without clipping or overlap`() {
        var selectedIndex by mutableIntStateOf(0)
        val items = listOf(
            DockTabItem("الدردشات", Icons.Rounded.ChatBubble, Icons.Outlined.ChatBubbleOutline, 99, "tab_chats"),
            DockTabItem("التحديثات", Icons.Rounded.DonutLarge, Icons.Outlined.DonutLarge, 0, "tab_status"),
            DockTabItem("المجتمعات", Icons.Rounded.Groups, Icons.Outlined.Groups, 0, "tab_communities"),
            DockTabItem("الإعدادات", Icons.Rounded.Settings, Icons.Outlined.Settings, 0, "tab_settings"),
        )

        composeRule.setContent {
            WesalTheme(accentPalette = AppAccentPalette.SOFT_DARK_GLASS, fontScale = 1.3f) {
                val baseDensity = LocalDensity.current
                CompositionLocalProvider(
                    LocalLayoutDirection provides LayoutDirection.Rtl,
                    LocalDensity provides Density(baseDensity.density, fontScale = 1.3f),
                ) {
                    FloatingGlassBottomDock(
                        items = items,
                        selectedIndex = selectedIndex,
                        onSelect = { selectedIndex = it },
                    )
                }
            }
        }
        composeRule.waitForIdle()

        val tags = listOf("tab_chats", "tab_status", "tab_communities", "tab_settings")
        val bounds = tags.map { tag ->
            val node = composeRule.onNodeWithTag(tag)
            node.assertIsDisplayed()
            node.assertAccessibleTouchTarget(tag)
            node.getBoundsInRoot().also { assertWithinViewportWidth(it, 320.dp, tag) }
        }
        for (i in bounds.indices) {
            for (j in i + 1 until bounds.size) {
                assertNoOverlap(bounds[i], bounds[j], tags[i], tags[j])
            }
        }
    }

    @Test
    @Config(qualifiers = "w800dp-h1280dp-xhdpi")
    fun `tablet 800dp switches GuestAppShell to NavigationRail and centers content cleanly`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = ThemePreferencesRepository(context)
        runBlocking { prefs.saveGuestState("") }

        composeRule.setContent {
            WesalTheme(accentPalette = AppAccentPalette.EMERALD_PEARL) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    GuestAppShell(
                        themePreferencesRepository = prefs,
                        onExitGuest = {},
                        onGoogleSignInSuccess = {},
                    )
                }
            }
        }
        composeRule.waitForIdle()

        val railTags = listOf("tab_chats", "tab_status", "tab_communities", "tab_settings")
        val railBounds = railTags.map { tag ->
            val node = composeRule.onNodeWithTag(tag)
            node.assertIsDisplayed()
            node.assertAccessibleTouchTarget(tag)
            node.getBoundsInRoot().also { assertWithinViewportWidth(it, 800.dp, tag) }
        }
        // In NavigationRail, items stack vertically without overlapping
        for (i in 0 until railBounds.lastIndex) {
            assertNoOverlap(railBounds[i], railBounds[i + 1], railTags[i], railTags[i + 1])
            assertTrue(
                "Expected NavigationRail vertical stacking for ${railTags[i]} and ${railTags[i + 1]}",
                railBounds[i].bottom <= railBounds[i + 1].top + 1.dp,
            )
        }

        // Local banner should be constrained cleanly inside tablet canvas
        val bannerBounds = composeRule.onNodeWithTag("guest_local_mode_banner")
            .assertIsDisplayed()
            .getBoundsInRoot()
        assertTrue(
            "Tablet banner should remain constrained <= 720dp, actual=${bannerBounds.width}",
            bannerBounds.width <= 721.dp,
        )

        // Switching tabs via NavigationRail works cleanly
        composeRule.onNodeWithTag("tab_settings").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("ضيف وصال").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp-xxhdpi")
    fun `authScreen fits narrow 320dp RTL with 1_3x font scale and accessible button touch targets`() {
        composeRule.setContent {
            WesalTheme(accentPalette = AppAccentPalette.SOFT_DARK_GLASS, fontScale = 1.3f) {
                val baseDensity = LocalDensity.current
                CompositionLocalProvider(
                    LocalLayoutDirection provides LayoutDirection.Rtl,
                    LocalDensity provides Density(baseDensity.density, fontScale = 1.3f),
                ) {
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
        googleNode.assertAccessibleTouchTarget("google_sign_in_button")
        val googleBounds = googleNode.getBoundsInRoot()
        assertWithinViewportWidth(googleBounds, 320.dp, "google_sign_in_button")

        val guestNode = composeRule.onNodeWithTag("guest_sign_in_button")
        guestNode.performScrollTo().assertIsDisplayed()
        guestNode.assertAccessibleTouchTarget("guest_sign_in_button")
        val guestBounds = guestNode.getBoundsInRoot()
        assertWithinViewportWidth(guestBounds, 320.dp, "guest_sign_in_button")

        assertNoOverlap(googleBounds, guestBounds, "google_sign_in_button", "guest_sign_in_button")
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp-xxhdpi")
    fun `userProfileContent handles long mixed Arabic English text and error empty states cleanly at 320dp`() {
        val longProfile = PrivateUser(
            uid = "u_long_1",
            displayName = "د. عبد الرحمن المحمدي — Lead Architect Wesal Messenger",
            username = "abdulrahman_wesal",
            normalizedUsername = "abdulrahman_wesal",
            about = "بناء أنظمة مراسلة سريعة وعالية الموثوقية • Building clean Messaging UI across RTL & LTR",
            presenceStatus = PresenceStatus.AVAILABLE.name,
            customStatusText = "متاح للاجتماعات التقنية اليوم الساعة 4:30 PM",
            profileBadge = ProfileBadgePreset.VERIFIED_CHECK.name,
            avatarFrame = AvatarFramePreset.AURORA_PRISM.name,
        )
        var profileState by mutableStateOf<UiState<PrivateUser?>>(UiState.Error("تعذر المزامنة مع السحابة"))

        composeRule.setContent {
            WesalTheme(accentPalette = AppAccentPalette.EMERALD_PEARL, fontScale = 1.3f) {
                val baseDensity = LocalDensity.current
                CompositionLocalProvider(
                    LocalLayoutDirection provides LayoutDirection.Rtl,
                    LocalDensity provides Density(baseDensity.density, fontScale = 1.3f),
                ) {
                    UserProfileContent(
                        profileState = profileState,
                        saveState = UserProfileSaveState.Idle,
                        onBack = {},
                        onSaveProfile = { _, _, _, _, _, _, _ -> },
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Error state retry CTA fits & has 48dp touch target
        val retryErrNode = composeRule.onNodeWithTag("user_profile_retry_button").assertIsDisplayed()
        retryErrNode.assertAccessibleTouchTarget("user_profile_retry_button(error)")
        assertWithinViewportWidth(retryErrNode.getBoundsInRoot(), 320.dp, "user_profile_retry_button(error)")

        // Empty (null user) state
        profileState = UiState.Success(null)
        composeRule.waitForIdle()
        val retryEmptyNode = composeRule.onNodeWithTag("user_profile_retry_button").assertIsDisplayed()
        retryEmptyNode.assertAccessibleTouchTarget("user_profile_retry_button(empty)")
        assertWithinViewportWidth(retryEmptyNode.getBoundsInRoot(), 320.dp, "user_profile_retry_button(empty)")

        // Loaded state with long mixed Arabic/English strings
        profileState = UiState.Success(longProfile)
        composeRule.waitForIdle()

        val heroNode = composeRule.onNodeWithTag("user_profile_hero_card").assertIsDisplayed()
        val heroBounds = heroNode.getBoundsInRoot()
        assertWithinViewportWidth(heroBounds, 320.dp, "user_profile_hero_card")

        val saveNode = composeRule.onNodeWithTag("user_profile_save_button").performScrollTo().assertIsDisplayed()
        saveNode.assertAccessibleTouchTarget("user_profile_save_button")
        assertWithinViewportWidth(saveNode.getBoundsInRoot(), 320.dp, "user_profile_save_button")
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    fun `floatingGlassComposer enforces 48dp touch targets and zero overlap in empty and typing modes`() {
        var draft by mutableStateOf("")
        composeRule.setContent {
            WesalTheme(accentPalette = AppAccentPalette.SOFT_DARK_GLASS, fontScale = 1.3f) {
                val baseDensity = LocalDensity.current
                CompositionLocalProvider(
                    LocalLayoutDirection provides LayoutDirection.Rtl,
                    LocalDensity provides Density(baseDensity.density, fontScale = 1.3f),
                ) {
                    Box(modifier = Modifier.fillMaxWidth()) {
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
                }
            }
        }
        composeRule.waitForIdle()

        val emojiBtn = composeRule.onNodeWithTag("emoji_drawer_button").assertIsDisplayed()
        val attachBtn = composeRule.onNodeWithTag("attach_media_button").assertIsDisplayed()
        val micBtn = composeRule.onNodeWithTag("record_voice_button").assertIsDisplayed()

        emojiBtn.assertAccessibleTouchTarget("emoji_drawer_button")
        attachBtn.assertAccessibleTouchTarget("attach_media_button")
        micBtn.assertAccessibleTouchTarget("record_voice_button")

        val eb = emojiBtn.getBoundsInRoot().also { assertWithinViewportWidth(it, 411.dp, "emoji") }
        val ab = attachBtn.getBoundsInRoot().also { assertWithinViewportWidth(it, 411.dp, "attach") }
        val mb = micBtn.getBoundsInRoot().also { assertWithinViewportWidth(it, 411.dp, "mic") }
        assertNoOverlap(eb, ab, "emoji", "attach")
        assertNoOverlap(ab, mb, "attach", "mic")

        composeRule.onNodeWithTag("message_text_input").performTextInput("مرحباً، اختبار مساحة الإدخال")
        composeRule.waitForIdle()

        val sendBtn = composeRule.onNodeWithTag("send_message_button").assertIsDisplayed()
        val schedBtn = composeRule.onNodeWithTag("schedule_message_button").assertIsDisplayed()
        sendBtn.assertAccessibleTouchTarget("send_message_button")
        schedBtn.assertAccessibleTouchTarget("schedule_message_button")
        val sb = sendBtn.getBoundsInRoot().also { assertWithinViewportWidth(it, 411.dp, "send") }
        val scb = schedBtn.getBoundsInRoot().also { assertWithinViewportWidth(it, 411.dp, "schedule") }
        assertNoOverlap(scb, sb, "schedule", "send")
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp-xxhdpi")
    fun `voice message bubble stays compact comparable to text bubble with no overlap on 320dp RTL`() {
        val now = Timestamp.now()
        val shortTextMsg = Message(
            id = "text_short",
            chatId = "c1",
            senderId = "u_me",
            senderName = "أنا",
            type = MessageType.TEXT.name,
            text = "مرحباً! هل الاجتماع جاهز؟",
            createdAt = now,
        )
        val audioMsg = Message(
            id = "aud_compact",
            chatId = "c1",
            senderId = "u_me",
            senderName = "أنا",
            type = MessageType.AUDIO.name,
            mediaBase64 = "ZmFrZV9hdWRpbw==",
            durationMs = 14_000L,
            waveform = listOf(18, 42, 76, 54, 88, 36, 62, 24, 50, 70),
            createdAt = now,
        )
        val longMixedTextMsg = Message(
            id = "text_long_mixed",
            chatId = "c1",
            senderId = "u_peer",
            senderName = "سارة",
            type = MessageType.TEXT.name,
            text = "تقرير Sprint #14 جاهز: تم تقليل ارتفاع الرسائل الصوتية وتحسين التباين في الوضع الليلي Dark Charcoal & Slate Indigo.",
            createdAt = now,
        )
        val imageMsg = Message(
            id = "img_16_9",
            chatId = "c1",
            senderId = "u_peer",
            senderName = "سارة",
            type = MessageType.IMAGE.name,
            width = 1600L,
            height = 900L,
            fileSizeBytes = 240_000L,
            text = "لقطة التصميم النهائية",
            createdAt = now,
        )

        composeRule.setContent {
            WesalTheme(accentPalette = AppAccentPalette.SOFT_DARK_GLASS, fontScale = 1f) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        GlassMessageBubble(
                            message = shortTextMsg,
                            isMine = true,
                            isGroupChat = false,
                            currentUserId = "u_me",
                            selectionMode = false,
                            isSelected = false,
                            isHighlighted = false,
                            playbackState = PlaybackState(),
                            onToggleAudio = {},
                            onOpenFile = {},
                            onReplySwipe = {},
                            onReplyPreviewClick = {},
                            onReactionClick = {},
                            onLongClick = {},
                            onSelectToggle = {},
                            modifier = Modifier.testTag("bubble_short_text"),
                        )
                        GlassMessageBubble(
                            message = audioMsg,
                            isMine = true,
                            isGroupChat = false,
                            currentUserId = "u_me",
                            selectionMode = false,
                            isSelected = false,
                            isHighlighted = false,
                            playbackState = PlaybackState(),
                            onToggleAudio = {},
                            onOpenFile = {},
                            onReplySwipe = {},
                            onReplyPreviewClick = {},
                            onReactionClick = {},
                            onLongClick = {},
                            onSelectToggle = {},
                            modifier = Modifier.testTag("bubble_audio"),
                        )
                        GlassMessageBubble(
                            message = longMixedTextMsg,
                            isMine = false,
                            isGroupChat = false,
                            currentUserId = "u_me",
                            selectionMode = false,
                            isSelected = false,
                            isHighlighted = false,
                            playbackState = PlaybackState(),
                            onToggleAudio = {},
                            onOpenFile = {},
                            onReplySwipe = {},
                            onReplyPreviewClick = {},
                            onReactionClick = {},
                            onLongClick = {},
                            onSelectToggle = {},
                            modifier = Modifier.testTag("bubble_long_mixed"),
                        )
                        GlassMessageBubble(
                            message = imageMsg,
                            isMine = false,
                            isGroupChat = false,
                            currentUserId = "u_me",
                            selectionMode = false,
                            isSelected = false,
                            isHighlighted = false,
                            playbackState = PlaybackState(),
                            onToggleAudio = {},
                            onOpenFile = {},
                            onReplySwipe = {},
                            onReplyPreviewClick = {},
                            onReactionClick = {},
                            onLongClick = {},
                            onSelectToggle = {},
                            modifier = Modifier.testTag("bubble_image_16_9"),
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        val textBounds = composeRule.onNodeWithTag("bubble_short_text").assertIsDisplayed().getBoundsInRoot()
        val audioBounds = composeRule.onNodeWithTag("bubble_audio").assertIsDisplayed().getBoundsInRoot()
        val longMixedBounds = composeRule.onNodeWithTag("bubble_long_mixed").assertIsDisplayed().getBoundsInRoot()
        val imageBounds = composeRule.onNodeWithTag("bubble_image_16_9").assertIsDisplayed().getBoundsInRoot()

        assertWithinViewportWidth(textBounds, 320.dp, "bubble_short_text")
        assertWithinViewportWidth(audioBounds, 320.dp, "bubble_audio")
        assertWithinViewportWidth(longMixedBounds, 320.dp, "bubble_long_mixed")
        assertWithinViewportWidth(imageBounds, 320.dp, "bubble_image_16_9")

        // Compact voice capsule must NOT occupy ~3x height of a regular message bubble
        assertTrue(
            "Voice message height ${audioBounds.height} should be <= 68.dp",
            audioBounds.height <= 68.dp,
        )
        assertTrue(
            "Voice message height ${audioBounds.height} should stay under 2x single-line text bubble ${textBounds.height}",
            audioBounds.height.value < textBounds.height.value * 2.0f,
        )

        // Audio play button must maintain 48dp accessible hit box inside compact capsule
        composeRule.onNodeWithTag("audio_play_button_aud_compact")
            .assertIsDisplayed()
            .assertAccessibleTouchTarget("audio_play_button_aud_compact")

        assertNoOverlap(textBounds, audioBounds, "bubble_short_text", "bubble_audio")
        assertNoOverlap(audioBounds, longMixedBounds, "bubble_audio", "bubble_long_mixed")
        assertNoOverlap(longMixedBounds, imageBounds, "bubble_long_mixed", "bubble_image_16_9")
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    fun `chatScreenContent and appearanceSettingsCard render cleanly in Light and Dark RTL themes`() {
        var palette by mutableStateOf(AppAccentPalette.EMERALD_PEARL)
        val chat = Chat(
            id = "chat_theme_1",
            type = ChatType.DIRECT.name,
            participantIds = listOf("u_me", "u_peer"),
            participantNames = mapOf("u_me" to "أنا", "u_peer" to "عمر"),
        )
        val messages = listOf(
            Message(
                id = "m_1",
                chatId = "chat_theme_1",
                senderId = "u_peer",
                senderName = "عمر",
                type = MessageType.TEXT.name,
                text = "التصميم الجديد واضح ومريح للعين.",
                createdAt = Timestamp.now(),
            ),
        )

        composeRule.setContent {
            WesalTheme(accentPalette = palette, fontScale = 1.2f) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        AppearanceSettingsCard(
                            wallpaperPreset = WallpaperPreset.PEARL_MINIMAL,
                            accentPalette = palette,
                            bubbleStyle = BubbleStylePreset.GLASS_PILL,
                            fontScale = 1.2f,
                            onSelectWallpaper = {},
                            onSelectAccent = { palette = it },
                            onSelectBubbleStyle = {},
                            onFontScaleChange = {},
                        )
                        Box(modifier = Modifier.weight(1f)) {
                            ChatScreenContent(
                                currentUserId = "u_me",
                                chatState = UiState.Success(chat),
                                messagesState = UiState.Success(messages),
                                onBack = {},
                                onSendMessage = { _, _ -> },
                            )
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()

        val swatchBounds = composeRule.onNodeWithTag("accent_palette_soft_dark_glass")
            .assertIsDisplayed()
            .getBoundsInRoot()
        assertWithinViewportWidth(swatchBounds, 411.dp, "accent_palette_soft_dark_glass")

        val sliderBounds = composeRule.onNodeWithTag("font_scale_slider")
            .assertIsDisplayed()
            .getBoundsInRoot()
        assertWithinViewportWidth(sliderBounds, 411.dp, "font_scale_slider")

        val backBounds = composeRule.onNodeWithTag("chat_screen_back_button")
            .assertIsDisplayed()
            .also { it.assertAccessibleTouchTarget("chat_screen_back_button") }
            .getBoundsInRoot()
        assertWithinViewportWidth(backBounds, 411.dp, "chat_screen_back_button")

        // Switch to Charcoal Dark via swatch tap and verify live re-composition cleanly
        composeRule.onNodeWithTag("accent_palette_soft_dark_glass").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("التصميم الجديد واضح ومريح للعين.").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    fun `whatsapp voice bubble supports finger scrubbing idle and active, swaps avatar to speed pill, and file bubble stays compact`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val voiceManager = VoiceNoteManager(
            context = context,
            storageRepository = SupabaseStorageRepository(
                firebaseTokenProvider = { "" },
                currentUidProvider = { "u_me" },
            ),
        )
        val now = Timestamp.now()
        val audioMsg = Message(
            id = "aud_wa_1",
            chatId = "c_wa",
            senderId = "u_me",
            senderName = "أنا",
            type = MessageType.AUDIO.name,
            mediaBase64 = "ZmFrZV9hdWRpbw==",
            durationMs = 20_000L,
            waveform = listOf(18, 45, 72, 90, 35, 66, 52, 84, 30, 62),
            createdAt = now,
        )
        val fileMsg = Message(
            id = "file_compact_1",
            chatId = "c_wa",
            senderId = "u_peer",
            senderName = "سارة",
            type = MessageType.FILE.name,
            fileName = "عقد.pdf",
            fileSizeBytes = 24_576L,
            createdAt = now,
        )
        var playbackState by mutableStateOf(PlaybackState())
        var lastSeekFraction = -1f
        var speedCycledCount = 0

        composeRule.setContent {
            WesalTheme(accentPalette = AppAccentPalette.EMERALD_PEARL, fontScale = 1f) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        GlassMessageBubble(
                            message = audioMsg,
                            isMine = true,
                            isGroupChat = false,
                            currentUserId = "u_me",
                            selectionMode = false,
                            isSelected = false,
                            isHighlighted = false,
                            playbackState = playbackState,
                            onToggleAudio = {
                                playbackState = PlaybackState(
                                    playingMessageId = audioMsg.id,
                                    isPlaying = true,
                                    progress = lastSeekFraction.coerceAtLeast(0f),
                                    positionMs = ((lastSeekFraction.coerceAtLeast(0f)) * 20_000f).toLong(),
                                    durationMs = 20_000L,
                                    speed = 1f,
                                )
                            },
                            onSeekAudio = { frac ->
                                lastSeekFraction = frac
                                voiceManager.seekToFraction(audioMsg.id, frac)
                            },
                            onCycleAudioSpeed = {
                                speedCycledCount++
                                playbackState = playbackState.copy(speed = 1.5f)
                            },
                            onOpenFile = {},
                            onReplySwipe = {},
                            onReplyPreviewClick = {},
                            onReactionClick = {},
                            onLongClick = {},
                            onSelectToggle = {},
                            modifier = Modifier.testTag("bubble_wa_audio"),
                        )
                        GlassMessageBubble(
                            message = fileMsg,
                            isMine = false,
                            isGroupChat = false,
                            currentUserId = "u_me",
                            selectionMode = false,
                            isSelected = false,
                            isHighlighted = false,
                            playbackState = PlaybackState(),
                            onToggleAudio = {},
                            onOpenFile = {},
                            onReplySwipe = {},
                            onReplyPreviewClick = {},
                            onReactionClick = {},
                            onLongClick = {},
                            onSelectToggle = {},
                            modifier = Modifier.testTag("bubble_compact_file"),
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        // 1. Voice bubble surface stays compact width & height on 411dp screen (no wide stretch)
        val audioBounds = composeRule.onNodeWithTag("message_bubble_surface_${audioMsg.id}").assertIsDisplayed().getBoundsInRoot()
        assertTrue("Voice bubble width ${audioBounds.width} should be <= 272.dp", audioBounds.width <= 272.dp)
        assertTrue("Voice bubble height ${audioBounds.height} should be <= 68.dp", audioBounds.height <= 68.dp)

        // 2. Short file bubble surface does NOT stretch to full bubbleMaxWidth (320dp+)
        val fileBounds = composeRule.onNodeWithTag("message_bubble_surface_${fileMsg.id}").assertIsDisplayed().getBoundsInRoot()
        assertTrue("Short file bubble width ${fileBounds.width} should stay compact <= 265.dp", fileBounds.width <= 265.dp)

        // 3. Idle state hides speed pill (shows sender avatar + mic badge instead)
        composeRule.onNodeWithTag("audio_speed_button_${audioMsg.id}").assertDoesNotExist()

        // 4. Finger tap/drag scrubbing on waveform works even while idle (RTL: right=start(0), left=end(1))
        val waveformNode = composeRule.onNodeWithTag("audio_waveform_${audioMsg.id}")
        waveformNode.assertIsDisplayed()
        waveformNode.performTouchInput { click(centerRight) }
        composeRule.waitForIdle()
        assertTrue("Expected RTL right tap to seek near start (<= 0.25f), got $lastSeekFraction", lastSeekFraction in 0f..0.25f)
        val afterTap = lastSeekFraction
        waveformNode.performTouchInput { swipeLeft() }
        composeRule.waitForIdle()
        assertTrue(
            "Expected horizontal swipeLeft on RTL waveform to advance fraction (> 0.7f), tap=$afterTap, drag=$lastSeekFraction",
            lastSeekFraction > 0.7f && lastSeekFraction <= 1f,
        )
        waveformNode.performTouchInput { swipeRight() }
        composeRule.waitForIdle()
        assertTrue(
            "Expected horizontal swipeRight on RTL waveform to scrub back (< 0.3f), drag=$lastSeekFraction",
            lastSeekFraction in 0f..0.3f,
        )

        // 5. Pressing play transitions to active playback and reveals speed pill
        composeRule.onNodeWithTag("audio_play_button_${audioMsg.id}").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("audio_speed_button_${audioMsg.id}").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertTrue("Expected speed cycle callback", speedCycledCount == 1)

        voiceManager.release()
    }
}
