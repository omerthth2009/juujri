package com.example.data.model

import androidx.annotation.Keep
import androidx.compose.runtime.Immutable
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class PresenceStatus(
    val labelAr: String,
    val badgeEmoji: String,
    val showsOnlineDot: Boolean,
) {
    AVAILABLE("متاح", "🟢", true),
    BUSY("مشغول", "🔴", true),
    STUDYING("أدرس", "📚", true),
    WORKING("أعمل", "💻", true),
    AWAY("بالخارج", "🌙", false),
    INVISIBLE("مخفي", "👻", false);

    companion object {
        fun fromRaw(raw: String?): PresenceStatus = when (raw) {
            "ONLINE" -> AVAILABLE
            "OFFLINE", "RECENTLY" -> AWAY
            else -> entries.firstOrNull { it.name == raw } ?: AVAILABLE
        }
    }
}

enum class ProfileThemePreset(
    val labelAr: String,
    val startColorLong: Long,
    val endColorLong: Long,
) {
    DEFAULT("افتراضي أنيق", 0xFF283B70, 0xFF4C6EF5),
    EMERALD_GOLD("زمردي ذهبي", 0xFF047857, 0xFFF59E0B),
    OCEAN_MIST("ضباب المحيط", 0xFF0284C7, 0xFF38BDF8),
    ROSE_QUARTZ("كوارتز وردي", 0xFFBE185D, 0xFFFB7185),
    MIDNIGHT_AURORA("شفق منتصف الليل", 0xFF4338CA, 0xFF0EA5E9);

    companion object {
        fun fromRaw(raw: String?): ProfileThemePreset =
            entries.firstOrNull { it.name == raw } ?: DEFAULT
    }
}

enum class ProfileBadgePreset(
    val labelAr: String,
    val startColorLong: Long,
    val endColorLong: Long,
) {
    NONE("بدون شارة", 0xFF64748B, 0xFF94A3B8),
    VERIFIED_CHECK("موثّق", 0xFF2AABEE, 0xFF0088CC),
    PREMIUM_STAR("نجمة بريميوم", 0xFF8B5CF6, 0xFFEC4899),
    CROWN_GOLD("تاج ملكي", 0xFFFDE047, 0xFFD97706),
    DIAMOND_GEM("جوهرة", 0xFF38BDF8, 0xFF2563EB),
    FLAME_STREAK("شعلة", 0xFFFB923C, 0xFFEF4444),
    HEART_PULSE("قلب", 0xFFF472B6, 0xFFE11D48),
    BOLT_FLASH("برق", 0xFFFACC15, 0xFFEA580C),
    CRESCENT_NIGHT("هلال", 0xFF6366F1, 0xFF14B8A6),
    ROCKET_PRO("صاروخ", 0xFF0EA5E9, 0xFF7C3AED),
    SHIELD_TRUST("درع الأمان", 0xFF34D399, 0xFF047857),
    COFFEE_CHILL("قهوة", 0xFFD97706, 0xFF78350F);

    companion object {
        fun fromRaw(raw: String?): ProfileBadgePreset =
            entries.firstOrNull { it.name == raw } ?: NONE
    }
}

enum class AvatarFramePreset(
    val labelAr: String,
    val startColorLong: Long,
    val endColorLong: Long,
) {
    CLASSIC("كلاسيكي", 0xFFFFFFFF, 0xFFE2E8F0),
    EMERALD_HALO("هالة زمردية", 0xFF10B981, 0xFF2DD4BF),
    ROYAL_GOLD("ذهبي ملكي", 0xFFF59E0B, 0xFFFDE047),
    TELEGRAM_BLUE("أزرق سماوي", 0xFF2AABEE, 0xFF38BDF8),
    AURORA_PRISM("أورورا قزحي", 0xFF8B5CF6, 0xFFEC4899),
    ROSE_VELVET("مخملي وردي", 0xFFF43F5E, 0xFFFB7185);

    companion object {
        fun fromRaw(raw: String?): AvatarFramePreset =
            entries.firstOrNull { it.name == raw } ?: CLASSIC
    }
}

enum class VisibilityLevel(val labelAr: String) {
    EVERYONE("الجميع"),
    CONTACTS("جهات الاتصال"),
    NOBODY("لا أحد");

    companion object {
        fun fromRaw(raw: String?): VisibilityLevel =
            entries.firstOrNull { it.name == raw } ?: EVERYONE
    }
}

@Immutable
@Keep
@IgnoreExtraProperties
data class PrivateUser(
    @DocumentId val id: String = "",
    val uid: String = "",
    val displayName: String = "",
    val username: String? = null,
    val normalizedUsername: String? = null,
    val email: String? = null,
    val about: String = "",
    val photoUrl: String? = null,
    val photoBase64: String? = null,
    val pinnedChatIds: List<String> = emptyList(),
    val archivedChatIds: List<String> = emptyList(),
    val mutedChatIds: List<String> = emptyList(),
    val blockedUserIds: List<String> = emptyList(),
    val savedContactIds: List<String> = emptyList(),
    val recentDiscoveredIds: List<String> = emptyList(),
    val mutedStoryAuthorIds: List<String> = emptyList(),
    val customFolders: List<String> = emptyList(),
    val lastSeenPrivacy: String = "EVERYONE",
    val profilePhotoPrivacy: String = "EVERYONE",
    val storyPrivacyDefault: String = "CONTACTS",
    val storyExcludedIds: List<String> = emptyList(),
    val readReceiptsEnabled: Boolean = true,
    val wallpaperPreset: String = "AURORA_LAVENDER",
    val fcmToken: String? = null,
    val onlineStatus: String = "ONLINE",
    val presenceStatus: String = "AVAILABLE",
    val customStatusText: String = "",
    val profileTheme: String = "DEFAULT",
    val profileBadge: String = "NONE",
    val avatarFrame: String = "CLASSIC",
    val profileCoverBase64: String? = null,
    val profileLinks: List<String> = emptyList(),
    @ServerTimestamp val lastSeen: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun hasClaimedUsername(): Boolean =
        !username.isNullOrBlank() && !normalizedUsername.isNullOrBlank()

    fun decodedFolders(): List<CustomFolder> = customFolders.mapNotNull { CustomFolder.decode(it) }
    fun resolvedLastSeenPrivacy(): VisibilityLevel = VisibilityLevel.fromRaw(lastSeenPrivacy)
    fun resolvedPhotoPrivacy(): VisibilityLevel = VisibilityLevel.fromRaw(profilePhotoPrivacy)
    fun resolvedStoryPrivacy(): StoryPrivacy = StoryPrivacy.fromRaw(storyPrivacyDefault)
    fun resolvedPresenceStatus(): PresenceStatus = PresenceStatus.fromRaw(presenceStatus)
    fun resolvedProfileBadge(): ProfileBadgePreset = ProfileBadgePreset.fromRaw(profileBadge)
    fun resolvedAvatarFrame(): AvatarFramePreset = AvatarFramePreset.fromRaw(avatarFrame)
}

@Immutable
data class CachedAuthSession(
    val uid: String = "",
    val displayName: String = "",
    val username: String = "",
    val normalizedUsername: String = "",
    val about: String = "",
    val email: String = "",
    val photoUrl: String = "",
    val profileBadge: String = "NONE",
    val avatarFrame: String = "CLASSIC",
    val profileTheme: String = "DEFAULT",
    val hasClaimedUsername: Boolean = false,
    val providerId: String = "google.com",
    val lastSignedInAtMillis: Long = 0L,
    val lastProfileSyncAtMillis: Long = 0L,
) {
    fun toPrivateUserFallback(): PrivateUser = PrivateUser(
        id = uid,
        uid = uid,
        displayName = displayName.ifBlank { "مستخدم وصال" },
        username = username.takeIf { it.isNotBlank() },
        normalizedUsername = normalizedUsername.takeIf { it.isNotBlank() },
        email = email.takeIf { it.isNotBlank() },
        photoUrl = photoUrl.takeIf { it.isNotBlank() },
        about = about.ifBlank { "متاح على وصال" },
        profileBadge = profileBadge.ifBlank { "NONE" },
        avatarFrame = avatarFrame.ifBlank { "CLASSIC" },
        profileTheme = profileTheme.ifBlank { "DEFAULT" },
    )
}

@Immutable
@Keep
@IgnoreExtraProperties
data class SessionRecord(
    @DocumentId val id: String = "",
    val deviceName: String = "",
    val platform: String = "",
    val appVersion: String = "",
    val currentSession: Boolean = false,
    val revoked: Boolean = false,
    @ServerTimestamp val lastActiveAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
)

@Immutable
@Keep
@IgnoreExtraProperties
data class DirectoryUser(
    @DocumentId val id: String = "",
    val uid: String = "",
    val displayName: String = "",
    val searchName: String = "",
    val username: String? = null,
    val normalizedUsername: String? = null,
    val searchUsername: String? = null,
    val about: String = "",
    val avatarColorIndex: Long = 0L,
    val photoUrl: String? = null,
    val photoBase64: String? = null,
    val online: Boolean = false,
    val presenceStatus: String = "AVAILABLE",
    val customStatusText: String = "",
    val profileTheme: String = "DEFAULT",
    val profileBadge: String = "NONE",
    val avatarFrame: String = "CLASSIC",
    val profileCoverBase64: String? = null,
    val profileLinks: List<String> = emptyList(),
    val discoverable: Boolean = true,
    val showOnlineStatus: Boolean = true,
    val showPhoto: Boolean = true,
    @ServerTimestamp val lastSeenAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun visiblePhotoBase64(): String? = if (showPhoto) photoBase64?.takeIf { it.isNotBlank() } else null
    fun visiblePhotoUrl(): String? = if (showPhoto) photoUrl?.takeIf { it.isNotBlank() } else null
    fun formattedUsername(): String? = username?.takeIf { it.isNotBlank() }?.let { "@$it" }
    fun resolvedPresenceStatus(): PresenceStatus = PresenceStatus.fromRaw(presenceStatus)
    fun visiblePresenceStatus(): PresenceStatus? =
        if (!showOnlineStatus) null else resolvedPresenceStatus().takeIf { it != PresenceStatus.INVISIBLE }
    fun visibleCustomStatusText(): String =
        if (!showOnlineStatus || resolvedPresenceStatus() == PresenceStatus.INVISIBLE) "" else customStatusText.trim()
    fun resolvedProfileBadge(): ProfileBadgePreset = ProfileBadgePreset.fromRaw(profileBadge)
    fun resolvedAvatarFrame(): AvatarFramePreset = AvatarFramePreset.fromRaw(avatarFrame)
}

enum class ContactRequestStatus(val labelAr: String) {
    PENDING("قيد الانتظار"),
    ACCEPTED("مقبول"),
    REJECTED("مرفوض"),
    CANCELLED("ملغى");

    companion object {
        fun fromRaw(raw: String?): ContactRequestStatus =
            entries.firstOrNull { it.name == raw } ?: PENDING
    }
}

@Immutable
@Keep
@IgnoreExtraProperties
data class ContactRequest(
    @DocumentId val id: String = "",
    val fromUid: String = "",
    val fromName: String = "",
    val fromUsername: String? = null,
    val toUid: String = "",
    val toName: String = "",
    val toUsername: String? = null,
    val participantIds: List<String> = emptyList(),
    val status: String = ContactRequestStatus.PENDING.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun resolvedStatus(): ContactRequestStatus = ContactRequestStatus.fromRaw(status)
}

@Immutable
@Keep
@IgnoreExtraProperties
data class ContactRecord(
    @DocumentId val id: String = "",
    val uid: String = "",
    val displayName: String = "",
    val username: String? = null,
    val normalizedUsername: String? = null,
    val requestId: String? = null,
    @ServerTimestamp val addedAt: Timestamp? = null,
) {
    fun formattedUsername(): String? = username?.takeIf { it.isNotBlank() }?.let { "@$it" }
}
