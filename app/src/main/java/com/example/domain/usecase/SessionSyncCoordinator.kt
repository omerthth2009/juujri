package com.example.domain.usecase

import android.app.Application
import com.example.data.model.Chat
import com.example.data.preferences.ThemePreferencesRepository
import com.example.data.repository.AuthRepository
import com.example.data.repository.ChatRepository
import com.example.data.work.CloudBackupScheduler
import com.example.data.work.MessageOutboxScheduler
import com.example.data.work.ScheduledMessageScheduler
import com.example.lifecycle.ErrorDomain
import com.example.lifecycle.WesalCrashlytics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Coordinates foreground/background presence, session revocation monitoring, auto-backup scheduling,
 * and reliable offline outbox/scheduled message recovery outside Jetpack Compose screens.
 */
class SessionSyncCoordinator(
    private val app: Application,
    private val currentUserId: String,
    private val authRepository: AuthRepository,
    private val chatRepository: ChatRepository,
) {
    suspend fun updatePresence(isOnline: Boolean) {
        runCatching { authRepository.updateOnlinePresence(isOnline) }
    }

    fun observeSessionRevoked(sessionId: String): Flow<Boolean> =
        authRepository.observeSessionRevoked(currentUserId, sessionId)

    suspend fun syncAutoBackupSchedule(
        autoBackupEnabled: Boolean,
        themePreferencesRepository: ThemePreferencesRepository,
    ) {
        withContext(Dispatchers.IO) {
            CloudBackupScheduler.syncAutoBackupSchedule(app, autoBackupEnabled, currentUserId)
            if (autoBackupEnabled) {
                CloudBackupScheduler.triggerAutoBackupIfDue(app, themePreferencesRepository)
            }
        }
    }

    suspend fun flushOnNetworkRestored(
        chatsSnapshot: List<Chat>,
        senderName: String,
    ) {
        val resolvedName = senderName.ifBlank { "مستخدم وصال" }
        coroutineScope {
            launch(Dispatchers.IO) {
                MessageOutboxScheduler.enqueueFlush(app)
                runCatching { chatRepository.processPendingOutbox(resolvedName) }
            }
            launch(Dispatchers.IO) {
                runCatching { authRepository.updateOnlinePresence(true) }
            }
            launch(Dispatchers.IO) {
                runCatching { chatRepository.dispatchDueScheduledMessages(chatsSnapshot, resolvedName) }
            }
        }
    }

    suspend fun observeAndSyncScheduledMessages(
        latestChats: () -> List<Chat>,
        latestSenderName: () -> String,
    ) {
        chatRepository.observeScheduledMessages(currentUserId)
            .catch { err ->
                if (err is CancellationException) throw err
                WesalCrashlytics.logWarning(
                    domain = ErrorDomain.SYSTEM,
                    stage = "session_sync_scheduled_observer",
                    message = "Scheduled messages listener failed",
                    throwable = err,
                )
                emit(emptyList())
            }
            .collectLatest { scheduledList ->
                withContext(Dispatchers.IO) {
                    ScheduledMessageScheduler.syncPending(app, scheduledList)
                }
                val pending = scheduledList.filter { it.status == "PENDING" }
                if (pending.isEmpty()) return@collectLatest
                val earliestAt = pending.minOf { it.scheduledForMillis }
                val waitMs = (earliestAt - System.currentTimeMillis()).coerceAtLeast(0L)
                if (waitMs > 0L) {
                    delay(waitMs)
                }
                val resolvedName = latestSenderName().ifBlank { "مستخدم وصال" }
                val chatsSnapshot = latestChats()
                withContext(Dispatchers.IO) {
                    runCatching {
                        chatRepository.dispatchDueScheduledMessages(chatsSnapshot, resolvedName)
                    }
                }
            }
    }

    suspend fun observeAndSyncPendingOutbox() {
        chatRepository.observePendingOutboxMessages(currentUserId)
            .catch { err ->
                if (err is CancellationException) throw err
                WesalCrashlytics.logWarning(
                    domain = ErrorDomain.SYSTEM,
                    stage = "session_sync_outbox_observer",
                    message = "Pending outbox listener failed",
                    throwable = err,
                )
                emit(emptyList())
            }
            .collect { pendingOutbox ->
                withContext(Dispatchers.IO) {
                    MessageOutboxScheduler.syncPending(app, pendingOutbox)
                }
            }
    }
}
