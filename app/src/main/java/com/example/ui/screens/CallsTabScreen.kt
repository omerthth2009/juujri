package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.automirrored.rounded.CallMade
import androidx.compose.material.icons.automirrored.rounded.CallMissed
import androidx.compose.material.icons.automirrored.rounded.CallReceived
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Contacts
import androidx.compose.material.icons.rounded.PersonAddAlt1
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.model.AvatarFramePreset
import com.example.data.model.CallRecord
import com.example.data.model.CallType
import com.example.data.model.DirectoryUser
import com.example.data.model.UiState
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.GlassSkeletonList
import com.example.ui.components.TopBarOverflowAction
import com.example.ui.components.WesalAvatar
import com.example.ui.components.WesalFilterPill
import com.example.ui.components.WesalPanel
import com.example.ui.components.WesalPrimaryButton
import com.example.ui.components.WesalSectionHeader
import com.example.ui.components.WesalSectionTopBar
import com.example.ui.components.formatChatListTime
import com.example.ui.components.formatDurationSeconds
import com.example.ui.theme.WesalDimens
import com.example.ui.theme.WesalThemeTokens
import com.example.ui.viewmodel.CallFilter
import com.example.ui.viewmodel.CallsViewModel
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CallsTabScreen(
    viewModel: CallsViewModel,
    onOpenCall: (String) -> Unit,
    onOpenContactInfo: (String) -> Unit,
    onOpenContacts: () -> Unit,
    bottomPadding: Dp,
    newCallTrigger: Int = 0,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val tokens = WesalThemeTokens.colors
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val filteredCallsState by viewModel.filteredCallsState.collectAsStateWithLifecycle()
    val selectedFilter by viewModel.selectedFilter.collectAsStateWithLifecycle()
    val contacts by viewModel.contacts.collectAsStateWithLifecycle()
    val directoryMap by viewModel.directoryMap.collectAsStateWithLifecycle()

    var showNewCallSheet by remember { mutableStateOf(false) }
    var searchExpanded by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var pendingCallRequest by remember { mutableStateOf<Triple<String, String, CallType>?>(null) }

    val callPermissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
        onResult = { result ->
            val pending = pendingCallRequest
            pendingCallRequest = null
            val hasMic = result[Manifest.permission.RECORD_AUDIO] == true ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            val hasCam = result[Manifest.permission.CAMERA] == true ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
            if (pending != null) {
                val (calleeId, calleeName, callType) = pending
                if (!hasMic) {
                    scope.launch {
                        snackbarHostState.showSnackbar("يرجى منح صلاحية الميكروفون لإجراء المكالمة")
                    }
                } else if (callType == CallType.VIDEO && !hasCam) {
                    scope.launch {
                        snackbarHostState.showSnackbar("يرجى منح صلاحية الكاميرا لإجراء مكالمة فيديو")
                    }
                } else {
                    viewModel.startCallWithPeer(calleeId, calleeName, callType, onOpenCall)
                }
            }
        }
    )

    fun launchCallWithPermissionCheck(calleeId: String, calleeName: String, callType: CallType) {
        val hasMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        val hasCam = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        if (hasMic && (callType != CallType.VIDEO || hasCam)) {
            viewModel.startCallWithPeer(calleeId, calleeName, callType, onOpenCall)
        } else {
            pendingCallRequest = Triple(calleeId, calleeName, callType)
            val perms = if (callType == CallType.VIDEO) {
                arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA)
            } else {
                arrayOf(Manifest.permission.RECORD_AUDIO)
            }
            callPermissionsLauncher.launch(perms)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    LaunchedEffect(newCallTrigger) {
        if (newCallTrigger > 0) {
            showNewCallSheet = true
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            WesalSectionTopBar(
                title = stringResource(id = R.string.tab_calls),
                searchEnabled = true,
                isSearchExpanded = searchExpanded,
                onSearchExpandedChange = { expanded ->
                    searchExpanded = expanded
                    if (!expanded) searchQuery = ""
                },
                searchQuery = searchQuery,
                onSearchQueryChange = { searchQuery = it },
                searchPlaceholder = "بحث في سجل المكالمات…",
                searchTestTag = "calls_search_input",
                overflowActions = listOf(
                    TopBarOverflowAction(
                        label = "مكالمة جديدة",
                        icon = Icons.Rounded.Call,
                    ) { showNewCallSheet = true },
                    TopBarOverflowAction(
                        label = "جهات الاتصال",
                        icon = Icons.Rounded.Contacts,
                    ) { onOpenContacts() },
                ),
            )

            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(CallFilter.entries, key = { it.name }) { filter ->
                    WesalFilterPill(
                        label = filter.labelAr,
                        selected = selectedFilter == filter,
                        onClick = { viewModel.selectFilter(filter) },
                        modifier = Modifier.testTag("call_filter_${filter.name.lowercase()}"),
                    )
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.TopCenter,
            ) {
                when (val state = filteredCallsState) {
                    UiState.Loading -> {
                        GlassSkeletonList(
                            count = 6,
                            modifier = Modifier
                                .widthIn(max = WesalDimens.MaxContentWidth)
                                .fillMaxSize()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                    }

                    is UiState.Error -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            EmptyStatePanel(
                                icon = Icons.Rounded.Call,
                                title = "تعذر تحميل المكالمات",
                                subtitle = state.message,
                                isError = true,
                            )
                        }
                    }

                    is UiState.Success -> {
                        val queryNorm = searchQuery.trim().lowercase()
                        val items = remember(state.data, queryNorm, directoryMap, viewModel.currentUserId) {
                            if (queryNorm.isEmpty()) {
                                state.data
                            } else {
                                state.data.filter { call ->
                                    val isOutgoing = call.callerId == viewModel.currentUserId
                                    val peerId = if (isOutgoing) call.calleeId else call.callerId
                                    val peerName = directoryMap[peerId]?.displayName
                                        ?: if (call.groupCall) call.chatTitle else if (isOutgoing) call.calleeName else call.callerName
                                    val peerUser = directoryMap[peerId]?.username.orEmpty()
                                    peerName.lowercase().contains(queryNorm) ||
                                        peerUser.lowercase().contains(queryNorm)
                                }
                            }
                        }

                        if (items.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 24.dp, vertical = 20.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(14.dp),
                                    modifier = Modifier.widthIn(max = 380.dp),
                                ) {
                                    EmptyStatePanel(
                                        icon = Icons.Rounded.Call,
                                        title = if (queryNorm.isNotEmpty()) "لا توجد مكالمات مطابقة" else "لا توجد مكالمات بعد",
                                        subtitle = "ابدأ مكالمة صوتية أو مرئية آمنة مع أي من جهات اتصالك عبر وصال.",
                                    )
                                    WesalPrimaryButton(
                                        text = "بدء مكالمة جديدة",
                                        onClick = { showNewCallSheet = true },
                                        modifier = Modifier.testTag("calls_empty_new_call_button"),
                                    )
                                    TextButton(
                                        onClick = onOpenContacts,
                                        modifier = Modifier.testTag("calls_empty_contacts_button"),
                                    ) {
                                        Icon(Icons.Rounded.PersonAddAlt1, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("إضافة جهة اتصال عبر @username")
                                    }
                                }
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier
                                    .widthIn(max = WesalDimens.MaxContentWidth)
                                    .fillMaxSize(),
                                contentPadding = PaddingValues(
                                    start = 16.dp,
                                    end = 16.dp,
                                    top = 4.dp,
                                    bottom = bottomPadding + 88.dp,
                                ),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                item(key = "calls_section_header") {
                                    WesalSectionHeader(
                                        title = "سجل المكالمات (${items.size})",
                                    )
                                }
                                items(items, key = { it.id }) { call ->
                                    val isOutgoing = call.callerId == viewModel.currentUserId
                                    val peerId = if (isOutgoing) call.calleeId else call.callerId
                                    val peerDir = directoryMap[peerId]
                                    val peerName = when {
                                        call.groupCall -> call.chatTitle.ifBlank { call.calleeName.ifBlank { "مكالمة جماعية" } }
                                        !peerDir?.displayName.isNullOrBlank() -> peerDir?.displayName.orEmpty()
                                        isOutgoing -> call.calleeName.ifBlank { "مستخدم وصال" }
                                        else -> call.callerName.ifBlank { "مستخدم وصال" }
                                    }
                                    val reducedMotion = com.example.ui.theme.LocalWesalReducedMotion.current
                                    androidx.compose.foundation.layout.Box(
                                        modifier = Modifier.animateItem(
                                            fadeInSpec = com.example.ui.theme.WesalMotion.itemFadeInSpec(reducedMotion),
                                            placementSpec = com.example.ui.theme.WesalMotion.itemPlacementSpec(reducedMotion),
                                            fadeOutSpec = com.example.ui.theme.WesalMotion.itemFadeOutSpec(reducedMotion),
                                        ),
                                    ) {
                                        CallHistoryCard(
                                            call = call,
                                            peerName = peerName,
                                            peerDir = peerDir,
                                            isOutgoing = isOutgoing,
                                            onOpenProfile = {
                                                if (!call.groupCall && peerId.isNotBlank()) {
                                                    onOpenContactInfo(peerId)
                                                }
                                            },
                                            onJoinOngoing = { onOpenCall(call.id) },
                                            onAudioCallback = {
                                                if (peerId.isNotBlank() && !call.groupCall) {
                                                    launchCallWithPermissionCheck(peerId, peerName, CallType.AUDIO)
                                                }
                                            },
                                            onVideoCallback = {
                                                if (peerId.isNotBlank() && !call.groupCall) {
                                                    launchCallWithPermissionCheck(peerId, peerName, CallType.VIDEO)
                                                }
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

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = bottomPadding + 12.dp, start = 16.dp, end = 16.dp),
        )
    }

    if (showNewCallSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showNewCallSheet = false },
            sheetState = sheetState,
            containerColor = tokens.surfaceElevated,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "بدء مكالمة جديدة",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = tokens.inkPrimary,
                    )
                    TextButton(
                        onClick = {
                            showNewCallSheet = false
                            onOpenContacts()
                        },
                        modifier = Modifier.testTag("new_call_open_contacts_button"),
                    ) {
                        Icon(Icons.Rounded.PersonAddAlt1, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("إضافة عبر @username")
                    }
                }

                if (contacts.isEmpty()) {
                    EmptyStatePanel(
                        icon = Icons.Rounded.Contacts,
                        title = "لا توجد جهات اتصال متاحة",
                        subtitle = "أضف صديقاً باستخدام @username أولاً لبدء مكالمة صوتية أو مرئية.",
                    )
                    WesalPrimaryButton(
                        text = "فتح جهات الاتصال",
                        onClick = {
                            showNewCallSheet = false
                            onOpenContacts()
                        },
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(340.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(contacts, key = { it.uid }) { peer ->
                            WesalPanel(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("new_call_contact_${peer.uid}"),
                                elevation = 0.dp,
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    WesalAvatar(
                                        name = peer.displayName,
                                        colorIndex = peer.avatarColorIndex.toInt(),
                                        size = 44.dp,
                                        online = peer.online && peer.showOnlineStatus,
                                        photoBase64 = peer.visiblePhotoBase64(),
                                        photoUrl = peer.visiblePhotoUrl(),
                                        framePreset = AvatarFramePreset.fromRaw(peer.avatarFrame),
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = peer.displayName.ifBlank { "مستخدم وصال" },
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = tokens.inkPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        peer.username?.takeIf { it.isNotBlank() }?.let { uname ->
                                            Text(
                                                text = "@$uname",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = tokens.accentInk,
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = {
                                            showNewCallSheet = false
                                            launchCallWithPermissionCheck(peer.uid, peer.displayName, CallType.AUDIO)
                                        },
                                        modifier = Modifier
                                            .size(48.dp)
                                            .testTag("new_call_audio_${peer.uid}"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Call,
                                            contentDescription = "مكالمة صوتية",
                                            tint = tokens.accentInk,
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            showNewCallSheet = false
                                            launchCallWithPermissionCheck(peer.uid, peer.displayName, CallType.VIDEO)
                                        },
                                        modifier = Modifier
                                            .size(48.dp)
                                            .testTag("new_call_video_${peer.uid}"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Videocam,
                                            contentDescription = "مكالمة فيديو",
                                            tint = tokens.accentInk,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun CallHistoryCard(
    call: CallRecord,
    peerName: String,
    peerDir: DirectoryUser?,
    isOutgoing: Boolean,
    onOpenProfile: () -> Unit,
    onJoinOngoing: () -> Unit,
    onAudioCallback: () -> Unit,
    onVideoCallback: () -> Unit,
) {
    val tokens = WesalThemeTokens.colors
    val status = call.resolvedStatus()
    val isMissed = status.isMissedOrRejected()
    val isOngoing = status.isOngoing()
    val callType = call.resolvedCallType()
    val statusColor = when {
        isOngoing -> tokens.statusSuccess
        isMissed -> tokens.statusError
        else -> tokens.inkSecondary
    }
    val directionIcon = when {
        isMissed && !isOutgoing -> Icons.AutoMirrored.Rounded.CallMissed
        isOutgoing -> Icons.AutoMirrored.Rounded.CallMade
        else -> Icons.AutoMirrored.Rounded.CallReceived
    }

    WesalPanel(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = isOngoing || !call.groupCall) {
                if (isOngoing) onJoinOngoing() else onOpenProfile()
            }
            .testTag("call_history_item_${call.id}"),
        elevation = 0.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            WesalAvatar(
                name = peerName,
                colorIndex = peerDir?.avatarColorIndex?.toInt() ?: 0,
                size = 48.dp,
                online = peerDir?.online == true && peerDir.showOnlineStatus,
                photoBase64 = peerDir?.visiblePhotoBase64(),
                photoUrl = peerDir?.visiblePhotoUrl(),
                isGroup = call.groupCall,
                framePreset = AvatarFramePreset.fromRaw(peerDir?.avatarFrame),
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = peerName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isMissed) tokens.statusError else tokens.inkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (isOngoing) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = tokens.statusSuccess.copy(alpha = 0.14f),
                            border = BorderStroke(0.8.dp, tokens.statusSuccess.copy(alpha = 0.35f)),
                        ) {
                            Text(
                                text = "جارية",
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.statusSuccess,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = directionIcon,
                        contentDescription = null,
                        tint = statusColor,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = buildString {
                            append(status.labelAr)
                            if (call.durationSeconds > 0L) {
                                append(" • ")
                                append(formatDurationSeconds(call.durationSeconds))
                            }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = statusColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Text(
                    text = formatChatListTime(call.createdAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.inkMuted,
                )
            }

            if (!call.groupCall) {
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    IconButton(
                        onClick = if (isOngoing) onJoinOngoing else onAudioCallback,
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .clip(CircleShape)
                            .background(tokens.accentSoft.copy(alpha = 0.45f))
                            .testTag("call_item_audio_${call.id}"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Call,
                            contentDescription = "اتصال صوتي",
                            tint = tokens.accentInk,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    if (callType == CallType.VIDEO || !isOngoing) {
                        IconButton(
                            onClick = if (isOngoing) onJoinOngoing else onVideoCallback,
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .clip(CircleShape)
                                .testTag("call_item_video_${call.id}"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Videocam,
                                contentDescription = "اتصال فيديو",
                                tint = tokens.accentInk,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
