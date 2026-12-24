package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.data.media.MediaCompressor
import com.example.data.model.AuthorStatusGroup
import com.example.data.model.DirectoryUser
import com.example.data.model.StatusBackgroundPreset
import com.example.data.model.StatusItem
import com.example.data.model.StatusType
import com.example.data.model.StoryPrivacy
import com.example.ui.components.FrostedGlassSurface
import com.example.ui.components.ManagedVideoPlayer
import com.example.ui.components.QuickReactionEmojis
import com.example.ui.components.SupabaseStorageAsyncImage
import com.example.ui.components.WesalAlertDialog
import com.example.ui.components.WesalAvatar
import com.example.ui.components.WesalPanel
import com.example.ui.components.WesalSecondaryButton
import com.example.ui.components.WesalTextField
import com.example.ui.components.formatTimeShort
import com.example.ui.theme.ObsidianCanvasVoid
import com.example.ui.theme.WesalDimens
import com.example.ui.theme.WesalThemeTokens
import com.google.firebase.Timestamp
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatusStoryViewerDialog(
    group: AuthorStatusGroup,
    currentUserId: String,
    serverNowProvider: () -> Long = { System.currentTimeMillis() },
    onMarkViewed: (String) -> Unit,
    onDelete: (String) -> Unit,
    onDismiss: () -> Unit,
    onNextAuthor: (() -> Unit)? = null,
    onPreviousAuthor: (() -> Unit)? = null,
    onToggleReaction: (StatusItem, String) -> Unit = { _, _ -> },
    onReplyToStory: (StatusItem, String) -> Unit = { _, _ -> },
    onArchiveStory: (StatusItem) -> Unit = {},
    onUpdateStoryCaptionAndPrivacy: (StatusItem, String, StoryPrivacy) -> Unit = { _, _, _ -> },
    onToggleMuteAuthor: (String) -> Unit = {},
    onOpenVideo: (StatusItem) -> Unit = {},
    onShowMessage: (String) -> Unit = {},
    onOpenAuthorProfile: (String) -> Unit = {},
    directoryMap: Map<String, DirectoryUser> = emptyMap(),
) {
    val tokens = WesalThemeTokens.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val layoutDirection = LocalLayoutDirection.current

    var currentIndex by remember(group.authorId) { mutableIntStateOf(0) }
    val statuses = group.statuses.filter {
        it.resolvedType() in setOf(StatusType.TEXT, StatusType.IMAGE, StatusType.VIDEO)
    }
    val currentStatus = statuses.getOrNull(currentIndex)

    var segmentProgress by remember(currentStatus?.id) { mutableFloatStateOf(0f) }
    var isHolding by remember { mutableStateOf(false) }
    var replyText by remember { mutableStateOf("") }
    var showViewersSheet by remember { mutableStateOf(false) }
    var showEditDialog by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var containerWidthPx by remember { mutableIntStateOf(1) }
    var dragAccumulator by remember { mutableFloatStateOf(0f) }
    var activeVideoLoading by remember(currentStatus?.id) { mutableStateOf(false) }
    var activeVideoError by remember(currentStatus?.id) { mutableStateOf<String?>(null) }

    val paused = isHolding || replyText.isNotEmpty() || showViewersSheet || showEditDialog || showMenu || showDeleteConfirm || activeVideoLoading || activeVideoError != null

    LaunchedEffect(currentStatus?.id) {
        if (currentStatus != null && currentUserId !in currentStatus.viewerIds) {
            onMarkViewed(currentStatus.id)
        }
    }

    LaunchedEffect(currentStatus?.id, paused) {
        if (currentStatus == null) return@LaunchedEffect
        val totalMs = if (currentStatus.resolvedType() == StatusType.VIDEO) 10_000L else 6_000L
        val stepMs = 50L
        while (segmentProgress < 1f) {
            delay(stepMs)
            if (!paused) {
                segmentProgress = (segmentProgress + stepMs.toFloat() / totalMs.toFloat()).coerceAtMost(1f)
            }
        }
        if (currentIndex < statuses.lastIndex) {
            currentIndex++
        } else if (onNextAuthor != null) {
            onNextAuthor()
        } else {
            onDismiss()
        }
    }

    val latestOnDismiss by rememberUpdatedState(onDismiss)
    LaunchedEffect(currentStatus == null) {
        if (currentStatus == null) {
            latestOnDismiss()
        }
    }

    if (currentStatus == null) {
        return
    }

    val isMine = currentStatus.authorId == currentUserId

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(ObsidianCanvasVoid)
                .systemBarsPadding()
                .imePadding()
                .onSizeChanged { containerWidthPx = it.width.coerceAtLeast(1) }
                .pointerInput(currentIndex, statuses.size, layoutDirection) {
                    detectTapGestures(
                        onPress = {
                            isHolding = true
                            tryAwaitRelease()
                            isHolding = false
                        },
                        onTap = { offset ->
                            val tappedLeft = offset.x < containerWidthPx * 0.45f
                            val goNext = if (layoutDirection == LayoutDirection.Rtl) tappedLeft else !tappedLeft
                            if (goNext) {
                                if (currentIndex < statuses.lastIndex) currentIndex++
                                else onNextAuthor?.invoke() ?: onDismiss()
                            } else {
                                if (currentIndex > 0) currentIndex--
                                else onPreviousAuthor?.invoke() ?: onDismiss()
                            }
                        },
                    )
                }
                .pointerInput(group.authorId) {
                    detectHorizontalDragGestures(
                        onDragStart = { dragAccumulator = 0f },
                        onHorizontalDrag = { _, dragAmount -> dragAccumulator += dragAmount },
                        onDragEnd = {
                            val threshold = 110f
                            val swipedNext = if (layoutDirection == LayoutDirection.Rtl) {
                                dragAccumulator > threshold
                            } else {
                                dragAccumulator < -threshold
                            }
                            val swipedPrev = if (layoutDirection == LayoutDirection.Rtl) {
                                dragAccumulator < -threshold
                            } else {
                                dragAccumulator > threshold
                            }
                            when {
                                swipedNext -> onNextAuthor?.invoke() ?: onDismiss()
                                swipedPrev -> onPreviousAuthor?.invoke()
                            }
                            dragAccumulator = 0f
                        },
                    )
                },
        ) {
            AnimatedContent(
                targetState = currentStatus,
                contentKey = { it.id },
                transitionSpec = {
                    ContentTransform(
                        targetContentEnter = fadeIn(tween(260)) + scaleIn(initialScale = 0.96f, animationSpec = tween(260)),
                        initialContentExit = fadeOut(tween(180)) + scaleOut(targetScale = 1.02f, animationSpec = tween(180)),
                    )
                },
                label = "StoryMediaStage",
            ) { animatedStatus ->
                when (animatedStatus.resolvedType()) {
                    StatusType.TEXT -> {
                        val gradientColors = statusPresetGradientColors(StatusBackgroundPreset.fromId(animatedStatus.backgroundPreset))
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Brush.linearGradient(gradientColors))
                                .padding(horizontal = 32.dp, vertical = 96.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = animatedStatus.caption.orEmpty(),
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White,
                                textAlign = TextAlign.Center,
                                lineHeight = 36.sp,
                            )
                        }
                    }
                    StatusType.IMAGE -> {
                        if (!animatedStatus.mediaUrl.isNullOrBlank() || !animatedStatus.storagePath.isNullOrBlank()) {
                            SupabaseStorageAsyncImage(
                                mediaUrl = animatedStatus.mediaUrl,
                                storagePath = animatedStatus.storagePath,
                                contentDescription = stringResource(id = R.string.status_photo_desc),
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize(),
                                loading = {
                                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        CircularProgressIndicator(color = Color.White)
                                    }
                                },
                                error = { onRetry ->
                                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(10.dp),
                                            modifier = Modifier
                                                .background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(16.dp))
                                                .padding(horizontal = 20.dp, vertical = 14.dp),
                                        ) {
                                            Text(
                                                text = stringResource(id = R.string.status_media_retry),
                                                color = Color.White,
                                                style = MaterialTheme.typography.bodyMedium,
                                            )
                                            WesalSecondaryButton(
                                                text = stringResource(id = R.string.retry_action),
                                                icon = Icons.Rounded.Refresh,
                                                onClick = onRetry,
                                            )
                                        }
                                    }
                                },
                            )
                        } else {
                            val bmp by produceState(
                                initialValue = MediaCompressor.getCachedBitmap(animatedStatus.mediaBase64),
                                animatedStatus.mediaBase64,
                            ) {
                                value = MediaCompressor.decodeBase64ToBitmapAsync(animatedStatus.mediaBase64)
                            }
                            val readyBmp = bmp
                            if (readyBmp != null) {
                                Image(
                                    bitmap = readyBmp.asImageBitmap(),
                                    contentDescription = "صورة القصة",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                    }
                    StatusType.VIDEO -> {
                        var tempVideoFile by remember(animatedStatus.id) { mutableStateOf<File?>(null) }
                        var isLoadingVideo by remember(animatedStatus.id) { mutableStateOf(false) }
                        var videoLoadError by remember(animatedStatus.id) { mutableStateOf<String?>(null) }
                        var videoRetryCounter by remember(animatedStatus.id) { mutableIntStateOf(0) }
                        LaunchedEffect(
                            animatedStatus.id,
                            animatedStatus.mediaUrl,
                            animatedStatus.storagePath,
                            animatedStatus.mediaBase64,
                            videoRetryCounter,
                        ) {
                            val url = animatedStatus.mediaUrl
                            val path = animatedStatus.storagePath
                            val b64 = animatedStatus.mediaBase64
                            isLoadingVideo = true
                            videoLoadError = null
                            val resolved = when {
                                !url.isNullOrBlank() || !path.isNullOrBlank() -> MediaCompressor.downloadRemoteMediaToCacheFile(
                                    context = context,
                                    mediaUrl = url,
                                    storagePath = path,
                                    cacheKey = "story_${animatedStatus.id}",
                                    extension = "mp4",
                                )
                                !b64.isNullOrBlank() -> MediaCompressor.writeBase64VideoToTempFile(
                                    context = context,
                                    base64 = b64,
                                    cacheKey = "story_${animatedStatus.id}",
                                )
                                else -> null
                            }
                            tempVideoFile = resolved
                            isLoadingVideo = false
                            if (resolved == null) {
                                videoLoadError = "تعذر تحميل فيديو القصة"
                            }
                        }

                        LaunchedEffect(animatedStatus.id, currentStatus.id, isLoadingVideo, videoLoadError) {
                            if (animatedStatus.id == currentStatus.id) {
                                activeVideoLoading = isLoadingVideo
                                activeVideoError = videoLoadError
                            }
                        }

                        val thumb by produceState(
                            initialValue = MediaCompressor.getCachedBitmap(animatedStatus.thumbnailBase64),
                            animatedStatus.thumbnailBase64,
                        ) {
                            value = MediaCompressor.decodeBase64ToBitmapAsync(animatedStatus.thumbnailBase64)
                        }
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            val vFile = tempVideoFile
                            if (vFile != null && vFile.exists() && videoLoadError == null) {
                                ManagedVideoPlayer(
                                    videoKey = "${animatedStatus.id}:${vFile.absolutePath}:$videoRetryCounter",
                                    paused = paused || animatedStatus.id != currentStatus.id,
                                    looping = true,
                                    onError = { _, _ ->
                                        videoLoadError = "تعذر تشغيل فيديو القصة"
                                    },
                                    configureSource = { vv -> vv.setVideoPath(vFile.absolutePath) },
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                val readyThumb = thumb
                                if (readyThumb != null) {
                                    Image(
                                        bitmap = readyThumb.asImageBitmap(),
                                        contentDescription = "فيديو القصة",
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                                if (isLoadingVideo) {
                                    CircularProgressIndicator(color = Color.White)
                                } else if (videoLoadError != null) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                        modifier = Modifier
                                            .background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(16.dp))
                                            .padding(horizontal = 20.dp, vertical = 14.dp),
                                    ) {
                                        Text(
                                            text = videoLoadError ?: "تعذر تحميل فيديو القصة",
                                            color = Color.White,
                                            style = MaterialTheme.typography.bodyMedium,
                                        )
                                        WesalSecondaryButton(
                                            text = stringResource(id = R.string.retry_action),
                                            icon = Icons.Rounded.Refresh,
                                            onClick = {
                                                if (vFile?.name?.startsWith("story_") == true) {
                                                    runCatching { vFile.delete() }
                                                }
                                                tempVideoFile = null
                                                videoLoadError = null
                                                videoRetryCounter++
                                            },
                                            modifier = Modifier.testTag("story_video_retry_button"),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Top Segmented Progress & Author Header with 3-dot Menu
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    statuses.forEachIndexed { idx, _ ->
                        val p = when {
                            idx < currentIndex -> 1f
                            idx == currentIndex -> segmentProgress
                            else -> 0f
                        }
                        LinearProgressIndicator(
                            progress = { p },
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = Color.White.copy(alpha = 0.35f),
                            modifier = Modifier
                                .weight(1f)
                                .height(3.5.dp)
                                .clip(RoundedCornerShape(2.dp)),
                        )
                    }
                }

                FrostedGlassSurface(
                    shape = RoundedCornerShape(22.dp),
                    containerColor = Color.Black.copy(alpha = 0.40f),
                    elevation = 0.dp,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .then(
                                    if (!isMine) Modifier.clickable {
                                        onDismiss()
                                        onOpenAuthorProfile(group.authorId)
                                    } else Modifier
                                )
                                .padding(2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            WesalAvatar(
                                name = group.authorName,
                                colorIndex = group.authorColorIndex,
                                size = 42.dp,
                                photoBase64 = group.authorPhotoBase64 ?: directoryMap[group.authorId]?.visiblePhotoBase64(),
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = group.authorName,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = "${formatTimeShort(currentStatus.createdAt)} • ${formatRemainingTime(currentStatus.expiresAt, nowMs = serverNowProvider())}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White.copy(alpha = 0.85f),
                                )
                            }
                        }

                        Box {
                            IconButton(
                                onClick = { showMenu = true },
                                modifier = Modifier.size(WesalDimens.TouchMin),
                            ) {
                                Icon(Icons.Rounded.MoreVert, contentDescription = "خيارات القصة", tint = Color.White)
                            }
                            DropdownMenu(
                                expanded = showMenu,
                                onDismissRequest = { showMenu = false },
                            ) {
                                DropdownMenuItem(
                                    text = { Text("مشاركة") },
                                    leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null) },
                                    onClick = {
                                        showMenu = false
                                        if (currentStatus.resolvedType() == StatusType.TEXT) {
                                            shareTextStatus(context, currentStatus.caption.orEmpty())
                                        } else {
                                            scope.launch {
                                                MediaCompressor.shareStatusMediaAsync(context, currentStatus)
                                                    .onFailure { onShowMessage("تعذرت مشاركة القصة") }
                                            }
                                        }
                                    },
                                )
                                if (currentStatus.resolvedType() != StatusType.TEXT) {
                                    DropdownMenuItem(
                                        text = { Text("حفظ في الجهاز") },
                                        leadingIcon = { Icon(Icons.Rounded.Download, contentDescription = null) },
                                        onClick = {
                                            showMenu = false
                                            scope.launch {
                                                MediaCompressor.saveStatusMediaToDevice(context, currentStatus)
                                                    .onSuccess(onShowMessage)
                                                    .onFailure { onShowMessage("تعذر الحفظ في الجهاز") }
                                            }
                                        },
                                    )
                                }
                                if (currentStatus.resolvedType() == StatusType.VIDEO) {
                                    DropdownMenuItem(
                                        text = { Text("فتح المشغّل الكامل") },
                                        leadingIcon = { Icon(Icons.Rounded.PlayArrow, contentDescription = null) },
                                        onClick = {
                                            showMenu = false
                                            onOpenVideo(currentStatus)
                                        },
                                    )
                                }
                                if (isMine) {
                                    DropdownMenuItem(
                                        text = { Text("تعديل الوصف والخصوصية") },
                                        leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                                        onClick = {
                                            showMenu = false
                                            showEditDialog = true
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("أرشفة") },
                                        leadingIcon = { Icon(Icons.Rounded.Archive, contentDescription = null) },
                                        onClick = {
                                            showMenu = false
                                            onArchiveStory(currentStatus)
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("حذف", color = MaterialTheme.colorScheme.error) },
                                        leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                                        onClick = {
                                            showMenu = false
                                            showDeleteConfirm = true
                                        },
                                    )
                                } else {
                                    DropdownMenuItem(
                                        text = { Text(if (group.isMuted) "إلغاء كتم التحديثات" else "كتم تحديثات ${group.authorName}") },
                                        leadingIcon = { Icon(Icons.AutoMirrored.Rounded.VolumeOff, contentDescription = null) },
                                        onClick = {
                                            showMenu = false
                                            onToggleMuteAuthor(currentStatus.authorId)
                                        },
                                    )
                                }
                            }
                        }

                        IconButton(onClick = onDismiss, modifier = Modifier.size(WesalDimens.TouchMin)) {
                            Icon(Icons.Rounded.Close, contentDescription = "إغلاق", tint = Color.White)
                        }
                    }
                }
            }

            // Bottom Caption + Viewers / Reply & Reactions
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val cap = currentStatus.caption
                if (currentStatus.resolvedType() != StatusType.TEXT && !cap.isNullOrBlank()) {
                    Surface(
                        color = Color.Black.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        Text(
                            text = cap,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        )
                    }
                }

                if (isMine) {
                    Surface(
                        color = Color.White.copy(alpha = 0.24f),
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .clickable { showViewersSheet = true },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Visibility,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = "${(currentStatus.viewerIds.size - 1).coerceAtLeast(0)} مشاهدة • ${currentStatus.reactions.size} تفاعل",
                                style = MaterialTheme.typography.labelLarge,
                                color = Color.White,
                            )
                        }
                    }
                } else {
                    val myEmoji = currentStatus.reactions[currentUserId]
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        items(QuickReactionEmojis, key = { it }) { emoji ->
                            val active = myEmoji == emoji
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .clickable { onToggleReaction(currentStatus, emoji) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(CircleShape)
                                        .background(if (active) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.22f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(emoji, fontSize = 19.sp)
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = replyText,
                            onValueChange = { replyText = it.take(300) },
                            placeholder = { Text("رد على قصة ${group.authorName}…", color = Color.White.copy(alpha = 0.7f)) },
                            singleLine = true,
                            shape = RoundedCornerShape(24.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                focusedBorderColor = Color.White,
                                unfocusedBorderColor = Color.White.copy(alpha = 0.45f),
                                focusedContainerColor = Color.Black.copy(alpha = 0.35f),
                                unfocusedContainerColor = Color.Black.copy(alpha = 0.28f),
                            ),
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            enabled = replyText.isNotBlank(),
                            onClick = {
                                val r = replyText
                                replyText = ""
                                onReplyToStory(currentStatus, r)
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "إرسال الرد", tint = Color.White)
                        }
                    }
                }
            }
        }
    }

    if (showDeleteConfirm) {
        WesalAlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = "حذف الحالة؟",
            confirmText = "حذف",
            isDestructive = true,
            onConfirm = {
                showDeleteConfirm = false
                onDelete(currentStatus.id)
            },
            dismissText = "إلغاء",
            onDismissClick = { showDeleteConfirm = false },
        ) {
            Text(
                text = "سيتم حذف هذه القصة نهائياً.",
                style = MaterialTheme.typography.bodyMedium,
                color = tokens.inkSecondary,
            )
        }
    }

    if (showViewersSheet) {
        StoryViewersAnalyticsSheet(
            currentStatus = currentStatus,
            currentUserId = currentUserId,
            directoryMap = directoryMap,
            onDismiss = { showViewersSheet = false },
            onOpenAuthorProfile = { uid ->
                showViewersSheet = false
                onDismiss()
                onOpenAuthorProfile(uid)
            },
        )
    }

    if (showEditDialog) {
        var capInput by remember(currentStatus.id) { mutableStateOf(currentStatus.caption.orEmpty()) }
        var privInput by remember(currentStatus.id) { mutableStateOf(currentStatus.resolvedPrivacy()) }
        WesalAlertDialog(
            onDismissRequest = { showEditDialog = false },
            title = "تعديل القصة",
            confirmText = "حفظ",
            onConfirm = {
                onUpdateStoryCaptionAndPrivacy(currentStatus, capInput.trim(), privInput)
                showEditDialog = false
            },
            dismissText = "إلغاء",
            onDismissClick = { showEditDialog = false },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                WesalTextField(
                    value = capInput,
                    onValueChange = { capInput = it.take(240) },
                    label = "التعليق",
                    modifier = Modifier.fillMaxWidth(),
                )
                StoryPrivacy.entries.forEach { mode ->
                    val sel = privInput == mode
                    WesalPanel(
                        containerColor = if (sel) tokens.accentSoft else tokens.surfaceBase,
                        onClick = { privInput = mode },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = mode.labelAr,
                            color = if (sel) tokens.onAccentSoft else tokens.inkPrimary,
                            fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StoryViewersAnalyticsSheet(
    currentStatus: StatusItem,
    currentUserId: String,
    directoryMap: Map<String, DirectoryUser>,
    onDismiss: () -> Unit,
    onOpenAuthorProfile: (String) -> Unit,
) {
    val tokens = WesalThemeTokens.colors
    val viewerList = currentStatus.viewerIds.filter { it != currentUserId }
    val totalViews = viewerList.size
    val totalReactions = currentStatus.reactions.size
    val engagementPercent = if (totalViews > 0) ((totalReactions * 100) / totalViews).coerceAtMost(100) else 0
    val reactionCounts = remember(currentStatus.reactions) {
        currentStatus.reactions.values.groupingBy { it }.eachCount()
            .entries.sortedByDescending { it.value }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = tokens.surfaceElevated,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = WesalDimens.SheetPadding, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "تحليلات القصة",
                style = MaterialTheme.typography.titleLarge,
                color = tokens.inkPrimary,
                fontWeight = FontWeight.Bold,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(WesalDimens.RadiusMd),
                    color = tokens.surfaceBase,
                    modifier = Modifier
                        .weight(1f)
                        .border(WesalDimens.HairlineWidth, tokens.borderHairline, RoundedCornerShape(WesalDimens.RadiusMd)),
                ) {
                    Column(
                        modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text("$totalViews", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = tokens.accentInk)
                        Text("المشاهدات", style = MaterialTheme.typography.labelMedium, color = tokens.inkSecondary)
                    }
                }
                Surface(
                    shape = RoundedCornerShape(WesalDimens.RadiusMd),
                    color = tokens.surfaceBase,
                    modifier = Modifier
                        .weight(1f)
                        .border(WesalDimens.HairlineWidth, tokens.borderHairline, RoundedCornerShape(WesalDimens.RadiusMd)),
                ) {
                    Column(
                        modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text("$totalReactions", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = tokens.accentInk)
                        Text("التفاعلات", style = MaterialTheme.typography.labelMedium, color = tokens.inkSecondary)
                    }
                }
                Surface(
                    shape = RoundedCornerShape(WesalDimens.RadiusMd),
                    color = tokens.surfaceBase,
                    modifier = Modifier
                        .weight(1f)
                        .border(WesalDimens.HairlineWidth, tokens.borderHairline, RoundedCornerShape(WesalDimens.RadiusMd)),
                ) {
                    Column(
                        modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text("$engagementPercent%", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = tokens.accentInk)
                        Text("نسبة التفاعل", style = MaterialTheme.typography.labelMedium, color = tokens.inkSecondary)
                    }
                }
            }

            if (reactionCounts.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(reactionCounts, key = { it.key }) { (emoji, count) ->
                        Surface(
                            shape = RoundedCornerShape(WesalDimens.RadiusSm),
                            color = tokens.surfaceBase,
                        ) {
                            Text(
                                text = "$emoji $count",
                                style = MaterialTheme.typography.labelLarge,
                                color = tokens.inkPrimary,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            }

            Text("المشاهدون (${viewerList.size})", style = MaterialTheme.typography.titleMedium, color = tokens.inkPrimary, fontWeight = FontWeight.Bold)
            if (viewerList.isEmpty()) {
                Text(
                    text = "لم يشاهد أحد هذه القصة بعد.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = tokens.inkSecondary,
                    modifier = Modifier.padding(vertical = 10.dp),
                )
            } else {
                viewerList.forEach { uid ->
                    val dir = directoryMap[uid]
                    val reaction = currentStatus.reactions[uid]
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(WesalDimens.RadiusSm))
                            .clickable { onOpenAuthorProfile(uid) }
                            .padding(vertical = 6.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        WesalAvatar(
                            name = dir?.displayName ?: "مستخدم وصال",
                            colorIndex = dir?.avatarColorIndex?.toInt() ?: 0,
                            size = 40.dp,
                            photoBase64 = dir?.visiblePhotoBase64(),
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(dir?.displayName ?: uid.take(10), style = MaterialTheme.typography.titleSmall, color = tokens.inkPrimary, modifier = Modifier.weight(1f))
                        if (!reaction.isNullOrBlank()) {
                            Text(reaction, fontSize = 20.sp)
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
        }
    }
}

private fun formatRemainingTime(expiresAt: Timestamp?, nowMs: Long = System.currentTimeMillis()): String {
    if (expiresAt == null) return "24 ساعة"
    val diffMs = expiresAt.toDate().time - nowMs
    if (diffMs <= 0L) return "منتهية"
    val hours = (diffMs / (60 * 60 * 1000L)).toInt()
    val mins = ((diffMs % (60 * 60 * 1000L)) / (60 * 1000L)).toInt()
    return if (hours >= 1) "متبقي ${hours}س" else "متبقي ${mins.coerceAtLeast(1)}د"
}
