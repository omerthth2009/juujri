package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.example.data.media.MediaCompressor
import com.example.data.model.AvatarFramePreset
import com.example.ui.theme.AvatarPalette
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.example.ui.theme.LocalWesalColors
import com.example.ui.theme.LocalWesalReducedMotion
import com.example.ui.theme.WallpaperPreset
import com.example.ui.theme.WesalDimens
import com.example.ui.theme.WesalMotion
import com.example.ui.theme.WesalThemeTokens
import android.content.Context
import com.example.R
import com.example.core.i18n.AppLocaleHelper
import com.google.firebase.Timestamp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Reusable Aurora Glass Jetpack Compose UI components and tactile interaction modifiers.
 *
 * Package `com.example.ui.components` provides accessible avatars, glass surfaces, banners,
 * message media renderers, and interactive visual effects built atop `com.example.ui.theme`.
 */
fun Modifier.wesalPressScale(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = WesalMotion.PressScaleButton,
): Modifier = composed {
    val reducedMotion = LocalWesalReducedMotion.current
    if (reducedMotion) return@composed this
    val isPressed by interactionSource.collectIsPressedAsState()
    val scaleState = animateFloatAsState(
        targetValue = if (isPressed) pressedScale else 1f,
        animationSpec = WesalMotion.tactileSpring(),
        label = "wesalPressScale",
    )
    this.graphicsLayer {
        val s = scaleState.value
        scaleX = s
        scaleY = s
    }
}

fun Modifier.wesalInteractiveTilt(
    maxTiltDegrees: Float = 4f,
    pressScale: Float = WesalMotion.PressScaleSubtle,
): Modifier = composed {
    val interactionSource = remember { MutableInteractionSource() }
    this.wesalPressScale(interactionSource = interactionSource, pressedScale = pressScale)
}

@Composable
fun AuroraGlassBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val tokens = WesalThemeTokens.colors
    val glass = LocalWesalColors.current
    val baseColor = tokens.canvasBase
    val isDark = tokens.isDark

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(baseColor),
    ) {
        WesalMirageAuroraLayer(
            primaryGlow = glass.orbViolet.copy(alpha = if (isDark) 0.78f else 0.90f),
            secondaryGlow = glass.orbBlue.copy(alpha = if (isDark) 0.68f else 0.85f),
            tertiaryGlow = baseColor,
            intensity = if (isDark) 0.74f else 0.85f,
            modifier = Modifier.matchParentSize(),
        )
        content()
    }
}

@Composable
fun FrostedGlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(WesalDimens.RadiusLg),
    containerColor: Color = WesalThemeTokens.colors.surfaceGrouped,
    borderHighlight: Boolean = true,
    elevation: Dp = WesalDimens.ElevationNone,
    enableBackdropBlur: Boolean = false,
    blurRadius: Int = 16,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val tokens = WesalThemeTokens.colors
    val interactionSource = remember { MutableInteractionSource() }
    val borderBrush = remember(borderHighlight, tokens.borderHairline, tokens.borderSubtle) {
        if (borderHighlight) {
            Brush.verticalGradient(
                colors = listOf(
                    tokens.borderHairline,
                    tokens.borderSubtle,
                )
            )
        } else {
            val subtle = tokens.borderSubtle.copy(alpha = 0.7f)
            Brush.verticalGradient(colors = listOf(subtle, subtle))
        }
    }
    val topSheenColor = tokens.rimHighlight
    val shadowMod = if (elevation > 0.dp) {
        Modifier.shadow(
            elevation = elevation,
            shape = shape,
            clip = false,
            ambientColor = tokens.shadowAmbient,
            spotColor = tokens.shadowAmbient,
        )
    } else {
        Modifier
    }
    val pressMod = if (onClick != null) {
        Modifier.wesalPressScale(interactionSource = interactionSource, pressedScale = WesalMotion.PressScaleSubtle)
    } else {
        Modifier
    }
    val outerMod = modifier
        .then(pressMod)
        .then(shadowMod)
        .clip(shape)
        .border(BorderStroke(WesalDimens.HairlineWidth, borderBrush), shape)
        .then(
            if (onClick != null) {
                Modifier.clickable(
                    interactionSource = interactionSource,
                    indication = LocalIndication.current,
                    onClick = onClick,
                )
            } else {
                Modifier
            }
        )

    CompositionLocalProvider(LocalContentColor provides tokens.inkPrimary) {
        Box(modifier = outerMod) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .then(
                        if (enableBackdropBlur) {
                            Modifier.wesalBackdropBlur(radius = blurRadius, tintColor = containerColor.copy(alpha = 0.72f))
                        } else {
                            Modifier
                        }
                    )
                    .background(if (enableBackdropBlur) containerColor.copy(alpha = 0.78f) else containerColor)
                    .drawWithCache {
                        val sheenBrush = Brush.verticalGradient(
                            colors = listOf(topSheenColor, Color.Transparent),
                            endY = (size.height * 0.35f).coerceAtLeast(1f),
                        )
                        onDrawBehind {
                            drawRect(sheenBrush)
                        }
                    },
            )
            content()
        }
    }
}

@Composable
fun GlassIconContainer(
    icon: ImageVector,
    tint: Color = WesalThemeTokens.colors.accentInk,
    backgroundColor: Color = tint.copy(alpha = 0.12f),
    containerSize: Dp = 38.dp,
    iconSize: Dp = 20.dp,
    shape: Shape = RoundedCornerShape(WesalDimens.RadiusSm),
    contentDescription: String? = null,
    modifier: Modifier = Modifier,
) {
    val tokens = WesalThemeTokens.colors
    Box(
        modifier = modifier
            .size(containerSize)
            .clip(shape)
            .background(backgroundColor)
            .border(
                width = WesalDimens.HairlineWidth,
                color = tint.copy(alpha = if (tokens.isDark) 0.22f else 0.16f),
                shape = shape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(iconSize),
        )
    }
}

@Composable
fun GlassGradientButton(
    text: String,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    WesalPrimaryButton(
        text = text,
        icon = icon,
        enabled = enabled,
        onClick = onClick,
        modifier = modifier,
    )
}

data class DockTabItem(
    val title: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val badgeCount: Int = 0,
    val testTag: String,
)

@Composable
fun FloatingGlassBottomDock(
    items: List<DockTabItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = WesalThemeTokens.colors
    val haptic = LocalHapticFeedback.current
    val dockShape = RoundedCornerShape(28.dp)
    val dockContainerColor = tokens.surfaceBase.copy(alpha = if (tokens.isDark) 0.78f else 0.78f)
    val rimHighlight = tokens.rimHighlight
    val borderBrush = remember(tokens.borderHairline, tokens.isDark) {
        Brush.verticalGradient(
            colors = listOf(
                if (tokens.isDark) Color.White.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.92f),
                tokens.borderHairline.copy(alpha = 0.85f),
            )
        )
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
            .padding(horizontal = 14.dp)
            .padding(bottom = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 560.dp)
                .shadow(
                    elevation = 14.dp,
                    shape = dockShape,
                    clip = false,
                    ambientColor = tokens.shadowAmbient,
                    spotColor = tokens.shadowAmbient,
                )
                .clip(dockShape)
                .border(BorderStroke(1.dp, borderBrush), dockShape),
        ) {
            val hasLiveBlur = LocalWesalSky.current != null && !LocalWesalInsideSkySource.current && isWesalNativeGpuSafe()
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .wesalBackdropBlur(radius = 24, tintColor = dockContainerColor)
                    .then(if (hasLiveBlur) Modifier else Modifier.background(dockContainerColor))
                    .drawWithCache {
                        val sheen = Brush.verticalGradient(
                            colors = listOf(rimHighlight, Color.Transparent),
                            endY = 24.dp.toPx(),
                        )
                        onDrawBehind {
                            drawRect(sheen)
                        }
                    },
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = WesalDimens.BottomBarHeight)
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                items.forEachIndexed { index, item ->
                    GlassNavDockItem(
                        label = item.title,
                        icon = if (selectedIndex == index) item.selectedIcon else item.unselectedIcon,
                        selected = selectedIndex == index,
                        badgeCount = item.badgeCount,
                        barBg = tokens.surfaceBase,
                        onClick = {
                            if (selectedIndex != index) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            onSelect(index)
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag(item.testTag),
                    )
                }
            }
        }
    }
}

@Composable
fun GlassNavDockItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    badgeCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    barBg: Color = WesalThemeTokens.colors.surfaceBase,
) {
    val tokens = WesalThemeTokens.colors
    val interactionSource = remember { MutableInteractionSource() }
    val indicatorColor by animateColorAsState(
        targetValue = if (selected) tokens.accentSoft else Color.Transparent,
        animationSpec = WesalMotion.fastTween(),
        label = "dockIndicatorBg",
    )
    val indicatorBorderColor by animateColorAsState(
        targetValue = if (selected) tokens.accentInk.copy(alpha = 0.32f) else Color.Transparent,
        animationSpec = WesalMotion.fastTween(),
        label = "dockIndicatorBorder",
    )
    val indicatorWidth by animateDpAsState(
        targetValue = if (selected) 56.dp else 28.dp,
        animationSpec = WesalMotion.tactileSpring(),
        label = "dockIndicatorWidth",
    )
    val iconScale by animateFloatAsState(
        targetValue = if (selected) 1.07f else 1f,
        animationSpec = WesalMotion.tactileSpring(),
        label = "dockIconScale",
    )
    val itemLiftY by animateFloatAsState(
        targetValue = if (selected) -2f else 0f,
        animationSpec = WesalMotion.tactileSpring(),
        label = "dockLiftY",
    )
    val iconColor by animateColorAsState(
        targetValue = if (selected) tokens.accentInk else tokens.inkSecondary,
        animationSpec = WesalMotion.fastTween(),
        label = "dockIconTint",
    )
    val labelColor by animateColorAsState(
        targetValue = if (selected) tokens.accentInk else tokens.inkMuted,
        animationSpec = WesalMotion.fastTween(),
        label = "dockLabelTint",
    )

    Column(
        modifier = modifier
            .defaultMinSize(minHeight = WesalDimens.TouchMin)
            .wesalPressScale(interactionSource = interactionSource, pressedScale = WesalMotion.PressScaleCompact)
            .clip(RoundedCornerShape(WesalDimens.RadiusMd))
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = onClick,
            )
            .padding(vertical = 4.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .width(56.dp)
                .height(28.dp)
                .graphicsLayer { translationY = itemLiftY },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .width(indicatorWidth)
                    .height(28.dp)
                    .clip(CircleShape)
                    .background(indicatorColor)
                    .border(WesalDimens.HairlineWidth, indicatorBorderColor, CircleShape),
            )
            BadgedBox(
                badge = {
                    if (badgeCount > 0) {
                        Badge(
                            containerColor = tokens.accentSolid,
                            contentColor = tokens.onAccentSolid,
                            modifier = Modifier.border(1.5.dp, barBg, CircleShape),
                        ) {
                            Text(
                                text = if (badgeCount > 99) "99+" else badgeCount.toString(),
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                },
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = iconColor,
                    modifier = Modifier
                        .size(WesalDimens.IconLg)
                        .graphicsLayer {
                            scaleX = iconScale
                            scaleY = iconScale
                        },
                )
            }
        }
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = labelColor,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun WesalAvatar(
    name: String,
    colorIndex: Int = abs(name.hashCode()) % AvatarPalette.size,
    size: Dp = WesalDimens.AvatarRow,
    online: Boolean = false,
    isGroup: Boolean = false,
    isSavedMessages: Boolean = false,
    photoBase64: String? = null,
    modifier: Modifier = Modifier,
    framePreset: AvatarFramePreset = AvatarFramePreset.CLASSIC,
    frameGapColor: Color? = null,
    photoUrl: String? = null,
) {
    val tokens = WesalThemeTokens.colors
    val primaryColor = if (isSavedMessages) tokens.accentSolid else AvatarPalette[abs(colorIndex) % AvatarPalette.size]
    val secondaryColor = if (isSavedMessages) MaterialTheme.colorScheme.tertiary else AvatarPalette[(abs(colorIndex) + 3) % AvatarPalette.size]
    val initials = rememberInitials(name, isGroup)
    val resolvedGapColor = frameGapColor ?: tokens.surfaceBase
    val hasCustomFrame = !isSavedMessages && framePreset != AvatarFramePreset.CLASSIC
    val outerRingWidth = if (hasCustomFrame) (size.value * 0.056f).dp.coerceIn(2.dp, 4.dp) else 0.8.dp
    val innerGapWidth = if (hasCustomFrame) (size.value * 0.028f).dp.coerceIn(1.2.dp, 2.2.dp) else 0.dp
    val avatarDecodeMaxPx = (size.value * 3f).roundToInt().coerceIn(96, 512)
    val avatarBitmap by androidx.compose.runtime.produceState(
        initialValue = if (isSavedMessages) null else MediaCompressor.getCachedBitmap(photoBase64, avatarDecodeMaxPx),
        key1 = photoBase64,
        key2 = isSavedMessages,
        key3 = avatarDecodeMaxPx,
    ) {
        value = if (isSavedMessages || photoBase64.isNullOrBlank()) {
            null
        } else {
            MediaCompressor.decodeBase64ToBitmapAsync(photoBase64, avatarDecodeMaxPx)
        }
    }

    val frameBrush = remember(hasCustomFrame, framePreset, tokens.borderHairline) {
        if (hasCustomFrame) {
            Brush.sweepGradient(
                colors = listOf(
                    Color(framePreset.startColorLong),
                    Color(framePreset.endColorLong),
                    Color(framePreset.startColorLong).copy(alpha = 0.88f),
                    Color(framePreset.endColorLong),
                    Color(framePreset.startColorLong),
                )
            )
        } else {
            val rim = tokens.borderHairline
            Brush.linearGradient(colors = listOf(rim, rim))
        }
    }

    val avatarBgBrush = remember(primaryColor, secondaryColor) {
        Brush.linearGradient(
            colors = listOf(primaryColor, secondaryColor.copy(alpha = 0.92f))
        )
    }

    val avatarShadowMod = if (hasCustomFrame || size >= 52.dp) {
        Modifier.shadow(
            elevation = if (hasCustomFrame) 4.dp else 2.dp,
            shape = CircleShape,
            clip = false,
            ambientColor = tokens.shadowAmbient,
            spotColor = tokens.shadowAmbient,
        )
    } else {
        Modifier
    }

    Box(modifier = modifier.size(size)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(avatarShadowMod)
                .clip(CircleShape)
                .border(outerRingWidth, frameBrush, CircleShape)
                .then(
                    if (hasCustomFrame) {
                        Modifier
                            .padding(outerRingWidth)
                            .clip(CircleShape)
                            .background(resolvedGapColor)
                            .padding(innerGapWidth)
                    } else {
                        Modifier
                    }
                )
                .clip(CircleShape)
                .background(avatarBgBrush),
            contentAlignment = Alignment.Center,
        ) {
            val bmp = avatarBitmap
            val cleanPhotoUrl = photoUrl?.trim()?.takeIf {
                it.startsWith("https://", ignoreCase = true) ||
                    it.startsWith("http://", ignoreCase = true)
            }
            val fallbackContent: @Composable () -> Unit = {
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else if (isGroup && name.isBlank()) {
                    Icon(
                        imageVector = Icons.Rounded.Group,
                        contentDescription = "مجموعة",
                        tint = tokens.onAccentSolid,
                        modifier = Modifier.size(size * 0.46f),
                    )
                } else {
                    Text(
                        text = initials,
                        color = tokens.onAccentSolid,
                        style = when {
                            size >= 72.dp -> MaterialTheme.typography.headlineSmall
                            size >= 52.dp -> MaterialTheme.typography.titleLarge
                            else -> MaterialTheme.typography.titleMedium
                        },
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            if (isSavedMessages) {
                Icon(
                    imageVector = Icons.Rounded.Bookmark,
                    contentDescription = "الرسائل المحفوظة",
                    tint = tokens.onAccentSolid,
                    modifier = Modifier.size(size * 0.46f),
                )
            } else if (cleanPhotoUrl != null) {
                val context = LocalContext.current
                val reducedMotion = LocalWesalReducedMotion.current
                SubcomposeAsyncImage(
                    model = remember(cleanPhotoUrl, avatarDecodeMaxPx, reducedMotion) {
                        ImageRequest.Builder(context)
                            .data(cleanPhotoUrl)
                            .size(avatarDecodeMaxPx)
                            .crossfade(!reducedMotion)
                            .build()
                    },
                    contentDescription = name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    loading = { fallbackContent() },
                    error = { fallbackContent() },
                )
            } else {
                fallbackContent()
            }
            if (hasCustomFrame || size > 46.dp) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .drawWithCache {
                            val canvasSize = this@drawWithCache.size
                            val sheen = Brush.radialGradient(
                                colors = listOf(tokens.rimHighlight, Color.Transparent),
                                center = Offset(canvasSize.width * 0.28f, canvasSize.height * 0.22f),
                                radius = canvasSize.maxDimension * 0.65f,
                            )
                            onDrawWithContent {
                                drawContent()
                                drawRect(sheen)
                            }
                        }
                )
            }
        }
        if (online && !isSavedMessages) {
            val dotSize = (size.value * 0.25f).dp.coerceIn(10.dp, 14.dp)
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(dotSize)
                    .clip(CircleShape)
                    .background(tokens.statusSuccess)
                    .border(2.dp, resolvedGapColor, CircleShape)
            )
        }
    }
}

private fun rememberInitials(name: String, isGroup: Boolean): String {
    val clean = name.trim()
    if (clean.isEmpty()) return if (isGroup) "م" else "و"
    val parts = clean.split(Regex("\\s+")).filter { it.isNotBlank() }
    return if (parts.size >= 2) {
        "${parts[0].first()}${parts[1].first()}"
    } else {
        clean.take(2)
    }
}

@Composable
fun SegmentedStatusRing(
    segmentCount: Int,
    hasUnseen: Boolean,
    size: Dp = 60.dp,
    content: @Composable () -> Unit,
) {
    val tokens = WesalThemeTokens.colors
    val count = segmentCount.coerceAtLeast(1)
    val unseenColor = tokens.accentInk
    val unseenSecondary = MaterialTheme.colorScheme.tertiary
    val mutedRing = tokens.inkMuted.copy(alpha = 0.48f)
    val unseenBrush = remember(unseenColor, unseenSecondary) {
        Brush.sweepGradient(
            colors = listOf(unseenColor, unseenSecondary, unseenColor)
        )
    }
    val seenBrush = remember(mutedRing) {
        Brush.sweepGradient(
            colors = listOf(mutedRing, mutedRing)
        )
    }

    Box(
        modifier = Modifier.size(size),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(
            modifier = Modifier.fillMaxSize(),
        ) {
            val strokePx = 2.4.dp.toPx()
            val gapDegrees = if (count == 1) 0f else 10f
            val sweepPerSegment = (360f - count * gapDegrees) / count
            for (i in 0 until count) {
                val startAngle = -90f + i * (sweepPerSegment + gapDegrees)
                drawArc(
                    brush = if (hasUnseen) unseenBrush else seenBrush,
                    startAngle = startAngle,
                    sweepAngle = sweepPerSegment,
                    useCenter = false,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round),
                )
            }
        }
        Box(modifier = Modifier.size(size - 8.dp), contentAlignment = Alignment.Center) {
            content()
        }
    }
}

@Composable
fun ChatAuroraWallpaper(
    preset: WallpaperPreset = LocalWesalColors.current.wallpaperPreset,
    modifier: Modifier = Modifier,
) {
    val tokens = WesalThemeTokens.colors
    val glass = LocalWesalColors.current
    val primaryBase = if (tokens.isDark && !preset.isDarkWallpaper) preset.darkPrimaryTint else preset.primaryTint
    val secondaryBase = if (tokens.isDark && !preset.isDarkWallpaper) preset.darkSecondaryTint else preset.secondaryTint
    val accentOrb1 = if (preset.isDarkWallpaper && !tokens.isDark) {
        com.example.ui.theme.AppAccentPalette.SOFT_DARK_GLASS.orbViolet
    } else {
        glass.orbViolet
    }
    val accentOrb2 = if (preset.isDarkWallpaper && !tokens.isDark) {
        com.example.ui.theme.AppAccentPalette.SOFT_DARK_GLASS.orbBlue
    } else {
        glass.orbBlue
    }
    val glowAlpha = if (tokens.isDark) {
        (preset.patternAlpha * 5.2f).coerceIn(0.24f, 0.48f)
    } else {
        (preset.patternAlpha * 4.5f).coerceIn(0.20f, 0.42f)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                val bgGrad = Brush.linearGradient(
                    colors = listOf(primaryBase, secondaryBase, primaryBase),
                    start = Offset.Zero,
                    end = Offset(size.width, size.height),
                )
                val radial1 = Brush.radialGradient(
                    colors = listOf(accentOrb1.copy(alpha = glowAlpha), Color.Transparent),
                    center = Offset(size.width * 0.85f, size.height * 0.14f),
                    radius = size.maxDimension * 0.56f,
                )
                val radial2 = Brush.radialGradient(
                    colors = listOf(accentOrb2.copy(alpha = glowAlpha * 0.8f), Color.Transparent),
                    center = Offset(size.width * 0.15f, size.height * 0.86f),
                    radius = size.maxDimension * 0.52f,
                )
                onDrawBehind {
                    drawRect(bgGrad)
                    drawRect(radial1)
                    drawRect(radial2)
                }
            },
    )
}

@Composable
fun AnimatedTypingDots(
    color: Color = WesalThemeTokens.colors.accentInk,
    modifier: Modifier = Modifier,
) {
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val reducedMotion = LocalWesalReducedMotion.current
    val shouldAnimate = lifecycleState.isAtLeast(Lifecycle.State.STARTED) && !reducedMotion
    val dotOffsets = if (shouldAnimate) {
        val transition = rememberInfiniteTransition(label = "typingDots")
        List(3) { index ->
            transition.animateFloat(
                initialValue = 0f,
                targetValue = -3.2f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 460, delayMillis = index * 130, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse,
                ),
                label = "dot$index",
            )
        }
    } else {
        remember { List(3) { mutableFloatStateOf(0f) } }
    }
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        dotOffsets.forEach { offsetState ->
            Box(
                modifier = Modifier
                    .size(4.5.dp)
                    .graphicsLayer { translationY = offsetState.value }
                    .clip(CircleShape)
                    .background(color)
            )
        }
    }
}

@Composable
fun WaveformBars(
    amplitudes: List<Long>,
    progress: Float,
    activeColor: Color,
    inactiveColor: Color,
    modifier: Modifier = Modifier,
    isPlaying: Boolean = false,
    height: Dp = 24.dp,
    maxBarHeightDp: Float = 20f,
    showThumb: Boolean = false,
    thumbColor: Color = activeColor,
    thumbRimColor: Color = Color.Transparent,
    onSeek: ((Float) -> Unit)? = null,
    onScrubStart: (() -> Unit)? = null,
    onScrubEnd: ((Float) -> Unit)? = null,
) {
    val bars = remember(amplitudes) {
        val targetCount = 30
        when {
            amplitudes.isEmpty() -> List(targetCount) { idx ->
                listOf(18L, 34L, 62L, 48L, 80L, 54L, 28L, 70L, 88L, 44L)[idx % 10]
            }
            amplitudes.size == targetCount -> amplitudes.map { it.coerceIn(10L, 100L) }
            amplitudes.size == 1 -> List(targetCount) { amplitudes.first().coerceIn(10L, 100L) }
            else -> List(targetCount) { idx ->
                val scaled = idx.toFloat() * amplitudes.lastIndex.toFloat() / (targetCount - 1).toFloat()
                val pos = kotlin.math.round(scaled).toInt().coerceIn(0, amplitudes.lastIndex)
                amplitudes[pos].coerceIn(10L, 100L)
            }
        }
    }
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(progress.coerceIn(0f, 1f)) }
    val clampedProgress = progress.coerceIn(0f, 1f)
    val animatedPlayhead by animateFloatAsState(
        targetValue = if (isDragging) dragFraction else clampedProgress,
        animationSpec = tween(durationMillis = if (isDragging) 0 else 55, easing = LinearEasing),
        label = "waveformPlayhead",
    )
    val effectiveProgress = if (isDragging) dragFraction else animatedPlayhead
    val thumbScale by animateFloatAsState(
        targetValue = if (isDragging) 1.32f else 1f,
        animationSpec = WesalMotion.tactileSpring(),
        label = "waveformThumbScale",
    )

    val latestOnSeek by rememberUpdatedState(onSeek)
    val latestOnScrubStart by rememberUpdatedState(onScrubStart)
    val latestOnScrubEnd by rememberUpdatedState(onScrubEnd)

    val interactiveHeight = if (onSeek != null && height < 30.dp) 30.dp else height
    val seekModifier = if (onSeek != null) {
        Modifier
            .semantics(mergeDescendants = true) {
                contentDescription = "مؤشر البصمة الصوتية"
                progressBarRangeInfo = ProgressBarRangeInfo(effectiveProgress, 0f..1f)
            }
            .pointerInput(isRtl) {
                detectTapGestures { offset ->
                    val w = size.width.toFloat().coerceAtLeast(1f)
                    val raw = (offset.x / w).coerceIn(0f, 1f)
                    val target = if (isRtl) 1f - raw else raw
                    dragFraction = target
                    latestOnScrubStart?.invoke()
                    latestOnSeek?.invoke(target)
                    latestOnScrubEnd?.invoke(target)
                }
            }
            .pointerInput(isRtl) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        isDragging = true
                        latestOnScrubStart?.invoke()
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        val raw = (offset.x / w).coerceIn(0f, 1f)
                        val target = if (isRtl) 1f - raw else raw
                        dragFraction = target
                        latestOnSeek?.invoke(target)
                    },
                    onDragEnd = {
                        val finalTarget = dragFraction
                        isDragging = false
                        latestOnScrubEnd?.invoke(finalTarget)
                    },
                    onDragCancel = {
                        val finalTarget = dragFraction
                        isDragging = false
                        latestOnScrubEnd?.invoke(finalTarget)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        val raw = (change.position.x / w).coerceIn(0f, 1f)
                        val target = if (isRtl) 1f - raw else raw
                        dragFraction = target
                        latestOnSeek?.invoke(target)
                    },
                )
            }
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .defaultMinSize(minWidth = 84.dp)
            .height(interactiveHeight)
            .then(seekModifier),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(height),
        ) {
            val count = bars.size.coerceAtLeast(1)
            val thumbPadPx = if (showThumb) 5.5.dp.toPx() else 0f
            val trackWidth = (size.width - thumbPadPx * 2f).coerceAtLeast(1f)
            val gapPx = if (trackWidth < 110.dp.toPx()) 1.5.dp.toPx() else 2.dp.toPx()
            val totalGap = gapPx * (count - 1).coerceAtLeast(0)
            val barWidthPx = ((trackWidth - totalGap) / count.toFloat()).coerceIn(1.5.dp.toPx(), 2.8.dp.toPx())
            val actualStepPx = if (count > 1) ((trackWidth - barWidthPx) / (count - 1).toFloat()).coerceAtLeast(barWidthPx) else 0f
            val radiusPx = barWidthPx * 0.5f
            val maxPx = maxBarHeightDp.dp.toPx().coerceAtMost(size.height - 2.dp.toPx())
            val minBarPx = 3.2.dp.toPx()
            val spanPx = (maxPx - minBarPx).coerceAtLeast(2f)

            for (index in 0 until count) {
                val amp = bars[index]
                val fraction = if (count == 1) 1f else index.toFloat() / (count - 1).toFloat()
                val isActive = effectiveProgress > 0.004f && fraction <= effectiveProgress
                val barH = (minBarPx + ((amp - 8L).coerceIn(0L, 92L) / 92f) * spanPx).coerceIn(minBarPx, maxPx)
                val visualIndex = if (isRtl) (count - 1 - index) else index
                val x = thumbPadPx + visualIndex * actualStepPx
                val y = (size.height - barH) * 0.5f
                drawRoundRect(
                    color = if (isActive) activeColor else inactiveColor,
                    topLeft = Offset(x, y),
                    size = Size(barWidthPx, barH),
                    cornerRadius = CornerRadius(radiusPx, radiusPx),
                )
            }

            if (showThumb) {
                val thumbVisualFraction = if (isRtl) 1f - effectiveProgress else effectiveProgress
                val thumbX = thumbPadPx + thumbVisualFraction * trackWidth
                val thumbY = size.height * 0.5f
                val baseThumbRadius = 4.7.dp.toPx() * thumbScale
                if (isDragging || isPlaying) {
                    drawCircle(
                        color = thumbColor.copy(alpha = if (isDragging) 0.28f else 0.16f),
                        radius = baseThumbRadius * 1.9f,
                        center = Offset(thumbX, thumbY),
                    )
                }
                if (thumbRimColor.alpha > 0.01f) {
                    drawCircle(
                        color = thumbRimColor,
                        radius = baseThumbRadius + 1.2.dp.toPx(),
                        center = Offset(thumbX, thumbY),
                    )
                }
                drawCircle(
                    color = thumbColor,
                    radius = baseThumbRadius,
                    center = Offset(thumbX, thumbY),
                )
            }
        }
    }
}

@Composable
fun EmptyStatePanel(
    icon: ImageVector,
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    actionIcon: ImageVector? = null,
    onActionClick: (() -> Unit)? = null,
    isError: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val tokens = WesalThemeTokens.colors
    val accent = if (isError) tokens.statusError else tokens.accentInk

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 360.dp)
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(
                modifier = Modifier.size(80.dp),
                contentAlignment = Alignment.Center,
            ) {
                WesalRiveInteractiveEmptyOrb(
                    isError = isError,
                    size = 80.dp,
                )
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.14f))
                        .border(WesalDimens.HairlineWidth, accent.copy(alpha = 0.30f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (isError) Icons.Rounded.ErrorOutline else icon,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = tokens.inkPrimary,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = tokens.inkSecondary,
                textAlign = TextAlign.Center,
            )
            if (!actionLabel.isNullOrBlank() && onActionClick != null) {
                Spacer(modifier = Modifier.height(18.dp))
                WesalPrimaryButton(
                    text = actionLabel,
                    icon = actionIcon,
                    onClick = onActionClick,
                )
            }
        }
    }
}

@Composable
fun GlassSkeletonList(
    count: Int = 5,
    modifier: Modifier = Modifier,
) {
    val tokens = WesalThemeTokens.colors
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val reducedMotion = LocalWesalReducedMotion.current
    val shouldAnimate = lifecycleState.isAtLeast(Lifecycle.State.STARTED) && !reducedMotion
    val minAlpha = if (tokens.isDark) 0.12f else 0.08f
    val maxAlpha = if (tokens.isDark) 0.26f else 0.18f
    val shimmerAlphaState = if (shouldAnimate) {
        val transition = rememberInfiniteTransition(label = "skeletonShimmer")
        transition.animateFloat(
            initialValue = minAlpha,
            targetValue = maxAlpha,
            animationSpec = infiniteRepeatable(
                animation = tween(WesalMotion.DurationShimmer, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "skeletonAlpha",
        )
    } else {
        remember(tokens.isDark) { mutableFloatStateOf((minAlpha + maxAlpha) * 0.5f) }
    }
    val baseColor = tokens.inkMuted

    Column(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = (shimmerAlphaState.value * 4.2f).coerceIn(0.35f, 1f) },
    ) {
        repeat(count) { idx ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = WesalDimens.RowHorizontal, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(WesalDimens.AvatarRow)
                        .clip(CircleShape)
                        .background(baseColor.copy(alpha = 0.22f))
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(if (idx % 2 == 0) 0.42f else 0.56f)
                            .height(13.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(baseColor.copy(alpha = 0.22f))
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.78f)
                            .height(10.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(baseColor.copy(alpha = 0.16f))
                    )
                }
            }
            if (idx < count - 1) {
                WesalListDivider(startIndent = 76.dp, endIndent = 16.dp)
            }
        }
    }
}

private object WesalDateFormatters {
    private class LocaleFormatBundle(val localeTag: String) {
        val locale: Locale = Locale.forLanguageTag(localeTag)
        val timeShort = SimpleDateFormat("hh:mm a", locale)
        val dayMonth = SimpleDateFormat("dd/MM", locale)
        val dateMonth = SimpleDateFormat("d MMMM", locale)
        val dateMonthYear = SimpleDateFormat("d MMMM yyyy", locale)
    }

    private val bundleTl = ThreadLocal<LocaleFormatBundle>()
    private val calNowTl = ThreadLocal.withInitial { Calendar.getInstance() }
    private val calMsgTl = ThreadLocal.withInitial { Calendar.getInstance() }

    private fun bundle(locale: Locale = Locale.getDefault()): LocaleFormatBundle {
        val tag = locale.toLanguageTag().ifBlank { "en" }
        val existing = bundleTl.get()
        if (existing != null && existing.localeTag == tag) return existing
        return LocaleFormatBundle(tag).also { bundleTl.set(it) }
    }

    fun formatTimeShort(date: java.util.Date, locale: Locale = Locale.getDefault()): String =
        bundle(locale).timeShort.format(date)

    fun formatDayMonth(date: java.util.Date, locale: Locale = Locale.getDefault()): String =
        bundle(locale).dayMonth.format(date)

    fun formatDateMonth(date: java.util.Date, locale: Locale = Locale.getDefault()): String =
        bundle(locale).dateMonth.format(date)

    fun formatDateMonthYear(date: java.util.Date, locale: Locale = Locale.getDefault()): String =
        bundle(locale).dateMonthYear.format(date)

    fun isSameDay(date: java.util.Date): Pair<Boolean, Int> {
        val calNow = calNowTl.get() ?: Calendar.getInstance()
        val calMsg = calMsgTl.get() ?: Calendar.getInstance()
        calNow.timeInMillis = System.currentTimeMillis()
        calMsg.time = date
        val sameYear = calNow.get(Calendar.YEAR) == calMsg.get(Calendar.YEAR)
        val dayDiff = calNow.get(Calendar.DAY_OF_YEAR) - calMsg.get(Calendar.DAY_OF_YEAR)
        return sameYear to dayDiff
    }
}

private fun isArabicLocale(locale: Locale): Boolean =
    locale.language.equals("ar", ignoreCase = true)

fun formatTimeShort(timestamp: Timestamp?, locale: Locale = Locale.getDefault()): String {
    val date = timestamp?.toDate() ?: return ""
    return WesalDateFormatters.formatTimeShort(date, locale)
}

fun formatChatListTime(timestamp: Timestamp?, locale: Locale = Locale.getDefault()): String {
    val date = timestamp?.toDate() ?: return ""
    val (sameYear, dayDiff) = WesalDateFormatters.isSameDay(date)
    return if (sameYear && dayDiff == 0) {
        WesalDateFormatters.formatTimeShort(date, locale)
    } else {
        WesalDateFormatters.formatDayMonth(date, locale)
    }
}

fun formatDateSeparator(timestamp: Timestamp?, context: Context? = null): String {
    val localized = context?.let { AppLocaleHelper.localizedContext(it) }
    val locale = localized?.resources?.configuration?.locales?.get(0) ?: Locale.getDefault()
    val todayLabel = localized?.getString(R.string.date_today)
        ?: if (isArabicLocale(locale)) "اليوم" else "Today"
    val yesterdayLabel = localized?.getString(R.string.date_yesterday)
        ?: if (isArabicLocale(locale)) "أمس" else "Yesterday"
    val date = timestamp?.toDate() ?: return todayLabel
    val (sameYear, dayDiff) = WesalDateFormatters.isSameDay(date)
    return when {
        sameYear && dayDiff == 0 -> todayLabel
        sameYear && dayDiff == 1 -> yesterdayLabel
        sameYear -> WesalDateFormatters.formatDateMonth(date, locale)
        else -> WesalDateFormatters.formatDateMonthYear(date, locale)
    }
}

fun formatLastSeen(online: Boolean, lastSeenAt: Timestamp?, context: Context? = null): String {
    val localized = context?.let { AppLocaleHelper.localizedContext(it) }
    val locale = localized?.resources?.configuration?.locales?.get(0) ?: Locale.getDefault()
    val ar = isArabicLocale(locale)
    if (online) {
        return localized?.getString(R.string.presence_online_now)
            ?: if (ar) "متصل الآن" else "Online now"
    }
    val date = lastSeenAt?.toDate()
        ?: return localized?.getString(R.string.presence_active_wesal)
            ?: if (ar) "متصل عبر وصال" else "Active on Wesal"
    val diffMinutes = ((System.currentTimeMillis() - date.time) / 60_000L).coerceAtLeast(0L)
    return when {
        diffMinutes < 2L -> localized?.getString(R.string.presence_last_seen_moments)
            ?: if (ar) "آخر ظهور قبل لحظات" else "Last seen moments ago"
        diffMinutes < 60L -> localized?.getString(R.string.presence_last_seen_minutes, diffMinutes)
            ?: if (ar) "آخر ظهور منذ $diffMinutes د" else "Last seen $diffMinutes min ago"
        diffMinutes < 1440L -> {
            val formatted = WesalDateFormatters.formatTimeShort(date, locale)
            localized?.getString(R.string.presence_last_seen_time, formatted)
                ?: if (ar) "آخر ظهور الساعة $formatted" else "Last seen at $formatted"
        }
        else -> {
            val formatted = WesalDateFormatters.formatDayMonth(date, locale)
            localized?.getString(R.string.presence_last_seen_date, formatted)
                ?: if (ar) "آخر ظهور $formatted" else "Last seen $formatted"
        }
    }
}

fun formatDurationMillis(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return String.format(Locale.US, "%d:%02d", mins, secs)
}

fun formatDurationSeconds(seconds: Long): String {
    val mins = seconds / 60L
    val secs = seconds % 60L
    return String.format(Locale.US, "%02d:%02d", mins, secs)
}

fun formatFileSize(bytes: Long?): String {
    val b = bytes ?: return ""
    return if (b < 1024) "$b B" else "${b / 1024} KB"
}
