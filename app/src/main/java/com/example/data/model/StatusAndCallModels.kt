package com.example.data.model

import androidx.annotation.Keep
import androidx.compose.runtime.Immutable
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class StatusType {
    TEXT,
    IMAGE,
    VIDEO;

    companion object {
        fun fromRaw(raw: String?): StatusType =
            entries.firstOrNull { it.name == raw } ?: IMAGE
    }
}

enum class StatusBackgroundPreset(
    val id: String,
    val labelAr: String,
    val startHex: Long,
    val endHex: Long,
) {
    EMERALD("EMERALD", "زمردي", 0xFF047857, 0xFF0F766E),
    ROYAL_BLUE("ROYAL_BLUE", "أزرق ملكي", 0xFF1D4ED8, 0xFF0369A1),
    AMETHYST("AMETHYST", "بنفسجي", 0xFF6D28D9, 0xFF9333EA),
    SUNSET("SUNSET", "غروب دافئ", 0xFFC2410C, 0xFFBE185D),
    OBSIDIAN("OBSIDIAN", "داكن فاخر", 0xFF1E293B, 0xFF0F172A);

    companion object {
        fun fromId(raw: String?): StatusBackgroundPreset =
            entries.firstOrNull { it.id == raw } ?: EMERALD
    }
}

enum class StoryPrivacy(val labelAr: String, val descriptionAr: String) {
    EVERYONE("كل جهاتي", "تظهر القصة لجميع جهات اتصالك غير المحظورين حالياً (بحد أقصى 200 مستخدم)"),
    CONTACTS("جهات الاتصال", "تظهر القصة للمستخدمين في قائمة جهات اتصالك فقط"),
    EXCLUDE("الكل باستثناء…", "إخفاء القصة عن أشخاص محددين"),
    CUSTOM("مخصص", "تحديد من يمكنه مشاهدة القصة فقط");

    companion object {
        fun fromRaw(raw: String?): StoryPrivacy =
            entries.firstOrNull { it.name == raw } ?: CONTACTS
    }
}

@Immutable
@Keep
@IgnoreExtraProperties
data class StatusItem(
    @DocumentId val id: String = "",
    val authorId: String = "",
    val authorName: String = "",
    val authorColorIndex: Long = 0L,
    val type: String = "IMAGE",
    val caption: String? = null,
    val backgroundPreset: String? = null,
    val mediaBase64: String? = null,
    val mediaUrl: String? = null,
    val storagePath: String? = null,
    val thumbnailBase64: String? = null,
    val thumbnailUrl: String? = null,
    val privacyMode: String = "CONTACTS",
    val audienceUids: List<String> = emptyList(),
    val allowedViewerIds: List<String> = emptyList(),
    val excludedViewerIds: List<String> = emptyList(),
    val reactions: Map<String, String> = emptyMap(),
    val viewerIds: List<String> = emptyList(),
    val active: Boolean = true,
    val archived: Boolean = false,
    val editedAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    val expiresAt: Timestamp? = null,
) {
    fun resolvedType(): StatusType = StatusType.fromRaw(type)
    fun resolvedPrivacy(): StoryPrivacy = StoryPrivacy.fromRaw(privacyMode)

    fun isVisibleTo(viewerUid: String, contactIds: Set<String>): Boolean {
        if (authorId == viewerUid) return true
        if (!active || archived) return false
        val privacy = resolvedPrivacy()
        if (viewerUid in excludedViewerIds && privacy != StoryPrivacy.EVERYONE) return false
        return when (privacy) {
            StoryPrivacy.EVERYONE -> if (audienceUids.isNotEmpty()) {
                viewerUid in audienceUids
            } else {
                authorId in contactIds
            }
            StoryPrivacy.CONTACTS -> if (audienceUids.isNotEmpty()) {
                viewerUid in audienceUids
            } else {
                authorId in contactIds
            }
            StoryPrivacy.EXCLUDE -> if (audienceUids.isNotEmpty()) {
                viewerUid in audienceUids
            } else {
                authorId in contactIds
            }
            StoryPrivacy.CUSTOM -> viewerUid in allowedViewerIds || viewerUid in audienceUids
        }
    }
}

@Immutable
data class AuthorStatusGroup(
    val authorId: String,
    val authorName: String,
    val authorColorIndex: Int,
    val statuses: List<StatusItem>,
    val hasUnseen: Boolean,
    val isMuted: Boolean = false,
    val authorPhotoBase64: String? = null,
)

enum class CallType {
    AUDIO,
    VIDEO;

    companion object {
        fun fromRaw(raw: String?): CallType =
            entries.firstOrNull { it.name == raw } ?: AUDIO
    }
}

enum class CallStatus(val labelAr: String) {
    INITIATING("جارٍ بدء المكالمة…"),
    RINGING("يرن الآن…"),
    ACCEPTED("تم الرد…"),
    CONNECTING("جارٍ الاتصال…"),
    ACTIVE("متصل"),
    REJECTED("مكالمة مرفوضة"),
    DECLINED("مكالمة مرفوضة"),
    MISSED("مكالمة فائتة"),
    CANCELLED("مكالمة ملغاة"),
    ENDED("انتهت المكالمة"),
    FAILED("فشل الاتصال");

    fun isTerminal(): Boolean =
        this == REJECTED ||
            this == DECLINED ||
            this == MISSED ||
            this == CANCELLED ||
            this == ENDED ||
            this == FAILED

    fun isOngoing(): Boolean = !isTerminal()

    fun isMissedOrRejected(): Boolean =
        this == MISSED ||
            this == REJECTED ||
            this == DECLINED ||
            this == CANCELLED ||
            this == FAILED

    fun canTransitionTo(next: CallStatus): Boolean {
        if (isTerminal()) return false
        if (this == next) return true
        return when (this) {
            INITIATING -> next == RINGING ||
                next == CANCELLED ||
                next == FAILED ||
                next == ENDED
            RINGING -> next == ACCEPTED ||
                next == CONNECTING ||
                next == ACTIVE ||
                next == REJECTED ||
                next == DECLINED ||
                next == MISSED ||
                next == CANCELLED ||
                next == ENDED ||
                next == FAILED
            ACCEPTED -> next == CONNECTING ||
                next == ACTIVE ||
                next == ENDED ||
                next == FAILED ||
                next == CANCELLED
            CONNECTING -> next == ACTIVE ||
                next == ENDED ||
                next == FAILED
            ACTIVE -> next == ENDED || next == FAILED
            else -> false
        }
    }

    companion object {
        fun fromRaw(raw: String?): CallStatus =
            entries.firstOrNull { it.name == raw } ?: ENDED
    }
}

@Immutable
@Keep
@IgnoreExtraProperties
data class CallRecord(
    @DocumentId val id: String = "",
    val callerId: String = "",
    val callerName: String = "",
    val calleeId: String = "",
    val calleeName: String = "",
    val participantIds: List<String> = emptyList(),
    val activeParticipantIds: List<String> = emptyList(),
    val groupCall: Boolean = false,
    val chatId: String? = null,
    val chatTitle: String = "",
    val callType: String = "AUDIO",
    val status: String = "RINGING",
    val durationSeconds: Long = 0L,
    val offerSdp: String? = null,
    val answerSdp: String? = null,
    val callerVideoEnabled: Boolean = true,
    val calleeVideoEnabled: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun resolvedCallType(): CallType = CallType.fromRaw(callType)
    fun resolvedStatus(): CallStatus = CallStatus.fromRaw(status)

    companion object {
        fun pairKey(uidA: String, uidB: String): String =
            listOf(uidA.trim(), uidB.trim()).sorted().joinToString("_")
    }
}

@Keep
@IgnoreExtraProperties
data class CallPeerSignal(
    @DocumentId val id: String = "",
    val callerId: String = "",
    val calleeId: String = "",
    val participantIds: List<String> = emptyList(),
    val offerSdp: String? = null,
    val answerSdp: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class IceCandidateSignal(
    @DocumentId val id: String = "",
    val senderId: String = "",
    val participantIds: List<String> = emptyList(),
    val sdpMid: String = "",
    val sdpMLineIndex: Int = 0,
    val candidate: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
)
