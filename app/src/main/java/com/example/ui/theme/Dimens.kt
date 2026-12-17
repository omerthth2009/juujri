package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class WesalWindowWidthClass {
    COMPACT,
    MEDIUM,
    EXPANDED,
}

@Immutable
data class WesalAdaptiveSpec(
    val widthClass: WesalWindowWidthClass,
    val isNarrowPhone: Boolean,
    val isCompactHeight: Boolean,
    val isLandscape: Boolean,
    val horizontalPadding: Dp,
    val contentMaxWidth: Dp,
    val chatBubbleMaxWidth: Dp,
    val sheetMaxWidth: Dp,
    val useNavigationRail: Boolean,
)

fun computeWesalAdaptiveSpec(
    maxWidth: Dp,
    maxHeight: Dp,
): WesalAdaptiveSpec {
    val widthClass = when {
        maxWidth >= 600.dp -> WesalWindowWidthClass.EXPANDED
        maxWidth >= 420.dp -> WesalWindowWidthClass.MEDIUM
        else -> WesalWindowWidthClass.COMPACT
    }
    val isNarrowPhone = maxWidth < 360.dp
    val isCompactHeight = maxHeight < 480.dp
    val isLandscape = maxWidth > maxHeight
    val horizontalPadding = when {
        isNarrowPhone -> 12.dp
        widthClass == WesalWindowWidthClass.EXPANDED -> 24.dp
        else -> 16.dp
    }
    val contentMaxWidth = when (widthClass) {
        WesalWindowWidthClass.EXPANDED -> 700.dp
        WesalWindowWidthClass.MEDIUM -> 580.dp
        WesalWindowWidthClass.COMPACT -> maxWidth
    }
    val bubbleFraction = when {
        widthClass == WesalWindowWidthClass.EXPANDED -> 0.56f
        isNarrowPhone -> 0.84f
        else -> 0.78f
    }
    val chatBubbleMaxWidth = (maxWidth * bubbleFraction).coerceIn(220.dp, 390.dp)
    val sheetMaxWidth = if (widthClass == WesalWindowWidthClass.EXPANDED) 560.dp else maxWidth
    val useNavigationRail = widthClass == WesalWindowWidthClass.EXPANDED || (isLandscape && isCompactHeight)

    return WesalAdaptiveSpec(
        widthClass = widthClass,
        isNarrowPhone = isNarrowPhone,
        isCompactHeight = isCompactHeight,
        isLandscape = isLandscape,
        horizontalPadding = horizontalPadding,
        contentMaxWidth = contentMaxWidth,
        chatBubbleMaxWidth = chatBubbleMaxWidth,
        sheetMaxWidth = sheetMaxWidth,
        useNavigationRail = useNavigationRail,
    )
}

/**
 * Unified spatial, radius, stroke, icon, and elevation tokens for the Wesal design system.
 * Strictly follows an 8dp-aligned rhythmic grid with crisp hairline boundaries.
 */
object WesalDimens {
    // Screen & section rhythm
    val ScreenHorizontal = 16.dp
    val SectionGap = 16.dp
    val GroupGap = 12.dp
    val ItemGap = 8.dp
    val CompactGap = 6.dp
    val TightGap = 4.dp

    // Row & panel padding
    val RowHorizontal = 16.dp
    val RowVertical = 11.dp
    val CardPadding = 16.dp
    val CardPaddingCompact = 12.dp
    val SheetPadding = 20.dp

    // Corner radii scale
    val RadiusXs = 6.dp
    val RadiusSm = 10.dp
    val RadiusMd = 12.dp
    val RadiusLg = 16.dp
    val RadiusXl = 20.dp
    val RadiusPill = 24.dp

    // Hairline borders & dividers
    val HairlineWidth = 0.8.dp
    val HairlineFocusedWidth = 1.2.dp
    val DividerThickness = 0.6.dp

    // Elevation ladder
    val ElevationNone = 0.dp
    val ElevationLow = 2.dp
    val ElevationMedium = 4.dp
    val ElevationHigh = 8.dp

    // Icons & accessible touch targets
    val TouchMin = 48.dp
    val ButtonHeight = 48.dp
    val ButtonHeightLg = 52.dp
    val ChipHeight = 36.dp
    val IconXs = 14.dp
    val IconSm = 16.dp
    val IconMd = 20.dp
    val IconLg = 22.dp
    val IconXl = 24.dp

    // Avatars
    val AvatarSm = 34.dp
    val AvatarHeader = 38.dp
    val AvatarCompact = 44.dp
    val AvatarRow = 48.dp
    val AvatarProfile = 80.dp

    // Chrome & component heights
    val TopBarHeight = 56.dp
    val BottomBarHeight = 64.dp
    val VoiceBubbleMaxHeight = 64.dp
    val MaxContentWidth = 600.dp
    val MaxWideContentWidth = 720.dp
}
