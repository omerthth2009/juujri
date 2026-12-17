package com.example.ui.components

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier

@OptIn(ExperimentalSharedTransitionApi::class)
val LocalWesalSharedTransitionScope = compositionLocalOf<SharedTransitionScope?> { null }

val LocalWesalAnimatedVisibilityScope = compositionLocalOf<AnimatedVisibilityScope?> { null }

/**
 * Applies a Compose shared-element transition when both [SharedTransitionScope]
 * and [AnimatedVisibilityScope] are present in the active navigation hierarchy.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.wesalSharedElement(
    key: Any,
    enabled: Boolean = true,
): Modifier {
    if (!enabled) return this
    val sharedScope = LocalWesalSharedTransitionScope.current ?: return this
    val animatedScope = LocalWesalAnimatedVisibilityScope.current ?: return this
    return with(sharedScope) {
        this@wesalSharedElement.sharedElement(
            sharedContentState = rememberSharedContentState(key = key),
            animatedVisibilityScope = animatedScope,
        )
    }
}
