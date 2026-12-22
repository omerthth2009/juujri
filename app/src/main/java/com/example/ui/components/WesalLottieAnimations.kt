package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.airbnb.lottie.LottieProperty
import com.airbnb.lottie.compose.LottieAnimation
import com.airbnb.lottie.compose.LottieCompositionSpec
import com.airbnb.lottie.compose.LottieConstants
import com.airbnb.lottie.compose.animateLottieCompositionAsState
import com.airbnb.lottie.compose.rememberLottieComposition
import com.airbnb.lottie.compose.rememberLottieDynamicProperties
import com.airbnb.lottie.compose.rememberLottieDynamicProperty
import com.example.R
import com.example.ui.theme.WesalDimens
import com.example.ui.theme.WesalThemeTokens

@Composable
fun WesalLottieLoadingIndicator(
    modifier: Modifier = Modifier,
    size: Dp = 56.dp,
    primaryColor: Color = WesalThemeTokens.colors.accentSolid,
    secondaryColor: Color = WesalThemeTokens.colors.accentInk,
) {
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val reducedMotion = com.example.ui.theme.LocalWesalReducedMotion.current
    val isLifecyclePlaying = !reducedMotion && lifecycleState.isAtLeast(Lifecycle.State.STARTED)
    val composition by rememberLottieComposition(
        LottieCompositionSpec.RawRes(R.raw.lottie_wesal_loading)
    )
    val progress by animateLottieCompositionAsState(
        composition = composition,
        iterations = LottieConstants.IterateForever,
        isPlaying = isLifecyclePlaying,
    )
    val primaryArgb = primaryColor.toArgb()
    val secondaryArgb = secondaryColor.toArgb()
    val dynamicProperties = rememberLottieDynamicProperties(
        rememberLottieDynamicProperty(
            property = LottieProperty.STROKE_COLOR,
            value = primaryArgb,
            "OrbOuter", "**",
        ),
        rememberLottieDynamicProperty(
            property = LottieProperty.STROKE_COLOR,
            value = secondaryArgb,
            "OrbInner", "**",
        ),
        rememberLottieDynamicProperty(
            property = LottieProperty.COLOR,
            value = primaryArgb,
            "OrbCore", "**",
        ),
    )

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center,
    ) {
        if (composition != null) {
            LottieAnimation(
                composition = composition,
                progress = { progress },
                dynamicProperties = dynamicProperties,
                modifier = Modifier.size(size),
            )
        } else {
            CircularProgressIndicator(
                color = primaryColor,
                strokeWidth = (size.value * 0.08f).dp.coerceIn(1.8.dp, 3.5.dp),
                modifier = Modifier.size(size * 0.72f),
            )
        }
    }
}

@Composable
fun WesalLottieSuccessBadge(
    modifier: Modifier = Modifier,
    size: Dp = 56.dp,
    accentColor: Color = WesalThemeTokens.colors.statusSuccess,
    checkColor: Color = WesalThemeTokens.colors.onAccentSolid,
    triggerKey: Any = Unit,
    onAnimationFinished: (() -> Unit)? = null,
) {
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val reducedMotion = com.example.ui.theme.LocalWesalReducedMotion.current
    val composition by rememberLottieComposition(
        LottieCompositionSpec.RawRes(R.raw.lottie_wesal_success)
    )
    val animatedProgress by animateLottieCompositionAsState(
        composition = composition,
        iterations = 1,
        isPlaying = !reducedMotion && lifecycleState.isAtLeast(Lifecycle.State.STARTED),
        restartOnPlay = true,
    )
    val progress = if (reducedMotion) 1f else animatedProgress
    val accentArgb = accentColor.toArgb()
    val checkArgb = checkColor.toArgb()
    val dynamicProperties = rememberLottieDynamicProperties(
        rememberLottieDynamicProperty(
            property = LottieProperty.STROKE_COLOR,
            value = accentArgb,
            "SuccessHalo", "**",
        ),
        rememberLottieDynamicProperty(
            property = LottieProperty.COLOR,
            value = accentArgb,
            "SuccessCircle", "**",
        ),
        rememberLottieDynamicProperty(
            property = LottieProperty.STROKE_COLOR,
            value = checkArgb,
            "SuccessCheck", "**",
        ),
    )

    LaunchedEffect(triggerKey, composition, progress) {
        if (composition != null && progress >= 0.99f) {
            onAnimationFinished?.invoke()
        }
    }

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center,
    ) {
        if (composition != null) {
            LottieAnimation(
                composition = composition,
                progress = { progress },
                dynamicProperties = dynamicProperties,
                modifier = Modifier.size(size),
            )
        }
    }
}

@Composable
fun WesalLottieChatLoadingBadge(
    modifier: Modifier = Modifier,
    size: Dp = 52.dp,
    primaryColor: Color = WesalThemeTokens.colors.accentSolid,
    dotColor: Color = WesalThemeTokens.colors.accentInk,
) {
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val reducedMotion = com.example.ui.theme.LocalWesalReducedMotion.current
    val isLifecyclePlaying = !reducedMotion && lifecycleState.isAtLeast(Lifecycle.State.STARTED)
    val composition by rememberLottieComposition(
        LottieCompositionSpec.RawRes(R.raw.lottie_wesal_chat_loading)
    )
    val progress by animateLottieCompositionAsState(
        composition = composition,
        iterations = LottieConstants.IterateForever,
        isPlaying = isLifecyclePlaying,
    )
    val primaryArgb = primaryColor.toArgb()
    val dotArgb = dotColor.toArgb()
    val dynamicProperties = rememberLottieDynamicProperties(
        rememberLottieDynamicProperty(
            property = LottieProperty.STROKE_COLOR,
            value = primaryArgb,
            "ChatBubble", "**",
        ),
        rememberLottieDynamicProperty(
            property = LottieProperty.COLOR,
            value = primaryArgb,
            "ChatBubble", "**",
        ),
        rememberLottieDynamicProperty(
            property = LottieProperty.COLOR,
            value = dotArgb,
            "ChatDot1", "**",
        ),
        rememberLottieDynamicProperty(
            property = LottieProperty.COLOR,
            value = primaryArgb,
            "ChatDot2", "**",
        ),
        rememberLottieDynamicProperty(
            property = LottieProperty.COLOR,
            value = dotArgb,
            "ChatDot3", "**",
        ),
    )

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center,
    ) {
        if (composition != null) {
            LottieAnimation(
                composition = composition,
                progress = { progress },
                dynamicProperties = dynamicProperties,
                modifier = Modifier.size(size),
            )
        } else {
            CircularProgressIndicator(
                color = primaryColor,
                strokeWidth = 2.dp,
                modifier = Modifier.size(size * 0.5f),
            )
        }
    }
}

@Composable
fun WesalLottieStatusPill(
    label: String,
    isSuccess: Boolean,
    modifier: Modifier = Modifier,
    accentColor: Color = if (isSuccess) WesalThemeTokens.colors.statusSuccess else WesalThemeTokens.colors.accentInk,
) {
    val tokens = WesalThemeTokens.colors
    Surface(
        shape = RoundedCornerShape(WesalDimens.RadiusLg),
        color = tokens.surfaceElevated,
        tonalElevation = WesalDimens.ElevationNone,
        shadowElevation = WesalDimens.ElevationMedium,
        border = BorderStroke(WesalDimens.HairlineWidth, accentColor.copy(alpha = 0.34f)),
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (isSuccess) {
                WesalLottieSuccessBadge(
                    size = 24.dp,
                    accentColor = accentColor,
                )
            } else {
                WesalLottieChatLoadingBadge(
                    size = 26.dp,
                    primaryColor = accentColor,
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = tokens.inkPrimary,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

