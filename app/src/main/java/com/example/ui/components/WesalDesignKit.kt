package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.model.UiState
import com.example.ui.theme.WesalDimens
import com.example.ui.theme.WesalMotion
import com.example.ui.theme.WesalThemeTokens

/**
 * Primary grouped panel container replacing scattered floating paper cards.
 * Uses subtle top rim lighting, hairline border, and unified surface ladder.
 */
@Composable
fun WesalPanel(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(WesalDimens.RadiusLg),
    containerColor: Color = WesalThemeTokens.colors.surfaceGrouped,
    borderColor: Color = WesalThemeTokens.colors.borderHairline,
    elevation: Dp = WesalDimens.ElevationNone,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val tokens = WesalThemeTokens.colors
    val interactionSource = remember { MutableInteractionSource() }
    val rimColor = tokens.rimHighlight
    val pressMod = if (onClick != null) {
        Modifier.wesalPressScale(interactionSource, pressedScale = WesalMotion.PressScaleSubtle)
    } else {
        Modifier
    }

    Surface(
        modifier = modifier
            .then(pressMod)
            .clip(shape)
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        interactionSource = interactionSource,
                        indication = LocalIndication.current,
                        onClick = onClick,
                    )
                } else {
                    Modifier
                }
            ),
        shape = shape,
        color = containerColor,
        contentColor = tokens.inkPrimary,
        shadowElevation = elevation,
        border = BorderStroke(WesalDimens.HairlineWidth, borderColor),
    ) {
        Column(
            modifier = Modifier.drawBehind {
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(rimColor, Color.Transparent),
                        endY = (size.height * 0.35f).coerceAtLeast(1f),
                    )
                )
            },
            content = content,
        )
    }
}

/**
 * Unified grouped section container with optional title header above the panel.
 */
@Composable
fun WesalGroupedSection(
    title: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(WesalDimens.ItemGap),
    ) {
        if (!title.isNullOrBlank()) {
            WesalSectionHeader(
                title = title,
                trailing = trailing,
            )
        }
        WesalPanel(
            modifier = Modifier.fillMaxWidth(),
            content = content,
        )
    }
}

/**
 * Cohesive section label header with optional trailing counter or text action.
 */
@Composable
fun WesalSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val tokens = WesalThemeTokens.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = WesalDimens.TightGap),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = tokens.inkSecondary,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.inkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        trailing?.invoke()
    }
}

@Composable
fun WesalListDivider(
    modifier: Modifier = Modifier,
    startIndent: Dp = WesalDimens.CardPadding,
    endIndent: Dp = WesalDimens.CardPadding,
) {
    val tokens = WesalThemeTokens.colors
    HorizontalDivider(
        modifier = modifier.padding(start = startIndent, end = endIndent),
        thickness = WesalDimens.DividerThickness,
        color = tokens.borderSubtle,
    )
}

@Composable
fun WesalPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    height: Dp = WesalDimens.ButtonHeight,
) {
    val tokens = WesalThemeTokens.colors
    val interactionSource = remember { MutableInteractionSource() }
    Button(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interactionSource,
        shape = RoundedCornerShape(WesalDimens.RadiusMd),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = tokens.accentSolid,
            contentColor = tokens.onAccentSolid,
            disabledContainerColor = tokens.surfaceOverlay,
            disabledContentColor = tokens.inkDisabled,
        ),
        elevation = ButtonDefaults.buttonElevation(
            defaultElevation = if (enabled) 2.dp else 0.dp,
            pressedElevation = 0.dp,
            disabledElevation = 0.dp,
        ),
        modifier = modifier
            .wesalPressScale(interactionSource, pressedScale = WesalMotion.PressScaleButton)
            .defaultMinSize(minHeight = height),
    ) {
        if (icon != null) {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(19.dp))
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun WesalSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    height: Dp = WesalDimens.ButtonHeight,
) {
    val tokens = WesalThemeTokens.colors
    val interactionSource = remember { MutableInteractionSource() }
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interactionSource,
        shape = RoundedCornerShape(WesalDimens.RadiusMd),
        border = BorderStroke(
            width = WesalDimens.HairlineWidth,
            color = if (enabled) tokens.borderHairline else tokens.borderSubtle,
        ),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = tokens.surfaceGrouped,
            contentColor = tokens.inkPrimary,
            disabledContentColor = tokens.inkDisabled,
        ),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
        modifier = modifier
            .wesalPressScale(interactionSource, pressedScale = WesalMotion.PressScaleButton)
            .defaultMinSize(minHeight = height),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (enabled) tokens.inkSecondary else tokens.inkDisabled,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun WesalDestructiveButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    val tokens = WesalThemeTokens.colors
    val interactionSource = remember { MutableInteractionSource() }
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interactionSource,
        shape = RoundedCornerShape(WesalDimens.RadiusMd),
        border = BorderStroke(WesalDimens.HairlineWidth, tokens.statusError.copy(alpha = 0.42f)),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = tokens.statusError.copy(alpha = 0.10f),
            contentColor = tokens.statusError,
            disabledContentColor = tokens.inkDisabled,
        ),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
        modifier = modifier
            .wesalPressScale(interactionSource, pressedScale = WesalMotion.PressScaleButton)
            .defaultMinSize(minHeight = WesalDimens.ButtonHeight),
    ) {
        if (icon != null) {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
fun WesalTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String? = null,
    placeholder: String? = null,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    maxLines: Int = if (singleLine) 1 else 4,
    isError: Boolean = false,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    prefix: (@Composable () -> Unit)? = null,
    supportingText: (@Composable () -> Unit)? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
) {
    val tokens = WesalThemeTokens.colors
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = label?.let { { Text(it) } },
        placeholder = placeholder?.let { { Text(it, color = tokens.inkMuted) } },
        singleLine = singleLine,
        maxLines = maxLines,
        isError = isError,
        enabled = enabled,
        readOnly = readOnly,
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        prefix = prefix,
        supportingText = supportingText,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        visualTransformation = visualTransformation,
        shape = RoundedCornerShape(WesalDimens.RadiusMd),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = tokens.inkPrimary,
            unfocusedTextColor = tokens.inkPrimary,
            disabledTextColor = tokens.inkDisabled,
            focusedContainerColor = tokens.surfaceInput,
            unfocusedContainerColor = tokens.surfaceInput,
            disabledContainerColor = tokens.surfaceInput.copy(alpha = 0.6f),
            errorContainerColor = tokens.surfaceInput,
            cursorColor = tokens.accentInk,
            focusedBorderColor = tokens.accentInk,
            unfocusedBorderColor = tokens.borderHairline,
            errorBorderColor = tokens.statusError,
            focusedLabelColor = tokens.accentInk,
            unfocusedLabelColor = tokens.inkSecondary,
            errorLabelColor = tokens.statusError,
        ),
        modifier = modifier,
    )
}

@Composable
fun WesalFilterPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    badgeCount: Int = 0,
) {
    val tokens = WesalThemeTokens.colors
    val interactionSource = remember { MutableInteractionSource() }
    val bgColor by animateColorAsState(
        targetValue = if (selected) tokens.accentSoft else tokens.surfaceInput,
        animationSpec = WesalMotion.fastTween(),
        label = "pillBg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) tokens.accentInk.copy(alpha = 0.50f) else tokens.borderHairline,
        animationSpec = WesalMotion.fastTween(),
        label = "pillBorder",
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) tokens.onAccentSoft else tokens.inkSecondary,
        animationSpec = WesalMotion.fastTween(),
        label = "pillText",
    )

    Surface(
        shape = RoundedCornerShape(WesalDimens.RadiusSm),
        color = bgColor,
        border = BorderStroke(WesalDimens.HairlineWidth, borderColor),
        modifier = modifier
            .defaultMinSize(minHeight = WesalDimens.ChipHeight)
            .wesalPressScale(interactionSource, pressedScale = WesalMotion.PressScaleCompact)
            .clip(RoundedCornerShape(WesalDimens.RadiusSm))
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Tab,
                onClick = onClick,
            ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(16.dp),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = contentColor,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
            )
            if (badgeCount > 0) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (selected) tokens.accentInk else tokens.surfaceOverlay)
                        .padding(horizontal = 6.dp, vertical = 1.dp),
                ) {
                    Text(
                        text = if (badgeCount > 99) "99+" else badgeCount.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selected) tokens.canvasVoid else tokens.inkSecondary,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

@Composable
fun WesalBadgePill(
    text: String,
    modifier: Modifier = Modifier,
    containerColor: Color = WesalThemeTokens.colors.accentSoft,
    contentColor: Color = WesalThemeTokens.colors.onAccentSoft,
    icon: ImageVector? = null,
) {
    Surface(
        shape = RoundedCornerShape(WesalDimens.RadiusXs),
        color = containerColor,
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(13.dp),
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                color = contentColor,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}

enum class WesalBannerTone { INFO, SUCCESS, WARNING, ERROR }

@Composable
fun WesalStatusBanner(
    visible: Boolean,
    message: String,
    modifier: Modifier = Modifier,
    tone: WesalBannerTone = WesalBannerTone.INFO,
    icon: ImageVector? = null,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null,
    actionModifier: Modifier = Modifier,
) {
    val tokens = WesalThemeTokens.colors
    val accent = when (tone) {
        WesalBannerTone.INFO -> tokens.accentInk
        WesalBannerTone.SUCCESS -> tokens.statusSuccess
        WesalBannerTone.WARNING -> tokens.statusWarning
        WesalBannerTone.ERROR -> tokens.statusError
    }
    AnimatedVisibility(
        visible = visible,
        enter = WesalMotion.bannerEnter,
        exit = WesalMotion.bannerExit,
        modifier = modifier,
    ) {
        Surface(
            shape = RoundedCornerShape(WesalDimens.RadiusMd),
            color = accent.copy(alpha = 0.11f),
            border = BorderStroke(WesalDimens.HairlineWidth, accent.copy(alpha = 0.30f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.inkPrimary,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f),
                )
                if (!actionLabel.isNullOrBlank() && onActionClick != null) {
                    TextButton(
                        onClick = onActionClick,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = actionModifier,
                    ) {
                        Text(
                            text = actionLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = accent,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun WesalAlertDialog(
    onDismissRequest: () -> Unit,
    title: String,
    confirmText: String,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
    dismissText: String? = "إلغاء",
    onDismissClick: (() -> Unit)? = null,
    isDestructive: Boolean = false,
    confirmEnabled: Boolean = true,
    confirmModifier: Modifier = Modifier,
    icon: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val tokens = WesalThemeTokens.colors
    AlertDialog(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        containerColor = tokens.surfaceElevated,
        titleContentColor = tokens.inkPrimary,
        textContentColor = tokens.inkSecondary,
        shape = RoundedCornerShape(WesalDimens.RadiusXl),
        icon = icon,
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = tokens.inkPrimary,
                fontWeight = FontWeight.SemiBold,
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                content = content,
            )
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                enabled = confirmEnabled,
                modifier = confirmModifier,
            ) {
                Text(
                    text = confirmText,
                    style = MaterialTheme.typography.labelLarge,
                    color = when {
                        !confirmEnabled -> tokens.inkDisabled
                        isDestructive -> tokens.statusError
                        else -> tokens.accentInk
                    },
                    fontWeight = FontWeight.SemiBold,
                )
            }
        },
        dismissButton = dismissText?.let { label ->
            {
                TextButton(onClick = onDismissClick ?: onDismissRequest) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        color = tokens.inkSecondary,
                    )
                }
            }
        },
    )
}

@Composable
fun <T> WesalStateContainer(
    state: UiState<T>,
    modifier: Modifier = Modifier,
    isEmpty: (T) -> Boolean = { false },
    loadingContent: @Composable () -> Unit = { GlassSkeletonList(count = 6) },
    emptyContent: @Composable () -> Unit = {},
    errorContent: @Composable (String) -> Unit = { err ->
        EmptyStatePanel(
            icon = androidx.compose.material.icons.Icons.Rounded.ErrorOutline,
            title = "تعذر تحميل المحتوى",
            subtitle = err,
            isError = true,
        )
    },
    successContent: @Composable (T) -> Unit,
) {
    AnimatedContent(
        targetState = state,
        transitionSpec = { WesalMotion.stateCrossfade },
        contentKey = { s ->
            when (s) {
                is UiState.Loading -> "loading"
                is UiState.Error -> "error"
                is UiState.Success -> if (isEmpty(s.data)) "empty" else "content"
            }
        },
        modifier = modifier,
        label = "wesalStateContainer",
    ) { target ->
        when (target) {
            is UiState.Loading -> loadingContent()
            is UiState.Error -> errorContent(target.message)
            is UiState.Success -> if (isEmpty(target.data)) emptyContent() else successContent(target.data)
        }
    }
}
