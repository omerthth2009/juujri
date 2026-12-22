/**
 * Account, email, sign-out, account deletion, and cloud backup/restore screens.
 */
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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Schedule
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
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
import com.example.data.model.UiState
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
import com.example.ui.theme.WesalDimens
import com.example.ui.viewmodel.SettingsViewModel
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
                                    val dateStr = SimpleDateFormat("dd/MM hh:mm a", Locale.forLanguageTag("ar")).format(Date(lastBackupMeta.lastBackupMillis))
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
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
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
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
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
