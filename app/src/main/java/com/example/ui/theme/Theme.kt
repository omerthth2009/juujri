package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

enum class WallpaperPreset(
    val displayName: String,
    val primaryTint: Color,
    val secondaryTint: Color,
    val patternAlpha: Float,
    val isDarkWallpaper: Boolean = false,
) {
    FROST_CLOUD_MIST(
        displayName = "أبيض زجاجي سماوي",
        primaryTint = Color(0xFFF3F6FB),
        secondaryTint = Color(0xFFE5EEF9),
        patternAlpha = 0.045f,
    ),
    GLACIER_SKY(
        displayName = "رمادي ثلجي ناعم",
        primaryTint = Color(0xFFF0F4F9),
        secondaryTint = Color(0xFFE6EDF6),
        patternAlpha = 0.05f,
    ),
    PEARL_MINIMAL(
        displayName = "أبيض لؤلؤي نقي",
        primaryTint = Color(0xFFF7F9FC),
        secondaryTint = Color(0xFFEDF2F8),
        patternAlpha = 0.04f,
    ),
    AURORA_LAVENDER(
        displayName = "ضباب أزرق هادئ",
        primaryTint = Color(0xFFF1F5FB),
        secondaryTint = Color(0xFFE7EFFA),
        patternAlpha = 0.05f,
    ),
    VIOLET_BLOOM(
        displayName = "سحابة رمادية",
        primaryTint = Color(0xFFF3F5F8),
        secondaryTint = Color(0xFFE9EDF3),
        patternAlpha = 0.045f,
    ),
    OBSIDIAN_EMERALD(
        displayName = "أزرق ليلي عميق",
        primaryTint = Color(0xFF0D1320),
        secondaryTint = Color(0xFF141E33),
        patternAlpha = 0.05f,
        isDarkWallpaper = true,
    ),
    MIDNIGHT_SAPPHIRE(
        displayName = "سليت أزرق ليلي",
        primaryTint = Color(0xFF0E1422),
        secondaryTint = Color(0xFF152035),
        patternAlpha = 0.05f,
        isDarkWallpaper = true,
    ),
    VELVET_AMETHYST(
        displayName = "فحمي سماوي",
        primaryTint = Color(0xFF11151F),
        secondaryTint = Color(0xFF181F2E),
        patternAlpha = 0.045f,
        isDarkWallpaper = true,
    );

    companion object {
        fun fromRaw(raw: String?): WallpaperPreset =
            entries.firstOrNull { it.name == raw } ?: FROST_CLOUD_MIST
    }
}

enum class AppAccentPalette(
    val displayName: String,
    val primary: Color,
    val primaryInk: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    val secondary: Color,
    val secondaryContainer: Color,
    val onSecondaryContainer: Color,
    val tertiary: Color,
    val sentBubbleStart: Color,
    val sentBubbleEnd: Color,
    val orbViolet: Color,
    val orbBlue: Color,
    val orbIndigo: Color,
    val isDark: Boolean = false,
) {
    FROST_AZURE(
        displayName = "زجاجي رمادي وسماوي",
        primary = AlabasterAccentSolid,
        primaryInk = AlabasterAccentInk,
        primaryContainer = Color(0xFFE2ECFD),
        onPrimaryContainer = Color(0xFF11357D),
        secondary = AlabasterInkSecondary,
        secondaryContainer = Color(0xFFE8EEF6),
        onSecondaryContainer = AlabasterInkPrimary,
        tertiary = Color(0xFF60A5FA),
        sentBubbleStart = Color(0xFF2B6CE6),
        sentBubbleEnd = Color(0xFF528DF4),
        orbViolet = Color(0xFFD9E8FC),
        orbBlue = Color(0xFFE3E9F2),
        orbIndigo = Color(0xFFDFECFD),
    ),
    SAPPHIRE_SKY(
        displayName = "سماوي ثلجي",
        primary = Color(0xFF0EA5E9),
        primaryInk = Color(0xFF0284C7),
        primaryContainer = Color(0xFFE0F2FE),
        onPrimaryContainer = Color(0xFF0C4A6E),
        secondary = AlabasterInkSecondary,
        secondaryContainer = Color(0xFFE8F0F7),
        onSecondaryContainer = AlabasterInkPrimary,
        tertiary = Color(0xFF38BDF8),
        sentBubbleStart = Color(0xFF0284C7),
        sentBubbleEnd = Color(0xFF38BDF8),
        orbViolet = Color(0xFFE0F2FE),
        orbBlue = Color(0xFFE8EEF5),
        orbIndigo = Color(0xFFE6F4FE),
    ),
    AMETHYST_BLOOM(
        displayName = "رمادي أردوازي أزرق",
        primary = Color(0xFF3E5678),
        primaryInk = Color(0xFF2F4563),
        primaryContainer = Color(0xFFE7EEF6),
        onPrimaryContainer = Color(0xFF1E293B),
        secondary = AlabasterInkSecondary,
        secondaryContainer = Color(0xFFEAEEF4),
        onSecondaryContainer = AlabasterInkPrimary,
        tertiary = Color(0xFF5B7AA6),
        sentBubbleStart = Color(0xFF3E5678),
        sentBubbleEnd = Color(0xFF537099),
        orbViolet = Color(0xFFE6ECF4),
        orbBlue = Color(0xFFECEFF4),
        orbIndigo = Color(0xFFEBF0F7),
    ),
    EMERALD_PEARL(
        displayName = "أبيض لؤلؤي نيلي",
        primary = Color(0xFF4F46E5),
        primaryInk = Color(0xFF4338CA),
        primaryContainer = Color(0xFFE8E9FE),
        onPrimaryContainer = Color(0xFF262078),
        secondary = AlabasterInkSecondary,
        secondaryContainer = Color(0xFFEAEEF5),
        onSecondaryContainer = AlabasterInkPrimary,
        tertiary = Color(0xFF6366F1),
        sentBubbleStart = Color(0xFF4F46E5),
        sentBubbleEnd = Color(0xFF6D67F2),
        orbViolet = Color(0xFFE7E8FC),
        orbBlue = Color(0xFFECEFF6),
        orbIndigo = Color(0xFFEBEFFE),
    ),
    SUNSET_CORAL(
        displayName = "رمادي ومرجاني دافئ",
        primary = Color(0xFFAD4E3B),
        primaryInk = Color(0xFF933F2E),
        primaryContainer = Color(0xFFF9ECE9),
        onPrimaryContainer = Color(0xFF5A2116),
        secondary = AlabasterInkSecondary,
        secondaryContainer = Color(0xFFF0ECEB),
        onSecondaryContainer = AlabasterInkPrimary,
        tertiary = Color(0xFFC8624D),
        sentBubbleStart = Color(0xFFAD4E3B),
        sentBubbleEnd = Color(0xFFC46450),
        orbViolet = Color(0xFFF6ECEA),
        orbBlue = Color(0xFFF1EFF2),
        orbIndigo = Color(0xFFF4F1F0),
    ),
    SOFT_DARK_GLASS(
        displayName = "أزرق ليلي زجاجي",
        primary = EmeraldJadeSolid,
        primaryInk = EmeraldJadeInk,
        primaryContainer = EmeraldJadeSoft,
        onPrimaryContainer = EmeraldJadeOnSoft,
        secondary = ObsidianInkSecondary,
        secondaryContainer = Color(0xFF1E283D),
        onSecondaryContainer = ObsidianInkPrimary,
        tertiary = EmeraldJadeBright,
        sentBubbleStart = Color(0xFF2454B5),
        sentBubbleEnd = Color(0xFF1B3F8A),
        orbViolet = Color(0xFF14223B),
        orbBlue = Color(0xFF121B2E),
        orbIndigo = Color(0xFF18243E),
        isDark = true,
    ),
    MIDNIGHT_SAPPHIRE(
        displayName = "سماوي ليلي",
        primary = Color(0xFF0EA5E9),
        primaryInk = Color(0xFF38BDF8),
        primaryContainer = Color(0xFF122C3E),
        onPrimaryContainer = Color(0xFFBAE6FD),
        secondary = ObsidianInkSecondary,
        secondaryContainer = Color(0xFF1C2738),
        onSecondaryContainer = ObsidianInkPrimary,
        tertiary = Color(0xFF38BDF8),
        sentBubbleStart = Color(0xFF0C5F8C),
        sentBubbleEnd = Color(0xFF094B70),
        orbViolet = Color(0xFF112433),
        orbBlue = Color(0xFF101A28),
        orbIndigo = Color(0xFF142030),
        isDark = true,
    ),
    ABYSSAL_GOLD(
        displayName = "رمادي ليلي وكهرمان",
        primary = Color(0xFFB3761C),
        primaryInk = Color(0xFFE7AD48),
        primaryContainer = Color(0xFF2E2414),
        onPrimaryContainer = Color(0xFFF9E5BA),
        secondary = ObsidianInkSecondary,
        secondaryContainer = Color(0xFF22242A),
        onSecondaryContainer = ObsidianInkPrimary,
        tertiary = Color(0xFFC98A2B),
        sentBubbleStart = Color(0xFF563E18),
        sentBubbleEnd = Color(0xFF453112),
        orbViolet = Color(0xFF211C14),
        orbBlue = Color(0xFF181A1F),
        orbIndigo = Color(0xFF1D1B18),
        isDark = true,
    );

    companion object {
        fun fromRaw(raw: String?): AppAccentPalette =
            entries.firstOrNull { it.name == raw } ?: FROST_AZURE
    }
}

enum class BubbleStylePreset(
    val displayName: String,
    val primaryCornerDp: Float,
    val tailCornerDp: Float,
) {
    GLASS_PILL("متوازن", 16f, 4f),
    CRISP_MODERN("حاد", 12f, 3f),
    SOFT_ROUND("ناعم", 20f, 8f);

    companion object {
        fun fromRaw(raw: String?): BubbleStylePreset =
            entries.firstOrNull { it.name == raw } ?: GLASS_PILL
    }
}

/**
 * Single source of truth for semantic UI tokens across every screen and component.
 * Eliminates arbitrary hardcoded colors and random accent drift.
 */
@Immutable
data class WesalTokens(
    val canvasVoid: Color,
    val canvasBase: Color,
    val surfaceBase: Color,
    val surfaceGrouped: Color,
    val surfaceElevated: Color,
    val surfaceOverlay: Color,
    val surfaceInput: Color,
    val inkPrimary: Color,
    val inkSecondary: Color,
    val inkMuted: Color,
    val inkDisabled: Color,
    val accentSolid: Color,
    val accentInk: Color,
    val accentSoft: Color,
    val onAccentSolid: Color,
    val onAccentSoft: Color,
    val borderHairline: Color,
    val borderSubtle: Color,
    val rimHighlight: Color,
    val statusSuccess: Color,
    val statusWarning: Color,
    val statusError: Color,
    val statusInfo: Color,
    val mediaScrim: Color,
    val shadowAmbient: Color,
    val isDark: Boolean,
)

@Immutable
data class WesalGlassColors(
    val canvasBase: Color,
    val canvasSecondary: Color,
    val glassHigh: Color,
    val glassMedium: Color,
    val glassLow: Color,
    val surfaceTierInner: Color,
    val glassTintViolet: Color,
    val glassBorderHighlight: Color,
    val glassBorderBottom: Color,
    val glassBorderSubtle: Color,
    val emeraldGlow: Color,
    val glassShadow: Color,
    val orbViolet: Color,
    val orbBlue: Color,
    val orbIndigo: Color,
    val sentBubbleStart: Color,
    val sentBubbleEnd: Color,
    val sentBubbleText: Color,
    val sentBubbleSubtext: Color,
    val receivedBubble: Color,
    val receivedBubbleBorder: Color,
    val readCheckSky: Color,
    val onlinePulse: Color,
    val unreadBadge: Color,
    val missedCallRed: Color,
    val statusSeenMuted: Color,
    val reactionChipBg: Color,
    val wallpaperPreset: WallpaperPreset = WallpaperPreset.FROST_CLOUD_MIST,
    val accentPalette: AppAccentPalette = AppAccentPalette.FROST_AZURE,
    val bubbleStyle: BubbleStylePreset = BubbleStylePreset.GLASS_PILL,
    val fontScale: Float = 1f,
    val isDark: Boolean = false,
)

private val DefaultLightWesalTokens = WesalTokens(
    canvasVoid = Color(0xFFE7EDF5),
    canvasBase = AlabasterCanvasBase,
    surfaceBase = AlabasterSurfaceBase,
    surfaceGrouped = AlabasterSurfaceGrouped,
    surfaceElevated = AlabasterSurfaceElevated,
    surfaceOverlay = Color(0xFFE8EEF6),
    surfaceInput = AlabasterSurfaceInput,
    inkPrimary = AlabasterInkPrimary,
    inkSecondary = AlabasterInkSecondary,
    inkMuted = AlabasterInkMuted,
    inkDisabled = AlabasterInkDisabled,
    accentSolid = AlabasterAccentSolid,
    accentInk = AlabasterAccentInk,
    accentSoft = Color(0xFFE2ECFD),
    onAccentSolid = Color.White,
    onAccentSoft = Color(0xFF11357D),
    borderHairline = AlabasterBorderHairline,
    borderSubtle = AlabasterBorderSubtle,
    rimHighlight = Color.White.copy(alpha = 0.85f),
    statusSuccess = SemanticSuccess,
    statusWarning = SemanticWarning,
    statusError = SemanticError,
    statusInfo = SemanticInfo,
    mediaScrim = MediaScrimDark,
    shadowAmbient = AlabasterShadowAmbient,
    isDark = false,
)

val LocalWesalTokens = staticCompositionLocalOf { DefaultLightWesalTokens }

val LocalWesalColors = staticCompositionLocalOf {
    WesalGlassColors(
        canvasBase = AlabasterCanvasBase,
        canvasSecondary = AlabasterSurfaceBase,
        glassHigh = AlabasterSurfaceGrouped,
        glassMedium = AlabasterSurfaceElevated,
        glassLow = AlabasterSurfaceInput,
        surfaceTierInner = AlabasterSurfaceInput,
        glassTintViolet = AlabasterAccentSolid.copy(alpha = 0.08f),
        glassBorderHighlight = AlabasterBorderHairline,
        glassBorderBottom = AlabasterBorderSubtle,
        glassBorderSubtle = AlabasterBorderHairline,
        emeraldGlow = AlabasterAccentInk,
        glassShadow = AlabasterShadowAmbient,
        orbViolet = AppAccentPalette.FROST_AZURE.orbViolet,
        orbBlue = AppAccentPalette.FROST_AZURE.orbBlue,
        orbIndigo = AppAccentPalette.FROST_AZURE.orbIndigo,
        sentBubbleStart = AppAccentPalette.FROST_AZURE.sentBubbleStart,
        sentBubbleEnd = AppAccentPalette.FROST_AZURE.sentBubbleEnd,
        sentBubbleText = SentBubbleContent,
        sentBubbleSubtext = SentBubbleSubtext,
        receivedBubble = Color(0xFFFCFDFF),
        receivedBubbleBorder = AlabasterBorderHairline,
        readCheckSky = Color(0xFFBAE6FD),
        onlinePulse = SemanticSuccess,
        unreadBadge = AlabasterAccentSolid,
        missedCallRed = SemanticError,
        statusSeenMuted = AlabasterInkMuted,
        reactionChipBg = AlabasterSurfaceInput,
        wallpaperPreset = WallpaperPreset.FROST_CLOUD_MIST,
        accentPalette = AppAccentPalette.FROST_AZURE,
        bubbleStyle = BubbleStylePreset.GLASS_PILL,
        fontScale = 1f,
        isDark = false,
    )
}

object WesalThemeTokens {
    val colors: WesalTokens
        @Composable get() = LocalWesalTokens.current
}

private val WesalShapes = Shapes(
    extraSmall = RoundedCornerShape(WesalDimens.RadiusXs),
    small = RoundedCornerShape(WesalDimens.RadiusSm),
    medium = RoundedCornerShape(WesalDimens.RadiusMd),
    large = RoundedCornerShape(WesalDimens.RadiusLg),
    extraLarge = RoundedCornerShape(WesalDimens.RadiusXl),
)

@Composable
fun WesalTheme(
    wallpaperPreset: WallpaperPreset = WallpaperPreset.FROST_CLOUD_MIST,
    accentPalette: AppAccentPalette = AppAccentPalette.FROST_AZURE,
    bubbleStyle: BubbleStylePreset = BubbleStylePreset.GLASS_PILL,
    fontScale: Float = 1f,
    content: @Composable () -> Unit,
) {
    val cleanScale = fontScale.coerceIn(0.85f, 1.3f)

    val tokens = remember(accentPalette) {
        if (accentPalette.isDark) {
            WesalTokens(
                canvasVoid = ObsidianCanvasVoid,
                canvasBase = ObsidianCanvasBase,
                surfaceBase = ObsidianSurfaceBase,
                surfaceGrouped = ObsidianSurfaceGrouped,
                surfaceElevated = ObsidianSurfaceElevated,
                surfaceOverlay = ObsidianSurfaceOverlay,
                surfaceInput = ObsidianSurfaceInput,
                inkPrimary = ObsidianInkPrimary,
                inkSecondary = ObsidianInkSecondary,
                inkMuted = ObsidianInkMuted,
                inkDisabled = ObsidianInkDisabled,
                accentSolid = accentPalette.primary,
                accentInk = accentPalette.primaryInk,
                accentSoft = accentPalette.primaryContainer,
                onAccentSolid = Color.White,
                onAccentSoft = accentPalette.onPrimaryContainer,
                borderHairline = ObsidianBorderHairline,
                borderSubtle = ObsidianBorderSubtle,
                rimHighlight = Color.White.copy(alpha = 0.06f),
                statusSuccess = SemanticSuccess,
                statusWarning = SemanticWarning,
                statusError = SemanticError,
                statusInfo = SemanticInfo,
                mediaScrim = MediaScrimDark,
                shadowAmbient = ObsidianShadowAmbient,
                isDark = true,
            )
        } else {
            WesalTokens(
                canvasVoid = AlabasterCanvasBase,
                canvasBase = AlabasterCanvasBase,
                surfaceBase = AlabasterSurfaceBase,
                surfaceGrouped = AlabasterSurfaceGrouped,
                surfaceElevated = AlabasterSurfaceElevated,
                surfaceOverlay = Color(0xFFE7ECF3),
                surfaceInput = AlabasterSurfaceInput,
                inkPrimary = AlabasterInkPrimary,
                inkSecondary = AlabasterInkSecondary,
                inkMuted = AlabasterInkMuted,
                inkDisabled = AlabasterInkDisabled,
                accentSolid = accentPalette.primary,
                accentInk = accentPalette.primaryInk,
                accentSoft = accentPalette.primaryContainer,
                onAccentSolid = Color.White,
                onAccentSoft = accentPalette.onPrimaryContainer,
                borderHairline = AlabasterBorderHairline,
                borderSubtle = AlabasterBorderSubtle,
                rimHighlight = Color.White.copy(alpha = 0.72f),
                statusSuccess = SemanticSuccess,
                statusWarning = SemanticWarning,
                statusError = SemanticError,
                statusInfo = Color(0xFF0284C7),
                mediaScrim = MediaScrimDark,
                shadowAmbient = AlabasterShadowAmbient,
                isDark = false,
            )
        }
    }

    val glassColors = remember(wallpaperPreset, accentPalette, bubbleStyle, cleanScale, tokens) {
        WesalGlassColors(
            canvasBase = tokens.canvasBase,
            canvasSecondary = tokens.surfaceBase,
            glassHigh = tokens.surfaceGrouped,
            glassMedium = tokens.surfaceElevated,
            glassLow = tokens.surfaceInput,
            surfaceTierInner = tokens.surfaceInput,
            glassTintViolet = accentPalette.primary.copy(alpha = if (tokens.isDark) 0.12f else 0.08f),
            glassBorderHighlight = tokens.borderHairline,
            glassBorderBottom = tokens.borderSubtle,
            glassBorderSubtle = tokens.borderHairline,
            emeraldGlow = tokens.accentInk,
            glassShadow = tokens.shadowAmbient,
            orbViolet = accentPalette.orbViolet,
            orbBlue = accentPalette.orbBlue,
            orbIndigo = accentPalette.orbIndigo,
            sentBubbleStart = accentPalette.sentBubbleStart,
            sentBubbleEnd = accentPalette.sentBubbleEnd,
            sentBubbleText = SentBubbleContent,
            sentBubbleSubtext = SentBubbleSubtext,
            receivedBubble = if (tokens.isDark) Color(0xFF182236) else Color(0xFFFCFDFF),
            receivedBubbleBorder = tokens.borderHairline,
            readCheckSky = if (tokens.isDark) ReadCheckTint else Color(0xFFBAE6FD),
            onlinePulse = SemanticSuccess,
            unreadBadge = accentPalette.primary,
            missedCallRed = SemanticError,
            statusSeenMuted = tokens.inkMuted,
            reactionChipBg = if (tokens.isDark) tokens.surfaceElevated else tokens.surfaceInput,
            wallpaperPreset = wallpaperPreset,
            accentPalette = accentPalette,
            bubbleStyle = bubbleStyle,
            fontScale = cleanScale,
            isDark = tokens.isDark,
        )
    }

    val colorScheme = remember(accentPalette, tokens) {
        if (accentPalette.isDark) {
            darkColorScheme(
                primary = accentPalette.primary,
                onPrimary = Color.White,
                primaryContainer = accentPalette.primaryContainer,
                onPrimaryContainer = accentPalette.onPrimaryContainer,
                secondary = accentPalette.secondary,
                onSecondary = ObsidianCanvasVoid,
                secondaryContainer = accentPalette.secondaryContainer,
                onSecondaryContainer = accentPalette.onSecondaryContainer,
                tertiary = accentPalette.tertiary,
                onTertiary = Color.White,
                background = tokens.canvasBase,
                onBackground = tokens.inkPrimary,
                surface = tokens.surfaceBase,
                onSurface = tokens.inkPrimary,
                surfaceVariant = tokens.surfaceInput,
                onSurfaceVariant = tokens.inkSecondary,
                surfaceContainerLowest = tokens.canvasVoid,
                surfaceContainerLow = tokens.canvasBase,
                surfaceContainer = tokens.surfaceGrouped,
                surfaceContainerHigh = tokens.surfaceElevated,
                surfaceContainerHighest = tokens.surfaceOverlay,
                surfaceDim = tokens.canvasBase,
                surfaceBright = tokens.surfaceOverlay,
                inverseSurface = tokens.inkPrimary,
                inverseOnSurface = tokens.canvasBase,
                outline = Color(0xFF353D4B),
                outlineVariant = tokens.borderHairline,
                error = SemanticError,
                onError = Color.White,
                errorContainer = Color(0xFF3E181B),
                onErrorContainer = Color(0xFFFFDADC),
            )
        } else {
            lightColorScheme(
                primary = accentPalette.primary,
                onPrimary = Color.White,
                primaryContainer = accentPalette.primaryContainer,
                onPrimaryContainer = accentPalette.onPrimaryContainer,
                secondary = accentPalette.secondary,
                onSecondary = Color.White,
                secondaryContainer = accentPalette.secondaryContainer,
                onSecondaryContainer = accentPalette.onSecondaryContainer,
                tertiary = accentPalette.tertiary,
                onTertiary = Color.White,
                background = tokens.canvasBase,
                onBackground = tokens.inkPrimary,
                surface = tokens.surfaceBase,
                onSurface = tokens.inkPrimary,
                surfaceVariant = tokens.surfaceInput,
                onSurfaceVariant = tokens.inkSecondary,
                surfaceContainerLowest = tokens.surfaceBase,
                surfaceContainerLow = Color(0xFFFAFBFD),
                surfaceContainer = tokens.surfaceInput,
                surfaceContainerHigh = Color(0xFFE9EDF3),
                surfaceContainerHighest = Color(0xFFE1E6EE),
                outline = Color(0xFFC8D0DC),
                outlineVariant = tokens.borderHairline,
                error = SemanticError,
                onError = Color.White,
                errorContainer = Color(0xFFFFE5E6),
                onErrorContainer = Color(0xFF7A1519),
            )
        }
    }

    val scaledTypography = remember(cleanScale) {
        wesalTypography(fontScale = cleanScale)
    }

    CompositionLocalProvider(
        LocalWesalTokens provides tokens,
        LocalWesalColors provides glassColors,
        LocalContentColor provides colorScheme.onBackground,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = scaledTypography,
            shapes = WesalShapes,
            content = content,
        )
    }
}
