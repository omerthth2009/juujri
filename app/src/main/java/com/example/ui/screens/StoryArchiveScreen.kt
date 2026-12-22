/**
 * Story archive screen allowing users to browse, preview, share, download, edit,
 * republish, or permanently delete active and archived stories.
 */
package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.media.MediaCompressor
import com.example.data.model.StatusBackgroundPreset
import com.example.data.model.StatusItem
import com.example.data.model.StatusType
import com.example.data.model.StoryPrivacy
import com.example.data.model.UiState
import com.example.ui.components.AuroraGlassBackground
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.FrostedGlassSurface
import com.example.ui.components.FullscreenVideoPlayerDialog
import com.example.ui.components.LocalWesalInsideSkySource
import com.example.ui.components.LocalWesalSky
import com.example.ui.components.SupabaseStorageAsyncImage
import com.example.ui.components.WesalSubScreenTopBar
import com.example.ui.components.formatChatListTime
import com.example.ui.theme.LocalWesalColors
import com.example.ui.theme.WesalDimens
import com.example.ui.viewmodel.StatusViewModel
import kotlinx.coroutines.launch

@Composable
fun StoryArchiveScreen(
    viewModel: StatusViewModel,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val glass = LocalWesalColors.current
    val snackbarHostState = remember { SnackbarHostState() }
    val archiveState by viewModel.myArchiveState.collectAsStateWithLifecycle()

    var editingStory by remember { mutableStateOf<StatusItem?>(null) }
    var playingVideoStory by remember { mutableStateOf<StatusItem?>(null) }
    var viewingImageStory by remember { mutableStateOf<StatusItem?>(null) }
    var deleteConfirmStory by remember { mutableStateOf<StatusItem?>(null) }

    LaunchedEffect(Unit) {
        viewModel.events.collect { msg ->
            onShowMessage(msg)
            snackbarHostState.showSnackbar(msg)
        }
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
                    title = "أرشيف قصصي",
                    onBack = onBack,
                )
            },
        ) { innerPadding ->
            when (val state = archiveState) {
                is UiState.Loading -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                is UiState.Error -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        EmptyStatePanel(
                            icon = Icons.Rounded.Archive,
                            title = "تعذر تحميل الأرشيف",
                            subtitle = state.message,
                            isError = true,
                        )
                    }
                }
                is UiState.Success -> {
                    val archivedStories = remember(state.data) {
                        state.data.filter {
                            it.resolvedType() in setOf(StatusType.TEXT, StatusType.IMAGE, StatusType.VIDEO)
                        }
                    }
                    if (archivedStories.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(top = innerPadding.calculateTopPadding()),
                            contentAlignment = Alignment.Center,
                        ) {
                            EmptyStatePanel(
                                icon = Icons.Rounded.Archive,
                                title = "الأرشيف فارغ",
                                subtitle = "ستظهر هنا حالاتك النصية والقصص النشطة والمؤرشفة لإعادة نشرها أو إدارتها.",
                            )
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(top = innerPadding.calculateTopPadding())
                                .navigationBarsPadding(),
                            contentAlignment = Alignment.TopCenter,
                        ) {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .widthIn(max = 720.dp)
                                    .fillMaxWidth(),
                                contentPadding = PaddingValues(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                items(archivedStories, key = { it.id }) { story ->
                                    var menuExpanded by remember(story.id) { mutableStateOf(false) }

                                    FrostedGlassSurface(
                                        shape = RoundedCornerShape(WesalDimens.RadiusLg),
                                        containerColor = glass.glassHigh,
                                        elevation = 0.dp,
                                        onClick = {
                                            val hasMedia = !story.mediaUrl.isNullOrBlank() ||
                                                !story.storagePath.isNullOrBlank() ||
                                                !story.mediaBase64.isNullOrBlank()
                                            when {
                                                story.resolvedType() == StatusType.TEXT -> viewingImageStory = story
                                                story.resolvedType() == StatusType.VIDEO && hasMedia -> playingVideoStory = story
                                                hasMedia -> viewingImageStory = story
                                            }
                                        },
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(14.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(60.dp)
                                                    .clip(RoundedCornerShape(16.dp))
                                                    .background(
                                                        if (story.resolvedType() == StatusType.TEXT) {
                                                            Brush.linearGradient(statusPresetGradientColors(StatusBackgroundPreset.fromId(story.backgroundPreset)))
                                                        } else {
                                                            Brush.linearGradient(
                                                                listOf(
                                                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                                                )
                                                            )
                                                        }
                                                    ),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                when (story.resolvedType()) {
                                                    StatusType.TEXT -> {
                                                        Icon(Icons.Rounded.TextFields, contentDescription = "حالة نصية", tint = Color.White, modifier = Modifier.size(26.dp))
                                                    }
                                                    StatusType.IMAGE -> {
                                                        if (!story.mediaUrl.isNullOrBlank() || !story.storagePath.isNullOrBlank()) {
                                                            SupabaseStorageAsyncImage(
                                                                mediaUrl = story.mediaUrl,
                                                                storagePath = story.storagePath,
                                                                contentDescription = "صورة القصة",
                                                                contentScale = ContentScale.Crop,
                                                                modifier = Modifier.fillMaxSize(),
                                                            )
                                                        } else {
                                                            val bmp by produceState(
                                                                initialValue = MediaCompressor.getCachedBitmap(story.mediaBase64),
                                                                story.mediaBase64,
                                                            ) {
                                                                value = MediaCompressor.decodeBase64ToBitmapAsync(story.mediaBase64)
                                                            }
                                                            val readyBmp = bmp
                                                            if (readyBmp != null) {
                                                                Image(readyBmp.asImageBitmap(), contentDescription = "صورة القصة", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                                            }
                                                        }
                                                    }
                                                    StatusType.VIDEO -> {
                                                        val thumb by produceState(
                                                            initialValue = MediaCompressor.getCachedBitmap(story.thumbnailBase64),
                                                            story.thumbnailBase64,
                                                        ) {
                                                            value = MediaCompressor.decodeBase64ToBitmapAsync(story.thumbnailBase64)
                                                        }
                                                        val readyThumb = thumb
                                                        if (readyThumb != null) {
                                                            Image(readyThumb.asImageBitmap(), contentDescription = "فيديو القصة", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                                        }
                                                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
                                                    }
                                                }
                                            }

                                            Spacer(modifier = Modifier.width(12.dp))

                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = story.caption?.ifBlank { null } ?: when (story.resolvedType()) {
                                                        StatusType.TEXT -> "حالة نصية"
                                                        StatusType.VIDEO -> "قصة فيديو"
                                                        StatusType.IMAGE -> "قصة صورة"
                                                    },
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                Text(
                                                    text = "${formatChatListTime(story.createdAt)} • ${story.resolvedPrivacy().labelAr}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                ) {
                                                    Icon(Icons.Rounded.Visibility, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
                                                    Text(
                                                        text = "${(story.viewerIds.size - 1).coerceAtLeast(0)} مشاهدة",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.primary,
                                                    )
                                                    Text(
                                                        text = if (story.archived) "• مؤرشفة" else "• نشطة",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = if (story.archived) MaterialTheme.colorScheme.onSurfaceVariant else glass.onlinePulse,
                                                    )
                                                }
                                            }

                                            Box {
                                                IconButton(
                                                    onClick = { menuExpanded = true },
                                                    modifier = Modifier
                                                        .size(48.dp)
                                                        .testTag("archive_story_menu_${story.id}"),
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.MoreVert,
                                                        contentDescription = "خيارات القصة",
                                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                }
                                                DropdownMenu(
                                                    expanded = menuExpanded,
                                                    onDismissRequest = { menuExpanded = false },
                                                    containerColor = glass.glassHigh,
                                                ) {
                                                    DropdownMenuItem(
                                                        text = { Text("عرض القصة") },
                                                        leadingIcon = { Icon(Icons.Rounded.Visibility, contentDescription = null) },
                                                        onClick = {
                                                            menuExpanded = false
                                                            if (story.resolvedType() == StatusType.VIDEO) playingVideoStory = story
                                                            else viewingImageStory = story
                                                        },
                                                    )
                                                    DropdownMenuItem(
                                                        text = { Text("مشاركة") },
                                                        leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null) },
                                                        onClick = {
                                                            menuExpanded = false
                                                            if (story.resolvedType() == StatusType.TEXT) {
                                                                shareTextStatus(context, story.caption.orEmpty())
                                                            } else {
                                                                scope.launch {
                                                                    MediaCompressor.shareStatusMediaAsync(context, story).onFailure {
                                                                        snackbarHostState.showSnackbar("تعذرت مشاركة القصة")
                                                                    }
                                                                }
                                                            }
                                                        },
                                                    )
                                                    if (story.resolvedType() != StatusType.TEXT) {
                                                        DropdownMenuItem(
                                                            text = { Text("حفظ في الجهاز") },
                                                            leadingIcon = { Icon(Icons.Rounded.Download, contentDescription = null) },
                                                            onClick = {
                                                                menuExpanded = false
                                                                scope.launch {
                                                                    MediaCompressor.saveStatusMediaToDevice(context, story)
                                                                        .onSuccess { msg -> snackbarHostState.showSnackbar(msg) }
                                                                        .onFailure { snackbarHostState.showSnackbar("تعذر الحفظ في الجهاز") }
                                                                }
                                                            },
                                                        )
                                                    }
                                                    DropdownMenuItem(
                                                        text = { Text("تعديل الوصف والخصوصية") },
                                                        leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                                                        onClick = {
                                                            menuExpanded = false
                                                            editingStory = story
                                                        },
                                                    )
                                                    DropdownMenuItem(
                                                        text = { Text("إعادة نشر 24 ساعة") },
                                                        leadingIcon = { Icon(Icons.Rounded.Restore, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                                                        onClick = {
                                                            menuExpanded = false
                                                            viewModel.updateStoryMetadata(
                                                                statusId = story.id,
                                                                caption = story.caption.orEmpty(),
                                                                privacyMode = story.resolvedPrivacy(),
                                                                allowedViewerIds = story.allowedViewerIds,
                                                                excludedViewerIds = story.excludedViewerIds,
                                                                archived = false,
                                                            )
                                                        },
                                                    )
                                                    DropdownMenuItem(
                                                        text = { Text("حذف", color = MaterialTheme.colorScheme.error) },
                                                        leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                                                        onClick = {
                                                            menuExpanded = false
                                                            deleteConfirmStory = story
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
                }
            }
        }
    }

    val confirmDel = deleteConfirmStory
    if (confirmDel != null) {
        AlertDialog(
            onDismissRequest = { deleteConfirmStory = null },
            containerColor = glass.glassHigh,
            title = { Text("حذف القصة نهائياً؟") },
            text = { Text("لا يمكن التراجع عن حذف هذه القصة من أرشيفك.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteStatus(confirmDel.id)
                        deleteConfirmStory = null
                    },
                ) { Text("حذف", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { deleteConfirmStory = null }) { Text("إلغاء") }
            },
        )
    }

    val editTarget = editingStory
    if (editTarget != null) {
        var captionInput by remember(editTarget.id) { mutableStateOf(editTarget.caption.orEmpty()) }
        var priv by remember(editTarget.id) { mutableStateOf(editTarget.resolvedPrivacy()) }

        AlertDialog(
            onDismissRequest = { editingStory = null },
            containerColor = glass.glassHigh,
            title = { Text("تعديل القصة") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedTextField(
                        value = captionInput,
                        onValueChange = { captionInput = it.take(240) },
                        label = { Text("التعليق") },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text("الخصوصية", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    StoryPrivacy.entries.forEach { mode ->
                        val sel = priv == mode
                        FrostedGlassSurface(
                            shape = RoundedCornerShape(12.dp),
                            containerColor = if (sel) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else glass.glassLow,
                            onClick = { priv = mode },
                        ) {
                            Text(
                                text = mode.labelAr,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.updateStoryMetadata(
                            statusId = editTarget.id,
                            caption = captionInput.trim(),
                            privacyMode = priv,
                            allowedViewerIds = editTarget.allowedViewerIds,
                            excludedViewerIds = editTarget.excludedViewerIds,
                            archived = editTarget.archived,
                        ) {
                            editingStory = null
                        }
                    },
                ) { Text("حفظ") }
            },
            dismissButton = {
                TextButton(onClick = { editingStory = null }) { Text("إلغاء") }
            },
        )
    }

    val imgStory = viewingImageStory
    if (imgStory != null) {
        val bmp by produceState(
            initialValue = MediaCompressor.getCachedBitmap(imgStory.mediaBase64),
            imgStory.mediaBase64,
        ) {
            value = MediaCompressor.decodeBase64ToBitmapAsync(imgStory.mediaBase64)
        }
        Dialog(onDismissRequest = { viewingImageStory = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            CompositionLocalProvider(
                LocalWesalSky provides null,
                LocalWesalInsideSkySource provides false,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .systemBarsPadding()
                        .then(
                            if (imgStory.resolvedType() == StatusType.TEXT) {
                                Modifier
                                    .background(Brush.linearGradient(statusPresetGradientColors(StatusBackgroundPreset.fromId(imgStory.backgroundPreset))))
                                    .padding(32.dp)
                            } else {
                                Modifier.background(Color.Black)
                            }
                        )
                        .clickable { viewingImageStory = null },
                    contentAlignment = Alignment.Center,
                ) {
                    val readyBmp = bmp
                    if (imgStory.resolvedType() == StatusType.TEXT) {
                        Text(
                            text = imgStory.caption.orEmpty(),
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            textAlign = TextAlign.Center,
                            lineHeight = 36.sp,
                        )
                    } else if (!imgStory.mediaUrl.isNullOrBlank() || !imgStory.storagePath.isNullOrBlank()) {
                        SupabaseStorageAsyncImage(
                            mediaUrl = imgStory.mediaUrl,
                            storagePath = imgStory.storagePath,
                            contentDescription = "صورة القصة",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else if (readyBmp != null) {
                        Image(readyBmp.asImageBitmap(), contentDescription = "صورة القصة", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                    }
                    IconButton(
                        onClick = { viewingImageStory = null },
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(16.dp)
                            .size(WesalDimens.TouchMin),
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "إغلاق", tint = Color.White)
                    }
                }
            }
        }
    }

    val videoStory = playingVideoStory
    if (videoStory != null && (!videoStory.mediaUrl.isNullOrBlank() || !videoStory.storagePath.isNullOrBlank() || !videoStory.mediaBase64.isNullOrBlank())) {
        FullscreenVideoPlayerDialog(
            videoBase64 = videoStory.mediaBase64.orEmpty(),
            videoUrl = videoStory.mediaUrl,
            storagePath = videoStory.storagePath,
            cacheKey = "story_${videoStory.id}",
            caption = videoStory.caption.orEmpty(),
            onDismiss = { playingVideoStory = null },
        )
    }
}
