/**
 * Group and channel management screen displaying member roles, permissions, invite codes,
 * shared content, activities, and admin moderation actions.
 */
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.PersonRemove
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Report
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.media.VoiceNoteManager
import com.example.data.model.AvatarFramePreset
import com.example.data.model.ChatType
import com.example.data.model.Message
import com.example.data.model.UiState
import com.example.ui.components.AuroraGlassBackground
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.FrostedGlassSurface
import com.example.ui.components.FullscreenVideoPlayerDialog
import com.example.ui.components.GroupActivitiesBottomSheet
import com.example.ui.components.TopBarOverflowAction
import com.example.ui.components.WesalActionIconButton
import com.example.ui.components.WesalAvatar
import com.example.ui.components.WesalProfileBadgeIcon
import com.example.ui.components.WesalSubScreenTopBar
import com.example.ui.components.ZoomableFullscreenImageDialog
import com.example.ui.theme.LocalWesalColors
import com.example.ui.theme.WesalDimens
import com.example.ui.viewmodel.ChatRoomViewModel
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupInfoScreen(
    viewModel: ChatRoomViewModel,
    onBack: () -> Unit,
    onOpenChat: (String) -> Unit,
    onOpenContactInfo: (String) -> Unit = {},
    sharedVoiceManager: VoiceNoteManager? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val chatState by viewModel.chatState.collectAsStateWithLifecycle()
    val messagesState by viewModel.messagesState.collectAsStateWithLifecycle()
    val groupActivitiesState by viewModel.groupActivitiesState.collectAsStateWithLifecycle()
    val directoryUsers by viewModel.directoryUsers.collectAsStateWithLifecycle()
    val profile by viewModel.currentUserProfile.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val glass = LocalWesalColors.current

    val ownsVoiceManager = sharedVoiceManager == null
    val voiceManager = remember(context, sharedVoiceManager) {
        sharedVoiceManager ?: VoiceNoteManager(context.applicationContext)
    }
    val playbackState by voiceManager.playbackState.collectAsStateWithLifecycle()
    DisposableEffect(ownsVoiceManager) {
        onDispose {
            if (ownsVoiceManager) voiceManager.release()
        }
    }

    val chat = (chatState as? UiState.Success)?.data
    val messages = (messagesState as? UiState.Success)?.data ?: emptyList()
    val isChannel = chat?.resolvedType() == ChatType.CHANNEL
    val isAdmin = chat != null && viewModel.currentUserId in chat.adminIds
    val isMuted = viewModel.chatId in (profile?.mutedChatIds ?: emptyList())

    var showEditGroupDialog by remember { mutableStateOf(false) }
    var showAddMemberSheet by remember { mutableStateOf(false) }
    var showGroupActivitiesSheet by remember { mutableStateOf(false) }
    var showLeaveConfirm by remember { mutableStateOf(false) }
    var showReportDialog by remember { mutableStateOf(false) }
    var selectedGalleryTab by remember { mutableIntStateOf(0) }
    var fullscreenImageMessage by remember { mutableStateOf<Message?>(null) }
    var fullscreenVideoMessage by remember { mutableStateOf<Message?>(null) }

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
                    title = if (isChannel) "معلومات القناة" else "معلومات المجموعة",
                    onBack = onBack,
                    actions = {
                        if (isAdmin) {
                            WesalActionIconButton(
                                icon = Icons.Rounded.Edit,
                                contentDescription = if (isChannel) "تعديل القناة" else "تعديل المجموعة",
                                tint = MaterialTheme.colorScheme.primary,
                                onClick = { showEditGroupDialog = true },
                            )
                        }
                    },
                    overflowActions = listOf(
                        TopBarOverflowAction(
                            label = if (isMuted) "تفعيل الإشعارات" else "كتم الإشعارات",
                            icon = if (isMuted) Icons.Rounded.NotificationsActive else Icons.AutoMirrored.Rounded.VolumeOff,
                        ) { viewModel.toggleMuteCurrentChat() },
                        TopBarOverflowAction(
                            label = "الإبلاغ",
                            icon = Icons.Rounded.Report,
                            isDestructive = true,
                        ) { showReportDialog = true },
                    ),
                )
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
                        .widthIn(max = WesalDimens.MaxContentWidth)
                        .fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (chat != null) {
                        item {
                            FrostedGlassSurface(
                                shape = RoundedCornerShape(WesalDimens.RadiusLg),
                                containerColor = glass.glassHigh,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 18.dp, vertical = 16.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    if (isChannel) {
                                        Box(
                                            modifier = Modifier
                                                .size(WesalDimens.AvatarProfile)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.primaryContainer),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Campaign,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.size(34.dp),
                                            )
                                        }
                                    } else {
                                        WesalAvatar(name = chat.title, size = WesalDimens.AvatarProfile, isGroup = true)
                                    }
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Text(
                                        text = chat.title,
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                        textAlign = TextAlign.Center,
                                    )
                                    if (isChannel && !chat.channelHandle.isNullOrBlank()) {
                                        Text(
                                            text = "@${chat.channelHandle}",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.secondary,
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = if (isChannel) "${chat.effectiveMemberCount()} مشترك" else "${chat.participantIds.size} أعضاء",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    if (!chat.description.isNullOrBlank()) {
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Text(
                                            text = chat.description,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            textAlign = TextAlign.Center,
                                        )
                                    }
                                }
                            }
                        }

                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                ProfileQuickActionCard(
                                    icon = Icons.AutoMirrored.Rounded.VolumeOff,
                                    label = if (isMuted) "صامت" else "كتم",
                                    active = isMuted,
                                    onClick = { viewModel.toggleMuteCurrentChat() },
                                    modifier = Modifier.weight(1f),
                                )
                                val canAdd = isAdmin || (chat.memberPermissions["addMembers"] ?: false)
                                if (!isChannel && canAdd) {
                                    ProfileQuickActionCard(
                                        icon = Icons.Rounded.PersonAdd,
                                        label = "إضافة عضو",
                                        onClick = { showAddMemberSheet = true },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                if (!chat.pinnedMessagePreview.isNullOrBlank()) {
                                    ProfileQuickActionCard(
                                        icon = Icons.Rounded.PushPin,
                                        label = "المثبتة",
                                        active = true,
                                        onClick = onBack,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                ProfileQuickActionCard(
                                    icon = Icons.Rounded.Flag,
                                    label = "إبلاغ",
                                    onClick = { showReportDialog = true },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }

                        if (!isChannel) {
                            val activeActivityCount = (groupActivitiesState as? UiState.Success)?.data?.size ?: 0
                            item {
                                FrostedGlassSurface(
                                    shape = RoundedCornerShape(WesalDimens.RadiusLg),
                                    containerColor = glass.glassHigh,
                                    elevation = 0.dp,
                                    onClick = { showGroupActivitiesSheet = true },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("group_info_activities_card"),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .defaultMinSize(minHeight = 56.dp)
                                            .padding(horizontal = 16.dp, vertical = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Event,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(22.dp),
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "أنشطة ومهام المجموعة",
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold,
                                            )
                                            Text(
                                                text = if (activeActivityCount > 0) {
                                                    "$activeActivityCount فعالية / مهمة / إعلان نشط"
                                                } else {
                                                    "تنظيم فعاليات وإعلانات ومهام مشتركة"
                                                },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                            contentDescription = "فتح",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }
                            }
                        }

                        val code = chat.inviteCode
                        if (!code.isNullOrBlank()) {
                            item {
                                FrostedGlassSurface(
                                    shape = RoundedCornerShape(WesalDimens.RadiusLg),
                                    containerColor = glass.glassHigh,
                                    elevation = 0.dp,
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Key,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(22.dp),
                                        )
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("رمز الدعوة للانضمام", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            Text(code, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                                        }
                                        IconButton(
                                            onClick = {
                                                clipboard.setText(AnnotatedString(code))
                                                scope.launch { snackbarHostState.showSnackbar("تم نسخ رمز الدعوة: $code") }
                                            },
                                        ) {
                                            Icon(Icons.Rounded.ContentCopy, contentDescription = "نسخ رمز الدعوة", tint = MaterialTheme.colorScheme.primary)
                                        }
                                        if (isAdmin) {
                                            IconButton(onClick = { viewModel.regenerateInviteCode() }) {
                                                Icon(Icons.Rounded.Refresh, contentDescription = "توليد رمز جديد", tint = MaterialTheme.colorScheme.secondary)
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (!isChannel && isAdmin) {
                            val sendMsgs = chat.memberPermissions["sendMessages"] ?: true
                            val createPolls = chat.memberPermissions["createPolls"] ?: true
                            val addMembers = chat.memberPermissions["addMembers"] ?: false
                            item {
                                FrostedGlassSurface(
                                    shape = RoundedCornerShape(WesalDimens.RadiusLg),
                                    containerColor = glass.glassHigh,
                                    elevation = 0.dp,
                                ) {
                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Security,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(22.dp),
                                            )
                                            Text("صلاحيات الأعضاء", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                        }
                                        PermissionToggleRow(
                                            title = "إرسال الرسائل",
                                            checked = sendMsgs,
                                            onCheckedChange = { viewModel.updateGroupPermissions(it, createPolls, addMembers) },
                                        )
                                        PermissionToggleRow(
                                            title = "إنشاء استطلاعات الرأي",
                                            checked = createPolls,
                                            onCheckedChange = { viewModel.updateGroupPermissions(sendMsgs, it, addMembers) },
                                        )
                                        PermissionToggleRow(
                                            title = "إضافة أعضاء جدد",
                                            checked = addMembers,
                                            onCheckedChange = { viewModel.updateGroupPermissions(sendMsgs, createPolls, it) },
                                        )
                                    }
                                }
                            }
                        }

                        item {
                            FrostedGlassSurface(
                                shape = RoundedCornerShape(WesalDimens.RadiusLg),
                                containerColor = glass.glassHigh,
                                elevation = 0.dp,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(modifier = Modifier.padding(18.dp)) {
                                    Text(
                                        text = if (isChannel) "المشرفون والمشتركون (${chat.participantIds.size})" else "الأعضاء (${chat.participantIds.size})",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    chat.participantIds.forEachIndexed { idx, memberId ->
                                        val dirMember = directoryUsers.firstOrNull { it.uid == memberId }
                                        val memberName = dirMember?.displayName?.takeIf { it.isNotBlank() }
                                            ?: chat.participantNames[memberId]
                                            ?: "مستخدم وصال"
                                        val memberIsAdmin = memberId in chat.adminIds
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(14.dp))
                                                .then(
                                                    if (memberId != viewModel.currentUserId) {
                                                        Modifier.clickable { onOpenContactInfo(memberId) }
                                                    } else {
                                                        Modifier
                                                    }
                                                )
                                                .padding(vertical = 8.dp, horizontal = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            WesalAvatar(
                                                name = memberName,
                                                colorIndex = dirMember?.avatarColorIndex?.toInt() ?: idx,
                                                size = 46.dp,
                                                online = dirMember?.online == true && dirMember.showOnlineStatus,
                                                photoBase64 = dirMember?.visiblePhotoBase64(),
                                                framePreset = dirMember?.resolvedAvatarFrame() ?: AvatarFramePreset.CLASSIC,
                                            )
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                                ) {
                                                    Text(
                                                        text = if (memberId == viewModel.currentUserId) "$memberName (أنت)" else memberName,
                                                        style = MaterialTheme.typography.titleSmall,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.weight(1f, fill = false),
                                                    )
                                                    if (dirMember != null) {
                                                        WesalProfileBadgeIcon(
                                                            badge = dirMember.resolvedProfileBadge(),
                                                            size = 16.dp,
                                                        )
                                                    }
                                                }
                                                val memberHandle = dirMember?.username?.takeIf { it.isNotBlank() }?.let { "@$it" }
                                                val roleText = if (memberIsAdmin) {
                                                    if (isChannel) "مشرف القناة" else "مشرف المجموعة"
                                                } else {
                                                    null
                                                }
                                                val subtitle = listOfNotNull(roleText, memberHandle).joinToString(" • ")
                                                if (subtitle.isNotBlank()) {
                                                    Text(
                                                        text = subtitle,
                                                        style = MaterialTheme.typography.labelMedium,
                                                        color = if (memberIsAdmin) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }
                                            }
                                            if (isAdmin && memberId != viewModel.currentUserId) {
                                                IconButton(
                                                    onClick = { viewModel.toggleMemberAdmin(memberId) },
                                                    modifier = Modifier.size(48.dp),
                                                ) {
                                                    Icon(
                                                        Icons.Rounded.AdminPanelSettings,
                                                        contentDescription = if (memberIsAdmin) "إزالة الإشراف" else "ترقية لمشرف",
                                                        tint = if (memberIsAdmin) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.size(21.dp),
                                                    )
                                                }
                                                IconButton(
                                                    onClick = { viewModel.removeGroupMember(memberId) },
                                                    modifier = Modifier.size(48.dp),
                                                ) {
                                                    Icon(
                                                        Icons.Rounded.PersonRemove,
                                                        contentDescription = "إزالة عضو",
                                                        tint = MaterialTheme.colorScheme.error,
                                                        modifier = Modifier.size(21.dp),
                                                    )
                                                }
                                            }
                                        }
                                        if (idx < chat.participantIds.lastIndex) {
                                            HorizontalDivider(color = glass.glassBorderSubtle.copy(alpha = 0.2f))
                                        }
                                    }
                                }
                            }
                        }

                        item {
                            SharedContentSection(
                                selectedTab = selectedGalleryTab,
                                onSelectTab = { selectedGalleryTab = it },
                                messages = messages,
                                mutualGroups = emptyList(),
                                currentUserId = viewModel.currentUserId,
                                playbackState = playbackState,
                                onToggleAudio = { msg ->
                                    val b64 = msg.mediaBase64.orEmpty()
                                    if (!msg.mediaUrl.isNullOrBlank() || !msg.storagePath.isNullOrBlank() || b64.isNotBlank()) {
                                        voiceManager.togglePlayback(
                                            messageId = msg.effectiveMessageId(),
                                            base64 = b64,
                                            scope = scope,
                                            chatId = msg.chatId.takeIf { it.isNotBlank() } ?: viewModel.chatId,
                                            mediaUrl = msg.mediaUrl,
                                            storagePath = msg.storagePath,
                                        )
                                    }
                                },
                                onOpenGroupChat = onOpenChat,
                                onOpenImage = { msg -> fullscreenImageMessage = msg },
                                onOpenVideo = { msg -> fullscreenVideoMessage = msg },
                                includeMutualGroups = false,
                            )
                        }

                        item {
                            Button(
                                onClick = { showLeaveConfirm = true },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                                    contentColor = MaterialTheme.colorScheme.error,
                                ),
                                shape = RoundedCornerShape(WesalDimens.RadiusMd),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(WesalDimens.TouchMin),
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, modifier = Modifier.size(20.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (isChannel) "مغادرة القناة" else "مغادرة المجموعة",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showEditGroupDialog && chat != null) {
        var titleInput by remember(chat.title) { mutableStateOf(chat.title) }
        var descInput by remember(chat.description) { mutableStateOf(chat.description.orEmpty()) }
        AlertDialog(
            onDismissRequest = { showEditGroupDialog = false },
            containerColor = glass.glassHigh,
            shape = RoundedCornerShape(28.dp),
            title = { Text(if (isChannel) "تعديل بيانات القناة" else "تعديل بيانات المجموعة") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    OutlinedTextField(
                        value = titleInput,
                        onValueChange = { titleInput = it.take(80) },
                        label = { Text(if (isChannel) "اسم القناة" else "اسم المجموعة") },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = descInput,
                        onValueChange = { descInput = it.take(240) },
                        label = { Text("الوصف") },
                        maxLines = 3,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.updateGroupDetails(titleInput, descInput) {
                            showEditGroupDialog = false
                        }
                    },
                    enabled = titleInput.isNotBlank(),
                ) { Text("حفظ") }
            },
            dismissButton = {
                TextButton(onClick = { showEditGroupDialog = false }) { Text("إلغاء") }
            },
        )
    }

    if (showAddMemberSheet && chat != null) {
        val candidates = directoryUsers.filter { it.uid != viewModel.currentUserId && it.uid !in chat.participantIds }
        ModalBottomSheet(
            onDismissRequest = { showAddMemberSheet = false },
            containerColor = glass.glassHigh,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
            ) {
                Text("إضافة عضو للمجموعة", style = MaterialTheme.typography.titleLarge)
                Spacer(modifier = Modifier.height(12.dp))
                if (candidates.isEmpty()) {
                    EmptyStatePanel(
                        icon = Icons.Rounded.Group,
                        title = "جميع جهات الاتصال منضمة بالفعل",
                        subtitle = "لا توجد جهات اتصال إضافية حالياً.",
                    )
                } else {
                    LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp)) {
                        items(candidates, key = { it.uid }) { candidate ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable {
                                        viewModel.addGroupMember(candidate)
                                        showAddMemberSheet = false
                                    }
                                    .padding(vertical = 10.dp, horizontal = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                WesalAvatar(
                                    name = candidate.displayName,
                                    colorIndex = candidate.avatarColorIndex.toInt(),
                                    size = 46.dp,
                                    online = candidate.online && candidate.showOnlineStatus,
                                    photoBase64 = candidate.visiblePhotoBase64(),
                                    framePreset = candidate.resolvedAvatarFrame(),
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        Text(
                                            candidate.displayName,
                                            style = MaterialTheme.typography.titleMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false),
                                        )
                                        WesalProfileBadgeIcon(
                                            badge = candidate.resolvedProfileBadge(),
                                            size = 16.dp,
                                        )
                                    }
                                    val candidateMeta = listOfNotNull(
                                        candidate.username?.takeIf { it.isNotBlank() }?.let { "@$it" },
                                        candidate.about.takeIf { it.isNotBlank() },
                                    ).joinToString(" • ")
                                    if (candidateMeta.isNotBlank()) {
                                        Text(
                                            text = candidateMeta,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                            HorizontalDivider(color = glass.glassBorderSubtle.copy(alpha = 0.2f))
                        }
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    if (showLeaveConfirm && chat != null) {
        AlertDialog(
            onDismissRequest = { showLeaveConfirm = false },
            containerColor = glass.glassHigh,
            title = { Text(if (isChannel) "مغادرة القناة" else "مغادرة المجموعة") },
            text = { Text("هل تريد بالتأكيد مغادرة «${chat.title}»؟") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showLeaveConfirm = false
                        viewModel.leaveChatOrChannel {
                            onBack()
                        }
                    },
                ) {
                    Text("مغادرة", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showLeaveConfirm = false }) { Text("إلغاء") }
            },
        )
    }

    if (showReportDialog && chat != null) {
        ReportAbuseDialog(
            targetTitle = chat.title,
            onDismiss = { showReportDialog = false },
            onSubmit = { reason ->
                viewModel.submitReport(chat.id, chat.type, reason) { showReportDialog = false }
            },
        )
    }

    val vidMsg = fullscreenVideoMessage
    if (vidMsg != null && (!vidMsg.mediaUrl.isNullOrBlank() || !vidMsg.storagePath.isNullOrBlank() || !vidMsg.mediaBase64.isNullOrBlank())) {
        FullscreenVideoPlayerDialog(
            videoBase64 = vidMsg.mediaBase64.orEmpty(),
            cacheKey = "msg_${vidMsg.effectiveMessageId()}",
            caption = vidMsg.text,
            videoUrl = vidMsg.mediaUrl,
            storagePath = vidMsg.storagePath,
            fileName = vidMsg.fileName,
            mimeType = vidMsg.mimeType,
            fileSizeBytes = vidMsg.fileSizeBytes,
            chatId = vidMsg.chatId.takeIf { it.isNotBlank() } ?: viewModel.chatId,
            messageId = vidMsg.effectiveMessageId(),
            onDismiss = { fullscreenVideoMessage = null },
            onShowSnackbar = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
        )
    }

    val fullImg = fullscreenImageMessage
    if (fullImg != null) {
        ZoomableFullscreenImageDialog(
            message = fullImg,
            onDismiss = { fullscreenImageMessage = null },
            onShowSnackbar = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
        )
    }

    if (showGroupActivitiesSheet && chat != null) {
        GroupActivitiesBottomSheet(
            activitiesState = groupActivitiesState,
            currentUserId = viewModel.currentUserId,
            isAdmin = isAdmin,
            onCreateActivity = viewModel::createGroupActivity,
            onRsvp = viewModel::rsvpGroupActivity,
            onToggleTask = viewModel::toggleGroupActivityTask,
            onDelete = viewModel::deleteGroupActivity,
            onDismiss = { showGroupActivitiesSheet = false },
        )
    }
}

@Composable
private fun PermissionToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
