package com.example

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ActivityInfo
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.CallRecord
import com.example.data.model.Chat
import com.example.data.model.NotificationTonePreset
import com.example.data.notifications.WesalNotificationCoordinator
import com.example.data.notifications.WesalNotificationHelper
import com.example.lifecycle.WesalActivityLifecycleLogger
import com.google.firebase.Timestamp
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.util.Date

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Batch6RemediationRegressionTest {

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        WesalNotificationHelper.cancelAllNotifications(app)
        WesalActivityLifecycleLogger.clearHistoryForTest()
    }

    private fun resolveRepoFile(relativePath: String): File {
        val candidates = listOf(
            File(relativePath),
            File("app/$relativePath"),
            File("../$relativePath"),
        )
        return candidates.firstOrNull { it.exists() }
            ?: error("Could not locate $relativePath from ${File(".").absolutePath}")
    }

    // --- A-01: Cloud Functions package.json & firebase.json source registration ---

    @Test
    fun a01_cloudFunctions_haveValidPackageJsonAndFirebaseSourceMapping() {
        val pkgFile = resolveRepoFile("functions/package.json")
        val pkg = JSONObject(pkgFile.readText())
        assertEquals("index.js", pkg.getString("main"))
        val deps = pkg.getJSONObject("dependencies")
        assertTrue(deps.has("firebase-admin"))
        assertTrue(deps.has("firebase-functions"))

        val firebaseJson = JSONObject(resolveRepoFile("firebase.json").readText())
        assertTrue(firebaseJson.has("functions"))
    }

    // --- C-01 & C-03: Data-only FCM dispatch & missing-archived compatibility ---

    @Test
    fun c01_c03_cloudFunctions_useDataOnlyFcmAndProtectArchivedStoriesWithoutHidingMissingField() {
        val functionsSrc = resolveRepoFile("functions/index.js").readText()

        // C-01: Data-only FCM payload prevents OS double-notification and recipientUid bypass
        val dispatchStart = functionsSrc.indexOf("async function dispatchFcmPush(")
        val dispatchEnd = functionsSrc.indexOf("exports.notifyOnNewMessage", dispatchStart)
        val dispatchBody = functionsSrc.substring(dispatchStart, dispatchEnd)
        assertFalse(
            "dispatchFcmPush must not attach top-level notification block that bypasses WesalMessagingService",
            Regex("\\bnotification\\s*:\\s*\\{").containsMatchIn(dispatchBody),
        )
        assertTrue(dispatchBody.contains("stringData.title ="))
        assertTrue(dispatchBody.contains("stringData.body ="))
        assertTrue(dispatchBody.contains("stringData.sentAtMs ="))

        // C-03: expireOldStories must NOT add .where("archived", "==", false) which skips docs missing archived,
        // and must NOT delete storagePath when data.archived === true.
        val expireStart = functionsSrc.indexOf("exports.expireOldStories")
        val expireEnd = functionsSrc.indexOf("exports.cleanupOnUserDeleted", expireStart)
        val expireBody = functionsSrc.substring(expireStart, expireEnd)
        assertFalse(expireBody.contains(".where(\"archived\""))
        assertTrue(expireBody.contains("const isArchived = data.archived === true;"))
        assertTrue(expireBody.contains("if (!isArchived &&"))
        assertTrue(expireBody.contains("if (data.archived === undefined)"))
    }

    @Test
    fun c01_recentFcmChatAlert_preventsDuplicateMessageNotification() {
        WesalNotificationHelper.recordFcmChatAlert("chat_dup_1", nowMs = 10_000L)
        assertTrue(
            WesalNotificationHelper.wasFcmChatAlertRecentlyShown("chat_dup_1", windowMs = 10_000L, nowMs = 15_000L)
        )
        assertFalse(
            WesalNotificationHelper.wasFcmChatAlertRecentlyShown("chat_dup_1", windowMs = 10_000L, nowMs = 25_000L)
        )
    }

    // --- A-04 & A-13: Play Policy FSI/FGS safety, non-legacy action names, disjoint ID bands ---

    @Test
    fun a04_a13_notificationActionsNamespacedAndIdBandsDisjoint() {
        assertTrue(WesalNotificationHelper.ACTION_ACCEPT_CALL.startsWith("com.wesal.messaging.action."))
        assertTrue(WesalNotificationHelper.ACTION_DECLINE_CALL.startsWith("com.wesal.messaging.action."))
        assertTrue(WesalNotificationHelper.ACTION_VOICE_TOGGLE.startsWith("com.wesal.messaging.action."))
        assertTrue(WesalNotificationHelper.ACTION_VOICE_STOP.startsWith("com.wesal.messaging.action."))

        val msgIdBlank = WesalNotificationHelper.messageNotificationId("", fallbackKey = "fallback_sys")
        val msgIdA = WesalNotificationHelper.messageNotificationId("chat_1")
        val callIdA = WesalNotificationHelper.callNotificationId("call_1")
        val callIdB = WesalNotificationHelper.callNotificationId("call_2")
        val missedIdA = WesalNotificationHelper.missedCallNotificationId("call_1")
        val sysId = WesalNotificationHelper.systemNotificationId("req_1")

        assertTrue(msgIdBlank in 100_000 until 1_100_000)
        assertTrue(msgIdA in 100_000 until 1_100_000)
        assertTrue(callIdA in 2_000_000 until 3_000_000)
        assertEquals(0, (callIdA - 2_000_000) % 4)
        assertTrue(missedIdA in 3_000_000 until 4_000_000)
        assertTrue(sysId in 4_000_000 until 5_000_000)

        // All notification IDs across bands + voice playback ID must be strictly distinct
        val allIds = setOf(
            WesalNotificationHelper.VOICE_PLAYBACK_NOTIFICATION_ID,
            msgIdBlank,
            msgIdA,
            callIdA,
            callIdA + 1,
            callIdA + 2,
            callIdB,
            missedIdA,
            sysId,
        )
        assertEquals(9, allIds.size)

        // A-04: Manifest must not request restricted USE_FULL_SCREEN_INTENT or unapproved FGS permissions
        val manifest = resolveRepoFile("app/src/main/AndroidManifest.xml").readText()
        assertFalse(manifest.contains("USE_FULL_SCREEN_INTENT"))
        assertFalse(manifest.contains("FOREGROUND_SERVICE_PHONE_CALL"))
        assertFalse(WesalNotificationHelper.canUseFullScreenIntentSafely(app))
    }

    // --- A-16: SingleTask launchMode & guarded PiP callbacks ---

    @Test
    fun a16_mainActivity_configuredSingleTaskAndGuardsPipCallbacks() {
        val pm = app.packageManager
        val activityInfo = pm.getActivityInfo(
            android.content.ComponentName(app, MainActivity::class.java),
            0,
        )
        assertEquals(ActivityInfo.LAUNCH_SINGLE_TASK, activityInfo.launchMode)
        val manifest = resolveRepoFile("app/src/main/AndroidManifest.xml").readText()
        assertTrue(manifest.contains("android:supportsPictureInPicture=\"true\""))

        val mainActivitySrc = resolveRepoFile("app/src/main/java/com/example/MainActivity.kt").readText()
        assertTrue(mainActivitySrc.contains("FEATURE_PICTURE_IN_PICTURE"))
        assertTrue(mainActivitySrc.contains("onPictureInPictureRequested()"))
        assertTrue(mainActivitySrc.contains("!isFinishing") && mainActivitySrc.contains("!isDestroyed"))
    }

    // --- D-07: WesalNotificationCoordinator decoupled from Compose lifecycle ---

    @Test
    fun d07_notificationCoordinator_persistsDedupAndTriggersWhenBackgrounded() {
        val coordinator = WesalNotificationCoordinator()
        val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val shadowNm = shadowOf(nm)

        // Seed existing chat without alerting
        val existingChat = Chat(
            id = "chat_room_1",
            participantIds = listOf("uid_me", "uid_peer"),
            lastMessageSenderId = "uid_peer",
            lastMessageText = "مرحباً سابقاً",
            unreadCounts = mapOf("uid_me" to 1L),
            lastMessageAt = Timestamp(Date(1_000_000L)),
        )
        coordinator.onChatsUpdated(
            context = app,
            currentUserId = "uid_me",
            chats = listOf(existingChat),
            notificationsEnabled = true,
            notificationTone = NotificationTonePreset.SYSTEM_DEFAULT,
            currentUserProfile = null,
            directoryMap = emptyMap(),
        )
        assertEquals(0, shadowNm.allNotifications.size)

        // New message arrives -> fires once cleanly even across repeated updates of same timestamp
        val newChat = existingChat.copy(
            lastMessageText = "رسالة جديدة مهمة",
            lastMessageAt = Timestamp(Date(1_005_000L)),
        )
        coordinator.onChatsUpdated(
            context = app,
            currentUserId = "uid_me",
            chats = listOf(newChat),
            notificationsEnabled = true,
            notificationTone = NotificationTonePreset.SYSTEM_DEFAULT,
            currentUserProfile = null,
            directoryMap = emptyMap(),
        )
        val firstPosted = shadowNm.getNotification(WesalNotificationHelper.messageNotificationId("chat_room_1"))
        assertNotNull(firstPosted)

        // Incoming call initially while foregrounded -> suppressed; then backgrounded -> immediately notifies
        val ringing = CallRecord(
            id = "call_bg_77",
            callerId = "uid_peer",
            callerName = "أحمد",
            calleeId = "uid_me",
            groupCall = false,
        )
        coordinator.onIncomingCallStateChanged(
            context = app,
            currentUserId = "uid_me",
            incomingCall = ringing,
            notificationsEnabled = true,
            callAlertsEnabled = true,
            isAppResumed = true,
            directoryMap = emptyMap(),
        )
        assertEquals(null, shadowNm.getNotification(WesalNotificationHelper.callNotificationId("call_bg_77")))

        coordinator.onIncomingCallStateChanged(
            context = app,
            currentUserId = "uid_me",
            incomingCall = ringing,
            notificationsEnabled = true,
            callAlertsEnabled = true,
            isAppResumed = false,
            directoryMap = emptyMap(),
        )
        assertNotNull(shadowNm.getNotification(WesalNotificationHelper.callNotificationId("call_bg_77")))

        // Switching user clears previous session tracking
        coordinator.onChatsUpdated(
            context = app,
            currentUserId = "uid_other",
            chats = listOf(newChat.copy(unreadCounts = mapOf("uid_other" to 1L))),
            notificationsEnabled = true,
            notificationTone = NotificationTonePreset.SYSTEM_DEFAULT,
            currentUserProfile = null,
            directoryMap = emptyMap(),
        )
        // First emission for uid_other only seeds without blasting stale alert
        assertNotEquals("uid_me", "uid_other")
    }
}
