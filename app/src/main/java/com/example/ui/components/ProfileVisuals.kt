package com.example.ui.components

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.AvatarFramePreset
import com.example.data.model.ProfileBadgePreset
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Custom Telegram-inspired glossy vector status badge rendered beside a user's display name.
 * Draws crisp scalable Canvas emblems so badges stay sharp at 15.dp list sizes and 28.dp headers.
 */
@Composable
fun WesalProfileBadgeIcon(
    badge: ProfileBadgePreset,
    size: Dp = 18.dp,
    modifier: Modifier = Modifier,
    badgeTestTag: String? = null,
    onClick: (() -> Unit)? = null,
) {
    if (badge == ProfileBadgePreset.NONE) return

    val interactiveModifier = if (onClick != null) {
        Modifier
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
    } else {
        Modifier
    }

    val tagModifier = if (!badgeTestTag.isNullOrBlank()) {
        Modifier.testTag(badgeTestTag)
    } else {
        Modifier
    }

    val startColor = Color(badge.startColorLong)
    val endColor = Color(badge.endColorLong)
    Box(
        modifier = modifier
            .then(tagModifier)
            .size(size)
            .semantics { contentDescription = "شارة ${badge.labelAr}" }
            .then(interactiveModifier),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val brush = Brush.linearGradient(
                        colors = listOf(startColor, endColor),
                        start = Offset(0f, 0f),
                        end = Offset(this.size.width, this.size.height),
                    )
                    onDrawBehind {
                        when (badge) {
                            ProfileBadgePreset.NONE -> Unit
                            ProfileBadgePreset.VERIFIED_CHECK -> drawTelegramVerifiedSeal(brush)
                            ProfileBadgePreset.PREMIUM_STAR -> drawTelegramPremiumStar(brush)
                            ProfileBadgePreset.CROWN_GOLD -> drawRoyalCrown(brush)
                            ProfileBadgePreset.DIAMOND_GEM -> drawFacetedDiamond(brush)
                            ProfileBadgePreset.FLAME_STREAK -> drawFlameBadge(brush)
                            ProfileBadgePreset.HEART_PULSE -> drawHeartBadge(brush)
                            ProfileBadgePreset.BOLT_FLASH -> drawBoltBadge(brush)
                            ProfileBadgePreset.CRESCENT_NIGHT -> drawCrescentBadge(brush)
                            ProfileBadgePreset.ROCKET_PRO -> drawRocketBadge(brush)
                            ProfileBadgePreset.SHIELD_TRUST -> drawShieldBadge(brush)
                            ProfileBadgePreset.COFFEE_CHILL -> drawCoffeeBadge(brush)
                        }
                    }
                },
        )
    }
}

private fun DrawScope.drawTelegramVerifiedSeal(brush: Brush) {
    val w = size.width
    val h = size.height
    val cx = w / 2f
    val cy = h / 2f
    val outerR = min(w, h) * 0.49f
    val innerR = outerR * 0.79f
    val points = 16
    val sealPath = Path()
    for (i in 0 until points) {
        val angle = (i * 2.0 * PI / points) - PI / 2.0
        val r = if (i % 2 == 0) outerR else innerR
        val px = cx + (r * cos(angle)).toFloat()
        val py = cy + (r * sin(angle)).toFloat()
        if (i == 0) sealPath.moveTo(px, py) else sealPath.lineTo(px, py)
    }
    sealPath.close()
    drawPath(sealPath, brush = brush)

    // Subtle specular highlight ring inside the seal
    drawCircle(
        color = Color.White.copy(alpha = 0.22f),
        radius = innerR * 0.86f,
        center = Offset(cx, cy),
        style = Stroke(width = w * 0.04f),
    )

    // Crisp white checkmark
    val checkPath = Path().apply {
        moveTo(w * 0.29f, h * 0.51f)
        lineTo(w * 0.44f, h * 0.66f)
        lineTo(w * 0.72f, h * 0.35f)
    }
    drawPath(
        path = checkPath,
        color = Color.White,
        style = Stroke(
            width = w * 0.125f,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
        ),
    )
}

private fun DrawScope.drawTelegramPremiumStar(brush: Brush) {
    val w = size.width
    val h = size.height
    val cx = w / 2f
    val cy = h / 2f
    val outerR = min(w, h) * 0.48f
    val innerR = outerR * 0.42f
    val starPath = Path()
    for (i in 0 until 10) {
        val angle = (i * PI / 5.0) - PI / 2.0
        val r = if (i % 2 == 0) outerR else innerR
        val px = cx + (r * cos(angle)).toFloat()
        val py = cy + (r * sin(angle)).toFloat()
        if (i == 0) starPath.moveTo(px, py) else starPath.lineTo(px, py)
    }
    starPath.close()
    drawPath(starPath, brush = brush)

    // Diagonal curved specular swoosh like Telegram Premium star
    val glint = Path().apply {
        moveTo(w * 0.34f, h * 0.54f)
        quadraticTo(w * 0.49f, h * 0.46f, w * 0.62f, h * 0.33f)
    }
    drawPath(
        path = glint,
        color = Color.White.copy(alpha = 0.88f),
        style = Stroke(width = w * 0.075f, cap = StrokeCap.Round),
    )
}

private fun DrawScope.drawRoyalCrown(brush: Brush) {
    val w = size.width
    val h = size.height
    val crownPath = Path().apply {
        moveTo(w * 0.12f, h * 0.74f)
        lineTo(w * 0.08f, h * 0.34f)
        lineTo(w * 0.31f, h * 0.52f)
        lineTo(w * 0.50f, h * 0.20f)
        lineTo(w * 0.69f, h * 0.52f)
        lineTo(w * 0.92f, h * 0.34f)
        lineTo(w * 0.88f, h * 0.74f)
        close()
    }
    drawPath(crownPath, brush = brush)
    drawRoundRect(
        brush = brush,
        topLeft = Offset(w * 0.14f, h * 0.78f),
        size = Size(w * 0.72f, h * 0.11f),
        cornerRadius = CornerRadius(w * 0.05f, w * 0.05f),
    )
    // Crown peak jewels
    drawCircle(Color.White.copy(alpha = 0.92f), radius = w * 0.055f, center = Offset(w * 0.50f, h * 0.17f))
    drawCircle(Color.White.copy(alpha = 0.85f), radius = w * 0.042f, center = Offset(w * 0.09f, h * 0.31f))
    drawCircle(Color.White.copy(alpha = 0.85f), radius = w * 0.042f, center = Offset(w * 0.91f, h * 0.31f))
}

private fun DrawScope.drawFacetedDiamond(brush: Brush) {
    val w = size.width
    val h = size.height
    val gem = Path().apply {
        moveTo(w * 0.25f, h * 0.16f)
        lineTo(w * 0.75f, h * 0.16f)
        lineTo(w * 0.95f, h * 0.42f)
        lineTo(w * 0.50f, h * 0.88f)
        lineTo(w * 0.05f, h * 0.42f)
        close()
    }
    drawPath(gem, brush = brush)
    val facet = Path().apply {
        moveTo(w * 0.07f, h * 0.42f)
        lineTo(w * 0.93f, h * 0.42f)
        moveTo(w * 0.35f, h * 0.18f)
        lineTo(w * 0.28f, h * 0.42f)
        lineTo(w * 0.50f, h * 0.85f)
        lineTo(w * 0.72f, h * 0.42f)
        lineTo(w * 0.65f, h * 0.18f)
    }
    drawPath(
        path = facet,
        color = Color.White.copy(alpha = 0.55f),
        style = Stroke(width = w * 0.048f, cap = StrokeCap.Round, join = StrokeJoin.Round),
    )
}

private fun DrawScope.drawFlameBadge(brush: Brush) {
    val w = size.width
    val h = size.height
    val outer = Path().apply {
        moveTo(w * 0.52f, h * 0.06f)
        cubicTo(w * 0.75f, h * 0.28f, w * 0.88f, h * 0.48f, w * 0.82f, h * 0.69f)
        cubicTo(w * 0.77f, h * 0.86f, w * 0.64f, h * 0.94f, w * 0.50f, h * 0.94f)
        cubicTo(w * 0.30f, h * 0.94f, w * 0.16f, h * 0.79f, w * 0.18f, h * 0.60f)
        cubicTo(w * 0.20f, h * 0.42f, w * 0.34f, h * 0.36f, w * 0.36f, h * 0.24f)
        cubicTo(w * 0.44f, h * 0.26f, w * 0.49f, h * 0.16f, w * 0.52f, h * 0.06f)
        close()
    }
    drawPath(outer, brush = brush)
    val core = Path().apply {
        moveTo(w * 0.51f, h * 0.48f)
        cubicTo(w * 0.64f, h * 0.58f, w * 0.66f, h * 0.74f, w * 0.58f, h * 0.83f)
        cubicTo(w * 0.50f, h * 0.89f, w * 0.39f, h * 0.84f, w * 0.38f, h * 0.72f)
        cubicTo(w * 0.37f, h * 0.60f, w * 0.46f, h * 0.55f, w * 0.51f, h * 0.48f)
        close()
    }
    drawPath(core, color = Color(0xFFFEF08A).copy(alpha = 0.92f))
}

private fun DrawScope.drawHeartBadge(brush: Brush) {
    val w = size.width
    val h = size.height
    val heart = Path().apply {
        moveTo(w * 0.50f, h * 0.86f)
        cubicTo(w * 0.15f, h * 0.64f, w * 0.06f, h * 0.38f, w * 0.22f, h * 0.21f)
        cubicTo(w * 0.34f, h * 0.10f, w * 0.48f, h * 0.18f, w * 0.50f, h * 0.28f)
        cubicTo(w * 0.52f, h * 0.18f, w * 0.66f, h * 0.10f, w * 0.78f, h * 0.21f)
        cubicTo(w * 0.94f, h * 0.38f, w * 0.85f, h * 0.64f, w * 0.50f, h * 0.86f)
        close()
    }
    drawPath(heart, brush = brush)
    drawCircle(
        color = Color.White.copy(alpha = 0.58f),
        radius = w * 0.08f,
        center = Offset(w * 0.31f, h * 0.33f),
    )
}

private fun DrawScope.drawBoltBadge(brush: Brush) {
    val w = size.width
    val h = size.height
    val bolt = Path().apply {
        moveTo(w * 0.58f, h * 0.06f)
        lineTo(w * 0.20f, h * 0.54f)
        lineTo(w * 0.48f, h * 0.54f)
        lineTo(w * 0.38f, h * 0.94f)
        lineTo(w * 0.80f, h * 0.44f)
        lineTo(w * 0.52f, h * 0.44f)
        close()
    }
    drawPath(bolt, brush = brush)
    drawPath(
        path = bolt,
        color = Color.White.copy(alpha = 0.35f),
        style = Stroke(width = w * 0.04f, join = StrokeJoin.Round),
    )
}

private fun DrawScope.drawCrescentBadge(brush: Brush) {
    val w = size.width
    val h = size.height
    val outer = Rect(w * 0.12f, h * 0.12f, w * 0.86f, h * 0.88f)
    val moon = Path().apply {
        moveTo(w * 0.62f, h * 0.14f)
        arcTo(outer, -65f, 255f, false)
        quadraticTo(w * 0.45f, h * 0.72f, w * 0.48f, h * 0.45f)
        quadraticTo(w * 0.50f, h * 0.25f, w * 0.62f, h * 0.14f)
        close()
    }
    drawPath(moon, brush = brush)
    // Tiny companion sparkle star
    val sx = w * 0.76f
    val sy = h * 0.28f
    val sr = w * 0.14f
    val star = Path().apply {
        moveTo(sx, sy - sr)
        quadraticTo(sx, sy, sx + sr, sy)
        quadraticTo(sx, sy, sx, sy + sr)
        quadraticTo(sx, sy, sx - sr, sy)
        quadraticTo(sx, sy, sx, sy - sr)
        close()
    }
    drawPath(star, brush = brush)
}

private fun DrawScope.drawRocketBadge(brush: Brush) {
    val w = size.width
    val h = size.height
    // Rounded medallion + upward rocket silhouette
    drawCircle(brush = brush, radius = min(w, h) * 0.48f)
    val body = Path().apply {
        moveTo(w * 0.50f, h * 0.16f)
        cubicTo(w * 0.66f, h * 0.30f, w * 0.68f, h * 0.54f, w * 0.60f, h * 0.68f)
        lineTo(w * 0.40f, h * 0.68f)
        cubicTo(w * 0.32f, h * 0.54f, w * 0.34f, h * 0.30f, w * 0.50f, h * 0.16f)
        close()
    }
    drawPath(body, color = Color.White)
    // Fins
    val leftFin = Path().apply {
        moveTo(w * 0.38f, h * 0.56f)
        lineTo(w * 0.24f, h * 0.72f)
        lineTo(w * 0.40f, h * 0.68f)
        close()
    }
    val rightFin = Path().apply {
        moveTo(w * 0.62f, h * 0.56f)
        lineTo(w * 0.76f, h * 0.72f)
        lineTo(w * 0.60f, h * 0.68f)
        close()
    }
    drawPath(leftFin, color = Color.White.copy(alpha = 0.88f))
    drawPath(rightFin, color = Color.White.copy(alpha = 0.88f))
    // Exhaust flame
    drawCircle(Color(0xFFFDE047), radius = w * 0.08f, center = Offset(w * 0.50f, h * 0.78f))
}

private fun DrawScope.drawShieldBadge(brush: Brush) {
    val w = size.width
    val h = size.height
    val shield = Path().apply {
        moveTo(w * 0.50f, h * 0.08f)
        lineTo(w * 0.86f, h * 0.22f)
        cubicTo(w * 0.86f, h * 0.58f, w * 0.70f, h * 0.80f, w * 0.50f, h * 0.92f)
        cubicTo(w * 0.30f, h * 0.80f, w * 0.14f, h * 0.58f, w * 0.14f, h * 0.22f)
        close()
    }
    drawPath(shield, brush = brush)
    val check = Path().apply {
        moveTo(w * 0.33f, h * 0.50f)
        lineTo(w * 0.46f, h * 0.63f)
        lineTo(w * 0.69f, h * 0.37f)
    }
    drawPath(
        path = check,
        color = Color.White,
        style = Stroke(width = w * 0.105f, cap = StrokeCap.Round, join = StrokeJoin.Round),
    )
}

private fun DrawScope.drawCoffeeBadge(brush: Brush) {
    val w = size.width
    val h = size.height
    drawCircle(brush = brush, radius = min(w, h) * 0.48f)
    // White coffee cup inside medallion
    drawRoundRect(
        color = Color.White,
        topLeft = Offset(w * 0.25f, h * 0.40f),
        size = Size(w * 0.42f, h * 0.32f),
        cornerRadius = CornerRadius(w * 0.12f, w * 0.12f),
    )
    drawArc(
        color = Color.White,
        startAngle = -90f,
        sweepAngle = 180f,
        useCenter = false,
        topLeft = Offset(w * 0.59f, h * 0.44f),
        size = Size(w * 0.18f, h * 0.20f),
        style = Stroke(width = w * 0.065f, cap = StrokeCap.Round),
    )
    // Steam wisps
    drawLine(
        color = Color.White.copy(alpha = 0.9f),
        start = Offset(w * 0.38f, h * 0.32f),
        end = Offset(w * 0.41f, h * 0.21f),
        strokeWidth = w * 0.06f,
        cap = StrokeCap.Round,
    )
    drawLine(
        color = Color.White.copy(alpha = 0.9f),
        start = Offset(w * 0.53f, h * 0.32f),
        end = Offset(w * 0.56f, h * 0.21f),
        strokeWidth = w * 0.06f,
        cap = StrokeCap.Round,
    )
}

@Composable
fun AvatarFramePreviewCircle(
    frame: AvatarFramePreset,
    size: Dp = 32.dp,
) {
    val tokens = com.example.ui.theme.WesalThemeTokens.colors
    val ringBrush = remember(frame) {
        Brush.linearGradient(
            colors = listOf(Color(frame.startColorLong), Color(frame.endColorLong))
        )
    }
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .border(
                width = if (frame == AvatarFramePreset.CLASSIC) 1.5.dp else 3.dp,
                brush = ringBrush,
                shape = CircleShape,
            )
            .padding(4.dp)
            .clip(CircleShape)
            .background(
                if (frame == AvatarFramePreset.CLASSIC) {
                    tokens.surfaceInput
                } else {
                    Color(frame.startColorLong).copy(alpha = 0.22f)
                }
            ),
    )
}

/**
 * Full-screen interactive profile photo preview showing the user's framed avatar, badge, and handle.
 */
@Composable
fun FullscreenAvatarViewerDialog(
    displayName: String,
    username: String?,
    photoBase64: String?,
    colorIndex: Int = 0,
    badge: ProfileBadgePreset = ProfileBadgePreset.NONE,
    frame: AvatarFramePreset = AvatarFramePreset.CLASSIC,
    photoUrl: String? = null,
    onDismiss: () -> Unit,
) {
    val tokens = com.example.ui.theme.WesalThemeTokens.colors
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        CompositionLocalProvider(
            LocalWesalSky provides null,
            LocalWesalInsideSkySource provides false,
        ) {
        val cardInteractionSource = remember { MutableInteractionSource() }
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(tokens.mediaScrim.copy(alpha = 0.94f))
                .clickable(onClick = onDismiss)
                .systemBarsPadding()
                .padding(20.dp),
        ) {
            val avatarSize = (minOf(maxWidth, maxHeight) * 0.48f).coerceIn(132.dp, 220.dp)
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .fillMaxWidth()
                    .padding(top = 48.dp, bottom = 12.dp)
                    .verticalScroll(rememberScrollState())
                    .clickable(
                        interactionSource = cardInteractionSource,
                        indication = null,
                        onClick = {},
                    ),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                WesalAvatar(
                    name = displayName,
                    colorIndex = colorIndex,
                    size = avatarSize,
                    photoBase64 = photoBase64,
                    framePreset = frame,
                    frameGapColor = tokens.surfaceElevated,
                    photoUrl = photoUrl,
                )

                WesalPanel(
                    shape = RoundedCornerShape(com.example.ui.theme.WesalDimens.RadiusLg),
                    containerColor = tokens.surfaceElevated,
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            Text(
                                text = displayName,
                                style = MaterialTheme.typography.titleLarge,
                                color = tokens.inkPrimary,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center,
                            )
                            WesalProfileBadgeIcon(badge = badge, size = 20.dp)
                        }
                        if (!username.isNullOrBlank()) {
                            Text(
                                text = "@$username",
                                style = MaterialTheme.typography.labelLarge,
                                color = tokens.accentInk,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        if (badge != ProfileBadgePreset.NONE || frame != AvatarFramePreset.CLASSIC) {
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = listOfNotNull(
                                    badge.takeIf { it != ProfileBadgePreset.NONE }?.let { "شارة: ${it.labelAr}" },
                                    frame.takeIf { it != AvatarFramePreset.CLASSIC }?.let { "إطار: ${it.labelAr}" },
                                ).joinToString(" • "),
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.inkSecondary,
                            )
                        }
                    }
                }
            }

            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(com.example.ui.theme.WesalDimens.TouchMin)
                    .clip(CircleShape)
                    .background(tokens.surfaceOverlay.copy(alpha = 0.85f))
                    .testTag("fullscreen_avatar_close_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "إغلاق معاينة الصورة",
                    tint = tokens.inkPrimary,
                )
            }
        }
        }
    }
}
