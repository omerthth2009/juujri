package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.model.AvatarFramePreset
import com.example.data.model.Chat
import com.example.data.model.ChatType
import com.example.data.model.DirectoryUser
import com.example.data.model.Message
import com.example.data.model.MessageType
import com.example.data.model.PresenceStatus
import com.example.data.model.UiState
import com.example.ui.components.AnimatedTypingDots
import com.example.ui.components.ChatAuroraWallpaper
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.FrostedGlassSurface
import com.example.ui.components.GlassDateSeparator
import com.example.ui.components.GlassSkeletonList
import com.example.ui.components.WesalAvatar
import com.example.ui.components.WesalConversationHeader
import com.example.ui.components.WesalLottieStatusPill
import com.example.ui.components.WesalProfileBadgeIcon
import com.example.ui.components.WesalRiveConnectivityIndicator
import com.example.ui.components.WesalRiveSendStateIndicator
import com.example.ui.components.WesalSkyProvider
import com.example.ui.components.WesalSkySourceContainer
import com.example.ui.components.formatDateSeparator
import com.example.ui.components.formatLastSeen
import com.example.ui.components.formatTimeShort
import com.example.ui.components.isWesalNativeGpuSafe
import com.example.ui.components.wesalBackdropBlur
import com.example.ui.theme.LocalWesalColors
import com.example.ui.viewmodel.ChatSendState
import com.example.ui.viewmodel.ChatViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Calendar

@Composable
fun ChatScreen(
    viewModel: ChatViewModel,
    onBack: () -> Unit,
    onOpenContactInfo: ((String) -> Unit)? = null,
    onOpenGroupInfo: ((String) -> Unit)? = null,
) {
    val chatState by viewModel.chatState.collectAsStateWithLifecycle()
    val messagesState by viewModel.messagesState.collectAsStateWithLifecycle()
    val peerUser by viewModel.peerUser.collectAsStateWithLifecycle()
    val currentUserProfile by viewModel.currentUserProfile.collectAsStateWithLifecycle()
    val typingNames by viewModel.activeTypingNames.collectAsStateWithLifecycle()
    val sendState by viewModel.sendState.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, viewModel.chatId) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                viewModel.clearTypingNow()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.clearTypingNow()
        }
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    val chat = (chatState as? UiState.Success)?.data
    val loadedMessages = (messagesState as? UiState.Success)?.data.orEmpty()

    LaunchedEffect(chat?.id, loadedMessages.size) {
        if (chat != null && loadedMessages.isNotEmpty()) {
            viewModel.markMessagesSeen(chat, loadedMessages)
        }
    }

    val peerId = chat?.peerId(viewModel.currentUserId)
    val isPeerBlocked = peerId != null && peerId in (currentUserProfile?.blockedUserIds ?: emptyList())

    BackHandler(onBack = onBack)

    ChatScreenContent(
        currentUserId = viewModel.currentUserId,
        chatState = chatState,
        messagesState = messagesState,
        peerUser = peerUser,
        typingNames = typingNames,
        sendState = sendState,
        isOnline = isOnline,
        isPeerBlocked = isPeerBlocked,
        snackbarHostState = snackbarHostState,
        onBack = onBack,
        onDraftChanged = viewModel::onDraftChanged,
        onSendMessage = { text, onSent ->
            viewModel.sendTextMessage(text, onSent = onSent)
        },
        onRetryMessage = viewModel::retryMessageSend,
        onDismissSendError = viewModel::resetSendState,
        onOpenHeaderInfo = when {
            chat == null -> null
            chat.resolvedType() == ChatType.DIRECT && chat.participantIds.size <= 1 -> null
            chat.resolvedType() != ChatType.DIRECT -> onOpenGroupInfo?.let { cb -> { cb(chat.id) } }
            peerId != null -> onOpenContactInfo?.let { cb -> { cb(peerId) } }
            else -> null
        },
    )
}

@Composable
fun ChatScreenContent(
    currentUserId: String,
    chatState: UiState<Chat?>,
    messagesState: UiState<List<Message>>,
    peerUser: DirectoryUser? = null,
    typingNames: List<String> = emptyList(),
    sendState: ChatSendState = ChatSendState.Idle,
    isOnline: Boolean = true,
    isPeerBlocked: Boolean = false,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    onBack: () -> Unit,
    onDraftChanged: (String) -> Unit = {},
    onSendMessage: (text: String, onSent: () -> Unit) -> Unit,
    onRetryMessage: (Message) -> Unit = {},
    onDismissSendError: () -> Unit = {},
    onOpenHeaderInfo: (() -> Unit)? = null,
) {
    val glass = LocalWesalColors.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    var draftText by remember { mutableStateOf("") }
    var isSearchExpanded by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var wasSending by remember { mutableStateOf(false) }
    var showSentSuccessPill by remember { mutableStateOf(false) }

    LaunchedEffect(sendState) {
        if (sendState is ChatSendState.Sending) {
            wasSending = true
            showSentSuccessPill = false
        } else if (wasSending && sendState is ChatSendState.Idle) {
            wasSending = false
            showSentSuccessPill = true
            delay(1300L)
            showSentSuccessPill = false
        } else if (sendState is ChatSendState.Error) {
            wasSending = false
            showSentSuccessPill = false
        }
    }

    val chat = (chatState as? UiState.Success)?.data
    val chatType = chat?.resolvedType() ?: ChatType.DIRECT
    val isGroup = chatType == ChatType.GROUP
    val isChannel = chatType == ChatType.CHANNEL
    val isSavedMessages = chat != null && !isGroup && !isChannel && chat.participantIds.size <= 1
    val canPost = (chat?.canPost(currentUserId) ?: true) && !isPeerBlocked

    val directoryMap = remember(peerUser) {
        if (peerUser != null && peerUser.uid.isNotBlank()) mapOf(peerUser.uid to peerUser) else emptyMap()
    }
    val title = chat?.displayTitle(currentUserId, directoryMap)
        ?: peerUser?.displayName?.takeIf { it.isNotBlank() }
        ?: "المحادثة الفورية"
    val typingSummary = remember(typingNames, isGroup) {
        Chat.formatTypingSummary(typingNames, isGroup)
    }

    val rawMessages = (messagesState as? UiState.Success)?.data.orEmpty()
    val displayedMessages = remember(rawMessages, searchQuery, isSearchExpanded) {
        val q = if (isSearchExpanded) searchQuery.trim().lowercase() else ""
        if (q.isEmpty()) rawMessages
        else rawMessages.filter { msg ->
            !msg.deleted && (
                msg.text.lowercase().contains(q) ||
                    msg.senderName.lowercase().contains(q)
                )
        }
    }

    LaunchedEffect(displayedMessages.size) {
        if (displayedMessages.isNotEmpty() && !isSearchExpanded) {
            listState.animateScrollToItem(displayedMessages.lastIndex)
        }
    }

    val showScrollToBottom by remember(displayedMessages.size) {
        derivedStateOf {
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            displayedMessages.isNotEmpty() && lastVisible < displayedMessages.lastIndex - 1
        }
    }

    WesalSkyProvider(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onBackground,
            topBar = {
            WesalConversationHeader(
                isSelectionMode = false,
                isSearchExpanded = isSearchExpanded,
                searchQuery = searchQuery,
                onSearchQueryChange = { searchQuery = it },
                onCollapseSearch = {
                    isSearchExpanded = false
                    searchQuery = ""
                },
                selectionContent = {},
                normalContent = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("chat_screen_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "رجوع",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(23.dp),
                        )
                    }

                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .then(
                                if (onOpenHeaderInfo != null) {
                                    Modifier
                                        .clickable(onClick = onOpenHeaderInfo)
                                        .testTag("chat_screen_header_info")
                                } else {
                                    Modifier
                                }
                            )
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (isChannel) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Campaign,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        } else {
                            WesalAvatar(
                                name = title,
                                size = 38.dp,
                                online = !isGroup && !isSavedMessages && peerUser?.online == true && peerUser.showOnlineStatus,
                                isGroup = isGroup,
                                isSavedMessages = isSavedMessages,
                                photoBase64 = if (!isGroup && !isSavedMessages) peerUser?.visiblePhotoBase64() else null,
                                photoUrl = if (!isGroup && !isSavedMessages) peerUser?.visiblePhotoUrl() else null,
                                framePreset = if (!isGroup && !isSavedMessages) {
                                    peerUser?.resolvedAvatarFrame() ?: AvatarFramePreset.CLASSIC
                                } else AvatarFramePreset.CLASSIC,
                            )
                        }

                        Spacer(modifier = Modifier.width(10.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .weight(1f, fill = false)
                                        .testTag("chat_screen_title"),
                                )
                                if (!isGroup && !isChannel && !isSavedMessages && peerUser != null) {
                                    WesalProfileBadgeIcon(
                                        badge = peerUser.resolvedProfileBadge(),
                                        size = 18.dp,
                                    )
                                }
                            }

                            if (typingSummary.isNotEmpty() && !isChannel && !isSavedMessages) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    AnimatedTypingDots(color = MaterialTheme.colorScheme.primary)
                                    Text(
                                        text = typingSummary,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.testTag("chat_screen_subtitle"),
                                    )
                                }
                            } else {
                                val peerPres = peerUser?.visiblePresenceStatus()
                                val peerCustomText = peerUser?.visibleCustomStatusText().orEmpty()
                                val isPeerOnlineNow = !isGroup && !isChannel && !isSavedMessages &&
                                    peerUser?.online == true && peerUser.showOnlineStatus
                                val subtitle = when {
                                    isSavedMessages -> "مفكرتك السحابية الخاصة"
                                    isChannel -> "${chat?.effectiveMemberCount() ?: 0} مشترك • قناة"
                                    isGroup -> "${chat?.participantIds?.size ?: 0} أعضاء"
                                    peerUser != null && peerUser.showOnlineStatus -> when {
                                        peerCustomText.isNotBlank() ->
                                            "${peerPres?.badgeEmoji ?: ""} $peerCustomText".trim()
                                        peerPres != null && peerPres != PresenceStatus.AVAILABLE ->
                                            "${peerPres.badgeEmoji} ${peerPres.labelAr} • ${formatLastSeen(peerUser.online, peerUser.lastSeenAt)}"
                                        else -> formatLastSeen(peerUser.online, peerUser.lastSeenAt)
                                    }
                                    else -> "محادثة فورية عبر Firestore"
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    if (isPeerOnlineNow) {
                                        Box(
                                            modifier = Modifier
                                                .size(7.dp)
                                                .clip(CircleShape)
                                                .background(glass.onlinePulse),
                                        )
                                    }
                                    Text(
                                        text = subtitle,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (isPeerOnlineNow) glass.onlinePulse else MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontWeight = if (isPeerOnlineNow) FontWeight.SemiBold else FontWeight.Normal,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.testTag("chat_screen_subtitle"),
                                    )
                                }
                            }
                        }
                    }

                    IconButton(
                        onClick = { isSearchExpanded = true },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("chat_screen_search_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = "بحث في الرسائل",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(22.dp),
                        )
                    }

                    if (onOpenHeaderInfo != null) {
                        IconButton(
                            onClick = onOpenHeaderInfo,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("chat_screen_info_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Info,
                                contentDescription = "معلومات المحادثة",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                },
                extraBannerContent = {
                    AnimatedVisibility(visible = !isOnline) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 4.dp)
                                .testTag("chat_screen_offline_banner"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                WesalRiveConnectivityIndicator(
                                    isOnline = false,
                                    isSyncing = false,
                                    size = 20.dp,
                                )
                                Text(
                                    text = "أنت غير متصل حالياً • ستُزامن الرسائل فور عودة الشبكة",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                )
                            }
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                .imePadding()
                .navigationBarsPadding(),
            contentAlignment = Alignment.TopCenter,
        ) {
            WesalSkySourceContainer(modifier = Modifier.fillMaxSize()) {
                ChatAuroraWallpaper()
            }

            Column(
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxSize()
                    .padding(top = innerPadding.calculateTopPadding()),
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    when (val state = messagesState) {
                        is UiState.Loading -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .testTag("chat_screen_loading"),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                WesalLottieStatusPill(
                                    label = "جارٍ تحميل المحادثة…",
                                    isSuccess = false,
                                    modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                                )
                                GlassSkeletonList(
                                    count = 6,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }

                        is UiState.Error -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(24.dp)
                                    .testTag("chat_screen_error"),
                                contentAlignment = Alignment.Center,
                            ) {
                                EmptyStatePanel(
                                    icon = Icons.Rounded.ErrorOutline,
                                    title = "تعذر تحميل المحادثة",
                                    subtitle = state.message,
                                    isError = true,
                                )
                            }
                        }

                        is UiState.Success -> {
                            if (displayedMessages.isEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(24.dp)
                                        .testTag("chat_screen_empty"),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    EmptyStatePanel(
                                        icon = if (isSearchExpanded) Icons.Rounded.Search else Icons.AutoMirrored.Rounded.Send,
                                        title = if (isSearchExpanded) "لا توجد رسائل مطابقة" else stringResource(id = R.string.empty_messages_title),
                                        subtitle = if (isSearchExpanded) "جرّب كلمات بحث أخرى" else stringResource(id = R.string.empty_messages_subtitle),
                                    )
                                }
                            } else {
                                LazyColumn(
                                    state = listState,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .testTag("chat_screen_messages_list"),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 14.dp),
                                    verticalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    itemsIndexed(
                                        items = displayedMessages,
                                        key = { idx, msg -> msg.id.ifBlank { "${msg.senderId}_$idx" } },
                                        contentType = { _, msg -> msg.resolvedType() },
                                    ) { index, message ->
                                        val prev = displayedMessages.getOrNull(index - 1)
                                        val next = displayedMessages.getOrNull(index + 1)
                                        val newDay = prev == null || !isSameMessageDay(prev, message)
                                        val nextNewDay = next == null || !isSameMessageDay(message, next)
                                        val isFirstInCluster = newDay || prev.senderId != message.senderId
                                        val isLastInCluster = nextNewDay || next.senderId != message.senderId
                                        val reducedMotion = com.example.ui.theme.LocalWesalReducedMotion.current
                                        Column(
                                            modifier = Modifier.animateItem(
                                                fadeInSpec = com.example.ui.theme.WesalMotion.itemFadeInSpec(reducedMotion),
                                                placementSpec = com.example.ui.theme.WesalMotion.itemPlacementSpec(reducedMotion),
                                                fadeOutSpec = com.example.ui.theme.WesalMotion.itemFadeOutSpec(reducedMotion),
                                            ),
                                        ) {
                                            if (newDay) {
                                                GlassDateSeparator(
                                                    label = formatDateSeparator(message.createdAt),
                                                    modifier = Modifier.testTag("chat_screen_date_${message.id}"),
                                                )
                                            }
                                            ChatScreenMessageBubble(
                                                message = message,
                                                isMine = !isChannel && message.senderId == currentUserId,
                                                isGroupChat = isGroup,
                                                currentUserId = currentUserId,
                                                isFirstInCluster = isFirstInCluster,
                                                isLastInCluster = isLastInCluster,
                                                onRetrySend = { onRetryMessage(message) },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    androidx.compose.animation.AnimatedVisibility(
                        visible = showScrollToBottom,
                        enter = scaleIn() + fadeIn(),
                        exit = scaleOut() + fadeOut(),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(14.dp),
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = glass.glassHigh,
                            border = BorderStroke(0.8.dp, glass.glassBorderSubtle),
                            onClick = {
                                scope.launch {
                                    if (displayedMessages.isNotEmpty()) {
                                        listState.animateScrollToItem(displayedMessages.lastIndex)
                                    }
                                }
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("chat_screen_scroll_bottom_button"),
                        ) {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = "النزول إلى أحدث رسالة",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(24.dp),
                                )
                            }
                        }
                    }

                    androidx.compose.animation.AnimatedVisibility(
                        visible = showSentSuccessPill,
                        enter = scaleIn(initialScale = 0.85f) + fadeIn(),
                        exit = scaleOut(targetScale = 0.85f) + fadeOut(),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 12.dp),
                    ) {
                        WesalLottieStatusPill(
                            label = "تم إرسال الرسالة",
                            isSuccess = true,
                        )
                    }
                }

                AnimatedVisibility(
                    visible = typingSummary.isNotEmpty() && !isChannel && !isSavedMessages,
                    enter = fadeIn(),
                    exit = fadeOut(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 4.dp)
                            .testTag("chat_screen_typing_indicator"),
                        horizontalArrangement = Arrangement.Start,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            shape = RoundedCornerShape(
                                topStart = 16.dp,
                                topEnd = 16.dp,
                                bottomEnd = 16.dp,
                                bottomStart = 4.dp,
                            ),
                            color = glass.glassHigh,
                            border = BorderStroke(0.8.dp, glass.glassBorderSubtle),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                AnimatedTypingDots(color = MaterialTheme.colorScheme.primary)
                                Text(
                                    text = typingSummary,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }

                AnimatedVisibility(visible = sendState is ChatSendState.Error) {
                    val errMsg = (sendState as? ChatSendState.Error)?.message.orEmpty()
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.90f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                            .testTag("chat_screen_send_error"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = errMsg,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                onClick = onDismissSendError,
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                            ) {
                                Text("إخفاء", color = MaterialTheme.colorScheme.onErrorContainer)
                            }
                        }
                    }
                }

                if (!canPost) {
                    FrostedGlassSurface(
                        shape = RoundedCornerShape(22.dp),
                        containerColor = glass.glassHigh,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                            .testTag("chat_screen_readonly_banner"),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (isPeerBlocked) {
                                Icon(
                                    imageVector = Icons.Rounded.Block,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                            }
                            Text(
                                text = if (isPeerBlocked) {
                                    "لا يمكنك المراسلة لأن هذا الحساب محظور"
                                } else {
                                    "الإرسال مقيد من قبل مشرفي المحادثة"
                                },
                                style = MaterialTheme.typography.labelLarge,
                                color = if (isPeerBlocked) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                } else {
                    val haptics = LocalHapticFeedback.current
                    val nativeSafe = isWesalNativeGpuSafe()
                    val isSending = sendState is ChatSendState.Sending
                    val canSend = draftText.isNotBlank() && !isSending
                    Box(modifier = Modifier.fillMaxWidth()) {
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .wesalBackdropBlur(radius = 18, enabled = nativeSafe)
                                .background(
                                    if (nativeSafe) glass.canvasSecondary.copy(alpha = 0.76f) else glass.canvasSecondary
                                ),
                        )
                        Column(modifier = Modifier.fillMaxWidth()) {
                            androidx.compose.material3.HorizontalDivider(
                            thickness = 0.6.dp,
                            color = glass.glassBorderSubtle,
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                                .testTag("chat_screen_composer"),
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Surface(
                                shape = RoundedCornerShape(24.dp),
                                color = glass.surfaceTierInner,
                                border = BorderStroke(0.8.dp, glass.glassBorderSubtle),
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 11.dp),
                                    contentAlignment = Alignment.CenterStart,
                                ) {
                                    if (draftText.isEmpty()) {
                                        Text(
                                            text = stringResource(id = R.string.type_message_hint),
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                                        )
                                    }
                                    BasicTextField(
                                        value = draftText,
                                        onValueChange = { updated ->
                                            val capped = updated.take(4000)
                                            draftText = capped
                                            onDraftChanged(capped)
                                        },
                                        enabled = !isSending,
                                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                                            color = MaterialTheme.colorScheme.onSurface,
                                        ),
                                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                        keyboardActions = KeyboardActions(
                                            onSend = {
                                                if (canSend) {
                                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    onSendMessage(draftText) { draftText = "" }
                                                }
                                            },
                                        ),
                                        maxLines = 5,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("chat_screen_input"),
                                    )
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (canSend || isSending) MaterialTheme.colorScheme.primary
                                        else glass.surfaceTierInner
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                IconButton(
                                    onClick = {
                                        if (canSend) {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onSendMessage(draftText) { draftText = "" }
                                        }
                                    },
                                    enabled = canSend,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .testTag("chat_screen_send_button"),
                                ) {
                                    if (isSending) {
                                        WesalRiveSendStateIndicator(
                                            isSending = true,
                                            sentNonce = 0,
                                            size = 26.dp,
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.Send,
                                            contentDescription = "إرسال الرسالة",
                                            tint = if (canSend) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }
                            }
                        }
                        }
                    }
                }
            }
        }
    }
    }
}

@Composable
private fun ChatScreenMessageBubble(
    message: Message,
    isMine: Boolean,
    isGroupChat: Boolean,
    currentUserId: String,
    isFirstInCluster: Boolean = true,
    isLastInCluster: Boolean = true,
    onRetrySend: () -> Unit = {},
) {
    val glass = LocalWesalColors.current
    val bubbleShape = RoundedCornerShape(
        topStart = if (!isMine && !isFirstInCluster) 6.dp else 16.dp,
        topEnd = if (isMine && !isFirstInCluster) 6.dp else 16.dp,
        bottomStart = when {
            isMine -> 16.dp
            isLastInCluster -> 4.dp
            else -> 6.dp
        },
        bottomEnd = when {
            !isMine -> 16.dp
            isLastInCluster -> 4.dp
            else -> 6.dp
        },
    )
    val textColor = if (isMine) Color.White else MaterialTheme.colorScheme.onSurface
    val subTextColor = if (isMine) Color.White.copy(alpha = 0.80f) else MaterialTheme.colorScheme.onSurfaceVariant
    val timeLabel = formatTimeShort(message.createdAt).ifBlank {
        if (message.pendingSync) "الآن" else ""
    }

    val sentBubbleBrush = remember(glass.sentBubbleStart, glass.sentBubbleEnd) {
        Brush.linearGradient(colors = listOf(glass.sentBubbleStart, glass.sentBubbleEnd))
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("chat_screen_message_${message.id}"),
        horizontalArrangement = if (isMine) Arrangement.End else Arrangement.Start,
    ) {
        Box(
            modifier = Modifier
                .widthIn(min = 96.dp, max = 312.dp)
                .clip(bubbleShape)
                .then(
                    if (isMine) {
                        Modifier.background(sentBubbleBrush)
                    } else {
                        Modifier
                            .background(glass.receivedBubble)
                            .border(0.7.dp, glass.receivedBubbleBorder, bubbleShape)
                    }
                )
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (!isMine && isGroupChat && isFirstInCluster && message.senderName.isNotBlank()) {
                    Text(
                        text = message.senderName,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                    )
                }

                val displayText = when {
                    message.deleted -> "🚫 تم حذف هذه الرسالة"
                    message.text.isNotBlank() -> message.text
                    else -> when (message.resolvedType()) {
                        MessageType.IMAGE -> "📷 صورة"
                        MessageType.VIDEO -> "🎬 مقطع فيديو"
                        MessageType.AUDIO -> "🎤 رسالة صوتية"
                        MessageType.FILE -> "📎 ${message.fileName ?: "ملف"}"
                        MessageType.POLL -> "📊 ${message.pollQuestion ?: "استطلاع"}"
                        MessageType.LOCATION -> "📍 ${message.locationLabel ?: "موقع مشارَك"}"
                        else -> ""
                    }
                }

                Text(
                    text = displayText,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (message.deleted) subTextColor else textColor,
                    fontStyle = if (message.deleted) FontStyle.Italic else FontStyle.Normal,
                )

                Row(
                    modifier = Modifier.align(Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    if (message.edited && !message.deleted) {
                        Text(
                            text = "معدّلة",
                            style = MaterialTheme.typography.labelSmall,
                            color = subTextColor,
                            fontStyle = FontStyle.Italic,
                        )
                    }
                    if (timeLabel.isNotEmpty()) {
                        Text(
                            text = timeLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = subTextColor,
                            modifier = Modifier.testTag("chat_screen_time_${message.id}"),
                        )
                    }
                    if (isMine && !message.deleted) {
                        val isFailed = !message.sendFailedError.isNullOrBlank() || message.deliveryStatus == "FAILED"
                        val isPending = message.pendingSync || message.deliveryStatus == "SENDING" || message.deliveryStatus == "PENDING"
                        val readByOther = message.readBy.any { it != currentUserId }
                        val deliveredToOther = message.deliveredTo.any { it != currentUserId }
                        if (isFailed) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable(onClick = onRetrySend)
                                    .padding(horizontal = 4.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ErrorOutline,
                                    contentDescription = "فشل الإرسال — انقر لإعادة المحاولة",
                                    tint = MaterialTheme.colorScheme.errorContainer,
                                    modifier = Modifier.size(15.dp),
                                )
                                Text(
                                    text = "فشل الإرسال • إعادة",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.errorContainer,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        } else {
                            Icon(
                                imageVector = when {
                                    isPending -> Icons.Rounded.Schedule
                                    readByOther || deliveredToOther -> Icons.Rounded.DoneAll
                                    else -> Icons.Rounded.Done
                                },
                                contentDescription = when {
                                    isPending -> "قيد الإرسال"
                                    readByOther -> "تمت القراءة"
                                    deliveredToOther -> "تم التسليم"
                                    else -> "تم الإرسال"
                                },
                                tint = when {
                                    isPending -> subTextColor
                                    readByOther -> glass.readCheckSky
                                    else -> subTextColor
                                },
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun isSameMessageDay(a: Message, b: Message): Boolean {
    val da = a.createdAt?.toDate() ?: return true
    val db = b.createdAt?.toDate() ?: return true
    val ca = Calendar.getInstance().apply { time = da }
    val cb = Calendar.getInstance().apply { time = db }
    return ca.get(Calendar.YEAR) == cb.get(Calendar.YEAR) &&
        ca.get(Calendar.DAY_OF_YEAR) == cb.get(Calendar.DAY_OF_YEAR)
}
