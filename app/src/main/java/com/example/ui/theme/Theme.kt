package com.example.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Aurora Glass design system tokens, color schemes, typography, and motion presets.
 *
 * Package `com.example.ui.theme` centralizes light/obsidian dark palettes, wallpaper tints,
 * accent palettes, and density-aware dimensions consumed by all Compose screens.
 */
enum class WesalThemeMode(
    val displayName: String,
    val subtitle: String,
) {
    AUTO("تلقائي", "يتبع النظام"),
    LIGHT("نهاري", "سماوي زجاجي ناصع"),
    DARK("ليلي", "أوبسيديان ليلي مريح");

    fun resolveDark(systemInDark: Boolean): Boolean = when (this) {
        AUTO -> systemInDark
        LIGHT -> false
        DARK -> true
    }

    companion object {
        fun fromRaw(raw: String?): WesalThemeMode =
            entries.firstOrNull { it.name == raw } ?: AUTO
    }
}

enum class WallpaperPreset(
    val displayName: String,
    val primaryTint: Color,
    val secondaryTint: Color,
    val patternAlpha: Float,
    val isDarkWallpaper: Boolean = false,
    val darkPrimaryTint: Color = primaryTint,
    val darkSecondaryTint: Color = secondaryTint,
) {
    FROST_CLOUD_MIST(
        displayName = "أبيض زجاجي سماوي",
        primaryTint = Color(0xFFE3ECFA),
        secondaryTint = Color(0xFFC9DDF8),
        patternAlpha = 0.08f,
        darkPrimaryTint = Color(0xFF0C1424),
        darkSecondaryTint = Color(0xFF13223D),
    ),
    GLACIER_SKY(
        displayName = "رمادي ثلجي ناعم",
        primaryTint = Color(0xFFE1E8F2),
        secondaryTint = Color(0xFFC7D5E8),
        patternAlpha = 0.085f,
        darkPrimaryTint = Color(0xFF0E1520),
        darkSecondaryTint = Color(0xFF172233),
    ),
    PEARL_MINIMAL(
        displayName = "أبيض لؤلؤي نقي",
        primaryTint = Color(0xFFEEF2F8),
        secondaryTint = Color(0xFFDCE5F2),
        patternAlpha = 0.07f,
        darkPrimaryTint = Color(0xFF101520),
        darkSecondaryTint = Color(0xFF1A2233),
    ),
    AURORA_LAVENDER(
        displayName = "ضباب أزرق هادئ",
        primaryTint = Color(0xFFE4EAFA),
        secondaryTint = Color(0xFFC8D5F8),
        patternAlpha = 0.085f,
        darkPrimaryTint = Color(0xFF111428),
        darkSecondaryTint = Color(0xFF1C2345),
    ),
    VIOLET_BLOOM(
        displayName = "سحابة رمادية",
        primaryTint = Color(0xFFE7E8F2),
        secondaryTint = Color(0xFFD0D3E7),
        patternAlpha = 0.08f,
        darkPrimaryTint = Color(0xFF141522),
        darkSecondaryTint = Color(0xFF202236),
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
        orbViolet = Color(0xFFBAD5FC),
        orbBlue = Color(0xFFCBDCF5),
        orbIndigo = Color(0xFFC2DCFE),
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
        orbViolet = Color(0xFFB0E2FD),
        orbBlue = Color(0xFFC7E2F7),
        orbIndigo = Color(0xFFBCE7FE),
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
        orbViolet = Color(0xFFC4D3EA),
        orbBlue = Color(0xFFD0DBEC),
        orbIndigo = Color(0xFFCAD8EE),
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
        orbViolet = Color(0xFFC5C8FB),
        orbBlue = Color(0xFFD2D8F9),
        orbIndigo = Color(0xFFCDD4FD),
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
        orbViolet = Color(0xFFF2CBC2),
        orbBlue = Color(0xFFE7DBE8),
        orbIndigo = Color(0xFFEDD8D4),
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

@Immutable
private data class ResolvedAccentSpec(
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
)

private fun resolveAccentSpec(palette: AppAccentPalette, isDark: Boolean): ResolvedAccentSpec {
    if (palette.isDark == isDark) {
        return ResolvedAccentSpec(
            primary = palette.primary,
            primaryInk = palette.primaryInk,
            primaryContainer = palette.primaryContainer,
            onPrimaryContainer = palette.onPrimaryContainer,
            secondary = palette.secondary,
            secondaryContainer = palette.secondaryContainer,
            onSecondaryContainer = palette.onSecondaryContainer,
            tertiary = palette.tertiary,
            sentBubbleStart = palette.sentBubbleStart,
            sentBubbleEnd = palette.sentBubbleEnd,
            orbViolet = palette.orbViolet,
            orbBlue = palette.orbBlue,
            orbIndigo = palette.orbIndigo,
        )
    }

    return if (isDark) {
        when (palette) {
            AppAccentPalette.FROST_AZURE -> ResolvedAccentSpec(
                primary = EmeraldJadeSolid,
                primaryInk = EmeraldJadeInk,
                primaryContainer = EmeraldJadeSoft,
                onPrimaryContainer = EmeraldJadeOnSoft,
                secondary = ObsidianInkSecondary,
                secondaryContainer = Color(0xFF1E2940),
                onSecondaryContainer = ObsidianInkPrimary,
                tertiary = EmeraldJadeBright,
                sentBubbleStart = Color(0xFF2457BD),
                sentBubbleEnd = Color(0xFF1B418F),
                orbViolet = Color(0xFF142544),
                orbBlue = Color(0xFF111D34),
                orbIndigo = Color(0xFF192B4E),
            )
            AppAccentPalette.SAPPHIRE_SKY -> ResolvedAccentSpec(
                primary = Color(0xFF0EA5E9),
                primaryInk = Color(0xFF38BDF8),
                primaryContainer = Color(0xFF122C3E),
                onPrimaryContainer = Color(0xFFBAE6FD),
                secondary = ObsidianInkSecondary,
                secondaryContainer = Color(0xFF1B2738),
                onSecondaryContainer = ObsidianInkPrimary,
                tertiary = Color(0xFF38BDF8),
                sentBubbleStart = Color(0xFF0C5F8C),
                sentBubbleEnd = Color(0xFF08486B),
                orbViolet = Color(0xFF0F263B),
                orbBlue = Color(0xFF0F1D2E),
                orbIndigo = Color(0xFF142B42),
            )
            AppAccentPalette.AMETHYST_BLOOM -> ResolvedAccentSpec(
                primary = Color(0xFF5D7BA8),
                primaryInk = Color(0xFF8AA8D6),
                primaryContainer = Color(0xFF1E293D),
                onPrimaryContainer = Color(0xFFDCE7F7),
                secondary = ObsidianInkSecondary,
                secondaryContainer = Color(0xFF1B2435),
                onSecondaryContainer = ObsidianInkPrimary,
                tertiary = Color(0xFF7C9AC7),
                sentBubbleStart = Color(0xFF364E72),
                sentBubbleEnd = Color(0xFF293B57),
                orbViolet = Color(0xFF172238),
                orbBlue = Color(0xFF131B2B),
                orbIndigo = Color(0xFF1B2740),
            )
            AppAccentPalette.EMERALD_PEARL -> ResolvedAccentSpec(
                primary = Color(0xFF6761F2),
                primaryInk = Color(0xFF9B96FF),
                primaryContainer = Color(0xFF22214A),
                onPrimaryContainer = Color(0xFFE0E0FF),
                secondary = ObsidianInkSecondary,
                secondaryContainer = Color(0xFF1E223B),
                onSecondaryContainer = ObsidianInkPrimary,
                tertiary = Color(0xFF818CF8),
                sentBubbleStart = Color(0xFF4740C9),
                sentBubbleEnd = Color(0xFF3630A3),
                orbViolet = Color(0xFF1B1C42),
                orbBlue = Color(0xFF141833),
                orbIndigo = Color(0xFF212250),
            )
            AppAccentPalette.SUNSET_CORAL -> ResolvedAccentSpec(
                primary = Color(0xFFD66853),
                primaryInk = Color(0xFFF29683),
                primaryContainer = Color(0xFF361E1B),
                onPrimaryContainer = Color(0xFFFFDAD3),
                secondary = ObsidianInkSecondary,
                secondaryContainer = Color(0xFF261F24),
                onSecondaryContainer = ObsidianInkPrimary,
                tertiary = Color(0xFFE68470),
                sentBubbleStart = Color(0xFF943D2D),
                sentBubbleEnd = Color(0xFF752F22),
                orbViolet = Color(0xFF2B191E),
                orbBlue = Color(0xFF1B1829),
                orbIndigo = Color(0xFF241B26),
            )
            AppAccentPalette.SOFT_DARK_GLASS,
            AppAccentPalette.MIDNIGHT_SAPPHIRE,
            AppAccentPalette.ABYSSAL_GOLD -> resolveAccentSpec(AppAccentPalette.FROST_AZURE, isDark = true)
        }
    } else {
        when (palette) {
            AppAccentPalette.SOFT_DARK_GLASS -> resolveAccentSpec(AppAccentPalette.FROST_AZURE, isDark = false)
            AppAccentPalette.MIDNIGHT_SAPPHIRE -> resolveAccentSpec(AppAccentPalette.SAPPHIRE_SKY, isDark = false)
            AppAccentPalette.ABYSSAL_GOLD -> ResolvedAccentSpec(
                primary = Color(0xFFB4690E),
                primaryInk = Color(0xFF925209),
                primaryContainer = Color(0xFFFEF3C7),
                onPrimaryContainer = Color(0xFF5A3306),
                secondary = AlabasterInkSecondary,
                secondaryContainer = Color(0xFFF3EFE8),
                onSecondaryContainer = AlabasterInkPrimary,
                tertiary = Color(0xFFD97706),
                sentBubbleStart = Color(0xFFB4690E),
                sentBubbleEnd = Color(0xFFD97706),
                orbViolet = Color(0xFFF8DFB5),
                orbBlue = Color(0xFFE8E3DA),
                orbIndigo = Color(0xFFF3E2C5),
            )
            else -> resolveAccentSpec(palette, isDark = false)
        }
    }
}

@Composable
fun WesalTheme(
    wallpaperPreset: WallpaperPreset = WallpaperPreset.FROST_CLOUD_MIST,
    accentPalette: AppAccentPalette = AppAccentPalette.FROST_AZURE,
    bubbleStyle: BubbleStylePreset = BubbleStylePreset.GLASS_PILL,
    fontScale: Float = 1f,
    themeMode: WesalThemeMode? = null,
    content: @Composable () -> Unit,
) {
    val cleanScale = fontScale.coerceIn(0.85f, 1.3f)
    val systemInDark = isSystemInDarkTheme()
    val effectiveIsDark = themeMode?.resolveDark(systemInDark) ?: accentPalette.isDark
    val resolvedAccent = remember(accentPalette, effectiveIsDark) {
        resolveAccentSpec(accentPalette, effectiveIsDark)
    }

    val reducedMotion = rememberWesalReducedMotion()
    val themeAnimSpec = remember(reducedMotion) {
        if (reducedMotion) androidx.compose.animation.core.snap<Color>() else tween<Color>(durationMillis = 280)
    }
    val animCanvasVoid by animateColorAsState(
        targetValue = if (effectiveIsDark) ObsidianCanvasVoid else AlabasterCanvasBase,
        animationSpec = themeAnimSpec,
        label = "wesalCanvasVoid",
    )
    val animCanvasBase by animateColorAsState(
        targetValue = if (effectiveIsDark) ObsidianCanvasBase else AlabasterCanvasBase,
        animationSpec = themeAnimSpec,
        label = "wesalCanvasBase",
    )
    val animSurfaceBase by animateColorAsState(
        targetValue = if (effectiveIsDark) ObsidianSurfaceBase else AlabasterSurfaceBase,
        animationSpec = themeAnimSpec,
        label = "wesalSurfaceBase",
    )
    val animSurfaceGrouped by animateColorAsState(
        targetValue = if (effectiveIsDark) ObsidianSurfaceGrouped else AlabasterSurfaceGrouped,
        animationSpec = themeAnimSpec,
        label = "wesalSurfaceGrouped",
    )
    val animSurfaceElevated by animateColorAsState(
        targetValue = if (effectiveIsDark) ObsidianSurfaceElevated else AlabasterSurfaceElevated,
        animationSpec = themeAnimSpec,
        label = "wesalSurfaceElevated",
    )
    val animSurfaceInput by animateColorAsState(
        targetValue = if (effectiveIsDark) ObsidianSurfaceInput else AlabasterSurfaceInput,
        animationSpec = themeAnimSpec,
        label = "wesalSurfaceInput",
    )
    val animInkPrimary by animateColorAsState(
        targetValue = if (effectiveIsDark) ObsidianInkPrimary else AlabasterInkPrimary,
        animationSpec = themeAnimSpec,
        label = "wesalInkPrimary",
    )
    val animInkSecondary by animateColorAsState(
        targetValue = if (effectiveIsDark) ObsidianInkSecondary else AlabasterInkSecondary,
        animationSpec = themeAnimSpec,
        label = "wesalInkSecondary",
    )
    val animOrbViolet by animateColorAsState(
        targetValue = resolvedAccent.orbViolet,
        animationSpec = themeAnimSpec,
        label = "wesalOrbViolet",
    )
    val animOrbBlue by animateColorAsState(
        targetValue = resolvedAccent.orbBlue,
        animationSpec = themeAnimSpec,
        label = "wesalOrbBlue",
    )
    val animOrbIndigo by animateColorAsState(
        targetValue = resolvedAccent.orbIndigo,
        animationSpec = themeAnimSpec,
        label = "wesalOrbIndigo",
    )

    val tokens = remember(
        effectiveIsDark,
        resolvedAccent,
        animCanvasVoid,
        animCanvasBase,
        animSurfaceBase,
        animSurfaceGrouped,
        animSurfaceElevated,
        animSurfaceInput,
        animInkPrimary,
        animInkSecondary,
    ) {
        if (effectiveIsDark) {
            WesalTokens(
                canvasVoid = animCanvasVoid,
                canvasBase = animCanvasBase,
                surfaceBase = animSurfaceBase,
                surfaceGrouped = animSurfaceGrouped,
                surfaceElevated = animSurfaceElevated,
                surfaceOverlay = ObsidianSurfaceOverlay,
                surfaceInput = animSurfaceInput,
                inkPrimary = animInkPrimary,
                inkSecondary = animInkSecondary,
                inkMuted = ObsidianInkMuted,
                inkDisabled = ObsidianInkDisabled,
                accentSolid = resolvedAccent.primary,
                accentInk = resolvedAccent.primaryInk,
                accentSoft = resolvedAccent.primaryContainer,
                onAccentSolid = Color.White,
                onAccentSoft = resolvedAccent.onPrimaryContainer,
                borderHairline = ObsidianBorderHairline,
                borderSubtle = ObsidianBorderSubtle,
                rimHighlight = Color.White.copy(alpha = 0.08f),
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
                canvasVoid = animCanvasVoid,
                canvasBase = animCanvasBase,
                surfaceBase = animSurfaceBase,
                surfaceGrouped = animSurfaceGrouped,
                surfaceElevated = animSurfaceElevated,
                surfaceOverlay = Color(0xFFE7ECF3),
                surfaceInput = animSurfaceInput,
                inkPrimary = animInkPrimary,
                inkSecondary = animInkSecondary,
                inkMuted = AlabasterInkMuted,
                inkDisabled = AlabasterInkDisabled,
                accentSolid = resolvedAccent.primary,
                accentInk = resolvedAccent.primaryInk,
                accentSoft = resolvedAccent.primaryContainer,
                onAccentSolid = Color.White,
                onAccentSoft = resolvedAccent.onPrimaryContainer,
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

    val glassColors = remember(
        wallpaperPreset,
        accentPalette,
        bubbleStyle,
        cleanScale,
        tokens,
        resolvedAccent,
        animOrbViolet,
        animOrbBlue,
        animOrbIndigo,
    ) {
        WesalGlassColors(
            canvasBase = tokens.canvasBase,
            canvasSecondary = tokens.surfaceBase,
            glassHigh = tokens.surfaceGrouped,
            glassMedium = tokens.surfaceElevated,
            glassLow = tokens.surfaceInput,
            surfaceTierInner = tokens.surfaceInput,
            glassTintViolet = resolvedAccent.primary.copy(alpha = if (tokens.isDark) 0.14f else 0.08f),
            glassBorderHighlight = tokens.borderHairline,
            glassBorderBottom = tokens.borderSubtle,
            glassBorderSubtle = tokens.borderHairline,
            emeraldGlow = tokens.accentInk,
            glassShadow = tokens.shadowAmbient,
            orbViolet = animOrbViolet,
            orbBlue = animOrbBlue,
            orbIndigo = animOrbIndigo,
            sentBubbleStart = resolvedAccent.sentBubbleStart,
            sentBubbleEnd = resolvedAccent.sentBubbleEnd,
            sentBubbleText = SentBubbleContent,
            sentBubbleSubtext = SentBubbleSubtext,
            receivedBubble = if (tokens.isDark) Color(0xFF192438) else Color(0xFFFCFDFF),
            receivedBubbleBorder = tokens.borderHairline,
            readCheckSky = if (tokens.isDark) ReadCheckTint else Color(0xFFBAE6FD),
            onlinePulse = SemanticSuccess,
            unreadBadge = resolvedAccent.primary,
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

    val colorScheme = remember(resolvedAccent, tokens) {
        if (tokens.isDark) {
            darkColorScheme(
                primary = resolvedAccent.primary,
                onPrimary = Color.White,
                primaryContainer = resolvedAccent.primaryContainer,
                onPrimaryContainer = resolvedAccent.onPrimaryContainer,
                secondary = resolvedAccent.secondary,
                onSecondary = ObsidianCanvasVoid,
                secondaryContainer = resolvedAccent.secondaryContainer,
                onSecondaryContainer = resolvedAccent.onSecondaryContainer,
                tertiary = resolvedAccent.tertiary,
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
                primary = resolvedAccent.primary,
                onPrimary = Color.White,
                primaryContainer = resolvedAccent.primaryContainer,
                onPrimaryContainer = resolvedAccent.onPrimaryContainer,
                secondary = resolvedAccent.secondary,
                onSecondary = Color.White,
                secondaryContainer = resolvedAccent.secondaryContainer,
                onSecondaryContainer = resolvedAccent.onSecondaryContainer,
                tertiary = resolvedAccent.tertiary,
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
        LocalWesalReducedMotion provides reducedMotion,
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
