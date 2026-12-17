package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Poll
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.media.ChatMediaManager
import com.example.data.media.MediaCompressor
import com.example.data.model.Message
import com.example.ui.theme.LocalWesalColors
import com.example.ui.theme.WesalDimens
import com.example.ui.theme.WesalMotion
import com.example.ui.theme.WesalThemeTokens
import java.io.File
import kotlin.math.roundToInt

@Composable
fun PollMessageContent(
    message: Message,
    currentUserId: String,
    isMine: Boolean,
    canClosePoll: Boolean,
    onVote: (Int) -> Unit,
    onClosePoll: () -> Unit,
) {
    val tokens = WesalThemeTokens.colors
    val glass = LocalWesalColors.current
    val question = message.pollQuestion?.takeIf { it.isNotBlank() } ?: message.text
    val options = message.pollOptions
    val myChoices = message.voterIndicesFor(currentUserId)
    val totalVoters = message.totalPollVoters()
    val hasVoted = myChoices.isNotEmpty() || message.pollClosed

    val titleColor = if (isMine) glass.sentBubbleText else tokens.inkPrimary
    val subColor = if (isMine) glass.sentBubbleSubtext else tokens.inkSecondary

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Poll,
                contentDescription = null,
                tint = titleColor,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = buildString {
                    append(if (message.pollAnonymous) "استطلاع مجهول" else "استطلاع رأي")
                    if (message.pollMultiChoice) append(" • متعدد الخيارات")
                    if (message.pollClosed) append(" • مغلق")
                },
                style = MaterialTheme.typography.labelSmall,
                color = subColor,
                fontWeight = FontWeight.SemiBold,
            )
        }

        Text(
            text = question,
            style = MaterialTheme.typography.titleMedium,
            color = titleColor,
            fontWeight = FontWeight.SemiBold,
        )

        options.forEachIndexed { idx, opt ->
            val votes = message.votersForOption(idx).size
            val pct = if (totalVoters > 0) (votes.toFloat() / totalVoters.toFloat()).coerceIn(0f, 1f) else 0f
            val animatedPct by animateFloatAsState(
                targetValue = if (hasVoted) pct else 0f,
                animationSpec = WesalMotion.gentleSpring(),
                label = "pollPct$idx",
            )
            val isSelected = idx in myChoices
            val optionInteraction = remember(idx) { MutableInteractionSource() }

            Surface(
                shape = RoundedCornerShape(WesalDimens.RadiusMd),
                shadowElevation = if (isSelected) WesalDimens.ElevationLow else WesalDimens.ElevationNone,
                color = if (isMine) {
                    Color.White.copy(alpha = if (isSelected) 0.22f else 0.10f)
                } else {
                    if (isSelected) tokens.accentSoft else tokens.surfaceInput
                },
                border = BorderStroke(
                    width = if (isSelected) 1.4.dp else WesalDimens.HairlineWidth,
                    color = when {
                        isSelected && isMine -> glass.sentBubbleText
                        isSelected -> tokens.accentInk
                        isMine -> Color.White.copy(alpha = 0.24f)
                        else -> tokens.borderHairline
                    },
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .wesalPressScale(optionInteraction, pressedScale = WesalMotion.PressScaleSubtle)
                    .clip(RoundedCornerShape(WesalDimens.RadiusMd))
                    .clickable(
                        enabled = !message.pollClosed,
                        interactionSource = optionInteraction,
                        indication = LocalIndication.current,
                    ) { onVote(idx) },
            ) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    if (hasVoted && animatedPct > 0f) {
                        Box(modifier = Modifier.matchParentSize()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(animatedPct)
                                    .matchParentSize()
                                    .background(
                                        if (isMine) Color.White.copy(alpha = 0.20f)
                                        else tokens.accentSolid.copy(alpha = 0.16f)
                                    )
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = if (isSelected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                            contentDescription = null,
                            tint = if (isSelected) titleColor else subColor,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = opt,
                            style = MaterialTheme.typography.bodyMedium,
                            color = titleColor,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            modifier = Modifier.weight(1f),
                        )
                        if (hasVoted) {
                            Text(
                                text = "${(pct * 100).roundToInt()}%",
                                style = MaterialTheme.typography.labelMedium,
                                color = titleColor,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = if (totalVoters == 0) "لا توجد أصوات بعد" else "$totalVoters مصوّت",
                style = MaterialTheme.typography.labelSmall,
                color = subColor,
            )
            if (canClosePoll && !message.pollClosed) {
                Text(
                    text = "إغلاق التصويت",
                    style = MaterialTheme.typography.labelSmall,
                    color = titleColor,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(WesalDimens.RadiusSm))
                        .clickable(onClick = onClosePoll)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
    }
}

@Composable
fun VideoMessageContent(
    message: Message,
    isMine: Boolean,
    onPlayClick: () -> Unit,
) {
    val tokens = WesalThemeTokens.colors
    val glass = LocalWesalColors.current
    val thumbUrl = message.thumbnailUrl?.takeIf { it.isNotBlank() }
    val thumbBmp by androidx.compose.runtime.produceState(
        initialValue = if (thumbUrl == null) MediaCompressor.getCachedBitmap(message.thumbnailBase64) else null,
        key1 = thumbUrl,
        key2 = message.thumbnailBase64,
    ) {
        value = if (thumbUrl == null && !message.thumbnailBase64.isNullOrBlank()) {
            MediaCompressor.decodeBase64ToBitmapAsync(message.thumbnailBase64)
        } else {
            null
        }
    }
    val textColor = if (isMine) glass.sentBubbleText else tokens.inkPrimary
    val ratio = message.resolvedAspectRatio(defaultRatio = 16f / 10f)

    val thumbInteraction = remember(message.id) { MutableInteractionSource() }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .wesalPressScale(thumbInteraction, pressedScale = WesalMotion.PressScaleSubtle)
                .aspectRatio(ratio)
                .clip(RoundedCornerShape(WesalDimens.RadiusMd))
                .background(tokens.canvasVoid)
                .clickable(
                    interactionSource = thumbInteraction,
                    indication = LocalIndication.current,
                    onClick = onPlayClick,
                ),
            contentAlignment = Alignment.Center,
        ) {
            val localThumbFile = message.localThumbnailPath
                ?.takeIf { it.isNotBlank() }
                ?.let { File(it) }
                ?.takeIf { it.exists() }
            when {
                thumbUrl != null || !message.thumbnailStoragePath.isNullOrBlank() -> {
                    SupabaseStorageAsyncImage(
                        mediaUrl = thumbUrl,
                        storagePath = message.thumbnailStoragePath,
                        contentDescription = "معاينة الفيديو",
                        contentScale = ContentScale.Crop,
                        sizePx = 720,
                        modifier = Modifier.fillMaxSize(),
                        chatId = message.chatId,
                        messageId = message.effectiveMessageId(),
                        loading = {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(
                                    color = tokens.onAccentSolid.copy(alpha = 0.8f),
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(26.dp),
                                )
                            }
                        },
                        error = {
                            Icon(
                                imageVector = Icons.Rounded.Videocam,
                                contentDescription = null,
                                tint = tokens.inkSecondary,
                                modifier = Modifier.size(48.dp),
                            )
                        },
                    )
                }
                localThumbFile != null -> {
                    AsyncImage(
                        model = ImageRequest.Builder(LocalContext.current)
                            .data(localThumbFile)
                            .size(720)
                            .crossfade(true)
                            .build(),
                        contentDescription = "معاينة الفيديو",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                thumbBmp != null -> {
                    val readyThumbBmp = thumbBmp
                    if (readyThumbBmp != null) {
                        Image(
                            bitmap = readyThumbBmp.asImageBitmap(),
                            contentDescription = "معاينة الفيديو",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
                else -> {
                    Icon(
                        imageVector = Icons.Rounded.Videocam,
                        contentDescription = null,
                        tint = tokens.inkSecondary,
                        modifier = Modifier.size(48.dp),
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(62.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, tokens.mediaScrim.copy(alpha = 0.65f))
                        )
                    )
            )

            Box(
                modifier = Modifier
                    .size(56.dp)
                    .shadow(
                        elevation = WesalDimens.ElevationMedium,
                        shape = CircleShape,
                        clip = false,
                        ambientColor = tokens.shadowAmbient,
                        spotColor = tokens.shadowAmbient,
                    )
                    .clip(CircleShape)
                    .background(tokens.mediaScrim.copy(alpha = 0.45f))
                    .border(1.dp, tokens.onAccentSolid.copy(alpha = 0.55f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(tokens.onAccentSolid),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = "تشغيل الفيديو",
                        tint = tokens.accentSolid,
                        modifier = Modifier.size(28.dp),
                    )
                }
            }

            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if ((message.durationMs ?: 0L) > 0L) {
                    Surface(
                        color = tokens.mediaScrim.copy(alpha = 0.72f),
                        shape = RoundedCornerShape(WesalDimens.RadiusSm),
                        border = BorderStroke(WesalDimens.HairlineWidth, tokens.onAccentSolid.copy(alpha = 0.16f)),
                    ) {
                        Text(
                            text = ChatMediaManager.formatDurationLabel(message.durationMs ?: 0L),
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.onAccentSolid,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
                if ((message.fileSizeBytes ?: 0L) > 0L) {
                    Surface(
                        color = tokens.mediaScrim.copy(alpha = 0.72f),
                        shape = RoundedCornerShape(WesalDimens.RadiusSm),
                        border = BorderStroke(WesalDimens.HairlineWidth, tokens.onAccentSolid.copy(alpha = 0.16f)),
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
        }
        if (message.text.isNotBlank()) {
            Text(
                text = message.text,
                style = MaterialTheme.typography.bodyLarge,
                color = textColor,
                modifier = Modifier.padding(horizontal = 9.dp),
            )
        }
    }
}

@Composable
fun FullscreenVideoPlayerDialog(
    videoBase64: String,
    cacheKey: String,
    caption: String = "",
    videoUrl: String? = null,
    storagePath: String? = null,
    localFilePath: String? = null,
    fileName: String? = null,
    mimeType: String? = null,
    fileSizeBytes: Long? = null,
    chatId: String? = null,
    messageId: String? = null,
    onDismiss: () -> Unit,
    onShowSnackbar: (String) -> Unit = {},
) {
    Media3VideoPlayerDialog(
        videoBase64 = videoBase64,
        cacheKey = cacheKey,
        caption = caption,
        videoUrl = videoUrl,
        storagePath = storagePath,
        localFilePath = localFilePath,
        fileName = fileName,
        mimeType = mimeType,
        fileSizeBytes = fileSizeBytes,
        chatId = chatId,
        messageId = messageId,
        onDismiss = onDismiss,
        onShowSnackbar = onShowSnackbar,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreatePollBottomSheet(
    onDismiss: () -> Unit,
    onCreatePoll: (question: String, options: List<String>, anonymous: Boolean, multiChoice: Boolean) -> Unit,
) {
    val tokens = WesalThemeTokens.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var question by remember { mutableStateOf("") }
    val options = remember { mutableStateListOf("", "") }
    var anonymous by remember { mutableStateOf(false) }
    var multiChoice by remember { mutableStateOf(false) }

    val validOptions = options.map { it.trim() }.filter { it.isNotEmpty() }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = tokens.surfaceElevated,
        contentColor = tokens.inkPrimary,
        shape = RoundedCornerShape(topStart = WesalDimens.RadiusXl, topEnd = WesalDimens.RadiusXl),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = WesalDimens.SheetPadding, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Poll,
                    contentDescription = null,
                    tint = tokens.accentInk,
                    modifier = Modifier.size(22.dp),
                )
                Text(
                    text = "استطلاع رأي جديد",
                    style = MaterialTheme.typography.titleLarge,
                    color = tokens.inkPrimary,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            WesalTextField(
                value = question,
                onValueChange = { question = it.take(240) },
                label = "سؤال الاستطلاع",
                placeholder = "مثال: ما أنسب موعد لاجتماعنا القادم؟",
                singleLine = false,
                maxLines = 3,
                modifier = Modifier.fillMaxWidth(),
            )

            Text(
                text = "الخيارات (${validOptions.size}/8)",
                style = MaterialTheme.typography.labelLarge,
                color = tokens.inkPrimary,
                fontWeight = FontWeight.SemiBold,
            )

            options.forEachIndexed { idx, value ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    WesalTextField(
                        value = value,
                        onValueChange = { options[idx] = it.take(80) },
                        label = "خيار ${idx + 1}",
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    if (options.size > 2) {
                        IconButton(
                            onClick = { options.removeAt(idx) },
                            modifier = Modifier.size(WesalDimens.TouchMin),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.RemoveCircleOutline,
                                contentDescription = "حذف خيار",
                                tint = tokens.statusError,
                            )
                        }
                    }
                }
            }

            if (options.size < 8) {
                WesalSecondaryButton(
                    text = "إضافة خيار جديد",
                    icon = Icons.Rounded.Add,
                    onClick = { options.add("") },
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            WesalPanel(
                shape = RoundedCornerShape(WesalDimens.RadiusLg),
                containerColor = tokens.surfaceGrouped,
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "تصويت مجهول الهوية",
                                style = MaterialTheme.typography.titleSmall,
                                color = tokens.inkPrimary,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "عدم إظهار أسماء المصوّتين",
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.inkSecondary,
                            )
                        }
                        Switch(checked = anonymous, onCheckedChange = { anonymous = it })
                    }
                    WesalListDivider(startIndent = 0.dp, endIndent = 0.dp)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "السماح بعدة خيارات",
                                style = MaterialTheme.typography.titleSmall,
                                color = tokens.inkPrimary,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "يمكن للعضو اختيار أكثر من إجابة",
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.inkSecondary,
                            )
                        }
                        Switch(checked = multiChoice, onCheckedChange = { multiChoice = it })
                    }
                }
            }

            WesalPrimaryButton(
                text = "نشر الاستطلاع",
                icon = Icons.Rounded.Poll,
                enabled = question.isNotBlank() && validOptions.size >= 2,
                onClick = {
                    onCreatePoll(question.trim(), validOptions, anonymous, multiChoice)
                    onDismiss()
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(modifier = Modifier.height(14.dp))
        }
    }
}

