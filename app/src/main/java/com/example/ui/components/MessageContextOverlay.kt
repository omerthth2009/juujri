package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Forward
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.Message
import com.example.data.model.MessageType
import com.example.ui.theme.WesalDimens
import com.example.ui.theme.WesalMotion
import com.example.ui.theme.WesalThemeTokens

val QuickReactionEmojis = listOf("❤️", "👍", "😂", "😮", "😢", "🙏")
val ExtraReactionEmojis = listOf("🔥", "👏", "🎉", "💯", "🤝", "🥰", "🤔", "🚀")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MessageContextOverlay(
    message: Message,
    currentUserId: String,
    isPinned: Boolean,
    isBookmarked: Boolean = false,
    onReact: (String) -> Unit,
    onReply: () -> Unit,
    onCopy: () -> Unit,
    onForward: () -> Unit,
    onEdit: () -> Unit,
    onPinToggle: () -> Unit,
    onBookmarkToggle: () -> Unit = {},
    onSelect: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
    onOpenThread: () -> Unit = {},
    onToggleImportant: () -> Unit = {},
    onSetReminder: () -> Unit = {},
    onViewEditHistory: () -> Unit = {},
    aiOptInEnabled: Boolean = false,
    onTranslateMessage: () -> Unit = {},
    onSummarizeMessage: (() -> Unit)? = null,
) {
    val tokens = WesalThemeTokens.colors
    val haptic = LocalHapticFeedback.current
    val isMine = message.senderId == currentUserId
    var expandedReactions by remember { mutableStateOf(false) }
    var visibleAnim by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visibleAnim = true }
    val scaleAnim by animateFloatAsState(
        targetValue = if (visibleAnim) 1f else 0.92f,
        animationSpec = WesalMotion.snappySpring(),
        label = "contextScale",
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        CompositionLocalProvider(
            LocalWesalSky provides null,
            LocalWesalInsideSkySource provides false,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        if (tokens.isDark) Color(0xCC070B14) else Color(0xB8DCE6F3)
                    )
                    .systemBarsPadding()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 380.dp)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                        .graphicsLayer {
                            scaleX = scaleAnim
                            scaleY = scaleAnim
                            alpha = if (visibleAnim) 1f else 0f
                        }
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {},
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (!message.deleted) {
                        FrostedGlassSurface(
                            shape = RoundedCornerShape(30.dp),
                            containerColor = tokens.surfaceElevated,
                            elevation = WesalDimens.ElevationHigh,
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    QuickReactionEmojis.forEach { emoji ->
                                        val selected = message.reactions[currentUserId] == emoji
                                        Box(
                                            modifier = Modifier
                                                .size(36.dp)
                                                .clip(CircleShape)
                                                .background(if (selected) tokens.accentSoft else Color.Transparent)
                                                .then(
                                                    if (selected) Modifier.border(WesalDimens.HairlineWidth, tokens.accentInk.copy(alpha = 0.55f), CircleShape)
                                                    else Modifier
                                                )
                                                .clickable { onReact(emoji) },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(text = emoji, fontSize = 20.sp)
                                        }
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(CircleShape)
                                            .background(tokens.accentSoft)
                                            .clickable { expandedReactions = !expandedReactions },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = if (expandedReactions) Icons.Rounded.Close else Icons.Rounded.Add,
                                            contentDescription = "المزيد من التفاعلات",
                                            tint = tokens.accentInk,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                                AnimatedVisibility(visible = expandedReactions) {
                                    FlowRow(
                                        modifier = Modifier.padding(top = 6.dp),
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        ExtraReactionEmojis.forEach { emoji ->
                                            val selected = message.reactions[currentUserId] == emoji
                                            Box(
                                                modifier = Modifier
                                                    .size(38.dp)
                                                    .clip(CircleShape)
                                                    .background(
                                                        if (selected) tokens.accentSoft else Color.Transparent
                                                    )
                                                    .clickable { onReact(emoji) },
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Text(text = emoji, fontSize = 20.sp)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    FrostedGlassSurface(
                        shape = RoundedCornerShape(WesalDimens.RadiusXl),
                        containerColor = tokens.surfaceElevated,
                        elevation = WesalDimens.ElevationMedium,
                        enableBackdropBlur = true,
                        blurRadius = 18,
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 13.dp),
                        ) {
                            Text(
                                text = message.senderName,
                                style = MaterialTheme.typography.labelLarge,
                                color = tokens.accentInk,
                                fontWeight = FontWeight.Bold,
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = when {
                                    message.deleted -> "🚫 رسالة محذوفة"
                                    message.ephemeral && !isMine -> "وسائط للعرض لمرة واحدة"
                                    message.resolvedType() == MessageType.LOCATION -> "موقع: ${message.locationLabel ?: "موقع مشارَك"}"
                                    message.resolvedType() == MessageType.POLL -> "استطلاع: ${message.pollQuestion ?: message.text}"
                                    message.resolvedType() == MessageType.VIDEO -> message.text.ifBlank { "مقطع فيديو" }
                                    message.text.isNotBlank() -> message.text
                                    message.resolvedType() == MessageType.IMAGE -> "صورة"
                                    message.resolvedType() == MessageType.AUDIO -> "رسالة صوتية"
                                    message.resolvedType() == MessageType.FILE -> message.fileName ?: "ملف"
                                    else -> "رسالة"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = tokens.inkPrimary,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    FrostedGlassSurface(
                        shape = RoundedCornerShape(WesalDimens.RadiusXl),
                        containerColor = tokens.surfaceElevated,
                        elevation = WesalDimens.ElevationHigh,
                        enableBackdropBlur = true,
                        blurRadius = 20,
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 360.dp)
                                .verticalScroll(rememberScrollState()),
                        ) {
                            if (!message.deleted) {
                                ContextMenuItem(Icons.AutoMirrored.Rounded.Reply, "رد", tokens.accentInk, onClick = onReply)
                                WesalListDivider(startIndent = 16.dp, endIndent = 16.dp)
                                ContextMenuItem(Icons.Rounded.Forum, "فتح سلسلة الردود", tokens.inkSecondary, onClick = onOpenThread)
                                if (message.text.isNotBlank()) {
                                    WesalListDivider(startIndent = 16.dp, endIndent = 16.dp)
                                    ContextMenuItem(Icons.Rounded.ContentCopy, "نسخ النص", tokens.inkSecondary, onClick = onCopy)
                                    if (aiOptInEnabled) {
                                        WesalListDivider(startIndent = 16.dp, endIndent = 16.dp)
                                        ContextMenuItem(Icons.Rounded.Translate, "ترجمة ذكية", tokens.accentInk, onClick = onTranslateMessage)
                                        if (onSummarizeMessage != null && message.text.length >= 120) {
                                            WesalListDivider(startIndent = 16.dp, endIndent = 16.dp)
                                            ContextMenuItem(Icons.Rounded.AutoAwesome, "تلخيص واستخلاص النقاط", tokens.accentInk, onClick = onSummarizeMessage)
                                        }
                                    }
                                }
                                WesalListDivider(startIndent = 16.dp, endIndent = 16.dp)
                                ContextMenuItem(Icons.AutoMirrored.Rounded.Forward, "إعادة توجيه", tokens.inkSecondary, onClick = onForward)
                                if (isMine && message.resolvedType() == MessageType.TEXT) {
                                    WesalListDivider(startIndent = 16.dp, endIndent = 16.dp)
                                    ContextMenuItem(Icons.Rounded.Edit, "تعديل الرسالة", tokens.accentInk, onClick = onEdit)
                                }
                                if (message.editHistory.isNotEmpty()) {
                                    WesalListDivider(startIndent = 16.dp, endIndent = 16.dp)
                                    ContextMenuItem(Icons.Rounded.History, "سجل التعديلات (${message.editHistory.size})", tokens.inkSecondary, onClick = onViewEditHistory)
                                }
                                WesalListDivider(startIndent = 16.dp, endIndent = 16.dp)
                                ContextMenuItem(
                                    Icons.Rounded.Star,
                                    if (message.important) "إزالة تمييز الأهمية" else "تمييز كرسالة مهمة",
                                    tokens.statusWarning,
                                    onClick = onToggleImportant,
                                )
                                WesalListDivider(startIndent = 16.dp, endIndent = 16.dp)
                                ContextMenuItem(
                                    Icons.Rounded.PushPin,
                                    if (isPinned) "إلغاء تثبيت الرسالة" else "تثبيت الرسالة",
                                    tokens.inkSecondary,
                                    onClick = onPinToggle,
                                )
                                WesalListDivider(startIndent = 16.dp, endIndent = 16.dp)
                                ContextMenuItem(
                                    Icons.Rounded.Star,
                                    if (isBookmarked) "إزالة من المفضلة" else "حفظ في المفضلة",
                                    if (isBookmarked) tokens.statusWarning else tokens.inkSecondary,
                                    onClick = onBookmarkToggle,
                                )
                                WesalListDivider(startIndent = 16.dp, endIndent = 16.dp)
                                ContextMenuItem(Icons.Rounded.Alarm, "تذكير لاحقاً", tokens.inkSecondary, onClick = onSetReminder)
                                WesalListDivider(startIndent = 16.dp, endIndent = 16.dp)
                                ContextMenuItem(Icons.Rounded.CheckBox, "تحديد متعدد", tokens.inkSecondary, onClick = onSelect)
                            }
                            if (isMine && !message.deleted) {
                                WesalListDivider(startIndent = 16.dp, endIndent = 16.dp)
                                ContextMenuItem(
                                    icon = Icons.Rounded.Delete,
                                    label = "حذف لدى الجميع",
                                    tint = tokens.statusError,
                                    isDestructive = true,
                                    onClick = onDelete,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ContextMenuItem(
    icon: ImageVector,
    label: String,
    tint: Color,
    isDestructive: Boolean = false,
    onClick: () -> Unit,
) {
    val tokens = WesalThemeTokens.colors
    val labelColor = if (isDestructive) tokens.statusError else tokens.inkPrimary
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = WesalDimens.TouchMin)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall,
            color = labelColor,
            fontWeight = FontWeight.Medium,
        )
    }
}
