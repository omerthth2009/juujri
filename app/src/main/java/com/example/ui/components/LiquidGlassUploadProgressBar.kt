package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.example.data.media.MediaUploadProgress
import com.example.ui.theme.WesalThemeTokens
import kotlin.math.PI
import kotlin.math.sin

/**
 * Sleek translucent liquid glass-tube horizontal progress bar.
 * - Determinate mode: spring-smooths exact [MediaUploadProgress.fraction] (real bytesTransferred / totalBytes)
 *   with a delicate liquid specular wave and top glass glare inside the capsule.
 * - Indeterminate mode: when [isIndeterminate] is true (signed-URL handshake, unknown content length,
 *   or server confirmation), sweeps a soft translucent capsule pill honestly instead of faking percentages.
 * - Lifecycle-aware: continuous shimmer/wave animations pause automatically when lifecycle drops below STARTED.
 */
@Composable
fun LiquidGlassUploadProgressBar(
    progress: Float,
    isIndeterminate: Boolean,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
    height: Dp = 10.dp,
    accentColor: Color = WesalThemeTokens.colors.accentSolid,
    glowColor: Color = WesalThemeTokens.colors.accentInk,
) {
    val tokens = WesalThemeTokens.colors
    val layoutDirection = LocalLayoutDirection.current
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val isLifecycleActive = lifecycleState.isAtLeast(Lifecycle.State.STARTED)

    val safeTarget = progress.coerceIn(0f, 1f)
    val animatedFraction by animateFloatAsState(
        targetValue = safeTarget,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "liquidGlassUploadFraction",
    )

    val reducedMotion = com.example.ui.theme.LocalWesalReducedMotion.current
    val sweepPhase by if (isLifecycleActive && !reducedMotion && (isIndeterminate || safeTarget in 0.001f..0.999f)) {
        val transition = rememberInfiniteTransition(label = "liquidGlassWaveSweep")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1500, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "liquidGlassSweepPhase",
        )
    } else {
        remember { mutableFloatStateOf(0.25f) }
    }

    val barShape = RoundedCornerShape(50)
    val fillPrimary = if (isError) tokens.statusError else accentColor
    val fillHighlight = if (isError) tokens.statusError.copy(alpha = 0.72f) else glowColor
    val trackBase = tokens.surfaceInput.copy(alpha = if (tokens.isDark) 0.68f else 0.84f)
    val glassRim = tokens.borderHairline.copy(alpha = if (tokens.isDark) 0.55f else 0.75f)
    val topGlare = Color.White.copy(alpha = if (tokens.isDark) 0.24f else 0.42f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(barShape)
            .border(width = 0.8.dp, color = glassRim, shape = barShape)
            .semantics {
                progressBarRangeInfo = if (isIndeterminate) {
                    ProgressBarRangeInfo.Indeterminate
                } else {
                    ProgressBarRangeInfo(current = safeTarget, range = 0f..1f)
                }
            },
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val w = size.width
                    val h = size.height
                    val radiusPx = (h / 2f).coerceAtLeast(1f)
                    val corner = CornerRadius(radiusPx, radiusPx)
                    val tubePath = Path().apply {
                        if (w > 0f && h > 0f) {
                            addRoundRect(
                                androidx.compose.ui.geometry.RoundRect(
                                    left = 0f,
                                    top = 0f,
                                    right = w,
                                    bottom = h,
                                    cornerRadius = corner,
                                )
                            )
                        }
                    }
                    val glareBrush = Brush.verticalGradient(
                        colors = listOf(topGlare, Color.Transparent),
                        startY = 0f,
                        endY = (h * 0.48f).coerceAtLeast(1f),
                    )
                    val determinateColors = listOf(fillPrimary, fillHighlight)
                    val indeterminateColors = listOf(
                        fillPrimary.copy(alpha = 0.15f),
                        fillPrimary,
                        fillHighlight,
                        fillPrimary.copy(alpha = 0.15f),
                    )
                    onDrawBehind {
                        if (w <= 0f || h <= 0f) return@onDrawBehind

                        // 1) Translucent glass tube base
                        drawRoundRect(
                            color = trackBase,
                            topLeft = Offset.Zero,
                            size = size,
                            cornerRadius = corner,
                        )

                        clipPath(tubePath) {
                            if (isIndeterminate) {
                                val pillW = (w * 0.34f).coerceAtLeast(h * 1.6f)
                                val travel = w + pillW
                                val rawStart = -pillW + travel * sweepPhase
                                val pillLeft = if (layoutDirection == LayoutDirection.Rtl) {
                                    w - rawStart - pillW
                                } else {
                                    rawStart
                                }
                                val pillBrush = Brush.horizontalGradient(
                                    colors = indeterminateColors,
                                    startX = pillLeft,
                                    endX = pillLeft + pillW,
                                )
                                drawRoundRect(
                                    brush = pillBrush,
                                    topLeft = Offset(pillLeft, 0f),
                                    size = Size(pillW, h),
                                    cornerRadius = corner,
                                )
                            } else {
                                val fillW = (w * animatedFraction).coerceIn(0f, w)
                                if (fillW > 0.5f) {
                                    val fillLeft = if (layoutDirection == LayoutDirection.Rtl) w - fillW else 0f
                                    val liquidBrush = Brush.horizontalGradient(
                                        colors = determinateColors,
                                        startX = fillLeft,
                                        endX = fillLeft + fillW.coerceAtLeast(1f),
                                    )
                                    drawRoundRect(
                                        brush = liquidBrush,
                                        topLeft = Offset(fillLeft, 0f),
                                        size = Size(fillW, h),
                                        cornerRadius = corner,
                                    )

                                    // Subtle animated liquid meniscus highlight inside the filled capsule
                                    val shimmerW = (fillW * 0.36f).coerceIn(h, w * 0.32f)
                                    val shimmerTravel = fillW + shimmerW
                                    val shimmerStart = fillLeft - shimmerW + shimmerTravel * sweepPhase
                                    val shimmerAlpha = 0.28f + 0.08f * sin(sweepPhase * 2.0 * PI).toFloat()
                                    drawRect(
                                        brush = Brush.horizontalGradient(
                                            colors = listOf(
                                                Color.Transparent,
                                                Color.White.copy(alpha = shimmerAlpha.coerceIn(0.12f, 0.38f)),
                                                Color.Transparent,
                                            ),
                                            startX = shimmerStart,
                                            endX = shimmerStart + shimmerW,
                                        ),
                                        topLeft = Offset(fillLeft, 0f),
                                        size = Size(fillW, h),
                                    )
                                }
                            }

                            // 2) Crisp glass-tube top specular rim line
                            drawRect(
                                brush = glareBrush,
                                topLeft = Offset.Zero,
                                size = Size(w, h * 0.48f),
                            )
                        }
                    }
                },
        )
    }
}

fun MediaUploadProgress.formattedHeaderLabel(): String {
    if (isIndeterminate) return phaseLabel
    val pct = (fraction.coerceIn(0f, 1f) * 100f).toInt().coerceIn(0, 100)
    return "$phaseLabel ($pct%)"
}
