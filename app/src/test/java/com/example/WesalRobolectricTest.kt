package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.example.data.ai.SmartAiRepository
import com.example.data.model.ChatNotifMode
import com.example.data.model.MessageReminder
import com.example.data.model.NotificationTonePreset
import com.example.data.model.OutboxMessage
import com.example.data.model.OutboxStatus
import com.example.data.preferences.ThemePreferencesRepository
import com.example.data.work.MessageOutboxScheduler
import com.example.data.work.OutboxRetryClassifier
import com.example.ui.screens.QrCodeUtils
import com.example.ui.theme.AppAccentPalette
import com.example.ui.theme.WallpaperPreset
import com.example.data.media.SupabaseAccessDeniedException
import com.example.data.media.SupabaseConfigurationException
import com.example.data.media.SupabaseNetworkException
import com.google.firebase.firestore.FirebaseFirestoreException
import java.io.IOException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WesalRobolectricTest {

    @Test
    fun `qrCodeUtils encodes wesal uri and roundtrips bitmap encoding and decoding`() {
        val uri = QrCodeUtils.wesalUriFor("Ahmed_Iraq")
        assertEquals("wesal://u/ahmed_iraq", uri)
        assertEquals("ahmed_iraq", QrCodeUtils.extractUsernameFromQr(uri))
        assertEquals("sara_dev99", QrCodeUtils.extractUsernameFromQr("https://wesal.app/u/Sara_Dev99?ref=qr"))
        assertEquals("omar_k", QrCodeUtils.extractUsernameFromQr("@Omar_K"))
        assertNull(QrCodeUtils.extractUsernameFromQr("ab"))

        val bitmap = QrCodeUtils.generateQrBitmap(content = uri, sizePx = 320)
        assertEquals(320, bitmap.width)
        assertEquals(320, bitmap.height)

        val decodedRaw = QrCodeUtils.decodeQrFromBitmap(bitmap)
        assertNotNull(decodedRaw)
        assertEquals(uri, decodedRaw)
        assertEquals("ahmed_iraq", QrCodeUtils.extractUsernameFromQr(decodedRaw.orEmpty()))
    }

    @Test
    fun `themePreferencesRepository persists ai opt-in, font scale clamping, reminders, and per-chat overrides`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = ThemePreferencesRepository(context)

        // AI features opt-in defaults to false and persists explicit toggles
        assertFalse(prefs.aiFeaturesOptInFlow.first())
        prefs.setAiFeaturesOptIn(true)
        assertTrue(prefs.aiFeaturesOptInFlow.first())
        prefs.setAiFeaturesOptIn(false)
        assertFalse(prefs.aiFeaturesOptInFlow.first())

        // Font scale clamps to [0.85f, 1.3f]
        prefs.setFontScale(2.5f)
        assertEquals(1.3f, prefs.fontScaleFlow.first(), 0.001f)
        prefs.setFontScale(0.5f)
        assertEquals(0.85f, prefs.fontScaleFlow.first(), 0.001f)

        // Per-chat customization overrides
        prefs.setChatWallpaper("chat_99", WallpaperPreset.GLACIER_SKY)
        prefs.setChatAccent("chat_99", AppAccentPalette.SAPPHIRE_SKY)
        prefs.setChatNotifMode("chat_99", ChatNotifMode.MENTIONS, 123456L)

        assertEquals(WallpaperPreset.GLACIER_SKY, prefs.chatWallpaperFlow("chat_99").first())
        assertEquals(AppAccentPalette.SAPPHIRE_SKY, prefs.chatAccentFlow("chat_99").first())
        assertEquals(ChatNotifMode.MENTIONS, prefs.chatNotifModeFlow("chat_99").first())
        assertEquals(123456L, prefs.chatMuteUntilFlow("chat_99").first())

        // Message reminders CRUD + expiry pruning
        val expiredReminder = MessageReminder(
            id = "rem_old",
            chatId = "chat_99",
            chatTitle = "أحمد",
            messageId = "m1",
            previewText = "تذكير قديم",
            remindAtMillis = 1_000L,
        )
        val activeReminder = MessageReminder(
            id = "rem_new",
            chatId = "chat_99",
            chatTitle = "أحمد",
            messageId = "m2",
            previewText = "مكالمة المشروع",
            remindAtMillis = System.currentTimeMillis() + 3_600_000L,
        )
        prefs.addReminder(expiredReminder)
        prefs.addReminder(activeReminder)
        assertEquals(2, prefs.remindersFlow.first().size)

        prefs.pruneExpiredReminders()
        val remaining = prefs.remindersFlow.first()
        assertEquals(1, remaining.size)
        assertEquals("rem_new", remaining.first().id)

        prefs.removeReminder("rem_new")
        assertTrue(prefs.remindersFlow.first().isEmpty())
    }

    @Test
    fun `messageOutboxScheduler enqueues durable unique WorkManager jobs with connected constraint and cancel support`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        runCatching {
            WorkManager.initialize(context, Configuration.Builder().build())
        }
        val wm = WorkManager.getInstance(context)

        MessageOutboxScheduler.enqueueFlush(context, outboxId = "out_abc123", expectedUid = "uid_test")
        val flushInfos = wm.getWorkInfosForUniqueWork(MessageOutboxScheduler.flushWorkName("out_abc123")).get()
        assertEquals(1, flushInfos.size)
        val flushInfo = flushInfos.first()
        assertTrue(
            flushInfo.state == WorkInfo.State.ENQUEUED || flushInfo.state == WorkInfo.State.RUNNING
        )
        assertEquals(NetworkType.CONNECTED, flushInfo.constraints.requiredNetworkType)
        assertTrue(MessageOutboxScheduler.TAG_OUTBOX in flushInfo.tags)

        // Second outbox item must remain independently scheduled without replacing out_abc123
        MessageOutboxScheduler.enqueueFlush(context, outboxId = "out_xyz789", expectedUid = "uid_test")
        val flushInfosSecond = wm.getWorkInfosForUniqueWork(MessageOutboxScheduler.flushWorkName("out_xyz789")).get()
        assertEquals(1, flushInfosSecond.size)
        assertTrue(flushInfosSecond.first().state == WorkInfo.State.ENQUEUED || flushInfosSecond.first().state == WorkInfo.State.RUNNING)
        val flushInfosFirstAfter = wm.getWorkInfosForUniqueWork(MessageOutboxScheduler.flushWorkName("out_abc123")).get()
        assertEquals(flushInfo.id, flushInfosFirstAfter.first().id)

        // Shared drain work also coexists with per-item work
        MessageOutboxScheduler.enqueueFlush(context, outboxId = null, expectedUid = "uid_test")
        val drainInfos = wm.getWorkInfosForUniqueWork(MessageOutboxScheduler.UNIQUE_FLUSH_WORK_NAME).get()
        assertEquals(1, drainInfos.size)
        assertTrue(drainInfos.first().state == WorkInfo.State.ENQUEUED || drainInfos.first().state == WorkInfo.State.RUNNING)

        val futureItems = listOf(
            OutboxMessage(
                id = "out_delayed",
                chatId = "c1",
                text = "لاحقاً",
                status = OutboxStatus.QUEUED.name,
                retryCount = 1L,
                maxRetries = 6L,
                nextRetryAtMillis = System.currentTimeMillis() + 60_000L,
            )
        )
        MessageOutboxScheduler.syncPending(context, futureItems, expectedUid = "uid_test")
        val delayedInfos = wm.getWorkInfosForUniqueWork(MessageOutboxScheduler.UNIQUE_DELAYED_RETRY_WORK_NAME).get()
        assertEquals(1, delayedInfos.size)
        assertEquals(NetworkType.CONNECTED, delayedInfos.first().constraints.requiredNetworkType)

        MessageOutboxScheduler.cancelAll(context)
        val afterCancelItem1 = wm.getWorkInfosForUniqueWork(MessageOutboxScheduler.flushWorkName("out_abc123")).get()
        val afterCancelItem2 = wm.getWorkInfosForUniqueWork(MessageOutboxScheduler.flushWorkName("out_xyz789")).get()
        val afterCancelDrain = wm.getWorkInfosForUniqueWork(MessageOutboxScheduler.UNIQUE_FLUSH_WORK_NAME).get()
        val afterCancelDelayed = wm.getWorkInfosForUniqueWork(MessageOutboxScheduler.UNIQUE_DELAYED_RETRY_WORK_NAME).get()
        assertTrue(afterCancelItem1.isEmpty() || afterCancelItem1.first().state == WorkInfo.State.CANCELLED)
        assertTrue(afterCancelItem2.isEmpty() || afterCancelItem2.first().state == WorkInfo.State.CANCELLED)
        assertTrue(afterCancelDrain.isEmpty() || afterCancelDrain.first().state == WorkInfo.State.CANCELLED)
        assertTrue(afterCancelDelayed.isEmpty() || afterCancelDelayed.first().state == WorkInfo.State.CANCELLED)
    }

    @Test
    fun `outboxRetryClassifier distinguishes transient and permission firestore errors`() {
        assertTrue(
            OutboxRetryClassifier.isRetryableFailure(
                FirebaseFirestoreException("offline", FirebaseFirestoreException.Code.UNAVAILABLE)
            )
        )
        assertFalse(
            OutboxRetryClassifier.isRetryableFailure(
                FirebaseFirestoreException("denied", FirebaseFirestoreException.Code.PERMISSION_DENIED)
            )
        )

        val configErr = SupabaseConfigurationException(
            "التخزين السحابي (Supabase) غير مهيّأ بعد."
        )
        assertFalse(OutboxRetryClassifier.isRetryableFailure(configErr))
        assertEquals(
            "التخزين السحابي (Supabase) غير مهيّأ بعد.",
            OutboxRetryClassifier.formatArabicFailureReason(configErr),
        )

        val deniedErr = SupabaseAccessDeniedException(403, "ليست لديك صلاحية الوصول لهذا الملف")
        assertFalse(OutboxRetryClassifier.isRetryableFailure(deniedErr))
        assertEquals(
            "ليست لديك صلاحية الوصول لهذا الملف",
            OutboxRetryClassifier.formatArabicFailureReason(deniedErr),
        )

        val networkErr = SupabaseNetworkException(502, "انقطع الاتصال بخادم التخزين")
        assertTrue(OutboxRetryClassifier.isRetryableFailure(networkErr))
    }

    @Test
    fun `themePreferencesRepository persists notification tone preset and smartAiRepository parses structured json`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = ThemePreferencesRepository(context)

        assertEquals(NotificationTonePreset.SYSTEM_DEFAULT, prefs.notificationToneFlow.first())
        prefs.setNotificationTone(NotificationTonePreset.AURORA_DROP)
        assertEquals(NotificationTonePreset.AURORA_DROP, prefs.notificationToneFlow.first())
        prefs.setNotificationTone(NotificationTonePreset.SILENT)
        assertEquals(NotificationTonePreset.SILENT, prefs.notificationToneFlow.first())

        val parsed = SmartAiRepository.parseThreadToolsJson(
            """
            {
              "summary": "تم الاتفاق على تسليم المشروع يوم الخميس.",
              "keyPoints": ["تسليم التصميم النهائي", "مراجعة الاختبارات"],
              "topics": ["خطة الإطلاق", "الجودة"],
              "replies": ["تمام، جاهزون!", "سأراجع الملف الآن"]
            }
            """.trimIndent()
        )
        assertEquals("تم الاتفاق على تسليم المشروع يوم الخميس.", parsed.summary)
        assertEquals(listOf("تسليم التصميم النهائي", "مراجعة الاختبارات"), parsed.keyPoints)
        assertEquals(listOf("خطة الإطلاق", "الجودة"), parsed.topics)
        assertEquals(listOf("تمام، جاهزون!", "سأراجع الملف الآن"), parsed.smartReplies)

        val fallbackParsed = SmartAiRepository.parseThreadToolsJson("ملخص نصي مباشر بدون JSON")
        assertEquals("ملخص نصي مباشر بدون JSON", fallbackParsed.summary)
        assertTrue(fallbackParsed.keyPoints.isEmpty())
    }
}
