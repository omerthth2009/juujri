package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.auth.SessionPreferencesStore
import com.example.data.model.BackupAppearancePrefs
import com.example.data.model.CachedAuthSession
import com.example.data.model.ChatNotifMode
import com.example.data.model.LastBackupMeta
import com.example.data.model.MessageReminder
import com.example.data.model.NotificationTonePreset
import com.example.data.model.PrivateUser
import com.example.ui.theme.AppAccentPalette
import com.example.ui.theme.BubbleStylePreset
import com.example.ui.theme.WallpaperPreset
import com.example.ui.theme.WesalThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class AppLanguage(val tag: String, val nativeLabel: String, val isRtl: Boolean) {
    ARABIC("ar", "العربية", isRtl = true),
    ENGLISH("en", "English", isRtl = false);

    companion object {
        fun fromRaw(raw: String?): AppLanguage = when (raw?.trim()?.lowercase()) {
            "ar", "arabic" -> ARABIC
            else -> ENGLISH
        }
    }
}

data class ThemeAppearancePrefs(
    val wallpaperPreset: WallpaperPreset = WallpaperPreset.FROST_CLOUD_MIST,
    val accentPalette: AppAccentPalette = AppAccentPalette.FROST_AZURE,
    val bubbleStyle: BubbleStylePreset = BubbleStylePreset.GLASS_PILL,
    val fontScale: Float = 1f,
    val themeMode: WesalThemeMode = WesalThemeMode.AUTO,
    val appLanguage: AppLanguage = AppLanguage.ENGLISH,
)

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "wesal_prefs")
private val Context.sessionDataStore: DataStore<Preferences> by preferencesDataStore(name = "wesal_session_prefs")

class ThemePreferencesRepository(private val context: Context) : SessionPreferencesStore {
    private val wallpaperPresetKey = stringPreferencesKey("wallpaper_preset")
    private val accentPaletteKey = stringPreferencesKey("accent_palette")
    private val bubbleStyleKey = stringPreferencesKey("bubble_style")
    private val fontScaleKey = floatPreferencesKey("font_scale")
    private val themeModeKey = stringPreferencesKey("theme_mode")
    private val appLanguageKey = stringPreferencesKey("app_language")
    private val notificationsEnabledKey = booleanPreferencesKey("notifications_enabled")
    private val inAppSoundsEnabledKey = booleanPreferencesKey("in_app_sounds_enabled")
    private val autoBackupEnabledKey = booleanPreferencesKey("auto_backup_enabled")
    private val lastBackupMillisKey = longPreferencesKey("last_backup_millis")
    private val deviceSessionIdKey = stringPreferencesKey("device_session_id")
    private val readNotificationIdsKey = stringSetPreferencesKey("read_notification_ids")
    private val aiFeaturesOptInKey = booleanPreferencesKey("ai_features_opt_in")
    private val remindersJsonKey = stringPreferencesKey("reminders_json")
    private val notificationToneKey = stringPreferencesKey("notification_tone")
    private val callDefaultVideoKey = booleanPreferencesKey("call_default_video")
    private val callAlertsEnabledKey = booleanPreferencesKey("call_alerts_enabled")
    private val callSpeakerDefaultKey = booleanPreferencesKey("call_speaker_default")
    private val cachedSessionJsonKey = stringPreferencesKey("cached_auth_session_json")
    private val autoSignInSuppressedKey = booleanPreferencesKey("auth_suppress_auto_signin")
    private val guestModeActiveKey = booleanPreferencesKey("guest_mode_active")
    private val guestStateJsonKey = stringPreferencesKey("guest_local_state_json")
    private val lastBackupTypeKey = stringPreferencesKey("last_backup_type")
    private val lastBackupChatCountKey = longPreferencesKey("last_backup_chat_count")
    private val lastBackupMessageCountKey = longPreferencesKey("last_backup_message_count")
    private val lastActiveFirestoreUidKey = stringPreferencesKey("last_active_firestore_uid")
    private val biometricLockEnabledKey = booleanPreferencesKey("biometric_lock_enabled")

    val biometricLockEnabledFlow: Flow<Boolean> = context.dataStore.data
        .map { prefs -> prefs[biometricLockEnabledKey] ?: false }
        .distinctUntilChanged()

    suspend fun setBiometricLockEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[biometricLockEnabledKey] = enabled
        }
    }

    fun lockedChatsFlow(): Flow<Set<String>> = context.sessionDataStore.data
        .map { prefs ->
            val activeUid = prefs[lastActiveFirestoreUidKey]?.takeIf { it.isNotBlank() }
            val key = stringSetPreferencesKey(scopedName(activeUid, "locked_chat_ids"))
            prefs[key] ?: emptySet()
        }
        .distinctUntilChanged()

    suspend fun setChatLocked(chatId: String, locked: Boolean) {
        val clean = chatId.trim()
        if (clean.isEmpty()) return
        val activeUid = activeUidOrNull()
        val key = stringSetPreferencesKey(scopedName(activeUid, "locked_chat_ids"))
        context.sessionDataStore.edit { prefs ->
            val current = (prefs[key] ?: emptySet()).toMutableSet()
            if (locked) current.add(clean) else current.remove(clean)
            prefs[key] = current
        }
    }

    fun chatDisappearingSecondsFlow(chatId: String): Flow<Long> = context.sessionDataStore.data
        .map { prefs ->
            val activeUid = prefs[lastActiveFirestoreUidKey]?.takeIf { it.isNotBlank() }
            val key = longPreferencesKey(scopedName(activeUid, "chat_disappear_$chatId"))
            prefs[key] ?: 0L
        }
        .distinctUntilChanged()

    suspend fun setChatDisappearingSeconds(chatId: String, seconds: Long) {
        val clean = chatId.trim()
        if (clean.isEmpty()) return
        val activeUid = activeUidOrNull()
        val key = longPreferencesKey(scopedName(activeUid, "chat_disappear_$clean"))
        context.sessionDataStore.edit { prefs ->
            if (seconds <= 0L) prefs.remove(key) else prefs[key] = seconds
        }
    }

    private fun scopedName(uid: String?, baseName: String): String =
        if (!uid.isNullOrBlank()) "${uid}__$baseName" else baseName

    private fun isGlobalSessionPointerKeyName(
        name: String,
        preserveAutoSignInSuppressed: Boolean,
    ): Boolean {
        if (name == "auth_suppress_auto_signin") {
            return !preserveAutoSignInSuppressed
        }
        return name == "device_session_id" ||
            name == "cached_auth_session_json" ||
            name == "guest_mode_active" ||
            name == "guest_local_state_json" ||
            name == "last_active_firestore_uid"
    }

    private fun isAccountScopedBaseKeyName(unprefixed: String): Boolean {
        return unprefixed.startsWith("draft_") ||
            unprefixed.startsWith("chat_wallpaper_") ||
            unprefixed.startsWith("chat_accent_") ||
            unprefixed.startsWith("chat_notif_") ||
            unprefixed.startsWith("chat_mute_until_") ||
            unprefixed.startsWith("chat_disappear_") ||
            unprefixed == "locked_chat_ids" ||
            unprefixed == "read_notification_ids" ||
            unprefixed == "reminders_json" ||
            unprefixed == "last_backup_millis" ||
            unprefixed == "last_backup_type" ||
            unprefixed == "last_backup_chat_count" ||
            unprefixed == "last_backup_message_count"
    }

    private fun isSensitiveOrAccountScopedKeyName(
        name: String,
        previousUid: String? = null,
        preserveAutoSignInSuppressed: Boolean = false,
    ): Boolean {
        if (isGlobalSessionPointerKeyName(name, preserveAutoSignInSuppressed)) {
            return true
        }
        if (name == "auth_suppress_auto_signin" && preserveAutoSignInSuppressed) {
            return false
        }
        val delimiterIndex = name.indexOf("__")
        if (delimiterIndex > 0) {
            val unprefixed = name.substring(delimiterIndex + 2)
            return if (!previousUid.isNullOrBlank()) {
                name.startsWith("${previousUid}__")
            } else {
                isAccountScopedBaseKeyName(unprefixed) ||
                    isGlobalSessionPointerKeyName(unprefixed, preserveAutoSignInSuppressed)
            }
        }
        return isAccountScopedBaseKeyName(name)
    }

    private suspend fun activeUidOrNull(): String? =
        context.sessionDataStore.data.first()[lastActiveFirestoreUidKey]?.takeIf { it.isNotBlank() }

    override suspend fun getLastActiveFirestoreUid(): String? = activeUidOrNull()

    override suspend fun setLastActiveFirestoreUid(uid: String?) {
        context.sessionDataStore.edit { prefs ->
            val clean = uid?.takeIf { it.isNotBlank() }
            if (clean == null) {
                prefs.remove(lastActiveFirestoreUidKey)
            } else {
                prefs[lastActiveFirestoreUidKey] = clean
            }
        }
    }

    val allDraftsFlow: Flow<Map<String, String>> = context.sessionDataStore.data
        .map { prefs ->
            val activeUid = prefs[lastActiveFirestoreUidKey]?.takeIf { it.isNotBlank() }
            val prefix = if (activeUid != null) "${activeUid}__draft_" else "draft_"
            buildMap {
                prefs.asMap().forEach { (key, value) ->
                    if (key.name.startsWith(prefix) && value is String && value.isNotBlank()) {
                        put(key.name.removePrefix(prefix), value)
                    }
                }
            }
        }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)

    val readNotificationIdsFlow: Flow<Set<String>> = context.sessionDataStore.data
        .map { prefs ->
            val activeUid = prefs[lastActiveFirestoreUidKey]?.takeIf { it.isNotBlank() }
            val key = stringSetPreferencesKey(scopedName(activeUid, "read_notification_ids"))
            prefs[key] ?: emptySet()
        }
        .distinctUntilChanged()

    val wallpaperPresetFlow: Flow<WallpaperPreset> = context.dataStore.data
        .map { prefs -> WallpaperPreset.fromRaw(prefs[wallpaperPresetKey]) }
        .distinctUntilChanged()

    val accentPaletteFlow: Flow<AppAccentPalette> = context.dataStore.data
        .map { prefs -> AppAccentPalette.fromRaw(prefs[accentPaletteKey]) }
        .distinctUntilChanged()

    val bubbleStyleFlow: Flow<BubbleStylePreset> = context.dataStore.data
        .map { prefs -> BubbleStylePreset.fromRaw(prefs[bubbleStyleKey]) }
        .distinctUntilChanged()

    val fontScaleFlow: Flow<Float> = context.dataStore.data
        .map { prefs -> (prefs[fontScaleKey] ?: 1f).coerceIn(0.85f, 1.3f) }
        .distinctUntilChanged()

    val themeModeFlow: Flow<WesalThemeMode> = context.dataStore.data
        .map { prefs -> resolveSavedThemeMode(prefs) }
        .distinctUntilChanged()

    val appLanguageFlow: Flow<AppLanguage> = context.dataStore.data
        .map { prefs -> AppLanguage.fromRaw(prefs[appLanguageKey]) }
        .distinctUntilChanged()

    val themeAppearanceFlow: Flow<ThemeAppearancePrefs> = context.dataStore.data
        .map { prefs ->
            ThemeAppearancePrefs(
                wallpaperPreset = WallpaperPreset.fromRaw(prefs[wallpaperPresetKey]),
                accentPalette = AppAccentPalette.fromRaw(prefs[accentPaletteKey]),
                bubbleStyle = BubbleStylePreset.fromRaw(prefs[bubbleStyleKey]),
                fontScale = (prefs[fontScaleKey] ?: 1f).coerceIn(0.85f, 1.3f),
                themeMode = resolveSavedThemeMode(prefs),
                appLanguage = AppLanguage.fromRaw(prefs[appLanguageKey]),
            )
        }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)

    private fun resolveSavedThemeMode(prefs: Preferences): WesalThemeMode {
        val raw = prefs[themeModeKey]
        if (!raw.isNullOrBlank()) return WesalThemeMode.fromRaw(raw)
        val palette = AppAccentPalette.fromRaw(prefs[accentPaletteKey])
        return if (palette.isDark) WesalThemeMode.DARK else WesalThemeMode.AUTO
    }

    val notificationsEnabledFlow: Flow<Boolean> = context.dataStore.data
        .map { prefs -> prefs[notificationsEnabledKey] ?: true }
        .distinctUntilChanged()

    val inAppSoundsEnabledFlow: Flow<Boolean> = context.dataStore.data
        .map { prefs -> prefs[inAppSoundsEnabledKey] ?: true }
        .distinctUntilChanged()

    val notificationToneFlow: Flow<NotificationTonePreset> = context.dataStore.data
        .map { prefs -> NotificationTonePreset.fromRaw(prefs[notificationToneKey]) }
        .distinctUntilChanged()

    val autoBackupEnabledFlow: Flow<Boolean> = context.dataStore.data
        .map { prefs -> prefs[autoBackupEnabledKey] ?: true }
        .distinctUntilChanged()

    val lastBackupMillisFlow: Flow<Long> = context.sessionDataStore.data
        .map { prefs ->
            val activeUid = prefs[lastActiveFirestoreUidKey]?.takeIf { it.isNotBlank() }
            val key = longPreferencesKey(scopedName(activeUid, "last_backup_millis"))
            prefs[key] ?: 0L
        }
        .distinctUntilChanged()

    val aiFeaturesOptInFlow: Flow<Boolean> = context.dataStore.data
        .map { prefs -> prefs[aiFeaturesOptInKey] ?: false }
        .distinctUntilChanged()

    val remindersFlow: Flow<List<MessageReminder>> = context.sessionDataStore.data
        .map { prefs ->
            val activeUid = prefs[lastActiveFirestoreUidKey]?.takeIf { it.isNotBlank() }
            val key = stringPreferencesKey(scopedName(activeUid, "reminders_json"))
            prefs[key].orEmpty()
        }
        .distinctUntilChanged()
        .map { raw -> decodeReminders(raw) }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)

    val callDefaultVideoFlow: Flow<Boolean> = context.dataStore.data
        .map { prefs -> prefs[callDefaultVideoKey] ?: false }
        .distinctUntilChanged()

    val callAlertsEnabledFlow: Flow<Boolean> = context.dataStore.data
        .map { prefs -> prefs[callAlertsEnabledKey] ?: true }
        .distinctUntilChanged()

    val callSpeakerDefaultFlow: Flow<Boolean> = context.dataStore.data
        .map { prefs -> prefs[callSpeakerDefaultKey] ?: false }
        .distinctUntilChanged()

    override val cachedSessionFlow: Flow<CachedAuthSession?> = context.sessionDataStore.data
        .map { prefs -> prefs[cachedSessionJsonKey].orEmpty() }
        .distinctUntilChanged()
        .map { raw -> decodeCachedSession(raw) }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)

    override val guestModeActiveFlow: Flow<Boolean> = context.sessionDataStore.data
        .map { prefs -> prefs[guestModeActiveKey] ?: false }
        .distinctUntilChanged()

    override val autoSignInSuppressedFlow: Flow<Boolean> = context.sessionDataStore.data
        .map { prefs -> prefs[autoSignInSuppressedKey] ?: false }
        .distinctUntilChanged()

    val guestStateFlow: Flow<String> = context.sessionDataStore.data
        .map { prefs -> prefs[guestStateJsonKey].orEmpty() }
        .distinctUntilChanged()

    val lastBackupMetaFlow: Flow<LastBackupMeta> = context.sessionDataStore.data
        .map { prefs ->
            val activeUid = prefs[lastActiveFirestoreUidKey]?.takeIf { it.isNotBlank() }
            LastBackupMeta(
                lastBackupMillis = prefs[longPreferencesKey(scopedName(activeUid, "last_backup_millis"))] ?: 0L,
                backupType = prefs[stringPreferencesKey(scopedName(activeUid, "last_backup_type"))] ?: "MANUAL",
                chatCount = prefs[longPreferencesKey(scopedName(activeUid, "last_backup_chat_count"))] ?: 0L,
                messageCount = prefs[longPreferencesKey(scopedName(activeUid, "last_backup_message_count"))] ?: 0L,
            )
        }
        .distinctUntilChanged()

    fun chatWallpaperFlow(chatId: String): Flow<WallpaperPreset?> =
        context.sessionDataStore.data
            .map { prefs ->
                val activeUid = prefs[lastActiveFirestoreUidKey]?.takeIf { it.isNotBlank() }
                prefs[stringPreferencesKey(scopedName(activeUid, "chat_wallpaper_$chatId"))]?.let {
                    WallpaperPreset.fromRaw(it)
                }
            }
            .distinctUntilChanged()

    fun chatAccentFlow(chatId: String): Flow<AppAccentPalette?> =
        context.sessionDataStore.data
            .map { prefs ->
                val activeUid = prefs[lastActiveFirestoreUidKey]?.takeIf { it.isNotBlank() }
                prefs[stringPreferencesKey(scopedName(activeUid, "chat_accent_$chatId"))]?.let {
                    AppAccentPalette.fromRaw(it)
                }
            }
            .distinctUntilChanged()

    fun chatNotifModeFlow(chatId: String): Flow<ChatNotifMode> =
        context.sessionDataStore.data
            .map { prefs ->
                val activeUid = prefs[lastActiveFirestoreUidKey]?.takeIf { it.isNotBlank() }
                ChatNotifMode.fromRaw(prefs[stringPreferencesKey(scopedName(activeUid, "chat_notif_$chatId"))])
            }
            .distinctUntilChanged()

    fun chatMuteUntilFlow(chatId: String): Flow<Long> =
        context.sessionDataStore.data
            .map { prefs ->
                val activeUid = prefs[lastActiveFirestoreUidKey]?.takeIf { it.isNotBlank() }
                prefs[longPreferencesKey(scopedName(activeUid, "chat_mute_until_$chatId"))] ?: 0L
            }
            .distinctUntilChanged()

    override suspend fun getOrCreateDeviceSessionId(): String =
        getOrCreateDeviceSessionId(activeUidOrNull().orEmpty())

    override suspend fun getOrCreateDeviceSessionId(uid: String): String {
        val cleanUid = uid.takeIf { it.isNotBlank() }
        val key = stringPreferencesKey(scopedName(cleanUid, "device_session_id"))
        val existing = context.sessionDataStore.data.first()[key]
        if (!existing.isNullOrBlank()) return existing
        val generated = "sess_${UUID.randomUUID().toString().replace("-", "").take(18)}"
        context.sessionDataStore.edit { prefs ->
            prefs[key] = generated
        }
        return generated
    }

    suspend fun setWallpaperPreset(preset: WallpaperPreset) {
        context.dataStore.edit { prefs ->
            prefs[wallpaperPresetKey] = preset.name
        }
    }

    suspend fun setAccentPalette(palette: AppAccentPalette) {
        context.dataStore.edit { prefs ->
            prefs[accentPaletteKey] = palette.name
        }
    }

    suspend fun setBubbleStyle(style: BubbleStylePreset) {
        context.dataStore.edit { prefs ->
            prefs[bubbleStyleKey] = style.name
        }
    }

    suspend fun setFontScale(scale: Float) {
        context.dataStore.edit { prefs ->
            prefs[fontScaleKey] = scale.coerceIn(0.85f, 1.3f)
        }
    }

    suspend fun setThemeMode(mode: WesalThemeMode) {
        context.dataStore.edit { prefs ->
            prefs[themeModeKey] = mode.name
        }
    }

    suspend fun setChatWallpaper(chatId: String, preset: WallpaperPreset?) {
        if (chatId.isBlank()) return
        context.sessionDataStore.edit { prefs ->
            val activeUid = prefs[lastActiveFirestoreUidKey]?.takeIf { it.isNotBlank() }
            val key = stringPreferencesKey(scopedName(activeUid, "chat_wallpaper_$chatId"))
            if (preset == null) prefs.remove(key) else prefs[key] = preset.name
        }
    }

    suspend fun setChatAccent(chatId: String, palette: AppAccentPalette?) {
        if (chatId.isBlank()) return
        context.sessionDataStore.edit { prefs ->
            val activeUid = prefs[lastActiveFirestoreUidKey]?.takeIf { it.isNotBlank() }
            val key = stringPreferencesKey(scopedName(activeUid, "chat_accent_$chatId"))
            if (palette == null) prefs.remove(key) else prefs[key] = palette.name
        }
    }

    suspend fun setChatNotifMode(chatId: String, mode: ChatNotifMode, muteUntilMillis: Long = 0L) {
        if (chatId.isBlank()) return
        context.sessionDataStore.edit { prefs ->
            val activeUid = prefs[lastActiveFirestoreUidKey]?.takeIf { it.isNotBlank() }
            val modeKey = stringPreferencesKey(scopedName(activeUid, "chat_notif_$chatId"))
            val muteKey = longPreferencesKey(scopedName(activeUid, "chat_mute_until_$chatId"))
            prefs[modeKey] = mode.name
            if (muteUntilMillis <= 0L) prefs.remove(muteKey) else prefs[muteKey] = muteUntilMillis
        }
    }

    suspend fun setAiFeaturesOptIn(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[aiFeaturesOptInKey] = enabled
        }
    }

    suspend fun setAppLanguage(language: AppLanguage) {
        context.dataStore.edit { prefs ->
            prefs[appLanguageKey] = language.tag
        }
    }

    suspend fun setNotificationsEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[notificationsEnabledKey] = enabled
        }
    }

    suspend fun setInAppSoundsEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[inAppSoundsEnabledKey] = enabled
        }
    }

    suspend fun setNotificationTone(preset: NotificationTonePreset) {
        context.dataStore.edit { prefs ->
            prefs[notificationToneKey] = preset.name
        }
    }

    suspend fun setCallDefaultVideo(videoByDefault: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[callDefaultVideoKey] = videoByDefault
        }
    }

    suspend fun setCallAlertsEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[callAlertsEnabledKey] = enabled
        }
    }

    suspend fun setCallSpeakerDefault(speakerByDefault: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[callSpeakerDefaultKey] = speakerByDefault
        }
    }

    suspend fun setAutoBackupEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[autoBackupEnabledKey] = enabled
        }
    }

    suspend fun setLastBackupMillis(millis: Long) {
        context.sessionDataStore.edit { prefs ->
            val activeUid = prefs[lastActiveFirestoreUidKey]?.takeIf { it.isNotBlank() }
            val key = longPreferencesKey(scopedName(activeUid, "last_backup_millis"))
            prefs[key] = millis
        }
    }

    suspend fun setLastBackupMeta(
        millis: Long,
        backupType: String,
        chatCount: Long,
        messageCount: Long,
    ) {
        context.sessionDataStore.edit { prefs ->
            val activeUid = prefs[lastActiveFirestoreUidKey]?.takeIf { it.isNotBlank() }
            prefs[longPreferencesKey(scopedName(activeUid, "last_backup_millis"))] = millis
            prefs[stringPreferencesKey(scopedName(activeUid, "last_backup_type"))] = backupType.ifBlank { "MANUAL" }
            prefs[longPreferencesKey(scopedName(activeUid, "last_backup_chat_count"))] = chatCount.coerceAtLeast(0L)
            prefs[longPreferencesKey(scopedName(activeUid, "last_backup_message_count"))] = messageCount.coerceAtLeast(0L)
        }
    }

    override suspend fun saveCachedAuthSession(
        user: PrivateUser,
        signedInAtMillis: Long?,
        providerId: String,
    ) {
        if (user.uid.isBlank()) return
        val now = System.currentTimeMillis()
        context.sessionDataStore.edit { prefs ->
            val previous = decodeCachedSession(prefs[cachedSessionJsonKey].orEmpty())
                ?.takeIf { it.uid == user.uid }
            val resolvedSignedInAt = signedInAtMillis
                ?: previous?.lastSignedInAtMillis?.takeIf { it > 0L }
                ?: now
            val encoded = JSONObject().apply {
                put("uid", user.uid)
                put("displayName", user.displayName)
                put("username", user.username ?: "")
                put("normalizedUsername", user.normalizedUsername ?: "")
                put("about", user.about)
                put("email", user.email ?: "")
                put("photoUrl", user.photoUrl ?: "")
                put("profileBadge", user.profileBadge)
                put("avatarFrame", user.avatarFrame)
                put("profileTheme", user.profileTheme)
                put("hasClaimedUsername", user.hasClaimedUsername())
                put("providerId", providerId.ifBlank { previous?.providerId ?: "google.com" })
                put("lastSignedInAtMillis", resolvedSignedInAt)
                put("lastProfileSyncAtMillis", now)
            }.toString()
            prefs[cachedSessionJsonKey] = encoded
            prefs[guestModeActiveKey] = false
            prefs[autoSignInSuppressedKey] = false
        }
    }

    override suspend fun clearCachedAuthSession() {
        context.sessionDataStore.edit { prefs ->
            prefs.remove(cachedSessionJsonKey)
        }
    }

    /**
     * Removes all account-scoped local preferences (drafts, reminders, read notification IDs,
     * backup metadata, per-chat customizations, guest state, and cached auth session) from
     * wesal_session_prefs (and any legacy keys from wesal_prefs) when signing out or switching
     * accounts. Pure device preferences (theme palette, font scale, wallpaper preset, notification
     * tone) remain intact in wesal_prefs.
     */
    suspend fun clearUserSessionDataOnAccountSwitch(
        previousUid: String? = null,
        preserveAutoSignInSuppressed: Boolean = false,
    ) {
        var resolvedDepartingUid = previousUid?.takeIf { it.isNotBlank() }
        context.sessionDataStore.edit { prefs ->
            val effectivePreviousUid = resolvedDepartingUid
                ?: prefs[lastActiveFirestoreUidKey]?.takeIf { it.isNotBlank() }
                ?: decodeCachedSession(prefs[cachedSessionJsonKey].orEmpty())?.uid?.takeIf { it.isNotBlank() }
            resolvedDepartingUid = effectivePreviousUid
            val keysToRemove = prefs.asMap().keys.filter { key ->
                isSensitiveOrAccountScopedKeyName(
                    name = key.name,
                    previousUid = effectivePreviousUid,
                    preserveAutoSignInSuppressed = preserveAutoSignInSuppressed,
                )
            }
            keysToRemove.forEach { prefs.remove(it) }
            prefs.remove(cachedSessionJsonKey)
            prefs.remove(guestModeActiveKey)
            prefs.remove(guestStateJsonKey)
            prefs.remove(readNotificationIdsKey)
            prefs.remove(remindersJsonKey)
            prefs.remove(lastBackupMillisKey)
            prefs.remove(lastBackupTypeKey)
            prefs.remove(lastBackupChatCountKey)
            prefs.remove(lastBackupMessageCountKey)
            prefs.remove(deviceSessionIdKey)
            prefs.remove(lastActiveFirestoreUidKey)
            prefs.remove(stringSetPreferencesKey("locked_chat_ids"))
            if (!preserveAutoSignInSuppressed) {
                prefs.remove(autoSignInSuppressedKey)
            }
        }
        context.dataStore.edit { prefs ->
            val legacySensitive = prefs.asMap().keys.filter { key ->
                isSensitiveOrAccountScopedKeyName(
                    name = key.name,
                    previousUid = resolvedDepartingUid,
                    preserveAutoSignInSuppressed = preserveAutoSignInSuppressed,
                )
            }
            legacySensitive.forEach { prefs.remove(it) }
        }
    }

    override suspend fun setGuestModeActive(active: Boolean) {
        context.sessionDataStore.edit { prefs ->
            prefs[guestModeActiveKey] = active
        }
    }

    override suspend fun setAutoSignInSuppressed(suppressed: Boolean) {
        context.sessionDataStore.edit { prefs ->
            prefs[autoSignInSuppressedKey] = suppressed
        }
    }

    suspend fun saveGuestState(json: String) {
        context.sessionDataStore.edit { prefs ->
            prefs[guestStateJsonKey] = json
        }
    }

    suspend fun currentAppearancePrefs(): BackupAppearancePrefs {
        val prefs = context.dataStore.data.first()
        return BackupAppearancePrefs(
            wallpaperPreset = WallpaperPreset.fromRaw(prefs[wallpaperPresetKey]).name,
            accentPalette = AppAccentPalette.fromRaw(prefs[accentPaletteKey]).name,
            bubbleStyle = BubbleStylePreset.fromRaw(prefs[bubbleStyleKey]).name,
            fontScale = (prefs[fontScaleKey] ?: 1f).coerceIn(0.85f, 1.3f),
            notificationTone = NotificationTonePreset.fromRaw(prefs[notificationToneKey]).name,
        )
    }

    suspend fun applyAppearanceFromBackup(
        wallpaperPreset: String?,
        accentPalette: String?,
        bubbleStyle: String?,
        fontScale: Float?,
        notificationTone: String?,
    ) {
        context.dataStore.edit { prefs ->
            wallpaperPreset?.takeIf { it.isNotBlank() }?.let {
                prefs[wallpaperPresetKey] = WallpaperPreset.fromRaw(it).name
            }
            accentPalette?.takeIf { it.isNotBlank() }?.let {
                prefs[accentPaletteKey] = AppAccentPalette.fromRaw(it).name
            }
            bubbleStyle?.takeIf { it.isNotBlank() }?.let {
                prefs[bubbleStyleKey] = BubbleStylePreset.fromRaw(it).name
            }
            fontScale?.let {
                prefs[fontScaleKey] = it.coerceIn(0.85f, 1.3f)
            }
            notificationTone?.takeIf { it.isNotBlank() }?.let {
                prefs[notificationToneKey] = NotificationTonePreset.fromRaw(it).name
            }
        }
    }

    suspend fun saveChatDraft(chatId: String, text: String) {
        if (chatId.isBlank()) return
        context.sessionDataStore.edit { prefs ->
            val activeUid = prefs[lastActiveFirestoreUidKey]?.takeIf { it.isNotBlank() }
            val key = stringPreferencesKey(scopedName(activeUid, "draft_$chatId"))
            val clean = text.trim()
            if (clean.isEmpty()) {
                prefs.remove(key)
            } else {
                prefs[key] = text.take(2000)
            }
        }
    }

    suspend fun clearChatDraft(chatId: String) {
        if (chatId.isBlank()) return
        context.sessionDataStore.edit { prefs ->
            val activeUid = prefs[lastActiveFirestoreUidKey]?.takeIf { it.isNotBlank() }
            val key = stringPreferencesKey(scopedName(activeUid, "draft_$chatId"))
            prefs.remove(key)
        }
    }

    suspend fun markNotificationRead(notificationId: String) {
        if (notificationId.isBlank()) return
        context.sessionDataStore.edit { prefs ->
            val activeUid = prefs[lastActiveFirestoreUidKey]?.takeIf { it.isNotBlank() }
            val key = stringSetPreferencesKey(scopedName(activeUid, "read_notification_ids"))
            val current = prefs[key] ?: emptySet()
            prefs[key] = (current + notificationId).toList().takeLast(300).toSet()
        }
    }

    suspend fun markAllNotificationsRead(notificationIds: Collection<String>) {
        if (notificationIds.isEmpty()) return
        context.sessionDataStore.edit { prefs ->
            val activeUid = prefs[lastActiveFirestoreUidKey]?.takeIf { it.isNotBlank() }
            val key = stringSetPreferencesKey(scopedName(activeUid, "read_notification_ids"))
            val current = prefs[key] ?: emptySet()
            prefs[key] = (current + notificationIds).toList().takeLast(300).toSet()
        }
    }

    suspend fun addReminder(reminder: MessageReminder) {
        context.sessionDataStore.edit { prefs ->
            val activeUid = prefs[lastActiveFirestoreUidKey]?.takeIf { it.isNotBlank() }
            val key = stringPreferencesKey(scopedName(activeUid, "reminders_json"))
            val current = decodeReminders(prefs[key].orEmpty())
                .filterNot { it.messageId == reminder.messageId && it.chatId == reminder.chatId }
            val updated = (current + reminder).sortedBy { it.remindAtMillis }.take(80)
            prefs[key] = encodeReminders(updated)
        }
    }

    suspend fun removeReminder(reminderId: String) {
        context.sessionDataStore.edit { prefs ->
            val activeUid = prefs[lastActiveFirestoreUidKey]?.takeIf { it.isNotBlank() }
            val key = stringPreferencesKey(scopedName(activeUid, "reminders_json"))
            val updated = decodeReminders(prefs[key].orEmpty())
                .filterNot { it.id == reminderId }
            prefs[key] = encodeReminders(updated)
        }
    }

    suspend fun pruneExpiredReminders(olderThanMillis: Long = System.currentTimeMillis() - 7 * 86_400_000L) {
        context.sessionDataStore.edit { prefs ->
            val activeUid = prefs[lastActiveFirestoreUidKey]?.takeIf { it.isNotBlank() }
            val key = stringPreferencesKey(scopedName(activeUid, "reminders_json"))
            val updated = decodeReminders(prefs[key].orEmpty())
                .filter { it.remindAtMillis >= olderThanMillis }
            prefs[key] = encodeReminders(updated)
        }
    }

    private fun decodeReminders(raw: String): List<MessageReminder> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
                    add(
                        MessageReminder(
                            id = id,
                            chatId = obj.optString("chatId"),
                            chatTitle = obj.optString("chatTitle"),
                            messageId = obj.optString("messageId"),
                            previewText = obj.optString("previewText"),
                            remindAtMillis = obj.optLong("remindAtMillis", 0L),
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun encodeReminders(items: List<MessageReminder>): String {
        val arr = JSONArray()
        items.forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("chatId", item.chatId)
                    put("chatTitle", item.chatTitle)
                    put("messageId", item.messageId)
                    put("previewText", item.previewText.take(160))
                    put("remindAtMillis", item.remindAtMillis)
                }
            )
        }
        return arr.toString()
    }

    private fun decodeCachedSession(raw: String): CachedAuthSession? {
        if (raw.isBlank()) return null
        return runCatching {
            val obj = JSONObject(raw)
            val uid = obj.optString("uid").takeIf { it.isNotBlank() } ?: return@runCatching null
            CachedAuthSession(
                uid = uid,
                displayName = obj.optString("displayName"),
                username = obj.optString("username"),
                normalizedUsername = obj.optString("normalizedUsername"),
                about = obj.optString("about"),
                email = obj.optString("email"),
                photoUrl = obj.optString("photoUrl"),
                profileBadge = obj.optString("profileBadge", "NONE"),
                avatarFrame = obj.optString("avatarFrame", "CLASSIC"),
                profileTheme = obj.optString("profileTheme", "DEFAULT"),
                hasClaimedUsername = obj.optBoolean("hasClaimedUsername", false),
                providerId = obj.optString("providerId", "google.com"),
                lastSignedInAtMillis = obj.optLong("lastSignedInAtMillis", 0L),
                lastProfileSyncAtMillis = obj.optLong("lastProfileSyncAtMillis", 0L),
            )
        }.getOrNull()
    }
}
