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

private val WesalBrandBluePrimary = Color(0xFF3B56BD)
private val WesalBrandBlueDeep = Color(0xFF2B429B)
private val WesalBrandBlueHighlight = Color(0xFF5673DB)

/**
 * Canonical Wesal (وصال) brand emblem rendered in pure lightweight Jetpack Compose Canvas:
 * royal-blue (#3B56BD) circular crest with the signature white rounded chat bubble
 * and bottom-right downward tail matching the launcher, adaptive icon, splash screen,
 * and notification silhouette.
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
                        colors = listOf(WesalBrandBlueHighlight, WesalBrandBluePrimary, WesalBrandBlueDeep),
                        start = Offset(center.x - radius, center.y - radius),
                        end = Offset(center.x + radius, center.y + radius),
                    )
                    val rimBrush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.34f),
                            Color.White.copy(alpha = 0.08f),
                        ),
                        startY = center.y - radius,
                        endY = center.y + radius,
                    )
                    val rimStrokeWidth = (diameter * 0.025f).coerceAtLeast(1.dp.toPx())

                    // Exact canonical bubble proportions matching ic_launcher_foreground & ic_launcher.png:
                    // bubble width = 0.545 * diameter, rect height = 0.398 * diameter, total height = 0.496 * diameter
                    val bubbleW = diameter * (if (showBadgeSurface) 0.545f else 0.80f)
                    val rectH = bubbleW * (204f / 279f)
                    val tailH = bubbleW * (50f / 279f)
                    val totalH = rectH + tailH
                    val left = center.x - bubbleW * 0.5f
                    val top = center.y - totalH * 0.5f
                    val right = left + bubbleW
                    val rectBottom = top + rectH
                    val tailTipY = rectBottom + tailH
                    val tailRightX = left + bubbleW * 0.817f
                    val tailLeftX = tailRightX - bubbleW * 0.179f
                    val corner = (bubbleW * (18f / 279f)).coerceAtLeast(2.dp.toPx())

                    val bubblePath = Path().apply {
                        moveTo(left + corner, top)
                        lineTo(right - corner, top)
                        quadraticTo(right, top, right, top + corner)
                        lineTo(right, rectBottom - corner)
                        quadraticTo(right, rectBottom, right - corner, rectBottom)
                        lineTo(tailRightX, rectBottom)
                        lineTo(tailRightX, tailTipY)
                        lineTo(tailLeftX, rectBottom)
                        lineTo(left + corner, rectBottom)
                        quadraticTo(left, rectBottom, left, rectBottom - corner)
                        lineTo(left, top + corner)
                        quadraticTo(left, top, left + corner, top)
                        close()
                    }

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
                        drawPath(
                            path = bubblePath,
                            color = Color.White,
                        )
                    }
                },
        ) {}
    }
}
