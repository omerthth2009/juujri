package com.example.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.firestore.extractRootFirestoreMessage
import com.example.data.model.CallRecord
import com.example.data.model.CallStatus
import com.example.data.model.Chat
import com.example.data.model.ChatSortOrder
import com.example.data.model.ChatType
import com.example.data.model.ContactRecord
import com.example.data.model.ContactRequest
import com.example.data.model.ContactRequestStatus
import com.example.data.model.CustomFolder
import com.example.data.model.DirectoryUser
import com.example.data.model.PrivateUser
import com.example.data.model.UiState
import com.example.data.model.UsernameLookupState
import com.example.data.model.UsernamePolicy
import com.example.data.network.NetworkConnectivityObserver
import com.example.data.preferences.ThemePreferencesRepository
import com.example.data.repository.AuthRepository
import com.example.data.repository.CallRepository
import com.example.data.repository.ChatRepository
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Feature ViewModels and unidirectional UI state holders.
 *
 * Package `com.example.ui.viewmodel` bridges repositories and domain use cases to Compose
 * screens via lifecycle-safe `StateFlow` and `SharedFlow` streams.
 */
enum class ChatFilter {
    ALL,
    PERSONAL,
    UNREAD,
    PINNED,
    GROUPS,
    CHANNELS,
    ARCHIVED
}

enum class CallFilter(val labelAr: String) {
    ALL("الكل"),
    MISSED("فائتة"),
    INCOMING("واردة"),
    OUTGOING("صادرة"),
    AUDIO("صوتية"),
    VIDEO("مرئية"),
}

class HomeViewModel(
    private val chatRepository: ChatRepository,
    private val authRepository: AuthRepository,
    private val callRepository: CallRepository,
    val currentUserId: String,
    private val themePreferencesRepository: ThemePreferencesRepository? = null,
    private val appContext: Context? = null,
) : ViewModel() {

    val isOnline: StateFlow<Boolean> = appContext?.let {
        NetworkConnectivityObserver.observeOnlineStatus(it)
    } ?: MutableStateFlow(true)

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedFilter = MutableStateFlow(ChatFilter.ALL)
    val selectedFilter: StateFlow<ChatFilter> = _selectedFilter.asStateFlow()

    private val _selectedCustomFolderId = MutableStateFlow<String?>(null)
    val selectedCustomFolderId: StateFlow<String?> = _selectedCustomFolderId.asStateFlow()

    private val _sortOrder = MutableStateFlow(ChatSortOrder.RECENT)
    val sortOrder: StateFlow<ChatSortOrder> = _sortOrder.asStateFlow()

    private val _events = MutableSharedFlow<String>()
    val events: SharedFlow<String> = _events.asSharedFlow()

    val currentUserProfile: StateFlow<PrivateUser?> = authRepository.observePrivateProfile(currentUserId)
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            emit(null)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val customFolders: StateFlow<List<CustomFolder>> = currentUserProfile
        .map { profile -> profile?.decodedFolders() ?: emptyList() }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val rawChatsState: StateFlow<UiState<List<Chat>>> = chatRepository.observeUserChats(currentUserId)
        .map<List<Chat>, UiState<List<Chat>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            emit(UiState.Error(extractRootFirestoreMessage(error, "تعذر تحميل المحادثات")))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val allChats: StateFlow<List<Chat>> = rawChatsState
        .map { state -> (state as? UiState.Success)?.data ?: emptyList() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val publicChannels: StateFlow<UiState<List<Chat>>> = chatRepository.observePublicChannels(currentUserId)
        .map<List<Chat>, UiState<List<Chat>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            emit(UiState.Error(extractRootFirestoreMessage(error, "تعذر تحميل القنوات العامة")))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val acceptedContacts: StateFlow<List<ContactRecord>> = authRepository.observeContacts(currentUserId)
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val incomingContactRequests: StateFlow<List<ContactRequest>> = authRepository.observeIncomingContactRequests(currentUserId)
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val outgoingContactRequests: StateFlow<List<ContactRequest>> = authRepository.observeOutgoingContactRequests(currentUserId)
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val _extraDirectoryCache = MutableStateFlow<Map<String, DirectoryUser>>(emptyMap())

    private val _usernameLookupState = MutableStateFlow<UsernameLookupState>(UsernameLookupState.Idle)
    val usernameLookupState: StateFlow<UsernameLookupState> = _usernameLookupState.asStateFlow()
    private var usernameLookupJob: Job? = null
    private var lastLookupNormalized: String? = null

    private val knownPeerUidsFlow = combine(
        currentUserProfile,
        allChats,
        acceptedContacts,
        incomingContactRequests,
        outgoingContactRequests,
    ) { profile, chats, accepted, incoming, outgoing ->
        buildSet {
            accepted.forEach { if (it.uid.isNotBlank() && it.uid != currentUserId) add(it.uid) }
            (profile?.savedContactIds ?: emptyList()).forEach { if (it.isNotBlank() && it != currentUserId) add(it) }
            (profile?.blockedUserIds ?: emptyList()).forEach { if (it.isNotBlank() && it != currentUserId) add(it) }
            incoming.forEach { if (it.fromUid.isNotBlank() && it.fromUid != currentUserId) add(it.fromUid) }
            outgoing.forEach { if (it.toUid.isNotBlank() && it.toUid != currentUserId) add(it.toUid) }
            chats.forEach { chat ->
                chat.participantIds.forEach { pid ->
                    if (pid.isNotBlank() && pid != currentUserId) add(pid)
                }
            }
        }
    }
        .flowOn(Dispatchers.Default)
        .distinctUntilChanged()

    private val scopedDirectoryMap: StateFlow<Map<String, DirectoryUser>> =
        chatRepository.observeDirectoryUsersByIds(knownPeerUidsFlow, currentUserId)
            .catch { emit(emptyMap()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyMap())

    val directoryMap: StateFlow<Map<String, DirectoryUser>> = combine(
        scopedDirectoryMap,
        _extraDirectoryCache,
    ) { scoped, extra ->
        extra + scoped
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyMap())

    val savedContacts: StateFlow<List<DirectoryUser>> = combine(
        currentUserProfile,
        acceptedContacts,
        directoryMap,
    ) { profile, accepted, dirMap ->
        val blocked = profile?.blockedUserIds?.toSet() ?: emptySet()
        val acceptedMap = accepted.associateBy { it.uid }
        val combinedIds = (accepted.map { it.uid } + (profile?.savedContactIds ?: emptyList())).distinct()
        combinedIds
            .filter { it != currentUserId && it !in blocked }
            .mapNotNull { uid ->
                dirMap[uid] ?: acceptedMap[uid]?.let { rec ->
                    DirectoryUser(
                        uid = rec.uid,
                        displayName = rec.displayName,
                        username = rec.username,
                        normalizedUsername = rec.normalizedUsername,
                    )
                }
            }
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val directoryUsers: StateFlow<UiState<List<DirectoryUser>>> = savedContacts
        .map<List<DirectoryUser>, UiState<List<DirectoryUser>>> { UiState.Success(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val recentDiscoveredUsers: StateFlow<List<DirectoryUser>> = MutableStateFlow(emptyList())

    val draftsMap: StateFlow<Map<String, String>> = (themePreferencesRepository?.allDraftsFlow
        ?: MutableStateFlow(emptyMap()))
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyMap())

    val scheduledCountsByChat: StateFlow<Map<String, Int>> = chatRepository.observeScheduledMessages(currentUserId)
        .map { list ->
            list.filter { it.status == "PENDING" }
                .groupingBy { it.chatId }
                .eachCount()
        }
        .flowOn(Dispatchers.Default)
        .catch { emit(emptyMap()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyMap())

    val filteredChats: StateFlow<UiState<List<Chat>>> = combine(
        rawChatsState,
        _searchQuery,
        _selectedFilter,
        _selectedCustomFolderId,
        currentUserProfile,
    ) { state, query, filter, customFolderId, profile ->
        Triple(state, query, Triple(filter, customFolderId, profile))
    }.combine(
        combine(directoryMap, _sortOrder) { dirMap, sort -> dirMap to sort }
    ) { (state, query, meta), (dirMap, sortOrder) ->
        val (filter, customFolderId, profile) = meta
        when (state) {
            is UiState.Loading -> UiState.Loading
            is UiState.Error -> state
            is UiState.Success -> {
                val pinnedIds = profile?.pinnedChatIds?.toSet() ?: emptySet()
                val archivedIds = profile?.archivedChatIds?.toSet() ?: emptySet()
                val folders = profile?.decodedFolders() ?: emptyList()
                val activeCustomFolder = customFolderId?.let { id -> folders.firstOrNull { it.id == id } }
                val q = query.trim().lowercase()
                val filtered = state.data.filter { chat ->
                    val isArchived = chat.id in archivedIds
                    val isPinned = chat.id in pinnedIds
                    val type = chat.resolvedType()
                    val matchesFilter = if (activeCustomFolder != null) {
                        !isArchived && chat.id in activeCustomFolder.chatIds
                    } else {
                        when (filter) {
                            ChatFilter.ALL -> if (q.isNotEmpty()) true else !isArchived
                            ChatFilter.PERSONAL -> !isArchived && type == ChatType.DIRECT
                            ChatFilter.UNREAD -> !isArchived && chat.unreadCountFor(currentUserId) > 0
                            ChatFilter.PINNED -> isPinned
                            ChatFilter.GROUPS -> !isArchived && type == ChatType.GROUP
                            ChatFilter.CHANNELS -> !isArchived && type == ChatType.CHANNEL
                            ChatFilter.ARCHIVED -> isArchived
                        }
                    }
                    val cleanQ = q.removePrefix("@")
                    val peer = chat.peerId(currentUserId)?.let { dirMap[it] }
                    val title = chat.displayTitle(currentUserId, dirMap).lowercase()
                    val preview = chat.lastMessageText.lowercase()
                    val handle = chat.channelHandle?.lowercase().orEmpty()
                    val peerUsername = peer?.username?.lowercase().orEmpty()
                    val peerNormUsername = peer?.normalizedUsername?.lowercase().orEmpty()
                    val matchesSearch = q.isEmpty() ||
                        title.contains(q) ||
                        preview.contains(q) ||
                        handle.contains(cleanQ) ||
                        peerUsername.contains(cleanQ) ||
                        peerNormUsername.contains(cleanQ)
                    matchesFilter && matchesSearch
                }
                val comparator: Comparator<Chat> = when (sortOrder) {
                    ChatSortOrder.RECENT -> compareByDescending<Chat> { it.id in pinnedIds }
                        .thenByDescending { it.lastMessageAt?.toDate()?.time ?: it.createdAt?.toDate()?.time ?: 0L }
                    ChatSortOrder.UNREAD_FIRST -> compareByDescending<Chat> { it.unreadCountFor(currentUserId) > 0 }
                        .thenByDescending { it.unreadCountFor(currentUserId) }
                        .thenByDescending { it.id in pinnedIds }
                        .thenByDescending { it.lastMessageAt?.toDate()?.time ?: it.createdAt?.toDate()?.time ?: 0L }
                    ChatSortOrder.PINNED_FIRST -> compareByDescending<Chat> { it.id in pinnedIds }
                        .thenByDescending { it.unreadCountFor(currentUserId) > 0 }
                        .thenByDescending { it.lastMessageAt?.toDate()?.time ?: it.createdAt?.toDate()?.time ?: 0L }
                    ChatSortOrder.NAME_AZ -> compareByDescending<Chat> { it.id in pinnedIds }
                        .thenBy { it.displayTitle(currentUserId, dirMap).lowercase() }
                }
                UiState.Success(filtered.sortedWith(comparator))
            }
        }
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    private val _dismissedCallIds = MutableStateFlow<Set<String>>(emptySet())

    // Single shared call-records Firestore listener reused by ringing UI and blocked-caller auto-decline.
    private val sharedCallsFlow = callRepository.observeCalls(currentUserId)
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            emit(emptyList())
        }
        .shareIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), replay = 1)

    val incomingRingingCall: StateFlow<CallRecord?> = combine(
        sharedCallsFlow,
        currentUserProfile,
        _dismissedCallIds,
    ) { calls, profile, dismissedIds ->
        val blockedIds = profile?.blockedUserIds?.toSet() ?: emptySet()
        val nowMs = System.currentTimeMillis()
        calls.firstOrNull { call ->
            if (call.groupCall) return@firstOrNull false
            if (call.callerId in blockedIds || call.id in dismissedIds) return@firstOrNull false
            if (call.calleeId != currentUserId) return@firstOrNull false
            val st = call.resolvedStatus()
            if (st != CallStatus.INITIATING && st != CallStatus.RINGING) return@firstOrNull false
            val createdMs = call.createdAt?.toDate()?.time
            createdMs == null || (nowMs - createdMs) <= 120_000L
        }
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    init {
        viewModelScope.launch {
            combine(
                sharedCallsFlow,
                currentUserProfile,
            ) { calls, profile ->
                val blockedIds = profile?.blockedUserIds?.toSet() ?: emptySet()
                calls.filter {
                    it.calleeId == currentUserId &&
                        it.resolvedStatus() == CallStatus.RINGING &&
                        it.callerId in blockedIds
                }
            }.collect { blockedIncoming ->
                blockedIncoming.forEach { call ->
                    callRepository.rejectCall(call.id)
                }
            }
        }
    }

    fun lookupUserByUsername(rawQuery: String, forceRetry: Boolean = false) {
        val cleanKey = UsernamePolicy.normalizeKey(rawQuery)
        if (cleanKey.isEmpty()) {
            clearUsernameLookup()
            return
        }
        if (!UsernamePolicy.looksLikeUsernameQuery(rawQuery)) {
            clearUsernameLookup()
            return
        }
        val currentState = _usernameLookupState.value
        if (!forceRetry) {
            if (usernameLookupJob?.isActive == true && lastLookupNormalized == cleanKey) return
            if (currentState is UsernameLookupState.Found && currentState.normalizedQuery == cleanKey) return
            if (currentState is UsernameLookupState.NotFound && currentState.normalizedQuery == cleanKey) return
        }

        usernameLookupJob?.cancel()
        lastLookupNormalized = cleanKey
        usernameLookupJob = viewModelScope.launch {
            if (!forceRetry) {
                delay(280L)
            }
            _usernameLookupState.value = UsernameLookupState.Searching(cleanKey)
            val result = chatRepository.searchUsersByUsernameQuery(rawQuery, bypassCache = forceRetry)
            if (result is UsernameLookupState.Found) {
                _extraDirectoryCache.value = mapOf(result.user.uid to result.user)
            }
            _usernameLookupState.value = result
        }
    }

    fun clearUsernameLookup() {
        usernameLookupJob?.cancel()
        lastLookupNormalized = null
        _extraDirectoryCache.value = emptyMap()
        _usernameLookupState.value = UsernameLookupState.Idle
    }

    fun toggleSavedContact(peerUid: String) {
        viewModelScope.launch {
            val current = currentUserProfile.value?.savedContactIds ?: emptyList()
            authRepository.toggleSavedContact(peerUid, current)
                .onSuccess { added ->
                    _events.emit(if (added) "تمت إضافة المستخدم إلى جهات الاتصال" else "تمت إزالة المستخدم من جهات الاتصال")
                }
                .onFailure { err ->
                    _events.emit(err.localizedMessage ?: "تعذر تحديث جهات الاتصال")
                }
        }
    }

    fun sendContactRequest(peer: DirectoryUser) {
        viewModelScope.launch {
            authRepository.sendContactRequest(peer, currentUserProfile.value)
                .onSuccess { status ->
                    when (status) {
                        ContactRequestStatus.ACCEPTED -> _events.emit("أصبحتما جهتي اتصال بالفعل")
                        ContactRequestStatus.PENDING -> _events.emit("تم إرسال طلب التواصل إلى ${peer.displayName}")
                        else -> Unit
                    }
                }
                .onFailure { err ->
                    _events.emit(err.localizedMessage ?: "تعذر إرسال طلب التواصل")
                }
        }
    }

    fun acceptContactRequest(request: ContactRequest) {
        viewModelScope.launch {
            authRepository.acceptContactRequest(request, currentUserProfile.value)
                .onSuccess {
                    _events.emit("تم قبول طلب التواصل مع ${request.fromName}")
                }
                .onFailure { err ->
                    _events.emit(err.localizedMessage ?: "تعذر قبول طلب التواصل")
                }
        }
    }

    fun rejectContactRequest(requestId: String) {
        viewModelScope.launch {
            authRepository.rejectContactRequest(requestId)
                .onSuccess { _events.emit("تم رفض طلب التواصل") }
                .onFailure { err -> _events.emit(err.localizedMessage ?: "تعذر رفض الطلب") }
        }
    }

    fun cancelContactRequest(requestId: String) {
        viewModelScope.launch {
            authRepository.cancelContactRequest(requestId)
                .onSuccess { _events.emit("تم إلغاء طلب التواصل") }
                .onFailure { err -> _events.emit(err.localizedMessage ?: "تعذر إلغاء الطلب") }
        }
    }

    fun removeContact(peerUid: String) {
        viewModelScope.launch {
            authRepository.removeContact(peerUid)
                .onSuccess { _events.emit("تمت إزالة جهة الاتصال") }
                .onFailure { err -> _events.emit(err.localizedMessage ?: "تعذر إزالة جهة الاتصال") }
        }
    }

    fun unblockUser(peerUid: String) {
        viewModelScope.launch {
            val current = currentUserProfile.value?.blockedUserIds ?: emptyList()
            authRepository.updateChatPreferenceList("blockedUserIds", peerUid, current)
                .onSuccess { added ->
                    _events.emit(if (added) "تم حظر جهة الاتصال" else "تم إلغاء الحظر")
                }
                .onFailure { err ->
                    _events.emit(err.localizedMessage ?: "تعذر تحديث قائمة الحظر")
                }
        }
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun selectFilter(filter: ChatFilter) {
        _selectedCustomFolderId.value = null
        _selectedFilter.value = filter
    }

    fun selectCustomFolder(folderId: String) {
        _selectedCustomFolderId.value = folderId
    }

    fun setSortOrder(order: ChatSortOrder) {
        _sortOrder.value = order
    }

    fun assignChatToFolder(folderId: String, chatId: String) {
        val current = customFolders.value
        val updated = current.map { f ->
            if (f.id != folderId) f
            else {
                val nextIds = if (chatId in f.chatIds) f.chatIds - chatId else f.chatIds + chatId
                f.copy(chatIds = nextIds.distinct())
            }
        }
        saveCustomFolders(updated)
    }

    fun saveCustomFolders(folders: List<CustomFolder>, onSaved: () -> Unit = {}) {
        viewModelScope.launch {
            authRepository.saveCustomFolders(folders)
                .onSuccess {
                    if (_selectedCustomFolderId.value != null && folders.none { it.id == _selectedCustomFolderId.value }) {
                        _selectedCustomFolderId.value = null
                    }
                    _events.emit("تم تحديث مجلدات الدردشة")
                    onSaved()
                }
                .onFailure { err ->
                    _events.emit(err.localizedMessage ?: "تعذر حفظ المجلدات")
                }
        }
    }

    fun togglePinChat(chatId: String) {
        viewModelScope.launch {
            val current = currentUserProfile.value?.pinnedChatIds ?: emptyList()
            authRepository.updateChatPreferenceList("pinnedChatIds", chatId, current)
                .onSuccess { added ->
                    _events.emit(if (added) "تم تثبيت المحادثة في الأعلى" else "تم إلغاء تثبيت المحادثة")
                }
        }
    }

    fun toggleArchiveChat(chatId: String) {
        viewModelScope.launch {
            val current = currentUserProfile.value?.archivedChatIds ?: emptyList()
            authRepository.updateChatPreferenceList("archivedChatIds", chatId, current)
                .onSuccess { added ->
                    _events.emit(if (added) "تم نقل المحادثة إلى الأرشيف" else "تمت استعادة المحادثة من الأرشيف")
                }
        }
    }

    fun toggleMuteChat(chatId: String) {
        viewModelScope.launch {
            val current = currentUserProfile.value?.mutedChatIds ?: emptyList()
            authRepository.updateChatPreferenceList("mutedChatIds", chatId, current)
                .onSuccess { added ->
                    _events.emit(if (added) "تم كتم إشعارات المحادثة" else "تم تفعيل إشعارات المحادثة")
                }
        }
    }

    fun startDirectChat(peer: DirectoryUser, onChatReady: (String) -> Unit) {
        viewModelScope.launch {
            val myName = currentUserProfile.value?.displayName ?: "مستخدم وصال"
            chatRepository.getOrCreateDirectChat(myName, peer)
                .onSuccess { chatId -> onChatReady(chatId) }
                .onFailure { err ->
                    _events.emit(err.localizedMessage ?: "تعذر بدء المحادثة")
                }
        }
    }

    fun openSavedMessages(onChatReady: (String) -> Unit) {
        val selfPeer = DirectoryUser(
            uid = currentUserId,
            displayName = "الرسائل المحفوظة",
        )
        startDirectChat(selfPeer, onChatReady)
    }

    fun createGroupChat(
        title: String,
        peers: List<DirectoryUser>,
        description: String = "",
        onChatReady: (String) -> Unit,
    ) {
        viewModelScope.launch {
            val myName = currentUserProfile.value?.displayName ?: "مستخدم وصال"
            chatRepository.createGroupChat(myName, title, peers, description)
                .onSuccess { chatId -> onChatReady(chatId) }
                .onFailure { err ->
                    _events.emit(err.localizedMessage ?: "تعذر إنشاء المجموعة")
                }
        }
    }

    fun createChannel(
        title: String,
        description: String,
        handle: String,
        publicChannel: Boolean,
        onChatReady: (String) -> Unit,
    ) {
        viewModelScope.launch {
            val myName = currentUserProfile.value?.displayName ?: "مشرف القناة"
            chatRepository.createChannel(myName, title, description, handle, publicChannel)
                .onSuccess { chatId ->
                    _events.emit("تم إنشاء القناة بنجاح")
                    onChatReady(chatId)
                }
                .onFailure { err ->
                    _events.emit(err.localizedMessage ?: "تعذر إنشاء القناة")
                }
        }
    }

    fun subscribeToChannel(chat: Chat, onChatReady: (String) -> Unit) {
        viewModelScope.launch {
            val myName = currentUserProfile.value?.displayName ?: "مشترك"
            chatRepository.subscribeToChannel(chat, myName)
                .onSuccess { chatId ->
                    _events.emit("تم الاشتراك في ${chat.title}")
                    onChatReady(chatId)
                }
                .onFailure { err ->
                    _events.emit(err.localizedMessage ?: "تعذر الاشتراك في القناة")
                }
        }
    }

    fun joinByInviteCode(code: String, onChatReady: (String) -> Unit) {
        viewModelScope.launch {
            val myName = currentUserProfile.value?.displayName ?: "عضو جديد"
            chatRepository.joinByInviteCode(code, myName)
                .onSuccess { chatId ->
                    _events.emit("تم الانضمام بنجاح")
                    onChatReady(chatId)
                }
                .onFailure { err ->
                    _events.emit(err.localizedMessage ?: "تعذر الانضمام برمز الدعوة")
                }
        }
    }

    fun declineIncomingCall(callId: String) {
        val activeIncoming = incomingRingingCall.value
        _dismissedCallIds.update { it + callId }
        if (activeIncoming?.id == callId && activeIncoming.groupCall) {
            return
        }
        viewModelScope.launch {
            callRepository.rejectCall(callId)
        }
    }

    fun acceptIncomingCall(callId: String, onAccepted: (String) -> Unit) {
        _dismissedCallIds.update { it + callId }
        onAccepted(callId)
    }
}
