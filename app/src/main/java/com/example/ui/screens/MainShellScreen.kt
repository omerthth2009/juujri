package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.media.VoiceNoteManager
import com.example.data.model.CallRecord
import com.example.data.model.CallType
import com.example.data.model.ChatType
import com.example.data.repository.AuthRepository
import com.example.ui.components.AuroraGlassBackground
import com.example.ui.components.DockTabItem
import com.example.ui.components.FloatingGlassBottomDock
import com.example.ui.components.FrostedGlassSurface
import com.example.ui.components.MiniVoicePlayerBanner
import com.example.ui.components.WesalSkyProvider
import com.example.ui.components.WesalSkySourceContainer
import com.example.ui.components.wesalPressScale
import com.example.ui.icons.WesalModernIcons
import com.example.ui.theme.WesalDimens
import com.example.ui.theme.WesalMotion
import com.example.ui.theme.WesalThemeTokens
import com.example.ui.theme.computeWesalAdaptiveSpec
import com.example.ui.viewmodel.CallsViewModel
import com.example.ui.viewmodel.HomeViewModel
import com.example.ui.viewmodel.SettingsViewModel
import com.example.ui.viewmodel.StatusViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/**
 * Primary tabbed home shell UI hosting Chats, Status, Calls, Communities, and Settings tabs.
 */
private data class BottomTab(
    val titleRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String,
)

@Composable
internal fun HomeTabsShell(
    homeViewModel: HomeViewModel,
    statusViewModel: StatusViewModel,
    callsViewModel: CallsViewModel? = null,
    settingsViewModel: SettingsViewModel,
    authRepository: AuthRepository,
    onOpenChat: (String) -> Unit,
    onOpenRealtimeChat: (String) -> Unit = {},
    onOpenContacts: () -> Unit,
    onOpenCall: (String) -> Unit = {},
    @Suppress("UNUSED_PARAMETER") onAcceptCall: (String) -> Unit = {},
    onOpenContactInfo: (String) -> Unit,
    onOpenGlobalSearch: () -> Unit,
    onOpenBookmarks: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenStoryArchive: () -> Unit,
    onOpenAccountBackup: () -> Unit,
    onOpenPrivacySecurity: () -> Unit,
    onOpenStorageData: () -> Unit,
    onOpenAboutLanguage: () -> Unit,
    onOpenQrIdentity: () -> Unit = {},
    onOpenQrScanner: () -> Unit = {},
    onOpenUserProfile: () -> Unit = {},
    sharedVoiceManager: VoiceNoteManager? = null,
    externalSelectedTab: Int = 0,
    onExternalTabConsumed: (Int) -> Unit = {},
    externalCreateGroupTrigger: Int = 0,
    onCreateGroupTriggerConsumed: () -> Unit = {},
    externalOpenChannelsTrigger: Int = 0,
    onOpenChannelsTriggerConsumed: () -> Unit = {},
) {
    val tabs = remember {
        listOf(
            BottomTab(R.string.tab_chats, WesalModernIcons.ChatsFilled, WesalModernIcons.ChatsOutline, "tab_chats"),
            BottomTab(R.string.tab_status, WesalModernIcons.StoriesFilled, WesalModernIcons.StoriesOutline, "tab_status"),
            BottomTab(R.string.tab_calls, WesalModernIcons.CallsFilled, WesalModernIcons.CallsOutline, "tab_calls"),
            BottomTab(R.string.tab_communities, WesalModernIcons.CommunitiesFilled, WesalModernIcons.CommunitiesOutline, "tab_communities"),
            BottomTab(R.string.tab_settings, WesalModernIcons.SettingsFilled, WesalModernIcons.SettingsOutline, "tab_settings"),
        )
    }
    var selectedTabIndex by rememberSaveable(homeViewModel.currentUserId) { mutableIntStateOf(0) }
    val pagerState = rememberPagerState(initialPage = selectedTabIndex.coerceIn(0, tabs.lastIndex)) { tabs.size }
    var newChatTrigger by remember { mutableIntStateOf(0) }
    var openFoldersTrigger by remember { mutableIntStateOf(0) }
    var openChannelsTrigger by remember { mutableIntStateOf(0) }
    var photoStatusTrigger by remember { mutableIntStateOf(0) }
    var newCallTrigger by remember { mutableIntStateOf(0) }
    var createCommunityTrigger by remember { mutableIntStateOf(0) }
    var joinInviteTrigger by remember { mutableIntStateOf(0) }
    var communitiesSearchTrigger by remember { mutableIntStateOf(0) }

    LaunchedEffect(externalSelectedTab, externalCreateGroupTrigger, externalOpenChannelsTrigger) {
        if (externalCreateGroupTrigger > 0) {
            selectedTabIndex = 3
            createCommunityTrigger++
            onExternalTabConsumed(3)
            onCreateGroupTriggerConsumed()
        } else if (externalOpenChannelsTrigger > 0) {
            selectedTabIndex = 0
            openChannelsTrigger++
            onExternalTabConsumed(0)
            onOpenChannelsTriggerConsumed()
        } else if (externalSelectedTab.coerceIn(0, tabs.lastIndex) != selectedTabIndex) {
            selectedTabIndex = externalSelectedTab.coerceIn(0, tabs.lastIndex)
        }
    }

    val reducedMotion = com.example.ui.theme.LocalWesalReducedMotion.current
    LaunchedEffect(selectedTabIndex, reducedMotion) {
        val target = selectedTabIndex.coerceIn(0, tabs.lastIndex)
        if (pagerState.currentPage != target && !pagerState.isScrollInProgress) {
            if (reducedMotion) {
                pagerState.scrollToPage(target)
            } else {
                pagerState.animateScrollToPage(target, animationSpec = WesalMotion.snappySpring())
            }
        }
    }
    LaunchedEffect(pagerState.settledPage) {
        if (selectedTabIndex != pagerState.settledPage) {
            selectedTabIndex = pagerState.settledPage
            onExternalTabConsumed(pagerState.settledPage)
        }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val allChats by homeViewModel.allChats.collectAsStateWithLifecycle()
    val missedCallsCount by (callsViewModel?.missedCallsCount ?: remember { MutableStateFlow(0) }).collectAsStateWithLifecycle()
    val tokens = WesalThemeTokens.colors

    val totalUnread = remember(allChats, homeViewModel.currentUserId) {
        allChats.sumOf { it.unreadCountFor(homeViewModel.currentUserId) }
    }
    val followedChannels = remember(allChats) {
        allChats.filter { it.resolvedType() == ChatType.CHANNEL }
    }

    val showMessage: (String) -> Unit = remember {
        { msg ->
            scope.launch { snackbarHostState.showSnackbar(msg) }
        }
    }

    LaunchedEffect(Unit) {
        homeViewModel.events.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    WesalSkyProvider(modifier = Modifier.fillMaxSize()) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val adaptiveSpec = remember(maxWidth, maxHeight) {
                computeWesalAdaptiveSpec(maxWidth, maxHeight)
            }
            val useRail = adaptiveSpec.useNavigationRail

            val chatsTabLabel = stringResource(tabs[0].titleRes)
            val statusTabLabel = stringResource(tabs[1].titleRes)
            val callsTabLabel = stringResource(tabs[2].titleRes)
            val communitiesTabLabel = stringResource(tabs[3].titleRes)
            val settingsTabLabel = stringResource(tabs[4].titleRes)
            val dockItems = remember(totalUnread, missedCallsCount, chatsTabLabel, statusTabLabel, callsTabLabel, communitiesTabLabel, settingsTabLabel) {
                val labels = listOf(chatsTabLabel, statusTabLabel, callsTabLabel, communitiesTabLabel, settingsTabLabel)
                tabs.mapIndexed { index, tab ->
                    DockTabItem(
                        title = labels[index],
                        selectedIcon = tab.selectedIcon,
                        unselectedIcon = tab.unselectedIcon,
                        badgeCount = when (index) {
                            0 -> totalUnread
                            2 -> missedCallsCount
                            else -> 0
                        },
                        testTag = tab.testTag,
                    )
                }
            }

            WesalSkySourceContainer(modifier = Modifier.fillMaxSize()) {
                AuroraGlassBackground {}
            }

            Row(modifier = Modifier.fillMaxSize()) {
                if (useRail) {
                    Row(modifier = Modifier.fillMaxHeight()) {
                        NavigationRail(
                            containerColor = tokens.surfaceBase,
                            modifier = Modifier
                                .fillMaxHeight()
                                .windowInsetsPadding(
                                    WindowInsets.safeDrawing.only(
                                        WindowInsetsSides.Start + WindowInsetsSides.Vertical
                                    )
                                ),
                        ) {
                            Spacer(modifier = Modifier.weight(0.1f))
                            tabs.forEachIndexed { index, tab ->
                                val selected = selectedTabIndex == index
                                val railIconScale by animateFloatAsState(
                                    targetValue = if (selected) 1.08f else 1f,
                                    animationSpec = WesalMotion.tactileSpring(),
                                    label = "railIconScale",
                                )
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = {
                                        selectedTabIndex = index
                                        onExternalTabConsumed(index)
                                    },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = stringResource(id = tab.titleRes),
                                            modifier = Modifier
                                                .size(22.dp)
                                                .graphicsLayer {
                                                    scaleX = railIconScale
                                                    scaleY = railIconScale
                                                },
                                        )
                                    },
                                    label = { Text(stringResource(id = tab.titleRes)) },
                                    colors = NavigationRailItemDefaults.colors(
                                        selectedIconColor = tokens.accentInk,
                                        selectedTextColor = tokens.accentInk,
                                        unselectedIconColor = tokens.inkSecondary,
                                        unselectedTextColor = tokens.inkSecondary,
                                        indicatorColor = tokens.accentSoft,
                                    ),
                                    modifier = Modifier.testTag(tab.testTag),
                                )
                            }
                            Spacer(modifier = Modifier.weight(1f))
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .width(WesalDimens.HairlineWidth)
                                .background(tokens.borderSubtle),
                        )
                    }
                }

                Scaffold(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .then(
                            if (useRail) {
                                Modifier.windowInsetsPadding(
                                    WindowInsets.safeDrawing.only(WindowInsetsSides.End)
                                )
                            } else {
                                Modifier
                            }
                        ),
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    containerColor = Color.Transparent,
                    contentColor = tokens.inkPrimary,
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    bottomBar = {
                        if (!useRail) {
                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.Center,
                            ) {
                                FloatingGlassBottomDock(
                                    items = dockItems,
                                    selectedIndex = selectedTabIndex,
                                    onSelect = {
                                        selectedTabIndex = it
                                        onExternalTabConsumed(it)
                                    },
                                )
                            }
                        }
                    },
                    floatingActionButton = {
                        AnimatedContent(
                            targetState = selectedTabIndex,
                            transitionSpec = { WesalMotion.fabSwapTransition },
                            label = "shellFab",
                        ) { tab ->
                            val fabShape = RoundedCornerShape(WesalDimens.RadiusLg)
                            val fabInteraction = remember(tab) { MutableInteractionSource() }
                            val fabElevation = FloatingActionButtonDefaults.elevation(
                                defaultElevation = WesalDimens.ElevationMedium,
                                pressedElevation = WesalDimens.ElevationLow,
                            )
                            when (tab) {
                                0 -> FloatingActionButton(
                                    onClick = onOpenContacts,
                                    interactionSource = fabInteraction,
                                    elevation = fabElevation,
                                    containerColor = tokens.accentSolid,
                                    contentColor = tokens.onAccentSolid,
                                    shape = fabShape,
                                    modifier = Modifier
                                        .wesalPressScale(fabInteraction, pressedScale = WesalMotion.PressScaleCompact)
                                        .testTag("new_chat_fab"),
                                ) {
                                    Icon(
                                        imageVector = WesalModernIcons.NewCompose,
                                        contentDescription = stringResource(id = R.string.new_chat),
                                        modifier = Modifier.size(22.dp),
                                    )
                                }

                                1 -> FloatingActionButton(
                                    onClick = { photoStatusTrigger++ },
                                    interactionSource = fabInteraction,
                                    elevation = fabElevation,
                                    containerColor = tokens.accentSolid,
                                    contentColor = tokens.onAccentSolid,
                                    shape = fabShape,
                                    modifier = Modifier
                                        .wesalPressScale(fabInteraction, pressedScale = WesalMotion.PressScaleCompact)
                                        .testTag("add_photo_status_fab"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Edit,
                                        contentDescription = "إضافة حالة نصية",
                                        modifier = Modifier.size(22.dp),
                                    )
                                }

                                2 -> FloatingActionButton(
                                    onClick = { newCallTrigger++ },
                                    interactionSource = fabInteraction,
                                    elevation = fabElevation,
                                    containerColor = tokens.accentSolid,
                                    contentColor = tokens.onAccentSolid,
                                    shape = fabShape,
                                    modifier = Modifier
                                        .wesalPressScale(fabInteraction, pressedScale = WesalMotion.PressScaleCompact)
                                        .testTag("new_call_fab"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Call,
                                        contentDescription = "مكالمة جديدة",
                                        modifier = Modifier.size(22.dp),
                                    )
                                }

                                3 -> FloatingActionButton(
                                    onClick = { createCommunityTrigger++ },
                                    interactionSource = fabInteraction,
                                    elevation = fabElevation,
                                    containerColor = tokens.accentSolid,
                                    contentColor = tokens.onAccentSolid,
                                    shape = fabShape,
                                    modifier = Modifier
                                        .wesalPressScale(fabInteraction, pressedScale = WesalMotion.PressScaleCompact)
                                        .testTag("new_community_fab"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.GroupAdd,
                                        contentDescription = "مجموعة جديدة",
                                        modifier = Modifier.size(22.dp),
                                    )
                                }

                                else -> Spacer(modifier = Modifier.size(0.dp))
                            }
                        }
                    },
                ) { innerPadding ->
                    val bottomPad = innerPadding.calculateBottomPadding()
                    val tabStateHolder = rememberSaveableStateHolder()

                    Box(modifier = Modifier.fillMaxSize()) {
                        HorizontalPager(
                            state = pagerState,
                            beyondViewportPageCount = 1,
                            modifier = Modifier.fillMaxSize(),
                        ) { activeTab ->
                            tabStateHolder.SaveableStateProvider(key = activeTab) {
                                when (activeTab) {
                                    0 -> ChatsTabScreen(
                                        viewModel = homeViewModel,
                                        onOpenChat = onOpenChat,
                                        bottomPadding = bottomPad,
                                        newChatTrigger = newChatTrigger,
                                        onOpenGlobalSearch = onOpenGlobalSearch,
                                        openFoldersTrigger = openFoldersTrigger,
                                        openChannelsTrigger = openChannelsTrigger,
                                        onOpenContactInfo = onOpenContactInfo,
                                        onOpenContacts = onOpenContacts,
                                        onOpenBookmarks = onOpenBookmarks,
                                        onCreateGroupClick = {
                                            selectedTabIndex = 3
                                            createCommunityTrigger++
                                        },
                                        onOpenRealtimeChat = onOpenRealtimeChat,
                                        onToggleDarkMode = { currentlyDark ->
                                            settingsViewModel.toggleDarkLightMode(currentlyDark)
                                        },
                                    )
                                    1 -> StatusTabScreen(
                                        viewModel = statusViewModel,
                                        bottomPadding = bottomPad,
                                        addPhotoTrigger = photoStatusTrigger,
                                        onShowMessage = showMessage,
                                        onOpenArchive = onOpenStoryArchive,
                                        onOpenPrivacySecurity = onOpenPrivacySecurity,
                                        onOpenChat = onOpenChat,
                                        onOpenContactInfo = onOpenContactInfo,
                                        followedChannels = followedChannels,
                                        onOpenCommunities = { selectedTabIndex = 3 },
                                    )
                                    2 -> if (callsViewModel != null) {
                                        CallsTabScreen(
                                            viewModel = callsViewModel,
                                            onOpenCall = onOpenCall,
                                            onOpenContactInfo = onOpenContactInfo,
                                            onOpenContacts = onOpenContacts,
                                            bottomPadding = bottomPad,
                                            newCallTrigger = newCallTrigger,
                                        )
                                    }
                                    3 -> CommunitiesTabScreen(
                                        viewModel = homeViewModel,
                                        onOpenChat = onOpenChat,
                                        bottomPadding = bottomPad,
                                        createCommunityTrigger = createCommunityTrigger,
                                        joinInviteTrigger = joinInviteTrigger,
                                        toggleSearchTrigger = communitiesSearchTrigger,
                                    )
                                    4 -> SettingsTabScreen(
                                        viewModel = settingsViewModel,
                                        authRepository = authRepository,
                                        onOpenChat = onOpenChat,
                                        bottomPadding = bottomPad,
                                        onShowMessage = showMessage,
                                        onOpenAccountBackup = onOpenAccountBackup,
                                        onOpenPrivacySecurity = onOpenPrivacySecurity,
                                        onOpenStorageData = onOpenStorageData,
                                        onOpenAboutLanguage = onOpenAboutLanguage,
                                        onOpenBookmarks = onOpenBookmarks,
                                        onOpenNotifications = onOpenNotifications,
                                        onOpenQrIdentity = onOpenQrIdentity,
                                        onOpenQrScanner = onOpenQrScanner,
                                        onOpenUserProfile = onOpenUserProfile,
                                        onBack = null,
                                    )
                                }
                            }
                        }

                        if (sharedVoiceManager != null) {
                            SharedVoicePlayerSlot(
                                sharedVoiceManager = sharedVoiceManager,
                                onOpenChat = onOpenChat,
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .statusBarsPadding()
                                    .padding(top = 4.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SharedVoicePlayerSlot(
    sharedVoiceManager: VoiceNoteManager,
    onOpenChat: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val sharedPlayback by sharedVoiceManager.playbackState.collectAsStateWithLifecycle()
    val msgId = sharedPlayback.playingMessageId
    androidx.compose.animation.AnimatedVisibility(
        visible = msgId != null,
        enter = WesalMotion.incomingBannerEnter,
        exit = WesalMotion.incomingBannerExit,
        modifier = modifier,
    ) {
        if (msgId != null) {
            MiniVoicePlayerBanner(
                playbackState = sharedPlayback,
                onTogglePlay = {
                    sharedVoiceManager.togglePlayback(
                        messageId = msgId,
                        base64 = "",
                        scope = scope,
                        title = sharedPlayback.title,
                        chatId = sharedPlayback.chatId,
                        mediaUrl = sharedPlayback.mediaUrl,
                        storagePath = sharedPlayback.storagePath,
                        localFilePath = sharedPlayback.localFilePath,
                    )
                },
                onCycleSpeed = { sharedVoiceManager.cyclePlaybackSpeed() },
                onStop = { sharedVoiceManager.stopPlayback() },
                onSeek = { fraction ->
                    sharedVoiceManager.seekToFraction(msgId, fraction, commit = true)
                },
                onOpenChat = sharedPlayback.chatId?.let { cid ->
                    { onOpenChat(cid) }
                },
            )
        }
    }
}

@Composable
internal fun IncomingCallGlassBanner(
    call: CallRecord,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
) {
    val tokens = WesalThemeTokens.colors
    FrostedGlassSurface(
        shape = RoundedCornerShape(WesalDimens.RadiusXl),
        containerColor = tokens.surfaceElevated,
        elevation = WesalDimens.ElevationHigh,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = call.callerName.ifBlank { "مستخدم وصال" },
                    style = MaterialTheme.typography.titleMedium,
                    color = tokens.inkPrimary,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = if (call.resolvedCallType() == CallType.VIDEO) "مكالمة فيديو واردة…" else "مكالمة صوتية واردة…",
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.accentInk,
                )
            }
            IconButton(
                onClick = onDecline,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(tokens.statusError)
                    .testTag("incoming_call_decline_button"),
            ) {
                Icon(Icons.Rounded.CallEnd, contentDescription = "رفض", tint = tokens.onAccentSolid, modifier = Modifier.size(22.dp))
            }
            Spacer(modifier = Modifier.width(10.dp))
            IconButton(
                onClick = onAccept,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(tokens.statusSuccess)
                    .testTag("incoming_call_accept_button"),
            ) {
                Icon(Icons.Rounded.Call, contentDescription = "رد", tint = tokens.onAccentSolid, modifier = Modifier.size(22.dp))
            }
        }
    }
}
