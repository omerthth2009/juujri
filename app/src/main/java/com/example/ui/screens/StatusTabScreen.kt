package com.example.ui.screens

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.media.MediaCompressor
import com.example.data.model.AuthorStatusGroup
import com.example.data.model.Chat
import com.example.data.model.StatusBackgroundPreset
import com.example.data.model.StatusItem
import com.example.data.model.StatusType
import com.example.data.model.UiState
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.FullscreenVideoPlayerDialog
import com.example.ui.components.GlassSkeletonList
import com.example.ui.components.SegmentedStatusRing
import com.example.ui.components.SupabaseStorageAsyncImage
import com.example.ui.components.TopBarOverflowAction
import com.example.ui.components.WesalAlertDialog
import com.example.ui.components.WesalAvatar
import com.example.ui.components.WesalFilterPill
import com.example.ui.components.WesalListDivider
import com.example.ui.components.WesalPanel
import com.example.ui.components.WesalSectionHeader
import com.example.ui.components.WesalSectionTopBar
import com.example.ui.components.formatChatListTime
import com.example.ui.components.formatTimeShort
import com.example.ui.components.wesalPressScale
import com.example.ui.theme.WesalDimens
import com.example.ui.theme.WesalThemeTokens
import com.example.ui.viewmodel.StatusViewModel

private enum class UpdatesFilter(val labelResId: Int) {
    ALL(R.string.filter_all),
    UNSEEN(R.string.filter_unread),
    VIEWED(R.string.status_viewed),
    MUTED(R.string.status_muted),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatusTabScreen(
    viewModel: StatusViewModel,
    topPadding: Dp = 0.dp,
    bottomPadding: Dp,
    addPhotoTrigger: Int,
    onShowMessage: (String) -> Unit,
    onOpenArchive: () -> Unit = {},
    onOpenPrivacySecurity: () -> Unit = {},
    onOpenChat: (String) -> Unit = {},
    onOpenContactInfo: (String) -> Unit = {},
    followedChannels: List<Chat> = emptyList(),
    onOpenCommunities: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val tokens = WesalThemeTokens.colors

    val statusesState by viewModel.statusesState.collectAsStateWithLifecycle()
    val permissionNotice by viewModel.permissionNotice.collectAsStateWithLifecycle()
    val profile by viewModel.currentUserProfile.collectAsStateWithLifecycle()
    val directoryMap by viewModel.directoryMap.collectAsStateWithLifecycle()

    var showCreatePickerSheet by remember { mutableStateOf(false) }
    var showTextStatusComposer by remember { mutableStateOf(false) }
    var studioEntry by remember { mutableStateOf<StoryStudioEntry?>(null) }
    var activeViewerGroupIndex by remember { mutableStateOf<Int?>(null) }
    var activeViewerPool by remember { mutableStateOf<List<AuthorStatusGroup>>(emptyList()) }
    var showMyStoriesManageSheet by remember { mutableStateOf(false) }
    var showMutedSection by remember { mutableStateOf(false) }
    var selectedUpdatesFilter by remember { mutableStateOf(UpdatesFilter.ALL) }
    var fullscreenVideoStory by remember { mutableStateOf<StatusItem?>(null) }
    var deleteConfirmStatus by remember { mutableStateOf<StatusItem?>(null) }

    LaunchedEffect(Unit) {
        viewModel.events.collect { msg ->
            onShowMessage(msg)
        }
    }

    LaunchedEffect(addPhotoTrigger) {
        if (addPhotoTrigger > 0) {
            showCreatePickerSheet = true
        }
    }

    Column(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        WesalSectionTopBar(
            title = stringResource(id = R.string.tab_status),
            overflowActions = listOf(
                TopBarOverflowAction(stringResource(id = R.string.status_create_text), Icons.Rounded.TextFields) {
                    showTextStatusComposer = true
                },
                TopBarOverflowAction(stringResource(id = R.string.status_privacy), Icons.Rounded.Security, onClick = onOpenPrivacySecurity),
                TopBarOverflowAction(stringResource(id = R.string.status_viewed), Icons.Rounded.Visibility) {
                    selectedUpdatesFilter = UpdatesFilter.VIEWED
                },
                TopBarOverflowAction(stringResource(id = R.string.status_muted), Icons.AutoMirrored.Rounded.VolumeOff) {
                    selectedUpdatesFilter = UpdatesFilter.MUTED
                    showMutedSection = true
                },
                TopBarOverflowAction(stringResource(id = R.string.status_archive), Icons.Rounded.Archive, onClick = onOpenArchive),
            ),
        )

        if (permissionNotice) {
            Surface(
                color = tokens.surfaceGrouped,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .widthIn(max = WesalDimens.MaxContentWidth)
                    .fillMaxWidth()
                    .padding(horizontal = WesalDimens.ScreenHorizontal, vertical = 4.dp)
                    .testTag("status_permission_notice_banner"),
            ) {
                Text(
                    text = stringResource(id = R.string.status_permission_notice),
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.inkSecondary,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
        }

        LazyRow(
            modifier = Modifier
                .widthIn(max = WesalDimens.MaxContentWidth)
                .fillMaxWidth()
                .testTag("updates_filter_row"),
            contentPadding = PaddingValues(horizontal = WesalDimens.ScreenHorizontal, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(UpdatesFilter.entries, key = { it.name }) { filter ->
                val selected = selectedUpdatesFilter == filter
                WesalFilterPill(
                    label = stringResource(id = filter.labelResId),
                    selected = selected,
                    onClick = {
                        selectedUpdatesFilter = filter
                        if (filter == UpdatesFilter.MUTED) showMutedSection = true
                    },
                    modifier = Modifier.testTag("updates_filter_${filter.name.lowercase()}"),
                )
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.TopCenter,
        ) {
            when (val state = statusesState) {
                is UiState.Loading -> GlassSkeletonList(count = 4)
                is UiState.Error -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bottom = bottomPadding),
                        contentAlignment = Alignment.Center,
                    ) {
                        EmptyStatePanel(
                            icon = Icons.Rounded.CameraAlt,
                            title = stringResource(id = R.string.status_load_failed),
                            subtitle = state.message,
                            isError = true,
                        )
                    }
                }
                is UiState.Success -> {
                    val myGroup = remember(state.data, viewModel.currentUserId) {
                        state.data.firstOrNull { it.authorId == viewModel.currentUserId }
                    }
                    val others = remember(state.data, viewModel.currentUserId) {
                        state.data.filter { it.authorId != viewModel.currentUserId }
                    }
                    val activeOthers = remember(others) { others.filter { !it.isMuted } }
                    val mutedOthers = remember(others) { others.filter { it.isMuted } }
                    val unseenOthers = remember(activeOthers) { activeOthers.filter { it.hasUnseen } }
                    val seenOthers = remember(activeOthers) { activeOthers.filter { !it.hasUnseen } }
                    val orderedOthers = remember(selectedUpdatesFilter, unseenOthers, seenOthers, mutedOthers) {
                        when (selectedUpdatesFilter) {
                            UpdatesFilter.ALL -> unseenOthers + seenOthers
                            UpdatesFilter.UNSEEN -> unseenOthers
                            UpdatesFilter.VIEWED -> seenOthers
                            UpdatesFilter.MUTED -> mutedOthers
                        }
                    }

                    LaunchedEffect(state.data, selectedUpdatesFilter) {
                        val idx = activeViewerGroupIndex
                        if (idx != null) {
                            val currentGroup = activeViewerPool.getOrNull(idx)
                            if (currentGroup != null) {
                                val updatedPool = if (currentGroup.authorId == viewModel.currentUserId) {
                                    listOfNotNull(myGroup)
                                } else {
                                    orderedOthers
                                }
                                val nextIdx = updatedPool.indexOfFirst { it.authorId == currentGroup.authorId }
                                if (nextIdx >= 0) {
                                    activeViewerPool = updatedPool
                                    activeViewerGroupIndex = nextIdx
                                } else {
                                    activeViewerGroupIndex = null
                                }
                            }
                        }
                    }

                    val statusListState = rememberLazyListState()
                    LazyColumn(
                        state = statusListState,
                        modifier = Modifier
                            .fillMaxHeight()
                            .widthIn(max = 720.dp)
                            .fillMaxWidth(),
                        contentPadding = PaddingValues(
                            start = 0.dp,
                            end = 0.dp,
                            top = 6.dp,
                            bottom = bottomPadding + 92.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        item(key = "header_status", contentType = "section_header") {
                            WesalSectionHeader(
                                title = "الحالة",
                                modifier = Modifier.padding(horizontal = WesalDimens.ScreenHorizontal),
                            )
                        }

                        item(key = "stories_strip", contentType = "stories_strip") {
                            val myName = profile?.displayName ?: "حالتي"
                            LazyRow(
                                modifier = Modifier.fillMaxWidth(),
                                contentPadding = PaddingValues(horizontal = WesalDimens.ScreenHorizontal, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                item(key = "my_status_avatar", contentType = "my_status_ring") {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier
                                            .width(76.dp)
                                            .clip(RoundedCornerShape(WesalDimens.RadiusLg))
                                            .clickable {
                                                if (myGroup != null) {
                                                    activeViewerPool = listOf(myGroup)
                                                    activeViewerGroupIndex = 0
                                                } else {
                                                    showCreatePickerSheet = true
                                                }
                                            }
                                            .padding(vertical = 4.dp)
                                            .testTag("my_status_ring"),
                                    ) {
                                        Box(modifier = Modifier.size(68.dp), contentAlignment = Alignment.Center) {
                                            if (myGroup != null) {
                                                SegmentedStatusRing(
                                                    segmentCount = myGroup.statuses.size,
                                                    hasUnseen = true,
                                                    size = 68.dp,
                                                ) {
                                                    WesalAvatar(name = myName, size = 56.dp, photoBase64 = profile?.photoBase64)
                                                }
                                            } else {
                                                WesalAvatar(name = myName, size = 60.dp, photoBase64 = profile?.photoBase64)
                                            }

                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.BottomEnd)
                                                    .size(24.dp)
                                                    .clip(CircleShape)
                                                    .background(tokens.accentSolid)
                                                    .border(2.dp, tokens.canvasBase, CircleShape)
                                                    .clickable { showCreatePickerSheet = true },
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Add,
                                                    contentDescription = "إضافة حالة",
                                                    tint = tokens.onAccentSolid,
                                                    modifier = Modifier.size(15.dp),
                                                )
                                            }
                                        }

                                        Text(
                                            text = "حالتي",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = tokens.inkPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }

                                itemsIndexed(
                                    items = orderedOthers,
                                    key = { _, g -> "ring_${g.authorId}" },
                                    contentType = { _, _ -> "story_ring" },
                                ) { idx, group ->
                                    val reducedMotion = com.example.ui.theme.LocalWesalReducedMotion.current
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier
                                            .animateItem(
                                                fadeInSpec = com.example.ui.theme.WesalMotion.itemFadeInSpec(reducedMotion),
                                                placementSpec = com.example.ui.theme.WesalMotion.itemPlacementSpec(reducedMotion),
                                                fadeOutSpec = com.example.ui.theme.WesalMotion.itemFadeOutSpec(reducedMotion),
                                            )
                                            .width(76.dp)
                                            .clip(RoundedCornerShape(WesalDimens.RadiusLg))
                                            .clickable {
                                                activeViewerPool = orderedOthers
                                                activeViewerGroupIndex = idx
                                            }
                                            .padding(vertical = 4.dp)
                                            .testTag("story_ring_${group.authorId}"),
                                    ) {
                                        SegmentedStatusRing(
                                            segmentCount = group.statuses.size,
                                            hasUnseen = group.hasUnseen,
                                            size = 68.dp,
                                        ) {
                                            WesalAvatar(
                                                name = group.authorName,
                                                colorIndex = group.authorColorIndex,
                                                size = 56.dp,
                                                photoBase64 = group.authorPhotoBase64,
                                            )
                                        }
                                        Text(
                                            text = group.authorName,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = if (group.hasUnseen) FontWeight.Bold else FontWeight.Medium,
                                            color = if (group.hasUnseen) tokens.inkPrimary else tokens.inkSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }

                        if (myGroup != null) {
                            item(key = "my_status_manage_row", contentType = "my_status_manage_row") {
                                WesalPanel(
                                    onClick = {
                                        activeViewerPool = listOf(myGroup)
                                        activeViewerGroupIndex = 0
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = WesalDimens.ScreenHorizontal)
                                        .testTag("my_status_manage_row"),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        SegmentedStatusRing(
                                            segmentCount = myGroup.statuses.size,
                                            hasUnseen = true,
                                            size = 48.dp,
                                        ) {
                                            WesalAvatar(name = profile?.displayName ?: "حالتي", size = 38.dp, photoBase64 = profile?.photoBase64)
                                        }
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "حالاتي النشطة (${myGroup.statuses.size})",
                                                style = MaterialTheme.typography.titleSmall,
                                                color = tokens.inkPrimary,
                                                fontWeight = FontWeight.Bold,
                                            )
                                            Text(
                                                text = "انقر للمشاهدة أو افتح القائمة لإدارة القصص",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = tokens.inkSecondary,
                                            )
                                        }
                                        IconButton(
                                            onClick = { showMyStoriesManageSheet = true },
                                            modifier = Modifier
                                                .size(WesalDimens.TouchMin)
                                                .testTag("my_status_overflow_button"),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.MoreVert,
                                                contentDescription = "إدارة حالاتي",
                                                tint = tokens.inkSecondary,
                                            )
                                        }
                                    }
                                }
                            }
                        } else if (selectedUpdatesFilter == UpdatesFilter.ALL) {
                            item(key = "share_moment_banner", contentType = "share_moment_banner") {
                                WesalPanel(
                                    containerColor = tokens.accentSoft,
                                    borderColor = tokens.accentInk.copy(alpha = 0.25f),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = WesalDimens.ScreenHorizontal),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = WesalDimens.CardPadding, vertical = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "شارك لحظتك اليوم",
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = tokens.onAccentSoft,
                                            )
                                            Text(
                                                text = "شارك صورة أو فيديو أو حالة نصية تختفي تلقائياً بعد ٢٤ ساعة",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = tokens.inkSecondary,
                                            )
                                        }
                                        Surface(
                                            shape = CircleShape,
                                            color = tokens.accentSolid,
                                            onClick = { showCreatePickerSheet = true },
                                            modifier = Modifier
                                                .size(WesalDimens.TouchMin)
                                                .testTag("share_text_moment_button"),
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Add,
                                                    contentDescription = "إضافة حالة",
                                                    tint = tokens.onAccentSolid,
                                                    modifier = Modifier.size(22.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (orderedOthers.isNotEmpty() && (selectedUpdatesFilter == UpdatesFilter.ALL || selectedUpdatesFilter == UpdatesFilter.UNSEEN)) {
                            item(key = "visual_story_preview_deck", contentType = "visual_story_preview_deck") {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    WesalSectionHeader(
                                        title = if (selectedUpdatesFilter == UpdatesFilter.UNSEEN) "تحديثات غير مشاهدة" else "أحدث الحالات",
                                        modifier = Modifier.padding(horizontal = WesalDimens.ScreenHorizontal),
                                    )
                                    LazyRow(
                                        modifier = Modifier.fillMaxWidth(),
                                        contentPadding = PaddingValues(horizontal = WesalDimens.ScreenHorizontal),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        itemsIndexed(
                                            items = orderedOthers,
                                            key = { _, g -> "card_${g.authorId}" },
                                            contentType = { _, _ -> "story_preview_card" },
                                        ) { idx, group ->
                                            val reducedMotion = com.example.ui.theme.LocalWesalReducedMotion.current
                                            androidx.compose.foundation.layout.Box(
                                                modifier = Modifier.animateItem(
                                                    fadeInSpec = com.example.ui.theme.WesalMotion.itemFadeInSpec(reducedMotion),
                                                    placementSpec = com.example.ui.theme.WesalMotion.itemPlacementSpec(reducedMotion),
                                                    fadeOutSpec = com.example.ui.theme.WesalMotion.itemFadeOutSpec(reducedMotion),
                                                ),
                                            ) {
                                                VisualStoryPreviewCard(
                                                    group = group,
                                                    onClick = {
                                                        activeViewerPool = orderedOthers
                                                        activeViewerGroupIndex = idx
                                                    },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        val showFilterEmpty = when (selectedUpdatesFilter) {
                            UpdatesFilter.ALL -> unseenOthers.isEmpty() && seenOthers.isEmpty() && mutedOthers.isEmpty() && myGroup == null
                            UpdatesFilter.UNSEEN -> unseenOthers.isEmpty()
                            UpdatesFilter.VIEWED -> seenOthers.isEmpty()
                            UpdatesFilter.MUTED -> mutedOthers.isEmpty()
                        }
                        if (showFilterEmpty) {
                            item(key = "status_filter_empty", contentType = "empty_panel") {
                                Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                                    EmptyStatePanel(
                                        icon = Icons.Rounded.TextFields,
                                        title = when (selectedUpdatesFilter) {
                                            UpdatesFilter.ALL -> stringResource(id = R.string.empty_status_title)
                                            UpdatesFilter.UNSEEN -> "لا توجد تحديثات غير مشاهدة"
                                            UpdatesFilter.VIEWED -> "لا توجد تحديثات مشاهدة"
                                            UpdatesFilter.MUTED -> "لا توجد تحديثات مكتومة"
                                        },
                                        subtitle = if (selectedUpdatesFilter == UpdatesFilter.ALL) {
                                            "شارك حالتك النصية مع جهات اتصالك وتابع تحديثاتهم الفورية"
                                        } else {
                                            "جرّب التبديل إلى تبويب الكل أو أضف حالة جديدة"
                                        },
                                        actionLabel = if (selectedUpdatesFilter == UpdatesFilter.ALL) "إضافة حالة" else null,
                                        actionIcon = Icons.Rounded.Add,
                                        onActionClick = { showCreatePickerSheet = true },
                                    )
                                }
                            }
                        }

                        if (selectedUpdatesFilter == UpdatesFilter.VIEWED && seenOthers.isNotEmpty()) {
                            itemsIndexed(
                                items = seenOthers,
                                key = { _, g -> "viewed_${g.authorId}" },
                                contentType = { _, _ -> "status_group_row" },
                            ) { idx, group ->
                                Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                                    GlassStatusGroupRow(
                                        group = group,
                                        onClick = {
                                            activeViewerPool = seenOthers
                                            activeViewerGroupIndex = idx
                                        },
                                    )
                                }
                            }
                        }

                        if (mutedOthers.isNotEmpty() && (selectedUpdatesFilter == UpdatesFilter.ALL || selectedUpdatesFilter == UpdatesFilter.MUTED)) {
                            item(key = "muted_section_header", contentType = "muted_header") {
                                WesalPanel(
                                    containerColor = tokens.surfaceBase,
                                    onClick = { showMutedSection = !showMutedSection },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = WesalDimens.ScreenHorizontal),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text(
                                            text = "التحديثات المكتومة (${mutedOthers.size})",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = tokens.inkSecondary,
                                            fontWeight = FontWeight.Bold,
                                        )
                                        val mutedArrowRotation by animateFloatAsState(
                                            targetValue = if (showMutedSection) 180f else 0f,
                                            animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
                                            label = "mutedArrowRot",
                                        )
                                        Icon(
                                            imageVector = Icons.Rounded.ExpandMore,
                                            contentDescription = null,
                                            tint = tokens.inkSecondary,
                                            modifier = Modifier.graphicsLayer { rotationZ = mutedArrowRotation },
                                        )
                                    }
                                }
                            }
                            if (showMutedSection || selectedUpdatesFilter == UpdatesFilter.MUTED) {
                                itemsIndexed(
                                    items = mutedOthers,
                                    key = { _, g -> "muted_${g.authorId}" },
                                    contentType = { _, _ -> "status_group_row" },
                                ) { idx, group ->
                                    Box(modifier = Modifier.padding(horizontal = WesalDimens.ScreenHorizontal)) {
                                        GlassStatusGroupRow(
                                            group = group,
                                            onClick = {
                                                activeViewerPool = mutedOthers
                                                activeViewerGroupIndex = idx
                                            },
                                        )
                                    }
                                }
                            }
                        }

                        item(key = "channels_section_header", contentType = "channels_header") {
                            WesalListDivider(
                                startIndent = WesalDimens.ScreenHorizontal,
                                endIndent = WesalDimens.ScreenHorizontal,
                                modifier = Modifier.padding(vertical = 4.dp),
                            )
                            WesalSectionHeader(
                                title = "القنوات",
                                trailing = {
                                    TextButton(onClick = onOpenCommunities) {
                                        Text(
                                            text = "استكشاف",
                                            color = tokens.accentInk,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                },
                                modifier = Modifier.padding(horizontal = WesalDimens.ScreenHorizontal),
                            )
                        }

                        if (followedChannels.isEmpty()) {
                            item(key = "empty_channels_card", contentType = "empty_channels_card") {
                                WesalPanel(
                                    containerColor = tokens.surfaceBase,
                                    onClick = onOpenCommunities,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = WesalDimens.ScreenHorizontal),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .defaultMinSize(minHeight = WesalDimens.TouchMin)
                                            .padding(WesalDimens.CardPadding),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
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
                                                    tint = tokens.onAccentSoft,
                                                    modifier = Modifier.size(22.dp),
                                                )
                                            }
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "تابع القنوات والمجتمعات",
                                                style = MaterialTheme.typography.titleSmall,
                                                color = tokens.inkPrimary,
                                                fontWeight = FontWeight.Bold,
                                            )
                                            Text(
                                                text = "تصفّح أحدث المنشورات من القنوات العامة في تبويب المجتمعات",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = tokens.inkSecondary,
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            items(
                                count = followedChannels.size,
                                key = { idx -> "ch_${followedChannels[idx].id}" },
                                contentType = { "followed_channel" },
                            ) { cIdx ->
                                val channel = followedChannels[cIdx]
                                val shape = when {
                                    followedChannels.size == 1 -> RoundedCornerShape(WesalDimens.RadiusLg)
                                    cIdx == 0 -> RoundedCornerShape(
                                        topStart = WesalDimens.RadiusLg,
                                        topEnd = WesalDimens.RadiusLg,
                                    )
                                    cIdx == followedChannels.lastIndex -> RoundedCornerShape(
                                        bottomStart = WesalDimens.RadiusLg,
                                        bottomEnd = WesalDimens.RadiusLg,
                                    )
                                    else -> RoundedCornerShape(0.dp)
                                }
                                WesalPanel(
                                    shape = shape,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = WesalDimens.ScreenHorizontal),
                                ) {
                                    Column {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .defaultMinSize(minHeight = WesalDimens.TouchMin)
                                                .clickable { onOpenChat(channel.id) }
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
                                                        tint = tokens.onAccentSoft,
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
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                Text(
                                                    text = channel.lastMessageText.ifBlank { "${channel.effectiveMemberCount()} مشترك" },
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = tokens.inkSecondary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = formatChatListTime(channel.lastMessageAt ?: channel.createdAt),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = tokens.inkMuted,
                                            )
                                        }
                                        if (cIdx < followedChannels.lastIndex) {
                                            WesalListDivider(startIndent = 72.dp, endIndent = 14.dp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (showTextStatusComposer) {
            TextStatusComposerSheet(
                viewModel = viewModel,
                onDismiss = { showTextStatusComposer = false },
            )
        }

        if (showCreatePickerSheet) {
            StatusCreatePickerSheet(
                onDismiss = { showCreatePickerSheet = false },
                onCreateTextStatus = { showTextStatusComposer = true },
                onLaunchStudio = { studioEntry = it },
            )
        }

        if (showMyStoriesManageSheet) {
            val myGroup = (statusesState as? UiState.Success)?.data?.firstOrNull { it.authorId == viewModel.currentUserId }
            MyStoriesManageSheet(
                myGroup = myGroup,
                viewModel = viewModel,
                onDismiss = { showMyStoriesManageSheet = false },
                onAddNew = { showCreatePickerSheet = true },
                onOpenMyGroupViewer = { group ->
                    activeViewerPool = listOf(group)
                    activeViewerGroupIndex = 0
                },
                onRequestDelete = { deleteConfirmStatus = it },
                onShowMessage = onShowMessage,
            )
        }

        val confirmDel = deleteConfirmStatus
        if (confirmDel != null) {
            WesalAlertDialog(
                onDismissRequest = { deleteConfirmStatus = null },
                title = "حذف الحالة؟",
                confirmText = "حذف",
                isDestructive = true,
                onConfirm = {
                    viewModel.deleteStatus(confirmDel.id)
                    deleteConfirmStatus = null
                },
                dismissText = "إلغاء",
                onDismissClick = { deleteConfirmStatus = null },
            ) {
                Text(
                    text = "سيتم حذف هذه القصة ولا يمكن التراجع عن ذلك.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = tokens.inkSecondary,
                )
            }
        }

        val activeEntry = studioEntry
        if (activeEntry != null) {
            StoryStudioDialog(
                viewModel = viewModel,
                initialEntry = activeEntry,
                onDismiss = { studioEntry = null },
                onShowMessage = onShowMessage,
            )
        }

        val viewerIdx = activeViewerGroupIndex
        if (viewerIdx != null && activeViewerPool.isNotEmpty()) {
            val viewingGroup = activeViewerPool.getOrNull(viewerIdx)
            if (viewingGroup != null) {
                StatusStoryViewerDialog(
                    group = viewingGroup,
                    currentUserId = viewModel.currentUserId,
                    serverNowProvider = { viewModel.currentServerNowMillis() },
                    onMarkViewed = viewModel::markViewed,
                    onDelete = { statusId ->
                        viewModel.deleteStatus(statusId)
                        activeViewerGroupIndex = null
                    },
                    onDismiss = { activeViewerGroupIndex = null },
                    onNextAuthor = if (viewerIdx < activeViewerPool.lastIndex) {
                        { activeViewerGroupIndex = viewerIdx + 1 }
                    } else null,
                    onPreviousAuthor = if (viewerIdx > 0) {
                        { activeViewerGroupIndex = viewerIdx - 1 }
                    } else null,
                    onToggleReaction = { st, emoji -> viewModel.toggleStoryReaction(st, emoji) },
                    onReplyToStory = { st, replyText ->
                        val preview = st.caption?.ifBlank { null } ?: "قصة"
                        viewModel.replyToStory(st.authorId, st.authorName, preview, replyText) { chatId ->
                            activeViewerGroupIndex = null
                            onOpenChat(chatId)
                        }
                    },
                    onArchiveStory = { st ->
                        viewModel.updateStoryMetadata(
                            statusId = st.id,
                            caption = st.caption.orEmpty(),
                            privacyMode = st.resolvedPrivacy(),
                            allowedViewerIds = st.allowedViewerIds,
                            excludedViewerIds = st.excludedViewerIds,
                            archived = true,
                        ) {
                            activeViewerGroupIndex = null
                        }
                    },
                    onUpdateStoryCaptionAndPrivacy = { st, newCaption, newPrivacy ->
                        viewModel.updateStoryMetadata(
                            statusId = st.id,
                            caption = newCaption,
                            privacyMode = newPrivacy,
                            allowedViewerIds = st.allowedViewerIds,
                            excludedViewerIds = st.excludedViewerIds,
                            archived = st.archived,
                        )
                    },
                    onToggleMuteAuthor = { authorId ->
                        viewModel.toggleMuteStoryAuthor(authorId)
                        activeViewerGroupIndex = null
                    },
                    onOpenVideo = { st -> fullscreenVideoStory = st },
                    onShowMessage = onShowMessage,
                    onOpenAuthorProfile = onOpenContactInfo,
                    directoryMap = directoryMap,
                )
            }
        }

        val vidStory = fullscreenVideoStory
        if (vidStory != null && (!vidStory.mediaUrl.isNullOrBlank() || !vidStory.storagePath.isNullOrBlank() || !vidStory.mediaBase64.isNullOrBlank())) {
            FullscreenVideoPlayerDialog(
                videoBase64 = vidStory.mediaBase64.orEmpty(),
                videoUrl = vidStory.mediaUrl,
                storagePath = vidStory.storagePath,
                cacheKey = "story_${vidStory.id}",
                caption = vidStory.caption.orEmpty(),
                onDismiss = { fullscreenVideoStory = null },
            )
        }
    }
}

@Composable
private fun VisualStoryPreviewCard(
    group: AuthorStatusGroup,
    onClick: () -> Unit,
) {
    val tokens = WesalThemeTokens.colors
    val latest = group.statuses.lastOrNull()
    val isTextStatus = latest?.resolvedType() == StatusType.TEXT
    val isVideo = latest?.resolvedType() == StatusType.VIDEO
    val thumbBase64 = if (isVideo) latest.thumbnailBase64 else latest?.mediaBase64
    val decodedThumb by produceState<android.graphics.Bitmap?>(initialValue = null, thumbBase64) {
        value = if (!thumbBase64.isNullOrBlank()) {
            MediaCompressor.decodeBase64ToBitmapAsync(thumbBase64)
        } else null
    }

    val cardInteraction = remember(group.authorId) { MutableInteractionSource() }
    val borderBrush = remember(group.hasUnseen, tokens.accentSolid, tokens.accentInk, tokens.borderHairline) {
        if (group.hasUnseen) {
            Brush.linearGradient(colors = listOf(tokens.accentSolid, tokens.accentInk))
        } else {
            Brush.linearGradient(colors = listOf(tokens.borderHairline, tokens.borderHairline))
        }
    }
    val textPresetId = if (isTextStatus) latest?.backgroundPreset else null
    val textBgBrush = remember(textPresetId) {
        if (textPresetId != null) {
            Brush.linearGradient(statusPresetGradientColors(StatusBackgroundPreset.fromId(textPresetId)))
        } else null
    }
    val fallbackBrush = remember(tokens.accentSoft, tokens.accentSolid) {
        Brush.linearGradient(listOf(tokens.accentSoft, tokens.accentSolid))
    }
    val scrimBrush = remember {
        Brush.verticalGradient(
            listOf(
                Color.Black.copy(alpha = 0.34f),
                Color.Transparent,
                Color.Black.copy(alpha = 0.72f),
            )
        )
    }

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = tokens.surfaceGrouped,
        tonalElevation = 2.dp,
        shadowElevation = if (group.hasUnseen) 5.dp else 2.5.dp,
        interactionSource = cardInteraction,
        onClick = onClick,
        modifier = Modifier
            .width(136.dp)
            .height(192.dp)
            .wesalPressScale(cardInteraction, pressedScale = 0.962f)
            .border(
                width = if (group.hasUnseen) 1.75.dp else WesalDimens.HairlineWidth,
                brush = borderBrush,
                shape = RoundedCornerShape(22.dp),
            ),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (isTextStatus && textBgBrush != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(textBgBrush)
                        .padding(horizontal = 12.dp, vertical = 34.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = latest?.caption.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        textAlign = TextAlign.Center,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            } else if (!isVideo && (!latest?.mediaUrl.isNullOrBlank() || !latest?.storagePath.isNullOrBlank())) {
                SupabaseStorageAsyncImage(
                    mediaUrl = latest.mediaUrl,
                    storagePath = latest.storagePath,
                    contentDescription = group.authorName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else if (decodedThumb != null) {
                val readyThumb = decodedThumb
                if (readyThumb != null) {
                    Image(
                        bitmap = readyThumb.asImageBitmap(),
                        contentDescription = group.authorName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(fallbackBrush),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (isVideo) Icons.Rounded.Videocam else Icons.Rounded.CameraAlt,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.75f),
                        modifier = Modifier.size(34.dp),
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(scrimBrush),
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SegmentedStatusRing(
                    segmentCount = group.statuses.size,
                    hasUnseen = group.hasUnseen,
                    size = 34.dp,
                ) {
                    WesalAvatar(
                        name = group.authorName,
                        colorIndex = group.authorColorIndex,
                        size = 27.dp,
                        photoBase64 = group.authorPhotoBase64,
                    )
                }
                if (isVideo) {
                    Surface(
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.45f),
                        modifier = Modifier.size(26.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(10.dp),
            ) {
                Text(
                    text = group.authorName,
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = latest?.caption?.takeIf { it.isNotBlank() } ?: formatTimeShort(latest?.createdAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun GlassStatusGroupRow(
    group: AuthorStatusGroup,
    onClick: () -> Unit,
) {
    val tokens = WesalThemeTokens.colors
    val latest = group.statuses.lastOrNull()
    WesalPanel(
        containerColor = tokens.surfaceBase,
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = WesalDimens.TouchMin)
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SegmentedStatusRing(
                segmentCount = group.statuses.size,
                hasUnseen = group.hasUnseen,
                size = 54.dp,
            ) {
                WesalAvatar(
                    name = group.authorName,
                    colorIndex = group.authorColorIndex,
                    size = 44.dp,
                    photoBase64 = group.authorPhotoBase64,
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = group.authorName,
                    style = MaterialTheme.typography.titleMedium,
                    color = tokens.inkPrimary,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "${formatTimeShort(latest?.createdAt)} • ${group.statuses.size} تحديث",
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.inkSecondary,
                )
            }
            Icon(
                imageVector = when (latest?.resolvedType()) {
                    StatusType.TEXT -> Icons.Rounded.TextFields
                    StatusType.VIDEO -> Icons.Rounded.Videocam
                    else -> Icons.Rounded.CameraAlt
                },
                contentDescription = null,
                tint = tokens.inkSecondary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
