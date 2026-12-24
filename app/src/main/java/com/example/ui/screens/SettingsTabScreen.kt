package com.example.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Mood
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.R
import com.example.ui.components.AppCheckDebugDialog
import com.example.ui.components.AppCheckDebugSettingsRow
import com.example.data.media.ApkShareHelper
import com.example.data.media.MediaCompressor
import com.example.data.model.AvatarFramePreset
import com.example.data.model.EmailPolicy
import com.example.data.model.NotificationTonePreset
import com.example.data.model.PresenceStatus
import com.example.data.model.ProfileBadgePreset
import com.example.data.model.ProfileThemePreset
import com.example.data.model.UiState
import com.example.data.model.UsernameAvailability
import com.example.data.model.UsernamePolicy
import com.example.data.model.UsernameValidationResult
import com.example.data.repository.AuthRepository
import com.example.ui.auth.UsernameAvailabilityFeedback
import com.example.ui.components.AppearanceSettingsCard
import com.example.ui.components.AvatarFramePreviewCircle
import com.example.ui.components.FullscreenAvatarViewerDialog
import com.example.ui.components.QuickDarkModeToggleButton
import com.example.ui.components.WesalAlertDialog
import com.example.ui.components.WesalAvatar
import com.example.ui.components.WesalDestructiveButton
import com.example.ui.components.WesalFilterPill
import com.example.ui.components.WesalListDivider
import com.example.ui.components.WesalPanel
import com.example.ui.components.WesalPrimaryButton
import com.example.ui.components.WesalProfileBadgeIcon
import com.example.ui.components.WesalSectionHeader
import com.example.ui.components.WesalSectionTopBar
import com.example.ui.components.WesalTextField
import com.example.ui.components.wesalInteractiveTilt
import com.example.ui.theme.ObsidianInkPrimary
import com.example.ui.theme.WesalDimens
import com.example.ui.theme.WesalMotion
import com.example.ui.theme.WesalThemeTokens
import com.example.ui.viewmodel.SettingsViewModel
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsTabScreen(
    viewModel: SettingsViewModel,
    authRepository: AuthRepository,
    onOpenChat: (String) -> Unit,
    topPadding: Dp = 0.dp,
    bottomPadding: Dp,
    onShowMessage: (String) -> Unit,
    onOpenAccountBackup: () -> Unit = {},
    onOpenPrivacySecurity: () -> Unit = {},
    onOpenStorageData: () -> Unit = {},
    onOpenAboutLanguage: () -> Unit = {},
    onOpenBookmarks: () -> Unit = {},
    onOpenNotifications: () -> Unit = {},
    onOpenQrIdentity: () -> Unit = {},
    onOpenQrScanner: () -> Unit = {},
    onOpenUserProfile: () -> Unit = {},
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val clipboard = LocalClipboardManager.current
    val appName = stringResource(id = R.string.app_name)
    val shareFailedFallback = stringResource(id = R.string.share_app_apk_failed)
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val tokens = WesalThemeTokens.colors

    val profileState by viewModel.profileState.collectAsStateWithLifecycle()
    val usernameAvailability by viewModel.usernameAvailability.collectAsStateWithLifecycle()
    val wallpaperPreset by viewModel.wallpaperPreset.collectAsStateWithLifecycle()
    val accentPalette by viewModel.accentPalette.collectAsStateWithLifecycle()
    val bubbleStyle by viewModel.bubbleStyle.collectAsStateWithLifecycle()
    val fontScale by viewModel.fontScale.collectAsStateWithLifecycle()
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val appLanguage by viewModel.appLanguage.collectAsStateWithLifecycle()
    val aiFeaturesOptIn by viewModel.aiFeaturesOptIn.collectAsStateWithLifecycle()
    val notificationsEnabled by viewModel.notificationsEnabled.collectAsStateWithLifecycle()
    val inAppSoundsEnabled by viewModel.inAppSoundsEnabled.collectAsStateWithLifecycle()
    val notificationTone by viewModel.notificationTone.collectAsStateWithLifecycle()

    var showEditProfileDialog by remember { mutableStateOf(false) }
    var showAdvancedProfileDialog by remember { mutableStateOf(false) }
    var showFullscreenOwnAvatar by remember { mutableStateOf(false) }
    var showSignOutConfirm by remember { mutableStateOf(false) }
    var isSharingApk by remember { mutableStateOf(false) }
    var showAppCheckDebugDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.events.collect { msg ->
            onShowMessage(msg)
        }
    }

    val user = (profileState as? UiState.Success)?.data

    Column(modifier = modifier.fillMaxSize()) {
        WesalSectionTopBar(
            title = stringResource(id = R.string.tab_settings),
            onBack = onBack,
            actions = {
                QuickDarkModeToggleButton(
                    isDark = tokens.isDark,
                    onToggle = { viewModel.toggleDarkLightMode(tokens.isDark) },
                    testTag = "settings_quick_dark_toggle",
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
                .widthIn(max = WesalDimens.MaxContentWidth)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(
                    start = 16.dp,
                    end = 16.dp,
                    top = 12.dp,
                    bottom = bottomPadding + 24.dp,
                ),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
        WesalPanel(
            containerColor = tokens.surfaceGrouped,
            elevation = WesalDimens.ElevationLow,
            modifier = Modifier
                .fillMaxWidth()
                .wesalInteractiveTilt(maxTiltDegrees = 3.5f, pressScale = WesalMotion.PressScaleSubtle),
        ) {
            val heroBadge = remember(user?.profileBadge) { ProfileBadgePreset.fromRaw(user?.profileBadge) }
            val heroFrame = remember(user?.avatarFrame) { AvatarFramePreset.fromRaw(user?.avatarFrame) }
            val heroCoverBmp by produceState(
                initialValue = MediaCompressor.getCachedBitmap(user?.profileCoverBase64),
                user?.profileCoverBase64,
            ) {
                value = MediaCompressor.decodeBase64ToBitmapAsync(user?.profileCoverBase64)
            }
            val displayName = user?.displayName ?: "مستخدم وصال"
            val myUsername = user?.username?.takeIf { it.isNotBlank() }

            Column(modifier = Modifier.fillMaxWidth()) {
                val readyHeroCoverBmp = heroCoverBmp
                if (readyHeroCoverBmp != null) {
                    Image(
                        bitmap = readyHeroCoverBmp.asImageBitmap(),
                        contentDescription = "غلاف الملف الشخصي",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(76.dp),
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { showFullscreenOwnAvatar = true },
                    ) {
                        WesalAvatar(
                            name = displayName,
                            size = 64.dp,
                            online = true,
                            photoBase64 = user?.photoBase64,
                            photoUrl = user?.photoUrl,
                            framePreset = heroFrame,
                            frameGapColor = tokens.surfaceGrouped,
                        )
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = displayName,
                                style = MaterialTheme.typography.titleLarge,
                                color = tokens.inkPrimary,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            WesalProfileBadgeIcon(
                                badge = heroBadge,
                                size = 19.dp,
                                badgeTestTag = "settings_hero_profile_badge",
                                onClick = { showAdvancedProfileDialog = true },
                            )
                        }

                        if (myUsername != null) {
                            val handle = "@$myUsername"
                            Text(
                                text = handle,
                                style = MaterialTheme.typography.labelLarge,
                                color = tokens.accentInk,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable {
                                        clipboard.setText(AnnotatedString(handle))
                                        onShowMessage("تم نسخ المعرّف $handle")
                                    }
                                    .padding(vertical = 1.dp),
                            )
                        }

                        Text(
                            text = user?.about?.ifBlank { "متاح على وصال" } ?: "متاح على وصال",
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.inkSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )

                        if (user != null) {
                            val pres = user.resolvedPresenceStatus()
                            Text(
                                text = buildString {
                                    append("${pres.badgeEmoji} ${pres.labelAr}")
                                    if (user.customStatusText.isNotBlank()) {
                                        append(" • ${user.customStatusText}")
                                    }
                                    if (!user.email.isNullOrBlank()) {
                                        append(" • ${user.email}")
                                    }
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.inkMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                WesalListDivider(startIndent = 16.dp, endIndent = 16.dp)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = RoundedCornerShape(WesalDimens.RadiusMd),
                        color = tokens.accentSoft,
                        border = BorderStroke(WesalDimens.HairlineWidth, tokens.accentInk.copy(alpha = 0.25f)),
                        onClick = {
                            viewModel.resetUsernameAvailability()
                            showEditProfileDialog = true
                        },
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = WesalDimens.TouchMin)
                            .testTag("edit_profile_button"),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                            modifier = Modifier.padding(horizontal = 8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = "تعديل الملف الشخصي",
                                tint = tokens.onAccentSoft,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "تعديل الملف",
                                style = MaterialTheme.typography.labelMedium,
                                color = tokens.onAccentSoft,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(WesalDimens.RadiusMd),
                        color = tokens.surfaceElevated,
                        border = BorderStroke(WesalDimens.HairlineWidth, tokens.borderHairline),
                        onClick = { showAdvancedProfileDialog = true },
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = WesalDimens.TouchMin)
                            .testTag("customize_profile_appearance_button"),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                            modifier = Modifier.padding(horizontal = 8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = "تخصيص الشارة والإطار",
                                tint = tokens.inkSecondary,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "الإطار والشارة",
                                style = MaterialTheme.typography.labelMedium,
                                color = tokens.inkPrimary,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                            )
                        }
                    }

                    if (myUsername != null) {
                        Surface(
                            shape = RoundedCornerShape(WesalDimens.RadiusMd),
                            color = tokens.surfaceInput,
                            border = BorderStroke(WesalDimens.HairlineWidth, tokens.borderHairline),
                            onClick = onOpenQrIdentity,
                            modifier = Modifier
                                .size(WesalDimens.TouchMin)
                                .testTag("settings_qr_button"),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.QrCode2,
                                    contentDescription = "بطاقة QR الخاصة بي",
                                    tint = tokens.accentInk,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(WesalDimens.RadiusMd),
                            color = tokens.surfaceInput,
                            border = BorderStroke(WesalDimens.HairlineWidth, tokens.borderHairline),
                            onClick = {
                                val shareText = "ابحث عني في $appName: @$myUsername"
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, shareText)
                                }
                                val chooser = Intent.createChooser(intent, "مشاركة معرّفك على $appName").apply {
                                    if (context !is android.app.Activity) {
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                }
                                runCatching { context.startActivity(chooser) }
                                    .onFailure { onShowMessage("لا يوجد تطبيق متاح للمشاركة") }
                            },
                            modifier = Modifier
                                .size(WesalDimens.TouchMin)
                                .testTag("settings_share_username_button"),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Share,
                                    contentDescription = "مشاركة اسم المستخدم",
                                    tint = tokens.inkSecondary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        // Custom Social Presence Card
        if (user != null) {
            var selectedPresence by remember(user.presenceStatus) { mutableStateOf(user.resolvedPresenceStatus()) }
            var customStatusInput by remember(user.customStatusText) { mutableStateOf(user.customStatusText) }
            WesalPanel(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Mood,
                            contentDescription = null,
                            tint = tokens.accentInk,
                            modifier = Modifier.size(20.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "الحالة الاجتماعية المخصصة",
                                style = MaterialTheme.typography.titleMedium,
                                color = tokens.inkPrimary,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "${selectedPresence.badgeEmoji} ${selectedPresence.labelAr}",
                                style = MaterialTheme.typography.labelMedium,
                                color = tokens.accentInk,
                            )
                        }
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        PresenceStatus.entries.forEach { st ->
                            val sel = selectedPresence == st
                            WesalFilterPill(
                                label = "${st.badgeEmoji} ${st.labelAr}",
                                selected = sel,
                                onClick = { selectedPresence = st },
                                modifier = Modifier.testTag("presence_chip_${st.name}"),
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        WesalTextField(
                            value = customStatusInput,
                            onValueChange = { customStatusInput = it.take(60) },
                            label = "رسالة حالة قصيرة (حتى 60 حرفاً)",
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("custom_status_input"),
                        )
                        WesalPrimaryButton(
                            text = "تحديث",
                            onClick = {
                                viewModel.updatePresenceStatus(selectedPresence, customStatusInput)
                            },
                            modifier = Modifier.testTag("save_presence_button"),
                        )
                    }
                }
            }
        }

        WesalSectionHeader(title = stringResource(id = R.string.settings_section_identity))

        WesalPanel(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(vertical = 2.dp)) {
                SettingsListRow(
                    icon = Icons.Rounded.AccountCircle,
                    title = stringResource(id = R.string.settings_profile_title),
                    subtitle = stringResource(id = R.string.settings_profile_subtitle),
                    onClick = onOpenUserProfile,
                    modifier = Modifier.testTag("open_user_profile_screen_card"),
                )
                WesalListDivider(startIndent = 52.dp, endIndent = 16.dp)
                SettingsListRow(
                    icon = Icons.Rounded.AutoAwesome,
                    title = stringResource(id = R.string.settings_appearance_title),
                    subtitle = stringResource(id = R.string.settings_appearance_subtitle),
                    onClick = { showAdvancedProfileDialog = true },
                )
                WesalListDivider(startIndent = 52.dp, endIndent = 16.dp)
                SettingsListRow(
                    icon = Icons.Rounded.Bookmark,
                    title = stringResource(id = R.string.settings_saved_messages_title),
                    subtitle = stringResource(id = R.string.settings_saved_messages_subtitle),
                    onClick = { viewModel.openSavedMessages(onOpenChat) },
                )
                WesalListDivider(startIndent = 52.dp, endIndent = 16.dp)
                SettingsListRow(
                    icon = Icons.Rounded.Star,
                    title = stringResource(id = R.string.settings_bookmarks_title),
                    subtitle = stringResource(id = R.string.settings_bookmarks_subtitle),
                    onClick = onOpenBookmarks,
                )
                WesalListDivider(startIndent = 52.dp, endIndent = 16.dp)
                SettingsListRow(
                    icon = Icons.Rounded.Notifications,
                    title = stringResource(id = R.string.settings_notifications_title),
                    subtitle = stringResource(id = R.string.settings_notifications_subtitle),
                    onClick = onOpenNotifications,
                )
                WesalListDivider(startIndent = 52.dp, endIndent = 16.dp)
                SettingsListRow(
                    icon = Icons.Rounded.QrCode2,
                    title = stringResource(id = R.string.settings_qr_card_title),
                    subtitle = stringResource(id = R.string.settings_qr_card_subtitle),
                    onClick = onOpenQrIdentity,
                )
                WesalListDivider(startIndent = 52.dp, endIndent = 16.dp)
                SettingsListRow(
                    icon = Icons.Rounded.QrCodeScanner,
                    title = stringResource(id = R.string.settings_qr_scan_title),
                    subtitle = stringResource(id = R.string.settings_qr_scan_subtitle),
                    onClick = onOpenQrScanner,
                )
            }
        }

        WesalSectionHeader(title = stringResource(id = R.string.settings_section_language))

        WesalPanel(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(id = R.string.language_card_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = tokens.inkPrimary,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    val languages = listOf(
                        com.example.data.preferences.AppLanguage.ENGLISH,
                        com.example.data.preferences.AppLanguage.ARABIC,
                    )
                    languages.forEach { lang ->
                        WesalFilterPill(
                            label = if (lang == com.example.data.preferences.AppLanguage.ENGLISH) {
                                stringResource(id = R.string.language_english_label)
                            } else {
                                stringResource(id = R.string.language_arabic_label)
                            },
                            selected = appLanguage == lang,
                            onClick = {
                                if (appLanguage != lang) {
                                    com.example.core.i18n.AppLocaleHelper.persistLanguageSync(context, lang)
                                    viewModel.setAppLanguage(lang)
                                    val localizedMsg = com.example.core.i18n.AppLocaleHelper
                                        .localizedContext(context, lang)
                                        .getString(R.string.language_applied_toast)
                                    onShowMessage(localizedMsg)
                                    if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU) {
                                        (context as? android.app.Activity)?.recreate()
                                    }
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_inline_lang_${lang.tag}"),
                        )
                    }
                }
            }
        }

        WesalSectionHeader(title = stringResource(id = R.string.settings_section_account))

        WesalPanel(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(vertical = 2.dp)) {
                SettingsListRow(
                    icon = Icons.Rounded.CloudUpload,
                    title = stringResource(id = R.string.settings_account_backup_title),
                    subtitle = stringResource(id = R.string.settings_account_backup_subtitle),
                    onClick = onOpenAccountBackup,
                )
                WesalListDivider(startIndent = 52.dp, endIndent = 16.dp)
                SettingsListRow(
                    icon = Icons.Rounded.Security,
                    title = stringResource(id = R.string.settings_privacy_security_title),
                    subtitle = stringResource(id = R.string.settings_privacy_security_subtitle),
                    onClick = onOpenPrivacySecurity,
                )
                WesalListDivider(startIndent = 52.dp, endIndent = 16.dp)
                SettingsListRow(
                    icon = Icons.Rounded.Storage,
                    title = stringResource(id = R.string.settings_storage_data_title),
                    subtitle = stringResource(id = R.string.settings_storage_data_subtitle),
                    onClick = onOpenStorageData,
                )
                WesalListDivider(startIndent = 52.dp, endIndent = 16.dp)
                SettingsListRow(
                    icon = Icons.Rounded.Info,
                    title = stringResource(id = R.string.language_and_about_title),
                    subtitle = if (appLanguage == com.example.data.preferences.AppLanguage.ARABIC) {
                        stringResource(id = R.string.settings_language_about_ar)
                    } else {
                        stringResource(id = R.string.settings_language_about_en)
                    },
                    modifier = Modifier.testTag("settings_language_about_row"),
                    onClick = onOpenAboutLanguage,
                )
                WesalListDivider(startIndent = 52.dp, endIndent = 16.dp)
                SettingsListRow(
                    icon = Icons.Rounded.Share,
                    title = stringResource(id = R.string.share_app_apk_title),
                    subtitle = stringResource(id = R.string.share_app_apk_subtitle),
                    modifier = Modifier.testTag("settings_share_apk_row"),
                    onClick = {
                        if (!isSharingApk) {
                            isSharingApk = true
                            scope.launch {
                                ApkShareHelper.shareAppApk(context)
                                    .onFailure { err ->
                                        onShowMessage(err.localizedMessage ?: shareFailedFallback)
                                    }
                                isSharingApk = false
                            }
                        }
                    },
                )
                if (BuildConfig.DEBUG) {
                    WesalListDivider(startIndent = 52.dp, endIndent = 16.dp)
                    AppCheckDebugSettingsRow(
                        onClick = { showAppCheckDebugDialog = true },
                    )
                }
            }
        }

        val switchColors = SwitchDefaults.colors(
            checkedThumbColor = tokens.onAccentSolid,
            checkedTrackColor = tokens.accentSolid,
            uncheckedThumbColor = tokens.inkSecondary,
            uncheckedTrackColor = tokens.surfaceInput,
            uncheckedBorderColor = tokens.borderHairline,
        )

        // Notifications Preferences Card (DataStore persisted)
        WesalPanel(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(WesalDimens.CardPadding),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.NotificationsActive,
                        contentDescription = null,
                        tint = tokens.accentInk,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = "الإشعارات والتنبيهات",
                        style = MaterialTheme.typography.titleMedium,
                        color = tokens.inkPrimary,
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                WesalListDivider(startIndent = 0.dp, endIndent = 0.dp)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = WesalDimens.TouchMin),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "تفعيل الإشعارات",
                            style = MaterialTheme.typography.titleSmall,
                            color = tokens.inkPrimary,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "إشعارات الرسائل الواردة والتنبيهات",
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.inkSecondary,
                        )
                    }
                    Switch(
                        checked = notificationsEnabled,
                        onCheckedChange = viewModel::setNotificationsEnabled,
                        colors = switchColors,
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = WesalDimens.TouchMin),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "الاهتزاز اللمسي داخل المحادثات",
                            style = MaterialTheme.typography.titleSmall,
                            color = tokens.inkPrimary,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "نبضة لمسية خفيفة عند إرسال الرسائل والتفاعل بدون أصوات",
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.inkSecondary,
                        )
                    }
                    Switch(
                        checked = inAppSoundsEnabled,
                        onCheckedChange = { enabled ->
                            if (enabled) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            viewModel.setInAppSoundsEnabled(enabled)
                        },
                        colors = switchColors,
                    )
                }

                WesalListDivider(startIndent = 0.dp, endIndent = 0.dp)

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = tokens.accentInk,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "صوت إشعارات النظام",
                        style = MaterialTheme.typography.titleSmall,
                        color = tokens.inkPrimary,
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    NotificationTonePreset.entries.forEach { preset ->
                        val selected = notificationTone == preset
                        WesalFilterPill(
                            label = preset.labelAr,
                            selected = selected,
                            onClick = {
                                if (preset != NotificationTonePreset.SILENT) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                viewModel.setNotificationTone(preset, context)
                            },
                            modifier = Modifier.testTag("tone_chip_${preset.name}"),
                        )
                    }
                }
            }
        }

        // Optional Gemini AI Tools Card (Strict Opt-In, disabled by default)
        WesalPanel(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = WesalDimens.TouchMin)
                    .padding(WesalDimens.CardPadding),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = tokens.accentInk,
                        modifier = Modifier.size(20.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "الأدوات الذكية الاختيارية (AI)",
                            style = MaterialTheme.typography.titleMedium,
                            color = tokens.inkPrimary,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "ترجمة الرسائل وتلخيص المحادثات واقتراح ردود سريعة عند طلبك فقط",
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.inkSecondary,
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Switch(
                    checked = aiFeaturesOptIn,
                    onCheckedChange = viewModel::setAiFeaturesOptIn,
                    colors = switchColors,
                    modifier = Modifier.testTag("settings_ai_opt_in_switch"),
                )
            }
        }

        AppearanceSettingsCard(
            wallpaperPreset = wallpaperPreset,
            accentPalette = accentPalette,
            bubbleStyle = bubbleStyle,
            fontScale = fontScale,
            themeMode = themeMode,
            onSelectThemeMode = viewModel::setThemeMode,
            onSelectWallpaper = viewModel::setWallpaperPreset,
            onSelectAccent = viewModel::setAccentPalette,
            onSelectBubbleStyle = viewModel::setBubbleStyle,
            onFontScaleChange = viewModel::setFontScale,
        )

        // Sign Out Button
        WesalDestructiveButton(
            text = stringResource(id = R.string.sign_out),
            icon = Icons.AutoMirrored.Rounded.Logout,
            onClick = { showSignOutConfirm = true },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("sign_out_button"),
        )
    }
    }

    if (showEditProfileDialog) {
        var nameInput by remember(user?.uid) { mutableStateOf(user?.displayName ?: "") }
        var usernameInput by remember(user?.uid) { mutableStateOf(user?.username.orEmpty()) }
        var emailInput by remember(user?.uid) { mutableStateOf(user?.email.orEmpty()) }
        var aboutInput by remember(user?.uid) { mutableStateOf(user?.about ?: "متاح على وصال") }
        var pendingPhotoBase64 by remember(user?.uid) { mutableStateOf<String?>(null) }
        var clearPhotoRequested by remember(user?.uid) { mutableStateOf(false) }
        var isSaving by remember { mutableStateOf(false) }
        var saveError by remember { mutableStateOf<String?>(null) }

        LaunchedEffect(showEditProfileDialog) {
            viewModel.onUsernameDraftChanged(usernameInput)
        }

        val avatarPickerLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.PickVisualMedia(),
            onResult = { uri ->
                if (uri != null) {
                    scope.launch {
                        MediaCompressor.compressAvatarToBase64(context, uri)
                            .onSuccess { b64 ->
                                pendingPhotoBase64 = b64
                                clearPhotoRequested = false
                            }
                            .onFailure { err ->
                                onShowMessage(err.localizedMessage ?: "تعذر معالجة الصورة")
                            }
                    }
                }
            },
        )

        val previewPhoto = when {
            clearPhotoRequested -> null
            pendingPhotoBase64 != null -> pendingPhotoBase64
            else -> user?.photoBase64
        }

        val normalizedDraft = UsernamePolicy.normalizeKey(usernameInput)
        val currentNormalized = user?.normalizedUsername?.takeIf { it.isNotBlank() }
            ?: user?.username?.lowercase().orEmpty()
        val isLocalValid = UsernamePolicy.validate(usernameInput) is UsernameValidationResult.Valid
        val isUsernameReady = isLocalValid && (
            usernameAvailability is UsernameAvailability.Available ||
                usernameAvailability is UsernameAvailability.OwnCurrent ||
                (normalizedDraft.isNotEmpty() && normalizedDraft == currentNormalized)
            )
        val emailTrimmed = emailInput.trim()
        val emailValidationError = if (emailTrimmed.isNotEmpty()) EmailPolicy.validate(emailTrimmed) else null
        val canSave = nameInput.trim().isNotEmpty() && isUsernameReady && emailValidationError == null && !isSaving

        WesalAlertDialog(
            onDismissRequest = {
                if (!isSaving) {
                    viewModel.resetUsernameAvailability()
                    showEditProfileDialog = false
                }
            },
            title = "تعديل الملف الشخصي",
            confirmText = if (isSaving) "جارٍ الحفظ..." else "حفظ",
            confirmEnabled = canSave,
            confirmModifier = Modifier.testTag("edit_profile_save_button"),
            onConfirm = {
                isSaving = true
                saveError = null
                viewModel.updateProfile(
                    displayName = nameInput,
                    about = aboutInput,
                    username = usernameInput,
                    email = emailTrimmed.takeIf { it.isNotEmpty() },
                    photoBase64 = pendingPhotoBase64,
                    clearPhoto = clearPhotoRequested,
                    onError = { msg ->
                        saveError = msg
                        isSaving = false
                    },
                    onSaved = {
                        isSaving = false
                        viewModel.resetUsernameAvailability()
                        showEditProfileDialog = false
                    },
                )
            },
            dismissText = "إلغاء",
            onDismissClick = {
                if (!isSaving) {
                    viewModel.resetUsernameAvailability()
                    showEditProfileDialog = false
                }
            },
        ) {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    WesalAvatar(
                        name = nameInput.ifBlank { "وصال" },
                        size = 64.dp,
                        photoBase64 = previewPhoto,
                        photoUrl = if (!clearPhotoRequested && pendingPhotoBase64 == null) user?.photoUrl else null,
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(
                            onClick = {
                                avatarPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                        ) {
                            Icon(Icons.Rounded.CameraAlt, contentDescription = null, tint = tokens.accentInk, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("اختيار صورة شخصية", color = tokens.accentInk)
                        }
                        if (!previewPhoto.isNullOrBlank()) {
                            TextButton(
                                onClick = {
                                    pendingPhotoBase64 = null
                                    clearPhotoRequested = true
                                },
                            ) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = tokens.statusError, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("إزالة الصورة", color = tokens.statusError)
                            }
                        }
                    }
                }
                WesalTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it.take(60) },
                    label = "الاسم الظاهر",
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("edit_profile_name_input"),
                )
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    WesalTextField(
                        value = usernameInput,
                        onValueChange = { raw ->
                            val cleaned = raw
                                .removePrefix("@")
                                .replace(" ", "")
                                .take(UsernamePolicy.MAX_LENGTH)
                            usernameInput = cleaned
                            saveError = null
                            viewModel.onUsernameDraftChanged(cleaned)
                        },
                        label = "اسم المستخدم (@username)",
                        prefix = { Text("@", color = tokens.inkSecondary) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Ascii,
                            imeAction = ImeAction.Next,
                        ),
                        isError = usernameAvailability is UsernameAvailability.Invalid ||
                            usernameAvailability is UsernameAvailability.Taken ||
                            usernameAvailability is UsernameAvailability.Error,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("edit_profile_username_input"),
                    )
                }
                UsernameAvailabilityFeedback(
                    availability = usernameAvailability,
                    onRetry = { viewModel.onUsernameDraftChanged(usernameInput, forceRetry = true) },
                )
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    WesalTextField(
                        value = emailInput,
                        onValueChange = { raw ->
                            emailInput = raw.replace(" ", "").take(EmailPolicy.MAX_LENGTH)
                            saveError = null
                        },
                        label = "البريد الإلكتروني",
                        placeholder = "name@example.com",
                        singleLine = true,
                        isError = emailValidationError != null,
                        supportingText = emailValidationError?.let { errText ->
                            { Text(errText, color = tokens.statusError) }
                        },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Email,
                            imeAction = ImeAction.Next,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("edit_profile_email_input"),
                    )
                }
                WesalTextField(
                    value = aboutInput,
                    onValueChange = { aboutInput = it.take(140) },
                    label = "النبذة / الحالة",
                    singleLine = false,
                    maxLines = 2,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("edit_profile_about_input"),
                )
                if (isSaving) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = tokens.accentInk,
                        )
                        Text(
                            text = "جارٍ حفظ التعديلات...",
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.inkSecondary,
                        )
                    }
                }
                if (!saveError.isNullOrBlank()) {
                    Text(
                        text = saveError.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.statusError,
                    )
                }
            }
        }
    }

    if (showAdvancedProfileDialog && user != null) {
        var selectedTheme by remember(user.profileTheme) {
            mutableStateOf(ProfileThemePreset.fromRaw(user.profileTheme))
        }
        var selectedBadge by remember(user.profileBadge) {
            mutableStateOf(ProfileBadgePreset.fromRaw(user.profileBadge))
        }
        var selectedFrame by remember(user.avatarFrame) {
            mutableStateOf(AvatarFramePreset.fromRaw(user.avatarFrame))
        }
        var pendingCover by remember(user.uid) { mutableStateOf<String?>(null) }
        var clearCoverRequested by remember(user.uid) { mutableStateOf(false) }
        var link1 by remember(user.profileLinks) { mutableStateOf(user.profileLinks.getOrElse(0) { "" }) }
        var link2 by remember(user.profileLinks) { mutableStateOf(user.profileLinks.getOrElse(1) { "" }) }
        var link3 by remember(user.profileLinks) { mutableStateOf(user.profileLinks.getOrElse(2) { "" }) }
        var isSavingAdv by remember { mutableStateOf(false) }

        val coverPickerLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.PickVisualMedia(),
            onResult = { uri ->
                if (uri != null) {
                    scope.launch {
                        MediaCompressor.compressCoverToBase64(context, uri)
                            .onSuccess { b64 ->
                                pendingCover = b64
                                clearCoverRequested = false
                            }
                            .onFailure { err ->
                                onShowMessage(err.localizedMessage ?: "تعذر معالجة صورة الغلاف")
                            }
                    }
                }
            },
        )

        val previewCover = when {
            clearCoverRequested -> null
            pendingCover != null -> pendingCover
            else -> user.profileCoverBase64?.takeIf { it.isNotBlank() }
        }
        val previewBmp by produceState(
            initialValue = MediaCompressor.getCachedBitmap(previewCover),
            previewCover,
        ) {
            value = MediaCompressor.decodeBase64ToBitmapAsync(previewCover)
        }

        WesalAlertDialog(
            onDismissRequest = { if (!isSavingAdv) showAdvancedProfileDialog = false },
            title = "تخصيص الشارة والإطار والملف",
            confirmText = if (isSavingAdv) "جارٍ الحفظ..." else "حفظ",
            confirmEnabled = !isSavingAdv,
            confirmModifier = Modifier.testTag("save_advanced_profile_button"),
            onConfirm = {
                isSavingAdv = true
                viewModel.updateAdvancedProfile(
                    profileTheme = selectedTheme.name,
                    profileCoverBase64 = pendingCover,
                    clearCover = clearCoverRequested,
                    profileLinks = listOf(link1, link2, link3),
                    profileBadge = selectedBadge.name,
                    avatarFrame = selectedFrame.name,
                    onError = { isSavingAdv = false },
                    onSaved = {
                        isSavingAdv = false
                        showAdvancedProfileDialog = false
                    },
                )
            },
            dismissText = "إلغاء",
            onDismissClick = { if (!isSavingAdv) showAdvancedProfileDialog = false },
        ) {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Live Hero Preview Card (Cover + Framed Avatar + Name + Telegram Badge)
                Surface(
                    shape = RoundedCornerShape(WesalDimens.RadiusLg),
                    color = tokens.surfaceInput,
                    border = BorderStroke(WesalDimens.HairlineWidth, tokens.borderHairline),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(modifier = Modifier.fillMaxWidth()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(74.dp)
                                    .background(
                                        Brush.linearGradient(
                                            listOf(
                                                Color(selectedTheme.startColorLong),
                                                Color(selectedTheme.endColorLong),
                                            )
                                        )
                                    ),
                            ) {
                                val readyPreviewBmp = previewBmp
                                if (readyPreviewBmp != null) {
                                    Image(
                                        bitmap = readyPreviewBmp.asImageBitmap(),
                                        contentDescription = "معاينة الغلاف",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .padding(top = 42.dp)
                                    .border(2.5.dp, tokens.surfaceInput, CircleShape)
                                    .clip(CircleShape),
                            ) {
                                WesalAvatar(
                                    name = user.displayName.ifBlank { "وصال" },
                                    size = 62.dp,
                                    photoBase64 = user.photoBase64,
                                    photoUrl = user.photoUrl,
                                    framePreset = selectedFrame,
                                    frameGapColor = tokens.surfaceInput,
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier.padding(horizontal = 12.dp),
                        ) {
                            Text(
                                text = user.displayName.ifBlank { "مستخدم وصال" },
                                style = MaterialTheme.typography.titleSmall,
                                color = tokens.inkPrimary,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            WesalProfileBadgeIcon(badge = selectedBadge, size = 18.dp)
                        }
                        Text(
                            text = "${selectedBadge.labelAr} • ${selectedFrame.labelAr}",
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.inkSecondary,
                            modifier = Modifier.padding(bottom = 10.dp),
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = {
                            coverPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                    ) {
                        Icon(Icons.Rounded.CameraAlt, contentDescription = null, tint = tokens.accentInk, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("اختيار صورة غلاف", color = tokens.accentInk)
                    }
                    if (!previewCover.isNullOrBlank()) {
                        TextButton(
                            onClick = {
                                pendingCover = null
                                clearCoverRequested = true
                            },
                        ) {
                            Text("إزالة الغلاف", color = tokens.statusError)
                        }
                    }
                }

                Text(
                    text = "شارة بجانب الاسم (بأسلوب تلجرام)",
                    style = MaterialTheme.typography.labelLarge,
                    color = tokens.inkPrimary,
                    fontWeight = FontWeight.Bold,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ProfileBadgePreset.entries.forEach { badge ->
                        val sel = selectedBadge == badge
                        Surface(
                            shape = RoundedCornerShape(WesalDimens.RadiusMd),
                            color = if (sel) tokens.accentSoft else tokens.surfaceInput,
                            border = BorderStroke(
                                width = if (sel) 1.4.dp else WesalDimens.HairlineWidth,
                                color = if (sel) tokens.accentInk else tokens.borderHairline,
                            ),
                            onClick = { selectedBadge = badge },
                            modifier = Modifier
                                .defaultMinSize(minHeight = 40.dp)
                                .testTag("badge_preset_${badge.name}"),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            ) {
                                if (badge != ProfileBadgePreset.NONE) {
                                    WesalProfileBadgeIcon(badge = badge, size = 18.dp)
                                }
                                Text(
                                    text = badge.labelAr,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (sel) tokens.onAccentSoft else tokens.inkSecondary,
                                    fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                )
                            }
                        }
                    }
                }

                Text(
                    text = "إطار الصورة الشخصية",
                    style = MaterialTheme.typography.labelLarge,
                    color = tokens.inkPrimary,
                    fontWeight = FontWeight.Bold,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AvatarFramePreset.entries.forEach { frame ->
                        val sel = selectedFrame == frame
                        Surface(
                            shape = RoundedCornerShape(WesalDimens.RadiusMd),
                            color = if (sel) tokens.accentSoft else tokens.surfaceInput,
                            border = BorderStroke(
                                width = if (sel) 1.4.dp else WesalDimens.HairlineWidth,
                                color = if (sel) tokens.accentInk else tokens.borderHairline,
                            ),
                            onClick = { selectedFrame = frame },
                            modifier = Modifier
                                .defaultMinSize(minHeight = 40.dp)
                                .testTag("frame_preset_${frame.name}"),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            ) {
                                AvatarFramePreviewCircle(frame = frame, size = 22.dp)
                                Text(
                                    text = frame.labelAr,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (sel) tokens.onAccentSoft else tokens.inkSecondary,
                                    fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                )
                            }
                        }
                    }
                }

                Text(
                    text = "ثيم بطاقة الملف الشخصي",
                    style = MaterialTheme.typography.labelLarge,
                    color = tokens.inkPrimary,
                    fontWeight = FontWeight.Bold,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ProfileThemePreset.entries.forEach { preset ->
                        val sel = selectedTheme == preset
                        Surface(
                            shape = RoundedCornerShape(WesalDimens.RadiusMd),
                            color = if (sel) Color(preset.startColorLong) else tokens.surfaceInput,
                            border = BorderStroke(
                                width = WesalDimens.HairlineWidth,
                                color = if (sel) Color(preset.endColorLong) else tokens.borderHairline,
                            ),
                            modifier = Modifier
                                .clip(RoundedCornerShape(WesalDimens.RadiusMd))
                                .clickable { selectedTheme = preset },
                        ) {
                            Text(
                                text = preset.labelAr,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (sel) ObsidianInkPrimary else tokens.inkSecondary,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            )
                        }
                    }
                }

                Text(
                    text = "روابط ملفك الشخصي (حتى 3 روابط)",
                    style = MaterialTheme.typography.labelLarge,
                    color = tokens.inkPrimary,
                    fontWeight = FontWeight.Bold,
                )
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        WesalTextField(
                            value = link1,
                            onValueChange = { link1 = it.take(180) },
                            label = "الرابط 1 (https://...)",
                            leadingIcon = { Icon(Icons.Rounded.Link, contentDescription = null, tint = tokens.inkSecondary) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        WesalTextField(
                            value = link2,
                            onValueChange = { link2 = it.take(180) },
                            label = "الرابط 2",
                            leadingIcon = { Icon(Icons.Rounded.Link, contentDescription = null, tint = tokens.inkSecondary) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        WesalTextField(
                            value = link3,
                            onValueChange = { link3 = it.take(180) },
                            label = "الرابط 3",
                            leadingIcon = { Icon(Icons.Rounded.Link, contentDescription = null, tint = tokens.inkSecondary) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                if (isSavingAdv) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = tokens.accentInk,
                        )
                        Text(
                            text = "جارٍ حفظ التعديلات...",
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.inkSecondary,
                        )
                    }
                }
            }
        }
    }

    if (showFullscreenOwnAvatar && user != null) {
        FullscreenAvatarViewerDialog(
            displayName = user.displayName.ifBlank { "مستخدم وصال" },
            username = user.username,
            photoBase64 = user.photoBase64,
            photoUrl = user.photoUrl,
            badge = user.resolvedProfileBadge(),
            frame = user.resolvedAvatarFrame(),
            onDismiss = { showFullscreenOwnAvatar = false },
        )
    }

    if (showSignOutConfirm) {
        WesalAlertDialog(
            onDismissRequest = { showSignOutConfirm = false },
            title = "تسجيل الخروج",
            confirmText = "خروج",
            isDestructive = true,
            onConfirm = {
                showSignOutConfirm = false
                viewModel.signOut(credentialManager)
            },
            dismissText = "إلغاء",
        ) {
            Text(
                text = "هل تريد بالتأكيد تسجيل الخروج من حسابك؟ ستبقى محادثاتك محفوظة عند تسجيل الدخول مجدداً.",
                style = MaterialTheme.typography.bodyMedium,
                color = tokens.inkSecondary,
            )
        }
    }

    if (BuildConfig.DEBUG && showAppCheckDebugDialog) {
        AppCheckDebugDialog(
            onDismiss = { showAppCheckDebugDialog = false },
            onCopiedMessage = onShowMessage,
        )
    }
    }
}

@Composable
private fun SettingsListRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val tokens = WesalThemeTokens.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = WesalDimens.TouchMin)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = WesalDimens.CardPadding, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tokens.accentInk,
            modifier = Modifier.size(22.dp),
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = tokens.inkPrimary,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = tokens.inkSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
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
