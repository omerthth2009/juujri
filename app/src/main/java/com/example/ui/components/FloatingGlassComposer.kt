package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Mood
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.Message
import com.example.ui.theme.WesalDimens
import com.example.ui.theme.WesalMotion
import com.example.ui.theme.WesalThemeTokens

val ComposerEmojiPalette = listOf(
    "❤️", "😂", "😍", "🥰", "😊", "🙌", "👍", "🔥",
    "✨", "🎉", "🙏", "👏", "💯", "🌟", "😎", "🤔",
    "😢", "😮", "🤝", "💐", "🫶", "🚀", "🎧", "📷",
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FloatingGlassComposer(
    text: String,
    onTextChange: (String) -> Unit,
    replyingTo: Message?,
    editingMessage: Message?,
    onCancelReplyOrEdit: () -> Unit,
    showEmojiDrawer: Boolean,
    onToggleEmojiDrawer: () -> Unit,
    onEmojiSelected: (String) -> Unit,
    onAttachClick: () -> Unit,
    onSendOrSaveClick: () -> Unit,
    onMicClick: () -> Unit,
    onScheduleClick: (() -> Unit)? = null,
    isSpeechSupported: Boolean = false,
    isDictating: Boolean = false,
    onToggleDictation: (() -> Unit)? = null,
    hasAttachments: Boolean = false,
    showAttachButton: Boolean = true,
    isSending: Boolean = false,
    sentSuccessNonce: Int = 0,
) {
    val tokens = WesalThemeTokens.colors
    val haptics = LocalHapticFeedback.current
    val hasText = text.isNotBlank()
    val canSend = hasText || hasAttachments
    val isEditing = editingMessage != null
    val actionInteractionSource = remember { MutableInteractionSource() }
    val isActionPressed by actionInteractionSource.collectIsPressedAsState()
    val actionScale by animateFloatAsState(
        targetValue = if (isActionPressed) WesalMotion.PressScaleButton else 1f,
        animationSpec = WesalMotion.snappySpring(),
        label = "sendActionScale",
    )
    val composerBorderColor by animateColorAsState(
        targetValue = when {
            isEditing -> tokens.accentInk.copy(alpha = 0.60f)
            canSend -> tokens.accentInk.copy(alpha = 0.42f)
            tokens.isDark -> tokens.rimHighlight.copy(alpha = 0.55f)
            else -> tokens.borderHairline
        },
        animationSpec = WesalMotion.fastTween(),
        label = "composerBorderTint",
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(tokens.surfaceBase.copy(alpha = 0.97f))
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
    ) {
        WesalListDivider(startIndent = 0.dp, endIndent = 0.dp)
        AnimatedVisibility(
            visible = replyingTo != null || editingMessage != null,
            enter = WesalMotion.bannerEnter,
            exit = WesalMotion.bannerExit,
        ) {
            val title = if (isEditing) "تعديل الرسالة" else replyingTo?.senderName.orEmpty()
            val body = if (isEditing) editingMessage.text else replyingTo?.text?.ifBlank { "مرفق وسائط" }.orEmpty()
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .width(2.5.dp)
                            .height(30.dp)
                            .background(tokens.accentInk, RoundedCornerShape(2.dp))
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.labelLarge,
                            color = tokens.accentInk,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = body,
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.inkSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(onClick = onCancelReplyOrEdit, modifier = Modifier.size(48.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "إلغاء",
                            tint = tokens.inkSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                WesalListDivider(startIndent = 0.dp, endIndent = 0.dp)
            }
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
        ) {
            val isNarrow = maxWidth < 360.dp
            val pillIconWidth = WesalDimens.TouchMin

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(WesalDimens.RadiusPill))
                        .background(tokens.surfaceInput)
                        .border(WesalDimens.HairlineWidth, composerBorderColor, RoundedCornerShape(WesalDimens.RadiusPill))
                        .padding(horizontal = 4.dp, vertical = 1.dp),
                ) {
                    IconButton(
                        onClick = onToggleEmojiDrawer,
                        modifier = Modifier
                            .defaultMinSize(minWidth = pillIconWidth, minHeight = 48.dp)
                            .size(width = pillIconWidth, height = 48.dp)
                            .testTag("emoji_drawer_button"),
                    ) {
                        Icon(
                            imageVector = if (showEmojiDrawer) Icons.Rounded.Keyboard else Icons.Rounded.Mood,
                            contentDescription = "الرموز التعبيرية",
                            tint = if (showEmojiDrawer) tokens.accentInk else tokens.inkSecondary,
                            modifier = Modifier.size(22.dp),
                        )
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (text.isEmpty()) {
                            Text(
                                text = if (hasAttachments) "أضف تعليقاً… (اختياري)" else stringResource(id = R.string.type_message_hint),
                                style = MaterialTheme.typography.bodyLarge,
                                color = tokens.inkMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        BasicTextField(
                            value = text,
                            onValueChange = onTextChange,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                color = tokens.inkPrimary,
                            ),
                            cursorBrush = SolidColor(tokens.accentInk),
                            maxLines = 5,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("message_text_input"),
                        )
                    }

                    if (!isEditing) {
                        if (hasText && onScheduleClick != null) {
                            IconButton(
                                onClick = onScheduleClick,
                                modifier = Modifier
                                    .size(width = pillIconWidth, height = 48.dp)
                                    .testTag("schedule_message_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Schedule,
                                    contentDescription = "جدولة الرسالة",
                                    tint = tokens.accentInk,
                                    modifier = Modifier.size(21.dp),
                                )
                            }
                        }
                        if (!hasText && isSpeechSupported && onToggleDictation != null && !isNarrow) {
                            IconButton(
                                onClick = onToggleDictation,
                                modifier = Modifier
                                    .size(width = pillIconWidth, height = 48.dp)
                                    .testTag("dictation_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.RecordVoiceOver,
                                    contentDescription = if (isDictating) "إيقاف الإملاء الصوتي" else "تحويل الكلام إلى نص",
                                    tint = if (isDictating) tokens.statusError else tokens.inkSecondary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                        if (showAttachButton) {
                            IconButton(
                                onClick = onAttachClick,
                                modifier = Modifier
                                    .size(width = pillIconWidth, height = 48.dp)
                                    .testTag("attach_media_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AttachFile,
                                    contentDescription = "خيارات ومرفقات المحادثة",
                                    tint = tokens.inkSecondary,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .graphicsLayer {
                            scaleX = actionScale
                            scaleY = actionScale
                        }
                        .shadow(3.dp, CircleShape, clip = false, ambientColor = tokens.shadowAmbient, spotColor = tokens.shadowAmbient)
                        .clip(CircleShape)
                        .background(tokens.accentSolid)
                        .border(WesalDimens.HairlineWidth, tokens.onAccentSolid.copy(alpha = 0.22f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    IconButton(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            if (canSend || isEditing) onSendOrSaveClick() else onMicClick()
                        },
                        interactionSource = actionInteractionSource,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag(if (canSend || isEditing) "send_message_button" else "record_voice_button"),
                    ) {
                        if (isSending) {
                            WesalRiveSendStateIndicator(
                                isSending = true,
                                sentNonce = sentSuccessNonce,
                                size = 26.dp,
                            )
                        } else {
                            AnimatedContent(
                                targetState = canSend || isEditing,
                                label = "MicOrSend",
                                transitionSpec = { WesalMotion.fabSwapTransition },
                            ) { sendMode ->
                                Icon(
                                    imageVector = when {
                                        isEditing -> Icons.Rounded.Done
                                        sendMode -> Icons.AutoMirrored.Rounded.Send
                                        else -> Icons.Rounded.Mic
                                    },
                                    contentDescription = when {
                                        isEditing -> "حفظ التعديل"
                                        sendMode -> "إرسال"
                                        else -> "تسجيل صوتي"
                                    },
                                    tint = tokens.onAccentSolid,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = showEmojiDrawer,
            enter = WesalMotion.bannerEnter,
            exit = WesalMotion.bannerExit,
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                WesalListDivider(startIndent = 0.dp, endIndent = 0.dp)
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    maxItemsInEachRow = 8,
                ) {
                    ComposerEmojiPalette.forEach { emoji ->
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .clickable {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onEmojiSelected(emoji)
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(text = emoji, fontSize = 22.sp)
                        }
                    }
                }
            }
        }
    }
}
