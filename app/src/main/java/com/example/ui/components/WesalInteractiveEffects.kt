package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.icons.WesalModernIcons
import com.example.ui.theme.LocalWesalReducedMotion
import com.example.ui.theme.WesalDimens
import com.example.ui.theme.WesalMotion
import com.example.ui.theme.WesalThemeMode
import com.example.ui.theme.WesalThemeTokens
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * One-tap animated Moon/Sun toggle button for instant optional Dark/Light switching.
 */
@Composable
fun QuickDarkModeToggleButton(
    isDark: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String = "quick_theme_toggle_button",
) {
    val tokens = WesalThemeTokens.colors
    val haptics = LocalHapticFeedback.current
    val reducedMotion = LocalWesalReducedMotion.current
    val rotation by animateFloatAsState(
        targetValue = if (isDark) 180f else 0f,
        animationSpec = if (reducedMotion) snap() else spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "quickThemeIconRotation",
    )
    val tint by animateColorAsState(
        targetValue = if (isDark) tokens.accentInk else tokens.inkSecondary,
        animationSpec = if (reducedMotion) snap() else WesalMotion.fastTween(),
        label = "quickThemeIconTint",
    )

    IconButton(
        onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onToggle()
        },
        modifier = modifier
            .size(WesalDimens.TouchMin)
            .testTag(testTag),
    ) {
        Icon(
            imageVector = if (isDark) WesalModernIcons.SunLight else WesalModernIcons.MoonNight,
            contentDescription = if (isDark) "التبديل للوضع النهاري" else "التبديل للوضع الليلي",
            tint = tint,
            modifier = Modifier
                .size(21.dp)
                .graphicsLayer { rotationZ = rotation },
        )
    }
}

/**
 * Three-option interactive theme mode selector (Light / Auto / Dark) with sliding spring indicator.
 */
@Composable
fun ThemeModeSegmentedBar(
    selectedMode: WesalThemeMode,
    onSelectMode: (WesalThemeMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = WesalThemeTokens.colors
    val haptics = LocalHapticFeedback.current
    val modes = remember {
        listOf(
            WesalThemeMode.LIGHT,
            WesalThemeMode.AUTO,
            WesalThemeMode.DARK,
        )
    }
    val selectedIndex = modes.indexOf(selectedMode).coerceAtLeast(1)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "وضع الإضاءة (الوضع الليلي)",
                style = MaterialTheme.typography.labelLarge,
                color = tokens.inkPrimary,
                fontWeight = FontWeight.SemiBold,
            )
            WesalBadgePill(
                text = selectedMode.displayName,
                icon = when (selectedMode) {
                    WesalThemeMode.LIGHT -> WesalModernIcons.SunLight
                    WesalThemeMode.AUTO -> WesalModernIcons.AutoThemeMode
                    WesalThemeMode.DARK -> WesalModernIcons.MoonNight
                },
            )
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(WesalDimens.RadiusMd))
                .background(tokens.surfaceInput)
                .border(
                    width = WesalDimens.HairlineWidth,
                    color = tokens.borderHairline,
                    shape = RoundedCornerShape(WesalDimens.RadiusMd),
                )
                .padding(4.dp),
        ) {
            val segmentWidth = maxWidth / modes.size
            val reducedMotion = LocalWesalReducedMotion.current
            val animatedOffset by animateFloatAsState(
                targetValue = selectedIndex.toFloat(),
                animationSpec = if (reducedMotion) snap() else spring(
                    dampingRatio = 0.78f,
                    stiffness = Spring.StiffnessMedium,
                ),
                label = "themeModeIndicatorOffset",
            )

            // Sliding elevated glass indicator
            Box(
                modifier = Modifier
                    .offset {
                        val px = (segmentWidth.toPx() * animatedOffset).roundToInt()
                        IntOffset(px, 0)
                    }
                    .width(segmentWidth)
                    .height(44.dp)
                    .shadow(
                        elevation = WesalDimens.ElevationLow,
                        shape = RoundedCornerShape(WesalDimens.RadiusSm),
                        clip = false,
                        ambientColor = tokens.shadowAmbient,
                        spotColor = tokens.shadowAmbient,
                    )
                    .clip(RoundedCornerShape(WesalDimens.RadiusSm))
                    .background(tokens.surfaceGrouped)
                    .border(
                        width = WesalDimens.HairlineWidth,
                        color = tokens.accentInk.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(WesalDimens.RadiusSm),
                    ),
            )

            Row(modifier = Modifier.fillMaxWidth()) {
                modes.forEach { mode ->
                    val selected = mode == selectedMode
                    val icon = when (mode) {
                        WesalThemeMode.LIGHT -> WesalModernIcons.SunLight
                        WesalThemeMode.AUTO -> WesalModernIcons.AutoThemeMode
                        WesalThemeMode.DARK -> WesalModernIcons.MoonNight
                    }
                    val contentColor by animateColorAsState(
                        targetValue = if (selected) tokens.accentInk else tokens.inkSecondary,
                        animationSpec = WesalMotion.fastTween(),
                        label = "themeSegmentContent_${mode.name}",
                    )
                    val interactionSource = remember(mode) { MutableInteractionSource() }
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 44.dp)
                            .wesalPressScale(interactionSource, pressedScale = WesalMotion.PressScaleCompact)
                            .clip(RoundedCornerShape(WesalDimens.RadiusSm))
                            .clickable(
                                interactionSource = interactionSource,
                                indication = LocalIndication.current,
                                role = Role.Tab,
                                onClick = {
                                    if (!selected) {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                    onSelectMode(mode)
                                },
                            )
                            .padding(horizontal = 6.dp)
                            .testTag("theme_mode_${mode.name.lowercase()}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = mode.displayName,
                            tint = contentColor,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = mode.displayName,
                            style = MaterialTheme.typography.labelMedium,
                            color = contentColor,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Immutable
data class ReactionBurstEvent(
    val id: Long,
    val emoji: String,
    val fromMine: Boolean,
)

private data class BurstParticleSpec(
    val startXFraction: Float,
    val driftPx: Float,
    val risePx: Float,
    val delayMs: Long,
    val peakScale: Float,
    val endRotation: Float,
)

/**
 * Overlay host that launches crisp multi-particle floating emoji bursts whenever a user reacts
 * or double-taps a message inside the chat room.
 */
@Composable
fun FloatingReactionBurstHost(
    bursts: List<ReactionBurstEvent>,
    onBurstFinished: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxSize()) {
        bursts.forEach { burst ->
            ReactionBurstEmitter(
                burst = burst,
                onFinished = { onBurstFinished(burst.id) },
            )
        }
    }
}

@Composable
private fun ReactionBurstEmitter(
    burst: ReactionBurstEvent,
    onFinished: () -> Unit,
) {
    val particles = remember(burst.id) {
        val baseCenter = if (burst.fromMine) 0.72f else 0.28f
        listOf(
            BurstParticleSpec(baseCenter - 0.08f, -44f, 340f, 0L, 1.35f, -18f),
            BurstParticleSpec(baseCenter, 14f, 420f, 35L, 1.55f, 12f),
            BurstParticleSpec(baseCenter + 0.07f, 48f, 310f, 70L, 1.25f, 22f),
            BurstParticleSpec(baseCenter - 0.03f, -24f, 460f, 110L, 1.15f, -10f),
            BurstParticleSpec(baseCenter + 0.04f, 32f, 380f, 145L, 1.30f, 15f),
        )
    }

    val progressList = remember(burst.id) {
        particles.map { Animatable(0f) }
    }

    val reducedMotion = LocalWesalReducedMotion.current
    LaunchedEffect(burst.id, reducedMotion) {
        if (reducedMotion) {
            onFinished()
            return@LaunchedEffect
        }
        coroutineScope {
            particles.forEachIndexed { idx, spec ->
                launch {
                    delay(spec.delayMs)
                    progressList[idx].animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = 820, easing = FastOutSlowInEasing),
                    )
                }
            }
        }
        onFinished()
    }

    if (reducedMotion) return

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val widthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val heightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        particles.forEachIndexed { idx, spec ->
            val anim = progressList[idx]
            Text(
                text = burst.emoji,
                fontSize = 26.sp,
                modifier = Modifier.graphicsLayer {
                    val p = anim.value
                    if (p <= 0f || p >= 1f) {
                        alpha = 0f
                        return@graphicsLayer
                    }
                    val scale = if (p < 0.22f) {
                        (p / 0.22f) * spec.peakScale
                    } else {
                        spec.peakScale * (1f - ((p - 0.22f) / 0.78f) * 0.25f)
                    }
                    val particleAlpha = when {
                        p < 0.14f -> p / 0.14f
                        p > 0.65f -> (1f - (p - 0.65f) / 0.35f).coerceIn(0f, 1f)
                        else -> 1f
                    }
                    val sway = sin(p * PI * 2.2).toFloat() * 18f
                    translationX = widthPx * spec.startXFraction + spec.driftPx * p + sway
                    translationY = heightPx * 0.78f - spec.risePx * p
                    scaleX = scale
                    scaleY = scale
                    rotationZ = spec.endRotation * p
                    alpha = particleAlpha
                },
            )
        }
    }
}
