/**
 * Contact profile screen displaying peer bio, active stories, links, mutual groups,
 * shared content tabs, and call/chat/safety actions.
 */
package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.PersonAddAlt1
import androidx.compose.material.icons.rounded.PersonRemove
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Report
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import com.example.data.media.MediaCompressor
import com.example.data.media.VoiceNoteManager
import com.example.data.model.AvatarFramePreset
import com.example.data.model.CallType
import com.example.data.model.Message
import com.example.data.model.ProfileBadgePreset
import com.example.data.model.StatusItem
import com.example.ui.components.AuroraGlassBackground
import com.example.ui.components.FrostedGlassSurface
import com.example.ui.components.FullscreenAvatarViewerDialog
import com.example.ui.components.FullscreenVideoPlayerDialog
import com.example.ui.components.SegmentedStatusRing
import com.example.ui.components.TopBarOverflowAction
import com.example.ui.components.WesalAvatar
import com.example.ui.components.WesalProfileBadgeIcon
import com.example.ui.components.WesalSubScreenTopBar
import com.example.ui.components.ZoomableFullscreenImageDialog
import com.example.ui.components.formatLastSeen
import com.example.ui.components.wesalInteractiveTilt
import com.example.ui.theme.LocalWesalColors
import com.example.ui.theme.WesalDimens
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
    var fullscreenStoryVideo by remember { mutableStateOf<StatusItem?>(null) }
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
                                        color = if (currentPeer?.online == true && currentPeer.showOnlineStatus) {
                                            glass.onlinePulse
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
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

                    item {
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
                                    onClick = { viewModel.startCall(CallType.AUDIO, onStartCall) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("profile_audio_call_button"),
                                )
                                ProfileQuickActionCard(
                                    icon = Icons.Rounded.Videocam,
                                    label = "مكالمة فيديو",
                                    onClick = { viewModel.startCall(CallType.VIDEO, onStartCall) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("profile_video_call_button"),
                                )
                            }
                        }
                    }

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
