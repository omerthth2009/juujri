/**
 * Shared media, voice, link, mutual group, and moderation dialog components used by
 * ContactProfileScreen and GroupInfoScreen.
 */
package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.media.ChatMediaManager
import com.example.data.media.MediaCompressor
import com.example.data.media.PlaybackState
import com.example.data.model.Chat
import com.example.data.model.Message
import com.example.data.model.MessageType
import com.example.ui.components.FrostedGlassSurface
import com.example.ui.components.SupabaseStorageAsyncImage
import com.example.ui.components.WesalAvatar
import com.example.ui.components.formatDurationMillis
import com.example.ui.components.formatFileSize
import com.example.ui.theme.LocalWesalColors
import com.example.ui.theme.WesalDimens
import kotlinx.coroutines.launch

@Composable
internal fun ReportAbuseDialog(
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
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    "اذكر سبب البلاغ ليتم مراجعته:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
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
internal fun ProfileQuickActionCard(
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
internal fun SharedContentSection(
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

    val photosLabel = stringResource(id = R.string.media_tab_photos)
    val videosLabel = stringResource(id = R.string.media_tab_videos)
    val filesLabel = stringResource(id = R.string.media_tab_files)
    val audioLabel = stringResource(id = R.string.media_tab_audio)
    val linksLabel = stringResource(id = R.string.media_tab_links)
    val groupsLabel = stringResource(id = R.string.media_tab_groups)

    val tabs = buildList {
        add(if (photoMsgs.isNotEmpty()) "$photosLabel (${photoMsgs.size})" else photosLabel)
        add(if (videoMsgs.isNotEmpty()) "$videosLabel (${videoMsgs.size})" else videosLabel)
        add(if (fileMsgs.isNotEmpty()) "$filesLabel (${fileMsgs.size})" else filesLabel)
        add(if (audioMsgs.isNotEmpty()) "$audioLabel (${audioMsgs.size})" else audioLabel)
        add(if (linkMsgs.isNotEmpty()) "$linksLabel (${linkMsgs.size})" else linksLabel)
        if (includeMutualGroups) {
            add(if (mutualGroups.isNotEmpty()) "$groupsLabel (${mutualGroups.size})" else groupsLabel)
        }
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
                itemsIndexed(tabs, key = { _, title -> title }) { idx, title ->
                    val sel = selectedTab == idx
                    Surface(
                        shape = RoundedCornerShape(WesalDimens.RadiusSm),
                        color = if (sel) MaterialTheme.colorScheme.primaryContainer else glass.surfaceTierInner,
                        onClick = { onSelectTab(idx) },
                        modifier = Modifier.defaultMinSize(minHeight = WesalDimens.TouchMin),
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

            val mappedTab = selectedTab.coerceIn(0, tabs.lastIndex)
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
                                            val dur = vid.durationMs ?: 0L
                                            if (dur > 0L) {
                                                Surface(
                                                    shape = RoundedCornerShape(6.dp),
                                                    color = Color.Black.copy(alpha = 0.65f),
                                                    modifier = Modifier
                                                        .align(Alignment.BottomStart)
                                                        .padding(6.dp),
                                                ) {
                                                    Text(
                                                        text = formatDurationMillis(dur),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = Color.White,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                    )
                                                }
                                            }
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
