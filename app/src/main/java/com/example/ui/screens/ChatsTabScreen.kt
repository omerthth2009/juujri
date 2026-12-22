package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.AddComment
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Contacts
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.FolderSpecial
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material.icons.rounded.MarkChatUnread
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.media.ApkShareHelper
import com.example.data.model.AvatarFramePreset
import com.example.data.model.Chat
import com.example.data.model.ChatSortOrder
import com.example.data.model.ChatType
import com.example.data.model.DirectoryUser
import com.example.data.model.PresenceStatus
import com.example.data.model.UiState
import com.example.data.model.UsernameLookupState
import com.example.data.model.UsernamePolicy
import com.example.ui.components.AnimatedTypingDots
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.GlassSkeletonList
import com.example.ui.components.QuickDarkModeToggleButton
import com.example.ui.components.TopBarOverflowAction
import com.example.ui.components.WesalAvatar
import com.example.ui.components.WesalBadgePill
import com.example.ui.components.WesalFilterPill
import com.example.ui.components.WesalListDivider
import com.example.ui.components.WesalPanel
import com.example.ui.components.WesalPrimaryButton
import com.example.ui.components.WesalProfileBadgeIcon
import com.example.ui.components.WesalRiveConnectivityIndicator
import com.example.ui.components.WesalSectionHeader
import com.example.ui.components.WesalSectionTopBar
import com.example.ui.components.WesalTextField
import com.example.ui.components.formatChatListTime
import com.example.ui.components.wesalPressScale
import com.example.ui.components.wesalSharedElement
import com.example.ui.theme.WesalDimens
import com.example.ui.theme.WesalMotion
import com.example.ui.theme.WesalThemeTokens
import com.example.ui.viewmodel.ChatFilter
import com.example.ui.viewmodel.HomeViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatsTabScreen(
    viewModel: HomeViewModel,
    onOpenChat: (String) -> Unit,
    topPadding: Dp = 0.dp,
    bottomPadding: Dp,
    newChatTrigger: Int = 0,
    onOpenGlobalSearch: () -> Unit = {},
    openFoldersTrigger: Int = 0,
    openChannelsTrigger: Int = 0,
    onOpenContactInfo: (String) -> Unit = {},
    onOpenContacts: () -> Unit = {},
    onOpenBookmarks: () -> Unit = {},
    onCreateGroupClick: () -> Unit = {},
    onOpenRealtimeChat: (String) -> Unit = {},
    onToggleDarkMode: ((Boolean) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val chatsState by viewModel.filteredChats.collectAsStateWithLifecycle()
    val allChats by viewModel.allChats.collectAsStateWithLifecycle()
    val publicChannelsState by viewModel.publicChannels.collectAsStateWithLifecycle()
    val directoryState by viewModel.directoryUsers.collectAsStateWithLifecycle()
    val directoryMap by viewModel.directoryMap.collectAsStateWithLifecycle()
    val draftsMap by viewModel.draftsMap.collectAsStateWithLifecycle()
    val scheduledCounts by viewModel.scheduledCountsByChat.collectAsStateWithLifecycle()
    val profile by viewModel.currentUserProfile.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val selectedFilter by viewModel.selectedFilter.collectAsStateWithLifecycle()
    val selectedCustomFolderId by viewModel.selectedCustomFolderId.collectAsStateWithLifecycle()
    val customFolders by viewModel.customFolders.collectAsStateWithLifecycle()
    val sortOrder by viewModel.sortOrder.collectAsStateWithLifecycle()
    val usernameLookupState by viewModel.usernameLookupState.collectAsStateWithLifecycle()
    val acceptedContacts by viewModel.acceptedContacts.collectAsStateWithLifecycle()
    val incomingRequests by viewModel.incomingContactRequests.collectAsStateWithLifecycle()
    val outgoingRequests by viewModel.outgoingContactRequests.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val pendingSyncChatCount = remember(allChats) { allChats.count { it.pendingSync } }
    val tokens = WesalThemeTokens.colors
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val shareFailedFallback = stringResource(id = R.string.share_app_apk_failed)
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var isSearchExpanded by rememberSaveable(viewModel.currentUserId) { mutableStateOf(false) }
    var showNewChatSheet by remember { mutableStateOf(false) }
    var showChannelsExplorer by remember { mutableStateOf(false) }
    var showFoldersManager by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var isRefreshing by remember { mutableStateOf(false) }
    var actionTargetChat by remember { mutableStateOf<Chat?>(null) }

    BackHandler(enabled = isSearchExpanded) {
        isSearchExpanded = false
        viewModel.updateSearchQuery("")
        viewModel.clearUsernameLookup()
    }

    LaunchedEffect(isSearchExpanded, searchQuery) {
        val q = searchQuery.trim()
        val searchable = UsernamePolicy.looksLikeUsernameQuery(q)
        if (!isSearchExpanded || q.isEmpty() || !searchable) {
            viewModel.clearUsernameLookup()
        } else {
            delay(350L)
            viewModel.lookupUserByUsername(q)
        }
    }

    LaunchedEffect(newChatTrigger) {
        if (newChatTrigger > 0) {
            showNewChatSheet = true
        }
    }
    LaunchedEffect(openFoldersTrigger) {
        if (openFoldersTrigger > 0) {
            showFoldersManager = true
        }
    }
    LaunchedEffect(openChannelsTrigger) {
        if (openChannelsTrigger > 0) {
            showChannelsExplorer = true
        }
    }

    val pinnedIds = remember(profile?.pinnedChatIds) { profile?.pinnedChatIds?.toSet() ?: emptySet() }
    val mutedIds = remember(profile?.mutedChatIds) { profile?.mutedChatIds?.toSet() ?: emptySet() }
    val archivedIds = remember(profile?.archivedChatIds) { profile?.archivedChatIds?.toSet() ?: emptySet() }

    Box(modifier = modifier.fillMaxSize()) {
    Column(
        modifier = Modifier.fillMaxSize(),
    ) {
        WesalSectionTopBar(
            title = stringResource(id = R.string.app_name),
            isBrandTitle = true,
            searchEnabled = true,
            isSearchExpanded = isSearchExpanded,
            onSearchExpandedChange = { isSearchExpanded = it },
            searchQuery = searchQuery,
            onSearchQueryChange = viewModel::updateSearchQuery,
            searchPlaceholder = stringResource(id = R.string.search_chats_hint),
            searchTestTag = "chats_search_input",
            actions = {
                if (onToggleDarkMode != null) {
                    QuickDarkModeToggleButton(
                        isDark = tokens.isDark,
                        onToggle = { onToggleDarkMode(tokens.isDark) },
                        testTag = "chats_quick_dark_toggle",
                    )
                }
            },
            expandedSearchFooter = {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
                    horizontalArrangement = Arrangement.Start,
                ) {
                    Surface(
                        shape = RoundedCornerShape(WesalDimens.RadiusSm),
                        color = tokens.accentSoft,
                        border = BorderStroke(WesalDimens.HairlineWidth, tokens.accentInk.copy(alpha = 0.25f)),
                        onClick = {
                            isSearchExpanded = false
                            viewModel.updateSearchQuery("")
                            onOpenGlobalSearch()
                        },
                        modifier = Modifier
                            .defaultMinSize(minHeight = WesalDimens.TouchMin)
                            .testTag("open_global_search_button"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null,
                                tint = tokens.onAccentSoft,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = "البحث الشامل في كل الرسائل والقنوات",
                                style = MaterialTheme.typography.labelLarge,
                                color = tokens.onAccentSoft,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            },
            overflowActions = listOf(
                TopBarOverflowAction("محادثة جديدة", Icons.Rounded.AddComment) {
                    showNewChatSheet = true
                },
                TopBarOverflowAction("مجموعة جديدة", Icons.Rounded.GroupAdd, onClick = onCreateGroupClick),
                TopBarOverflowAction("جهات الاتصال", Icons.Rounded.Contacts, onClick = onOpenContacts),
                TopBarOverflowAction(
                    label = if (selectedFilter == ChatFilter.UNREAD) "عرض كل المحادثات" else "غير المقروءة فقط",
                    icon = Icons.Rounded.MarkChatUnread,
                ) {
                    viewModel.selectFilter(if (selectedFilter == ChatFilter.UNREAD) ChatFilter.ALL else ChatFilter.UNREAD)
                },
                TopBarOverflowAction("المحادثات المؤرشفة", Icons.Rounded.Archive) {
                    viewModel.selectFilter(ChatFilter.ARCHIVED)
                },
                TopBarOverflowAction("إدارة المجلدات", Icons.Rounded.FolderSpecial) {
                    showFoldersManager = true
                },
                TopBarOverflowAction("استكشاف القنوات", Icons.Rounded.Explore) {
                    showChannelsExplorer = true
                },
                TopBarOverflowAction("الرسائل المحفوظة", Icons.Rounded.Bookmark) {
                    viewModel.openSavedMessages(onOpenChat)
                },
                TopBarOverflowAction("الرسائل المميزة بنجمة", Icons.Rounded.Star, onClick = onOpenBookmarks),
                TopBarOverflowAction(stringResource(id = R.string.share_app_apk_short), Icons.Rounded.Share) {
                    scope.launch {
                        ApkShareHelper.shareAppApk(context).onFailure { err ->
                            snackbarHostState.showSnackbar(
                                err.localizedMessage ?: shareFailedFallback
                            )
                        }
                    }
                },
            ),
        )

        Spacer(modifier = Modifier.height(4.dp))

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.TopCenter,
        ) {
        Column(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxSize(),
        ) {
        // Unified Filter Pills (Built-in + Custom Folders + Sort & Manage)
        val labelAll = stringResource(id = R.string.filter_all)
        val labelUnread = stringResource(id = R.string.filter_unread)
        val labelPinned = stringResource(id = R.string.filter_pinned)
        val labelGroups = stringResource(id = R.string.filter_groups)
        val labelArchived = stringResource(id = R.string.filter_archived)
        val filters = remember(labelAll, labelUnread, labelPinned, labelGroups, labelArchived) {
            listOf(
                ChatFilter.ALL to labelAll,
                ChatFilter.UNREAD to labelUnread,
                ChatFilter.PINNED to labelPinned,
                ChatFilter.GROUPS to labelGroups,
                ChatFilter.PERSONAL to "خاصة",
                ChatFilter.CHANNELS to "القنوات",
                ChatFilter.ARCHIVED to labelArchived,
            )
        }
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = WesalDimens.ScreenHorizontal, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(WesalDimens.ItemGap),
        ) {
            items(filters, key = { (filter, _) -> filter.name }) { (filter, label) ->
                val selected = selectedCustomFolderId == null && selectedFilter == filter
                WesalFilterPill(
                    label = label,
                    selected = selected,
                    onClick = { viewModel.selectFilter(filter) },
                )
            }

            items(customFolders, key = { "folder_${it.id}" }) { folder ->
                val selected = selectedCustomFolderId == folder.id
                WesalFilterPill(
                    label = folder.name,
                    selected = selected,
                    leadingIcon = folderIconForKey(folder.iconKey),
                    onClick = { viewModel.selectCustomFolder(folder.id) },
                )
            }

            item {
                Box {
                    WesalFilterPill(
                        label = sortOrder.labelAr,
                        selected = sortOrder != ChatSortOrder.RECENT,
                        leadingIcon = Icons.AutoMirrored.Rounded.Sort,
                        onClick = { showSortMenu = true },
                    )
                    DropdownMenu(
                        expanded = showSortMenu,
                        onDismissRequest = { showSortMenu = false },
                        containerColor = tokens.surfaceElevated,
                    ) {
                        ChatSortOrder.entries.forEach { order ->
                            DropdownMenuItem(
                                text = { Text(order.labelAr, color = tokens.inkPrimary) },
                                trailingIcon = {
                                    if (sortOrder == order) {
                                        Icon(Icons.Rounded.Check, contentDescription = null, tint = tokens.accentInk)
                                    }
                                },
                                onClick = {
                                    viewModel.setSortOrder(order)
                                    showSortMenu = false
                                },
                            )
                        }
                    }
                }
            }

            item {
                WesalFilterPill(
                    label = "المجلدات",
                    selected = false,
                    leadingIcon = Icons.Rounded.CreateNewFolder,
                    onClick = { showFoldersManager = true },
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        AnimatedVisibility(
            visible = !isOnline,
            enter = WesalMotion.bannerEnter,
            exit = WesalMotion.bannerExit,
        ) {
            val bannerAccent = tokens.statusWarning
            val bannerText = if (pendingSyncChatCount > 0) {
                "وضع عدم الاتصال • $pendingSyncChatCount رسائل في انتظار الإرسال"
            } else {
                "وضع عدم الاتصال • عرض السجل المحفوظ وإرسال الرسائل فور عودة الشبكة"
            }
            Surface(
                shape = RoundedCornerShape(WesalDimens.RadiusMd),
                color = bannerAccent.copy(alpha = 0.11f),
                border = BorderStroke(WesalDimens.HairlineWidth, bannerAccent.copy(alpha = 0.28f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = WesalDimens.ScreenHorizontal, vertical = 4.dp)
                    .testTag("chats_connectivity_banner"),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    WesalRiveConnectivityIndicator(
                        isOnline = false,
                        isSyncing = pendingSyncChatCount > 0,
                        size = 24.dp,
                    )
                    Text(
                        text = bannerText,
                        style = MaterialTheme.typography.labelMedium,
                        color = tokens.inkPrimary,
                        fontWeight = FontWeight.Medium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        when (val state = chatsState) {
            is UiState.Loading -> {
                GlassSkeletonList(
                    count = 5,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                )
            }
            is UiState.Error -> {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(bottom = bottomPadding),
                    contentAlignment = Alignment.Center,
                ) {
                    EmptyStatePanel(
                        icon = Icons.Rounded.AddComment,
                        title = "تعذر تحميل المحادثات",
                        subtitle = state.message,
                        isError = true,
                    )
                }
            }
            is UiState.Success -> {
                val query = searchQuery.trim()
                val cleanUserQuery = query.removePrefix("@").trim()
                val lookupShownUids = remember(usernameLookupState) {
                    when (val lookup = usernameLookupState) {
                        is UsernameLookupState.Found -> buildSet {
                            add(lookup.user.uid)
                            lookup.suggestions.forEach { add(it.uid) }
                        }
                        is UsernameLookupState.Suggestions -> lookup.users.map { it.uid }.toSet()
                        else -> emptySet()
                    }
                }
                val matchingContacts = remember(directoryState, cleanUserQuery, lookupShownUids) {
                    if (cleanUserQuery.isBlank()) emptyList()
                    else ((directoryState as? UiState.Success)?.data ?: emptyList()).filter { user ->
                        user.uid !in lookupShownUids && (
                            user.displayName.contains(cleanUserQuery, ignoreCase = true) ||
                                user.searchName.contains(cleanUserQuery, ignoreCase = true) ||
                                user.about.contains(cleanUserQuery, ignoreCase = true) ||
                                (user.username?.contains(cleanUserQuery, ignoreCase = true) == true) ||
                                (user.normalizedUsername?.contains(cleanUserQuery, ignoreCase = true) == true) ||
                                (user.searchUsername?.contains(cleanUserQuery, ignoreCase = true) == true)
                            )
                    }
                }
                val showLookupCard = isSearchExpanded && query.isNotBlank() && usernameLookupState !is UsernameLookupState.Idle

                if (state.data.isEmpty() && matchingContacts.isEmpty() && !showLookupCard) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(bottom = bottomPadding),
                        contentAlignment = Alignment.Center,
                    ) {
                        EmptyStatePanel(
                            icon = if (selectedFilter == ChatFilter.CHANNELS) Icons.Rounded.Campaign else Icons.Rounded.AddComment,
                            title = when {
                                query.isNotBlank() -> "لا توجد نتائج مطابقة"
                                selectedCustomFolderId != null -> "هذا المجلد فارغ"
                                selectedFilter == ChatFilter.CHANNELS -> "لم تشترك في قنوات بعد"
                                selectedFilter == ChatFilter.ARCHIVED -> "الأرشيف فارغ"
                                selectedFilter == ChatFilter.UNREAD -> "لا توجد رسائل غير مقروءة"
                                selectedFilter == ChatFilter.PINNED -> "لا توجد محادثات مثبتة"
                                else -> stringResource(id = R.string.empty_chats_title)
                            },
                            subtitle = when {
                                query.isNotBlank() -> "جرّب البحث الشامل في الرسائل والقنوات أو ابحث باسم مختلف"
                                selectedFilter == ChatFilter.CHANNELS -> "استكشف القنوات العامة أو أنشئ قناتك الخاصة الآن"
                                selectedFilter == ChatFilter.ARCHIVED -> "اضغط مطولاً على أي محادثة لنقلها إلى الأرشيف"
                                else -> stringResource(id = R.string.empty_chats_subtitle)
                            },
                            actionLabel = when {
                                selectedFilter == ChatFilter.CHANNELS -> "استكشاف القنوات"
                                query.isBlank() && selectedFilter == ChatFilter.ALL -> "محادثة جديدة"
                                query.isNotBlank() -> "فتح البحث الشامل"
                                else -> null
                            },
                            actionIcon = if (selectedFilter == ChatFilter.CHANNELS) Icons.Rounded.Campaign else Icons.Rounded.AddComment,
                            onActionClick = {
                                when {
                                    selectedFilter == ChatFilter.CHANNELS -> showChannelsExplorer = true
                                    query.isNotBlank() -> onOpenGlobalSearch()
                                    else -> showNewChatSheet = true
                                }
                            },
                        )
                    }
                } else {
                    PullToRefreshBox(
                        isRefreshing = isRefreshing,
                        onRefresh = {
                            isRefreshing = true
                            scope.launch {
                                delay(450L)
                                isRefreshing = false
                            }
                        },
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                    ) {
                        val chatsListState = rememberLazyListState()
                        LazyColumn(
                            state = chatsListState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                start = 0.dp,
                                end = 0.dp,
                                top = 4.dp,
                                bottom = bottomPadding + 92.dp,
                            ),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            if (state.data.isNotEmpty()) {
                                items(
                                    count = state.data.size,
                                    key = { idx -> state.data[idx].id },
                                    contentType = { "chat_row" },
                                ) { index ->
                                    val chat = state.data[index]
                                    val peerId = chat.peerId(viewModel.currentUserId)
                                    val peer = peerId?.let { directoryMap[it] }
                                    val isSaved = peerId == null && chat.resolvedType() == ChatType.DIRECT
                                    val isChatPinned = chat.id in pinnedIds
                                    val isChatArchived = chat.id in archivedIds
                                    val showDivider = index < state.data.lastIndex
                                    val dismissState = rememberSwipeToDismissBoxState(
                                        confirmValueChange = { value ->
                                            when (value) {
                                                SwipeToDismissBoxValue.EndToStart -> {
                                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    viewModel.toggleArchiveChat(chat.id)
                                                    scope.launch {
                                                        val res = snackbarHostState.showSnackbar(
                                                            message = if (isChatArchived) "تمت الاستعادة من الأرشيف" else "تم النقل إلى الأرشيف",
                                                            actionLabel = "تراجع",
                                                            duration = SnackbarDuration.Short,
                                                        )
                                                        if (res == SnackbarResult.ActionPerformed) {
                                                            viewModel.toggleArchiveChat(chat.id)
                                                        }
                                                    }
                                                    false
                                                }
                                                SwipeToDismissBoxValue.StartToEnd -> {
                                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    viewModel.togglePinChat(chat.id)
                                                    scope.launch {
                                                        val res = snackbarHostState.showSnackbar(
                                                            message = if (isChatPinned) "تم إلغاء التثبيت" else "تم التثبيت في الأعلى",
                                                            actionLabel = "تراجع",
                                                            duration = SnackbarDuration.Short,
                                                        )
                                                        if (res == SnackbarResult.ActionPerformed) {
                                                            viewModel.togglePinChat(chat.id)
                                                        }
                                                    }
                                                    false
                                                }
                                                SwipeToDismissBoxValue.Settled -> false
                                            }
                                        }
                                    )
                                    val reducedMotion = com.example.ui.theme.LocalWesalReducedMotion.current
                                    Column(
                                        modifier = Modifier.animateItem(
                                            fadeInSpec = com.example.ui.theme.WesalMotion.itemFadeInSpec(reducedMotion),
                                            placementSpec = com.example.ui.theme.WesalMotion.itemPlacementSpec(reducedMotion),
                                            fadeOutSpec = com.example.ui.theme.WesalMotion.itemFadeOutSpec(reducedMotion),
                                        ),
                                    ) {
                                        SwipeToDismissBox(
                                            state = dismissState,
                                            backgroundContent = {
                                                val dir = dismissState.dismissDirection
                                                val progress = dismissState.progress.coerceIn(0f, 1f)
                                                val iconScale = (0.78f + progress * 0.34f).coerceIn(0.78f, 1.12f)
                                                val bgColor = when (dir) {
                                                    SwipeToDismissBoxValue.EndToStart -> tokens.surfaceOverlay.copy(alpha = (0.45f + progress * 0.45f).coerceIn(0f, 0.9f))
                                                    SwipeToDismissBoxValue.StartToEnd -> tokens.accentSoft.copy(alpha = (0.45f + progress * 0.45f).coerceIn(0f, 0.9f))
                                                    SwipeToDismissBoxValue.Settled -> Color.Transparent
                                                }
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxSize()
                                                        .background(bgColor)
                                                        .padding(horizontal = 20.dp),
                                                    contentAlignment = if (dir == SwipeToDismissBoxValue.StartToEnd) Alignment.CenterStart else Alignment.CenterEnd,
                                                ) {
                                                    if (dir == SwipeToDismissBoxValue.StartToEnd) {
                                                        Row(
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                            modifier = Modifier.graphicsLayer {
                                                                scaleX = iconScale
                                                                scaleY = iconScale
                                                            },
                                                        ) {
                                                            Icon(Icons.Rounded.PushPin, contentDescription = null, tint = tokens.accentInk)
                                                            Text(
                                                                text = if (isChatPinned) "إلغاء التثبيت" else "تثبيت",
                                                                style = MaterialTheme.typography.labelLarge,
                                                                color = tokens.accentInk,
                                                                fontWeight = FontWeight.Bold,
                                                            )
                                                        }
                                                    } else if (dir == SwipeToDismissBoxValue.EndToStart) {
                                                        Row(
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                            modifier = Modifier.graphicsLayer {
                                                                scaleX = iconScale
                                                                scaleY = iconScale
                                                            },
                                                        ) {
                                                            Text(
                                                                text = if (isChatArchived) "استعادة" else "أرشفة",
                                                                style = MaterialTheme.typography.labelLarge,
                                                                color = tokens.inkSecondary,
                                                                fontWeight = FontWeight.Bold,
                                                            )
                                                            Icon(
                                                                if (isChatArchived) Icons.Rounded.Unarchive else Icons.Rounded.Archive,
                                                                contentDescription = null,
                                                                tint = tokens.inkSecondary,
                                                            )
                                                        }
                                                    }
                                                }
                                            },
                                        ) {
                                            val typingDirectory = remember(chat.typingUsers, directoryMap) {
                                                if (chat.typingUsers.isEmpty()) {
                                                    emptyMap()
                                                } else {
                                                    buildMap {
                                                        chat.typingUsers.keys.forEach { uid ->
                                                            directoryMap[uid]?.let { put(uid, it) }
                                                        }
                                                    }
                                                }
                                            }
                                            GlassChatRowCard(
                                                chat = chat,
                                                currentUserId = viewModel.currentUserId,
                                                peerDir = peer,
                                                typingDirectory = typingDirectory,
                                                draftText = draftsMap[chat.id].orEmpty(),
                                                scheduledCount = scheduledCounts[chat.id] ?: 0,
                                                photoBase64 = peer?.visiblePhotoBase64(),
                                                isOnline = peer?.online == true && peer.showOnlineStatus,
                                                isPinned = isChatPinned,
                                                isMuted = chat.id in mutedIds,
                                                isSavedMessages = isSaved,
                                                onAvatarClick = if (peerId != null && !isSaved) {
                                                    { onOpenContactInfo(peerId) }
                                                } else null,
                                                onClick = { onOpenChat(chat.id) },
                                                onLongClick = { actionTargetChat = chat },
                                            )
                                        }
                                        if (showDivider) {
                                            WesalListDivider(startIndent = 78.dp, endIndent = 16.dp)
                                        }
                                    }
                                }
                            }

                        if (showLookupCard) {
                            item(key = "chats_username_lookup_card") {
                                Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                                    val savedAndAcceptedIds = (acceptedContacts.map { it.uid } + (profile?.savedContactIds ?: emptyList())).toSet()
                                    UsernameLookupResultPanel(
                                        state = usernameLookupState,
                                        currentUserId = viewModel.currentUserId,
                                        savedIds = savedAndAcceptedIds,
                                        onOpenProfile = { peer -> onOpenContactInfo(peer.uid) },
                                        onStartChat = { peer -> viewModel.startDirectChat(peer, onOpenChat) },
                                        onToggleSave = { peer ->
                                            val incoming = incomingRequests.firstOrNull { it.fromUid == peer.uid }
                                            val outgoing = outgoingRequests.firstOrNull { it.toUid == peer.uid }
                                            when {
                                                peer.uid in savedAndAcceptedIds -> {
                                                    if (acceptedContacts.any { it.uid == peer.uid }) {
                                                        viewModel.removeContact(peer.uid)
                                                    } else {
                                                        viewModel.toggleSavedContact(peer.uid)
                                                    }
                                                }
                                                incoming != null -> viewModel.acceptContactRequest(incoming)
                                                outgoing != null -> viewModel.cancelContactRequest(outgoing.id)
                                                else -> viewModel.sendContactRequest(peer)
                                            }
                                        },
                                        onRetry = { viewModel.lookupUserByUsername(query, forceRetry = true) },
                                    )
                                }
                            }
                        }

                        if (matchingContacts.isNotEmpty()) {
                            item {
                                WesalSectionHeader(
                                    title = "جهات اتصال على وصال",
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                )
                            }
                            items(matchingContacts, key = { "contact_${it.uid}" }) { contact ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = WesalDimens.TouchMin)
                                        .clickable { viewModel.startDirectChat(contact, onOpenChat) }
                                        .padding(horizontal = 16.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    WesalAvatar(
                                        name = contact.displayName,
                                        colorIndex = contact.avatarColorIndex.toInt(),
                                        size = 46.dp,
                                        online = contact.online && contact.showOnlineStatus,
                                        photoBase64 = contact.visiblePhotoBase64(),
                                        framePreset = contact.resolvedAvatarFrame(),
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .clickable { onOpenContactInfo(contact.uid) },
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                                        ) {
                                            Text(
                                                text = contact.displayName,
                                                style = MaterialTheme.typography.titleMedium,
                                                color = tokens.inkPrimary,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false),
                                            )
                                            WesalProfileBadgeIcon(
                                                badge = contact.resolvedProfileBadge(),
                                                size = 16.dp,
                                            )
                                        }
                                        Text(
                                            text = if (!contact.username.isNullOrBlank()) "@${contact.username} • ${contact.about}" else contact.about.ifBlank { "متاح على وصال" },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = tokens.inkSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.Rounded.AddComment,
                                        contentDescription = "بدء محادثة",
                                        tint = tokens.accentInk,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                                WesalListDivider(startIndent = 74.dp, endIndent = 16.dp)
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
    SnackbarHost(
        hostState = snackbarHostState,
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .padding(bottom = bottomPadding + 10.dp),
    )
    }

    // Long-press Chat Actions Modal Bottom Sheet
    val targetChat = actionTargetChat
    if (targetChat != null) {
        val isPinned = targetChat.id in pinnedIds
        val isMuted = targetChat.id in mutedIds
        val isArchived = targetChat.id in archivedIds

        val targetPeerId = targetChat.peerId(viewModel.currentUserId)
        val targetPeer = targetPeerId?.let { directoryMap[it] }
        val targetTitle = targetChat.displayTitle(viewModel.currentUserId, directoryMap)
        val targetUnread = targetChat.unreadCountFor(viewModel.currentUserId)
        val targetPreview = targetChat.lastMessageText.ifBlank { "لا توجد رسائل بعد" }

        ModalBottomSheet(
            onDismissRequest = { actionTargetChat = null },
            containerColor = tokens.surfaceElevated,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // Interactive Live Preview Header Card
                WesalPanel(
                    containerColor = tokens.surfaceGrouped,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("chat_action_preview_card"),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            WesalAvatar(
                                name = targetTitle,
                                size = 44.dp,
                                online = targetPeer?.online == true && targetPeer.showOnlineStatus,
                                isGroup = targetChat.resolvedType() == ChatType.GROUP,
                                isSavedMessages = targetPeerId == null && targetChat.resolvedType() == ChatType.DIRECT,
                                photoBase64 = targetPeer?.visiblePhotoBase64(),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = targetTitle,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = tokens.inkPrimary,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = formatChatListTime(targetChat.lastMessageAt ?: targetChat.updatedAt),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tokens.inkMuted,
                                )
                            }
                            if (targetUnread > 0) {
                                WesalBadgePill(text = "$targetUnread غير مقروء")
                            }
                        }
                        Text(
                            text = targetPreview,
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.inkSecondary,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                ChatActionSheetRow(
                    icon = Icons.AutoMirrored.Rounded.Chat,
                    label = "فتح المحادثة النصية الفورية",
                    onClick = {
                        actionTargetChat = null
                        onOpenRealtimeChat(targetChat.id)
                    },
                    modifier = Modifier.testTag("chat_action_open_realtime"),
                )
                ChatActionSheetRow(
                    icon = Icons.Rounded.PushPin,
                    label = if (isPinned) "إلغاء تثبيت المحادثة" else "تثبيت المحادثة في الأعلى",
                    onClick = {
                        viewModel.togglePinChat(targetChat.id)
                        actionTargetChat = null
                    },
                )
                ChatActionSheetRow(
                    icon = if (isMuted) Icons.Rounded.NotificationsActive else Icons.AutoMirrored.Rounded.VolumeOff,
                    label = if (isMuted) "تفعيل الإشعارات" else "كتم الإشعارات",
                    onClick = {
                        viewModel.toggleMuteChat(targetChat.id)
                        actionTargetChat = null
                    },
                )
                ChatActionSheetRow(
                    icon = if (isArchived) Icons.Rounded.Unarchive else Icons.Rounded.Archive,
                    label = if (isArchived) "استعادة من الأرشيف" else "نقل إلى الأرشيف",
                    onClick = {
                        viewModel.toggleArchiveChat(targetChat.id)
                        actionTargetChat = null
                    },
                )

                if (customFolders.isNotEmpty()) {
                    Text(
                        text = "إضافة أو إزالة من مجلد",
                        style = MaterialTheme.typography.labelLarge,
                        color = tokens.accentInk,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(customFolders, key = { it.id }) { folder ->
                            val inFolder = targetChat.id in folder.chatIds
                            WesalFilterPill(
                                label = if (inFolder) "✓ ${folder.name}" else "+ ${folder.name}",
                                selected = inFolder,
                                onClick = {
                                    val updated = customFolders.map { f ->
                                        if (f.id != folder.id) f
                                        else {
                                            val nextIds = if (inFolder) f.chatIds - targetChat.id else f.chatIds + targetChat.id
                                            f.copy(chatIds = nextIds.distinct())
                                        }
                                    }
                                    viewModel.saveCustomFolders(updated)
                                    actionTargetChat = null
                                },
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    if (showNewChatSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showNewChatSheet = false },
            sheetState = sheetState,
            containerColor = tokens.surfaceElevated,
        ) {
            NewChatOrGroupSheetContent(
                directoryState = directoryState,
                onSelectPeer = { peer ->
                    showNewChatSheet = false
                    viewModel.startDirectChat(peer, onOpenChat)
                },
                onOpenSaved = {
                    showNewChatSheet = false
                    viewModel.openSavedMessages(onOpenChat)
                },
                onOpenChannelsExplorer = {
                    showNewChatSheet = false
                    showChannelsExplorer = true
                },
                onCreateGroup = { title, peers ->
                    showNewChatSheet = false
                    viewModel.createGroupChat(title = title, peers = peers, onChatReady = onOpenChat)
                },
            )
        }
    }

    if (showChannelsExplorer) {
        ChannelsExplorerSheet(
            publicChannelsState = publicChannelsState,
            currentUserId = viewModel.currentUserId,
            onDismiss = { showChannelsExplorer = false },
            onOpenChannel = onOpenChat,
            onSubscribeChannel = { channel -> viewModel.subscribeToChannel(channel, onOpenChat) },
            onJoinByInviteCode = { code -> viewModel.joinByInviteCode(code, onOpenChat) },
            onCreateChannel = { title, desc, handle, isPublic ->
                viewModel.createChannel(title, desc, handle, isPublic, onOpenChat)
            },
        )
    }

    if (showFoldersManager) {
        CustomFoldersManagerSheet(
            folders = customFolders,
            allChats = allChats,
            currentUserId = viewModel.currentUserId,
            onSaveFolders = { updated -> viewModel.saveCustomFolders(updated) },
            onDismiss = { showFoldersManager = false },
        )
    }
}

@Composable
private fun ChatActionSheetRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = WesalThemeTokens.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = WesalDimens.TouchMin)
            .clip(RoundedCornerShape(WesalDimens.RadiusMd))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tokens.accentInk,
            modifier = Modifier.size(22.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium,
            color = tokens.inkPrimary,
            fontWeight = FontWeight.Medium,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GlassChatRowCard(
    chat: Chat,
    currentUserId: String,
    peerDir: DirectoryUser? = null,
    typingDirectory: Map<String, DirectoryUser> = emptyMap(),
    draftText: String = "",
    scheduledCount: Int = 0,
    photoBase64: String? = null,
    isOnline: Boolean,
    isPinned: Boolean,
    isMuted: Boolean,
    isSavedMessages: Boolean,
    onAvatarClick: (() -> Unit)? = null,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val tokens = WesalThemeTokens.colors
    val chatType = remember(chat.type) { chat.resolvedType() }
    val title = remember(chat, currentUserId, peerDir?.displayName, chatType, isSavedMessages) {
        if (chatType == ChatType.DIRECT && !isSavedMessages) {
            peerDir?.displayName?.takeIf { it.isNotBlank() }
                ?: chat.displayTitle(currentUserId, emptyMap())
        } else {
            chat.displayTitle(currentUserId, emptyMap())
        }
    }
    val unread = remember(chat.unreadCounts, currentUserId) {
        chat.unreadCountFor(currentUserId)
    }
    val isGroup = chatType == ChatType.GROUP
    val isChannel = chatType == ChatType.CHANNEL
    val isSentByMe = chat.lastMessageSenderId == currentUserId
    val hasTypingEntries = chat.typingUsers.isNotEmpty()
    var typingTick by remember(chat.id) { mutableLongStateOf(0L) }
    val typingNames = remember(hasTypingEntries, chat.typingUsers, typingDirectory, typingTick) {
        if (!hasTypingEntries) emptyList()
        else chat.activeTypingNames(currentUserId, directoryMap = typingDirectory)
    }
    if (hasTypingEntries) {
        LaunchedEffect(chat.typingUsers, typingTick) {
            val nextDelay = chat.nextTypingExpiryDelayMillis(currentUserId)
            if (nextDelay != null) {
                delay(nextDelay)
                typingTick = System.currentTimeMillis()
            }
        }
    }
    val peerPresence = peerDir?.visiblePresenceStatus()

    val rowInteraction = remember(chat.id) { MutableInteractionSource() }
    val hasUnread = unread > 0
    val rowBackground = remember(isPinned, hasUnread, tokens.accentSoft) {
        when {
            isPinned -> Brush.horizontalGradient(
                colors = listOf(tokens.accentSoft.copy(alpha = 0.24f), Color.Transparent)
            )
            hasUnread -> Brush.horizontalGradient(
                colors = listOf(tokens.accentSoft.copy(alpha = 0.13f), Color.Transparent)
            )
            else -> null
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .wesalPressScale(rowInteraction, pressedScale = WesalMotion.PressScaleSubtle)
            .let { mod -> if (rowBackground != null) mod.background(rowBackground) else mod }
            .combinedClickable(
                interactionSource = rowInteraction,
                indication = LocalIndication.current,
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .testTag("chat_item_${chat.id}"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = WesalDimens.ScreenHorizontal, vertical = WesalDimens.RowVertical),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (isChannel) {
                Box(
                    modifier = Modifier
                        .size(50.dp)
                        .clip(CircleShape)
                        .background(tokens.accentSoft),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Campaign,
                        contentDescription = null,
                        tint = tokens.onAccentSoft,
                        modifier = Modifier.size(24.dp),
                    )
                }
            } else {
                WesalAvatar(
                    name = title,
                    size = 50.dp,
                    online = isOnline && !isGroup && !isSavedMessages,
                    isGroup = isGroup,
                    isSavedMessages = isSavedMessages,
                    photoBase64 = photoBase64,
                    framePreset = peerDir?.resolvedAvatarFrame() ?: AvatarFramePreset.CLASSIC,
                    modifier = Modifier
                        .wesalSharedElement("chat_avatar_${chat.id}")
                        .then(
                            if (onAvatarClick != null) {
                                Modifier
                                    .clip(CircleShape)
                                    .clickable(onClick = onAvatarClick)
                            } else Modifier
                        ),
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        if (isGroup) {
                            Icon(
                                imageVector = Icons.Rounded.Group,
                                contentDescription = null,
                                tint = tokens.inkSecondary,
                                modifier = Modifier.size(16.dp),
                            )
                        } else if (isChannel) {
                            Icon(
                                imageVector = Icons.Rounded.Campaign,
                                contentDescription = null,
                                tint = tokens.inkSecondary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium,
                            color = tokens.inkPrimary,
                            fontWeight = if (unread > 0) FontWeight.Bold else FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (peerDir != null && !isGroup && !isChannel && !isSavedMessages) {
                            WesalProfileBadgeIcon(
                                badge = peerDir.resolvedProfileBadge(),
                                size = 16.dp,
                            )
                        }
                        if (peerPresence != null && peerPresence != PresenceStatus.AVAILABLE) {
                            Text(
                                text = peerPresence.badgeEmoji,
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                        if (isMuted) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.VolumeOff,
                                contentDescription = "مكتوم",
                                tint = tokens.inkMuted,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        if (scheduledCount > 0) {
                            Icon(
                                imageVector = Icons.Rounded.Schedule,
                                contentDescription = "رسائل مجدولة",
                                tint = tokens.inkSecondary,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                        if (isPinned) {
                            Icon(
                                imageVector = Icons.Rounded.PushPin,
                                contentDescription = "مثبتة",
                                tint = tokens.accentInk,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                        Text(
                            text = formatChatListTime(chat.lastMessageAt ?: chat.createdAt),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (unread > 0) tokens.accentInk else tokens.inkMuted,
                            fontWeight = if (unread > 0) FontWeight.SemiBold else FontWeight.Medium,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (typingNames.isNotEmpty() && !isChannel) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            AnimatedTypingDots(color = tokens.accentInk)
                            Text(
                                text = Chat.formatTypingSummary(typingNames, isGroup),
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.accentInk,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    } else if (draftText.isNotBlank()) {
                        Text(
                            text = "مسودة: $draftText",
                            style = MaterialTheme.typography.bodyMedium,
                            color = tokens.statusError,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            if (isSentByMe && chat.lastMessageText.isNotBlank() && !isChannel) {
                                Icon(
                                    imageVector = if (chat.pendingSync) Icons.Rounded.Schedule else Icons.Rounded.DoneAll,
                                    contentDescription = if (chat.pendingSync) "قيد الإرسال" else null,
                                    tint = if (chat.pendingSync) tokens.inkMuted else tokens.accentInk,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                            Text(
                                text = chat.lastMessageText.ifBlank {
                                    when {
                                        isChannel -> "قناة • ${chat.effectiveMemberCount()} مشترك"
                                        !peerDir?.visibleCustomStatusText().isNullOrBlank() -> peerDir.visibleCustomStatusText()
                                        else -> "انقر لبدء المحادثة…"
                                    }
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (unread > 0) tokens.inkPrimary else tokens.inkSecondary,
                                fontWeight = if (unread > 0) FontWeight.Medium else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    if (unread > 0) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .defaultMinSize(minWidth = 23.dp, minHeight = 23.dp)
                                .clip(CircleShape)
                                .background(if (isMuted) tokens.surfaceOverlay else tokens.accentSolid)
                                .padding(horizontal = 7.dp, vertical = 2.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = if (unread > 99) "99+" else unread.toString(),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isMuted) tokens.inkSecondary else tokens.onAccentSolid,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NewChatOrGroupSheetContent(
    directoryState: UiState<List<DirectoryUser>>,
    onSelectPeer: (DirectoryUser) -> Unit,
    onOpenSaved: () -> Unit,
    onOpenChannelsExplorer: () -> Unit,
    onCreateGroup: (String, List<DirectoryUser>) -> Unit,
) {
    var groupMode by remember { mutableStateOf(false) }
    var contactSearch by remember { mutableStateOf("") }
    var groupTitle by remember { mutableStateOf("") }
    val selectedPeers = remember { mutableStateListOf<DirectoryUser>() }
    val tokens = WesalThemeTokens.colors

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (groupMode) stringResource(id = R.string.new_group) else stringResource(id = R.string.new_chat),
                style = MaterialTheme.typography.titleLarge,
                color = tokens.inkPrimary,
                fontWeight = FontWeight.Bold,
            )
            TextButton(
                onClick = {
                    groupMode = !groupMode
                    selectedPeers.clear()
                },
                modifier = Modifier.testTag("toggle_group_mode_button"),
            ) {
                Icon(
                    imageVector = if (groupMode) Icons.Rounded.Person else Icons.Rounded.GroupAdd,
                    contentDescription = null,
                    tint = tokens.accentInk,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (groupMode) "محادثة فردية" else "مجموعة جديدة",
                    color = tokens.accentInk,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        if (!groupMode) {
            Spacer(modifier = Modifier.height(6.dp))
            WesalPanel(
                containerColor = tokens.surfaceGrouped,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = WesalDimens.TouchMin)
                        .clickable(onClick = onOpenSaved)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    WesalAvatar(name = "الرسائل المحفوظة", size = 40.dp, isSavedMessages = true)
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "الرسائل المحفوظة",
                            style = MaterialTheme.typography.titleMedium,
                            color = tokens.inkPrimary,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "مساحتك السحابية لحفظ الملاحظات والملفات",
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.inkSecondary,
                        )
                    }
                }
                WesalListDivider(startIndent = 66.dp, endIndent = 14.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = WesalDimens.TouchMin)
                        .clickable(onClick = onOpenChannelsExplorer)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(tokens.accentSoft),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Campaign,
                            contentDescription = null,
                            tint = tokens.onAccentSoft,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "استكشاف أو إنشاء قناة",
                            style = MaterialTheme.typography.titleMedium,
                            color = tokens.inkPrimary,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "قنوات بث عامة وخاصة أو الانضمام برمز دعوة",
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.inkSecondary,
                        )
                    }
                }
            }
        }

        AnimatedVisibility(visible = groupMode) {
            Column(
                modifier = Modifier.padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                WesalTextField(
                    value = groupTitle,
                    onValueChange = { groupTitle = it },
                    label = "اسم المجموعة",
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("group_title_input"),
                )
                if (selectedPeers.isNotEmpty()) {
                    WesalPrimaryButton(
                        text = "إنشاء المجموعة (${selectedPeers.size} أعضاء)",
                        icon = Icons.Rounded.CheckCircle,
                        enabled = groupTitle.isNotBlank(),
                        onClick = { onCreateGroup(groupTitle, selectedPeers.toList()) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("create_group_confirm_button"),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        WesalTextField(
            value = contactSearch,
            onValueChange = { contactSearch = it },
            placeholder = stringResource(id = R.string.search_contacts_hint),
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = tokens.inkSecondary) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(modifier = Modifier.height(12.dp))

        when (directoryState) {
            is UiState.Loading -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 120.dp, max = 220.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = tokens.accentInk)
                }
            }
            is UiState.Error -> {
                Text(
                    text = directoryState.message,
                    color = tokens.statusError,
                    modifier = Modifier.padding(16.dp),
                )
            }
            is UiState.Success -> {
                val cleanContactQuery = contactSearch.trim().removePrefix("@").trim()
                val filtered = remember(directoryState.data, cleanContactQuery) {
                    directoryState.data.filter {
                        cleanContactQuery.isBlank() ||
                            it.displayName.contains(cleanContactQuery, ignoreCase = true) ||
                            it.searchName.contains(cleanContactQuery, ignoreCase = true) ||
                            (it.username?.contains(cleanContactQuery, ignoreCase = true) == true) ||
                            (it.normalizedUsername?.contains(cleanContactQuery, ignoreCase = true) == true) ||
                            (it.searchUsername?.contains(cleanContactQuery, ignoreCase = true) == true)
                    }
                }
                if (filtered.isEmpty()) {
                    EmptyStatePanel(
                        icon = Icons.Rounded.Person,
                        title = "لا توجد جهات اتصال مطابقة",
                        subtitle = "أضف جهات اتصال عبر البحث عن @username أو قبول طلبات التواصل لبدء محادثة جديدة",
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp),
                    ) {
                        items(filtered, key = { it.uid }, contentType = { "contact_picker_row" }) { peer ->
                            val checked = selectedPeers.any { it.uid == peer.uid }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = WesalDimens.TouchMin)
                                    .clip(RoundedCornerShape(WesalDimens.RadiusMd))
                                    .clickable {
                                        if (groupMode) {
                                            if (checked) {
                                                selectedPeers.removeAll { it.uid == peer.uid }
                                            } else {
                                                selectedPeers.add(peer)
                                            }
                                        } else {
                                            onSelectPeer(peer)
                                        }
                                    }
                                    .padding(vertical = 10.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                WesalAvatar(
                                    name = peer.displayName,
                                    colorIndex = peer.avatarColorIndex.toInt(),
                                    size = 46.dp,
                                    online = peer.online && peer.showOnlineStatus,
                                    photoBase64 = peer.visiblePhotoBase64(),
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = peer.displayName,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = tokens.inkPrimary,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        text = if (!peer.username.isNullOrBlank()) "@${peer.username} • ${peer.about}" else peer.about.ifBlank { "متاح على وصال" },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = tokens.inkSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (groupMode) {
                                    Checkbox(
                                        checked = checked,
                                        onCheckedChange = { isChecked ->
                                            if (isChecked) {
                                                if (!checked) selectedPeers.add(peer)
                                            } else {
                                                selectedPeers.removeAll { it.uid == peer.uid }
                                            }
                                        },
                                    )
                                }
                            }
                            WesalListDivider(startIndent = 58.dp, endIndent = 4.dp)
                        }
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
    }
}
