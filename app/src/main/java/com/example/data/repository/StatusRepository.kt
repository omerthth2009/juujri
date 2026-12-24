package com.example.data.repository

import android.content.Context
import android.util.Log
import com.example.data.firestore.BoundedLruCache
import com.example.data.firestore.FirestoreProvider
import com.example.data.firestore.OperationType
import com.example.data.firestore.handleFirestoreError
import com.example.data.firestore.observeSnapshotsOnBackground
import com.example.data.firestore.isPermissionDeniedFirestoreError
import com.example.data.firestore.shareWhileSubscribedResult
import com.example.data.firestore.unwrapResultFlow
import com.example.data.media.SupabaseStorageRepository
import com.example.data.model.StatusBackgroundPreset
import com.example.data.model.StatusItem
import com.example.data.model.StatusType
import com.example.data.model.StoryPrivacy
import com.example.lifecycle.ErrorDomain
import com.example.lifecycle.WesalCrashlytics
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Date
import kotlin.math.abs

open class StatusRepository(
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
    private val sharedActiveStatusesFlows = BoundedLruCache<String, SharedFlow<Result<List<StatusItem>>>>(maxEntries = 8)
    private val _lastAudiencePermissionDenied = MutableStateFlow(false)
    val lastAudiencePermissionDenied: StateFlow<Boolean> = _lastAudiencePermissionDenied.asStateFlow()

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
        _lastAudiencePermissionDenied.value = false
        sharedActiveStatusesFlows.clear()
        repoCacheScope.coroutineContext.cancelChildren()
    }

    @Volatile
    private var estimatedServerClockOffsetMs: Long = 0L
    private val clockLock = Any()

    open fun estimatedServerNowMillis(): Long = estimatedServerNowMs()

    private fun estimatedServerNowMs(): Long = System.currentTimeMillis() + estimatedServerClockOffsetMs

    private fun recordServerTimestampsFromSnapshot(docs: List<DocumentSnapshot>, isFromCache: Boolean) {
        if (isFromCache) return
        val deviceNow = System.currentTimeMillis()
        var freshestServerMs = 0L
        docs.forEach { doc ->
            if (doc.metadata.hasPendingWrites()) return@forEach
            val createdMs = doc.getTimestamp("createdAt")?.toDate()?.time ?: 0L
            val editedMs = doc.getTimestamp("editedAt")?.toDate()?.time ?: 0L
            val newestServerMs = maxOf(createdMs, editedMs)
            if (newestServerMs > freshestServerMs) {
                freshestServerMs = newestServerMs
            }
        }
        if (freshestServerMs <= 0L) return
        val delta = freshestServerMs - deviceNow
        synchronized(clockLock) {
            when {
                delta in 2_000L..MAX_CLOCK_OFFSET_MS -> estimatedServerClockOffsetMs = delta
                kotlin.math.abs(delta) < 2_000L -> estimatedServerClockOffsetMs = 0L
                // Only adjust downward when a fresher server timestamp was explicitly confirmed
                delta in -MAX_CLOCK_OFFSET_MS..-2_000L && estimatedServerClockOffsetMs > 0L ->
                    estimatedServerClockOffsetMs = 0L
            }
        }
    }

    private fun requireUserId(): String =
        auth.currentUser?.uid ?: throw IllegalStateException("يجب تسجيل الدخول بحساب Google أولاً.")

    open fun observeActiveStatuses(uid: String): Flow<List<StatusItem>> {
        if (uid.isBlank()) return flowOf(emptyList())
        ensureCacheScopeForUid(uid)
        val shared = sharedActiveStatusesFlows.getOrPut(uid) {
            val audienceFlow = flow {
                val queryCutoffMs = estimatedServerNowMs()
                emitAll(
                    db.collection("statuses")
                        .whereEqualTo("active", true)
                        .whereArrayContains("audienceUids", uid)
                        .whereGreaterThan("expiresAt", Timestamp(Date(queryCutoffMs)))
                        .observeSnapshotsOnBackground { snapshot ->
                            _lastAudiencePermissionDenied.value = false
                            recordServerTimestampsFromSnapshot(snapshot.documents, snapshot.metadata.isFromCache)
                            snapshot.toObjects(
                                StatusItem::class.java,
                                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                            )
                        }
                )
            }.catch { error ->
                if (isPermissionDeniedFirestoreError(error)) {
                    // C-04: Do NOT mutate server clock offset on PERMISSION_DENIED.
                    // Surface the permission rejection diagnostically and visibly to UI.
                    _lastAudiencePermissionDenied.value = true
                    Log.w("StatusRepository", "Audience status listener rejected with PERMISSION_DENIED; falling back to own active statuses")
                    WesalCrashlytics.logWarning(
                        domain = ErrorDomain.FIRESTORE,
                        stage = "statuses_audience_permission_denied",
                        message = "Statuses audience query denied; falling back to author-owned statuses",
                        throwable = error,
                    )
                    emit(emptyList())
                } else {
                    throw error
                }
            }

            val publicEveryoneFlow = flow {
                val queryCutoffMs = estimatedServerNowMs()
                emitAll(
                    db.collection("statuses")
                        .whereEqualTo("active", true)
                        .whereEqualTo("privacyMode", StoryPrivacy.EVERYONE.name)
                        .whereGreaterThan("expiresAt", Timestamp(Date(queryCutoffMs)))
                        .observeSnapshotsOnBackground { snapshot ->
                            recordServerTimestampsFromSnapshot(snapshot.documents, snapshot.metadata.isFromCache)
                            snapshot.toObjects(
                                StatusItem::class.java,
                                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                            )
                        }
                )
            }.catch { error ->
                if (isPermissionDeniedFirestoreError(error)) {
                    // Deployed Firestore rules may not yet allow non-audience EVERYONE list queries.
                    // Degrade gracefully without crashing while logging warning diagnostics.
                    Log.w("StatusRepository", "Public EVERYONE status listener rejected with PERMISSION_DENIED")
                    WesalCrashlytics.logWarning(
                        domain = ErrorDomain.FIRESTORE,
                        stage = "statuses_everyone_permission_denied",
                        message = "Public EVERYONE statuses query denied by Firestore rules",
                        throwable = error,
                    )
                    emit(emptyList())
                } else {
                    throw error
                }
            }

            val ownActiveFlow = db.collection("statuses")
                .whereEqualTo("active", true)
                .whereEqualTo("authorId", uid)
                .observeSnapshotsOnBackground { snapshot ->
                    recordServerTimestampsFromSnapshot(snapshot.documents, snapshot.metadata.isFromCache)
                    snapshot.toObjects(
                        StatusItem::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }

            combine(audienceFlow, publicEveryoneFlow, ownActiveFlow) { audienceItems, everyoneItems, ownItems ->
                val now = Timestamp(Date(estimatedServerNowMs()))
                val merged = LinkedHashMap<String, StatusItem>()
                (audienceItems + everyoneItems + ownItems).forEach { item ->
                    if (item.id.isNotBlank()) {
                        merged[item.id] = item
                    }
                }
                merged.values
                    .filter { item ->
                        val isOwn = item.authorId == uid
                        val isPublicAllowed = item.resolvedPrivacy() == StoryPrivacy.EVERYONE &&
                            uid !in item.excludedViewerIds
                        val isAudienceAllowed = uid in item.audienceUids && uid !in item.excludedViewerIds
                        !item.archived &&
                            (item.expiresAt == null || item.expiresAt > now) &&
                            (isOwn || isPublicAllowed || isAudienceAllowed)
                    }
                    .sortedBy { it.createdAt ?: Timestamp(0, 0) }
            }.catch { error ->
                if (auth.currentUser?.uid == uid) {
                    handleFirestoreError(error, OperationType.LIST, "statuses")
                }
                throw error
            }.shareWhileSubscribedResult(
                scope = repoCacheScope,
                onErrorEvict = { sharedActiveStatusesFlows.remove(uid) },
            )
        }
        return shared.unwrapResultFlow()
    }

    open fun observeMyStoryArchive(uid: String): Flow<List<StatusItem>> {
        if (uid.isBlank()) return kotlinx.coroutines.flow.flowOf(emptyList())
        return db.collection("statuses")
            .whereEqualTo("authorId", uid)
            .observeSnapshotsOnBackground { snapshot ->
                snapshot.toObjects(
                    StatusItem::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ).sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
            }
            .catch { error ->
                if (auth.currentUser?.uid == uid) {
                    handleFirestoreError(error, OperationType.LIST, "statuses/archive")
                }
                throw error
            }
    }

    suspend fun postStatusFromFile(
        authorName: String,
        type: StatusType,
        mediaFile: File,
        caption: String = "",
        thumbnailBase64: String? = null,
        privacyMode: StoryPrivacy = StoryPrivacy.CONTACTS,
        contactIds: Set<String> = emptySet(),
        blockedIds: Set<String> = emptySet(),
        allowedViewerIds: List<String> = emptyList(),
        excludedViewerIds: List<String> = emptyList(),
        durationHours: Int = 24,
        operationId: String? = null,
        onProgress: (Float) -> Unit = {},
    ): Result<Unit> {
        if (!mediaFile.exists() || mediaFile.length() <= 0L) {
            return Result.failure(IllegalArgumentException("تعذر قراءة ملف الوسائط"))
        }
        val cleanCaption = caption.trim().take(300)
        var uploadedStoragePath: String? = null
        return try {
            val uid = requireUserId()
            val docRef = db.collection("statuses").document()
            val statusId = docRef.id
            val ext = if (type == StatusType.VIDEO) "mp4" else "jpg"
            val mime = if (type == StatusType.VIDEO) "video/mp4" else "image/jpeg"
            val storagePath = "statuses/$uid/items/$statusId.$ext"

            onProgress(0.02f)
            val uploadResult = storageRepository.uploadFile(
                storagePath = storagePath,
                file = mediaFile,
                contentType = mime,
                operationId = operationId ?: "status_$statusId",
                onProgress = { uploaded, total ->
                    if (total > 0L) {
                        onProgress((uploaded.toFloat() / total.toFloat()).coerceIn(0.02f, 0.98f))
                    }
                },
            ).getOrThrow()

            val mediaUrl = uploadResult.mediaUrl
            uploadedStoragePath = uploadResult.storagePath
            onProgress(1f)

            val colorIdx = (abs(uid.hashCode()) % 16).toLong()
            val hours = durationHours.coerceIn(1, 72)
            val expiresAt = Timestamp(Date(estimatedServerNowMs() + hours * 60L * 60 * 1000))
            val audienceUids = computeAudienceUids(
                authorUid = uid,
                privacyMode = privacyMode,
                contactIds = contactIds,
                blockedIds = blockedIds,
                allowedViewerIds = allowedViewerIds,
                excludedViewerIds = excludedViewerIds,
            )

            val payload = mapOf(
                "authorId" to uid,
                "authorName" to authorName.ifBlank { "مستخدم وصال" }.take(60),
                "authorColorIndex" to colorIdx,
                "type" to type.name,
                "caption" to cleanCaption,
                "mediaUrl" to mediaUrl,
                "storagePath" to uploadedStoragePath,
                "thumbnailBase64" to thumbnailBase64?.takeIf { it.isNotBlank() },
                "privacyMode" to privacyMode.name,
                "audienceUids" to audienceUids,
                "allowedViewerIds" to allowedViewerIds.distinct().take(200),
                "excludedViewerIds" to computeExcludedViewerIds(privacyMode, blockedIds, excludedViewerIds),
                "reactions" to emptyMap<String, String>(),
                "viewerIds" to listOf(uid),
                "active" to true,
                "archived" to false,
                "createdAt" to FieldValue.serverTimestamp(),
                "expiresAt" to expiresAt,
            ).filterValues { it != null }

            docRef.set(payload).await()
            runCatching { mediaFile.delete() }
            Result.success(Unit)
        } catch (e: CancellationException) {
            uploadedStoragePath?.let { orphanPath ->
                withContext(NonCancellable) {
                    runCatching { storageRepository.deleteObject(orphanPath) }
                }
            }
            throw e
        } catch (e: Exception) {
            uploadedStoragePath?.let { orphanPath ->
                withContext(NonCancellable) {
                    runCatching { storageRepository.deleteObject(orphanPath) }
                }
            }
            handleFirestoreError(e, OperationType.CREATE, "statuses")
            Result.failure(e)
        }
    }

    fun cancelStatusUpload(operationId: String) {
        storageRepository.cancelTransfer(operationId)
    }

    suspend fun postTextStatus(
        authorName: String,
        text: String,
        backgroundPreset: String = StatusBackgroundPreset.EMERALD.id,
        privacyMode: StoryPrivacy = StoryPrivacy.CONTACTS,
        contactIds: Set<String> = emptySet(),
        blockedIds: Set<String> = emptySet(),
        allowedViewerIds: List<String> = emptyList(),
        excludedViewerIds: List<String> = emptyList(),
        durationHours: Int = 24,
    ): Result<Unit> {
        val cleanText = text.trim().take(300)
        if (cleanText.isEmpty()) {
            return Result.failure(IllegalArgumentException("يرجى كتابة نص الحالة أولاً"))
        }
        return try {
            val uid = requireUserId()
            val colorIdx = (abs(uid.hashCode()) % 16).toLong()
            val hours = durationHours.coerceIn(1, 72)
            val expiresAt = Timestamp(Date(estimatedServerNowMs() + hours * 60L * 60 * 1000))
            val docRef = db.collection("statuses").document()
            val audienceUids = computeAudienceUids(
                authorUid = uid,
                privacyMode = privacyMode,
                contactIds = contactIds,
                blockedIds = blockedIds,
                allowedViewerIds = allowedViewerIds,
                excludedViewerIds = excludedViewerIds,
            )
            val validPreset = StatusBackgroundPreset.fromId(backgroundPreset).id
            val payload = mapOf(
                "authorId" to uid,
                "authorName" to authorName.ifBlank { "مستخدم وصال" }.take(60),
                "authorColorIndex" to colorIdx,
                "type" to StatusType.TEXT.name,
                "caption" to cleanText,
                "backgroundPreset" to validPreset,
                "privacyMode" to privacyMode.name,
                "audienceUids" to audienceUids,
                "allowedViewerIds" to allowedViewerIds.distinct().take(200),
                "excludedViewerIds" to computeExcludedViewerIds(privacyMode, blockedIds, excludedViewerIds),
                "reactions" to emptyMap<String, String>(),
                "viewerIds" to listOf(uid),
                "active" to true,
                "archived" to false,
                "createdAt" to FieldValue.serverTimestamp(),
                "expiresAt" to expiresAt,
            )
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "statuses")
            Result.failure(e)
        }
    }

    suspend fun postStatus(
        authorName: String,
        type: StatusType,
        caption: String = "",
        mediaBase64: String,
        thumbnailBase64: String? = null,
        privacyMode: StoryPrivacy = StoryPrivacy.CONTACTS,
        contactIds: Set<String> = emptySet(),
        blockedIds: Set<String> = emptySet(),
        allowedViewerIds: List<String> = emptyList(),
        excludedViewerIds: List<String> = emptyList(),
        durationHours: Int = 24,
    ): Result<Unit> {
        val cleanCaption = caption.trim().take(300)
        if (mediaBase64.isBlank()) {
            return Result.failure(IllegalArgumentException("يرجى اختيار صورة أو مقطع فيديو للقصة"))
        }
        if (mediaBase64.length > 600_000) {
            return Result.failure(IllegalArgumentException("حجم الوسائط يتجاوز الحد المسموح"))
        }
        return try {
            val uid = requireUserId()
            val colorIdx = (abs(uid.hashCode()) % 16).toLong()
            val hours = durationHours.coerceIn(1, 72)
            val expiresAt = Timestamp(Date(estimatedServerNowMs() + hours * 60L * 60 * 1000))
            val docRef = db.collection("statuses").document()
            val audienceUids = computeAudienceUids(
                authorUid = uid,
                privacyMode = privacyMode,
                contactIds = contactIds,
                blockedIds = blockedIds,
                allowedViewerIds = allowedViewerIds,
                excludedViewerIds = excludedViewerIds,
            )
            val payload = mapOf(
                "authorId" to uid,
                "authorName" to authorName.ifBlank { "مستخدم وصال" }.take(60),
                "authorColorIndex" to colorIdx,
                "type" to type.name,
                "caption" to cleanCaption,
                "mediaBase64" to mediaBase64,
                "thumbnailBase64" to thumbnailBase64?.takeIf { it.isNotBlank() },
                "privacyMode" to privacyMode.name,
                "audienceUids" to audienceUids,
                "allowedViewerIds" to allowedViewerIds.distinct().take(200),
                "excludedViewerIds" to computeExcludedViewerIds(privacyMode, blockedIds, excludedViewerIds),
                "reactions" to emptyMap<String, String>(),
                "viewerIds" to listOf(uid),
                "active" to true,
                "archived" to false,
                "createdAt" to FieldValue.serverTimestamp(),
                "expiresAt" to expiresAt,
            ).filterValues { it != null }

            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "statuses")
            Result.failure(e)
        }
    }

    suspend fun markStatusViewed(statusId: String): Result<Unit> {
        return try {
            val uid = requireUserId()
            db.collection("statuses").document(statusId)
                .update("viewerIds", FieldValue.arrayUnion(uid))
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "statuses/$statusId")
            Result.failure(e)
        }
    }

    suspend fun toggleStoryReaction(
        statusId: String,
        currentReactions: Map<String, String>,
        emoji: String,
    ): Result<Unit> {
        return try {
            val uid = requireUserId()
            val value: Any = if (currentReactions[uid] == emoji) FieldValue.delete() else emoji.take(16)
            db.collection("statuses").document(statusId)
                .update("reactions.$uid", value)
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "statuses/$statusId")
            Result.failure(e)
        }
    }

    suspend fun updateStoryMetadata(
        statusId: String,
        caption: String,
        privacyMode: StoryPrivacy,
        allowedViewerIds: List<String>,
        excludedViewerIds: List<String>,
        archived: Boolean,
        contactIds: Set<String> = emptySet(),
        blockedIds: Set<String> = emptySet(),
    ): Result<Unit> {
        return try {
            val uid = requireUserId()
            val audienceUids = computeAudienceUids(
                authorUid = uid,
                privacyMode = privacyMode,
                contactIds = contactIds,
                blockedIds = blockedIds,
                allowedViewerIds = allowedViewerIds,
                excludedViewerIds = excludedViewerIds,
            )
            db.collection("statuses").document(statusId).update(
                mapOf(
                    "caption" to caption.trim().take(300),
                    "privacyMode" to privacyMode.name,
                    "audienceUids" to audienceUids,
                    "allowedViewerIds" to allowedViewerIds.distinct().take(200),
                    "excludedViewerIds" to computeExcludedViewerIds(privacyMode, blockedIds, excludedViewerIds),
                    "archived" to archived,
                    "active" to !archived,
                    "editedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "statuses/$statusId")
            Result.failure(e)
        }
    }

    open suspend fun syncActiveStoriesAudience(
        contactIds: Set<String>,
        blockedIds: Set<String> = emptySet(),
    ) {
        val uid = auth.currentUser?.uid ?: return
        try {
            val docs = db.collection("statuses")
                .whereEqualTo("authorId", uid)
                .whereEqualTo("active", true)
                .get()
                .await()
            if (docs.isEmpty) return
            val batch = db.batch()
            var updatedAny = false
            docs.documents.forEach { snap ->
                val item = snap.toObject(StatusItem::class.java) ?: return@forEach
                val nextAudience = computeAudienceUids(
                    authorUid = uid,
                    privacyMode = item.resolvedPrivacy(),
                    contactIds = contactIds,
                    blockedIds = blockedIds,
                    allowedViewerIds = item.allowedViewerIds,
                    excludedViewerIds = item.excludedViewerIds,
                )
                val nextExcluded = computeExcludedViewerIds(item.resolvedPrivacy(), blockedIds, item.excludedViewerIds)
                if (nextAudience != item.audienceUids || nextExcluded != item.excludedViewerIds) {
                    val updates = mutableMapOf<String, Any>()
                    if (nextAudience != item.audienceUids) updates["audienceUids"] = nextAudience
                    if (nextExcluded != item.excludedViewerIds) updates["excludedViewerIds"] = nextExcluded
                    batch.update(snap.reference, updates)
                    updatedAny = true
                }
            }
            if (updatedAny) batch.commit().await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            WesalCrashlytics.logWarning(
                domain = ErrorDomain.FIRESTORE,
                stage = "sync_active_stories_audience",
                message = "Failed updating active stories audience",
                throwable = e,
            )
        }
    }

    suspend fun deleteStatus(statusId: String): Result<Unit> {
        return try {
            requireUserId()
            val docRef = db.collection("statuses").document(statusId)
            val snapshot = docRef.get().await()
            if (!snapshot.exists()) {
                return Result.success(Unit)
            }
            val storagePath = snapshot.getString("storagePath")

            // C-10: Delete the Firestore status document FIRST so a failed delete never leaves
            // a live status pointing to a permanently deleted media file.
            docRef.delete().await()

            if (!storagePath.isNullOrBlank()) {
                val cleanupResult = try {
                    storageRepository.deleteObject(storagePath)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Result.failure(e)
                }
                val cleanupErr = cleanupResult.exceptionOrNull()
                if (cleanupErr != null) {
                    WesalCrashlytics.logWarning(
                        domain = ErrorDomain.STORAGE,
                        stage = "status_media_cleanup_failed",
                        message = "Status document deleted but storage cleanup failed for $statusId",
                        throwable = cleanupErr,
                    )
                    return Result.failure(
                        IllegalStateException(
                            "تم حذف القصة من القائمة، لكن تعذر حذف ملف الوسائط من التخزين",
                            cleanupErr,
                        )
                    )
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "statuses/$statusId")
            Result.failure(e)
        }
    }

    companion object {
        private const val MAX_CLOCK_OFFSET_MS = 24L * 60L * 60L * 1000L

        fun computeExcludedViewerIds(
            privacyMode: StoryPrivacy,
            blockedIds: Set<String>,
            excludedViewerIds: List<String>,
        ): List<String> {
            val base = if (privacyMode == StoryPrivacy.EVERYONE) {
                blockedIds + excludedViewerIds.toSet()
            } else {
                excludedViewerIds.toSet()
            }
            return base.filter { it.isNotBlank() }.distinct().take(200)
        }

        fun computeAudienceUids(
            authorUid: String,
            privacyMode: StoryPrivacy,
            contactIds: Set<String>,
            blockedIds: Set<String>,
            allowedViewerIds: List<String>,
            excludedViewerIds: List<String>,
        ): List<String> {
            val excluded = excludedViewerIds.toSet() + blockedIds
            val permitted = when (privacyMode) {
                StoryPrivacy.EVERYONE -> contactIds - excluded
                StoryPrivacy.CONTACTS -> contactIds - excluded
                StoryPrivacy.EXCLUDE -> contactIds - excluded
                StoryPrivacy.CUSTOM -> allowedViewerIds.toSet() - blockedIds
            }
            return (listOf(authorUid) + permitted.filter { it.isNotBlank() && it != authorUid })
                .distinct()
                .take(200)
        }
    }
}
