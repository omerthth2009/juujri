package com.example.data.work

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.data.WesalAppContainer
import com.example.data.ai.ensureAppCheckConfigured
import com.example.data.firestore.FirestoreProvider
import com.example.data.preferences.ThemePreferencesRepository
import com.example.lifecycle.ErrorDomain
import com.example.lifecycle.WesalCrashlytics
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import java.util.concurrent.TimeUnit

/**
 * Account-scoped private persistence for refreshed FCM tokens so token updates survive
 * [com.example.data.notifications.WesalMessagingService] destruction, process death, and offline
 * periods without placing raw FCM tokens in WorkManager input databases or logs.
 */
object FcmTokenSyncStore {
    private const val PREFS_NAME = "wesal_fcm_pending"
    private const val KEY_PENDING_UID = "pending_uid"
    private const val KEY_PENDING_TOKEN = "pending_token"
    private const val KEY_UPDATED_AT_MS = "updated_at_ms"
    private const val MAX_TOKEN_LENGTH = 512

    private val lock = Any()

    fun savePendingToken(
        context: Context,
        expectedUid: String,
        token: String,
        updatedAtMillis: Long = System.currentTimeMillis(),
    ) {
        val cleanUid = expectedUid.trim()
        val cleanToken = token.trim().take(MAX_TOKEN_LENGTH)
        if (cleanUid.isEmpty() || cleanToken.isEmpty()) return
        val appContext = context.applicationContext ?: context
        synchronized(lock) {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_PENDING_UID, cleanUid)
                .putString(KEY_PENDING_TOKEN, cleanToken)
                .putLong(KEY_UPDATED_AT_MS, updatedAtMillis)
                .commit()
        }
    }

    fun getPendingTokenForAccount(context: Context, activeUid: String?): String? {
        val cleanUid = activeUid?.trim().orEmpty()
        if (cleanUid.isEmpty()) return null
        val appContext = context.applicationContext ?: context
        synchronized(lock) {
            val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val storedUid = prefs.getString(KEY_PENDING_UID, null)?.trim().orEmpty()
            if (storedUid != cleanUid) return null
            return prefs.getString(KEY_PENDING_TOKEN, null)?.trim()?.takeIf { it.isNotEmpty() }
        }
    }

    fun getPendingUid(context: Context): String? {
        val appContext = context.applicationContext ?: context
        synchronized(lock) {
            return appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_PENDING_UID, null)
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
        }
    }

    /**
     * Clears the pending entry only when it still matches both [expectedUid] and [syncedToken],
     * preventing a completed upload of an older token from erasing a newer refresh.
     */
    fun clearPendingIfMatches(context: Context, expectedUid: String, syncedToken: String): Boolean {
        val cleanUid = expectedUid.trim()
        val cleanToken = syncedToken.trim().take(MAX_TOKEN_LENGTH)
        if (cleanUid.isEmpty() || cleanToken.isEmpty()) return false
        val appContext = context.applicationContext ?: context
        synchronized(lock) {
            val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val storedUid = prefs.getString(KEY_PENDING_UID, null)?.trim().orEmpty()
            val storedToken = prefs.getString(KEY_PENDING_TOKEN, null)?.trim().orEmpty()
            if (storedUid == cleanUid && storedToken == cleanToken) {
                prefs.edit().clear().commit()
                return true
            }
            return false
        }
    }

    /**
     * Clears pending token data belonging to [expectedUid], or clears all entries when
     * [expectedUid] is null/blank. Safe and idempotent when called repeatedly.
     */
    fun clearPendingForAccount(context: Context, expectedUid: String? = null) {
        val cleanUid = expectedUid?.trim().orEmpty()
        val appContext = context.applicationContext ?: context
        synchronized(lock) {
            val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            if (cleanUid.isEmpty() || prefs.getString(KEY_PENDING_UID, null)?.trim() == cleanUid) {
                prefs.edit().clear().commit()
            }
        }
    }
}

class FcmTokenSyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        ensureAppCheckConfigured(applicationContext)
        if (FirebaseApp.getApps(applicationContext).isEmpty()) return Result.success()

        val expectedUid = inputData.getString(KEY_EXPECTED_UID)?.trim()?.takeIf { it.isNotEmpty() }
            ?: return Result.success()
        val activeUid = Firebase.auth.currentUser?.uid?.trim()
        if (activeUid.isNullOrEmpty() || activeUid != expectedUid) {
            if (!activeUid.isNullOrEmpty() && activeUid != expectedUid) {
                FcmTokenSyncStore.clearPendingForAccount(applicationContext, expectedUid)
            }
            return Result.success()
        }

        val storedUid = runCatching {
            ThemePreferencesRepository(applicationContext).getLastActiveFirestoreUid()
        }.getOrNull()
        if (storedUid != null && storedUid != activeUid) {
            FcmTokenSyncStore.clearPendingForAccount(applicationContext, expectedUid)
            return Result.success()
        }

        var processedCount = 0
        while (processedCount < MAX_TOKENS_PER_RUN) {
            val activeNow = Firebase.auth.currentUser?.uid?.trim()
            if (activeNow.isNullOrEmpty() || activeNow != expectedUid) {
                if (!activeNow.isNullOrEmpty() && activeNow != expectedUid) {
                    FcmTokenSyncStore.clearPendingForAccount(applicationContext, expectedUid)
                }
                return Result.success()
            }
            val latestStoredUid = runCatching {
                ThemePreferencesRepository(applicationContext).getLastActiveFirestoreUid()
            }.getOrNull()
            if (latestStoredUid != null && latestStoredUid != expectedUid) {
                FcmTokenSyncStore.clearPendingForAccount(applicationContext, expectedUid)
                return Result.success()
            }
            val token = FcmTokenSyncStore.getPendingTokenForAccount(applicationContext, expectedUid)
                ?: return Result.success()

            val outcome: Result? = try {
                val db = FirestoreProvider.getReadyInstance(applicationContext)
                if (Firebase.auth.currentUser?.uid != expectedUid) {
                    return Result.success()
                }
                val sessionId = runCatching {
                    ThemePreferencesRepository(applicationContext).getOrCreateDeviceSessionId(expectedUid)
                }.getOrNull()
                val languageTag = com.example.core.i18n.AppLocaleHelper.readPersistedLanguage(applicationContext).tag
                val syncResult = WesalAppContainer.getOrCreate(db, Firebase.auth)
                    .authRepository
                    .syncFcmToken(
                        tokenOverride = token,
                        expectedUid = expectedUid,
                        propagateFailures = true,
                        sessionId = sessionId,
                        languageTag = languageTag,
                    )
                syncResult.fold(
                    onSuccess = {
                        val cleared = FcmTokenSyncStore.clearPendingIfMatches(applicationContext, expectedUid, token)
                        if (cleared) {
                            Result.success()
                        } else {
                            null // Newer token arrived for the same UID; drain it immediately.
                        }
                    },
                    onFailure = { err ->
                        val hasDifferentPending = FcmTokenSyncStore.getPendingTokenForAccount(applicationContext, expectedUid)
                            ?.let { it != token } == true
                        if (hasDifferentPending) {
                            null
                        } else if (OutboxRetryClassifier.isRetryableFailure(err) && runAttemptCount < MAX_RETRY_ATTEMPTS) {
                            WesalCrashlytics.logWarning(
                                domain = ErrorDomain.NOTIFICATION,
                                stage = "fcm_token_sync_retry",
                                message = "FCM token sync retrying (attempt=$runAttemptCount)",
                                throwable = err,
                            )
                            Result.retry()
                        } else {
                            Log.w(TAG, "FCM token sync stopped permanently after attempt=$runAttemptCount")
                            WesalCrashlytics.reportError(
                                domain = ErrorDomain.NOTIFICATION,
                                stage = "fcm_token_sync_worker",
                                throwable = err,
                                extras = mapOf("attempt" to runAttemptCount.toString()),
                            )
                            Result.failure()
                        }
                    },
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val hasDifferentPending = FcmTokenSyncStore.getPendingTokenForAccount(applicationContext, expectedUid)
                    ?.let { it != token } == true
                if (hasDifferentPending) {
                    null
                } else if (OutboxRetryClassifier.isRetryableFailure(e) && runAttemptCount < MAX_RETRY_ATTEMPTS) {
                    Result.retry()
                } else {
                    WesalCrashlytics.reportError(
                        domain = ErrorDomain.NOTIFICATION,
                        stage = "fcm_token_sync_worker",
                        throwable = e,
                        extras = mapOf("attempt" to runAttemptCount.toString()),
                    )
                    Result.failure()
                }
            }
            if (outcome != null) return outcome
            processedCount++
        }

        // Loop cap hit while newer tokens kept arriving; schedule a fresh follow-up run even if at MAX_RETRY_ATTEMPTS.
        if (FcmTokenSyncStore.getPendingTokenForAccount(applicationContext, expectedUid) != null) {
            FcmTokenSyncScheduler.enqueuePendingFollowUp(applicationContext, expectedUid)
        }
        return Result.success()
    }

    companion object {
        const val KEY_EXPECTED_UID = "expected_uid"
        private const val MAX_RETRY_ATTEMPTS = 6
        private const val MAX_TOKENS_PER_RUN = 4
        private const val TAG = "FcmTokenSyncWorker"
    }
}

object FcmTokenSyncScheduler {
    const val UNIQUE_FCM_SYNC_WORK_PREFIX = "wesal_fcm_token_sync_"
    const val TAG_FCM_SYNC = "wesal_fcm_token_sync"
    private const val BACKOFF_SECONDS = 15L
    private val WORK_NAME_SANITIZER = Regex("[^A-Za-z0-9_\\-]")

    fun workNameForUid(uid: String): String =
        "$UNIQUE_FCM_SYNC_WORK_PREFIX${uid.trim().replace(WORK_NAME_SANITIZER, "_").take(80)}"

    fun enqueueTokenSync(
        context: Context,
        expectedUid: String,
        token: String,
    ) {
        val cleanUid = expectedUid.trim()
        val cleanToken = token.trim()
        if (cleanUid.isEmpty() || cleanToken.isEmpty()) return
        val appContext = context.applicationContext ?: context
        // Persist synchronously to disk before WorkManager dispatch so the token
        // survives service destruction, process death, and offline periods.
        FcmTokenSyncStore.savePendingToken(appContext, cleanUid, cleanToken)
        enqueueUniqueSync(appContext, cleanUid, ExistingWorkPolicy.REPLACE)
    }

    /**
     * Schedules a fresh follow-up sync run after the current worker finishes without cancelling it.
     */
    internal fun enqueuePendingFollowUp(context: Context, expectedUid: String) {
        val cleanUid = expectedUid.trim()
        if (cleanUid.isEmpty()) return
        val appContext = context.applicationContext ?: context
        if (FcmTokenSyncStore.getPendingTokenForAccount(appContext, cleanUid) == null) return
        enqueueUniqueSync(appContext, cleanUid, ExistingWorkPolicy.APPEND_OR_REPLACE)
    }

    private fun enqueueUniqueSync(
        appContext: Context,
        cleanUid: String,
        policy: ExistingWorkPolicy,
    ) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = OneTimeWorkRequestBuilder<FcmTokenSyncWorker>()
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_SECONDS, TimeUnit.SECONDS)
            .setInputData(workDataOf(FcmTokenSyncWorker.KEY_EXPECTED_UID to cleanUid))
            .addTag(TAG_FCM_SYNC)
            .build()

        runCatching {
            WorkManager.getInstance(appContext).enqueueUniqueWork(
                uniqueWorkName = workNameForUid(cleanUid),
                existingWorkPolicy = policy,
                request = request,
            )
        }
    }

    fun cancelAll(context: Context) {
        runCatching {
            WorkManager.getInstance(context.applicationContext ?: context)
                .cancelAllWorkByTag(TAG_FCM_SYNC)
        }
    }
}
