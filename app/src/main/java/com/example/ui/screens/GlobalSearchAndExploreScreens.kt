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
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Work
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.AvatarFramePreset
import com.example.data.model.Chat
import com.example.data.model.ChatType
import com.example.data.model.CustomFolder
import com.example.data.model.DirectoryUser
import com.example.data.model.ProfileBadgePreset
import com.example.data.model.UiState
import com.example.data.model.UsernameLookupState
import com.example.ui.components.AuroraGlassBackground
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.FrostedGlassSurface
import com.example.ui.components.GlassGradientButton
import com.example.ui.components.WesalAvatar
import com.example.ui.components.WesalHeaderContainer
import com.example.ui.components.WesalProfileBadgeIcon
import com.example.ui.components.WesalSearchField
import com.example.ui.components.formatChatListTime
import com.example.ui.theme.LocalWesalColors
import com.example.ui.theme.WesalDimens
import com.example.ui.viewmodel.GlobalSearchViewModel
import com.example.ui.viewmodel.SearchCategoryFilter
import com.example.ui.viewmodel.SearchTimeFilter
import java.util.UUID

@Composable
fun GlobalSearchScreen(
    viewModel: GlobalSearchViewModel,
    directoryMap: Map<String, DirectoryUser> = emptyMap(),
    savedContactIds: Set<String> = emptySet(),
    onBack: () -> Unit,
    onOpenChat: (chatId: String, focusMessageId: String) -> Unit,
    onOpenContactInfo: (String) -> Unit = {},
    onStartDirectChat: (DirectoryUser) -> Unit,
    onToggleSaveContact: ((DirectoryUser) -> Unit)? = null,
    onSubscribeChannel: (Chat) -> Unit,
) {
    val glass = LocalWesalColors.current
    val query by viewModel.query.collectAsStateWithLifecycle()
    val category by viewModel.category.collectAsStateWithLifecycle()
    val timeFilter by viewModel.timeFilter.collectAsStateWithLifecycle()
    val results by viewModel.results.collectAsStateWithLifecycle()
    val usernameLookupState by viewModel.usernameLookupState.collectAsStateWithLifecycle()

    BackHandler(onBack = onBack)

    AuroraGlassBackground {
        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onBackground,
            topBar = {
                WesalHeaderContainer {
                    Column(modifier = Modifier.padding(bottom = 10.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 58.dp)
                                .padding(start = 6.dp, end = 14.dp, top = 6.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "رجوع", tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(23.dp))
                            }
                            WesalSearchField(
                                query = query,
                                onQueryChange = viewModel::updateQuery,
                                placeholder = "ابحث عن رسائل، قنوات، أو @معرّف…",
                                testTag = "global_search_input",
                                modifier = Modifier.weight(1f),
                            )
                        }

                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 14.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(SearchCategoryFilter.entries, key = { it.name }) { cat ->
                                val selected = category == cat
                                FilterChip(
                                    selected = selected,
                                    onClick = { viewModel.selectCategory(cat) },
                                    label = {
                                        Text(
                                            text = cat.labelAr,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        )
                                    },
                                    shape = RoundedCornerShape(WesalDimens.RadiusSm),
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    ),
                                )
                            }
                        }

                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 14.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(SearchTimeFilter.entries, key = { it.name }) { tf ->
                                val selected = timeFilter == tf
                                FilterChip(
                                    selected = selected,
                                    onClick = { viewModel.selectTimeFilter(tf) },
                                    label = {
                                        Text(
                                            text = tf.labelAr,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        )
                                    },
                                    shape = RoundedCornerShape(WesalDimens.RadiusSm),
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                        selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                    ),
                                )
                            }
                        }

                        if (results.isSearchingMessages) {
                            Spacer(modifier = Modifier.height(6.dp))
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            },
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = innerPadding.calculateTopPadding())
                    .navigationBarsPadding(),
                contentAlignment = Alignment.TopCenter,
            ) {
            LazyColumn(
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val showChats = category == SearchCategoryFilter.ALL || category == SearchCategoryFilter.CHATS
                val showChannels = category == SearchCategoryFilter.ALL || category == SearchCategoryFilter.CHANNELS
                val showContacts = category == SearchCategoryFilter.ALL || category == SearchCategoryFilter.CONTACTS
                val showMessages = category in setOf(
                    SearchCategoryFilter.ALL,
                    SearchCategoryFilter.MESSAGES,
                    SearchCategoryFilter.MEDIA,
                    SearchCategoryFilter.VOICE,
                    SearchCategoryFilter.FILES,
                    SearchCategoryFilter.POLL,
                    SearchCategoryFilter.IMPORTANT,
                    SearchCategoryFilter.LINKS,
                )

                val showExactUsernameLookup = showContacts && usernameLookupState !is UsernameLookupState.Idle
                if (showExactUsernameLookup) {
                    item(key = "gs_exact_username_header") {
                        SectionLabel("البحث المباشر عبر @username")
                    }
                    item(key = "gs_exact_username_panel") {
                        UsernameLookupResultPanel(
                            state = usernameLookupState,
                            currentUserId = viewModel.currentUserId,
                            savedIds = savedContactIds,
                            onOpenProfile = { peer -> onOpenContactInfo(peer.uid) },
                            onStartChat = { peer -> onStartDirectChat(peer) },
                            onToggleSave = onToggleSaveContact,
                            onRetry = { viewModel.retryUsernameLookup() },
                        )
                    }
                }

                if (showChats && results.matchingChats.isNotEmpty()) {
                    item {
                        SectionLabel("الدردشات والمجموعات (${results.matchingChats.size})")
                    }
                    items(results.matchingChats, key = { "gs_chat_${it.id}" }) { chat ->
                        val peerId = chat.peerId(viewModel.currentUserId)
                        val peerDir = peerId?.let { directoryMap[it] }
                        val chatTitle = chat.displayTitle(viewModel.currentUserId, directoryMap)
                        FrostedGlassSurface(
                            shape = RoundedCornerShape(WesalDimens.RadiusLg),
                            containerColor = glass.glassHigh,
                            elevation = 0.dp,
                            onClick = { onOpenChat(chat.id, "") },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                WesalAvatar(
                                    name = chatTitle,
                                    size = 46.dp,
                                    isGroup = chat.resolvedType() != ChatType.DIRECT,
                                    isSavedMessages = peerId == null && chat.resolvedType() == ChatType.DIRECT,
                                    photoBase64 = if (chat.resolvedType() == ChatType.DIRECT) peerDir?.visiblePhotoBase64() else null,
                                    framePreset = if (chat.resolvedType() == ChatType.DIRECT) {
                                        peerDir?.resolvedAvatarFrame() ?: AvatarFramePreset.CLASSIC
                                    } else {
                                        AvatarFramePreset.CLASSIC
                                    },
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        Text(
                                            text = chatTitle,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false),
                                        )
                                        if (chat.resolvedType() == ChatType.DIRECT) {
                                            WesalProfileBadgeIcon(
                                                badge = peerDir?.resolvedProfileBadge() ?: ProfileBadgePreset.NONE,
                                                size = 16.dp,
                                            )
                                        }
                                    }
                                    val peerHandle = peerDir?.username?.takeIf { it.isNotBlank() }?.let { "@$it" }
                                    val subtitleText = listOfNotNull(
                                        peerHandle,
                                        chat.lastMessageText.takeIf { it.isNotBlank() },
                                    ).joinToString(" • ").ifBlank { "محادثة على وصال" }
                                    Text(
                                        text = subtitleText,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Text(
                                    text = formatChatListTime(chat.lastMessageAt),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                if (showChannels && results.matchingChannels.isNotEmpty()) {
                    item {
                        SectionLabel("القنوات العامة (${results.matchingChannels.size})")
                    }
                    items(results.matchingChannels, key = { "gs_chan_${it.id}" }) { channel ->
                        val isMember = viewModel.currentUserId in channel.participantIds
                        FrostedGlassSurface(
                            shape = RoundedCornerShape(WesalDimens.RadiusLg),
                            containerColor = glass.glassHigh,
                            elevation = 0.dp,
                            onClick = {
                                if (isMember) onOpenChat(channel.id, "") else onSubscribeChannel(channel)
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    modifier = Modifier.size(44.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Rounded.Campaign,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.size(22.dp),
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(channel.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    Text(
                                        text = "@${channel.channelHandle ?: "channel"} • ${channel.effectiveMemberCount()} مشترك",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                Text(
                                    text = if (isMember) "فتح" else "اشتراك",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }

                if (showContacts && results.matchingContacts.isNotEmpty()) {
                    item {
                        SectionLabel("الأشخاص (${results.matchingContacts.size})")
                    }
                    items(results.matchingContacts, key = { "gs_user_${it.uid}" }) { person ->
                        FrostedGlassSurface(
                            shape = RoundedCornerShape(WesalDimens.RadiusLg),
                            containerColor = glass.glassMedium,
                            elevation = 0.dp,
                            onClick = { onStartDirectChat(person) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                WesalAvatar(
                                    name = person.displayName,
                                    colorIndex = person.avatarColorIndex.toInt(),
                                    size = 44.dp,
                                    online = person.online && person.showOnlineStatus,
                                    photoBase64 = person.visiblePhotoBase64(),
                                    framePreset = person.resolvedAvatarFrame(),
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .clickable { onOpenContactInfo(person.uid) },
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        Text(
                                            text = person.displayName,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false),
                                        )
                                        WesalProfileBadgeIcon(
                                            badge = person.resolvedProfileBadge(),
                                            size = 16.dp,
                                        )
                                    }
                                    val sub = if (!person.username.isNullOrBlank()) "@${person.username} • ${person.about}" else person.about
                                    Text(
                                        text = sub.ifBlank { "مستخدم على وصال" },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }

                if (showMessages && results.matchingMessages.isNotEmpty()) {
                    item {
                        SectionLabel("الرسائل المطابقة (${results.matchingMessages.size})")
                    }
                    items(results.matchingMessages, key = { (c, m) -> "gs_msg_${c.id}_${m.id}" }) { (chat, msg) ->
                        FrostedGlassSurface(
                            shape = RoundedCornerShape(WesalDimens.RadiusLg),
                            containerColor = glass.glassHigh,
                            elevation = 0.dp,
                            onClick = { onOpenChat(chat.id, msg.id) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = chat.displayTitle(viewModel.currentUserId, directoryMap),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        text = formatChatListTime(msg.createdAt),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Text(
                                    text = "${msg.senderName}: ${msg.text.ifBlank { msg.fileName ?: msg.pollQuestion ?: "مرفق" }}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }

                val isAllEmpty = results.matchingChats.isEmpty() &&
                    results.matchingChannels.isEmpty() &&
                    results.matchingContacts.isEmpty() &&
                    results.matchingMessages.isEmpty() &&
                    !showExactUsernameLookup
                if (isAllEmpty && !results.isSearchingMessages) {
                    item {
                        EmptyStatePanel(
                            icon = Icons.Rounded.Search,
                            title = if (query.isBlank()) "ابدأ بالبحث الشامل" else "لا توجد نتائج مطابقة",
                            subtitle = if (query.isBlank()) "اكتب اسم محادثة، @معرّف قناة، اسم مستخدم، أو أي كلمة داخل الرسائل" else "جرّب تغيير عبارة البحث أو إزالة الفلاتر الزمنية",
                        )
                    }
                }
            }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChannelsExplorerSheet(
    publicChannelsState: UiState<List<Chat>>,
    currentUserId: String,
    onDismiss: () -> Unit,
    onOpenChannel: (String) -> Unit,
    onSubscribeChannel: (Chat) -> Unit,
    onJoinByInviteCode: (String) -> Unit,
    onCreateChannel: (title: String, description: String, handle: String, publicChannel: Boolean) -> Unit,
) {
    val glass = LocalWesalColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var createMode by remember { mutableStateOf(false) }
    var inviteCode by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var handle by remember { mutableStateOf("") }
    var isPublic by remember { mutableStateOf(true) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = glass.glassHigh,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = WesalDimens.MaxContentWidth)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Campaign,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp),
                    )
                    Text(
                        text = if (createMode) "إنشاء قناة جديدة" else "استكشاف القنوات والانضمام",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                }
                TextButton(onClick = { createMode = !createMode }) {
                    Text(if (createMode) "استعراض القنوات" else "قناة جديدة")
                }
            }

            if (createMode) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it.take(80) },
                    label = { Text("اسم القناة") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = handle,
                    onValueChange = { handle = it.take(36) },
                    label = { Text("معرّف القناة (بالإنجليزية مثلاً tech_news)") },
                    prefix = { Text("@") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it.take(240) },
                    label = { Text("وصف القناة") },
                    maxLines = 3,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                FrostedGlassSurface(
                    shape = RoundedCornerShape(WesalDimens.RadiusLg),
                    containerColor = glass.glassMedium,
                    elevation = 0.dp,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.Public, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Column {
                                Text("قناة عامة قابلة للاكتشاف", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text("تظهر لجميع المستخدمين في دليل القنوات", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Switch(checked = isPublic, onCheckedChange = { isPublic = it })
                    }
                }
                GlassGradientButton(
                    text = "إنشاء القناة الآن",
                    icon = Icons.Rounded.Campaign,
                    enabled = title.isNotBlank(),
                    onClick = {
                        onCreateChannel(title, description, handle, isPublic)
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                // Invite code join box
                FrostedGlassSurface(
                    shape = RoundedCornerShape(WesalDimens.RadiusLg),
                    containerColor = glass.glassMedium,
                    elevation = 0.dp,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text("الانضمام عبر رمز دعوة مجموعة أو قناة", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedTextField(
                                value = inviteCode,
                                onValueChange = { inviteCode = it.take(40) },
                                placeholder = { Text("أدخل الرمز مثل CHN_...") },
                                leadingIcon = { Icon(Icons.Rounded.Key, contentDescription = null) },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f),
                            )
                            GlassGradientButton(
                                text = "انضمام",
                                enabled = inviteCode.isNotBlank(),
                                onClick = {
                                    onJoinByInviteCode(inviteCode.trim())
                                    onDismiss()
                                },
                            )
                        }
                    }
                }

                Text("القنوات العامة المميزة", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)

                when (publicChannelsState) {
                    is UiState.Loading -> LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    is UiState.Error -> Text(publicChannelsState.message, color = MaterialTheme.colorScheme.error)
                    is UiState.Success -> {
                        if (publicChannelsState.data.isEmpty()) {
                            EmptyStatePanel(
                                icon = Icons.Rounded.Campaign,
                                title = "لا توجد قنوات عامة بعد",
                                subtitle = "كن أول من ينشئ قناة عامة لمشاركة الأخبار والمحتوى على وصال!",
                                actionLabel = "إنشاء قناة جديدة",
                                actionIcon = Icons.Rounded.Add,
                                onActionClick = { createMode = true },
                            )
                        } else {
                            publicChannelsState.data.forEach { channel ->
                                val isSubscribed = currentUserId in channel.participantIds
                                FrostedGlassSurface(
                                    shape = RoundedCornerShape(WesalDimens.RadiusLg),
                                    containerColor = glass.glassMedium,
                                    elevation = 0.dp,
                                    onClick = {
                                        if (isSubscribed) onOpenChannel(channel.id) else onSubscribeChannel(channel)
                                        onDismiss()
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Surface(
                                            shape = CircleShape,
                                            color = MaterialTheme.colorScheme.primaryContainer,
                                            modifier = Modifier.size(44.dp),
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Campaign,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    modifier = Modifier.size(22.dp),
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(channel.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                            Text(
                                                text = "@${channel.channelHandle ?: "wesal"} • ${channel.effectiveMemberCount()} مشترك",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary,
                                            )
                                            if (!channel.description.isNullOrBlank()) {
                                                Text(
                                                    text = channel.description,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(WesalDimens.RadiusMd))
                                                .background(
                                                    if (isSubscribed) MaterialTheme.colorScheme.secondary.copy(alpha = 0.16f)
                                                    else MaterialTheme.colorScheme.primary
                                                )
                                                .padding(horizontal = 12.dp, vertical = 6.dp),
                                        ) {
                                            Text(
                                                text = if (isSubscribed) "مشترك" else "اشتراك",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = if (isSubscribed) MaterialTheme.colorScheme.primary else Color.White,
                                                fontWeight = FontWeight.Bold,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

fun folderIconForKey(iconKey: String): androidx.compose.ui.graphics.vector.ImageVector = when (iconKey) {
    "WORK" -> Icons.Rounded.Work
    "FAMILY" -> Icons.Rounded.Favorite
    "STUDY" -> Icons.Rounded.School
    "STAR" -> Icons.Rounded.Star
    "GROUP" -> Icons.Rounded.Group
    "CAMPAIGN" -> Icons.Rounded.Campaign
    else -> Icons.Rounded.Folder
}

private val FolderIconChoices = listOf(
    "FOLDER" to "مجلد",
    "WORK" to "العمل",
    "FAMILY" to "العائلة",
    "STUDY" to "الدراسة",
    "STAR" to "مهم",
    "GROUP" to "مجموعات",
    "CAMPAIGN" to "قنوات",
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomFoldersManagerSheet(
    folders: List<CustomFolder>,
    allChats: List<Chat>,
    currentUserId: String,
    onSaveFolders: (List<CustomFolder>) -> Unit,
    onDismiss: () -> Unit,
) {
    val glass = LocalWesalColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val workingFolders = remember(folders) { mutableStateListOf<CustomFolder>().apply { addAll(folders) } }
    var creatingNew by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }
    var newFolderIconKey by remember { mutableStateOf("FOLDER") }
    val selectedChatIds = remember { mutableStateListOf<String>() }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = glass.glassHigh,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = WesalDimens.MaxContentWidth)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Folder,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp),
                    )
                    Text("مجلدات الدردشة المخصصة", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }
                TextButton(onClick = { creatingNew = !creatingNew }) {
                    Text(if (creatingNew) "عرض المجلدات" else "+ مجلد جديد")
                }
            }

            if (creatingNew) {
                OutlinedTextField(
                    value = newFolderName,
                    onValueChange = { newFolderName = it.take(30) },
                    label = { Text("اسم المجلد (مثلاً: العمل، العائلة)") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("أيقونة المجلد", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(FolderIconChoices, key = { it.first }) { (key, label) ->
                        val selected = newFolderIconKey == key
                        FrostedGlassSurface(
                            shape = RoundedCornerShape(WesalDimens.RadiusMd),
                            containerColor = if (selected) MaterialTheme.colorScheme.primary else glass.surfaceTierInner,
                            elevation = 0.dp,
                            onClick = { newFolderIconKey = key },
                            modifier = Modifier.defaultMinSize(minHeight = WesalDimens.TouchMin),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Icon(
                                    imageVector = folderIconForKey(key),
                                    contentDescription = label,
                                    tint = if (selected) Color.White else MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
                Text("اختر المحادثات المضمنة (${selectedChatIds.size})", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                allChats.forEach { chat ->
                    val checked = chat.id in selectedChatIds
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                if (checked) selectedChatIds.remove(chat.id) else selectedChatIds.add(chat.id)
                            }
                            .padding(vertical = 8.dp, horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = { if (it) selectedChatIds.add(chat.id) else selectedChatIds.remove(chat.id) },
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(chat.displayTitle(currentUserId), style = MaterialTheme.typography.titleSmall)
                    }
                    HorizontalDivider(color = glass.glassBorderSubtle.copy(alpha = 0.2f))
                }
                GlassGradientButton(
                    text = "إضافة المجلد",
                    icon = Icons.Rounded.Check,
                    enabled = newFolderName.isNotBlank(),
                    onClick = {
                        workingFolders.add(
                            CustomFolder(
                                id = "fld_${UUID.randomUUID().toString().take(8)}",
                                name = newFolderName.trim(),
                                iconKey = newFolderIconKey,
                                chatIds = selectedChatIds.toList(),
                            )
                        )
                        newFolderName = ""
                        newFolderIconKey = "FOLDER"
                        selectedChatIds.clear()
                        creatingNew = false
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                if (workingFolders.isEmpty()) {
                    EmptyStatePanel(
                        icon = Icons.Rounded.Folder,
                        title = "لا توجد مجلدات مخصصة",
                        subtitle = "أنشئ مجلدات مثل العمل أو الدراسة لتنظيم محادثاتك كما في تيليجرام",
                        actionLabel = "إنشاء أول مجلد",
                        actionIcon = Icons.Rounded.Add,
                        onActionClick = { creatingNew = true },
                    )
                } else {
                    workingFolders.forEachIndexed { idx, folder ->
                        FrostedGlassSurface(
                            shape = RoundedCornerShape(WesalDimens.RadiusLg),
                            containerColor = glass.glassMedium,
                            elevation = 0.dp,
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    modifier = Modifier.size(40.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = folderIconForKey(folder.iconKey),
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(folder.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    Text("${folder.chatIds.size} محادثات", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                IconButton(
                                    onClick = { workingFolders.removeAt(idx) },
                                    modifier = Modifier.size(WesalDimens.TouchMin),
                                ) {
                                    Icon(Icons.Rounded.Delete, contentDescription = "حذف المجلد", tint = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }

                GlassGradientButton(
                    text = "حفظ المجلدات",
                    icon = Icons.Rounded.Check,
                    onClick = {
                        onSaveFolders(workingFolders.toList())
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
        }
    }
}
