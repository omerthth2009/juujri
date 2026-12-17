package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.PersonAddAlt1
import androidx.compose.material.icons.rounded.PersonRemove
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Report
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Videocam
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.media.ChatMediaManager
import com.example.data.media.MediaCompressor
import com.example.data.media.PlaybackState
import com.example.data.media.VoiceNoteManager
import com.example.data.model.AvatarFramePreset
import com.example.data.model.Chat
import com.example.data.model.ChatType
import com.example.data.model.Message
import com.example.data.model.MessageType
import com.example.data.model.ProfileBadgePreset
import com.example.data.model.UiState
import com.example.ui.components.AuroraGlassBackground
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.FrostedGlassSurface
import com.example.ui.components.FullscreenAvatarViewerDialog
import com.example.ui.components.FullscreenVideoPlayerDialog
import com.example.ui.components.GroupActivitiesBottomSheet
import com.example.ui.components.SegmentedStatusRing
import com.example.ui.components.SupabaseStorageAsyncImage
import com.example.ui.components.TopBarOverflowAction
import com.example.ui.components.WesalActionIconButton
import com.example.ui.components.WesalAvatar
import com.example.ui.components.WesalProfileBadgeIcon
import com.example.ui.components.WesalSubScreenTopBar
import com.example.ui.components.ZoomableFullscreenImageDialog
import com.example.ui.components.wesalInteractiveTilt
import com.example.ui.components.formatDurationMillis
import com.example.ui.components.formatFileSize
import com.example.ui.components.formatLastSeen
import com.example.ui.theme.LocalWesalColors
import com.example.ui.theme.WesalDimens
import com.example.ui.viewmodel.ChatRoomViewModel
import com.example.ui.viewmodel.ContactProfileViewModel
import kotlinx.coroutines.launch

@Composable
fun ContactProfileScreen(
    viewModel: ContactProfileViewModel,
    onBack: () -> Unit,
    onStartCall: (String) -> Unit,
    onOpenChat: (String) -> Unit,
    sharedVoiceManager: VoiceNoteManager? = null,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val appName = stringResource(id = R.string.app_name)
    val scope = rememberCoroutineScope()
    val peer by viewModel.peerUser.collectAsStateWithLifecycle()
    val mutualGroups by viewModel.mutualGroups.collectAsStateWithLifecycle()
    val messages by viewModel.sharedMedia.collectAsStateWithLifecycle()
    val peerStories by viewModel.peerStories.collectAsStateWithLifecycle()
    val isBlocked by viewModel.isBlocked.collectAsStateWithLifecycle()
    val isSavedContact by viewModel.isSavedContact.collectAsStateWithLifecycle()
    val incomingRequest by viewModel.incomingRequestFromPeer.collectAsStateWithLifecycle()
    val outgoingRequest by viewModel.outgoingRequestToPeer.collectAsStateWithLifecycle()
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

    val displayName = peer?.displayName ?: "مستخدم وصال"
    val about = peer?.about?.ifBlank { "متاح على وصال" } ?: "متاح على وصال"

    var fullscreenImageMessage by remember { mutableStateOf<Message?>(null) }
    var fullscreenVideoMessage by remember { mutableStateOf<Message?>(null) }
    var showReportDialog by remember { mutableStateOf(false) }
    var showPeerStoryViewer by remember { mutableStateOf(false) }
    var fullscreenStoryVideo by remember { mutableStateOf<com.example.data.model.StatusItem?>(null) }
    var showPeerQrDialog by remember { mutableStateOf(false) }
    var showFullscreenAvatar by remember { mutableStateOf(false) }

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
                    title = "الملف الشخصي",
                    onBack = onBack,
                    overflowActions = listOf(
                        TopBarOverflowAction(
                            label = if (isBlocked) "إلغاء حظر المستخدم" else "حظر المستخدم",
                            icon = Icons.Rounded.Block,
                            isDestructive = !isBlocked,
                        ) { viewModel.toggleBlock() },
                        TopBarOverflowAction(
                            label = "الإبلاغ عن الحساب",
                            icon = Icons.Rounded.Report,
                            isDestructive = true,
                        ) { showReportDialog = true },
                    ),
                )
            },
        ) { innerPadding ->
            var selectedGalleryTab by remember { mutableIntStateOf(0) }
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
                // Clean Editorial Contact Header
                item {
                    FrostedGlassSurface(
                        shape = RoundedCornerShape(WesalDimens.RadiusLg),
                        containerColor = glass.glassHigh,
                        elevation = 6.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .wesalInteractiveTilt(maxTiltDegrees = 4f, pressScale = 0.992f),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            val coverBitmap by produceState(
                                initialValue = MediaCompressor.getCachedBitmap(peer?.profileCoverBase64),
                                peer?.profileCoverBase64,
                            ) {
                                value = MediaCompressor.decodeBase64ToBitmapAsync(peer?.profileCoverBase64)
                            }
                            val peerBadge = remember(peer?.profileBadge) {
                                ProfileBadgePreset.fromRaw(peer?.profileBadge)
                            }
                            val peerFrame = remember(peer?.avatarFrame) {
                                AvatarFramePreset.fromRaw(peer?.avatarFrame)
                            }
                            val activeStories = peerStories
                            val currentPeer = peer
                            val hasActiveStories = activeStories != null && activeStories.statuses.isNotEmpty()

                            val readyCoverBitmap = coverBitmap
                            if (readyCoverBitmap != null) {
                                Image(
                                    bitmap = readyCoverBitmap.asImageBitmap(),
                                    contentDescription = "صورة غلاف الملف",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(84.dp),
                                )
                            }

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 18.dp, vertical = 16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .clickable {
                                            if (hasActiveStories) showPeerStoryViewer = true
                                            else showFullscreenAvatar = true
                                        },
                                ) {
                                    if (hasActiveStories && activeStories != null) {
                                        SegmentedStatusRing(
                                            segmentCount = activeStories.statuses.size,
                                            hasUnseen = activeStories.hasUnseen,
                                            size = 86.dp,
                                        ) {
                                            WesalAvatar(
                                                name = displayName,
                                                colorIndex = currentPeer?.avatarColorIndex?.toInt() ?: 0,
                                                size = WesalDimens.AvatarProfile,
                                                online = currentPeer?.online == true && currentPeer.showOnlineStatus,
                                                photoBase64 = currentPeer?.visiblePhotoBase64(),
                                                photoUrl = currentPeer?.visiblePhotoUrl(),
                                                framePreset = peerFrame,
                                                frameGapColor = glass.glassHigh,
                                            )
                                        }
                                    } else {
                                        WesalAvatar(
                                            name = displayName,
                                            colorIndex = currentPeer?.avatarColorIndex?.toInt() ?: 0,
                                            size = WesalDimens.AvatarProfile,
                                            online = currentPeer?.online == true && currentPeer.showOnlineStatus,
                                            photoBase64 = currentPeer?.visiblePhotoBase64(),
                                            photoUrl = currentPeer?.visiblePhotoUrl(),
                                            framePreset = peerFrame,
                                            frameGapColor = glass.glassHigh,
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(10.dp))

                                if (hasActiveStories && activeStories != null) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        shape = RoundedCornerShape(WesalDimens.RadiusSm),
                                        onClick = { showPeerStoryViewer = true },
                                    ) {
                                        Text(
                                            text = "عرض القصة النشطة (${activeStories.statuses.size})",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = displayName,
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                        textAlign = TextAlign.Center,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    WesalProfileBadgeIcon(
                                        badge = peerBadge,
                                        size = 20.dp,
                                        badgeTestTag = "contact_profile_badge",
                                        onClick = {
                                            scope.launch {
                                                snackbarHostState.showSnackbar("شارة: ${peerBadge.labelAr}")
                                            }
                                        },
                                    )
                                }

                                if (!currentPeer?.username.isNullOrBlank()) {
                                    Spacer(modifier = Modifier.height(3.dp))
                                    val peerHandle = "@${currentPeer.username}"
                                    Text(
                                        text = peerHandle,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .clickable {
                                                clipboard.setText(AnnotatedString(peerHandle))
                                                scope.launch { snackbarHostState.showSnackbar("تم نسخ المعرّف $peerHandle") }
                                            }
                                            .padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }

                                Spacer(modifier = Modifier.height(4.dp))

                                Text(
                                    text = when {
                                        currentPeer == null -> "متصل عبر وصال"
                                        !currentPeer.showOnlineStatus -> "آخر ظهور مخفي"
                                        else -> formatLastSeen(currentPeer.online, currentPeer.lastSeenAt)
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (currentPeer?.online == true && currentPeer.showOnlineStatus) glass.onlinePulse else MaterialTheme.colorScheme.onSurfaceVariant,
                                )

                                val visiblePresence = currentPeer?.visiblePresenceStatus()
                                val visibleCustomText = currentPeer?.visibleCustomStatusText().orEmpty()
                                if (visiblePresence != null || visibleCustomText.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Surface(
                                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
                                        shape = RoundedCornerShape(WesalDimens.RadiusSm),
                                    ) {
                                        Text(
                                            text = buildString {
                                                if (visiblePresence != null) {
                                                    append("${visiblePresence.badgeEmoji} ${visiblePresence.labelAr}")
                                                }
                                                if (visibleCustomText.isNotBlank()) {
                                                    if (isNotEmpty()) append(" • ")
                                                    append(visibleCustomText)
                                                }
                                            },
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(8.dp))

                                Text(
                                    text = about,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                }

                // External Profile Links Card
                val peerLinks = peer?.profileLinks?.filter { it.isNotBlank() }.orEmpty()
                if (peerLinks.isNotEmpty()) {
                    item {
                        FrostedGlassSurface(
                            shape = RoundedCornerShape(WesalDimens.RadiusLg),
                            containerColor = glass.glassHigh,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = "روابط الملف الشخصي",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
                                )
                                peerLinks.forEachIndexed { idx, linkUrl ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .defaultMinSize(minHeight = WesalDimens.TouchMin)
                                            .clickable {
                                                runCatching {
                                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(linkUrl)))
                                                }.onFailure {
                                                    scope.launch { snackbarHostState.showSnackbar("تعذر فتح الرابط") }
                                                }
                                            }
                                            .padding(vertical = 10.dp, horizontal = 16.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Link,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(20.dp),
                                        )
                                        Text(
                                            text = linkUrl,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.primary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                            contentDescription = "فتح الرابط",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                    if (idx < peerLinks.lastIndex) {
                                        HorizontalDivider(
                                            thickness = WesalDimens.DividerThickness,
                                            color = MaterialTheme.colorScheme.outlineVariant,
                                            modifier = Modifier.padding(horizontal = 16.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Primary Actions Row (Message + Contact Request)
                item {
                    val peerUsername = peer?.username?.takeIf { it.isNotBlank() }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        ProfileQuickActionCard(
                            icon = Icons.Rounded.ChatBubble,
                            label = "مراسلة",
                            active = true,
                            onClick = { viewModel.openOrCreateDirectChat(onOpenChat) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("profile_message_button"),
                        )
                        if (viewModel.peerId != viewModel.currentUserId) {
                            val actionLabel = when {
                                isSavedContact -> "في جهاتك"
                                incomingRequest != null -> "قبول الطلب"
                                outgoingRequest != null -> "بانتظار القبول"
                                else -> "طلب تواصل"
                            }
                            ProfileQuickActionCard(
                                icon = if (isSavedContact) Icons.Rounded.PersonRemove else Icons.Rounded.PersonAddAlt1,
                                label = actionLabel,
                                onClick = { viewModel.toggleSavedContact() },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("profile_save_contact_button"),
                            )
                        }
                    }
                    if (viewModel.peerId != viewModel.currentUserId && !isBlocked) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            ProfileQuickActionCard(
                                icon = Icons.Rounded.Call,
                                label = "مكالمة صوتية",
                                onClick = { viewModel.startCall(com.example.data.model.CallType.AUDIO, onStartCall) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("profile_audio_call_button"),
                            )
                            ProfileQuickActionCard(
                                icon = Icons.Rounded.Videocam,
                                label = "مكالمة فيديو",
                                onClick = { viewModel.startCall(com.example.data.model.CallType.VIDEO, onStartCall) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("profile_video_call_button"),
                            )
                        }
                    }
                }

                // Grouped Secondary & Safety Actions (Share / QR / Block / Report)
                val peerUsername = peer?.username?.takeIf { it.isNotBlank() }
                item {
                    FrostedGlassSurface(
                        shape = RoundedCornerShape(WesalDimens.RadiusLg),
                        containerColor = glass.glassHigh,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            if (peerUsername != null) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = WesalDimens.TouchMin)
                                        .clickable {
                                            val shareText = "حساب $displayName على $appName: @$peerUsername"
                                            val intent = Intent(Intent.ACTION_SEND).apply {
                                                type = "text/plain"
                                                putExtra(Intent.EXTRA_TEXT, shareText)
                                            }
                                            val chooser = Intent.createChooser(intent, "مشاركة المعرّف @$peerUsername").apply {
                                                if (context !is android.app.Activity) {
                                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                }
                                            }
                                            runCatching { context.startActivity(chooser) }
                                                .onFailure {
                                                    scope.launch { snackbarHostState.showSnackbar("لا يوجد تطبيق متاح للمشاركة") }
                                                }
                                        }
                                        .padding(horizontal = 16.dp, vertical = 12.dp)
                                        .testTag("profile_share_username_button"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Share,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Text(
                                        text = "مشاركة @$peerUsername",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                HorizontalDivider(
                                    thickness = WesalDimens.DividerThickness,
                                    color = MaterialTheme.colorScheme.outlineVariant,
                                    modifier = Modifier.padding(start = 50.dp, end = 16.dp),
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = WesalDimens.TouchMin)
                                        .clickable { showPeerQrDialog = true }
                                        .padding(horizontal = 16.dp, vertical = 12.dp)
                                        .testTag("profile_show_qr_button"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.QrCode2,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Text(
                                        text = "عرض بطاقة QR لـ @$peerUsername",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Medium,
                                    )
                                }
                                HorizontalDivider(
                                    thickness = WesalDimens.DividerThickness,
                                    color = MaterialTheme.colorScheme.outlineVariant,
                                    modifier = Modifier.padding(start = 50.dp, end = 16.dp),
                                )
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = WesalDimens.TouchMin)
                                    .clickable { viewModel.toggleBlock() }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Block,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(20.dp),
                                )
                                Text(
                                    text = if (isBlocked) "إلغاء حظر المستخدم" else "حظر المستخدم",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.error,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                            HorizontalDivider(
                                thickness = WesalDimens.DividerThickness,
                                color = MaterialTheme.colorScheme.outlineVariant,
                                modifier = Modifier.padding(start = 50.dp, end = 16.dp),
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = WesalDimens.TouchMin)
                                    .clickable { showReportDialog = true }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Flag,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                                Text(
                                    text = "إبلاغ عن إساءة",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }
                    }
                }

                // Shared Content Tabs (Photos / Videos / Files / Voice / Links / Mutual Groups)
                item {
                    SharedContentSection(
                        selectedTab = selectedGalleryTab,
                        onSelectTab = { selectedGalleryTab = it },
                        messages = messages,
                        mutualGroups = mutualGroups,
                        currentUserId = viewModel.currentUserId,
                        playbackState = playbackState,
                        onToggleAudio = { msg ->
                            val b64 = msg.mediaBase64.orEmpty()
                            if (!msg.mediaUrl.isNullOrBlank() || !msg.storagePath.isNullOrBlank() || b64.isNotBlank()) {
                                voiceManager.togglePlayback(
                                    messageId = msg.effectiveMessageId(),
                                    base64 = b64,
                                    scope = scope,
                                    chatId = msg.chatId.takeIf { it.isNotBlank() },
                                    mediaUrl = msg.mediaUrl,
                                    storagePath = msg.storagePath,
                                )
                            }
                        },
                        onOpenGroupChat = onOpenChat,
                        onOpenImage = { msg -> fullscreenImageMessage = msg },
                        onOpenVideo = { msg -> fullscreenVideoMessage = msg },
                    )
                }
            }
            }
        }
    }

    if (showReportDialog) {
        ReportAbuseDialog(
            targetTitle = displayName,
            onDismiss = { showReportDialog = false },
            onSubmit = { reason ->
                viewModel.submitReport(reason) { showReportDialog = false }
            },
        )
    }

    val activeStoriesForViewer = peerStories
    if (showPeerStoryViewer && activeStoriesForViewer != null) {
        StatusStoryViewerDialog(
            group = activeStoriesForViewer,
            currentUserId = viewModel.currentUserId,
            onMarkViewed = viewModel::markStoryViewed,
            onDelete = {},
            onDismiss = { showPeerStoryViewer = false },
            onToggleReaction = { st, emoji -> viewModel.toggleStoryReaction(st, emoji) },
            onReplyToStory = { st, reply ->
                val preview = st.caption?.ifBlank { null } ?: "قصة"
                viewModel.replyToStory(st.authorId, st.authorName, preview, reply) { chatId ->
                    showPeerStoryViewer = false
                    onOpenChat(chatId)
                }
            },
            onOpenVideo = { st -> fullscreenStoryVideo = st },
        )
    }

    val storyVid = fullscreenStoryVideo
    if (storyVid != null && (!storyVid.mediaUrl.isNullOrBlank() || !storyVid.storagePath.isNullOrBlank() || !storyVid.mediaBase64.isNullOrBlank())) {
        FullscreenVideoPlayerDialog(
            videoBase64 = storyVid.mediaBase64.orEmpty(),
            cacheKey = "story_${storyVid.id}",
            caption = storyVid.caption.orEmpty(),
            videoUrl = storyVid.mediaUrl,
            storagePath = storyVid.storagePath,
            onDismiss = { fullscreenStoryVideo = null },
            onShowSnackbar = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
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
            chatId = vidMsg.chatId.takeIf { it.isNotBlank() },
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

    val qrUser = peer?.username?.takeIf { it.isNotBlank() }
    if (showPeerQrDialog && qrUser != null) {
        QrProfileModalDialog(
            displayName = displayName,
            username = qrUser,
            onDismiss = { showPeerQrDialog = false },
        )
    }

    if (showFullscreenAvatar) {
        FullscreenAvatarViewerDialog(
            displayName = displayName,
            username = peer?.username,
            photoBase64 = peer?.visiblePhotoBase64(),
            photoUrl = peer?.visiblePhotoUrl(),
            colorIndex = peer?.avatarColorIndex?.toInt() ?: 0,
            badge = peer?.resolvedProfileBadge() ?: ProfileBadgePreset.NONE,
            frame = peer?.resolvedAvatarFrame() ?: AvatarFramePreset.CLASSIC,
            onDismiss = { showFullscreenAvatar = false },
        )
    }
}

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

                    // Quick Action Buttons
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
                                            text = if (activeActivityCount > 0) "$activeActivityCount فعالية / مهمة / إعلان نشط"
                                            else "تنظيم فعاليات وإعلانات ومهام مشتركة",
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

                    // Invite Code Card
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

                    // Group Member Permissions Card (Admin only for Groups)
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

                    // Members List Card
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
                                                } else Modifier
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
                                            } else null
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

                    // Shared Content Section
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

                    // Leave Group / Channel Button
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
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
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

@Composable
private fun ReportAbuseDialog(
    targetTitle: String,
    onDismiss: () -> Unit,
    onSubmit: (String) -> Unit,
) {
    val glass = LocalWesalColors.current
    var reason by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = glass.glassHigh,
        title = { Text("الإبلاغ عن «$targetTitle»") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("اذكر سبب البلاغ ليتم مراجعته:", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it.take(300) },
                    label = { Text("تفاصيل البلاغ") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = reason.isNotBlank(),
                onClick = { onSubmit(reason.trim()) },
            ) {
                Text("إرسال البلاغ", color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("إلغاء") }
        },
    )
}

@Composable
private fun ProfileQuickActionCard(
    icon: ImageVector,
    label: String,
    active: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val glass = LocalWesalColors.current
    Surface(
        modifier = modifier.defaultMinSize(minHeight = WesalDimens.TouchMin),
        shape = RoundedCornerShape(WesalDimens.RadiusMd),
        color = if (active) MaterialTheme.colorScheme.primary else glass.glassHigh,
        border = if (active) null else BorderStroke(WesalDimens.HairlineWidth, MaterialTheme.colorScheme.outlineVariant),
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp, horizontal = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SharedContentSection(
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    messages: List<Message>,
    mutualGroups: List<Chat>,
    currentUserId: String,
    playbackState: PlaybackState,
    onToggleAudio: (Message) -> Unit,
    onOpenGroupChat: (String) -> Unit,
    onOpenImage: (Message) -> Unit,
    onOpenVideo: (Message) -> Unit,
    includeMutualGroups: Boolean = true,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val glass = LocalWesalColors.current

    val tabs = if (includeMutualGroups) {
        listOf("الصوتيات", "الروابط", "المجموعات")
    } else {
        listOf("الصوتيات", "الروابط")
    }

    val photoMsgs = remember(messages) {
        messages.filter {
            !it.deleted && it.resolvedType() == MessageType.IMAGE &&
                (!it.thumbnailUrl.isNullOrBlank() || !it.mediaUrl.isNullOrBlank() || !it.mediaBase64.isNullOrBlank() || !it.storagePath.isNullOrBlank())
        }
    }
    val videoMsgs = remember(messages) {
        messages.filter {
            !it.deleted && it.resolvedType() == MessageType.VIDEO &&
                (!it.mediaUrl.isNullOrBlank() || !it.mediaBase64.isNullOrBlank() || !it.storagePath.isNullOrBlank())
        }
    }
    val fileMsgs = remember(messages) {
        messages.filter { !it.deleted && it.resolvedType() == MessageType.FILE }
    }
    val audioMsgs = remember(messages) {
        messages.filter {
            !it.deleted && it.resolvedType() == MessageType.AUDIO &&
                (!it.mediaUrl.isNullOrBlank() || !it.mediaBase64.isNullOrBlank() || !it.storagePath.isNullOrBlank())
        }
    }
    val linkMsgs = remember(messages) {
        val urlRegex = Regex("https?://\\S+")
        messages.filter { !it.deleted && urlRegex.containsMatchIn(it.text) }
    }

    FrostedGlassSurface(
        shape = RoundedCornerShape(WesalDimens.RadiusLg),
        containerColor = glass.glassHigh,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                itemsIndexed(tabs) { idx, title ->
                    val sel = selectedTab == idx
                    Surface(
                        shape = RoundedCornerShape(WesalDimens.RadiusSm),
                        color = if (sel) MaterialTheme.colorScheme.primaryContainer else glass.surfaceTierInner,
                        onClick = { onSelectTab(idx) },
                        modifier = Modifier.defaultMinSize(minHeight = 40.dp),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(vertical = 8.dp, horizontal = 14.dp),
                        ) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (sel) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Medium,
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            val mappedTab = when (selectedTab.coerceIn(0, tabs.lastIndex)) {
                0 -> 3
                1 -> 4
                else -> 5
            }
            when (mappedTab) {
                0 -> {
                    if (photoMsgs.isEmpty()) {
                        EmptySharedLabel("لا توجد صور مشتركة في هذه المحادثة بعد.")
                    } else {
                        val rows = photoMsgs.chunked(3)
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            rows.forEach { rowMsgs ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    rowMsgs.forEach { msg ->
                                        val remoteThumb = msg.thumbnailUrl?.takeIf { it.isNotBlank() }
                                            ?: msg.mediaUrl?.takeIf { it.isNotBlank() }
                                        val remoteThumbPath = msg.thumbnailStoragePath?.takeIf { it.isNotBlank() }
                                            ?: msg.storagePath?.takeIf { it.isNotBlank() }
                                        val inlinePhotoB64 = if (remoteThumb == null && remoteThumbPath == null) msg.mediaBase64 else null
                                        val bmp by produceState(
                                            initialValue = MediaCompressor.getCachedBitmap(inlinePhotoB64),
                                            inlinePhotoB64,
                                        ) {
                                            value = MediaCompressor.decodeBase64ToBitmapAsync(inlinePhotoB64)
                                        }
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .aspectRatio(1f)
                                                .clip(RoundedCornerShape(14.dp))
                                                .background(glass.glassLow)
                                                .clickable { onOpenImage(msg) },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            val readyBmp = bmp
                                            if (remoteThumb != null || remoteThumbPath != null) {
                                                SupabaseStorageAsyncImage(
                                                    mediaUrl = remoteThumb,
                                                    storagePath = remoteThumbPath,
                                                    contentDescription = "صورة مشتركة",
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize(),
                                                    chatId = msg.chatId,
                                                    messageId = msg.effectiveMessageId(),
                                                )
                                            } else if (readyBmp != null) {
                                                Image(
                                                    bitmap = readyBmp.asImageBitmap(),
                                                    contentDescription = "صورة مشتركة",
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize(),
                                                )
                                            }
                                        }
                                    }
                                    repeat(3 - rowMsgs.size) { Spacer(modifier = Modifier.weight(1f)) }
                                }
                            }
                        }
                    }
                }
                1 -> {
                    if (videoMsgs.isEmpty()) {
                        EmptySharedLabel("لا توجد مقاطع فيديو مشتركة بعد.")
                    } else {
                        val rows = videoMsgs.chunked(2)
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            rows.forEach { rowMsgs ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    rowMsgs.forEach { vid ->
                                        val remoteThumb = vid.thumbnailUrl?.takeIf { it.isNotBlank() }
                                        val remoteThumbPath = vid.thumbnailStoragePath?.takeIf { it.isNotBlank() }
                                        val thumb by produceState(
                                            initialValue = MediaCompressor.getCachedBitmap(vid.thumbnailBase64),
                                            vid.thumbnailBase64,
                                        ) {
                                            value = MediaCompressor.decodeBase64ToBitmapAsync(vid.thumbnailBase64)
                                        }
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .aspectRatio(1.25f)
                                                .clip(RoundedCornerShape(14.dp))
                                                .background(Color(0xFF1E293B))
                                                .clickable { onOpenVideo(vid) },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            val readyThumb = thumb
                                            if (readyThumb != null) {
                                                Image(
                                                    bitmap = readyThumb.asImageBitmap(),
                                                    contentDescription = "فيديو مشترك",
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize(),
                                                )
                                            } else if (remoteThumb != null || remoteThumbPath != null) {
                                                SupabaseStorageAsyncImage(
                                                    mediaUrl = remoteThumb,
                                                    storagePath = remoteThumbPath,
                                                    contentDescription = "فيديو مشترك",
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize(),
                                                    chatId = vid.chatId,
                                                    messageId = vid.effectiveMessageId(),
                                                )
                                            }
                                            Icon(Icons.Rounded.PlayArrow, contentDescription = "تشغيل", tint = Color.White, modifier = Modifier.size(34.dp))
                                        }
                                    }
                                    if (rowMsgs.size == 1) Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
                2 -> {
                    if (fileMsgs.isEmpty()) {
                        EmptySharedLabel("لا توجد ملفات مشتركة بعد.")
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            fileMsgs.forEach { file ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable {
                                            scope.launch {
                                                val intentRes = ChatMediaManager.resolveAndBuildOpenFileIntent(context, file)
                                                intentRes.onSuccess { openIntent ->
                                                    runCatching { context.startActivity(openIntent) }
                                                }
                                            }
                                        }
                                        .padding(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Description,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(22.dp),
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(file.fileName ?: "مستند", style = MaterialTheme.typography.titleSmall, maxLines = 1)
                                        Text(formatFileSize(file.fileSizeBytes), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
                3 -> {
                    if (audioMsgs.isEmpty()) {
                        EmptySharedLabel("لا توجد رسائل صوتية مشتركة بعد.")
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            audioMsgs.forEach { audio ->
                                val isPlayingThis = (playbackState.playingMessageId == audio.effectiveMessageId() ||
                                    playbackState.playingMessageId == audio.id) && playbackState.isPlaying
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(WesalDimens.RadiusMd))
                                        .clickable { onToggleAudio(audio) }
                                        .padding(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Icon(
                                        imageVector = if (isPlayingThis) Icons.Rounded.Pause else Icons.Rounded.GraphicEq,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(22.dp),
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("رسالة صوتية من ${audio.senderName}", style = MaterialTheme.typography.titleSmall, maxLines = 1)
                                        Text(formatDurationMillis(audio.durationMs ?: 0L), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
                4 -> {
                    if (linkMsgs.isEmpty()) {
                        EmptySharedLabel("لا توجد روابط مشتركة في هذه المحادثة.")
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            linkMsgs.forEach { msg ->
                                Row(
                                    modifier = Modifier.padding(6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Link,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Text(
                                        text = msg.text,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
                5 -> {
                    if (mutualGroups.isEmpty()) {
                        EmptySharedLabel("لا توجد مجموعات مشتركة.")
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            mutualGroups.forEach { grp ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable { onOpenGroupChat(grp.id) }
                                        .padding(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    WesalAvatar(name = grp.displayTitle(currentUserId), size = 44.dp, isGroup = true)
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Text(grp.displayTitle(currentUserId), style = MaterialTheme.typography.titleSmall)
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
private fun EmptySharedLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(12.dp),
    )
}
