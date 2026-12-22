/**
 * Privacy/security/sessions management, local storage cache cleanup, and language/about screens.
 */
package com.example.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.auth.BiometricLockHelper
import com.example.data.media.ApkShareHelper
import com.example.data.model.StoryPrivacy
import com.example.data.model.UiState
import com.example.data.model.VisibilityLevel
import com.example.ui.components.AuroraGlassBackground
import com.example.ui.components.FrostedGlassSurface
import com.example.ui.components.GlassGradientButton
import com.example.ui.components.WesalSubScreenTopBar
import com.example.ui.components.formatChatListTime
import com.example.ui.icons.WesalModernIcons
import com.example.ui.theme.LocalWesalColors
import com.example.ui.theme.WesalDimens
import com.example.ui.viewmodel.SettingsViewModel
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun PrivacySecurityScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit,
) {
    val glass = LocalWesalColors.current
    val snackbarHostState = remember { SnackbarHostState() }
    val profileState by viewModel.profileState.collectAsStateWithLifecycle()
    val sessionsState by viewModel.sessionsState.collectAsStateWithLifecycle()
    val currentSessionId by viewModel.currentSessionId.collectAsStateWithLifecycle()
    val directoryUsers by viewModel.directoryUsers.collectAsStateWithLifecycle()

    val user = (profileState as? UiState.Success)?.data
    val lastSeen = user?.resolvedLastSeenPrivacy() ?: VisibilityLevel.EVERYONE
    val photoPrivacy = user?.resolvedPhotoPrivacy() ?: VisibilityLevel.EVERYONE
    val storyPrivacy = user?.resolvedStoryPrivacy() ?: StoryPrivacy.CONTACTS
    val readReceipts = user?.readReceiptsEnabled ?: true
    val blockedIds = user?.blockedUserIds ?: emptyList()
    val biometricLockEnabled by viewModel.biometricLockEnabled.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val canUseBiometric = remember(context) { BiometricLockHelper.canAuthenticate(context) }

    var showBlockedDialog by remember { mutableStateOf(false) }

    LaunchedEffect(viewModel) {
        viewModel.ensureSessionsLoaded()
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { msg ->
            onShowMessage(msg)
            snackbarHostState.showSnackbar(msg)
        }
    }

    BackHandler(onBack = onBack)

    AuroraGlassBackground {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onBackground,
            topBar = {
                WesalSubScreenTopBar(title = "الخصوصية والأمان والجلسات", onBack = onBack)
            },
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = innerPadding.calculateTopPadding())
                    .navigationBarsPadding(),
                contentAlignment = Alignment.TopCenter,
            ) {
                LazyColumn(
                    modifier = Modifier
                        .widthIn(max = 720.dp)
                        .fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item {
                        FrostedGlassSurface(
                            shape = RoundedCornerShape(WesalDimens.RadiusLg),
                            containerColor = glass.glassHigh,
                            elevation = 0.dp,
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Lock,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Text("ضوابط الخصوصية", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                }

                                VisibilityOptionSelector(
                                    label = "ظهور «متصل الآن / آخر ظهور»",
                                    selected = lastSeen,
                                    onSelect = { next ->
                                        viewModel.updatePrivacySettings(next, photoPrivacy, storyPrivacy, readReceipts)
                                    },
                                )

                                VisibilityOptionSelector(
                                    label = "صورة الملف الشخصي",
                                    selected = photoPrivacy,
                                    onSelect = { next ->
                                        viewModel.updatePrivacySettings(lastSeen, next, storyPrivacy, readReceipts)
                                    },
                                )

                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("خصوصية القصص الافتراضية", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        listOf(StoryPrivacy.EVERYONE, StoryPrivacy.CONTACTS, StoryPrivacy.CUSTOM).forEach { sp ->
                                            val sel = storyPrivacy == sp
                                            FrostedGlassSurface(
                                                shape = RoundedCornerShape(WesalDimens.RadiusMd),
                                                containerColor = if (sel) MaterialTheme.colorScheme.primary else glass.glassMedium,
                                                elevation = 0.dp,
                                                onClick = {
                                                    viewModel.updatePrivacySettings(lastSeen, photoPrivacy, sp, readReceipts)
                                                },
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .defaultMinSize(minHeight = WesalDimens.TouchMin),
                                            ) {
                                                Text(
                                                    text = sp.labelAr,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = if (sel) Color.White else MaterialTheme.colorScheme.onSurface,
                                                    modifier = Modifier
                                                        .align(Alignment.Center)
                                                        .padding(vertical = 10.dp, horizontal = 4.dp),
                                                )
                                            }
                                        }
                                    }
                                }

                                HorizontalDivider(color = glass.glassBorderSubtle.copy(alpha = 0.25f))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("مؤشرات قراءة الرسائل ✓✓", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                        Text("إظهار علامة القراءة الزرقاء عند فتح المحادثات", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Switch(
                                        checked = readReceipts,
                                        onCheckedChange = { next ->
                                            viewModel.updatePrivacySettings(lastSeen, photoPrivacy, storyPrivacy, next)
                                        },
                                    )
                                }

                                HorizontalDivider(color = glass.glassBorderSubtle.copy(alpha = 0.25f))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Row(
                                        modifier = Modifier.weight(1f),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Icon(
                                            imageVector = WesalModernIcons.BiometricLock,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(20.dp),
                                        )
                                        Column {
                                            Text("قفل التطبيق بالبصمة", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                            Text(
                                                text = if (canUseBiometric) "طلب البصمة أو رمز الجهاز عند فتح وصال" else "فعّل قفل الشاشة أو البصمة في إعدادات الجهاز أولاً",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                    Switch(
                                        checked = biometricLockEnabled,
                                        enabled = canUseBiometric || biometricLockEnabled,
                                        onCheckedChange = { next ->
                                            viewModel.setBiometricLockEnabled(next)
                                        },
                                    )
                                }
                            }
                        }
                    }

                    item {
                        FrostedGlassSurface(
                            shape = RoundedCornerShape(WesalDimens.RadiusLg),
                            containerColor = glass.glassHigh,
                            elevation = 0.dp,
                            onClick = { showBlockedDialog = true },
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = WesalDimens.TouchMin)
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Block,
                                        contentDescription = null,
                                        tint = glass.missedCallRed,
                                        modifier = Modifier.size(21.dp),
                                    )
                                    Text("جهات الاتصال المحظورة", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                }
                                Text(
                                    text = "${blockedIds.size}",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }

                    item {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(horizontal = 4.dp),
                        ) {
                            Icon(Icons.Rounded.Devices, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                            Text("الأجهزة والجلسات النشطة", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                        }
                    }

                    when (val sState = sessionsState) {
                        is UiState.Loading -> item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
                        is UiState.Error -> item { Text(sState.message, color = MaterialTheme.colorScheme.error) }
                        is UiState.Success -> {
                            items(sState.data, key = { it.id }) { session ->
                                val isThisDevice = session.id == currentSessionId
                                FrostedGlassSurface(
                                    shape = RoundedCornerShape(WesalDimens.RadiusLg),
                                    containerColor = glass.glassHigh,
                                    elevation = 0.dp,
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Surface(
                                            shape = CircleShape,
                                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                                            modifier = Modifier.size(40.dp),
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = Icons.Rounded.PhoneAndroid,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(20.dp),
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = if (isThisDevice) "${session.deviceName} (هذا الجهاز)" else session.deviceName,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                            )
                                            Text(
                                                text = "${session.platform} • آخر نشاط ${formatChatListTime(session.lastActiveAt)}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = if (isThisDevice) glass.onlinePulse else MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        if (!isThisDevice) {
                                            TextButton(
                                                onClick = { viewModel.revokeSession(session.id) },
                                                modifier = Modifier.defaultMinSize(minHeight = WesalDimens.TouchMin),
                                            ) {
                                                Text("إنهاء", color = MaterialTheme.colorScheme.error)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showBlockedDialog) {
        AlertDialog(
            onDismissRequest = { showBlockedDialog = false },
            containerColor = glass.glassHigh,
            title = { Text("جهات الاتصال المحظورة") },
            text = {
                if (blockedIds.isEmpty()) {
                    Text("لا توجد جهات اتصال محظورة حالياً.")
                } else {
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        blockedIds.forEach { id ->
                            val name = directoryUsers.firstOrNull { it.uid == id }?.displayName ?: id.take(12)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(name, style = MaterialTheme.typography.titleSmall)
                                TextButton(onClick = { viewModel.unblockUser(id) }) { Text("إلغاء الحظر") }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showBlockedDialog = false }) { Text("إغلاق") }
            },
        )
    }
}

@Composable
private fun VisibilityOptionSelector(
    label: String,
    selected: VisibilityLevel,
    onSelect: (VisibilityLevel) -> Unit,
) {
    val glass = LocalWesalColors.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            VisibilityLevel.entries.forEach { level ->
                val isSel = selected == level
                FrostedGlassSurface(
                    shape = RoundedCornerShape(WesalDimens.RadiusMd),
                    containerColor = if (isSel) MaterialTheme.colorScheme.primary else glass.glassMedium,
                    elevation = 0.dp,
                    onClick = { onSelect(level) },
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = WesalDimens.TouchMin),
                ) {
                    Text(
                        text = level.labelAr,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isSel) Color.White else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(vertical = 10.dp, horizontal = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun StorageAndDataScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    val glass = LocalWesalColors.current
    val cacheBytes by viewModel.cacheSizeBytes.collectAsStateWithLifecycle()
    val autoBackup by viewModel.autoBackupEnabled.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.refreshCacheSize(context)
        viewModel.events.collect { onShowMessage(it) }
    }

    BackHandler(onBack = onBack)

    AuroraGlassBackground {
        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onBackground,
            topBar = { WesalSubScreenTopBar(title = "التخزين والبيانات", onBack = onBack) },
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = innerPadding.calculateTopPadding())
                    .navigationBarsPadding(),
                contentAlignment = Alignment.TopCenter,
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 720.dp)
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    FrostedGlassSurface(
                        shape = RoundedCornerShape(WesalDimens.RadiusLg),
                        containerColor = glass.glassHigh,
                        elevation = 0.dp,
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    modifier = Modifier.size(44.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Rounded.Storage,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.size(22.dp),
                                        )
                                    }
                                }
                                Column {
                                    Text("الذاكرة المؤقتة للوسائط", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    val mbLabel = if (cacheBytes > 1024 * 1024) {
                                        String.format(Locale.US, "%.2f ميجابايت", cacheBytes / (1024f * 1024f))
                                    } else {
                                        "${cacheBytes / 1024L} كيلوبايت"
                                    }
                                    Text(mbLabel, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                                }
                            }
                            Text(
                                text = "تشمل ملفات الفيديو المؤقتة والملفات المشتركة المفتوحة على الجهاز فقط؛ لا تؤثر إزالتها على رسائلك المحفوظة سحابياً.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            GlassGradientButton(
                                text = "تنظيف الذاكرة المؤقتة الآن",
                                icon = Icons.Rounded.Delete,
                                onClick = { viewModel.clearCache(context) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }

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
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("ضغط الوسائط تلقائياً", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text("تقليص حجم الصور ومقاطع الفيديو قبل الرفع لتسريع المزامنة", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(checked = autoBackup, onCheckedChange = viewModel::setAutoBackupEnabled)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AboutAndLanguageScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel? = null,
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val scope = rememberCoroutineScope()
    val shareFailedFallback = stringResource(id = R.string.share_app_apk_failed)
    val languageAppliedFallback = stringResource(id = R.string.language_applied_toast)
    val glass = LocalWesalColors.current
    val savedLanguage = if (viewModel != null) {
        viewModel.appLanguage.collectAsStateWithLifecycle().value
    } else {
        remember(context) { com.example.core.i18n.AppLocaleHelper.readPersistedLanguage(context) }
    }
    var selectedLanguage by remember(savedLanguage) { mutableStateOf(savedLanguage) }
    var isSharingApk by remember { mutableStateOf(false) }
    BackHandler(onBack = onBack)

    fun applyLanguage(target: com.example.data.preferences.AppLanguage) {
        if (target == selectedLanguage) return
        selectedLanguage = target
        // Persist synchronously before any Activity.recreate() so attachBaseContext on pre-API 33 sees the new tag.
        com.example.core.i18n.AppLocaleHelper.persistLanguageSync(context, target)
        viewModel?.setAppLanguage(target)
        val targetConfig = android.content.res.Configuration(configuration).apply {
            setLocale(java.util.Locale.forLanguageTag(target.tag))
        }
        val toastText = runCatching {
            context.createConfigurationContext(targetConfig).getString(R.string.language_applied_toast)
        }.getOrDefault(languageAppliedFallback)
        Toast.makeText(context, toastText, Toast.LENGTH_SHORT).show()
        val act = context as? android.app.Activity
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU) {
            act?.recreate()
        }
    }

    AuroraGlassBackground {
        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onBackground,
            topBar = { WesalSubScreenTopBar(title = stringResource(id = R.string.language_and_about_title), onBack = onBack) },
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = innerPadding.calculateTopPadding())
                    .navigationBarsPadding(),
                contentAlignment = Alignment.TopCenter,
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 720.dp)
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    FrostedGlassSurface(shape = RoundedCornerShape(WesalDimens.RadiusLg), containerColor = glass.glassHigh, elevation = 0.dp) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    modifier = Modifier.size(44.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Rounded.Language,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.size(22.dp),
                                        )
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(id = R.string.language_card_title),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        text = if (selectedLanguage == com.example.data.preferences.AppLanguage.ARABIC) {
                                            stringResource(id = R.string.language_arabic_desc)
                                        } else {
                                            stringResource(id = R.string.language_english_desc)
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                listOf(
                                    Triple(
                                        com.example.data.preferences.AppLanguage.ARABIC,
                                        stringResource(id = R.string.language_arabic_label),
                                        "lang_option_ar",
                                    ),
                                    Triple(
                                        com.example.data.preferences.AppLanguage.ENGLISH,
                                        stringResource(id = R.string.language_english_label),
                                        "lang_option_en",
                                    ),
                                ).forEach { (lang, label, tag) ->
                                    val isSelected = selectedLanguage == lang
                                    FrostedGlassSurface(
                                        shape = RoundedCornerShape(WesalDimens.RadiusMd),
                                        containerColor = if (isSelected) MaterialTheme.colorScheme.primary else glass.glassMedium,
                                        elevation = 0.dp,
                                        onClick = { applyLanguage(lang) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .defaultMinSize(minHeight = WesalDimens.TouchMin)
                                            .testTag(tag),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 12.dp, horizontal = 10.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                text = label,
                                                style = MaterialTheme.typography.labelLarge,
                                                color = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurface,
                                                fontWeight = FontWeight.Bold,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    FrostedGlassSurface(shape = RoundedCornerShape(WesalDimens.RadiusLg), containerColor = glass.glassHigh, elevation = 0.dp) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    modifier = Modifier.size(44.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Rounded.Info,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.size(22.dp),
                                        )
                                    }
                                }
                                Column {
                                    Text(
                                        text = stringResource(id = R.string.about_app_title),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        text = stringResource(id = R.string.about_app_subtitle),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            HorizontalDivider(color = glass.glassBorderSubtle.copy(alpha = 0.35f), thickness = WesalDimens.DividerThickness)
                            Text(
                                text = stringResource(id = R.string.about_app_description),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    GlassGradientButton(
                        text = if (isSharingApk) {
                            stringResource(id = R.string.share_app_apk_preparing)
                        } else {
                            stringResource(id = R.string.share_app_apk_title)
                        },
                        icon = Icons.Rounded.Share,
                        enabled = !isSharingApk,
                        onClick = {
                            if (!isSharingApk) {
                                isSharingApk = true
                                scope.launch {
                                    ApkShareHelper.shareAppApk(context)
                                        .onFailure { err ->
                                            Toast.makeText(
                                                context,
                                                err.localizedMessage ?: shareFailedFallback,
                                                Toast.LENGTH_SHORT,
                                            ).show()
                                        }
                                    isSharingApk = false
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("about_share_apk_button"),
                    )
                }
            }
        }
    }
}
