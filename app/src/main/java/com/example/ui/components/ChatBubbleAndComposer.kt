package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Forward
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.media.MediaUploadProgress
import com.example.data.media.PlaybackState
import com.example.data.model.Message
import com.example.data.model.MessageTranslationUiState
import com.example.data.model.MessageType
import com.example.data.model.VoiceTranscriptUiState
import com.example.ui.theme.LocalWesalColors
import com.example.ui.theme.WesalDimens
import com.example.ui.theme.WesalMotion
import com.example.ui.theme.WesalThemeTokens
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun GlassDateSeparator(label: String, modifier: Modifier = Modifier) {
    val tokens = WesalThemeTokens.colors
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = CircleShape,
            color = tokens.surfaceGrouped,
            border = BorderStroke(WesalDimens.HairlineWidth, tokens.borderHairline),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = tokens.inkSecondary,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
            )
        }
    }
}

@Composable
fun UnreadMessagesDivider(count: Int, modifier: Modifier = Modifier) {
    val tokens = WesalThemeTokens.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        HorizontalDivider(
            modifier = Modifier.weight(1f),
            thickness = WesalDimens.DividerThickness,
            color = tokens.accentInk.copy(alpha = 0.40f),
        )
        Text(
            text = if (count == 1) "رسالة واحدة غير مقروءة" else "$count رسائل غير مقروءة",
            style = MaterialTheme.typography.labelSmall,
            color = tokens.accentInk,
            fontWeight = FontWeight.SemiBold,
        )
        HorizontalDivider(
            modifier = Modifier.weight(1f),
            thickness = WesalDimens.DividerThickness,
            color = tokens.accentInk.copy(alpha = 0.40f),
        )
    }
}

@Composable
fun PinnedMessageGlassBar(
    preview: String,
    onClick: () -> Unit,
    onUnpin: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = WesalThemeTokens.colors
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(tokens.surfaceBase)
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .width(2.5.dp)
                    .height(28.dp)
                    .background(tokens.accentInk, RoundedCornerShape(2.dp))
            )
            Spacer(modifier = Modifier.width(10.dp))
            Icon(
                imageVector = Icons.Rounded.PushPin,
                contentDescription = null,
                tint = tokens.accentInk,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "رسالة مثبتة",
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.accentInk,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = preview,
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.inkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(
                onClick = onUnpin,
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "إلغاء التثبيت",
                    tint = tokens.inkSecondary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        WesalListDivider(startIndent = 0.dp, endIndent = 0.dp)
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun GlassMessageBubble(
    message: Message,
    isMine: Boolean,
    isGroupChat: Boolean,
    currentUserId: String,
    selectionMode: Boolean,
    isSelected: Boolean,
    isHighlighted: Boolean,
    playbackState: PlaybackState,
    onToggleAudio: () -> Unit,
    onOpenImage: (String) -> Unit = {},
    onOpenImageMessage: (Message) -> Unit = { msg -> msg.mediaBase64?.let(onOpenImage) },
    onOpenFile: () -> Unit,
    onReplySwipe: () -> Unit,
    onReplyPreviewClick: () -> Unit,
    onReactionClick: (String) -> Unit,
    onLongClick: () -> Unit,
    onSelectToggle: () -> Unit,
    modifier: Modifier = Modifier,
    isChannelChat: Boolean = false,
    isAdminUser: Boolean = false,
    onOpenVideo: (Message) -> Unit = {},
    onVotePoll: (Message, Int) -> Unit = { _, _ -> },
    onClosePoll: (Message) -> Unit = {},
    onChannelPostSeen: (Message) -> Unit = {},
    replyCount: Int = 0,
    onOpenThread: () -> Unit = {},
    onViewEditHistory: () -> Unit = {},
    onSeekAudio: (Float) -> Unit = {},
    onScrubAudioStart: () -> Unit = {},
    onScrubAudioEnd: (Float) -> Unit = {},
    onCycleAudioSpeed: () -> Unit = {},
    onDownloadAudio: () -> Unit = {},
    onRevealEphemeral: (Message) -> Unit = {},
    onOpenLocation: (Double, Double, String) -> Unit = { _, _, _ -> },
    translationState: MessageTranslationUiState? = null,
    onChangeTranslationLang: (String) -> Unit = {},
    onCopyTranslation: (String) -> Unit = {},
    onDismissTranslation: () -> Unit = {},
    voiceTranscriptState: VoiceTranscriptUiState? = null,
    aiOptInEnabled: Boolean = false,
    onTranscribeAudio: (() -> Unit)? = null,
    isFirstInCluster: Boolean = true,
    isLastInCluster: Boolean = true,
    uploadProgress: MediaUploadProgress? = null,
    onRetryUpload: (() -> Unit)? = null,
    onCancelUpload: (() -> Unit)? = null,
    senderPhotoBase64: String? = null,
) {
    if (message.resolvedType() == MessageType.SYSTEM) {
        GlassDateSeparator(label = message.text, modifier = modifier)
        return
    }
    if (isChannelChat) {
        LaunchedEffect(message.id) {
            onChannelPostSeen(message)
        }
    }
    val glass = LocalWesalColors.current
    val tokens = WesalThemeTokens.colors
    val haptic = LocalHapticFeedback.current
    var dragOffset by remember(message.id) { mutableFloatStateOf(0f) }
    val animatedOffset by animateFloatAsState(
        targetValue = dragOffset,
        animationSpec = WesalMotion.snappySpring(),
        label = "swipeOffset",
    )
    var triggeredSwipeHaptic by remember(message.id) { mutableStateOf(false) }

    val primaryCorner = glass.bubbleStyle.primaryCornerDp.dp
    val tailCorner = glass.bubbleStyle.tailCornerDp.dp
    val clusterPinchCorner = (glass.bubbleStyle.tailCornerDp + 2f).coerceAtMost(glass.bubbleStyle.primaryCornerDp).dp
    val shape = RoundedCornerShape(
        topStart = when {
            isMine -> primaryCorner
            isFirstInCluster -> tailCorner
            else -> clusterPinchCorner
        },
        topEnd = when {
            !isMine -> primaryCorner
            isFirstInCluster -> tailCorner
            else -> clusterPinchCorner
        },
        bottomStart = if (!isMine && !isLastInCluster) clusterPinchCorner else primaryCorner,
        bottomEnd = if (isMine && !isLastInCluster) clusterPinchCorner else primaryCorner,
    )
    val alignment = if (isMine) Alignment.CenterEnd else Alignment.CenterStart
    val isImportant = message.important && !message.deleted
    val goldAccent = tokens.statusWarning

    val bubbleInteraction = remember(message.id) { MutableInteractionSource() }
    val sentTopSheen = tokens.onAccentSolid.copy(alpha = if (tokens.isDark) 0.08f else 0.14f)
    val recvTopSheen = tokens.rimHighlight

    val sentBgBrush = remember(glass.sentBubbleStart, glass.sentBubbleEnd) {
        Brush.linearGradient(colors = listOf(glass.sentBubbleStart, glass.sentBubbleEnd))
    }

    val bubbleModifier = if (isMine) {
        Modifier
            .wesalPressScale(interactionSource = bubbleInteraction, pressedScale = 0.984f)
            .shadow(
                elevation = if (isImportant || isHighlighted) 4.dp else 2.dp,
                shape = shape,
                clip = false,
                ambientColor = tokens.shadowAmbient,
                spotColor = tokens.shadowAmbient,
            )
            .clip(shape)
            .background(sentBgBrush)
            .drawWithCache {
                val sheen = Brush.verticalGradient(
                    colors = listOf(sentTopSheen, Color.Transparent),
                    endY = (size.height * 0.40f).coerceAtLeast(1f),
                )
                onDrawBehind { drawRect(sheen) }
            }
            .then(
                when {
                    isImportant -> Modifier.border(1.3.dp, goldAccent, shape)
                    isHighlighted -> Modifier.border(1.3.dp, tokens.onAccentSolid.copy(alpha = 0.72f), shape)
                    else -> Modifier.border(WesalDimens.HairlineWidth, tokens.onAccentSolid.copy(alpha = 0.14f), shape)
                }
            )
    } else {
        Modifier
            .wesalPressScale(interactionSource = bubbleInteraction, pressedScale = 0.984f)
            .shadow(
                elevation = if (isImportant || isHighlighted) 3.dp else 1.5.dp,
                shape = shape,
                clip = false,
                ambientColor = tokens.shadowAmbient,
                spotColor = tokens.shadowAmbient,
            )
            .clip(shape)
            .background(glass.receivedBubble)
            .drawWithCache {
                val sheen = Brush.verticalGradient(
                    colors = listOf(recvTopSheen, Color.Transparent),
                    endY = (size.height * 0.36f).coerceAtLeast(1f),
                )
                onDrawBehind { drawRect(sheen) }
            }
            .border(
                width = if (isImportant || isHighlighted) 1.3.dp else WesalDimens.HairlineWidth,
                color = when {
                    isImportant -> goldAccent
                    isHighlighted -> tokens.accentInk
                    else -> glass.receivedBubbleBorder
                },
                shape = shape,
            )
    }

    val textColor = if (isMine) glass.sentBubbleText else tokens.inkPrimary
    val subTextColor = if (isMine) glass.sentBubbleSubtext else tokens.inkSecondary

    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (isSelected) Modifier.background(
                    tokens.accentSoft.copy(alpha = 0.45f),
                    RoundedCornerShape(WesalDimens.RadiusSm),
                ) else Modifier
            )
            .padding(
                start = 4.dp,
                end = 4.dp,
                top = if (isFirstInCluster) 2.5.dp else 1.dp,
                bottom = if (isLastInCluster) 2.5.dp else 1.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selectionMode) {
            IconButton(
                onClick = onSelectToggle,
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    imageVector = if (isSelected) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
                    contentDescription = "تحديد",
                    tint = if (isSelected) tokens.accentInk else tokens.inkSecondary,
                    modifier = Modifier.size(22.dp),
                )
            }
        }

        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .draggable(
                    orientation = Orientation.Horizontal,
                    enabled = !message.deleted && !selectionMode,
                    state = rememberDraggableState { delta ->
                        val next = (dragOffset + delta).coerceIn(-96f, 96f)
                        dragOffset = next
                        if (abs(next) >= 60f && !triggeredSwipeHaptic) {
                            triggeredSwipeHaptic = true
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                    },
                    onDragStopped = {
                        if (abs(dragOffset) >= 60f) {
                            onReplySwipe()
                        }
                        dragOffset = 0f
                        triggeredSwipeHaptic = false
                    },
                ),
            contentAlignment = alignment,
        ) {
            val bubbleMaxWidth = (maxWidth * if (maxWidth >= 520.dp) 0.58f else 0.74f)
                .coerceIn(180.dp, 340.dp)
            val audioMinWidth = minOf(200.dp, bubbleMaxWidth)
            val audioMaxWidth = minOf(266.dp, bubbleMaxWidth)
            if (abs(animatedOffset) > 10f) {
                val replyProgress = (abs(animatedOffset) / 60f).coerceIn(0f, 1f)
                Box(
                    modifier = Modifier
                        .align(if (isMine) Alignment.CenterStart else Alignment.CenterEnd)
                        .padding(horizontal = 12.dp)
                        .size(36.dp)
                        .graphicsLayer {
                            scaleX = 0.7f + replyProgress * 0.35f
                            scaleY = 0.7f + replyProgress * 0.35f
                            alpha = replyProgress
                        }
                        .clip(CircleShape)
                        .background(tokens.surfaceElevated)
                        .border(WesalDimens.HairlineWidth, tokens.borderHairline, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Reply,
                        contentDescription = null,
                        tint = tokens.accentInk,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            Column(
                horizontalAlignment = if (isMine) Alignment.End else Alignment.Start,
                modifier = Modifier.offset { IntOffset(animatedOffset.roundToInt(), 0) },
            ) {
                val resolvedMsgType = message.resolvedType()
                val isEphemeralMedia = message.ephemeral &&
                    resolvedMsgType in listOf(MessageType.IMAGE, MessageType.VIDEO, MessageType.AUDIO)
                val isEphemeralConsumedByMe = isEphemeralMedia && !isMine && (currentUserId in message.revealedBy)

                val isMediaFrame = (resolvedMsgType == MessageType.IMAGE || resolvedMsgType == MessageType.VIDEO) &&
                    !message.deleted &&
                    !(isEphemeralMedia && !isMine)
                val innerTextPad = if (isMediaFrame) Modifier.padding(horizontal = 9.dp) else Modifier

                val isAudioFrame = resolvedMsgType == MessageType.AUDIO && !message.deleted && !(isEphemeralMedia && !isMine)
                val minBubbleWidth = when {
                    isAudioFrame -> audioMinWidth
                    resolvedMsgType in listOf(MessageType.POLL, MessageType.LOCATION) -> 180.dp
                    resolvedMsgType == MessageType.FILE -> 156.dp
                    isMediaFrame -> 160.dp
                    else -> 64.dp
                }
                val effectiveMaxWidth = if (isAudioFrame) audioMaxWidth else bubbleMaxWidth
                Box(
                    modifier = bubbleModifier
                        .widthIn(min = minBubbleWidth, max = effectiveMaxWidth)
                        .testTag("message_bubble_surface_${message.id}")
                        .combinedClickable(
                            interactionSource = bubbleInteraction,
                            indication = LocalIndication.current,
                            onClick = {
                                if (selectionMode) {
                                    onSelectToggle()
                                } else if (!message.deleted) {
                                    if (isEphemeralConsumedByMe) return@combinedClickable
                                    if (isEphemeralMedia && !isMine) onRevealEphemeral(message)
                                    when (resolvedMsgType) {
                                        MessageType.IMAGE -> if (message.hasRenderableMedia()) onOpenImageMessage(message)
                                        MessageType.VIDEO -> onOpenVideo(message)
                                        MessageType.FILE -> onOpenFile()
                                        MessageType.AUDIO -> onToggleAudio()
                                        MessageType.LOCATION -> {
                                            val lat = message.locationLat
                                            val lng = message.locationLng
                                            if (lat != null && lng != null) {
                                                onOpenLocation(lat, lng, message.locationLabel ?: message.text)
                                            }
                                        }
                                        else -> {}
                                    }
                                }
                            },
                            onLongClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onLongClick()
                            },
                            onDoubleClick = {
                                if (!selectionMode && !message.deleted && !isEphemeralConsumedByMe) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onReactionClick("❤️")
                                }
                            },
                        ),
                ) {
                    Column(
                        modifier = Modifier.padding(
                            horizontal = when {
                                isMediaFrame -> 4.dp
                                isAudioFrame -> 6.dp
                                else -> 10.dp
                            },
                            vertical = when {
                                isMediaFrame -> 4.dp
                                isAudioFrame -> 4.dp
                                else -> 6.dp
                            },
                        ),
                    ) {
                        if (!message.forwardedFrom.isNullOrBlank() && !message.deleted) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = innerTextPad.padding(bottom = 4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Forward,
                                    contentDescription = null,
                                    tint = subTextColor,
                                    modifier = Modifier.size(15.dp),
                                )
                                Text(
                                    text = "محوّلة من ${message.forwardedFrom}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = subTextColor,
                                    fontStyle = FontStyle.Italic,
                                )
                            }
                        }

                        if (!isMine && isGroupChat && isFirstInCluster) {
                            Text(
                                text = message.senderName,
                                style = MaterialTheme.typography.labelMedium,
                                color = tokens.accentInk,
                                fontWeight = FontWeight.Bold,
                                modifier = innerTextPad,
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                        }

                        if (!message.replyPreview.isNullOrBlank() && !message.deleted) {
                            Row(
                                modifier = innerTextPad
                                    .widthIn(min = 120.dp, max = 264.dp)
                                    .padding(bottom = 6.dp)
                                    .clip(RoundedCornerShape(WesalDimens.RadiusXs))
                                    .background(if (isMine) tokens.onAccentSolid.copy(alpha = 0.14f) else tokens.surfaceInput)
                                    .clickable(onClick = onReplyPreviewClick)
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(2.5.dp)
                                        .height(24.dp)
                                        .background(
                                            if (isMine) tokens.onAccentSolid else tokens.accentInk,
                                            RoundedCornerShape(2.dp),
                                        )
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = message.replyPreview,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (isMine) tokens.onAccentSolid.copy(alpha = 0.92f) else tokens.inkSecondary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        if (message.deleted) {
                            Text(
                                text = "🚫 تم حذف هذه الرسالة",
                                style = MaterialTheme.typography.bodyMedium,
                                fontStyle = FontStyle.Italic,
                                color = subTextColor,
                            )
                        } else if (isEphemeralMedia && !isMine) {
                            EphemeralMediaPlaceholderCard(
                                consumed = isEphemeralConsumedByMe,
                                resolvedMsgType = resolvedMsgType,
                                textColor = textColor,
                                subTextColor = subTextColor,
                            )
                        } else {
                            if (isEphemeralMedia && isMine) {
                                Surface(
                                    color = tokens.onAccentSolid.copy(alpha = 0.20f),
                                    shape = RoundedCornerShape(WesalDimens.RadiusXs),
                                    modifier = innerTextPad.padding(bottom = 6.dp),
                                ) {
                                    Text(
                                        text = "وسائط مؤقتة (عرض لمرة واحدة)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = tokens.onAccentSolid,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    )
                                }
                            }
                            when (resolvedMsgType) {
                                MessageType.IMAGE -> ImageMessageBubbleContent(message = message, textColor = textColor)
                                MessageType.AUDIO -> AudioMessageBubbleContent(
                                    message = message,
                                    currentUserId = currentUserId,
                                    isMine = isMine,
                                    isChannelChat = isChannelChat,
                                    isImportant = isImportant,
                                    audioMinWidth = audioMinWidth,
                                    audioMaxWidth = audioMaxWidth,
                                    textColor = textColor,
                                    subTextColor = subTextColor,
                                    playbackState = playbackState,
                                    voiceTranscriptState = voiceTranscriptState,
                                    aiOptInEnabled = aiOptInEnabled,
                                    senderPhotoBase64 = senderPhotoBase64,
                                    onToggleAudio = onToggleAudio,
                                    onSeekAudio = onSeekAudio,
                                    onScrubAudioStart = onScrubAudioStart,
                                    onScrubAudioEnd = onScrubAudioEnd,
                                    onCycleAudioSpeed = onCycleAudioSpeed,
                                    onDownloadAudio = onDownloadAudio,
                                    onTranscribeAudio = onTranscribeAudio,
                                )
                                MessageType.FILE -> FileMessageBubbleContent(
                                    message = message,
                                    isMine = isMine,
                                    textColor = textColor,
                                    subTextColor = subTextColor,
                                )
                                MessageType.VIDEO -> VideoMessageContent(
                                    message = message,
                                    isMine = isMine,
                                    onPlayClick = { onOpenVideo(message) },
                                )
                                MessageType.POLL -> PollMessageContent(
                                    message = message,
                                    currentUserId = currentUserId,
                                    isMine = isMine,
                                    canClosePoll = isMine || isAdminUser,
                                    onVote = { optionIdx -> onVotePoll(message, optionIdx) },
                                    onClosePoll = { onClosePoll(message) },
                                )
                                MessageType.LOCATION -> LocationMessageBubbleContent(
                                    message = message,
                                    isMine = isMine,
                                    textColor = textColor,
                                    subTextColor = subTextColor,
                                )
                                else -> Text(
                                    text = message.text,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = textColor,
                                )
                            }
                        }

                        if (!isAudioFrame) {
                            Spacer(modifier = Modifier.height(3.dp))
                            BubbleMetadataFooterRow(
                                message = message,
                                currentUserId = currentUserId,
                                isMine = isMine,
                                isImportant = isImportant,
                                isChannelChat = isChannelChat,
                                isMediaFrame = isMediaFrame,
                                innerTextPad = innerTextPad,
                                subTextColor = subTextColor,
                                onViewEditHistory = onViewEditHistory,
                                modifier = Modifier.align(Alignment.End),
                            )
                        }

                        val showInlineSendState = isMine && !message.deleted && (
                            uploadProgress != null ||
                                !message.sendFailedError.isNullOrBlank() ||
                                message.deliveryStatus == "FAILED" ||
                                message.deliveryStatus == "QUEUED"
                            )
                        if (showInlineSendState) {
                            Spacer(modifier = Modifier.height(4.dp))
                            BubbleSendFailureOrProgressBar(
                                message = message,
                                uploadProgress = uploadProgress,
                                innerTextPad = innerTextPad,
                                onRetryUpload = onRetryUpload,
                                onCancelUpload = onCancelUpload,
                            )
                        }

                        if (replyCount > 0 && !message.deleted) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(WesalDimens.RadiusXs))
                                    .background(if (isMine) tokens.onAccentSolid.copy(alpha = 0.16f) else tokens.accentSoft)
                                    .clickable(onClick = onOpenThread)
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Forum,
                                    contentDescription = null,
                                    tint = if (isMine) tokens.onAccentSolid else tokens.accentInk,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = if (replyCount == 1) "رد واحد • عرض السلسلة" else "$replyCount ردود • عرض السلسلة",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isMine) tokens.onAccentSolid else tokens.accentInk,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }

                AnimatedVisibility(
                    visible = translationState != null && !message.deleted,
                    enter = WesalMotion.bannerEnter,
                    exit = WesalMotion.bannerExit,
                ) {
                    if (translationState != null) {
                        MessageTranslationSubCard(
                            messageId = message.id,
                            translationState = translationState,
                            onChangeTranslationLang = onChangeTranslationLang,
                            onCopyTranslation = onCopyTranslation,
                            onDismissTranslation = onDismissTranslation,
                        )
                    }
                }

                val reactions = message.groupedReactions()
                AnimatedVisibility(
                    visible = reactions.isNotEmpty() && !message.deleted,
                    enter = WesalMotion.modalEnter,
                    exit = WesalMotion.modalExit,
                ) {
                    FlowRow(
                        modifier = Modifier.padding(top = 5.dp),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        reactions.forEach { (emoji, count) ->
                            val myReacted = message.reactions[currentUserId] == emoji
                            Surface(
                                shape = RoundedCornerShape(WesalDimens.RadiusMd),
                                color = if (myReacted) tokens.accentSoft else tokens.surfaceGrouped,
                                border = BorderStroke(
                                    WesalDimens.HairlineWidth,
                                    if (myReacted) tokens.accentInk.copy(alpha = 0.55f) else tokens.borderHairline,
                                ),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(WesalDimens.RadiusMd))
                                    .clickable { onReactionClick(emoji) },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(text = emoji, fontSize = 14.sp)
                                    if (count > 1) {
                                        Text(
                                            text = count.toString(),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (myReacted) tokens.onAccentSoft else tokens.inkPrimary,
                                            fontWeight = FontWeight.Bold,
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

@Composable
private fun EphemeralMediaPlaceholderCard(
    consumed: Boolean,
    resolvedMsgType: MessageType,
    textColor: Color,
    subTextColor: Color,
) {
    val tokens = WesalThemeTokens.colors
    if (consumed) {
        Surface(
            color = tokens.surfaceInput,
            shape = RoundedCornerShape(WesalDimens.RadiusMd),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.VisibilityOff,
                    contentDescription = null,
                    tint = subTextColor,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = "تمت مشاهدة الوسائط المؤقتة لمرة واحدة",
                    style = MaterialTheme.typography.bodySmall,
                    fontStyle = FontStyle.Italic,
                    color = subTextColor,
                )
            }
        }
    } else {
        Surface(
            color = tokens.accentSoft,
            shape = RoundedCornerShape(WesalDimens.RadiusMd),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(tokens.accentSolid),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = tokens.onAccentSolid,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "وسائط للعرض لمرة واحدة",
                        style = MaterialTheme.typography.titleSmall,
                        color = tokens.accentInk,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = when (resolvedMsgType) {
                            MessageType.IMAGE -> "انقر لعرض الصورة مرة واحدة"
                            MessageType.VIDEO -> "انقر لتشغيل الفيديو مرة واحدة"
                            MessageType.AUDIO -> "انقر للاستماع للرسالة الصوتية مرة واحدة"
                            else -> "انقر للعرض"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = textColor,
                    )
                }
            }
        }
    }
}

@Composable
private fun FileMessageBubbleContent(
    message: Message,
    isMine: Boolean,
    textColor: Color,
    subTextColor: Color,
) {
    val tokens = WesalThemeTokens.colors
    Row(
        modifier = Modifier
            .widthIn(min = 156.dp, max = 252.dp)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(WesalDimens.RadiusSm))
                .background(if (isMine) tokens.onAccentSolid.copy(alpha = 0.20f) else tokens.accentSoft),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Description,
                contentDescription = null,
                tint = if (isMine) tokens.onAccentSolid else tokens.accentInk,
                modifier = Modifier.size(21.dp),
            )
        }
        Column(modifier = Modifier.weight(1f, fill = false)) {
            Text(
                text = message.fileName ?: "مستند",
                style = MaterialTheme.typography.titleSmall,
                color = textColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = formatFileSize(message.fileSizeBytes),
                style = MaterialTheme.typography.labelSmall,
                color = subTextColor,
            )
        }
    }
}

@Composable
private fun LocationMessageBubbleContent(
    message: Message,
    isMine: Boolean,
    textColor: Color,
    subTextColor: Color,
) {
    val tokens = WesalThemeTokens.colors
    val lat = message.locationLat
    val lng = message.locationLng
    val locTitle = message.locationLabel?.takeIf { it.isNotBlank() } ?: "موقع مشارَك"
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.widthIn(min = 180.dp, max = 264.dp),
    ) {
        if (lat != null && lng != null) {
            LocationMapPreviewBox(
                lat = lat,
                lng = lng,
                label = locTitle,
                height = 132.dp,
                modifier = Modifier.testTag("message_location_map_preview_${message.id}"),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(if (isMine) tokens.onAccentSolid.copy(alpha = 0.20f) else tokens.accentSoft),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.LocationOn,
                    contentDescription = null,
                    tint = if (isMine) tokens.onAccentSolid else tokens.accentInk,
                    modifier = Modifier.size(18.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = locTitle,
                    style = MaterialTheme.typography.titleSmall,
                    color = textColor,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (lat != null && lng != null) {
                    Text(
                        text = String.format(java.util.Locale.US, "%.4f, %.4f", lat, lng),
                        style = MaterialTheme.typography.labelSmall,
                        color = subTextColor,
                    )
                }
            }
        }
    }
}

@Composable
private fun BubbleMetadataFooterRow(
    message: Message,
    currentUserId: String,
    isMine: Boolean,
    isImportant: Boolean,
    isChannelChat: Boolean,
    isMediaFrame: Boolean,
    innerTextPad: Modifier,
    subTextColor: Color,
    onViewEditHistory: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = WesalThemeTokens.colors
    val glass = LocalWesalColors.current
    Row(
        modifier = innerTextPad
            .then(if (isMediaFrame) Modifier.padding(bottom = 3.dp) else Modifier)
            .then(modifier),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (isImportant) {
            Icon(
                imageVector = Icons.Rounded.Star,
                contentDescription = "رسالة مهمة",
                tint = tokens.statusWarning,
                modifier = Modifier.size(14.dp),
            )
        }
        if (message.expiresAt != null && !message.deleted) {
            Icon(
                imageVector = Icons.Rounded.Timer,
                contentDescription = "رسالة مؤقتة",
                tint = subTextColor,
                modifier = Modifier.size(13.dp),
            )
        }
        if (isChannelChat && !message.deleted) {
            Icon(
                imageVector = Icons.Rounded.Visibility,
                contentDescription = "المشاهدات",
                tint = subTextColor,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = "${message.effectiveViewCount()}",
                style = MaterialTheme.typography.labelSmall,
                color = subTextColor,
            )
        }
        if (message.edited && !message.deleted) {
            Text(
                text = if (message.editHistory.isNotEmpty()) "معدّلة ⓘ" else "معدّلة",
                style = MaterialTheme.typography.labelSmall,
                color = subTextColor.copy(alpha = 0.94f),
                fontStyle = FontStyle.Italic,
                modifier = if (message.editHistory.isNotEmpty()) {
                    Modifier.clickable(onClick = onViewEditHistory)
                } else Modifier,
            )
        }
        Text(
            text = formatTimeShort(message.createdAt).ifBlank {
                if (message.pendingSync) "الآن" else ""
            },
            style = MaterialTheme.typography.labelSmall,
            color = subTextColor,
        )
        if (isMine && !message.deleted && !isChannelChat) {
            val readByOther = message.readBy.any { it != currentUserId }
            val deliveredToOther = message.deliveredTo.any { it != currentUserId }
            val deliveryStage = when {
                !message.sendFailedError.isNullOrBlank() || message.deliveryStatus == "FAILED" -> -1
                message.pendingSync || message.deliveryStatus == "SENDING" || message.deliveryStatus == "PENDING" || message.deliveryStatus == "QUEUED" -> 0
                readByOther -> 2
                deliveredToOther -> 1
                else -> 3
            }
            AnimatedContent(
                targetState = deliveryStage,
                transitionSpec = { WesalMotion.fabSwapTransition },
                label = "textDeliveryStage",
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
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun BubbleSendFailureOrProgressBar(
    message: Message,
    uploadProgress: MediaUploadProgress?,
    innerTextPad: Modifier,
    onRetryUpload: (() -> Unit)?,
    onCancelUpload: (() -> Unit)?,
) {
    val tokens = WesalThemeTokens.colors
    if (!message.sendFailedError.isNullOrBlank() || message.deliveryStatus == "FAILED") {
        Surface(
            shape = RoundedCornerShape(WesalDimens.RadiusXs),
            color = tokens.statusError.copy(alpha = 0.22f),
            modifier = innerTextPad.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = tokens.onAccentSolid,
                    modifier = Modifier.size(15.dp),
                )
                Text(
                    text = message.sendFailedError?.takeIf { it.isNotBlank() } ?: "تعذر إرسال الرسالة",
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.onAccentSolid,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (onRetryUpload != null) {
                    Text(
                        text = "إعادة",
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.onAccentSolid,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(tokens.onAccentSolid.copy(alpha = 0.2f))
                            .clickable(onClick = onRetryUpload)
                            .padding(horizontal = 7.dp, vertical = 3.dp)
                            .testTag("bubble_retry_send_${message.id}"),
                    )
                }
                if (onCancelUpload != null) {
                    Text(
                        text = "حذف",
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.onAccentSolid.copy(alpha = 0.9f),
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(onClick = onCancelUpload)
                            .padding(horizontal = 6.dp, vertical = 3.dp)
                            .testTag("bubble_cancel_send_${message.id}"),
                    )
                }
            }
        }
    } else if (uploadProgress != null) {
        Column(
            modifier = innerTextPad.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = uploadProgress.formattedHeaderLabel(),
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.onAccentSolid.copy(alpha = 0.9f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (onCancelUpload != null) {
                    Text(
                        text = "إلغاء",
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.onAccentSolid,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(onClick = onCancelUpload)
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                            .testTag("bubble_cancel_upload_${message.id}"),
                    )
                }
            }
            if (uploadProgress.isIndeterminate) {
                LinearProgressIndicator(
                    color = tokens.onAccentSolid,
                    trackColor = tokens.onAccentSolid.copy(alpha = 0.24f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(CircleShape),
                )
            } else {
                LinearProgressIndicator(
                    progress = { uploadProgress.fraction.coerceIn(0f, 1f) },
                    color = tokens.onAccentSolid,
                    trackColor = tokens.onAccentSolid.copy(alpha = 0.24f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(CircleShape),
                )
            }
        }
    } else if (message.deliveryStatus == "QUEUED") {
        Row(
            modifier = innerTextPad.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = "في انتظار الإرسال…",
                style = MaterialTheme.typography.labelSmall,
                color = tokens.onAccentSolid.copy(alpha = 0.9f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (onRetryUpload != null) {
                Text(
                    text = "إعادة",
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.onAccentSolid,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(tokens.onAccentSolid.copy(alpha = 0.2f))
                        .clickable(onClick = onRetryUpload)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                        .testTag("bubble_retry_queued_${message.id}"),
                )
            }
            if (onCancelUpload != null) {
                Text(
                    text = "إلغاء",
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.onAccentSolid.copy(alpha = 0.9f),
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(onClick = onCancelUpload)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                        .testTag("bubble_cancel_queued_${message.id}"),
                )
            }
        }
    }
}
