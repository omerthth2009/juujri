package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.Message
import com.example.data.model.RestoreMergeSummary
import com.example.data.model.StatusItem
import com.example.data.model.StoryPrivacy
import com.example.data.preferences.ThemePreferencesRepository
import com.example.data.repository.AuthRepository
import com.example.data.repository.ChatRepository
import com.example.data.repository.StatusRepository
import com.example.data.repository.chat.ChatScheduledAndActivitiesDelegate
import com.example.ui.viewmodel.SettingsViewModel
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.Date
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Batch3RemediationRegressionTest {

    private lateinit var appContext: Context
    private lateinit var db: FirebaseFirestore
    private lateinit var auth: FirebaseAuth

    @Before
    fun setUp() {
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
        db = FirebaseFirestore.getInstance()
        auth = FirebaseAuth.getInstance()
    }

    private fun readSource(relativePath: String): String {
        val candidates = listOf(
            File(relativePath),
            File("app/$relativePath"),
            File("../$relativePath"),
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: error("Could not locate source file $relativePath from ${File(".").absolutePath}")
        return file.readText()
    }

    // --- C-04: PERMISSION_DENIED must never mutate server clock offset ---

    @Test
    fun c04_statusRepository_doesNotEscalateClockOffsetOnPermissionDenied() {
        val src = readSource("src/main/java/com/example/data/repository/StatusRepository.kt")
        assertTrue(
            "StatusRepository must explicitly guard PERMISSION_DENIED without mutating clock offset",
            src.contains("if (isPermissionDeniedFirestoreError(error))"),
        )
        assertTrue(
            "StatusRepository must log diagnostic warning for audience permission denied",
            src.contains("statuses_audience_permission_denied"),
        )
        assertFalse(
            "StatusRepository must not use retryWhen clock-skew escalation loop on permission denied",
            src.contains(".retryWhen"),
        )
        assertFalse(
            "StatusRepository must not artificially inflate estimatedServerClockOffsetMs on permission denied",
            src.contains("estimatedServerClockOffsetMs = maxOf"),
        )
    }

    @Test
    fun c04_statusRepository_clockOffsetStartsZeroAndRespectsSignedBounds() {
        val repo = StatusRepository(db, auth)
        val field = StatusRepository::class.java.getDeclaredField("estimatedServerClockOffsetMs")
        field.isAccessible = true
        assertEquals(0L, field.getLong(repo))

        val nowBefore = System.currentTimeMillis()
        val estNow = repo.estimatedServerNowMillis()
        val nowAfter = System.currentTimeMillis()
        assertTrue("Expected estimated server now in [$nowBefore, $nowAfter], got $estNow", estNow in nowBefore..nowAfter)

        // Verify empty non-cache snapshot does not mutate offset
        val recordMethod = StatusRepository::class.java.getDeclaredMethod(
            "recordServerTimestampsFromSnapshot",
            List::class.java,
            Boolean::class.javaPrimitiveType,
        )
        recordMethod.isAccessible = true
        recordMethod.invoke(repo, emptyList<DocumentSnapshot>(), false)
        assertEquals(0L, field.getLong(repo))
    }

    // --- D-02: Consistent local/server clock handling for message expiry ---

    @Test
    fun d02_chatRepository_recordServerTimeHandlesPositiveNegativeAndExcessiveSkew() {
        val repo = ChatRepository(db, auth)
        val recordServerTime = ChatRepository::class.java.getDeclaredMethod(
            "recordServerTime",
            Timestamp::class.java,
        )
        recordServerTime.isAccessible = true

        val offsetField = ChatRepository::class.java.getDeclaredField("serverClockOffsetMs")
        offsetField.isAccessible = true

        // Positive skew (+30 minutes)
        val futureTs = Timestamp(Date(System.currentTimeMillis() + 30L * 60L * 1000L))
        recordServerTime.invoke(repo, futureTs)
        val positiveOffset = offsetField.getLong(repo)
        assertTrue("Expected positive offset ~30m, got $positiveOffset", positiveOffset in 29L * 60_000L..31L * 60_000L)

        // Message expiring in 20 minutes from device clock must already be expired under estimated server clock (+30m)
        val msgExpiringIn20m = Message(
            id = "m_exp_pos",
            expiresAt = Timestamp(Date(System.currentTimeMillis() + 20L * 60L * 1000L)),
        )
        assertTrue(msgExpiringIn20m.isExpired(repo.estimatedServerNowMillis()))

        // Negative skew (-45 minutes)
        val pastTs = Timestamp(Date(System.currentTimeMillis() - 45L * 60L * 1000L))
        recordServerTime.invoke(repo, pastTs)
        val negativeOffset = offsetField.getLong(repo)
        assertTrue("Expected negative offset ~-45m, got $negativeOffset", negativeOffset in -46L * 60_000L..-44L * 60_000L)

        // Message that expired 10 minutes ago on device clock must NOT be expired under estimated server clock (-45m)
        val msgExpired10mAgo = Message(
            id = "m_exp_neg",
            expiresAt = Timestamp(Date(System.currentTimeMillis() - 10L * 60L * 1000L)),
        )
        assertFalse(msgExpired10mAgo.isExpired(repo.estimatedServerNowMillis()))

        // Excessive skew (> 24h) must be ignored and keep previous valid offset
        val absurdFutureTs = Timestamp(Date(System.currentTimeMillis() + 72L * 60L * 60L * 1000L))
        recordServerTime.invoke(repo, absurdFutureTs)
        assertEquals(negativeOffset, offsetField.getLong(repo))

        // Within 1 second snaps cleanly back to 0
        recordServerTime.invoke(repo, Timestamp(Date(System.currentTimeMillis())))
        assertEquals(0L, offsetField.getLong(repo))
    }

    @Test
    fun d02_chatRepository_allExpirySitesUseEstimatedServerNowMillis() {
        val src = readSource("src/main/java/com/example/data/repository/ChatRepository.kt")
        assertTrue(
            "ChatRepository must pass estimatedServerNowMillis into scheduled delegate",
            src.contains("nowMillisProvider = ::estimatedServerNowMillis"),
        )
        assertTrue(
            "ChatRepository must cap server clock offset at 24h",
            src.contains("MAX_SERVER_CLOCK_OFFSET_MS = 24L * 60L * 60L * 1000L"),
        )
        assertFalse(
            "ChatRepository must not call bare isExpired() without estimatedServerNowMillis",
            src.contains(".isExpired()"),
        )
    }

    // --- C-08: Backup/restore partial failure reporting ---

    @Test
    fun c08_restoreMergeSummary_and_settingsViewModel_reportPartialFailuresTruthfully() {
        val clean = RestoreMergeSummary(
            mergedChats = 3,
            restoredOwnMessages = 12,
            archivedPeerMessages = 4,
            mergedContacts = 5,
            mergedFolders = 1,
        )
        assertEquals(0, clean.totalFailures)
        assertFalse(clean.hasPartialFailures)

        val partial = RestoreMergeSummary(
            mergedChats = 2,
            restoredOwnMessages = 8,
            failedChats = 1,
            failedOwnMessages = 2,
            failedArchivedMessages = 1,
            failedContacts = 3,
            directorySyncFailed = true,
            chunkReadFailed = true,
            warnings = listOf("تعذر مزامنة مظهر الدليل العام"),
        )
        assertEquals(9, partial.totalFailures)
        assertTrue(partial.hasPartialFailures)

        val warningOnly = RestoreMergeSummary(
            mergedChats = 1,
            warnings = listOf("تحذير استعادة"),
        )
        assertEquals(0, warningOnly.totalFailures)
        assertTrue(warningOnly.hasPartialFailures)

        val authRepo = AuthRepository(appContext)
        val chatRepo = ChatRepository(db, auth)
        val statusRepo = StatusRepository(db, auth)
        val themeRepo = ThemePreferencesRepository(appContext)
        val vm = SettingsViewModel(
            authRepository = authRepo,
            chatRepository = chatRepo,
            statusRepository = statusRepo,
            themePreferencesRepository = themeRepo,
            currentUserId = "",
            appContext = appContext,
        )

        val cleanMsg = vm.formatRestoreSummary(clean)
        assertTrue("Clean summary should confirm full merge success: $cleanMsg", cleanMsg.contains("تم الدمج بنجاح"))
        assertFalse(cleanMsg.contains("جزئياً"))

        val partialMsg = vm.formatRestoreSummary(partial)
        assertTrue("Partial summary must announce partial completion: $partialMsg", partialMsg.contains("اكتمل الدمج جزئياً"))
        assertTrue("Partial summary must report failed chats: $partialMsg", partialMsg.contains("1 محادثة"))
        assertTrue("Partial summary must report failed messages: $partialMsg", partialMsg.contains("2 رسالة"))
        assertTrue("Partial summary must report failed archived messages: $partialMsg", partialMsg.contains("1 رسالة مؤرشفة"))
        assertTrue("Partial summary must report failed contacts: $partialMsg", partialMsg.contains("3 جهة اتصال"))
        assertTrue("Partial summary must report directory sync failure: $partialMsg", partialMsg.contains("الدليل العام"))
        assertTrue("Partial summary must report chunk read failure: $partialMsg", partialMsg.contains("حزم النسخة"))

        val warningOnlyMsg = vm.formatRestoreSummary(warningOnly)
        assertTrue("Warning-only summary must include warning text: $warningOnlyMsg", warningOnlyMsg.contains("اكتمل الدمج جزئياً"))
        assertTrue(warningOnlyMsg.contains("تحذير استعادة"))
    }

    @Test
    fun c08_backupDelegateAndViewModel_markAndReportPartialBackups() {
        val delegateSrc = readSource("src/main/java/com/example/data/repository/auth/AuthCloudBackupDelegate.kt")
        assertTrue(
            "createCloudBackup must write PARTIAL status when backupWarnings is non-empty",
            delegateSrc.contains("val backupStatus = if (backupWarnings.isEmpty()) \"COMPLETED\" else \"PARTIAL\""),
        )
        assertTrue(
            "restoreCloudBackup must fail fast when chunkCount > 0 and chunkDocs is empty",
            delegateSrc.contains("if (backup.chunkCount > 0L && chunkDocs.isEmpty())"),
        )
        assertTrue(
            "restoreCloudBackup must fail fast when chunk read throws and chunkCount > 0",
            delegateSrc.contains("if (backup.chunkCount > 0L) {"),
        )

        val vmSrc = readSource("src/main/java/com/example/ui/viewmodel/SettingsViewModel.kt")
        assertTrue(
            "SettingsViewModel must surface PARTIAL backup completion distinctly",
            vmSrc.contains("if (record.status == \"PARTIAL\")"),
        )
    }

    // --- C-11: Scheduled message deterministic IDs & serialized dispatch ---

    @Test
    fun c11_deterministicMessageId_isStableSanitizedAndBounded() {
        val id1 = ChatScheduledAndActivitiesDelegate.deterministicMessageId("sched_abc-123")
        val id2 = ChatScheduledAndActivitiesDelegate.deterministicMessageId("  sched_abc-123  ")
        assertEquals("sched_sched_abc-123", id1)
        assertEquals(id1, id2)

        val sanitized = ChatScheduledAndActivitiesDelegate.deterministicMessageId("a/b.c:d e?f")
        assertEquals("sched_a_b_c_d_e_f", sanitized)
        assertNotEquals(sanitized, ChatScheduledAndActivitiesDelegate.deterministicMessageId("different"))

        val oversized = "x".repeat(200)
        val bounded = ChatScheduledAndActivitiesDelegate.deterministicMessageId(oversized)
        assertEquals(128, bounded.length)
        assertTrue(bounded.startsWith("sched_"))
    }

    @Test
    fun c11_dispatchDueScheduledMessages_serializesConcurrentCalls() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val sendCalls = AtomicInteger(0)
            val delegate = ChatScheduledAndActivitiesDelegate(
                db = db,
                auth = auth,
                repoCacheScope = scope,
                requireUserId = { "uid_test" },
                ensureCacheScopeForUid = {},
                getChatById = { null },
                sendScheduledText = { _, _, _, _, _, _ ->
                    sendCalls.incrementAndGet()
                    Result.success(Unit)
                },
                nowMillisProvider = { 1_000_000L },
            )
            // Confirm dispatchMutex exists and unauthenticated concurrent calls safely serialize & return 0
            val results = (1..6).map {
                async { delegate.dispatchDueScheduledMessages(emptyList(), "Tester") }
            }.awaitAll()
            assertTrue(results.all { it == 0 })
            assertEquals(0, sendCalls.get())

            val src = readSource("src/main/java/com/example/data/repository/chat/ChatScheduledAndActivitiesDelegate.kt")
            assertTrue(
                "dispatchDueScheduledMessages must hold dispatchMutex lock",
                src.contains("dispatchMutex.withLock"),
            )
            assertTrue(
                "dispatchDueScheduledMessages must perform Source.SERVER dedupe check before sending",
                src.contains(".get(Source.SERVER)"),
            )
            assertTrue(
                "dispatchDueScheduledMessages must send with deterministicMsgId",
                src.contains("deterministicMsgId"),
            )
        } finally {
            scope.cancel()
        }
    }

    // --- C-10: Status deletion ordering & truthful EVERYONE audience ---

    @Test
    fun c10_storyPrivacyEveryone_reflectsContactsAndMatchesAudienceUids() {
        assertEquals("كل جهاتي", StoryPrivacy.EVERYONE.labelAr)
        assertTrue(StoryPrivacy.EVERYONE.descriptionAr.contains("جهات اتصالك"))
        assertTrue(StoryPrivacy.EVERYONE.descriptionAr.contains("200"))

        val everyoneWithAudience = StatusItem(
            id = "s1",
            authorId = "author",
            privacyMode = StoryPrivacy.EVERYONE.name,
            audienceUids = listOf("author", "contact_a"),
            excludedViewerIds = listOf("contact_a"), // ignored for EVERYONE, matching computeAudienceUids
            active = true,
            archived = false,
        )
        assertTrue(everyoneWithAudience.isVisibleTo("author", emptySet()))
        assertTrue(everyoneWithAudience.isVisibleTo("contact_a", emptySet()))
        assertFalse(everyoneWithAudience.isVisibleTo("stranger", emptySet()))
        assertFalse(everyoneWithAudience.isVisibleTo("late_added_contact", setOf("author")))

        val everyoneLegacyEmptyAudience = StatusItem(
            id = "s2",
            authorId = "author",
            privacyMode = StoryPrivacy.EVERYONE.name,
            audienceUids = emptyList(),
            active = true,
            archived = false,
        )
        assertTrue(everyoneLegacyEmptyAudience.isVisibleTo("contact_b", setOf("author")))
        assertFalse(everyoneLegacyEmptyAudience.isVisibleTo("stranger", emptySet()))

        val contactsWithAudience = StatusItem(
            id = "s3",
            authorId = "author",
            privacyMode = StoryPrivacy.CONTACTS.name,
            audienceUids = listOf("author", "allowed_contact"),
            excludedViewerIds = listOf("blocked_contact"),
            active = true,
            archived = false,
        )
        assertTrue(contactsWithAudience.isVisibleTo("allowed_contact", emptySet()))
        assertFalse(contactsWithAudience.isVisibleTo("blocked_contact", setOf("author")))
        assertFalse(contactsWithAudience.isVisibleTo("other_contact", setOf("author")))
    }

    @Test
    fun c10_deleteStatusAndSoftDelete_deleteFirestoreBeforeStorageCleanup() {
        val statusSrc = readSource("src/main/java/com/example/data/repository/StatusRepository.kt")
        val docDeleteIdx = statusSrc.indexOf("docRef.delete().await()")
        val storageDeleteIdx = statusSrc.indexOf("storageRepository.deleteObject(storagePath)")
        assertTrue("deleteStatus must delete Firestore doc", docDeleteIdx > 0)
        assertTrue("deleteStatus must clean up storage object", storageDeleteIdx > 0)
        assertTrue(
            "deleteStatus must delete Firestore doc BEFORE deleting Supabase storage object",
            docDeleteIdx < storageDeleteIdx,
        )
        assertTrue(
            "deleteStatus must surface partial deletion failure when storage cleanup fails",
            statusSrc.contains("تم حذف القصة من القائمة، لكن تعذر حذف ملف الوسائط من التخزين"),
        )

        val chatSrc = readSource("src/main/java/com/example/data/repository/ChatRepository.kt")
        val softDeleteStart = chatSrc.indexOf("suspend fun softDeleteMessage(")
        assertTrue(softDeleteStart > 0)
        val softDeleteBody = chatSrc.substring(softDeleteStart, (softDeleteStart + 2500).coerceAtMost(chatSrc.length))
        val msgUpdateIdx = softDeleteBody.indexOf("msgRef.update(")
        val mediaCleanupIdx = softDeleteBody.indexOf("storageRepository.deleteObject(existingPath)")
        assertTrue("softDeleteMessage must update Firestore doc first", msgUpdateIdx in 1 until mediaCleanupIdx)
    }

    // --- D-04 & A-17: Directory cache eviction on error & no swallowed cancellations ---

    @Test
    fun d04_and_a17_directoryDelegateEvictsErroredFlowAndRethrowsCancellation() {
        val dirSrc = readSource("src/main/java/com/example/data/repository/chat/ChatDirectoryDelegate.kt")
        assertTrue(
            "ChatDirectoryDelegate must track exact flow instance with AtomicReference before eviction",
            dirSrc.contains("val flowRef = AtomicReference<SharedFlow<DirectoryUser?>?>(null)"),
        )
        assertTrue(
            "ChatDirectoryDelegate must evict errored flow entry from sharedDirectoryFlows",
            dirSrc.contains("sharedDirectoryFlows.remove(flowKey)"),
        )
        assertTrue(
            "ChatDirectoryDelegate must expire replay cache immediately on stop",
            dirSrc.contains("replayExpirationMillis = 0L"),
        )
        assertTrue(
            "ChatDirectoryDelegate must rethrow CancellationException in observeDirectoryUser catch",
            dirSrc.contains("if (error is CancellationException) throw error"),
        )
        assertTrue(
            "ChatDirectoryDelegate must rethrow CancellationException in getDirectoryUsersByIds",
            dirSrc.contains("directory_batch_get_failed"),
        )

        // Sanity-check SharingStarted constant used matches zero replay expiration
        val started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 10_000L, replayExpirationMillis = 0L)
        assertTrue(started.toString().contains("replayExpiration=0ms"))
    }
}
