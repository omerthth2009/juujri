package com.example.ui.viewmodel.chatroom

import android.content.Context
import android.net.Uri
import com.example.data.media.ChatMediaManager
import com.example.data.media.MediaAttachmentKind
import com.example.data.media.StagedChatMedia
import com.example.data.media.WesalSoundPlayer
import com.example.data.model.Chat
import com.example.data.model.DirectoryUser
import com.example.data.model.Message
import com.example.data.model.MessageType
import com.example.data.model.NotificationTonePreset
import com.example.data.model.OutboxMessage
import com.example.data.model.OutboxStatus
import com.example.data.model.PrivateUser
import com.example.data.model.UiState
import com.example.data.preferences.ThemePreferencesRepository
import com.example.data.repository.ChatRepository
import com.example.data.work.MessageOutboxScheduler
import com.example.data.work.OutboxRetryClassifier
import com.google.firebase.Timestamp
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap

internal class ChatRoomOutboxCoordinator(
    private val scope: CoroutineScope,
    private val chatId: String,
    private val currentUserId: String,
    private val appContext: Context?,
    private val chatRepository: ChatRepository,
    private val themePreferencesRepository: ThemePreferencesRepository?,
    private val isOnline: StateFlow<Boolean>,
    private val chatState: StateFlow<UiState<Chat?>>,
    private val currentUserProfile: StateFlow<PrivateUser?>,
    private val chatOutboxMessages: StateFlow<List<OutboxMessage>>,
    private val directoryMapProvider: () -> Map<String, DirectoryUser>,
    private val inAppSoundsEnabled: StateFlow<Boolean>,
    private val notificationTone: StateFlow<NotificationTonePreset>,
    private val resolveActiveChat: suspend () -> Chat?,
    private val buildReplyPreview: (Message) -> String,
    private val clearReplyTarget: () -> Unit,
    private val getReplyTarget: () -> Message?,
    private val clearTypingNow: () -> Unit,
    private val emitEvent: suspend (String) -> Unit,
) {
    private val _isSendingMedia = MutableStateFlow(false)
    val isSendingMedia: StateFlow<Boolean> = _isSendingMedia.asStateFlow()

    private val _isPreparingMedia = MutableStateFlow(false)
    val isPreparingMedia: StateFlow<Boolean> = _isPreparingMedia.asStateFlow()

    private val _stagedAttachments = MutableStateFlow<List<StagedChatMedia>>(emptyList())
    val stagedAttachments: StateFlow<List<StagedChatMedia>> = _stagedAttachments.asStateFlow()

    private val _optimisticMessages = MutableStateFlow<List<Message>>(emptyList())
    val optimisticMessages: StateFlow<List<Message>> = _optimisticMessages.asStateFlow()

    private val queuedOutboxPaths = ConcurrentHashMap.newKeySet<String>()
    private val activeQueuingPaths = ConcurrentHashMap.newKeySet<String>()
    private val inFlightStagedIds = ConcurrentHashMap.newKeySet<String>()

    internal fun protectedStagedPaths(): Set<String> = buildSet {
        addAll(queuedOutboxPaths)
        addAll(activeQueuingPaths)
        chatOutboxMessages.value.forEach { outbox ->
            outbox.localFilePath?.takeIf { it.isNotBlank() }?.let(::add)
            outbox.localThumbnailPath?.takeIf { it.isNotBlank() }?.let(::add)
        }
    }

    private fun markPathsActiveQueuing(stagedPath: String?, thumbPath: String?) {
        stagedPath?.takeIf { it.isNotBlank() }?.let { activeQueuingPaths.add(it) }
        thumbPath?.takeIf { it.isNotBlank() }?.let { activeQueuingPaths.add(it) }
    }

    private fun unmarkPathsActiveQueuing(stagedPath: String?, thumbPath: String?) {
        stagedPath?.takeIf { it.isNotBlank() }?.let { activeQueuingPaths.remove(it) }
        thumbPath?.takeIf { it.isNotBlank() }?.let { activeQueuingPaths.remove(it) }
    }

    private fun markPathsOutboxOwned(stagedPath: String?, thumbPath: String?) {
        stagedPath?.takeIf { it.isNotBlank() }?.let { queuedOutboxPaths.add(it) }
        thumbPath?.takeIf { it.isNotBlank() }?.let { queuedOutboxPaths.add(it) }
    }

    fun setMediaSending(sending: Boolean) {
        _isSendingMedia.value = sending
    }

    fun pruneCommittedOptimisticMessages(committed: List<Message>) {
        if (committed.isEmpty() || _optimisticMessages.value.isEmpty()) return
        val serverCommittedIds = HashSet<String>(committed.size * 2)
        committed.filter { !it.pendingSync }.forEach { msg ->
            if (msg.id.isNotBlank()) serverCommittedIds.add(msg.id)
            msg.messageId?.takeIf { it.isNotBlank() }?.let { serverCommittedIds.add(it) }
        }
        if (serverCommittedIds.isNotEmpty()) {
            _optimisticMessages.update { current ->
                current.filterNot { opt ->
                    opt.id in serverCommittedIds || opt.effectiveMessageId() in serverCommittedIds
                }
            }
        }
    }

    fun addOptimisticMessage(message: Message) {
        _optimisticMessages.update { existing ->
            (existing.filterNot { it.id == message.id } + message)
        }
    }

    fun removeOptimisticMessage(messageId: String) {
        _optimisticMessages.update { existing ->
            existing.filterNot { it.id == messageId }
        }
    }

    private fun markOptimisticMessageFailed(messageId: String, reason: String) {
        _optimisticMessages.update { existing ->
            existing.map { msg ->
                if (msg.id == messageId) {
                    msg.copy(deliveryStatus = "FAILED", sendFailedError = reason)
                } else {
                    msg
                }
            }
        }
    }

    private fun upsertOptimisticFailedMessage(fallbackMessage: Message, reason: String) {
        _optimisticMessages.update { existing ->
            var matched = false
            val updated = existing.map { msg ->
                if (msg.id == fallbackMessage.id) {
                    matched = true
                    msg.copy(deliveryStatus = "FAILED", sendFailedError = reason)
                } else {
                    msg
                }
            }
            if (matched) {
                updated
            } else {
                updated + fallbackMessage.copy(deliveryStatus = "FAILED", sendFailedError = reason)
            }
        }
    }

    suspend fun enqueueAndDispatchOutbox(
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
        ephemeral: Boolean = false,
        locationLat: Double? = null,
        locationLng: Double? = null,
        locationLabel: String? = null,
        clearReplyAndDraftOnQueue: Boolean = false,
        preallocatedId: String? = null,
        onQueued: (Boolean) -> Unit = {},
    ) {
        val senderName = currentUserProfile.value?.displayName ?: "مستخدم وصال"
        val requiresStorageUpload = !localFilePath.isNullOrBlank()
        val clientId = preallocatedId?.takeIf { it.isNotBlank() }
            ?: if (requiresStorageUpload) {
                "out_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            } else {
                "msg_${UUID.randomUUID().toString().replace("-", "").take(20)}"
            }
        val activeChatCached = (chatState.value as? UiState.Success)?.data
        val optimisticMessage = Message(
            id = clientId,
            messageId = clientId,
            chatId = chatId,
            senderId = currentUserId,
            senderName = senderName,
            participantIds = activeChatCached?.participantIds ?: emptyList(),
            type = type.name,
            text = text.trim().take(4000),
            mediaBase64 = mediaBase64?.takeIf { it.isNotBlank() },
            mediaUrl = mediaUrl?.takeIf { it.isNotBlank() },
            storagePath = storagePath?.takeIf { it.isNotBlank() },
            uploadStatus = if (requiresStorageUpload) OutboxStatus.QUEUED.name else null,
            deliveryStatus = "SENDING",
            thumbnailBase64 = thumbnailBase64?.takeIf { it.isNotBlank() },
            thumbnailUrl = thumbnailUrl?.takeIf { it.isNotBlank() },
            thumbnailStoragePath = thumbnailStoragePath?.takeIf { it.isNotBlank() },
            width = width,
            height = height,
            fileName = fileName,
            mimeType = mimeType,
            fileSizeBytes = fileSizeBytes,
            durationMs = durationMs,
            waveform = waveform,
            replyToId = replyToId,
            replyPreview = replyPreview,
            forwardedFrom = forwardedFrom,
            pollQuestion = pollQuestion,
            pollOptions = pollOptions ?: emptyList(),
            pollAnonymous = pollAnonymous ?: false,
            pollMultiChoice = pollMultiChoice ?: false,
            ephemeral = ephemeral,
            locationLat = locationLat,
            locationLng = locationLng,
            locationLabel = locationLabel,
            deliveredTo = listOf(currentUserId).filter { it.isNotBlank() },
            readBy = listOf(currentUserId).filter { it.isNotBlank() },
            createdAt = Timestamp.now(),
            pendingSync = true,
            localFilePath = localFilePath,
            localThumbnailPath = localThumbnailPath,
        )
        addOptimisticMessage(optimisticMessage)
        if (clearReplyAndDraftOnQueue) {
            clearReplyTarget()
            themePreferencesRepository?.clearChatDraft(chatId)
        }

        val chat = resolveActiveChat()
        if (chat != null && !chat.canPost(currentUserId)) {
            removeOptimisticMessage(clientId)
            emitEvent("النشر متاح للمشرفين فقط")
            onQueued(false)
            return
        }
        val expiresAtMillis = if ((chat?.disappearAfterSeconds ?: 0L) > 0L) {
            System.currentTimeMillis() + ((chat?.disappearAfterSeconds ?: 0L) * 1000L).coerceAtLeast(60_000L)
        } else {
            null
        }

        val chatTitle = chat?.displayTitle(currentUserId, directoryMapProvider()) ?: "محادثة وصال"
        val queuedResult = chatRepository.enqueueOutboxMessage(
            chatId = chatId,
            chatTitle = chatTitle,
            type = type,
            text = text,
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
            fileSizeBytes = fileSizeBytes,
            durationMs = durationMs,
            waveform = waveform,
            replyToId = replyToId,
            replyPreview = replyPreview,
            forwardedFrom = forwardedFrom,
            pollQuestion = pollQuestion,
            pollOptions = pollOptions,
            pollAnonymous = pollAnonymous,
            pollMultiChoice = pollMultiChoice,
            ephemeral = ephemeral,
            locationLat = locationLat,
            locationLng = locationLng,
            locationLabel = locationLabel,
            expiresAtMillis = expiresAtMillis,
            outboxIdOverride = clientId,
        )

        val outbox = queuedResult.getOrElse { err ->
            val reason = OutboxRetryClassifier.formatArabicFailureReason(err)
            markOptimisticMessageFailed(clientId, reason)
            emitEvent(reason)
            onQueued(false)
            return
        }

        // Hand off immediately only when offline (WorkManager/outbox snapshot owns the pending item).
        // When online, keep the optimistic entry until dispatch settles so a server-rejected outbox
        // write that disappears from local cache still falls back to a visible FAILED bubble.
        if (!isOnline.value && chatOutboxMessages.value.any { it.id == outbox.id }) {
            removeOptimisticMessage(clientId)
        }

        // Schedule durable WorkManager delivery before attempting fast dispatch so process death never drops the message.
        appContext?.let { ctx -> MessageOutboxScheduler.enqueueFlush(ctx, outbox.id, expectedUid = currentUserId) }
        WesalSoundPlayer.playSendCue(
            enabled = inAppSoundsEnabled.value,
            tone = notificationTone.value,
        )
        onQueued(true)

        if (!isOnline.value) {
            if (requiresStorageUpload) {
                emitEvent("تم حفظ المرفق في قائمة الانتظار وسيُرفع تلقائياً فور عودة الاتصال")
            }
            return
        }

        val dispatchTimeoutMs = if (!localFilePath.isNullOrBlank() &&
            (type == MessageType.IMAGE || type == MessageType.VIDEO || type == MessageType.AUDIO || type == MessageType.FILE)
        ) {
            180_000L
        } else {
            18_000L
        }
        val attempt = withTimeoutOrNull(dispatchTimeoutMs) {
            chatRepository.dispatchSingleOutboxItem(outbox, chat, senderName)
        }
        when {
            attempt == null -> {
                if (chatOutboxMessages.value.any { it.id == outbox.id }) {
                    removeOptimisticMessage(clientId)
                }
                emitEvent("تم حفظ الرسالة في قائمة الانتظار وستُرسل تلقائياً عند توفر الشبكة")
            }
            attempt.isFailure -> {
                val err = attempt.exceptionOrNull()
                if (err != null && err !is CancellationException) {
                    val permanentFailure = !OutboxRetryClassifier.isRetryableFailure(err) ||
                        (outbox.retryCount + 1L) >= outbox.maxRetries
                    if (permanentFailure) {
                        val reason = OutboxRetryClassifier.formatArabicFailureReason(err)
                        if (chatOutboxMessages.value.none { it.id == outbox.id }) {
                            upsertOptimisticFailedMessage(optimisticMessage, reason)
                        } else {
                            removeOptimisticMessage(clientId)
                        }
                        emitEvent(reason)
                    } else if (chatOutboxMessages.value.any { it.id == outbox.id }) {
                        removeOptimisticMessage(clientId)
                    }
                }
            }
            attempt.isSuccess -> {
                if (chatOutboxMessages.value.any { it.id == outbox.id }) {
                    removeOptimisticMessage(clientId)
                }
            }
        }
    }

    fun retryMessageSend(message: Message) {
        val outboxMatch = chatOutboxMessages.value.firstOrNull { it.id == message.id }
        if (outboxMatch != null) {
            retryOutboxMessage(outboxMatch)
            return
        }
        val optimisticMatch = _optimisticMessages.value.firstOrNull { it.id == message.id } ?: return
        val cleared = optimisticMatch.copy(deliveryStatus = "SENDING", sendFailedError = null)
        addOptimisticMessage(cleared)
        scope.launch {
            enqueueAndDispatchOutbox(
                type = cleared.resolvedType(),
                text = cleared.text,
                mediaBase64 = cleared.mediaBase64,
                mediaUrl = cleared.mediaUrl,
                storagePath = cleared.storagePath,
                localFilePath = cleared.localFilePath,
                thumbnailBase64 = cleared.thumbnailBase64,
                thumbnailUrl = cleared.thumbnailUrl,
                thumbnailStoragePath = cleared.thumbnailStoragePath,
                localThumbnailPath = cleared.localThumbnailPath,
                width = cleared.width,
                height = cleared.height,
                fileName = cleared.fileName,
                mimeType = cleared.mimeType,
                fileSizeBytes = cleared.fileSizeBytes,
                durationMs = cleared.durationMs,
                waveform = cleared.waveform,
                replyToId = cleared.replyToId,
                replyPreview = cleared.replyPreview,
                forwardedFrom = cleared.forwardedFrom,
                pollQuestion = cleared.pollQuestion,
                pollOptions = cleared.pollOptions.takeIf { it.isNotEmpty() },
                pollAnonymous = cleared.pollAnonymous,
                pollMultiChoice = cleared.pollMultiChoice,
                ephemeral = cleared.ephemeral,
                locationLat = cleared.locationLat,
                locationLng = cleared.locationLng,
                locationLabel = cleared.locationLabel,
                clearReplyAndDraftOnQueue = false,
                preallocatedId = cleared.id,
            )
        }
    }

    fun dismissOrCancelPendingMessage(messageId: String) {
        val outboxMatch = chatOutboxMessages.value.firstOrNull { it.id == messageId }
        if (outboxMatch != null) {
            cancelOutboxMessage(outboxMatch.id)
            return
        }
        removeOptimisticMessage(messageId)
    }

    fun retryOutboxMessage(item: OutboxMessage) {
        val senderName = currentUserProfile.value?.displayName ?: "مستخدم وصال"
        scope.launch {
            if (!isOnline.value) {
                emitEvent("لا يوجد اتصال بالإنترنت حالياً، ستُرسل تلقائياً فور عودة الشبكة")
                return@launch
            }
            chatRepository.retryOutboxMessageNow(item.id)
            appContext?.let { ctx -> MessageOutboxScheduler.enqueueFlush(ctx, item.id, expectedUid = currentUserId) }
            val chat = resolveActiveChat()
            val itemType = item.resolvedType()
            val timeoutMs = if (!item.localFilePath.isNullOrBlank() &&
                (itemType == MessageType.IMAGE || itemType == MessageType.VIDEO || itemType == MessageType.AUDIO || itemType == MessageType.FILE)
            ) 180_000L else 7_000L
            val attempt = withTimeoutOrNull(timeoutMs) {
                chatRepository.dispatchSingleOutboxItem(item.copy(retryCount = 0L), chat, senderName)
            }
            if (attempt == null) {
                emitEvent("بانتظار الشبكة لإعادة إرسال الرسالة تلقائياً")
            } else if (attempt.isFailure) {
                attempt.exceptionOrNull()?.let { err ->
                    if (err !is CancellationException) {
                        val reason = OutboxRetryClassifier.formatArabicFailureReason(err)
                        if (!OutboxRetryClassifier.isRetryableFailure(err) &&
                            chatOutboxMessages.value.none { it.id == item.id }
                        ) {
                            val fallbackMsg = item.toPendingChatMessage(
                                senderId = currentUserId,
                                senderName = senderName,
                                participantIds = chat?.participantIds ?: emptyList(),
                            )
                            upsertOptimisticFailedMessage(fallbackMsg, reason)
                        }
                        emitEvent(reason)
                    }
                }
            }
        }
    }

    fun cancelOutboxMessage(outboxId: String) {
        val existing = chatOutboxMessages.value.firstOrNull { it.id == outboxId }
        removeOptimisticMessage(outboxId)
        scope.launch {
            val res = if (existing != null) {
                chatRepository.cancelActiveUpload(existing)
            } else {
                chatRepository.deleteOutboxMessage(outboxId)
            }
            res.onFailure { err ->
                emitEvent(err.localizedMessage ?: "تعذر إلغاء الإرسال")
            }
        }
    }

    fun stagePickedMediaUris(
        uris: List<Uri>,
        forcedKind: MediaAttachmentKind? = null,
    ) {
        val ctx = appContext ?: return
        if (uris.isEmpty()) return
        scope.launch {
            _isPreparingMedia.value = true
            try {
                val accepted = mutableListOf<StagedChatMedia>()
                val errors = mutableListOf<String>()
                for (uri in uris.take(10)) {
                    ChatMediaManager.inspectAndStageMediaUri(
                        context = ctx,
                        uri = uri,
                        forcedKind = forcedKind,
                        ownerUid = currentUserId,
                    )
                        .onSuccess { staged -> accepted.add(staged) }
                        .onFailure { err ->
                            errors.add(err.localizedMessage ?: "تعذر قراءة أحد الملفات المختارة")
                        }
                }
                if (accepted.isNotEmpty()) {
                    _stagedAttachments.update { existing ->
                        (existing + accepted).take(10)
                    }
                }
                if (errors.isNotEmpty()) {
                    emitEvent(errors.first())
                }
            } finally {
                _isPreparingMedia.value = false
            }
        }
    }

    fun removeStagedAttachment(localId: String) {
        val target = _stagedAttachments.value.firstOrNull { it.localId == localId }
        _stagedAttachments.update { list -> list.filterNot { it.localId == localId } }
        if (target != null) {
            ChatMediaManager.cleanupStagedFilesIfUnreferenced(
                stagedFilePath = target.stagedFilePath,
                thumbnailFilePath = target.thumbnailFilePath,
                protectedPaths = protectedStagedPaths(),
            )
        }
    }

    fun clearStagedAttachments(deleteFiles: Boolean = true) {
        val previous = _stagedAttachments.value
        _stagedAttachments.value = emptyList()
        if (deleteFiles) {
            val protected = protectedStagedPaths()
            previous.forEach {
                ChatMediaManager.cleanupStagedFilesIfUnreferenced(
                    stagedFilePath = it.stagedFilePath,
                    thumbnailFilePath = it.thumbnailFilePath,
                    protectedPaths = protected,
                )
            }
        }
    }

    /**
     * Stages attachments for sequential outbox dispatch while keeping unqueued items intact in
     * [stagedAttachments] until each item is durably queued. Coroutine cancellation never deletes
     * recoverable staged files or drops remaining unsent items.
     */
    fun sendStagedMediaAttachments(
        caption: String,
        ephemeral: Boolean = false,
        onQueuedAll: () -> Unit = {},
    ): Job? {
        val items = _stagedAttachments.value.filter { item ->
            (item.ownerUid.isBlank() || item.ownerUid == currentUserId) &&
                ChatMediaManager.isPathOwnedByAccount(
                    filePath = item.stagedFilePath,
                    ownerUid = currentUserId,
                    allowLegacyFlat = item.ownerUid.isBlank(),
                ) &&
                item.localId !in inFlightStagedIds
        }
        if (items.isEmpty()) return null
        val reply = getReplyTarget()
        val cleanCaption = caption.trim()
        clearTypingNow()

        items.forEach { inFlightStagedIds.add(it.localId) }
        return scope.launch {
            _isSendingMedia.value = true
            try {
                var allQueued = true
                for ((index, item) in items.withIndex()) {
                    if (item.localId !in _stagedAttachments.value.map { it.localId }) {
                        continue
                    }
                    val itemCaption = if (index == 0) cleanCaption else ""
                    val msgType = if (item.kind == MediaAttachmentKind.VIDEO) {
                        MessageType.VIDEO
                    } else {
                        MessageType.IMAGE
                    }
                    var queuedOk: Boolean? = null
                    markPathsActiveQueuing(item.stagedFilePath, item.thumbnailFilePath)
                    try {
                        enqueueAndDispatchOutbox(
                            type = msgType,
                            text = itemCaption,
                            localFilePath = item.stagedFilePath,
                            localThumbnailPath = item.thumbnailFilePath,
                            width = item.width.toLong().takeIf { it > 0L },
                            height = item.height.toLong().takeIf { it > 0L },
                            fileName = item.fileName,
                            mimeType = item.mimeType,
                            fileSizeBytes = item.fileSizeBytes,
                            durationMs = item.durationMs.takeIf { it > 0L },
                            replyToId = if (index == 0) reply?.id?.takeIf { it.isNotBlank() } else null,
                            replyPreview = if (index == 0) reply?.let { buildReplyPreview(it) } else null,
                            ephemeral = ephemeral,
                            clearReplyAndDraftOnQueue = (index == 0),
                            onQueued = { queued ->
                                queuedOk = queued
                                if (queued) {
                                    markPathsOutboxOwned(item.stagedFilePath, item.thumbnailFilePath)
                                    _stagedAttachments.update { list -> list.filterNot { it.localId == item.localId } }
                                }
                            },
                        )
                    } catch (e: CancellationException) {
                        // Preserve unqueued staged attachments and leave outbox-owned files untouched.
                        throw e
                    } finally {
                        unmarkPathsActiveQueuing(item.stagedFilePath, item.thumbnailFilePath)
                        inFlightStagedIds.remove(item.localId)
                    }
                    if (queuedOk != true) {
                        allQueued = false
                    }
                }
                if (allQueued) {
                    onQueuedAll()
                }
            } finally {
                items.forEach { inFlightStagedIds.remove(it.localId) }
                _isSendingMedia.value = false
            }
        }
    }

    /**
     * Test-only helper to stage items directly into the coordinator state without ContentResolver I/O.
     */
    internal fun seedStagedAttachmentsForTest(items: List<StagedChatMedia>) {
        _stagedAttachments.value = items
    }

    fun cleanupStagedFilesOnClear() {
        val protected = protectedStagedPaths()
        _stagedAttachments.value.forEach {
            ChatMediaManager.cleanupStagedFilesIfUnreferenced(
                stagedFilePath = it.stagedFilePath,
                thumbnailFilePath = it.thumbnailFilePath,
                protectedPaths = protected,
            )
        }
        _stagedAttachments.value = emptyList()
    }
}
