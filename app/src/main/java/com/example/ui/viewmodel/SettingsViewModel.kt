package com.example.ui.viewmodel

import android.content.Context
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.firestore.extractRootFirestoreMessage
import com.example.data.media.MediaCompressor
import com.example.data.media.WesalSoundPlayer
import com.example.data.model.BackupProgressState
import com.example.data.model.BackupRecord
import com.example.data.model.Chat
import com.example.data.model.DirectoryUser
import com.example.data.model.LastBackupMeta
import com.example.data.model.NotificationTonePreset
import com.example.data.model.PresenceStatus
import com.example.data.model.PrivateUser
import com.example.data.model.RestoreMergeSummary
import com.example.data.model.SessionRecord
import com.example.data.model.StatusItem
import com.example.data.model.StoryPrivacy
import com.example.data.model.UiState
import com.example.data.model.UsernameAvailability
import com.example.data.model.UsernamePolicy
import com.example.data.model.UsernameValidationResult
import com.example.data.model.VisibilityLevel
import com.example.core.i18n.AppLocaleHelper
import com.example.data.preferences.AppLanguage
import com.example.data.preferences.ThemePreferencesRepository
import com.example.data.repository.AuthRepository
import com.example.data.repository.ChatRepository
import com.example.data.repository.StatusRepository
import com.example.data.work.CloudBackupScheduler
import com.example.data.work.MessageOutboxScheduler
import com.example.data.work.ScheduledMessageScheduler
import com.example.ui.theme.AppAccentPalette
import com.example.ui.theme.BubbleStylePreset
import com.example.ui.theme.WallpaperPreset
import com.example.ui.theme.WesalThemeMode
import com.google.firebase.firestore.FirebaseFirestoreException
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * State holder for account profile, privacy, appearance themes, backup/restore, and storage settings.
 */
class SettingsViewModel(
    private val authRepository: AuthRepository,
    private val chatRepository: ChatRepository,
    private val statusRepository: StatusRepository,
    private val themePreferencesRepository: ThemePreferencesRepository,
    val currentUserId: String,
    private val appContext: Context? = null,
) : ViewModel() {

    private val _events = MutableSharedFlow<String>()
    val events: SharedFlow<String> = _events.asSharedFlow()

    private val _isBackingUp = MutableStateFlow(false)
    val isBackingUp: StateFlow<Boolean> = _isBackingUp.asStateFlow()

    private val _backupProgressState = MutableStateFlow<BackupProgressState>(BackupProgressState.Idle)
    val backupProgressState: StateFlow<BackupProgressState> = _backupProgressState.asStateFlow()

    private val _cacheSizeBytes = MutableStateFlow(0L)
    val cacheSizeBytes: StateFlow<Long> = _cacheSizeBytes.asStateFlow()

    private val _currentSessionId = MutableStateFlow("")
    val currentSessionId: StateFlow<String> = _currentSessionId.asStateFlow()

    val profileState: StateFlow<UiState<PrivateUser?>> = authRepository.observePrivateProfile(currentUserId)
        .map<PrivateUser?, UiState<PrivateUser?>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            emit(UiState.Error(extractRootFirestoreMessage(error, "تعذر تحميل الملف الشخصي")))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    private val _backupsRequested = MutableStateFlow(false)
    private val _sessionsRequested = MutableStateFlow(false)
    private val _storyArchiveRequested = MutableStateFlow(false)
    private val _restoredCountRequested = MutableStateFlow(false)

    fun ensureBackupsLoaded() {
        _backupsRequested.value = true
    }

    fun ensureSessionsLoaded() {
        _sessionsRequested.value = true
    }

    fun ensureStoryArchiveLoaded() {
        _storyArchiveRequested.value = true
    }

    fun ensureRestoredMessagesCountLoaded() {
        _restoredCountRequested.value = true
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val backupsState: StateFlow<UiState<List<BackupRecord>>> = _backupsRequested
        .flatMapLatest { enabled ->
            if (!enabled) {
                flowOf<UiState<List<BackupRecord>>>(UiState.Loading)
            } else {
                authRepository.observeBackups(currentUserId)
                    .map<List<BackupRecord>, UiState<List<BackupRecord>>> { UiState.Success(it) }
                    .catch { error ->
                        val firestoreError = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>()
                            .firstOrNull()
                        if (firestoreError == null && error is CancellationException) throw error
                        emit(UiState.Error(extractRootFirestoreMessage(error, "تعذر تحميل النسخ الاحتياطية")))
                    }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    @OptIn(ExperimentalCoroutinesApi::class)
    val sessionsState: StateFlow<UiState<List<SessionRecord>>> = _sessionsRequested
        .flatMapLatest { enabled ->
            if (!enabled) {
                flowOf<UiState<List<SessionRecord>>>(UiState.Loading)
            } else {
                authRepository.observeSessions(currentUserId)
                    .map<List<SessionRecord>, UiState<List<SessionRecord>>> { UiState.Success(it) }
                    .catch { error ->
                        val firestoreError = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>()
                            .firstOrNull()
                        if (firestoreError == null && error is CancellationException) throw error
                        emit(UiState.Error(extractRootFirestoreMessage(error, "تعذر تحميل الجلسات")))
                    }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    private val blockedPeerUidsFlow = profileState
        .map { state ->
            (state as? UiState.Success)?.data?.blockedUserIds
                ?.filter { it.isNotBlank() && it != currentUserId }
                ?.toSet()
                ?: emptySet()
        }
        .distinctUntilChanged()

    val directoryUsers: StateFlow<List<DirectoryUser>> = chatRepository
        .observeDirectoryUsersByIdsList(blockedPeerUidsFlow, currentUserId)
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val userChats: StateFlow<List<Chat>> = chatRepository.observeUserChats(currentUserId)
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val userStories: StateFlow<List<StatusItem>> = _storyArchiveRequested
        .flatMapLatest { enabled ->
            if (!enabled) flowOf(emptyList())
            else statusRepository.observeMyStoryArchive(currentUserId).catch { emit(emptyList()) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val wallpaperPreset: StateFlow<WallpaperPreset> = themePreferencesRepository.wallpaperPresetFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), WallpaperPreset.FROST_CLOUD_MIST)

    val accentPalette: StateFlow<AppAccentPalette> = themePreferencesRepository.accentPaletteFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), AppAccentPalette.FROST_AZURE)

    val biometricLockEnabled: StateFlow<Boolean> = themePreferencesRepository.biometricLockEnabledFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), false)

    fun setBiometricLockEnabled(enabled: Boolean) {
        viewModelScope.launch {
            themePreferencesRepository.setBiometricLockEnabled(enabled)
        }
    }

    val bubbleStyle: StateFlow<BubbleStylePreset> = themePreferencesRepository.bubbleStyleFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), BubbleStylePreset.GLASS_PILL)

    val fontScale: StateFlow<Float> = themePreferencesRepository.fontScaleFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), 1f)

    val themeMode: StateFlow<WesalThemeMode> = themePreferencesRepository.themeModeFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), WesalThemeMode.AUTO)

    val appLanguage: StateFlow<AppLanguage> = themePreferencesRepository.appLanguageFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), AppLanguage.ENGLISH)

    val aiFeaturesOptIn: StateFlow<Boolean> = themePreferencesRepository.aiFeaturesOptInFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), false)

    val notificationsEnabled: StateFlow<Boolean> = themePreferencesRepository.notificationsEnabledFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), true)

    val inAppSoundsEnabled: StateFlow<Boolean> = themePreferencesRepository.inAppSoundsEnabledFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), true)

    val notificationTone: StateFlow<NotificationTonePreset> = themePreferencesRepository.notificationToneFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), NotificationTonePreset.SYSTEM_DEFAULT)

    val autoBackupEnabled: StateFlow<Boolean> = themePreferencesRepository.autoBackupEnabledFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), true)

    val lastBackupMillis: StateFlow<Long> = themePreferencesRepository.lastBackupMillisFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), 0L)

    val lastBackupMeta: StateFlow<LastBackupMeta> = themePreferencesRepository.lastBackupMetaFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), LastBackupMeta())

    @OptIn(ExperimentalCoroutinesApi::class)
    val restoredMessagesCount: StateFlow<Int> = _restoredCountRequested
        .flatMapLatest { enabled ->
            if (!enabled) flowOf(0)
            else authRepository.observeRestoredMessages(currentUserId).map { it.size }.catch { emit(0) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), 0)

    init {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val sid = themePreferencesRepository.getOrCreateDeviceSessionId()
            _currentSessionId.value = sid
            authRepository.registerDeviceSession(sid)
        }
    }

    fun refreshCacheSize(context: Context) {
        viewModelScope.launch {
            _cacheSizeBytes.value = MediaCompressor.calculateCacheSizeBytes(context)
        }
    }

    fun clearCache(context: Context) {
        viewModelScope.launch {
            val cleared = MediaCompressor.clearAppCache(context)
            _cacheSizeBytes.value = MediaCompressor.calculateCacheSizeBytes(context)
            val kb = (cleared / 1024L).coerceAtLeast(0L)
            _events.emit("تم تنظيف $kb كيلوبايت من ذاكرة التخزين المؤقت")
        }
    }

    private val _usernameAvailability = MutableStateFlow<UsernameAvailability>(UsernameAvailability.Idle)
    val usernameAvailability: StateFlow<UsernameAvailability> = _usernameAvailability.asStateFlow()
    private var usernameCheckJob: Job? = null

    fun onUsernameDraftChanged(rawInput: String, forceRetry: Boolean = false) {
        usernameCheckJob?.cancel()
        val clean = UsernamePolicy.normalizeInput(rawInput)
        if (clean.isEmpty()) {
            _usernameAvailability.value = UsernameAvailability.Idle
            return
        }
        val validation = UsernamePolicy.validate(clean)
        if (validation is UsernameValidationResult.Invalid) {
            _usernameAvailability.value = UsernameAvailability.Invalid(validation.message)
            return
        }
        val valid = validation as UsernameValidationResult.Valid
        val currentProfile = (profileState.value as? UiState.Success)?.data
        val currentNorm = currentProfile?.normalizedUsername
        if (!forceRetry && currentNorm != null && valid.normalizedUsername == currentNorm) {
            _usernameAvailability.value = UsernameAvailability.OwnCurrent(valid.username, valid.normalizedUsername)
            return
        }
        usernameCheckJob = viewModelScope.launch {
            _usernameAvailability.value = UsernameAvailability.Checking(valid.username)
            delay(320L)
            _usernameAvailability.value = authRepository.checkUsernameAvailability(valid.username)
        }
    }

    fun resetUsernameAvailability() {
        usernameCheckJob?.cancel()
        _usernameAvailability.value = UsernameAvailability.Idle
    }

    fun updateProfile(
        displayName: String,
        about: String,
        username: String = "",
        email: String? = null,
        photoBase64: String? = null,
        clearPhoto: Boolean = false,
        onError: (String) -> Unit = {},
        onSaved: () -> Unit = {},
    ) {
        viewModelScope.launch {
            authRepository.updateProfile(
                displayName = displayName,
                about = about,
                username = username,
                email = email,
                photoBase64 = photoBase64,
                clearPhoto = clearPhoto,
            )
                .onSuccess {
                    _events.emit("تم تحديث الملف الشخصي")
                    onSaved()
                }
                .onFailure { err ->
                    val message = err.localizedMessage ?: "تعذر حفظ التعديلات"
                    onError(message)
                    _events.emit(message)
                }
        }
    }

    fun saveEmail(
        email: String,
        onError: (String) -> Unit = {},
        onSaved: () -> Unit = {},
    ) {
        viewModelScope.launch {
            authRepository.saveEmail(email)
                .onSuccess { savedEmail ->
                    _events.emit("تم حفظ البريد الإلكتروني: $savedEmail")
                    onSaved()
                }
                .onFailure { err ->
                    val message = err.localizedMessage ?: "تعذر حفظ البريد الإلكتروني"
                    onError(message)
                    _events.emit(message)
                }
        }
    }

    fun updatePresenceStatus(status: PresenceStatus, customText: String) {
        viewModelScope.launch {
            authRepository.updatePresenceStatus(status, customText)
                .onSuccess {
                    _events.emit("تم تحديث حالتك الاجتماعية: ${status.badgeEmoji} ${status.labelAr}")
                }
                .onFailure { err ->
                    _events.emit(err.localizedMessage ?: "تعذر تحديث الحالة الاجتماعية")
                }
        }
    }

    fun updateAdvancedProfile(
        profileTheme: String,
        profileCoverBase64: String? = null,
        clearCover: Boolean = false,
        profileLinks: List<String> = emptyList(),
        profileBadge: String = "NONE",
        avatarFrame: String = "CLASSIC",
        onError: (String) -> Unit = {},
        onSaved: () -> Unit = {},
    ) {
        viewModelScope.launch {
            authRepository.updateAdvancedProfile(
                profileTheme = profileTheme,
                profileCoverBase64 = profileCoverBase64,
                clearCover = clearCover,
                profileLinks = profileLinks,
                profileBadge = profileBadge,
                avatarFrame = avatarFrame,
            )
                .onSuccess {
                    _events.emit("تم حفظ تخصيص الملف والشارة والإطار")
                    onSaved()
                }
                .onFailure { err ->
                    val msg = err.localizedMessage ?: "تعذر حفظ تخصيص الملف"
                    onError(msg)
                    _events.emit(msg)
                }
        }
    }

    fun updatePrivacySettings(
        lastSeenPrivacy: VisibilityLevel,
        profilePhotoPrivacy: VisibilityLevel,
        storyPrivacyDefault: StoryPrivacy,
        readReceiptsEnabled: Boolean,
    ) {
        viewModelScope.launch {
            authRepository.updatePrivacySettings(
                lastSeenPrivacy = lastSeenPrivacy,
                profilePhotoPrivacy = profilePhotoPrivacy,
                storyPrivacyDefault = storyPrivacyDefault,
                readReceiptsEnabled = readReceiptsEnabled,
            ).onSuccess {
                _events.emit("تم حفظ إعدادات الخصوصية")
            }.onFailure { err ->
                _events.emit(err.localizedMessage ?: "تعذر حفظ إعدادات الخصوصية")
            }
        }
    }

    fun setWallpaperPreset(preset: WallpaperPreset) {
        viewModelScope.launch {
            themePreferencesRepository.setWallpaperPreset(preset)
            authRepository.setCloudWallpaperPreset(preset.name)
            _events.emit("تم تفعيل خلفية ${preset.displayName}")
        }
    }

    fun setAccentPalette(palette: AppAccentPalette) {
        viewModelScope.launch {
            themePreferencesRepository.setAccentPalette(palette)
            _events.emit("تم تفعيل سمة ${palette.displayName}")
        }
    }

    fun setBubbleStyle(style: BubbleStylePreset) {
        viewModelScope.launch {
            themePreferencesRepository.setBubbleStyle(style)
        }
    }

    fun setFontScale(scale: Float) {
        viewModelScope.launch {
            themePreferencesRepository.setFontScale(scale)
        }
    }

    fun setThemeMode(mode: WesalThemeMode) {
        viewModelScope.launch {
            themePreferencesRepository.setThemeMode(mode)
            val label = when (mode) {
                WesalThemeMode.AUTO -> "الوضع التلقائي (حسب النظام)"
                WesalThemeMode.LIGHT -> "الوضع النهاري"
                WesalThemeMode.DARK -> "الوضع الليلي"
            }
            _events.emit("تم التبديل إلى $label")
        }
    }

    fun toggleDarkLightMode(currentlyDark: Boolean) {
        val next = if (currentlyDark) WesalThemeMode.LIGHT else WesalThemeMode.DARK
        setThemeMode(next)
    }

    fun setAppLanguage(language: AppLanguage) {
        viewModelScope.launch {
            themePreferencesRepository.setAppLanguage(language)
            appContext?.let { AppLocaleHelper.persistLanguageSync(it, language) }
        }
    }

    fun setAiFeaturesOptIn(enabled: Boolean) {
        viewModelScope.launch {
            themePreferencesRepository.setAiFeaturesOptIn(enabled)
            _events.emit(if (enabled) "تم تفعيل الأدوات الذكية المساعدة" else "تم إيقاف الأدوات الذكية المساعدة")
        }
    }

    fun setNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            themePreferencesRepository.setNotificationsEnabled(enabled)
        }
    }

    fun setInAppSoundsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            themePreferencesRepository.setInAppSoundsEnabled(enabled)
        }
    }

    fun setNotificationTone(preset: NotificationTonePreset, context: Context? = null) {
        viewModelScope.launch {
            themePreferencesRepository.setNotificationTone(preset)
            WesalSoundPlayer.previewTone(context, preset)
            _events.emit("نغمة التنبيه المختارة: ${preset.labelAr}")
        }
    }

    fun setAutoBackupEnabled(enabled: Boolean) {
        viewModelScope.launch {
            themePreferencesRepository.setAutoBackupEnabled(enabled)
            appContext?.let { ctx ->
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    CloudBackupScheduler.syncAutoBackupSchedule(ctx, enabled)
                }
            }
        }
    }

    fun dismissBackupProgress() {
        _backupProgressState.value = BackupProgressState.Idle
    }

    fun createCloudBackup() {
        if (_isBackingUp.value || _backupProgressState.value is BackupProgressState.Restoring) return
        ensureStoryArchiveLoaded()
        val profile = (profileState.value as? UiState.Success)?.data
        val chats = userChats.value
        val stories = userStories.value
        viewModelScope.launch {
            _isBackingUp.value = true
            _backupProgressState.value = BackupProgressState.BackingUp(
                stepLabel = "جاري تجهيز البيانات للنسخ الاحتياطي…",
                current = 0,
                total = 5,
            )
            val appearancePrefs = themePreferencesRepository.currentAppearancePrefs()
            authRepository.createCloudBackup(
                profile = profile,
                backupType = "MANUAL",
                appearancePrefs = appearancePrefs,
                chatCountHint = chats.size,
                storyCountHint = stories.size,
                onProgress = { label, cur, total ->
                    _backupProgressState.value = BackupProgressState.BackingUp(label, cur, total)
                },
            ).onSuccess { record ->
                themePreferencesRepository.setLastBackupMeta(
                    millis = System.currentTimeMillis(),
                    backupType = "MANUAL",
                    chatCount = record.chatCount,
                    messageCount = record.messageCount,
                )
                val msg = if (record.status == "PARTIAL") {
                    "تم حفظ النسخة جزئياً (${record.chatCount} محادثات و${record.messageCount} رسالة) — تعذرت قراءة بعض البيانات"
                } else {
                    "تم حفظ النسخة الاحتياطية: ${record.chatCount} محادثات و${record.messageCount} رسالة"
                }
                _backupProgressState.value = BackupProgressState.Completed(msg)
                _events.emit(msg)
            }.onFailure { err ->
                val msg = err.localizedMessage ?: "تعذر إنشاء النسخة الاحتياطية"
                _backupProgressState.value = BackupProgressState.Error(msg)
                _events.emit(msg)
            }
            _isBackingUp.value = false
        }
    }

    fun restoreCloudBackup(backup: BackupRecord) {
        if (_isBackingUp.value || _backupProgressState.value is BackupProgressState.Restoring) return
        viewModelScope.launch {
            _backupProgressState.value = BackupProgressState.Restoring(
                stepLabel = "جاري تحضير الاستعادة والدمج…",
                current = 0,
                total = 6,
            )
            authRepository.restoreCloudBackup(
                backup = backup,
                themePreferencesRepository = themePreferencesRepository,
                onProgress = { label, cur, total ->
                    _backupProgressState.value = BackupProgressState.Restoring(label, cur, total)
                },
            )
                .onSuccess { summary ->
                    val msg = formatRestoreSummary(summary)
                    _backupProgressState.value = BackupProgressState.Completed(msg)
                    _events.emit(msg)
                }
                .onFailure { err ->
                    val msg = err.localizedMessage ?: "تعذر استعادة النسخة"
                    _backupProgressState.value = BackupProgressState.Error(msg)
                    _events.emit(msg)
                }
        }
    }

    internal fun formatRestoreSummary(summary: RestoreMergeSummary): String {
        val parts = buildList {
            if (summary.mergedChats > 0) add("${summary.mergedChats} محادثة")
            if (summary.restoredOwnMessages > 0) add("${summary.restoredOwnMessages} رسالة")
            if (summary.archivedPeerMessages > 0) add("${summary.archivedPeerMessages} رسالة مؤرشفة")
            if (summary.mergedContacts > 0) add("${summary.mergedContacts} جهة اتصال")
            if (summary.mergedFolders > 0) add("${summary.mergedFolders} مجلد")
        }
        val failureParts = buildList {
            if (summary.failedChats > 0) add("${summary.failedChats} محادثة")
            if (summary.failedOwnMessages > 0) add("${summary.failedOwnMessages} رسالة")
            if (summary.failedArchivedMessages > 0) add("${summary.failedArchivedMessages} رسالة مؤرشفة")
            if (summary.failedContacts > 0) add("${summary.failedContacts} جهة اتصال")
            if (summary.directorySyncFailed) add("الدليل العام")
            if (summary.chunkReadFailed) add("حزم النسخة")
        }
        if (summary.hasPartialFailures) {
            val okPrefix = if (parts.isEmpty()) "اكتمل الدمج جزئياً" else "اكتمل الدمج جزئياً (${parts.joinToString(" • ")})"
            val failSuffix = if (failureParts.isNotEmpty()) {
                "تعذر استعادة: ${failureParts.joinToString(" • ")}"
            } else {
                summary.warnings.firstOrNull().orEmpty()
            }
            return if (failSuffix.isNotBlank()) "$okPrefix — $failSuffix" else okPrefix
        }
        return if (parts.isEmpty()) {
            "تم الدمج السحابي وتحديث الإعدادات والمظهر دون حذف البيانات الحالية"
        } else {
            "تم الدمج بنجاح: ${parts.joinToString(" • ")}"
        }
    }

    fun deleteCloudBackup(backupId: String) {
        viewModelScope.launch {
            authRepository.deleteCloudBackup(backupId)
                .onSuccess { _events.emit("تم حذف النسخة الاحتياطية") }
                .onFailure { err -> _events.emit(err.localizedMessage ?: "تعذر حذف النسخة") }
        }
    }

    fun revokeSession(sessionId: String) {
        viewModelScope.launch {
            authRepository.revokeDeviceSession(sessionId)
                .onSuccess { _events.emit("تم إنهاء الجلسة بنجاح") }
                .onFailure { err -> _events.emit(err.localizedMessage ?: "تعذر إنهاء الجلسة") }
        }
    }

    fun signOut(credentialManager: CredentialManager) {
        viewModelScope.launch {
            val ctx = appContext
            if (ctx != null) {
                com.example.data.auth.AuthenticationManager.getInstance(ctx).signOut(ctx) {
                    CloudBackupScheduler.cancelAll(ctx)
                    MessageOutboxScheduler.cancelAll(ctx)
                    com.example.data.work.ScheduledMessageScheduler.cancelAll(ctx)
                    com.example.data.work.FcmTokenSyncScheduler.cancelAll(ctx)
                }
            } else {
                themePreferencesRepository.clearUserSessionDataOnAccountSwitch(
                    previousUid = currentUserId.takeIf { it.isNotBlank() },
                    preserveAutoSignInSuppressed = true,
                )
                com.example.data.media.SupabaseStorageRepository.getInstance().clearSessionCaches()
                authRepository.signOut(credentialManager, themePreferencesRepository)
            }
        }
    }

    fun openSavedMessages(onChatReady: (String) -> Unit) {
        viewModelScope.launch {
            val myName = (profileState.value as? UiState.Success)?.data?.displayName ?: "مستخدم وصال"
            chatRepository.getOrCreateDirectChat(
                myName,
                DirectoryUser(uid = currentUserId, displayName = "الرسائل المحفوظة")
            ).onSuccess(onChatReady)
                .onFailure { err -> _events.emit(err.localizedMessage ?: "تعذر فتح الرسائل المحفوظة") }
        }
    }

    fun unblockUser(peerId: String) {
        viewModelScope.launch {
            val current = (profileState.value as? UiState.Success)?.data?.blockedUserIds ?: emptyList()
            authRepository.updateChatPreferenceList("blockedUserIds", peerId, current)
                .onSuccess { _events.emit("تم إلغاء الحظر") }
        }
    }

    fun deleteUserAccount(credentialManager: CredentialManager) {
        viewModelScope.launch {
            val departingUid = currentUserId.takeIf { it.isNotBlank() }
            authRepository.deleteAccount(credentialManager)
                .onSuccess {
                    appContext?.let { ctx ->
                        CloudBackupScheduler.cancelAll(ctx)
                        MessageOutboxScheduler.cancelAll(ctx)
                        com.example.data.work.ScheduledMessageScheduler.cancelAll(ctx)
                        com.example.data.work.FcmTokenSyncScheduler.cancelAll(ctx)
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            com.example.data.work.FcmTokenSyncStore.clearPendingForAccount(ctx, departingUid)
                        }
                    }
                    com.example.data.media.SupabaseStorageRepository.getInstance().clearSessionCaches()
                    themePreferencesRepository.clearUserSessionDataOnAccountSwitch(
                        previousUid = departingUid,
                        preserveAutoSignInSuppressed = true,
                    )
                    themePreferencesRepository.setAutoSignInSuppressed(true)
                    appContext?.let { ctx ->
                        com.example.data.notifications.WesalNotificationHelper.cancelAllNotifications(ctx)
                        com.example.core.storage.WesalStoragePaths.clearTransientMediaCaches(
                            context = ctx,
                            departingUid = departingUid,
                        )
                        com.example.data.firestore.FirestoreProvider.resetAndClearPersistence(ctx)
                    }
                }
                .onFailure { err ->
                    _events.emit(err.localizedMessage ?: "يرجى إعادة تسجيل الدخول ثم المحاولة لحذف الحساب")
                }
        }
    }
}
