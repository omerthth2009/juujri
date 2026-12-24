package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.firestore.extractRootFirestoreMessage
import com.example.data.model.AuthorStatusGroup
import com.example.data.model.Chat
import com.example.data.model.ChatType
import com.example.data.model.ContactRecord
import com.example.data.model.DirectoryUser
import com.example.data.model.MessageType
import com.example.data.model.PrivateUser
import com.example.data.model.StatusBackgroundPreset
import com.example.data.model.StatusItem
import com.example.data.model.StatusType
import com.example.data.model.StoryPrivacy
import com.example.data.model.UiState
import com.example.data.repository.AuthRepository
import com.example.data.repository.ChatRepository
import com.example.data.repository.StatusRepository
import com.google.firebase.firestore.FirebaseFirestoreException
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class StatusViewModel(
    private val statusRepository: StatusRepository,
    private val authRepository: AuthRepository,
    private val chatRepository: ChatRepository,
    val currentUserId: String,
) : ViewModel() {

    private val _events = MutableSharedFlow<String>()
    val events: SharedFlow<String> = _events.asSharedFlow()

    private val _isUploadingStory = MutableStateFlow(false)
    val isUploadingStory: StateFlow<Boolean> = _isUploadingStory.asStateFlow()

    private val _storyUploadProgress = MutableStateFlow(0f)
    val storyUploadProgress: StateFlow<Float> = _storyUploadProgress.asStateFlow()

    private val _storyUploadError = MutableStateFlow<String?>(null)
    val storyUploadError: StateFlow<String?> = _storyUploadError.asStateFlow()

    private var activeStoryUploadJob: kotlinx.coroutines.Job? = null
    private var activeStoryOperationId: String? = null

    fun currentServerNowMillis(): Long = statusRepository.estimatedServerNowMillis()

    fun clearStoryUploadError() {
        _storyUploadError.value = null
    }

    fun cancelStoryUpload() {
        activeStoryOperationId?.let { statusRepository.cancelStatusUpload(it) }
        activeStoryUploadJob?.cancel()
        activeStoryUploadJob = null
        activeStoryOperationId = null
        _isUploadingStory.value = false
        _storyUploadProgress.value = 0f
        viewModelScope.launch { _events.emit("تم إلغاء نشر القصة") }
    }

    val currentUserProfile: StateFlow<PrivateUser?> = authRepository.observePrivateProfile(currentUserId)
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            emit(null)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val acceptedContacts: StateFlow<List<ContactRecord>> = authRepository.observeContacts(currentUserId)
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val permissionNotice: StateFlow<Boolean> = statusRepository.lastAudiencePermissionDenied

    private val activeStatusesResultFlow: SharedFlow<Result<List<StatusItem>>> =
        statusRepository.observeActiveStatuses(currentUserId)
            .map { Result.success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                emit(Result.failure(error))
            }
            .shareIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                replay = 1,
            )

    private val activeStatusesFlow = activeStatusesResultFlow
        .map { it.getOrDefault(emptyList()) }

    private val statusContactUidsFlow = combine(
        acceptedContacts,
        currentUserProfile,
    ) { accepted, profile ->
        buildSet {
            accepted.forEach { if (it.uid.isNotBlank() && it.uid != currentUserId) add(it.uid) }
            (profile?.savedContactIds ?: emptyList()).forEach { if (it.isNotBlank() && it != currentUserId) add(it) }
        }
    }.distinctUntilChanged()

    private val statusDirectoryUidsFlow = combine(
        statusContactUidsFlow,
        activeStatusesFlow,
    ) { contactIds, items ->
        buildSet {
            addAll(contactIds)
            items.forEach { item ->
                if (item.authorId.isNotBlank() && item.authorId != currentUserId) add(item.authorId)
            }
        }
    }.distinctUntilChanged()

    val directoryUsers: StateFlow<List<DirectoryUser>> = chatRepository
        .observeDirectoryUsersByIdsList(statusContactUidsFlow, currentUserId)
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val directoryMap: StateFlow<Map<String, DirectoryUser>> = chatRepository
        .observeDirectoryUsersByIds(statusDirectoryUidsFlow, currentUserId)
        .catch { emit(emptyMap()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyMap())

    private var lastSyncedAudienceSignature: Pair<List<String>, List<String>>? = null

    init {
        viewModelScope.launch {
            combine(
                activeStatusesFlow,
                acceptedContacts,
                currentUserProfile,
            ) { statuses, accepted, profile ->
                val hasOwnActiveStories = statuses.any {
                    it.authorId == currentUserId && it.active && !it.archived
                }
                if (!hasOwnActiveStories || profile == null) {
                    null
                } else {
                    val contacts = (accepted.map { it.uid } + profile.savedContactIds)
                        .filter { it.isNotBlank() }
                        .toSet()
                    val blocked = profile.blockedUserIds
                        .filter { it.isNotBlank() }
                        .toSet()
                    contacts to blocked
                }
            }
                .distinctUntilChanged()
                .collect { payload ->
                    if (payload == null) return@collect
                    val (contacts, blocked) = payload
                    val signature = contacts.sorted() to blocked.sorted()
                    if (signature != lastSyncedAudienceSignature) {
                        statusRepository.syncActiveStoriesAudience(contacts, blocked)
                        lastSyncedAudienceSignature = signature
                    }
                }
        }
    }

    private fun currentContactIds(): Set<String> =
        acceptedContacts.value.map { it.uid }.toSet() +
            (currentUserProfile.value?.savedContactIds ?: emptyList())

    private fun currentBlockedIds(): Set<String> =
        currentUserProfile.value?.blockedUserIds?.toSet() ?: emptySet()

    val statusesState: StateFlow<UiState<List<AuthorStatusGroup>>> = combine(
        activeStatusesResultFlow,
        currentUserProfile,
        directoryUsers,
        acceptedContacts,
    ) { result, profile, dirList, accepted ->
        val err = result.exceptionOrNull()
        if (err != null) {
            return@combine UiState.Error(extractRootFirestoreMessage(err, "Could not load updates")) as UiState<List<AuthorStatusGroup>>
        }
        val items = result.getOrDefault(emptyList())
        val contactIds = accepted.map { it.uid }.toSet() + (profile?.savedContactIds ?: emptyList())
        val dirById = dirList.associateBy { it.uid }
        val mutedAuthors = profile?.mutedStoryAuthorIds?.toSet() ?: emptySet()
        val blockedIds = profile?.blockedUserIds?.toSet() ?: emptySet()
        val visibleItems = items.filter { it.authorId !in blockedIds && it.isVisibleTo(currentUserId, contactIds) }
        val grouped = visibleItems.groupBy { it.authorId }.map { (authorId, list) ->
            val first = list.first()
            val dir = dirById[authorId]
            val unseen = list.any { currentUserId !in it.viewerIds }
            val resolvedName = if (authorId == currentUserId) {
                profile?.displayName?.takeIf { it.isNotBlank() } ?: first.authorName
            } else {
                dir?.displayName?.takeIf { it.isNotBlank() } ?: first.authorName
            }
            val resolvedPhoto = if (authorId == currentUserId) {
                profile?.photoBase64?.takeIf { it.isNotBlank() }
            } else {
                dir?.visiblePhotoBase64()
            }
            AuthorStatusGroup(
                authorId = authorId,
                authorName = resolvedName,
                authorColorIndex = first.authorColorIndex.toInt(),
                statuses = list,
                hasUnseen = unseen,
                isMuted = authorId in mutedAuthors,
                authorPhotoBase64 = resolvedPhoto,
            )
        }.sortedWith(
            compareByDescending<AuthorStatusGroup> { it.authorId == currentUserId }
                .thenBy { it.isMuted }
                .thenByDescending { it.hasUnseen }
        )
        UiState.Success(grouped) as UiState<List<AuthorStatusGroup>>
    }.catch { error ->
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        emit(UiState.Error(extractRootFirestoreMessage(error, "Could not load updates")))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val myArchiveState: StateFlow<UiState<List<StatusItem>>> = statusRepository.observeMyStoryArchive(currentUserId)
        .map<List<StatusItem>, UiState<List<StatusItem>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            emit(UiState.Error(extractRootFirestoreMessage(error, "تعذر تحميل أرشيف القصص")))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    fun postTextStatus(
        text: String,
        backgroundPreset: String = StatusBackgroundPreset.EMERALD.id,
        privacyMode: StoryPrivacy = StoryPrivacy.CONTACTS,
        allowedViewerIds: List<String> = emptyList(),
        excludedViewerIds: List<String> = emptyList(),
        durationHours: Int = 24,
        onDone: () -> Unit,
    ) {
        val myName = currentUserProfile.value?.displayName ?: "مستخدم وصال"
        activeStoryUploadJob?.cancel()
        _storyUploadError.value = null
        activeStoryUploadJob = viewModelScope.launch {
            _isUploadingStory.value = true
            try {
                statusRepository.postTextStatus(
                    authorName = myName,
                    text = text,
                    backgroundPreset = backgroundPreset,
                    privacyMode = privacyMode,
                    contactIds = currentContactIds(),
                    blockedIds = currentBlockedIds(),
                    allowedViewerIds = allowedViewerIds,
                    excludedViewerIds = excludedViewerIds,
                    durationHours = durationHours,
                ).onSuccess {
                    _events.emit("تم نشر الحالة النصية بنجاح")
                    onDone()
                }.onFailure { err ->
                    val msg = err.localizedMessage ?: "تعذر نشر الحالة النصية"
                    _storyUploadError.value = msg
                    _events.emit(msg)
                }
            } finally {
                _isUploadingStory.value = false
                activeStoryUploadJob = null
            }
        }
    }

    fun postImageStatusFile(
        imageFile: File,
        caption: String,
        privacyMode: StoryPrivacy = StoryPrivacy.CONTACTS,
        allowedViewerIds: List<String> = emptyList(),
        excludedViewerIds: List<String> = emptyList(),
        durationHours: Int = 24,
        onDone: () -> Unit,
    ) {
        val myName = currentUserProfile.value?.displayName ?: "مستخدم وصال"
        activeStoryUploadJob?.cancel()
        _storyUploadError.value = null
        val opId = "status_img_${System.currentTimeMillis()}"
        activeStoryOperationId = opId
        activeStoryUploadJob = viewModelScope.launch {
            _isUploadingStory.value = true
            _storyUploadProgress.value = 0.05f
            try {
                statusRepository.postStatusFromFile(
                    authorName = myName,
                    type = StatusType.IMAGE,
                    mediaFile = imageFile,
                    caption = caption,
                    privacyMode = privacyMode,
                    contactIds = currentContactIds(),
                    blockedIds = currentBlockedIds(),
                    allowedViewerIds = allowedViewerIds,
                    excludedViewerIds = excludedViewerIds,
                    durationHours = durationHours,
                    operationId = opId,
                    onProgress = { p -> _storyUploadProgress.value = p },
                ).onSuccess {
                    _events.emit("تم نشر القصة المصورة")
                    onDone()
                }.onFailure { err ->
                    val msg = err.localizedMessage ?: "تعذر نشر الصورة"
                    _storyUploadError.value = msg
                    _events.emit(msg)
                }
            } finally {
                _isUploadingStory.value = false
                _storyUploadProgress.value = 0f
                if (activeStoryOperationId == opId) {
                    activeStoryOperationId = null
                    activeStoryUploadJob = null
                }
            }
        }
    }

    fun postVideoStatusFile(
        videoFile: File,
        thumbnailBase64: String,
        caption: String,
        privacyMode: StoryPrivacy = StoryPrivacy.CONTACTS,
        allowedViewerIds: List<String> = emptyList(),
        excludedViewerIds: List<String> = emptyList(),
        durationHours: Int = 24,
        onDone: () -> Unit,
    ) {
        val myName = currentUserProfile.value?.displayName ?: "مستخدم وصال"
        activeStoryUploadJob?.cancel()
        _storyUploadError.value = null
        val opId = "status_vid_${System.currentTimeMillis()}"
        activeStoryOperationId = opId
        activeStoryUploadJob = viewModelScope.launch {
            _isUploadingStory.value = true
            _storyUploadProgress.value = 0.05f
            try {
                statusRepository.postStatusFromFile(
                    authorName = myName,
                    type = StatusType.VIDEO,
                    mediaFile = videoFile,
                    caption = caption,
                    thumbnailBase64 = thumbnailBase64,
                    privacyMode = privacyMode,
                    contactIds = currentContactIds(),
                    blockedIds = currentBlockedIds(),
                    allowedViewerIds = allowedViewerIds,
                    excludedViewerIds = excludedViewerIds,
                    durationHours = durationHours,
                    operationId = opId,
                    onProgress = { p -> _storyUploadProgress.value = p },
                ).onSuccess {
                    _events.emit("تم نشر قصة الفيديو")
                    onDone()
                }.onFailure { err ->
                    val msg = err.localizedMessage ?: "تعذر نشر الفيديو"
                    _storyUploadError.value = msg
                    _events.emit(msg)
                }
            } finally {
                _isUploadingStory.value = false
                _storyUploadProgress.value = 0f
                if (activeStoryOperationId == opId) {
                    activeStoryOperationId = null
                    activeStoryUploadJob = null
                }
            }
        }
    }

    fun postImageStatus(
        base64: String,
        caption: String,
        privacyMode: StoryPrivacy = StoryPrivacy.CONTACTS,
        allowedViewerIds: List<String> = emptyList(),
        excludedViewerIds: List<String> = emptyList(),
        durationHours: Int = 24,
        onDone: () -> Unit,
    ) {
        val myName = currentUserProfile.value?.displayName ?: "مستخدم وصال"
        viewModelScope.launch {
            statusRepository.postStatus(
                authorName = myName,
                type = StatusType.IMAGE,
                caption = caption,
                mediaBase64 = base64,
                privacyMode = privacyMode,
                contactIds = currentContactIds(),
                blockedIds = currentBlockedIds(),
                allowedViewerIds = allowedViewerIds,
                excludedViewerIds = excludedViewerIds,
                durationHours = durationHours,
            ).onSuccess {
                _events.emit("تم نشر القصة المصورة")
                onDone()
            }.onFailure { err ->
                _events.emit(err.localizedMessage ?: "تعذر نشر الصورة")
            }
        }
    }

    fun postVideoStatus(
        videoBase64: String,
        thumbnailBase64: String,
        caption: String,
        privacyMode: StoryPrivacy = StoryPrivacy.CONTACTS,
        allowedViewerIds: List<String> = emptyList(),
        excludedViewerIds: List<String> = emptyList(),
        durationHours: Int = 24,
        onDone: () -> Unit,
    ) {
        val myName = currentUserProfile.value?.displayName ?: "مستخدم وصال"
        viewModelScope.launch {
            statusRepository.postStatus(
                authorName = myName,
                type = StatusType.VIDEO,
                caption = caption,
                mediaBase64 = videoBase64,
                thumbnailBase64 = thumbnailBase64,
                privacyMode = privacyMode,
                contactIds = currentContactIds(),
                blockedIds = currentBlockedIds(),
                allowedViewerIds = allowedViewerIds,
                excludedViewerIds = excludedViewerIds,
                durationHours = durationHours,
            ).onSuccess {
                _events.emit("تم نشر قصة الفيديو")
                onDone()
            }.onFailure { err ->
                _events.emit(err.localizedMessage ?: "تعذر نشر الفيديو")
            }
        }
    }

    fun markViewed(statusId: String) {
        if (statusId.isBlank()) return
        val knownStatus = (statusesState.value as? UiState.Success)
            ?.data
            ?.asSequence()
            ?.flatMap { it.statuses.asSequence() }
            ?.firstOrNull { it.id == statusId }
        if (knownStatus != null) {
            if (knownStatus.authorId == currentUserId ||
                currentUserId in knownStatus.viewerIds ||
                knownStatus.viewerIds.size >= 200 ||
                knownStatus.archived
            ) {
                return
            }
        }
        viewModelScope.launch {
            statusRepository.markStatusViewed(statusId)
        }
    }

    fun toggleStoryReaction(status: StatusItem, emoji: String) {
        viewModelScope.launch {
            statusRepository.toggleStoryReaction(status.id, status.reactions, emoji)
                .onFailure { err -> _events.emit(err.localizedMessage ?: "تعذر حفظ التفاعل") }
        }
    }

    fun updateStoryMetadata(
        statusId: String,
        caption: String,
        privacyMode: StoryPrivacy,
        allowedViewerIds: List<String>,
        excludedViewerIds: List<String>,
        archived: Boolean,
        onDone: () -> Unit = {},
    ) {
        viewModelScope.launch {
            statusRepository.updateStoryMetadata(
                statusId = statusId,
                caption = caption,
                privacyMode = privacyMode,
                allowedViewerIds = allowedViewerIds,
                excludedViewerIds = excludedViewerIds,
                archived = archived,
                contactIds = currentContactIds(),
                blockedIds = currentBlockedIds(),
            ).onSuccess {
                _events.emit(if (archived) "تمت أرشفة القصة" else "تم تحديث القصة")
                onDone()
            }.onFailure { err ->
                _events.emit(err.localizedMessage ?: "تعذر تحديث القصة")
            }
        }
    }

    fun toggleMuteStoryAuthor(authorId: String) {
        viewModelScope.launch {
            val current = currentUserProfile.value?.mutedStoryAuthorIds ?: emptyList()
            authRepository.updateChatPreferenceList("mutedStoryAuthorIds", authorId, current)
                .onSuccess { muted ->
                    _events.emit(if (muted) "تم كتم قصص المستخدم" else "تم إلغاء كتم القصص")
                }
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
                    val resolvedParticipants = listOf(currentUserId, authorId).distinct().sorted()
                    val chat = chatRepository.getChatById(chatId)
                        ?: chatRepository.observeChat(chatId, currentUserId).firstOrNull()
                        ?: Chat(
                            id = chatId,
                            type = ChatType.DIRECT.name,
                            participantIds = resolvedParticipants,
                            participantNames = mapOf(
                                currentUserId to myName,
                                authorId to authorName.ifBlank { "مستخدم وصال" },
                            ),
                            adminIds = resolvedParticipants,
                            unreadCounts = resolvedParticipants.associateWith { 0L },
                        )
                    chatRepository.sendMessage(
                        chat = chat,
                        senderName = myName,
                        type = MessageType.TEXT,
                        text = cleanReply,
                        replyPreview = "رد على قصة: ${storyPreview.ifBlank { "قصة" }.take(70)}",
                    ).onSuccess {
                        _events.emit("تم إرسال ردك إلى $authorName")
                        onSent(chatId)
                    }.onFailure { err ->
                        _events.emit(err.localizedMessage ?: "تعذر إرسال الرد")
                    }
                }
                .onFailure { err ->
                    _events.emit(err.localizedMessage ?: "تعذر إرسال الرد")
                }
        }
    }

    fun deleteStatus(statusId: String) {
        viewModelScope.launch {
            statusRepository.deleteStatus(statusId)
                .onSuccess { _events.emit("تم حذف القصة") }
                .onFailure { err -> _events.emit(err.localizedMessage ?: "تعذر حذف القصة") }
        }
    }
}
