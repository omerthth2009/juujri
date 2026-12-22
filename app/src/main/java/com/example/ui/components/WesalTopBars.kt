package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.theme.WesalDimens
import com.example.ui.theme.WesalMotion
import com.example.ui.theme.WesalThemeTokens

data class TopBarOverflowAction(
    val label: String,
    val icon: ImageVector? = null,
    val isDestructive: Boolean = false,
    val onClick: () -> Unit,
)

/**
 * Unified top bar container with backdrop blur when safe, status bar padding,
 * and crisp hairline bottom divider.
 */
@Composable
fun WesalHeaderContainer(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val tokens = WesalThemeTokens.colors
    val headerColor = tokens.surfaceBase.copy(alpha = if (tokens.isDark) 0.78f else 0.76f)
    val rimHighlight = tokens.rimHighlight
    Box(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = WesalDimens.ElevationLow,
                shape = RectangleShape,
                clip = false,
                ambientColor = tokens.shadowAmbient,
                spotColor = tokens.shadowAmbient,
            ),
    ) {
        val hasLiveBlur = LocalWesalSky.current != null && !LocalWesalInsideSkySource.current && isWesalNativeGpuSafe()
        Box(
            modifier = Modifier
                .matchParentSize()
                .wesalBackdropBlur(radius = 22, tintColor = headerColor)
                .then(if (hasLiveBlur) Modifier else Modifier.background(headerColor)),
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .drawWithCache {
                    val sheenBrush = Brush.verticalGradient(
                        colors = listOf(rimHighlight, Color.Transparent),
                        endY = 24.dp.toPx(),
                    )
                    onDrawBehind {
                        drawRect(sheenBrush)
                    }
                }
                .statusBarsPadding()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
        ) {
            CompositionLocalProvider(LocalContentColor provides tokens.inkPrimary) {
                content()
            }
            HorizontalDivider(
                thickness = WesalDimens.DividerThickness,
                color = tokens.borderHairline,
            )
        }
    }
}

/**
 * Clean inline rounded search field used across the application (RTL-native).
 */
@Composable
fun WesalSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    testTag: String = "wesal_search_input",
) {
    val tokens = WesalThemeTokens.colors
    val hasQuery = query.isNotEmpty()
    val borderColor by animateColorAsState(
        targetValue = if (hasQuery) tokens.accentInk.copy(alpha = 0.72f) else tokens.borderHairline,
        animationSpec = WesalMotion.fastTween(),
        label = "searchBorder",
    )
    Row(
        modifier = modifier
            .defaultMinSize(minHeight = 42.dp)
            .clip(RoundedCornerShape(WesalDimens.RadiusXl))
            .background(tokens.surfaceInput)
            .border(
                width = if (hasQuery) WesalDimens.HairlineFocusedWidth else WesalDimens.HairlineWidth,
                color = borderColor,
                shape = RoundedCornerShape(WesalDimens.RadiusXl),
            )
            .padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = null,
            tint = if (hasQuery) tokens.accentInk else tokens.inkSecondary,
            modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (query.isEmpty()) {
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.bodyMedium,
                    color = tokens.inkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(
                    color = tokens.inkPrimary,
                ),
                cursorBrush = SolidColor(tokens.accentInk),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(testTag),
            )
        }
        if (query.isNotEmpty()) {
            IconButton(
                onClick = { onQueryChange("") },
                modifier = Modifier
                    .size(40.dp)
                    .testTag("wesal_search_clear_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "مسح البحث",
                    tint = tokens.inkSecondary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
fun WesalOverflowMenuButton(
    actions: List<TopBarOverflowAction>,
    modifier: Modifier = Modifier,
    buttonTestTag: String = "topbar_overflow_button",
) {
    if (actions.isEmpty()) return
    val tokens = WesalThemeTokens.colors
    var expanded by remember { mutableStateOf(false) }

    Box(modifier = modifier) {
        IconButton(
            onClick = { expanded = true },
            modifier = Modifier
                .size(WesalDimens.TouchMin)
                .testTag(buttonTestTag),
        ) {
            Icon(
                imageVector = Icons.Rounded.MoreVert,
                contentDescription = "المزيد من الخيارات",
                tint = tokens.inkSecondary,
                modifier = Modifier.size(WesalDimens.IconLg),
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = tokens.surfaceElevated,
        ) {
            actions.forEach { action ->
                val tintColor = if (action.isDestructive) tokens.statusError else tokens.inkSecondary
                val textColor = if (action.isDestructive) tokens.statusError else tokens.inkPrimary
                DropdownMenuItem(
                    text = {
                        Text(
                            text = action.label,
                            style = MaterialTheme.typography.bodyMedium,
                            color = textColor,
                            fontWeight = FontWeight.Medium,
                        )
                    },
                    leadingIcon = action.icon?.let { ic ->
                        {
                            Icon(
                                imageVector = ic,
                                contentDescription = null,
                                tint = tintColor,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    },
                    onClick = {
                        expanded = false
                        action.onClick()
                    },
                )
            }
        }
    }
}

/**
 * Context-aware top toolbar for main sections with integrated inline search transition.
 */
@Composable
fun WesalSectionTopBar(
    title: String,
    isBrandTitle: Boolean = false,
    titleBadge: String? = null,
    onBack: (() -> Unit)? = null,
    searchEnabled: Boolean = false,
    isSearchExpanded: Boolean = false,
    onSearchExpandedChange: (Boolean) -> Unit = {},
    searchQuery: String = "",
    onSearchQueryChange: (String) -> Unit = {},
    searchPlaceholder: String = "بحث…",
    searchTestTag: String = "wesal_search_input",
    expandedSearchFooter: (@Composable ColumnScope.() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    overflowActions: List<TopBarOverflowAction> = emptyList(),
) {
    val tokens = WesalThemeTokens.colors
    WesalHeaderContainer {
        AnimatedContent(
            targetState = searchEnabled && isSearchExpanded,
            transitionSpec = {
                if (targetState) {
                    (slideInHorizontally(
                        animationSpec = WesalMotion.snappySpring(),
                        initialOffsetX = { it / 10 },
                    ) + fadeIn(WesalMotion.fastTween())) togetherWith fadeOut(WesalMotion.exitTween())
                } else {
                    fadeIn(WesalMotion.fastTween()) togetherWith (slideOutHorizontally(
                        animationSpec = WesalMotion.exitTween(),
                        targetOffsetX = { it / 12 },
                    ) + fadeOut(WesalMotion.exitTween()))
                }
            },
            label = "sectionTopBarSearchMode",
        ) { searching ->
            if (searching) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = WesalDimens.TopBarHeight)
                            .padding(start = 4.dp, end = 14.dp, top = 4.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(
                            onClick = {
                                onSearchQueryChange("")
                                onSearchExpandedChange(false)
                            },
                            modifier = Modifier
                                .size(WesalDimens.TouchMin)
                                .testTag("topbar_search_collapse_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "إغلاق البحث",
                                tint = tokens.inkPrimary,
                                modifier = Modifier.size(WesalDimens.IconLg),
                            )
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        WesalSearchField(
                            query = searchQuery,
                            onQueryChange = onQueryChangeOrFallback(onSearchQueryChange),
                            placeholder = searchPlaceholder,
                            testTag = searchTestTag,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    expandedSearchFooter?.invoke(this)
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = WesalDimens.TopBarHeight)
                        .padding(
                            start = if (onBack != null) 4.dp else 16.dp,
                            end = 6.dp,
                            top = 2.dp,
                            bottom = 2.dp,
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (onBack != null) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier
                                .size(WesalDimens.TouchMin)
                                .testTag("topbar_back_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "رجوع",
                                tint = tokens.inkPrimary,
                                modifier = Modifier.size(WesalDimens.IconLg),
                            )
                        }
                        Spacer(modifier = Modifier.width(2.dp))
                    }

                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = title,
                            style = if (isBrandTitle) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleLarge,
                            color = tokens.inkPrimary,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (!titleBadge.isNullOrBlank()) {
                            WesalBadgePill(text = titleBadge)
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        actions()
                        if (searchEnabled) {
                            IconButton(
                                onClick = { onSearchExpandedChange(true) },
                                modifier = Modifier
                                    .size(WesalDimens.TouchMin)
                                    .testTag("topbar_search_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = "بحث",
                                    tint = tokens.inkSecondary,
                                    modifier = Modifier.size(WesalDimens.IconLg),
                                )
                            }
                        }
                        WesalOverflowMenuButton(actions = overflowActions)
                    }
                }
            }
        }
    }
}

private fun onQueryChangeOrFallback(fn: (String) -> Unit): (String) -> Unit = fn

/**
 * Clean secondary screen top bar with consistent spatial geometry, back button, and title.
 */
@Composable
fun WesalSubScreenTopBar(
    title: String,
    onBack: () -> Unit,
    subtitle: String? = null,
    backTestTag: String = "subscreen_back_button",
    actions: @Composable RowScope.() -> Unit = {},
    overflowActions: List<TopBarOverflowAction> = emptyList(),
) {
    val tokens = WesalThemeTokens.colors
    WesalHeaderContainer {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = WesalDimens.TopBarHeight)
                .padding(start = 4.dp, end = 6.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .size(WesalDimens.TouchMin)
                    .testTag(backTestTag),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "رجوع",
                    tint = tokens.inkPrimary,
                    modifier = Modifier.size(WesalDimens.IconLg),
                )
            }
            Spacer(modifier = Modifier.width(2.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = tokens.inkPrimary,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.inkSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                actions()
                WesalOverflowMenuButton(actions = overflowActions)
            }
        }
    }
}

@Composable
fun WesalConversationHeader(
    isSelectionMode: Boolean,
    isSearchExpanded: Boolean,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onCollapseSearch: () -> Unit,
    selectionContent: @Composable RowScope.() -> Unit,
    normalContent: @Composable RowScope.() -> Unit,
    extraBannerContent: @Composable ColumnScope.() -> Unit = {},
) {
    val tokens = WesalThemeTokens.colors
    WesalHeaderContainer {
        AnimatedContent(
            targetState = when {
                isSelectionMode -> 1
                isSearchExpanded -> 2
                else -> 0
            },
            transitionSpec = {
                fadeIn(WesalMotion.fastTween()) togetherWith fadeOut(WesalMotion.exitTween())
            },
            label = "conversationTopBarMode",
        ) { mode ->
            when (mode) {
                1 -> Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = WesalDimens.TopBarHeight)
                        .padding(start = 4.dp, end = 6.dp, top = 2.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    content = selectionContent,
                )
                2 -> Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = WesalDimens.TopBarHeight)
                        .padding(start = 4.dp, end = 14.dp, top = 4.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = {
                            onSearchQueryChange("")
                            onCollapseSearch()
                        },
                        modifier = Modifier.size(WesalDimens.TouchMin),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "إغلاق البحث",
                            tint = tokens.inkPrimary,
                            modifier = Modifier.size(WesalDimens.IconLg),
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    WesalSearchField(
                        query = searchQuery,
                        onQueryChange = onSearchQueryChange,
                        placeholder = "ابحث داخل هذه المحادثة…",
                        testTag = "in_chat_search_input",
                        modifier = Modifier.weight(1f),
                    )
                }
                else -> Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = WesalDimens.TopBarHeight)
                        .padding(start = 4.dp, end = 6.dp, top = 2.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    content = normalContent,
                )
            }
        }
        extraBannerContent()
    }
}

@Composable
fun WesalActionIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = WesalThemeTokens.colors.inkSecondary,
) {
    IconButton(
        onClick = onClick,
        modifier = modifier.size(WesalDimens.TouchMin),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(WesalDimens.IconLg),
        )
    }
}
