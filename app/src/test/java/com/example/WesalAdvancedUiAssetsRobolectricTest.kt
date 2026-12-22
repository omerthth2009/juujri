package com.example

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.test.core.app.ApplicationProvider
import com.example.data.media.PlaybackState
import com.example.data.model.Message
import com.example.data.model.MessageType
import com.example.ui.components.DockTabItem
import com.example.ui.components.FloatingGlassBottomDock
import com.example.ui.components.GlassMessageBubble
import com.example.ui.components.LocalWesalInsideSkySource
import com.example.ui.components.WesalBrandLogoBadge
import com.example.ui.components.WesalMirageAuroraLayer
import com.example.ui.components.WesalRiveConnectivityIndicator
import com.example.ui.components.WesalRiveInteractiveEmptyOrb
import com.example.ui.components.WesalRiveSendStateIndicator
import com.example.ui.components.WesalRiveVoicePulse
import com.example.ui.components.WesalSkyProvider
import com.example.ui.components.WesalSkySourceContainer
import com.example.ui.components.wesalBackdropBlur
import com.example.ui.components.wesalLiquidGlassLens
import com.example.ui.theme.WesalTheme
import com.google.firebase.Timestamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WesalAdvancedUiAssetsRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun brandDrawablesAndColors_areUnifiedAcrossLauncherMonochromeNotificationAndSplash() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val brandBlue = ContextCompat.getColor(context, R.color.wesal_brand_blue)
        assertEquals("Canonical brand blue must be #FF1A3779", 0xFF1A3779.toInt(), brandBlue)

        assertNotNull(ContextCompat.getDrawable(context, R.drawable.img_launcher_aurora))
        assertNotNull(ContextCompat.getDrawable(context, R.drawable.ic_launcher_foreground))
        assertNotNull(ContextCompat.getDrawable(context, R.drawable.ic_launcher_background))
        assertNotNull(ContextCompat.getDrawable(context, R.drawable.ic_launcher_monochrome))
        assertNotNull(ContextCompat.getDrawable(context, R.drawable.ic_notification_wesal))
        assertNotNull(ContextCompat.getDrawable(context, R.mipmap.ic_launcher))
        assertNotNull(ContextCompat.getDrawable(context, R.mipmap.ic_launcher_round))
    }

    @Test
    fun lottieRawAssets_areValidJson() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val rawIds = listOf(
            R.raw.lottie_wesal_loading,
            R.raw.lottie_wesal_success,
            R.raw.lottie_wesal_chat_loading,
        )
        rawIds.forEach { resId ->
            val text = context.resources.openRawResource(resId).bufferedReader().use { it.readText() }
            assertTrue("Lottie JSON resource $resId unexpectedly empty", text.trimStart().startsWith("{"))
        }
    }

    @Test
    fun advancedComponents_brandBadge_pulseOrbs_aurora_skyIsolation_and_clusteredBubbles_composeCleanly() {
        val msg1 = Message(
            id = "m1",
            senderId = "u1",
            senderName = "أحمد",
            type = MessageType.TEXT.name,
            text = "مرحباً",
            createdAt = Timestamp.now(),
        )
        val msg2 = Message(
            id = "m2",
            senderId = "u1",
            senderName = "أحمد",
            type = MessageType.TEXT.name,
            text = "هذه رسالة مجمعة ضمن نفس السلسلة",
            createdAt = Timestamp.now(),
        )

        var insideSkyDuringBody = false
        var insideSkyDuringOverlayDock = true

        composeRule.setContent {
            WesalTheme {
                WesalSkyProvider(modifier = Modifier.fillMaxSize()) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        WesalSkySourceContainer(modifier = Modifier.fillMaxSize()) {
                            insideSkyDuringBody = LocalWesalInsideSkySource.current
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .wesalBackdropBlur(radius = 18)
                                    .wesalLiquidGlassLens(blurRadius = 18),
                            ) {
                                WesalMirageAuroraLayer(
                                    primaryGlow = Color(0xFF10B981),
                                    secondaryGlow = Color(0xFF0EA5E9),
                                    tertiaryGlow = Color(0xFF6366F1),
                                    modifier = Modifier.size(64.dp),
                                )
                                WesalBrandLogoBadge(
                                    contentDescription = "وصال",
                                    modifier = Modifier.size(72.dp),
                                )
                                WesalRiveConnectivityIndicator(isOnline = true, isSyncing = true)
                                WesalRiveVoicePulse(isRecording = true, isPlaying = false, intensity = 0.75f)
                                WesalRiveSendStateIndicator(isSending = false, sentNonce = 1)
                                WesalRiveInteractiveEmptyOrb(isError = false)
                                GlassMessageBubble(
                                    message = msg1,
                                    isMine = false,
                                    isGroupChat = true,
                                    currentUserId = "me",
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
                                    isFirstInCluster = true,
                                    isLastInCluster = false,
                                )
                                GlassMessageBubble(
                                    message = msg2,
                                    isMine = false,
                                    isGroupChat = true,
                                    currentUserId = "me",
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
                                    isFirstInCluster = false,
                                    isLastInCluster = true,
                                )
                            }
                        }

                        Box(modifier = Modifier.align(Alignment.BottomCenter)) {
                            insideSkyDuringOverlayDock = LocalWesalInsideSkySource.current
                            FloatingGlassBottomDock(
                                items = listOf(
                                    DockTabItem("الدردشات", Icons.Rounded.ChatBubble, Icons.Outlined.ChatBubbleOutline, 2, "tab_chats"),
                                    DockTabItem("الإعدادات", Icons.Rounded.Settings, Icons.Outlined.Settings, 0, "tab_settings"),
                                ),
                                selectedIndex = 0,
                                onSelect = {},
                            )
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
        assertTrue("Body should be inside Sky source scope", insideSkyDuringBody)
        assertFalse("Sibling floating dock must stay outside Sky source scope", insideSkyDuringOverlayDock)
        composeRule.onNodeWithTag("tab_chats").assertIsDisplayed()
        composeRule.onNodeWithTag("tab_settings").assertIsDisplayed()
    }
}
