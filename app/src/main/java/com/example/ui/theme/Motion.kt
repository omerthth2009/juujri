package com.example.ui.theme

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.NavBackStackEntry
import com.example.performance.WesalMemoryProfile

/**
 * Provides whether motion should be reduced based on system animator scale,
 * low-RAM device tier, or power saver mode.
 */
val LocalWesalReducedMotion = staticCompositionLocalOf { false }

/**
 * Evaluates and refreshes reduced-motion state whenever the host lifecycle resumes
 * so toggling "Remove animations" or Battery Saver updates motion immediately.
 */
@Composable
fun rememberWesalReducedMotion(): Boolean {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var reduced by remember(context) {
        mutableStateOf(WesalMemoryProfile.shouldReduceContinuousAnimations(context))
    }
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME || event == Lifecycle.Event.ON_START) {
                reduced = WesalMemoryProfile.shouldReduceContinuousAnimations(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    return reduced
}

/**
 * Centralized motion & choreography system for Wesal.
 * Every screen transition, tab switch, sheet, banner, press interaction, and state change
 * consumes these calibrated timing and spring tokens for a unified, deliberate feel.
 */
object WesalMotion {
    // Calibrated durations (ms)
    const val DurationInstant = 90
    const val DurationFast = 150
    const val DurationNormal = 220
    const val DurationMedium = 280
    const val DurationSlow = 360
    const val DurationShimmer = 1350

    // Refined deceleration / acceleration curves
    val StandardEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
    val ExitEasing = CubicBezierEasing(0.4f, 0f, 1f, 1f)

    // Press / tactile feedback scale tokens
    const val PressScaleSubtle = 0.985f
    const val PressScaleButton = 0.965f
    const val PressScaleCompact = 0.93f

    // Reusable spring & tween specs
    fun <T> tactileSpring(): SpringSpec<T> = spring(
        dampingRatio = 0.78f,
        stiffness = Spring.StiffnessMedium,
    )

    fun <T> snappySpring(): SpringSpec<T> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow,
    )

    fun <T> gentleSpring(): SpringSpec<T> = spring(
        dampingRatio = 0.86f,
        stiffness = Spring.StiffnessLow,
    )

    fun <T> fastTween(delayMillis: Int = 0): TweenSpec<T> = tween(
        durationMillis = DurationFast,
        delayMillis = delayMillis,
        easing = StandardEasing,
    )

    fun <T> normalTween(delayMillis: Int = 0): TweenSpec<T> = tween(
        durationMillis = DurationNormal,
        delayMillis = delayMillis,
        easing = StandardEasing,
    )

    fun <T> exitTween(): TweenSpec<T> = tween(
        durationMillis = DurationFast,
        easing = ExitEasing,
    )

    // Navigation route transitions (RTL-aware SlideDirection.Start / End)
    val screenEnter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = {
        slideIntoContainer(
            towards = AnimatedContentTransitionScope.SlideDirection.Start,
            animationSpec = snappySpring(),
            initialOffset = { it / 4 },
        ) + fadeIn(tween(DurationNormal, easing = StandardEasing))
    }

    val screenExit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
        slideOutOfContainer(
            towards = AnimatedContentTransitionScope.SlideDirection.Start,
            animationSpec = snappySpring(),
            targetOffset = { it / 6 },
        ) + fadeOut(tween(DurationFast, easing = ExitEasing))
    }

    val screenPopEnter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = {
        slideIntoContainer(
            towards = AnimatedContentTransitionScope.SlideDirection.End,
            animationSpec = snappySpring(),
            initialOffset = { it / 6 },
        ) + fadeIn(tween(DurationNormal, easing = StandardEasing))
    }

    val screenPopExit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
        slideOutOfContainer(
            towards = AnimatedContentTransitionScope.SlideDirection.End,
            animationSpec = snappySpring(),
            targetOffset = { it / 4 },
        ) + fadeOut(tween(DurationFast, easing = ExitEasing))
    }

    // Home tab cross-slide transition
    fun tabTransition(direction: Int): ContentTransform {
        return (slideInHorizontally(
            animationSpec = snappySpring(),
            initialOffsetX = { fullWidth -> (fullWidth / 14) * direction },
        ) + fadeIn(tween(DurationNormal, easing = StandardEasing))) togetherWith (slideOutHorizontally(
            animationSpec = tween(DurationFast, easing = ExitEasing),
            targetOffsetX = { fullWidth -> -(fullWidth / 18) * direction },
        ) + fadeOut(tween(DurationFast, easing = ExitEasing)))
    }

    // FAB scale/fade swap across tabs
    val fabSwapTransition: ContentTransform
        get() = (scaleIn(
            initialScale = 0.88f,
            animationSpec = tactileSpring(),
        ) + fadeIn(tween(DurationFast, easing = StandardEasing))) togetherWith (scaleOut(
            targetScale = 0.90f,
            animationSpec = tween(DurationInstant, easing = ExitEasing),
        ) + fadeOut(tween(DurationInstant, easing = ExitEasing)))

    // Loading / Empty / Error / Content state crossfade
    val stateCrossfade: ContentTransform
        get() = (fadeIn(tween(DurationNormal, easing = StandardEasing)) + scaleIn(
            initialScale = 0.985f,
            animationSpec = tween(DurationNormal, easing = StandardEasing),
        )) togetherWith fadeOut(tween(DurationFast, easing = ExitEasing))

    // Banner / inline feedback reveal
    val bannerEnter: EnterTransition
        get() = expandVertically(
            animationSpec = snappySpring(),
        ) + fadeIn(tween(DurationFast, easing = StandardEasing))

    val bannerExit: ExitTransition
        get() = shrinkVertically(
            animationSpec = tween(DurationFast, easing = ExitEasing),
        ) + fadeOut(tween(DurationInstant, easing = ExitEasing))

    // Dialog / modal reveal
    val modalEnter: EnterTransition
        get() = scaleIn(
            initialScale = 0.94f,
            animationSpec = tactileSpring(),
        ) + fadeIn(tween(DurationFast, easing = StandardEasing))

    val modalExit: ExitTransition
        get() = scaleOut(
            targetScale = 0.96f,
            animationSpec = tween(DurationInstant, easing = ExitEasing),
        ) + fadeOut(tween(DurationInstant, easing = ExitEasing))

    // New chat message arrival
    val bubbleArrivalEnter: EnterTransition
        get() = slideInVertically(
            animationSpec = snappySpring(),
            initialOffsetY = { it / 4 },
        ) + fadeIn(tween(DurationFast, easing = StandardEasing))

    // Top-overlay incoming call / voice banner reveal
    val incomingBannerEnter: EnterTransition
        get() = slideInVertically(
            animationSpec = snappySpring(),
            initialOffsetY = { -it },
        ) + fadeIn(tween(DurationNormal, easing = StandardEasing))

    val incomingBannerExit: ExitTransition
        get() = slideOutVertically(
            animationSpec = tween(DurationFast, easing = ExitEasing),
            targetOffsetY = { -it },
        ) + fadeOut(tween(DurationInstant, easing = ExitEasing))

    // Reduced-motion navigation transitions (zero translation, brief or instant fade)
    val reducedScreenEnter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = {
        fadeIn(tween(DurationInstant, easing = StandardEasing))
    }

    val reducedScreenExit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
        fadeOut(tween(DurationInstant, easing = ExitEasing))
    }

    // Shared LazyColumn / LazyRow item animation specs
    fun itemFadeInSpec(reducedMotion: Boolean): FiniteAnimationSpec<Float> =
        if (reducedMotion) snap() else tween(durationMillis = DurationFast, easing = StandardEasing)

    fun itemPlacementSpec(reducedMotion: Boolean): FiniteAnimationSpec<IntOffset> =
        if (reducedMotion) snap() else snappySpring()

    fun itemFadeOutSpec(reducedMotion: Boolean): FiniteAnimationSpec<Float> =
        if (reducedMotion) snap() else tween(durationMillis = DurationInstant, easing = ExitEasing)
}
