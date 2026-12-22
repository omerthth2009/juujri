package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.data.media.ApkShareHelper
import com.example.data.model.NotificationTonePreset
import com.example.data.preferences.ThemePreferencesRepository
import com.example.ui.components.AppCheckDebugSettingsRow
import com.example.ui.components.ChatAuroraWallpaper
import com.example.ui.components.FrostedGlassSurface
import com.example.ui.components.GlassGradientButton
import com.example.ui.components.QuickDarkModeToggleButton
import com.example.ui.components.ThemeModeSegmentedBar
import com.example.ui.components.WesalAvatar
import com.example.ui.components.WesalSectionTopBar
import com.example.ui.theme.LocalWesalColors
import com.example.ui.theme.WallpaperPreset
import com.example.ui.theme.WesalDimens
import com.example.ui.theme.WesalThemeMode
import com.example.ui.theme.WesalThemeTokens
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GuestSettingsTab(
    guestName: String,
    guestAbout: String,
    bottomPad: Dp,
    notificationsEnabled: Boolean,
    inAppSoundsEnabled: Boolean,
    notificationTone: NotificationTonePreset,
    wallpaperPreset: WallpaperPreset,
    themePreferencesRepository: ThemePreferencesRepository,
    snackbarHostState: SnackbarHostState,
    shareFailedFallback: String,
    scope: CoroutineScope,
    haptics: HapticFeedback,
    onBack: () -> Unit,
    onShowAppCheckDebug: () -> Unit,
    onTriggerGoogleUpgrade: () -> Unit,
    onExitGuest: () -> Unit,
    themeMode: WesalThemeMode = WesalThemeMode.AUTO,
) {
    val context = LocalContext.current
    val glass = LocalWesalColors.current
    val tokens = WesalThemeTokens.colors

    Column(modifier = Modifier.fillMaxSize()) {
        WesalSectionTopBar(
            title = stringResource(R.string.tab_settings),
            onBack = onBack,
            actions = {
                QuickDarkModeToggleButton(
                    isDark = tokens.isDark,
                    onToggle = {
                        val next = if (tokens.isDark) WesalThemeMode.LIGHT else WesalThemeMode.DARK
                        scope.launch { themePreferencesRepository.setThemeMode(next) }
                    },
                    testTag = "guest_quick_dark_toggle",
                )
            },
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(
                        start = 16.dp,
                        end = 16.dp,
                        top = 12.dp,
                        bottom = bottomPad + 24.dp,
                    ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                FrostedGlassSurface(
                    shape = RoundedCornerShape(WesalDimens.RadiusLg),
                    containerColor = glass.glassHigh,
                    elevation = 0.dp,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        WesalAvatar(name = guestName, size = 60.dp)
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(guestName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Text(guestAbout, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }

                FrostedGlassSurface(
                    shape = RoundedCornerShape(WesalDimens.RadiusLg),
                    containerColor = glass.glassHigh,
                    elevation = 0.dp,
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.NotificationsActive,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(21.dp),
                            )
                            Text("الإشعارات والتنبيهات", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        }
                        HorizontalDivider(color = glass.glassBorderSubtle.copy(alpha = 0.35f), thickness = WesalDimens.DividerThickness)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("تفعيل الإشعارات", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Switch(
                                checked = notificationsEnabled,
                                onCheckedChange = { enabled ->
                                    scope.launch { themePreferencesRepository.setNotificationsEnabled(enabled) }
                                },
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("الاهتزاز اللمسي داخل المحادثات", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "نبضة لمسية خفيفة عند الإرسال والتفاعل بدون أصوات",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = inAppSoundsEnabled,
                                onCheckedChange = { enabled ->
                                    if (enabled) {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                    scope.launch { themePreferencesRepository.setInAppSoundsEnabled(enabled) }
                                },
                            )
                        }
                        HorizontalDivider(color = glass.glassBorderSubtle.copy(alpha = 0.35f), thickness = WesalDimens.DividerThickness)
                        Text("صوت إشعارات النظام", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            NotificationTonePreset.entries.forEach { preset ->
                                val sel = notificationTone == preset
                                FilterChip(
                                    selected = sel,
                                    onClick = {
                                        if (preset != NotificationTonePreset.SILENT) {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                        scope.launch {
                                            themePreferencesRepository.setNotificationTone(preset)
                                        }
                                    },
                                    label = {
                                        Text(
                                            text = preset.labelAr,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Medium,
                                        )
                                    },
                                    shape = RoundedCornerShape(WesalDimens.RadiusSm),
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    ),
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = WesalDimens.TouchMin)
                                        .testTag("guest_tone_chip_${preset.name}"),
                                )
                            }
                        }
                    }
                }

                FrostedGlassSurface(
                    shape = RoundedCornerShape(WesalDimens.RadiusLg),
                    containerColor = glass.glassHigh,
                    elevation = 0.dp,
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Palette,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(21.dp),
                            )
                            Text("المظهر وخلفية المحادثة", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        }

                        ThemeModeSegmentedBar(
                            selectedMode = themeMode,
                            onSelectMode = { mode ->
                                scope.launch { themePreferencesRepository.setThemeMode(mode) }
                            },
                        )

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(98.dp)
                                .clip(RoundedCornerShape(WesalDimens.RadiusMd))
                                .border(0.8.dp, glass.glassBorderSubtle, RoundedCornerShape(WesalDimens.RadiusMd)),
                        ) {
                            ChatAuroraWallpaper(
                                preset = wallpaperPreset,
                                modifier = Modifier.matchParentSize(),
                            )
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.Start)
                                        .clip(RoundedCornerShape(WesalDimens.RadiusMd))
                                        .background(glass.receivedBubble)
                                        .border(0.8.dp, glass.glassBorderHighlight, RoundedCornerShape(WesalDimens.RadiusMd))
                                        .padding(horizontal = 10.dp, vertical = 5.dp),
                                ) {
                                    Text("معاينة خلفية المحادثة", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                                }
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.End)
                                        .clip(RoundedCornerShape(WesalDimens.RadiusMd))
                                        .background(MaterialTheme.colorScheme.primary)
                                        .padding(horizontal = 10.dp, vertical = 5.dp),
                                ) {
                                    Text("تصميم هادئ ومتناغم", style = MaterialTheme.typography.bodySmall, color = Color.White)
                                }
                            }
                        }

                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(WallpaperPreset.entries, key = { it.name }) { preset ->
                                val sel = wallpaperPreset == preset
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(WesalDimens.RadiusMd))
                                        .clickable {
                                            scope.launch { themePreferencesRepository.setWallpaperPreset(preset) }
                                        }
                                        .padding(4.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(56.dp)
                                            .clip(RoundedCornerShape(WesalDimens.RadiusMd))
                                            .background(Brush.linearGradient(listOf(preset.primaryTint, preset.secondaryTint)))
                                            .border(if (sel) 2.5.dp else 0.8.dp, if (sel) MaterialTheme.colorScheme.primary else glass.glassBorderSubtle, RoundedCornerShape(WesalDimens.RadiusMd)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (sel) Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    }
                                    Text(preset.displayName, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }

                FrostedGlassSurface(
                    shape = RoundedCornerShape(WesalDimens.RadiusLg),
                    containerColor = glass.glassHigh,
                    elevation = 0.dp,
                    onClick = {
                        scope.launch {
                            ApkShareHelper.shareAppApk(context).onFailure { err ->
                                snackbarHostState.showSnackbar(
                                    err.localizedMessage ?: shareFailedFallback
                                )
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("guest_share_apk_button"),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(id = R.string.share_app_apk_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = stringResource(id = R.string.share_app_apk_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                if (BuildConfig.DEBUG) {
                    FrostedGlassSurface(
                        shape = RoundedCornerShape(WesalDimens.RadiusLg),
                        containerColor = glass.glassHigh,
                        elevation = 0.dp,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        AppCheckDebugSettingsRow(
                            onClick = onShowAppCheckDebug,
                        )
                    }
                }

                GlassGradientButton(
                    text = "الربط والمزامنة بحساب Google",
                    icon = Icons.Rounded.Lock,
                    onClick = onTriggerGoogleUpgrade,
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedButton(
                    onClick = onExitGuest,
                    shape = RoundedCornerShape(WesalDimens.RadiusLg),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = WesalDimens.ButtonHeightLg),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("العودة إلى شاشة الدخول", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}
