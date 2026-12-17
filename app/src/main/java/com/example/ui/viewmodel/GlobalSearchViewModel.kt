package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.Chat
import com.example.data.model.DirectoryUser
import com.example.data.model.Message
import com.example.data.model.MessageType
import com.example.data.model.UsernameLookupState
import com.example.data.model.UsernamePolicy
import com.example.data.repository.AuthRepository
import com.example.data.repository.ChatRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class SearchCategoryFilter(val labelAr: String) {
    ALL("الكل"),
    CHATS("الدردشات"),
    CHANNELS("القنوات"),
    MESSAGES("الرسائل"),
    MEDIA("الوسائط"),
    VOICE("الصوتيات"),
    FILES("الملفات"),
    POLL("الاستطلاعات"),
    IMPORTANT("المهمة"),
    LINKS("الروابط"),
    CONTACTS("الأشخاص"),
}

enum class SearchTimeFilter(val labelAr: String, val cutoffDays: Long?) {
    ANY("كل الأوقات", null),
    TODAY("اليوم", 1L),
    WEEK("آخر أسبوع", 7L),
    MONTH("آخر شهر", 30L),
}

data class GlobalSearchResults(
    val matchingChats: List<Chat> = emptyList(),
    val matchingChannels: List<Chat> = emptyList(),
    val matchingContacts: List<DirectoryUser> = emptyList(),
    val matchingMessages: List<Pair<Chat, Message>> = emptyList(),
    val isSearchingMessages: Boolean = false,
)

class GlobalSearchViewModel(
    private val chatRepository: ChatRepository,
    val currentUserId: String,
    authRepository: AuthRepository? = null,
) : ViewModel() {

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _category = MutableStateFlow(SearchCategoryFilter.ALL)
    val category: StateFlow<SearchCategoryFilter> = _category.asStateFlow()

    private val _timeFilter = MutableStateFlow(SearchTimeFilter.ANY)
    val timeFilter: StateFlow<SearchTimeFilter> = _timeFilter.asStateFlow()

    private val _messageMatches = MutableStateFlow<List<Pair<Chat, Message>>>(emptyList())
    private val _isSearchingMessages = MutableStateFlow(false)
    private val _usernameLookupState = MutableStateFlow<UsernameLookupState>(UsernameLookupState.Idle)
    val usernameLookupState: StateFlow<UsernameLookupState> = _usernameLookupState.asStateFlow()
    private var searchJob: Job? = null
    private var usernameLookupJob: Job? = null
    private var lastUsernameQuery: String? = null

    val userChats: StateFlow<List<Chat>> = chatRepository.observeUserChats(currentUserId)
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val publicChannels: StateFlow<List<Chat>> = chatRepository.observePublicChannels(currentUserId)
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val acceptedContactsFlow = (authRepository?.observeContacts(currentUserId) ?: flowOf(emptyList()))
        .catch { emit(emptyList()) }

    private val userProfileFlow = (authRepository?.observePrivateProfile(currentUserId) ?: flowOf(null))
        .catch { emit(null) }

    private val acceptedContactUidsFlow = combine(
        acceptedContactsFlow,
        userProfileFlow,
    ) { accepted, profile ->
        val blocked = profile?.blockedUserIds?.toSet() ?: emptySet()
        buildSet {
            accepted.forEach { if (it.uid.isNotBlank() && it.uid != currentUserId && it.uid !in blocked) add(it.uid) }
            (profile?.savedContactIds ?: emptyList()).forEach { if (it.isNotBlank() && it != currentUserId && it !in blocked) add(it) }
        }
    }.distinctUntilChanged()

    val contacts: StateFlow<List<DirectoryUser>> = chatRepository
        .observeDirectoryUsersByIdsList(acceptedContactUidsFlow, currentUserId)
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val results: StateFlow<GlobalSearchResults> = combine(
        _query,
        _category,
        _timeFilter,
        userChats,
        publicChannels,
    ) { q, cat, time, chats, channels ->
        Triple(q.trim().lowercase(), cat, time) to (chats to channels)
    }.combine(
        combine(contacts, _messageMatches, _isSearchingMessages) { c, m, loading ->
            Triple(c, m, loading)
        }
    ) { (filterTuple, chatPair), aux ->
        val (cleanQ, category, timeFilter) = filterTuple
        val (chats, channels) = chatPair
        val allContacts = aux.first
        val rawMsgMatches = aux.second
        val loadingMsgs = aux.third

        val contactsById = allContacts.associateBy { it.uid }
        val nowMillis = System.currentTimeMillis()
        val cutoffMillis = timeFilter.cutoffDays?.let { nowMillis - it * 86_400_000L }

        val cleanChatQ = cleanQ.removePrefix("@")
        val chatMatches = if (cleanQ.isEmpty()) {
            chats.take(6)
        } else {
            chats.filter { chat ->
                val peer = chat.peerId(currentUserId)?.let { contactsById[it] }
                val title = chat.displayTitle(currentUserId, contactsById).lowercase()
                title.contains(cleanQ) ||
                    chat.lastMessageText.lowercase().contains(cleanQ) ||
                    chat.channelHandle?.lowercase()?.contains(cleanChatQ) == true ||
                    peer?.username?.lowercase()?.contains(cleanChatQ) == true ||
                    peer?.normalizedUsername?.contains(cleanChatQ) == true
            }
        }

        val channelMatches = if (cleanQ.isEmpty()) {
            channels.take(8)
        } else {
            channels.filter {
                it.title.lowercase().contains(cleanQ) ||
                    it.channelHandle?.lowercase()?.contains(cleanChatQ) == true ||
                    it.description?.lowercase()?.contains(cleanQ) == true
            }
        }

        val cleanContactQ = cleanQ.removePrefix("@")
        val contactMatches = if (cleanContactQ.isEmpty()) {
            emptyList()
        } else {
            allContacts
                .filter { it.uid != currentUserId }
                .filter {
                    it.displayName.lowercase().contains(cleanContactQ) ||
                        it.searchName.lowercase().contains(cleanContactQ) ||
                        it.username?.lowercase()?.contains(cleanContactQ) == true ||
                        it.normalizedUsername?.contains(cleanContactQ) == true ||
                        it.searchUsername?.contains(cleanContactQ) == true ||
                        it.about.lowercase().contains(cleanContactQ)
                }
        }

        val urlRegex = Regex("https?://\\S+")
        val filteredMessages = rawMsgMatches.filter { (_, msg) ->
            val msgMillis = msg.createdAt?.toDate()?.time ?: nowMillis
            val inTime = cutoffMillis == null || msgMillis >= cutoffMillis
            val matchesCat = when (category) {
                SearchCategoryFilter.MEDIA -> msg.resolvedType() == MessageType.IMAGE || msg.resolvedType() == MessageType.VIDEO
                SearchCategoryFilter.VOICE -> msg.resolvedType() == MessageType.AUDIO
                SearchCategoryFilter.FILES -> msg.resolvedType() == MessageType.FILE
                SearchCategoryFilter.POLL -> msg.resolvedType() == MessageType.POLL
                SearchCategoryFilter.IMPORTANT -> msg.important
                SearchCategoryFilter.LINKS -> urlRegex.containsMatchIn(msg.text)
                else -> true
            }
            inTime && matchesCat
        }

        GlobalSearchResults(
            matchingChats = chatMatches,
            matchingChannels = channelMatches,
            matchingContacts = contactMatches,
            matchingMessages = filteredMessages,
            isSearchingMessages = loadingMsgs,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), GlobalSearchResults())

    fun updateQuery(newQuery: String) {
        _query.value = newQuery
        searchJob?.cancel()
        val trimmed = newQuery.trim()
        if (trimmed.length < 2) {
            _messageMatches.value = emptyList()
            _isSearchingMessages.value = false
        } else {
            searchJob = viewModelScope.launch {
                _isSearchingMessages.value = true
                delay(280L)
                val hits = chatRepository.searchGlobalMessages(userChats.value, trimmed)
                _messageMatches.value = hits
                _isSearchingMessages.value = false
            }
        }

        if (UsernamePolicy.looksLikeUsernameQuery(trimmed)) {
            triggerUsernameLookup(trimmed, forceRetry = false)
        } else {
            usernameLookupJob?.cancel()
            lastUsernameQuery = null
            _usernameLookupState.value = UsernameLookupState.Idle
        }
    }

    fun retryUsernameLookup() {
        val current = _query.value.trim()
        if (current.isNotEmpty()) {
            triggerUsernameLookup(current, forceRetry = true)
        }
    }

    private fun triggerUsernameLookup(raw: String, forceRetry: Boolean) {
        val cleanKey = UsernamePolicy.normalizeKey(raw)
        if (cleanKey.isEmpty() || !UsernamePolicy.looksLikeUsernameQuery(raw)) {
            usernameLookupJob?.cancel()
            lastUsernameQuery = null
            _usernameLookupState.value = UsernameLookupState.Idle
            return
        }
        val currentState = _usernameLookupState.value
        if (!forceRetry) {
            if (usernameLookupJob?.isActive == true && lastUsernameQuery == cleanKey) return
            if (currentState is UsernameLookupState.Found && currentState.normalizedQuery == cleanKey) return
            if (currentState is UsernameLookupState.NotFound && currentState.normalizedQuery == cleanKey) return
        }
        usernameLookupJob?.cancel()
        lastUsernameQuery = cleanKey
        usernameLookupJob = viewModelScope.launch {
            _usernameLookupState.value = UsernameLookupState.Searching(cleanKey)
            delay(280L)
            _usernameLookupState.value = chatRepository.searchUsersByUsernameQuery(raw)
        }
    }

    fun selectCategory(category: SearchCategoryFilter) {
        _category.value = category
    }

    fun selectTimeFilter(timeFilter: SearchTimeFilter) {
        _timeFilter.value = timeFilter
    }
}
