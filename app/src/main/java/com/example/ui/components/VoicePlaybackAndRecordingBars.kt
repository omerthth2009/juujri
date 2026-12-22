package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.example.R
import com.example.data.media.PlaybackState
import com.example.data.media.RecordedVoiceNote
import com.example.ui.theme.LocalWesalReducedMotion
import com.example.ui.theme.WesalDimens
import com.example.ui.theme.WesalMotion
import com.example.ui.theme.WesalThemeTokens

@Composable
fun GlassRecordingBar(
    durationMs: Long,
    amplitudes: List<Long>,
    onCancel: () -> Unit,
    onSend: () -> Unit,
    onPreview: (() -> Unit)? = null,
    isPaused: Boolean = false,
    maxDurationMs: Long = 120_000L,
    onTogglePauseResume: (() -> Unit)? = null,
) {
    val tokens = WesalThemeTokens.colors
    val sendInteraction = remember { MutableInteractionSource() }
    val liveIntensity = ((amplitudes.lastOrNull() ?: 24L).toFloat() / 100f).coerceIn(0.15f, 1f)
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val reducedMotion = LocalWesalReducedMotion.current
    val shouldPulse = !isPaused && !reducedMotion && lifecycleState.isAtLeast(Lifecycle.State.STARTED)
    val recDotAlphaState = if (shouldPulse) {
        val pulseTransition = rememberInfiniteTransition(label = "recDotPulse")
        pulseTransition.animateFloat(
            initialValue = 1f,
            targetValue = 0.25f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 650, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "recDotAlpha",
        )
    } else {
        remember { androidx.compose.runtime.mutableFloatStateOf(if (isPaused) 0.35f else 1f) }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(tokens.surfaceBase.copy(alpha = 0.97f))
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
    ) {
        WesalListDivider(startIndent = 0.dp, endIndent = 0.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            IconButton(
                onClick = onCancel,
                modifier = Modifier
                    .size(WesalDimens.TouchMin)
                    .testTag("cancel_recording_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Delete,
                    contentDescription = "إلغاء التسجيل",
                    tint = tokens.statusError,
                    modifier = Modifier.size(WesalDimens.IconLg),
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                WesalRiveVoicePulse(
                    isRecording = !isPaused,
                    isPlaying = false,
                    intensity = if (isPaused) 0.15f else liveIntensity,
                    size = 24.dp,
                )
                Column(horizontalAlignment = Alignment.Start) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .graphicsLayer { alpha = if (isPaused) 0.35f else recDotAlphaState.value }
                                .clip(CircleShape)
                                .background(tokens.statusError),
                        )
                        Text(
                            text = formatDurationMillis(durationMs),
                            style = MaterialTheme.typography.titleSmall,
                            color = if (isPaused) tokens.inkSecondary else tokens.statusError,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Text(
                        text = "/ ${formatDurationMillis(maxDurationMs)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.inkMuted,
                    )
                }
            }
            WaveformBars(
                amplitudes = amplitudes,
                progress = (durationMs.toFloat() / maxDurationMs.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f),
                activeColor = tokens.accentInk,
                inactiveColor = tokens.inkMuted.copy(alpha = 0.30f),
                isPlaying = !isPaused,
                height = 24.dp,
                maxBarHeightDp = 22f,
                modifier = Modifier
                    .weight(1f)
                    .widthIn(min = 28.dp),
            )
            if (onTogglePauseResume != null) {
                IconButton(
                    onClick = onTogglePauseResume,
                    modifier = Modifier
                        .size(WesalDimens.TouchMin)
                        .testTag("pause_resume_recording_button"),
                ) {
                    Icon(
                        imageVector = if (isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                        contentDescription = if (isPaused) "استئناف التسجيل" else "إيقاف مؤقت للتسجيل",
                        tint = tokens.inkPrimary,
                        modifier = Modifier.size(WesalDimens.IconLg),
                    )
                }
            }
            if (onPreview != null) {
                IconButton(
                    onClick = onPreview,
                    modifier = Modifier
                        .size(WesalDimens.TouchMin)
                        .testTag("preview_recording_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Headphones,
                        contentDescription = "معاينة التسجيل قبل الإرسال",
                        tint = tokens.accentInk,
                        modifier = Modifier.size(WesalDimens.IconLg),
                    )
                }
            }
            Box(
                modifier = Modifier
                    .size(WesalDimens.TouchMin)
                    .wesalPressScale(sendInteraction, pressedScale = WesalMotion.PressScaleButton)
                    .testTag("send_recording_button")
                    .clickable(
                        interactionSource = sendInteraction,
                        indication = null,
                        onClick = onSend,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .shadow(
                            elevation = WesalDimens.ElevationLow,
                            shape = CircleShape,
                            clip = false,
                            ambientColor = tokens.shadowAmbient,
                            spotColor = tokens.shadowAmbient,
                        )
                        .clip(CircleShape)
                        .background(tokens.accentSolid)
                        .border(WesalDimens.HairlineWidth, tokens.rimHighlight, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Stop,
                        contentDescription = "إرسال التسجيل",
                        tint = tokens.onAccentSolid,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun GlassVoicePreviewBar(
    recording: RecordedVoiceNote,
    isPlaying: Boolean,
    progress: Float,
    onTogglePlay: () -> Unit,
    onSeek: ((Float) -> Unit)? = null,
    onDiscard: () -> Unit,
    onSend: () -> Unit,
) {
    val tokens = WesalThemeTokens.colors
    val sendInteraction = remember { MutableInteractionSource() }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(tokens.surfaceBase.copy(alpha = 0.97f))
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
    ) {
        WesalListDivider(startIndent = 0.dp, endIndent = 0.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            IconButton(
                onClick = onDiscard,
                modifier = Modifier
                    .size(WesalDimens.TouchMin)
                    .testTag("discard_voice_preview_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Delete,
                    contentDescription = "حذف المعاينة",
                    tint = tokens.statusError,
                    modifier = Modifier.size(WesalDimens.IconLg),
                )
            }
            IconButton(
                onClick = onTogglePlay,
                modifier = Modifier
                    .size(WesalDimens.TouchMin)
                    .testTag("play_voice_preview_button"),
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (isPlaying) "إيقاف المعاينة" else "استماع للمعاينة",
                    tint = tokens.accentInk,
                    modifier = Modifier.size(24.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                WaveformBars(
                    amplitudes = recording.waveform,
                    progress = progress,
                    activeColor = tokens.accentInk,
                    inactiveColor = tokens.inkMuted.copy(alpha = 0.30f),
                    isPlaying = isPlaying,
                    height = 22.dp,
                    maxBarHeightDp = 20f,
                    showThumb = true,
                    thumbRimColor = tokens.surfaceBase,
                    onSeek = onSeek,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    WesalRiveVoicePulse(
                        isRecording = false,
                        isPlaying = isPlaying,
                        intensity = if (isPlaying) 0.78f else 0.22f,
                        size = 18.dp,
                    )
                    Text(
                        text = "معاينة • ${formatDurationMillis(recording.durationMs)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.inkSecondary,
                    )
                }
            }
            Box(
                modifier = Modifier
                    .size(WesalDimens.TouchMin)
                    .wesalPressScale(sendInteraction, pressedScale = WesalMotion.PressScaleButton)
                    .testTag("send_voice_preview_button")
                    .clickable(
                        interactionSource = sendInteraction,
                        indication = null,
                        onClick = onSend,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .shadow(
                            elevation = WesalDimens.ElevationLow,
                            shape = CircleShape,
                            clip = false,
                            ambientColor = tokens.shadowAmbient,
                            spotColor = tokens.shadowAmbient,
                        )
                        .clip(CircleShape)
                        .background(tokens.accentSolid)
                        .border(WesalDimens.HairlineWidth, tokens.rimHighlight, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Send,
                        contentDescription = "إرسال الرسالة الصوتية",
                        tint = tokens.onAccentSolid,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun MiniVoicePlayerBanner(
    playbackState: PlaybackState,
    onTogglePlay: () -> Unit,
    onCycleSpeed: () -> Unit,
    onStop: () -> Unit,
    onOpenChat: (() -> Unit)? = null,
    onSeek: ((Float) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val tokens = WesalThemeTokens.colors
    val layoutDirection = LocalLayoutDirection.current
    val animProgress by animateFloatAsState(
        targetValue = playbackState.progress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = WesalMotion.DurationInstant),
        label = "miniPlayerProgress",
    )
    val progressBrush = remember(tokens.accentSolid, tokens.accentInk) {
        Brush.horizontalGradient(
            colors = listOf(tokens.accentSolid, tokens.accentInk)
        )
    }
    val canSeek = onSeek != null && playbackState.durationMs > 0L

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(tokens.surfaceBase.copy(alpha = 0.96f))
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
            .then(if (onOpenChat != null) Modifier.clickable(onClick = onOpenChat) else Modifier),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                IconButton(
                    onClick = onTogglePlay,
                    modifier = Modifier
                        .size(WesalDimens.TouchMin)
                        .testTag("mini_player_toggle_button"),
                ) {
                    Icon(
                        imageVector = if (playbackState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (playbackState.isPlaying) "إيقاف مؤقت" else "تشغيل",
                        tint = tokens.accentInk,
                    )
                }
                WesalRiveVoicePulse(
                    isRecording = false,
                    isPlaying = playbackState.isPlaying,
                    intensity = if (playbackState.isPlaying) 0.85f else 0.25f,
                    size = 24.dp,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = playbackState.title.ifBlank { "رسالة صوتية" },
                        style = MaterialTheme.typography.labelLarge,
                        color = tokens.inkPrimary,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${formatDurationMillis(playbackState.positionMs)} / ${formatDurationMillis(playbackState.durationMs)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.inkSecondary,
                    )
                }
                if (canSeek) {
                    val seekBackDesc = stringResource(id = R.string.voice_seek_back)
                    val seekForwardDesc = stringResource(id = R.string.voice_seek_forward)
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minWidth = WesalDimens.TouchMin, minHeight = WesalDimens.TouchMin)
                            .clip(RoundedCornerShape(WesalDimens.RadiusSm))
                            .clickable {
                                val nextMs = (playbackState.positionMs - 5_000L).coerceAtLeast(0L)
                                onSeek.invoke((nextMs.toFloat() / playbackState.durationMs.toFloat()).coerceIn(0f, 1f))
                            }
                            .semantics { contentDescription = seekBackDesc }
                            .testTag("mini_player_skip_back_button"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "-5s",
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.inkSecondary,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minWidth = WesalDimens.TouchMin, minHeight = WesalDimens.TouchMin)
                            .clip(RoundedCornerShape(WesalDimens.RadiusSm))
                            .clickable {
                                val nextMs = (playbackState.positionMs + 5_000L).coerceAtMost(playbackState.durationMs)
                                onSeek.invoke((nextMs.toFloat() / playbackState.durationMs.toFloat()).coerceIn(0f, 1f))
                            }
                            .semantics { contentDescription = seekForwardDesc }
                            .testTag("mini_player_skip_forward_button"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "+5s",
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.inkSecondary,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = WesalDimens.TouchMin, minHeight = WesalDimens.TouchMin)
                        .clip(RoundedCornerShape(WesalDimens.RadiusSm))
                        .clickable(onClick = onCycleSpeed)
                        .testTag("mini_player_speed_button"),
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(
                        shape = RoundedCornerShape(WesalDimens.RadiusXs),
                        color = tokens.surfaceInput,
                        modifier = Modifier.border(WesalDimens.HairlineWidth, tokens.borderHairline, RoundedCornerShape(WesalDimens.RadiusXs)),
                    ) {
                        Text(
                            text = playbackState.speedLabel(),
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.accentInk,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
                IconButton(
                    onClick = onStop,
                    modifier = Modifier
                        .size(WesalDimens.TouchMin)
                        .testTag("mini_player_close_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "إغلاق المشغل",
                        tint = tokens.inkSecondary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (canSeek) 14.dp else 3.dp)
                    .then(
                        if (canSeek) {
                            Modifier.pointerInput(playbackState.playingMessageId, layoutDirection) {
                                detectTapGestures { offset ->
                                    val w = size.width.toFloat().coerceAtLeast(1f)
                                    val raw = (offset.x / w).coerceIn(0f, 1f)
                                    val fraction = if (layoutDirection == LayoutDirection.Rtl) 1f - raw else raw
                                    onSeek.invoke(fraction)
                                }
                            }
                        } else {
                            Modifier
                        }
                    )
                    .testTag("mini_player_seek_track"),
                contentAlignment = Alignment.BottomStart,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(tokens.borderSubtle),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(animProgress)
                            .height(3.dp)
                            .background(progressBrush),
                    )
                }
            }
        }
    }
}
