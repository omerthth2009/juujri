package com.example.data.work

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.data.ai.ensureAppCheckConfigured
import com.example.data.firestore.FirestoreProvider
import com.example.data.model.ScheduledMessage
import com.example.data.preferences.ThemePreferencesRepository
import com.example.lifecycle.ErrorDomain
import com.example.lifecycle.WesalCrashlytics
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import java.util.concurrent.TimeUnit

class ScheduledMessageWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        ensureAppCheckConfigured(applicationContext)
        val uid = Firebase.auth.currentUser?.uid ?: return Result.success()
        val expectedUid = inputData.getString(KEY_EXPECTED_UID)?.takeIf { it.isNotBlank() }
            ?: return Result.success()
        if (expectedUid != uid) return Result.success()
        val storedUid = runCatching {
            ThemePreferencesRepository(applicationContext).getLastActiveFirestoreUid()
        }.getOrNull()
        if (storedUid != null && storedUid != uid) return Result.success()
        val db = FirestoreProvider.getReadyInstance(applicationContext)
        val chatRepository = com.example.data.WesalAppContainer.getOrCreate(db, Firebase.auth).chatRepository

        val senderName = runCatching {
            val snap = FirestoreProvider.getDocumentWithCacheFallback(
                db.collection("users").document(uid),
                timeoutMs = 1_500L,
            )
            snap?.getString("displayName")?.takeIf { it.isNotBlank() }
        }.getOrNull() ?: Firebase.auth.currentUser?.displayName?.takeIf { it.isNotBlank() } ?: "مستخدم وصال"

        return try {
            chatRepository.dispatchDueScheduledMessages(emptyList(), senderName)
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (runAttemptCount < 4) {
                WesalCrashlytics.logWarning(
                    domain = ErrorDomain.WORKER,
                    stage = "scheduled_message_retry",
                    message = "Scheduled message worker retrying (attempt=$runAttemptCount)",
                    throwable = e,
                )
                Result.retry()
            } else {
                WesalCrashlytics.reportError(
                    domain = ErrorDomain.WORKER,
                    stage = "scheduled_message_worker",
                    throwable = e,
                    extras = mapOf("attempt" to runAttemptCount.toString()),
                )
                Result.failure()
            }
        }
    }

    companion object {
        const val KEY_EXPECTED_UID = "expected_uid"
    }
}

object ScheduledMessageScheduler {
    private const val WORK_PREFIX = "wesal_scheduled_msg_"
    private const val TAG_SCHEDULED = "wesal_scheduled_message"

    fun schedule(
        context: Context,
        scheduledId: String,
        triggerAtMillis: Long,
        expectedUid: String? = runCatching { Firebase.auth.currentUser?.uid }.getOrNull(),
    ) {
        if (scheduledId.isBlank()) return
        val delayMs = (triggerAtMillis - System.currentTimeMillis()).coerceAtLeast(0L)
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val cleanUid = expectedUid?.takeIf { it.isNotBlank() }
        val input = if (cleanUid != null) {
            workDataOf(ScheduledMessageWorker.KEY_EXPECTED_UID to cleanUid)
        } else {
            workDataOf()
        }

        val request = OneTimeWorkRequestBuilder<ScheduledMessageWorker>()
            .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
            .setConstraints(constraints)
            .setInputData(input)
            .addTag(TAG_SCHEDULED)
            .build()

        runCatching {
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                uniqueWorkName = "$WORK_PREFIX$scheduledId",
                existingWorkPolicy = ExistingWorkPolicy.REPLACE,
                request = request,
            )
        }
    }

    fun cancel(context: Context, scheduledId: String) {
        if (scheduledId.isBlank()) return
        runCatching {
            WorkManager.getInstance(context.applicationContext)
                .cancelUniqueWork("$WORK_PREFIX$scheduledId")
        }
    }

    fun syncPending(context: Context, items: List<ScheduledMessage>) {
        val pendingIds = mutableSetOf<String>()
        items.filter { it.status == "PENDING" && it.id.isNotBlank() }.forEach { item ->
            pendingIds.add(item.id)
            schedule(context, item.id, item.scheduledForMillis)
        }
        items.filter { it.status != "PENDING" && it.id.isNotBlank() }.forEach { item ->
            cancel(context, item.id)
        }
    }

    fun cancelAll(context: Context) {
        runCatching {
            WorkManager.getInstance(context.applicationContext).cancelAllWorkByTag(TAG_SCHEDULED)
        }
    }
}
