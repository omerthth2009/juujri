package com.example

import android.content.Context
import android.graphics.Bitmap
import android.util.Base64
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.data.media.MediaCompressor
import com.example.data.media.PlaybackState
import com.example.data.media.VoiceNoteManager
import com.example.data.model.Message
import com.example.data.model.MessageType
import com.example.performance.WesalMemoryProfile
import com.example.performance.WesalRamTier
import com.example.ui.components.GlassMessageBubble
import com.example.ui.theme.WesalTheme
import com.google.firebase.Timestamp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.util.Date

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WesalPerformanceAndVoiceSyncTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun memoryProfile_resolvesLowStandardAndHighTiersWithAppropriateBudgets() {
        val low = WesalMemoryProfile.resolveForMetrics(
            isLowRamDevice = true,
            memoryClassMb = 128,
            largeMemoryClassMb = 256,
            maxHeapMb = 192L,
            isPowerSaveMode = false,
        )
        assertEquals(WesalRamTier.LOW, low.tier)
        assertTrue(low.coilAllowRgb565)
        assertTrue(low.reduceContinuousAnimations)
        assertEquals(30, low.initialChatWindowSize)
        assertEquals(25, low.chatChunkIncrement)

        val standard = WesalMemoryProfile.resolveForMetrics(
            isLowRamDevice = false,
            memoryClassMb = 256,
            largeMemoryClassMb = 256,
            maxHeapMb = 256L,
            isPowerSaveMode = false,
        )
        assertEquals(WesalRamTier.STANDARD, standard.tier)
        assertFalse(standard.coilAllowRgb565)
        assertFalse(standard.reduceContinuousAnimations)
        assertEquals(45, standard.initialChatWindowSize)

        val standardPowerSave = WesalMemoryProfile.resolveForMetrics(
            isLowRamDevice = false,
            memoryClassMb = 256,
            largeMemoryClassMb = 256,
            maxHeapMb = 256L,
            isPowerSaveMode = true,
        )
        assertTrue(standardPowerSave.reduceContinuousAnimations)

        val high = WesalMemoryProfile.resolveForMetrics(
            isLowRamDevice = false,
            memoryClassMb = 256,
            largeMemoryClassMb = 512,
            maxHeapMb = 512L,
            isPowerSaveMode = false,
        )
        assertEquals(WesalRamTier.HIGH, high.tier)
        assertTrue(high.mediaBitmapCacheKb > low.mediaBitmapCacheKb)
        assertTrue(high.initialChatWindowSize > low.initialChatWindowSize)
        assertTrue(high.coilMemoryPercent > low.coilMemoryPercent)
    }

    @Test
    fun mediaCompressor_configuresTierCacheAndDownsamplesBase64Bitmaps() {
        val originalMaxKb = MediaCompressor.bitmapCacheMaxSizeKb()
        try {
            MediaCompressor.configureBitmapCacheForTier(maxKb = 4096, preferRgb565 = true)
            assertEquals(4096, MediaCompressor.bitmapCacheMaxSizeKb())

            val bmp = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
            val stream = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.PNG, 100, stream)
            val b64 = Base64.encodeToString(stream.toByteArray(), Base64.NO_WRAP)

            val decoded = MediaCompressor.decodeBase64ToBitmap(b64, maxDimensionPx = 96)
            assertNotNull(decoded)
            assertTrue(
                "Expected subsampled bitmap width <= 256, got ${decoded!!.width}",
                decoded.width <= 256,
            )
            assertNotNull(MediaCompressor.getCachedBitmap(b64, maxDimensionPx = 96))
        } finally {
            MediaCompressor.configureBitmapCacheForTier(
                maxKb = originalMaxKb.coerceAtLeast(4096),
                preferRgb565 = false,
            )
        }
    }

    @Test
    fun voiceNoteManager_tracksScrubbingAndPendingSeekAcrossStates() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val voiceManager = VoiceNoteManager(context)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        try {
            // Pre-play scrub before loading starts should persist for immediate UI feedback
            voiceManager.beginScrubbing("msg_voice_1")
            voiceManager.seekToFraction("msg_voice_1", 0.65f, commit = false)
            voiceManager.endScrubbing("msg_voice_1", 0.65f)

            // Toggling playback while missing media enters loading state preserving pending seek fraction
            voiceManager.togglePlayback(
                messageId = "msg_voice_1",
                base64 = null,
                scope = scope,
                title = "اختبار",
            )
            val loadingState = voiceManager.playbackState.value
            assertEquals("msg_voice_1", loadingState.playingMessageId)
            assertEquals(0.65f, loadingState.progress, 0.01f)

            // Preview scrubbing + discard resets preview progress cleanly
            voiceManager.seekPreview(0.72f)
            assertEquals(0.72f, voiceManager.previewProgress.value, 0.01f)
            voiceManager.discardPreview()
            assertEquals(0f, voiceManager.previewProgress.value, 0.001f)
        } finally {
            voiceManager.release()
            scope.cancel()
        }
    }

    @Test
    fun audioBubbleWaveform_rtlScrubSynchronizesCallbacksAndResetsOnCompletion() {
        var playbackState by mutableStateOf(PlaybackState())
        var scrubStartCount = 0
        var scrubEndCount = 0
        var lastSeekFraction = -1f
        var lastEndFraction = -1f

        val voiceMsg = Message(
            id = "voice_sync_1",
            chatId = "chat_sync",
            senderId = "u_me",
            senderName = "أنا",
            type = MessageType.AUDIO.name,
            durationMs = 20_000L,
            waveform = List(30) { idx -> 20L + (idx % 6) * 12L },
            createdAt = Timestamp(Date(1_700_000_000_000L)),
        )

        composeRule.setContent {
            WesalTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Box(modifier = Modifier.width(360.dp)) {
                        GlassMessageBubble(
                            message = voiceMsg,
                            isMine = true,
                            isGroupChat = false,
                            currentUserId = "u_me",
                            selectionMode = false,
                            isSelected = false,
                            isHighlighted = false,
                            playbackState = playbackState,
                            onToggleAudio = {},
                            onOpenFile = {},
                            onReplySwipe = {},
                            onReplyPreviewClick = {},
                            onReactionClick = {},
                            onLongClick = {},
                            onSelectToggle = {},
                            onSeekAudio = { frac -> lastSeekFraction = frac },
                            onScrubAudioStart = { scrubStartCount++ },
                            onScrubAudioEnd = { frac ->
                                scrubEndCount++
                                lastEndFraction = frac
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }

        val waveNode = composeRule.onNodeWithTag("audio_waveform_voice_sync_1")
        // In RTL, tapping at 25% of width from the left corresponds to ~75% playback progress.
        waveNode.performTouchInput {
            click(Offset(x = width * 0.25f, y = height * 0.5f))
        }
        composeRule.waitForIdle()

        assertTrue("Expected onScrubAudioStart callback", scrubStartCount >= 1)
        assertTrue("Expected onScrubAudioEnd callback", scrubEndCount >= 1)
        assertTrue("Expected RTL tap near left to seek past midpoint, got $lastSeekFraction", lastSeekFraction > 0.55f)
        assertEquals(lastSeekFraction, lastEndFraction, 0.01f)

        waveNode.assert(
            SemanticsMatcher("RTL waveform progress > 0.55") { node ->
                val range = node.config[SemanticsProperties.ProgressBarRangeInfo]
                range.current > 0.55f
            }
        )

        // Simulate playback becoming active then completing -> displayProgress resets to 0f
        composeRule.runOnUiThread {
            playbackState = PlaybackState(
                playingMessageId = "voice_sync_1",
                isPlaying = true,
                progress = 0.85f,
                positionMs = 17_000L,
                durationMs = 20_000L,
            )
        }
        composeRule.waitForIdle()
        waveNode.assert(
            SemanticsMatcher("Active playback progress syncs to 0.85") { node ->
                val range = node.config[SemanticsProperties.ProgressBarRangeInfo]
                kotlin.math.abs(range.current - 0.85f) < 0.08f
            }
        )

        composeRule.runOnUiThread {
            playbackState = PlaybackState()
        }
        composeRule.waitForIdle()
        waveNode.assert(
            SemanticsMatcher("Completion resets scrubber progress to 0") { node ->
                val range = node.config[SemanticsProperties.ProgressBarRangeInfo]
                range.current < 0.08f
            }
        )
    }
}
