package com.example.ui.components

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Backdrop coordinator slot exposed down through Wesal's screen hierarchy,
 * backed by Haze 2.x [HazeState] on real Android devices and null in Robolectric/Preview.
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
 * Returns true when running inside an Android Emulator.
 */
fun isWesalEmulatorDevice(): Boolean {
    return Build.FINGERPRINT.startsWith("generic", ignoreCase = true) ||
        Build.FINGERPRINT.startsWith("unknown", ignoreCase = true) ||
        Build.FINGERPRINT.contains("emulator", ignoreCase = true) ||
        Build.FINGERPRINT.contains("sdk_gphone", ignoreCase = true) ||
        Build.MODEL.contains("google_sdk", ignoreCase = true) ||
        Build.MODEL.contains("Emulator", ignoreCase = true) ||
        Build.MODEL.contains("Android SDK built for", ignoreCase = true) ||
        Build.MODEL.contains("sdk_gphone", ignoreCase = true) ||
        Build.HARDWARE.contains("goldfish", ignoreCase = true) ||
        Build.HARDWARE.contains("ranchu", ignoreCase = true) ||
        Build.HARDWARE.contains("cutf8", ignoreCase = true) ||
        Build.PRODUCT.contains("sdk", ignoreCase = true) ||
        Build.PRODUCT.contains("emulator", ignoreCase = true) ||
        Build.PRODUCT.contains("simulator", ignoreCase = true) ||
        Build.MANUFACTURER.contains("Genymotion", ignoreCase = true) ||
        (Build.BRAND.startsWith("generic", ignoreCase = true) && Build.DEVICE.startsWith("generic", ignoreCase = true))
}

@Composable
fun isWesalNativeGpuSafe(): Boolean {
    val inspection = LocalInspectionMode.current
    return remember(inspection) { !inspection && !isWesalRobolectricRuntime() }
}

/**
 * Provides a root Haze backdrop coordination scope when GPU rendering is safe.
 */
@Composable
fun WesalSkyProvider(
    modifier: Modifier = Modifier,
    content: @Composable (HazeState?) -> Unit,
) {
    val gpuSafe = isWesalNativeGpuSafe()
    val hazeState = if (gpuSafe) rememberHazeState() else null
    CompositionLocalProvider(LocalWesalSky provides hazeState) {
        Box(modifier = modifier) {
            content(hazeState)
        }
    }
}

/**
 * Marks a background/scroll subtree as a Haze capture source so foreground overlays
 * (Floating Dock, TopBar, Context Menus) render real frosted glass blur over it.
 */
@Composable
fun WesalSkySourceContainer(
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    val alreadyInside = LocalWesalInsideSkySource.current
    val hazeState = LocalWesalSky.current
    val sourceMod = if (enabled && !alreadyInside && hazeState != null) {
        Modifier.hazeSource(state = hazeState)
    } else {
        Modifier
    }
    CompositionLocalProvider(LocalWesalInsideSkySource provides (alreadyInside || enabled)) {
        Box(modifier = modifier.then(sourceMod), content = content)
    }
}

@Composable
fun Modifier.wesalBackdropBlur(
    radius: Int = 18,
    enabled: Boolean = true,
    tintColor: Color = Color.Unspecified,
): Modifier {
    if (!enabled) return this
    val hazeState = LocalWesalSky.current ?: return this
    val insideSource = LocalWesalInsideSkySource.current
    if (insideSource || !isWesalNativeGpuSafe()) return this
    val resolvedTint = if (tintColor == Color.Unspecified) {
        Color.Transparent
    } else {
        tintColor
    }
    val blurStyle = remember(radius, resolvedTint) {
        HazeStyle(
            backgroundColor = Color.Transparent,
            tint = if (resolvedTint.alpha > 0f) HazeTint(resolvedTint) else null,
            blurRadius = radius.coerceIn(6, 36).dp,
            noiseFactor = 0.04f,
        )
    }
    return this.hazeEffect(
        state = hazeState,
        style = blurStyle,
    )
}

@Composable
fun Modifier.wesalLiquidGlassLens(
    blurRadius: Int = 20,
    enabled: Boolean = true,
    tintColor: Color = Color.Unspecified,
): Modifier = wesalBackdropBlur(radius = blurRadius, enabled = enabled, tintColor = tintColor)

/**
 * Lightweight specular rim sheen modifier giving frosted glass surfaces a crisp top-left highlight.
 */
@Composable
fun Modifier.wesalMirageLiquidMetal(enabled: Boolean = true): Modifier {
    if (!enabled) return this
    return this.drawWithCache {
        val sheen = Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.28f),
                Color.Transparent,
                Color.White.copy(alpha = 0.14f),
            ),
            start = Offset.Zero,
            end = Offset(size.width, size.height),
        )
        onDrawWithContent {
            drawContent()
            drawRect(sheen)
        }
    }
}

private const val FROST_MESH_AGSL = """
uniform float2 uResolution;
uniform float uTime;
uniform half4 uBaseColor;
uniform half4 uSkyTint;
uniform half4 uSlateTint;

half4 main(float2 fragCoord) {
    float2 uv = fragCoord / max(uResolution, float2(1.0));
    float wave1 = 0.5 + 0.5 * sin(uv.x * 2.6 + uTime * 0.45 + cos(uv.y * 2.1 - uTime * 0.25));
    float wave2 = 0.5 + 0.5 * cos(uv.y * 2.9 - uTime * 0.35 + sin(uv.x * 1.9));
    float skyMask = smoothstep(0.15, 0.95, wave1 * 0.65 + (1.0 - uv.y) * 0.35);
    float slateMask = smoothstep(0.20, 0.95, wave2 * 0.55 + uv.x * 0.45);
    half4 col = mix(uBaseColor, uSlateTint, half(slateMask * 0.48));
    col = mix(col, uSkyTint, half(skyMask * 0.52));
    return col;
}
"""

/**
 * Ambient frost mesh background powered by AGSL RuntimeShader on Android 13+
 * with zero-allocation radial gradient drift on earlier Android versions.
 */
@Composable
fun WesalMirageAuroraLayer(
    primaryGlow: Color,
    secondaryGlow: Color,
    tertiaryGlow: Color,
    modifier: Modifier = Modifier,
    intensity: Float = 0.34f,
) {
    val context = LocalContext.current
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val reduceMotion = remember(context) {
        com.example.performance.WesalMemoryProfile.shouldReduceContinuousAnimations(context)
    }
    val gpuSafe = isWesalNativeGpuSafe()
    val animateDrift = gpuSafe && lifecycleState.isAtLeast(Lifecycle.State.STARTED) && !reduceMotion

    if (gpuSafe && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val time by if (animateDrift) {
            val transition = rememberInfiniteTransition(label = "wesal_agsl_mesh")
            transition.animateFloat(
                initialValue = 0f,
                targetValue = (2.0 * PI).toFloat(),
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 18000, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart,
                ),
                label = "agsl_phase",
            )
        } else {
            remember { mutableFloatStateOf(0.8f) }
        }
        val shader = remember { runCatching { RuntimeShader(FROST_MESH_AGSL) }.getOrNull() }
        if (shader != null) {
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .drawWithCache {
                        val brush = ShaderBrush(shader)
                        onDrawBehind {
                            shader.setFloatUniform("uResolution", size.width, size.height)
                            shader.setFloatUniform("uTime", time)
                            shader.setColorUniform(
                                "uBaseColor",
                                android.graphics.Color.argb(
                                    (tertiaryGlow.alpha * 255).toInt(),
                                    (tertiaryGlow.red * 255).toInt(),
                                    (tertiaryGlow.green * 255).toInt(),
                                    (tertiaryGlow.blue * 255).toInt(),
                                ),
                            )
                            shader.setColorUniform(
                                "uSkyTint",
                                android.graphics.Color.argb(
                                    (primaryGlow.alpha * 255).toInt(),
                                    (primaryGlow.red * 255).toInt(),
                                    (primaryGlow.green * 255).toInt(),
                                    (primaryGlow.blue * 255).toInt(),
                                ),
                            )
                            shader.setColorUniform(
                                "uSlateTint",
                                android.graphics.Color.argb(
                                    (secondaryGlow.alpha * 255).toInt(),
                                    (secondaryGlow.red * 255).toInt(),
                                    (secondaryGlow.green * 255).toInt(),
                                    (secondaryGlow.blue * 255).toInt(),
                                ),
                            )
                            drawRect(brush = brush)
                        }
                    },
            )
            return
        }
    }

    AuroraLobeOverlay(
        primaryGlow = primaryGlow,
        secondaryGlow = secondaryGlow,
        tertiaryGlow = tertiaryGlow,
        alphaScale = (intensity * 2.2f).coerceIn(0.45f, 1.0f),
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
    val context = LocalContext.current
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val reduceMotion = remember(context) {
        com.example.performance.WesalMemoryProfile.shouldReduceContinuousAnimations(context)
    }
    val animateDrift = lifecycleState.isAtLeast(Lifecycle.State.STARTED) && !reduceMotion
    val phase by if (animateDrift) {
        val transition = rememberInfiniteTransition(label = "wesal_aurora_drift")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 16000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "aurora_phase",
        )
    } else {
        remember { mutableFloatStateOf(0f) }
    }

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
        modifier = modifier
            .graphicsLayer {
                translationX = 14f * cos(phase)
                translationY = 10f * sin(phase)
            }
            .drawWithCache {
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
