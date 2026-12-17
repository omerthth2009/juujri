package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.model.Chat
import com.example.data.model.ChatType
import com.example.data.model.DirectoryUser
import com.example.data.model.UiState
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.TopBarOverflowAction
import com.example.ui.components.WesalAlertDialog
import com.example.ui.components.WesalAvatar
import com.example.ui.components.WesalListDivider
import com.example.ui.components.WesalPanel
import com.example.ui.components.WesalPrimaryButton
import com.example.ui.components.WesalSecondaryButton
import com.example.ui.components.WesalSectionHeader
import com.example.ui.components.WesalSectionTopBar
import com.example.ui.components.WesalTextField
import com.example.ui.components.formatChatListTime
import com.example.ui.theme.WesalDimens
import com.example.ui.theme.WesalThemeTokens
import com.example.ui.viewmodel.HomeViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommunitiesTabScreen(
    viewModel: HomeViewModel,
    onOpenChat: (String) -> Unit,
    topPadding: Dp = 0.dp,
    bottomPadding: Dp,
    createCommunityTrigger: Int = 0,
    joinInviteTrigger: Int = 0,
    toggleSearchTrigger: Int = 0,
    modifier: Modifier = Modifier,
) {
    val tokens = WesalThemeTokens.colors
    val allChats by viewModel.allChats.collectAsStateWithLifecycle()
    val publicChannelsState by viewModel.publicChannels.collectAsStateWithLifecycle()
    val directoryState by viewModel.directoryUsers.collectAsStateWithLifecycle()

    var showSearch by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var showCreateGroupSheet by remember { mutableStateOf(false) }
    var showChannelsExplorer by remember { mutableStateOf(false) }
    var showJoinInviteDialog by remember { mutableStateOf(false) }

    BackHandler(enabled = showSearch) {
        showSearch = false
        query = ""
    }

    LaunchedEffect(createCommunityTrigger) {
        if (createCommunityTrigger > 0) showCreateGroupSheet = true
    }
    LaunchedEffect(joinInviteTrigger) {
        if (joinInviteTrigger > 0) showJoinInviteDialog = true
    }
    LaunchedEffect(toggleSearchTrigger) {
        if (toggleSearchTrigger > 0) {
            showSearch = !showSearch
            if (!showSearch) query = ""
        }
    }

    val cleanQuery = query.trim()
    val myGroups = remember(allChats, cleanQuery) {
        allChats.filter {
            it.resolvedType() == ChatType.GROUP &&
                (cleanQuery.isEmpty() || it.displayTitle(viewModel.currentUserId).contains(cleanQuery, ignoreCase = true))
        }
    }
    val myChannels = remember(allChats, cleanQuery) {
        allChats.filter {
            it.resolvedType() == ChatType.CHANNEL &&
                (cleanQuery.isEmpty() || it.displayTitle(viewModel.currentUserId).contains(cleanQuery, ignoreCase = true))
        }
    }
    val myChannelIds = remember(myChannels) { myChannels.map { it.id }.toSet() }
    val discoverChannels = remember(publicChannelsState, myChannelIds, cleanQuery) {
        val list = (publicChannelsState as? UiState.Success)?.data ?: emptyList()
        list.filter {
            it.id !in myChannelIds &&
                (cleanQuery.isEmpty() || it.title.contains(cleanQuery, ignoreCase = true))
        }
    }

    Column(
        modifier = modifier.fillMaxSize(),
    ) {
        WesalSectionTopBar(
            title = stringResource(id = R.string.tab_communities),
            searchEnabled = true,
            isSearchExpanded = showSearch,
            onSearchExpandedChange = { showSearch = it },
            searchQuery = query,
            onSearchQueryChange = { query = it },
            searchPlaceholder = "ابحث في المجموعات والقنوات…",
            searchTestTag = "communities_search_input",
            overflowActions = listOf(
                TopBarOverflowAction("إنشاء مجموعة", Icons.Rounded.GroupAdd) { showCreateGroupSheet = true },
                TopBarOverflowAction("انضمام برمز دعوة", Icons.Rounded.QrCode2) { showJoinInviteDialog = true },
                TopBarOverflowAction("استكشاف القنوات", Icons.Rounded.Explore) { showChannelsExplorer = true },
            ),
        )

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.TopCenter,
        ) {
            val communitiesListState = rememberLazyListState()
            LazyColumn(
                state = communitiesListState,
                modifier = Modifier
                    .fillMaxHeight()
                    .widthIn(max = WesalDimens.MaxWideContentWidth)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(
                    start = WesalDimens.ScreenHorizontal,
                    end = WesalDimens.ScreenHorizontal,
                    top = 12.dp,
                    bottom = bottomPadding + 92.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    WesalPanel(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                CommunityQuickButton(
                                    icon = Icons.Rounded.GroupAdd,
                                    label = "مجموعة جديدة",
                                    onClick = { showCreateGroupSheet = true },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("community_new_group_button"),
                                )
                                CommunityQuickButton(
                                    icon = Icons.Rounded.Explore,
                                    label = "استكشاف القنوات",
                                    onClick = { showChannelsExplorer = true },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("community_explore_channels_button"),
                                )
                            }
                            WesalSecondaryButton(
                                text = "الانضمام برمز دعوة",
                                icon = Icons.Rounded.Link,
                                onClick = { showJoinInviteDialog = true },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }

                item {
                    WesalSectionHeader(title = "مجموعاتي (${myGroups.size})")
                }
                if (myGroups.isEmpty()) {
                    item {
                        WesalPanel(
                            onClick = { showCreateGroupSheet = true },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = WesalDimens.TouchMin)
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = tokens.accentSoft,
                                    modifier = Modifier.size(44.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Rounded.Group,
                                            contentDescription = null,
                                            tint = tokens.accentInk,
                                            modifier = Modifier.size(22.dp),
                                        )
                                    }
                                }
                                Column {
                                    Text(
                                        text = "لا توجد مجموعات بعد",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = tokens.inkPrimary,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        text = "انقر لإنشاء مجموعة مع أصدقائك أو فريقك",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = tokens.inkSecondary,
                                    )
                                }
                            }
                        }
                    }
                } else {
                    item(key = "my_groups_grouped") {
                        WesalPanel(modifier = Modifier.fillMaxWidth()) {
                            myGroups.forEachIndexed { idx, group ->
                                CommunityChatRow(
                                    chat = group,
                                    currentUserId = viewModel.currentUserId,
                                    isChannel = false,
                                    onClick = { onOpenChat(group.id) },
                                )
                                if (idx < myGroups.lastIndex) {
                                    WesalListDivider(startIndent = 74.dp, endIndent = 14.dp)
                                }
                            }
                        }
                    }
                }

                item {
                    WesalSectionHeader(title = "قنواتي (${myChannels.size})")
                }
                if (myChannels.isEmpty()) {
                    item {
                        WesalPanel(
                            onClick = { showChannelsExplorer = true },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = WesalDimens.TouchMin)
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = tokens.accentSoft,
                                    modifier = Modifier.size(44.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Rounded.Campaign,
                                            contentDescription = null,
                                            tint = tokens.accentInk,
                                            modifier = Modifier.size(22.dp),
                                        )
                                    }
                                }
                                Column {
                                    Text(
                                        text = "لم تشترك في قنوات بعد",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = tokens.inkPrimary,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        text = "استكشف القنوات العامة أو أنشئ قناتك الإخبارية",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = tokens.inkSecondary,
                                    )
                                }
                            }
                        }
                    }
                } else {
                    item(key = "my_channels_grouped") {
                        WesalPanel(modifier = Modifier.fillMaxWidth()) {
                            myChannels.forEachIndexed { idx, ch ->
                                CommunityChatRow(
                                    chat = ch,
                                    currentUserId = viewModel.currentUserId,
                                    isChannel = true,
                                    onClick = { onOpenChat(ch.id) },
                                )
                                if (idx < myChannels.lastIndex) {
                                    WesalListDivider(startIndent = 74.dp, endIndent = 14.dp)
                                }
                            }
                        }
                    }
                }

                if (discoverChannels.isNotEmpty()) {
                    item {
                        WesalSectionHeader(title = "قنوات مقترحة للانضمام")
                    }
                    item(key = "discover_channels_grouped") {
                        WesalPanel(modifier = Modifier.fillMaxWidth()) {
                            discoverChannels.forEachIndexed { idx, channel ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = WesalDimens.TouchMin)
                                        .clickable { viewModel.subscribeToChannel(channel, onOpenChat) }
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = tokens.accentSoft,
                                        modifier = Modifier.size(46.dp),
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Rounded.Campaign,
                                                contentDescription = null,
                                                tint = tokens.accentInk,
                                                modifier = Modifier.size(22.dp),
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = channel.title,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = tokens.inkPrimary,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        Text(
                                            text = "${channel.effectiveMemberCount()} مشترك" + (channel.description?.takeIf { it.isNotBlank() }?.let { " • $it" } ?: ""),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = tokens.inkSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    TextButton(
                                        onClick = { viewModel.subscribeToChannel(channel, onOpenChat) },
                                        modifier = Modifier.defaultMinSize(minHeight = WesalDimens.TouchMin),
                                    ) {
                                        Text(
                                            text = "انضمام",
                                            color = tokens.accentInk,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                }
                                if (idx < discoverChannels.lastIndex) {
                                    WesalListDivider(startIndent = 72.dp, endIndent = 14.dp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateGroupSheet) {
        ModalBottomSheet(
            onDismissRequest = { showCreateGroupSheet = false },
            containerColor = tokens.surfaceElevated,
        ) {
            var groupTitle by remember { mutableStateOf("") }
            val selectedPeers = remember { mutableStateListOf<DirectoryUser>() }
            val contacts = (directoryState as? UiState.Success)?.data ?: emptyList()

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = WesalDimens.SheetPadding, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "إنشاء مجموعة جديدة",
                    style = MaterialTheme.typography.titleLarge,
                    color = tokens.inkPrimary,
                    fontWeight = FontWeight.SemiBold,
                )
                WesalTextField(
                    value = groupTitle,
                    onValueChange = { groupTitle = it.take(60) },
                    label = "اسم المجموعة",
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (contacts.isEmpty()) {
                    EmptyStatePanel(
                        icon = Icons.Rounded.Group,
                        title = "لا توجد جهات اتصال بعد",
                        subtitle = "أضف جهات اتصال عبر @username أولاً لتتمكن من إضافتهم إلى مجموعتك.",
                    )
                } else {
                    LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 280.dp)) {
                        items(contacts, key = { it.uid }) { peer ->
                            val checked = selectedPeers.any { it.uid == peer.uid }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(WesalDimens.RadiusMd))
                                    .clickable {
                                        if (checked) selectedPeers.removeAll { it.uid == peer.uid }
                                        else selectedPeers.add(peer)
                                    }
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                WesalAvatar(
                                    name = peer.displayName,
                                    colorIndex = peer.avatarColorIndex.toInt(),
                                    size = 42.dp,
                                    photoBase64 = peer.visiblePhotoBase64(),
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = peer.displayName,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = tokens.inkPrimary,
                                    modifier = Modifier.weight(1f),
                                )
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { add ->
                                        if (add && !checked) selectedPeers.add(peer)
                                        else if (!add) selectedPeers.removeAll { it.uid == peer.uid }
                                    },
                                )
                            }
                            WesalListDivider(startIndent = 0.dp, endIndent = 0.dp)
                        }
                    }
                    WesalPrimaryButton(
                        text = "إنشاء المجموعة (${selectedPeers.size} أعضاء)",
                        icon = Icons.Rounded.CheckCircle,
                        enabled = groupTitle.isNotBlank() && selectedPeers.isNotEmpty(),
                        onClick = {
                            showCreateGroupSheet = false
                            viewModel.createGroupChat(
                                title = groupTitle,
                                peers = selectedPeers.toList(),
                                onChatReady = onOpenChat,
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Spacer(modifier = Modifier.height(14.dp))
            }
        }
    }

    if (showJoinInviteDialog) {
        var inviteCode by remember { mutableStateOf("") }
        WesalAlertDialog(
            onDismissRequest = { showJoinInviteDialog = false },
            title = "الانضمام برمز الدعوة",
            confirmText = "انضمام",
            confirmEnabled = inviteCode.isNotBlank(),
            onConfirm = {
                val code = inviteCode.trim()
                showJoinInviteDialog = false
                viewModel.joinByInviteCode(code, onOpenChat)
            },
        ) {
            WesalTextField(
                value = inviteCode,
                onValueChange = { inviteCode = it.take(40) },
                label = "أدخل رمز الدعوة",
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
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
}

@Composable
private fun CommunityQuickButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = WesalThemeTokens.colors
    WesalPanel(
        shape = RoundedCornerShape(WesalDimens.RadiusMd),
        containerColor = tokens.surfaceInput,
        onClick = onClick,
        modifier = modifier.defaultMinSize(minHeight = WesalDimens.TouchMin),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tokens.accentInk,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = tokens.inkPrimary,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun CommunityChatRow(
    chat: Chat,
    currentUserId: String,
    isChannel: Boolean,
    onClick: () -> Unit,
) {
    val tokens = WesalThemeTokens.colors
    val title = chat.displayTitle(currentUserId)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = WesalDimens.TouchMin)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (isChannel) {
            Surface(
                shape = CircleShape,
                color = tokens.accentSoft,
                modifier = Modifier.size(WesalDimens.AvatarRow),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Campaign,
                        contentDescription = null,
                        tint = tokens.accentInk,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        } else {
            WesalAvatar(name = title, size = WesalDimens.AvatarRow, isGroup = true)
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = tokens.inkPrimary,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = formatChatListTime(chat.lastMessageAt ?: chat.createdAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.inkMuted,
                )
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = chat.lastMessageText.ifBlank {
                    if (isChannel) "${chat.effectiveMemberCount()} مشترك" else "${chat.participantIds.size} أعضاء"
                },
                style = MaterialTheme.typography.bodySmall,
                color = tokens.inkSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
