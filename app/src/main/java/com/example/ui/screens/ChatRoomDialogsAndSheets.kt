package com.example.ui.screens

import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Poll
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.media.ChatMediaManager
import com.example.data.media.MediaAttachmentKind
import com.example.data.media.MediaUploadProgress
import com.example.ui.components.LiquidGlassUploadProgressBar
import com.example.ui.components.formattedHeaderLabel
import com.example.data.model.CallType
import com.example.data.model.Chat
import com.example.data.model.ChatNotifMode
import com.example.data.model.ChatType
import com.example.data.model.DirectoryUser
import com.example.data.model.GroupActivity
import com.example.data.model.Message
import com.example.data.model.OutboxMessage
import com.example.data.model.OutboxStatus
import com.example.data.model.ScheduledMessage
import com.example.data.model.UiState
import com.example.ui.components.CreatePollBottomSheet
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.FrostedGlassSurface
import com.example.ui.components.FullscreenVideoPlayerDialog
import com.example.ui.components.GroupActivitiesBottomSheet
import com.example.ui.components.LocationDetailPreviewDialog
import com.example.ui.components.LocationSharePreviewDialog
import com.example.ui.components.MessageContextOverlay
import com.example.ui.components.PendingLocationDraft
import com.example.ui.components.WesalAvatar
import com.example.ui.components.WesalRiveConnectivityIndicator
import com.example.ui.components.ZoomableFullscreenImageDialog
import com.example.ui.theme.AppAccentPalette
import com.example.ui.theme.LocalWesalColors
import com.example.ui.theme.WallpaperPreset
import com.example.ui.theme.WesalDimens
import com.example.ui.viewmodel.ChatRoomViewModel

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun ChatRoomDialogsAndSheets(
    viewModel: ChatRoomViewModel,
    chat: Chat?,
    rawMessages: List<Message>,
    directoryMap: Map<String, DirectoryUser>,
    groupActivitiesState: UiState<List<GroupActivity>>,
    bookmarkedMessageIds: Set<String>,
    chatScheduledMessages: List<ScheduledMessage>,
    perChatWallpaper: WallpaperPreset?,
    perChatAccent: AppAccentPalette?,
    perChatNotifMode: ChatNotifMode,
    isChannel: Boolean,
    isAdminUser: Boolean,
    canPost: Boolean,
    canCreatePoll: Boolean,
    isPeerBlocked: Boolean,
    aiFeaturesOptIn: Boolean,
    inputTextState: MutableState<String>,
    showEmojiDrawerState: MutableState<Boolean>,
    showAttachSheetState: MutableState<Boolean>,
    showPollSheetState: MutableState<Boolean>,
    overlayMessageState: MutableState<Message?>,
    messagesToForwardState: MutableState<List<Message>?>,
    fullscreenImageMessageState: MutableState<Message?>,
    fullscreenVideoMessageState: MutableState<Message?>,
    groupCallPickerTypeState: MutableState<CallType?>,
    threadRootMessageState: MutableState<Message?>,
    editHistoryMessageState: MutableState<Message?>,
    showScheduleDialogState: MutableState<Boolean>,
    showScheduledQueueSheetState: MutableState<Boolean>,
    showCustomizationSheetState: MutableState<Boolean>,
    showGroupActivitiesSheetState: MutableState<Boolean>,
    pendingLocationDraftState: MutableState<PendingLocationDraft?>,
    viewedLocationMessageState: MutableState<Triple<Double, Double, String>?>,
    isFetchingLocation: Boolean,
    ephemeralNextMediaState: MutableState<Boolean>,
    reminderTargetMessageState: MutableState<Message?>,
    showSmartToolsSheetState: MutableState<Boolean>,
    onLaunchGalleryMedia: (
        mediaType: ActivityResultContracts.PickVisualMedia.VisualMediaType,
        forcedKind: MediaAttachmentKind?,
        fallbackMimeFilter: Array<String>,
    ) -> Unit,
    onLaunchDocumentPicker: () -> Unit,
    onRequestLocationShare: () -> Unit,
    onRefreshLocationPreview: () -> Unit,
    onStartCall: (String) -> Unit,
    onShowSnackbar: (String) -> Unit,
    onReactionBurst: ((Message, String) -> Unit)? = null,
) {
    val glass = LocalWesalColors.current
    val clipboard = LocalClipboardManager.current
    val allUserChats by viewModel.allUserChats.collectAsStateWithLifecycle()
    val smartToolsState by viewModel.smartToolsState.collectAsStateWithLifecycle()

    if (showAttachSheetState.value) {
        ModalBottomSheet(
            onDismissRequest = { showAttachSheetState.value = false },
            containerColor = glass.glassHigh,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("خيارات المحادثة", style = MaterialTheme.typography.titleLarge)

                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = if (ephemeralNextMediaState.value) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else glass.glassLow,
                    modifier = Modifier.fillMaxWidth(),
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
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Column {
                                Text(
                                    text = "مشاركة مؤقتة (عرض لمرة واحدة)",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = "تنطبق على الرسالة أو الوسائط التالية",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Switch(
                            checked = ephemeralNextMediaState.value,
                            onCheckedChange = { ephemeralNextMediaState.value = it },
                            modifier = Modifier.testTag("ephemeral_media_switch"),
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    AttachmentGlassOption(
                        icon = Icons.Rounded.Image,
                        label = "صور من المعرض",
                        subtitle = if (ephemeralNextMediaState.value) "عرض لمرة واحدة • حتى 30 MB" else "متعدد • حتى 30 MB للملف",
                        tint = MaterialTheme.colorScheme.primary,
                        onClick = {
                            showAttachSheetState.value = false
                            onLaunchGalleryMedia(
                                ActivityResultContracts.PickVisualMedia.ImageOnly,
                                MediaAttachmentKind.IMAGE,
                                arrayOf("image/*"),
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("attach_image_option"),
                    )
                    AttachmentGlassOption(
                        icon = Icons.Rounded.Videocam,
                        label = "فيديو من المعرض",
                        subtitle = if (ephemeralNextMediaState.value) "عرض لمرة واحدة • حتى 30 MB" else "MP4 • حتى 30 MB للملف",
                        tint = MaterialTheme.colorScheme.tertiary,
                        onClick = {
                            showAttachSheetState.value = false
                            onLaunchGalleryMedia(
                                ActivityResultContracts.PickVisualMedia.VideoOnly,
                                MediaAttachmentKind.VIDEO,
                                arrayOf("video/*"),
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("attach_video_option"),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    AttachmentGlassOption(
                        icon = Icons.Rounded.AutoAwesome,
                        label = "صور وفيديوهات معاً",
                        subtitle = "اختيار مرفقات متعددة",
                        tint = MaterialTheme.colorScheme.primary,
                        onClick = {
                            showAttachSheetState.value = false
                            onLaunchGalleryMedia(
                                ActivityResultContracts.PickVisualMedia.ImageAndVideo,
                                null,
                                arrayOf("image/*", "video/*"),
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("attach_mixed_media_option"),
                    )
                    AttachmentGlassOption(
                        icon = Icons.Rounded.Description,
                        label = "مستند أو ملف",
                        subtitle = "PDF أو ملفات نصية",
                        tint = MaterialTheme.colorScheme.secondary,
                        onClick = {
                            showAttachSheetState.value = false
                            onLaunchDocumentPicker()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("attach_document_option"),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    AttachmentGlassOption(
                        icon = Icons.Rounded.LocationOn,
                        label = "موقعي الحالي",
                        subtitle = "معاينة الخريطة قبل الإرسال",
                        tint = MaterialTheme.colorScheme.primary,
                        onClick = {
                            showAttachSheetState.value = false
                            onRequestLocationShare()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("attach_location_option"),
                    )
                    if (canCreatePoll) {
                        AttachmentGlassOption(
                            icon = Icons.Rounded.Poll,
                            label = "استطلاع رأي",
                            subtitle = "تصويت حي ومتعدد",
                            tint = glass.sentBubbleEnd,
                            onClick = {
                                showAttachSheetState.value = false
                                showPollSheetState.value = true
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
            }
        }
    }

    if (isFetchingLocation && pendingLocationDraftState.value == null) {
        AlertDialog(
            onDismissRequest = {},
            containerColor = glass.glassHigh,
            title = { Text("تحديد الموقع") },
            text = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp))
                    Text("جاري التقاط إحداثيات موقعك الحالي…")
                }
            },
            confirmButton = {},
        )
    }

    pendingLocationDraftState.value?.let { draft ->
        LocationSharePreviewDialog(
            draft = draft,
            isRefreshing = isFetchingLocation,
            onRefreshLocation = onRefreshLocationPreview,
            onConfirmSend = { lat, lng, label ->
                pendingLocationDraftState.value = null
                viewModel.sendLocation(lat, lng, label)
            },
            onDismiss = { pendingLocationDraftState.value = null },
        )
    }

    viewedLocationMessageState.value?.let { (lat, lng, locLabel) ->
        LocationDetailPreviewDialog(
            lat = lat,
            lng = lng,
            label = locLabel,
            onShowMessage = onShowSnackbar,
            onDismiss = { viewedLocationMessageState.value = null },
        )
    }

    if (showGroupActivitiesSheetState.value && chat != null) {
        GroupActivitiesBottomSheet(
            activitiesState = groupActivitiesState,
            currentUserId = viewModel.currentUserId,
            isAdmin = isAdminUser,
            onCreateActivity = viewModel::createGroupActivity,
            onRsvp = viewModel::rsvpGroupActivity,
            onToggleTask = viewModel::toggleGroupActivityTask,
            onDelete = viewModel::deleteGroupActivity,
            onDismiss = { showGroupActivitiesSheetState.value = false },
        )
    }

    val chosenGroupCallType = groupCallPickerTypeState.value
    if (chosenGroupCallType != null && chat != null) {
        val groupMembers = remember(chat.participantIds, directoryMap) {
            chat.participantIds
                .filter { it != viewModel.currentUserId }
                .mapNotNull { id -> directoryMap[id] ?: DirectoryUser(uid = id, displayName = "عضو") }
        }
        ModalBottomSheet(
            onDismissRequest = { groupCallPickerTypeState.value = null },
            containerColor = glass.glassHigh,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = if (chosenGroupCallType == CallType.VIDEO) "مكالمة مرئية في المجموعة" else "مكالمة صوتية في المجموعة",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                if (groupMembers.isNotEmpty()) {
                    FrostedGlassSurface(
                        shape = RoundedCornerShape(WesalDimens.RadiusLg),
                        containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                        elevation = 0.dp,
                        onClick = {
                            groupCallPickerTypeState.value = null
                            viewModel.initiateGroupCall(chosenGroupCallType, onStartCall)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("start_group_call_all_button"),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Groups,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(24.dp),
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "بدء مكالمة جماعية لكل الأعضاء (${chat.participantIds.size})",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = "مكالمة فورية جماعية صوتية/مرئية عبر WebRTC",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Icon(
                                imageVector = if (chosenGroupCallType == CallType.VIDEO) Icons.Rounded.Videocam else Icons.Rounded.Call,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "أو اختر عضواً محدداً لمكالمة مباشرة:",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (groupMembers.isEmpty()) {
                    EmptyStatePanel(
                        icon = Icons.Rounded.Call,
                        title = "لا يوجد أعضاء آخرون",
                        subtitle = "أضف أعضاء إلى المجموعة لتتمكن من الاتصال بهم",
                    )
                } else {
                    LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp)) {
                        items(groupMembers, key = { it.uid }) { member ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable {
                                        groupCallPickerTypeState.value = null
                                        viewModel.initiateCallForPeer(member, chosenGroupCallType, onStartCall)
                                    }
                                    .padding(vertical = 10.dp, horizontal = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                WesalAvatar(
                                    name = member.displayName,
                                    colorIndex = member.avatarColorIndex.toInt(),
                                    size = 44.dp,
                                    online = member.online && member.showOnlineStatus,
                                    photoBase64 = member.visiblePhotoBase64(),
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = member.displayName,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    if (!member.username.isNullOrBlank()) {
                                        Text(
                                            text = "@${member.username}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                                Icon(
                                    imageVector = if (chosenGroupCallType == CallType.VIDEO) Icons.Rounded.Videocam else Icons.Rounded.Call,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(21.dp),
                                )
                            }
                            HorizontalDivider(color = glass.glassBorderSubtle.copy(alpha = 0.25f))
                        }
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
            }
        }
    }

    val ctxMsg = overlayMessageState.value
    if (ctxMsg != null) {
        MessageContextOverlay(
            message = ctxMsg,
            currentUserId = viewModel.currentUserId,
            isPinned = chat?.pinnedMessageId == ctxMsg.id,
            isBookmarked = ctxMsg.id in bookmarkedMessageIds,
            onReact = { emoji ->
                onReactionBurst?.invoke(ctxMsg, emoji)
                viewModel.toggleReaction(ctxMsg, emoji)
                overlayMessageState.value = null
            },
            onReply = {
                viewModel.setReplyTarget(ctxMsg)
                overlayMessageState.value = null
            },
            onCopy = {
                clipboard.setText(AnnotatedString(ctxMsg.text))
                overlayMessageState.value = null
                onShowSnackbar("تم نسخ النص")
            },
            onForward = {
                messagesToForwardState.value = listOf(ctxMsg)
                overlayMessageState.value = null
            },
            onEdit = {
                viewModel.startEditing(ctxMsg)
                overlayMessageState.value = null
            },
            onPinToggle = {
                if (chat?.pinnedMessageId == ctxMsg.id) viewModel.unpinMessage()
                else viewModel.pinMessage(ctxMsg)
                overlayMessageState.value = null
            },
            onBookmarkToggle = {
                viewModel.toggleBookmark(ctxMsg)
                overlayMessageState.value = null
            },
            onSelect = {
                viewModel.toggleMessageSelection(ctxMsg.id)
                overlayMessageState.value = null
            },
            onDelete = {
                viewModel.deleteMessage(ctxMsg.id)
                overlayMessageState.value = null
            },
            onDismiss = { overlayMessageState.value = null },
            onOpenThread = {
                threadRootMessageState.value = ctxMsg
                overlayMessageState.value = null
            },
            onToggleImportant = {
                viewModel.toggleImportant(ctxMsg)
                overlayMessageState.value = null
            },
            onSetReminder = {
                reminderTargetMessageState.value = ctxMsg
                overlayMessageState.value = null
            },
            onViewEditHistory = {
                editHistoryMessageState.value = ctxMsg
                overlayMessageState.value = null
            },
            aiOptInEnabled = aiFeaturesOptIn,
            onTranslateMessage = {
                overlayMessageState.value = null
                viewModel.translateMessageForBubble(ctxMsg.id, ctxMsg.text, "العربية")
            },
            onSummarizeMessage = {
                overlayMessageState.value = null
                showSmartToolsSheetState.value = true
                viewModel.summarizeSingleMessage(ctxMsg.text)
            },
        )
    }

    val forwardList = messagesToForwardState.value
    if (forwardList != null) {
        LaunchedEffect(Unit) {
            viewModel.requestForwardTargets()
        }
        ModalBottomSheet(
            onDismissRequest = { messagesToForwardState.value = null },
            containerColor = glass.glassHigh,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        ) {
            var forwardFilter by remember { mutableStateOf("") }
            val filteredTargets = remember(allUserChats, forwardFilter, directoryMap) {
                allUserChats.filter {
                    forwardFilter.isBlank() || it.displayTitle(viewModel.currentUserId, directoryMap).contains(forwardFilter, ignoreCase = true)
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
            ) {
                Text("إعادة توجيه إلى…", style = MaterialTheme.typography.titleLarge)
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = forwardFilter,
                    onValueChange = { forwardFilter = it },
                    placeholder = { Text("ابحث عن محادثة…") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(modifier = Modifier.height(10.dp))
                LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp)) {
                    items(filteredTargets, key = { it.id }) { targetChat ->
                        val isSelf = targetChat.resolvedType() == ChatType.DIRECT && targetChat.participantIds.size <= 1
                        val targetPeerPhoto = targetChat.peerId(viewModel.currentUserId)?.let { directoryMap[it]?.visiblePhotoBase64() }
                        val targetTitle = targetChat.displayTitle(viewModel.currentUserId, directoryMap)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    viewModel.forwardMessages(forwardList, targetChat)
                                    messagesToForwardState.value = null
                                }
                                .padding(vertical = 10.dp, horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            WesalAvatar(
                                name = targetTitle,
                                size = 46.dp,
                                isGroup = targetChat.resolvedType() != ChatType.DIRECT,
                                isSavedMessages = isSelf,
                                photoBase64 = if (!isSelf && targetChat.resolvedType() == ChatType.DIRECT) targetPeerPhoto else null,
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            val forwardPeerUsername = targetChat.peerId(viewModel.currentUserId)?.let { directoryMap[it]?.username }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = targetTitle,
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                if (!isSelf && targetChat.resolvedType() == ChatType.DIRECT && !forwardPeerUsername.isNullOrBlank()) {
                                    Text(
                                        text = "@$forwardPeerUsername",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                        }
                        HorizontalDivider(color = glass.glassBorderSubtle.copy(alpha = 0.2f))
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    if (showPollSheetState.value) {
        CreatePollBottomSheet(
            onDismiss = { showPollSheetState.value = false },
            onCreatePoll = { question, options, anonymous, multiChoice ->
                viewModel.sendPoll(question, options, anonymous, multiChoice)
            },
        )
    }

    val vidMsg = fullscreenVideoMessageState.value
    if (vidMsg != null && vidMsg.hasRenderableMedia()) {
        FullscreenVideoPlayerDialog(
            videoBase64 = vidMsg.mediaBase64.orEmpty(),
            cacheKey = "msg_${vidMsg.effectiveMessageId()}",
            caption = vidMsg.text,
            videoUrl = vidMsg.mediaUrl,
            storagePath = vidMsg.storagePath,
            localFilePath = vidMsg.localFilePath,
            fileName = vidMsg.fileName,
            mimeType = vidMsg.mimeType,
            fileSizeBytes = vidMsg.fileSizeBytes,
            chatId = vidMsg.chatId,
            messageId = vidMsg.effectiveMessageId(),
            onDismiss = { fullscreenVideoMessageState.value = null },
            onShowSnackbar = onShowSnackbar,
        )
    }

    val fullImgMsg = fullscreenImageMessageState.value
    if (fullImgMsg != null) {
        ZoomableFullscreenImageDialog(
            message = fullImgMsg,
            onDismiss = { fullscreenImageMessageState.value = null },
            onShowSnackbar = onShowSnackbar,
        )
    }

    val threadRoot = threadRootMessageState.value
    if (threadRoot != null) {
        val threadReplies = remember(rawMessages, threadRoot.id) {
            viewModel.threadRepliesFor(rawMessages, threadRoot.id)
        }
        ReplyThreadBottomSheet(
            rootMessage = threadRoot,
            threadReplies = threadReplies,
            onSendThreadReply = { replyTxt ->
                viewModel.sendThreadReply(threadRoot, replyTxt)
            },
            onDismiss = { threadRootMessageState.value = null },
        )
    }

    val historyMsg = editHistoryMessageState.value
    if (historyMsg != null) {
        EditHistoryDialog(
            message = historyMsg,
            onDismiss = { editHistoryMessageState.value = null },
        )
    }

    if (showScheduleDialogState.value) {
        ScheduleMessageDialog(
            initialText = inputTextState.value,
            onSchedule = { scheduledText, triggerMs ->
                viewModel.scheduleTextMessage(scheduledText, triggerMs) { success ->
                    if (success) {
                        inputTextState.value = ""
                        showEmojiDrawerState.value = false
                    }
                }
            },
            onDismiss = { showScheduleDialogState.value = false },
        )
    }

    if (showScheduledQueueSheetState.value) {
        ScheduledQueueSheet(
            scheduledMessages = chatScheduledMessages,
            onCancel = viewModel::cancelScheduledMessage,
            onSendNow = viewModel::sendScheduledNow,
            onDismiss = { showScheduledQueueSheetState.value = false },
        )
    }

    if (showCustomizationSheetState.value && chat != null) {
        ChatCustomizationAndDisappearSheet(
            chat = chat,
            currentWallpaper = perChatWallpaper,
            currentAccent = perChatAccent,
            currentNotifMode = perChatNotifMode,
            canEditDisappear = !isChannel || isAdminUser,
            onSelectWallpaper = { wp ->
                viewModel.setChatCustomization(wp, perChatAccent, syncToChat = !isChannel || isAdminUser)
            },
            onSelectAccent = { acc ->
                viewModel.setChatCustomization(perChatWallpaper, acc, syncToChat = !isChannel || isAdminUser)
            },
            onSelectNotifMode = viewModel::setChatNotifMode,
            onSelectDisappearSeconds = viewModel::setDisappearTimer,
            onDismiss = { showCustomizationSheetState.value = false },
        )
    }

    val reminderMsg = reminderTargetMessageState.value
    if (reminderMsg != null) {
        UnreadReminderSheet(
            onPickDelayMillis = { remindMs -> viewModel.addMessageReminder(reminderMsg, remindMs) },
            onDismiss = { reminderTargetMessageState.value = null },
        )
    }

    if (showSmartToolsSheetState.value) {
        ModalBottomSheet(
            onDismissRequest = {
                showSmartToolsSheetState.value = false
                viewModel.clearSmartToolsState()
            },
            containerColor = glass.glassHigh,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp),
                    )
                    Text(
                        text = "الأدوات الذكية وتلخيص المحادثة",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                }

                when (val sState = smartToolsState) {
                    is UiState.Loading -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(vertical = 18.dp),
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp)
                            Text("جارٍ تحليل المحتوى واستخلاص النقاط المهمة…")
                        }
                    }
                    is UiState.Error -> {
                        Text(
                            text = sState.message,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Button(
                            onClick = { viewModel.runSmartThreadTools(rawMessages) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp),
                        ) {
                            Text("إعادة المحاولة")
                        }
                    }
                    is UiState.Success -> {
                        val res = sState.data
                        if (res.isPlaceholder) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = "تنبيه: ميزات الذكاء الاصطناعي (Gemini) تتطلب تفعيل Firebase. النتائج التالية تجريبية.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                )
                            }
                        }
                        if (res.summary.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = glass.glassLow,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = "الملخص التنفيذي",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        text = res.summary,
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                }
                            }
                        }
                        if (res.keyPoints.isNotEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = glass.glassLow,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = "أهم النقاط والتفاصيل المستخلصة",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.secondary,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    res.keyPoints.forEach { pt ->
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalAlignment = Alignment.Top,
                                        ) {
                                            Text("•", color = MaterialTheme.colorScheme.secondary, fontWeight = FontWeight.Bold)
                                            Text(pt, style = MaterialTheme.typography.bodyMedium)
                                        }
                                    }
                                }
                            }
                        }
                        if (res.topics.isNotEmpty()) {
                            Text(
                                text = "المحاور الرئيسية لتنظيم المحادثة:",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                res.topics.forEach { topic ->
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.14f),
                                    ) {
                                        Text(
                                            text = "# $topic",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.secondary,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                        )
                                    }
                                }
                            }
                        }
                        if (res.smartReplies.isNotEmpty() && canPost && !isPeerBlocked) {
                            Text(
                                text = "ردود مقترحة (انقر للتعبئة):",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                            )
                            res.smartReplies.forEachIndexed { idx, reply ->
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .clickable {
                                            inputTextState.value = reply
                                            viewModel.saveDraft(reply)
                                            showSmartToolsSheetState.value = false
                                            viewModel.clearSmartToolsState()
                                        }
                                        .testTag("smart_reply_chip_$idx"),
                                ) {
                                    Box(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                        contentAlignment = Alignment.CenterStart,
                                    ) {
                                        Text(
                                            text = reply,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    null -> Unit
                }

                OutlinedButton(
                    onClick = {
                        showSmartToolsSheetState.value = false
                        viewModel.clearSmartToolsState()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp),
                ) {
                    Text("إغلاق")
                }
                Spacer(modifier = Modifier.height(10.dp))
            }
        }
    }
}

@Composable
private fun AttachmentGlassOption(
    icon: ImageVector,
    label: String,
    subtitle: String,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val glass = LocalWesalColors.current
    FrostedGlassSurface(
        shape = RoundedCornerShape(14.dp),
        containerColor = glass.surfaceTierInner,
        borderHighlight = false,
        onClick = onClick,
        modifier = modifier,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 14.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(tint.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(22.dp),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun ChatConnectivityStatusBanner(
    isOnline: Boolean,
    pendingCount: Int,
) {
    val containerColor = MaterialTheme.colorScheme.secondaryContainer
    val contentColor = MaterialTheme.colorScheme.onSecondaryContainer
    val label = if (pendingCount > 0) {
        "غير متصل • $pendingCount رسائل في انتظار الإرسال"
    } else {
        "غير متصل • يمكنك كتابة الرسائل وستُرسل تلقائياً عند عودة الاتصال"
    }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = containerColor,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .testTag("chat_offline_banner"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            WesalRiveConnectivityIndicator(
                isOnline = isOnline,
                isSyncing = !isOnline && pendingCount > 0,
                size = 24.dp,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = contentColor,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun OutboxQueueStrip(
    items: List<OutboxMessage>,
    progressMap: Map<String, MediaUploadProgress>,
    isOnline: Boolean,
    onRetry: (OutboxMessage) -> Unit,
    onCancel: (String) -> Unit,
) {
    val glass = LocalWesalColors.current
    val first = items.firstOrNull() ?: return
    val status = first.resolvedStatus()
    val progress = progressMap[first.id]
    val hasFailure = status == OutboxStatus.FAILED || items.any { it.resolvedStatus() == OutboxStatus.FAILED }
    val statusTint = if (hasFailure) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary

    FrostedGlassSurface(
        shape = RoundedCornerShape(WesalDimens.RadiusLg),
        containerColor = glass.glassHigh,
        elevation = 0.dp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .testTag("outbox_queue_strip"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = if (progress != null) 10.dp else 0.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Schedule,
                    contentDescription = null,
                    tint = statusTint,
                    modifier = Modifier.size(20.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    val queueLabel = if (items.size > 1) {
                        androidx.compose.ui.res.stringResource(com.example.R.string.upload_queue_count, items.size)
                    } else ""
                    val titleText = when {
                        progress != null -> if (items.size > 1) "${progress.formattedHeaderLabel()} • $queueLabel" else progress.formattedHeaderLabel()
                        !isOnline && status == OutboxStatus.QUEUED ->
                            if (items.size > 1) "بانتظار الشبكة • $queueLabel" else "بانتظار عودة الاتصال بالإنترنت"
                        items.size > 1 -> "${status.labelAr} • $queueLabel"
                        else -> status.labelAr
                    }
                    Text(
                        text = titleText,
                        style = MaterialTheme.typography.labelLarge,
                        color = statusTint,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val subtitleText = when {
                        progress != null && progress.totalBytes > 0L -> {
                            "${ChatMediaManager.formatReadableSize(progress.bytesTransferred)} / ${ChatMediaManager.formatReadableSize(progress.totalBytes)} • ${first.previewText()}"
                        }
                        first.lastError.isNotBlank() -> first.lastError
                        else -> first.previewText()
                    }
                    Text(
                        text = subtitleText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (progress == null || hasFailure) {
                    IconButton(
                        onClick = { onRetry(first) },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("outbox_retry_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "إعادة الإرسال الآن",
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                IconButton(
                    onClick = { onCancel(first.id) },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("outbox_cancel_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "إلغاء الإرسال",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (progress != null) {
                LiquidGlassUploadProgressBar(
                    progress = progress.fraction,
                    isIndeterminate = progress.isIndeterminate,
                    isError = hasFailure,
                    height = 9.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                        .testTag("outbox_upload_progress_bar"),
                )
            }
        }
    }
}
