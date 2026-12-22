package com.example.data.repository.chat

import android.util.Log
import com.example.data.firestore.FirestoreProvider
import com.example.data.firestore.OperationType
import com.example.data.firestore.handleFirestoreError
import com.example.data.firestore.observeSnapshotsOnBackground
import com.example.data.firestore.shareWhileSubscribedResult
import com.example.data.firestore.unwrapResultFlow
import com.example.data.media.ChatMediaManager
import com.example.data.media.MediaAttachmentKind
import com.example.data.media.MediaUploadProgress
import com.example.data.media.SupabaseStorageRepository
import com.example.data.media.UploadPhase
import com.example.data.model.Chat
import com.example.data.model.MessageType
import com.example.data.model.OutboxMessage
import com.example.data.model.OutboxStatus
import com.example.data.work.OutboxProcessingResult
import com.example.data.work.OutboxRetryClassifier
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

internal class ChatOutboxCoordinator(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val storageRepository: SupabaseStorageRepository,
    private val repoCacheScope: CoroutineScope,
    private val resolveAuthUid: () -> String?,
    private val requireUserId: () -> String,
    private val ensureCacheScopeForUid: (String) -> Unit,
    private val getChatById: suspend (String) -> Chat?,
    private val ensureDirectChatCommittedIfNeeded: suspend (Chat) -> Unit,
    private val checkMessageDeliveredOnServer: suspend (chatId: String, messageId: String) -> Result<Boolean>?,
    private val dispatchOutboxItemHook: suspend (item: OutboxMessage, cachedChat: Chat?, senderName: String) -> Result<Unit>,
    private val sendCommittedMessage: suspend (targetChat: Chat, senderName: String, item: OutboxMessage, msgType: MessageType, mediaBase64: String?, mediaUrl: String?, storagePath: String?, uploadStatus: String?, thumbnailUrl: String?, thumbnailStoragePath: String?, fileSizeBytes: Long?) -> Result<Unit>,
) {
    private val activeUploadJobs = ConcurrentHashMap<String, Job>()
    private val cancelledUploadIds: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val outboxDispatchMutexes = ConcurrentHashMap<String, Mutex>()
    private val sharedPendingOutboxFlows = com.example.data.firestore.BoundedLruCache<String, SharedFlow<Result<List<OutboxMessage>>>>(maxEntries = 8)
    private val _uploadProgressFlow = MutableStateFlow<Map<String, MediaUploadProgress>>(emptyMap())
    val uploadProgressFlow: StateFlow<Map<String, MediaUploadProgress>> = _uploadProgressFlow.asStateFlow()

    fun clearCaches() {
        sharedPendingOutboxFlows.clear()
        outboxDispatchMutexes.clear()
    }

    fun observeChatOutboxMessages(chatId: String, uid: String): Flow<List<OutboxMessage>> = flow {
        val activeUid = auth.currentUser?.uid ?: uid
        val path = "users/$activeUid/outboxMessages"
        emitAll(
            db.collection("users").document(activeUid).collection("outboxMessages")
                .whereEqualTo("chatId", chatId)
                .observeSnapshotsOnBackground(MetadataChanges.INCLUDE) { snapshot ->
                    snapshot.toObjects(
                        OutboxMessage::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                        .filter { it.resolvedStatus() != OutboxStatus.SENT }
                        .sortedBy { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    if (auth.currentUser?.uid == activeUid) {
                        handleFirestoreError(error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observePendingOutboxMessages(uid: String): Flow<List<OutboxMessage>> = flow {
        val activeUid = auth.currentUser?.uid ?: uid
        if (activeUid.isBlank()) {
            emit(emptyList())
            return@flow
        }
        ensureCacheScopeForUid(activeUid)
        val path = "users/$activeUid/outboxMessages"
        val shared = sharedPendingOutboxFlows.getOrPut(activeUid) {
            db.collection("users").document(activeUid).collection("outboxMessages")
                .whereIn("status", listOf(OutboxStatus.QUEUED.name, OutboxStatus.SENDING.name))
                .observeSnapshotsOnBackground { snapshot ->
                    snapshot.toObjects(
                        OutboxMessage::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedBy { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    if (auth.currentUser?.uid == activeUid) {
                        handleFirestoreError(error, OperationType.LIST, path)
                    }
                    throw error
                }
                .shareWhileSubscribedResult(
                    scope = repoCacheScope,
                    onErrorEvict = { sharedPendingOutboxFlows.remove(activeUid) },
                )
        }
        emitAll(shared.unwrapResultFlow())
    }

    private fun buildOutboxFirestorePayload(
        chatId: String,
        chatTitle: String,
        type: MessageType,
        text: String,
        mediaBase64: String? = null,
        mediaUrl: String? = null,
        storagePath: String? = null,
        localFilePath: String? = null,
        thumbnailBase64: String? = null,
        thumbnailUrl: String? = null,
        thumbnailStoragePath: String? = null,
        localThumbnailPath: String? = null,
        width: Long? = null,
        height: Long? = null,
        fileName: String? = null,
        mimeType: String? = null,
        fileSizeBytes: Long? = null,
        durationMs: Long? = null,
        waveform: List<Long>? = null,
        replyToId: String? = null,
        replyPreview: String? = null,
        forwardedFrom: String? = null,
        pollQuestion: String? = null,
        pollOptions: List<String>? = null,
        pollAnonymous: Boolean? = null,
        pollMultiChoice: Boolean? = null,
        important: Boolean = false,
        ephemeral: Boolean = false,
        locationLat: Double? = null,
        locationLng: Double? = null,
        locationLabel: String? = null,
        expiresAtMillis: Long? = null,
        status: OutboxStatus = OutboxStatus.QUEUED,
        retryCount: Long = 0L,
        maxRetries: Long = OutboxMessage.DEFAULT_MAX_RETRIES,
        lastError: String = "",
        nextRetryAtMillis: Long = 0L,
    ): Map<String, Any> {
        val cleanText = text.trim().take(4000)
        val cleanTitle = chatTitle.ifBlank { "محادثة وصال" }.take(80)
        val cleanPollOptions = pollOptions?.map { it.trim().take(80) }?.filter { it.isNotEmpty() }?.take(10)
        val boundedSize = fileSizeBytes?.coerceIn(0L, ChatMediaManager.MAX_CHAT_MEDIA_BYTES)
        val boundedDurationMs = durationMs?.let {
            if (type == MessageType.AUDIO) it.coerceIn(0L, 120_000L) else it.coerceIn(0L, 3_600_000L)
        }
        return mapOf(
            "chatId" to chatId,
            "chatTitle" to cleanTitle,
            "type" to type.name,
            "text" to cleanText,
            "mediaBase64" to mediaBase64?.takeIf { it.isNotBlank() },
            "mediaUrl" to mediaUrl?.takeIf { it.isNotBlank() },
            "storagePath" to storagePath?.takeIf { it.isNotBlank() },
            "localFilePath" to localFilePath?.takeIf { it.isNotBlank() },
            "thumbnailBase64" to thumbnailBase64?.takeIf { it.isNotBlank() },
            "thumbnailUrl" to thumbnailUrl?.takeIf { it.isNotBlank() }?.take(1000),
            "thumbnailStoragePath" to thumbnailStoragePath?.takeIf { it.isNotBlank() }?.take(300),
            "localThumbnailPath" to localThumbnailPath?.takeIf { it.isNotBlank() }?.take(500),
            "width" to width?.coerceIn(0L, 20_000L),
            "height" to height?.coerceIn(0L, 20_000L),
            "fileName" to fileName?.take(160),
            "mimeType" to mimeType?.take(100),
            "fileSizeBytes" to boundedSize,
            "durationMs" to boundedDurationMs,
            "waveform" to waveform?.take(64),
            "replyToId" to replyToId?.take(128),
            "replyPreview" to replyPreview?.take(160),
            "forwardedFrom" to forwardedFrom?.take(60),
            "pollQuestion" to pollQuestion?.trim()?.take(240),
            "pollOptions" to cleanPollOptions,
            "pollAnonymous" to pollAnonymous,
            "pollMultiChoice" to pollMultiChoice,
            "important" to important,
            "ephemeral" to ephemeral,
            "locationLat" to locationLat?.coerceIn(-90.0, 90.0),
            "locationLng" to locationLng?.coerceIn(-180.0, 180.0),
            "locationLabel" to locationLabel?.trim()?.take(160),
            "expiresAtMillis" to expiresAtMillis?.coerceAtLeast(0L),
            "status" to status.name,
            "retryCount" to retryCount.coerceIn(0L, 50L),
            "maxRetries" to maxRetries.coerceIn(1L, 50L),
            "lastError" to lastError.take(300),
            "nextRetryAtMillis" to nextRetryAtMillis.coerceAtLeast(0L),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
        ).entries.mapNotNull { (key, value) -> value?.let { key to it } }.toMap()
    }

    suspend fun enqueueOutboxMessage(
        chatId: String,
        chatTitle: String,
        type: MessageType,
        text: String,
        mediaBase64: String? = null,
        mediaUrl: String? = null,
        storagePath: String? = null,
        localFilePath: String? = null,
        thumbnailBase64: String? = null,
        thumbnailUrl: String? = null,
        thumbnailStoragePath: String? = null,
        localThumbnailPath: String? = null,
        width: Long? = null,
        height: Long? = null,
        fileName: String? = null,
        mimeType: String? = null,
        fileSizeBytes: Long? = null,
        durationMs: Long? = null,
        waveform: List<Long>? = null,
        replyToId: String? = null,
        replyPreview: String? = null,
        forwardedFrom: String? = null,
        pollQuestion: String? = null,
        pollOptions: List<String>? = null,
        pollAnonymous: Boolean? = null,
        pollMultiChoice: Boolean? = null,
        important: Boolean = false,
        ephemeral: Boolean = false,
        locationLat: Double? = null,
        locationLng: Double? = null,
        locationLabel: String? = null,
        expiresAtMillis: Long? = null,
        outboxIdOverride: String? = null,
    ): Result<OutboxMessage> {
        val cleanText = text.trim().take(4000)
        if (type == MessageType.TEXT && cleanText.isEmpty()) {
            return Result.failure(IllegalArgumentException("الرسالة فارغة"))
        }
        if (type == MessageType.LOCATION && (locationLat == null || locationLng == null)) {
            return Result.failure(IllegalArgumentException("تعذر تحديد إحداثيات الموقع"))
        }
        if (type == MessageType.AUDIO && !mediaBase64.isNullOrBlank()) {
            return Result.failure(IllegalArgumentException("يُمنع حفظ البصمة الصوتية داخل Firestore؛ يجب رفعها إلى التخزين السحابي"))
        }
        if (type == MessageType.AUDIO && localFilePath.isNullOrBlank() && mediaUrl.isNullOrBlank()) {
            return Result.failure(IllegalArgumentException("ملف الرسالة الصوتية غير متاح؛ يرجى إعادة التسجيل"))
        }
        if (mediaBase64 != null && mediaBase64.length > 600_000) {
            return Result.failure(IllegalArgumentException("حجم المرفق يتجاوز الحد المسموح"))
        }
        if (fileSizeBytes != null && fileSizeBytes > ChatMediaManager.MAX_CHAT_MEDIA_BYTES) {
            return Result.failure(
                IllegalArgumentException(
                    "حجم الملف (${ChatMediaManager.formatReadableSize(fileSizeBytes)}) يتجاوز الحد الأقصى المسموح به وهو 30 MB"
                )
            )
        }
        if (chatId.isBlank()) {
            return Result.failure(IllegalArgumentException("معرف المحادثة غير صالح"))
        }

        return try {
            val uid = requireUserId()
            val outboxId = outboxIdOverride?.takeIf { it.isNotBlank() }
                ?: "out_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            val docRef = db.collection("users").document(uid).collection("outboxMessages").document(outboxId)
            val cleanTitle = chatTitle.ifBlank { "محادثة وصال" }.take(80)
            val cleanPollOptions = pollOptions?.map { it.trim().take(80) }?.filter { it.isNotEmpty() }?.take(10)
            val boundedSize = fileSizeBytes?.coerceIn(0L, ChatMediaManager.MAX_CHAT_MEDIA_BYTES)
            val boundedDurationMs = durationMs?.let {
                if (type == MessageType.AUDIO) it.coerceIn(0L, 120_000L) else it.coerceIn(0L, 3_600_000L)
            }
            val payload = buildOutboxFirestorePayload(
                chatId = chatId,
                chatTitle = cleanTitle,
                type = type,
                text = cleanText,
                mediaBase64 = mediaBase64,
                mediaUrl = mediaUrl,
                storagePath = storagePath,
                localFilePath = localFilePath,
                thumbnailBase64 = thumbnailBase64,
                thumbnailUrl = thumbnailUrl,
                thumbnailStoragePath = thumbnailStoragePath,
                localThumbnailPath = localThumbnailPath,
                width = width,
                height = height,
                fileName = fileName,
                mimeType = mimeType,
                fileSizeBytes = boundedSize,
                durationMs = boundedDurationMs,
                waveform = waveform,
                replyToId = replyToId,
                replyPreview = replyPreview,
                forwardedFrom = forwardedFrom,
                pollQuestion = pollQuestion,
                pollOptions = cleanPollOptions,
                pollAnonymous = pollAnonymous,
                pollMultiChoice = pollMultiChoice,
                important = important,
                ephemeral = ephemeral,
                locationLat = locationLat,
                locationLng = locationLng,
                locationLabel = locationLabel,
                expiresAtMillis = expiresAtMillis,
            )

            val hasMediaFiles = !localFilePath.isNullOrBlank() || !localThumbnailPath.isNullOrBlank()
            withTimeoutOrNull(if (hasMediaFiles) 1_500L else 400L) {
                docRef.set(payload).await()
            }

            Result.success(
                OutboxMessage(
                    id = outboxId,
                    chatId = chatId,
                    chatTitle = cleanTitle,
                    type = type.name,
                    text = cleanText,
                    mediaBase64 = mediaBase64?.takeIf { it.isNotBlank() },
                    mediaUrl = mediaUrl?.takeIf { it.isNotBlank() },
                    storagePath = storagePath?.takeIf { it.isNotBlank() },
                    localFilePath = localFilePath?.takeIf { it.isNotBlank() },
                    thumbnailBase64 = thumbnailBase64?.takeIf { it.isNotBlank() },
                    thumbnailUrl = thumbnailUrl?.takeIf { it.isNotBlank() }?.take(1000),
                    thumbnailStoragePath = thumbnailStoragePath?.takeIf { it.isNotBlank() }?.take(300),
                    localThumbnailPath = localThumbnailPath?.takeIf { it.isNotBlank() }?.take(500),
                    width = width?.coerceIn(0L, 20_000L),
                    height = height?.coerceIn(0L, 20_000L),
                    fileName = fileName?.take(160),
                    mimeType = mimeType?.take(100),
                    fileSizeBytes = boundedSize,
                    durationMs = boundedDurationMs,
                    waveform = waveform?.take(64),
                    replyToId = replyToId?.take(128),
                    replyPreview = replyPreview?.take(160),
                    forwardedFrom = forwardedFrom?.take(60),
                    pollQuestion = pollQuestion?.trim()?.take(240),
                    pollOptions = cleanPollOptions,
                    pollAnonymous = pollAnonymous,
                    pollMultiChoice = pollMultiChoice,
                    important = important,
                    ephemeral = ephemeral,
                    locationLat = locationLat?.coerceIn(-90.0, 90.0),
                    locationLng = locationLng?.coerceIn(-180.0, 180.0),
                    locationLabel = locationLabel?.trim()?.take(160),
                    expiresAtMillis = expiresAtMillis?.coerceAtLeast(0L),
                    status = OutboxStatus.QUEUED.name,
                    retryCount = 0L,
                    maxRetries = OutboxMessage.DEFAULT_MAX_RETRIES,
                    lastError = "",
                    nextRetryAtMillis = 0L,
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "users/outboxMessages")
            Result.failure(e)
        }
    }

    suspend fun retryOutboxMessageNow(outboxId: String): Result<Unit> {
        cancelledUploadIds.remove(outboxId)
        return try {
            val uid = requireUserId()
            withTimeoutOrNull(800L) {
                db.collection("users").document(uid)
                    .collection("outboxMessages").document(outboxId)
                    .update(
                        mapOf(
                            "status" to OutboxStatus.QUEUED.name,
                            "retryCount" to 0L,
                            "lastError" to "",
                            "nextRetryAtMillis" to 0L,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                    )
                    .await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/outboxMessages/$outboxId")
            Result.failure(e)
        }
    }

    suspend fun cancelActiveUpload(item: OutboxMessage): Result<Unit> {
        cancelledUploadIds.add(item.id)
        storageRepository.cancelTransfer(item.id)
        val activeJob = activeUploadJobs.remove(item.id)
        activeJob?.cancel()
        withTimeoutOrNull(1_500L) { activeJob?.join() }
        _uploadProgressFlow.update { it - item.id }
        ChatMediaManager.cleanupStagedFiles(item.localFilePath, item.localThumbnailPath)
        withContext(NonCancellable) {
            if (!item.storagePath.isNullOrBlank()) {
                runCatching { storageRepository.deleteObject(item.storagePath) }
            }
            if (!item.thumbnailStoragePath.isNullOrBlank()) {
                runCatching { storageRepository.deleteObject(item.thumbnailStoragePath) }
            }
        }
        return deleteOutboxMessage(item.id)
    }

    suspend fun deleteOutboxMessage(outboxId: String): Result<Unit> {
        cancelledUploadIds.add(outboxId)
        storageRepository.cancelTransfer(outboxId)
        activeUploadJobs.remove(outboxId)?.cancel()
        _uploadProgressFlow.update { it - outboxId }
        return try {
            val uid = requireUserId()
            withTimeoutOrNull(800L) {
                db.collection("users").document(uid)
                    .collection("outboxMessages").document(outboxId)
                    .delete()
                    .await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "users/outboxMessages/$outboxId")
            Result.failure(e)
        }
    }

    suspend fun dispatchSingleOutboxItem(
        item: OutboxMessage,
        cachedChat: Chat?,
        senderName: String,
    ): Result<Unit> {
        if (item.id in cancelledUploadIds) {
            return Result.failure(CancellationException("تم إلغاء الإرسال من قبل المستخدم"))
        }
        val uid = resolveAuthUid()
            ?: return Result.failure(IllegalStateException("يجب تسجيل الدخول بحساب Google أولاً."))
        val itemMutex = outboxDispatchMutexes.computeIfAbsent(item.id) { Mutex() }
        return try {
            itemMutex.withLock {
                dispatchSingleOutboxItemLocked(item, cachedChat, senderName, uid)
            }
        } finally {
            if (!itemMutex.isLocked) {
                outboxDispatchMutexes.remove(item.id, itemMutex)
            }
        }
    }

    private suspend fun dispatchSingleOutboxItemLocked(
        item: OutboxMessage,
        cachedChat: Chat?,
        senderName: String,
        uid: String,
    ): Result<Unit> {
        if (item.id in cancelledUploadIds) {
            return Result.failure(CancellationException("تم إلغاء الإرسال من قبل المستخدم"))
        }
        val outboxRef = db.collection("users").document(uid).collection("outboxMessages").document(item.id)

        val targetChat = cachedChat ?: try {
            val snap = db.collection("chats").document(item.chatId).get().await()
            if (!snap.exists()) {
                val err = IllegalStateException("المحادثة غير موجودة")
                markOutboxFailed(outboxRef, item.retryCount + 1, OutboxRetryClassifier.formatArabicFailureReason(err))
                return Result.failure(err)
            }
            snap.toObject(Chat::class.java)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            recordRetryAttempt(outboxRef, item, e)
            return Result.failure(e)
        } ?: return Result.failure(IllegalStateException("تعذر قراءة بيانات المحادثة"))

        val serverCheckResult = checkMessageDeliveredOnServer(targetChat.id, item.id)
        val alreadyDelivered = serverCheckResult?.getOrNull() == true
        if (alreadyDelivered) {
            ChatMediaManager.cleanupStagedFiles(item.localFilePath, item.localThumbnailPath)
            _uploadProgressFlow.update { it - item.id }
            withTimeoutOrNull(800L) { runCatching { outboxRef.delete().await() } }
            return Result.success(Unit)
        }
        val serverCheckError = serverCheckResult?.exceptionOrNull()
        if (serverCheckError != null && !OutboxRetryClassifier.isRetryableFailure(serverCheckError)) {
            recordRetryAttempt(outboxRef, item, serverCheckError)
            return Result.failure(serverCheckError)
        }

        ensureDirectChatCommittedIfNeeded(targetChat)
        val localPath = item.localFilePath?.takeIf { it.isNotBlank() }
        val localThumbPath = item.localThumbnailPath?.takeIf { it.isNotBlank() }
        if (!localPath.isNullOrBlank() || !localThumbPath.isNullOrBlank()) {
            var outboxVisibleOnServer = withTimeoutOrNull(2_000L) {
                runCatching { outboxRef.get(Source.SERVER).await().exists() }.getOrDefault(false)
            } ?: false
            if (!outboxVisibleOnServer) {
                val outboxCreatePayload = buildOutboxFirestorePayload(
                    chatId = item.chatId,
                    chatTitle = item.chatTitle,
                    type = item.resolvedType(),
                    text = item.text,
                    mediaBase64 = item.mediaBase64,
                    mediaUrl = item.mediaUrl,
                    storagePath = item.storagePath,
                    localFilePath = item.localFilePath,
                    thumbnailBase64 = item.thumbnailBase64,
                    thumbnailUrl = item.thumbnailUrl,
                    thumbnailStoragePath = item.thumbnailStoragePath,
                    localThumbnailPath = item.localThumbnailPath,
                    width = item.width,
                    height = item.height,
                    fileName = item.fileName,
                    mimeType = item.mimeType,
                    fileSizeBytes = item.fileSizeBytes,
                    durationMs = item.durationMs,
                    waveform = item.waveform,
                    replyToId = item.replyToId,
                    replyPreview = item.replyPreview,
                    forwardedFrom = item.forwardedFrom,
                    pollQuestion = item.pollQuestion,
                    pollOptions = item.pollOptions,
                    pollAnonymous = item.pollAnonymous,
                    pollMultiChoice = item.pollMultiChoice,
                    important = item.important,
                    ephemeral = item.ephemeral,
                    locationLat = item.locationLat,
                    locationLng = item.locationLng,
                    locationLabel = item.locationLabel,
                    expiresAtMillis = item.expiresAtMillis,
                    status = item.resolvedStatus(),
                    retryCount = item.retryCount,
                    maxRetries = item.maxRetries,
                    lastError = item.lastError,
                    nextRetryAtMillis = item.nextRetryAtMillis,
                )
                withTimeoutOrNull(3_000L) {
                    runCatching { outboxRef.set(outboxCreatePayload).await() }
                }
                outboxVisibleOnServer = withTimeoutOrNull(2_000L) {
                    runCatching { outboxRef.get(Source.SERVER).await().exists() }.getOrDefault(false)
                } ?: false
            }
            if (!outboxVisibleOnServer) {
                Log.w("ChatRepository", "Outbox item ${item.id} not yet confirmed on server before media-gate handshake")
            }
        }

        var resolvedMediaBase64 = item.mediaBase64?.takeIf { it.isNotBlank() }
        var resolvedMediaUrl = item.mediaUrl?.takeIf { it.isNotBlank() }
        var resolvedStoragePath = item.storagePath?.takeIf { it.isNotBlank() }
        var resolvedThumbUrl = item.thumbnailUrl?.takeIf { it.isNotBlank() }
        var resolvedThumbStoragePath = item.thumbnailStoragePath?.takeIf { it.isNotBlank() }
        var resolvedUploadStatus = if (resolvedMediaUrl != null) "UPLOADED" else null
        var authoritativeFileSize = item.fileSizeBytes
        val msgType = item.resolvedType()

        if (msgType == MessageType.AUDIO && resolvedMediaUrl == null) {
            if (localPath == null) {
                val missingErr = IllegalStateException("ملف الصوت المؤقت غير موجود، يرجى إعادة التسجيل")
                markOutboxFailed(outboxRef, item.retryCount + 1, missingErr.message ?: "تعذر رفع الصوت")
                return Result.failure(missingErr)
            }
            val localFile = File(localPath)
            if (!localFile.exists() || localFile.length() <= 0L) {
                val missingErr = IllegalStateException("ملف الصوت المؤقت غير موجود، يرجى إعادة التسجيل")
                markOutboxFailed(outboxRef, item.retryCount + 1, missingErr.message ?: "تعذر رفع الصوت")
                return Result.failure(missingErr)
            }
            val actualBytes = localFile.length()
            authoritativeFileSize = actualBytes
            if (actualBytes > 10L * 1024L * 1024L) {
                val sizeErr = IllegalArgumentException("حجم الرسالة الصوتية يتجاوز الحد الأقصى المسموح به (10 MB)")
                markOutboxFailed(outboxRef, item.retryCount + 1, sizeErr.message ?: "تجاوز حد الحجم")
                return Result.failure(sizeErr)
            }
            if ((item.durationMs ?: 0L) > 120_000L) {
                val durationErr = IllegalArgumentException("الحد الأقصى لمدة الرسالة الصوتية دقيقتان (02:00)")
                markOutboxFailed(outboxRef, item.retryCount + 1, durationErr.message ?: "تجاوز المدة القصوى")
                return Result.failure(durationErr)
            }
            try {
                val path = resolvedStoragePath ?: "voice_messages/${targetChat.id}/${item.id}.m4a"
                val mime = item.mimeType?.takeIf { it.isNotBlank() } ?: "audio/mp4"
                _uploadProgressFlow.update {
                    it + (item.id to MediaUploadProgress.handshake(item.id, actualBytes, "جارٍ تجهيز رفع البصمة الصوتية…"))
                }
                activeUploadJobs[item.id] = kotlin.coroutines.coroutineContext.job
                val uploadResult = try {
                    storageRepository.uploadFile(
                        storagePath = path,
                        file = localFile,
                        contentType = mime,
                        durationMs = item.durationMs?.takeIf { it > 0L },
                        operationId = item.id,
                        chatId = targetChat.id,
                        messageId = item.id,
                        onPhaseChange = { phase ->
                            when (phase) {
                                UploadPhase.HANDSHAKE -> _uploadProgressFlow.update {
                                    it + (item.id to MediaUploadProgress.handshake(item.id, actualBytes, "جارٍ تجهيز رفع البصمة الصوتية…"))
                                }
                                UploadPhase.FINALIZING -> _uploadProgressFlow.update {
                                    it + (item.id to MediaUploadProgress.finalizing(item.id, actualBytes, "جارٍ تأكيد إرسال الصوت…"))
                                }
                                else -> Unit
                            }
                        },
                        onProgress = { uploaded, total ->
                            val safeTotal = total.takeIf { it > 0L } ?: actualBytes
                            _uploadProgressFlow.update {
                                it + (item.id to MediaUploadProgress.uploading(item.id, uploaded, safeTotal, "جارٍ رفع البصمة الصوتية…"))
                            }
                        },
                    ).getOrThrow()
                } finally {
                    activeUploadJobs.remove(item.id)
                }
                if (item.id in cancelledUploadIds) {
                    withContext(NonCancellable) {
                        runCatching { storageRepository.deleteObject(uploadResult.storagePath) }
                    }
                    throw CancellationException("تم إلغاء رفع البصمة الصوتية")
                }
                resolvedMediaUrl = uploadResult.mediaUrl
                resolvedStoragePath = uploadResult.storagePath
                resolvedMediaBase64 = null
                resolvedUploadStatus = "UPLOADED"
                withTimeoutOrNull(800L) {
                    runCatching {
                        outboxRef.update(
                            mapOf(
                                "mediaUrl" to resolvedMediaUrl,
                                "storagePath" to resolvedStoragePath,
                                "fileSizeBytes" to authoritativeFileSize,
                                "updatedAt" to FieldValue.serverTimestamp(),
                            )
                        ).await()
                    }
                }
            } catch (e: CancellationException) {
                _uploadProgressFlow.update { it - item.id }
                if (item.id !in cancelledUploadIds) {
                    withContext(NonCancellable) {
                        resetOutboxToQueuedAfterCancel(outboxRef)
                    }
                }
                throw e
            } catch (e: Exception) {
                _uploadProgressFlow.update { it - item.id }
                recordRetryAttempt(outboxRef, item, e)
                return Result.failure(e)
            }
        } else if (msgType == MessageType.FILE && resolvedMediaUrl == null && resolvedMediaBase64 == null && localPath != null) {
            val localFile = File(localPath)
            if (!localFile.exists() || localFile.length() <= 0L) {
                val missingErr = IllegalStateException("المستند غير متاح محلياً، يرجى إعادة الاختيار")
                markOutboxFailed(outboxRef, item.retryCount + 1, missingErr.message ?: "المستند غير موجود")
                return Result.failure(missingErr)
            }
            val actualBytes = localFile.length()
            authoritativeFileSize = actualBytes
            if (actualBytes > ChatMediaManager.MAX_CHAT_MEDIA_BYTES) {
                val limitErr = IllegalArgumentException(
                    "حجم الملف (${ChatMediaManager.formatReadableSize(actualBytes)}) يتجاوز الحد الأقصى المسموح به وهو 30 MB"
                )
                markOutboxFailed(outboxRef, item.retryCount + 1, limitErr.message ?: "تجاوز الحد الأقصى 30 MB")
                return Result.failure(limitErr)
            }
            val safeName = ChatMediaManager.sanitizeStorageFileName(item.fileName, item.id, "bin")
            val docPath = resolvedStoragePath ?: "chats/${targetChat.id}/$uid/${item.id}_$safeName"
            val resolvedMime = item.mimeType?.takeIf { it.isNotBlank() } ?: "application/octet-stream"
            try {
                _uploadProgressFlow.update {
                    it + (item.id to MediaUploadProgress.handshake(item.id, actualBytes, "جارٍ تجهيز رفع المستند…"))
                }
                activeUploadJobs[item.id] = kotlin.coroutines.coroutineContext.job
                val uploadResult = try {
                    storageRepository.uploadFile(
                        storagePath = docPath,
                        file = localFile,
                        contentType = resolvedMime,
                        operationId = item.id,
                        chatId = targetChat.id,
                        messageId = item.id,
                        onPhaseChange = { phase ->
                            when (phase) {
                                UploadPhase.HANDSHAKE -> _uploadProgressFlow.update {
                                    it + (item.id to MediaUploadProgress.handshake(item.id, actualBytes, "جارٍ تجهيز رفع المستند…"))
                                }
                                UploadPhase.FINALIZING -> _uploadProgressFlow.update {
                                    it + (item.id to MediaUploadProgress.finalizing(item.id, actualBytes))
                                }
                                else -> Unit
                            }
                        },
                        onProgress = { uploaded, total ->
                            val safeTotal = total.takeIf { it > 0L } ?: actualBytes
                            _uploadProgressFlow.update {
                                it + (item.id to MediaUploadProgress.uploading(item.id, uploaded, safeTotal, "جارٍ رفع المستند…"))
                            }
                        },
                    ).getOrThrow()
                } finally {
                    activeUploadJobs.remove(item.id)
                }
                if (item.id in cancelledUploadIds) {
                    withContext(NonCancellable) {
                        runCatching { storageRepository.deleteObject(uploadResult.storagePath) }
                    }
                    throw CancellationException("تم إلغاء رفع الملف")
                }
                resolvedMediaUrl = uploadResult.mediaUrl
                resolvedStoragePath = uploadResult.storagePath
                resolvedUploadStatus = "UPLOADED"
                withTimeoutOrNull(800L) {
                    runCatching {
                        outboxRef.update(
                            mapOf(
                                "mediaUrl" to resolvedMediaUrl,
                                "storagePath" to resolvedStoragePath,
                                "fileSizeBytes" to authoritativeFileSize,
                                "updatedAt" to FieldValue.serverTimestamp(),
                            )
                        ).await()
                    }
                }
            } catch (e: CancellationException) {
                _uploadProgressFlow.update { it - item.id }
                if (item.id !in cancelledUploadIds) {
                    withContext(NonCancellable) {
                        resetOutboxToQueuedAfterCancel(outboxRef)
                    }
                }
                throw e
            } catch (e: Exception) {
                _uploadProgressFlow.update { it - item.id }
                recordRetryAttempt(outboxRef, item, e)
                return Result.failure(e)
            }
        } else if ((msgType == MessageType.IMAGE || msgType == MessageType.VIDEO) && resolvedMediaUrl == null && resolvedMediaBase64 == null && localPath != null) {
            val localFile = File(localPath)
            if (!localFile.exists() || localFile.length() <= 0L) {
                val missingErr = IllegalStateException("ملف الوسائط غير متاح محلياً، يرجى إعادة الاختيار")
                markOutboxFailed(outboxRef, item.retryCount + 1, missingErr.message ?: "ملف الوسائط غير موجود")
                return Result.failure(missingErr)
            }
            val actualBytes = localFile.length()
            authoritativeFileSize = actualBytes
            if (actualBytes > ChatMediaManager.MAX_CHAT_MEDIA_BYTES) {
                val limitErr = IllegalArgumentException(
                    "حجم الملف (${ChatMediaManager.formatReadableSize(actualBytes)}) يتجاوز الحد الأقصى المسموح به وهو 30 MB"
                )
                markOutboxFailed(outboxRef, item.retryCount + 1, limitErr.message ?: "تجاوز الحد الأقصى 30 MB")
                return Result.failure(limitErr)
            }

            val ext = ChatMediaManager.extensionForMime(
                item.mimeType,
                if (msgType == MessageType.VIDEO) MediaAttachmentKind.VIDEO else MediaAttachmentKind.IMAGE,
            )
            val safeFileName = ChatMediaManager.sanitizeStorageFileName(item.fileName, item.id, ext)
            val baseName = safeFileName.substringBeforeLast('.').ifBlank { item.id }
            val mediaPath = resolvedStoragePath ?: "chat_media/${targetChat.id}/${item.id}/$safeFileName"
            val thumbPath = resolvedThumbStoragePath ?: "chat_media/${targetChat.id}/${item.id}/thumb_${baseName}.jpg"

            try {
                if (resolvedThumbUrl == null && localThumbPath != null) {
                    val thumbFile = File(localThumbPath)
                    if (thumbFile.exists() && thumbFile.length() in 1L..ChatMediaManager.MAX_CHAT_MEDIA_BYTES) {
                        _uploadProgressFlow.update {
                            it + (item.id to MediaUploadProgress.handshake(item.id, actualBytes, "جارٍ تجهيز المعاينة…"))
                        }
                        activeUploadJobs[item.id] = kotlin.coroutines.coroutineContext.job
                        val thumbUpload = try {
                            storageRepository.uploadFile(
                                storagePath = thumbPath,
                                file = thumbFile,
                                contentType = "image/jpeg",
                                operationId = item.id,
                                chatId = targetChat.id,
                                messageId = item.id,
                            ).getOrThrow()
                        } finally {
                            activeUploadJobs.remove(item.id)
                        }
                        if (item.id in cancelledUploadIds) {
                            withContext(NonCancellable) {
                                runCatching { storageRepository.deleteObject(thumbUpload.storagePath) }
                            }
                            throw CancellationException("تم إلغاء رفع المرفق")
                        }
                        resolvedThumbUrl = thumbUpload.mediaUrl
                        resolvedThumbStoragePath = thumbUpload.storagePath
                        withTimeoutOrNull(800L) {
                            runCatching {
                                outboxRef.update(
                                    mapOf(
                                        "thumbnailUrl" to resolvedThumbUrl,
                                        "thumbnailStoragePath" to resolvedThumbStoragePath,
                                        "updatedAt" to FieldValue.serverTimestamp(),
                                    )
                                ).await()
                            }
                        }
                    }
                }

                if (item.id in cancelledUploadIds) {
                    throw CancellationException("تم إلغاء رفع المرفق")
                }

                val resolvedMime = item.mimeType?.takeIf { it.isNotBlank() }
                    ?: if (msgType == MessageType.VIDEO) "video/mp4" else "image/jpeg"

                _uploadProgressFlow.update {
                    it + (item.id to MediaUploadProgress.handshake(item.id, actualBytes, "جارٍ بدء رفع الوسائط…"))
                }
                activeUploadJobs[item.id] = kotlin.coroutines.coroutineContext.job
                val mediaUpload = try {
                    storageRepository.uploadFile(
                        storagePath = mediaPath,
                        file = localFile,
                        contentType = resolvedMime,
                        operationId = item.id,
                        chatId = targetChat.id,
                        messageId = item.id,
                        onPhaseChange = { phase ->
                            when (phase) {
                                UploadPhase.HANDSHAKE -> _uploadProgressFlow.update {
                                    it + (item.id to MediaUploadProgress.handshake(item.id, actualBytes, "جارٍ تجهيز رابط الرفع…"))
                                }
                                UploadPhase.FINALIZING -> _uploadProgressFlow.update {
                                    it + (item.id to MediaUploadProgress.finalizing(item.id, actualBytes))
                                }
                                else -> Unit
                            }
                        },
                        onProgress = { uploaded, total ->
                            val safeTotal = total.takeIf { it > 0L } ?: actualBytes
                            _uploadProgressFlow.update {
                                it + (item.id to MediaUploadProgress.uploading(item.id, uploaded, safeTotal, "جارٍ رفع الوسائط…"))
                            }
                        },
                    ).getOrThrow()
                } finally {
                    activeUploadJobs.remove(item.id)
                }

                if (item.id in cancelledUploadIds) {
                    withContext(NonCancellable) {
                        runCatching { storageRepository.deleteObject(mediaUpload.storagePath) }
                        if (!resolvedThumbStoragePath.isNullOrBlank()) {
                            runCatching { storageRepository.deleteObject(resolvedThumbStoragePath) }
                        }
                    }
                    throw CancellationException("تم إلغاء رفع المرفق")
                }

                if (mediaUpload.fileSizeBytes <= 0L || mediaUpload.mediaUrl.isBlank()) {
                    throw IllegalStateException("تعذر التحقق من اكتمال رفع الملف إلى التخزين السحابي")
                }

                _uploadProgressFlow.update {
                    it + (item.id to MediaUploadProgress.finalizing(item.id, actualBytes))
                }
                resolvedMediaUrl = mediaUpload.mediaUrl
                resolvedStoragePath = mediaUpload.storagePath
                resolvedUploadStatus = "UPLOADED"

                withTimeoutOrNull(800L) {
                    runCatching {
                        outboxRef.update(
                            mapOf(
                                "mediaUrl" to resolvedMediaUrl,
                                "storagePath" to resolvedStoragePath,
                                "thumbnailUrl" to (resolvedThumbUrl ?: ""),
                                "thumbnailStoragePath" to (resolvedThumbStoragePath ?: ""),
                                "fileSizeBytes" to authoritativeFileSize,
                                "updatedAt" to FieldValue.serverTimestamp(),
                            )
                        ).await()
                    }
                }
            } catch (e: CancellationException) {
                _uploadProgressFlow.update { it - item.id }
                if (item.id !in cancelledUploadIds) {
                    withContext(NonCancellable) {
                        resetOutboxToQueuedAfterCancel(outboxRef)
                    }
                }
                throw e
            } catch (e: Exception) {
                _uploadProgressFlow.update { it - item.id }
                recordRetryAttempt(outboxRef, item, e)
                return Result.failure(e)
            }
        }

        val sendResult = try {
            sendCommittedMessage(
                targetChat,
                senderName,
                item,
                msgType,
                if (msgType == MessageType.AUDIO) null else resolvedMediaBase64,
                resolvedMediaUrl,
                resolvedStoragePath,
                resolvedUploadStatus,
                resolvedThumbUrl,
                resolvedThumbStoragePath,
                authoritativeFileSize,
            )
        } catch (e: CancellationException) {
            _uploadProgressFlow.update { it - item.id }
            if (item.id !in cancelledUploadIds) {
                withContext(NonCancellable) {
                    resetOutboxToQueuedAfterCancel(outboxRef)
                }
            }
            throw e
        }

        return sendResult.fold(
            onSuccess = {
                _uploadProgressFlow.update { it - item.id }
                if (localPath != null) {
                    val f = File(localPath)
                    if ((msgType == MessageType.IMAGE || msgType == MessageType.VIDEO) && f.exists()) {
                        val ext = ChatMediaManager.extensionForMime(
                            item.mimeType,
                            if (msgType == MessageType.VIDEO) MediaAttachmentKind.VIDEO else MediaAttachmentKind.IMAGE,
                        )
                        val parentCacheRoot = ChatMediaManager.resolveStagedCacheRoot(f, setOf("staged_media"))
                        if (parentCacheRoot != null) {
                            runCatching {
                                val cacheDir = File(parentCacheRoot, "media_cache").apply { mkdirs() }
                                val dest = File(cacheDir, "msg_${item.id}.$ext")
                                f.copyTo(dest, overwrite = true)
                            }
                        }
                    } else if (msgType == MessageType.AUDIO && f.exists()) {
                        val parentCacheRoot = ChatMediaManager.resolveStagedCacheRoot(f, setOf("voice_recordings", "staged_media"))
                        if (parentCacheRoot != null) {
                            runCatching {
                                val cacheDir = File(parentCacheRoot, "voice_cache").apply { mkdirs() }
                                val safeKey = item.id.replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
                                val dest = File(cacheDir, "$safeKey.m4a")
                                f.copyTo(dest, overwrite = true)
                            }
                        }
                    }
                }
                ChatMediaManager.cleanupStagedFiles(localPath, localThumbPath)
                withTimeoutOrNull(800L) { runCatching { outboxRef.delete().await() } }
                Result.success(Unit)
            },
            onFailure = { err ->
                _uploadProgressFlow.update { it - item.id }
                recordRetryAttempt(outboxRef, item, err)
                Result.failure(err)
            },
        )
    }

    private suspend fun resetOutboxToQueuedAfterCancel(outboxRef: DocumentReference) {
        withTimeoutOrNull(800L) {
            runCatching {
                outboxRef.update(
                    mapOf(
                        "status" to OutboxStatus.QUEUED.name,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
        }
    }

    suspend fun processPendingOutbox(
        senderName: String,
        targetOutboxId: String? = null,
    ): OutboxProcessingResult {
        val uid = auth.currentUser?.uid ?: return OutboxProcessingResult()
        val now = System.currentTimeMillis()
        val snap = FirestoreProvider.getQueryWithCacheFallback(
            db.collection("users").document(uid)
                .collection("outboxMessages")
                .whereIn("status", listOf(OutboxStatus.QUEUED.name, OutboxStatus.SENDING.name)),
            timeoutMs = 2_000L,
        ) ?: return OutboxProcessingResult()
        val pendingItems = snap
            .toObjects(OutboxMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            .sortedBy { it.createdAt ?: Timestamp(0, 0) }

        if (pendingItems.isEmpty()) return OutboxProcessingResult()

        val prioritized = if (!targetOutboxId.isNullOrBlank()) {
            val target = pendingItems.filter { it.id == targetOutboxId }
            val rest = pendingItems.filterNot { it.id == targetOutboxId }
            target + rest
        } else {
            pendingItems
        }

        val chatCache = mutableMapOf<String, Chat>()
        var delivered = 0
        var rescheduled = 0
        var failed = 0
        var immediateRetry = false
        var earliestNext: Long? = null

        for (item in prioritized) {
            if (!item.hasRemainingRetries()) {
                val outboxRef = db.collection("users").document(uid).collection("outboxMessages").document(item.id)
                markOutboxFailed(outboxRef, item.retryCount, item.lastError.ifBlank { "تم استنفاد محاولات إعادة الإرسال" })
                failed++
                continue
            }

            if (item.nextRetryAtMillis > now && item.id != targetOutboxId) {
                rescheduled++
                earliestNext = listOfNotNull(earliestNext, item.nextRetryAtMillis).minOrNull()
                continue
            }

            val outboxRef = db.collection("users").document(uid).collection("outboxMessages").document(item.id)
            withTimeoutOrNull(600L) {
                runCatching {
                    outboxRef.update(
                        mapOf(
                            "status" to OutboxStatus.SENDING.name,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                    ).await()
                }
            }

            val cachedChat = chatCache[item.chatId] ?: getChatById(item.chatId)?.also { chatCache[it.id] = it }
            val result = dispatchOutboxItemHook(item, cachedChat, senderName)
            if (result.isSuccess) {
                delivered++
            } else {
                val err = result.exceptionOrNull() ?: IllegalStateException("خطأ غير معروف")
                val nextCount = item.retryCount + 1
                if (!OutboxRetryClassifier.isRetryableFailure(err) || nextCount >= item.maxRetries) {
                    failed++
                } else {
                    rescheduled++
                    val backoffMs = OutboxMessage.computeBackoffDelayMillis(item.retryCount.toInt())
                    val nextAt = System.currentTimeMillis() + backoffMs
                    earliestNext = listOfNotNull(earliestNext, nextAt).minOrNull()
                    if (item.retryCount == 0L) {
                        immediateRetry = true
                    }
                }
            }
        }

        return OutboxProcessingResult(
            deliveredCount = delivered,
            rescheduledCount = rescheduled,
            permanentlyFailedCount = failed,
            immediateRetryRecommended = immediateRetry,
            earliestNextRetryAtMillis = earliestNext,
        )
    }

    private suspend fun markOutboxFailed(
        outboxRef: DocumentReference,
        retryCount: Long,
        reason: String,
    ) {
        withTimeoutOrNull(800L) {
            runCatching {
                outboxRef.update(
                    mapOf(
                        "status" to OutboxStatus.FAILED.name,
                        "retryCount" to retryCount.coerceAtMost(50L),
                        "lastError" to reason.take(300),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
        }
    }

    private suspend fun recordRetryAttempt(
        outboxRef: DocumentReference,
        item: OutboxMessage,
        error: Throwable,
    ) {
        val nextCount = item.retryCount + 1
        val reason = OutboxRetryClassifier.formatArabicFailureReason(error).take(300)
        if (!OutboxRetryClassifier.isRetryableFailure(error) || nextCount >= item.maxRetries) {
            markOutboxFailed(outboxRef, nextCount, reason)
            return
        }
        val backoffMs = OutboxMessage.computeBackoffDelayMillis(item.retryCount.toInt())
        val nextRetryAt = System.currentTimeMillis() + backoffMs
        withTimeoutOrNull(800L) {
            runCatching {
                outboxRef.update(
                    mapOf(
                        "status" to OutboxStatus.QUEUED.name,
                        "retryCount" to nextCount.coerceAtMost(50L),
                        "lastError" to reason,
                        "nextRetryAtMillis" to nextRetryAt,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
        }
    }
}
