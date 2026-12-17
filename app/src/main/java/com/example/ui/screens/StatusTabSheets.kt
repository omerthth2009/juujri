package com.example.ui.screens

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.media.MediaCompressor
import com.example.data.model.AuthorStatusGroup
import com.example.data.model.StatusBackgroundPreset
import com.example.data.model.StatusItem
import com.example.data.model.StatusType
import com.example.data.model.StoryPrivacy
import com.example.ui.components.SupabaseStorageAsyncImage
import com.example.ui.components.WesalFilterPill
import com.example.ui.components.WesalPanel
import com.example.ui.components.WesalPrimaryButton
import com.example.ui.components.WesalTextField
import com.example.ui.components.formatTimeShort
import com.example.ui.theme.WesalDimens
import com.example.ui.theme.WesalThemeTokens
import com.example.ui.viewmodel.StatusViewModel
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TextStatusComposerSheet(
    viewModel: StatusViewModel,
    onDismiss: () -> Unit,
) {
    val tokens = WesalThemeTokens.colors
    var statusText by remember { mutableStateOf("") }
    var selectedPreset by remember { mutableStateOf(StatusBackgroundPreset.OBSIDIAN) }
    var selectedPrivacy by remember { mutableStateOf(StoryPrivacy.CONTACTS) }
    val isPublishing by viewModel.isUploadingStory.collectAsStateWithLifecycle()

    ModalBottomSheet(
        onDismissRequest = { if (!isPublishing) onDismiss() },
        containerColor = tokens.surfaceElevated,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = WesalDimens.SheetPadding, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "إنشاء حالة نصية",
                style = MaterialTheme.typography.titleLarge,
                color = tokens.inkPrimary,
                fontWeight = FontWeight.Bold,
            )
            Surface(
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(148.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Brush.linearGradient(statusPresetGradientColors(selectedPreset)))
                        .padding(18.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = statusText.ifBlank { "اكتب ما تفكر به ليظهر لجهات اتصالك…" },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (statusText.isBlank()) Color.White.copy(alpha = 0.65f) else Color.White,
                        textAlign = TextAlign.Center,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            WesalTextField(
                value = statusText,
                onValueChange = { statusText = it.take(300) },
                label = "نص الحالة",
                placeholder = "اكتب حالتك هنا (حتى ٣٠٠ حرف)…",
                maxLines = 4,
                supportingText = { Text("${statusText.length} / 300", color = tokens.inkMuted) },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("text_status_input"),
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                items(StatusBackgroundPreset.entries, key = { it.name }) { preset ->
                    val active = selectedPreset == preset
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable { selectedPreset = preset },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Brush.linearGradient(statusPresetGradientColors(preset)))
                                .border(
                                    width = if (active) 2.5.dp else WesalDimens.HairlineWidth,
                                    color = if (active) Color.White else tokens.borderHairline,
                                    shape = CircleShape,
                                ),
                        )
                    }
                }
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(listOf(StoryPrivacy.CONTACTS, StoryPrivacy.EVERYONE), key = { it.name }) { mode ->
                    WesalFilterPill(
                        label = mode.labelAr,
                        selected = selectedPrivacy == mode,
                        onClick = { selectedPrivacy = mode },
                    )
                }
            }
            WesalPrimaryButton(
                text = if (isPublishing) "جارٍ النشر…" else "نشر الحالة",
                icon = Icons.AutoMirrored.Rounded.Send,
                enabled = statusText.isNotBlank() && !isPublishing,
                onClick = {
                    viewModel.postTextStatus(
                        text = statusText,
                        backgroundPreset = selectedPreset.id,
                        privacyMode = selectedPrivacy,
                        onDone = onDismiss,
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("publish_text_status_button"),
            )
            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StatusCreatePickerSheet(
    onDismiss: () -> Unit,
    onCreateTextStatus: () -> Unit,
    onLaunchStudio: (StoryStudioEntry) -> Unit,
) {
    val tokens = WesalThemeTokens.colors
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = tokens.surfaceElevated,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = WesalDimens.SheetPadding, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "إضافة تحديث جديد",
                style = MaterialTheme.typography.titleLarge,
                color = tokens.inkPrimary,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "اكتب حالة نصية، أو التقط صورة أو مقطع فيديو، أو اختر من معرض جهازك.",
                style = MaterialTheme.typography.bodySmall,
                color = tokens.inkSecondary,
            )

            CreationOptionRow(
                icon = Icons.Rounded.TextFields,
                title = "حالة نصية",
                subtitle = "كتابة نص بخلفية متدرجة وألوان مخصصة",
                onClick = {
                    onDismiss()
                    onCreateTextStatus()
                },
                modifier = Modifier.testTag("create_text_story_option"),
            )
            CreationOptionRow(
                icon = Icons.Rounded.CameraAlt,
                title = "التقاط صورة",
                subtitle = "فتح الكاميرا مع دعم الفلاش والقص والتعليق",
                onClick = {
                    onDismiss()
                    onLaunchStudio(StoryStudioEntry.CAMERA_PHOTO)
                },
                modifier = Modifier.testTag("create_photo_story_option"),
            )
            CreationOptionRow(
                icon = Icons.Rounded.Videocam,
                title = "تسجيل فيديو",
                subtitle = "تسجيل مقطع فيديو مباشر وقص المدة المثالية",
                onClick = {
                    onDismiss()
                    onLaunchStudio(StoryStudioEntry.CAMERA_VIDEO)
                },
                modifier = Modifier.testTag("create_video_story_option"),
            )
            CreationOptionRow(
                icon = Icons.Rounded.PhotoLibrary,
                title = "اختيار صورة أو فيديو من المعرض",
                subtitle = "استيراد سريع عبر منتقي الوسائط",
                onClick = {
                    onDismiss()
                    onLaunchStudio(StoryStudioEntry.GALLERY)
                },
                modifier = Modifier.testTag("create_gallery_story_option"),
            )
            Spacer(modifier = Modifier.height(14.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MyStoriesManageSheet(
    myGroup: AuthorStatusGroup?,
    viewModel: StatusViewModel,
    onDismiss: () -> Unit,
    onAddNew: () -> Unit,
    onOpenMyGroupViewer: (AuthorStatusGroup) -> Unit,
    onRequestDelete: (StatusItem) -> Unit,
    onShowMessage: (String) -> Unit,
) {
    val tokens = WesalThemeTokens.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = tokens.surfaceElevated,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = WesalDimens.SheetPadding, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("إدارة حالاتي", style = MaterialTheme.typography.titleLarge, color = tokens.inkPrimary, fontWeight = FontWeight.Bold)
                TextButton(onClick = {
                    onDismiss()
                    onAddNew()
                }) {
                    Icon(Icons.Rounded.Add, contentDescription = null, tint = tokens.accentInk, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("إضافة جديدة", color = tokens.accentInk)
                }
            }

            if (myGroup == null || myGroup.statuses.isEmpty()) {
                Text(
                    "لا توجد حالات نشطة حالياً.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = tokens.inkSecondary,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            } else {
                myGroup.statuses.forEach { st ->
                    var menuOpen by remember(st.id) { mutableStateOf(false) }
                    WesalPanel(
                        containerColor = tokens.surfaceBase,
                        onClick = {
                            onDismiss()
                            onOpenMyGroupViewer(myGroup)
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(WesalDimens.CardPaddingCompact),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(50.dp)
                                    .clip(RoundedCornerShape(WesalDimens.RadiusMd))
                                    .background(
                                        if (st.resolvedType() == StatusType.TEXT) {
                                            Brush.linearGradient(statusPresetGradientColors(StatusBackgroundPreset.fromId(st.backgroundPreset)))
                                        } else {
                                            Brush.linearGradient(listOf(tokens.accentSoft, tokens.accentSoft))
                                        }
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (st.resolvedType() == StatusType.TEXT) {
                                    Icon(Icons.Rounded.TextFields, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
                                } else if (st.resolvedType() == StatusType.IMAGE && (!st.mediaUrl.isNullOrBlank() || !st.storagePath.isNullOrBlank())) {
                                    SupabaseStorageAsyncImage(
                                        mediaUrl = st.mediaUrl,
                                        storagePath = st.storagePath,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                } else {
                                    val thumbB64 = if (st.resolvedType() == StatusType.VIDEO) st.thumbnailBase64 else st.mediaBase64
                                    val bmp by produceState(
                                        initialValue = MediaCompressor.getCachedBitmap(thumbB64),
                                        thumbB64,
                                    ) {
                                        value = MediaCompressor.decodeBase64ToBitmapAsync(thumbB64)
                                    }
                                    val readyBmp = bmp
                                    if (readyBmp != null) {
                                        Image(readyBmp.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                    }
                                }
                                if (st.resolvedType() == StatusType.VIDEO) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
                                }
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = st.caption?.ifBlank { null } ?: when (st.resolvedType()) {
                                        StatusType.TEXT -> "حالة نصية"
                                        StatusType.VIDEO -> "قصة فيديو"
                                        StatusType.IMAGE -> "قصة صورة"
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    color = tokens.inkPrimary,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${formatTimeShort(st.createdAt)} • ${(st.viewerIds.size - 1).coerceAtLeast(0)} مشاهدة",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = tokens.inkSecondary,
                                )
                            }

                            Box {
                                IconButton(
                                    onClick = { menuOpen = true },
                                    modifier = Modifier.size(WesalDimens.TouchMin),
                                ) {
                                    Icon(Icons.Rounded.MoreVert, contentDescription = "خيارات", tint = tokens.inkSecondary)
                                }
                                DropdownMenu(
                                    expanded = menuOpen,
                                    onDismissRequest = { menuOpen = false },
                                    containerColor = tokens.surfaceElevated,
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("عرض القصة", color = tokens.inkPrimary) },
                                        leadingIcon = { Icon(Icons.Rounded.Visibility, contentDescription = null, tint = tokens.accentInk) },
                                        onClick = {
                                            menuOpen = false
                                            onDismiss()
                                            onOpenMyGroupViewer(myGroup)
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("مشاركة", color = tokens.inkPrimary) },
                                        leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null, tint = tokens.accentInk) },
                                        onClick = {
                                            menuOpen = false
                                            if (st.resolvedType() == StatusType.TEXT) {
                                                shareTextStatus(context, st.caption.orEmpty())
                                            } else {
                                                scope.launch {
                                                    MediaCompressor.shareStatusMediaAsync(context, st)
                                                        .onFailure { onShowMessage("تعذرت مشاركة القصة") }
                                                }
                                            }
                                        },
                                    )
                                    if (st.resolvedType() != StatusType.TEXT) {
                                        DropdownMenuItem(
                                            text = { Text("حفظ في الجهاز", color = tokens.inkPrimary) },
                                            leadingIcon = { Icon(Icons.Rounded.Download, contentDescription = null, tint = tokens.accentInk) },
                                            onClick = {
                                                menuOpen = false
                                                scope.launch {
                                                    MediaCompressor.saveStatusMediaToDevice(context, st)
                                                        .onSuccess(onShowMessage)
                                                        .onFailure { onShowMessage("تعذر الحفظ في الجهاز") }
                                                }
                                            },
                                        )
                                    }
                                    DropdownMenuItem(
                                        text = { Text("أرشفة", color = tokens.inkPrimary) },
                                        leadingIcon = { Icon(Icons.Rounded.Archive, contentDescription = null, tint = tokens.accentInk) },
                                        onClick = {
                                            menuOpen = false
                                            viewModel.updateStoryMetadata(
                                                statusId = st.id,
                                                caption = st.caption.orEmpty(),
                                                privacyMode = st.resolvedPrivacy(),
                                                allowedViewerIds = st.allowedViewerIds,
                                                excludedViewerIds = st.excludedViewerIds,
                                                archived = true,
                                            )
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("حذف", color = tokens.statusError) },
                                        leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null, tint = tokens.statusError) },
                                        onClick = {
                                            menuOpen = false
                                            onRequestDelete(st)
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
        }
    }
}

@Composable
private fun CreationOptionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = WesalThemeTokens.colors
    WesalPanel(
        containerColor = tokens.surfaceBase,
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = WesalDimens.TouchMin)
                .padding(WesalDimens.CardPaddingCompact),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = tokens.accentSoft,
                modifier = Modifier.size(42.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = tokens.onAccentSoft,
                        modifier = Modifier.size(21.dp),
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = tokens.inkPrimary, fontWeight = FontWeight.SemiBold)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = tokens.inkSecondary)
            }
        }
    }
}

internal fun statusPresetGradientColors(preset: StatusBackgroundPreset): List<Color> = when (preset) {
    StatusBackgroundPreset.EMERALD -> listOf(Color(0xFF065F46), Color(0xFF10B981))
    StatusBackgroundPreset.ROYAL_BLUE -> listOf(Color(0xFF1E3A8A), Color(0xFF3B82F6))
    StatusBackgroundPreset.AMETHYST -> listOf(Color(0xFF581C87), Color(0xFFA855F7))
    StatusBackgroundPreset.SUNSET -> listOf(Color(0xFF9A3412), Color(0xFFF59E0B))
    StatusBackgroundPreset.OBSIDIAN -> listOf(Color(0xFF0F172A), Color(0xFF334155))
}

internal fun shareTextStatus(context: Context, text: String) {
    val clean = text.trim()
    if (clean.isBlank()) return
    val sendIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, clean)
    }
    runCatching {
        context.startActivity(Intent.createChooser(sendIntent, "مشاركة الحالة").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
