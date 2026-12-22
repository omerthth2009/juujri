package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.DonutLarge
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.AddComment
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.DonutLarge
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.R
import com.example.data.auth.AuthenticationManager
import com.example.data.auth.GoogleSignInOutcome
import com.example.data.backup.BackupPayloadCodec
import com.example.data.media.ApkShareHelper
import com.example.data.model.AuthorStatusGroup
import com.example.data.model.Chat
import com.example.data.model.ChatType
import com.example.data.model.Message
import com.example.data.model.MessageType
import com.example.data.model.NotificationTonePreset
import com.example.data.model.StatusBackgroundPreset
import com.example.data.model.StatusItem
import com.example.data.model.StatusType
import com.example.data.preferences.ThemePreferencesRepository
import com.example.ui.components.AppCheckDebugDialog
import com.example.ui.components.AuroraGlassBackground
import com.example.ui.components.DockTabItem
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.FloatingGlassBottomDock
import com.example.ui.components.FrostedGlassSurface
import com.example.ui.components.SegmentedStatusRing
import com.example.ui.components.TopBarOverflowAction
import com.example.ui.components.WesalActionIconButton
import com.example.ui.components.WesalAvatar
import com.example.ui.components.WesalSectionTopBar
import com.example.ui.components.formatChatListTime
import com.example.ui.theme.LocalWesalColors
import com.example.ui.theme.WallpaperPreset
import com.example.ui.theme.WesalDimens
import com.google.firebase.Timestamp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.UUID

internal const val GUEST_UID = "local_guest"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GuestAppShell(
    themePreferencesRepository: ThemePreferencesRepository,
    onExitGuest: () -> Unit,
    onGoogleSignInSuccess: () -> Unit,
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val shareFailedFallback = stringResource(id = R.string.share_app_apk_failed)
    val glass = LocalWesalColors.current
    val wallpaperPreset by themePreferencesRepository.wallpaperPresetFlow.collectAsStateWithLifecycle(
        initialValue = WallpaperPreset.OBSIDIAN_EMERALD
    )
    val notificationsEnabled by themePreferencesRepository.notificationsEnabledFlow.collectAsStateWithLifecycle(
        initialValue = true
    )
    val inAppSoundsEnabled by themePreferencesRepository.inAppSoundsEnabledFlow.collectAsStateWithLifecycle(
        initialValue = true
    )
    val notificationTone by themePreferencesRepository.notificationToneFlow.collectAsStateWithLifecycle(
        initialValue = NotificationTonePreset.SYSTEM_DEFAULT
    )
    val themeMode by themePreferencesRepository.themeModeFlow.collectAsStateWithLifecycle(
        initialValue = com.example.ui.theme.WesalThemeMode.AUTO
    )

    val guestName = "ضيف وصال"
    val guestAbout = "وضع محلي بدون حساب"

    val localChats = remember {
        mutableStateListOf(
            Chat(
                id = "guest_saved",
                type = ChatType.DIRECT.name,
                title = "الرسائل المحفوظة",
                participantIds = listOf(GUEST_UID),
                participantNames = mapOf(GUEST_UID to "الرسائل المحفوظة"),
                lastMessageText = "مساحتك المحلية للملاحظات والصور والتفاعلات",
                lastMessageType = MessageType.TEXT.name,
                lastMessageSenderId = GUEST_UID,
                lastMessageAt = Timestamp.now(),
                createdAt = Timestamp.now(),
                updatedAt = Timestamp.now(),
            )
        )
    }
    val localMessages = remember {
        mutableStateListOf(
            Message(
                id = "welcome_1",
                chatId = "guest_saved",
                senderId = GUEST_UID,
                senderName = "وصال",
                participantIds = listOf(GUEST_UID),
                type = MessageType.TEXT.name,
                text = "مرحباً بك في وصال! جرّب السحب للرد، الضغط المطول للتفاعل والتعديل والتثبيت، أو إرسال الصور والملفات والرسائل الصوتية.",
                readBy = listOf(GUEST_UID),
                createdAt = Timestamp.now(),
            )
        )
    }
    val localStatuses = remember { mutableStateListOf<StatusItem>() }
    var guestStateHydrated by remember { mutableStateOf(false) }

    LaunchedEffect(themePreferencesRepository) {
        val rawSaved = themePreferencesRepository.guestStateFlow.first()
        if (rawSaved.isNotBlank()) {
            val decoded = BackupPayloadCodec.decodeGuestState(rawSaved)
            if (decoded.chats.isNotEmpty()) {
                localChats.clear()
                localChats.addAll(decoded.chats)
            }
            if (decoded.messages.isNotEmpty()) {
                localMessages.clear()
                localMessages.addAll(decoded.messages)
            }
            if (decoded.statuses.isNotEmpty()) {
                localStatuses.clear()
                localStatuses.addAll(decoded.statuses)
            }
        }
        guestStateHydrated = true
    }

    LaunchedEffect(guestStateHydrated, themePreferencesRepository) {
        if (!guestStateHydrated) return@LaunchedEffect
        snapshotFlow {
            Triple(localChats.toList(), localMessages.toList(), localStatuses.toList())
        }.collectLatest { (chats, msgs, statuses) ->
            delay(150L)
            themePreferencesRepository.saveGuestState(
                BackupPayloadCodec.encodeGuestState(chats, msgs, statuses)
            )
        }
    }

    var activeChatId by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var guestChatSearch by remember { mutableStateOf("") }
    var isGuestChatSearchExpanded by rememberSaveable { mutableStateOf(false) }
    var showNewLocalChatDialog by remember { mutableStateOf(false) }
    var showTextStatusDialog by remember { mutableStateOf(false) }
    var storyPendingDelete by remember { mutableStateOf<StatusItem?>(null) }
    var viewingGuestStory by remember { mutableStateOf(false) }
    var showAppCheckDebugDialog by remember { mutableStateOf(false) }

    val authManager = remember(context) {
        runCatching { AuthenticationManager.getInstance(context.applicationContext) }.getOrNull()
    }
    val triggerGoogleUpgrade: () -> Unit = {
        val manager = authManager
        if (manager == null) {
            onExitGuest()
        } else {
            scope.launch {
                when (val outcome = manager.signInWithGoogle(context)) {
                    is GoogleSignInOutcome.Success -> onGoogleSignInSuccess()
                    GoogleSignInOutcome.Cancelled -> Unit
                    GoogleSignInOutcome.NoCredentialAvailable -> {
                        snackbarHostState.showSnackbar("لم يتم العثور على حساب Google جاهز على هذا الجهاز")
                    }
                    is GoogleSignInOutcome.Failure -> {
                        snackbarHostState.showSnackbar(outcome.message)
                    }
                }
            }
        }
    }

    val currentChat = localChats.firstOrNull { it.id == activeChatId }
    if (currentChat != null) {
        GuestChatRoom(
            chat = currentChat,
            messages = localMessages.filter { it.chatId == currentChat.id },
            guestName = guestName,
            onBack = { activeChatId = null },
            onSendMessage = { newMsg ->
                localMessages.add(newMsg)
                val idx = localChats.indexOfFirst { it.id == currentChat.id }
                if (idx >= 0) {
                    val preview = when (newMsg.resolvedType()) {
                        MessageType.IMAGE -> "📷 صورة"
                        MessageType.AUDIO -> "🎤 رسالة صوتية"
                        MessageType.FILE -> "📎 ${newMsg.fileName ?: "ملف"}"
                        else -> newMsg.text
                    }
                    localChats[idx] = localChats[idx].copy(
                        lastMessageText = preview,
                        lastMessageType = newMsg.type,
                        lastMessageAt = Timestamp.now(),
                    )
                }
            },
            onReact = { msg, emoji ->
                val idx = localMessages.indexOfFirst { it.id == msg.id }
                if (idx >= 0) {
                    val next = localMessages[idx].reactions.toMutableMap()
                    if (next[GUEST_UID] == emoji) next.remove(GUEST_UID) else next[GUEST_UID] = emoji
                    localMessages[idx] = localMessages[idx].copy(reactions = next)
                }
            },
            onEdit = { msgId, newText ->
                val idx = localMessages.indexOfFirst { it.id == msgId }
                if (idx >= 0) {
                    localMessages[idx] = localMessages[idx].copy(text = newText, edited = true)
                }
            },
            onPinToggle = { msg ->
                val idx = localChats.indexOfFirst { it.id == currentChat.id }
                if (idx >= 0) {
                    val currentlyPinned = localChats[idx].pinnedMessageId == msg.id
                    localChats[idx] = localChats[idx].copy(
                        pinnedMessageId = if (currentlyPinned) "" else msg.id,
                        pinnedMessagePreview = if (currentlyPinned) "" else msg.text.ifBlank { "رسالة مثبتة" },
                    )
                }
            },
            onUnpin = {
                val idx = localChats.indexOfFirst { it.id == currentChat.id }
                if (idx >= 0) {
                    localChats[idx] = localChats[idx].copy(pinnedMessageId = "", pinnedMessagePreview = "")
                }
            },
            onDeleteMessage = { msgId ->
                val idx = localMessages.indexOfFirst { it.id == msgId }
                if (idx >= 0) {
                    localMessages[idx] = localMessages[idx].copy(deleted = true, text = "", mediaBase64 = null)
                }
            },
        )
        return
    }

    val tabs = remember {
        listOf(
            Triple(R.string.tab_chats, Icons.Rounded.ChatBubble, Icons.Outlined.ChatBubbleOutline),
            Triple(R.string.tab_status, Icons.Rounded.DonutLarge, Icons.Outlined.DonutLarge),
            Triple(R.string.tab_communities, Icons.Rounded.Groups, Icons.Outlined.Groups),
            Triple(R.string.tab_settings, Icons.Rounded.Settings, Icons.Outlined.Settings),
        )
    }

    AuroraGlassBackground {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 600.dp
            Row(modifier = Modifier.fillMaxSize()) {
                if (useRail) {
                    Row(modifier = Modifier.fillMaxHeight()) {
                        NavigationRail(containerColor = glass.canvasSecondary) {
                            Spacer(modifier = Modifier.weight(0.1f))
                            tabs.forEachIndexed { idx, (titleRes, sel, unsel) ->
                                val selected = selectedTab == idx
                                val tag = when (idx) {
                                    0 -> "tab_chats"
                                    1 -> "tab_status"
                                    2 -> "tab_communities"
                                    else -> "tab_settings"
                                }
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { selectedTab = idx },
                                    icon = { Icon(if (selected) sel else unsel, contentDescription = stringResource(titleRes), modifier = Modifier.size(24.dp)) },
                                    label = { Text(stringResource(titleRes)) },
                                    colors = NavigationRailItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.primary,
                                        indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                    ),
                                    modifier = Modifier.testTag(tag),
                                )
                            }
                            Spacer(modifier = Modifier.weight(1f))
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .width(0.8.dp)
                                .background(glass.glassBorderSubtle.copy(alpha = 0.4f)),
                        )
                    }
                }

                val dockItems = tabs.mapIndexed { idx, (titleRes, sel, unsel) ->
                    val tag = when (idx) {
                        0 -> "tab_chats"
                        1 -> "tab_status"
                        2 -> "tab_communities"
                        else -> "tab_settings"
                    }
                    DockTabItem(stringResource(titleRes), sel, unsel, 0, tag)
                }

                Scaffold(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize(),
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    containerColor = Color.Transparent,
                    contentColor = MaterialTheme.colorScheme.onBackground,
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    bottomBar = {
                        if (!useRail) {
                            FloatingGlassBottomDock(
                                items = dockItems,
                                selectedIndex = selectedTab.coerceIn(0, dockItems.lastIndex),
                                onSelect = { selectedTab = it },
                            )
                        }
                    },
                    floatingActionButton = {
                        AnimatedContent(
                            targetState = selectedTab,
                            transitionSpec = {
                                (scaleIn(
                                    initialScale = 0.86f,
                                    animationSpec = spring(
                                        dampingRatio = 0.78f,
                                        stiffness = Spring.StiffnessMedium,
                                    ),
                                ) + fadeIn(tween(160))) togetherWith (scaleOut(
                                    targetScale = 0.88f,
                                    animationSpec = tween(120),
                                ) + fadeOut(tween(120)))
                            },
                            label = "guestFab",
                        ) { tab ->
                            when (tab) {
                                0, 1, 2 -> {
                                    val fabIcon = when (tab) {
                                        0 -> Icons.Rounded.AddComment
                                        1 -> Icons.Rounded.Edit
                                        else -> Icons.Rounded.GroupAdd
                                    }
                                    val fabDesc = when (tab) {
                                        0 -> "مفكرة جديدة"
                                        1 -> "إضافة حالة نصية"
                                        else -> "مجموعة محلية جديدة"
                                    }
                                    FloatingActionButton(
                                        onClick = {
                                            if (tab == 1) showTextStatusDialog = true
                                            else showNewLocalChatDialog = true
                                        },
                                        containerColor = MaterialTheme.colorScheme.primary,
                                        contentColor = MaterialTheme.colorScheme.onPrimary,
                                        shape = RoundedCornerShape(16.dp),
                                    ) {
                                        Icon(fabIcon, contentDescription = fabDesc, modifier = Modifier.size(24.dp))
                                    }
                                }
                                else -> Spacer(modifier = Modifier.size(0.dp))
                            }
                        }
                    },
                ) { innerPadding ->
                    val bottomPad = innerPadding.calculateBottomPadding()

                    AnimatedContent(
                        targetState = selectedTab,
                        transitionSpec = {
                            val direction = if (targetState > initialState) 1 else -1
                            (slideInHorizontally(
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioNoBouncy,
                                    stiffness = Spring.StiffnessMediumLow,
                                ),
                                initialOffsetX = { fullWidth -> (fullWidth / 14) * direction },
                            ) + fadeIn(tween(180))) togetherWith (slideOutHorizontally(
                                animationSpec = tween(140),
                                targetOffsetX = { fullWidth -> -(fullWidth / 18) * direction },
                            ) + fadeOut(tween(140)))
                        },
                        label = "guestTabSwitch",
                    ) { activeTab ->
                        when (activeTab) {
                            0 -> {
                                val filteredLocal = remember(localChats.toList(), guestChatSearch) {
                                    val q = guestChatSearch.trim()
                                    if (q.isEmpty()) localChats.toList()
                                    else localChats.filter {
                                        it.title.contains(q, ignoreCase = true) ||
                                            it.lastMessageText.contains(q, ignoreCase = true)
                                    }
                                }
                                Column(modifier = Modifier.fillMaxSize()) {
                                    WesalSectionTopBar(
                                        title = stringResource(R.string.app_name),
                                        isBrandTitle = true,
                                        titleBadge = "الوضع المحلي",
                                        searchEnabled = true,
                                        isSearchExpanded = isGuestChatSearchExpanded,
                                        onSearchExpandedChange = { isGuestChatSearchExpanded = it },
                                        searchQuery = guestChatSearch,
                                        onSearchQueryChange = { guestChatSearch = it },
                                        searchPlaceholder = stringResource(R.string.search_chats_hint),
                                        searchTestTag = "guest_chats_search_input",
                                        overflowActions = listOf(
                                            TopBarOverflowAction("مفكرة محلية جديدة", Icons.Rounded.AddComment) {
                                                showNewLocalChatDialog = true
                                            },
                                            TopBarOverflowAction(stringResource(R.string.share_app_apk_short), Icons.Rounded.Share) {
                                                scope.launch {
                                                    ApkShareHelper.shareAppApk(context).onFailure { err ->
                                                        snackbarHostState.showSnackbar(
                                                            err.localizedMessage ?: shareFailedFallback
                                                        )
                                                    }
                                                }
                                            },
                                            TopBarOverflowAction("تسجيل الدخول بحساب Google", Icons.Rounded.Lock, onClick = triggerGoogleUpgrade),
                                        ),
                                    )
                                    Box(
                                        modifier = Modifier.fillMaxWidth(),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        FrostedGlassSurface(
                                            shape = RoundedCornerShape(WesalDimens.RadiusLg),
                                            containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f),
                                            elevation = 0.dp,
                                            modifier = Modifier
                                                .widthIn(max = 720.dp)
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 6.dp)
                                                .testTag("guest_local_mode_banner"),
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Lock,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(20.dp),
                                                )
                                                Text(
                                                    text = "أنت في الوضع المحلي بدون سحابة؛ لن تصلك رسائل الآخرين ولن يعمل البحث عبر @username.",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    modifier = Modifier.weight(1f),
                                                )
                                                TextButton(
                                                    onClick = triggerGoogleUpgrade,
                                                    modifier = Modifier
                                                        .defaultMinSize(minHeight = WesalDimens.TouchMin)
                                                        .testTag("guest_upgrade_google_button"),
                                                ) {
                                                    Text(
                                                        text = "تسجيل Google",
                                                        style = MaterialTheme.typography.labelLarge,
                                                        fontWeight = FontWeight.Bold,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))

                                    if (filteredLocal.isEmpty()) {
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .fillMaxWidth()
                                                .padding(bottom = bottomPad),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            EmptyStatePanel(
                                                icon = Icons.Rounded.AddComment,
                                                title = "لا توجد ملاحظات مطابقة",
                                                subtitle = "أنشئ مفكرة محلية جديدة أو غيّر عبارة البحث",
                                                actionLabel = "مفكرة جديدة",
                                                actionIcon = Icons.Rounded.AddComment,
                                                onActionClick = { showNewLocalChatDialog = true },
                                            )
                                        }
                                    } else {
                                        Box(
                                            modifier = Modifier.weight(1f).fillMaxWidth(),
                                            contentAlignment = Alignment.TopCenter,
                                        ) {
                                            LazyColumn(
                                                modifier = Modifier
                                                    .widthIn(max = 720.dp)
                                                    .fillMaxSize(),
                                                contentPadding = PaddingValues(
                                                    start = 16.dp,
                                                    end = 16.dp,
                                                    top = 4.dp,
                                                    bottom = bottomPad + 88.dp,
                                                ),
                                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                            ) {
                                                items(
                                                    items = filteredLocal,
                                                    key = { it.id },
                                                    contentType = { "guest_chat_row" },
                                                ) { chat ->
                                                    val isSaved = chat.id == "guest_saved"
                                                    FrostedGlassSurface(
                                                        shape = RoundedCornerShape(WesalDimens.RadiusLg),
                                                        containerColor = glass.glassHigh,
                                                        elevation = 0.dp,
                                                        onClick = { activeChatId = chat.id },
                                                        modifier = Modifier.fillMaxWidth(),
                                                    ) {
                                                        Row(
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .padding(horizontal = 14.dp, vertical = 13.dp),
                                                            verticalAlignment = Alignment.CenterVertically,
                                                        ) {
                                                            WesalAvatar(
                                                                name = chat.title,
                                                                size = 54.dp,
                                                                isGroup = chat.resolvedType() == ChatType.GROUP,
                                                                isSavedMessages = isSaved,
                                                            )
                                                            Spacer(modifier = Modifier.width(14.dp))
                                                            Column(modifier = Modifier.weight(1f)) {
                                                                Row(
                                                                    modifier = Modifier.fillMaxWidth(),
                                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                                ) {
                                                                    Text(chat.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                                                    Text(
                                                                        formatChatListTime(chat.lastMessageAt),
                                                                        style = MaterialTheme.typography.labelSmall,
                                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                                    )
                                                                }
                                                                Spacer(modifier = Modifier.height(4.dp))
                                                                Text(
                                                                    chat.lastMessageText,
                                                                    style = MaterialTheme.typography.bodyMedium,
                                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                                    maxLines = 1,
                                                                    overflow = TextOverflow.Ellipsis,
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

                            1 -> Column(modifier = Modifier.fillMaxSize()) {
                                WesalSectionTopBar(
                                    title = stringResource(R.string.tab_status),
                                    titleBadge = "محلي",
                                    actions = {
                                        WesalActionIconButton(
                                            icon = Icons.Rounded.AddCircleOutline,
                                            contentDescription = "إضافة حالة نصية",
                                            onClick = { showTextStatusDialog = true },
                                        )
                                    },
                                    overflowActions = listOf(
                                        TopBarOverflowAction("تسجيل الدخول بحساب Google", Icons.Rounded.Lock, onClick = triggerGoogleUpgrade),
                                    ),
                                )
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth(),
                                    contentAlignment = Alignment.TopCenter,
                                ) {
                                    LazyColumn(
                                        modifier = Modifier
                                            .widthIn(max = 720.dp)
                                            .fillMaxSize(),
                                        contentPadding = PaddingValues(
                                            start = 16.dp,
                                            end = 16.dp,
                                            top = 12.dp,
                                            bottom = bottomPad + 92.dp,
                                        ),
                                        verticalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        item(key = "guest_status_ring", contentType = "status_ring") {
                                            LazyRow(
                                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                                                contentPadding = PaddingValues(horizontal = 4.dp),
                                            ) {
                                                item(key = "guest_my_status_ring") {
                                                    Column(
                                                        horizontalAlignment = Alignment.CenterHorizontally,
                                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                                        modifier = Modifier.clickable {
                                                            if (localStatuses.isNotEmpty()) viewingGuestStory = true
                                                            else showTextStatusDialog = true
                                                        },
                                                    ) {
                                                        Box(modifier = Modifier.size(68.dp), contentAlignment = Alignment.Center) {
                                                            if (localStatuses.isNotEmpty()) {
                                                                SegmentedStatusRing(segmentCount = localStatuses.size, hasUnseen = true, size = 66.dp) {
                                                                    WesalAvatar(name = guestName, size = 56.dp)
                                                                }
                                                            } else {
                                                                WesalAvatar(name = guestName, size = 58.dp)
                                                            }
                                                            Box(
                                                                modifier = Modifier
                                                                    .align(Alignment.BottomEnd)
                                                                    .size(24.dp)
                                                                    .clip(CircleShape)
                                                                    .background(MaterialTheme.colorScheme.primary)
                                                                    .border(2.dp, glass.canvasBase, CircleShape)
                                                                    .clickable { showTextStatusDialog = true },
                                                                contentAlignment = Alignment.Center,
                                                            ) {
                                                                Icon(Icons.Rounded.Add, contentDescription = "إضافة حالة نصية", tint = Color.White, modifier = Modifier.size(15.dp))
                                                            }
                                                        }
                                                        Text("حالتي", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                                                    }
                                                }
                                            }
                                        }

                                        item(key = "guest_create_text_status", contentType = "create_status_card") {
                                            FrostedGlassSurface(
                                                shape = RoundedCornerShape(WesalDimens.RadiusLg),
                                                containerColor = glass.glassHigh,
                                                elevation = 0.dp,
                                                onClick = { showTextStatusDialog = true },
                                            ) {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(horizontal = 16.dp, vertical = 14.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                ) {
                                                    Surface(
                                                        shape = CircleShape,
                                                        color = MaterialTheme.colorScheme.primaryContainer,
                                                        modifier = Modifier.size(40.dp),
                                                    ) {
                                                        Box(contentAlignment = Alignment.Center) {
                                                            Icon(
                                                                imageVector = Icons.Rounded.Edit,
                                                                contentDescription = null,
                                                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                                                modifier = Modifier.size(20.dp),
                                                            )
                                                        }
                                                    }
                                                    Spacer(modifier = Modifier.width(12.dp))
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text("نشر حالة نصية", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                                        Text("شارك أفكارك بخلفيات متدرجة محلياً أو سجّل بحساب Google للمزامنة", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                    }
                                                }
                                            }
                                        }

                                        if (localStatuses.isEmpty()) {
                                            item(key = "guest_empty_status", contentType = "empty_panel") {
                                                EmptyStatePanel(
                                                    icon = Icons.Rounded.Edit,
                                                    title = stringResource(R.string.empty_status_title),
                                                    subtitle = "أنشئ حالة نصية محلية أو سجّل الدخول بحساب Google لمشاركة الحالات مع جهات اتصالك.",
                                                    actionLabel = "إضافة حالة نصية",
                                                    actionIcon = Icons.Rounded.Edit,
                                                    onActionClick = { showTextStatusDialog = true },
                                                )
                                            }
                                        } else {
                                            items(
                                                items = localStatuses,
                                                key = { it.id },
                                                contentType = { "guest_status_row" },
                                            ) { status ->
                                                var menuExpanded by remember { mutableStateOf(false) }
                                                FrostedGlassSurface(
                                                    shape = RoundedCornerShape(WesalDimens.RadiusLg),
                                                    containerColor = glass.glassMedium,
                                                    elevation = 0.dp,
                                                    onClick = { viewingGuestStory = true },
                                                ) {
                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                    ) {
                                                        Row(
                                                            modifier = Modifier.weight(1f),
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                                        ) {
                                                            Surface(
                                                                shape = CircleShape,
                                                                color = MaterialTheme.colorScheme.primaryContainer,
                                                                modifier = Modifier.size(40.dp),
                                                            ) {
                                                                Box(contentAlignment = Alignment.Center) {
                                                                    Icon(
                                                                        imageVector = when (status.resolvedType()) {
                                                                            StatusType.TEXT -> Icons.Rounded.TextFields
                                                                            StatusType.VIDEO -> Icons.Rounded.Videocam
                                                                            StatusType.IMAGE -> Icons.Rounded.Image
                                                                        },
                                                                        contentDescription = null,
                                                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                                                        modifier = Modifier.size(20.dp),
                                                                    )
                                                                }
                                                            }
                                                            Column {
                                                                Text(
                                                                    text = when (status.resolvedType()) {
                                                                        StatusType.TEXT -> "حالة نصية محلية"
                                                                        StatusType.VIDEO -> "قصة فيديو محلية"
                                                                        StatusType.IMAGE -> "قصة مصورة محلية"
                                                                    },
                                                                    style = MaterialTheme.typography.bodyMedium,
                                                                    fontWeight = FontWeight.SemiBold,
                                                                    maxLines = 1,
                                                                    overflow = TextOverflow.Ellipsis,
                                                                )
                                                                val cap = status.caption
                                                                if (!cap.isNullOrBlank()) {
                                                                    Text(
                                                                        text = cap,
                                                                        style = MaterialTheme.typography.bodySmall,
                                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                                        maxLines = 1,
                                                                        overflow = TextOverflow.Ellipsis,
                                                                    )
                                                                }
                                                            }
                                                        }
                                                        Box {
                                                            IconButton(
                                                                onClick = { menuExpanded = true },
                                                                modifier = Modifier.size(48.dp),
                                                            ) {
                                                                Icon(Icons.Rounded.MoreVert, contentDescription = "خيارات القصة")
                                                            }
                                                            DropdownMenu(
                                                                expanded = menuExpanded,
                                                                onDismissRequest = { menuExpanded = false },
                                                                containerColor = glass.glassHigh,
                                                            ) {
                                                                DropdownMenuItem(
                                                                    text = { Text("عرض القصة") },
                                                                    leadingIcon = { Icon(Icons.Rounded.PlayArrow, contentDescription = null) },
                                                                    onClick = {
                                                                        menuExpanded = false
                                                                        viewingGuestStory = true
                                                                    },
                                                                )
                                                                DropdownMenuItem(
                                                                    text = { Text("حذف القصة", color = glass.missedCallRed) },
                                                                    onClick = {
                                                                        menuExpanded = false
                                                                        storyPendingDelete = status
                                                                    },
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

                            2 -> {
                                val localGroups = remember(localChats.toList()) {
                                    localChats.filter { it.resolvedType() == ChatType.GROUP }
                                }
                                Column(modifier = Modifier.fillMaxSize()) {
                                    WesalSectionTopBar(
                                        title = stringResource(R.string.tab_communities),
                                        actions = {
                                            WesalActionIconButton(
                                                icon = Icons.Rounded.GroupAdd,
                                                contentDescription = "مجموعة محلية جديدة",
                                                onClick = { showNewLocalChatDialog = true },
                                            )
                                        },
                                        overflowActions = listOf(
                                            TopBarOverflowAction("تسجيل الدخول بحساب Google", Icons.Rounded.Lock, onClick = triggerGoogleUpgrade),
                                        ),
                                    )
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxWidth(),
                                        contentAlignment = Alignment.TopCenter,
                                    ) {
                                        LazyColumn(
                                            modifier = Modifier
                                                .widthIn(max = 720.dp)
                                                .fillMaxSize(),
                                            contentPadding = PaddingValues(
                                                start = 16.dp,
                                                end = 16.dp,
                                                top = 12.dp,
                                                bottom = bottomPad + 88.dp,
                                            ),
                                            verticalArrangement = Arrangement.spacedBy(12.dp),
                                        ) {
                                            if (localGroups.isNotEmpty()) {
                                                items(
                                                    items = localGroups,
                                                    key = { it.id },
                                                    contentType = { "guest_group_row" },
                                                ) { grp ->
                                                    FrostedGlassSurface(
                                                        shape = RoundedCornerShape(WesalDimens.RadiusLg),
                                                        containerColor = glass.glassHigh,
                                                        elevation = 0.dp,
                                                        onClick = { activeChatId = grp.id },
                                                    ) {
                                                        Row(
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .padding(horizontal = 16.dp, vertical = 12.dp),
                                                            verticalAlignment = Alignment.CenterVertically,
                                                        ) {
                                                            WesalAvatar(name = grp.title, isGroup = true, size = 48.dp)
                                                            Spacer(modifier = Modifier.width(12.dp))
                                                            Column(modifier = Modifier.weight(1f)) {
                                                                Text(grp.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                                                Text(grp.lastMessageText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                            item(key = "guest_communities_empty", contentType = "empty_panel") {
                                                EmptyStatePanel(
                                                    icon = Icons.Rounded.Groups,
                                                    title = "المجتمعات والقنوات",
                                                    subtitle = "سجّل الدخول بحساب Google للانضمام إلى المجموعات العامة والقنوات المباشرة.",
                                                    actionLabel = stringResource(R.string.sign_in_with_google),
                                                    actionIcon = Icons.Rounded.Lock,
                                                    onActionClick = triggerGoogleUpgrade,
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            3 -> GuestSettingsTab(
                                guestName = guestName,
                                guestAbout = guestAbout,
                                bottomPad = bottomPad,
                                notificationsEnabled = notificationsEnabled,
                                inAppSoundsEnabled = inAppSoundsEnabled,
                                notificationTone = notificationTone,
                                wallpaperPreset = wallpaperPreset,
                                themePreferencesRepository = themePreferencesRepository,
                                snackbarHostState = snackbarHostState,
                                shareFailedFallback = shareFailedFallback,
                                scope = scope,
                                haptics = haptics,
                                onBack = { selectedTab = 0 },
                                onShowAppCheckDebug = { showAppCheckDebugDialog = true },
                                onTriggerGoogleUpgrade = triggerGoogleUpgrade,
                                onExitGuest = onExitGuest,
                                themeMode = themeMode,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showNewLocalChatDialog) {
        var titleInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNewLocalChatDialog = false },
            containerColor = glass.glassHigh,
            title = { Text("محادثة / مفكرة محلية جديدة") },
            text = {
                OutlinedTextField(
                    value = titleInput,
                    onValueChange = { titleInput = it.take(60) },
                    label = { Text("العنوان") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val id = UUID.randomUUID().toString()
                        localChats.add(
                            0,
                            Chat(
                                id = id,
                                type = ChatType.GROUP.name,
                                title = titleInput.trim(),
                                participantIds = listOf(GUEST_UID),
                                lastMessageText = "تم الإنشاء محلياً",
                                lastMessageAt = Timestamp.now(),
                                createdAt = Timestamp.now(),
                            )
                        )
                        showNewLocalChatDialog = false
                        activeChatId = id
                    },
                    enabled = titleInput.isNotBlank(),
                ) { Text("إنشاء") }
            },
            dismissButton = {
                TextButton(onClick = { showNewLocalChatDialog = false }) { Text("إلغاء") }
            },
        )
    }

    if (showTextStatusDialog) {
        var textInput by remember { mutableStateOf("") }
        var selectedPreset by remember { mutableStateOf(StatusBackgroundPreset.OBSIDIAN) }
        AlertDialog(
            onDismissRequest = { showTextStatusDialog = false },
            containerColor = glass.glassHigh,
            title = { Text("حالة نصية محلية جديدة") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(120.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(Brush.linearGradient(statusPresetGradientColors(selectedPreset)))
                            .padding(14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = textInput.ifBlank { "معاينة نص الحالة" },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    OutlinedTextField(
                        value = textInput,
                        onValueChange = { if (it.length <= 280) textInput = it },
                        label = { Text("اكتب نص الحالة") },
                        maxLines = 4,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(StatusBackgroundPreset.entries, key = { it.id }) { preset ->
                            val isSelected = selectedPreset == preset
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(Brush.linearGradient(statusPresetGradientColors(preset)))
                                    .border(
                                        width = if (isSelected) 2.5.dp else 1.dp,
                                        color = if (isSelected) Color.White else Color.White.copy(alpha = 0.3f),
                                        shape = CircleShape,
                                    )
                                    .clickable { selectedPreset = preset },
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val clean = textInput.trim()
                        if (clean.isNotEmpty()) {
                            localStatuses.add(
                                StatusItem(
                                    id = UUID.randomUUID().toString(),
                                    authorId = GUEST_UID,
                                    authorName = guestName,
                                    type = StatusType.TEXT.name,
                                    caption = clean,
                                    backgroundPreset = selectedPreset.id,
                                    createdAt = Timestamp.now(),
                                )
                            )
                            showTextStatusDialog = false
                            scope.launch { snackbarHostState.showSnackbar("تمت إضافة حالة نصية محلية") }
                        }
                    },
                    enabled = textInput.isNotBlank(),
                ) { Text("نشر") }
            },
            dismissButton = {
                TextButton(onClick = { showTextStatusDialog = false }) { Text("إلغاء") }
            },
        )
    }

    val pendingDelete = storyPendingDelete
    if (pendingDelete != null) {
        AlertDialog(
            onDismissRequest = { storyPendingDelete = null },
            containerColor = glass.glassHigh,
            title = { Text("حذف القصة؟") },
            text = { Text("سيتم حذف هذه القصة المحلية نهائياً.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        localStatuses.remove(pendingDelete)
                        storyPendingDelete = null
                    },
                ) {
                    Text("حذف", color = glass.missedCallRed)
                }
            },
            dismissButton = {
                TextButton(onClick = { storyPendingDelete = null }) { Text("إلغاء") }
            },
        )
    }

    if (viewingGuestStory && localStatuses.isNotEmpty()) {
        StatusStoryViewerDialog(
            group = AuthorStatusGroup(
                authorId = GUEST_UID,
                authorName = guestName,
                authorColorIndex = 0,
                statuses = localStatuses.toList(),
                hasUnseen = true,
            ),
            currentUserId = GUEST_UID,
            onMarkViewed = {},
            onDelete = { id ->
                localStatuses.removeAll { it.id == id }
                if (localStatuses.isEmpty()) viewingGuestStory = false
            },
            onDismiss = { viewingGuestStory = false },
        )
    }

    if (BuildConfig.DEBUG && showAppCheckDebugDialog) {
        AppCheckDebugDialog(
            onDismiss = { showAppCheckDebugDialog = false },
            onCopiedMessage = { msg ->
                scope.launch { snackbarHostState.showSnackbar(msg) }
            },
        )
    }
}
