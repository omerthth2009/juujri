package com.example.data.notifications

import com.example.R
import com.example.core.i18n.AppLocaleHelper
import com.example.data.ai.ensureAppCheckConfigured
import com.example.data.work.FcmTokenSyncScheduler
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.auth
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

class WesalMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        if (token.isBlank()) return
        ensureAppCheckConfigured(applicationContext)
        if (FirebaseApp.getApps(applicationContext).isEmpty()) return
        val uid = Firebase.auth.currentUser?.uid?.takeIf { it.isNotBlank() } ?: return
        FcmTokenSyncScheduler.enqueueTokenSync(
            context = applicationContext,
            expectedUid = uid,
            token = token,
        )
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        ensureAppCheckConfigured(applicationContext)
        if (FirebaseApp.getApps(applicationContext).isEmpty()) return
        val activeUid = Firebase.auth.currentUser?.uid
        if (activeUid.isNullOrBlank()) return
        val localized = AppLocaleHelper.localizedContext(applicationContext)
        val data = message.data
        val targetUid = data["recipientUid"]?.takeIf { it.isNotBlank() }
        if (targetUid != null && targetUid != activeUid) return
        val type = data["type"].orEmpty()
        val messageType = data["messageType"].orEmpty()
        val chatId = data["chatId"].orEmpty()
        val callId = data["callId"].orEmpty()
        val messageId = data["messageId"].orEmpty()

        val title = data["chatTitle"]?.takeIf { it.isNotBlank() }
            ?: data["senderName"]?.takeIf { it.isNotBlank() }
            ?: data["title"]?.takeIf { it.isNotBlank() }
            ?: message.notification?.title
            ?: localized.getString(R.string.app_name)
        val rawBody = data["body"]?.takeIf { it.isNotBlank() }
            ?: message.notification?.body
            ?: ""

        val sentAtMs = data["sentAtMs"]?.toLongOrNull()
        val nowMs = System.currentTimeMillis()

        if (type.equals("MISSED_CALL", ignoreCase = true)) {
            val isVideo = WesalNotificationHelper.isVideoCallPayload(data)
            if (callId.isNotBlank()) {
                WesalNotificationHelper.cancelCallNotification(applicationContext, callId)
                WesalNotificationHelper.showMissedCallNotification(
                    context = applicationContext,
                    callerName = title,
                    isVideo = isVideo,
                    callId = callId,
                    expectedUid = activeUid,
                )
            }
            return
        }

        if (type.equals("CALL", ignoreCase = true) || callId.isNotBlank()) {
            // Discard delayed/stale call alerts delivered long after the ringing window expired.
            if (sentAtMs != null && sentAtMs > 0L && (nowMs - sentAtMs) > 75_000L) {
                return
            }
            val isVideo = WesalNotificationHelper.isVideoCallPayload(data)
            val isGroupCall = data["groupCall"]?.equals("true", ignoreCase = true) == true
            if (!isGroupCall && callId.isNotBlank()) {
                WesalNotificationHelper.showIncomingCallNotification(
                    context = applicationContext,
                    callerName = title,
                    isVideo = isVideo,
                    callId = callId,
                    expectedUid = activeUid,
                )
            }
            return
        }

        if (chatId.isNotBlank() && WesalNotificationHelper.activeChatId == chatId) {
            return
        }

        val isGroup = type.equals("GROUP_MESSAGE", ignoreCase = true) ||
            data["isGroup"]?.equals("true", ignoreCase = true) == true

        val resolvedBody = WesalNotificationHelper.formatStructuredMessageBody(
            context = applicationContext,
            messageType = messageType.ifBlank { type },
            rawBody = rawBody,
            fileName = data["fileName"],
            pollQuestion = data["pollQuestion"],
            locationLabel = data["locationLabel"],
        )

        if (resolvedBody.isNotBlank() || title.isNotBlank()) {
            if (chatId.isNotBlank()) {
                WesalNotificationHelper.recordFcmChatAlert(chatId, nowMs)
            }
            WesalNotificationHelper.showMessageNotification(
                context = applicationContext,
                title = title,
                body = resolvedBody,
                chatId = chatId,
                messageId = messageId,
                expectedUid = activeUid,
                isGroup = isGroup,
            )
        }
    }
}
