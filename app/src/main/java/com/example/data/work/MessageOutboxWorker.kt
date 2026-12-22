package com.example.data.work

import android.content.Context
import androidx.work.BackoffPolicy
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
import com.example.data.media.SupabaseAccessDeniedException
import com.example.data.media.SupabaseBadRequestException
import com.example.data.media.SupabaseConfigurationException
import com.example.data.media.SupabaseNetworkException
import com.example.data.media.SupabaseStorageException
import com.example.data.model.OutboxMessage
import com.example.data.model.OutboxStatus
import com.example.data.preferences.ThemePreferencesRepository
import com.example.lifecycle.ErrorDomain
import com.example.lifecycle.WesalCrashlytics
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import java.io.IOException
import java.util.concurrent.TimeUnit

data class OutboxProcessingResult(
    val deliveredCount: Int = 0,
    val rescheduledCount: Int = 0,
    val permanentlyFailedCount: Int = 0,
    val immediateRetryRecommended: Boolean = false,
    val earliestNextRetryAtMillis: Long? = null,
)

/**
 * Background WorkManager queue execution and retry classification layer.
 *
 * Package `com.example.data.work` handles durable deferred delivery (`MessageOutboxWorker`),
 * scheduled sends (`ScheduledMessageWorker`), and cloud backups (`CloudBackupWorker`).
 */
object OutboxRetryClassifier {

    fun isRetryableFailure(error: Throwable): Boolean {
        if (error is CancellationException) return true
        val firestoreException = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreException != null) {
            return when (firestoreException.code) {
                FirebaseFirestoreException.Code.PERMISSION_DENIED,
                FirebaseFirestoreException.Code.INVALID_ARGUMENT,
                FirebaseFirestoreException.Code.NOT_FOUND,
                FirebaseFirestoreException.Code.ALREADY_EXISTS,
                FirebaseFirestoreException.Code.FAILED_PRECONDITION,
                FirebaseFirestoreException.Code.OUT_OF_RANGE,
                FirebaseFirestoreException.Code.UNIMPLEMENTED,
                FirebaseFirestoreException.Code.DATA_LOSS,
                FirebaseFirestoreException.Code.UNAUTHENTICATED -> false

                FirebaseFirestoreException.Code.ABORTED,
                FirebaseFirestoreException.Code.CANCELLED,
                FirebaseFirestoreException.Code.DEADLINE_EXCEEDED,
                FirebaseFirestoreException.Code.INTERNAL,
                FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED,
                FirebaseFirestoreException.Code.UNAVAILABLE,
                FirebaseFirestoreException.Code.UNKNOWN,
                FirebaseFirestoreException.Code.OK -> true
            }
        }
        val supabaseException = generateSequence(error) { it.cause }
            .filterIsInstance<SupabaseStorageException>()
            .firstOrNull()
        if (supabaseException != null) {
            return when (supabaseException) {
                is SupabaseConfigurationException,
                is SupabaseAccessDeniedException,
                is SupabaseBadRequestException -> false
                is SupabaseNetworkException -> true
            }
        }
        return when (error) {
            is IllegalArgumentException,
            is IllegalStateException -> false
            is IOException -> true
            else -> true
        }
    }

    fun formatArabicFailureReason(error: Throwable): String {
        val firestoreException = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreException != null) {
            return when (firestoreException.code) {
                FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                    "لا توجد صلاحية لإرسال هذه الرسالة في المحادثة"
                FirebaseFirestoreException.Code.UNAVAILABLE,
                FirebaseFirestoreException.Code.DEADLINE_EXCEEDED ->
                    "تعذر الاتصال بالخادم، ستُعاد المحاولة تلقائياً"
                FirebaseFirestoreException.Code.NOT_FOUND ->
                    "المحادثة غير موجودة أو لم تعد متاحة"
                else -> firestoreException.localizedMessage ?: "تعذر تسليم الرسالة"
            }
        }
        val supabaseException = generateSequence(error) { it.cause }
            .filterIsInstance<SupabaseStorageException>()
            .firstOrNull()
        if (supabaseException != null) {
            return when (supabaseException) {
                is SupabaseConfigurationException ->
                    supabaseException.message ?: "خدمة التخزين السحابي (Supabase) غير مهيّأة بعد"
                is SupabaseAccessDeniedException ->
                    supabaseException.message ?: "لا توجد صلاحية للوصول إلى التخزين السحابي"
                is SupabaseBadRequestException ->
                    supabaseException.message ?: "تعذر قبول الملف من خادم التخزين السحابي"
                is SupabaseNetworkException ->
                    supabaseException.message ?: "تعذر الاتصال بخادم التخزين السحابي، ستُعاد المحاولة تلقائياً"
            }
        }
        return error.localizedMessage?.take(280) ?: "تعذر إرسال الرسالة، بانتظار إعادة المحاولة"
    }
}

/**
 * Durable background WorkManager task that processes persistent outgoing messages stored in
 * `/users/{uid}/outboxMessages/{outboxId}` and retries transient failures with exponential backoff
 * even if the application process was killed while offline or mid-send.
 */
class MessageOutboxWorker(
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

        val targetOutboxId = inputData.getString(KEY_OUTBOX_ID)?.takeIf { it.isNotBlank() }

        return try {
            val summary = chatRepository.processPendingOutbox(
                senderName = senderName,
                targetOutboxId = targetOutboxId,
            )

            val earliestNext = summary.earliestNextRetryAtMillis
            if (earliestNext != null && summary.rescheduledCount > 0) {
                val delayMs = (earliestNext - System.currentTimeMillis()).coerceAtLeast(5_000L)
                MessageOutboxScheduler.scheduleDelayedFlush(
                    context = applicationContext,
                    delayMillis = delayMs,
                    expectedUid = expectedUid,
                )
            }

            if (summary.immediateRetryRecommended && runAttemptCount < MAX_WORKER_ATTEMPTS) {
                Result.retry()
            } else {
                Result.success()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (OutboxRetryClassifier.isRetryableFailure(e) && runAttemptCount < MAX_WORKER_ATTEMPTS) {
                WesalCrashlytics.logWarning(
                    domain = ErrorDomain.WORKER,
                    stage = "message_outbox_retry",
                    message = "Message outbox worker retrying (attempt=$runAttemptCount)",
                    throwable = e,
                )
                Result.retry()
            } else {
                WesalCrashlytics.reportError(
                    domain = ErrorDomain.WORKER,
                    stage = "message_outbox_worker",
                    throwable = e,
                    extras = mapOf("attempt" to runAttemptCount.toString()),
                )
                Result.failure()
            }
        }
    }

    companion object {
        const val KEY_OUTBOX_ID = "outbox_id"
        const val KEY_EXPECTED_UID = "expected_uid"
        private const val MAX_WORKER_ATTEMPTS = 6
    }
}

object MessageOutboxScheduler {
    const val UNIQUE_FLUSH_WORK_NAME = "wesal_outbox_flush"
    const val UNIQUE_FLUSH_ITEM_PREFIX = "wesal_outbox_item_"
    const val UNIQUE_DELAYED_RETRY_WORK_NAME = "wesal_outbox_delayed_retry"
    const val TAG_OUTBOX = "wesal_message_outbox"
    private const val BACKOFF_SECONDS = 15L
    private val WORK_NAME_SANITIZER = Regex("[^A-Za-z0-9_\\-]")

    fun flushWorkName(outboxId: String?): String {
        val cleanId = outboxId?.trim()?.takeIf { it.isNotEmpty() } ?: return UNIQUE_FLUSH_WORK_NAME
        return "$UNIQUE_FLUSH_ITEM_PREFIX${cleanId.replace(WORK_NAME_SANITIZER, "_").take(100)}"
    }

    fun enqueueFlush(
        context: Context,
        outboxId: String? = null,
        expectedUid: String? = runCatching { Firebase.auth.currentUser?.uid }.getOrNull(),
    ) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val cleanOutboxId = outboxId?.trim()?.takeIf { it.isNotEmpty() }
        val cleanUid = expectedUid?.takeIf { it.isNotBlank() }
        val pairs = buildList {
            if (cleanOutboxId != null) add(MessageOutboxWorker.KEY_OUTBOX_ID to cleanOutboxId)
            if (cleanUid != null) add(MessageOutboxWorker.KEY_EXPECTED_UID to cleanUid)
        }.toTypedArray()
        val input = workDataOf(*pairs)

        val request = OneTimeWorkRequestBuilder<MessageOutboxWorker>()
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_SECONDS, TimeUnit.SECONDS)
            .setInputData(input)
            .addTag(TAG_OUTBOX)
            .build()

        runCatching {
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                uniqueWorkName = flushWorkName(cleanOutboxId),
                existingWorkPolicy = ExistingWorkPolicy.KEEP,
                request = request,
            )
        }
    }

    fun scheduleDelayedFlush(
        context: Context,
        delayMillis: Long,
        expectedUid: String? = runCatching { Firebase.auth.currentUser?.uid }.getOrNull(),
    ) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val cleanUid = expectedUid?.takeIf { it.isNotBlank() }
        val input = if (cleanUid != null) {
            workDataOf(MessageOutboxWorker.KEY_EXPECTED_UID to cleanUid)
        } else {
            workDataOf()
        }

        val request = OneTimeWorkRequestBuilder<MessageOutboxWorker>()
            .setInitialDelay(delayMillis.coerceAtLeast(5_000L), TimeUnit.MILLISECONDS)
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_SECONDS, TimeUnit.SECONDS)
            .setInputData(input)
            .addTag(TAG_OUTBOX)
            .build()

        runCatching {
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                uniqueWorkName = UNIQUE_DELAYED_RETRY_WORK_NAME,
                existingWorkPolicy = ExistingWorkPolicy.REPLACE,
                request = request,
            )
        }
    }

    fun syncPending(
        context: Context,
        items: List<OutboxMessage>,
        expectedUid: String? = runCatching { Firebase.auth.currentUser?.uid }.getOrNull(),
    ) {
        val now = System.currentTimeMillis()
        val retryable = items.filter {
            val status = it.resolvedStatus()
            (status == OutboxStatus.QUEUED || status == OutboxStatus.SENDING) && it.hasRemainingRetries()
        }
        if (retryable.isEmpty()) return

        val readyNow = retryable.any { it.nextRetryAtMillis <= now }
        if (readyNow) {
            enqueueFlush(context, expectedUid = expectedUid)
        } else {
            val nextAt = retryable.minOf { it.nextRetryAtMillis }
            scheduleDelayedFlush(
                context = context,
                delayMillis = (nextAt - now).coerceAtLeast(5_000L),
                expectedUid = expectedUid,
            )
        }
    }

    fun cancelAll(context: Context) {
        runCatching {
            val wm = WorkManager.getInstance(context.applicationContext)
            wm.cancelAllWorkByTag(TAG_OUTBOX)
            wm.cancelUniqueWork(UNIQUE_FLUSH_WORK_NAME)
            wm.cancelUniqueWork(UNIQUE_DELAYED_RETRY_WORK_NAME)
        }
    }
}
