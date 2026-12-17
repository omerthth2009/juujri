package com.example.data.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.MainActivity
import com.example.data.firestore.FirestoreProvider
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private const val DECLINE_CALL_TIMEOUT_MS = 8_000L
private val VALID_CALL_ID_REGEX = Regex("^[A-Za-z0-9_\\-]{1,128}$")

class CallNotificationActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val callId = sanitizeCallId(intent.getStringExtra(WesalNotificationHelper.EXTRA_CALL_ID))
        if (callId.isEmpty()) return
        val appContext = context.applicationContext

        when (intent.action) {
            WesalNotificationHelper.ACTION_ACCEPT_CALL -> {
                WesalNotificationHelper.cancelCallNotification(appContext, callId)
                val launchIntent = Intent(appContext, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP
                    putExtra(WesalNotificationHelper.EXTRA_CALL_ID, callId)
                    putExtra(WesalNotificationHelper.EXTRA_AUTO_ACCEPT, true)
                }
                appContext.startActivity(launchIntent)
            }

            WesalNotificationHelper.ACTION_DECLINE_CALL -> {
                WesalNotificationHelper.cancelCallNotification(appContext, callId)
                if (FirebaseApp.getApps(appContext).isEmpty()) return
                if (Firebase.auth.currentUser == null) return
                val pendingResult = goAsync()
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    try {
                        withTimeoutOrNull(DECLINE_CALL_TIMEOUT_MS) {
                            runCatching {
                                val db = FirestoreProvider.getReadyInstance(appContext)
                                com.example.data.WesalAppContainer.getOrCreate(db, Firebase.auth)
                                    .callRepository
                                    .rejectCall(callId)
                            }.onFailure { err ->
                                if (err is CancellationException) throw err
                            }
                        }
                    } finally {
                        pendingResult.finish()
                    }
                }
            }
        }
    }

    internal companion object {
        fun sanitizeCallId(raw: String?): String {
            val trimmed = raw?.trim().orEmpty()
            return if (VALID_CALL_ID_REGEX.matches(trimmed)) trimmed else ""
        }
    }
}
