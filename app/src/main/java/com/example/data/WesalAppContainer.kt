package com.example.data

import android.content.Context
import com.example.data.firestore.FirestoreProvider
import com.example.data.repository.AuthRepository
import com.example.data.repository.CallRepository
import com.example.data.repository.ChatRepository
import com.example.data.repository.StatusRepository
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

/**
 * Application/session-scoped holder that keeps a single set of repositories per active
 * `(FirebaseFirestore, FirebaseAuth)` instance across UI screens, ViewModels, WorkManager workers,
 * FCM services, and broadcast receivers.
 *
 * Sharing repository instances guarantees:
 * 1. Shared Firestore snapshot listeners (`observeUserChats`, `observePrivateProfile`, etc.) are
 *    never duplicated across components.
 * 2. Outbox dispatch mutexes, upload cancellation tokens, and active upload progress flows are
 *    coordinated between foreground screens and [com.example.data.work.MessageOutboxWorker].
 * 3. Account switches and sign-out atomically clear all session caches and cancel stale flows.
 */
object WesalAppContainer {

    class SessionRepositories(
        val db: FirebaseFirestore,
        val auth: FirebaseAuth,
    ) {
        val authRepository: AuthRepository = AuthRepository(db, auth)
        val chatRepository: ChatRepository = ChatRepository(db, auth)
        val callRepository: CallRepository = CallRepository(db, auth)
        val statusRepository: StatusRepository = StatusRepository(db, auth)
        val notificationCoordinator: com.example.data.notifications.WesalNotificationCoordinator =
            com.example.data.notifications.WesalNotificationCoordinator()

        fun clearSessionCaches() {
            authRepository.clearSessionCaches()
            chatRepository.clearSessionCaches()
            callRepository.clearSessionCaches()
            statusRepository.clearSessionCaches()
            notificationCoordinator.clearSession()
        }
    }

    private val lock = Any()

    @Volatile
    private var activeSession: SessionRepositories? = null

    fun getOrCreate(
        db: FirebaseFirestore,
        auth: FirebaseAuth = Firebase.auth,
    ): SessionRepositories {
        val existing = activeSession
        if (existing != null && existing.db === db && existing.auth === auth) {
            return existing
        }
        return synchronized(lock) {
            val current = activeSession
            if (current != null && current.db === db && current.auth === auth) {
                current
            } else {
                current?.clearSessionCaches()
                SessionRepositories(db, auth).also { activeSession = it }
            }
        }
    }

    fun getOrCreate(context: Context): SessionRepositories {
        val db = FirestoreProvider.getInstance(context.applicationContext)
        return getOrCreate(db, Firebase.auth)
    }

    suspend fun getReadyOrCreate(context: Context): SessionRepositories {
        val db = FirestoreProvider.getReadyInstance(context.applicationContext)
        return getOrCreate(db, Firebase.auth)
    }

    fun clearSessionCaches() {
        val snapshot = synchronized(lock) {
            val current = activeSession
            activeSession = null
            current
        }
        snapshot?.clearSessionCaches()
    }
}
