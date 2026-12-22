package com.example

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.core.storage.WesalStoragePaths
import com.example.data.model.DirectoryUser
import com.example.data.model.UsernameLookupState
import com.example.data.notifications.CallNotificationActionReceiver
import com.example.data.notifications.WesalNotificationHelper
import com.example.domain.usecase.DeepLinkUsernameResolution
import com.example.domain.usecase.DeepLinkUsernameUseCase
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase1EngineeringHardeningTest {

    @Test
    fun `incoming call notification accept action uses direct MainActivity PendingIntent instead of trampoline`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)

        val callId = "call_phase1_hardening_101"
        WesalNotificationHelper.showIncomingCallNotification(
            context = app,
            callerName = "سارة",
            isVideo = true,
            callId = callId,
        )

        val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val notification = shadowOf(nm).getNotification(WesalNotificationHelper.callNotificationId(callId))
        assertNotNull(notification)

        val actions = notification!!.actions.orEmpty().toList()
        assertTrue("Expected at least accept and decline actions", actions.size >= 2)

        val acceptAction = actions.firstOrNull { action ->
            val shadowPi = shadowOf(action.actionIntent)
            shadowPi.isActivity &&
                shadowPi.savedIntent.action == WesalNotificationHelper.ACTION_ACCEPT_CALL
        }
        assertNotNull("Accept action must directly launch MainActivity via PendingIntent.getActivity", acceptAction)

        val acceptShadow = shadowOf(acceptAction!!.actionIntent)
        assertTrue(acceptShadow.isActivity)
        assertFalse(acceptShadow.isBroadcast)
        assertEquals(MainActivity::class.java.name, acceptShadow.savedIntent.component?.className)
        assertEquals(callId, acceptShadow.savedIntent.getStringExtra(WesalNotificationHelper.EXTRA_CALL_ID))
        assertTrue(acceptShadow.savedIntent.getBooleanExtra(WesalNotificationHelper.EXTRA_AUTO_ACCEPT, false))

        val declineAction = actions.firstOrNull { action ->
            val shadowPi = shadowOf(action.actionIntent)
            shadowPi.isBroadcast &&
                shadowPi.savedIntent.action == WesalNotificationHelper.ACTION_DECLINE_CALL
        }
        assertNotNull("Decline action should remain an async background BroadcastReceiver", declineAction)
        assertEquals(
            CallNotificationActionReceiver::class.java.name,
            shadowOf(declineAction!!.actionIntent).savedIntent.component?.className,
        )
    }

    @Test
    fun `wesalStoragePaths prunes stale temp files preserves non-tmp caches and caps voice cache count`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        WesalStoragePaths.clearTransientMediaCaches(app)

        val previewFile = WesalStoragePaths.voicePreviewTempFile(app).apply {
            writeText("preview")
        }
        val sharedFile = File(WesalStoragePaths.sharedFilesDir(app), "pending_share.pdf").apply {
            writeText("share")
        }
        val stagedFile = File(WesalStoragePaths.mediaCacheDir(app), "download_part.tmp").apply {
            writeText("partial")
        }
        val completedMedia = File(WesalStoragePaths.mediaCacheDir(app), "photo_cached.jpg").apply {
            writeText("image")
        }

        val voiceCacheDir = WesalStoragePaths.voiceCacheDir(app)
        repeat(45) { index ->
            File(voiceCacheDir, "voice_$index.m4a").apply {
                writeText("audio_$index")
            }
        }

        val latestMtime = listOf(previewFile, sharedFile, stagedFile, completedMedia)
            .maxOf { it.lastModified() }

        // At +2h: preview (>1h) is pruned and 45 -> 30 voice cache trim removes 15;
        // shared/staged (<24h) and completedMedia remain.
        val afterTwoHours = latestMtime + (2L * 60L * 60L * 1000L)
        val removedAt2h = WesalStoragePaths.pruneTransientMediaCaches(app, nowMs = afterTwoHours)
        assertEquals(16, removedAt2h)
        assertFalse(previewFile.exists())
        assertTrue(sharedFile.exists())
        assertTrue(stagedFile.exists())
        assertTrue(completedMedia.exists())
        assertEquals(30, voiceCacheDir.listFiles().orEmpty().size)

        // At +25h: orphaned shared upload and .tmp partial download are pruned,
        // while completed non-.tmp media_cache file is preserved.
        val afterTwentyFiveHours = latestMtime + (25L * 60L * 60L * 1000L)
        val removedAt25h = WesalStoragePaths.pruneTransientMediaCaches(app, nowMs = afterTwentyFiveHours)
        assertEquals(2, removedAt25h)
        assertFalse(sharedFile.exists())
        assertFalse(stagedFile.exists())
        assertTrue(completedMedia.exists())

        WesalStoragePaths.clearTransientMediaCaches(app)
    }

    @Test
    fun `deepLinkUsernameUseCase resolves blank self peer notFound and error paths`() = runTest {
        var called = false
        val blankUseCase = DeepLinkUsernameUseCase {
            called = true
            UsernameLookupState.NotFound(normalizedQuery = "")
        }
        val blankResult = blankUseCase.resolve("   ", currentUserId = "uid_me")
        assertFalse(called)
        assertTrue(blankResult is DeepLinkUsernameResolution.NotFound)

        val selfUseCase = DeepLinkUsernameUseCase { query ->
            UsernameLookupState.Found(
                user = DirectoryUser(uid = "uid_me", username = "me", displayName = "أنا"),
                normalizedQuery = query,
            )
        }
        assertEquals(
            DeepLinkUsernameResolution.OpenSavedMessages("uid_me"),
            selfUseCase.resolve("me", currentUserId = "uid_me"),
        )

        val peer = DirectoryUser(uid = "uid_peer", username = "noor", displayName = "نور")
        val peerUseCase = DeepLinkUsernameUseCase { query ->
            UsernameLookupState.Found(user = peer, normalizedQuery = query)
        }
        assertEquals(
            DeepLinkUsernameResolution.OpenPeerProfile(peer),
            peerUseCase.resolve("@noor", currentUserId = "uid_me"),
        )

        val notFoundUseCase = DeepLinkUsernameUseCase { query ->
            UsernameLookupState.NotFound(normalizedQuery = query)
        }
        assertEquals(
            DeepLinkUsernameResolution.NotFound("ghost"),
            notFoundUseCase.resolve("ghost", currentUserId = "uid_me"),
        )

        val errorUseCase = DeepLinkUsernameUseCase { query ->
            UsernameLookupState.Error(message = "تعذر الاتصال", lastQuery = query)
        }
        assertEquals(
            DeepLinkUsernameResolution.Error("تعذر الاتصال"),
            errorUseCase.resolve("someone", currentUserId = "uid_me"),
        )
    }
}
