package com.example.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.firestore.extractRootFirestoreMessage
import com.example.data.model.Chat
import com.example.data.model.ChatType
import com.example.data.model.DirectoryUser
import com.example.data.model.Message
import com.example.data.model.MessageType
import com.example.data.model.OutboxMessage
import com.example.data.model.PrivateUser
import com.example.data.model.UiState
import com.example.data.network.NetworkConnectivityObserver
import com.example.data.work.MessageOutboxScheduler
import com.example.data.work.OutboxRetryClassifier
import com.example.data.repository.AuthRepository
import com.example.data.repository.ChatRepository
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestoreException
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

sealed interface ChatSendState {
    data object Idle : ChatSendState
    data object Sending : ChatSendState
    data class Error(val message: String) : ChatSendState
}

@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModel(
    private val chatRepository: ChatRepository,
    private val authRepository: AuthRepository,
    val chatId: String,
    val currentUserId: String,
    appContext: Context? = null,
) : ViewModel() {

    private val appContext: Context? = appContext?.applicationContext

    val isOnline: StateFlow<Boolean> = appContext?.let {
        NetworkConnectivityObserver.observeOnlineStatus(it)
    } ?: MutableStateFlow(true)

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val events: SharedFlow<String> = _events.asSharedFlow()

    private val _sendState = MutableStateFlow<ChatSendState>(ChatSendState.Idle)
    val sendState: StateFlow<ChatSendState> = _sendState.asStateFlow()
    private val activeSendDispatches = AtomicInteger(0)

    private var typingClearJob: Job? = null
    private var lastTypingSentAt: Long = 0L
    private var isLocallyTyping: Boolean = false

    val currentUserProfile: StateFlow<PrivateUser?> = authRepository.observePrivateProfile(currentUserId)
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            emit(null)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    private val cachedChatInitial: Chat? = if (chatId.isNotBlank() && currentUserId.isNotBlank()) {
        chatRepository.getCachedChat(chatId)
    } else {
        null
    }

    private val cachedMessagesInitial: List<Message> = if (chatId.isNotBlank() && currentUserId.isNotBlank()) {
        chatRepository.getCachedMessages(chatId)
    } else {
        emptyList()
    }

    val chatState: StateFlow<UiState<Chat?>> = if (chatId.isBlank() || currentUserId.isBlank()) {
        MutableStateFlow(UiState.Error("معرف المحادثة غير صالح"))
    } else {
        chatRepository.observeChat(chatId, currentUserId)
            .map<Chat?, UiState<Chat?>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                emit(UiState.Error(extractRootFirestoreMessage(error, "تعذر تحميل بيانات المحادثة")))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = if (cachedChatInitial != null) UiState.Success(cachedChatInitial) else UiState.Loading,
            )
    }

    val chatOutboxMessages: StateFlow<List<OutboxMessage>> = if (chatId.isBlank() || currentUserId.isBlank()) {
        MutableStateFlow(emptyList())
    } else {
        chatRepository.observeChatOutboxMessages(chatId, currentUserId)
            .onStart { emit(emptyList()) }
            .catch { emit(emptyList()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())
    }

    private val _optimisticMessages = MutableStateFlow<List<Message>>(emptyList())

    val messagesState: StateFlow<UiState<List<Message>>> = if (chatId.isBlank() || currentUserId.isBlank()) {
        MutableStateFlow(UiState.Error("معرف المحادثة غير صالح"))
    } else {
        combine(
            chatState,
            chatRepository.observeMessages(chatId, currentUserId, pageSize = 100L)
                .onStart {
                    if (cachedMessagesInitial.isNotEmpty()) {
                        emit(cachedMessagesInitial)
                    }
                }
                .onEach { raw ->
                    if (raw.isNotEmpty() && _optimisticMessages.value.isNotEmpty()) {
                        val serverCommittedIds = HashSet<String>(raw.size * 2)
                        raw.filter { !it.pendingSync }.forEach { msg ->
                            if (msg.id.isNotBlank()) serverCommittedIds.add(msg.id)
                            msg.messageId?.takeIf { it.isNotBlank() }?.let { serverCommittedIds.add(it) }
                        }
                        if (serverCommittedIds.isNotEmpty()) {
                            _optimisticMessages.update { list ->
                                list.filterNot { opt ->
                                    opt.id in serverCommittedIds || opt.effectiveMessageId() in serverCommittedIds
                                }
                            }
                        }
                    }
                },
            chatOutboxMessages,
            _optimisticMessages,
        ) { chatUi, rawMessages, outbox, optimistic ->
            val activeChat = (chatUi as? UiState.Success)?.data
            val senderDisplay = currentUserProfile.value?.displayName?.takeIf { it.isNotBlank() } ?: "مستخدم وصال"
            val activeParticipants = activeChat?.participantIds ?: emptyList()

            val serverCommittedKeys = HashSet<String>()
            rawMessages.filter { !it.pendingSync }.forEach { msg ->
                if (msg.id.isNotBlank()) serverCommittedKeys.add(msg.id)
                msg.messageId?.takeIf { it.isNotBlank() }?.let { serverCommittedKeys.add(it) }
            }
            val merged = LinkedHashMap<String, Message>()
            rawMessages.forEach { if (it.id.isNotBlank()) merged[it.effectiveMessageId()] = it }

            // Outbox messages stay authoritative inline until Firestore confirms server commit (!pendingSync)
            outbox.forEach { ob ->
                if (ob.id.isNotBlank() && ob.id !in serverCommittedKeys) {
                    merged[ob.id] = ob.toPendingChatMessage(
                        senderId = currentUserId,
                        senderName = senderDisplay,
                        participantIds = activeParticipants,
                    )
                }
            }

            // Optimistic messages bridge until outbox or server commit owns the item, and preserve explicit failures
            optimistic.forEach { opt ->
                val key = opt.effectiveMessageId()
                if (key.isNotBlank() && key !in serverCommittedKeys && opt.id !in serverCommittedKeys) {
                    val existing = merged[key]
                    val optFailed = !opt.sendFailedError.isNullOrBlank() || opt.deliveryStatus == "FAILED"
                    if (existing == null || optFailed) {
                        merged[key] = opt
                    }
                }
            }
            val sorted = merged.values.sortedWith(
                compareBy<Message> { it.createdAt?.toDate()?.time ?: Long.MAX_VALUE }
                    .thenBy { it.id }
            )
            UiState.Success(sorted) as UiState<List<Message>>
        }
            .flowOn(Dispatchers.Default)
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                emit(UiState.Error(extractRootFirestoreMessage(error, "تعذر تحميل الرسائل الفورية")))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = if (cachedChatInitial != null) UiState.Success(cachedMessagesInitial) else UiState.Loading,
            )
    }

    val peerUser: StateFlow<DirectoryUser?> = chatState
        .map { (it as? UiState.Success)?.data?.peerId(currentUserId).orEmpty() }
        .distinctUntilChanged()
        .flatMapLatest { peerUid ->
            if (peerUid.isBlank()) flowOf(null)
            else chatRepository.observeDirectoryUser(peerUid).catch { emit(null) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val activeTypingNames: StateFlow<List<String>> = combine(
        chatState,
        peerUser,
    ) { chatUi, peer ->
        (chatUi as? UiState.Success)?.data to peer
    }.transformLatest { (chat, peer) ->
        if (chat == null || chat.resolvedType() == ChatType.CHANNEL) {
            emit(emptyList())
            return@transformLatest
        }
        val directoryMap = if (peer != null && peer.uid.isNotBlank()) {
            mapOf(peer.uid to peer)
        } else {
            emptyMap()
        }
        while (true) {
            val serverNow = chatRepository.estimatedServerNowMillis()
            val active = chat.activeTypingNames(
                currentUserId = currentUserId,
                nowMillis = serverNow,
                directoryMap = directoryMap,
            )
            emit(active)
            if (active.isEmpty()) break
            val nextDelay = chat.nextTypingExpiryDelayMillis(
                currentUserId = currentUserId,
                nowMillis = serverNow,
            ) ?: break
            delay(nextDelay)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    fun sendTextMessage(
        rawText: String,
        onSent: () -> Unit = {},
    ) {
        val cleanText = rawText.trim().take(4000)
        if (cleanText.isEmpty()) {
            _sendState.value = ChatSendState.Error("لا يمكن إرسال رسالة فارغة")
            return
        }
        clearTypingNow()
        val clientMsgId = "msg_${UUID.randomUUID().toString().replace("-", "").take(20)}"
        val cachedChat = (chatState.value as? UiState.Success)?.data
        val senderName = currentUserProfile.value?.displayName?.takeIf { it.isNotBlank() }
            ?: cachedChat?.participantNames?.get(currentUserId)?.takeIf { it.isNotBlank() }
            ?: "مستخدم وصال"
        val optimisticMessage = Message(
            id = clientMsgId,
            messageId = clientMsgId,
            chatId = chatId,
            senderId = currentUserId,
            senderName = senderName,
            participantIds = cachedChat?.participantIds ?: emptyList(),
            type = MessageType.TEXT.name,
            text = cleanText,
            deliveryStatus = "SENDING",
            deliveredTo = listOf(currentUserId).filter { uid -> uid.isNotBlank() },
            readBy = listOf(currentUserId).filter { uid -> uid.isNotBlank() },
            createdAt = Timestamp.now(),
            pendingSync = true,
        )
        addOptimisticMessage(optimisticMessage)
        onSent()
        viewModelScope.launch {
            enqueueAndDispatchTextOutbox(
                clientMsgId = clientMsgId,
                cleanText = cleanText,
                optimisticMessage = optimisticMessage,
            )
        }
    }

    fun retryMessageSend(message: Message) {
        if (message.id.isBlank() || message.text.isBlank()) return
        val outboxMatch = chatOutboxMessages.value.firstOrNull { it.id == message.id }
        if (outboxMatch != null) {
            retryOutboxMessage(outboxMatch)
            return
        }
        val cleanText = message.text.trim().take(4000)
        if (cleanText.isEmpty()) return
        val cleared = message.copy(
            deliveryStatus = "SENDING",
            sendFailedError = null,
            pendingSync = true,
        )
        addOptimisticMessage(cleared)
        viewModelScope.launch {
            enqueueAndDispatchTextOutbox(
                clientMsgId = cleared.id,
                cleanText = cleanText,
                optimisticMessage = cleared,
            )
        }
    }

    fun cancelPendingMessage(messageId: String) {
        val outboxMatch = chatOutboxMessages.value.firstOrNull { it.id == messageId }
        removeOptimisticMessage(messageId)
        if (outboxMatch != null) {
            viewModelScope.launch {
                chatRepository.cancelActiveUpload(outboxMatch).onFailure { err ->
                    _events.emit(err.localizedMessage ?: "تعذر إلغاء الإرسال")
                }
            }
        }
    }

    private suspend fun enqueueAndDispatchTextOutbox(
        clientMsgId: String,
        cleanText: String,
        optimisticMessage: Message,
    ) {
        activeSendDispatches.incrementAndGet()
        _sendState.value = ChatSendState.Sending
        try {
            val chat = (chatState.value as? UiState.Success)?.data ?: chatRepository.getChatById(chatId)
            if (chat == null) {
                val msg = "تعذر العثور على المحادثة"
                upsertOptimisticFailedMessage(optimisticMessage, msg)
                _sendState.value = ChatSendState.Error(msg)
                _events.emit(msg)
                return
            }
            if (!chat.canPost(currentUserId)) {
                val msg = "النشر متاح للمشرفين فقط"
                removeOptimisticMessage(clientMsgId)
                _sendState.value = ChatSendState.Error(msg)
                _events.emit(msg)
                return
            }
            val resolvedSenderName = currentUserProfile.value?.displayName?.takeIf { it.isNotBlank() }
                ?: chat.participantNames[currentUserId]?.takeIf { it.isNotBlank() }
                ?: optimisticMessage.senderName
            val expiresAtMillis = if (chat.disappearAfterSeconds > 0L) {
                System.currentTimeMillis() + (chat.disappearAfterSeconds * 1000L).coerceAtLeast(60_000L)
            } else {
                null
            }
            val peerMap = peerUser.value?.takeIf { it.uid.isNotBlank() }?.let { mapOf(it.uid to it) } ?: emptyMap()
            val chatTitle = chat.displayTitle(currentUserId, peerMap)

            val queuedResult = chatRepository.enqueueOutboxMessage(
                chatId = chatId,
                chatTitle = chatTitle,
                type = MessageType.TEXT,
                text = cleanText,
                expiresAtMillis = expiresAtMillis,
                outboxIdOverride = clientMsgId,
            )
            val outbox = queuedResult.getOrElse { err ->
                val reason = OutboxRetryClassifier.formatArabicFailureReason(err)
                upsertOptimisticFailedMessage(optimisticMessage, reason)
                _sendState.value = ChatSendState.Error(reason)
                _events.emit(reason)
                return
            }

            if (!isOnline.value && chatOutboxMessages.value.any { it.id == outbox.id }) {
                removeOptimisticMessage(clientMsgId)
            }

            // Schedule durable WorkManager delivery before fast dispatch so process death never drops the message.
            appContext?.let { ctx -> MessageOutboxScheduler.enqueueFlush(ctx, outbox.id) }

            if (!isOnline.value) {
                if (activeSendDispatches.get() <= 1 && _sendState.value is ChatSendState.Sending) {
                    _sendState.value = ChatSendState.Idle
                }
                return
            }

            val attempt = withTimeoutOrNull(18_000L) {
                chatRepository.dispatchSingleOutboxItem(outbox, chat, resolvedSenderName)
            }
            when {
                attempt == null -> {
                    if (chatOutboxMessages.value.any { it.id == outbox.id }) {
                        removeOptimisticMessage(clientMsgId)
                    }
                    if (activeSendDispatches.get() <= 1 && _sendState.value is ChatSendState.Sending) {
                        _sendState.value = ChatSendState.Idle
                    }
                    _events.emit("تم حفظ الرسالة في قائمة الانتظار وستُرسل تلقائياً عند توفر الشبكة")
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
                                removeOptimisticMessage(clientMsgId)
                            }
                            _sendState.value = ChatSendState.Error(reason)
                            _events.emit(reason)
                        } else {
                            if (chatOutboxMessages.value.any { it.id == outbox.id }) {
                                removeOptimisticMessage(clientMsgId)
                            }
                            if (activeSendDispatches.get() <= 1 && _sendState.value is ChatSendState.Sending) {
                                _sendState.value = ChatSendState.Idle
                            }
                        }
                    }
                }
                attempt.isSuccess -> {
                    if (chatOutboxMessages.value.any { it.id == outbox.id }) {
                        removeOptimisticMessage(clientMsgId)
                    }
                    if (activeSendDispatches.get() <= 1 && _sendState.value is ChatSendState.Sending) {
                        _sendState.value = ChatSendState.Idle
                    }
                }
            }
        } finally {
            activeSendDispatches.decrementAndGet()
        }
    }

    private fun retryOutboxMessage(item: OutboxMessage) {
        val senderName = currentUserProfile.value?.displayName?.takeIf { it.isNotBlank() } ?: "مستخدم وصال"
        viewModelScope.launch {
            if (!isOnline.value) {
                _events.emit("لا يوجد اتصال بالإنترنت حالياً، ستُرسل تلقائياً فور عودة الشبكة")
                return@launch
            }
            activeSendDispatches.incrementAndGet()
            _sendState.value = ChatSendState.Sending
            try {
                chatRepository.retryOutboxMessageNow(item.id)
                appContext?.let { ctx -> MessageOutboxScheduler.enqueueFlush(ctx, item.id) }
                val chat = (chatState.value as? UiState.Success)?.data ?: chatRepository.getChatById(chatId)
                val attempt = withTimeoutOrNull(18_000L) {
                    chatRepository.dispatchSingleOutboxItem(item.copy(retryCount = 0L), chat, senderName)
                }
                when {
                    attempt == null -> {
                        if (activeSendDispatches.get() <= 1 && _sendState.value is ChatSendState.Sending) {
                            _sendState.value = ChatSendState.Idle
                        }
                        _events.emit("بانتظار الشبكة لإعادة إرسال الرسالة تلقائياً")
                    }
                    attempt.isFailure -> {
                        val err = attempt.exceptionOrNull()
                        if (err != null && err !is CancellationException) {
                            val reason = OutboxRetryClassifier.formatArabicFailureReason(err)
                            val permanent = !OutboxRetryClassifier.isRetryableFailure(err)
                            if (permanent && chatOutboxMessages.value.none { it.id == item.id }) {
                                val fallbackMsg = item.toPendingChatMessage(
                                    senderId = currentUserId,
                                    senderName = senderName,
                                    participantIds = chat?.participantIds ?: emptyList(),
                                )
                                upsertOptimisticFailedMessage(fallbackMsg, reason)
                            }
                            if (permanent) {
                                _sendState.value = ChatSendState.Error(reason)
                            } else if (activeSendDispatches.get() <= 1 && _sendState.value is ChatSendState.Sending) {
                                _sendState.value = ChatSendState.Idle
                            }
                            _events.emit(reason)
                        }
                    }
                    attempt.isSuccess -> {
                        if (activeSendDispatches.get() <= 1 && _sendState.value is ChatSendState.Sending) {
                            _sendState.value = ChatSendState.Idle
                        }
                    }
                }
            } finally {
                activeSendDispatches.decrementAndGet()
            }
        }
    }

    private fun addOptimisticMessage(message: Message) {
        _optimisticMessages.update { existing ->
            existing.filterNot { it.id == message.id } + message
        }
    }

    private fun removeOptimisticMessage(messageId: String) {
        _optimisticMessages.update { existing ->
            existing.filterNot { it.id == messageId }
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

    fun onDraftChanged(text: String) {
        if (_sendState.value is ChatSendState.Error) {
            _sendState.value = ChatSendState.Idle
        }
        val chat = (chatState.value as? UiState.Success)?.data ?: return
        if (chat.resolvedType() == ChatType.CHANNEL || !chat.canPost(currentUserId)) return
        val trimmed = text.trim()
        if (trimmed.isEmpty()) {
            clearTypingNow()
            return
        }
        val now = System.currentTimeMillis()
        if (!isLocallyTyping || now - lastTypingSentAt >= 2_500L) {
            isLocallyTyping = true
            lastTypingSentAt = now
            viewModelScope.launch {
                chatRepository.setTypingStatus(chatId, true)
            }
        }
        typingClearJob?.cancel()
        typingClearJob = viewModelScope.launch {
            delay(4_000L)
            if (isLocallyTyping) {
                isLocallyTyping = false
                chatRepository.setTypingStatus(chatId, false)
            }
        }
    }

    fun clearTypingNow() {
        typingClearJob?.cancel()
        typingClearJob = null
        if (isLocallyTyping) {
            isLocallyTyping = false
            lastTypingSentAt = 0L
            viewModelScope.launch {
                chatRepository.setTypingStatus(chatId, false)
            }
        }
    }

    fun markMessagesSeen(chat: Chat?, messages: List<Message>) {
        if (chat == null || chatId.isBlank() || currentUserId.isBlank()) return
        if (currentUserId !in chat.participantIds) return
        val allowReadReceipts = currentUserProfile.value?.readReceiptsEnabled ?: true
        val incomingUnread = messages.filter {
            it.senderId != currentUserId && currentUserId !in it.readBy && !it.deleted
        }
        val needDelivered = messages.any {
            it.senderId != currentUserId && currentUserId !in it.deliveredTo && !it.deleted
        }
        if (chat.unreadCountFor(currentUserId) <= 0 && incomingUnread.isEmpty() && !needDelivered) {
            return
        }
        viewModelScope.launch {
            if (needDelivered) {
                chatRepository.markMessagesDelivered(chatId, messages)
            }
            if (chat.unreadCountFor(currentUserId) > 0 || (allowReadReceipts && incomingUnread.isNotEmpty())) {
                chatRepository.markChatAsRead(
                    chat = chat,
                    unreadMessages = incomingUnread,
                    sendReadReceipts = allowReadReceipts,
                )
            }
        }
    }

    fun resetSendState() {
        _sendState.value = ChatSendState.Idle
    }

    override fun onCleared() {
        typingClearJob?.cancel()
        if (isLocallyTyping) {
            isLocallyTyping = false
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                runCatching { chatRepository.setTypingStatus(chatId, false) }
            }
        }
        super.onCleared()
    }
}
