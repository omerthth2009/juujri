package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.AppNotificationType
import com.example.data.model.DirectoryUser
import com.example.data.model.UiState
import com.example.ui.components.AuroraGlassBackground
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.FrostedGlassSurface
import com.example.ui.components.GlassSkeletonList
import com.example.ui.components.WesalAvatar
import com.example.ui.components.WesalSubScreenTopBar
import com.example.ui.components.formatChatListTime
import com.example.ui.theme.LocalWesalColors
import com.example.ui.theme.SemanticWarning
import com.example.ui.theme.WesalDimens
import com.example.ui.viewmodel.BookmarksAndNotificationsViewModel

@Composable
fun StarredMessagesScreen(
    viewModel: BookmarksAndNotificationsViewModel,
    onBack: () -> Unit,
    onOpenMessage: (chatId: String, messageId: String) -> Unit,
) {
    val glass = LocalWesalColors.current
    val bookmarksState by viewModel.bookmarksState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        viewModel.events.collect { snackbarHostState.showSnackbar(it) }
    }

    BackHandler(onBack = onBack)

    AuroraGlassBackground {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onBackground,
            topBar = {
                WesalSubScreenTopBar(
                    title = "الرسائل المميزة بنجمة",
                    subtitle = "رسائلك المهمة المحفوظة للوصول السريع",
                    onBack = onBack,
                    backTestTag = "bookmarks_back_button",
                )
            },
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = innerPadding.calculateTopPadding())
                    .navigationBarsPadding(),
            ) {
                when (val state = bookmarksState) {
                    is UiState.Loading -> GlassSkeletonList(count = 5)
                    is UiState.Error -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        EmptyStatePanel(
                            icon = Icons.Rounded.Star,
                            title = "تعذر تحميل المفضلة",
                            subtitle = state.message,
                            isError = true,
                        )
                    }
                    is UiState.Success -> {
                        if (state.data.isEmpty()) {
                            Box(modifier = Modifier.fillMaxSize().padding(20.dp), contentAlignment = Alignment.Center) {
                                EmptyStatePanel(
                                    icon = Icons.Rounded.Star,
                                    title = "لا توجد رسائل مميزة بنجمة",
                                    subtitle = "اضغط مطولاً على أي رسالة داخل المحادثات ثم اختر «تمييز بنجمة» لحفظها هنا.",
                                )
                            }
                        } else {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.TopCenter,
                            ) {
                                LazyColumn(
                                    modifier = Modifier
                                        .widthIn(max = 720.dp)
                                        .fillMaxSize(),
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                                ) {
                                    item(key = "starred_grouped_card") {
                                        FrostedGlassSurface(
                                            shape = RoundedCornerShape(WesalDimens.RadiusLg),
                                            containerColor = glass.glassHigh,
                                            elevation = 0.dp,
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Column(modifier = Modifier.fillMaxWidth()) {
                                                state.data.forEachIndexed { idx, bm ->
                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .clickable { onOpenMessage(bm.chatId, bm.messageId) }
                                                            .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                    ) {
                                                        Surface(
                                                            shape = CircleShape,
                                                            color = SemanticWarning.copy(alpha = 0.14f),
                                                            modifier = Modifier.size(40.dp),
                                                        ) {
                                                            Box(contentAlignment = Alignment.Center) {
                                                                Icon(
                                                                    imageVector = Icons.Rounded.Star,
                                                                    contentDescription = null,
                                                                    tint = SemanticWarning,
                                                                    modifier = Modifier.size(20.dp),
                                                                )
                                                            }
                                                        }
                                                        Spacer(modifier = Modifier.width(12.dp))
                                                        Column(
                                                            modifier = Modifier.weight(1f),
                                                            verticalArrangement = Arrangement.spacedBy(3.dp),
                                                        ) {
                                                            Row(
                                                                modifier = Modifier.fillMaxWidth(),
                                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                                verticalAlignment = Alignment.CenterVertically,
                                                            ) {
                                                                Text(
                                                                    text = bm.chatTitle.ifBlank { bm.senderName },
                                                                    style = MaterialTheme.typography.labelLarge,
                                                                    color = MaterialTheme.colorScheme.primary,
                                                                    fontWeight = FontWeight.Bold,
                                                                    maxLines = 1,
                                                                    overflow = TextOverflow.Ellipsis,
                                                                    modifier = Modifier.weight(1f),
                                                                )
                                                                Text(
                                                                    text = formatChatListTime(bm.createdAt),
                                                                    style = MaterialTheme.typography.labelSmall,
                                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                                )
                                                            }
                                                            Text(
                                                                text = "${bm.senderName}: ${bm.previewText}",
                                                                style = MaterialTheme.typography.bodyMedium,
                                                                color = MaterialTheme.colorScheme.onSurface,
                                                                maxLines = 2,
                                                                overflow = TextOverflow.Ellipsis,
                                                            )
                                                        }
                                                        IconButton(
                                                            onClick = { viewModel.removeBookmark(bm.id) },
                                                            modifier = Modifier.size(WesalDimens.TouchMin),
                                                        ) {
                                                            Icon(
                                                                imageVector = Icons.Rounded.DeleteOutline,
                                                                contentDescription = "إزالة من المفضلة",
                                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                                modifier = Modifier.size(20.dp),
                                                            )
                                                        }
                                                    }
                                                    if (idx < state.data.lastIndex) {
                                                        HorizontalDivider(
                                                            thickness = WesalDimens.DividerThickness,
                                                            color = glass.glassBorderSubtle.copy(alpha = 0.45f),
                                                            modifier = Modifier.padding(start = 66.dp, end = 14.dp),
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
    }
}

@Composable
fun NotificationsCenterScreen(
    viewModel: BookmarksAndNotificationsViewModel,
    directoryMap: Map<String, DirectoryUser>,
    onBack: () -> Unit,
    onOpenChat: (chatId: String, messageId: String) -> Unit,
    onOpenContact: (peerId: String) -> Unit,
) {
    val glass = LocalWesalColors.current
    val notificationsState by viewModel.notificationsState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        viewModel.events.collect { snackbarHostState.showSnackbar(it) }
    }

    BackHandler(onBack = onBack)

    AuroraGlassBackground {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onBackground,
            topBar = {
                WesalSubScreenTopBar(
                    title = "مركز الإشعارات",
                    onBack = onBack,
                    backTestTag = "notifications_back_button",
                    actions = {
                        TextButton(onClick = { viewModel.markAllNotificationsRead() }) {
                            Icon(Icons.Rounded.DoneAll, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("قراءة الكل", fontWeight = FontWeight.Bold)
                        }
                    },
                )
            },
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = innerPadding.calculateTopPadding())
                    .navigationBarsPadding(),
            ) {
                when (val state = notificationsState) {
                    is UiState.Loading -> GlassSkeletonList(count = 5)
                    is UiState.Error -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        EmptyStatePanel(
                            icon = Icons.Rounded.Notifications,
                            title = "تعذر تحميل الإشعارات",
                            subtitle = state.message,
                            isError = true,
                        )
                    }
                    is UiState.Success -> {
                        if (state.data.isEmpty()) {
                            Box(modifier = Modifier.fillMaxSize().padding(20.dp), contentAlignment = Alignment.Center) {
                                EmptyStatePanel(
                                    icon = Icons.Rounded.Notifications,
                                    title = "لا توجد إشعارات جديدة",
                                    subtitle = "ستظهر هنا تنبيهات الرسائل غير المقروءة والمكالمات الفائتة وقصص أصدقائك.",
                                )
                            }
                        } else {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.TopCenter,
                            ) {
                                LazyColumn(
                                    modifier = Modifier
                                        .widthIn(max = 720.dp)
                                        .fillMaxSize(),
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                                ) {
                                    item(key = "notifications_grouped_card") {
                                        FrostedGlassSurface(
                                            shape = RoundedCornerShape(WesalDimens.RadiusLg),
                                            containerColor = glass.glassHigh,
                                            elevation = 0.dp,
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Column(modifier = Modifier.fillMaxWidth()) {
                                                state.data.forEachIndexed { idx, notif ->
                                                    val peerDir = notif.peerId.takeIf { it.isNotBlank() }?.let { directoryMap[it] }
                                                    val notifType = AppNotificationType.fromRaw(notif.type)
                                                    val badgeIcon = when (notifType) {
                                                        AppNotificationType.CALL -> Icons.Rounded.Call
                                                        AppNotificationType.STORY -> Icons.Rounded.AutoAwesome
                                                        else -> Icons.Rounded.ChatBubble
                                                    }
                                                    val tint = when (notifType) {
                                                        AppNotificationType.CALL -> glass.missedCallRed
                                                        AppNotificationType.STORY -> MaterialTheme.colorScheme.secondary
                                                        else -> MaterialTheme.colorScheme.primary
                                                    }

                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .background(
                                                                if (notif.read) Color.Transparent
                                                                else MaterialTheme.colorScheme.primary.copy(alpha = 0.05f)
                                                            )
                                                            .clickable {
                                                                viewModel.markNotificationRead(notif)
                                                                when {
                                                                    notif.chatId.isNotBlank() -> onOpenChat(notif.chatId, notif.messageId)
                                                                    notif.peerId.isNotBlank() -> onOpenContact(notif.peerId)
                                                                }
                                                            }
                                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                    ) {
                                                        if (peerDir != null) {
                                                            WesalAvatar(
                                                                name = peerDir.displayName,
                                                                colorIndex = peerDir.avatarColorIndex.toInt(),
                                                                size = 44.dp,
                                                                online = peerDir.online && peerDir.showOnlineStatus,
                                                                photoBase64 = peerDir.visiblePhotoBase64(),
                                                                modifier = Modifier
                                                                    .clip(CircleShape)
                                                                    .clickable {
                                                                        viewModel.markNotificationRead(notif)
                                                                        onOpenContact(peerDir.uid)
                                                                    },
                                                            )
                                                        } else {
                                                            Surface(
                                                                shape = CircleShape,
                                                                color = tint.copy(alpha = 0.12f),
                                                                modifier = Modifier.size(44.dp),
                                                            ) {
                                                                Box(contentAlignment = Alignment.Center) {
                                                                    Icon(
                                                                        imageVector = badgeIcon,
                                                                        contentDescription = null,
                                                                        tint = tint,
                                                                        modifier = Modifier.size(21.dp),
                                                                    )
                                                                }
                                                            }
                                                        }
                                                        Spacer(modifier = Modifier.width(12.dp))
                                                        Column(
                                                            modifier = Modifier.weight(1f),
                                                            verticalArrangement = Arrangement.spacedBy(3.dp),
                                                        ) {
                                                            Row(
                                                                modifier = Modifier.fillMaxWidth(),
                                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                                verticalAlignment = Alignment.CenterVertically,
                                                            ) {
                                                                Text(
                                                                    text = notif.title,
                                                                    style = MaterialTheme.typography.titleSmall,
                                                                    fontWeight = if (notif.read) FontWeight.SemiBold else FontWeight.Bold,
                                                                    maxLines = 1,
                                                                    overflow = TextOverflow.Ellipsis,
                                                                    modifier = Modifier.weight(1f),
                                                                )
                                                                if (!notif.read) {
                                                                    Box(
                                                                        modifier = Modifier
                                                                            .padding(horizontal = 6.dp)
                                                                            .size(8.dp)
                                                                            .clip(CircleShape)
                                                                            .background(MaterialTheme.colorScheme.primary),
                                                                    )
                                                                }
                                                                Text(
                                                                    text = formatChatListTime(notif.createdAt),
                                                                    style = MaterialTheme.typography.labelSmall,
                                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                                )
                                                            }
                                                            Text(
                                                                text = notif.body,
                                                                style = MaterialTheme.typography.bodySmall,
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                                maxLines = 2,
                                                                overflow = TextOverflow.Ellipsis,
                                                            )
                                                        }
                                                    }
                                                    if (idx < state.data.lastIndex) {
                                                        HorizontalDivider(
                                                            thickness = WesalDimens.DividerThickness,
                                                            color = glass.glassBorderSubtle.copy(alpha = 0.45f),
                                                            modifier = Modifier.padding(start = 70.dp, end = 14.dp),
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
    }
}
