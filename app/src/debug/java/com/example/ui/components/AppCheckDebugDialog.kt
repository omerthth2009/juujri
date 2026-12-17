package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.data.ai.AppCheckDebugInspector
import com.example.data.ai.AppCheckDebugSnapshot
import com.example.ui.theme.WesalDimens
import com.example.ui.theme.WesalThemeTokens
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun AppCheckDebugEntryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = WesalThemeTokens.colors
    TextButton(
        onClick = onClick,
        modifier = modifier
            .defaultMinSize(minHeight = WesalDimens.TouchMin)
            .testTag("auth_app_check_debug_button"),
    ) {
        Icon(
            imageVector = Icons.Rounded.Key,
            contentDescription = "فحص رمز Firebase App Check",
            tint = tokens.accentInk,
            modifier = Modifier.size(16.dp),
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = "App Check Debug Token (Debug Only)",
            style = MaterialTheme.typography.labelMedium,
            color = tokens.accentInk,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
fun AppCheckDebugSettingsRow(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = WesalThemeTokens.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = WesalDimens.TouchMin)
            .clickable(onClick = onClick)
            .padding(horizontal = WesalDimens.CardPadding, vertical = 12.dp)
            .testTag("settings_app_check_debug_row"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Rounded.Key,
            contentDescription = null,
            tint = tokens.accentInk,
            modifier = Modifier.size(22.dp),
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Firebase App Check Debug Token",
                style = MaterialTheme.typography.titleSmall,
                color = tokens.inkPrimary,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "عرض ونسخ رمز App Check الفعلي من SDK في وضع التطوير فقط",
                style = MaterialTheme.typography.bodySmall,
                color = tokens.inkSecondary,
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = tokens.inkMuted,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
fun AppCheckDebugDialog(
    onDismiss: () -> Unit,
    onCopiedMessage: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val tokens = WesalThemeTokens.colors

    var refreshNonce by remember { mutableIntStateOf(0) }
    var snapshot by remember { mutableStateOf(AppCheckDebugSnapshot(isLoading = true)) }

    LaunchedEffect(refreshNonce) {
        snapshot = AppCheckDebugSnapshot(
            isLoading = true,
            firebaseInitialized = snapshot.firebaseInitialized,
            sdkStoredDebugSecret = AppCheckDebugInspector.readSdkStoredDebugSecret(context),
        )
        AppCheckDebugInspector.fetchTokenAsync(
            context = context,
            forceRefresh = false,
        ) { result ->
            snapshot = result
        }
    }

    WesalAlertDialog(
        onDismissRequest = onDismiss,
        title = "Firebase App Check (Debug)",
        confirmText = "إغلاق",
        onConfirm = onDismiss,
        dismissText = null,
        confirmModifier = Modifier.testTag("app_check_debug_close_button"),
        icon = {
            Icon(
                imageVector = Icons.Rounded.Security,
                contentDescription = null,
                tint = tokens.accentInk,
            )
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "وضع التطوير فقط • يتم جلب القيم الفعلية من Firebase App Check SDK عبر getToken(false) بدون توليد أي رموز وهمية.",
                style = MaterialTheme.typography.bodySmall,
                color = tokens.inkSecondary,
            )

            // 1. SDK Debug Secret (from SharedPreferences store populated by DebugAppCheckProvider)
            Surface(
                shape = RoundedCornerShape(WesalDimens.RadiusMd),
                color = tokens.surfaceInput,
                border = BorderStroke(WesalDimens.HairlineWidth, tokens.borderHairline),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "Debug Secret (SDK Store / Console Allowlist)",
                        style = MaterialTheme.typography.labelLarge,
                        color = tokens.inkPrimary,
                        fontWeight = FontWeight.Bold,
                    )
                    val secret = snapshot.sdkStoredDebugSecret
                    if (secret != null) {
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            SelectionContainer {
                                Text(
                                    text = secret,
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                    color = tokens.inkPrimary,
                                    modifier = Modifier.testTag("app_check_debug_secret_value"),
                                )
                            }
                        }
                        WesalSecondaryButton(
                            text = "نسخ Debug Secret",
                            icon = Icons.Rounded.ContentCopy,
                            onClick = {
                                clipboard.setText(AnnotatedString(secret))
                                onCopiedMessage("تم نسخ Debug Secret")
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("copy_app_check_debug_secret_button"),
                        )
                    } else {
                        Text(
                            text = if (snapshot.isLoading) "جارٍ القراءة من SDK…" else "لا يوجد Debug Secret مخزن في SDK حالياً.",
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.inkMuted,
                        )
                    }
                }
            }

            // 2. Actual App Check Token returned asynchronously by FirebaseAppCheck.getInstance().getToken(false)
            Surface(
                shape = RoundedCornerShape(WesalDimens.RadiusMd),
                color = tokens.surfaceInput,
                border = BorderStroke(WesalDimens.HairlineWidth, tokens.borderHairline),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "App Check Token — getToken(false)",
                        style = MaterialTheme.typography.labelLarge,
                        color = tokens.inkPrimary,
                        fontWeight = FontWeight.Bold,
                    )
                    when {
                        snapshot.isLoading -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = tokens.accentInk,
                                )
                                Text(
                                    text = "جارٍ استدعاء FirebaseAppCheck.getInstance().getToken(false)…",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = tokens.inkSecondary,
                                )
                            }
                        }
                        snapshot.appCheckToken != null -> {
                            val tokenText = snapshot.appCheckToken.orEmpty()
                            val expiryFormatted = snapshot.expireTimeMillis?.let { millis ->
                                runCatching {
                                    SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(millis))
                                }.getOrNull()
                            }
                            if (expiryFormatted != null) {
                                Text(
                                    text = "ينتهي في: $expiryFormatted",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tokens.statusSuccess,
                                )
                            }
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                SelectionContainer {
                                    Text(
                                        text = tokenText,
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                        color = tokens.inkPrimary,
                                        modifier = Modifier.testTag("app_check_token_value"),
                                    )
                                }
                            }
                            WesalPrimaryButton(
                                text = "نسخ App Check Token",
                                icon = Icons.Rounded.ContentCopy,
                                onClick = {
                                    clipboard.setText(AnnotatedString(tokenText))
                                    onCopiedMessage("تم نسخ App Check Token")
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("copy_app_check_token_button"),
                            )
                        }
                        else -> {
                            Text(
                                text = snapshot.errorMessage ?: "تعذر الحصول على رمز App Check.",
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.statusError,
                                modifier = Modifier.testTag("app_check_token_error"),
                            )
                        }
                    }
                }
            }

            WesalSecondaryButton(
                text = "إعادة الجلب عبر getToken(false)",
                icon = Icons.Rounded.Refresh,
                enabled = !snapshot.isLoading,
                onClick = { refreshNonce++ },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("refresh_app_check_token_button"),
            )
        }
    }
}
