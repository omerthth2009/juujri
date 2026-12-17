package com.example.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable
fun AppCheckDebugEntryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) = Unit

@Composable
fun AppCheckDebugSettingsRow(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) = Unit

@Composable
fun AppCheckDebugDialog(
    onDismiss: () -> Unit,
    onCopiedMessage: (String) -> Unit = {},
) = Unit
