package com.example.ui.screens

import android.content.Intent
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AlternateEmail
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PersonAddAlt1
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material.icons.rounded.PersonRemove
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.media.ApkShareHelper
import com.example.data.model.ChatType
import com.example.data.model.ContactRequest
import com.example.data.model.DirectoryUser
import com.example.data.model.UsernameLookupState
import com.example.data.model.UsernamePolicy
import com.example.ui.components.AuroraGlassBackground
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.FrostedGlassSurface
import com.example.ui.components.TopBarOverflowAction
import com.example.ui.components.WesalActionIconButton
import com.example.ui.components.WesalAvatar
import com.example.ui.components.WesalLottieLoadingIndicator
import com.example.ui.components.WesalProfileBadgeIcon
import com.example.ui.components.WesalSectionTopBar
import com.example.ui.theme.LocalWesalColors
import com.example.ui.theme.WesalDimens
import com.example.ui.viewmodel.HomeViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class ContactsTabFilter {
    ALL,
    SAVED,
    REQUESTS,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContactsScreen(
    viewModel: HomeViewModel,
    onBack: () -> Unit,
    onOpenChat: (String) -> Unit,
    onOpenContactInfo: (String) -> Unit,
    onOpenNewGroup: () -> Unit = {},
    onOpenChannels: () -> Unit = {},
    onOpenQrIdentity: () -> Unit = {},
    onOpenQrScanner: () -> Unit = {},
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val glass = LocalWesalColors.current
    val appName = stringResource(id = R.string.app_name)
    val shareFailedFallback = stringResource(id = R.string.share_app_apk_failed)

    val directoryState by viewModel.directoryUsers.collectAsStateWithLifecycle()
    val directoryMap by viewModel.directoryMap.collectAsStateWithLifecycle()
    val allChats by viewModel.allChats.collectAsStateWithLifecycle()
    val profile by viewModel.currentUserProfile.collectAsStateWithLifecycle()
    val savedContacts by viewModel.savedContacts.collectAsStateWithLifecycle()
    val acceptedContacts by viewModel.acceptedContacts.collectAsStateWithLifecycle()
    val incomingRequests by viewModel.incomingContactRequests.collectAsStateWithLifecycle()
    val outgoingRequests by viewModel.outgoingContactRequests.collectAsStateWithLifecycle()
    val usernameLookupState by viewModel.usernameLookupState.collectAsStateWithLifecycle()

    var searchExpanded by rememberSaveable(viewModel.currentUserId) { mutableStateOf(false) }
    var searchQuery by rememberSaveable(viewModel.currentUserId) { mutableStateOf("") }
    var exactUsernameQuery by rememberSaveable(viewModel.currentUserId) { mutableStateOf("") }
    var showAddByUsernamePanel by rememberSaveable(viewModel.currentUserId) { mutableStateOf(false) }
    var activeFilter by rememberSaveable(viewModel.currentUserId) { mutableStateOf(ContactsTabFilter.ALL) }
    var showBlockedSheet by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.events.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    LaunchedEffect(exactUsernameQuery) {
        val trimmed = exactUsernameQuery.trim()
        val cleaned = UsernamePolicy.normalizeInput(trimmed)
        if (cleaned.isEmpty()) {
            if (!searchExpanded || !UsernamePolicy.looksLikeUsernameQuery(searchQuery)) {
                viewModel.clearUsernameLookup()
            }
            return@LaunchedEffect
        }
        if (UsernamePolicy.looksLikeUsernameQuery("@$cleaned")) {
            delay(320L)
            viewModel.lookupUserByUsername("@$cleaned")
        }
    }

    LaunchedEffect(searchExpanded, searchQuery) {
        if (exactUsernameQuery.isNotBlank()) return@LaunchedEffect
        val q = searchQuery.trim()
        val shouldLookup = searchExpanded && q.isNotEmpty() && UsernamePolicy.looksLikeUsernameQuery(q)
        if (!shouldLookup) {
            viewModel.clearUsernameLookup()
        } else {
            delay(320L)
            viewModel.lookupUserByUsername(q)
        }
    }

    BackHandler(onBack = {
        if (searchExpanded) {
            searchQuery = ""
            searchExpanded = false
        } else {
            onBack()
        }
    })

    val blockedIds = profile?.blockedUserIds?.toSet() ?: emptySet()
    val savedIds = (acceptedContacts.map { it.uid } + (profile?.savedContactIds ?: emptyList())).toSet()
    val incomingByUid = remember(incomingRequests) { incomingRequests.associateBy { it.fromUid } }
    val outgoingByUid = remember(outgoingRequests) { outgoingRequests.associateBy { it.toUid } }

    fun handleContactToggle(peer: DirectoryUser) {
        val incoming = incomingByUid[peer.uid]
        val outgoing = outgoingByUid[peer.uid]
        when {
            peer.uid in savedIds -> {
                if (acceptedContacts.any { it.uid == peer.uid }) {
                    viewModel.removeContact(peer.uid)
                } else {
                    viewModel.toggleSavedContact(peer.uid)
                }
            }
            incoming != null -> viewModel.acceptContactRequest(incoming)
            outgoing != null -> viewModel.cancelContactRequest(outgoing.id)
            else -> viewModel.sendContactRequest(peer)
        }
    }

    val recentConversationPeers = remember(allChats, directoryMap, blockedIds) {
        allChats
            .asSequence()
            .filter { it.resolvedType() == ChatType.DIRECT }
            .mapNotNull { chat ->
                val peerId = chat.peerId(viewModel.currentUserId) ?: return@mapNotNull null
                if (peerId in blockedIds) return@mapNotNull null
                directoryMap[peerId] ?: DirectoryUser(
                    uid = peerId,
                    displayName = chat.participantNames[peerId]?.takeIf { it.isNotBlank() } ?: "مستخدم وصال",
                )
            }
            .distinctBy { it.uid }
            .take(10)
            .toList()
    }

    fun shareMyUsername(username: String) {
        val shareText = "ابحث عني في $appName: @$username"
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, shareText)
        }
        val chooser = Intent.createChooser(intent, "مشاركة معرّفك على $appName").apply {
            if (context !is android.app.Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        runCatching { context.startActivity(chooser) }
            .onFailure {
                scope.launch { snackbarHostState.showSnackbar("لا يوجد تطبيق متاح للمشاركة") }
            }
    }

    AuroraGlassBackground {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onBackground,
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = innerPadding.calculateBottomPadding())
                    .navigationBarsPadding(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                WesalSectionTopBar(
                    title = "جهات الاتصال",
                    onBack = onBack,
                    searchEnabled = true,
                    isSearchExpanded = searchExpanded,
                    onSearchExpandedChange = { searchExpanded = it },
                    searchQuery = searchQuery,
                    onSearchQueryChange = { searchQuery = it },
                    searchPlaceholder = "بحث بالاسم أو @المعرّف…",
                    searchTestTag = "contacts_search_input",
                    actions = {
                        WesalActionIconButton(
                            icon = Icons.Rounded.PersonAddAlt1,
                            contentDescription = "إضافة جهة اتصال",
                            onClick = { showAddByUsernamePanel = !showAddByUsernamePanel },
                            modifier = Modifier.testTag("contacts_add_button"),
                        )
                    },
                    overflowActions = listOf(
                        TopBarOverflowAction("إضافة عبر @username", Icons.Rounded.PersonAddAlt1) {
                            showAddByUsernamePanel = true
                        },
                        TopBarOverflowAction(
                            label = if (blockedIds.isEmpty()) "جهات الاتصال المحظورة" else "جهات الاتصال المحظورة (${blockedIds.size})",
                            icon = Icons.Rounded.Block,
                        ) {
                            showBlockedSheet = true
                        },
                        TopBarOverflowAction("بطاقتي QR", Icons.Rounded.QrCode2, onClick = onOpenQrIdentity),
                        TopBarOverflowAction("مسح رمز QR", Icons.Rounded.QrCodeScanner, onClick = onOpenQrScanner),
                        TopBarOverflowAction("مجموعة جديدة", Icons.Rounded.GroupAdd, onClick = onOpenNewGroup),
                        TopBarOverflowAction("استكشاف القنوات", Icons.Rounded.Campaign, onClick = onOpenChannels),
                        TopBarOverflowAction("الرسائل المحفوظة", Icons.Rounded.Bookmark) {
                            viewModel.openSavedMessages(onOpenChat)
                        },
                        TopBarOverflowAction(stringResource(id = R.string.share_app_apk_short), Icons.Rounded.Share) {
                            scope.launch {
                                ApkShareHelper.shareAppApk(context).onFailure { err ->
                                    snackbarHostState.showSnackbar(
                                        err.localizedMessage ?: shareFailedFallback
                                    )
                                }
                            }
                        },
                    ),
                )

                val visibleIncoming = incomingRequests.filter { it.fromUid !in blockedIds }
                val visibleOutgoing = outgoingRequests.filter { it.toUid !in blockedIds }
                val totalRequestsCount = visibleIncoming.size + visibleOutgoing.size

                LazyRow(
                    modifier = Modifier
                        .widthIn(max = 720.dp)
                        .fillMaxWidth()
                        .testTag("contacts_filter_row"),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item {
                        val sel = activeFilter == ContactsTabFilter.ALL
                        FilterChip(
                            selected = sel,
                            onClick = { activeFilter = ContactsTabFilter.ALL },
                            label = {
                                Text(
                                    text = "الكل",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                )
                            },
                            shape = RoundedCornerShape(10.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ),
                            modifier = Modifier.testTag("contacts_filter_all"),
                        )
                    }
                    item {
                        val sel = activeFilter == ContactsTabFilter.SAVED
                        FilterChip(
                            selected = sel,
                            onClick = { activeFilter = ContactsTabFilter.SAVED },
                            label = {
                                Text(
                                    text = if (savedContacts.isEmpty()) "المحفوظون" else "المحفوظون (${savedContacts.size})",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                )
                            },
                            shape = RoundedCornerShape(10.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ),
                            modifier = Modifier.testTag("contacts_filter_saved"),
                        )
                    }
                    item {
                        val sel = activeFilter == ContactsTabFilter.REQUESTS
                        FilterChip(
                            selected = sel,
                            onClick = { activeFilter = ContactsTabFilter.REQUESTS },
                            label = {
                                Text(
                                    text = if (totalRequestsCount == 0) "طلبات التواصل" else "طلبات التواصل ($totalRequestsCount)",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                )
                            },
                            shape = RoundedCornerShape(10.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ),
                            modifier = Modifier.testTag("contacts_filter_requests"),
                        )
                    }
                }

                val q = searchQuery.trim().removePrefix("@").trim()
                val filteredSaved = remember(savedContacts, blockedIds, q) {
                    savedContacts.filter { user ->
                        user.uid !in blockedIds && (
                            q.isEmpty() ||
                                user.displayName.contains(q, ignoreCase = true) ||
                                user.searchName.contains(q, ignoreCase = true) ||
                                (user.username?.contains(q, ignoreCase = true) == true) ||
                                (user.normalizedUsername?.contains(q, ignoreCase = true) == true) ||
                                (user.searchUsername?.contains(q, ignoreCase = true) == true) ||
                                user.about.contains(q, ignoreCase = true)
                            )
                    }
                }
                val filteredRecentChats = remember(recentConversationPeers, blockedIds, q) {
                    recentConversationPeers.filter { user ->
                        user.uid !in blockedIds && (
                            q.isEmpty() ||
                                user.displayName.contains(q, ignoreCase = true) ||
                                user.searchName.contains(q, ignoreCase = true) ||
                                (user.username?.contains(q, ignoreCase = true) == true) ||
                                (user.normalizedUsername?.contains(q, ignoreCase = true) == true) ||
                                (user.searchUsername?.contains(q, ignoreCase = true) == true) ||
                                user.about.contains(q, ignoreCase = true)
                            )
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .widthIn(max = 720.dp)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // 1. My Username Identity Banner + Native Share
                    val myUsername = profile?.username?.takeIf { it.isNotBlank() }
                    if (myUsername != null) {
                        item(key = "my_username_share_card") {
                            Surface(
                                shape = RoundedCornerShape(WesalDimens.RadiusLg),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = if (glass.isDark) 0.36f else 0.55f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("share_my_username_card"),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(44.dp),
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Rounded.AlternateEmail,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onPrimary,
                                                modifier = Modifier.size(22.dp),
                                            )
                                        }
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "معرّفك الخاص على وصال",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        Text(
                                            text = "@$myUsername",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.ExtraBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    IconButton(
                                        onClick = onOpenQrIdentity,
                                        modifier = Modifier
                                            .size(WesalDimens.TouchMin)
                                            .testTag("contacts_my_qr_button"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.QrCode2,
                                            contentDescription = "عرض رمز QR",
                                            tint = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            clipboard.setText(AnnotatedString("@$myUsername"))
                                            scope.launch {
                                                snackbarHostState.showSnackbar("تم نسخ @$myUsername")
                                            }
                                        },
                                        modifier = Modifier
                                            .size(WesalDimens.TouchMin)
                                            .testTag("copy_my_username_button"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ContentCopy,
                                            contentDescription = "نسخ المعرّف",
                                            tint = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                    FilledTonalButton(
                                        onClick = { shareMyUsername(myUsername) },
                                        shape = RoundedCornerShape(WesalDimens.RadiusMd),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                        modifier = Modifier
                                            .defaultMinSize(minHeight = WesalDimens.TouchMin)
                                            .testTag("share_my_username_button"),
                                    ) {
                                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(5.dp))
                                        Text("مشاركة", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }

                    // 1b. Prominent always-visible CTA for @username contact discovery
                    if (!showAddByUsernamePanel && exactUsernameQuery.isBlank()) {
                        item(key = "prominent_add_contact_cta") {
                            FrostedGlassSurface(
                                shape = RoundedCornerShape(WesalDimens.RadiusLg),
                                containerColor = glass.glassHigh,
                                elevation = 0.dp,
                                onClick = { showAddByUsernamePanel = true },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("contacts_prominent_add_button"),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                        modifier = Modifier.size(44.dp),
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Rounded.PersonAddAlt1,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(22.dp),
                                            )
                                        }
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "إضافة جهة اتصال عبر @username",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        Text(
                                            text = "ابحث بالمعرّف الدقيق لإرسال طلب تواصل أو بدء محادثة فوراً",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    IconButton(
                                        onClick = onOpenQrScanner,
                                        modifier = Modifier
                                            .size(WesalDimens.TouchMin)
                                            .testTag("contacts_cta_qr_scan_button"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.QrCodeScanner,
                                            contentDescription = "مسح رمز QR",
                                            tint = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // 2. Find People by Exact @username Card (expanded on action or when user enters query)
                    if (showAddByUsernamePanel || exactUsernameQuery.isNotBlank()) {
                        item(key = "find_by_username_card") {
                            FrostedGlassSurface(
                                shape = RoundedCornerShape(WesalDimens.RadiusLg),
                                containerColor = glass.glassHigh,
                                elevation = 0.dp,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.PersonAddAlt1,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(20.dp),
                                            )
                                            Text(
                                                text = "إضافة جهة اتصال عبر @username",
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                showAddByUsernamePanel = false
                                                exactUsernameQuery = ""
                                                viewModel.clearUsernameLookup()
                                            },
                                            modifier = Modifier.size(WesalDimens.TouchMin),
                                        ) {
                                            Icon(Icons.Rounded.Close, contentDescription = "إغلاق")
                                        }
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                            OutlinedTextField(
                                                value = exactUsernameQuery,
                                                onValueChange = { raw ->
                                                    exactUsernameQuery = raw
                                                        .removePrefix("@")
                                                        .replace(" ", "")
                                                        .take(UsernamePolicy.MAX_LENGTH)
                                                },
                                                placeholder = { Text("ahmed_iraq") },
                                                prefix = {
                                                    Text(
                                                        text = "@",
                                                        color = MaterialTheme.colorScheme.primary,
                                                        fontWeight = FontWeight.Bold,
                                                    )
                                                },
                                                trailingIcon = {
                                                    if (exactUsernameQuery.isNotEmpty()) {
                                                        IconButton(
                                                            onClick = {
                                                                exactUsernameQuery = ""
                                                                viewModel.clearUsernameLookup()
                                                            },
                                                        ) {
                                                            Icon(Icons.Rounded.Close, contentDescription = "مسح")
                                                        }
                                                    }
                                                },
                                                singleLine = true,
                                                keyboardOptions = KeyboardOptions(
                                                    keyboardType = KeyboardType.Ascii,
                                                    imeAction = ImeAction.Search,
                                                ),
                                                keyboardActions = KeyboardActions(
                                                    onSearch = {
                                                        viewModel.lookupUserByUsername(exactUsernameQuery, forceRetry = true)
                                                    }
                                                ),
                                                shape = RoundedCornerShape(14.dp),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .testTag("find_username_input"),
                                            )
                                        }
                                        Button(
                                            onClick = {
                                                viewModel.lookupUserByUsername(exactUsernameQuery, forceRetry = true)
                                            },
                                            enabled = exactUsernameQuery.isNotBlank(),
                                            shape = RoundedCornerShape(14.dp),
                                            modifier = Modifier
                                                .defaultMinSize(minHeight = 52.dp)
                                                .testTag("find_username_submit_button"),
                                        ) {
                                            Text("بحث")
                                        }
                                    }

                                    UsernameLookupResultPanel(
                                        state = usernameLookupState,
                                        currentUserId = viewModel.currentUserId,
                                        savedIds = savedIds,
                                        incomingByUid = incomingByUid,
                                        outgoingByUid = outgoingByUid,
                                        blockedIds = blockedIds,
                                        onOpenProfile = { peer -> onOpenContactInfo(peer.uid) },
                                        onStartChat = { peer -> viewModel.startDirectChat(peer, onOpenChat) },
                                        onToggleSave = { peer -> handleContactToggle(peer) },
                                        onRetry = {
                                            viewModel.lookupUserByUsername(exactUsernameQuery, forceRetry = true)
                                        },
                                    )
                                }
                            }
                        }
                    }

                    // 2b. Incoming Contact Requests
                    if (activeFilter != ContactsTabFilter.SAVED && visibleIncoming.isNotEmpty()) {
                        item(key = "header_incoming_requests") {
                            ContactsSectionHeader("طلبات التواصل الواردة (${visibleIncoming.size})")
                        }
                        items(visibleIncoming, key = { "incoming_req_${it.id}" }) { req ->
                            FrostedGlassSurface(
                                shape = RoundedCornerShape(WesalDimens.RadiusLg),
                                containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f),
                                elevation = 0.dp,
                                onClick = { onOpenContactInfo(req.fromUid) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("incoming_contact_request_${req.id}"),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    WesalAvatar(
                                        name = req.fromName,
                                        size = 46.dp,
                                        photoBase64 = directoryMap[req.fromUid]?.visiblePhotoBase64(),
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = req.fromName,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (!req.fromUsername.isNullOrBlank()) {
                                            Text(
                                                text = "@${req.fromUsername}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.primary,
                                            )
                                        }
                                    }
                                    FilledTonalButton(
                                        onClick = { viewModel.acceptContactRequest(req) },
                                        shape = RoundedCornerShape(WesalDimens.RadiusMd),
                                        modifier = Modifier
                                            .defaultMinSize(minHeight = WesalDimens.TouchMin)
                                            .testTag("accept_contact_request_${req.id}"),
                                    ) {
                                        Text("قبول")
                                    }
                                    OutlinedButton(
                                        onClick = { viewModel.rejectContactRequest(req.id) },
                                        shape = RoundedCornerShape(WesalDimens.RadiusMd),
                                        modifier = Modifier
                                            .defaultMinSize(minHeight = WesalDimens.TouchMin)
                                            .testTag("reject_contact_request_${req.id}"),
                                    ) {
                                        Text("رفض")
                                    }
                                }
                            }
                        }
                    }

                    // 2c. Pending Outgoing Contact Requests
                    if (activeFilter != ContactsTabFilter.SAVED && visibleOutgoing.isNotEmpty()) {
                        item(key = "header_outgoing_requests") {
                            ContactsSectionHeader("طلبات بانتظار الموافقة (${visibleOutgoing.size})")
                        }
                        items(visibleOutgoing, key = { "outgoing_req_${it.id}" }) { req ->
                            FrostedGlassSurface(
                                shape = RoundedCornerShape(WesalDimens.RadiusLg),
                                containerColor = glass.glassHigh,
                                elevation = 0.dp,
                                onClick = { onOpenContactInfo(req.toUid) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("outgoing_contact_request_${req.id}"),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    WesalAvatar(
                                        name = req.toName,
                                        size = 42.dp,
                                        photoBase64 = directoryMap[req.toUid]?.visiblePhotoBase64(),
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = req.toName,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = req.toUsername?.takeIf { it.isNotBlank() }?.let { "@$it • بانتظار القبول" }
                                                ?: "بانتظار قبول الطلب",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    TextButton(
                                        onClick = { viewModel.cancelContactRequest(req.id) },
                                        modifier = Modifier.testTag("cancel_contact_request_${req.id}"),
                                    ) {
                                        Text("إلغاء الطلب")
                                    }
                                }
                            }
                        }
                    }

                    if (activeFilter == ContactsTabFilter.REQUESTS && totalRequestsCount == 0) {
                        item(key = "requests_empty") {
                            EmptyStatePanel(
                                icon = Icons.Rounded.PersonAddAlt1,
                                title = "لا توجد طلبات تواصل",
                                subtitle = "أضف أصدقاء جدد عبر البحث بـ @username أو رمز QR.",
                                actionLabel = "إضافة عبر @username",
                                actionIcon = Icons.Rounded.PersonAddAlt1,
                                onActionClick = { showAddByUsernamePanel = true },
                            )
                        }
                    }

                    // 3. Saved Contacts
                    if (activeFilter != ContactsTabFilter.REQUESTS && filteredSaved.isNotEmpty()) {
                        item(key = "header_saved_contacts") {
                            ContactsSectionHeader("جهات الاتصال المحفوظة (${filteredSaved.size})")
                        }
                        items(filteredSaved, key = { "saved_${it.uid}" }) { peer ->
                            ContactPersonRowCard(
                                peer = peer,
                                isSaved = true,
                                onStartChat = { viewModel.startDirectChat(peer, onOpenChat) },
                                onOpenProfile = { onOpenContactInfo(peer.uid) },
                                onToggleSave = { handleContactToggle(peer) },
                            )
                        }
                    } else if (activeFilter == ContactsTabFilter.SAVED) {
                        item(key = "saved_empty") {
                            EmptyStatePanel(
                                icon = Icons.Rounded.Person,
                                title = "لا توجد جهات اتصال محفوظة",
                                subtitle = "ابحث عبر @username لحفظ جهات الاتصال المفضلة لديك.",
                                actionLabel = "إضافة جهة اتصال",
                                actionIcon = Icons.Rounded.PersonAddAlt1,
                                onActionClick = { showAddByUsernamePanel = true },
                            )
                        }
                    }

                    // 4. Recent Conversations
                    if (activeFilter == ContactsTabFilter.ALL && filteredRecentChats.isNotEmpty()) {
                        item(key = "header_recent_chats") {
                            ContactsSectionHeader("المحادثات الأخيرة (${filteredRecentChats.size})")
                        }
                        items(filteredRecentChats, key = { "recent_chat_${it.uid}" }) { peer ->
                            ContactPersonRowCard(
                                peer = peer,
                                isSaved = peer.uid in savedIds,
                                onStartChat = { viewModel.startDirectChat(peer, onOpenChat) },
                                onOpenProfile = { onOpenContactInfo(peer.uid) },
                                onToggleSave = { handleContactToggle(peer) },
                            )
                        }
                    }

                    // 5. Empty State when no accepted contacts, recent chats, or requests exist yet
                    if (
                        activeFilter == ContactsTabFilter.ALL &&
                        filteredSaved.isEmpty() &&
                        filteredRecentChats.isEmpty() &&
                        visibleIncoming.isEmpty() &&
                        visibleOutgoing.isEmpty()
                    ) {
                        item(key = "contacts_private_empty") {
                            EmptyStatePanel(
                                icon = Icons.Rounded.PersonAddAlt1,
                                title = if (q.isEmpty()) "جهات اتصالك الخاصة فارغة" else "لا توجد نتائج في جهات اتصالك",
                                subtitle = "لحماية الخصوصية، لا تظهر الحسابات الأخرى تلقائياً. ابحث عن صديقك بإدخال @username الكامل أو امسح رمز QR لإرسال طلب تواصل.",
                                actionLabel = "إضافة عبر @username",
                                actionIcon = Icons.Rounded.PersonAddAlt1,
                                onActionClick = { showAddByUsernamePanel = true },
                            )
                        }
                    }
                }
            }
        }
    }

    if (showBlockedSheet) {
        ModalBottomSheet(
            onDismissRequest = { showBlockedSheet = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.testTag("blocked_contacts_sheet"),
        ) {
            val blockedList = blockedIds.toList()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "جهات الاتصال المحظورة",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                HorizontalDivider(color = glass.glassBorderSubtle.copy(alpha = 0.4f))
                if (blockedList.isEmpty()) {
                    EmptyStatePanel(
                        icon = Icons.Rounded.Block,
                        title = "لا توجد جهات اتصال محظورة",
                        subtitle = "المستخدمون الذين تقوم بحظرهم سيظهرون هنا ويمكنك إلغاء حظرهم في أي وقت.",
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 300.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(blockedList, key = { "blocked_$it" }) { blockedUid ->
                            val peer = directoryMap[blockedUid]
                            val name = peer?.displayName?.takeIf { it.isNotBlank() } ?: "مستخدم محظور"
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                WesalAvatar(
                                    name = name,
                                    colorIndex = peer?.avatarColorIndex?.toInt() ?: kotlin.math.abs(blockedUid.hashCode()),
                                    size = 44.dp,
                                    photoBase64 = peer?.visiblePhotoBase64(),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = name,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val handle = peer?.username?.takeIf { it.isNotBlank() }?.let { "@$it" }
                                        ?: blockedUid.take(10)
                                    Text(
                                        text = handle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                OutlinedButton(
                                    onClick = { viewModel.unblockUser(blockedUid) },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.testTag("unblock_user_$blockedUid"),
                                ) {
                                    Text("إلغاء الحظر")
                                }
                            }
                            HorizontalDivider(color = glass.glassBorderSubtle.copy(alpha = 0.2f))
                        }
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
            }
        }
    }
}

@Composable
private fun ContactsSectionHeader(title: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.ExtraBold,
        )
        HorizontalDivider(
            thickness = 0.6.dp,
            color = LocalWesalColors.current.glassBorderSubtle.copy(alpha = 0.35f),
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
fun UsernameLookupResultPanel(
    state: UsernameLookupState,
    currentUserId: String,
    savedIds: Set<String> = emptySet(),
    incomingByUid: Map<String, ContactRequest> = emptyMap(),
    outgoingByUid: Map<String, ContactRequest> = emptyMap(),
    blockedIds: Set<String> = emptySet(),
    onOpenProfile: (DirectoryUser) -> Unit,
    onStartChat: (DirectoryUser) -> Unit,
    onToggleSave: ((DirectoryUser) -> Unit)? = null,
    onRetry: () -> Unit,
) {
    val glass = LocalWesalColors.current
    when (state) {
        is UsernameLookupState.Idle -> Unit
        is UsernameLookupState.Searching -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp)
                    .testTag("username_lookup_loading"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                WesalLottieLoadingIndicator(size = 24.dp)
                Text(
                    text = "جارٍ البحث عن @${state.normalizedQuery}…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        is UsernameLookupState.InvalidFormat -> {
            Surface(
                color = MaterialTheme.colorScheme.error.copy(alpha = 0.08f),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("username_lookup_invalid"),
            ) {
                Text(
                    text = state.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                )
            }
        }
        is UsernameLookupState.NotFound -> {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("username_lookup_not_found"),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PersonOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "لم يتم العثور على مستخدم بالمعرّف @${state.normalizedQuery}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        is UsernameLookupState.Error -> {
            Surface(
                color = MaterialTheme.colorScheme.error.copy(alpha = 0.10f),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("username_lookup_error"),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                        )
                        Text(
                            text = state.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    TextButton(onClick = onRetry) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("إعادة")
                    }
                }
            }
        }
        is UsernameLookupState.Found -> {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                UsernameLookupUserCard(
                    peer = state.user,
                    currentUserId = currentUserId,
                    savedIds = savedIds,
                    incomingRequest = incomingByUid[state.user.uid],
                    outgoingRequest = outgoingByUid[state.user.uid],
                    isBlocked = state.user.uid in blockedIds,
                    onOpenProfile = onOpenProfile,
                    onStartChat = onStartChat,
                    onToggleSave = onToggleSave,
                    cardTestTag = "username_lookup_result_card",
                )
                if (state.suggestions.isNotEmpty()) {
                    Text(
                        text = "معرّفات مطابقة أخرى:",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp, start = 4.dp),
                    )
                    Column(
                        modifier = Modifier.testTag("username_lookup_suggestions_list"),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        state.suggestions.forEach { suggestion ->
                            UsernameLookupUserCard(
                                peer = suggestion,
                                currentUserId = currentUserId,
                                savedIds = savedIds,
                                incomingRequest = incomingByUid[suggestion.uid],
                                outgoingRequest = outgoingByUid[suggestion.uid],
                                isBlocked = suggestion.uid in blockedIds,
                                onOpenProfile = onOpenProfile,
                                onStartChat = onStartChat,
                                onToggleSave = onToggleSave,
                                cardTestTag = "username_suggestion_${suggestion.uid}",
                            )
                        }
                    }
                }
            }
        }
        is UsernameLookupState.Suggestions -> {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("username_lookup_suggestions_list"),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "نتائج مطابقة للمعرّف @${state.normalizedQuery}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
                state.users.forEach { peer ->
                    UsernameLookupUserCard(
                        peer = peer,
                        currentUserId = currentUserId,
                        savedIds = savedIds,
                        incomingRequest = incomingByUid[peer.uid],
                        outgoingRequest = outgoingByUid[peer.uid],
                        isBlocked = peer.uid in blockedIds,
                        onOpenProfile = onOpenProfile,
                        onStartChat = onStartChat,
                        onToggleSave = onToggleSave,
                        cardTestTag = "username_suggestion_${peer.uid}",
                    )
                }
            }
        }
    }
}

@Composable
private fun UsernameLookupUserCard(
    peer: DirectoryUser,
    currentUserId: String,
    savedIds: Set<String>,
    incomingRequest: ContactRequest? = null,
    outgoingRequest: ContactRequest? = null,
    isBlocked: Boolean = false,
    onOpenProfile: (DirectoryUser) -> Unit,
    onStartChat: (DirectoryUser) -> Unit,
    onToggleSave: ((DirectoryUser) -> Unit)?,
    cardTestTag: String,
) {
    val glass = LocalWesalColors.current
    val isSelf = peer.uid == currentUserId
    val isSaved = peer.uid in savedIds
    val isPrimaryResult = cardTestTag == "username_lookup_result_card"
    FrostedGlassSurface(
        shape = RoundedCornerShape(WesalDimens.RadiusLg),
        containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f),
        elevation = 0.dp,
        onClick = { if (!isSelf) onOpenProfile(peer) else onStartChat(peer) },
        modifier = Modifier
            .fillMaxWidth()
            .testTag(cardTestTag),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                WesalAvatar(
                    name = peer.displayName,
                    colorIndex = peer.avatarColorIndex.toInt(),
                    size = 50.dp,
                    online = peer.online && peer.showOnlineStatus,
                    photoBase64 = peer.visiblePhotoBase64(),
                    framePreset = peer.resolvedAvatarFrame(),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Text(
                            text = peer.displayName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        WesalProfileBadgeIcon(
                            badge = peer.resolvedProfileBadge(),
                            size = 17.dp,
                        )
                        if (isSelf) {
                            Text(
                                text = "(أنت)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                    if (!peer.username.isNullOrBlank()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = "@${peer.username}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold,
                            )
                            val relationLabel = when {
                                isSelf -> null
                                isBlocked -> "محظور"
                                isSaved -> "في جهاتك"
                                incomingRequest != null -> "طلب وارد"
                                outgoingRequest != null -> "تم إرسال الطلب"
                                else -> null
                            }
                            if (relationLabel != null) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = when {
                                        isBlocked -> MaterialTheme.colorScheme.errorContainer
                                        isSaved -> glass.onlinePulse.copy(alpha = 0.16f)
                                        incomingRequest != null -> MaterialTheme.colorScheme.primaryContainer
                                        else -> MaterialTheme.colorScheme.secondaryContainer
                                    },
                                ) {
                                    Text(
                                        text = relationLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = when {
                                            isBlocked -> MaterialTheme.colorScheme.onErrorContainer
                                            isSaved -> glass.onlinePulse
                                            incomingRequest != null -> MaterialTheme.colorScheme.onPrimaryContainer
                                            else -> MaterialTheme.colorScheme.onSecondaryContainer
                                        },
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                    )
                                }
                            }
                        }
                    }
                    Text(
                        text = peer.about.ifBlank { "متاح على وصال" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = { onStartChat(peer) },
                    enabled = !isBlocked,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = WesalDimens.TouchMin)
                        .then(if (isPrimaryResult) Modifier.testTag("username_lookup_message_button") else Modifier),
                ) {
                    Icon(Icons.Rounded.ChatBubble, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isSelf) "الرسائل المحفوظة" else "مراسلة")
                }
                if (!isSelf) {
                    OutlinedButton(
                        onClick = { onOpenProfile(peer) },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = WesalDimens.TouchMin)
                            .then(if (isPrimaryResult) Modifier.testTag("username_lookup_profile_button") else Modifier),
                    ) {
                        Icon(Icons.Rounded.PersonOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("الملف")
                    }
                    if (onToggleSave != null && !isBlocked) {
                        IconButton(
                            onClick = { onToggleSave(peer) },
                            modifier = Modifier
                                .size(48.dp)
                                .then(if (isPrimaryResult) Modifier.testTag("username_lookup_save_button") else Modifier),
                        ) {
                            Icon(
                                imageVector = if (isSaved) Icons.Rounded.PersonRemove else Icons.Rounded.PersonAddAlt1,
                                contentDescription = when {
                                    isSaved -> "إزالة من جهات الاتصال"
                                    incomingRequest != null -> "قبول طلب التواصل"
                                    outgoingRequest != null -> "إلغاء طلب التواصل"
                                    else -> "إرسال طلب تواصل"
                                },
                                tint = when {
                                    isSaved -> glass.onlinePulse
                                    incomingRequest != null -> MaterialTheme.colorScheme.tertiary
                                    else -> MaterialTheme.colorScheme.primary
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ContactPersonRowCard(
    peer: DirectoryUser,
    isSaved: Boolean,
    onStartChat: () -> Unit,
    onOpenProfile: () -> Unit,
    onToggleSave: () -> Unit,
) {
    val glass = LocalWesalColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(WesalDimens.RadiusMd))
            .clickable(onClick = onStartChat)
            .testTag("contact_item_${peer.uid}"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WesalAvatar(
                name = peer.displayName,
                colorIndex = peer.avatarColorIndex.toInt(),
                size = 50.dp,
                online = peer.online && peer.showOnlineStatus,
                photoBase64 = peer.visiblePhotoBase64(),
                framePreset = peer.resolvedAvatarFrame(),
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(onClick = onOpenProfile),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Text(
                        text = peer.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    WesalProfileBadgeIcon(
                        badge = peer.resolvedProfileBadge(),
                        size = 16.dp,
                    )
                }
                val subtitle = when {
                    !peer.username.isNullOrBlank() -> "@${peer.username} • ${peer.about.ifBlank { "متاح على وصال" }}"
                    else -> peer.about.ifBlank { "متاح على وصال" }
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(
                onClick = onToggleSave,
                modifier = Modifier.size(WesalDimens.TouchMin),
            ) {
                Icon(
                    imageVector = if (isSaved) Icons.Rounded.PersonRemove else Icons.Rounded.PersonAddAlt1,
                    contentDescription = if (isSaved) "إزالة من المحفوظة" else "إضافة إلى جهات الاتصال",
                    tint = if (isSaved) glass.onlinePulse else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
            IconButton(
                onClick = onOpenProfile,
                modifier = Modifier.size(WesalDimens.TouchMin),
            ) {
                Icon(
                    imageVector = Icons.Rounded.PersonOutline,
                    contentDescription = "عرض الملف الشخصي",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        HorizontalDivider(
            thickness = WesalDimens.DividerThickness,
            color = glass.glassBorderSubtle.copy(alpha = 0.45f),
            modifier = Modifier.padding(start = 68.dp, end = 8.dp),
        )
    }
}
