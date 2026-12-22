package com.example.data.work

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.data.ai.ensureAppCheckConfigured
import com.example.data.firestore.FirestoreProvider
import com.example.data.model.PrivateUser
import com.example.data.preferences.ThemePreferencesRepository
import com.example.lifecycle.ErrorDomain
import com.example.lifecycle.WesalCrashlytics
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

class CloudBackupWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        ensureAppCheckConfigured(applicationContext)
        val currentUser = Firebase.auth.currentUser ?: return Result.success()
        val expectedUid = inputData.getString(KEY_EXPECTED_UID)?.takeIf { it.isNotBlank() }
            ?: return Result.success()
        if (expectedUid != currentUser.uid) return Result.success()
        val themePrefs = ThemePreferencesRepository(applicationContext)
        val storedUid = runCatching { themePrefs.getLastActiveFirestoreUid() }.getOrNull()
        if (storedUid != null && storedUid != currentUser.uid) return Result.success()
        val autoEnabled = runCatching { themePrefs.autoBackupEnabledFlow.first() }.getOrDefault(true)
        if (!autoEnabled) return Result.success()

        val db = FirestoreProvider.getReadyInstance(applicationContext)
        val authRepository = com.example.data.WesalAppContainer.getOrCreate(db, Firebase.auth).authRepository
        val profile = runCatching {
            val snap = FirestoreProvider.getDocumentWithCacheFallback(
                db.collection("users").document(currentUser.uid),
                timeoutMs = 2_500L,
            )
            snap?.toObject(PrivateUser::class.java)
        }.getOrNull()

        val appearancePrefs = runCatching { themePrefs.currentAppearancePrefs() }.getOrNull()

        return try {
            val result = authRepository.createCloudBackup(
                profile = profile,
                backupType = "AUTO",
                appearancePrefs = appearancePrefs,
            )
            val saved = result.getOrElse { err ->
                return if (OutboxRetryClassifier.isRetryableFailure(err) && runAttemptCount < MAX_RETRY_ATTEMPTS) {
                    WesalCrashlytics.logWarning(
                        domain = ErrorDomain.WORKER,
                        stage = "cloud_backup_retry",
                        message = "Cloud backup retrying (attempt=$runAttemptCount)",
                        throwable = err,
                    )
                    Result.retry()
                } else {
                    WesalCrashlytics.reportError(
                        domain = ErrorDomain.WORKER,
                        stage = "cloud_backup_worker",
                        throwable = err,
                        extras = mapOf("attempt" to runAttemptCount.toString()),
                    )
                    Result.failure()
                }
            }
            themePrefs.setLastBackupMeta(
                millis = System.currentTimeMillis(),
                backupType = "AUTO",
                chatCount = saved.chatCount,
                messageCount = saved.messageCount,
            )
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (OutboxRetryClassifier.isRetryableFailure(e) && runAttemptCount < MAX_RETRY_ATTEMPTS) {
                WesalCrashlytics.logWarning(
                    domain = ErrorDomain.WORKER,
                    stage = "cloud_backup_retry",
                    message = "Cloud backup retrying (attempt=$runAttemptCount)",
                    throwable = e,
                )
                Result.retry()
            } else {
                WesalCrashlytics.reportError(
                    domain = ErrorDomain.WORKER,
                    stage = "cloud_backup_worker",
                    throwable = e,
                    extras = mapOf("attempt" to runAttemptCount.toString()),
                )
                Result.failure()
            }
        }
    }

    companion object {
        const val KEY_EXPECTED_UID = "expected_uid"
        private const val MAX_RETRY_ATTEMPTS = 4
    }
}

object CloudBackupScheduler {
    const val UNIQUE_PERIODIC_BACKUP_WORK = "wesal_periodic_cloud_backup"
    const val UNIQUE_ONE_TIME_BACKUP_WORK = "wesal_immediate_cloud_backup"
    const val TAG_CLOUD_BACKUP = "wesal_cloud_backup"
    private const val AUTO_BACKUP_INTERVAL_HOURS = 12L

    fun syncAutoBackupSchedule(
        context: Context,
        enabled: Boolean,
        expectedUid: String? = runCatching { Firebase.auth.currentUser?.uid }.getOrNull(),
    ) {
        val wm = runCatching { WorkManager.getInstance(context.applicationContext) }.getOrNull() ?: return
        val cleanUid = expectedUid?.takeIf { it.isNotBlank() }
        if (!enabled || cleanUid == null) {
            runCatching { wm.cancelUniqueWork(UNIQUE_PERIODIC_BACKUP_WORK) }
            return
        }
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = PeriodicWorkRequestBuilder<CloudBackupWorker>(
            AUTO_BACKUP_INTERVAL_HOURS,
            TimeUnit.HOURS,
        )
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 5L, TimeUnit.MINUTES)
            .setInputData(workDataOf(CloudBackupWorker.KEY_EXPECTED_UID to cleanUid))
            .addTag(TAG_CLOUD_BACKUP)
            .build()

        runCatching {
            wm.enqueueUniquePeriodicWork(
                UNIQUE_PERIODIC_BACKUP_WORK,
                ExistingPeriodicWorkPolicy.UPDATE,
                request,
            )
        }
    }

    suspend fun triggerAutoBackupIfDue(
        context: Context,
        themePreferencesRepository: ThemePreferencesRepository,
        minIntervalMillis: Long = AUTO_BACKUP_INTERVAL_HOURS * 3_600_000L,
    ) {
        val expectedUid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull() ?: return
        val enabled = runCatching { themePreferencesRepository.autoBackupEnabledFlow.first() }.getOrDefault(true)
        if (!enabled) return
        val lastMillis = runCatching { themePreferencesRepository.lastBackupMillisFlow.first() }.getOrDefault(0L)
        val now = System.currentTimeMillis()
        if (lastMillis > 0L && (now - lastMillis) < minIntervalMillis) return

        val wm = runCatching { WorkManager.getInstance(context.applicationContext) }.getOrNull() ?: return
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = OneTimeWorkRequestBuilder<CloudBackupWorker>()
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 2L, TimeUnit.MINUTES)
            .setInputData(workDataOf(CloudBackupWorker.KEY_EXPECTED_UID to expectedUid))
            .addTag(TAG_CLOUD_BACKUP)
            .build()

        runCatching {
            wm.enqueueUniqueWork(
                UNIQUE_ONE_TIME_BACKUP_WORK,
                ExistingWorkPolicy.KEEP,
                request,
            )
        }
    }

    fun cancelAll(context: Context) {
        runCatching {
            val wm = WorkManager.getInstance(context.applicationContext)
            wm.cancelUniqueWork(UNIQUE_PERIODIC_BACKUP_WORK)
            wm.cancelUniqueWork(UNIQUE_ONE_TIME_BACKUP_WORK)
        }
    }
}
