package com.example.data.model

import androidx.annotation.Keep
import androidx.compose.runtime.Immutable
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.Exclude
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import java.util.Date

enum class MessageType {
    TEXT,
    IMAGE,
    VIDEO,
    AUDIO,
    FILE,
    POLL,
    LOCATION,
    SYSTEM;

    companion object {
        fun fromRaw(raw: String?): MessageType =
            entries.firstOrNull { it.name == raw } ?: TEXT
    }
}

@Immutable
@Keep
@IgnoreExtraProperties
data class Message(
    @DocumentId val id: String = "",
    val messageId: String? = null,
    val chatId: String = "",
    val senderId: String = "",
    val senderName: String = "",
    val participantIds: List<String> = emptyList(),
    val type: String = "TEXT",
    val text: String = "",
    val mediaBase64: String? = null,
    val mediaUrl: String? = null,
    val storagePath: String? = null,
    val uploadStatus: String? = null,
    val deliveryStatus: String? = null,
    val thumbnailBase64: String? = null,
    val thumbnailUrl: String? = null,
    val thumbnailStoragePath: String? = null,
    val width: Long? = null,
    val height: Long? = null,
    val fileName: String? = null,
    val mimeType: String? = null,
    val fileSizeBytes: Long? = null,
    val durationMs: Long? = null,
    val waveform: List<Long>? = null,
    val replyToId: String? = null,
    val replyPreview: String? = null,
    val forwardedFrom: String? = null,
    val reactions: Map<String, String> = emptyMap(),
    val pollQuestion: String? = null,
    val pollOptions: List<String> = emptyList(),
    val pollVotes: Map<String, String> = emptyMap(),
    val pollAnonymous: Boolean = false,
    val pollMultiChoice: Boolean = false,
    val pollClosed: Boolean = false,
    val viewedBy: List<String> = emptyList(),
    val viewCount: Long = 0L,
    val important: Boolean = false,
    val ephemeral: Boolean = false,
    val revealedBy: List<String> = emptyList(),
    val locationLat: Double? = null,
    val locationLng: Double? = null,
    val locationLabel: String? = null,
    val editHistory: List<String> = emptyList(),
    val expiresAt: Timestamp? = null,
    val edited: Boolean = false,
    val editedAt: Timestamp? = null,
    val deliveredTo: List<String> = emptyList(),
    val readBy: List<String> = emptyList(),
    val deleted: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @get:Exclude val pendingSync: Boolean = false,
    @get:Exclude val localFilePath: String? = null,
    @get:Exclude val localThumbnailPath: String? = null,
    @get:Exclude val sendFailedError: String? = null,
) {
    fun resolvedType(): MessageType = MessageType.fromRaw(type)

    fun isExpired(nowMillis: Long = System.currentTimeMillis()): Boolean =
        expiresAt != null && expiresAt.toDate().time <= nowMillis

    fun groupedReactions(): List<Pair<String, Int>> {
        if (reactions.isEmpty()) return emptyList()
        return reactions.values
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .map { it.key to it.value }
    }

    fun voterIndicesFor(uid: String): Set<Int> {
        val raw = pollVotes[uid] ?: return emptySet()
        return raw.split(",").mapNotNull { it.trim().toIntOrNull() }.toSet()
    }

    fun votersForOption(optionIndex: Int): List<String> {
        return pollVotes.entries
            .filter { (_, raw) ->
                raw.split(",").any { it.trim().toIntOrNull() == optionIndex }
            }
            .map { it.key }
    }

    fun totalPollVoters(): Int = pollVotes.count { it.value.isNotBlank() }

    fun effectiveViewCount(): Int = maxOf(viewCount.toInt(), viewedBy.size)

    fun effectiveMessageId(): String = messageId?.takeIf { it.isNotBlank() } ?: id

    fun resolvedAspectRatio(defaultRatio: Float = 4f / 3f): Float {
        val w = width ?: return defaultRatio
        val h = height ?: return defaultRatio
        if (w <= 0L || h <= 0L) return defaultRatio
        return (w.toFloat() / h.toFloat()).coerceIn(0.68f, 1.85f)
    }

    fun hasRenderableMedia(): Boolean =
        !mediaUrl.isNullOrBlank() ||
            !thumbnailUrl.isNullOrBlank() ||
            !mediaBase64.isNullOrBlank() ||
            !thumbnailBase64.isNullOrBlank() ||
            !localFilePath.isNullOrBlank() ||
            !localThumbnailPath.isNullOrBlank()

    fun resolvedDeliveryStatus(currentUserId: String): String {
        if (!sendFailedError.isNullOrBlank() || deliveryStatus == "FAILED") return "FAILED"
        if (pendingSync || deliveryStatus == "SENDING" || deliveryStatus == "PENDING") return "PENDING"
        val peers = participantIds.filter { it != senderId && it != currentUserId }
        if (peers.isNotEmpty() && peers.any { it in readBy }) return "READ"
        if (peers.isNotEmpty() && peers.any { it in deliveredTo }) return "DELIVERED"
        return deliveryStatus?.takeIf { it.isNotBlank() } ?: "SENT"
    }
}

@Immutable
@Keep
@IgnoreExtraProperties
data class ScheduledMessage(
    @DocumentId val id: String = "",
    val chatId: String = "",
    val chatTitle: String = "",
    val text: String = "",
    val type: String = "TEXT",
    val scheduledForMillis: Long = 0L,
    val status: String = "PENDING",
    val replyToId: String? = null,
    val replyPreview: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
)

enum class OutboxStatus(val labelAr: String) {
    QUEUED("في انتظار الشبكة"),
    SENDING("جارٍ الإرسال…"),
    FAILED("تعذر الإرسال"),
    SENT("تم الإرسال");

    companion object {
        fun fromRaw(raw: String?): OutboxStatus =
            entries.firstOrNull { it.name == raw } ?: QUEUED
    }
}

@Immutable
@Keep
@IgnoreExtraProperties
data class OutboxMessage(
    @DocumentId val id: String = "",
    val chatId: String = "",
    val chatTitle: String = "",
    val type: String = "TEXT",
    val text: String = "",
    val mediaBase64: String? = null,
    val mediaUrl: String? = null,
    val storagePath: String? = null,
    val localFilePath: String? = null,
    val thumbnailBase64: String? = null,
    val thumbnailUrl: String? = null,
    val thumbnailStoragePath: String? = null,
    val localThumbnailPath: String? = null,
    val width: Long? = null,
    val height: Long? = null,
    val fileName: String? = null,
    val mimeType: String? = null,
    val fileSizeBytes: Long? = null,
    val durationMs: Long? = null,
    val waveform: List<Long>? = null,
    val replyToId: String? = null,
    val replyPreview: String? = null,
    val forwardedFrom: String? = null,
    val pollQuestion: String? = null,
    val pollOptions: List<String>? = null,
    val pollAnonymous: Boolean? = null,
    val pollMultiChoice: Boolean? = null,
    val important: Boolean = false,
    val ephemeral: Boolean = false,
    val locationLat: Double? = null,
    val locationLng: Double? = null,
    val locationLabel: String? = null,
    val expiresAtMillis: Long? = null,
    val status: String = OutboxStatus.QUEUED.name,
    val retryCount: Long = 0L,
    val maxRetries: Long = DEFAULT_MAX_RETRIES,
    val lastError: String = "",
    val nextRetryAtMillis: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun resolvedType(): MessageType = MessageType.fromRaw(type)

    fun resolvedStatus(): OutboxStatus = OutboxStatus.fromRaw(status)

    fun hasRemainingRetries(): Boolean = retryCount < maxRetries

    fun isReadyForAttempt(nowMillis: Long = System.currentTimeMillis()): Boolean {
        val state = resolvedStatus()
        if (state == OutboxStatus.FAILED || state == OutboxStatus.SENT) return false
        return hasRemainingRetries() && nextRetryAtMillis <= nowMillis
    }

    fun previewText(): String = when (resolvedType()) {
        MessageType.TEXT -> text.ifBlank { "رسالة نصية" }
        MessageType.IMAGE -> if (text.isNotBlank()) "📷 $text" else "📷 صورة"
        MessageType.VIDEO -> if (text.isNotBlank()) "🎬 $text" else "🎬 فيديو"
        MessageType.AUDIO -> "🎤 رسالة صوتية"
        MessageType.FILE -> "📎 ${fileName ?: "ملف"}"
        MessageType.POLL -> "📊 ${pollQuestion ?: text.ifBlank { "استطلاع" }}"
        MessageType.LOCATION -> "📍 ${locationLabel ?: "موقع مشارَك"}"
        MessageType.SYSTEM -> text
    }

    fun toPendingChatMessage(
        senderId: String,
        senderName: String,
        participantIds: List<String> = emptyList(),
    ): Message = Message(
        id = id,
        messageId = id,
        chatId = chatId,
        senderId = senderId,
        senderName = senderName,
        participantIds = participantIds,
        type = type,
        text = text,
        mediaBase64 = mediaBase64,
        mediaUrl = mediaUrl,
        storagePath = storagePath,
        uploadStatus = resolvedStatus().name,
        deliveryStatus = if (resolvedStatus() == OutboxStatus.FAILED) "FAILED" else "SENDING",
        thumbnailBase64 = thumbnailBase64,
        thumbnailUrl = thumbnailUrl,
        thumbnailStoragePath = thumbnailStoragePath,
        width = width,
        height = height,
        fileName = fileName,
        mimeType = mimeType,
        fileSizeBytes = fileSizeBytes,
        durationMs = durationMs,
        waveform = waveform,
        replyToId = replyToId,
        replyPreview = replyPreview,
        forwardedFrom = forwardedFrom,
        pollQuestion = pollQuestion,
        pollOptions = pollOptions ?: emptyList(),
        pollAnonymous = pollAnonymous ?: false,
        pollMultiChoice = pollMultiChoice ?: false,
        important = important,
        ephemeral = ephemeral,
        locationLat = locationLat,
        locationLng = locationLng,
        locationLabel = locationLabel,
        expiresAt = expiresAtMillis?.takeIf { it > 0L }?.let { Timestamp(Date(it)) },
        deliveredTo = listOf(senderId).filter { it.isNotBlank() },
        readBy = listOf(senderId).filter { it.isNotBlank() },
        createdAt = createdAt ?: Timestamp.now(),
        pendingSync = true,
        localFilePath = localFilePath,
        localThumbnailPath = localThumbnailPath,
        sendFailedError = lastError.takeIf { it.isNotBlank() && resolvedStatus() == OutboxStatus.FAILED },
    )

    companion object {
        const val DEFAULT_MAX_RETRIES = 6L
        private const val BASE_BACKOFF_MS = 10_000L
        private const val MAX_BACKOFF_MS = 15L * 60_000L

        fun computeBackoffDelayMillis(retryAttemptIndex: Int): Long {
            val clamped = retryAttemptIndex.coerceIn(0, 10)
            val multiplier = 1L shl clamped
            return (BASE_BACKOFF_MS * multiplier).coerceAtMost(MAX_BACKOFF_MS)
        }
    }
}
