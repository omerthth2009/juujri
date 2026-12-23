package com.example.data.repository

import android.content.Context
import com.example.data.firestore.BoundedLruCache
import com.example.data.firestore.FirestoreProvider
import com.example.data.firestore.OperationType
import com.example.data.firestore.handleFirestoreError
import com.example.data.firestore.observeSnapshotsOnBackground
import com.example.data.firestore.shareWhileSubscribedResult
import com.example.data.firestore.unwrapResultFlow
import com.example.data.media.ChatMediaManager
import com.example.data.media.MediaUploadProgress
import com.example.data.media.SupabaseStorageRepository
import com.example.data.model.Chat
import com.example.data.model.ChatType
import com.example.data.model.DirectoryUser
import com.example.data.model.GroupActivity
import com.example.data.model.GroupActivityType
import com.example.data.model.Message
import com.example.data.model.MessageDeliveryState
import com.example.data.model.MessageType
import com.example.data.model.OutboxMessage
import com.example.data.model.RsvpResponse
import com.example.data.model.ScheduledMessage
import com.example.data.model.UsernameLookupState
import com.example.data.repository.chat.ChatDirectoryDelegate
import com.example.data.repository.chat.ChatGroupAdminDelegate
import com.example.data.repository.chat.ChatOutboxCoordinator
import com.example.data.repository.chat.ChatScheduledAndActivitiesDelegate
import com.example.data.work.OutboxProcessingResult
import com.example.lifecycle.ErrorDomain
import com.example.lifecycle.WesalCrashlytics
import com.google.android.gms.tasks.Task
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.util.Date

data class MessagePage(
    val messages: List<Message>,
    val oldestCreatedAt: Timestamp?,
    val hasMore: Boolean,
)

/**
 * Real-time messaging, outbox delivery, scheduled messages, group moderation, and directory lookup repository.
 *
 * Coordinates bounded in-memory caches, shared Firestore snapshot flows, and Supabase media uploads
 * while delegating specialized queries to `com.example.data.repository.chat` delegates.
 */
open class ChatRepository(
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
    private val cachedChatsById = BoundedLruCache<String, Chat>(maxEntries = 150)
    private val cachedMessagesByChatId = BoundedLruCache<String, List<Message>>(maxEntries = 30)
    private val sharedUserChatsFlows = BoundedLruCache<String, SharedFlow<Result<List<Chat>>>>(maxEntries = 8)
    private val sharedChatFlows = BoundedLruCache<String, SharedFlow<Result<Chat?>>>(maxEntries = 40)

    @Volatile
    private var maxKnownServerTimeMs: Long = 0L

    @Volatile
    private var serverClockOffsetMs: Long = 0L
    private val serverClockLock = Any()

    private val directoryDelegate = ChatDirectoryDelegate(
        db = db,
        auth = auth,
        repoCacheScope = repoCacheScope,
        requireUserId = ::requireUserId,
        ensureCacheScopeForUid = ::ensureCacheScopeForUid,
        isActiveSessionUid = { uid -> cachedSessionUid == uid },
    )

    private val groupAdminDelegate = ChatGroupAdminDelegate(
        db = db,
        auth = auth,
        requireUserId = ::requireUserId,
        awaitTaskOfflineAware = { task, isOnline -> awaitTaskOfflineAware(task, isOnline = isOnline) },
    )

    private val scheduledAndActivitiesDelegate = ChatScheduledAndActivitiesDelegate(
        db = db,
        auth = auth,
        repoCacheScope = repoCacheScope,
        requireUserId = ::requireUserId,
        ensureCacheScopeForUid = ::ensureCacheScopeForUid,
        getChatById = { chatId -> getChatById(chatId) },
        sendScheduledText = { chat, senderName, text, replyToId, replyPreview, messageId ->
            sendMessage(
                chat = chat,
                senderName = senderName,
                type = MessageType.TEXT,
                text = text,
                replyToId = replyToId,
                replyPreview = replyPreview,
                messageId = messageId,
            )
        },
        nowMillisProvider = ::estimatedServerNowMillis,
    )

    private val outboxCoordinator = ChatOutboxCoordinator(
        db = db,
        auth = auth,
        storageRepository = storageRepository,
        repoCacheScope = repoCacheScope,
        resolveAuthUid = { resolveAuthUid() },
        requireUserId = ::requireUserId,
        ensureCacheScopeForUid = ::ensureCacheScopeForUid,
        getChatById = { chatId -> getChatById(chatId) },
        ensureDirectChatCommittedIfNeeded = { chat -> groupAdminDelegate.ensureDirectChatCommittedIfNeeded(chat) },
        checkMessageDeliveredOnServer = { chatId, messageId -> checkMessageDeliveredOnServer(chatId, messageId) },
        dispatchOutboxItemHook = { item, cachedChat, senderName ->
            dispatchSingleOutboxItem(item, cachedChat, senderName)
        },
        sendCommittedMessage = { targetChat, senderName, item, msgType, mediaBase64, mediaUrl, storagePath, uploadStatus, thumbnailUrl, thumbnailStoragePath, fileSizeBytes ->
            sendMessage(
                chat = targetChat,
                senderName = senderName,
                type = msgType,
                text = item.text,
                mediaBase64 = mediaBase64,
                mediaUrl = mediaUrl,
                storagePath = storagePath,
                uploadStatus = uploadStatus,
                deliveryStatus = "SENT",
                thumbnailBase64 = item.thumbnailBase64,
                thumbnailUrl = thumbnailUrl,
                thumbnailStoragePath = thumbnailStoragePath,
                width = item.width,
                height = item.height,
                fileName = item.fileName,
                mimeType = item.mimeType,
                fileSizeBytes = fileSizeBytes,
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
                expiresAt = item.expiresAtMillis?.takeIf { it > 0L }?.let { Timestamp(Date(it)) },
                messageId = item.id,
                requireServerCommit = true,
            )
        },
    )

    val uploadProgressFlow: StateFlow<Map<String, MediaUploadProgress>>
        get() = outboxCoordinator.uploadProgressFlow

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
        cachedChatsById.clear()
        cachedMessagesByChatId.clear()
        sharedUserChatsFlows.clear()
        sharedChatFlows.clear()
        directoryDelegate.clearCaches()
        scheduledAndActivitiesDelegate.clearCaches()
        outboxCoordinator.clearCaches()
        repoCacheScope.coroutineContext.cancelChildren()
    }

    fun getCachedChat(chatId: String): Chat? {
        val currentUid = auth.currentUser?.uid ?: return null
        if (cachedSessionUid != currentUid || chatId.isBlank()) return null
        return cachedChatsById[chatId]
    }

    fun getCachedMessages(chatId: String): List<Message> {
        val currentUid = auth.currentUser?.uid ?: return emptyList()
        if (cachedSessionUid != currentUid || chatId.isBlank()) return emptyList()
        return cachedMessagesByChatId[chatId].orEmpty()
    }

    private fun recordServerTime(timestamp: Timestamp?) {
        val ms = timestamp?.toDate()?.time ?: return
        val localNow = System.currentTimeMillis()
        synchronized(serverClockLock) {
            if (ms > maxKnownServerTimeMs) {
                maxKnownServerTimeMs = ms
            }
            val delta = ms - localNow
            when {
                kotlin.math.abs(delta) in 1_000L..MAX_SERVER_CLOCK_OFFSET_MS -> serverClockOffsetMs = delta
                kotlin.math.abs(delta) < 1_000L -> serverClockOffsetMs = 0L
            }
        }
    }

    fun estimatedServerNowMillis(): Long = System.currentTimeMillis() + serverClockOffsetMs

    private suspend fun awaitTaskOfflineAware(
        task: Task<*>,
        isOnline: Boolean,
        waitOnlineMs: Long = 3_500L,
        waitOfflineMs: Long = 250L,
    ) {
        val completed = withTimeoutOrNull(if (isOnline) waitOnlineMs else waitOfflineMs) {
            task.await()
            true
        }
        if (completed == null && task.isComplete && !task.isSuccessful) {
            throw (task.exception ?: IllegalStateException("تعذر حفظ التعديلات"))
        }
    }

    internal open fun resolveAuthUid(): String? = auth.currentUser?.uid

    private fun requireUserId(): String =
        resolveAuthUid() ?: throw IllegalStateException("يجب تسجيل الدخول بحساب Google أولاً.")

    // --- Directory & Username Lookups ---

    open fun observeDirectoryUsersByIds(
        uidsFlow: Flow<Set<String>>,
        currentUid: String,
    ): Flow<Map<String, DirectoryUser>> = directoryDelegate.observeDirectoryUsersByIds(uidsFlow, currentUid)

    open fun observeDirectoryUsersByIdsList(
        uidsFlow: Flow<Set<String>>,
        currentUid: String,
    ): Flow<List<DirectoryUser>> = directoryDelegate.observeDirectoryUsersByIdsList(uidsFlow, currentUid)

    fun observeDirectoryUser(targetUid: String): Flow<DirectoryUser?> = directoryDelegate.observeDirectoryUser(targetUid)

    suspend fun getDirectoryUsersByIds(uids: List<String>): Map<String, DirectoryUser> =
        directoryDelegate.getDirectoryUsersByIds(uids)

    suspend fun findUserByUsername(
        rawQuery: String,
        bypassCache: Boolean = false,
    ): UsernameLookupState = directoryDelegate.findUserByUsername(rawQuery, bypassCache = bypassCache)

    suspend fun searchDirectoryUsersByPrefix(rawQuery: String, limit: Long = 15L): List<DirectoryUser> =
        directoryDelegate.searchDirectoryUsersByPrefix(rawQuery, limit)

    suspend fun searchUsersByUsernameQuery(
        rawQuery: String,
        bypassCache: Boolean = false,
    ): UsernameLookupState = directoryDelegate.searchUsersByUsernameQuery(rawQuery, bypassCache = bypassCache)

    // --- Chat & Message Streams ---

    open fun observeUserChats(uid: String): Flow<List<Chat>> {
        if (uid.isBlank()) return flowOf(emptyList())
        ensureCacheScopeForUid(uid)
        val shared = sharedUserChatsFlows.getOrPut(uid) {
            db.collection("chats")
                .whereArrayContains("participantIds", uid)
                .observeSnapshotsOnBackground(MetadataChanges.INCLUDE) { snapshot ->
                    snapshot.documents.mapNotNull { doc ->
                        doc.toObject(
                            Chat::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )?.copy(pendingSync = doc.metadata.hasPendingWrites())
                    }.sortedByDescending { it.lastMessageAt ?: it.createdAt ?: Timestamp(0, 0) }
                }
                .onEach { chats ->
                    if (cachedSessionUid == uid) {
                        chats.forEach { cachedChatsById[it.id] = it }
                    }
                }
                .catch { error ->
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(error, OperationType.LIST, "chats")
                    }
                    throw error
                }
                .shareWhileSubscribedResult(
                    scope = repoCacheScope,
                    onErrorEvict = { sharedUserChatsFlows.remove(uid) },
                )
        }
        return shared.unwrapResultFlow()
    }

    fun observePublicChannels(uid: String): Flow<List<Chat>> {
        if (uid.isBlank()) return flowOf(emptyList())
        return db.collection("chats")
            .whereEqualTo("type", "CHANNEL")
            .whereEqualTo("publicChannel", true)
            .observeSnapshotsOnBackground { snapshot ->
                snapshot.toObjects(
                    Chat::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ).sortedByDescending { it.effectiveMemberCount() }
            }
            .catch { error ->
                if (auth.currentUser?.uid == uid) {
                    handleFirestoreError(error, OperationType.LIST, "chats/channels")
                }
                throw error
            }
    }

    open fun observeChat(chatId: String, uid: String): Flow<Chat?> {
        if (chatId.isBlank() || uid.isBlank()) return flowOf(null)
        ensureCacheScopeForUid(uid)
        val flowKey = "$uid:$chatId"
        val shared = sharedChatFlows.getOrPut(flowKey) {
            db.collection("chats").document(chatId)
                .observeSnapshotsOnBackground(MetadataChanges.INCLUDE) { snapshot ->
                    snapshot.toObject(Chat::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        ?.copy(pendingSync = snapshot.metadata.hasPendingWrites())
                        ?.also {
                            if (!snapshot.metadata.hasPendingWrites() && !snapshot.metadata.isFromCache) {
                                recordServerTime(it.updatedAt ?: it.lastMessageAt)
                            }
                            if (cachedSessionUid == uid) {
                                cachedChatsById[it.id] = it
                            }
                        }
                }
                .catch { error ->
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(error, OperationType.GET, "chats/$chatId")
                    }
                    throw error
                }
                .shareWhileSubscribedResult(
                    scope = repoCacheScope,
                    onErrorEvict = { sharedChatFlows.remove(flowKey) },
                )
        }
        return shared.unwrapResultFlow()
    }

    open suspend fun getChatById(chatId: String): Chat? {
        if (chatId.isBlank()) return null
        return try {
            val uid = requireUserId()
            ensureCacheScopeForUid(uid)
            val snap = FirestoreProvider.getDocumentWithCacheFallback(
                db.collection("chats").document(chatId),
                timeoutMs = 2_000L,
            ) ?: return cachedChatsById[chatId]
            snap.toObject(Chat::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?.copy(pendingSync = snap.metadata.hasPendingWrites())
                ?.also {
                    if (!snap.metadata.hasPendingWrites() && !snap.metadata.isFromCache) {
                        recordServerTime(it.updatedAt ?: it.lastMessageAt)
                    }
                    if (cachedSessionUid == uid) {
                        cachedChatsById[it.id] = it
                    }
                }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, "chats/$chatId")
            null
        }
    }

    open fun observeMessages(
        chatId: String,
        uid: String,
        pageSize: Long = 50L,
        filterByParticipant: Boolean = false,
    ): Flow<List<Message>> {
        if (chatId.isBlank() || uid.isBlank()) return flowOf(emptyList())
        ensureCacheScopeForUid(uid)
        val baseCollection = db.collection("chats").document(chatId).collection("messages")
        val query = if (filterByParticipant) {
            baseCollection.whereArrayContains("participantIds", uid)
        } else {
            baseCollection
        }
        return query
            .orderBy("createdAt", Query.Direction.ASCENDING)
            .limitToLast(pageSize)
            .observeSnapshotsOnBackground(MetadataChanges.INCLUDE) { snapshot ->
                val nowMillis = estimatedServerNowMillis()
                snapshot.documents.mapNotNull { doc ->
                    doc.toObject(
                        Message::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )?.copy(pendingSync = doc.metadata.hasPendingWrites())
                }
                    .also { list ->
                        if (!snapshot.metadata.hasPendingWrites() && !snapshot.metadata.isFromCache) {
                            list.lastOrNull()?.createdAt?.let(::recordServerTime)
                        }
                    }
                    .filter { !it.isExpired(nowMillis) }
                    .also { filtered ->
                        if (cachedSessionUid == uid && !filterByParticipant) {
                            cachedMessagesByChatId[chatId] = filtered.takeLast(50)
                        }
                    }
            }
            .catch { error ->
                if (auth.currentUser?.uid == uid) {
                    handleFirestoreError(error, OperationType.LIST, "chats/$chatId/messages")
                }
                throw error
            }
    }

    suspend fun fetchOlderMessages(
        chatId: String,
        beforeTimestamp: Timestamp,
        pageSize: Int = 50,
        filterByParticipant: Boolean = false,
    ): Result<MessagePage> {
        if (chatId.isBlank()) {
            return Result.success(MessagePage(emptyList(), null, false))
        }
        return try {
            val uid = requireUserId()
            val baseCollection = db.collection("chats").document(chatId).collection("messages")
            val query = if (filterByParticipant) {
                baseCollection.whereArrayContains("participantIds", uid)
            } else {
                baseCollection
            }
            val snap = FirestoreProvider.getQueryWithCacheFallback(
                query
                    .orderBy("createdAt", Query.Direction.DESCENDING)
                    .whereLessThan("createdAt", beforeTimestamp)
                    .limit((pageSize + 1).toLong()),
                timeoutMs = 2_200L,
            ) ?: return Result.failure(IllegalStateException("تعذر تحميل الرسائل الأقدم في وضع عدم الاتصال"))
            val nowMillis = estimatedServerNowMillis()
            val raw = snap.documents.mapNotNull { doc ->
                doc.toObject(Message::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    ?.copy(pendingSync = doc.metadata.hasPendingWrites())
            }
            val hasMore = raw.size > pageSize
            val pageItems = raw.take(pageSize)
                .filter { !it.isExpired(nowMillis) }
                .sortedBy { it.createdAt ?: Timestamp(0, 0) }
            Result.success(
                MessagePage(
                    messages = pageItems,
                    oldestCreatedAt = pageItems.firstOrNull()?.createdAt,
                    hasMore = hasMore,
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, "chats/$chatId/messages")
            Result.failure(e)
        }
    }

    suspend fun searchGlobalMessages(chats: List<Chat>, query: String): List<Pair<Chat, Message>> {
        val clean = query.trim().lowercase()
        if (clean.isEmpty()) return emptyList()
        auth.currentUser?.uid ?: return emptyList()
        val nowMillis = estimatedServerNowMillis()
        val results = mutableListOf<Pair<Chat, Message>>()
        chats.take(25).chunked(6).forEach { batch ->
            val batchHits = coroutineScope {
                batch.map { chat ->
                    async {
                        try {
                            val targetQuery = db.collection("chats")
                                .document(chat.id)
                                .collection("messages")
                            val snap = FirestoreProvider.getQueryWithCacheFallback(
                                targetQuery
                                    .orderBy("createdAt", Query.Direction.ASCENDING)
                                    .limitToLast(120L),
                                timeoutMs = 1_500L,
                            )
                            val msgs = snap?.documents?.mapNotNull { doc ->
                                doc.toObject(Message::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                                    ?.copy(pendingSync = doc.metadata.hasPendingWrites())
                            }.orEmpty()
                            msgs.filter { msg ->
                                !msg.deleted && !msg.isExpired(nowMillis) && (
                                    msg.text.lowercase().contains(clean) ||
                                        msg.senderName.lowercase().contains(clean) ||
                                        msg.fileName?.lowercase()?.contains(clean) == true ||
                                        msg.pollQuestion?.lowercase()?.contains(clean) == true
                                    )
                            }.map { chat to it }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            WesalCrashlytics.logWarning(
                                domain = ErrorDomain.FIRESTORE,
                                stage = "global_message_search_chat_failed",
                                message = "Failed searching messages in chat ${chat.id}",
                                throwable = e,
                            )
                            emptyList()
                        }
                    }
                }.awaitAll()
            }
            batchHits.forEach { results.addAll(it) }
        }
        return results.sortedByDescending { it.second.createdAt?.toDate()?.time ?: 0L }
    }

    // --- Direct Chat, Group & Channel Administration ---

    suspend fun getOrCreateDirectChat(
        currentUserName: String,
        peer: DirectoryUser,
        isOnline: Boolean = true,
    ): Result<String> = groupAdminDelegate.getOrCreateDirectChat(currentUserName, peer, isOnline)

    suspend fun createGroupChat(
        currentUserName: String,
        groupTitle: String,
        selectedPeers: List<DirectoryUser>,
        description: String = "",
    ): Result<String> = groupAdminDelegate.createGroupChat(currentUserName, groupTitle, selectedPeers, description)

    suspend fun createChannel(
        currentUserName: String,
        title: String,
        description: String,
        handle: String,
        publicChannel: Boolean,
    ): Result<String> = groupAdminDelegate.createChannel(currentUserName, title, description, handle, publicChannel)

    suspend fun subscribeToChannel(chat: Chat, userName: String): Result<String> =
        groupAdminDelegate.subscribeToChannel(chat, userName)

    suspend fun joinByInviteCode(rawCode: String, userName: String): Result<String> =
        groupAdminDelegate.joinByInviteCode(rawCode, userName)

    suspend fun leaveChatOrChannel(chat: Chat): Result<Unit> =
        groupAdminDelegate.leaveChatOrChannel(chat)

    suspend fun regenerateInviteCode(chat: Chat): Result<String> =
        groupAdminDelegate.regenerateInviteCode(chat)

    suspend fun updateChatCustomization(
        chatId: String,
        disappearAfterSeconds: Long? = null,
        themePreset: String? = null,
    ): Result<Unit> = groupAdminDelegate.updateChatCustomization(chatId, disappearAfterSeconds, themePreset)

    suspend fun pinMessage(
        chatId: String,
        messageId: String,
        preview: String,
        isOnline: Boolean = true,
    ): Result<Unit> = groupAdminDelegate.pinMessage(chatId, messageId, preview, isOnline)

    suspend fun unpinMessage(
        chatId: String,
        isOnline: Boolean = true,
    ): Result<Unit> = groupAdminDelegate.unpinMessage(chatId, isOnline)

    suspend fun setTypingStatus(chatId: String, isTyping: Boolean): Result<Unit> =
        groupAdminDelegate.setTypingStatus(chatId, isTyping)

    suspend fun updateGroupDetails(
        chatId: String,
        title: String,
        description: String,
    ): Result<Unit> = groupAdminDelegate.updateGroupDetails(chatId, title, description)

    suspend fun updateGroupPermissions(
        chatId: String,
        sendMessages: Boolean,
        createPolls: Boolean,
        addMembers: Boolean,
    ): Result<Unit> = groupAdminDelegate.updateGroupPermissions(chatId, sendMessages, createPolls, addMembers)

    suspend fun toggleMemberAdmin(chat: Chat, memberId: String): Result<Boolean> =
        groupAdminDelegate.toggleMemberAdmin(chat, memberId)

    suspend fun addGroupMember(chat: Chat, peer: DirectoryUser): Result<Unit> =
        groupAdminDelegate.addGroupMember(chat, peer)

    suspend fun removeGroupMember(chat: Chat, memberId: String): Result<Unit> =
        groupAdminDelegate.removeGroupMember(chat, memberId)

    // --- Message Mutations, Polls, Reactions & Read Receipts ---

    open suspend fun sendMessage(
        chat: Chat,
        senderName: String,
        type: MessageType,
        text: String,
        mediaBase64: String? = null,
        mediaUrl: String? = null,
        storagePath: String? = null,
        uploadStatus: String? = null,
        deliveryStatus: String? = null,
        thumbnailBase64: String? = null,
        thumbnailUrl: String? = null,
        thumbnailStoragePath: String? = null,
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
        expiresAt: Timestamp? = null,
        messageId: String? = null,
        isOnline: Boolean = true,
        requireServerCommit: Boolean = false,
    ): Result<Unit> {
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
        val chatId = chat.id
        if (chatId.isBlank()) {
            return Result.failure(IllegalArgumentException("معرف المحادثة غير صالح"))
        }

        return try {
            val uid = requireUserId()
            if (!chat.canPost(uid)) {
                return Result.failure(IllegalStateException("النشر متاح للمشرفين فقط"))
            }
            val baseNowMs = estimatedServerNowMillis()
            val effectiveExpiresAt = expiresAt ?: if (chat.disappearAfterSeconds > 0L) {
                Timestamp(Date(baseNowMs + (chat.disappearAfterSeconds * 1000L).coerceAtLeast(60_000L)))
            } else {
                null
            }
            val chatRef = db.collection("chats").document(chatId)
            val messageRef = if (!messageId.isNullOrBlank()) {
                chatRef.collection("messages").document(messageId)
            } else {
                chatRef.collection("messages").document()
            }
            val messagePayload = mapOf(
                "messageId" to messageRef.id,
                "chatId" to chatId,
                "senderId" to uid,
                "senderName" to senderName.ifBlank { "مستخدم وصال" }.take(60),
                "participantIds" to chat.participantIds,
                "type" to type.name,
                "text" to cleanText,
                "mediaBase64" to mediaBase64?.takeIf { it.isNotBlank() },
                "mediaUrl" to mediaUrl?.takeIf { it.isNotBlank() }?.take(1000),
                "storagePath" to storagePath?.takeIf { it.isNotBlank() }?.take(300),
                "uploadStatus" to uploadStatus?.takeIf { it.isNotBlank() }?.take(32),
                "deliveryStatus" to (deliveryStatus?.takeIf { it.isNotBlank() } ?: "SENT"),
                "thumbnailBase64" to thumbnailBase64?.takeIf { it.isNotBlank() },
                "thumbnailUrl" to thumbnailUrl?.takeIf { it.isNotBlank() }?.take(1000),
                "thumbnailStoragePath" to thumbnailStoragePath?.takeIf { it.isNotBlank() }?.take(300),
                "width" to width?.coerceIn(0L, 20_000L),
                "height" to height?.coerceIn(0L, 20_000L),
                "fileName" to fileName?.take(160),
                "mimeType" to mimeType?.take(100),
                "fileSizeBytes" to fileSizeBytes?.coerceIn(0L, ChatMediaManager.MAX_CHAT_MEDIA_BYTES),
                "durationMs" to durationMs?.let {
                    if (type == MessageType.AUDIO) it.coerceIn(0L, 120_000L) else it.coerceIn(0L, 3_600_000L)
                },
                "waveform" to waveform?.take(64),
                "replyToId" to replyToId?.take(128),
                "replyPreview" to replyPreview?.take(160),
                "forwardedFrom" to forwardedFrom?.take(60),
                "reactions" to emptyMap<String, String>(),
                "pollQuestion" to pollQuestion?.trim()?.take(240),
                "pollOptions" to pollOptions?.map { it.trim().take(80) }?.filter { it.isNotEmpty() }?.take(10),
                "pollVotes" to if (type == MessageType.POLL) emptyMap<String, String>() else null,
                "pollAnonymous" to pollAnonymous,
                "pollMultiChoice" to pollMultiChoice,
                "pollClosed" to if (type == MessageType.POLL) false else null,
                "viewedBy" to if (chat.resolvedType() == ChatType.CHANNEL) listOf(uid) else null,
                "viewCount" to if (chat.resolvedType() == ChatType.CHANNEL) 1L else null,
                "important" to important,
                "ephemeral" to ephemeral,
                "revealedBy" to if (ephemeral) emptyList<String>() else null,
                "locationLat" to locationLat?.coerceIn(-90.0, 90.0),
                "locationLng" to locationLng?.coerceIn(-180.0, 180.0),
                "locationLabel" to locationLabel?.trim()?.take(160),
                "editHistory" to emptyList<String>(),
                "expiresAt" to effectiveExpiresAt,
                "edited" to false,
                "deliveredTo" to listOf(uid),
                "readBy" to listOf(uid),
                "deleted" to false,
                "createdAt" to FieldValue.serverTimestamp(),
            ).filterValues { it != null }

            val previewText = when (type) {
                MessageType.TEXT -> cleanText.take(280)
                MessageType.IMAGE -> if (ephemeral) "✨ صورة للعرض لمرة واحدة" else if (cleanText.isNotEmpty()) "📷 $cleanText".take(280) else "📷 صورة"
                MessageType.VIDEO -> if (ephemeral) "✨ فيديو للعرض لمرة واحدة" else if (cleanText.isNotEmpty()) "🎬 $cleanText".take(280) else "🎬 فيديو"
                MessageType.AUDIO -> if (ephemeral) "✨ رسالة صوتية مؤقتة" else "🎤 رسالة صوتية"
                MessageType.FILE -> "📎 ${fileName ?: "ملف"}".take(280)
                MessageType.POLL -> "📊 استطلاع: ${pollQuestion?.take(200) ?: cleanText}".take(280)
                MessageType.LOCATION -> "📍 ${locationLabel?.take(200) ?: "موقع مشارَك"}".take(280)
                MessageType.SYSTEM -> cleanText.take(280)
            }

            val chatUpdates = mutableMapOf<String, Any>(
                "lastMessageText" to previewText,
                "lastMessageType" to type.name,
                "lastMessageSenderId" to uid,
                "lastMessageAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            chat.participantIds.forEach { memberId ->
                if (memberId == uid) {
                    chatUpdates["unreadCounts.$memberId"] = 0L
                } else {
                    chatUpdates["unreadCounts.$memberId"] = FieldValue.increment(1L)
                }
            }

            if (isOnline && chat.resolvedType() == ChatType.DIRECT && chat.pendingSync) {
                groupAdminDelegate.ensureDirectChatCommittedIfNeeded(chat)
            }
            suspend fun commitMessageWrite() {
                if (requireServerCommit) {
                    commitIdempotentMessageTransaction(
                        messageRef = messageRef,
                        chatRef = chatRef,
                        messagePayload = messagePayload,
                        chatUpdates = chatUpdates,
                    )
                } else {
                    val batch = db.batch()
                    batch.set(messageRef, messagePayload)
                    batch.update(chatRef, chatUpdates)
                    awaitTaskOfflineAware(batch.commit(), isOnline = isOnline)
                }
            }
            try {
                commitMessageWrite()
            } catch (e: Exception) {
                val fsCode = generateSequence<Throwable>(e) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                    ?.code
                if (
                    isOnline &&
                    chat.resolvedType() == ChatType.DIRECT &&
                    (fsCode == FirebaseFirestoreException.Code.NOT_FOUND ||
                        fsCode == FirebaseFirestoreException.Code.PERMISSION_DENIED)
                ) {
                    groupAdminDelegate.ensureDirectChatCommittedIfNeeded(chat)
                    commitMessageWrite()
                } else {
                    throw e
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "chats/$chatId/messages")
            Result.failure(e)
        }
    }

    internal open suspend fun commitIdempotentMessageTransaction(
        messageRef: DocumentReference,
        chatRef: DocumentReference,
        messagePayload: Map<String, Any?>,
        chatUpdates: Map<String, Any>,
    ): Boolean {
        val committed = withTimeoutOrNull(15_000L) {
            db.runTransaction { transaction ->
                if (transaction.get(messageRef).exists()) {
                    false
                } else {
                    transaction.set(messageRef, messagePayload)
                    transaction.update(chatRef, chatUpdates)
                    true
                }
            }.await()
        }
        return committed ?: throw IOException("انتهت مهلة تأكيد الإرسال من الخادم")
    }

    suspend fun votePoll(
        chatId: String,
        message: Message,
        optionIndex: Int,
        isOnline: Boolean = true,
    ): Result<Unit> {
        if (message.pollClosed || message.deleted) return Result.success(Unit)
        return try {
            val uid = requireUserId()
            val selected = message.voterIndicesFor(uid).toMutableSet()
            if (message.pollMultiChoice) {
                if (!selected.add(optionIndex)) selected.remove(optionIndex)
            } else {
                if (optionIndex in selected) selected.clear() else {
                    selected.clear()
                    selected.add(optionIndex)
                }
            }
            val fieldValue: Any = if (selected.isEmpty()) {
                FieldValue.delete()
            } else {
                selected.sorted().joinToString(",").take(32)
            }
            awaitTaskOfflineAware(
                db.collection("chats").document(chatId)
                    .collection("messages").document(message.id)
                    .update("pollVotes.$uid", fieldValue),
                isOnline = isOnline,
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "chats/$chatId/messages/${message.id}")
            Result.failure(e)
        }
    }

    suspend fun closePoll(chatId: String, messageId: String): Result<Unit> {
        return try {
            requireUserId()
            db.collection("chats").document(chatId)
                .collection("messages").document(messageId)
                .update("pollClosed", true)
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "chats/$chatId/messages/$messageId")
            Result.failure(e)
        }
    }

    suspend fun trackChannelPostView(chatId: String, message: Message): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.success(Unit)
        if (uid in message.viewedBy || message.id.isBlank()) return Result.success(Unit)
        return try {
            db.collection("chats").document(chatId)
                .collection("messages").document(message.id)
                .update(
                    mapOf(
                        "viewedBy" to FieldValue.arrayUnion(uid),
                        "viewCount" to FieldValue.increment(1L),
                    )
                )
                .await()
            Result.success(Unit)
        } catch (_: Exception) {
            Result.success(Unit)
        }
    }

    suspend fun forwardMessage(
        targetChat: Chat,
        senderName: String,
        original: Message,
    ): Result<Unit> {
        val sanitizedFileSizeBytes = when {
            (original.fileSizeBytes ?: 0L) > 0L -> original.fileSizeBytes
            !original.mediaUrl.isNullOrBlank() && original.resolvedType() in setOf(
                MessageType.IMAGE,
                MessageType.VIDEO,
                MessageType.AUDIO,
                MessageType.FILE,
            ) -> 1L
            else -> original.fileSizeBytes
        }
        val sanitizedDurationMs = if (original.resolvedType() == MessageType.AUDIO) {
            original.durationMs?.coerceIn(0L, 120_000L)
        } else {
            original.durationMs
        }
        return sendMessage(
            chat = targetChat,
            senderName = senderName,
            type = original.resolvedType(),
            text = original.text,
            mediaBase64 = if (original.resolvedType() == MessageType.AUDIO) null else original.mediaBase64,
            mediaUrl = original.mediaUrl,
            storagePath = original.storagePath,
            uploadStatus = original.uploadStatus,
            deliveryStatus = "SENT",
            thumbnailBase64 = original.thumbnailBase64,
            thumbnailUrl = original.thumbnailUrl,
            thumbnailStoragePath = original.thumbnailStoragePath,
            width = original.width,
            height = original.height,
            fileName = original.fileName,
            mimeType = original.mimeType,
            fileSizeBytes = sanitizedFileSizeBytes,
            durationMs = sanitizedDurationMs,
            waveform = original.waveform,
            forwardedFrom = original.senderName.ifBlank { "مستخدم وصال" }.take(60),
            pollQuestion = original.pollQuestion,
            pollOptions = original.pollOptions,
            pollAnonymous = original.pollAnonymous,
            pollMultiChoice = original.pollMultiChoice,
            locationLat = original.locationLat,
            locationLng = original.locationLng,
            locationLabel = original.locationLabel,
        )
    }

    suspend fun markEphemeralRevealed(chatId: String, message: Message): Result<Unit> {
        if (!message.ephemeral || message.id.isBlank()) return Result.success(Unit)
        return try {
            val uid = requireUserId()
            if (uid in message.revealedBy) return Result.success(Unit)
            db.collection("chats").document(chatId)
                .collection("messages").document(message.id)
                .update("revealedBy", FieldValue.arrayUnion(uid))
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "chats/$chatId/messages/${message.id}")
            Result.failure(e)
        }
    }

    suspend fun toggleReaction(
        chatId: String,
        messageId: String,
        currentReactions: Map<String, String>,
        emoji: String,
        isOnline: Boolean = true,
    ): Result<Unit> {
        return try {
            val uid = requireUserId()
            val fieldValue: Any = if (currentReactions[uid] == emoji) {
                FieldValue.delete()
            } else {
                emoji.take(16)
            }
            awaitTaskOfflineAware(
                db.collection("chats").document(chatId)
                    .collection("messages").document(messageId)
                    .update("reactions.$uid", fieldValue),
                isOnline = isOnline,
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "chats/$chatId/messages/$messageId")
            Result.failure(e)
        }
    }

    suspend fun editTextMessage(
        chatId: String,
        messageId: String,
        newText: String,
        previousText: String = "",
        existingHistory: List<String> = emptyList(),
        isOnline: Boolean = true,
    ): Result<Unit> {
        val cleanText = newText.trim().take(4000)
        if (cleanText.isEmpty()) {
            return Result.failure(IllegalArgumentException("لا يمكن حفظ رسالة فارغة"))
        }
        return try {
            requireUserId()
            val msgRef = db.collection("chats").document(chatId)
                .collection("messages").document(messageId)
            if (isOnline) {
                db.runTransaction { transaction ->
                    val snap = transaction.get(msgRef)
                    val livePrev = (snap.getString("text") ?: previousText).trim().take(350)
                    val liveHistory = (snap.get("editHistory") as? List<*>)
                        ?.mapNotNull { it as? String }
                        ?: existingHistory
                    val nextHistory = if (livePrev.isNotEmpty() && livePrev != cleanText) {
                        (liveHistory + livePrev).takeLast(10)
                    } else {
                        liveHistory.takeLast(10)
                    }
                    transaction.update(
                        msgRef,
                        mapOf(
                            "text" to cleanText,
                            "edited" to true,
                            "editedAt" to FieldValue.serverTimestamp(),
                            "editHistory" to nextHistory,
                        )
                    )
                    null
                }.await()
            } else {
                val cleanPrev = previousText.trim().take(350)
                val nextHistory = if (cleanPrev.isNotEmpty() && cleanPrev != cleanText) {
                    (existingHistory + cleanPrev).takeLast(10)
                } else {
                    existingHistory.takeLast(10)
                }
                awaitTaskOfflineAware(
                    msgRef.update(
                        mapOf(
                            "text" to cleanText,
                            "edited" to true,
                            "editedAt" to FieldValue.serverTimestamp(),
                            "editHistory" to nextHistory,
                        )
                    ),
                    isOnline = false,
                )
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "chats/$chatId/messages/$messageId")
            Result.failure(e)
        }
    }

    suspend fun toggleMessageImportant(
        chatId: String,
        message: Message,
        isOnline: Boolean = true,
    ): Result<Boolean> {
        return try {
            requireUserId()
            val next = !message.important
            awaitTaskOfflineAware(
                db.collection("chats").document(chatId)
                    .collection("messages").document(message.id)
                    .update("important", next),
                isOnline = isOnline,
            )
            Result.success(next)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "chats/$chatId/messages/${message.id}")
            Result.failure(e)
        }
    }

    open suspend fun markChatAsRead(
        chat: Chat,
        unreadMessages: List<Message>,
        sendReadReceipts: Boolean = true,
    ): Result<Unit> {
        val chatId = chat.id
        if (chatId.isBlank()) return Result.success(Unit)
        return try {
            val uid = requireUserId()
            if (uid !in chat.participantIds) {
                return Result.success(Unit)
            }
            if (chat.unreadCountFor(uid) > 0) {
                withTimeoutOrNull(1_200L) {
                    db.collection("chats").document(chatId).update(
                        mapOf(
                            "unreadCounts.$uid" to 0L,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                    ).await()
                }
            }
            if (sendReadReceipts) {
                val toMark = unreadMessages
                    .filter { uid !in it.readBy && it.id.isNotBlank() }
                    .take(30)
                if (toMark.isNotEmpty()) {
                    val col = db.collection("chats").document(chatId).collection("messages")
                    val batch = db.batch()
                    toMark.forEach { msg ->
                        batch.update(
                            col.document(msg.id),
                            mapOf(
                                "deliveredTo" to FieldValue.arrayUnion(uid),
                                "readBy" to FieldValue.arrayUnion(uid),
                            )
                        )
                    }
                    withTimeoutOrNull(1_200L) {
                        batch.commit().await()
                    }
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!FirestoreProvider.isOfflineOrTransient(e)) {
                handleFirestoreError(e, OperationType.UPDATE, "chats/$chatId")
            }
            Result.failure(e)
        }
    }

    open suspend fun markMessagesDelivered(
        chatId: String,
        messages: List<Message>,
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.success(Unit)
        if (chatId.isBlank()) return Result.success(Unit)
        val pending = messages.filter { msg ->
            msg.id.isNotBlank() &&
                !msg.deleted &&
                msg.senderId != uid &&
                uid !in msg.deliveredTo &&
                (msg.participantIds.isEmpty() || uid in msg.participantIds)
        }.take(25)
        if (pending.isEmpty()) return Result.success(Unit)
        return try {
            val batch = db.batch()
            val col = db.collection("chats").document(chatId).collection("messages")
            pending.forEach { msg ->
                batch.update(col.document(msg.id), "deliveredTo", FieldValue.arrayUnion(uid))
            }
            withTimeoutOrNull(1_200L) {
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            Result.success(Unit)
        }
    }

    suspend fun softDeleteMessage(
        chatId: String,
        messageId: String,
        isOnline: Boolean = true,
    ): Result<Unit> {
        return try {
            requireUserId()
            val msgRef = db.collection("chats").document(chatId)
                .collection("messages").document(messageId)
            val msgSnap = try {
                FirestoreProvider.getDocumentWithCacheFallback(msgRef, timeoutMs = 1_200L)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                WesalCrashlytics.logWarning(
                    domain = ErrorDomain.FIRESTORE,
                    stage = "soft_delete_read_metadata_failed",
                    message = "Failed reading message metadata before soft delete in $chatId/$messageId",
                    throwable = e,
                )
                null
            }
            val existingPath = msgSnap?.getString("storagePath")
            val existingThumbPath = msgSnap?.getString("thumbnailStoragePath")
            // Mark Firestore message deleted FIRST so a failed update never leaves broken media.
            awaitTaskOfflineAware(
                msgRef.update(
                    mapOf(
                        "deleted" to true,
                        "text" to "",
                        "mediaBase64" to "",
                        "mediaUrl" to "",
                        "storagePath" to "",
                        "thumbnailBase64" to "",
                        "thumbnailUrl" to "",
                        "thumbnailStoragePath" to "",
                    )
                ),
                isOnline = isOnline,
            )
            if (isOnline && !existingPath.isNullOrBlank()) {
                try {
                    withTimeoutOrNull(2_000L) { storageRepository.deleteObject(existingPath) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    WesalCrashlytics.logWarning(
                        domain = ErrorDomain.STORAGE,
                        stage = "message_media_cleanup_failed",
                        message = "Failed deleting media object after soft delete for $chatId/$messageId",
                        throwable = e,
                    )
                }
            }
            if (isOnline && !existingThumbPath.isNullOrBlank()) {
                try {
                    withTimeoutOrNull(2_000L) { storageRepository.deleteObject(existingThumbPath) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    WesalCrashlytics.logWarning(
                        domain = ErrorDomain.STORAGE,
                        stage = "message_thumb_cleanup_failed",
                        message = "Failed deleting thumbnail after soft delete for $chatId/$messageId",
                        throwable = e,
                    )
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "chats/$chatId/messages/$messageId")
            Result.failure(e)
        }
    }

    // --- Scheduled Messages & Group Activities ---

    fun observeScheduledMessages(uid: String): Flow<List<ScheduledMessage>> =
        scheduledAndActivitiesDelegate.observeScheduledMessages(uid)

    suspend fun scheduleMessage(
        chat: Chat,
        chatTitle: String,
        text: String,
        scheduledForMillis: Long,
        replyToId: String? = null,
        replyPreview: String? = null,
    ): Result<String> = scheduledAndActivitiesDelegate.scheduleMessage(
        chat, chatTitle, text, scheduledForMillis, replyToId, replyPreview
    )

    suspend fun updateScheduledStatus(scheduledId: String, status: String): Result<Unit> =
        scheduledAndActivitiesDelegate.updateScheduledStatus(scheduledId, status)

    suspend fun deleteScheduledMessage(scheduledId: String): Result<Unit> =
        scheduledAndActivitiesDelegate.deleteScheduledMessage(scheduledId)

    suspend fun dispatchDueScheduledMessages(chats: List<Chat>, senderName: String): Int =
        scheduledAndActivitiesDelegate.dispatchDueScheduledMessages(chats, senderName)

    fun observeGroupActivities(chatId: String, uid: String): Flow<List<GroupActivity>> =
        scheduledAndActivitiesDelegate.observeGroupActivities(chatId, uid)

    suspend fun createGroupActivity(
        chat: Chat,
        creatorName: String,
        type: GroupActivityType,
        title: String,
        description: String,
        scheduledAtMillis: Long = 0L,
    ): Result<String> = scheduledAndActivitiesDelegate.createGroupActivity(
        chat, creatorName, type, title, description, scheduledAtMillis
    )

    suspend fun rsvpGroupActivity(
        chatId: String,
        activity: GroupActivity,
        response: RsvpResponse,
    ): Result<Unit> = scheduledAndActivitiesDelegate.rsvpGroupActivity(chatId, activity, response)

    suspend fun toggleGroupActivityTask(
        chatId: String,
        activity: GroupActivity,
    ): Result<Unit> = scheduledAndActivitiesDelegate.toggleGroupActivityTask(chatId, activity)

    suspend fun deleteGroupActivity(chatId: String, activityId: String): Result<Unit> =
        scheduledAndActivitiesDelegate.deleteGroupActivity(chatId, activityId)

    // --- Persistent Outbox Queue ---

    open fun observeChatOutboxMessages(chatId: String, uid: String): Flow<List<OutboxMessage>> =
        outboxCoordinator.observeChatOutboxMessages(chatId, uid)

    open fun observePendingOutboxMessages(uid: String): Flow<List<OutboxMessage>> =
        outboxCoordinator.observePendingOutboxMessages(uid)

    open suspend fun enqueueOutboxMessage(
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
    ): Result<OutboxMessage> = outboxCoordinator.enqueueOutboxMessage(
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
        important = important,
        ephemeral = ephemeral,
        locationLat = locationLat,
        locationLng = locationLng,
        locationLabel = locationLabel,
        expiresAtMillis = expiresAtMillis,
        outboxIdOverride = outboxIdOverride,
    )

    open suspend fun retryOutboxMessageNow(outboxId: String): Result<Unit> =
        outboxCoordinator.retryOutboxMessageNow(outboxId)

    open suspend fun cancelActiveUpload(item: OutboxMessage): Result<Unit> =
        outboxCoordinator.cancelActiveUpload(item)

    open suspend fun deleteOutboxMessage(outboxId: String): Result<Unit> =
        outboxCoordinator.deleteOutboxMessage(outboxId)

    open suspend fun dispatchSingleOutboxItem(
        item: OutboxMessage,
        cachedChat: Chat?,
        senderName: String,
    ): Result<Unit> = outboxCoordinator.dispatchSingleOutboxItem(item, cachedChat, senderName)

    internal open suspend fun checkMessageDeliveredOnServer(
        chatId: String,
        messageId: String,
    ): Result<Boolean>? = withTimeoutOrNull(2_500L) {
        runCatching {
            db.collection("chats").document(chatId)
                .collection("messages").document(messageId)
                .get(Source.SERVER)
                .await()
                .exists()
        }
    }

    open suspend fun processPendingOutbox(
        senderName: String,
        targetOutboxId: String? = null,
    ): OutboxProcessingResult = outboxCoordinator.processPendingOutbox(senderName, targetOutboxId)

    companion object {
        /**
         * Merges an arriving remote [Message] snapshot with an existing local copy
         * without letting a stale remote snapshot downgrade an already acknowledged
         * delivery state (SENT_TO_SERVER / DELIVERED_TO_RECIPIENT / READ).
         */
        fun mergeMessagePreservingMonotonicState(
            local: Message?,
            remote: Message,
            currentUserId: String,
        ): Message {
            if (local == null) return remote
            val localState = local.resolvedDeliveryState(currentUserId)
            val remoteState = remote.resolvedDeliveryState(currentUserId)
            val mergedState = MessageDeliveryState.mergeMonotonic(localState, remoteState)
            val mergedDeliveredTo = (local.deliveredTo + remote.deliveredTo).distinct()
            val mergedReadBy = (local.readBy + remote.readBy).distinct()
            val keepLocalPending = mergedState == MessageDeliveryState.QUEUED ||
                mergedState == MessageDeliveryState.SENDING ||
                mergedState == MessageDeliveryState.FAILED
            return remote.copy(
                deliveredTo = mergedDeliveredTo,
                readBy = mergedReadBy,
                deliveryStatus = mergedState.legacyCode,
                pendingSync = if (mergedState.rank >= MessageDeliveryState.SENT_TO_SERVER.rank) false else keepLocalPending,
                sendFailedError = if (mergedState == MessageDeliveryState.FAILED) local.sendFailedError else null,
            )
        }

        /**
         * Deduplicates messages by their stable effective message ID and orders them
         * deterministically by creation timestamp ascending, then ID ascending.
         */
        fun deduplicateAndOrderMessages(
            messages: List<Message>,
            currentUserId: String,
        ): List<Message> {
            val byId = linkedMapOf<String, Message>()
            messages.forEach { incoming ->
                val key = incoming.effectiveMessageId()
                if (key.isBlank()) return@forEach
                byId[key] = mergeMessagePreservingMonotonicState(
                    local = byId[key],
                    remote = incoming,
                    currentUserId = currentUserId,
                )
            }
            return byId.values.sortedWith(
                compareBy<Message>(
                    { it.createdAt?.seconds ?: Long.MAX_VALUE },
                    { it.createdAt?.nanoseconds ?: 0 },
                    { it.effectiveMessageId() },
                )
            )
        }

        private const val MAX_SERVER_CLOCK_OFFSET_MS = 24L * 60L * 60L * 1000L
    }
}
