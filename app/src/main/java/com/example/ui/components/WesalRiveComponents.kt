package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.example.ui.theme.WesalThemeTokens

/**
 * Lightweight state-driven connectivity emblem reacting live to [isOnline] and [isSyncing]
 * in pure Compose Canvas with zero native runtime bloat.
 */
@Composable
fun WesalRiveConnectivityIndicator(
    isOnline: Boolean,
    isSyncing: Boolean = false,
    size: Dp = 24.dp,
    modifier: Modifier = Modifier,
) {
    val tokens = WesalThemeTokens.colors
    val accent = if (isOnline) tokens.statusSuccess else tokens.statusError
    WesalOrbPulseCanvas(
        coreColor = accent,
        ringColor = accent.copy(alpha = if (isSyncing) 0.72f else 0.36f),
        animated = isSyncing,
        modifier = modifier.size(size),
    )
}

/**
 * Lightweight voice pulse emblem reactive to recording/playback state & live audio intensity
 * in pure Compose Canvas.
 */
@Composable
fun WesalRiveVoicePulse(
    isRecording: Boolean,
    isPlaying: Boolean,
    intensity: Float = 0.5f,
    size: Dp = 28.dp,
    modifier: Modifier = Modifier,
) {
    val tokens = WesalThemeTokens.colors
    val color = when {
        isRecording -> tokens.statusError
        isPlaying -> tokens.accentInk
        else -> tokens.inkSecondary
    }
    val ringAlpha = (0.35f + intensity.coerceIn(0f, 1f) * 0.4f).coerceIn(0.35f, 0.75f)
    WesalOrbPulseCanvas(
        coreColor = color,
        ringColor = color.copy(alpha = ringAlpha),
        animated = isRecording || isPlaying,
        modifier = modifier.size(size),
    )
}

/**
 * Lightweight send-feedback emblem reacting to in-flight sending inside the chat composer.
 */
@Composable
fun WesalRiveSendStateIndicator(
    isSending: Boolean,
    sentNonce: Int,
    size: Dp = 26.dp,
    modifier: Modifier = Modifier,
) {
    val primary = WesalThemeTokens.colors.accentInk
    WesalOrbPulseCanvas(
        coreColor = primary,
        ringColor = primary.copy(alpha = if (sentNonce > 0) 0.65f else 0.45f),
        animated = isSending,
        modifier = modifier.size(size),
    )
}

/**
 * Interactive empty-state / status orb that pulses cleanly in pure Compose Canvas.
 */
@Composable
fun WesalRiveInteractiveEmptyOrb(
    isError: Boolean = false,
    size: Dp = 68.dp,
    modifier: Modifier = Modifier,
) {
    var tapCount by remember { mutableIntStateOf(0) }
    val tokens = WesalThemeTokens.colors
    val primary = if (isError) tokens.statusError else tokens.accentInk
    val secondary = if (isError) tokens.statusError.copy(alpha = 0.35f) else tokens.accentSolid.copy(alpha = 0.55f)

    Box(
        modifier = modifier
            .size(size)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { tapCount++ },
        contentAlignment = Alignment.Center,
    ) {
        WesalOrbPulseCanvas(
            coreColor = primary,
            ringColor = if (tapCount % 2 == 1) primary.copy(alpha = 0.72f) else secondary,
            animated = true,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
private fun WesalOrbPulseCanvas(
    coreColor: Color,
    ringColor: Color,
    animated: Boolean,
    modifier: Modifier = Modifier,
) {
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val reducedMotion = com.example.ui.theme.LocalWesalReducedMotion.current
    val shouldAnimate = animated && !reducedMotion && lifecycleState.isAtLeast(Lifecycle.State.STARTED)
    val scaleState = if (shouldAnimate) {
        val transition = rememberInfiniteTransition(label = "wesal_orb_pulse")
        transition.animateFloat(
            initialValue = 0.88f,
            targetValue = 1.12f,
            animationSpec = infiniteRepeatable(
                animation = tween(950, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "orb_scale",
        )
    } else {
        remember { androidx.compose.runtime.mutableFloatStateOf(1f) }
    }
    Canvas(modifier = modifier) {
        val r = size.minDimension * 0.24f * scaleState.value
        drawCircle(
            color = coreColor.copy(alpha = 0.22f),
            radius = r * 1.55f,
        )
        drawCircle(
            color = ringColor,
            radius = r * 1.38f,
            style = Stroke(width = (size.minDimension * 0.06f).coerceAtLeast(1.5f)),
        )
        drawCircle(
            color = coreColor,
            radius = r * 0.82f,
        )
    }
}
