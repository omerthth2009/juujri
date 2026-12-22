package com.example.data.model

import androidx.annotation.Keep
import androidx.compose.runtime.Immutable
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Immutable
data class LastBackupMeta(
    val lastBackupMillis: Long = 0L,
    val backupType: String = "MANUAL",
    val chatCount: Long = 0L,
    val messageCount: Long = 0L,
)

@Immutable
data class BackupAppearancePrefs(
    val wallpaperPreset: String = "OBSIDIAN_EMERALD",
    val accentPalette: String = "SOFT_DARK_GLASS",
    val bubbleStyle: String = "GLASS_PILL",
    val fontScale: Float = 1f,
    val notificationTone: String = "SYSTEM_DEFAULT",
)

sealed interface BackupProgressState {
    data object Idle : BackupProgressState
    data class BackingUp(val stepLabel: String, val current: Int = 0, val total: Int = 0) : BackupProgressState
    data class Restoring(val stepLabel: String, val current: Int = 0, val total: Int = 0) : BackupProgressState
    data class Completed(val summary: String) : BackupProgressState
    data class Error(val message: String) : BackupProgressState
}

data class RestoreMergeSummary(
    val mergedChats: Int = 0,
    val restoredOwnMessages: Int = 0,
    val archivedPeerMessages: Int = 0,
    val mergedContacts: Int = 0,
    val mergedFolders: Int = 0,
    val failedContacts: Int = 0,
    val failedChats: Int = 0,
    val failedOwnMessages: Int = 0,
    val failedArchivedMessages: Int = 0,
    val directorySyncFailed: Boolean = false,
    val chunkReadFailed: Boolean = false,
    val warnings: List<String> = emptyList(),
) {
    val totalFailures: Int
        get() = failedContacts + failedChats + failedOwnMessages + failedArchivedMessages +
            (if (directorySyncFailed) 1 else 0) + (if (chunkReadFailed) 1 else 0)

    val hasPartialFailures: Boolean
        get() = totalFailures > 0 || warnings.isNotEmpty()
}

@Immutable
@Keep
@IgnoreExtraProperties
data class BackupRecord(
    @DocumentId val id: String = "",
    val accountEmail: String? = null,
    val displayName: String = "",
    val backupType: String = "MANUAL",
    val chatCount: Long = 0L,
    val messageCount: Long = 0L,
    val contactCount: Long = 0L,
    val storyCount: Long = 0L,
    val folderCount: Long = 0L,
    val chunkCount: Long = 0L,
    val wallpaperPreset: String = "AURORA_LAVENDER",
    val profileBadge: String = "NONE",
    val avatarFrame: String = "CLASSIC",
    val profileTheme: String = "DEFAULT",
    val snapshotSummary: String = "",
    val status: String = "COMPLETED",
    @ServerTimestamp val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class BackupChunkRecord(
    @DocumentId val id: String = "",
    val chunkIndex: Long = 0L,
    val itemCount: Long = 0L,
    val payloadJson: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
)

@Immutable
@Keep
@IgnoreExtraProperties
data class RestoredArchiveMessage(
    @DocumentId val id: String = "",
    val originalMessageId: String = "",
    val chatId: String = "",
    val chatTitle: String = "",
    val senderId: String = "",
    val senderName: String = "",
    val type: String = "TEXT",
    val text: String = "",
    val mediaUrl: String? = null,
    val fileName: String? = null,
    val sentAtMillis: Long = 0L,
    val backupId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
)
