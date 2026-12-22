package com.example.data.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.data.ai.ensureAppCheckConfigured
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
                // Accept actions now launch MainActivity directly via PendingIntent.getActivity;
                // only clear the notification here if a legacy broadcast arrives.
                WesalNotificationHelper.cancelCallNotification(appContext, callId)
            }

            WesalNotificationHelper.ACTION_DECLINE_CALL -> {
                WesalNotificationHelper.cancelCallNotification(appContext, callId)
                ensureAppCheckConfigured(appContext)
                if (FirebaseApp.getApps(appContext).isEmpty()) return
                val activeUid = Firebase.auth.currentUser?.uid ?: return
                val expectedUid = intent.getStringExtra(WesalNotificationHelper.EXTRA_EXPECTED_UID)
                if (!isExpectedAccountMatch(expectedUid = expectedUid, activeUid = activeUid)) return
                val pendingResult = goAsync()
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    try {
                        withTimeoutOrNull(DECLINE_CALL_TIMEOUT_MS) {
                            if (Firebase.auth.currentUser?.uid != activeUid) return@withTimeoutOrNull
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

        fun isExpectedAccountMatch(expectedUid: String?, activeUid: String?): Boolean {
            if (activeUid.isNullOrBlank()) return false
            if (expectedUid.isNullOrBlank()) return true
            return expectedUid == activeUid
        }
    }
}
