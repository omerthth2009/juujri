package com.example.ui.auth

import android.content.Context
import android.util.Log
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.example.BuildConfig
import com.example.R
import com.example.ui.components.AppCheckDebugDialog
import com.example.ui.components.AppCheckDebugEntryButton
import com.example.lifecycle.ErrorDomain
import com.example.lifecycle.WesalCrashlytics
import com.example.data.auth.AuthenticationManager
import com.example.data.auth.GoogleCredentialErrorClassifier
import com.example.data.auth.GoogleSignInOutcome
import com.example.data.auth.SignInMode
import com.example.data.auth.findActivity
import com.example.data.model.CachedAuthSession
import com.example.ui.components.AuroraGlassBackground
import com.example.ui.components.WesalBrandLogoBadge
import com.example.ui.components.WesalListDivider
import com.example.ui.components.WesalLottieLoadingIndicator
import com.example.ui.components.WesalLottieSuccessBadge
import com.example.ui.components.WesalPanel
import com.example.ui.components.WesalSecondaryButton
import com.example.ui.components.WesalStatusBanner
import com.example.ui.components.WesalBannerTone
import com.example.ui.components.wesalInteractiveTilt
import com.example.ui.theme.WesalDimens
import com.example.ui.theme.WesalMotion
import com.example.ui.theme.WesalThemeTokens
import com.example.ui.theme.computeWesalAdaptiveSpec
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

private const val AUTH_TAG = "Auth"

private fun getDefaultWebClientId(context: Context): String? {
    return try {
        context.getString(R.string.default_web_client_id).trim().takeIf { it.isNotBlank() }
    } catch (_: Exception) {
        null
    }
}

fun attemptAutoSignIn(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onUnauthenticated: () -> Unit,
    scope: CoroutineScope,
) {
    if (Firebase.auth.currentUser != null) {
        onAuthSuccess()
        return
    }
    val clientId = getDefaultWebClientId(context)
    if (clientId.isNullOrBlank()) {
        onUnauthenticated()
        return
    }
    val googleIdOption = GetGoogleIdOption.Builder()
        .setFilterByAuthorizedAccounts(true)
        .setServerClientId(clientId)
        .setAutoSelectEnabled(true)
        .build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(googleIdOption)
        .build()

    scope.launch {
        try {
            val targetContext = context.findActivity() ?: context
            val cred = credentialManager.getCredential(targetContext, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                onAuthSuccess()
            } else {
                onUnauthenticated()
            }
        } catch (_: Exception) {
            onUnauthenticated()
        }
    }
}

fun onGoogleSignInClicked(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    scope: CoroutineScope,
    onAuthCancelled: () -> Unit = {},
) {
    val clientId = getDefaultWebClientId(context)
    if (clientId.isNullOrBlank()) {
        onAuthError("تعذر العثور على إعدادات تسجيل الدخول بحساب Google. يمكنك المتابعة كضيف.")
        return
    }
    val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(signInOption)
        .build()

    scope.launch {
        try {
            val activityContext = context.findActivity() ?: context
            val cred = credentialManager.getCredential(activityContext, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                try {
                    Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                    onAuthSuccess()
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(AUTH_TAG, "Firebase Google credential exchange failed", e)
                    WesalCrashlytics.reportError(
                        domain = ErrorDomain.AUTH,
                        stage = "auth_screen_firebase_exchange",
                        throwable = e,
                    )
                    onAuthError(GoogleCredentialErrorClassifier.formatFirebaseAuthExchangeFailure(e))
                }
            } else {
                onAuthError("نوع بيانات الاعتماد غير مدعوم")
            }
        } catch (e: GetCredentialCancellationException) {
            if (GoogleCredentialErrorClassifier.isConfigurationOrPlayServicesFailure(e)) {
                Log.e(AUTH_TAG, "Credential Manager surfaced config/Play Services failure as cancellation: ${e.message}", e)
                WesalCrashlytics.reportError(
                    domain = ErrorDomain.AUTH,
                    stage = "auth_screen_hidden_failure",
                    throwable = e,
                )
                onAuthError(GoogleCredentialErrorClassifier.formatCredentialFailureMessage(e, SignInMode.INTERACTIVE))
            } else {
                Log.w(AUTH_TAG, "Google Sign-In cancelled or dismissed: ${e.message}", e)
                onAuthCancelled()
            }
        } catch (e: NoCredentialException) {
            if (GoogleCredentialErrorClassifier.isConfigurationOrPlayServicesFailure(e)) {
                Log.e(AUTH_TAG, "NoCredentialException masked config/Play Services failure: ${e.message}", e)
                WesalCrashlytics.reportError(
                    domain = ErrorDomain.AUTH,
                    stage = "auth_screen_no_credential_config",
                    throwable = e,
                )
                onAuthError(GoogleCredentialErrorClassifier.formatCredentialFailureMessage(e, SignInMode.INTERACTIVE))
            } else {
                onAuthError("لم يتم العثور على حساب Google جاهز على هذا الجهاز")
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: GetCredentialException) {
            Log.e(AUTH_TAG, "Google Sign-In failed (${e.type})", e)
            WesalCrashlytics.reportError(
                domain = ErrorDomain.AUTH,
                stage = "auth_screen_credential_exception",
                throwable = e,
                extras = mapOf("credential_error_type" to e.type),
            )
            onAuthError(GoogleCredentialErrorClassifier.formatCredentialFailureMessage(e, SignInMode.INTERACTIVE))
        } catch (e: Exception) {
            Log.e(AUTH_TAG, "Google Sign-In failed", e)
            WesalCrashlytics.reportError(
                domain = ErrorDomain.AUTH,
                stage = "auth_screen_google_signin",
                throwable = e,
            )
            onAuthError(GoogleCredentialErrorClassifier.formatCredentialFailureMessage(e, SignInMode.INTERACTIVE))
        }
    }
}

@Composable
fun AuthScreen(
    onAuthSuccess: () -> Unit,
    onGuestSignIn: () -> Unit = {},
    allowAutoSignIn: Boolean = true,
    cachedSessionHint: CachedAuthSession? = null,
    authManager: AuthenticationManager? = null,
    externalErrorMessage: String? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManagerLazy = remember(context) { lazy { CredentialManager.create(context) } }
    var isLoading by remember { mutableStateOf(false) }
    var isAutoChecking by remember { mutableStateOf(allowAutoSignIn) }
    var showSignInSuccess by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var showAppCheckDebugDialog by remember { mutableStateOf(false) }

    LaunchedEffect(allowAutoSignIn, cachedSessionHint?.uid, authManager) {
        if (!allowAutoSignIn) {
            isAutoChecking = false
            return@LaunchedEffect
        }
        isAutoChecking = true
        if (cachedSessionHint == null) {
            kotlinx.coroutines.delay(250L)
        }
        if (authManager != null) {
            val outcome = authManager.attemptSilentSignIn(context)
            isAutoChecking = false
            if (outcome is GoogleSignInOutcome.Success) {
                onAuthSuccess()
            }
        } else {
            attemptAutoSignIn(
                context = context,
                credentialManager = credentialManagerLazy.value,
                onAuthSuccess = {
                    isAutoChecking = false
                    onAuthSuccess()
                },
                onUnauthenticated = {
                    isAutoChecking = false
                },
                scope = scope,
            )
        }
    }

    val tokens = WesalThemeTokens.colors

    AuroraGlassBackground {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding(),
            contentAlignment = Alignment.Center,
        ) {
            val adaptiveSpec = remember(maxWidth, maxHeight) {
                computeWesalAdaptiveSpec(maxWidth, maxHeight)
            }
            val heroCrestSize = when {
                adaptiveSpec.isCompactHeight -> 78.dp
                adaptiveSpec.isNarrowPhone -> 88.dp
                else -> 104.dp
            }
            val outerHorizPadding = if (adaptiveSpec.isNarrowPhone) 14.dp else 20.dp
            val panelInnerPadding = if (adaptiveSpec.isNarrowPhone) 16.dp else 22.dp
            val verticalGap = if (adaptiveSpec.isCompactHeight || adaptiveSpec.isNarrowPhone) 14.dp else 20.dp

            Column(
                modifier = Modifier
                    .widthIn(max = 480.dp)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = outerHorizPadding, vertical = if (adaptiveSpec.isCompactHeight) 12.dp else 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(verticalGap, Alignment.CenterVertically),
            ) {
                // Editorial Brand Hero
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(if (adaptiveSpec.isCompactHeight) 8.dp else 12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(heroCrestSize)
                            .wesalInteractiveTilt(maxTiltDegrees = 6f, pressScale = 0.96f)
                            .shadow(
                                elevation = WesalDimens.ElevationHigh,
                                shape = CircleShape,
                                clip = false,
                                ambientColor = tokens.shadowAmbient,
                                spotColor = tokens.shadowAmbient,
                            )
                            .clip(CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        WesalBrandLogoBadge(
                            contentDescription = stringResource(id = R.string.app_name),
                            modifier = Modifier.size(heroCrestSize),
                        )
                    }

                    Text(
                        text = stringResource(id = R.string.app_name),
                        style = MaterialTheme.typography.displaySmall,
                        color = tokens.inkPrimary,
                        fontWeight = FontWeight.ExtraBold,
                    )

                    Text(
                        text = stringResource(id = R.string.app_tagline),
                        style = MaterialTheme.typography.bodyLarge,
                        color = tokens.inkSecondary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )

                    @OptIn(ExperimentalLayoutApi::class)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(top = 2.dp),
                    ) {
                        Text(
                            text = "مراسلة فورية",
                            style = MaterialTheme.typography.labelMedium,
                            color = tokens.inkSecondary,
                        )
                        Text(
                            text = "•",
                            style = MaterialTheme.typography.labelMedium,
                            color = tokens.inkMuted,
                        )
                        Text(
                            text = "رسائل صوتية نقية",
                            style = MaterialTheme.typography.labelMedium,
                            color = tokens.inkSecondary,
                        )
                        Text(
                            text = "•",
                            style = MaterialTheme.typography.labelMedium,
                            color = tokens.inkMuted,
                        )
                        Text(
                            text = "معرّف @username",
                            style = MaterialTheme.typography.labelMedium,
                            color = tokens.accentInk,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }

                // Elevated Sign-In Surface
                WesalPanel(
                    shape = RoundedCornerShape(WesalDimens.RadiusXl),
                    containerColor = tokens.surfaceGrouped,
                    elevation = WesalDimens.ElevationMedium,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(panelInnerPadding),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                text = "ابدأ التواصل على وصال",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = tokens.inkPrimary,
                            )
                            Text(
                                text = "سجّل الدخول بحساب Google لمزامنة محادثاتك وجهات اتصالك",
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.inkSecondary,
                            )
                        }

                        if (cachedSessionHint != null) {
                            Surface(
                                color = tokens.surfaceInput,
                                shape = RoundedCornerShape(WesalDimens.RadiusMd),
                                border = BorderStroke(WesalDimens.HairlineWidth, tokens.accentInk.copy(alpha = 0.28f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("cached_session_hint"),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.PersonOutline,
                                        contentDescription = null,
                                        tint = tokens.accentInk,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "الحساب المحفوظ: ${cachedSessionHint.displayName.ifBlank { "مستخدم وصال" }}",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = tokens.inkPrimary,
                                        )
                                        val sub = buildString {
                                            if (cachedSessionHint.username.isNotBlank()) append("@${cachedSessionHint.username}")
                                            if (cachedSessionHint.email.isNotBlank()) {
                                                if (isNotEmpty()) append(" • ")
                                                append(cachedSessionHint.email)
                                            }
                                        }
                                        if (sub.isNotBlank()) {
                                            Text(
                                                text = sub,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = tokens.inkSecondary,
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        AnimatedVisibility(
                            visible = isAutoChecking && !isLoading && !showSignInSuccess,
                            enter = WesalMotion.bannerEnter,
                            exit = WesalMotion.bannerExit,
                        ) {
                            Surface(
                                color = tokens.accentSoft,
                                shape = RoundedCornerShape(WesalDimens.RadiusMd),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("auto_sign_in_banner"),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    CircularProgressIndicator(
                                        color = tokens.accentSolid,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = "جارٍ التحقق من جلسة Google المحفوظة…",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = tokens.onAccentSoft,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }

                        AnimatedVisibility(
                            visible = showSignInSuccess,
                            enter = WesalMotion.bannerEnter,
                            exit = WesalMotion.bannerExit,
                        ) {
                            Surface(
                                color = tokens.statusSuccess.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(WesalDimens.RadiusMd),
                                border = BorderStroke(WesalDimens.HairlineWidth, tokens.statusSuccess.copy(alpha = 0.36f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("auth_success_banner"),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    WesalLottieSuccessBadge(
                                        size = 34.dp,
                                        accentColor = tokens.statusSuccess,
                                    )
                                    Text(
                                        text = "تم تسجيل الدخول بنجاح • مرحباً بك في وصال",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = tokens.statusSuccess,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        }

                        val hasFirebaseAuthConfig = remember(context) { getDefaultWebClientId(context) != null }
                        val displayedError = errorMessage ?: externalErrorMessage

                        WesalStatusBanner(
                            visible = displayedError != null,
                            message = displayedError.orEmpty(),
                            tone = WesalBannerTone.ERROR,
                            icon = Icons.Rounded.ErrorOutline,
                            modifier = Modifier.testTag("auth_error_banner"),
                        )

                        WesalStatusBanner(
                            visible = displayedError == null && !hasFirebaseAuthConfig,
                            message = "إعدادات Firebase غير مضافة حالياً (google-services.json مفقود). يمكنك استخدام وضع الضيف المحلي بالكامل.",
                            tone = WesalBannerTone.INFO,
                        )

                        Button(
                            onClick = {
                                errorMessage = null
                                authManager?.clearError()
                                isLoading = true
                                if (authManager != null) {
                                    scope.launch {
                                        when (val outcome = authManager.signInWithGoogle(context)) {
                                            is GoogleSignInOutcome.Success -> {
                                                isLoading = false
                                                showSignInSuccess = true
                                                delay(680L)
                                                onAuthSuccess()
                                            }
                                            GoogleSignInOutcome.Cancelled -> {
                                                isLoading = false
                                            }
                                            GoogleSignInOutcome.NoCredentialAvailable -> {
                                                isLoading = false
                                                errorMessage = "لم يتم العثور على حساب Google جاهز على هذا الجهاز"
                                            }
                                            is GoogleSignInOutcome.Failure -> {
                                                isLoading = false
                                                errorMessage = outcome.message
                                            }
                                        }
                                    }
                                } else {
                                    onGoogleSignInClicked(
                                        context = context,
                                        credentialManager = credentialManagerLazy.value,
                                        onAuthSuccess = {
                                            isLoading = false
                                            showSignInSuccess = true
                                            scope.launch {
                                                delay(680L)
                                                onAuthSuccess()
                                            }
                                        },
                                        onAuthError = { msg ->
                                            isLoading = false
                                            errorMessage = msg
                                        },
                                        scope = scope,
                                        onAuthCancelled = {
                                            isLoading = false
                                        },
                                    )
                                }
                            },
                            enabled = !isLoading && !showSignInSuccess,
                            shape = RoundedCornerShape(WesalDimens.RadiusMd),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = tokens.accentSolid,
                                contentColor = tokens.onAccentSolid,
                                disabledContainerColor = tokens.surfaceOverlay,
                                disabledContentColor = tokens.inkDisabled,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = WesalDimens.ButtonHeightLg)
                                .testTag("google_sign_in_button"),
                        ) {
                            if (isLoading) {
                                WesalLottieLoadingIndicator(
                                    size = 26.dp,
                                    primaryColor = tokens.onAccentSolid,
                                    secondaryColor = tokens.onAccentSolid.copy(alpha = 0.72f),
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = stringResource(id = R.string.signing_in),
                                    style = MaterialTheme.typography.labelLarge,
                                )
                            } else if (showSignInSuccess) {
                                WesalLottieSuccessBadge(
                                    size = 26.dp,
                                    accentColor = tokens.statusSuccess,
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = "تم التحقق",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                )
                            } else {
                                Surface(
                                    shape = CircleShape,
                                    color = tokens.onAccentSolid.copy(alpha = 0.18f),
                                    modifier = Modifier.size(28.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Rounded.Lock,
                                            contentDescription = null,
                                            modifier = Modifier.size(15.dp),
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = stringResource(id = R.string.sign_in_with_google),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            WesalListDivider(
                                modifier = Modifier.weight(1f),
                                startIndent = 0.dp,
                                endIndent = 0.dp,
                            )
                            Text(
                                text = "أو",
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.inkMuted,
                            )
                            WesalListDivider(
                                modifier = Modifier.weight(1f),
                                startIndent = 0.dp,
                                endIndent = 0.dp,
                            )
                        }

                        WesalSecondaryButton(
                            text = stringResource(id = R.string.continue_as_guest),
                            icon = Icons.Rounded.PersonOutline,
                            enabled = !isLoading,
                            onClick = {
                                errorMessage = null
                                authManager?.clearError()
                                onGuestSignIn()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("guest_sign_in_button"),
                        )

                        Text(
                            text = "وضع الضيف محلي للتجربة فقط دون مزامنة سحابية أو بحث عبر @username.",
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.inkMuted,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp)
                                .testTag("guest_limitations_hint"),
                        )

                        if (BuildConfig.DEBUG) {
                            AppCheckDebugEntryButton(
                                onClick = { showAppCheckDebugDialog = true },
                                modifier = Modifier.align(Alignment.CenterHorizontally),
                            )
                        }
                    }
                }
            }
        }
    }

    if (BuildConfig.DEBUG && showAppCheckDebugDialog) {
        AppCheckDebugDialog(
            onDismiss = { showAppCheckDebugDialog = false },
        )
    }
}
