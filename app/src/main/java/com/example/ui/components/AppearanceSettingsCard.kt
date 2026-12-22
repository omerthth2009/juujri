package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.theme.AppAccentPalette
import com.example.ui.theme.BubbleStylePreset
import com.example.ui.theme.LocalWesalColors
import com.example.ui.theme.WallpaperPreset
import com.example.ui.theme.WesalDimens
import com.example.ui.theme.WesalMotion
import com.example.ui.theme.WesalThemeMode
import com.example.ui.theme.WesalThemeTokens
import kotlin.math.roundToInt

@Composable
fun AppearanceSettingsCard(
    wallpaperPreset: WallpaperPreset,
    accentPalette: AppAccentPalette,
    bubbleStyle: BubbleStylePreset,
    fontScale: Float,
    onSelectWallpaper: (WallpaperPreset) -> Unit,
    onSelectAccent: (AppAccentPalette) -> Unit,
    onSelectBubbleStyle: (BubbleStylePreset) -> Unit,
    onFontScaleChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    themeMode: WesalThemeMode = WesalThemeMode.AUTO,
    onSelectThemeMode: ((WesalThemeMode) -> Unit)? = null,
) {
    val tokens = WesalThemeTokens.colors
    val glass = LocalWesalColors.current
    val primaryCorner = bubbleStyle.primaryCornerDp.dp
    val tailCorner = bubbleStyle.tailCornerDp.dp

    WesalPanel(
        shape = RoundedCornerShape(WesalDimens.RadiusLg),
        containerColor = tokens.surfaceGrouped,
        elevation = WesalDimens.ElevationLow,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(WesalDimens.CardPadding),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                GlassIconContainer(
                    icon = Icons.Rounded.Palette,
                    tint = tokens.accentInk,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "المظهر والخط والفقاعات",
                        style = MaterialTheme.typography.titleMedium,
                        color = tokens.inkPrimary,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "${themeMode.displayName} • ${accentPalette.displayName} • ${bubbleStyle.displayName}",
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.inkSecondary,
                    )
                }
                WesalBrandLogoBadge(
                    modifier = Modifier.size(44.dp),
                )
            }

            if (onSelectThemeMode != null) {
                ThemeModeSegmentedBar(
                    selectedMode = themeMode,
                    onSelectMode = onSelectThemeMode,
                )
                WesalListDivider(startIndent = 0.dp, endIndent = 0.dp)
            }

            // Live Chat Preview
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .wesalInteractiveTilt(maxTiltDegrees = 3.0f, pressScale = 0.994f)
                    .heightIn(min = 108.dp)
                    .clip(RoundedCornerShape(WesalDimens.RadiusMd))
                    .border(
                        width = WesalDimens.HairlineWidth,
                        color = tokens.borderHairline,
                        shape = RoundedCornerShape(WesalDimens.RadiusMd),
                    ),
            ) {
                ChatAuroraWallpaper(
                    preset = wallpaperPreset,
                    modifier = Modifier.matchParentSize(),
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val receivedShape = RoundedCornerShape(
                        topStart = primaryCorner,
                        topEnd = primaryCorner,
                        bottomEnd = primaryCorner,
                        bottomStart = tailCorner,
                    )
                    val sentShape = RoundedCornerShape(
                        topStart = primaryCorner,
                        topEnd = primaryCorner,
                        bottomStart = primaryCorner,
                        bottomEnd = tailCorner,
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.Start)
                            .clip(receivedShape)
                            .background(glass.receivedBubble)
                            .border(WesalDimens.HairlineWidth, glass.receivedBubbleBorder, receivedShape)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = "أهلاً! تبدو ألوان المحادثة واضحة ومريحة.",
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.inkPrimary,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .align(Alignment.End)
                            .clip(sentShape)
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(accentPalette.sentBubbleStart, accentPalette.sentBubbleEnd)
                                )
                            )
                            .border(WesalDimens.HairlineWidth, tokens.rimHighlight, sentShape)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = "معاينة فورية للألوان وحجم الخط",
                            style = MaterialTheme.typography.bodySmall,
                            color = glass.sentBubbleText,
                        )
                    }
                }
            }

            Text(
                text = "لوحة الألوان",
                style = MaterialTheme.typography.labelLarge,
                color = tokens.inkPrimary,
                fontWeight = FontWeight.SemiBold,
            )
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(vertical = 2.dp),
            ) {
                items(AppAccentPalette.entries, key = { it.name }) { palette ->
                    val selected = accentPalette == palette
                    val swatchScale by animateFloatAsState(
                        targetValue = if (selected) 1.07f else 1f,
                        animationSpec = WesalMotion.snappySpring(),
                        label = "accentSwatchScale",
                    )
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(WesalDimens.RadiusMd))
                            .clickable { onSelectAccent(palette) }
                            .padding(4.dp)
                            .testTag("accent_palette_${palette.name.lowercase()}"),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .graphicsLayer {
                                    scaleX = swatchScale
                                    scaleY = swatchScale
                                }
                                .shadow(
                                    elevation = if (selected) WesalDimens.ElevationLow else WesalDimens.ElevationNone,
                                    shape = CircleShape,
                                    clip = false,
                                    ambientColor = tokens.shadowAmbient,
                                    spotColor = tokens.shadowAmbient,
                                )
                                .clip(CircleShape)
                                .background(
                                    Brush.linearGradient(
                                        colors = listOf(palette.primary, palette.tertiary)
                                    )
                                )
                                .border(
                                    width = if (selected) 2.5.dp else WesalDimens.HairlineWidth,
                                    color = if (selected) tokens.inkPrimary else tokens.borderHairline,
                                    shape = CircleShape,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "محدد",
                                    tint = tokens.onAccentSolid,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        Text(
                            text = palette.displayName,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) tokens.accentInk else tokens.inkSecondary,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        )
                    }
                }
            }

            WesalListDivider(startIndent = 0.dp, endIndent = 0.dp)

            Text(
                text = "نمط فقاعات الرسائل",
                style = MaterialTheme.typography.labelLarge,
                color = tokens.inkPrimary,
                fontWeight = FontWeight.SemiBold,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BubbleStylePreset.entries.forEach { style ->
                    val selected = bubbleStyle == style
                    WesalFilterPill(
                        label = style.displayName,
                        selected = selected,
                        onClick = { onSelectBubbleStyle(style) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("bubble_style_${style.name.lowercase()}"),
                    )
                }
            }

            WesalListDivider(startIndent = 0.dp, endIndent = 0.dp)

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "حجم الخط (${(fontScale * 100).roundToInt()}%)",
                        style = MaterialTheme.typography.labelLarge,
                        color = tokens.inkPrimary,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "ينطبق على القوائم ونصوص المحادثات",
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.inkSecondary,
                    )
                }
                if (fontScale != 1f) {
                    IconButton(
                        onClick = { onFontScaleChange(1f) },
                        modifier = Modifier.size(WesalDimens.TouchMin),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "إعادة الحجم الافتراضي",
                            tint = tokens.accentInk,
                        )
                    }
                }
            }
            Slider(
                value = fontScale.coerceIn(0.85f, 1.25f),
                onValueChange = onFontScaleChange,
                valueRange = 0.85f..1.25f,
                steps = 7,
                colors = SliderDefaults.colors(
                    thumbColor = tokens.accentInk,
                    activeTrackColor = tokens.accentSolid,
                    inactiveTrackColor = tokens.surfaceOverlay,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("font_scale_slider"),
            )

            WesalListDivider(startIndent = 0.dp, endIndent = 0.dp)

            Text(
                text = "خلفية المحادثة",
                style = MaterialTheme.typography.labelLarge,
                color = tokens.inkPrimary,
                fontWeight = FontWeight.SemiBold,
            )
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(vertical = 2.dp),
            ) {
                items(WallpaperPreset.entries, key = { it.name }) { preset ->
                    val selected = wallpaperPreset == preset
                    val swatchScale by animateFloatAsState(
                        targetValue = if (selected) 1.06f else 1f,
                        animationSpec = WesalMotion.snappySpring(),
                        label = "wallpaperSwatchScale",
                    )
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(WesalDimens.RadiusMd))
                            .clickable { onSelectWallpaper(preset) }
                            .padding(4.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(52.dp)
                                .graphicsLayer {
                                    scaleX = swatchScale
                                    scaleY = swatchScale
                                }
                                .shadow(
                                    elevation = if (selected) WesalDimens.ElevationLow else WesalDimens.ElevationNone,
                                    shape = RoundedCornerShape(WesalDimens.RadiusMd),
                                    clip = false,
                                    ambientColor = tokens.shadowAmbient,
                                    spotColor = tokens.shadowAmbient,
                                )
                                .clip(RoundedCornerShape(WesalDimens.RadiusMd))
                                .background(
                                    Brush.linearGradient(
                                        colors = listOf(preset.primaryTint, preset.secondaryTint)
                                    )
                                )
                                .border(
                                    width = if (selected) 2.dp else WesalDimens.HairlineWidth,
                                    color = if (selected) tokens.accentInk else tokens.borderHairline,
                                    shape = RoundedCornerShape(WesalDimens.RadiusMd),
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (selected) {
                                Box(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(tokens.accentSolid),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = "محدد",
                                        tint = tokens.onAccentSolid,
                                        modifier = Modifier.size(14.dp),
                                    )
                                }
                            }
                        }
                        Text(
                            text = preset.displayName,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) tokens.accentInk else tokens.inkSecondary,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        )
                    }
                }
            }
        }
    }
}

