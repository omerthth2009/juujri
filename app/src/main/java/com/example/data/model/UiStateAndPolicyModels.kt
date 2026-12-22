package com.example.data.model

import androidx.annotation.Keep
import androidx.compose.runtime.Immutable
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

sealed interface UsernameValidationResult {
    data class Valid(
        val username: String,
        val normalizedUsername: String,
    ) : UsernameValidationResult

    data class Invalid(val message: String) : UsernameValidationResult
}

sealed interface UsernameAvailability {
    data object Idle : UsernameAvailability
    data class Checking(val username: String) : UsernameAvailability
    data class Invalid(val message: String) : UsernameAvailability
    data class OwnCurrent(val username: String, val normalizedUsername: String) : UsernameAvailability
    data class Available(val username: String, val normalizedUsername: String) : UsernameAvailability
    data class Taken(val normalizedUsername: String) : UsernameAvailability
    data class Error(val message: String) : UsernameAvailability
}

sealed interface UsernameLookupState {
    data object Idle : UsernameLookupState
    data class Searching(val normalizedQuery: String) : UsernameLookupState
    data class Found(
        val user: DirectoryUser,
        val normalizedQuery: String,
        val suggestions: List<DirectoryUser> = emptyList(),
    ) : UsernameLookupState
    data class Suggestions(
        val users: List<DirectoryUser>,
        val normalizedQuery: String,
    ) : UsernameLookupState
    data class NotFound(val normalizedQuery: String) : UsernameLookupState
    data class InvalidFormat(val message: String) : UsernameLookupState
    data class Error(val message: String, val lastQuery: String) : UsernameLookupState
}

object UsernamePolicy {
    const val MIN_LENGTH = 4
    const val LEGACY_MIN_LENGTH = 3
    const val MAX_LENGTH = 30
    private val ALLOWED_CHARS_REGEX = Regex("^[a-zA-Z0-9_]+$")
    private val HAS_LETTER_REGEX = Regex(".*[a-zA-Z].*")
    val RESERVED_USERNAMES = setOf(
        "admin",
        "administrator",
        "root",
        "system",
        "support",
        "help",
        "wesal",
        "wesalapp",
        "official",
        "staff",
        "moderator",
        "mod",
        "security",
        "info",
        "contact",
        "privacy",
        "terms",
        "null",
        "undefined",
        "api",
        "app",
        "bot",
        "owner",
        "team",
        "service",
        "noreply",
        "anonymous",
        "guest",
        "status",
        "statuses",
        "settings",
    )

    fun normalizeInput(raw: String): String =
        raw.trim().removePrefix("@").trim()

    fun normalizeKey(raw: String): String =
        normalizeInput(raw).lowercase()

    fun isReserved(normalized: String): Boolean =
        normalized.lowercase() in RESERVED_USERNAMES

    fun validate(raw: String): UsernameValidationResult =
        validateInternal(raw = raw, minLength = MIN_LENGTH)

    /**
     * Validates an already-claimed username without silently rejecting or mutating
     * legacy 3-character handles that predate the 4-character minimum policy.
     */
    fun validateExisting(raw: String): UsernameValidationResult =
        validateInternal(raw = raw, minLength = LEGACY_MIN_LENGTH)

    fun isValidExistingUsername(raw: String): Boolean =
        validateExisting(raw) is UsernameValidationResult.Valid

    private fun validateInternal(raw: String, minLength: Int): UsernameValidationResult {
        val clean = normalizeInput(raw)
        if (clean.isEmpty()) {
            return UsernameValidationResult.Invalid("يرجى إدخال اسم مستخدم")
        }
        if (clean.any { it.isWhitespace() }) {
            return UsernameValidationResult.Invalid("اسم المستخدم لا يمكن أن يحتوي على مسافات")
        }
        if (clean.length < minLength) {
            return UsernameValidationResult.Invalid("يجب أن يكون اسم المستخدم $minLength أحرف على الأقل")
        }
        if (clean.length > MAX_LENGTH) {
            return UsernameValidationResult.Invalid("يجب أن لا يتجاوز اسم المستخدم 30 حرفاً")
        }
        if (!ALLOWED_CHARS_REGEX.matches(clean)) {
            return UsernameValidationResult.Invalid("يُسمح فقط بالأحرف الإنجليزية والأرقام والشرطة السفلية (_)")
        }
        if (!HAS_LETTER_REGEX.matches(clean)) {
            return UsernameValidationResult.Invalid("يجب أن يحتوي اسم المستخدم على حرف إنجليزي واحد على الأقل")
        }
        val normalized = clean.lowercase()
        if (isReserved(normalized)) {
            return UsernameValidationResult.Invalid("اسم المستخدم محجوز للنظام، اختر معرّفاً آخر")
        }
        return UsernameValidationResult.Valid(
            username = clean,
            normalizedUsername = normalized,
        )
    }

    fun looksLikeUsernameQuery(raw: String): Boolean {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return false
        if (trimmed.startsWith("@")) {
            val clean = trimmed.removePrefix("@").trim()
            return clean.length in 1..MAX_LENGTH && ALLOWED_CHARS_REGEX.matches(clean)
        }
        return trimmed.length in 2..MAX_LENGTH &&
            ALLOWED_CHARS_REGEX.matches(trimmed) &&
            HAS_LETTER_REGEX.matches(trimmed)
    }

    fun looksLikePrefixSearchable(raw: String): Boolean {
        val clean = normalizeKey(raw)
        return clean.length in 2..MAX_LENGTH && ALLOWED_CHARS_REGEX.matches(clean)
    }

    fun directChatId(uid1: String, uid2: String): String {
        val sorted = listOf(uid1.trim(), uid2.trim()).filter { it.isNotEmpty() }.distinct().sorted()
        return if (sorted.size <= 1) "${sorted.firstOrNull().orEmpty()}_self" else sorted.joinToString("_")
    }
}

object EmailPolicy {
    const val MAX_LENGTH = 254
    private val EMAIL_REGEX = Regex("^[A-Za-z0-9+_.\\-%]+@[A-Za-z0-9.\\-]+\\.[A-Za-z]{2,}$")

    fun normalize(raw: String): String = raw.trim().lowercase().take(MAX_LENGTH)

    fun validate(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return "يرجى إدخال البريد الإلكتروني"
        if (trimmed.length > MAX_LENGTH) return "البريد الإلكتروني طويل جداً"
        if (!EMAIL_REGEX.matches(trimmed)) return "صيغة البريد الإلكتروني غير صحيحة"
        return null
    }
}

sealed interface ScheduleValidationResult {
    data object Valid : ScheduleValidationResult
    data class Invalid(val message: String) : ScheduleValidationResult
}

object ScheduleTimeValidator {
    fun validateFutureTime(
        targetMillis: Long,
        nowMillis: Long = System.currentTimeMillis(),
        minLeadMillis: Long = 60_000L,
    ): ScheduleValidationResult {
        return if (targetMillis < nowMillis + minLeadMillis) {
            ScheduleValidationResult.Invalid("اختر وقتاً في المستقبل (بعد دقيقة واحدة على الأقل)")
        } else {
            ScheduleValidationResult.Valid
        }
    }
}

@Immutable
data class CustomFolder(
    val id: String,
    val name: String,
    val iconKey: String = "FOLDER",
    val chatIds: List<String> = emptyList(),
) {
    fun encode(): String =
        "${id.replace("|", "")}||${name.replace("|", "")}||$iconKey||${chatIds.joinToString(",")}"

    companion object {
        fun decode(raw: String): CustomFolder? {
            val parts = raw.split("||")
            if (parts.size < 2) return null
            val id = parts[0].trim().takeIf { it.isNotEmpty() } ?: return null
            val name = parts[1].trim().takeIf { it.isNotEmpty() } ?: return null
            val iconKey = parts.getOrNull(2)?.ifBlank { "FOLDER" } ?: "FOLDER"
            val chatIds = parts.getOrNull(3)
                ?.split(",")
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?: emptyList()
            return CustomFolder(id = id, name = name, iconKey = iconKey, chatIds = chatIds)
        }
    }
}

enum class ChatNotifMode(val labelAr: String) {
    ALL("كل الرسائل"),
    MENTIONS("الإشارات فقط"),
    MUTED("مكتوم");

    companion object {
        fun fromRaw(raw: String?): ChatNotifMode =
            entries.firstOrNull { it.name == raw } ?: ALL
    }
}

enum class ChatSortOrder(val labelAr: String) {
    RECENT("الأحدث نشاطاً"),
    UNREAD_FIRST("غير المقروءة أولاً"),
    PINNED_FIRST("المثبتة أولاً"),
    NAME_AZ("الاسم أبجدياً");
}

@Immutable
data class MessageReminder(
    val id: String,
    val chatId: String,
    val chatTitle: String,
    val messageId: String,
    val previewText: String,
    val remindAtMillis: Long,
)

@Immutable
data class InChatSearchFilter(
    val query: String = "",
    val senderUid: String? = null,
    val mediaType: MessageType? = null,
    val importantOnly: Boolean = false,
    val daysWindow: Int? = null,
) {
    val isActive: Boolean
        get() = query.isNotBlank() || senderUid != null || mediaType != null || importantOnly || daysWindow != null
}

enum class NotificationTonePreset(
    val labelAr: String,
    val descriptionAr: String,
    val toneDurationMs: Int,
) {
    SYSTEM_DEFAULT("الافتراضي", "نغمة النظام الافتراضية", 110),
    CRYSTAL_CHIME("رنين الكريستال", "نغمة واضحة ومشرقة", 120),
    SOFT_PULSE("نبضة هادئة", "إيقاع ناعم مريح للعين والأذن", 80),
    AURORA_DROP("قطرة الشفق", "نغمة مائية لطيفة", 140),
    SILENT("صامت", "كتم جميع نغمات التنبيه داخل التطبيق", 0);

    companion object {
        fun fromRaw(raw: String?): NotificationTonePreset =
            entries.firstOrNull { it.name == raw } ?: SYSTEM_DEFAULT
    }
}

@Immutable
data class MessageTranslationUiState(
    val targetLang: String = "العربية",
    val translatedText: String = "",
    val isLoading: Boolean = false,
    val error: String? = null,
)

@Immutable
data class VoiceTranscriptUiState(
    val transcript: String = "",
    val isLoading: Boolean = false,
    val error: String? = null,
)

@Immutable
@Keep
@IgnoreExtraProperties
data class BookmarkedMessage(
    @DocumentId val id: String = "",
    val messageId: String = "",
    val chatId: String = "",
    val chatTitle: String = "",
    val senderId: String = "",
    val senderName: String = "",
    val type: String = "TEXT",
    val previewText: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
) {
    fun resolvedType(): MessageType = MessageType.fromRaw(type)
}

enum class AppNotificationType(val labelAr: String) {
    MESSAGE("رسالة"),
    CALL("مكالمة"),
    STORY("قصة"),
    GROUP_INVITE("دعوة"),
    SYSTEM("النظام");

    companion object {
        fun fromRaw(raw: String?): AppNotificationType =
            entries.firstOrNull { it.name == raw } ?: SYSTEM
    }
}

@Immutable
@Keep
@IgnoreExtraProperties
data class AppNotification(
    @DocumentId val id: String = "",
    val type: String = "SYSTEM",
    val title: String = "",
    val body: String = "",
    val chatId: String = "",
    val messageId: String = "",
    val peerId: String = "",
    val statusId: String = "",
    val read: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    val timestampMillis: Long = 0L,
) {
    fun resolvedType(): AppNotificationType = AppNotificationType.fromRaw(type)
    fun effectiveTimeMillis(): Long = createdAt?.toDate()?.time ?: timestampMillis
}
