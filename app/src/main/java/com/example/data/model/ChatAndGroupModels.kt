package com.example.data.model

import androidx.annotation.Keep
import androidx.compose.runtime.Immutable
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.Exclude
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class ChatType {
    DIRECT,
    GROUP,
    CHANNEL;

    companion object {
        fun fromRaw(raw: String?): ChatType =
            entries.firstOrNull { it.name == raw } ?: DIRECT
    }
}

enum class GroupActivityType(val labelAr: String, val badgeEmoji: String) {
    EVENT("فعالية", "📅"),
    ANNOUNCEMENT("إعلان", "📢"),
    TASK("مهمة", "✅");

    companion object {
        fun fromRaw(raw: String?): GroupActivityType =
            entries.firstOrNull { it.name == raw } ?: EVENT
    }
}

enum class RsvpResponse(val labelAr: String) {
    GOING("سأحضر"),
    MAYBE("ربما"),
    DECLINED("أعتذر");

    companion object {
        fun fromRaw(raw: String?): RsvpResponse? =
            entries.firstOrNull { it.name == raw }
    }
}

@Immutable
@Keep
@IgnoreExtraProperties
data class Chat(
    @DocumentId val id: String = "",
    val type: String = "DIRECT",
    val title: String = "",
    val description: String? = null,
    val participantIds: List<String> = emptyList(),
    val participantNames: Map<String, String> = emptyMap(),
    val adminIds: List<String> = emptyList(),
    val publicChannel: Boolean = false,
    val channelHandle: String? = null,
    val inviteCode: String? = null,
    val memberPermissions: Map<String, Boolean> = emptyMap(),
    val subscriberCount: Long = 0L,
    val lastMessageText: String = "",
    val lastMessageType: String = "TEXT",
    val lastMessageSenderId: String = "",
    @ServerTimestamp val lastMessageAt: Timestamp? = null,
    val unreadCounts: Map<String, Long> = emptyMap(),
    val pinnedMessageId: String? = null,
    val pinnedMessagePreview: String? = null,
    val disappearAfterSeconds: Long = 0L,
    val themePreset: String? = null,
    val typingUsers: Map<String, Timestamp> = emptyMap(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
    @get:Exclude val pendingSync: Boolean = false,
) {
    fun resolvedType(): ChatType = ChatType.fromRaw(type)

    fun resolvedLastMessageType(): MessageType = MessageType.fromRaw(lastMessageType)

    fun resolvedThemePreset(): String? = themePreset?.takeIf { it.isNotBlank() }

    fun displayTitle(
        currentUserId: String,
        directoryMap: Map<String, DirectoryUser> = emptyMap(),
    ): String {
        when (resolvedType()) {
            ChatType.GROUP -> return title.ifBlank { "مجموعة" }
            ChatType.CHANNEL -> return title.ifBlank { "قناة" }
            ChatType.DIRECT -> {
                val otherId = participantIds.firstOrNull { it != currentUserId }
                return if (otherId != null) {
                    directoryMap[otherId]?.displayName?.takeIf { it.isNotBlank() }
                        ?: participantNames[otherId]?.takeIf { it.isNotBlank() }
                        ?: "مستخدم وصال"
                } else {
                    "الرسائل المحفوظة"
                }
            }
        }
    }

    fun peerId(currentUserId: String): String? =
        if (resolvedType() == ChatType.DIRECT) participantIds.firstOrNull { it != currentUserId } else null

    fun unreadCountFor(uid: String): Int =
        (unreadCounts[uid] as? Number)?.toInt() ?: 0

    fun canPost(uid: String): Boolean {
        return when (resolvedType()) {
            ChatType.CHANNEL -> uid in adminIds
            ChatType.GROUP -> if (uid in adminIds) true else memberPermissions["sendMessages"] ?: true
            ChatType.DIRECT -> true
        }
    }

    fun canCreatePoll(uid: String): Boolean {
        return when (resolvedType()) {
            ChatType.CHANNEL -> uid in adminIds
            ChatType.GROUP -> if (uid in adminIds) true else memberPermissions["createPolls"] ?: true
            ChatType.DIRECT -> true
        }
    }

    fun effectiveMemberCount(): Int =
        maxOf(participantIds.size, subscriberCount.toInt())

    fun activeTypingNames(
        currentUserId: String,
        nowMillis: Long = System.currentTimeMillis(),
        directoryMap: Map<String, DirectoryUser> = emptyMap(),
        ttlMillis: Long = TYPING_TTL_MS,
    ): List<String> {
        return typingUsers.entries
            .filter { (uid, ts) ->
                uid != currentUserId && (nowMillis - ts.toDate().time) in -TYPING_FUTURE_SKEW_MS..ttlMillis
            }
            .sortedByDescending { it.value.toDate().time }
            .map { (uid, _) ->
                directoryMap[uid]?.displayName?.takeIf { it.isNotBlank() }
                    ?: participantNames[uid]?.takeIf { it.isNotBlank() }
                    ?: "مستخدم"
            }
    }

    fun nextTypingExpiryDelayMillis(
        currentUserId: String,
        nowMillis: Long = System.currentTimeMillis(),
        ttlMillis: Long = TYPING_TTL_MS,
    ): Long? {
        return typingUsers.entries
            .filter { (uid, ts) ->
                uid != currentUserId && (nowMillis - ts.toDate().time) in -TYPING_FUTURE_SKEW_MS..ttlMillis
            }
            .minOfOrNull { (_, ts) ->
                (ts.toDate().time + ttlMillis - nowMillis + 50L).coerceAtLeast(100L)
            }
    }

    companion object {
        const val TYPING_TTL_MS: Long = 7_500L
        const val TYPING_FUTURE_SKEW_MS: Long = 10_000L

        fun formatTypingSummary(typingNames: List<String>, isGroup: Boolean): String {
            if (typingNames.isEmpty()) return ""
            if (!isGroup) return "يكتب الآن…"
            return when (typingNames.size) {
                1 -> "${typingNames[0]} يكتب…"
                2 -> "${typingNames[0]} و${typingNames[1]} يكتبان…"
                else -> "${typingNames[0]} و${typingNames.size - 1} آخرين يكتبون…"
            }
        }
    }
}

@Immutable
@Keep
@IgnoreExtraProperties
data class GroupActivity(
    @DocumentId val id: String = "",
    val chatId: String = "",
    val creatorId: String = "",
    val creatorName: String = "",
    val participantIds: List<String> = emptyList(),
    val type: String = "EVENT",
    val title: String = "",
    val description: String = "",
    val scheduledAtMillis: Long = 0L,
    val rsvps: Map<String, String> = emptyMap(),
    val completedBy: List<String> = emptyList(),
    val completed: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
) {
    fun resolvedType(): GroupActivityType = GroupActivityType.fromRaw(type)
    fun rsvpFor(uid: String): RsvpResponse? = RsvpResponse.fromRaw(rsvps[uid])
    fun goingCount(): Int = rsvps.values.count { it == RsvpResponse.GOING.name }
    fun maybeCount(): Int = rsvps.values.count { it == RsvpResponse.MAYBE.name }
}
