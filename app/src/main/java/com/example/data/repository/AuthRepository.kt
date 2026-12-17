package com.example.data.repository

import android.content.Context
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import com.example.data.firestore.FirestoreProvider
import com.example.data.firestore.OperationType
import com.example.data.firestore.handleFirestoreError
import com.example.data.firestore.observeSnapshotsOnBackground
import com.example.data.firestore.shareWhileSubscribedResult
import com.example.data.firestore.unwrapResultFlow
import com.example.data.media.SupabaseStorageRepository
import com.example.data.model.AppNotification
import com.example.data.model.AppNotificationType
import com.example.data.model.BackupAppearancePrefs
import com.example.data.model.BackupRecord
import com.example.data.model.BookmarkedMessage
import com.example.data.model.ContactRecord
import com.example.data.model.ContactRequest
import com.example.data.model.ContactRequestStatus
import com.example.data.model.CustomFolder
import com.example.data.model.DirectoryUser
import com.example.data.model.Message
import com.example.data.model.PresenceStatus
import com.example.data.model.PrivateUser
import com.example.data.model.RestoreMergeSummary
import com.example.data.model.RestoredArchiveMessage
import com.example.data.model.SessionRecord
import com.example.data.model.StoryPrivacy
import com.example.data.model.UsernameAvailability
import com.example.data.model.VisibilityLevel
import com.example.data.preferences.ThemePreferencesRepository
import com.example.data.repository.auth.AuthCloudBackupDelegate
import com.example.data.repository.auth.AuthContactsDelegate
import com.example.data.repository.auth.AuthProfileUsernameDelegate
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { auth ->
        trySend(auth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

data class UploadedAvatarResult(
    val downloadUrl: String,
    val storagePath: String,
    val previewBase64: String?,
    val isInlineFallback: Boolean = false,
)

open class AuthRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
    private val storageRepository: SupabaseStorageRepository = SupabaseStorageRepository.getInstance(),
) {
    constructor(context: Context) : this(
        FirestoreProvider.getInstance(context)
    )

    private val repoCacheScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var cachedSessionUid: String? = null
    private val sharedProfileFlows = ConcurrentHashMap<String, SharedFlow<Result<PrivateUser?>>>()
    private val sharedBookmarksFlows = ConcurrentHashMap<String, SharedFlow<Result<List<BookmarkedMessage>>>>()

    private val profileUsernameDelegate = AuthProfileUsernameDelegate(
        db = db,
        auth = auth,
        storageRepository = storageRepository,
        requireUserId = ::requireUserId,
    )

    private val contactsDelegate = AuthContactsDelegate(
        db = db,
        auth = auth,
        repoCacheScope = repoCacheScope,
        requireUserId = ::requireUserId,
        ensureCacheScopeForUid = ::ensureCacheScopeForUid,
        updateChatPreferenceList = { fieldName, targetId, currentList ->
            updateChatPreferenceList(fieldName, targetId, currentList)
        },
    )

    private val cloudBackupDelegate = AuthCloudBackupDelegate(
        db = db,
        auth = auth,
        requireUserId = ::requireUserId,
    )

    private fun ensureCacheScopeForUid(uid: String) {
        if (uid.isBlank()) return
        if (cachedSessionUid != uid) {
            synchronized(this) {
                if (cachedSessionUid != uid) {
                    clearSessionCaches()
                    cachedSessionUid = uid
                }
            }
        }
    }

    fun clearSessionCaches() {
        cachedSessionUid = null
        sharedProfileFlows.clear()
        sharedBookmarksFlows.clear()
        contactsDelegate.clearCaches()
        repoCacheScope.coroutineContext.cancelChildren()
    }

    private fun requireUserId(): String =
        auth.currentUser?.uid ?: throw IllegalStateException("يجب تسجيل الدخول بحساب Google أولاً.")

    open fun observePrivateProfile(uid: String): Flow<PrivateUser?> {
        if (uid.isBlank()) return flowOf(null)
        ensureCacheScopeForUid(uid)
        val shared = sharedProfileFlows.computeIfAbsent(uid) {
            db.collection("users").document(uid)
                .observeSnapshotsOnBackground { snapshot ->
                    snapshot.toObject(
                        PrivateUser::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(error, OperationType.GET, "users/$uid")
                    }
                    throw error
                }
                .shareWhileSubscribedResult(
                    scope = repoCacheScope,
                    onErrorEvict = { sharedProfileFlows.remove(uid) },
                )
        }
        return shared.unwrapResultFlow()
    }

    open fun observeSessions(uid: String): Flow<List<SessionRecord>> {
        if (uid.isBlank()) return flowOf(emptyList())
        return db.collection("users").document(uid).collection("sessions")
            .observeSnapshotsOnBackground { snapshot ->
                snapshot.toObjects(
                    SessionRecord::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ).sortedByDescending { it.lastActiveAt?.toDate()?.time ?: 0L }
            }
            .catch { error ->
                if (auth.currentUser?.uid == uid) {
                    handleFirestoreError(error, OperationType.LIST, "users/$uid/sessions")
                }
                throw error
            }
    }

    fun observeBookmarks(uid: String): Flow<List<BookmarkedMessage>> {
        if (uid.isBlank()) return flowOf(emptyList())
        ensureCacheScopeForUid(uid)
        val shared = sharedBookmarksFlows.computeIfAbsent(uid) {
            db.collection("users").document(uid).collection("bookmarks")
                .observeSnapshotsOnBackground { snapshot ->
                    snapshot.toObjects(
                        BookmarkedMessage::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(error, OperationType.LIST, "users/$uid/bookmarks")
                    }
                    throw error
                }
                .shareWhileSubscribedResult(
                    scope = repoCacheScope,
                    onErrorEvict = { sharedBookmarksFlows.remove(uid) },
                )
        }
        return shared.unwrapResultFlow()
    }

    fun observeUserNotifications(uid: String): Flow<List<AppNotification>> {
        if (uid.isBlank()) return flowOf(emptyList())
        return db.collection("users").document(uid).collection("notifications")
            .observeSnapshotsOnBackground { snapshot ->
                snapshot.toObjects(
                    AppNotification::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ).sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }
            .catch { error ->
                if (auth.currentUser?.uid == uid) {
                    handleFirestoreError(error, OperationType.LIST, "users/$uid/notifications")
                }
                throw error
            }
    }

    // --- Profile & Username Delegation ---

    suspend fun ensureUserProfileSynced(firebaseUser: FirebaseUser): Result<Unit> =
        profileUsernameDelegate.ensureUserProfileSynced(firebaseUser)

    open suspend fun recoverProfileForUid(expectedUid: String): Result<Unit> {
        if (expectedUid.isBlank()) {
            return Result.failure(IllegalArgumentException("معرّف المستخدم غير صالح."))
        }
        val currentUser = auth.currentUser
            ?: return Result.failure(IllegalStateException("يجب تسجيل الدخول بحساب Google أولاً."))
        if (currentUser.uid != expectedUid) {
            return Result.failure(IllegalStateException("تعارض في هوية المستخدم؛ يرجى إعادة تسجيل الدخول بحساب Google."))
        }
        return ensureUserProfileSynced(currentUser)
    }

    suspend fun checkUsernameAvailability(rawUsername: String): UsernameAvailability =
        profileUsernameDelegate.checkUsernameAvailability(rawUsername)

    suspend fun reserveOrUpdateUsername(
        rawUsername: String,
        displayName: String? = null,
        about: String? = null,
        photoBase64: String? = null,
        clearPhoto: Boolean = false,
        email: String? = null,
    ): Result<String> = profileUsernameDelegate.reserveOrUpdateUsername(
        rawUsername, displayName, about, photoBase64, clearPhoto, email
    )

    suspend fun updateProfile(
        displayName: String,
        about: String,
        username: String = "",
        photoBase64: String? = null,
        clearPhoto: Boolean = false,
        email: String? = null,
    ): Result<Unit> = profileUsernameDelegate.updateProfile(
        displayName, about, username, photoBase64, clearPhoto, email
    )

    suspend fun uploadAvatarToStorage(
        context: Context,
        imageUri: Uri,
        onProgress: (Float) -> Unit = {},
    ): Result<UploadedAvatarResult> =
        profileUsernameDelegate.uploadAvatarToStorage(context, imageUri, onProgress)

    suspend fun updateUserProfileWithStorageAvatar(
        displayName: String,
        about: String,
        presenceStatus: PresenceStatus,
        customStatusText: String = "",
        newAvatarUri: Uri? = null,
        context: Context? = null,
        clearAvatar: Boolean = false,
        onUploadProgress: (Float) -> Unit = {},
    ): Result<Unit> = profileUsernameDelegate.updateUserProfileWithStorageAvatar(
        displayName, about, presenceStatus, customStatusText, newAvatarUri, context, clearAvatar, onUploadProgress
    )

    suspend fun saveEmail(rawEmail: String): Result<String> =
        profileUsernameDelegate.saveEmail(rawEmail)

    suspend fun updatePrivacySettings(
        lastSeenPrivacy: VisibilityLevel,
        profilePhotoPrivacy: VisibilityLevel,
        storyPrivacyDefault: StoryPrivacy,
        readReceiptsEnabled: Boolean,
    ): Result<Unit> = profileUsernameDelegate.updatePrivacySettings(
        lastSeenPrivacy, profilePhotoPrivacy, storyPrivacyDefault, readReceiptsEnabled
    )

    suspend fun saveCustomFolders(folders: List<CustomFolder>): Result<Unit> =
        profileUsernameDelegate.saveCustomFolders(folders)

    suspend fun updateChatPreferenceList(
        fieldName: String,
        targetId: String,
        currentList: List<String>,
    ): Result<Boolean> = profileUsernameDelegate.updateChatPreferenceList(fieldName, targetId, currentList)

    suspend fun setCloudWallpaperPreset(presetName: String): Result<Unit> =
        profileUsernameDelegate.setCloudWallpaperPreset(presetName)

    suspend fun syncFcmToken(tokenOverride: String? = null): Result<Unit> =
        profileUsernameDelegate.syncFcmToken(tokenOverride)

    suspend fun updatePresenceStatus(status: PresenceStatus, customText: String): Result<Unit> =
        profileUsernameDelegate.updatePresenceStatus(status, customText)

    suspend fun updateAdvancedProfile(
        profileTheme: String,
        profileCoverBase64: String? = null,
        clearCover: Boolean = false,
        profileLinks: List<String> = emptyList(),
        profileBadge: String = "NONE",
        avatarFrame: String = "CLASSIC",
    ): Result<Unit> = profileUsernameDelegate.updateAdvancedProfile(
        profileTheme, profileCoverBase64, clearCover, profileLinks, profileBadge, avatarFrame
    )

    suspend fun updateOnlinePresence(online: Boolean): Result<Unit> =
        profileUsernameDelegate.updateOnlinePresence(online)

    // --- Contacts Delegation ---

    open fun observeContacts(uid: String): Flow<List<ContactRecord>> = contactsDelegate.observeContacts(uid)

    fun observeIncomingContactRequests(uid: String): Flow<List<ContactRequest>> =
        contactsDelegate.observeIncomingContactRequests(uid)

    fun observeOutgoingContactRequests(uid: String): Flow<List<ContactRequest>> =
        contactsDelegate.observeOutgoingContactRequests(uid)

    suspend fun sendContactRequest(
        target: DirectoryUser,
        currentProfile: PrivateUser?,
    ): Result<ContactRequestStatus> = contactsDelegate.sendContactRequest(target, currentProfile)

    suspend fun acceptContactRequest(
        request: ContactRequest,
        currentProfile: PrivateUser?,
    ): Result<Unit> = contactsDelegate.acceptContactRequest(request, currentProfile)

    suspend fun rejectContactRequest(requestId: String): Result<Unit> =
        contactsDelegate.rejectContactRequest(requestId)

    suspend fun cancelContactRequest(requestId: String): Result<Unit> =
        contactsDelegate.cancelContactRequest(requestId)

    suspend fun removeContact(peerUid: String): Result<Unit> =
        contactsDelegate.removeContact(peerUid)

    suspend fun toggleSavedContact(peerUid: String, currentList: List<String>): Result<Boolean> =
        contactsDelegate.toggleSavedContact(peerUid, currentList)

    // --- Cloud Backup & Restore Delegation ---

    open fun observeBackups(uid: String): Flow<List<BackupRecord>> = cloudBackupDelegate.observeBackups(uid)

    open fun observeRestoredMessages(uid: String): Flow<List<RestoredArchiveMessage>> =
        cloudBackupDelegate.observeRestoredMessages(uid)

    open fun observeRestoredMessagesForChat(uid: String, chatId: String): Flow<List<Message>> =
        cloudBackupDelegate.observeRestoredMessagesForChat(uid, chatId)

    suspend fun createCloudBackup(
        profile: PrivateUser?,
        backupType: String = "MANUAL",
        appearancePrefs: BackupAppearancePrefs? = null,
        chatCountHint: Int = 0,
        storyCountHint: Int = 0,
        onProgress: (stepLabel: String, current: Int, total: Int) -> Unit = { _, _, _ -> },
    ): Result<BackupRecord> = cloudBackupDelegate.createCloudBackup(
        profile, backupType, appearancePrefs, chatCountHint, storyCountHint, onProgress
    )

    suspend fun restoreCloudBackup(
        backup: BackupRecord,
        themePreferencesRepository: ThemePreferencesRepository? = null,
        onProgress: (stepLabel: String, current: Int, total: Int) -> Unit = { _, _, _ -> },
    ): Result<RestoreMergeSummary> = cloudBackupDelegate.restoreCloudBackup(
        backup, themePreferencesRepository, onProgress
    )

    suspend fun deleteCloudBackup(backupId: String): Result<Unit> =
        cloudBackupDelegate.deleteCloudBackup(backupId)

    // --- Sessions, Bookmarks, Notifications, Reports & Account Lifecycle ---

    open suspend fun registerDeviceSession(sessionId: String): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.success(Unit)
        if (sessionId.isBlank()) return Result.success(Unit)
        val path = "users/$uid/sessions/$sessionId"
        var currentOp = OperationType.GET
        return try {
            val deviceName = "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}".trim().take(80)
            val platform = "Android ${Build.VERSION.RELEASE ?: "OS"}".take(40)
            val ref = db.collection("users").document(uid).collection("sessions").document(sessionId)
            val snap = FirestoreProvider.getDocumentServerFirst(ref, timeoutMs = 5_000L)
                ?: return Result.success(Unit)
            if (!snap.exists()) {
                currentOp = OperationType.CREATE
                withTimeoutOrNull(2_000L) {
                    ref.set(
                        mapOf(
                            "deviceName" to deviceName.ifBlank { "جهاز Android" },
                            "platform" to platform,
                            "appVersion" to "2.0",
                            "currentSession" to true,
                            "revoked" to false,
                            "lastActiveAt" to FieldValue.serverTimestamp(),
                            "createdAt" to FieldValue.serverTimestamp(),
                        )
                    ).await()
                }
            } else {
                currentOp = OperationType.UPDATE
                withTimeoutOrNull(1_800L) {
                    ref.update(
                        mapOf(
                            "deviceName" to deviceName.ifBlank { "جهاز Android" },
                            "appVersion" to "2.0",
                            "currentSession" to true,
                            "lastActiveAt" to FieldValue.serverTimestamp(),
                        )
                    ).await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!FirestoreProvider.isOfflineOrTransient(e)) {
                handleFirestoreError(e, currentOp, path)
            }
            Result.failure(e)
        }
    }

    fun observeSessionRevoked(uid: String, sessionId: String): Flow<Boolean> {
        if (uid.isBlank() || sessionId.isBlank()) return flowOf(false)
        val seenOnServer = AtomicBoolean(false)
        return db.collection("users").document(uid).collection("sessions").document(sessionId)
            .observeSnapshotsOnBackground { snap ->
                val isFromCache = snap.metadata.isFromCache
                if (snap.exists()) {
                    if (!isFromCache) seenOnServer.set(true)
                    snap.getBoolean("revoked") == true
                } else {
                    seenOnServer.get() && !isFromCache
                }
            }
            .catch { emit(false) }
    }

    suspend fun revokeDeviceSession(sessionId: String): Result<Unit> {
        return try {
            val uid = requireUserId()
            db.collection("users").document(uid).collection("sessions").document(sessionId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "users/${auth.currentUser?.uid}/sessions/$sessionId")
            Result.failure(e)
        }
    }

    suspend fun toggleBookmark(message: Message, chatTitle: String): Result<Boolean> {
        if (message.id.isBlank() || message.chatId.isBlank()) {
            return Result.failure(IllegalArgumentException("معرف الرسالة غير صالح"))
        }
        val bookmarkId = "${message.chatId}_${message.id}".replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(128)
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("bookmarks").document(bookmarkId)
            val snap = docRef.get().await()
            if (snap.exists()) {
                docRef.delete().await()
                Result.success(false)
            } else {
                val preview = when {
                    message.text.isNotBlank() -> message.text.take(380)
                    !message.fileName.isNullOrBlank() -> "📎 ${message.fileName}"
                    !message.pollQuestion.isNullOrBlank() -> "📊 ${message.pollQuestion}"
                    else -> message.type
                }
                docRef.set(
                    mapOf(
                        "messageId" to message.id.take(128),
                        "chatId" to message.chatId.take(128),
                        "chatTitle" to chatTitle.ifBlank { "محادثة وصال" }.take(80),
                        "senderId" to message.senderId.take(128),
                        "senderName" to message.senderName.ifBlank { "مستخدم وصال" }.take(60),
                        "type" to message.resolvedType().name,
                        "previewText" to preview,
                        "createdAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
                Result.success(true)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "users/${auth.currentUser?.uid}/bookmarks/$bookmarkId")
            Result.failure(e)
        }
    }

    suspend fun removeBookmark(bookmarkId: String): Result<Unit> {
        return try {
            val uid = requireUserId()
            db.collection("users").document(uid).collection("bookmarks").document(bookmarkId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "users/${auth.currentUser?.uid}/bookmarks/$bookmarkId")
            Result.failure(e)
        }
    }

    suspend fun recordNotification(
        notificationId: String,
        type: AppNotificationType,
        title: String,
        body: String,
        chatId: String = "",
        messageId: String = "",
        peerId: String = "",
        statusId: String = "",
    ): Result<Unit> {
        val safeId = notificationId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(128)
            .ifBlank { "notif_${System.currentTimeMillis()}" }
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("notifications").document(safeId)
            val snap = docRef.get().await()
            if (!snap.exists()) {
                val payload = mutableMapOf<String, Any>(
                    "type" to type.name,
                    "title" to title.ifBlank { "وصال" }.take(80),
                    "body" to body.take(240),
                    "read" to false,
                    "createdAt" to FieldValue.serverTimestamp(),
                )
                if (chatId.isNotBlank()) payload["chatId"] = chatId.take(128)
                if (messageId.isNotBlank()) payload["messageId"] = messageId.take(128)
                if (peerId.isNotBlank()) payload["peerId"] = peerId.take(128)
                if (statusId.isNotBlank()) payload["statusId"] = statusId.take(128)
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            Result.success(Unit)
        }
    }

    suspend fun markUserNotificationRead(notificationId: String): Result<Unit> {
        return try {
            val uid = requireUserId()
            db.collection("users").document(uid).collection("notifications")
                .document(notificationId)
                .update("read", true)
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            Result.success(Unit)
        }
    }

    suspend fun submitReport(targetId: String, targetType: String, reason: String): Result<Unit> {
        val cleanReason = reason.trim().take(400)
        if (cleanReason.isEmpty()) {
            return Result.failure(IllegalArgumentException("يرجى كتابة سبب البلاغ"))
        }
        return try {
            val uid = requireUserId()
            db.collection("reports").document().set(
                mapOf(
                    "reporterId" to uid,
                    "targetId" to targetId.take(128),
                    "targetType" to targetType,
                    "reason" to cleanReason,
                    "createdAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "reports")
            Result.failure(e)
        }
    }

    suspend fun deleteAccount(credentialManager: CredentialManager): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val user = auth.currentUser ?: return@withContext Result.failure(IllegalStateException("لا يوجد حساب مسجل"))
            val lastSignInMs = user.metadata?.lastSignInTimestamp ?: 0L
            if (lastSignInMs > 0L && (System.currentTimeMillis() - lastSignInMs) > 4L * 60_000L) {
                return@withContext Result.failure(
                    IllegalStateException("لأسباب أمنية، يرجى تسجيل الخروج وإعادة تسجيل الدخول مجدداً ثم المحاولة لحذف الحساب")
                )
            }
            val uid = user.uid
            runCatching {
                val userDoc = db.collection("users").document(uid).get().await()
                extractOwnedAvatarStoragePath(userDoc.getString("photoUrl"), uid)?.let { avatarPath ->
                    runCatching { storageRepository.deleteObject(avatarPath) }
                }
                val normalized = userDoc.getString("normalizedUsername")
                    ?: userDoc.getString("username")?.lowercase()
                if (!normalized.isNullOrBlank()) {
                    val usernameRef = db.collection("usernames").document(normalized)
                    val usernameSnap = usernameRef.get().await()
                    if (usernameSnap.exists() && usernameSnap.getString("uid") == uid) {
                        usernameRef.delete().await()
                    }
                }
                suspend fun deleteQueryDocsInBatches(docs: List<DocumentSnapshot>) {
                    docs.chunked(200).forEach { chunk ->
                        val batch = db.batch()
                        chunk.forEach { batch.delete(it.reference) }
                        batch.commit().await()
                    }
                }
                val backups = db.collection("users").document(uid).collection("backups").get().await()
                backups.documents.forEach { backupDoc ->
                    val chunks = backupDoc.reference.collection("chunks").get().await()
                    deleteQueryDocsInBatches(chunks.documents)
                    backupDoc.reference.delete().await()
                }
                listOf(
                    "restoredMessages",
                    "scheduledMessages",
                    "outboxMessages",
                    "sessions",
                    "bookmarks",
                    "notifications",
                    "contacts",
                ).forEach { subCol ->
                    val snap = db.collection("users").document(uid).collection(subCol).get().await()
                    deleteQueryDocsInBatches(snap.documents)
                }
                db.collection("users").document(uid).delete().await()
                db.collection("directory").document(uid).delete().await()
            }
            user.delete().await()
            runCatching { credentialManager.clearCredentialState(ClearCredentialStateRequest()) }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun prepareRemoteSignOut(uid: String) {
        withContext(NonCancellable) {
            if (uid.isNotBlank()) {
                runCatching {
                    withTimeoutOrNull(1_500L) {
                        db.collection("users").document(uid).update("fcmToken", FieldValue.delete()).await()
                    }
                }
            }
            try {
                updateOnlinePresence(false)
            } catch (_: Exception) {
            }
        }
    }

    suspend fun signOut(
        credentialManager: CredentialManager,
        themePreferencesRepository: ThemePreferencesRepository? = null,
    ) {
        withContext(NonCancellable) {
            val uid = auth.currentUser?.uid
            if (!uid.isNullOrBlank()) {
                prepareRemoteSignOut(uid)
            }
            runCatching { themePreferencesRepository?.setAutoSignInSuppressed(true) }
            runCatching { themePreferencesRepository?.setGuestModeActive(false) }
            runCatching { themePreferencesRepository?.clearCachedAuthSession() }
            try {
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w("Auth", "Failed to clear credential state: ${e.message}")
            } finally {
                auth.signOut()
            }
        }
    }

    companion object {
        internal fun extractOwnedAvatarStoragePath(photoUrl: String?, uid: String): String? {
            val cleanUid = uid.trim()
            if (cleanUid.isBlank()) return null
            val raw = photoUrl?.trim()?.takeIf { it.isNotBlank() } ?: return null
            val withoutQuery = raw.substringBefore('?').substringBefore('#')
            val markers = listOf(
                "/storage/v1/object/public/wesal-avatars/",
                "/storage/v1/object/sign/wesal-avatars/",
                "/object/public/wesal-avatars/",
                "/object/sign/wesal-avatars/",
            )
            val matchedMarker = markers.firstOrNull { withoutQuery.contains(it) }
            val extracted = when {
                matchedMarker != null -> withoutQuery.substringAfter(matchedMarker)
                withoutQuery.startsWith("avatars/") -> withoutQuery
                else -> return null
            }.trimStart('/')
            if (!extracted.startsWith("avatars/$cleanUid/") ||
                extracted.contains("..") ||
                extracted.contains("\\")
            ) {
                return null
            }
            return extracted
        }
    }
}
