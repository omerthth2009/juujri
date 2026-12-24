package com.example.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Geocoder
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Forward
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.media.ChatMediaManager
import com.example.data.media.MediaAttachmentKind
import com.example.data.media.PlaybackState
import com.example.data.media.VoiceExportResult
import com.example.data.media.VoiceNoteManager
import com.example.data.model.AvatarFramePreset
import com.example.data.model.CallType
import com.example.data.model.Chat
import com.example.data.model.ChatType
import com.example.data.model.Message
import com.example.data.model.MessageType
import com.example.data.model.PresenceStatus
import com.example.data.model.UiState
import com.example.data.notifications.WesalNotificationHelper
import com.example.ui.components.AnimatedTypingDots
import com.example.ui.components.ChatAuroraWallpaper
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.FloatingReactionBurstHost
import com.example.ui.components.FrostedGlassSurface
import com.example.ui.components.GlassDateSeparator
import com.example.ui.components.GlassMessageBubble
import com.example.ui.components.GlassSkeletonList
import com.example.ui.components.MiniVoicePlayerBanner
import com.example.ui.components.PendingLocationDraft
import com.example.ui.components.PinnedMessageGlassBar
import com.example.ui.components.ReactionBurstEvent
import com.example.ui.components.TopBarOverflowAction
import com.example.ui.components.UnreadMessagesDivider
import com.example.ui.components.WesalAvatar
import com.example.ui.components.WesalConversationHeader
import com.example.ui.components.WesalLottieLoadingIndicator
import com.example.ui.components.WesalLottieStatusPill
import com.example.ui.components.WesalOverflowMenuButton
import com.example.ui.components.WesalProfileBadgeIcon
import com.example.ui.components.WesalSkyProvider
import com.example.ui.components.WesalSkySourceContainer
import com.example.ui.components.wesalSharedElement
import com.example.ui.components.formatDateSeparator
import com.example.ui.components.formatLastSeen
import com.example.ui.theme.AppAccentPalette
import com.example.ui.theme.LocalWesalColors
import com.example.ui.theme.WallpaperPreset
import com.example.ui.theme.WesalTheme
import com.example.ui.viewmodel.ChatRoomViewModel
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatRoomScreen(
    viewModel: ChatRoomViewModel,
    focusMessageId: String = "",
    onBack: () -> Unit,
    onStartCall: (String) -> Unit,
    onOpenContactInfo: (String) -> Unit,
    onOpenGroupInfo: (String) -> Unit,
    sharedVoiceManager: VoiceNoteManager? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val snackbarHostState = remember { SnackbarHostState() }
    val glass = LocalWesalColors.current

    val chatState by viewModel.chatState.collectAsStateWithLifecycle()
    val messagesState by viewModel.messagesState.collectAsStateWithLifecycle()
    val groupActivitiesState by viewModel.groupActivitiesState.collectAsStateWithLifecycle()
    val selectedMessageIds by viewModel.selectedMessageIds.collectAsStateWithLifecycle()
    val directoryMap by viewModel.directoryMap.collectAsStateWithLifecycle()
    val visibleMessageLimit by viewModel.visibleMessageLimit.collectAsStateWithLifecycle()
    val hasMoreHistory by viewModel.hasMoreHistory.collectAsStateWithLifecycle()
    val isLoadingOlder by viewModel.isLoadingOlder.collectAsStateWithLifecycle()
    val initialDraft by viewModel.initialDraft.collectAsStateWithLifecycle()
    val bookmarkedMessageIds by viewModel.bookmarkedMessageIds.collectAsStateWithLifecycle()
    val profile by viewModel.currentUserProfile.collectAsStateWithLifecycle()
    val globalWallpaper by viewModel.globalWallpaperPreset.collectAsStateWithLifecycle()
    val globalAccent by viewModel.globalAccentPalette.collectAsStateWithLifecycle()
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val bubbleStyle by viewModel.bubbleStyle.collectAsStateWithLifecycle()
    val fontScale by viewModel.fontScale.collectAsStateWithLifecycle()
    val perChatWallpaper by viewModel.perChatWallpaper.collectAsStateWithLifecycle()
    val perChatAccent by viewModel.perChatAccent.collectAsStateWithLifecycle()
    val perChatNotifMode by viewModel.perChatNotifMode.collectAsStateWithLifecycle()
    val chatScheduledMessages by viewModel.chatScheduledMessages.collectAsStateWithLifecycle()
    val chatReminders by viewModel.chatReminders.collectAsStateWithLifecycle()
    val inChatFilter by viewModel.inChatFilter.collectAsStateWithLifecycle()
    val aiFeaturesOptIn by viewModel.aiFeaturesOptIn.collectAsStateWithLifecycle()
    val messageTranslations by viewModel.messageTranslations.collectAsStateWithLifecycle()
    val voiceTranscripts by viewModel.voiceTranscripts.collectAsStateWithLifecycle()
    val typingNames by viewModel.activeTypingNames.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val uploadProgressMap by viewModel.uploadProgressMap.collectAsStateWithLifecycle()
    val pendingMessagesCount = remember(messagesState) {
        (messagesState as? UiState.Success)?.data?.count { it.pendingSync } ?: 0
    }

    val haptics = LocalHapticFeedback.current
    val ownsVoiceManager = sharedVoiceManager == null
    val voiceManager = remember(context, sharedVoiceManager) {
        sharedVoiceManager ?: VoiceNoteManager(context.applicationContext)
    }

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
        }
    }

    DisposableEffect(viewModel.chatId) {
        WesalNotificationHelper.activeChatId = viewModel.chatId
        onDispose {
            if (WesalNotificationHelper.activeChatId == viewModel.chatId) {
                WesalNotificationHelper.activeChatId = null
            }
        }
    }

    DisposableEffect(ownsVoiceManager) {
        onDispose {
            viewModel.clearTypingNow()
            voiceManager.stopVoiceDictation()
            if (ownsVoiceManager) {
                voiceManager.release()
            }
        }
    }

    var savedCategoryFilter by remember(viewModel.chatId) { mutableStateOf("ALL") }

    val inputTextState = remember { mutableStateOf("") }
    var draftLoaded by remember(viewModel.chatId) { mutableStateOf(false) }
    val showEmojiDrawerState = remember { mutableStateOf(false) }
    val showAttachSheetState = remember { mutableStateOf(false) }
    val showPollSheetState = remember { mutableStateOf(false) }
    var showInChatSearch by remember { mutableStateOf(false) }
    var inChatQuery by remember { mutableStateOf("") }
    val overlayMessageState = remember { mutableStateOf<Message?>(null) }
    val messagesToForwardState = remember { mutableStateOf<List<Message>?>(null) }
    val fullscreenImageMessageState = remember { mutableStateOf<Message?>(null) }
    val fullscreenVideoMessageState = remember { mutableStateOf<Message?>(null) }
    var highlightedMessageId by remember { mutableStateOf<String?>(null) }
    val groupCallPickerTypeState = remember { mutableStateOf<CallType?>(null) }
    val threadRootMessageState = remember { mutableStateOf<Message?>(null) }
    val editHistoryMessageState = remember { mutableStateOf<Message?>(null) }
    val showScheduleDialogState = remember { mutableStateOf(false) }
    val showScheduledQueueSheetState = remember { mutableStateOf(false) }
    val showCustomizationSheetState = remember { mutableStateOf(false) }
    val showGroupActivitiesSheetState = remember { mutableStateOf(false) }
    val pendingLocationDraftState = remember { mutableStateOf<PendingLocationDraft?>(null) }
    val viewedLocationMessageState = remember { mutableStateOf<Triple<Double, Double, String>?>(null) }
    var isFetchingLocation by remember { mutableStateOf(false) }
    val ephemeralNextMediaState = remember { mutableStateOf(false) }
    val reminderTargetMessageState = remember { mutableStateOf<Message?>(null) }
    val showSmartToolsSheetState = remember { mutableStateOf(false) }
    var lottieSuccessMessage by remember { mutableStateOf<String?>(null) }
    val reactionBursts = remember { mutableStateListOf<ReactionBurstEvent>() }
    var nextReactionBurstId by remember { mutableLongStateOf(1L) }
    val launchReactionBurst: (String, Boolean) -> Unit = { emoji, fromMine ->
        if (reactionBursts.size >= 6) {
            reactionBursts.removeAt(0)
        }
        val id = nextReactionBurstId++
        reactionBursts.add(ReactionBurstEvent(id = id, emoji = emoji, fromMine = fromMine))
    }

    LaunchedEffect(lottieSuccessMessage) {
        if (lottieSuccessMessage != null) {
            delay(1700L)
            lottieSuccessMessage = null
        }
    }

    val listState = rememberLazyListState()
    val selectionMode = selectedMessageIds.isNotEmpty()

    BackHandler(enabled = showInChatSearch || selectionMode) {
        if (selectionMode) {
            viewModel.clearSelection()
        } else {
            showInChatSearch = false
            inChatQuery = ""
            viewModel.resetInChatFilter()
        }
    }

    LaunchedEffect(initialDraft) {
        val draft = initialDraft
        if (!draftLoaded && draft != null) {
            draftLoaded = true
            if (draft.isNotEmpty() && inputTextState.value.isEmpty() && viewModel.editingMessage.value == null) {
                inputTextState.value = draft
            }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    val rawMessages = (messagesState as? UiState.Success)?.data ?: emptyList()
    val currentChat = (chatState as? UiState.Success)?.data
    val currentUnreadCount = currentChat?.unreadCountFor(viewModel.currentUserId) ?: 0
    LaunchedEffect(currentChat?.id, currentUnreadCount, rawMessages.lastOrNull()?.id, rawMessages.size) {
        if (currentChat != null && messagesState is UiState.Success) {
            viewModel.markMessagesDelivered(currentChat, rawMessages)
            viewModel.markMessagesAsRead(currentChat, rawMessages)
        }
    }
    var seenIncomingInitialized by remember(viewModel.chatId) { mutableStateOf(false) }
    var lastKnownIncomingTailId by remember(viewModel.chatId) { mutableStateOf<String?>(null) }
    var pendingScrolledUnreadCount by remember(viewModel.chatId) { mutableIntStateOf(0) }
    LaunchedEffect(rawMessages.lastOrNull()?.id, messagesState is UiState.Success) {
        val tail = rawMessages.lastOrNull()
        if (!seenIncomingInitialized) {
            if (messagesState is UiState.Success) {
                seenIncomingInitialized = true
                lastKnownIncomingTailId = tail?.id
            }
        } else if (tail != null && tail.id != lastKnownIncomingTailId) {
            lastKnownIncomingTailId = tail.id
            if (tail.senderId != viewModel.currentUserId && !tail.deleted) {
                viewModel.playIncomingSoundCue()
                val totalVisible = listState.layoutInfo.totalItemsCount
                val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                if (totalVisible > 4 && lastVisible < (totalVisible - 3)) {
                    pendingScrolledUnreadCount++
                }
            }
        }
    }
    val threadCountsByMessageId = remember(rawMessages) {
        rawMessages
            .mapNotNull { msg -> msg.replyToId?.takeIf { !msg.deleted && it.isNotBlank() } }
            .groupingBy { it }
            .eachCount()
    }
    val windowedMessages = remember(rawMessages, visibleMessageLimit) {
        if (rawMessages.size <= visibleMessageLimit) rawMessages
        else rawMessages.takeLast(visibleMessageLimit)
    }
    val hasOlderMessages = (rawMessages.size > windowedMessages.size) || hasMoreHistory

    val displayedMessages = remember(windowedMessages, rawMessages, showInChatSearch, inChatQuery, inChatFilter, savedCategoryFilter) {
        val baseList = if (!showInChatSearch) {
            windowedMessages
        } else if (inChatQuery.isBlank() && !inChatFilter.isActive) {
            windowedMessages
        } else {
            val nowMs = System.currentTimeMillis()
            val cutoffMs = inChatFilter.daysWindow?.let { nowMs - it * 86_400_000L }
            rawMessages.filter { msg ->
                if (msg.deleted) return@filter false
                val qMatch = inChatQuery.isBlank() ||
                    msg.text.contains(inChatQuery, ignoreCase = true) ||
                    msg.senderName.contains(inChatQuery, ignoreCase = true) ||
                    (msg.fileName?.contains(inChatQuery, ignoreCase = true) == true) ||
                    (msg.pollQuestion?.contains(inChatQuery, ignoreCase = true) == true)
                val senderMatch = inChatFilter.senderUid == null || msg.senderId == inChatFilter.senderUid
                val typeMatch = inChatFilter.mediaType == null || msg.resolvedType() == inChatFilter.mediaType
                val impMatch = !inChatFilter.importantOnly || msg.important
                val dateMatch = cutoffMs == null || (msg.createdAt?.toDate()?.time ?: nowMs) >= cutoffMs
                qMatch && senderMatch && typeMatch && impMatch && dateMatch
            }
        }
        when (savedCategoryFilter) {
            "LINKS" -> baseList.filter { !it.deleted && (it.text.contains("http://", ignoreCase = true) || it.text.contains("https://", ignoreCase = true)) }
            "IMAGES" -> baseList.filter { !it.deleted && (it.resolvedType() == MessageType.IMAGE || it.resolvedType() == MessageType.VIDEO) }
            "AUDIO" -> baseList.filter { !it.deleted && it.resolvedType() == MessageType.AUDIO }
            "FILES" -> baseList.filter { !it.deleted && it.resolvedType() == MessageType.FILE }
            "IMPORTANT" -> baseList.filter { !it.deleted && it.important }
            else -> baseList
        }
    }

    var focusHandled by remember(focusMessageId) { mutableStateOf(focusMessageId.isBlank()) }
    LaunchedEffect(focusMessageId, rawMessages, displayedMessages.size) {
        if (focusMessageId.isNotBlank() && rawMessages.isNotEmpty() && !focusHandled) {
            viewModel.ensureMessageVisible(rawMessages, focusMessageId)
            val idx = displayedMessages.indexOfFirst { it.id == focusMessageId }
            if (idx >= 0) {
                focusHandled = true
                val offset = if (hasOlderMessages && !showInChatSearch) 1 else 0
                listState.animateScrollToItem(idx + offset)
                highlightedMessageId = focusMessageId
                delay(1800L)
                highlightedMessageId = null
            }
        }
    }

    var firstUnreadId by remember { mutableStateOf<String?>(null) }
    var lastTailId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(displayedMessages.lastOrNull()?.id, displayedMessages.size, showInChatSearch) {
        if (firstUnreadId == null && rawMessages.isNotEmpty()) {
            firstUnreadId = rawMessages.firstOrNull {
                it.senderId != viewModel.currentUserId && viewModel.currentUserId !in it.readBy
            }?.id
        }
        val tail = displayedMessages.lastOrNull()
        val tailId = tail?.id
        if (displayedMessages.isNotEmpty() && !showInChatSearch && focusHandled && tailId != lastTailId) {
            val isInitialScroll = lastTailId == null
            val isOwnNewMessage = tail?.senderId == viewModel.currentUserId
            val offset = if (hasOlderMessages) 1 else 0
            val lastVisibleIdx = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            val isNearBottom = lastVisibleIdx >= (displayedMessages.lastIndex + offset - 3)
            lastTailId = tailId
            if (isInitialScroll || isOwnNewMessage || isNearBottom) {
                listState.animateScrollToItem(displayedMessages.lastIndex + offset)
            }
        }
    }

    val latestDisplayedMessages by rememberUpdatedState(displayedMessages)
    val latestHasOlder by rememberUpdatedState(hasOlderMessages)
    val latestShowInChatSearch by rememberUpdatedState(showInChatSearch)
    val unreadBannerCountAfterFirst = remember(
        displayedMessages,
        firstUnreadId,
        showInChatSearch,
        viewModel.currentUserId,
    ) {
        if (showInChatSearch || firstUnreadId == null) {
            0
        } else {
            val startIdx = displayedMessages.indexOfFirst { it.id == firstUnreadId }
            if (startIdx < 0) {
                0
            } else {
                var count = 0
                for (i in startIdx until displayedMessages.size) {
                    val msg = displayedMessages[i]
                    if (msg.senderId != viewModel.currentUserId && viewModel.currentUserId !in msg.readBy) {
                        count++
                    }
                }
                count
            }
        }
    }
    val messageDisplayMetadata = remember(displayedMessages, firstUnreadId, unreadBannerCountAfterFirst) {
        buildChatMessageDisplayMetadata(
            messages = displayedMessages,
            firstUnreadId = firstUnreadId,
            unreadBannerCountAfterFirst = unreadBannerCountAfterFirst,
        )
    }
    val latestMessageMetadata by rememberUpdatedState(messageDisplayMetadata)

    val showScrollToBottom by remember {
        derivedStateOf {
            val total = latestDisplayedMessages.size
            val offset = if (latestHasOlder && !latestShowInChatSearch) 1 else 0
            val lastVisible = (listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) - offset
            total > 4 && lastVisible < (total - 2)
        }
    }
    LaunchedEffect(showScrollToBottom) {
        if (!showScrollToBottom && pendingScrolledUnreadCount > 0) {
            pendingScrolledUnreadCount = 0
        }
    }

    val floatingDateLabel by remember {
        derivedStateOf {
            val offset = if (latestHasOlder && !latestShowInChatSearch) 1 else 0
            val metaList = latestMessageMetadata
            if (metaList.isEmpty()) return@derivedStateOf ""
            val visibleMessageIndices = listState.layoutInfo.visibleItemsInfo
                .map { it.index - offset }
                .filter { it in metaList.indices }
            if (visibleMessageIndices.isEmpty()) return@derivedStateOf ""
            val firstMeta = metaList[visibleMessageIndices.first()]
            val inlineHeaderAlreadyVisible = visibleMessageIndices.any { idx ->
                metaList[idx].showDateHeader && metaList[idx].dateLabel == firstMeta.dateLabel
            }
            if (inlineHeaderAlreadyVisible) "" else firstMeta.dateLabel
        }
    }

    var pendingPickerKind by remember { mutableStateOf<MediaAttachmentKind?>(null) }

    val multiVisualMediaPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(10),
        onResult = { uris ->
            if (uris.isNotEmpty()) {
                viewModel.stagePickedMediaUris(uris, pendingPickerKind)
            }
            pendingPickerKind = null
        },
    )

    val multiMediaDocumentFallbackLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
        onResult = { uris ->
            if (uris.isNotEmpty()) {
                viewModel.stagePickedMediaUris(uris, pendingPickerKind)
            }
            pendingPickerKind = null
        },
    )

    fun launchGalleryMediaPicker(
        mediaType: ActivityResultContracts.PickVisualMedia.VisualMediaType,
        forcedKind: MediaAttachmentKind?,
        fallbackMimeFilter: Array<String>,
    ) {
        pendingPickerKind = forcedKind
        val pickerAvailable = runCatching {
            ActivityResultContracts.PickVisualMedia.isPhotoPickerAvailable(context)
        }.getOrDefault(true)
        if (pickerAvailable) {
            runCatching {
                multiVisualMediaPickerLauncher.launch(PickVisualMediaRequest(mediaType))
            }.onFailure {
                multiMediaDocumentFallbackLauncher.launch(fallbackMimeFilter)
            }
        } else {
            multiMediaDocumentFallbackLauncher.launch(fallbackMimeFilter)
        }
    }

    @SuppressLint("MissingPermission")
    fun fetchLocationForPreview() {
        if (isFetchingLocation) return
        scope.launch {
            isFetchingLocation = true
            try {
                val fused = LocationServices.getFusedLocationProviderClient(context)
                val loc = runCatching {
                    fused.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null).await()
                }.getOrNull() ?: runCatching {
                    fused.lastLocation.await()
                }.getOrNull()

                if (loc == null) {
                    snackbarHostState.showSnackbar("تعذر تحديد موقعك الحالي. تأكد من تفعيل خدمة الموقع (GPS)")
                } else {
                    val label = withContext(Dispatchers.IO) {
                        runCatching {
                            @Suppress("DEPRECATION")
                            val list = Geocoder(context, Locale.forLanguageTag("ar")).getFromLocation(loc.latitude, loc.longitude, 1)
                            val addr = list?.firstOrNull()
                            listOfNotNull(addr?.thoroughfare, addr?.locality, addr?.countryName)
                                .filter { it.isNotBlank() }
                                .joinToString("، ")
                        }.getOrNull().orEmpty()
                    }.ifBlank {
                        String.format(Locale.US, "%.5f, %.5f", loc.latitude, loc.longitude)
                    }
                    pendingLocationDraftState.value = PendingLocationDraft(
                        lat = loc.latitude,
                        lng = loc.longitude,
                        label = label,
                        accuracyMeters = if (loc.hasAccuracy()) loc.accuracy else null,
                    )
                }
            } finally {
                isFetchingLocation = false
            }
        }
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
        onResult = { grants ->
            val granted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
            if (granted) {
                fetchLocationForPreview()
            } else {
                scope.launch {
                    snackbarHostState.showSnackbar("يرجى منح صلاحية الموقع لمشاركة موقعك الحالي")
                }
            }
        },
    )

    val documentPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            if (uri != null) {
                scope.launch {
                    ChatMediaManager.inspectAndStageFileUri(context, uri, ownerUid = viewModel.currentUserId)
                        .onSuccess { staged -> viewModel.sendStagedFile(staged) }
                        .onFailure { err ->
                            snackbarHostState.showSnackbar(err.localizedMessage ?: "تعذر إرفاق الملف")
                        }
                }
            }
        }
    )

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { granted ->
            if (granted) {
                voiceManager.startRecording(scope).onFailure { err ->
                    scope.launch {
                        snackbarHostState.showSnackbar(err.localizedMessage ?: "تعذر بدء التسجيل الصوتي")
                    }
                }
            } else {
                scope.launch {
                    snackbarHostState.showSnackbar("يرجى منح صلاحية الميكروفون لتسجيل الرسائل الصوتية")
                }
            }
        }
    )

    val voiceCallMicPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { granted ->
            if (granted) {
                viewModel.initiateCall(CallType.AUDIO, onStartCall)
            } else {
                scope.launch {
                    snackbarHostState.showSnackbar("يرجى منح صلاحية الميكروفون لإجراء المكالمة الصوتية")
                }
            }
        }
    )

    val videoCallPermissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
        onResult = { result ->
            val hasMic = result[Manifest.permission.RECORD_AUDIO] == true ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            val hasCam = result[Manifest.permission.CAMERA] == true ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
            if (hasMic && hasCam) {
                viewModel.initiateCall(CallType.VIDEO, onStartCall)
            } else {
                scope.launch {
                    snackbarHostState.showSnackbar("يرجى منح صلاحيتي الميكروفون والكاميرا لإجراء مكالمة الفيديو")
                }
            }
        }
    )

    BackHandler {
        when {
            selectionMode -> viewModel.clearSelection()
            showInChatSearch -> {
                showInChatSearch = false
                inChatQuery = ""
            }
            showEmojiDrawerState.value -> showEmojiDrawerState.value = false
            else -> onBack()
        }
    }

    val chat = (chatState as? UiState.Success)?.data
    val title = chat?.displayTitle(viewModel.currentUserId, directoryMap) ?: "المحادثة"
    val chatType = chat?.resolvedType() ?: ChatType.DIRECT
    val isGroup = chatType == ChatType.GROUP
    val isChannel = chatType == ChatType.CHANNEL
    val isGroupOrChannel = isGroup || isChannel
    val isSavedMessages = chat != null && !isGroupOrChannel && chat.participantIds.size <= 1
    val canPost = chat?.canPost(viewModel.currentUserId) ?: true
    val canCreatePoll = chat?.canCreatePoll(viewModel.currentUserId) ?: true
    val isAdminUser = chat != null && viewModel.currentUserId in chat.adminIds
    val isCurrentChatMuted = viewModel.chatId in (profile?.mutedChatIds ?: emptyList())
    val peerId = chat?.peerId(viewModel.currentUserId)
    val peerDirUser = remember(peerId, directoryMap) {
        peerId?.let { id -> directoryMap[id] }
    }
    val isPeerBlocked = peerId != null && peerId in (profile?.blockedUserIds ?: emptyList())
    val typingSummary = remember(typingNames, isGroup) {
        Chat.formatTypingSummary(typingNames, isGroup)
    }

    val syncedThemeParts = chat?.resolvedThemePreset()?.split("|").orEmpty()
    val effectiveWallpaper = perChatWallpaper
        ?: syncedThemeParts.getOrNull(0)?.takeIf { it.isNotBlank() }?.let { WallpaperPreset.fromRaw(it) }
        ?: globalWallpaper
    val effectiveAccent = perChatAccent
        ?: syncedThemeParts.getOrNull(1)?.takeIf { it.isNotBlank() }?.let { AppAccentPalette.fromRaw(it) }
        ?: globalAccent

    val scrollToMessage: (String) -> Unit = { targetId ->
        viewModel.ensureMessageVisible(rawMessages, targetId)
        val idx = displayedMessages.indexOfFirst { it.id == targetId }
        if (idx >= 0) {
            scope.launch {
                val offset = if (hasOlderMessages && !showInChatSearch) 1 else 0
                listState.animateScrollToItem(idx + offset)
                highlightedMessageId = targetId
                delay(1400L)
                highlightedMessageId = null
            }
        }
    }

    WesalTheme(
        wallpaperPreset = effectiveWallpaper,
        accentPalette = effectiveAccent,
        bubbleStyle = bubbleStyle,
        fontScale = fontScale,
        themeMode = themeMode,
    ) {
        val themedGlass = LocalWesalColors.current
        WesalSkyProvider(modifier = Modifier.fillMaxSize()) {
            Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
        topBar = {
            val overflowMenuActions = buildList {
                add(
                    TopBarOverflowAction(
                        label = if (showInChatSearch) "إغلاق البحث" else "بحث متقدم في المحادثة",
                        icon = Icons.Rounded.Search,
                    ) {
                        showInChatSearch = !showInChatSearch
                        if (!showInChatSearch) {
                            inChatQuery = ""
                            viewModel.resetInChatFilter()
                        }
                    }
                )
                if (chat != null) {
                    add(
                        TopBarOverflowAction(
                            label = "تخصيص المظهر والاختفاء",
                            icon = Icons.Rounded.Palette,
                        ) {
                            showCustomizationSheetState.value = true
                        }
                    )
                    add(
                        TopBarOverflowAction(
                            label = if (chatScheduledMessages.isEmpty()) "الرسائل المجدولة" else "المجدولة (${chatScheduledMessages.size})",
                            icon = Icons.Rounded.Schedule,
                        ) {
                            showScheduledQueueSheetState.value = true
                        }
                    )
                    if (aiFeaturesOptIn) {
                        add(
                            TopBarOverflowAction(
                                label = "ملخص وردود ذكية",
                                icon = Icons.Rounded.AutoAwesome,
                            ) {
                                showSmartToolsSheetState.value = true
                                viewModel.runSmartThreadTools(rawMessages)
                            }
                        )
                    }
                }
                if (chat != null && !isSavedMessages) {
                    if (isGroup) {
                        add(
                            TopBarOverflowAction(
                                label = "أنشطة ومهام المجموعة",
                                icon = Icons.Rounded.Event,
                            ) {
                                showGroupActivitiesSheetState.value = true
                            }
                        )
                    }
                    add(
                        TopBarOverflowAction(
                            label = when {
                                isChannel -> "معلومات القناة"
                                isGroup -> "معلومات المجموعة"
                                else -> "عرض جهة الاتصال"
                            },
                            icon = Icons.Rounded.Info,
                        ) {
                            if (isGroupOrChannel) onOpenGroupInfo(chat.id)
                            else if (peerId != null) onOpenContactInfo(peerId)
                        }
                    )
                }
                if (chat != null) {
                    add(
                        TopBarOverflowAction(
                            label = if (isCurrentChatMuted) "تفعيل الإشعارات" else "كتم الإشعارات",
                            icon = if (isCurrentChatMuted) Icons.Rounded.NotificationsActive else Icons.AutoMirrored.Rounded.VolumeOff,
                        ) {
                            viewModel.toggleMuteCurrentChat()
                        }
                    )
                }
                if (!isGroupOrChannel && !isSavedMessages && peerId != null) {
                    add(
                        TopBarOverflowAction(
                            label = if (isPeerBlocked) "إلغاء حظر المستخدم" else "حظر المستخدم",
                            icon = Icons.Rounded.Block,
                            isDestructive = true,
                        ) {
                            viewModel.toggleBlockPeer(peerId)
                        }
                    )
                }
            }

            WesalConversationHeader(
                isSelectionMode = selectionMode,
                isSearchExpanded = showInChatSearch,
                searchQuery = inChatQuery,
                onSearchQueryChange = { inChatQuery = it },
                onCollapseSearch = { showInChatSearch = false },
                selectionContent = {
                    IconButton(onClick = { viewModel.clearSelection() }, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = "إغلاق التحديد", tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(23.dp))
                    }
                    Text(
                        text = "${selectedMessageIds.size} محدد",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                    val selectedMsgs = rawMessages.filter { it.id in selectedMessageIds }
                    IconButton(
                        onClick = {
                            val combined = selectedMsgs.filter { it.text.isNotBlank() && !it.deleted }
                                .joinToString("\n") { it.text }
                            if (combined.isNotBlank()) {
                                clipboard.setText(AnnotatedString(combined))
                                scope.launch { snackbarHostState.showSnackbar("تم نسخ المحدد") }
                            }
                            viewModel.clearSelection()
                        },
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = "نسخ", tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(22.dp))
                    }
                    IconButton(
                        onClick = { messagesToForwardState.value = selectedMsgs },
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Forward, contentDescription = "إعادة توجيه", tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(22.dp))
                    }
                    if (selectedMsgs.any { it.senderId == viewModel.currentUserId && !it.deleted }) {
                        IconButton(
                            onClick = { viewModel.deleteSelectedMessages(rawMessages) },
                            modifier = Modifier.size(48.dp),
                        ) {
                            Icon(
                                Icons.Rounded.Delete,
                                contentDescription = "حذف",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                },
                normalContent = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("chat_back_button"),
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
                            .clickable(enabled = chat != null && !isSavedMessages) {
                                if (chat != null && !isSavedMessages) {
                                    if (isGroupOrChannel) onOpenGroupInfo(chat.id)
                                    else if (peerId != null) onOpenContactInfo(peerId)
                                }
                            }
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (isChannel) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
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
                                size = 44.dp,
                                online = !isGroup && !isSavedMessages && peerDirUser?.online == true && peerDirUser.showOnlineStatus,
                                isGroup = isGroup,
                                isSavedMessages = isSavedMessages,
                                photoUrl = if (!isGroup && !isSavedMessages) peerDirUser?.visiblePhotoUrl() else null,
                                photoBase64 = if (!isGroup && !isSavedMessages) peerDirUser?.visiblePhotoBase64() else null,
                                framePreset = if (!isGroup && !isSavedMessages) peerDirUser?.resolvedAvatarFrame() ?: AvatarFramePreset.CLASSIC else AvatarFramePreset.CLASSIC,
                                modifier = Modifier.wesalSharedElement("chat_avatar_${viewModel.chatId}"),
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
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                if (!isGroup && !isChannel && !isSavedMessages && peerDirUser != null) {
                                    WesalProfileBadgeIcon(
                                        badge = peerDirUser.resolvedProfileBadge(),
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
                                    )
                                }
                            } else {
                                val disappearSuffix = if (chat != null && chat.disappearAfterSeconds > 0L) " • ⏱ اختفاء تلقائي" else ""
                                val peerPres = peerDirUser?.visiblePresenceStatus()
                                val peerCustomText = peerDirUser?.visibleCustomStatusText().orEmpty()
                                val peerHandlePrefix = peerDirUser?.username?.takeIf { it.isNotBlank() }?.let { "@$it • " }.orEmpty()
                                val isPeerOnlineNow = !isGroupOrChannel && !isSavedMessages && peerDirUser?.online == true && peerDirUser.showOnlineStatus
                                val subtitle = when {
                                    chat == null -> ""
                                    isSavedMessages -> "مفكرتك السحابية الخاصة"
                                    isChannel -> "${chat.effectiveMemberCount()} مشترك • قناة"
                                    isGroup -> "${chat.participantIds.size} أعضاء"
                                    peerDirUser != null && peerDirUser.showOnlineStatus -> when {
                                        peerCustomText.isNotBlank() -> "$peerHandlePrefix${peerPres?.badgeEmoji ?: ""} $peerCustomText".trim()
                                        peerPres != null && peerPres != PresenceStatus.AVAILABLE ->
                                            "$peerHandlePrefix${peerPres.badgeEmoji} ${peerPres.labelAr} • ${formatLastSeen(peerDirUser.online, peerDirUser.lastSeenAt)}"
                                        else -> "$peerHandlePrefix${formatLastSeen(peerDirUser.online, peerDirUser.lastSeenAt)}"
                                    }
                                    peerHandlePrefix.isNotBlank() -> "${peerHandlePrefix.removeSuffix(" • ")} • متصل عبر وصال"
                                    else -> "متصل عبر وصال"
                                } + disappearSuffix
                                if (subtitle.isNotEmpty()) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        if (isPeerOnlineNow) {
                                            Box(
                                                modifier = Modifier
                                                    .size(7.dp)
                                                    .clip(CircleShape)
                                                    .background(themedGlass.onlinePulse),
                                            )
                                        }
                                        Text(
                                            text = subtitle,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (isPeerOnlineNow) themedGlass.onlinePulse else MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontWeight = if (isPeerOnlineNow) FontWeight.SemiBold else FontWeight.Normal,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(0.dp),
                    ) {
                        if (chat != null && !isGroupOrChannel && !isSavedMessages && !isPeerBlocked) {
                            IconButton(
                                onClick = {
                                    val hasMic = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.RECORD_AUDIO,
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (hasMic) {
                                        viewModel.initiateCall(CallType.AUDIO, onStartCall)
                                    } else {
                                        voiceCallMicPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("start_audio_call_button"),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .background(themedGlass.surfaceTierInner.copy(alpha = 0.85f))
                                        .border(0.7.dp, themedGlass.glassBorderSubtle.copy(alpha = 0.45f), CircleShape),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        Icons.Rounded.Call,
                                        contentDescription = "مكالمة صوتية",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(19.dp),
                                    )
                                }
                            }

                            IconButton(
                                onClick = {
                                    val hasMic = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.RECORD_AUDIO,
                                    ) == PackageManager.PERMISSION_GRANTED
                                    val hasCam = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.CAMERA,
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (hasMic && hasCam) {
                                        viewModel.initiateCall(CallType.VIDEO, onStartCall)
                                    } else {
                                        videoCallPermissionsLauncher.launch(
                                            arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA)
                                        )
                                    }
                                },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("start_video_call_button"),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .background(themedGlass.surfaceTierInner.copy(alpha = 0.85f))
                                        .border(0.7.dp, themedGlass.glassBorderSubtle.copy(alpha = 0.45f), CircleShape),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        Icons.Rounded.Videocam,
                                        contentDescription = "مكالمة فيديو",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(19.dp),
                                    )
                                }
                            }
                        }

                        WesalOverflowMenuButton(
                            actions = overflowMenuActions,
                            buttonTestTag = "chat_overflow_button",
                        )
                    }
                },
                extraBannerContent = {
                    AnimatedVisibility(visible = !isOnline) {
                        ChatConnectivityStatusBanner(
                            isOnline = isOnline,
                            pendingCount = pendingMessagesCount,
                        )
                    }
                    val pinnedId = chat?.pinnedMessageId
                    val pinnedPreview = chat?.pinnedMessagePreview
                    AnimatedVisibility(visible = isSavedMessages && !showInChatSearch) {
                        SavedMessagesFilterStrip(
                            selectedCategory = savedCategoryFilter,
                            onSelectCategory = { savedCategoryFilter = it },
                        )
                    }
                    AnimatedVisibility(visible = showInChatSearch) {
                        InChatAdvancedSearchFilterStrip(
                            filter = inChatFilter,
                            currentUserId = viewModel.currentUserId,
                            peerId = peerId,
                            peerName = peerDirUser?.displayName,
                            onUpdateFilter = viewModel::updateInChatFilter,
                            onReset = {
                                inChatQuery = ""
                                viewModel.resetInChatFilter()
                            },
                        )
                    }
                    ChatRoomMiniVoicePlayerSlot(
                        voiceManager = voiceManager,
                        rawMessages = rawMessages,
                        chatId = viewModel.chatId,
                    )
                    AnimatedVisibility(visible = !pinnedId.isNullOrBlank() && !pinnedPreview.isNullOrBlank()) {
                        if (!pinnedId.isNullOrBlank() && !pinnedPreview.isNullOrBlank()) {
                            PinnedMessageGlassBar(
                                preview = pinnedPreview,
                                onClick = { scrollToMessage(pinnedId) },
                                onUnpin = { viewModel.unpinMessage() },
                            )
                        }
                    }
                    val activeReminder = chatReminders.firstOrNull()
                    if (activeReminder != null) {
                        UnreadReminderBanner(
                            reminder = activeReminder,
                            onJumpClick = { scrollToMessage(activeReminder.messageId) },
                            onDismiss = { viewModel.dismissReminder(activeReminder.id) },
                        )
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
                ChatAuroraWallpaper(preset = effectiveWallpaper)
            }

            Column(
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxSize()
                    .padding(top = innerPadding.calculateTopPadding()),
            ) {
                ChatRoomMediaPrepBannerSlot(
                    viewModel = viewModel,
                    onMediaSentSuccess = { lottieSuccessMessage = "تم إرسال الوسائط بنجاح" },
                )

                Box(modifier = Modifier.weight(1f)) {
                    when (val state = messagesState) {
                        is UiState.Loading -> {
                            Column(
                                modifier = Modifier.fillMaxSize(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                WesalLottieStatusPill(
                                    label = "جارٍ تحميل الرسائل…",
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
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                EmptyStatePanel(
                                    icon = Icons.AutoMirrored.Rounded.Send,
                                    title = "تعذر تحميل الرسائل",
                                    subtitle = state.message,
                                    isError = true,
                                )
                            }
                        }
                        is UiState.Success -> {
                            if (displayedMessages.isEmpty()) {
                                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    EmptyStatePanel(
                                        icon = if (showInChatSearch) Icons.Rounded.Search else Icons.AutoMirrored.Rounded.Send,
                                        title = if (showInChatSearch) "لا توجد نتائج مطابقة" else stringResource(id = R.string.empty_messages_title),
                                        subtitle = if (showInChatSearch) "جرّب كلمات بحث أخرى داخل المحادثة" else stringResource(id = R.string.empty_messages_subtitle),
                                    )
                                }
                            } else {
                                val activePlayingId by remember(voiceManager) {
                                    voiceManager.playbackState
                                        .map { it.playingMessageId }
                                        .distinctUntilChanged()
                                }.collectAsStateWithLifecycle(initialValue = null)
                                LaunchedEffect(listState, hasOlderMessages, showInChatSearch) {
                                    if (!hasOlderMessages || showInChatSearch) return@LaunchedEffect
                                    snapshotFlow {
                                        val firstVisible = listState.firstVisibleItemIndex
                                        lastTailId != null &&
                                            !isLoadingOlder &&
                                            listState.isScrollInProgress &&
                                            firstVisible <= 1 &&
                                            listState.layoutInfo.totalItemsCount > 6
                                    }
                                        .distinctUntilChanged()
                                        .collect { nearTop ->
                                            if (nearTop) {
                                                viewModel.expandVisibleWindowOrLoadOlder()
                                            }
                                        }
                                }
                                LazyColumn(
                                    state = listState,
                                    modifier = Modifier.fillMaxSize(),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 14.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    if (hasOlderMessages && !showInChatSearch) {
                                        item(key = "load_older_messages") {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(bottom = 6.dp),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                FrostedGlassSurface(
                                                    shape = RoundedCornerShape(18.dp),
                                                    containerColor = glass.glassHigh,
                                                    elevation = 3.dp,
                                                    onClick = { if (!isLoadingOlder) viewModel.expandVisibleWindowOrLoadOlder() },
                                                ) {
                                                    if (isLoadingOlder) {
                                                        Row(
                                                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                        ) {
                                                            WesalLottieLoadingIndicator(size = 20.dp)
                                                            Text(
                                                                text = "جارٍ تحميل رسائل أقدم…",
                                                                style = MaterialTheme.typography.labelLarge,
                                                                color = MaterialTheme.colorScheme.primary,
                                                            )
                                                        }
                                                    } else {
                                                        val hiddenLocalCount = (rawMessages.size - windowedMessages.size).coerceAtLeast(0)
                                                        Text(
                                                            text = if (hiddenLocalCount > 0) "تحميل رسائل أقدم ($hiddenLocalCount)" else "تحميل رسائل أقدم",
                                                            style = MaterialTheme.typography.labelLarge,
                                                            color = MaterialTheme.colorScheme.primary,
                                                            fontWeight = FontWeight.Bold,
                                                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    itemsIndexed(
                                        items = displayedMessages,
                                        key = { _, msg -> msg.id },
                                        contentType = { _, msg -> msg.resolvedType() },
                                    ) { index, message ->
                                        val meta = messageDisplayMetadata.getOrNull(index)
                                            ?: ChatMessageDisplayMeta(
                                                showDateHeader = index == 0,
                                                dateLabel = formatDateSeparator(message.createdAt),
                                                hasUnreadDivider = firstUnreadId == message.id && unreadBannerCountAfterFirst > 0,
                                                isFirstInCluster = true,
                                                isLastInCluster = true,
                                            )
                                        val showDateHeader = meta.showDateHeader
                                        val hasUnreadDivider = meta.hasUnreadDivider
                                        val isFirstInCluster = meta.isFirstInCluster
                                        val isLastInCluster = meta.isLastInCluster
                                        val reducedMotion = com.example.ui.theme.LocalWesalReducedMotion.current
                                        Column(
                                            modifier = Modifier.animateItem(
                                                fadeInSpec = com.example.ui.theme.WesalMotion.itemFadeInSpec(reducedMotion),
                                                placementSpec = com.example.ui.theme.WesalMotion.itemPlacementSpec(reducedMotion),
                                                fadeOutSpec = com.example.ui.theme.WesalMotion.itemFadeOutSpec(reducedMotion),
                                            ),
                                        ) {
                                            if (showDateHeader) {
                                                GlassDateSeparator(label = meta.dateLabel)
                                            }
                                            if (hasUnreadDivider) {
                                                UnreadMessagesDivider(count = unreadBannerCountAfterFirst)
                                            }
                                            val isAudioMsg = remember(message.type) { message.resolvedType() == MessageType.AUDIO }
                                            val isActiveAudio = isAudioMsg &&
                                                (activePlayingId == message.id || activePlayingId == message.effectiveMessageId())
                                            val itemPlaybackState by if (isActiveAudio) {
                                                voiceManager.playbackState.collectAsStateWithLifecycle()
                                            } else {
                                                remember { mutableStateOf(IdleBubblePlaybackState) }
                                            }
                                            GlassMessageBubble(
                                            message = message,
                                            isMine = if (isChannel) false else message.senderId == viewModel.currentUserId,
                                            isGroupChat = isGroup,
                                            currentUserId = viewModel.currentUserId,
                                            selectionMode = selectionMode,
                                            isSelected = message.id in selectedMessageIds,
                                            isHighlighted = highlightedMessageId == message.id,
                                            playbackState = itemPlaybackState,
                                            isChannelChat = isChannel,
                                            isAdminUser = isAdminUser,
                                            isFirstInCluster = isFirstInCluster,
                                            isLastInCluster = isLastInCluster,
                                            senderPhotoBase64 = if (message.senderId == viewModel.currentUserId) {
                                                profile?.photoBase64
                                            } else {
                                                directoryMap[message.senderId]?.visiblePhotoBase64()
                                            },
                                            onToggleAudio = {
                                                val b64 = message.mediaBase64.orEmpty()
                                                if (!message.mediaUrl.isNullOrBlank() ||
                                                    !message.storagePath.isNullOrBlank() ||
                                                    !message.localFilePath.isNullOrBlank() ||
                                                    b64.isNotBlank()
                                                ) {
                                                    voiceManager.togglePlayback(
                                                        messageId = message.effectiveMessageId(),
                                                        base64 = b64,
                                                        scope = scope,
                                                        title = "رسالة صوتية من ${message.senderName}",
                                                        chatId = message.chatId.takeIf { it.isNotBlank() } ?: viewModel.chatId,
                                                        mediaUrl = message.mediaUrl,
                                                        storagePath = message.storagePath,
                                                        localFilePath = message.localFilePath,
                                                    )
                                                }
                                            },
                                            onOpenImageMessage = { msg -> fullscreenImageMessageState.value = msg },
                                            onOpenVideo = { msg -> fullscreenVideoMessageState.value = msg },
                                            onOpenFile = {
                                                scope.launch {
                                                    ChatMediaManager.resolveAndBuildOpenFileIntent(context, message)
                                                        .onSuccess { intent ->
                                                            if (context !is android.app.Activity) {
                                                                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                            }
                                                            runCatching { context.startActivity(intent) }
                                                                .onFailure {
                                                                    snackbarHostState.showSnackbar("لا يوجد تطبيق متاح لفتح هذا الملف")
                                                                }
                                                        }
                                                        .onFailure { err ->
                                                            snackbarHostState.showSnackbar(
                                                                err.localizedMessage ?: "تعذر فتح هذا الملف"
                                                            )
                                                        }
                                                }
                                            },
                                            onReplySwipe = {
                                                if (canPost) {
                                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    viewModel.setReplyTarget(message)
                                                }
                                            },
                                            onReplyPreviewClick = {
                                                message.replyToId?.let(scrollToMessage)
                                            },
                                            onReactionClick = { emoji ->
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                val alreadyReacted = message.reactions[viewModel.currentUserId] == emoji
                                                if (!alreadyReacted) {
                                                    launchReactionBurst(
                                                        emoji,
                                                        if (isChannel) false else message.senderId == viewModel.currentUserId,
                                                    )
                                                }
                                                viewModel.toggleReaction(message, emoji)
                                            },
                                            onVotePoll = { msg, optIdx -> viewModel.votePoll(msg, optIdx) },
                                            onClosePoll = { msg -> viewModel.closePoll(msg.id) },
                                            onChannelPostSeen = { msg -> viewModel.trackChannelPostView(msg) },
                                            onLongClick = { overlayMessageState.value = message },
                                            onSelectToggle = { viewModel.toggleMessageSelection(message.id) },
                                            replyCount = threadCountsByMessageId[message.id] ?: 0,
                                            onOpenThread = { threadRootMessageState.value = message },
                                            onViewEditHistory = { editHistoryMessageState.value = message },
                                            onSeekAudio = { frac -> voiceManager.seekToFraction(message.effectiveMessageId(), frac, commit = false) },
                                            onScrubAudioStart = { voiceManager.beginScrubbing(message.effectiveMessageId()) },
                                            onScrubAudioEnd = { frac -> voiceManager.endScrubbing(message.effectiveMessageId(), frac) },
                                            onCycleAudioSpeed = { voiceManager.cyclePlaybackSpeed() },
                                            onDownloadAudio = {
                                                val b64 = message.mediaBase64
                                                val remoteUrl = message.mediaUrl
                                                if (!remoteUrl.isNullOrBlank() || !message.storagePath.isNullOrBlank() || !b64.isNullOrBlank()) {
                                                    scope.launch {
                                                        voiceManager.exportVoiceNoteToDeviceAsync(
                                                            messageId = message.effectiveMessageId(),
                                                            mediaUrl = remoteUrl,
                                                            storagePath = message.storagePath,
                                                            base64 = b64,
                                                            fileNameHint = "wesal_${message.effectiveMessageId()}",
                                                            chatId = message.chatId.takeIf { it.isNotBlank() } ?: viewModel.chatId,
                                                        )
                                                            .onSuccess { res ->
                                                                when (res) {
                                                                    is VoiceExportResult.SavedToMusic -> {
                                                                        snackbarHostState.showSnackbar("تم حفظ الصوت في الموسيقى/Wesal (${res.fileName})")
                                                                    }
                                                                    is VoiceExportResult.ShareReady -> {
                                                                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                                                            type = "audio/mp4"
                                                                            putExtra(Intent.EXTRA_STREAM, res.uri)
                                                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                                        }
                                                                        val chooser = Intent.createChooser(shareIntent, "حفظ الرسالة الصوتية").apply {
                                                                            if (context !is android.app.Activity) {
                                                                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                                            }
                                                                        }
                                                                        runCatching { context.startActivity(chooser) }
                                                                            .onFailure {
                                                                                snackbarHostState.showSnackbar("تعذر فتح شاشة المشاركة")
                                                                            }
                                                                    }
                                                                }
                                                            }
                                                            .onFailure { err ->
                                                                snackbarHostState.showSnackbar(err.localizedMessage ?: "تعذر حفظ الملف الصوتي")
                                                            }
                                                    }
                                                }
                                            },
                                            onRevealEphemeral = { msg -> viewModel.markEphemeralRevealed(msg) },
                                            onOpenLocation = { lat, lng, locLabel ->
                                                viewedLocationMessageState.value = Triple(lat, lng, locLabel)
                                            },
                                            translationState = messageTranslations[message.id],
                                            onChangeTranslationLang = { lang ->
                                                viewModel.translateMessageForBubble(message.id, message.text, lang)
                                            },
                                            onCopyTranslation = { translated ->
                                                clipboard.setText(AnnotatedString(translated))
                                                scope.launch { snackbarHostState.showSnackbar("تم نسخ الترجمة") }
                                            },
                                            onDismissTranslation = {
                                                viewModel.dismissMessageTranslation(message.id)
                                            },
                                            voiceTranscriptState = voiceTranscripts[message.id],
                                            aiOptInEnabled = aiFeaturesOptIn,
                                            onTranscribeAudio = {
                                                viewModel.transcribeVoiceNote(message, voiceManager)
                                            },
                                            uploadProgress = uploadProgressMap[message.id],
                                            onRetryUpload = { viewModel.retryMessageSend(message) },
                                            onCancelUpload = { viewModel.dismissOrCancelPendingMessage(message.id) },
                                        )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    androidx.compose.animation.AnimatedVisibility(
                        visible = listState.isScrollInProgress && floatingDateLabel.isNotBlank(),
                        enter = androidx.compose.animation.slideInVertically(
                            animationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow),
                            initialOffsetY = { -it / 2 },
                        ) + fadeIn(tween(150)),
                        exit = fadeOut(tween(140)),
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 10.dp),
                    ) {
                        GlassDateSeparator(label = floatingDateLabel)
                    }

                    androidx.compose.animation.AnimatedVisibility(
                        visible = showScrollToBottom,
                        enter = scaleIn(
                            initialScale = 0.78f,
                            animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
                        ) + fadeIn(tween(150)),
                        exit = scaleOut(targetScale = 0.8f, animationSpec = tween(120)) + fadeOut(tween(120)),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(14.dp),
                    ) {
                        Box(contentAlignment = Alignment.TopEnd) {
                            FrostedGlassSurface(
                                shape = CircleShape,
                                containerColor = glass.glassHigh,
                                elevation = 6.dp,
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    pendingScrolledUnreadCount = 0
                                    scope.launch {
                                        if (displayedMessages.isNotEmpty()) {
                                            val offset = if (hasOlderMessages && !showInChatSearch) 1 else 0
                                            listState.animateScrollToItem(displayedMessages.lastIndex + offset)
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("scroll_to_bottom_fab"),
                            ) {
                                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.KeyboardArrowDown,
                                        contentDescription = "النزول للأسفل",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(26.dp),
                                    )
                                }
                            }
                            if (pendingScrolledUnreadCount > 0) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                    shadowElevation = 2.dp,
                                ) {
                                    Text(
                                        text = if (pendingScrolledUnreadCount > 99) "99+" else pendingScrolledUnreadCount.toString(),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                        }
                    }

                    FloatingReactionBurstHost(
                        bursts = reactionBursts,
                        onBurstFinished = { finishedId ->
                            reactionBursts.removeAll { it.id == finishedId }
                        },
                    )

                    androidx.compose.animation.AnimatedVisibility(
                        visible = lottieSuccessMessage != null,
                        enter = scaleIn(
                            initialScale = 0.85f,
                            animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
                        ) + fadeIn(tween(150)),
                        exit = scaleOut(targetScale = 0.85f, animationSpec = tween(140)) + fadeOut(tween(140)),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 14.dp),
                    ) {
                        WesalLottieStatusPill(
                            label = lottieSuccessMessage.orEmpty(),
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
                            .testTag("chat_typing_indicator"),
                        horizontalArrangement = Arrangement.Start,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            shape = RoundedCornerShape(
                                topStart = 18.dp,
                                topEnd = 18.dp,
                                bottomEnd = 18.dp,
                                bottomStart = 6.dp,
                            ),
                            color = glass.glassHigh,
                            tonalElevation = 2.dp,
                            shadowElevation = 2.dp,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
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

                ChatRoomComposerArea(
                    viewModel = viewModel,
                    voiceManager = voiceManager,
                    inputTextState = inputTextState,
                    showEmojiDrawerState = showEmojiDrawerState,
                    ephemeralNextMediaState = ephemeralNextMediaState,
                    canPost = canPost,
                    isChannel = isChannel,
                    isCurrentChatMuted = isCurrentChatMuted,
                    isPeerBlocked = isPeerBlocked,
                    peerId = peerId,
                    onBack = onBack,
                    onOpenAttachSheet = { showAttachSheetState.value = true },
                    onOpenScheduleDialog = { showScheduleDialogState.value = true },
                    onRequestMicPermission = { micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                    onShowSnackbar = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
                )
            }
        }
    }

    ChatRoomDialogsAndSheets(
        viewModel = viewModel,
        chat = chat,
        rawMessages = rawMessages,
        directoryMap = directoryMap,
        groupActivitiesState = groupActivitiesState,
        bookmarkedMessageIds = bookmarkedMessageIds,
        chatScheduledMessages = chatScheduledMessages,
        perChatWallpaper = perChatWallpaper,
        perChatAccent = perChatAccent,
        perChatNotifMode = perChatNotifMode,
        isChannel = isChannel,
        isAdminUser = isAdminUser,
        canPost = canPost,
        canCreatePoll = canCreatePoll,
        isPeerBlocked = isPeerBlocked,
        aiFeaturesOptIn = aiFeaturesOptIn,
        inputTextState = inputTextState,
        showEmojiDrawerState = showEmojiDrawerState,
        showAttachSheetState = showAttachSheetState,
        showPollSheetState = showPollSheetState,
        overlayMessageState = overlayMessageState,
        messagesToForwardState = messagesToForwardState,
        fullscreenImageMessageState = fullscreenImageMessageState,
        fullscreenVideoMessageState = fullscreenVideoMessageState,
        groupCallPickerTypeState = groupCallPickerTypeState,
        threadRootMessageState = threadRootMessageState,
        editHistoryMessageState = editHistoryMessageState,
        showScheduleDialogState = showScheduleDialogState,
        showScheduledQueueSheetState = showScheduledQueueSheetState,
        showCustomizationSheetState = showCustomizationSheetState,
        showGroupActivitiesSheetState = showGroupActivitiesSheetState,
        pendingLocationDraftState = pendingLocationDraftState,
        viewedLocationMessageState = viewedLocationMessageState,
        isFetchingLocation = isFetchingLocation,
        ephemeralNextMediaState = ephemeralNextMediaState,
        reminderTargetMessageState = reminderTargetMessageState,
        showSmartToolsSheetState = showSmartToolsSheetState,
        onLaunchGalleryMedia = ::launchGalleryMediaPicker,
        onLaunchDocumentPicker = { documentPickerLauncher.launch(arrayOf("*/*")) },
        onRequestLocationShare = {
            val hasFine = android.content.pm.PackageManager.PERMISSION_GRANTED ==
                androidx.core.content.ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.ACCESS_FINE_LOCATION,
                )
            val hasCoarse = android.content.pm.PackageManager.PERMISSION_GRANTED ==
                androidx.core.content.ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                )
            if (hasFine || hasCoarse) {
                fetchLocationForPreview()
            } else {
                locationPermissionLauncher.launch(
                    arrayOf(
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION,
                    )
                )
            }
        },
        onRefreshLocationPreview = ::fetchLocationForPreview,
        onStartCall = onStartCall,
        onShowSnackbar = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
        onReactionBurst = { msg, emoji ->
            val alreadyReacted = msg.reactions[viewModel.currentUserId] == emoji
            if (!alreadyReacted) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                launchReactionBurst(emoji, if (isChannel) false else msg.senderId == viewModel.currentUserId)
            }
        },
    )
    }
    }
}

private val IdleBubblePlaybackState = PlaybackState()

@Composable
private fun ChatRoomMiniVoicePlayerSlot(
    voiceManager: VoiceNoteManager,
    rawMessages: List<Message>,
    chatId: String,
) {
    val scope = rememberCoroutineScope()
    val playbackState by voiceManager.playbackState.collectAsStateWithLifecycle()
    AnimatedVisibility(visible = playbackState.playingMessageId != null) {
        MiniVoicePlayerBanner(
            playbackState = playbackState,
            onTogglePlay = {
                val msgId = playbackState.playingMessageId ?: return@MiniVoicePlayerBanner
                val match = rawMessages.firstOrNull { it.id == msgId || it.effectiveMessageId() == msgId }
                val b64 = match?.mediaBase64.orEmpty()
                voiceManager.togglePlayback(
                    messageId = msgId,
                    base64 = b64,
                    scope = scope,
                    title = playbackState.title,
                    chatId = match?.chatId?.takeIf { it.isNotBlank() } ?: playbackState.chatId ?: chatId,
                    mediaUrl = match?.mediaUrl ?: playbackState.mediaUrl,
                    storagePath = match?.storagePath ?: playbackState.storagePath,
                    localFilePath = playbackState.localFilePath,
                )
            },
            onCycleSpeed = { voiceManager.cyclePlaybackSpeed() },
            onStop = { voiceManager.stopPlayback() },
            onSeek = { fraction ->
                val msgId = playbackState.playingMessageId ?: return@MiniVoicePlayerBanner
                voiceManager.seekToFraction(msgId, fraction, commit = true)
            },
        )
    }
}

@Composable
private fun ChatRoomMediaPrepBannerSlot(
    viewModel: ChatRoomViewModel,
    onMediaSentSuccess: () -> Unit,
) {
    val isPreparingMedia by viewModel.isPreparingMedia.collectAsStateWithLifecycle()
    val isSendingMedia by viewModel.isSendingMedia.collectAsStateWithLifecycle()
    var wasSendingMedia by remember { mutableStateOf(false) }

    LaunchedEffect(isSendingMedia) {
        if (isSendingMedia) {
            wasSendingMedia = true
        } else if (wasSendingMedia) {
            wasSendingMedia = false
            onMediaSentSuccess()
        }
    }

    AnimatedVisibility(visible = isPreparingMedia) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            WesalLottieStatusPill(
                label = "جارٍ ضغط وتجهيز الوسائط…",
                isSuccess = false,
                modifier = Modifier.padding(top = 6.dp, bottom = 4.dp),
            )
        }
    }
}

internal data class ChatMessageDisplayMeta(
    val showDateHeader: Boolean,
    val dateLabel: String,
    val hasUnreadDivider: Boolean,
    val isFirstInCluster: Boolean,
    val isLastInCluster: Boolean,
)

internal fun buildChatMessageDisplayMetadata(
    messages: List<Message>,
    firstUnreadId: String?,
    unreadBannerCountAfterFirst: Int,
    nowMillis: Long = System.currentTimeMillis(),
): List<ChatMessageDisplayMeta> {
    if (messages.isEmpty()) return emptyList()
    val result = ArrayList<ChatMessageDisplayMeta>(messages.size)
    for (index in messages.indices) {
        val message = messages[index]
        val prev = messages.getOrNull(index - 1)
        val next = messages.getOrNull(index + 1)
        val showDateHeader = prev == null || !isSameDay(prev, message, nowMillis)
        val hasUnreadDivider = firstUnreadId == message.id && unreadBannerCountAfterFirst > 0
        val nextStartsNewDay = next == null || !isSameDay(message, next, nowMillis)
        val nextHasUnreadDivider = next != null && firstUnreadId == next.id && unreadBannerCountAfterFirst > 0
        val isFirstInCluster = prev == null || showDateHeader || hasUnreadDivider ||
            prev.senderId != message.senderId || prev.resolvedType() == MessageType.SYSTEM
        val isLastInCluster = next == null || nextStartsNewDay || nextHasUnreadDivider ||
            next.senderId != message.senderId || next.resolvedType() == MessageType.SYSTEM
        result.add(
            ChatMessageDisplayMeta(
                showDateHeader = showDateHeader,
                dateLabel = formatDateSeparator(message.createdAt),
                hasUnreadDivider = hasUnreadDivider,
                isFirstInCluster = isFirstInCluster,
                isLastInCluster = isLastInCluster,
            )
        )
    }
    return result
}

private val chatRoomDayCalendarThreadLocal = ThreadLocal.withInitial { Calendar.getInstance() }

internal fun isSameDay(a: Message, b: Message, nowMillis: Long = System.currentTimeMillis()): Boolean {
    val da = a.createdAt?.toDate() ?: java.util.Date(nowMillis)
    val db = b.createdAt?.toDate() ?: java.util.Date(nowMillis)
    val cal = chatRoomDayCalendarThreadLocal.get() ?: Calendar.getInstance()
    cal.time = da
    val yearA = cal.get(Calendar.YEAR)
    val dayA = cal.get(Calendar.DAY_OF_YEAR)
    cal.time = db
    return yearA == cal.get(Calendar.YEAR) && dayA == cal.get(Calendar.DAY_OF_YEAR)
}
