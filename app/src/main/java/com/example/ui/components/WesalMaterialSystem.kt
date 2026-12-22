package com.example.ui.components

import android.os.Build
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalInspectionMode
import dev.chrisbanes.haze.HazeState

/**
 * Backdrop coordinator slot exposed down through Wesal's screen hierarchy.
 * Currently provides null while Haze 1.7.2 (built for Compose 1.10.0) is bypassed on
 * Compose 1.10.5 / Android 16 / emulators so every chrome surface uses its crisp translucent fallback.
 */
val LocalWesalSky = compositionLocalOf<HazeState?> { null }

/**
 * Tracks whether composition is currently inside a background capture subtree so sibling
 * foreground surfaces (TopBar, Dock, Cards, Dialogs) stay cleanly isolated.
 */
val LocalWesalInsideSkySource = compositionLocalOf { false }

/**
 * Returns true when running inside JVM Robolectric or Android Studio Compose Preview.
 */
fun isWesalRobolectricRuntime(): Boolean {
    return Build.FINGERPRINT.equals("robolectric", ignoreCase = true) ||
        Build.HARDWARE.contains("robolectric", ignoreCase = true) ||
        Build.PRODUCT.contains("robolectric", ignoreCase = true)
}

/**
 * Returns true when running on an Android emulator where RenderEffect/AGSL pipelines can crash natively.
 */
fun isWesalEmulatorRuntime(): Boolean {
    val fingerprint = Build.FINGERPRINT.orEmpty().lowercase()
    val model = Build.MODEL.orEmpty().lowercase()
    val hardware = Build.HARDWARE.orEmpty().lowercase()
    val product = Build.PRODUCT.orEmpty().lowercase()
    val manufacturer = Build.MANUFACTURER.orEmpty().lowercase()
    return fingerprint.startsWith("generic") ||
        fingerprint.startsWith("unknown") ||
        model.contains("emulator") ||
        model.contains("android sdk built for") ||
        hardware.contains("goldfish") ||
        hardware.contains("ranchu") ||
        product.contains("sdk_gphone") ||
        product.contains("emulator") ||
        product.contains("vbox") ||
        manufacturer.contains("genymotion")
}

@Composable
fun isWesalNativeGpuSafe(): Boolean {
    val inspection = LocalInspectionMode.current
    return remember(inspection) { !inspection && !isWesalRobolectricRuntime() }
}

/**
 * Guards live Haze 1.7.2 backdrop blur. Disabled because Haze 1.7.2 targets Compose 1.10.0
 * and causes startup/rendering crashes under Jetpack Compose 1.10.5, Android 16 (API 36),
 * and software/streaming emulator GPUs. All callers already draw translucent frosted fallbacks.
 */
@Composable
fun isWesalBackdropBlurSafe(): Boolean = false

/**
 * Provides a root backdrop coordination scope.
 * Supplies null when live blur is disabled so headers, docks, cards, and composers render
 * their translucent Aurora Glass fallback surfaces immediately with zero GPU crash risk.
 */
@Composable
fun WesalSkyProvider(
    modifier: Modifier = Modifier,
    content: @Composable (HazeState?) -> Unit,
) {
    val hazeState: HazeState? = null
    CompositionLocalProvider(LocalWesalSky provides hazeState) {
        Box(modifier = modifier) {
            content(hazeState)
        }
    }
}

/**
 * Marks a background/scroll subtree as a backdrop source so sibling foreground overlays
 * remain strictly tracked via [LocalWesalInsideSkySource].
 */
@Composable
fun WesalSkySourceContainer(
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    val alreadyInside = LocalWesalInsideSkySource.current
    CompositionLocalProvider(LocalWesalInsideSkySource provides (alreadyInside || enabled)) {
        Box(modifier = modifier, content = content)
    }
}

@Composable
fun Modifier.wesalBackdropBlur(
    radius: Int = 18,
    enabled: Boolean = true,
    tintColor: Color = Color.Unspecified,
): Modifier {
    if (!enabled || !isWesalBackdropBlurSafe()) return this
    LocalWesalSky.current ?: return this
    if (LocalWesalInsideSkySource.current) return this
    return this
}

@Composable
fun Modifier.wesalLiquidGlassLens(
    blurRadius: Int = 20,
    enabled: Boolean = true,
    tintColor: Color = Color.Unspecified,
): Modifier = wesalBackdropBlur(radius = blurRadius, enabled = enabled, tintColor = tintColor)

/**
 * Ambient calm aurora frost background rendered with cached radial gradients.
 * Avoids Frame-1 AGSL RuntimeShader compilation and illegal state writes inside drawWithCache,
 * guaranteeing instant first-frame startup and zero Skia/SwiftShader native crashes on all devices.
 */
@Composable
fun WesalMirageAuroraLayer(
    primaryGlow: Color,
    secondaryGlow: Color,
    tertiaryGlow: Color,
    modifier: Modifier = Modifier,
    intensity: Float = 0.34f,
    touchFocus: Offset = Offset(0.5f, 0.28f),
) {
    val safeIntensity = if (intensity.isFinite()) intensity else 0.34f
    AuroraLobeOverlay(
        primaryGlow = primaryGlow,
        secondaryGlow = secondaryGlow,
        tertiaryGlow = tertiaryGlow,
        alphaScale = (safeIntensity * 2.2f).coerceIn(0.45f, 1.0f),
        modifier = modifier.fillMaxSize(),
    )
}

@Composable
private fun AuroraLobeOverlay(
    primaryGlow: Color,
    secondaryGlow: Color,
    tertiaryGlow: Color,
    alphaScale: Float,
    modifier: Modifier = Modifier,
) {
    val pColor = remember(primaryGlow, alphaScale) {
        primaryGlow.copy(alpha = (primaryGlow.alpha * alphaScale).coerceIn(0f, 1f))
    }
    val sColor = remember(secondaryGlow, alphaScale) {
        secondaryGlow.copy(alpha = (secondaryGlow.alpha * alphaScale).coerceIn(0f, 1f))
    }
    val tColor = remember(tertiaryGlow, alphaScale) {
        tertiaryGlow.copy(alpha = (tertiaryGlow.alpha * alphaScale).coerceIn(0f, 1f))
    }

    Box(
        modifier = modifier.drawWithCache {
            val w = size.width
            val h = size.height
            val c1 = Offset(w * 0.24f, h * 0.16f)
            val c2 = Offset(w * 0.80f, h * 0.36f)
            val c3 = Offset(w * 0.48f, h * 0.84f)
            val b1 = Brush.radialGradient(
                colors = listOf(pColor, Color.Transparent),
                center = c1,
                radius = (w * 0.82f).coerceAtLeast(1f),
            )
            val b2 = Brush.radialGradient(
                colors = listOf(sColor, Color.Transparent),
                center = c2,
                radius = (w * 0.72f).coerceAtLeast(1f),
            )
            val b3 = Brush.radialGradient(
                colors = listOf(tColor, Color.Transparent),
                center = c3,
                radius = (w * 0.78f).coerceAtLeast(1f),
            )
            onDrawBehind {
                drawCircle(brush = b1, radius = w * 0.82f, center = c1)
                drawCircle(brush = b2, radius = w * 0.72f, center = c2)
                drawCircle(brush = b3, radius = w * 0.78f, center = c3)
            }
        },
    )
}
