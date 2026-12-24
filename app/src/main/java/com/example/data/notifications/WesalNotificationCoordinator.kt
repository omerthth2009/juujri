package com.example.data.notifications

import android.content.Context
import com.example.R
import com.example.core.i18n.AppLocaleHelper
import com.example.data.model.CallRecord
import com.example.data.model.CallType
import com.example.data.model.Chat
import com.example.data.model.DirectoryUser
import com.example.data.model.NotificationTonePreset
import com.example.data.model.PrivateUser
import java.util.concurrent.ConcurrentHashMap

/**
 * Process/session-scoped notification coordinator decoupled from Jetpack Compose lifecycle (D-07).
 *
 * Keeps account-scoped call/message notification deduplication state intact across Compose
 * recompositions, biometric lock overlays, route swaps, and Activity configuration changes.
 */
class WesalNotificationCoordinator {

    private val stateLock = Any()

    @Volatile
    private var activeUid: String = ""

    @Volatile
    private var unreadSeeded: Boolean = false

    @Volatile
    private var lastNotifiedCallId: String = ""

    @Volatile
    var currentActiveChatId: String = ""

    @Volatile
    var isOnCallRoute: Boolean = false

    private val lastNotifiedChatMillis = ConcurrentHashMap<String, Long>()

    private fun ensureSessionUid(uid: String) {
        if (uid.isBlank()) return
        if (activeUid != uid) {
            synchronized(stateLock) {
                if (activeUid != uid) {
                    activeUid = uid
                    unreadSeeded = false
                    lastNotifiedCallId = ""
                    lastNotifiedChatMillis.clear()
                }
            }
        }
    }

    fun onIncomingCallStateChanged(
        context: Context,
        currentUserId: String,
        incomingCall: CallRecord?,
        notificationsEnabled: Boolean,
        callAlertsEnabled: Boolean,
        isAppResumed: Boolean,
        directoryMap: Map<String, DirectoryUser>,
    ) {
        if (currentUserId.isBlank()) return
        ensureSessionUid(currentUserId)

        val ringing = incomingCall
        if (ringing == null || isOnCallRoute) {
            val prev = lastNotifiedCallId
            if (prev.isNotBlank()) {
                WesalNotificationHelper.cancelCallNotification(context, prev)
                if (ringing == null) {
                    lastNotifiedCallId = ""
                }
            }
            return
        }

        val isOneToOneCall = !ringing.groupCall
        val isBackgrounded = !isAppResumed
        if (isOneToOneCall &&
            isBackgrounded &&
            ringing.id.isNotBlank() &&
            ringing.id != lastNotifiedCallId &&
            notificationsEnabled &&
            callAlertsEnabled
        ) {
            lastNotifiedCallId = ringing.id
            val callerName = directoryMap[ringing.callerId]?.displayName?.takeIf { it.isNotBlank() }
                ?: ringing.callerName
            WesalNotificationHelper.showIncomingCallNotification(
                context = context,
                callerName = callerName,
                isVideo = ringing.resolvedCallType() == CallType.VIDEO,
                callId = ringing.id,
                expectedUid = currentUserId,
            )
        }
    }

    fun onChatsUpdated(
        context: Context,
        currentUserId: String,
        chats: List<Chat>,
        notificationsEnabled: Boolean,
        notificationTone: NotificationTonePreset,
        currentUserProfile: PrivateUser?,
        directoryMap: Map<String, DirectoryUser>,
    ) {
        if (currentUserId.isBlank()) return
        ensureSessionUid(currentUserId)

        if (!unreadSeeded) {
            if (chats.isNotEmpty()) {
                chats.forEach { chat ->
                    val ts = (chat.lastMessageAt ?: chat.updatedAt)?.toDate()?.time ?: 0L
                    lastNotifiedChatMillis[chat.id] = ts
                }
                unreadSeeded = true
            }
            return
        }
        if (!notificationsEnabled) return

        val mutedIds = currentUserProfile?.mutedChatIds?.toSet() ?: emptySet()
        val blockedIds = currentUserProfile?.blockedUserIds?.toSet() ?: emptySet()

        chats.forEach { chat ->
            val ts = (chat.lastMessageAt ?: chat.updatedAt)?.toDate()?.time ?: 0L
            val prevTs = lastNotifiedChatMillis[chat.id] ?: 0L
            val unread = chat.unreadCountFor(currentUserId)
            val peerId = chat.peerId(currentUserId)
            val shouldAlert = ts > prevTs &&
                unread > 0 &&
                chat.lastMessageSenderId.isNotBlank() &&
                chat.lastMessageSenderId != currentUserId &&
                chat.id != currentActiveChatId &&
                chat.id != WesalNotificationHelper.activeChatId &&
                chat.id !in mutedIds &&
                (peerId == null || peerId !in blockedIds)

            if (shouldAlert) {
                lastNotifiedChatMillis[chat.id] = ts
                // Avoid duplicate notification if FCM just displayed an alert for this chat
                if (!WesalNotificationHelper.wasFcmChatAlertRecentlyShown(chat.id)) {
                    val localized = AppLocaleHelper.localizedContext(context)
                    WesalNotificationHelper.showMessageNotification(
                        context = context,
                        title = chat.displayTitle(currentUserId, directoryMap),
                        body = chat.lastMessageText.ifBlank { localized.getString(R.string.notif_new_message) },
                        chatId = chat.id,
                        messageId = "chat_${chat.id}_$ts",
                        tonePreset = notificationTone,
                        expectedUid = currentUserId,
                        isGroup = chat.resolvedType() == com.example.data.model.ChatType.GROUP,
                    )
                }
            } else if (ts > prevTs) {
                lastNotifiedChatMillis[chat.id] = ts
            }
        }
    }

    fun clearSession() {
        synchronized(stateLock) {
            activeUid = ""
            unreadSeeded = false
            lastNotifiedCallId = ""
            currentActiveChatId = ""
            isOnCallRoute = false
            lastNotifiedChatMillis.clear()
        }
    }
}
