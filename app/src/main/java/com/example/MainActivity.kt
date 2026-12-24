package com.example

import android.app.PictureInPictureParams
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.fragment.app.FragmentActivity
import androidx.core.view.WindowCompat
import com.example.core.i18n.AppLocaleHelper
import com.example.lifecycle.ErrorDomain
import com.example.lifecycle.WesalActivityLifecycleLogger
import com.example.lifecycle.WesalCrashlytics
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.ai.configureAppCheck
import com.example.data.auth.AuthSessionState
import com.example.data.auth.AuthenticationManager
import com.example.data.auth.BiometricLockHelper
import com.example.ui.icons.WesalModernIcons
import com.example.data.firestore.FirestoreProvider
import com.example.data.model.UsernamePolicy
import com.example.data.model.UsernameValidationResult
import com.example.data.notifications.WesalNotificationHelper
import com.example.data.preferences.ThemePreferencesRepository
import com.example.data.repository.AuthRepository
import com.example.data.work.CloudBackupScheduler
import com.example.data.work.MessageOutboxScheduler
import com.example.data.work.ScheduledMessageScheduler
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.UsernameSetupScreen
import com.example.ui.components.AuroraGlassBackground
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.WesalLottieLoadingIndicator
import com.example.ui.components.WesalPrimaryButton
import com.example.ui.components.WesalSecondaryButton
import com.example.ui.screens.GuestAppShell
import com.example.ui.navigation.MainAppNavHost
import com.example.ui.theme.WesalDimens
import com.example.ui.theme.WesalTheme
import com.example.ui.theme.WesalThemeTokens
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "WesalMainActivity"
private const val KEY_LAUNCH_TARGET_CONSUMED = "wesal_launch_target_consumed"

private sealed interface StartupInitResult<out T> {
    data object Loading : StartupInitResult<Nothing>
    data class Ready<T>(val value: T) : StartupInitResult<T>
    data class Error(val message: String) : StartupInitResult<Nothing>
}

private data class LaunchNotificationTarget(
    val chatId: String = "",
    val messageId: String = "",
    val callId: String = "",
    val autoAcceptCall: Boolean = false,
    val qrUsername: String = "",
    val requestNonce: Int = 0,
)

class MainActivity : FragmentActivity() {
    private var launchTargetState by mutableStateOf(LaunchNotificationTarget())
    private var launchTargetConsumed: Boolean = false
    private var isInPipModeState by mutableStateOf(false)
    private var videoCallPipEligible: Boolean = false

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase)
        runCatching {
            AppLocaleHelper.buildLocaleOverrideConfiguration(newBase)?.let { overrideConfig ->
                applyOverrideConfiguration(overrideConfig)
            }
        }.onFailure { err ->
            Log.w(TAG, "Skipping locale override configuration: ${err.message}")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val launchIntent = intent
        try {
            configureAppCheck(this, launchIntent)
        } catch (t: Throwable) {
            Log.e(TAG, "AppCheck setup failed in onCreate", t)
            WesalActivityLifecycleLogger.logCompositionError("app_check_on_create", t)
        }
        applyEdgeToEdgeSafely(isDark = false)
        launchTargetConsumed = savedInstanceState?.getBoolean(KEY_LAUNCH_TARGET_CONSUMED, false) ?: false
        if (!launchTargetConsumed) {
            extractLaunchTarget(launchIntent, nonce = 1)?.let { launchTargetState = it }
        }
        setContent {
            val target = launchTargetState
            WesalRootApp(
                launchChatId = target.chatId,
                launchMessageId = target.messageId,
                launchCallId = target.callId,
                launchAutoAccept = target.autoAcceptCall,
                launchQrUsername = target.qrUsername,
                launchRequestNonce = target.requestNonce,
                isInPipMode = isInPipModeState,
                onSetVideoCallPipEligible = { eligible ->
                    if (videoCallPipEligible != eligible) {
                        videoCallPipEligible = eligible
                        updateAutoPipParams(eligible)
                    }
                },
                onRequestEnterPip = { enterVideoPipMode() },
                onConsumeLaunchTarget = {
                    launchTargetConsumed = true
                    launchTargetState = LaunchNotificationTarget(requestNonce = launchTargetState.requestNonce)
                },
            )
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_LAUNCH_TARGET_CONSUMED, launchTargetConsumed)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        WesalActivityLifecycleLogger.logConfigurationChange(this, newConfig)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.hasExtra("FIREBASE_APPCHECK_DEBUG_TOKEN")) {
            runCatching { configureAppCheck(this, intent) }
                .onFailure { err ->
                    Log.e(TAG, "AppCheck setup failed in onNewIntent", err)
                    WesalActivityLifecycleLogger.logCompositionError("app_check_new_intent", err)
                }
        }
        launchTargetConsumed = false
        extractLaunchTarget(intent, nonce = launchTargetState.requestNonce + 1)?.let {
            launchTargetState = it
        }
    }

    override fun onResume() {
        super.onResume()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && isInPipModeState && !isInPictureInPictureMode) {
            isInPipModeState = false
        }
    }

    override fun onDestroy() {
        videoCallPipEligible = false
        isInPipModeState = false
        super.onDestroy()
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (videoCallPipEligible && Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            enterVideoPipMode()
        }
    }

    override fun onPictureInPictureRequested(): Boolean {
        if (videoCallPipEligible && hasPipSystemFeature()) {
            return enterVideoPipMode()
        }
        return super.onPictureInPictureRequested()
    }

    @Deprecated("Deprecated in Java")
    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode)
        isInPipModeState = isInPictureInPictureMode
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration,
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isInPipModeState = isInPictureInPictureMode
        WesalActivityLifecycleLogger.logConfigurationChange(this, newConfig)
    }

    internal fun applyEdgeToEdgeSafely(isDark: Boolean) {
        runCatching {
            val barStyle = if (isDark) {
                SystemBarStyle.dark(Color.TRANSPARENT)
            } else {
                SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
            }
            enableEdgeToEdge(
                statusBarStyle = barStyle,
                navigationBarStyle = barStyle,
            )
        }.onFailure { err ->
            Log.w(TAG, "enableEdgeToEdge skipped/failed: ${err.message}", err)
        }
    }

    private fun hasPipSystemFeature(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            runCatching {
                packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
            }.getOrDefault(false)

    private fun resolvePipSourceRectHint(): Rect? {
        return runCatching {
            val rect = Rect()
            val decor = window?.decorView ?: return null
            if (decor.getGlobalVisibleRect(rect) && !rect.isEmpty) rect else null
        }.getOrNull()
    }

    private fun updateAutoPipParams(eligible: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            hasPipSystemFeature() &&
            !isFinishing &&
            !isDestroyed
        ) {
            runCatching {
                val builder = PictureInPictureParams.Builder()
                    .setAspectRatio(Rational(9, 16))
                    .setAutoEnterEnabled(eligible)
                resolvePipSourceRectHint()?.let { builder.setSourceRectHint(it) }
                setPictureInPictureParams(builder.build())
            }.onFailure { err ->
                Log.w(TAG, "Failed updating auto-PiP params: ${err.message}", err)
            }
        }
    }

    private fun enterVideoPipMode(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
            !hasPipSystemFeature() ||
            isFinishing ||
            isDestroyed
        ) {
            return false
        }
        return runCatching {
            val builder = PictureInPictureParams.Builder()
                .setAspectRatio(Rational(9, 16))
            resolvePipSourceRectHint()?.let { builder.setSourceRectHint(it) }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                builder.setAutoEnterEnabled(videoCallPipEligible)
            }
            enterPictureInPictureMode(builder.build())
            true
        }.getOrElse { err ->
            Log.w(TAG, "Failed to enter PiP mode: ${err.message}", err)
            WesalCrashlytics.logWarning(
                domain = ErrorDomain.UI,
                stage = "pip_enter",
                message = "Failed to enter PiP mode",
                throwable = err,
            )
            false
        }
    }

    private fun extractLaunchTarget(intent: Intent?, nonce: Int): LaunchNotificationTarget? {
        if (intent == null) return null
        return try {
            val chatId = sanitizeLaunchId(intent.getStringExtra(WesalNotificationHelper.EXTRA_CHAT_ID))
            val messageId = sanitizeLaunchId(intent.getStringExtra(WesalNotificationHelper.EXTRA_MESSAGE_ID))
            val callId = sanitizeLaunchId(intent.getStringExtra(WesalNotificationHelper.EXTRA_CALL_ID))
            val autoAccept = intent.getBooleanExtra(WesalNotificationHelper.EXTRA_AUTO_ACCEPT, false)
            if (callId.isNotBlank()) {
                WesalNotificationHelper.cancelCallNotification(applicationContext, callId)
            }
            val qrUsername = extractValidQrUsername(intent.data?.toString())
            if (chatId.isBlank() && callId.isBlank() && qrUsername.isBlank()) null
            else LaunchNotificationTarget(
                chatId = chatId,
                messageId = messageId,
                callId = callId,
                autoAcceptCall = autoAccept,
                qrUsername = qrUsername,
                requestNonce = nonce,
            )
        } catch (t: Throwable) {
            Log.e(TAG, "Malformed launch intent ignored safely", t)
            WesalActivityLifecycleLogger.logCompositionError("extract_launch_target", t)
            null
        }
    }

    internal companion object {
        private val VALID_LAUNCH_ID_REGEX = Regex("^[A-Za-z0-9_\\-]{1,128}$")

        internal fun sanitizeLaunchId(raw: String?): String {
            val candidate = raw?.trim().orEmpty()
            return if (VALID_LAUNCH_ID_REGEX.matches(candidate)) candidate else ""
        }

        internal fun extractValidQrUsername(dataUri: String?): String {
            val uri = dataUri?.trim().orEmpty()
            if (!uri.startsWith("wesal://u/", ignoreCase = true)) return ""
            val rawSegment = uri.substringAfter("wesal://u/")
                .substringBefore("?")
                .substringBefore("#")
                .substringBefore("/")
            return when (val result = UsernamePolicy.validate(rawSegment)) {
                is UsernameValidationResult.Valid -> result.normalizedUsername
                is UsernameValidationResult.Invalid -> ""
            }
        }
    }
}

@Composable
fun WesalRootApp(
    launchChatId: String = "",
    launchMessageId: String = "",
    launchCallId: String = "",
    launchAutoAccept: Boolean = false,
    launchQrUsername: String = "",
    launchRequestNonce: Int = 0,
    isInPipMode: Boolean = false,
    onSetVideoCallPipEligible: (Boolean) -> Unit = {},
    onRequestEnterPip: () -> Unit = {},
    onConsumeLaunchTarget: () -> Unit = {},
) {
    val context = LocalContext.current
    val themePreferencesRepository = remember(context) {
        ThemePreferencesRepository(context.applicationContext)
    }
    val defaultAppearance = remember { com.example.data.preferences.ThemeAppearancePrefs() }
    val safeAppearanceFlow = remember(themePreferencesRepository) {
        themePreferencesRepository.themeAppearanceFlow.catch { err ->
            Log.e(TAG, "Failed reading themeAppearanceFlow", err)
            WesalActivityLifecycleLogger.logCompositionError("prefs_theme_appearance", err)
            emit(defaultAppearance)
        }
    }
    val appearance by safeAppearanceFlow.collectAsStateWithLifecycle(initialValue = defaultAppearance)
    val wallpaperPreset = appearance.wallpaperPreset
    val accentPalette = appearance.accentPalette
    val bubbleStyle = appearance.bubbleStyle
    val fontScale = appearance.fontScale
    val themeMode = appearance.themeMode
    val effectiveDark = themeMode.resolveDark(androidx.compose.foundation.isSystemInDarkTheme())

    val activity = context as? ComponentActivity
    var lastAppliedDark by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(effectiveDark, activity) {
        if (effectiveDark != lastAppliedDark) {
            lastAppliedDark = effectiveDark
            if (activity is MainActivity) {
                activity.applyEdgeToEdgeSafely(isDark = effectiveDark)
            } else {
                activity?.window?.let { win ->
                    runCatching {
                        val controller = WindowCompat.getInsetsController(win, win.decorView)
                        controller.isAppearanceLightStatusBars = !effectiveDark
                        controller.isAppearanceLightNavigationBars = !effectiveDark
                    }.onFailure { err ->
                        Log.w(TAG, "Failed updating system bar appearance", err)
                    }
                }
            }
        }
    }

    val layoutDirection = if (appearance.appLanguage.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
    CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
        WesalTheme(
            wallpaperPreset = wallpaperPreset,
            accentPalette = accentPalette,
            bubbleStyle = bubbleStyle,
            fontScale = fontScale,
            themeMode = themeMode,
        ) {
            val safeBiometricFlow = remember(themePreferencesRepository) {
                themePreferencesRepository.biometricLockEnabledFlow.catch { err ->
                    Log.e(TAG, "Failed reading biometricLockEnabledFlow", err)
                    WesalActivityLifecycleLogger.logCompositionError("prefs_biometric_lock", err)
                    emit(false)
                }
            }
            val biometricLockEnabled by safeBiometricFlow.collectAsStateWithLifecycle(initialValue = false)
            var isBiometricUnlocked by remember { mutableStateOf(false) }
            val fragActivity = context as? FragmentActivity
            val shouldGateWithBiometric = biometricLockEnabled &&
                fragActivity != null &&
                !isBiometricUnlocked &&
                BiometricLockHelper.canAuthenticate(context)

            LaunchedEffect(shouldGateWithBiometric) {
                if (shouldGateWithBiometric && fragActivity != null) {
                    BiometricLockHelper.authenticate(
                        activity = fragActivity,
                        onSuccess = { isBiometricUnlocked = true },
                    )
                }
            }

            if (shouldGateWithBiometric && fragActivity != null) {
                val tokens = WesalThemeTokens.colors
                AuroraGlassBackground {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            androidx.compose.material3.Icon(
                                imageVector = WesalModernIcons.BiometricLock,
                                contentDescription = null,
                                tint = tokens.accentInk,
                                modifier = Modifier.size(56.dp),
                            )
                            Text(
                                text = stringResource(id = R.string.biometric_locked_title),
                                style = MaterialTheme.typography.titleLarge,
                                color = tokens.inkPrimary,
                            )
                            Text(
                                text = stringResource(id = R.string.biometric_locked_subtitle),
                                style = MaterialTheme.typography.bodyMedium,
                                color = tokens.inkSecondary,
                            )
                            WesalPrimaryButton(
                                text = stringResource(id = R.string.biometric_unlock),
                                onClick = {
                                    BiometricLockHelper.authenticate(
                                        activity = fragActivity,
                                        onSuccess = { isBiometricUnlocked = true },
                                    )
                                },
                            )
                        }
                    }
                }
            } else {
                AppAuthGate(
                    themePreferencesRepository = themePreferencesRepository,
                    launchChatId = launchChatId,
                    launchMessageId = launchMessageId,
                    launchCallId = launchCallId,
                    launchAutoAccept = launchAutoAccept,
                    launchQrUsername = launchQrUsername,
                    launchRequestNonce = launchRequestNonce,
                    isInPipMode = isInPipMode,
                    onSetVideoCallPipEligible = onSetVideoCallPipEligible,
                    onRequestEnterPip = onRequestEnterPip,
                    onConsumeLaunchTarget = onConsumeLaunchTarget,
                )
            }
        }
    }
}

@Composable
private fun AppAuthGate(
    themePreferencesRepository: ThemePreferencesRepository,
    launchChatId: String = "",
    launchMessageId: String = "",
    launchCallId: String = "",
    launchAutoAccept: Boolean = false,
    launchQrUsername: String = "",
    launchRequestNonce: Int = 0,
    isInPipMode: Boolean = false,
    onSetVideoCallPipEligible: (Boolean) -> Unit = {},
    onRequestEnterPip: () -> Unit = {},
    onConsumeLaunchTarget: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var authRetryNonce by remember { mutableIntStateOf(0) }
    val authManagerState by produceState<StartupInitResult<AuthenticationManager>>(
        initialValue = StartupInitResult.Loading,
        context,
        authRetryNonce,
    ) {
        value = StartupInitResult.Loading
        value = try {
            val mgr = withContext(Dispatchers.IO) {
                AuthenticationManager.getInstance(context.applicationContext)
            }
            StartupInitResult.Ready(mgr)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            WesalActivityLifecycleLogger.logCompositionError("auth_manager_init", t)
            StartupInitResult.Error(t.localizedMessage ?: "تعذر تهيئة جلسة المصادقة")
        }
    }
    val authManager = when (val result = authManagerState) {
        StartupInitResult.Loading -> {
            val tokens = WesalThemeTokens.colors
            AuroraGlassBackground {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(
                        color = tokens.accentSolid,
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(40.dp),
                    )
                }
            }
            return
        }
        is StartupInitResult.Error -> {
            AuroraGlassBackground {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        EmptyStatePanel(
                            icon = Icons.Rounded.CloudOff,
                            title = stringResource(id = R.string.session_init_error_title),
                            subtitle = result.message,
                            isError = true,
                        )
                        WesalPrimaryButton(
                            text = stringResource(id = R.string.retry_action),
                            onClick = { authRetryNonce++ },
                        )
                    }
                }
            }
            return
        }
        is StartupInitResult.Ready -> result.value
    }

    val sessionState by authManager.authState.collectAsStateWithLifecycle()
    val reducedMotion = com.example.ui.theme.LocalWesalReducedMotion.current

    AnimatedContent(
        targetState = sessionState,
        contentKey = { s ->
            when (s) {
                AuthSessionState.Initializing -> "initializing"
                is AuthSessionState.SignedOut -> if (s.isGuestMode) "guest" else "signed_out"
                is AuthSessionState.Authenticated -> "auth_${s.account.uid}"
            }
        },
        transitionSpec = {
            val dur = if (reducedMotion) 0 else com.example.ui.theme.WesalMotion.DurationNormal
            fadeIn(tween(dur, easing = com.example.ui.theme.WesalMotion.StandardEasing)) togetherWith
                fadeOut(tween(if (reducedMotion) 0 else com.example.ui.theme.WesalMotion.DurationFast, easing = com.example.ui.theme.WesalMotion.ExitEasing))
        },
        label = "appAuthGateTransition",
    ) { state ->
        when (state) {
        AuthSessionState.Initializing -> {
            val tokens = WesalThemeTokens.colors
            AuroraGlassBackground {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(
                        color = tokens.accentSolid,
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(40.dp),
                    )
                }
            }
        }

        is AuthSessionState.SignedOut -> {
            LaunchedEffect(authManager) {
                try {
                    withContext(Dispatchers.IO) {
                        authManager.ensurePersistenceIsolatedForUid(null)
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    WesalActivityLifecycleLogger.logCompositionError("signed_out_isolation", t)
                }
            }
            if (state.isGuestMode) {
                GuestAppShell(
                    themePreferencesRepository = themePreferencesRepository,
                    onExitGuest = {
                        scope.launch {
                            runCatching { authManager.exitGuestMode() }
                                .onFailure { WesalActivityLifecycleLogger.logCompositionError("exit_guest", it) }
                        }
                    },
                    onGoogleSignInSuccess = {
                        scope.launch {
                            runCatching { authManager.exitGuestMode() }
                                .onFailure { WesalActivityLifecycleLogger.logCompositionError("google_signin_exit_guest", it) }
                        }
                    },
                )
            } else {
                AuthScreen(
                    allowAutoSignIn = !state.autoSignInSuppressed,
                    cachedSessionHint = state.cachedSessionHint,
                    authManager = authManager,
                    externalErrorMessage = state.errorMessage,
                    onAuthSuccess = {
                        scope.launch {
                            runCatching { authManager.exitGuestMode() }
                                .onFailure { WesalActivityLifecycleLogger.logCompositionError("auth_success_exit_guest", it) }
                        }
                    },
                    onGuestSignIn = {
                        scope.launch {
                            runCatching { authManager.enterGuestMode() }
                                .onFailure { WesalActivityLifecycleLogger.logCompositionError("enter_guest", it) }
                        }
                    },
                )
            }
        }

        is AuthSessionState.Authenticated -> {
            val uid = state.account.uid
            key(uid) {
                val databaseId = remember(context) {
                    runCatching { context.applicationContext.getString(R.string.firestore_database_id) }
                        .getOrDefault("")
                }
                var repoRetryNonce by remember(uid) { mutableIntStateOf(0) }
                val firestoreAndRepoState by produceState<StartupInitResult<Pair<FirebaseFirestore, AuthRepository>>>(
                    initialValue = StartupInitResult.Loading,
                    uid,
                    databaseId,
                    repoRetryNonce,
                ) {
                    value = StartupInitResult.Loading
                    value = try {
                        val pair = withContext(Dispatchers.IO) {
                            authManager.ensurePersistenceIsolatedForUid(uid)
                            val fs = FirestoreProvider.getReadyInstance(databaseId)
                            fs to com.example.data.WesalAppContainer.getOrCreate(fs, Firebase.auth).authRepository
                        }
                        StartupInitResult.Ready(pair)
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (t: Throwable) {
                        WesalActivityLifecycleLogger.logCompositionError("firestore_repo_init", t)
                        StartupInitResult.Error(t.localizedMessage ?: "تعذر الاتصال بقاعدة البيانات")
                    }
                }
                val readyPair = (firestoreAndRepoState as? StartupInitResult.Ready)?.value
                val repoError = (firestoreAndRepoState as? StartupInitResult.Error)?.message
                val firestoreDb = readyPair?.first
                val authRepo = readyPair?.second
                val effectiveProfile = state.effectiveProfile

                val isPreparingAccount = (firestoreDb == null || authRepo == null) ||
                    (effectiveProfile == null && state.isSyncingProfile)
                var startupTimedOut by remember(uid, repoRetryNonce, state.isSyncingProfile) {
                    mutableStateOf(false)
                }
                LaunchedEffect(uid, repoRetryNonce, isPreparingAccount) {
                    if (isPreparingAccount) {
                        startupTimedOut = false
                        kotlinx.coroutines.delay(15_000L)
                        startupTimedOut = true
                    } else {
                        startupTimedOut = false
                    }
                }

                when {
                    repoError != null -> {
                        AuroraGlassBackground {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(24.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(14.dp),
                                ) {
                                    EmptyStatePanel(
                                        icon = Icons.Rounded.CloudOff,
                                        title = "تعذر تجهيز قاعدة بيانات الحساب",
                                        subtitle = repoError,
                                        isError = true,
                                    )
                                    WesalPrimaryButton(
                                        text = "إعادة المحاولة",
                                        onClick = { repoRetryNonce++ },
                                    )
                                    WesalSecondaryButton(
                                        text = stringResource(id = R.string.sign_out),
                                        onClick = {
                                            scope.launch {
                                                runCatching {
                                                    authManager.signOut(context) {
                                                        CloudBackupScheduler.cancelAll(context.applicationContext)
                                                        MessageOutboxScheduler.cancelAll(context.applicationContext)
                                                        ScheduledMessageScheduler.cancelAll(context.applicationContext)
                                                    }
                                                }.onFailure {
                                                    WesalActivityLifecycleLogger.logCompositionError("sign_out_repo_error", it)
                                                }
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }

                    isPreparingAccount && !startupTimedOut -> {
                        val tokens = WesalThemeTokens.colors
                        AuroraGlassBackground {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(WesalDimens.GroupGap),
                                ) {
                                    WesalLottieLoadingIndicator(size = 80.dp)
                                    Text(
                                        text = "جارٍ تجهيز حسابك على وصال…",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = tokens.inkSecondary,
                                    )
                                }
                            }
                        }
                    }

                    effectiveProfile == null -> {
                        val fallbackMessage = state.syncError
                            ?: if (startupTimedOut) {
                                "استغرق تجهيز الحساب وقتاً أطول من المعتاد. تحقق من الاتصال بالإنترنت ثم أعد المحاولة."
                            } else {
                                "تعذر تحميل بيانات الحساب حالياً، يرجى إعادة المحاولة."
                            }
                        AuroraGlassBackground {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(24.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(14.dp),
                                ) {
                                    EmptyStatePanel(
                                        icon = Icons.Rounded.CloudOff,
                                        title = "تعذر تحميل ملفك الشخصي",
                                        subtitle = fallbackMessage,
                                        isError = true,
                                    )
                                    WesalPrimaryButton(
                                        text = "إعادة المحاولة",
                                        onClick = {
                                            startupTimedOut = false
                                            if (firestoreDb == null || authRepo == null) {
                                                repoRetryNonce++
                                            } else {
                                                scope.launch {
                                                    runCatching { authManager.retryProfileLink() }
                                                        .onFailure { WesalActivityLifecycleLogger.logCompositionError("retry_profile_link", it) }
                                                }
                                            }
                                        },
                                    )
                                    WesalSecondaryButton(
                                        text = stringResource(id = R.string.sign_out),
                                        onClick = {
                                            scope.launch {
                                                runCatching {
                                                    authManager.signOut(context) {
                                                        CloudBackupScheduler.cancelAll(context.applicationContext)
                                                        MessageOutboxScheduler.cancelAll(context.applicationContext)
                                                        ScheduledMessageScheduler.cancelAll(context.applicationContext)
                                                    }
                                                }.onFailure {
                                                    WesalActivityLifecycleLogger.logCompositionError("sign_out_profile_error", it)
                                                }
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }

                    state.needsUsernameSetup -> {
                        val candidate = effectiveProfile.username
                            ?.takeIf { UsernamePolicy.validate(it) is UsernameValidationResult.Valid }
                            .orEmpty()
                        UsernameSetupScreen(
                            initialDisplayName = effectiveProfile.displayName.ifBlank {
                                state.account.displayName ?: "مستخدم وصال"
                            },
                            initialAbout = effectiveProfile.about.ifBlank { "متاح على وصال" },
                            initialUsername = candidate,
                            onCheckAvailability = { raw -> authManager.checkUsernameAvailability(raw) },
                            onReserveProfile = { username, name, about ->
                                authManager.claimUsername(
                                    rawUsername = username,
                                    displayName = name,
                                    about = about,
                                )
                            },
                            onSignOut = {
                                scope.launch {
                                    authManager.signOut(context) {
                                        CloudBackupScheduler.cancelAll(context.applicationContext)
                                        MessageOutboxScheduler.cancelAll(context.applicationContext)
                                        ScheduledMessageScheduler.cancelAll(context.applicationContext)
                                    }
                                }
                            },
                        )
                    }

                    else -> {
                        MainAppNavHost(
                            currentUserId = uid,
                            themePreferencesRepository = themePreferencesRepository,
                            preloadedDb = firestoreDb,
                            preloadedAuthRepo = authRepo,
                            launchChatId = launchChatId,
                            launchMessageId = launchMessageId,
                            launchCallId = launchCallId,
                            launchAutoAccept = launchAutoAccept,
                            launchQrUsername = launchQrUsername,
                            launchRequestNonce = launchRequestNonce,
                            isInPipMode = isInPipMode,
                            onSetVideoCallPipEligible = onSetVideoCallPipEligible,
                            onRequestEnterPip = onRequestEnterPip,
                            onConsumeLaunchTarget = onConsumeLaunchTarget,
                        )
                    }
                }
            }
        }
    }
    }
}
