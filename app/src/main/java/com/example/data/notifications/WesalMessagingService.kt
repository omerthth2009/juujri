package com.example.data.notifications

import android.util.Log
import com.example.data.firestore.FirestoreProvider
import com.example.data.repository.AuthRepository
import com.example.lifecycle.ErrorDomain
import com.example.lifecycle.WesalCrashlytics
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.auth
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class WesalMessagingService : FirebaseMessagingService() {

    private val serviceScope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + WesalCrashlytics.coroutineExceptionHandler(
            domain = ErrorDomain.NOTIFICATION,
            stage = "fcm_service_scope",
        )
    )

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        if (token.isBlank() || FirebaseApp.getApps(applicationContext).isEmpty()) return
        val uid = Firebase.auth.currentUser?.uid ?: return
        serviceScope.launch {
            runCatching {
                val db = FirestoreProvider.getReadyInstance(applicationContext)
                if (Firebase.auth.currentUser?.uid == uid) {
                    com.example.data.WesalAppContainer.getOrCreate(db, Firebase.auth)
                        .authRepository
                        .syncFcmToken(tokenOverride = token)
                }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                Log.w(TAG, "Failed to update refreshed FCM token: ${err.message}")
                WesalCrashlytics.reportError(
                    domain = ErrorDomain.NOTIFICATION,
                    stage = "fcm_token_sync",
                    throwable = err,
                )
            }
        }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        if (FirebaseApp.getApps(applicationContext).isEmpty()) return
        val activeUid = Firebase.auth.currentUser?.uid
        if (activeUid.isNullOrBlank()) return
        val data = message.data
        val targetUid = data["recipientUid"]?.takeIf { it.isNotBlank() }
        if (targetUid != null && targetUid != activeUid) return
        val type = data["type"].orEmpty()
        val chatId = data["chatId"].orEmpty()
        val callId = data["callId"].orEmpty()
        val messageId = data["messageId"].orEmpty()

        val title = data["title"]?.takeIf { it.isNotBlank() }
            ?: message.notification?.title
            ?: "وصال"
        val body = data["body"]?.takeIf { it.isNotBlank() }
            ?: message.notification?.body
            ?: ""

        if (type.equals("CALL", ignoreCase = true) || callId.isNotBlank()) {
            val isVideo = data["isVideo"]?.equals("true", ignoreCase = true) == true ||
                data["callType"]?.equals("VIDEO", ignoreCase = true) == true ||
                body.contains("فيديو")
            val isGroupCall = data["groupCall"]?.equals("true", ignoreCase = true) == true
            if (!isGroupCall && callId.isNotBlank()) {
                WesalNotificationHelper.showIncomingCallNotification(
                    context = applicationContext,
                    callerName = title,
                    isVideo = isVideo,
                    callId = callId,
                )
            }
            return
        }

        if (chatId.isNotBlank() && WesalNotificationHelper.activeChatId == chatId) {
            return
        }

        if (body.isNotBlank() || title.isNotBlank()) {
            WesalNotificationHelper.showMessageNotification(
                context = applicationContext,
                title = title,
                body = body.ifBlank { "رسالة جديدة عبر وصال" },
                chatId = chatId,
                messageId = messageId,
            )
        }
    }

    private companion object {
        private const val TAG = "WesalMessagingService"
    }
}
