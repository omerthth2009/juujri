package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.media.ChatMediaManager
import com.example.data.media.MediaCompressor
import com.example.data.media.PlaybackState
import com.example.data.model.Message
import com.example.data.model.MessageTranslationUiState
import com.example.data.model.VoiceTranscriptUiState
import com.example.ui.theme.LocalWesalColors
import com.example.ui.theme.WesalDimens
import com.example.ui.theme.WesalMotion
import com.example.ui.theme.WesalThemeTokens
import java.io.File

@Composable
internal fun ImageMessageBubbleContent(
    message: Message,
    textColor: Color,
) {
    val tokens = WesalThemeTokens.colors
    val thumbOrUrl = message.thumbnailUrl?.takeIf { it.isNotBlank() }
        ?: message.mediaUrl?.takeIf { it.isNotBlank() }
    val storageForImage = if (!message.thumbnailUrl.isNullOrBlank() && !message.thumbnailStoragePath.isNullOrBlank()) {
        message.thumbnailStoragePath
    } else {
        message.storagePath
    }
    val legacyBmp by produceState(
        initialValue = if (thumbOrUrl == null) MediaCompressor.getCachedBitmap(message.mediaBase64) else null,
        key1 = thumbOrUrl,
        key2 = message.mediaBase64,
    ) {
        value = if (thumbOrUrl == null && !message.mediaBase64.isNullOrBlank()) {
            MediaCompressor.decodeBase64ToBitmapAsync(message.mediaBase64)
        } else {
            null
        }
    }
    val ratio = message.resolvedAspectRatio(defaultRatio = 4f / 3f)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(ratio)
            .clip(RoundedCornerShape(WesalDimens.RadiusSm))
            .background(tokens.canvasVoid),
        contentAlignment = Alignment.Center,
    ) {
        val localImageFile = (
            message.localThumbnailPath?.takeIf { it.isNotBlank() }
                ?: message.localFilePath?.takeIf { it.isNotBlank() }
            )?.let { File(it) }?.takeIf { it.exists() }
        when {
            thumbOrUrl != null || !storageForImage.isNullOrBlank() -> {
                SupabaseStorageAsyncImage(
                    mediaUrl = thumbOrUrl,
                    storagePath = storageForImage,
                    contentDescription = "صورة مرسلة",
                    contentScale = ContentScale.Crop,
                    sizePx = 720,
                    modifier = Modifier.fillMaxSize(),
                    chatId = message.chatId,
                    messageId = message.effectiveMessageId(),
                    loading = {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(
                                color = tokens.onAccentSolid.copy(alpha = 0.78f),
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    },
                    error = {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.BrokenImage,
                                contentDescription = "تعذر تحميل الصورة",
                                tint = tokens.onAccentSolid.copy(alpha = 0.7f),
                                modifier = Modifier.size(32.dp),
                            )
                        }
                    },
                )
            }
            localImageFile != null -> {
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current)
                        .data(localImageFile)
                        .size(720)
                        .crossfade(true)
                        .build(),
                    contentDescription = "صورة قيد الرفع",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            legacyBmp != null -> {
                val readyLegacyBmp = legacyBmp
                if (readyLegacyBmp != null) {
                    Image(
                        bitmap = readyLegacyBmp.asImageBitmap(),
                        contentDescription = "صورة مرسلة",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            else -> {
                Icon(
                    imageVector = Icons.Rounded.BrokenImage,
                    contentDescription = "صورة غير متاحة",
                    tint = tokens.onAccentSolid.copy(alpha = 0.6f),
                    modifier = Modifier.size(32.dp),
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, tokens.mediaScrim.copy(alpha = 0.68f))
                    )
                )
        )
        if ((message.fileSizeBytes ?: 0L) > 0L) {
            Surface(
                color = tokens.mediaScrim,
                shape = RoundedCornerShape(WesalDimens.RadiusXs),
                border = BorderStroke(WesalDimens.HairlineWidth, tokens.onAccentSolid.copy(alpha = 0.18f)),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(8.dp),
            ) {
                Text(
                    text = ChatMediaManager.formatReadableSize(message.fileSizeBytes ?: 0L),
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.onAccentSolid,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
        }
    }
    if (message.text.isNotBlank()) {
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = message.text,
            style = MaterialTheme.typography.bodyLarge,
            color = textColor,
            modifier = Modifier.padding(horizontal = 9.dp),
        )
    }
}

@Composable
internal fun AudioMessageBubbleContent(
    message: Message,
    currentUserId: String,
    isMine: Boolean,
    isChannelChat: Boolean,
    isImportant: Boolean,
    audioMinWidth: Dp,
    audioMaxWidth: Dp,
    textColor: Color,
    subTextColor: Color,
    playbackState: PlaybackState,
    voiceTranscriptState: VoiceTranscriptUiState?,
    aiOptInEnabled: Boolean,
    senderPhotoBase64: String? = null,
    onToggleAudio: () -> Unit,
    onSeekAudio: (Float) -> Unit,
    onScrubAudioStart: () -> Unit = {},
    onScrubAudioEnd: (Float) -> Unit = {},
    onCycleAudioSpeed: () -> Unit,
    onDownloadAudio: () -> Unit,
    onTranscribeAudio: (() -> Unit)?,
) {
    val tokens = WesalThemeTokens.colors
    val glass = LocalWesalColors.current
    val isActiveAudio = playbackState.playingMessageId == message.effectiveMessageId() ||
        playbackState.playingMessageId == message.id
    val isPlayingThis = isActiveAudio && playbackState.isPlaying
    val isLoadingThis = isActiveAudio && playbackState.isLoading
    val playbackError = if (isActiveAudio) playbackState.errorMessage else null
    var localScrubFraction by remember(message.id) { mutableFloatStateOf(0f) }
    var isScrubbingLocal by remember(message.id) { mutableStateOf(false) }
    var wasActiveAudio by remember(message.id) { mutableStateOf(false) }
    LaunchedEffect(isActiveAudio, playbackState.progress, isScrubbingLocal) {
        if (isActiveAudio) {
            wasActiveAudio = true
            if (!isScrubbingLocal) {
                localScrubFraction = playbackState.progress.coerceIn(0f, 1f)
            }
        } else if (wasActiveAudio) {
            wasActiveAudio = false
            if (!isScrubbingLocal) {
                localScrubFraction = 0f
            }
        }
    }
    val displayProgress = when {
        isScrubbingLocal -> localScrubFraction
        isActiveAudio -> playbackState.progress.coerceIn(0f, 1f)
        else -> localScrubFraction
    }
    var showTranscript by remember(message.id) { mutableStateOf(false) }
    val inlineTranscript = message.text.takeIf { it.isNotBlank() }
        ?: voiceTranscriptState?.transcript?.takeIf { it.isNotBlank() }
    val canTranscribe = aiOptInEnabled && onTranscribeAudio != null &&
        (!message.mediaUrl.isNullOrBlank() || !message.mediaBase64.isNullOrBlank())

    val activeWaveColor = if (isMine) tokens.onAccentSolid else glass.readCheckSky
    val inactiveWaveColor = if (isMine) {
        tokens.onAccentSolid.copy(alpha = 0.34f)
    } else {
        tokens.inkSecondary.copy(alpha = 0.30f)
    }
    val thumbColor = if (isMine) {
        if (isActiveAudio || localScrubFraction > 0.005f || isScrubbingLocal) tokens.onAccentSolid else glass.readCheckSky
    } else {
        glass.readCheckSky
    }
    val thumbRimColor = if (isMine) glass.sentBubbleEnd.copy(alpha = 0.72f) else glass.receivedBubble.copy(alpha = 0.90f)
    val playIconTint = if (isMine) tokens.onAccentSolid else tokens.inkSecondary

    Column(
        modifier = Modifier.widthIn(min = audioMinWidth, max = audioMaxWidth),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            // WhatsApp-style clean Play / Pause button with preserved 48dp accessible hit box
            val playBtnScale by animateFloatAsState(
                targetValue = if (isPlayingThis) 1.08f else 1f,
                animationSpec = WesalMotion.tactileSpring(),
                label = "audioPlayCircleScale",
            )
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onToggleAudio)
                    .testTag("audio_play_button_${message.id}"),
                contentAlignment = Alignment.Center,
            ) {
                if (isLoadingThis) {
                    CircularProgressIndicator(
                        color = playIconTint,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp),
                    )
                } else {
                    Icon(
                        imageVector = if (isPlayingThis) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (isPlayingThis) "إيقاف مؤقت" else "تشغيل الرسالة الصوتية",
                        tint = playIconTint,
                        modifier = Modifier
                            .size(28.dp)
                            .graphicsLayer {
                                scaleX = playBtnScale
                                scaleY = playBtnScale
                            },
                    )
                }
            }

            // Middle column: WhatsApp interactive waveform with moving thumb + crisp footer
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                WaveformBars(
                    amplitudes = message.waveform ?: emptyList(),
                    progress = displayProgress,
                    activeColor = activeWaveColor,
                    inactiveColor = inactiveWaveColor,
                    isPlaying = isPlayingThis,
                    height = 22.dp,
                    maxBarHeightDp = 17f,
                    showThumb = true,
                    thumbColor = thumbColor,
                    thumbRimColor = thumbRimColor,
                    onSeek = { frac ->
                        localScrubFraction = frac
                        onSeekAudio(frac)
                    },
                    onScrubStart = {
                        isScrubbingLocal = true
                        onScrubAudioStart()
                    },
                    onScrubEnd = { frac ->
                        localScrubFraction = frac
                        isScrubbingLocal = false
                        onScrubAudioEnd(frac)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("audio_waveform_${message.id}"),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.weight(1f, fill = false),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        val totalMs = maxOf(message.durationMs ?: 0L, if (isActiveAudio) playbackState.durationMs else 0L)
                        val posLabel = when {
                            isScrubbingLocal && totalMs > 0L ->
                                formatDurationMillis((totalMs * localScrubFraction).toLong())
                            isActiveAudio && (playbackState.positionMs > 0L || playbackState.progress > 0.01f) ->
                                formatDurationMillis(
                                    if (playbackState.positionMs > 0L) playbackState.positionMs
                                    else (totalMs * playbackState.progress).toLong()
                                )
                            !isActiveAudio && localScrubFraction > 0.01f && totalMs > 0L ->
                                formatDurationMillis((totalMs * localScrubFraction).toLong())
                            else -> formatDurationMillis(totalMs)
                        }
                        Text(
                            text = posLabel,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.5.sp,
                                lineHeight = 12.sp,
                                fontFeatureSettings = "tnum",
                            ),
                            color = subTextColor,
                            maxLines = 1,
                            softWrap = false,
                        )
                        Box(
                            modifier = Modifier
                                .size(18.dp)
                                .clip(CircleShape)
                                .clickable(onClick = onDownloadAudio)
                                .testTag("audio_download_button_${message.id}"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Download,
                                contentDescription = "تنزيل الرسالة الصوتية",
                                tint = subTextColor.copy(alpha = 0.85f),
                                modifier = Modifier.size(13.dp),
                            )
                        }
                        if (inlineTranscript != null && voiceTranscriptState == null) {
                            Box(
                                modifier = Modifier
                                    .height(17.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(if (isMine) tokens.onAccentSolid.copy(alpha = 0.16f) else tokens.accentSoft)
                                    .clickable { showTranscript = !showTranscript }
                                    .padding(horizontal = 4.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = if (showTranscript) "إخفاء" else "النص",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                                    color = if (isMine) tokens.onAccentSolid else tokens.accentInk,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        } else if (inlineTranscript == null && canTranscribe) {
                            Box(
                                modifier = Modifier
                                    .size(18.dp)
                                    .clip(CircleShape)
                                    .background(if (isMine) tokens.onAccentSolid.copy(alpha = 0.18f) else tokens.accentSoft)
                                    .clickable(
                                        enabled = voiceTranscriptState?.isLoading != true,
                                        onClick = onTranscribeAudio,
                                    )
                                    .testTag("audio_transcribe_button_${message.id}"),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (voiceTranscriptState?.isLoading == true) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(11.dp),
                                        strokeWidth = 1.6.dp,
                                        color = if (isMine) tokens.onAccentSolid else tokens.accentInk,
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.RecordVoiceOver,
                                        contentDescription = "تفريغ النص ذكياً",
                                        tint = if (isMine) tokens.onAccentSolid else tokens.accentInk,
                                        modifier = Modifier.size(12.dp),
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                        modifier = Modifier.padding(start = 4.dp),
                    ) {
                        if (isImportant) {
                            Icon(
                                imageVector = Icons.Rounded.Star,
                                contentDescription = "رسالة مهمة",
                                tint = tokens.statusWarning,
                                modifier = Modifier.size(11.dp),
                            )
                        }
                        Text(
                            text = formatTimeShort(message.createdAt).ifBlank {
                                if (message.pendingSync) "الآن" else ""
                            },
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = subTextColor,
                            maxLines = 1,
                            softWrap = false,
                        )
                        if (isMine && !message.deleted && !isChannelChat) {
                            val readByOther = message.readBy.any { it != currentUserId }
                            val deliveredToOther = message.deliveredTo.any { it != currentUserId }
                            val deliveryStage = when {
                                !message.sendFailedError.isNullOrBlank() || message.deliveryStatus == "FAILED" -> -1
                                message.pendingSync || message.deliveryStatus == "SENDING" || message.deliveryStatus == "PENDING" -> 0
                                readByOther -> 2
                                deliveredToOther -> 1
                                else -> 3
                            }
                            AnimatedContent(
                                targetState = deliveryStage,
                                transitionSpec = { WesalMotion.fabSwapTransition },
                                label = "audioDeliveryStage",
                            ) { stage ->
                                Icon(
                                    imageVector = when (stage) {
                                        -1 -> Icons.Rounded.ErrorOutline
                                        0 -> Icons.Rounded.Schedule
                                        1, 2 -> Icons.Rounded.DoneAll
                                        else -> Icons.Rounded.Done
                                    },
                                    contentDescription = when (stage) {
                                        -1 -> "تعذر الإرسال"
                                        0 -> "قيد الإرسال"
                                        2 -> "تمت القراءة"
                                        1 -> "تم التسليم"
                                        else -> "تم الإرسال"
                                    },
                                    tint = when (stage) {
                                        -1 -> tokens.statusError
                                        2 -> glass.readCheckSky
                                        else -> subTextColor
                                    },
                                    modifier = Modifier.size(13.dp),
                                )
                            }
                        }
                    }
                }
            }

            // WhatsApp outer badge: Sender Avatar + Mic icon when idle -> Speed Pill (1x/1.5x/2x) when active
            AnimatedContent(
                targetState = isActiveAudio,
                transitionSpec = { WesalMotion.fabSwapTransition },
                label = "audioAvatarOrSpeedSlot",
            ) { active ->
                if (active) {
                    Box(
                        modifier = Modifier
                            .widthIn(min = 38.dp)
                            .height(26.dp)
                            .clip(CircleShape)
                            .background(
                                if (isMine) tokens.onAccentSolid.copy(alpha = 0.22f)
                                else tokens.inkSecondary.copy(alpha = 0.16f)
                            )
                            .clickable(onClick = onCycleAudioSpeed)
                            .padding(horizontal = 8.dp)
                            .testTag("audio_speed_button_${message.id}"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = playbackState.speedLabel(),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 11.sp,
                                fontFeatureSettings = "tnum",
                            ),
                            color = if (isMine) tokens.onAccentSolid else tokens.inkPrimary,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                } else {
                    WhatsAppAudioAvatarBadge(
                        senderName = message.senderName,
                        photoBase64 = senderPhotoBase64,
                        isMine = isMine,
                        micBadgeTint = glass.readCheckSky,
                        cutoutBorderColor = if (isMine) glass.sentBubbleEnd else glass.receivedBubble,
                    )
                }
            }
        }

        if (!playbackError.isNullOrBlank()) {
            Surface(
                onClick = onToggleAudio,
                shape = RoundedCornerShape(WesalDimens.RadiusXs),
                color = if (isMine) {
                    tokens.statusError.copy(alpha = 0.24f)
                } else {
                    tokens.statusError.copy(alpha = 0.14f)
                },
                modifier = Modifier.testTag("audio_retry_button_${message.id}"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "إعادة تحميل البصمة الصوتية",
                        tint = if (isMine) tokens.onAccentSolid else tokens.statusError,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = "$playbackError • إعادة المحاولة",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isMine) tokens.onAccentSolid else tokens.statusError,
                    )
                }
            }
        }

        if ((showTranscript || voiceTranscriptState?.transcript?.isNotBlank() == true) && inlineTranscript != null) {
            Text(
                text = inlineTranscript,
                style = MaterialTheme.typography.bodySmall,
                color = textColor,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(WesalDimens.RadiusXs))
                    .background(if (isMine) tokens.onAccentSolid.copy(alpha = 0.12f) else tokens.surfaceInput)
                    .padding(horizontal = 8.dp, vertical = 5.dp),
            )
        } else if (voiceTranscriptState?.error != null && canTranscribe) {
            Surface(
                onClick = onTranscribeAudio,
                shape = RoundedCornerShape(WesalDimens.RadiusXs),
                color = tokens.statusError.copy(alpha = 0.14f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "تعذر التفريغ • إعادة المحاولة",
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.statusError,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                )
            }
        }
    }
}

@Composable
private fun WhatsAppAudioAvatarBadge(
    senderName: String,
    photoBase64: String?,
    isMine: Boolean,
    micBadgeTint: Color,
    cutoutBorderColor: Color,
) {
    val tokens = WesalThemeTokens.colors
    val avatarBmp by produceState(
        initialValue = MediaCompressor.getCachedBitmap(photoBase64, 128),
        key1 = photoBase64,
    ) {
        value = if (!photoBase64.isNullOrBlank()) {
            MediaCompressor.decodeBase64ToBitmapAsync(photoBase64, 128)
        } else {
            null
        }
    }
    Box(
        modifier = Modifier.size(38.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(
                    if (isMine) tokens.onAccentSolid.copy(alpha = 0.22f)
                    else tokens.accentSoft
                )
                .border(
                    width = WesalDimens.HairlineWidth,
                    color = if (isMine) tokens.onAccentSolid.copy(alpha = 0.28f) else tokens.borderHairline,
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            val bmp = avatarBmp
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = senderName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Text(
                    text = senderName.trim().firstOrNull()?.uppercase() ?: "و",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (isMine) tokens.onAccentSolid else tokens.accentInk,
                )
            }
        }
        Box(
            modifier = Modifier
                .size(16.dp)
                .align(Alignment.BottomStart)
                .clip(CircleShape)
                .background(cutoutBorderColor)
                .padding(1.5.dp)
                .clip(CircleShape)
                .background(micBadgeTint),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Mic,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(9.5.dp),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MessageTranslationSubCard(
    messageId: String,
    translationState: MessageTranslationUiState,
    onChangeTranslationLang: (String) -> Unit,
    onCopyTranslation: (String) -> Unit,
    onDismissTranslation: () -> Unit,
) {
    val tokens = WesalThemeTokens.colors
    val langs = listOf("العربية", "الإنجليزية", "الفرنسية", "الإسبانية", "التركية")
    WesalPanel(
        shape = RoundedCornerShape(WesalDimens.RadiusLg),
        containerColor = tokens.surfaceGrouped,
        elevation = WesalDimens.ElevationMedium,
        modifier = Modifier
            .widthIn(min = 180.dp, max = 312.dp)
            .padding(top = 5.dp)
            .testTag("translated_bubble_$messageId"),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Translate,
                        contentDescription = null,
                        tint = tokens.accentInk,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = "مترجمة إلى ${translationState.targetLang}",
                        style = MaterialTheme.typography.labelMedium,
                        color = tokens.accentInk,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (translationState.translatedText.isNotBlank()) {
                        IconButton(
                            onClick = { onCopyTranslation(translationState.translatedText) },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("copy_translation_$messageId"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentCopy,
                                contentDescription = "نسخ الترجمة",
                                tint = tokens.accentInk,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    IconButton(
                        onClick = onDismissTranslation,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("dismiss_translation_$messageId"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "إخفاء الترجمة",
                            tint = tokens.inkSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                langs.forEach { lang ->
                    val selected = translationState.targetLang == lang
                    WesalFilterPill(
                        label = lang,
                        selected = selected,
                        onClick = { onChangeTranslationLang(lang) },
                        modifier = Modifier.testTag("translate_lang_chip_$lang"),
                    )
                }
            }

            when {
                translationState.isLoading -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(vertical = 4.dp),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = tokens.accentInk,
                        )
                        Text(
                            text = "جارٍ الترجمة…",
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.inkSecondary,
                        )
                    }
                }
                !translationState.error.isNullOrBlank() -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = translationState.error,
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.statusError,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { onChangeTranslationLang(translationState.targetLang) }) {
                            Text("إعادة", color = tokens.accentInk)
                        }
                    }
                }
                translationState.translatedText.isNotBlank() -> {
                    Text(
                        text = translationState.translatedText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = tokens.inkPrimary,
                    )
                }
            }
        }
    }
}
