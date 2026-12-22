package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

private val WesalBrandDeepIndigo = Color(0xFF1A3779)
private val WesalBrandAbyssBlue = Color(0xFF122659)
private val WesalBrandAuroraHighlight = Color(0xFF3972E5)
private val WesalFrostCyan = Color(0xFF8CC5FF)
private val WesalIceWhite = Color(0xFFE6F3FF)

/**
 * Canonical Wesal (وصال) unified "Aurora Link" (نبض الوصل) brand emblem rendered in pure
 * Jetpack Compose Canvas: sapphire-indigo (#1A3779) Aurora Glass circular crest cradling two
 * interlocking W-link arcs and a luminous central pulse orb, matching the launcher icon,
 * adaptive foreground/monochrome layers, Android 12+ splash screen, and notification icon.
 */
@Composable
fun WesalBrandLogoBadge(
    modifier: Modifier = Modifier,
    showBadgeSurface: Boolean = true,
    contentDescription: String? = null,
) {
    val semanticsModifier = if (contentDescription != null) {
        modifier.semantics { this.contentDescription = contentDescription }
    } else {
        modifier
    }

    Box(
        modifier = semanticsModifier,
        contentAlignment = Alignment.Center,
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val diameter = size.minDimension
                    val radius = diameter * 0.5f
                    val center = Offset(size.width * 0.5f, size.height * 0.5f)
                    val bgBrush = Brush.linearGradient(
                        colors = listOf(
                            WesalBrandAuroraHighlight,
                            WesalBrandDeepIndigo,
                            WesalBrandAbyssBlue,
                        ),
                        start = Offset(center.x - radius, center.y - radius),
                        end = Offset(center.x + radius, center.y + radius),
                    )
                    val rimBrush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.36f),
                            Color.White.copy(alpha = 0.08f),
                        ),
                        startY = center.y - radius,
                        endY = center.y + radius,
                    )
                    val rimStrokeWidth = (diameter * 0.025f).coerceAtLeast(1.dp.toPx())

                    // Map canonical 24x24 Aurora Link coordinates into the centered badge viewport
                    val emblemBoxSize = diameter * (if (showBadgeSurface) 0.68f else 0.90f)
                    val scale = emblemBoxSize / 24f
                    val originX = center.x - emblemBoxSize * 0.5f
                    val originY = center.y - emblemBoxSize * 0.5f
                    fun sx(x: Float): Float = originX + x * scale
                    fun sy(y: Float): Float = originY + y * scale

                    val upperWavePath = Path().apply {
                        moveTo(sx(2.0f), sy(5.8f))
                        cubicTo(sx(5.1f), sy(5.8f), sx(5.6f), sy(11.6f), sx(7.4f), sy(11.6f))
                        cubicTo(sx(9.2f), sy(11.6f), sx(9.6f), sy(6.1f), sx(12.0f), sy(6.1f))
                        cubicTo(sx(14.4f), sy(6.1f), sx(14.8f), sy(11.6f), sx(16.6f), sy(11.6f))
                        cubicTo(sx(18.4f), sy(11.6f), sx(18.9f), sy(5.8f), sx(22.0f), sy(5.8f))
                        lineTo(sx(21.2f), sy(7.6f))
                        cubicTo(sx(19.0f), sy(7.8f), sx(18.6f), sy(13.6f), sx(16.6f), sy(13.6f))
                        cubicTo(sx(14.2f), sy(13.6f), sx(13.7f), sy(8.1f), sx(12.0f), sy(8.1f))
                        cubicTo(sx(10.3f), sy(8.1f), sx(9.8f), sy(13.6f), sx(7.4f), sy(13.6f))
                        cubicTo(sx(5.4f), sy(13.6f), sx(5.0f), sy(7.8f), sx(2.8f), sy(7.6f))
                        close()
                    }

                    val leftWingPath = Path().apply {
                        moveTo(sx(2.7f), sy(8.5f))
                        cubicTo(sx(3.9f), sy(15.5f), sx(6.8f), sy(18.2f), sx(10.4f), sy(18.2f))
                        cubicTo(sx(12.5f), sy(18.2f), sx(14.3f), sy(16.8f), sx(15.7f), sy(14.8f))
                        lineTo(sx(14.1f), sy(13.9f))
                        cubicTo(sx(13.0f), sy(15.5f), sx(11.7f), sy(16.4f), sx(10.3f), sy(16.4f))
                        cubicTo(sx(7.7f), sy(16.4f), sx(5.6f), sy(14.4f), sx(4.5f), sy(8.5f))
                        close()
                    }

                    val rightWingPath = Path().apply {
                        moveTo(sx(21.3f), sy(8.5f))
                        cubicTo(sx(20.1f), sy(15.5f), sx(17.2f), sy(18.2f), sx(13.6f), sy(18.2f))
                        cubicTo(sx(11.5f), sy(18.2f), sx(9.7f), sy(16.8f), sx(8.3f), sy(14.8f))
                        lineTo(sx(9.9f), sy(13.9f))
                        cubicTo(sx(11.0f), sy(15.5f), sx(12.3f), sy(16.4f), sx(13.7f), sy(16.4f))
                        cubicTo(sx(16.3f), sy(16.4f), sx(18.4f), sy(14.4f), sx(19.5f), sy(8.5f))
                        close()
                    }

                    val orbCenter = Offset(sx(12.0f), sy(11.6f))
                    val orbRadius = 1.95f * scale
                    val orbGlowBrush = Brush.radialGradient(
                        colors = listOf(
                            WesalFrostCyan.copy(alpha = 0.55f),
                            WesalFrostCyan.copy(alpha = 0.16f),
                            Color.Transparent,
                        ),
                        center = orbCenter,
                        radius = orbRadius * 2.5f,
                    )
                    val wingBrush = Brush.verticalGradient(
                        colors = listOf(Color.White, WesalFrostCyan),
                        startY = sy(8.5f),
                        endY = sy(18.2f),
                    )
                    val orbCoreBrush = Brush.radialGradient(
                        colors = listOf(Color.White, WesalIceWhite),
                        center = Offset(orbCenter.x - orbRadius * 0.25f, orbCenter.y - orbRadius * 0.25f),
                        radius = orbRadius * 1.4f,
                    )
                    val crestBrush = Brush.verticalGradient(
                        colors = listOf(Color.White, WesalIceWhite),
                        startY = sy(5.8f),
                        endY = sy(13.6f),
                    )

                    onDrawBehind {
                        if (showBadgeSurface) {
                            drawCircle(
                                brush = bgBrush,
                                radius = radius,
                                center = center,
                            )
                            drawCircle(
                                brush = rimBrush,
                                radius = radius - rimStrokeWidth * 0.5f,
                                center = center,
                                style = Stroke(width = rimStrokeWidth),
                            )
                        }
                        drawCircle(
                            brush = orbGlowBrush,
                            radius = orbRadius * 2.5f,
                            center = orbCenter,
                        )
                        drawPath(path = leftWingPath, brush = wingBrush)
                        drawPath(path = rightWingPath, brush = wingBrush)
                        drawPath(path = upperWavePath, brush = crestBrush)
                        drawCircle(
                            brush = orbCoreBrush,
                            radius = orbRadius,
                            center = orbCenter,
                        )
                    }
                },
        ) {}
    }
}
