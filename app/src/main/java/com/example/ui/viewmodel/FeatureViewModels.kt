package com.example.ui.viewmodel

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.firestore.extractRootFirestoreMessage
import com.example.data.model.AppNotification
import com.example.data.model.AppNotificationType
import com.example.data.model.AuthorStatusGroup
import com.example.data.model.BookmarkedMessage
import com.example.data.model.CallStatus
import com.example.data.model.CallType
import com.example.data.model.Chat
import com.example.data.model.ChatType
import com.example.data.model.ContactRecord
import com.example.data.model.ContactRequest
import com.example.data.model.ContactRequestStatus
import com.example.data.model.DirectoryUser
import com.example.data.model.Message
import com.example.data.model.MessageType
import com.example.data.model.PresenceStatus
import com.example.data.model.PrivateUser
import com.example.data.model.StatusItem
import com.example.data.model.UiState
import com.example.data.preferences.ThemePreferencesRepository
import com.example.data.repository.AuthRepository
import com.example.data.repository.CallRepository
import com.example.data.repository.ChatRepository
import com.example.data.repository.StatusRepository
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class ContactProfileViewModel(
    private val chatRepository: ChatRepository,
    private val authRepository: AuthRepository,
    private val statusRepository: StatusRepository,
    private val callRepository: CallRepository,
    val peerId: String,
    val initialChatId: String = "",
    val currentUserId: String,
) : ViewModel() {

    private val _events = MutableSharedFlow<String>()
    val events: SharedFlow<String> = _events.asSharedFlow()

    val currentUserProfile: StateFlow<PrivateUser?> = authRepository.observePrivateProfile(currentUserId)
        .catch { emit(null) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    // Peer directory profile is observed exclusively by exact peerId via peerUser below.

    val peerUser: StateFlow<DirectoryUser?> = if (peerId.isBlank() || currentUserId.isBlank()) {
        MutableStateFlow(null)
    } else {
        chatRepository.observeDirectoryUser(peerId)
            .catch { emit(null) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)
    }

    val allChats: StateFlow<List<Chat>> = chatRepository.observeUserChats(currentUserId)
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val acceptedContacts: StateFlow<List<ContactRecord>> = authRepository.observeContacts(currentUserId)
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val incomingContactRequests: StateFlow<List<ContactRequest>> = authRepository.observeIncomingContactRequests(currentUserId)
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val outgoingContactRequests: StateFlow<List<ContactRequest>> = authRepository.observeOutgoingContactRequests(currentUserId)
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val isAcceptedContact: StateFlow<Boolean> = acceptedContacts
        .map { list -> list.any { it.uid == peerId } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), false)

    val incomingRequestFromPeer: StateFlow<ContactRequest?> = incomingContactRequests
        .map { list -> list.firstOrNull { it.fromUid == peerId } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val outgoingRequestToPeer: StateFlow<ContactRequest?> = outgoingContactRequests
        .map { list -> list.firstOrNull { it.toUid == peerId } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val isBlocked: StateFlow<Boolean> = currentUserProfile
        .map { peerId in (it?.blockedUserIds ?: emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), false)

    val isSavedContact: StateFlow<Boolean> = combine(
        currentUserProfile,
        isAcceptedContact,
    ) { profile, accepted ->
        accepted || peerId in (profile?.savedContactIds ?: emptyList())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), false)

    val mutualGroups: StateFlow<List<Chat>> = allChats
        .map { chats ->
            chats.filter {
                it.resolvedType() == ChatType.GROUP &&
                    currentUserId in it.participantIds &&
                    peerId in it.participantIds
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val resolvedDirectChatId: StateFlow<String> = allChats
        .map { chats ->
            if (initialChatId.isNotBlank()) initialChatId
            else chats.firstOrNull {
                it.resolvedType() == ChatType.DIRECT &&
                    peerId in it.participantIds &&
                    (peerId != currentUserId || it.participantIds.size == 1)
            }?.id.orEmpty()
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), initialChatId)

    val sharedMedia: StateFlow<List<Message>> = resolvedDirectChatId
        .flatMapLatest { chatId ->
            if (chatId.isBlank()) flowOf(emptyList())
            else chatRepository.observeMessages(chatId, currentUserId)
                .map { msgs ->
                    msgs.filter {
                        !it.deleted && it.resolvedType() in listOf(
                            MessageType.IMAGE,
                            MessageType.VIDEO,
                            MessageType.AUDIO,
                            MessageType.FILE,
                        )
                    }.reversed()
                }
                .catch { emit(emptyList()) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val peerStories: StateFlow<AuthorStatusGroup?> = combine(
        statusRepository.observeActiveStatuses(currentUserId).catch { emit(emptyList()) },
        currentUserProfile,
        acceptedContacts,
        peerUser,
    ) { items, profile, accepted, directPeer ->
        val blockedIds = profile?.blockedUserIds?.toSet() ?: emptySet()
        if (peerId in blockedIds) return@combine null
        val contactIds = accepted.map { it.uid }.toSet() + (profile?.savedContactIds ?: emptyList())
        val peerDir = directPeer
        val peerItems = items.filter {
            it.authorId == peerId && it.isVisibleTo(currentUserId, contactIds)
        }
        if (peerItems.isEmpty()) null
        else {
            val first = peerItems.first()
            AuthorStatusGroup(
                authorId = peerId,
                authorName = peerDir?.displayName?.takeIf { it.isNotBlank() } ?: first.authorName,
                authorColorIndex = first.authorColorIndex.toInt(),
                statuses = peerItems,
                hasUnseen = peerItems.any { currentUserId !in it.viewerIds },
                isMuted = peerId in (profile?.mutedStoryAuthorIds ?: emptyList()),
                authorPhotoBase64 = peerDir?.visiblePhotoBase64(),
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    fun openOrCreateDirectChat(onReady: (String) -> Unit) {
        if (peerId.isBlank() || currentUserId.isBlank()) {
            viewModelScope.launch { _events.emit("معرّف المستخدم غير صالح") }
            return
        }
        val target = peerUser.value ?: DirectoryUser(uid = peerId, displayName = "مستخدم وصال")
        val myName = currentUserProfile.value?.displayName ?: "مستخدم وصال"
        viewModelScope.launch {
            chatRepository.getOrCreateDirectChat(myName, target)
                .onSuccess(onReady)
                .onFailure { err -> _events.emit(err.localizedMessage ?: "تعذر فتح المحادثة") }
        }
    }

    fun startCall(callType: CallType, onCallStarted: (String) -> Unit) {
        if (peerId.isBlank() || currentUserId.isBlank()) {
            viewModelScope.launch { _events.emit("معرّف المستخدم غير صالح") }
            return
        }
        if (isBlocked.value) {
            viewModelScope.launch { _events.emit("قم بإلغاء حظر جهة الاتصال أولاً لإجراء مكالمة") }
            return
        }
        val myName = currentUserProfile.value?.displayName ?: "مستخدم وصال"
        val peerName = peerUser.value?.displayName ?: "مستخدم وصال"
        viewModelScope.launch {
            callRepository.startCall(myName, peerId, peerName, callType)
                .onSuccess(onCallStarted)
                .onFailure { err -> _events.emit(err.localizedMessage ?: "تعذر بدء المكالمة") }
        }
    }

    fun toggleSavedContact() {
        if (peerId.isBlank() || currentUserId.isBlank() || peerId == currentUserId) return
        val accepted = isAcceptedContact.value
        val incoming = incomingRequestFromPeer.value
        val outgoing = outgoingRequestToPeer.value
        viewModelScope.launch {
            when {
                accepted -> {
                    authRepository.removeContact(peerId)
                        .onSuccess { _events.emit("تمت الإزالة من جهات الاتصال") }
                        .onFailure { err -> _events.emit(err.localizedMessage ?: "تعذر تحديث جهات الاتصال") }
                }
                incoming != null -> {
                    authRepository.acceptContactRequest(incoming, currentUserProfile.value)
                        .onSuccess { _events.emit("تم قبول طلب التواصل وإضافته لجهات الاتصال") }
                        .onFailure { err -> _events.emit(err.localizedMessage ?: "تعذر قبول الطلب") }
                }
                outgoing != null -> {
                    authRepository.cancelContactRequest(outgoing.id)
                        .onSuccess { _events.emit("تم إلغاء طلب التواصل") }
                        .onFailure { err -> _events.emit(err.localizedMessage ?: "تعذر إلغاء الطلب") }
                }
                else -> {
                    val target = peerUser.value ?: DirectoryUser(uid = peerId, displayName = "مستخدم وصال")
                    authRepository.sendContactRequest(target, currentUserProfile.value)
                        .onSuccess { status ->
                            _events.emit(
                                if (status == ContactRequestStatus.ACCEPTED) "أصبحتما جهتي اتصال"
                                else "تم إرسال طلب التواصل"
                            )
                        }
                        .onFailure { err -> _events.emit(err.localizedMessage ?: "تعذر إرسال طلب التواصل") }
                }
            }
        }
    }

    fun acceptIncomingContactRequest() {
        val incoming = incomingRequestFromPeer.value ?: return
        viewModelScope.launch {
            authRepository.acceptContactRequest(incoming, currentUserProfile.value)
                .onSuccess { _events.emit("تم قبول طلب التواصل") }
                .onFailure { err -> _events.emit(err.localizedMessage ?: "تعذر قبول الطلب") }
        }
    }

    fun rejectIncomingContactRequest() {
        val incoming = incomingRequestFromPeer.value ?: return
        viewModelScope.launch {
            authRepository.rejectContactRequest(incoming.id)
                .onSuccess { _events.emit("تم رفض طلب التواصل") }
                .onFailure { err -> _events.emit(err.localizedMessage ?: "تعذر رفض الطلب") }
        }
    }

    fun toggleBlock() {
        if (peerId.isBlank() || currentUserId.isBlank() || peerId == currentUserId) return
        viewModelScope.launch {
            val current = currentUserProfile.value?.blockedUserIds ?: emptyList()
            authRepository.updateChatPreferenceList("blockedUserIds", peerId, current)
                .onSuccess { blocked ->
                    _events.emit(if (blocked) "تم حظر جهة الاتصال" else "تم إلغاء الحظر")
                }
        }
    }

    fun submitReport(reason: String, onDone: () -> Unit = {}) {
        if (peerId.isBlank() || currentUserId.isBlank()) return
        viewModelScope.launch {
            authRepository.submitReport(peerId, "USER", reason)
                .onSuccess {
                    _events.emit("تم إرسال البلاغ للمراجعة")
                    onDone()
                }
                .onFailure { err -> _events.emit(err.localizedMessage ?: "تعذر إرسال البلاغ") }
        }
    }

    fun markStoryViewed(statusId: String) {
        if (statusId.isBlank() || currentUserId.isBlank()) return
        viewModelScope.launch { statusRepository.markStatusViewed(statusId) }
    }

    fun toggleStoryReaction(status: StatusItem, emoji: String) {
        viewModelScope.launch {
            statusRepository.toggleStoryReaction(status.id, status.reactions, emoji)
        }
    }

    fun replyToStory(
        authorId: String,
        authorName: String,
        storyPreview: String,
        replyText: String,
        onSent: (String) -> Unit,
    ) {
        val cleanReply = replyText.trim()
        if (cleanReply.isEmpty() || authorId == currentUserId) return
        val myName = currentUserProfile.value?.displayName ?: "مستخدم وصال"
        val peer = DirectoryUser(uid = authorId, displayName = authorName)
        viewModelScope.launch {
            chatRepository.getOrCreateDirectChat(myName, peer)
                .onSuccess { chatId ->
                    val chat = chatRepository.observeChat(chatId, currentUserId).firstOrNull()
                        ?: Chat(id = chatId, participantIds = listOf(currentUserId, authorId))
                    chatRepository.sendMessage(
                        chat = chat,
                        senderName = myName,
                        type = MessageType.TEXT,
                        text = cleanReply,
                        replyPreview = "رد على قصة: ${storyPreview.ifBlank { "قصة" }.take(70)}",
                    ).onSuccess {
                        _events.emit("تم إرسال ردك إلى $authorName")
                        onSent(chatId)
                    }
                }
        }
    }
}

class BookmarksAndNotificationsViewModel(
    private val authRepository: AuthRepository,
    chatRepository: ChatRepository,
    callRepository: CallRepository,
    statusRepository: StatusRepository,
    private val themePreferencesRepository: ThemePreferencesRepository,
    val currentUserId: String,
) : ViewModel() {

    private val _events = MutableSharedFlow<String>()
    val events: SharedFlow<String> = _events.asSharedFlow()

    val bookmarksState: StateFlow<UiState<List<BookmarkedMessage>>> = authRepository.observeBookmarks(currentUserId)
        .map<List<BookmarkedMessage>, UiState<List<BookmarkedMessage>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            emit(UiState.Error(extractRootFirestoreMessage(error, "تعذر تحميل الرسائل المميزة بنجمة")))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    private val acceptedContactsFlow = authRepository.observeContacts(currentUserId).catch { emit(emptyList()) }
    private val incomingRequestsFlow = authRepository.observeIncomingContactRequests(currentUserId).catch { emit(emptyList()) }

    private val baseNotificationsFlow = combine(
        chatRepository.observeUserChats(currentUserId).catch { emit(emptyList()) },
        callRepository.observeCalls(currentUserId).catch { emit(emptyList()) },
        statusRepository.observeActiveStatuses(currentUserId).catch { emit(emptyList()) },
        authRepository.observeUserNotifications(currentUserId).catch { emit(emptyList()) },
        authRepository.observePrivateProfile(currentUserId).catch { emit(null) },
    ) { chats, calls, statuses, stored, profile ->
        NotificationInputs(chats, calls, statuses, stored, profile)
    }

    private val knownNotificationPeerUidsFlow = combine(
        baseNotificationsFlow,
        acceptedContactsFlow,
        incomingRequestsFlow,
    ) { inputs, accepted, incoming ->
        buildSet {
            accepted.forEach { if (it.uid.isNotBlank() && it.uid != currentUserId) add(it.uid) }
            incoming.forEach { if (it.fromUid.isNotBlank() && it.fromUid != currentUserId) add(it.fromUid) }
            inputs.chats.forEach { chat ->
                chat.peerId(currentUserId)?.takeIf { it.isNotBlank() }?.let { add(it) }
            }
            inputs.calls.forEach { call ->
                call.participantIds.forEach { if (it.isNotBlank() && it != currentUserId) add(it) }
            }
            inputs.statuses.forEach { if (it.authorId.isNotBlank() && it.authorId != currentUserId) add(it.authorId) }
            inputs.stored.forEach { if (it.peerId.isNotBlank() && it.peerId != currentUserId) add(it.peerId) }
        }
    }.distinctUntilChanged()

    private val directoryMap = chatRepository
        .observeDirectoryUsersByIds(knownNotificationPeerUidsFlow, currentUserId)
        .catch { emit(emptyMap()) }

    val notificationsState: StateFlow<UiState<List<AppNotification>>> = combine(
        baseNotificationsFlow,
        acceptedContactsFlow,
        incomingRequestsFlow,
        directoryMap,
        themePreferencesRepository.readNotificationIdsFlow,
    ) { inputs, acceptedContacts, incomingRequests, dirMap, localReadIds ->
        val profile = inputs.profile
        val blockedIds = profile?.blockedUserIds?.toSet() ?: emptySet()
        val mutedChatIds = profile?.mutedChatIds?.toSet() ?: emptySet()
        val contactIds = acceptedContacts.map { it.uid }.toSet() + (profile?.savedContactIds ?: emptyList())
        val list = mutableListOf<AppNotification>()

        // 0. Pending contact requests
        incomingRequests.filter { it.fromUid !in blockedIds }.forEach { req ->
            val id = "contact_req_${req.id}"
            val handle = req.fromUsername?.takeIf { it.isNotBlank() }?.let { " (@$it)" }.orEmpty()
            list.add(
                AppNotification(
                    id = id,
                    type = AppNotificationType.GROUP_INVITE.name,
                    title = "طلب تواصل جديد من ${req.fromName}$handle",
                    body = "افتح ملفه الشخصي أو جهات الاتصال للقبول أو الرفض",
                    peerId = req.fromUid,
                    read = id in localReadIds,
                    createdAt = req.updatedAt ?: req.createdAt,
                    timestampMillis = (req.updatedAt ?: req.createdAt)?.toDate()?.time ?: 0L,
                )
            )
        }

        // 1. Unread conversations
        inputs.chats.forEach { chat ->
            val peerId = chat.peerId(currentUserId)
            val unread = chat.unreadCountFor(currentUserId)
            if (unread > 0 && chat.id !in mutedChatIds && (peerId == null || peerId !in blockedIds)) {
                val id = "chat_${chat.id}"
                list.add(
                    AppNotification(
                        id = id,
                        type = AppNotificationType.MESSAGE.name,
                        title = chat.displayTitle(currentUserId, dirMap),
                        body = "$unread رسالة غير مقروءة • ${chat.lastMessageText.ifBlank { "رسالة جديدة" }}",
                        chatId = chat.id,
                        peerId = peerId.orEmpty(),
                        read = id in localReadIds,
                        createdAt = chat.lastMessageAt ?: chat.updatedAt,
                        timestampMillis = (chat.lastMessageAt ?: chat.updatedAt)?.toDate()?.time ?: 0L,
                    )
                )
            }
        }

        // 2. Missed, rejected, cancelled, or active incoming calls
        inputs.calls.take(20).forEach { call ->
            val isIncoming = call.calleeId == currentUserId
            val peerId = if (isIncoming) call.callerId else call.calleeId
            val st = call.resolvedStatus()
            if (peerId !in blockedIds && (isIncoming || st.isMissedOrRejected())) {
                val peerName = dirMap[peerId]?.displayName?.takeIf { it.isNotBlank() }
                    ?: if (isIncoming) call.callerName else call.calleeName
                val label = when {
                    st == CallStatus.MISSED -> "مكالمة فائتة"
                    st == CallStatus.REJECTED || st == CallStatus.DECLINED -> "مكالمة مرفوضة"
                    st == CallStatus.CANCELLED -> "مكالمة ملغاة"
                    st == CallStatus.FAILED -> "فشل الاتصال"
                    (st == CallStatus.RINGING || st == CallStatus.INITIATING) && isIncoming ->
                        if (call.resolvedCallType() == CallType.VIDEO) "مكالمة فيديو واردة الآن" else "مكالمة صوتية واردة الآن"
                    call.resolvedCallType() == CallType.VIDEO -> "مكالمة فيديو"
                    else -> "مكالمة صوتية"
                }
                val id = "call_${call.id}"
                list.add(
                    AppNotification(
                        id = id,
                        type = AppNotificationType.CALL.name,
                        title = peerName.ifBlank { "مكالمة وصال" },
                        body = label,
                        peerId = peerId,
                        read = id in localReadIds,
                        createdAt = call.createdAt,
                        timestampMillis = call.createdAt?.toDate()?.time ?: 0L,
                    )
                )
            }
        }

        // 3. Unseen friend stories
        inputs.statuses
            .filter {
                it.authorId != currentUserId &&
                    it.authorId !in blockedIds &&
                    currentUserId !in it.viewerIds &&
                    it.isVisibleTo(currentUserId, contactIds)
            }
            .groupBy { it.authorId }
            .forEach { (authorId, authorStories) ->
                val latest = authorStories.maxByOrNull { it.createdAt?.toDate()?.time ?: 0L } ?: return@forEach
                val authorName = dirMap[authorId]?.displayName?.takeIf { it.isNotBlank() } ?: latest.authorName
                val id = "story_${latest.id}"
                list.add(
                    AppNotification(
                        id = id,
                        type = AppNotificationType.STORY.name,
                        title = "قصة جديدة من $authorName",
                        body = latest.caption?.takeIf { it.isNotBlank() } ?: "شارك تحديثاً جديداً (${authorStories.size})",
                        peerId = authorId,
                        statusId = latest.id,
                        read = id in localReadIds,
                        createdAt = latest.createdAt,
                        timestampMillis = latest.createdAt?.toDate()?.time ?: 0L,
                    )
                )
            }

        // 4. Persisted owner-scoped notification docs
        inputs.stored.forEach { doc ->
            list.add(
                doc.copy(read = doc.read || doc.id in localReadIds)
            )
        }

        UiState.Success(
            list.sortedByDescending { it.effectiveTimeMillis() }
        ) as UiState<List<AppNotification>>
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val unreadNotificationsCount: StateFlow<Int> = notificationsState
        .map { state ->
            when (state) {
                is UiState.Success -> state.data.count { !it.read }
                else -> 0
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), 0)

    fun removeBookmark(bookmarkId: String) {
        viewModelScope.launch {
            authRepository.removeBookmark(bookmarkId)
                .onSuccess { _events.emit("تمت إزالة الرسالة من المفضلة") }
                .onFailure { err -> _events.emit(err.localizedMessage ?: "تعذر إزالة الرسالة") }
        }
    }

    fun markNotificationRead(notification: AppNotification) {
        viewModelScope.launch {
            themePreferencesRepository.markNotificationRead(notification.id)
            if (!notification.id.startsWith("chat_") &&
                !notification.id.startsWith("call_") &&
                !notification.id.startsWith("story_") &&
                !notification.id.startsWith("contact_req_")
            ) {
                authRepository.markUserNotificationRead(notification.id)
            }
        }
    }

    fun markAllNotificationsRead() {
        val current = (notificationsState.value as? UiState.Success)?.data ?: return
        viewModelScope.launch {
            themePreferencesRepository.markAllNotificationsRead(current.map { it.id })
            current.filter {
                !it.read &&
                    !it.id.startsWith("chat_") &&
                    !it.id.startsWith("call_") &&
                    !it.id.startsWith("story_") &&
                    !it.id.startsWith("contact_req_")
            }.forEach { authRepository.markUserNotificationRead(it.id) }
            _events.emit("تم تحديد جميع الإشعارات كمقروءة")
        }
    }
}

private data class NotificationInputs(
    val chats: List<Chat>,
    val calls: List<com.example.data.model.CallRecord>,
    val statuses: List<StatusItem>,
    val stored: List<AppNotification>,
    val profile: PrivateUser?,
)

sealed interface UserProfileSaveState {
    data object Idle : UserProfileSaveState
    data class UploadingAvatar(val progress: Float) : UserProfileSaveState
    data object SavingProfile : UserProfileSaveState
    data class Success(val message: String) : UserProfileSaveState
    data class Error(val message: String) : UserProfileSaveState
}

@OptIn(ExperimentalCoroutinesApi::class)
class UserProfileViewModel(
    private val authRepository: AuthRepository,
    val currentUserId: String,
    private val appContext: Context,
) : ViewModel() {

    private val _events = MutableSharedFlow<String>()
    val events: SharedFlow<String> = _events.asSharedFlow()

    private val _saveState = MutableStateFlow<UserProfileSaveState>(UserProfileSaveState.Idle)
    val saveState: StateFlow<UserProfileSaveState> = _saveState.asStateFlow()

    private val reloadNonce = MutableStateFlow(0)
    private var attemptedAutoRecoveryForNonce = -1

    val profileState: StateFlow<UiState<PrivateUser?>> = reloadNonce
        .flatMapLatest { nonce ->
            if (currentUserId.isBlank()) {
                flowOf(UiState.Error("تعذر تحديد حساب المستخدم الحالي. يرجى إعادة تسجيل الدخول بحساب Google."))
            } else {
                authRepository.observePrivateProfile(currentUserId)
                    .flatMapLatest { user ->
                        if (user != null) {
                            flowOf<UiState<PrivateUser?>>(UiState.Success(user))
                        } else if (attemptedAutoRecoveryForNonce != nonce) {
                            attemptedAutoRecoveryForNonce = nonce
                            flow {
                                emit(UiState.Loading)
                                val recovery = authRepository.recoverProfileForUid(currentUserId)
                                if (recovery.isFailure) {
                                    val err = recovery.exceptionOrNull()
                                    emit(
                                        UiState.Error(
                                            extractRootFirestoreMessage(
                                                err ?: IllegalStateException("تعذر مزامنة الملف الشخصي"),
                                                "تعذر مزامنة الملف الشخصي",
                                            )
                                        )
                                    )
                                } else {
                                    delay(2_200L)
                                    emit(UiState.Success(null))
                                }
                            }
                        } else {
                            flowOf<UiState<PrivateUser?>>(UiState.Success(null))
                        }
                    }
                    .catch { error ->
                        val firestoreError = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>()
                            .firstOrNull()
                        if (firestoreError == null && error is CancellationException) throw error
                        emit(UiState.Error(extractRootFirestoreMessage(error, "تعذر تحميل بيانات الملف الشخصي")))
                    }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    fun retryProfileLoad() {
        reloadNonce.value += 1
    }

    fun saveProfile(
        displayName: String,
        statusBio: String,
        presenceStatus: PresenceStatus,
        customStatusText: String,
        pendingAvatarUri: Uri?,
        clearAvatar: Boolean,
        onSaved: () -> Unit = {},
    ) {
        if (currentUserId.isBlank()) {
            _saveState.value = UserProfileSaveState.Error("يرجى تسجيل الدخول بحساب Google أولاً")
            return
        }
        val currentState = _saveState.value
        if (currentState is UserProfileSaveState.UploadingAvatar || currentState is UserProfileSaveState.SavingProfile) {
            return
        }
        val cleanName = displayName.trim()
        if (cleanName.isEmpty()) {
            _saveState.value = UserProfileSaveState.Error("يرجى إدخال الاسم الظاهر")
            return
        }
        viewModelScope.launch {
            _saveState.value = if (pendingAvatarUri != null) {
                UserProfileSaveState.UploadingAvatar(0f)
            } else {
                UserProfileSaveState.SavingProfile
            }
            authRepository.updateUserProfileWithStorageAvatar(
                displayName = cleanName,
                about = statusBio,
                presenceStatus = presenceStatus,
                customStatusText = customStatusText,
                newAvatarUri = pendingAvatarUri,
                context = appContext,
                clearAvatar = clearAvatar,
                onUploadProgress = { progress ->
                    _saveState.value = if (progress >= 1f) {
                        UserProfileSaveState.SavingProfile
                    } else {
                        UserProfileSaveState.UploadingAvatar(progress)
                    }
                },
            ).onSuccess {
                val msg = "تم تحديث الملف الشخصي وحفظه بنجاح"
                _saveState.value = UserProfileSaveState.Success(msg)
                _events.emit(msg)
                onSaved()
            }.onFailure { err ->
                val msg = err.localizedMessage ?: "تعذر حفظ تحديثات الملف الشخصي"
                _saveState.value = UserProfileSaveState.Error(msg)
                _events.emit(msg)
            }
        }
    }

    fun resetSaveState() {
        _saveState.value = UserProfileSaveState.Idle
    }
}
