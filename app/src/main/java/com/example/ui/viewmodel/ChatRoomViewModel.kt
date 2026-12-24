package com.example.ui.viewmodel

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.SmartAiRepository
import com.example.data.ai.SmartThreadToolsResult
import com.example.data.firestore.extractRootFirestoreMessage
import com.example.data.media.MediaAttachmentKind
import com.example.data.media.MediaUploadProgress
import com.example.data.media.StagedChatFile
import com.example.data.media.StagedChatMedia
import com.example.data.media.VoiceNoteManager
import com.example.data.media.WesalSoundPlayer
import com.example.data.model.CallType
import com.example.data.model.Chat
import com.example.data.model.ChatNotifMode
import com.example.data.model.ChatType
import com.example.data.model.DirectoryUser
import com.example.data.model.GroupActivity
import com.example.data.model.GroupActivityType
import com.example.data.model.InChatSearchFilter
import com.example.data.model.Message
import com.example.data.model.MessageReminder
import com.example.data.model.MessageTranslationUiState
import com.example.data.model.MessageType
import com.example.data.model.NotificationTonePreset
import com.example.data.model.OutboxMessage
import com.example.data.model.PrivateUser
import com.example.data.model.RsvpResponse
import com.example.data.model.ScheduledMessage
import com.example.data.model.UiState
import com.example.data.model.VoiceTranscriptUiState
import com.example.data.network.NetworkConnectivityObserver
import com.example.data.preferences.ThemePreferencesRepository
import com.example.data.repository.AuthRepository
import com.example.data.repository.CallRepository
import com.example.data.repository.ChatRepository
import com.example.ui.theme.AppAccentPalette
import com.example.ui.theme.BubbleStylePreset
import com.example.ui.theme.WallpaperPreset
import com.example.ui.theme.WesalThemeMode
import com.example.ui.viewmodel.chatroom.ChatRoomAiCoordinator
import com.example.ui.viewmodel.chatroom.ChatRoomModerationAndActivitiesDelegate
import com.example.ui.viewmodel.chatroom.ChatRoomOutboxCoordinator
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestoreException
import java.io.File
import java.util.UUID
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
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
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

class ChatRoomViewModel(
    private val chatRepository: ChatRepository,
    private val authRepository: AuthRepository,
    private val callRepository: CallRepository,
    val chatId: String,
    val currentUserId: String,
    private val themePreferencesRepository: ThemePreferencesRepository? = null,
    private val smartAiRepository: SmartAiRepository = SmartAiRepository(),
    private val appContext: Context? = null,
) : ViewModel() {

    val isOnline: StateFlow<Boolean> = appContext?.let {
        NetworkConnectivityObserver.observeOnlineStatus(it)
    } ?: MutableStateFlow(true)

    private val _events = MutableSharedFlow<String>()
    val events: SharedFlow<String> = _events.asSharedFlow()

    val uploadProgressMap: StateFlow<Map<String, MediaUploadProgress>> = chatRepository.uploadProgressFlow

    private val _replyingTo = MutableStateFlow<Message?>(null)
    val replyingTo: StateFlow<Message?> = _replyingTo.asStateFlow()

    private val _editingMessage = MutableStateFlow<Message?>(null)
    val editingMessage: StateFlow<Message?> = _editingMessage.asStateFlow()

    private val _selectedMessageIds = MutableStateFlow<Set<String>>(emptySet())
    val selectedMessageIds: StateFlow<Set<String>> = _selectedMessageIds.asStateFlow()

    private val memoryProfile = com.example.performance.WesalMemoryProfile.resolveOrDefault(appContext)
    private val _visibleMessageLimit = MutableStateFlow(memoryProfile.initialChatWindowSize)
    val visibleMessageLimit: StateFlow<Int> = _visibleMessageLimit.asStateFlow()

    private val _olderMessages = MutableStateFlow<List<Message>>(emptyList())
    private val _hasMoreHistory = MutableStateFlow(false)
    val hasMoreHistory: StateFlow<Boolean> = _hasMoreHistory.asStateFlow()
    private val _isLoadingOlder = MutableStateFlow(false)
    val isLoadingOlder: StateFlow<Boolean> = _isLoadingOlder.asStateFlow()
    private var paginationExhausted = false

    private val _initialDraft = MutableStateFlow<String?>(null)
    val initialDraft: StateFlow<String?> = _initialDraft.asStateFlow()

    private var typingClearJob: Job? = null
    private var lastTypingSentAt: Long = 0L
    private var isLocallyTyping: Boolean = false
    private val submittedDeliveredIds = HashSet<String>()
    private val submittedReadIds = HashSet<String>()
    private var clearingUnreadInFlight = false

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
        MutableStateFlow(UiState.Error("معرّف المحادثة غير صالح"))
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

    private val _forwardTargetsRequested = MutableStateFlow(false)
    private val _forwardDirectoryCache = MutableStateFlow<Map<String, DirectoryUser>>(emptyMap())
    private val resolvedForwardUids = HashSet<String>()

    @OptIn(ExperimentalCoroutinesApi::class)
    val allUserChats: StateFlow<List<Chat>> = _forwardTargetsRequested
        .flatMapLatest { requested ->
            if (!requested || currentUserId.isBlank()) flowOf(emptyList())
            else chatRepository.observeUserChats(currentUserId).catch { emit(emptyList()) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val roomAcceptedContactsFlow = authRepository.observeContacts(currentUserId)
        .catch { emit(emptyList()) }

    private val roomMemberAndContactUidsFlow = combine(
        chatState,
        roomAcceptedContactsFlow,
        currentUserProfile,
    ) { chatUi, accepted, profile ->
        buildSet {
            (chatUi as? UiState.Success)?.data?.participantIds?.forEach {
                if (it.isNotBlank() && it != currentUserId) add(it)
            }
            accepted.forEach { if (it.uid.isNotBlank() && it.uid != currentUserId) add(it.uid) }
            (profile?.savedContactIds ?: emptyList()).forEach { if (it.isNotBlank() && it != currentUserId) add(it) }
        }
    }.distinctUntilChanged().flowOn(Dispatchers.Default)

    val directoryUsers: StateFlow<List<DirectoryUser>> = if (currentUserId.isBlank()) {
        MutableStateFlow(emptyList())
    } else {
        chatRepository.observeDirectoryUsersByIdsList(roomMemberAndContactUidsFlow, currentUserId)
            .catch { emit(emptyList()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val directPeerUser: StateFlow<DirectoryUser?> = chatState
        .map { (it as? UiState.Success)?.data?.peerId(currentUserId).orEmpty() }
        .distinctUntilChanged()
        .flatMapLatest { peerUid ->
            if (peerUid.isBlank()) flowOf(null)
            else chatRepository.observeDirectoryUser(peerUid).catch { emit(null) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val directoryMap: StateFlow<Map<String, DirectoryUser>> = combine(
        if (currentUserId.isBlank()) flowOf(emptyMap())
        else chatRepository.observeDirectoryUsersByIds(roomMemberAndContactUidsFlow, currentUserId).catch { emit(emptyMap()) },
        directPeerUser,
        _forwardDirectoryCache,
    ) { base, peer, forwardCache ->
        buildMap {
            putAll(forwardCache)
            putAll(base)
            if (peer != null && peer.uid.isNotBlank()) put(peer.uid, peer)
        }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyMap())

    val chatOutboxMessages: StateFlow<List<OutboxMessage>> = chatRepository.observeChatOutboxMessages(chatId, currentUserId)
        .onStart { emit(emptyList()) }
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val aiFeaturesOptIn: StateFlow<Boolean> = (themePreferencesRepository?.aiFeaturesOptInFlow
        ?: flowOf(false))
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), false)

    val inAppSoundsEnabled: StateFlow<Boolean> = (themePreferencesRepository?.inAppSoundsEnabledFlow
        ?: flowOf(true))
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), true)

    val notificationTone: StateFlow<NotificationTonePreset> = (themePreferencesRepository?.notificationToneFlow
        ?: flowOf(NotificationTonePreset.SYSTEM_DEFAULT))
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), NotificationTonePreset.SYSTEM_DEFAULT)

    private val aiCoordinator = ChatRoomAiCoordinator(
        scope = viewModelScope,
        chatId = chatId,
        currentUserId = currentUserId,
        smartAiRepository = smartAiRepository,
        aiFeaturesOptIn = aiFeaturesOptIn,
        emitEvent = { _events.emit(it) },
    )

    private val outboxCoordinator = ChatRoomOutboxCoordinator(
        scope = viewModelScope,
        chatId = chatId,
        currentUserId = currentUserId,
        appContext = appContext,
        chatRepository = chatRepository,
        themePreferencesRepository = themePreferencesRepository,
        isOnline = isOnline,
        chatState = chatState,
        currentUserProfile = currentUserProfile,
        chatOutboxMessages = chatOutboxMessages,
        directoryMapProvider = { directoryMap.value },
        inAppSoundsEnabled = inAppSoundsEnabled,
        notificationTone = notificationTone,
        resolveActiveChat = ::resolveActiveChat,
        buildReplyPreview = ::buildReplyPreview,
        clearReplyTarget = { _replyingTo.value = null },
        getReplyTarget = { _replyingTo.value },
        clearTypingNow = ::clearTypingNow,
        emitEvent = { _events.emit(it) },
    )

    private val moderationDelegate = ChatRoomModerationAndActivitiesDelegate(
        scope = viewModelScope,
        chatId = chatId,
        currentUserId = currentUserId,
        appContext = appContext,
        chatRepository = chatRepository,
        authRepository = authRepository,
        themePreferencesRepository = themePreferencesRepository,
        isOnline = isOnline,
        chatState = chatState,
        currentUserProfile = currentUserProfile,
        directoryMapProvider = { directoryMap.value },
        resolveActiveChat = ::resolveActiveChat,
        buildReplyPreview = ::buildReplyPreview,
        getReplyTarget = { _replyingTo.value },
        clearReplyTarget = { _replyingTo.value = null },
        emitEvent = { _events.emit(it) },
    )

    val isSendingMedia: StateFlow<Boolean> = outboxCoordinator.isSendingMedia
    val isPreparingMedia: StateFlow<Boolean> = outboxCoordinator.isPreparingMedia
    val stagedAttachments: StateFlow<List<StagedChatMedia>> = outboxCoordinator.stagedAttachments

    val messageTranslations: StateFlow<Map<String, MessageTranslationUiState>> = aiCoordinator.messageTranslations
    val voiceTranscripts: StateFlow<Map<String, VoiceTranscriptUiState>> = aiCoordinator.voiceTranscripts
    val smartToolsState: StateFlow<UiState<SmartThreadToolsResult>?> = aiCoordinator.smartToolsState

    init {
        viewModelScope.launch {
            val saved = themePreferencesRepository?.allDraftsFlow?.firstOrNull()?.get(chatId).orEmpty()
            _initialDraft.value = saved
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private val liveMessagesFlow = if (chatId.isBlank() || currentUserId.isBlank()) {
        flowOf(emptyList())
    } else {
        chatState
            .map { state -> (state as? UiState.Success)?.data != null }
            .distinctUntilChanged()
            .flatMapLatest { hasChat ->
                if (!hasChat) {
                    flowOf(emptyList())
                } else {
                    chatRepository.observeMessages(
                        chatId = chatId,
                        uid = currentUserId,
                        pageSize = PAGE_SIZE.toLong(),
                        filterByParticipant = false,
                    )
                        .onStart {
                            if (cachedMessagesInitial.isNotEmpty()) {
                                emit(cachedMessagesInitial)
                            }
                        }
                        .onEach { committed ->
                            outboxCoordinator.pruneCommittedOptimisticMessages(committed)
                        }
                }
            }
    }
    private val restoredMessagesFlow = authRepository.observeRestoredMessagesForChat(currentUserId, chatId)
        .onStart { emit(emptyList()) }
        .catch { emit(emptyList()) }

    val messagesState: StateFlow<UiState<List<Message>>> = combine(
        chatState,
        liveMessagesFlow,
        _olderMessages,
        restoredMessagesFlow,
        combine(outboxCoordinator.optimisticMessages, chatOutboxMessages) { opt, out -> opt to out },
    ) { chatUi, live, older, restored, (optimistic, outbox) ->
        when (chatUi) {
            is UiState.Loading -> UiState.Loading
            is UiState.Error -> UiState.Error(chatUi.message)
            is UiState.Success -> {
                if (!paginationExhausted && live.size >= PAGE_SIZE) {
                    _hasMoreHistory.value = true
                }
                val activeChat = chatUi.data
                val senderDisplay = currentUserProfile.value?.displayName?.takeIf { it.isNotBlank() } ?: "مستخدم وصال"
                val activeParticipants = activeChat?.participantIds ?: emptyList()

                val sorted = mergeChatMessagesForDisplay(
                    older = older,
                    live = live,
                    restored = restored,
                    optimistic = optimistic,
                    outbox = outbox,
                    currentUserId = currentUserId,
                    senderDisplay = senderDisplay,
                    activeParticipants = activeParticipants,
                )
                UiState.Success(sorted) as UiState<List<Message>>
            }
        }
    }
        .flowOn(Dispatchers.Default)
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            emit(UiState.Error(extractRootFirestoreMessage(error, "تعذر تحميل الرسائل")))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = if (cachedChatInitial != null) UiState.Success(cachedMessagesInitial) else UiState.Loading,
        )

    companion object {
        private const val PAGE_SIZE = 50
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val groupActivitiesState: StateFlow<UiState<List<GroupActivity>>> = if (chatId.isBlank() || currentUserId.isBlank()) {
        MutableStateFlow(UiState.Success(emptyList()))
    } else {
        chatState
            .map { state ->
                val chat = (state as? UiState.Success)?.data
                chat != null && chat.resolvedType() != ChatType.DIRECT && currentUserId in chat.participantIds
            }
            .distinctUntilChanged()
            .flatMapLatest { shouldObserve ->
                if (!shouldObserve) {
                    flowOf<UiState<List<GroupActivity>>>(UiState.Success(emptyList()))
                } else {
                    chatRepository.observeGroupActivities(chatId, currentUserId)
                        .map<List<GroupActivity>, UiState<List<GroupActivity>>> { UiState.Success(it) }
                }
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                emit(UiState.Error(extractRootFirestoreMessage(error, "تعذر تحميل أنشطة المجموعة")))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)
    }

    fun requestForwardTargets() {
        val newlyRequested = _forwardTargetsRequested.compareAndSet(expect = false, update = true)
        if (newlyRequested && currentUserId.isNotBlank()) {
            viewModelScope.launch {
                allUserChats.collect { chats ->
                    val missingIds = chats.asSequence()
                        .flatMap { it.participantIds.asSequence() }
                        .filter { pid ->
                            pid.isNotBlank() &&
                                pid != currentUserId &&
                                pid !in resolvedForwardUids &&
                                !directoryMap.value.containsKey(pid)
                        }
                        .distinct()
                        .toList()
                    if (missingIds.isNotEmpty()) {
                        resolvedForwardUids.addAll(missingIds)
                        runCatching { chatRepository.getDirectoryUsersByIds(missingIds) }
                            .onSuccess { fetched ->
                                if (fetched.isNotEmpty()) {
                                    _forwardDirectoryCache.update { it + fetched }
                                }
                            }
                    }
                }
            }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val activeTypingNames: StateFlow<List<String>> = combine(
        chatState,
        directoryMap,
    ) { chatUi, dirMap ->
        (chatUi as? UiState.Success)?.data to dirMap
    }.transformLatest { (chat, dirMap) ->
        if (chat == null || chat.resolvedType() == ChatType.CHANNEL) {
            emit(emptyList())
            return@transformLatest
        }
        while (true) {
            val serverNow = chatRepository.estimatedServerNowMillis()
            val active = chat.activeTypingNames(
                currentUserId = currentUserId,
                nowMillis = serverNow,
                directoryMap = dirMap,
            )
            emit(active)
            if (active.isEmpty()) break
            val nextDelay = chat.nextTypingExpiryDelayMillis(
                currentUserId = currentUserId,
                nowMillis = serverNow,
            ) ?: break
            delay(nextDelay)
        }
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val _inChatFilter = MutableStateFlow(InChatSearchFilter())
    val inChatFilter: StateFlow<InChatSearchFilter> = _inChatFilter.asStateFlow()

    val bookmarkedMessageIds: StateFlow<Set<String>> = authRepository.observeBookmarks(currentUserId)
        .map { list -> list.map { it.messageId }.toSet() }
        .flowOn(Dispatchers.Default)
        .catch { emit(emptySet()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptySet())

    val globalWallpaperPreset: StateFlow<WallpaperPreset> = (themePreferencesRepository?.wallpaperPresetFlow
        ?: flowOf(WallpaperPreset.OBSIDIAN_EMERALD))
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), WallpaperPreset.OBSIDIAN_EMERALD)

    val globalAccentPalette: StateFlow<AppAccentPalette> = (themePreferencesRepository?.accentPaletteFlow
        ?: flowOf(AppAccentPalette.SOFT_DARK_GLASS))
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), AppAccentPalette.SOFT_DARK_GLASS)

    val themeMode: StateFlow<WesalThemeMode> = (themePreferencesRepository?.themeModeFlow
        ?: flowOf(WesalThemeMode.AUTO))
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), WesalThemeMode.AUTO)

    val bubbleStyle: StateFlow<BubbleStylePreset> = (themePreferencesRepository?.bubbleStyleFlow
        ?: flowOf(BubbleStylePreset.GLASS_PILL))
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), BubbleStylePreset.GLASS_PILL)

    val fontScale: StateFlow<Float> = (themePreferencesRepository?.fontScaleFlow ?: flowOf(1f))
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), 1f)

    val perChatWallpaper: StateFlow<WallpaperPreset?> = (themePreferencesRepository?.chatWallpaperFlow(chatId)
        ?: flowOf(null))
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val perChatAccent: StateFlow<AppAccentPalette?> = (themePreferencesRepository?.chatAccentFlow(chatId)
        ?: flowOf(null))
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val perChatNotifMode: StateFlow<ChatNotifMode> = (themePreferencesRepository?.chatNotifModeFlow(chatId)
        ?: flowOf(ChatNotifMode.ALL))
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), ChatNotifMode.ALL)

    val perChatMuteUntil: StateFlow<Long> = (themePreferencesRepository?.chatMuteUntilFlow(chatId)
        ?: flowOf(0L))
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), 0L)

    val chatScheduledMessages: StateFlow<List<ScheduledMessage>> = chatRepository.observeScheduledMessages(currentUserId)
        .map { list -> list.filter { it.chatId == chatId && it.status == "PENDING" } }
        .flowOn(Dispatchers.Default)
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val chatReminders: StateFlow<List<MessageReminder>> = (themePreferencesRepository?.remindersFlow
        ?: flowOf(emptyList()))
        .map { list -> list.filter { it.chatId == chatId } }
        .flowOn(Dispatchers.Default)
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    fun translateMessageForBubble(messageId: String, originalText: String, targetLanguageAr: String) =
        aiCoordinator.translateMessageForBubble(messageId, originalText, targetLanguageAr)

    fun dismissMessageTranslation(messageId: String) = aiCoordinator.dismissMessageTranslation(messageId)

    fun transcribeVoiceMessage(messageId: String, base64Audio: String) =
        aiCoordinator.transcribeVoiceMessage(messageId, base64Audio)

    fun transcribeVoiceNote(message: Message, voiceManager: VoiceNoteManager) =
        aiCoordinator.transcribeVoiceNote(message, voiceManager)

    fun runSmartThreadTools(messages: List<Message>) = aiCoordinator.runSmartThreadTools(messages)

    fun summarizeSingleMessage(text: String) = aiCoordinator.summarizeSingleMessage(text)

    fun clearSmartToolsState() = aiCoordinator.clearSmartToolsState()

    fun playIncomingSoundCue() {
        WesalSoundPlayer.playReceiveCue(
            enabled = inAppSoundsEnabled.value,
            tone = notificationTone.value,
            context = appContext,
        )
    }

    fun expandVisibleWindowOrLoadOlder() {
        val totalLoaded = (messagesState.value as? UiState.Success)?.data?.size ?: 0
        if (totalLoaded > _visibleMessageLimit.value) {
            _visibleMessageLimit.value = (_visibleMessageLimit.value + memoryProfile.chatChunkIncrement)
                .coerceAtMost(totalLoaded)
            return
        }
        loadOlderMessages()
    }

    fun loadOlderMessages() {
        if (_isLoadingOlder.value || !_hasMoreHistory.value) return
        val current = (messagesState.value as? UiState.Success)?.data.orEmpty()
        val oldestCursor = current.firstNotNullOfOrNull { it.createdAt } ?: return
        viewModelScope.launch {
            _isLoadingOlder.value = true
            chatRepository.fetchOlderMessages(
                chatId = chatId,
                beforeTimestamp = oldestCursor,
                pageSize = PAGE_SIZE,
                filterByParticipant = false,
            )
                .onSuccess { page ->
                    if (page.messages.isNotEmpty()) {
                        _olderMessages.update { prev ->
                            val merged = LinkedHashMap<String, Message>()
                            (page.messages + prev).forEach { m ->
                                if (m.id.isNotBlank()) merged[m.id] = m
                            }
                            merged.values.toList()
                        }
                        _visibleMessageLimit.value += page.messages.size
                    }
                    if (!page.hasMore) paginationExhausted = true
                    _hasMoreHistory.value = page.hasMore
                }
                .onFailure { err ->
                    _events.emit(err.localizedMessage ?: "تعذر تحميل الرسائل الأقدم")
                }
            _isLoadingOlder.value = false
        }
    }

    fun ensureMessageVisible(allMessages: List<Message>, messageId: String) {
        if (messageId.isBlank()) return
        val idx = allMessages.indexOfFirst { it.id == messageId }
        if (idx >= 0) {
            val fromEnd = allMessages.size - idx
            if (fromEnd > _visibleMessageLimit.value) {
                _visibleMessageLimit.value = fromEnd + 20
            }
        }
    }

    fun saveDraft(text: String) {
        viewModelScope.launch { themePreferencesRepository?.saveChatDraft(chatId, text) }
    }

    fun clearDraft() {
        viewModelScope.launch { themePreferencesRepository?.clearChatDraft(chatId) }
    }

    fun toggleBookmark(message: Message) {
        val chatTitle = (chatState.value as? UiState.Success)?.data
            ?.displayTitle(currentUserId, directoryMap.value)
            ?: "محادثة وصال"
        viewModelScope.launch {
            authRepository.toggleBookmark(message, chatTitle)
                .onSuccess { added ->
                    _events.emit(if (added) "تمت إضافة الرسالة للمحفوظات المميزة بنجمة" else "تمت إزالة النجمة من الرسالة")
                }
                .onFailure { err -> _events.emit(err.localizedMessage ?: "تعذر حفظ الرسالة") }
        }
    }

    fun setReplyTarget(message: Message?) {
        _editingMessage.value = null
        _replyingTo.value = message
    }

    fun startEditing(message: Message) {
        _replyingTo.value = null
        _editingMessage.value = message
    }

    fun cancelEditing() {
        _editingMessage.value = null
    }

    private suspend fun resolveActiveChat(): Chat? {
        val cached = (chatState.value as? UiState.Success)?.data
        if (cached != null) return cached
        if (chatState.value is UiState.Loading) {
            val settled = withTimeoutOrNull(5000L) {
                chatState.first { it !is UiState.Loading }
            }
            val settledChat = (settled as? UiState.Success)?.data
            if (settledChat != null) return settledChat
        }
        return chatRepository.getChatById(chatId)
    }

    fun commitEdit(newText: String, onResult: (Boolean) -> Unit = {}) {
        val target = _editingMessage.value ?: run {
            onResult(false)
            return
        }
        viewModelScope.launch {
            chatRepository.editTextMessage(
                chatId = chatId,
                messageId = target.id,
                newText = newText,
                previousText = target.text,
                existingHistory = target.editHistory,
                isOnline = isOnline.value,
            )
                .onSuccess {
                    _editingMessage.value = null
                    onResult(true)
                }
                .onFailure { err ->
                    _events.emit(err.localizedMessage ?: "تعذر تعديل الرسالة")
                    onResult(false)
                }
        }
    }

    fun toggleImportant(message: Message) {
        if (message.deleted) return
        viewModelScope.launch {
            chatRepository.toggleMessageImportant(chatId, message, isOnline = isOnline.value)
                .onSuccess { added ->
                    _events.emit(if (added) "تم تمييز الرسالة كرسالة مهمة" else "تمت إزالة التمييز كرسالة مهمة")
                }
                .onFailure { err -> _events.emit(err.localizedMessage ?: "تعذر تحديث حالة الرسالة") }
        }
    }

    fun setDisappearTimer(seconds: Long) {
        viewModelScope.launch {
            chatRepository.updateChatCustomization(chatId, disappearAfterSeconds = seconds)
                .onSuccess {
                    val msg = when {
                        seconds <= 0L -> "تم إيقاف الاختفاء التلقائي للرسائل"
                        seconds < 3600L -> "ستختفي الرسائل الجديدة بعد ${seconds / 60} دقيقة"
                        seconds < 86_400L -> "ستختفي الرسائل الجديدة بعد ${seconds / 3600} ساعة"
                        else -> "ستختفي الرسائل الجديدة بعد ${seconds / 86_400} يوم"
                    }
                    _events.emit(msg)
                }
                .onFailure { err -> _events.emit(err.localizedMessage ?: "تعذر تحديث مؤقت الاختفاء") }
        }
    }

    fun setChatCustomization(
        wallpaper: WallpaperPreset?,
        accent: AppAccentPalette?,
        syncToChat: Boolean = false,
    ) {
        viewModelScope.launch {
            themePreferencesRepository?.setChatWallpaper(chatId, wallpaper)
            themePreferencesRepository?.setChatAccent(chatId, accent)
            if (syncToChat) {
                val encoded = listOfNotNull(wallpaper?.name, accent?.name).joinToString("|")
                chatRepository.updateChatCustomization(chatId, themePreset = encoded)
            }
            _events.emit("تم تحديث مظهر هذه الدردشة")
        }
    }

    fun setChatNotifMode(mode: ChatNotifMode, muteHours: Int = 0) {
        viewModelScope.launch {
            val muteUntil = if (mode == ChatNotifMode.MUTED && muteHours > 0) {
                System.currentTimeMillis() + muteHours * 3_600_000L
            } else {
                0L
            }
            themePreferencesRepository?.setChatNotifMode(chatId, mode, muteUntil)
            val currentMuted = currentUserProfile.value?.mutedChatIds ?: emptyList()
            val shouldBeMuted = mode == ChatNotifMode.MUTED
            if (shouldBeMuted != (chatId in currentMuted)) {
                authRepository.updateChatPreferenceList("mutedChatIds", chatId, currentMuted)
            }
            _events.emit("تم تحديث إعدادات إشعارات الدردشة: ${mode.labelAr}")
        }
    }

    fun scheduleTextMessage(text: String, triggerAtMillis: Long, onResult: (Boolean) -> Unit = {}) =
        moderationDelegate.scheduleTextMessage(text, triggerAtMillis, onResult)

    fun cancelScheduledMessage(scheduledId: String) = moderationDelegate.cancelScheduledMessage(scheduledId)

    fun sendScheduledNow(item: ScheduledMessage) = moderationDelegate.sendScheduledNow(item)

    fun updateInChatFilter(transform: (InChatSearchFilter) -> InChatSearchFilter) {
        _inChatFilter.update(transform)
    }

    fun resetInChatFilter() {
        _inChatFilter.value = InChatSearchFilter()
    }

    fun addMessageReminder(message: Message, remindAtMillis: Long) {
        val chatTitle = (chatState.value as? UiState.Success)?.data
            ?.displayTitle(currentUserId, directoryMap.value) ?: "محادثة وصال"
        val preview = message.text.ifBlank { message.fileName ?: message.pollQuestion ?: "مرفق رسالة" }.take(120)
        viewModelScope.launch {
            themePreferencesRepository?.addReminder(
                MessageReminder(
                    id = "rem_${UUID.randomUUID().toString().take(8)}",
                    chatId = chatId,
                    chatTitle = chatTitle,
                    messageId = message.id,
                    previewText = preview,
                    remindAtMillis = remindAtMillis,
                )
            )
            _events.emit("تم ضبط تذكير لهذه الرسالة")
        }
    }

    fun dismissReminder(reminderId: String) {
        viewModelScope.launch { themePreferencesRepository?.removeReminder(reminderId) }
    }

    fun threadRepliesFor(allMessages: List<Message>, rootMessageId: String): List<Message> =
        allMessages.filter { it.replyToId == rootMessageId && !it.deleted }

    fun toggleReaction(message: Message, emoji: String) {
        if (message.deleted) return
        WesalSoundPlayer.playReactionCue(
            enabled = inAppSoundsEnabled.value,
            tone = notificationTone.value,
        )
        viewModelScope.launch {
            chatRepository.toggleReaction(
                chatId = chatId,
                messageId = message.id,
                currentReactions = message.reactions,
                emoji = emoji,
                isOnline = isOnline.value,
            )
                .onFailure { err -> _events.emit(err.localizedMessage ?: "تعذر إضافة التفاعل") }
        }
    }

    fun votePoll(message: Message, optionIndex: Int) {
        viewModelScope.launch {
            chatRepository.votePoll(chatId, message, optionIndex, isOnline = isOnline.value)
                .onFailure { err -> _events.emit(err.localizedMessage ?: "تعذر تسجيل الصوت") }
        }
    }

    fun closePoll(messageId: String) {
        viewModelScope.launch {
            chatRepository.closePoll(chatId, messageId)
                .onSuccess { _events.emit("تم إغلاق التصويت") }
                .onFailure { err -> _events.emit(err.localizedMessage ?: "تعذر إغلاق الاستطلاع") }
        }
    }

    fun trackChannelPostView(message: Message) {
        viewModelScope.launch { chatRepository.trackChannelPostView(chatId, message) }
    }

    fun pinMessage(message: Message) {
        val preview = buildReplyPreview(message)
        viewModelScope.launch {
            chatRepository.pinMessage(chatId, message.id, preview, isOnline = isOnline.value)
                .onSuccess { _events.emit("تم تثبيت الرسالة") }
                .onFailure { err -> _events.emit(err.localizedMessage ?: "تعذر تثبيت الرسالة") }
        }
    }

    fun unpinMessage() {
        viewModelScope.launch {
            chatRepository.unpinMessage(chatId, isOnline = isOnline.value)
                .onSuccess { _events.emit("تم إلغاء تثبيت الرسالة") }
        }
    }

    fun toggleMessageSelection(messageId: String) {
        val current = _selectedMessageIds.value.toMutableSet()
        if (!current.add(messageId)) current.remove(messageId)
        _selectedMessageIds.value = current
    }

    fun clearSelection() {
        _selectedMessageIds.value = emptySet()
    }

    fun deleteSelectedMessages(messages: List<Message>) {
        val ids = _selectedMessageIds.value
        val ownMsgs = messages.filter { it.id in ids && it.senderId == currentUserId && !it.deleted }
        viewModelScope.launch {
            ownMsgs.forEach { msg ->
                chatRepository.softDeleteMessage(chatId, msg.id, isOnline = isOnline.value)
            }
            _selectedMessageIds.value = emptySet()
            if (ownMsgs.isNotEmpty()) {
                _events.emit("تم حذف ${ownMsgs.size} رسائل")
            }
        }
    }

    fun forwardMessages(messagesToForward: List<Message>, targetChat: Chat) {
        val senderName = currentUserProfile.value?.displayName ?: "مستخدم وصال"
        viewModelScope.launch {
            var forwardedCount = 0
            val targetTitle = targetChat.displayTitle(currentUserId, directoryMap.value)
            messagesToForward.filter { !it.deleted }.forEach { msg ->
                val resolvedType = msg.resolvedType()
                val safeMediaBase64 = if (resolvedType == MessageType.AUDIO) null else msg.mediaBase64
                val safeDurationMs = msg.durationMs?.let { dur ->
                    if (resolvedType == MessageType.AUDIO) dur.coerceIn(0L, 120_000L) else dur.coerceIn(0L, 3_600_000L)
                }
                val res = chatRepository.sendMessage(
                    chat = targetChat,
                    senderName = senderName,
                    type = resolvedType,
                    text = msg.text,
                    mediaBase64 = safeMediaBase64,
                    mediaUrl = msg.mediaUrl,
                    storagePath = msg.storagePath,
                    uploadStatus = msg.uploadStatus,
                    deliveryStatus = "SENT",
                    thumbnailBase64 = msg.thumbnailBase64,
                    thumbnailUrl = msg.thumbnailUrl,
                    thumbnailStoragePath = msg.thumbnailStoragePath,
                    width = msg.width,
                    height = msg.height,
                    fileName = msg.fileName,
                    mimeType = msg.mimeType,
                    fileSizeBytes = msg.fileSizeBytes?.takeIf { it > 0L }
                        ?: if (!msg.mediaUrl.isNullOrBlank()) 1L else null,
                    durationMs = safeDurationMs,
                    waveform = msg.waveform,
                    forwardedFrom = msg.senderName.ifBlank { "مستخدم" },
                    pollQuestion = msg.pollQuestion,
                    pollOptions = msg.pollOptions,
                    pollAnonymous = msg.pollAnonymous,
                    pollMultiChoice = msg.pollMultiChoice,
                    locationLat = msg.locationLat,
                    locationLng = msg.locationLng,
                    locationLabel = msg.locationLabel,
                    isOnline = isOnline.value,
                )
                if (res.isSuccess) forwardedCount++
            }
            _selectedMessageIds.value = emptySet()
            if (forwardedCount > 0) {
                _events.emit("تمت إعادة التوجيه إلى $targetTitle")
            }
        }
    }

    fun onComposerTextChanged(text: String) {
        if (!isOnline.value) return
        val now = System.currentTimeMillis()
        if (text.isNotBlank()) {
            if (!isLocallyTyping || now - lastTypingSentAt > 2500L) {
                lastTypingSentAt = now
                isLocallyTyping = true
                viewModelScope.launch { chatRepository.setTypingStatus(chatId, true) }
            }
            typingClearJob?.cancel()
            typingClearJob = viewModelScope.launch {
                delay(4000L)
                if (isLocallyTyping) {
                    isLocallyTyping = false
                    lastTypingSentAt = 0L
                    if (isOnline.value) {
                        chatRepository.setTypingStatus(chatId, false)
                    }
                }
            }
        } else {
            clearTypingNow()
        }
    }

    fun clearTypingNow() {
        typingClearJob?.cancel()
        typingClearJob = null
        lastTypingSentAt = 0L
        if (isLocallyTyping) {
            isLocallyTyping = false
            if (isOnline.value) {
                viewModelScope.launch { chatRepository.setTypingStatus(chatId, false) }
            }
        }
    }

    fun toggleMuteCurrentChat() = moderationDelegate.toggleMuteCurrentChat()
    fun toggleBlockPeer(peerId: String) = moderationDelegate.toggleBlockPeer(peerId)
    fun submitReport(targetId: String, targetType: String, reason: String, onDone: () -> Unit = {}) =
        moderationDelegate.submitReport(targetId, targetType, reason, onDone)
    fun updateGroupDetails(title: String, description: String, onSaved: () -> Unit) =
        moderationDelegate.updateGroupDetails(title, description, onSaved)
    fun updateGroupPermissions(sendMessages: Boolean, createPolls: Boolean, addMembers: Boolean) =
        moderationDelegate.updateGroupPermissions(sendMessages, createPolls, addMembers)
    fun toggleMemberAdmin(memberId: String) = moderationDelegate.toggleMemberAdmin(memberId)
    fun regenerateInviteCode() = moderationDelegate.regenerateInviteCode()
    fun leaveChatOrChannel(onLeft: () -> Unit) = moderationDelegate.leaveChatOrChannel(onLeft)
    fun addGroupMember(peer: DirectoryUser) = moderationDelegate.addGroupMember(peer)
    fun removeGroupMember(memberId: String) = moderationDelegate.removeGroupMember(memberId)

    fun markMessagesDelivered(chat: Chat, messages: List<Message>) {
        if (currentUserId !in chat.participantIds) return
        val undelivered = messages.filter {
            it.id.isNotBlank() &&
                !it.deleted &&
                it.senderId != currentUserId &&
                currentUserId !in it.deliveredTo &&
                it.id !in submittedDeliveredIds
        }
        if (undelivered.isEmpty()) return
        val ids = undelivered.map { it.id }
        val idSet = ids.toSet()
        submittedDeliveredIds.addAll(ids)
        viewModelScope.launch {
            try {
                val res = chatRepository.markMessagesDelivered(chat.id, undelivered)
                if (res.isFailure) submittedDeliveredIds.removeAll(idSet)
            } catch (e: CancellationException) {
                submittedDeliveredIds.removeAll(idSet)
                throw e
            } catch (_: Exception) {
                submittedDeliveredIds.removeAll(idSet)
            }
        }
    }

    fun markMessagesAsRead(chat: Chat, messages: List<Message>) {
        if (currentUserId !in chat.participantIds) return
        val hasUnreadBadge = chat.unreadCountFor(currentUserId) > 0 && !clearingUnreadInFlight
        val sendReceipts = currentUserProfile.value?.readReceiptsEnabled ?: true
        val unreadMsgs = if (sendReceipts) {
            messages.filter {
                it.id.isNotBlank() &&
                    !it.deleted &&
                    currentUserId !in it.readBy &&
                    it.id !in submittedReadIds
            }
        } else {
            emptyList()
        }
        if (!hasUnreadBadge && unreadMsgs.isEmpty()) return
        val ids = unreadMsgs.map { it.id }
        val idSet = ids.toSet()
        submittedReadIds.addAll(ids)
        if (hasUnreadBadge) clearingUnreadInFlight = true
        viewModelScope.launch {
            try {
                val res = chatRepository.markChatAsRead(chat, unreadMsgs, sendReadReceipts = sendReceipts)
                if (res.isFailure) submittedReadIds.removeAll(idSet)
            } catch (e: CancellationException) {
                submittedReadIds.removeAll(idSet)
                throw e
            } catch (_: Exception) {
                submittedReadIds.removeAll(idSet)
            } finally {
                clearingUnreadInFlight = false
            }
        }
    }

    fun retryMessageSend(message: Message) = outboxCoordinator.retryMessageSend(message)
    fun dismissOrCancelPendingMessage(messageId: String) = outboxCoordinator.dismissOrCancelPendingMessage(messageId)
    fun retryOutboxMessage(item: OutboxMessage) = outboxCoordinator.retryOutboxMessage(item)
    fun cancelOutboxMessage(outboxId: String) = outboxCoordinator.cancelOutboxMessage(outboxId)
    fun stagePickedMediaUris(uris: List<Uri>, forcedKind: MediaAttachmentKind? = null) =
        outboxCoordinator.stagePickedMediaUris(uris, forcedKind)
    fun removeStagedAttachment(localId: String) = outboxCoordinator.removeStagedAttachment(localId)
    fun clearStagedAttachments(deleteFiles: Boolean = true) = outboxCoordinator.clearStagedAttachments(deleteFiles)
    fun sendStagedMediaAttachments(caption: String, ephemeral: Boolean = false, onQueuedAll: () -> Unit = {}) {
        outboxCoordinator.sendStagedMediaAttachments(caption, ephemeral, onQueuedAll)
    }

    override fun onCleared() {
        super.onCleared()
        typingClearJob?.cancel()
        typingClearJob = null
        lastTypingSentAt = 0L
        if (isLocallyTyping) {
            isLocallyTyping = false
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                runCatching { chatRepository.setTypingStatus(chatId, false) }
            }
        }
        outboxCoordinator.cleanupStagedFilesOnClear()
    }

    fun sendText(text: String, onResult: (Boolean) -> Unit = {}) {
        val cleanText = text.trim().take(4000)
        if (cleanText.isEmpty()) {
            onResult(false)
            return
        }
        val reply = _replyingTo.value
        val replyId = reply?.id?.takeIf { it.isNotBlank() }
        val replyPrev = reply?.let { buildReplyPreview(it) }
        val clientMsgId = "msg_${UUID.randomUUID().toString().replace("-", "").take(20)}"
        val senderName = currentUserProfile.value?.displayName ?: "مستخدم وصال"
        val activeChatCached = (chatState.value as? UiState.Success)?.data
        outboxCoordinator.addOptimisticMessage(
            Message(
                id = clientMsgId,
                messageId = clientMsgId,
                chatId = chatId,
                senderId = currentUserId,
                senderName = senderName,
                participantIds = activeChatCached?.participantIds ?: emptyList(),
                type = MessageType.TEXT.name,
                text = cleanText,
                deliveryStatus = "SENDING",
                replyToId = replyId,
                replyPreview = replyPrev,
                deliveredTo = listOf(currentUserId).filter { it.isNotBlank() },
                readBy = listOf(currentUserId).filter { it.isNotBlank() },
                createdAt = Timestamp.now(),
                pendingSync = true,
            )
        )
        _replyingTo.value = null
        themePreferencesRepository?.let { repo -> viewModelScope.launch { repo.clearChatDraft(chatId) } }
        onResult(true)
        clearTypingNow()
        viewModelScope.launch {
            outboxCoordinator.enqueueAndDispatchOutbox(
                type = MessageType.TEXT,
                text = cleanText,
                replyToId = replyId,
                replyPreview = replyPrev,
                clearReplyAndDraftOnQueue = true,
                preallocatedId = clientMsgId,
                onQueued = {},
            )
        }
    }

    fun sendThreadReply(replyTo: Message, text: String, onResult: (Boolean) -> Unit = {}) {
        val cleanText = text.trim().take(4000)
        if (cleanText.isEmpty()) {
            onResult(false)
            return
        }
        val replyId = replyTo.id.takeIf { it.isNotBlank() }
        val replyPrev = buildReplyPreview(replyTo)
        val clientMsgId = "msg_${UUID.randomUUID().toString().replace("-", "").take(20)}"
        val senderName = currentUserProfile.value?.displayName ?: "مستخدم وصال"
        val activeChatCached = (chatState.value as? UiState.Success)?.data
        outboxCoordinator.addOptimisticMessage(
            Message(
                id = clientMsgId,
                messageId = clientMsgId,
                chatId = chatId,
                senderId = currentUserId,
                senderName = senderName,
                participantIds = activeChatCached?.participantIds ?: emptyList(),
                type = MessageType.TEXT.name,
                text = cleanText,
                deliveryStatus = "SENDING",
                replyToId = replyId,
                replyPreview = replyPrev,
                deliveredTo = listOf(currentUserId).filter { it.isNotBlank() },
                readBy = listOf(currentUserId).filter { it.isNotBlank() },
                createdAt = Timestamp.now(),
                pendingSync = true,
            )
        )
        onResult(true)
        clearTypingNow()
        viewModelScope.launch {
            outboxCoordinator.enqueueAndDispatchOutbox(
                type = MessageType.TEXT,
                text = cleanText,
                replyToId = replyId,
                replyPreview = replyPrev,
                clearReplyAndDraftOnQueue = false,
                preallocatedId = clientMsgId,
                onQueued = {},
            )
        }
    }

    fun sendImage(base64: String, caption: String = "", ephemeral: Boolean = false) {
        val reply = _replyingTo.value
        viewModelScope.launch {
            outboxCoordinator.setMediaSending(true)
            outboxCoordinator.enqueueAndDispatchOutbox(
                type = MessageType.IMAGE,
                text = caption,
                mediaBase64 = base64,
                replyToId = reply?.id?.takeIf { it.isNotBlank() },
                replyPreview = reply?.let { buildReplyPreview(it) },
                ephemeral = ephemeral,
                clearReplyAndDraftOnQueue = true,
            )
            outboxCoordinator.setMediaSending(false)
        }
    }

    fun sendVideo(
        videoBase64: String,
        thumbnailBase64: String,
        durationMs: Long,
        caption: String = "",
        ephemeral: Boolean = false,
    ) {
        val reply = _replyingTo.value
        viewModelScope.launch {
            outboxCoordinator.setMediaSending(true)
            outboxCoordinator.enqueueAndDispatchOutbox(
                type = MessageType.VIDEO,
                text = caption,
                mediaBase64 = videoBase64,
                thumbnailBase64 = thumbnailBase64,
                mimeType = "video/mp4",
                durationMs = durationMs,
                replyToId = reply?.id?.takeIf { it.isNotBlank() },
                replyPreview = reply?.let { buildReplyPreview(it) },
                ephemeral = ephemeral,
                clearReplyAndDraftOnQueue = true,
            )
            outboxCoordinator.setMediaSending(false)
        }
    }

    fun sendPoll(question: String, options: List<String>, anonymous: Boolean, multiChoice: Boolean) {
        clearTypingNow()
        viewModelScope.launch {
            outboxCoordinator.enqueueAndDispatchOutbox(
                type = MessageType.POLL,
                text = question,
                pollQuestion = question,
                pollOptions = options,
                pollAnonymous = anonymous,
                pollMultiChoice = multiChoice,
            )
        }
    }

    fun sendVoice(base64: String, durationMs: Long, waveform: List<Long>, ephemeral: Boolean = false) {
        viewModelScope.launch {
            val ctx = appContext
            if (ctx == null || base64.isBlank()) {
                _events.emit("تعذر العثور على ملف التسجيل الصوتي؛ يرجى إعادة التسجيل")
                return@launch
            }
            val stagedFile = withContext(Dispatchers.IO) {
                runCatching {
                    val dir = File(ctx.cacheDir, "voice_recordings").apply { mkdirs() }
                    val target = File(dir, "voice_staged_${System.currentTimeMillis()}.m4a")
                    val raw = java.io.ByteArrayInputStream(base64.trim().toByteArray(Charsets.US_ASCII))
                    com.example.data.media.MediaCompressor.writeStreamAtomicallyToFile(target) { out ->
                        android.util.Base64InputStream(raw, android.util.Base64.DEFAULT).use { decoded ->
                            com.example.data.media.MediaCompressor.streamCopyWithCancellation(decoded, out, bufferSize = 16 * 1024)
                        }
                    }.getOrThrow().takeIf { it.exists() && it.length() > 0L }
                }.getOrNull()
            }
            if (stagedFile == null || !stagedFile.exists() || stagedFile.length() <= 0L) {
                _events.emit("تعذر تجهيز ملف البصمة الصوتية للرفع السحابي")
                return@launch
            }
            sendVoiceFile(
                localFilePath = stagedFile.absolutePath,
                durationMs = durationMs,
                waveform = waveform,
                fileSizeBytes = stagedFile.length(),
                ephemeral = ephemeral,
            )
        }
    }

    fun sendVoiceFile(
        localFilePath: String,
        durationMs: Long,
        waveform: List<Long>,
        fileSizeBytes: Long,
        ephemeral: Boolean = false,
    ) {
        val reply = _replyingTo.value
        clearTypingNow()
        viewModelScope.launch {
            outboxCoordinator.setMediaSending(true)
            outboxCoordinator.enqueueAndDispatchOutbox(
                type = MessageType.AUDIO,
                text = "",
                localFilePath = localFilePath,
                mimeType = "audio/mp4",
                fileSizeBytes = fileSizeBytes,
                durationMs = durationMs,
                waveform = waveform,
                replyToId = reply?.id?.takeIf { it.isNotBlank() },
                replyPreview = reply?.let { buildReplyPreview(it) },
                ephemeral = ephemeral,
                clearReplyAndDraftOnQueue = true,
            )
            outboxCoordinator.setMediaSending(false)
        }
    }

    fun sendLocation(lat: Double, lng: Double, label: String) {
        val reply = _replyingTo.value
        clearTypingNow()
        val cleanLabel = label.trim().ifBlank {
            String.format(java.util.Locale.US, "%.5f, %.5f", lat, lng)
        }
        viewModelScope.launch {
            outboxCoordinator.enqueueAndDispatchOutbox(
                type = MessageType.LOCATION,
                text = cleanLabel,
                replyToId = reply?.id?.takeIf { it.isNotBlank() },
                replyPreview = reply?.let { buildReplyPreview(it) },
                locationLat = lat,
                locationLng = lng,
                locationLabel = cleanLabel,
                clearReplyAndDraftOnQueue = true,
            )
        }
    }

    fun markEphemeralRevealed(message: Message) {
        if (!message.ephemeral || message.senderId == currentUserId) return
        viewModelScope.launch { chatRepository.markEphemeralRevealed(chatId, message) }
    }

    fun createGroupActivity(type: GroupActivityType, title: String, description: String, scheduledAtMillis: Long?) =
        moderationDelegate.createGroupActivity(type, title, description, scheduledAtMillis)

    fun rsvpGroupActivity(activity: GroupActivity, response: RsvpResponse) =
        moderationDelegate.rsvpGroupActivity(activity, response)

    fun toggleGroupActivityTask(activity: GroupActivity) =
        moderationDelegate.toggleGroupActivityTask(activity)

    fun deleteGroupActivity(activityId: String) =
        moderationDelegate.deleteGroupActivity(activityId)

    fun sendFile(base64: String, fileName: String, mimeType: String, fileSizeBytes: Long) {
        val reply = _replyingTo.value
        viewModelScope.launch {
            outboxCoordinator.setMediaSending(true)
            outboxCoordinator.enqueueAndDispatchOutbox(
                type = MessageType.FILE,
                text = "",
                mediaBase64 = base64,
                fileName = fileName,
                mimeType = mimeType,
                fileSizeBytes = fileSizeBytes,
                replyToId = reply?.id?.takeIf { it.isNotBlank() },
                replyPreview = reply?.let { buildReplyPreview(it) },
                clearReplyAndDraftOnQueue = true,
            )
            outboxCoordinator.setMediaSending(false)
        }
    }

    fun sendStagedFile(staged: StagedChatFile) {
        val ownerOk = (staged.ownerUid.isBlank() || staged.ownerUid == currentUserId) &&
            com.example.data.media.ChatMediaManager.isPathOwnedByAccount(
                filePath = staged.stagedFilePath,
                ownerUid = currentUserId,
                allowLegacyFlat = staged.ownerUid.isBlank(),
            )
        if (!ownerOk) {
            viewModelScope.launch {
                _events.emit("تعذر إرسال ملف لا يخص الحساب الحالي")
            }
            return
        }
        val reply = _replyingTo.value
        clearTypingNow()
        viewModelScope.launch {
            outboxCoordinator.setMediaSending(true)
            try {
                var queuedResult: Boolean? = null
                outboxCoordinator.enqueueAndDispatchOutbox(
                    type = MessageType.FILE,
                    text = "",
                    localFilePath = staged.stagedFilePath,
                    fileName = staged.fileName,
                    mimeType = staged.mimeType,
                    fileSizeBytes = staged.fileSizeBytes,
                    replyToId = reply?.id?.takeIf { it.isNotBlank() },
                    replyPreview = reply?.let { buildReplyPreview(it) },
                    clearReplyAndDraftOnQueue = true,
                    onQueued = { queued -> queuedResult = queued },
                )
                if (queuedResult == false) {
                    com.example.data.media.ChatMediaManager.cleanupStagedFilesIfUnreferenced(
                        stagedFilePath = staged.stagedFilePath,
                        thumbnailFilePath = null,
                        protectedPaths = outboxCoordinator.protectedStagedPaths(),
                    )
                }
            } finally {
                outboxCoordinator.setMediaSending(false)
            }
        }
    }

    fun deleteMessage(messageId: String) {
        viewModelScope.launch {
            chatRepository.softDeleteMessage(chatId, messageId)
                .onFailure { err -> _events.emit(err.localizedMessage ?: "تعذر حذف الرسالة") }
        }
    }

    fun initiateCall(callType: CallType, onCallCreated: (String) -> Unit) {
        viewModelScope.launch {
            val chat = resolveActiveChat()
            if (chat == null) {
                _events.emit("تعذر تحميل المحادثة لبدء المكالمة")
                return@launch
            }
            val peerId = chat.peerId(currentUserId)
            if (peerId == null) {
                _events.emit("المكالمات المباشرة متاحة في المحادثات الفردية")
                return@launch
            }
            val blockedIds = currentUserProfile.value?.blockedUserIds ?: emptyList()
            if (peerId in blockedIds) {
                _events.emit("قم بإلغاء حظر جهة الاتصال أولاً لإجراء مكالمة")
                return@launch
            }
            val myName = currentUserProfile.value?.displayName ?: "مستخدم وصال"
            val peerName = chat.displayTitle(currentUserId, directoryMap.value)
            callRepository.startCall(myName, peerId, peerName, callType)
                .onSuccess { callId -> onCallCreated(callId) }
                .onFailure { err -> _events.emit(err.localizedMessage ?: "تعذر بدء المكالمة") }
        }
    }

    fun initiateCallForPeer(peer: DirectoryUser, callType: CallType, onCallCreated: (String) -> Unit) {
        val blockedIds = currentUserProfile.value?.blockedUserIds ?: emptyList()
        if (peer.uid in blockedIds) {
            viewModelScope.launch { _events.emit("قم بإلغاء حظر جهة الاتصال أولاً لإجراء مكالمة") }
            return
        }
        val myName = currentUserProfile.value?.displayName ?: "مستخدم وصال"
        viewModelScope.launch {
            callRepository.startCall(myName, peer.uid, peer.displayName, callType)
                .onSuccess { callId -> onCallCreated(callId) }
                .onFailure { err -> _events.emit(err.localizedMessage ?: "تعذر بدء المكالمة") }
        }
    }

    fun initiateGroupCall(callType: CallType, onCallCreated: (String) -> Unit) {
        val chat = (chatState.value as? UiState.Success)?.data ?: return
        val blockedIds = currentUserProfile.value?.blockedUserIds?.toSet() ?: emptySet()
        val eligibleParticipants = chat.participantIds.filter { it !in blockedIds }.distinct()
        if (eligibleParticipants.size < 2) {
            viewModelScope.launch { _events.emit("يجب وجود عضو آخر غير محظور لبدء مكالمة جماعية") }
            return
        }
        val myName = currentUserProfile.value?.displayName ?: "مستخدم وصال"
        val chatTitle = chat.displayTitle(currentUserId, directoryMap.value)
        viewModelScope.launch {
            callRepository.startGroupCall(
                callerName = myName,
                chatId = chat.id,
                chatTitle = chatTitle,
                participantIds = eligibleParticipants,
                callType = callType,
            )
                .onSuccess { callId -> onCallCreated(callId) }
                .onFailure { err -> _events.emit(err.localizedMessage ?: "تعذر بدء المكالمة الجماعية") }
        }
    }

    fun buildReplyPreview(message: Message): String {
        val content = when {
            message.ephemeral -> "✨ وسائط مؤقتة"
            message.resolvedType() == MessageType.TEXT -> message.text
            message.resolvedType() == MessageType.IMAGE -> "📷 صورة"
            message.resolvedType() == MessageType.VIDEO -> "🎬 فيديو"
            message.resolvedType() == MessageType.AUDIO -> "🎤 رسالة صوتية"
            message.resolvedType() == MessageType.FILE -> "📎 ${message.fileName ?: "ملف"}"
            message.resolvedType() == MessageType.POLL -> "📊 ${message.pollQuestion ?: "استطلاع"}"
            message.resolvedType() == MessageType.LOCATION -> "📍 ${message.locationLabel ?: "موقع مشارَك"}"
            message.resolvedType() == MessageType.SYSTEM -> message.text
            else -> message.text
        }
        return "${message.senderName}: $content".take(150)
    }
}

internal fun mergeChatMessagesForDisplay(
    older: List<Message>,
    live: List<Message>,
    restored: List<Message>,
    optimistic: List<Message>,
    outbox: List<com.example.data.model.OutboxMessage>,
    currentUserId: String,
    senderDisplay: String,
    activeParticipants: List<String>,
): List<Message> {
    val committedKeys = HashSet<String>()
    val serverCommittedKeys = HashSet<String>()
    older.forEach { msg ->
        if (msg.id.isNotBlank()) {
            committedKeys.add(msg.id)
            serverCommittedKeys.add(msg.id)
        }
        msg.messageId?.takeIf { it.isNotBlank() }?.let {
            committedKeys.add(it)
            serverCommittedKeys.add(it)
        }
    }
    live.forEach { msg ->
        if (msg.id.isNotBlank()) {
            committedKeys.add(msg.id)
            if (!msg.pendingSync) serverCommittedKeys.add(msg.id)
        }
        msg.messageId?.takeIf { it.isNotBlank() }?.let {
            committedKeys.add(it)
            if (!msg.pendingSync) serverCommittedKeys.add(it)
        }
    }

    val merged = LinkedHashMap<String, Message>()
    restored.forEach { r ->
        val key = r.effectiveMessageId()
        if (key.isNotBlank() && !r.deleted && key !in committedKeys && r.id !in committedKeys) {
            merged[key] = r
        }
    }
    older.forEach { if (it.id.isNotBlank()) merged[it.effectiveMessageId()] = it }
    live.forEach { if (it.id.isNotBlank()) merged[it.effectiveMessageId()] = it }

    outbox.forEach { ob ->
        if (ob.id.isNotBlank() && ob.id !in serverCommittedKeys) {
            val existing = merged[ob.id]
            val existingIsFailed = existing != null && (
                !existing.sendFailedError.isNullOrBlank() || existing.deliveryStatus == "FAILED"
                )
            val obIsFailed = ob.status.equals("FAILED", ignoreCase = true) ||
                !ob.lastError.isNullOrBlank()
            if (existing == null || (!existingIsFailed && (existing.pendingSync || obIsFailed))) {
                merged[ob.id] = ob.toPendingChatMessage(
                    senderId = currentUserId,
                    senderName = senderDisplay,
                    participantIds = activeParticipants,
                )
            }
        }
    }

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

    return merged.values.sortedWith(
        compareBy<Message> { msg ->
            val isUnsent = msg.pendingSync ||
                msg.deliveryStatus == "SENDING" ||
                msg.deliveryStatus == "PENDING" ||
                msg.deliveryStatus == "QUEUED" ||
                msg.deliveryStatus == "FAILED" ||
                !msg.sendFailedError.isNullOrBlank()
            if (isUnsent) 1 else 0
        }
            .thenBy { it.createdAt?.toDate()?.time ?: Long.MAX_VALUE }
            .thenBy { it.id }
    )
}
