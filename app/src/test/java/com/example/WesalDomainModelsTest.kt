package com.example

import com.example.data.backup.BackupPayloadCodec
import com.example.data.media.SupabaseAccessDeniedException
import com.example.data.media.SupabaseBadRequestException
import com.example.data.media.SupabaseConfigurationException
import com.example.data.media.SupabaseNetworkException
import com.example.data.model.AvatarFramePreset
import com.example.data.model.CachedAuthSession
import com.example.data.model.CallRecord
import com.example.data.model.Chat
import com.example.data.model.ChatType
import com.example.data.model.ContactRecord
import com.example.data.model.CustomFolder
import com.example.data.model.DirectoryUser
import com.example.data.model.EmailPolicy
import com.example.data.model.GroupActivity
import com.example.data.model.GroupActivityType
import com.example.data.model.InChatSearchFilter
import com.example.data.model.Message
import com.example.data.model.MessageType
import com.example.data.model.NotificationTonePreset
import com.example.data.model.OutboxMessage
import com.example.data.model.OutboxStatus
import com.example.data.model.PrivateUser
import com.example.data.model.ProfileBadgePreset
import com.example.data.model.ProfileThemePreset
import com.example.data.model.RsvpResponse
import com.example.data.model.ScheduleTimeValidator
import com.example.data.model.ScheduleValidationResult
import com.example.data.model.StatusBackgroundPreset
import com.example.data.model.StatusItem
import com.example.data.model.StatusType
import com.example.data.model.StoryPrivacy
import com.example.data.model.UsernamePolicy
import com.example.data.model.UsernameValidationResult
import com.google.firebase.Timestamp
import com.example.data.webrtc.CallNetworkStats
import com.example.data.webrtc.NetworkQuality
import com.example.data.webrtc.WebRtcConnectionState
import com.example.data.work.OutboxRetryClassifier
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WesalDomainModelsTest {

    @Test
    fun `callRecord pairKey is symmetric and trims whitespace`() {
        assertEquals("alice_bob", CallRecord.pairKey("bob", "alice"))
        assertEquals("alice_bob", CallRecord.pairKey("  alice ", "bob  "))
        assertEquals("u1_u2", CallRecord.pairKey("u2", "u1"))
    }

    @Test
    fun `statusItem isVisibleTo enforces privacy modes, archive state, and author override`() {
        val base = StatusItem(
            id = "s1",
            authorId = "author1",
            active = true,
            archived = false,
        )

        // Author always sees own story even if archived/inactive
        assertTrue(base.copy(active = false, archived = true).isVisibleTo("author1", emptySet()))
        assertFalse(base.copy(active = false).isVisibleTo("viewer1", setOf("author1")))
        assertFalse(base.copy(archived = true).isVisibleTo("viewer1", setOf("author1")))

        // EVERYONE (visible to any signed-in viewer except excludedViewerIds)
        assertTrue(base.copy(privacyMode = StoryPrivacy.EVERYONE.name).isVisibleTo("stranger", emptySet()))
        assertTrue(base.copy(privacyMode = StoryPrivacy.EVERYONE.name).isVisibleTo("friend1", setOf("author1")))
        assertFalse(
            base.copy(
                privacyMode = StoryPrivacy.EVERYONE.name,
                excludedViewerIds = listOf("blocked_user"),
            ).isVisibleTo("blocked_user", setOf("author1"))
        )

        // CONTACTS
        val contactsOnly = base.copy(privacyMode = StoryPrivacy.CONTACTS.name)
        assertTrue(contactsOnly.isVisibleTo("friend1", setOf("author1")))
        assertFalse(contactsOnly.isVisibleTo("stranger", emptySet()))

        // EXCLUDE (requires contact relationship or explicit audienceUids and not excluded)
        val excluded = base.copy(
            privacyMode = StoryPrivacy.EXCLUDE.name,
            excludedViewerIds = listOf("blocked_viewer"),
        )
        assertFalse(excluded.isVisibleTo("blocked_viewer", setOf("author1")))
        assertFalse(excluded.isVisibleTo("stranger_viewer", emptySet()))
        assertTrue(excluded.isVisibleTo("other_viewer", setOf("author1")))

        // CUSTOM
        val custom = base.copy(
            privacyMode = StoryPrivacy.CUSTOM.name,
            allowedViewerIds = listOf("vip1", "vip2"),
        )
        assertTrue(custom.isVisibleTo("vip2", emptySet()))
        assertFalse(custom.isVisibleTo("regular", setOf("author1")))
    }

    @Test
    fun `customFolder encode and decode roundtrips cleanly and rejects invalid raw values`() {
        val folder = CustomFolder(
            id = "f_work",
            name = "العمل والمشاريع",
            iconKey = "WORK",
            chatIds = listOf("c1", "c2", "c3"),
        )
        val encoded = folder.encode()
        val decoded = CustomFolder.decode(encoded)
        assertEquals(folder, decoded)

        assertNull(CustomFolder.decode("malformed_without_separator"))
        assertNull(CustomFolder.decode("||name_without_id"))
        assertNull(CustomFolder.decode("id_without_name||   "))
    }

    @Test
    fun `profile themes, group activities, and search filter metadata behave deterministically`() {
        assertEquals(ProfileThemePreset.EMERALD_GOLD, ProfileThemePreset.fromRaw("EMERALD_GOLD"))
        assertEquals(ProfileThemePreset.DEFAULT, ProfileThemePreset.fromRaw("NON_EXISTENT"))

        assertEquals(GroupActivityType.TASK, GroupActivityType.fromRaw("TASK"))
        assertEquals(GroupActivityType.EVENT, GroupActivityType.fromRaw(null))

        val activity = GroupActivity(
            id = "act1",
            type = GroupActivityType.EVENT.name,
            rsvps = mapOf(
                "u1" to RsvpResponse.GOING.name,
                "u2" to RsvpResponse.GOING.name,
                "u3" to RsvpResponse.MAYBE.name,
                "u4" to RsvpResponse.DECLINED.name,
            ),
        )
        assertEquals(2, activity.goingCount())
        assertEquals(1, activity.maybeCount())
        assertEquals(RsvpResponse.GOING, activity.rsvpFor("u1"))
        assertNull(activity.rsvpFor("u99"))

        assertFalse(InChatSearchFilter().isActive)
        assertTrue(InChatSearchFilter(query = "مرحبا").isActive)
        assertTrue(InChatSearchFilter(mediaType = MessageType.AUDIO).isActive)
        assertTrue(InChatSearchFilter(importantOnly = true).isActive)
        assertTrue(InChatSearchFilter(daysWindow = 7).isActive)
    }

    @Test
    fun `network quality and webrtc connection states preserve expected bar counts`() {
        assertEquals(3, NetworkQuality.EXCELLENT.bars)
        assertEquals(2, NetworkQuality.FAIR.bars)
        assertEquals(1, NetworkQuality.POOR.bars)
        assertEquals(0, NetworkQuality.UNKNOWN.bars)

        val defaultStats = CallNetworkStats()
        assertEquals(NetworkQuality.UNKNOWN, defaultStats.quality)
        assertNull(defaultStats.rttMs)
        assertEquals("متصل", WebRtcConnectionState.CONNECTED.labelAr)
    }

    @Test
    fun `username policy enforces 4-char minimum for new claims while preserving legacy 3-char handles`() {
        assertEquals(4, UsernamePolicy.MIN_LENGTH)
        assertEquals(3, UsernamePolicy.LEGACY_MIN_LENGTH)

        // New claims require at least 4 characters.
        assertTrue(UsernamePolicy.validate("ab") is UsernameValidationResult.Invalid)
        assertTrue(UsernamePolicy.validate("@Ali") is UsernameValidationResult.Invalid)
        assertTrue(UsernamePolicy.validate("1234") is UsernameValidationResult.Invalid)

        val validFour = UsernamePolicy.validate("@Alix")
        assertTrue(validFour is UsernameValidationResult.Valid)
        val validParsed = validFour as UsernameValidationResult.Valid
        assertEquals("Alix", validParsed.username)
        assertEquals("alix", validParsed.normalizedUsername)

        // Existing legacy 3-char handles remain valid without silent modification.
        assertTrue(UsernamePolicy.validateExisting("@Ali") is UsernameValidationResult.Valid)
        assertTrue(UsernamePolicy.isValidExistingUsername("ali"))
        assertFalse(UsernamePolicy.isValidExistingUsername("ab"))

        assertTrue(UsernamePolicy.looksLikeUsernameQuery("@ali"))
        assertTrue(UsernamePolicy.looksLikeUsernameQuery("ali"))
        assertTrue(UsernamePolicy.looksLikeUsernameQuery("@a"))
        assertTrue(UsernamePolicy.looksLikeUsernameQuery("ab"))
        assertFalse(UsernamePolicy.looksLikeUsernameQuery("a"))
        assertFalse(UsernamePolicy.looksLikeUsernameQuery("مرحبا"))

        assertTrue(UsernamePolicy.looksLikePrefixSearchable("@sa"))
        assertTrue(UsernamePolicy.looksLikePrefixSearchable("sa"))
        assertFalse(UsernamePolicy.looksLikePrefixSearchable("@s"))
        assertFalse(UsernamePolicy.looksLikePrefixSearchable("s"))
        assertFalse(UsernamePolicy.looksLikePrefixSearchable("سارة"))
    }

    @Test
    fun `outboxMessage backoff schedule, retry readiness, and error classifier behave deterministically`() {
        assertEquals(10_000L, OutboxMessage.computeBackoffDelayMillis(0))
        assertEquals(20_000L, OutboxMessage.computeBackoffDelayMillis(1))
        assertEquals(40_000L, OutboxMessage.computeBackoffDelayMillis(2))
        assertEquals(900_000L, OutboxMessage.computeBackoffDelayMillis(10))

        val now = 1_000_000L
        val queuedReady = OutboxMessage(
            id = "out_1",
            chatId = "c1",
            type = MessageType.TEXT.name,
            text = "مرحباً",
            status = OutboxStatus.QUEUED.name,
            retryCount = 1L,
            maxRetries = 6L,
            nextRetryAtMillis = now - 100L,
        )
        assertTrue(queuedReady.hasRemainingRetries())
        assertTrue(queuedReady.isReadyForAttempt(now))
        assertEquals("مرحباً", queuedReady.previewText())

        val futureBackoff = queuedReady.copy(nextRetryAtMillis = now + 30_000L)
        assertFalse(futureBackoff.isReadyForAttempt(now))

        val failedPermanent = queuedReady.copy(status = OutboxStatus.FAILED.name)
        assertFalse(failedPermanent.isReadyForAttempt(now))

        val exhausted = queuedReady.copy(retryCount = 6L, maxRetries = 6L)
        assertFalse(exhausted.hasRemainingRetries())
        assertFalse(exhausted.isReadyForAttempt(now))

        // Transient vs permanent failure classification (Firestore SDK cases verified under Robolectric)
        assertTrue(OutboxRetryClassifier.isRetryableFailure(IOException("timeout")))
        assertFalse(OutboxRetryClassifier.isRetryableFailure(IllegalArgumentException("bad payload")))
        assertFalse(OutboxRetryClassifier.isRetryableFailure(IllegalStateException("admin only")))
    }

    @Test
    fun `notificationTonePreset and scheduleTimeValidator behave deterministically`() {
        assertEquals(NotificationTonePreset.CRYSTAL_CHIME, NotificationTonePreset.fromRaw("CRYSTAL_CHIME"))
        assertEquals(NotificationTonePreset.SILENT, NotificationTonePreset.fromRaw("SILENT"))
        assertEquals(NotificationTonePreset.SYSTEM_DEFAULT, NotificationTonePreset.fromRaw("UNKNOWN_TONE"))
        assertEquals(NotificationTonePreset.SYSTEM_DEFAULT, NotificationTonePreset.fromRaw(null))

        val now = 1_700_000_000_000L
        assertTrue(ScheduleTimeValidator.validateFutureTime(now + 120_000L, nowMillis = now) is ScheduleValidationResult.Valid)
        assertTrue(ScheduleTimeValidator.validateFutureTime(now - 5_000L, nowMillis = now) is ScheduleValidationResult.Invalid)
        assertTrue(ScheduleTimeValidator.validateFutureTime(now + 10_000L, nowMillis = now) is ScheduleValidationResult.Invalid)
    }

    @Test
    fun `username policy blocks reserved handles and builds deterministic direct chat ids`() {
        assertTrue(UsernamePolicy.isReserved("admin"))
        assertTrue(UsernamePolicy.isReserved("WESAL"))
        assertTrue(UsernamePolicy.validate("admin") is UsernameValidationResult.Invalid)
        assertTrue(UsernamePolicy.validate("support") is UsernameValidationResult.Invalid)

        assertEquals("alice_bob", UsernamePolicy.directChatId("bob", "alice"))
        assertEquals("alice_bob", UsernamePolicy.directChatId("  alice ", "bob"))
        assertEquals("alice_self", UsernamePolicy.directChatId("alice", "alice"))
    }

    @Test
    fun `statusRepository computeAudienceUids respects privacy modes, contacts, and blocked users`() {
        val contacts = setOf("bob", "carol", "blocked_user")
        val blocked = setOf("blocked_user")

        val contactsAudience = com.example.data.repository.StatusRepository.computeAudienceUids(
            authorUid = "alice",
            privacyMode = StoryPrivacy.CONTACTS,
            contactIds = contacts,
            blockedIds = blocked,
            allowedViewerIds = emptyList(),
            excludedViewerIds = listOf("carol"),
        )
        assertEquals("alice", contactsAudience.first())
        assertTrue("bob" in contactsAudience)
        assertFalse("carol" in contactsAudience)
        assertFalse("blocked_user" in contactsAudience)

        val customAudience = com.example.data.repository.StatusRepository.computeAudienceUids(
            authorUid = "alice",
            privacyMode = StoryPrivacy.CUSTOM,
            contactIds = contacts,
            blockedIds = blocked,
            allowedViewerIds = listOf("carol", "blocked_user", "vip"),
            excludedViewerIds = emptyList(),
        )
        assertTrue("alice" in customAudience)
        assertTrue("carol" in customAudience)
        assertTrue("vip" in customAudience)
        assertFalse("bob" in customAudience)
        assertFalse("blocked_user" in customAudience)
    }

    @Test
    fun `voiceNoteManager max recording duration and message delivery fields are consistent`() {
        assertEquals(120_000L, com.example.data.media.VoiceNoteManager.MAX_RECORDING_DURATION_MS)
        assertEquals(10L * 1024L * 1024L, com.example.data.media.VoiceNoteManager.MAX_VOICE_BYTES)

        val voiceMsg = com.example.data.model.Message(
            id = "m1",
            chatId = "alice_bob",
            senderId = "alice",
            type = MessageType.AUDIO.name,
            mediaUrl = "https://storage.example/voice_messages/alice_bob/m1.m4a",
            storagePath = "voice_messages/alice_bob/m1.m4a",
            uploadStatus = "UPLOADED",
            durationMs = 95_000L,
            deliveredTo = listOf("alice", "bob"),
            readBy = listOf("alice"),
        )
        assertEquals(MessageType.AUDIO, voiceMsg.resolvedType())
        assertTrue("bob" in voiceMsg.deliveredTo)
        assertFalse("bob" in voiceMsg.readBy)
    }

    @Test
    fun `voiceNoteManager downsampleWaveform preserves genuine amplitudes without synthetic wave generation`() {
        val emptyWave = com.example.data.media.VoiceNoteManager.downsampleWaveform(emptyList(), targetBars = 28)
        assertEquals(28, emptyWave.size)
        assertTrue(emptyWave.all { it == 8L })

        val singleWave = com.example.data.media.VoiceNoteManager.downsampleWaveform(listOf(64L), targetBars = 12)
        assertEquals(12, singleWave.size)
        assertTrue(singleWave.all { it == 64L })

        val rawSamples = listOf(2L, 35L, 88L, 140L, 18L)
        val sampled = com.example.data.media.VoiceNoteManager.downsampleWaveform(rawSamples, targetBars = 5)
        assertEquals(listOf(8L, 35L, 88L, 100L, 18L), sampled)

        val downsampled = com.example.data.media.VoiceNoteManager.downsampleWaveform((1L..60L).toList(), targetBars = 10)
        assertEquals(10, downsampled.size)
        assertTrue(downsampled.all { it in 8L..100L })
        assertTrue(downsampled.first() < downsampled.last())
    }

    @Test
    fun `statusType TEXT and StatusBackgroundPreset resolve cleanly with contacts visibility`() {
        assertEquals(StatusType.TEXT, StatusType.fromRaw("TEXT"))
        assertEquals(StatusBackgroundPreset.ROYAL_BLUE, StatusBackgroundPreset.fromId("ROYAL_BLUE"))
        assertEquals(StatusBackgroundPreset.EMERALD, StatusBackgroundPreset.fromId("NON_EXISTENT"))

        val textStatus = StatusItem(
            id = "st_txt_1",
            authorId = "alice",
            type = StatusType.TEXT.name,
            caption = "مساء النور",
            backgroundPreset = StatusBackgroundPreset.AMETHYST.id,
            privacyMode = StoryPrivacy.CONTACTS.name,
            active = true,
            archived = false,
        )
        assertEquals(StatusType.TEXT, textStatus.resolvedType())
        assertTrue(textStatus.isVisibleTo("bob", setOf("alice")))
        assertFalse(textStatus.isVisibleTo("stranger", emptySet()))
    }

    @Test
    fun `email policy validates format, normalizes whitespace, and enforces max length`() {
        assertNull(EmailPolicy.validate("  Ahmed.Ali@Gmail.Com "))
        assertEquals("ahmed.ali@gmail.com", EmailPolicy.normalize("  Ahmed.Ali@Gmail.Com "))

        assertTrue(EmailPolicy.validate("   ") != null)
        assertTrue(EmailPolicy.validate("invalid-email") != null)
        assertTrue(EmailPolicy.validate("user@") != null)
        val oversized = "${"a".repeat(246)}@mail.com"
        assertTrue(oversized.length > EmailPolicy.MAX_LENGTH)
        assertTrue(EmailPolicy.validate(oversized) != null)
    }

    @Test
    fun `outboxRetryClassifier distinguishes transient network errors from Supabase config, auth, and bad-request failures`() {
        assertFalse(OutboxRetryClassifier.isRetryableFailure(SupabaseConfigurationException("Supabase not configured")))
        assertFalse(OutboxRetryClassifier.isRetryableFailure(SupabaseAccessDeniedException(403, "Access denied")))
        assertFalse(OutboxRetryClassifier.isRetryableFailure(SupabaseBadRequestException(413, "Payload too large")))
        assertTrue(OutboxRetryClassifier.isRetryableFailure(SupabaseNetworkException(503, "Temporary upstream error")))
        assertTrue(OutboxRetryClassifier.isRetryableFailure(IOException("Connection timed out")))
    }

    @Test
    fun `profile badges and avatar frames resolve defaults and fallbacks deterministically`() {
        assertEquals(ProfileBadgePreset.VERIFIED_CHECK, ProfileBadgePreset.fromRaw("VERIFIED_CHECK"))
        assertEquals(ProfileBadgePreset.PREMIUM_STAR, ProfileBadgePreset.fromRaw("PREMIUM_STAR"))
        assertEquals(ProfileBadgePreset.NONE, ProfileBadgePreset.fromRaw("UNKNOWN_BADGE"))
        assertEquals(ProfileBadgePreset.NONE, ProfileBadgePreset.fromRaw(null))

        assertEquals(AvatarFramePreset.ROYAL_GOLD, AvatarFramePreset.fromRaw("ROYAL_GOLD"))
        assertEquals(AvatarFramePreset.TELEGRAM_BLUE, AvatarFramePreset.fromRaw("TELEGRAM_BLUE"))
        assertEquals(AvatarFramePreset.CLASSIC, AvatarFramePreset.fromRaw("UNKNOWN_FRAME"))
        assertEquals(AvatarFramePreset.CLASSIC, AvatarFramePreset.fromRaw(null))

        val defaultPrivate = PrivateUser(uid = "u1", displayName = "سارة")
        assertEquals(ProfileBadgePreset.NONE, defaultPrivate.resolvedProfileBadge())
        assertEquals(AvatarFramePreset.CLASSIC, defaultPrivate.resolvedAvatarFrame())

        val customizedDir = DirectoryUser(
            uid = "u2",
            displayName = "خالد",
            profileBadge = ProfileBadgePreset.CROWN_GOLD.name,
            avatarFrame = AvatarFramePreset.AURORA_PRISM.name,
        )
        assertEquals(ProfileBadgePreset.CROWN_GOLD, customizedDir.resolvedProfileBadge())
        assertEquals(AvatarFramePreset.AURORA_PRISM, customizedDir.resolvedAvatarFrame())
    }

    @Test
    fun `backupPayloadCodec merges lists and folders non-destructively without losing new entries`() {
        val mergedIds = BackupPayloadCodec.mergeUniqueOrdered(
            current = listOf("chat_new", "chat_shared"),
            restored = listOf("chat_shared", "chat_old"),
            maxItems = 10,
        )
        assertEquals(listOf("chat_new", "chat_shared", "chat_old"), mergedIds)

        val currentFolder = CustomFolder(id = "f1", name = "العمل", chatIds = listOf("chat_new"))
        val restoredFolderSameId = CustomFolder(id = "f1", name = "العمل", chatIds = listOf("chat_new", "chat_old"))
        val restoredFolderOnlyInBackup = CustomFolder(id = "f2", name = "العائلة", chatIds = listOf("chat_fam"))

        val mergedRaw = BackupPayloadCodec.mergeFolders(
            currentRaw = listOf(currentFolder.encode()),
            restoredRaw = listOf(restoredFolderSameId.encode(), restoredFolderOnlyInBackup.encode()),
        )
        val mergedDecoded = mergedRaw.mapNotNull { CustomFolder.decode(it) }
        assertEquals(2, mergedDecoded.size)
        assertEquals(listOf("chat_new", "chat_old"), mergedDecoded[0].chatIds)
        assertEquals("العائلة", mergedDecoded[1].name)
        assertEquals(listOf("chat_fam"), mergedDecoded[1].chatIds)
    }

    @Test
    fun `cachedAuthSession builds claimed fallback profile`() {
        val session = CachedAuthSession(
            uid = "u_cached",
            displayName = "أحمد",
            username = "ahmed_99",
            normalizedUsername = "ahmed_99",
            email = "ahmed@example.com",
            profileBadge = ProfileBadgePreset.VERIFIED_CHECK.name,
            avatarFrame = AvatarFramePreset.TELEGRAM_BLUE.name,
            profileTheme = ProfileThemePreset.EMERALD_GOLD.name,
        )
        val fallback = session.toPrivateUserFallback()
        assertTrue(fallback.hasClaimedUsername())
        assertEquals("ahmed_99", fallback.normalizedUsername)
        assertEquals(ProfileBadgePreset.VERIFIED_CHECK, fallback.resolvedProfileBadge())
        assertEquals(AvatarFramePreset.TELEGRAM_BLUE, fallback.resolvedAvatarFrame())
    }
}
