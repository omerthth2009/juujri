package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import android.widget.Toast
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.example.R
import com.example.data.media.ApkShareHelper
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.AvatarFramePreset
import com.example.data.model.BackupProgressState
import com.example.data.model.BackupRecord
import com.example.data.model.EmailPolicy
import com.example.data.model.ProfileBadgePreset
import com.example.data.model.ProfileThemePreset
import com.example.data.model.StoryPrivacy
import com.example.data.model.UiState
import com.example.data.model.VisibilityLevel
import com.example.data.repository.AuthRepository
import com.example.ui.components.AuroraGlassBackground
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.FrostedGlassSurface
import com.example.ui.components.GlassGradientButton
import com.example.ui.components.WesalAvatar
import com.example.ui.components.WesalProfileBadgeIcon
import com.example.ui.components.WesalSubScreenTopBar
import com.example.ui.components.formatChatListTime
import com.example.ui.theme.LocalWesalColors
import com.example.data.auth.BiometricLockHelper
import com.example.ui.icons.WesalModernIcons
import com.example.ui.theme.WesalDimens
import com.example.ui.viewmodel.SettingsViewModel
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun AccountAndBackupScreen(
    viewModel: SettingsViewModel,
    authRepository: AuthRepository,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val glass = LocalWesalColors.current
    val snackbarHostState = remember { SnackbarHostState() }

    val profileState by viewModel.profileState.collectAsStateWithLifecycle()
    val backupsState by viewModel.backupsState.collectAsStateWithLifecycle()
    val isBackingUp by viewModel.isBackingUp.collectAsStateWithLifecycle()
    val backupProgressState by viewModel.backupProgressState.collectAsStateWithLifecycle()
    val autoBackupEnabled by viewModel.autoBackupEnabled.collectAsStateWithLifecycle()
    val lastBackupMeta by viewModel.lastBackupMeta.collectAsStateWithLifecycle()
    val restoredMessagesCount by viewModel.restoredMessagesCount.collectAsStateWithLifecycle()
    val user = (profileState as? UiState.Success)?.data
    val isBackupOrRestoreBusy = isBackingUp ||
        backupProgressState is BackupProgressState.BackingUp ||
        backupProgressState is BackupProgressState.Restoring

    var showDeleteAccountDialog by remember { mutableStateOf(false) }
    var showEditEmailDialog by remember { mutableStateOf(false) }
    var backupPendingRestore by remember { mutableStateOf<BackupRecord?>(null) }

    LaunchedEffect(viewModel) {
        viewModel.ensureBackupsLoaded()
        viewModel.ensureRestoredMessagesCountLoaded()
        viewModel.ensureStoryArchiveLoaded()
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
                WesalSubScreenTopBar(title = "الحساب والنسخ الاحتياطي السحابي", onBack = onBack)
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
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                WesalAvatar(
                                    name = user?.displayName ?: "وصال",
                                    size = 60.dp,
                                    online = true,
                                    photoBase64 = user?.photoBase64,
                                    framePreset = user?.resolvedAvatarFrame() ?: AvatarFramePreset.CLASSIC,
                                )
                                Spacer(modifier = Modifier.width(14.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = user?.displayName ?: "مستخدم وصال",
                                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false),
                                        )
                                        WesalProfileBadgeIcon(
                                            badge = user?.resolvedProfileBadge() ?: ProfileBadgePreset.NONE,
                                            size = 19.dp,
                                        )
                                    }
                                    Text(
                                        text = user?.email?.takeIf { it.isNotBlank() } ?: "أضف بريدك الإلكتروني لحفظه بالحساب",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    if (!user?.username.isNullOrBlank()) {
                                        Text("@${user.username}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                IconButton(
                                    onClick = { showEditEmailDialog = true },
                                    modifier = Modifier
                                        .size(WesalDimens.TouchMin)
                                        .testTag("account_edit_email_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Edit,
                                        contentDescription = "تعديل البريد الإلكتروني",
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Rounded.CloudDone,
                                    contentDescription = null,
                                    tint = glass.onlinePulse,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                            HorizontalDivider(color = glass.glassBorderSubtle.copy(alpha = 0.25f))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("النسخ التلقائي الدوري", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        "نسخ تلقائي كل 12 ساعة بالخلفية عبر WorkManager (المحادثات، الرسائل، الجهات، المجلدات، التخصيص)",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Switch(
                                    checked = autoBackupEnabled,
                                    onCheckedChange = viewModel::setAutoBackupEnabled,
                                    modifier = Modifier.testTag("auto_backup_switch"),
                                )
                            }
                            val lastLabel = if (lastBackupMeta.lastBackupMillis > 0L) {
                                val kindAr = if (lastBackupMeta.backupType == "AUTO") "تلقائية" else "يدوية"
                                val dateStr = SimpleDateFormat("dd/MM hh:mm a", Locale("ar")).format(Date(lastBackupMeta.lastBackupMillis))
                                "آخر نسخة ($kindAr): $dateStr • ${lastBackupMeta.chatCount} محادثات • ${lastBackupMeta.messageCount} رسالة"
                            } else {
                                "لم يتم إنشاء نسخة احتياطية كاملة بعد"
                            }
                            Text(lastLabel, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

                            if (restoredMessagesCount > 0) {
                                Text(
                                    text = "رسائل مستعادة محفوظة بالأرشيف: $restoredMessagesCount",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }

                            if (backupProgressState !is BackupProgressState.Idle) {
                                CloudBackupProgressBanner(
                                    state = backupProgressState,
                                    onDismiss = viewModel::dismissBackupProgress,
                                )
                            }

                            GlassGradientButton(
                                text = when (backupProgressState) {
                                    is BackupProgressState.BackingUp -> "جارٍ إنشاء النسخة الكاملة…"
                                    is BackupProgressState.Restoring -> "جارٍ الاستعادة والدمج…"
                                    else -> "نسخ احتياطي كامل الآن عبر Firestore"
                                },
                                icon = Icons.Rounded.CloudUpload,
                                enabled = !isBackupOrRestoreBusy,
                                onClick = { viewModel.createCloudBackup() },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("create_backup_button"),
                            )
                        }
                    }
                }

                item {
                    Text(
                        text = "سجل النسخ الاحتياطية السحابية",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }

                when (val state = backupsState) {
                    is UiState.Loading -> item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
                    is UiState.Error -> item { Text(state.message, color = MaterialTheme.colorScheme.error) }
                    is UiState.Success -> {
                        if (state.data.isEmpty()) {
                            item {
                                EmptyStatePanel(
                                    icon = Icons.Rounded.CloudUpload,
                                    title = "لا توجد نسخ محفوظة بعد",
                                    subtitle = "انقر على «نسخ احتياطي كامل الآن» لحفظ محادثاتك ورسائلك وجهات اتصالك ومجلداتك وتخصيص ملفك في Firestore.",
                                )
                            }
                        } else {
                            items(state.data, key = { it.id }) { backup ->
                                CloudBackupRecordCard(
                                    backup = backup,
                                    busy = isBackupOrRestoreBusy,
                                    onRestoreClick = { backupPendingRestore = backup },
                                    onDeleteClick = { viewModel.deleteCloudBackup(backup.id) },
                                )
                            }
                        }
                    }
                }

                item {
                    OutlinedButton(
                        onClick = { viewModel.signOut(credentialManager) },
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = WesalDimens.ButtonHeightLg),
                    ) {
                        Text("تبديل حساب Google أو تسجيل الخروج", style = MaterialTheme.typography.labelLarge)
                    }
                }

                item {
                    Button(
                        onClick = { showDeleteAccountDialog = true },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                            contentColor = MaterialTheme.colorScheme.error,
                        ),
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = WesalDimens.ButtonHeightLg),
                    ) {
                        Icon(Icons.Rounded.DeleteForever, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("حذف الحساب نهائياً", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    }
                }
            }
            }
        }
    }

    if (showEditEmailDialog) {
        var emailDraft by remember(user?.email) { mutableStateOf(user?.email.orEmpty()) }
        var savingEmail by remember { mutableStateOf(false) }
        var emailSaveError by remember { mutableStateOf<String?>(null) }
        val localValidationError = if (emailDraft.isNotBlank()) EmailPolicy.validate(emailDraft) else "يرجى إدخال البريد الإلكتروني"

        AlertDialog(
            onDismissRequest = { if (!savingEmail) showEditEmailDialog = false },
            containerColor = glass.glassHigh,
            title = { Text("حفظ البريد الإلكتروني") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "سيتم حفظ البريد الإلكتروني مباشرة في ملفك السحابي على وصال.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        OutlinedTextField(
                            value = emailDraft,
                            onValueChange = { raw ->
                                emailDraft = raw.replace(" ", "").take(EmailPolicy.MAX_LENGTH)
                                emailSaveError = null
                            },
                            label = { Text("البريد الإلكتروني") },
                            placeholder = { Text("name@example.com") },
                            singleLine = true,
                            isError = emailDraft.isNotBlank() && localValidationError != null,
                            supportingText = emailDraft.takeIf { it.isNotBlank() }?.let {
                                localValidationError?.let { msg -> { Text(msg, color = MaterialTheme.colorScheme.error) } }
                            },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Email,
                                imeAction = ImeAction.Done,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("account_email_input"),
                        )
                    }
                    if (!emailSaveError.isNullOrBlank()) {
                        Text(
                            text = emailSaveError.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = localValidationError == null && !savingEmail,
                    onClick = {
                        savingEmail = true
                        emailSaveError = null
                        viewModel.saveEmail(
                            email = emailDraft,
                            onError = { msg ->
                                emailSaveError = msg
                                savingEmail = false
                            },
                            onSaved = {
                                savingEmail = false
                                showEditEmailDialog = false
                            },
                        )
                    },
                    modifier = Modifier.testTag("account_email_save_button"),
                ) {
                    if (savingEmail) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Text("حفظ")
                    }
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !savingEmail,
                    onClick = { showEditEmailDialog = false },
                ) {
                    Text("إلغاء")
                }
            },
        )
    }

    backupPendingRestore?.let { pending ->
        RestoreBackupConfirmDialog(
            backup = pending,
            onConfirm = {
                backupPendingRestore = null
                viewModel.restoreCloudBackup(pending)
            },
            onDismiss = { backupPendingRestore = null },
        )
    }

    if (showDeleteAccountDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteAccountDialog = false },
            containerColor = glass.glassHigh,
            title = { Text("تأكيد حذف الحساب") },
            text = { Text("سيتم حذف ملفك الشخصي ونسخك الاحتياطية وجلساتك من Firebase بشكل دائم.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteAccountDialog = false
                        viewModel.deleteUserAccount(credentialManager)
                    }
                ) {
                    Text("حذف نهائي", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteAccountDialog = false }) { Text("إلغاء") }
            },
        )
    }
}

@Composable
fun CloudBackupProgressBanner(
    state: BackupProgressState,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val glass = LocalWesalColors.current
    val isError = state is BackupProgressState.Error
    val isDone = state is BackupProgressState.Completed
    val accentColor = when {
        isError -> MaterialTheme.colorScheme.error
        isDone -> glass.onlinePulse
        else -> MaterialTheme.colorScheme.primary
    }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = accentColor.copy(alpha = 0.11f),
        border = BorderStroke(0.8.dp, accentColor.copy(alpha = 0.28f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("backup_progress_card"),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = when {
                        isError -> Icons.Rounded.ErrorOutline
                        isDone -> Icons.Rounded.CheckCircle
                        else -> Icons.Rounded.CloudUpload
                    },
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = when (state) {
                        is BackupProgressState.BackingUp -> state.stepLabel
                        is BackupProgressState.Restoring -> state.stepLabel
                        is BackupProgressState.Completed -> state.summary
                        is BackupProgressState.Error -> state.message
                        BackupProgressState.Idle -> ""
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                if (isDone || isError) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("backup_progress_dismiss"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "إغلاق",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
            when (state) {
                is BackupProgressState.BackingUp -> {
                    val progress = if (state.total > 0) {
                        (state.current.toFloat() / state.total.toFloat()).coerceIn(0f, 1f)
                    } else 0f
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                is BackupProgressState.Restoring -> {
                    val progress = if (state.total > 0) {
                        (state.current.toFloat() / state.total.toFloat()).coerceIn(0f, 1f)
                    } else 0f
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                else -> Unit
            }
        }
    }
}

@Composable
fun CloudBackupRecordCard(
    backup: BackupRecord,
    busy: Boolean,
    onRestoreClick: () -> Unit,
    onDeleteClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val glass = LocalWesalColors.current
    val isAuto = backup.backupType == "AUTO"
    val badgePreset = ProfileBadgePreset.fromRaw(backup.profileBadge)
    val themePreset = ProfileThemePreset.fromRaw(backup.profileTheme)
    FrostedGlassSurface(
        shape = RoundedCornerShape(WesalDimens.RadiusLg),
        containerColor = glass.glassHigh,
        elevation = 0.dp,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val iconTint = if (isAuto) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary
            Surface(
                shape = CircleShape,
                color = iconTint.copy(alpha = 0.12f),
                modifier = Modifier.size(40.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (isAuto) Icons.Rounded.Schedule else Icons.Rounded.CloudDone,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "نسخة ${formatChatListTime(backup.createdAt)}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = (if (isAuto) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary).copy(alpha = 0.14f),
                    ) {
                        Text(
                            text = if (isAuto) "تلقائية" else "يدوية",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (isAuto) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                    if (badgePreset != ProfileBadgePreset.NONE) {
                        WesalProfileBadgeIcon(badge = badgePreset, size = 15.dp)
                    }
                }
                Text(
                    text = "${backup.chatCount} محادثات • ${backup.messageCount} رسالة • ${backup.contactCount} جهة • ${backup.folderCount} مجلد",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "سمة الملف: ${themePreset.labelAr} • أجزاء: ${backup.chunkCount.coerceAtLeast(1)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(
                onClick = onRestoreClick,
                enabled = !busy,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("restore_backup_${backup.id}"),
            ) {
                Icon(Icons.Rounded.Restore, contentDescription = "استعادة ودمج", tint = MaterialTheme.colorScheme.primary)
            }
            IconButton(
                onClick = onDeleteClick,
                enabled = !busy,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("delete_backup_${backup.id}"),
            ) {
                Icon(Icons.Rounded.Delete, contentDescription = "حذف النسخة", tint = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
fun RestoreBackupConfirmDialog(
    backup: BackupRecord,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val glass = LocalWesalColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = glass.glassHigh,
        title = { Text("استعادة ودمج النسخة الاحتياطية") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "سيتم دمج البيانات المستعادة (${backup.chatCount} محادثات و${backup.messageCount} رسالة و${backup.contactCount} جهة اتصال و${backup.folderCount} مجلد) مع بياناتك الحالية.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = "لن يتم حذف أي محادثات أو رسائل حديثة — يتم الدمج بشكل غير مدمر مع استعادة الشارة والإطار والسمة والخلفيات.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                modifier = Modifier.testTag("restore_confirm_button"),
            ) {
                Text("دمج واستعادة", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("إلغاء")
            }
        },
    )
}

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
    val context = androidx.compose.ui.platform.LocalContext.current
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
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
fun AboutAndLanguageScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val shareFailedFallback = stringResource(id = R.string.share_app_apk_failed)
    val glass = LocalWesalColors.current
    var isSharingApk by remember { mutableStateOf(false) }
    BackHandler(onBack = onBack)

    AuroraGlassBackground {
        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onBackground,
            topBar = { WesalSubScreenTopBar(title = "اللغة وحول وصال", onBack = onBack) },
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
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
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
                                Text("لغة الواجهة الحالية", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text("العربية (اتجاه من اليمين لليسار RTL)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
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
                                    Text("تطبيق وصال — Wesal 2.0", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    Text("مراسلة ومكالمات فورية وآمنة • مبني على Firebase Firestore", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            HorizontalDivider(color = glass.glassBorderSubtle.copy(alpha = 0.35f), thickness = WesalDimens.DividerThickness)
                            Text(
                                text = "يدعم التطبيق الدردشات الفردية، المجموعات، القنوات العامة والخاصة، استطلاعات الرأي الحية، القصص المصورة والفيديو مع استوديو التحرير، المكالمات الصوتية والمرئية، والنسخ الاحتياطي السحابي المباشر.",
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
