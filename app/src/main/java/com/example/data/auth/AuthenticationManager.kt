package com.example.data.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialInterruptedException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.GetCredentialUnsupportedException
import androidx.credentials.exceptions.NoCredentialException
import com.example.BuildConfig
import com.example.R
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuthException
import com.example.data.firestore.FirestoreProvider
import com.example.data.firestore.extractProfileSyncFirestoreMessage
import com.example.data.model.CachedAuthSession
import com.example.data.model.PrivateUser
import com.example.data.model.UsernameAvailability
import com.example.data.preferences.ThemePreferencesRepository
import com.example.data.repository.AuthRepository
import com.example.lifecycle.ErrorDomain
import com.example.lifecycle.WesalCrashlytics
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicLong

private const val AUTH_LOG_TAG = "AuthenticationManager"
internal const val DEFAULT_PROFILE_LINK_TIMEOUT_MS = 18_000L
internal const val DEFAULT_POST_LINK_TASK_TIMEOUT_MS = 8_000L

enum class SignInMode {
    SILENT,
    INTERACTIVE,
}

data class AuthenticatedAccount(
    val uid: String,
    val displayName: String? = null,
    val email: String? = null,
    val photoUrl: String? = null,
    val providerId: String = "google.com",
)

sealed interface GoogleCredentialResult {
    data class Token(val idToken: String) : GoogleCredentialResult
    data object Cancelled : GoogleCredentialResult
    data object NoCredential : GoogleCredentialResult
    data class Failure(val message: String, val cause: Throwable? = null) : GoogleCredentialResult
}

sealed interface GoogleSignInOutcome {
    data class Success(val account: AuthenticatedAccount) : GoogleSignInOutcome
    data object Cancelled : GoogleSignInOutcome
    data object NoCredentialAvailable : GoogleSignInOutcome
    data class Failure(val message: String, val cause: Throwable? = null) : GoogleSignInOutcome
}

sealed interface AuthSessionState {
    data object Initializing : AuthSessionState

    data class SignedOut(
        val cachedSessionHint: CachedAuthSession? = null,
        val isGuestMode: Boolean = false,
        val autoSignInSuppressed: Boolean = false,
        val isAutoChecking: Boolean = false,
        val isSigningIn: Boolean = false,
        val errorMessage: String? = null,
    ) : AuthSessionState

    data class Authenticated(
        val account: AuthenticatedAccount,
        val profile: PrivateUser? = null,
        val cachedFallback: CachedAuthSession? = null,
        val isSyncingProfile: Boolean = false,
        val syncError: String? = null,
        val isProfileLinked: Boolean = false,
        val needsUsernameSetup: Boolean = false,
    ) : AuthSessionState {
        val effectiveProfile: PrivateUser?
            get() = profile ?: cachedFallback?.toPrivateUserFallback()
    }
}

interface AuthBackendGateway {
    val currentAccount: AuthenticatedAccount?
    fun observeAuthAccount(): Flow<AuthenticatedAccount?>
    suspend fun signInWithGoogleIdToken(idToken: String): Result<AuthenticatedAccount>
    suspend fun signOutFirebase()
}

interface GoogleCredentialSource {
    suspend fun requestGoogleIdToken(
        activityContext: Context?,
        mode: SignInMode,
        webClientId: String,
    ): GoogleCredentialResult

    suspend fun clearCredentialState(context: Context?)
}

interface FirestoreProfileGateway {
    fun observePrivateProfile(uid: String): Flow<PrivateUser?>
    suspend fun linkGoogleAccountToProfile(account: AuthenticatedAccount): Result<Unit>
    suspend fun checkUsernameAvailability(rawUsername: String): UsernameAvailability
    suspend fun reserveOrUpdateUsername(
        rawUsername: String,
        displayName: String? = null,
        about: String? = null,
    ): Result<String>

    suspend fun registerDeviceSession(sessionId: String): Result<Unit>
    suspend fun syncFcmToken(expectedUid: String? = null)
    suspend fun syncFcmToken(
        expectedUid: String?,
        sessionId: String?,
        languageTag: String?,
    ) = syncFcmToken(expectedUid = expectedUid)
    suspend fun prepareForSignOut(uid: String)
}

data class LocalAccountCleanupRequest(
    val departingUid: String? = null,
    val preserveAutoSignInSuppressed: Boolean = false,
)

interface SessionPreferencesStore {
    val cachedSessionFlow: Flow<CachedAuthSession?>
    val guestModeActiveFlow: Flow<Boolean>
    val autoSignInSuppressedFlow: Flow<Boolean>

    suspend fun saveCachedAuthSession(
        user: PrivateUser,
        signedInAtMillis: Long? = null,
        providerId: String = "google.com",
    )

    suspend fun clearCachedAuthSession()
    suspend fun setGuestModeActive(active: Boolean)
    suspend fun setAutoSignInSuppressed(suppressed: Boolean)
    suspend fun getOrCreateDeviceSessionId(): String
    suspend fun getOrCreateDeviceSessionId(uid: String): String = getOrCreateDeviceSessionId()
    suspend fun getLastActiveFirestoreUid(): String? = null
    suspend fun setLastActiveFirestoreUid(uid: String?) {}
}

private data class ProfileLinkStatus(
    val uid: String? = null,
    val isSyncing: Boolean = false,
    val isLinked: Boolean = false,
    val syncError: String? = null,
)

private data class UiOperationFlags(
    val isAutoChecking: Boolean = false,
    val isSigningIn: Boolean = false,
    val errorMessage: String? = null,
)

private fun FirebaseUser.toAuthenticatedAccount(): AuthenticatedAccount = AuthenticatedAccount(
    uid = uid,
    displayName = displayName,
    email = email,
    photoUrl = photoUrl?.toString(),
    providerId = providerData
        .firstOrNull { it.providerId == GoogleAuthProvider.PROVIDER_ID }
        ?.providerId
        ?: GoogleAuthProvider.PROVIDER_ID,
)

class FirebaseAuthBackendGateway(
    private val auth: FirebaseAuth = Firebase.auth,
) : AuthBackendGateway {
    override val currentAccount: AuthenticatedAccount?
        get() = auth.currentUser?.toAuthenticatedAccount()

    override fun observeAuthAccount(): Flow<AuthenticatedAccount?> = callbackFlow {
        trySend(auth.currentUser?.toAuthenticatedAccount())
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            trySend(firebaseAuth.currentUser?.toAuthenticatedAccount())
        }
        auth.addAuthStateListener(listener)
        awaitClose { auth.removeAuthStateListener(listener) }
    }.distinctUntilChanged()

    override suspend fun signInWithGoogleIdToken(idToken: String): Result<AuthenticatedAccount> {
        return try {
            val authResult = auth
                .signInWithCredential(GoogleAuthProvider.getCredential(idToken, null))
                .await()
            val firebaseUser = authResult.user ?: auth.currentUser
                ?: return Result.failure(IllegalStateException("تعذر التحقق من حساب Google بعد تسجيل الدخول."))
            Result.success(firebaseUser.toAuthenticatedAccount())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(AUTH_LOG_TAG, "Firebase credential exchange failed: ${e.message}", e)
            WesalCrashlytics.reportError(
                domain = ErrorDomain.AUTH,
                stage = "firebase_google_exchange",
                throwable = e,
            )
            Result.failure(e)
        }
    }

    override suspend fun signOutFirebase() {
        auth.signOut()
    }
}

internal tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext?.findActivity()
    else -> null
}

internal object GoogleCredentialErrorClassifier {
    private val configOrServerFailureMarkers = listOf(
        "28444",
        "developer console",
        "developer_error",
        "not whitelisted",
        "caller is not",
        "calling package",
        "signature",
        "fingerprint",
        "sha-1",
        "sha1",
        "oauth",
        "10:",
        "16:",
        "cannot find a matching credential",
        "no matching credential",
        "play services",
        "gms",
        "reauth",
        "internal error",
        "failed to connect",
        "network",
        "timeout",
        "attestation",
        "app check",
        "12500",
        "12501",
    )

    private fun extractErrorDetails(error: Throwable): String {
        val parts = linkedSetOf<String>()
        var current: Throwable? = error
        var depth = 0
        while (current != null && depth < 6) {
            if (current is GetCredentialException) {
                current.errorMessage?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { parts += it }
            }
            current.message?.trim()?.takeIf { it.isNotEmpty() }?.let { parts += it }
            current = current.cause
            depth++
        }
        return parts.joinToString(separator = " | ")
    }

    fun isConfigurationOrPlayServicesFailure(error: Throwable): Boolean {
        val combined = extractErrorDetails(error).lowercase()
        if (combined.isBlank()) return false
        return configOrServerFailureMarkers.any { marker -> combined.contains(marker) }
    }

    fun formatCredentialFailureMessage(error: Throwable, mode: SignInMode): String {
        val details = extractErrorDetails(error)
        val lower = details.lowercase()
        val shortDetail = details.take(140)
        return when {
            error is GetCredentialProviderConfigurationException ||
                lower.contains("28444") ||
                lower.contains("developer console") ||
                lower.contains("developer_error") ||
                lower.contains("not whitelisted") ||
                lower.contains("signature") ||
                lower.contains("fingerprint") ||
                lower.contains("sha") ||
                lower.contains("10:") ||
                lower.contains("12500") ||
                lower.contains("oauth") -> {
                val base = "تعذر إتمام المصادقة من خادم Google (عدم تطابق بصمة توقيع التطبيق SHA-1 أو إعدادات OAuth في Firebase Console)."
                if (BuildConfig.DEBUG && shortDetail.isNotBlank()) "$base [$shortDetail]" else base
            }
            lower.contains("16:") ||
                lower.contains("reauth") ||
                lower.contains("cannot find a matching credential") -> {
                val base = "تعذر التحقق من حساب Google المختار عبر خدمات Google Play. تحقّق من صلاحية الحساب على الجهاز وإعدادات SHA-1 في السيرفر."
                if (BuildConfig.DEBUG && shortDetail.isNotBlank()) "$base [$shortDetail]" else base
            }
            lower.contains("network") ||
                lower.contains("timeout") ||
                lower.contains("failed to connect") -> {
                "تعذر الاتصال بخدمات Google لإتمام تسجيل الدخول. تحقّق من اتصال الإنترنت وأعد المحاولة."
            }
            error is GetCredentialInterruptedException -> {
                "انقطعت عملية التحقق من Google مؤقتاً. أعد المحاولة الآن."
            }
            error is GetCredentialUnsupportedException ||
                lower.contains("play services") ||
                lower.contains("gms") -> {
                "خدمات Google Play غير متوفرة أو تحتاج إلى تحديث على هذا الجهاز لإتمام تسجيل الدخول بحساب Google."
            }
            else -> {
                val modeHint = if (mode == SignInMode.SILENT) "التلقائي " else ""
                val msg = error.localizedMessage?.takeIf { it.isNotBlank() } ?: shortDetail
                if (msg.isNotBlank()) {
                    "فشل تسجيل الدخول ${modeHint}بحساب Google: $msg"
                } else {
                    "فشل تسجيل الدخول ${modeHint}بحساب Google"
                }
            }
        }
    }

    fun formatFirebaseAuthExchangeFailure(error: Throwable): String {
        val lower = extractErrorDetails(error).lowercase()
        return when {
            error is FirebaseNetworkException || lower.contains("network") -> {
                "تعذر الاتصال بخادم Firebase لإتمام تسجيل الدخول. تحقّق من الإنترنت وأعد المحاولة."
            }
            lower.contains("app check") || lower.contains("attestation") -> {
                "رفض الخادم التحقق الأمني للتطبيق (App Check). تأكد من تسجيل رمز التطبيق أو إعدادات الحماية في Firebase Console."
            }
            error is FirebaseAuthException -> {
                val code = error.errorCode
                when (code) {
                    "ERROR_OPERATION_NOT_ALLOWED" ->
                        "تسجيل الدخول بحساب Google غير مفعّل في إعدادات Firebase Authentication."
                    "ERROR_INVALID_CREDENTIAL", "ERROR_INVALID_OAUTH_CLIENT_ID" ->
                        "بيانات اعتماد Google مرفوضة من خادم Firebase (تحقّق من Web Client ID وبصمة SHA-1)."
                    "ERROR_USER_DISABLED" ->
                        "تم تعطيل هذا الحساب في نظام المصادقة."
                    else -> {
                        val detail = error.localizedMessage?.takeIf { it.isNotBlank() } ?: code
                        "فشل التحقق من حساب Google لدى Firebase ($code): $detail"
                    }
                }
            }
            else -> {
                error.localizedMessage?.takeIf { it.isNotBlank() }
                    ?: "فشل تسجيل الدخول بحساب Google"
            }
        }
    }
}

class CredentialManagerGoogleSource(
    private val credentialManagerProvider: (Context) -> CredentialManager = { ctx ->
        CredentialManager.create(ctx)
    },
) : GoogleCredentialSource {
    override suspend fun requestGoogleIdToken(
        activityContext: Context?,
        mode: SignInMode,
        webClientId: String,
    ): GoogleCredentialResult {
        if (activityContext == null) {
            return GoogleCredentialResult.Failure("سياق النشاط غير متاح لتسجيل الدخول.")
        }
        if (webClientId.isBlank()) {
            return GoogleCredentialResult.Failure(
                "تعذر العثور على إعدادات تسجيل الدخول بحساب Google. يمكنك المتابعة كضيف."
            )
        }
        val option = when (mode) {
            SignInMode.SILENT -> GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(true)
                .setServerClientId(webClientId)
                .setAutoSelectEnabled(true)
                .build()
            SignInMode.INTERACTIVE -> GetSignInWithGoogleOption.Builder(
                serverClientId = webClientId
            ).build()
        }
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(option)
            .build()

        return try {
            val resolvedActivity = activityContext.findActivity()
            if (resolvedActivity == null && mode == SignInMode.INTERACTIVE) {
                Log.w(AUTH_LOG_TAG, "No Activity found when unwrapping Context (${activityContext::class.java.name}); using provided context")
            }
            val targetContext = resolvedActivity ?: activityContext
            val credential = credentialManagerProvider(targetContext)
                .getCredential(targetContext, request)
                .credential
            if (credential is CustomCredential && credential.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val idToken = GoogleIdTokenCredential.createFrom(credential.data).idToken
                if (idToken.isBlank()) {
                    GoogleCredentialResult.Failure("رمز التحقق من Google فارغ.")
                } else {
                    GoogleCredentialResult.Token(idToken)
                }
            } else {
                GoogleCredentialResult.Failure("نوع بيانات الاعتماد غير مدعوم.")
            }
        } catch (e: GetCredentialCancellationException) {
            if (GoogleCredentialErrorClassifier.isConfigurationOrPlayServicesFailure(e)) {
                Log.e(AUTH_LOG_TAG, "Credential Manager surfaced config/Play Services failure as cancellation ($mode): ${e.message}", e)
                WesalCrashlytics.reportError(
                    domain = ErrorDomain.AUTH,
                    stage = "credential_manager_hidden_failure",
                    throwable = e,
                    extras = mapOf("sign_in_mode" to mode.name.lowercase()),
                )
                GoogleCredentialResult.Failure(
                    message = GoogleCredentialErrorClassifier.formatCredentialFailureMessage(e, mode),
                    cause = e,
                )
            } else {
                Log.w(AUTH_LOG_TAG, "Google Sign-In cancelled or dismissed: ${e.message}", e)
                GoogleCredentialResult.Cancelled
            }
        } catch (e: NoCredentialException) {
            if (GoogleCredentialErrorClassifier.isConfigurationOrPlayServicesFailure(e)) {
                Log.e(AUTH_LOG_TAG, "NoCredentialException masked config/Play Services failure ($mode): ${e.message}", e)
                WesalCrashlytics.reportError(
                    domain = ErrorDomain.AUTH,
                    stage = "credential_manager_no_credential_config",
                    throwable = e,
                    extras = mapOf("sign_in_mode" to mode.name.lowercase()),
                )
                GoogleCredentialResult.Failure(
                    message = GoogleCredentialErrorClassifier.formatCredentialFailureMessage(e, mode),
                    cause = e,
                )
            } else {
                Log.i(AUTH_LOG_TAG, "No authorized Google credentials available for $mode")
                GoogleCredentialResult.NoCredential
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: GetCredentialException) {
            Log.e(AUTH_LOG_TAG, "Credential Manager GetCredentialException ($mode): ${e.type} - ${e.errorMessage}", e)
            WesalCrashlytics.reportError(
                domain = ErrorDomain.AUTH,
                stage = "credential_manager_exception",
                throwable = e,
                extras = mapOf(
                    "sign_in_mode" to mode.name.lowercase(),
                    "credential_error_type" to e.type,
                ),
            )
            GoogleCredentialResult.Failure(
                message = GoogleCredentialErrorClassifier.formatCredentialFailureMessage(e, mode),
                cause = e,
            )
        } catch (e: Exception) {
            Log.e(AUTH_LOG_TAG, "Credential Manager Google Sign-In failed ($mode)", e)
            WesalCrashlytics.reportError(
                domain = ErrorDomain.AUTH,
                stage = "credential_manager_signin",
                throwable = e,
                extras = mapOf("sign_in_mode" to mode.name.lowercase()),
            )
            GoogleCredentialResult.Failure(
                message = GoogleCredentialErrorClassifier.formatCredentialFailureMessage(e, mode),
                cause = e,
            )
        }
    }

    override suspend fun clearCredentialState(context: Context?) {
        val ctx = context ?: return
        try {
            credentialManagerProvider(ctx).clearCredentialState(ClearCredentialStateRequest())
        } catch (e: Exception) {
            Log.w(AUTH_LOG_TAG, "Failed to clear credential state: ${e.message}")
        }
    }
}

class AuthRepositoryProfileGateway(
    private val dbProvider: () -> FirebaseFirestore,
    private val firebaseAuth: FirebaseAuth = Firebase.auth,
    private val readyDbProvider: suspend () -> FirebaseFirestore = { dbProvider() },
) : FirestoreProfileGateway {
    constructor(
        authRepository: AuthRepository,
        firebaseAuth: FirebaseAuth = Firebase.auth,
        dbProvider: () -> FirebaseFirestore,
    ) : this(dbProvider = dbProvider, firebaseAuth = firebaseAuth)

    private fun repo(): AuthRepository =
        com.example.data.WesalAppContainer.getOrCreate(dbProvider(), firebaseAuth).authRepository

    private suspend fun readyRepo(): AuthRepository =
        com.example.data.WesalAppContainer.getOrCreate(readyDbProvider(), firebaseAuth).authRepository

    override fun observePrivateProfile(uid: String): Flow<PrivateUser?> =
        repo().observePrivateProfile(uid)

    override suspend fun linkGoogleAccountToProfile(account: AuthenticatedAccount): Result<Unit> {
        val currentFirebaseUser = firebaseAuth.currentUser
        return if (currentFirebaseUser != null && currentFirebaseUser.uid == account.uid) {
            readyRepo().ensureUserProfileSynced(currentFirebaseUser)
        } else {
            Result.failure(IllegalStateException("تغيرت جلسة المصادقة أثناء ربط الملف الشخصي."))
        }
    }

    override suspend fun checkUsernameAvailability(rawUsername: String): UsernameAvailability =
        readyRepo().checkUsernameAvailability(rawUsername)

    override suspend fun reserveOrUpdateUsername(
        rawUsername: String,
        displayName: String?,
        about: String?,
    ): Result<String> = readyRepo().reserveOrUpdateUsername(
        rawUsername = rawUsername,
        displayName = displayName,
        about = about,
    )

    override suspend fun registerDeviceSession(sessionId: String): Result<Unit> =
        readyRepo().registerDeviceSession(sessionId)

    override suspend fun syncFcmToken(expectedUid: String?) {
        readyRepo().syncFcmToken(expectedUid = expectedUid)
    }

    override suspend fun syncFcmToken(
        expectedUid: String?,
        sessionId: String?,
        languageTag: String?,
    ) {
        readyRepo().syncFcmToken(
            expectedUid = expectedUid,
            sessionId = sessionId,
            languageTag = languageTag,
        )
    }

    override suspend fun prepareForSignOut(uid: String) {
        readyRepo().prepareRemoteSignOut(uid)
    }
}

private class UnconfiguredAuthBackendGateway : AuthBackendGateway {
    override val currentAccount: AuthenticatedAccount? = null
    override fun observeAuthAccount(): Flow<AuthenticatedAccount?> = flowOf(null)
    override suspend fun signInWithGoogleIdToken(idToken: String): Result<AuthenticatedAccount> =
        Result.failure(IllegalStateException("إعدادات Firebase غير متوفرة حالياً (google-services.json مفقود)."))

    override suspend fun signOutFirebase() = Unit
}

private class UnconfiguredFirestoreProfileGateway : FirestoreProfileGateway {
    override fun observePrivateProfile(uid: String): Flow<PrivateUser?> = flowOf(null)
    override suspend fun linkGoogleAccountToProfile(account: AuthenticatedAccount): Result<Unit> =
        Result.failure(IllegalStateException("إعدادات Firebase غير متوفرة حالياً."))

    override suspend fun checkUsernameAvailability(rawUsername: String): UsernameAvailability =
        UsernameAvailability.Error("إعدادات Firebase غير متوفرة حالياً.")

    override suspend fun reserveOrUpdateUsername(
        rawUsername: String,
        displayName: String?,
        about: String?,
    ): Result<String> = Result.failure(IllegalStateException("إعدادات Firebase غير متوفرة حالياً."))

    override suspend fun registerDeviceSession(sessionId: String): Result<Unit> = Result.success(Unit)
    override suspend fun syncFcmToken(expectedUid: String?) = Unit
    override suspend fun prepareForSignOut(uid: String) = Unit
}

@OptIn(ExperimentalCoroutinesApi::class)
class AuthenticationManager(
    private val authGateway: AuthBackendGateway,
    private val credentialSource: GoogleCredentialSource,
    private val profileGateway: FirestoreProfileGateway,
    private val sessionStore: SessionPreferencesStore,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val managerScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val clockMillis: () -> Long = { System.currentTimeMillis() },
    private val onClearLocalAccountState: suspend () -> Unit = {},
    private val onClearLocalAccountStateWithRequest: (suspend (LocalAccountCleanupRequest) -> Unit)? = null,
    private val profileLinkTimeoutMs: Long = DEFAULT_PROFILE_LINK_TIMEOUT_MS,
) {
    private val signInMutex = Mutex()
    private val profileLinkMutex = Mutex()
    private val signOutMutex = Mutex()
    private val transitionMutex = Mutex()
    private val sessionWriteMutex = Mutex()

    private val operationFlags = MutableStateFlow(UiOperationFlags())
    private val profileLinkStatus = MutableStateFlow(ProfileLinkStatus())
    private val profileObserveNonce = MutableStateFlow(0)
    private val profileListenerError = MutableStateFlow<Pair<String, String>?>(null)
    private val sessionGeneration = AtomicLong(0L)
    private val epochLock = Any()
    @Volatile
    private var currentSessionEpochUid: String? = authGateway.currentAccount?.uid
    @Volatile
    private var lastObservedUid: String? = authGateway.currentAccount?.uid
    @Volatile
    private var lastClearedTransitionKey: String? = null
    @Volatile
    private var isSigningOut: Boolean = false
    @Volatile
    private var activeSignInSessionTimestampMs: Long? = null
    @Volatile
    private var lastLinkedUid: String? = null
    @Volatile
    private var lastLinkedEpoch: Long = -1L
    @Volatile
    private var postLinkJob: Job? = null

    private fun advanceOrGetEpochForUid(newUid: String?): Long = synchronized(epochLock) {
        if (currentSessionEpochUid != newUid) {
            currentSessionEpochUid = newUid
            sessionGeneration.incrementAndGet()
        } else {
            sessionGeneration.get()
        }
    }

    private fun forceAdvanceEpoch(newUid: String?): Long = synchronized(epochLock) {
        currentSessionEpochUid = newUid
        sessionGeneration.incrementAndGet()
    }

    private val _currentAccount = MutableStateFlow(authGateway.currentAccount)
    val currentAccount: StateFlow<AuthenticatedAccount?> = _currentAccount.asStateFlow()

    val cachedSession: StateFlow<CachedAuthSession?> = sessionStore.cachedSessionFlow
        .catch { err ->
            Log.w(AUTH_LOG_TAG, "cachedSessionFlow failed during startup: ${err.message}")
            WesalCrashlytics.logWarning(
                domain = ErrorDomain.AUTH,
                stage = "cached_session_flow",
                message = "Falling back to null cached session",
                throwable = err,
            )
            emit(null)
        }
        .stateIn(managerScope, SharingStarted.Eagerly, null)

    private val liveAccountFlow: Flow<AuthenticatedAccount?> = authGateway.observeAuthAccount()
        .distinctUntilChanged()

    private val liveProfileFlow: Flow<PrivateUser?> = combine(
        liveAccountFlow.map { it?.uid }.distinctUntilChanged(),
        profileObserveNonce,
    ) { uid, _ -> uid }
        .flatMapLatest { uid ->
            if (uid.isNullOrBlank()) {
                profileListenerError.value = null
                flowOf(null)
            } else {
                profileListenerError.value = null
                profileGateway.observePrivateProfile(uid)
                    .map { profile ->
                        if (profile != null) {
                            profileListenerError.value = null
                        }
                        profile
                    }
                    .catch { err ->
                        Log.w(AUTH_LOG_TAG, "Private profile listener error for $uid: ${err.message}")
                        WesalCrashlytics.reportError(
                            domain = ErrorDomain.AUTH,
                            stage = "profile_listener",
                            throwable = err,
                        )
                        profileListenerError.value = uid to extractProfileSyncFirestoreMessage(
                            err,
                            "تعذر قراءة الملف الشخصي من السحابة",
                        )
                        emit(null)
                    }
            }
        }.shareIn(
            scope = managerScope,
            started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000L),
            replay = 1,
        )

    val authState: StateFlow<AuthSessionState> = combine(
        liveAccountFlow,
        liveProfileFlow,
        sessionStore.cachedSessionFlow.catch { err ->
            Log.w(AUTH_LOG_TAG, "authState cachedSessionFlow error: ${err.message}")
            emit(null)
        },
        sessionStore.guestModeActiveFlow.catch { err ->
            Log.w(AUTH_LOG_TAG, "authState guestModeActiveFlow error: ${err.message}")
            emit(false)
        },
        sessionStore.autoSignInSuppressedFlow.catch { err ->
            Log.w(AUTH_LOG_TAG, "authState autoSignInSuppressedFlow error: ${err.message}")
            emit(false)
        },
        operationFlags,
        profileLinkStatus,
        profileListenerError,
    ) { values ->
        val account = values[0] as AuthenticatedAccount?
        val liveProfile = values[1] as PrivateUser?
        val cached = values[2] as CachedAuthSession?
        val isGuest = values[3] as Boolean
        val suppressed = values[4] as Boolean
        val flags = values[5] as UiOperationFlags
        val linkStatus = values[6] as ProfileLinkStatus
        @Suppress("UNCHECKED_CAST")
        val listenerErr = values[7] as Pair<String, String>?

        if (account == null) {
            AuthSessionState.SignedOut(
                cachedSessionHint = cached,
                isGuestMode = isGuest,
                autoSignInSuppressed = suppressed,
                isAutoChecking = flags.isAutoChecking,
                isSigningIn = flags.isSigningIn,
                errorMessage = flags.errorMessage,
            )
        } else {
            val matchingCache = cached?.takeIf { it.uid == account.uid }
            val effective = liveProfile ?: matchingCache?.toPrivateUserFallback()
            val isSyncingForUid = if (linkStatus.uid == account.uid) linkStatus.isSyncing else true
            val isLinkedForUid = linkStatus.uid == account.uid && linkStatus.isLinked
            val syncErrForUid = (if (linkStatus.uid == account.uid) linkStatus.syncError else null)
                ?: listenerErr?.takeIf { it.first == account.uid }?.second
            val awaitingInitialProfile = liveProfile == null &&
                (matchingCache == null || !matchingCache.hasClaimedUsername) &&
                isSyncingForUid

            val needsUsernameSetup = when {
                effective == null -> false
                awaitingInitialProfile -> false
                else -> !effective.hasClaimedUsername()
            }

            AuthSessionState.Authenticated(
                account = account,
                profile = liveProfile,
                cachedFallback = matchingCache,
                isSyncingProfile = isSyncingForUid,
                syncError = syncErrForUid,
                isProfileLinked = isLinkedForUid,
                needsUsernameSetup = needsUsernameSetup,
            )
        }
    }.stateIn(managerScope, SharingStarted.Eagerly, AuthSessionState.Initializing)

    init {
        managerScope.launch {
            liveAccountFlow.collect { account ->
                _currentAccount.value = account
                val newUid = account?.uid
                val prevUid = lastObservedUid
                lastObservedUid = newUid
                val transitionEpoch = advanceOrGetEpochForUid(newUid)

                if (account == null) {
                    postLinkJob?.cancel()
                    postLinkJob = null
                    lastLinkedUid = null
                    lastLinkedEpoch = -1L
                    WesalCrashlytics.setUserId(null, authStateLabel = "signed_out")
                    profileLinkStatus.value = ProfileLinkStatus()
                    profileListenerError.value = null
                    ensurePersistenceIsolatedForUid(null)
                    if (prevUid != null) {
                        sessionWriteMutex.withLock {
                            if (sessionGeneration.get() == transitionEpoch && authGateway.currentAccount == null) {
                                runCatching { sessionStore.setAutoSignInSuppressed(true) }
                                    .onFailure {
                                        if (it is CancellationException) throw it
                                        Log.w(AUTH_LOG_TAG, "Failed persisting autoSignInSuppressed: ${it.message}")
                                    }
                                runCatching { sessionStore.clearCachedAuthSession() }
                                    .onFailure {
                                        if (it is CancellationException) throw it
                                        Log.w(AUTH_LOG_TAG, "Failed clearing cached session: ${it.message}")
                                    }
                            }
                        }
                        ensureLocalStateClearedForTransition(prevUid, null, preserveAutoSignInSuppressed = true)
                    }
                } else {
                    WesalCrashlytics.setUserId(account.uid, authStateLabel = "authenticated")
                    if (prevUid != null && prevUid != newUid) {
                        postLinkJob?.cancel()
                        postLinkJob = null
                        lastLinkedUid = null
                        lastLinkedEpoch = -1L
                        sessionWriteMutex.withLock {
                            if (sessionGeneration.get() == transitionEpoch && authGateway.currentAccount?.uid == newUid) {
                                runCatching { sessionStore.clearCachedAuthSession() }
                                    .onFailure {
                                        if (it is CancellationException) throw it
                                        Log.w(AUTH_LOG_TAG, "Failed clearing previous cached session: ${it.message}")
                                    }
                            }
                        }
                        profileLinkStatus.value = ProfileLinkStatus(uid = newUid, isSyncing = true)
                        ensureLocalStateClearedForTransition(prevUid, newUid, preserveAutoSignInSuppressed = false)
                    }
                    ensurePersistenceIsolatedForUid(newUid)
                    operationFlags.value = UiOperationFlags()
                    sessionWriteMutex.withLock {
                        if (!isSigningOut &&
                            sessionGeneration.get() == transitionEpoch &&
                            authGateway.currentAccount?.uid == account.uid
                        ) {
                            runCatching { sessionStore.setGuestModeActive(false) }
                                .onFailure {
                                    if (it is CancellationException) throw it
                                    Log.w(AUTH_LOG_TAG, "Failed clearing guest mode flag: ${it.message}")
                                }
                            runCatching { sessionStore.setAutoSignInSuppressed(false) }
                                .onFailure {
                                    if (it is CancellationException) throw it
                                    Log.w(AUTH_LOG_TAG, "Failed clearing autoSignInSuppressed flag: ${it.message}")
                                }
                        }
                    }
                    linkAccountInternal(
                        account = account,
                        forceRefresh = prevUid != null && prevUid != newUid,
                        expectedEpoch = transitionEpoch,
                    )
                }
            }
        }

        managerScope.launch {
            combine(liveAccountFlow, liveProfileFlow) { account, profile ->
                Triple(account, profile, sessionGeneration.get())
            }.collect { (account, profile, expectedEpoch) ->
                if (!isSigningOut && account != null && profile != null && profile.uid == account.uid) {
                    val signedInTs = activeSignInSessionTimestampMs
                    sessionWriteMutex.withLock {
                        if (!isSigningOut &&
                            sessionGeneration.get() == expectedEpoch &&
                            authGateway.currentAccount?.uid == account.uid &&
                            profile.uid == account.uid
                        ) {
                            runCatching {
                                sessionStore.saveCachedAuthSession(
                                    user = profile,
                                    signedInAtMillis = signedInTs,
                                    providerId = account.providerId,
                                )
                            }.onFailure { err ->
                                if (err is CancellationException) throw err
                                Log.w(AUTH_LOG_TAG, "Failed saving cached auth session: ${err.message}")
                            }
                        }
                    }
                }
            }
        }
    }

    val currentUid: String?
        get() = authGateway.currentAccount?.uid

    suspend fun attemptSilentSignIn(
        activityContext: Context,
        webClientId: String = resolveDefaultWebClientId(activityContext),
    ): GoogleSignInOutcome = performSilentSignIn(activityContext, webClientId)

    internal suspend fun performSilentSignIn(
        activityContext: Context?,
        webClientId: String,
    ): GoogleSignInOutcome = signInMutex.withLock {
        authGateway.currentAccount?.let { existing ->
            linkAccountInternal(existing, forceRefresh = false)
            return@withLock GoogleSignInOutcome.Success(existing)
        }
        val suppressed = runCatching { sessionStore.autoSignInSuppressedFlow.first() }.getOrDefault(false)
        val guestActive = runCatching { sessionStore.guestModeActiveFlow.first() }.getOrDefault(false)
        if (suppressed || guestActive || webClientId.isBlank()) {
            return@withLock GoogleSignInOutcome.NoCredentialAvailable
        }

        operationFlags.value = operationFlags.value.copy(
            isAutoChecking = true,
            errorMessage = null,
        )
        return@withLock try {
            when (
                val credResult = withContext(ioDispatcher) {
                    credentialSource.requestGoogleIdToken(
                        activityContext = activityContext,
                        mode = SignInMode.SILENT,
                        webClientId = webClientId,
                    )
                }
            ) {
                is GoogleCredentialResult.Token -> completeFirebaseGoogleExchange(credResult.idToken)
                GoogleCredentialResult.Cancelled -> GoogleSignInOutcome.Cancelled
                GoogleCredentialResult.NoCredential -> GoogleSignInOutcome.NoCredentialAvailable
                is GoogleCredentialResult.Failure -> GoogleSignInOutcome.NoCredentialAvailable
            }
        } finally {
            operationFlags.value = operationFlags.value.copy(isAutoChecking = false)
        }
    }

    suspend fun signInWithGoogle(
        activityContext: Context,
        webClientId: String = resolveDefaultWebClientId(activityContext),
    ): GoogleSignInOutcome = performInteractiveSignIn(activityContext, webClientId)

    internal suspend fun performInteractiveSignIn(
        activityContext: Context?,
        webClientId: String,
    ): GoogleSignInOutcome = signInMutex.withLock {
        if (webClientId.isBlank()) {
            val msg = "تعذر العثور على إعدادات تسجيل الدخول بحساب Google. يمكنك المتابعة كضيف."
            operationFlags.value = operationFlags.value.copy(
                isSigningIn = false,
                errorMessage = msg,
            )
            return@withLock GoogleSignInOutcome.Failure(msg)
        }

        operationFlags.value = operationFlags.value.copy(
            isSigningIn = true,
            isAutoChecking = false,
            errorMessage = null,
        )
        return@withLock try {
            when (
                val credResult = credentialSource.requestGoogleIdToken(
                    activityContext = activityContext,
                    mode = SignInMode.INTERACTIVE,
                    webClientId = webClientId,
                )
            ) {
                is GoogleCredentialResult.Token -> completeFirebaseGoogleExchange(credResult.idToken)
                GoogleCredentialResult.Cancelled -> GoogleSignInOutcome.Cancelled
                GoogleCredentialResult.NoCredential -> {
                    val msg = "لم يتم العثور على حساب Google جاهز على هذا الجهاز"
                    operationFlags.value = operationFlags.value.copy(errorMessage = msg)
                    GoogleSignInOutcome.NoCredentialAvailable
                }
                is GoogleCredentialResult.Failure -> {
                    operationFlags.value = operationFlags.value.copy(errorMessage = credResult.message)
                    GoogleSignInOutcome.Failure(credResult.message, credResult.cause)
                }
            }
        } finally {
            operationFlags.value = operationFlags.value.copy(isSigningIn = false)
        }
    }

    private suspend fun completeFirebaseGoogleExchange(idToken: String): GoogleSignInOutcome {
        val pendingSignInTimestamp = clockMillis()
        val previousUid = authGateway.currentAccount?.uid
        activeSignInSessionTimestampMs = pendingSignInTimestamp
        val exchangeResult = withContext(ioDispatcher) {
            authGateway.signInWithGoogleIdToken(idToken)
        }
        return exchangeResult.fold(
            onSuccess = { account ->
                val exchangeEpoch = advanceOrGetEpochForUid(account.uid)
                if (previousUid != null && previousUid != account.uid) {
                    postLinkJob?.cancel()
                    postLinkJob = null
                    lastLinkedUid = null
                    lastLinkedEpoch = -1L
                    sessionWriteMutex.withLock {
                        if (sessionGeneration.get() == exchangeEpoch && authGateway.currentAccount?.uid == account.uid) {
                            runCatching { sessionStore.clearCachedAuthSession() }
                                .onFailure {
                                    if (it is CancellationException) throw it
                                    Log.w(AUTH_LOG_TAG, "Failed clearing cached session on account swap: ${it.message}")
                                }
                        }
                    }
                    profileLinkStatus.value = ProfileLinkStatus(uid = account.uid, isSyncing = true)
                    ensureLocalStateClearedForTransition(previousUid, account.uid, preserveAutoSignInSuppressed = false)
                }
                ensurePersistenceIsolatedForUid(account.uid)
                _currentAccount.value = account
                sessionWriteMutex.withLock {
                    if (!isSigningOut &&
                        sessionGeneration.get() == exchangeEpoch &&
                        authGateway.currentAccount?.uid == account.uid
                    ) {
                        runCatching { sessionStore.setAutoSignInSuppressed(false) }
                            .onFailure {
                                if (it is CancellationException) throw it
                                Log.w(AUTH_LOG_TAG, "Failed clearing autoSignInSuppressed: ${it.message}")
                            }
                        runCatching { sessionStore.setGuestModeActive(false) }
                            .onFailure {
                                if (it is CancellationException) throw it
                                Log.w(AUTH_LOG_TAG, "Failed clearing guestModeActive: ${it.message}")
                            }
                    }
                }
                linkAccountInternal(
                    account = account,
                    forceRefresh = previousUid != null && previousUid != account.uid,
                    expectedEpoch = exchangeEpoch,
                )
                GoogleSignInOutcome.Success(account)
            },
            onFailure = { err ->
                if (activeSignInSessionTimestampMs == pendingSignInTimestamp) {
                    activeSignInSessionTimestampMs = null
                }
                val msg = GoogleCredentialErrorClassifier.formatFirebaseAuthExchangeFailure(err)
                operationFlags.value = operationFlags.value.copy(errorMessage = msg)
                GoogleSignInOutcome.Failure(msg, err)
            }
        )
    }

    /**
     * Checks whether the device previously persisted Firestore cache / local preferences for a
     * different Firebase UID (e.g., across process death or direct account swap). If a mismatch
     * exists, clears all local account state and Firestore persistence BEFORE opening Firestore.
     */
    suspend fun ensurePersistenceIsolatedForUid(targetUid: String?): Boolean = transitionMutex.withLock {
        val cleanTarget = targetUid?.takeIf { it.isNotBlank() }
        val storedUid = runCatching {
            sessionStore.getLastActiveFirestoreUid()?.takeIf { it.isNotBlank() }
        }.getOrNull()
        val cachedUid = runCatching {
            sessionStore.cachedSessionFlow.first()?.uid?.takeIf { it.isNotBlank() }
        }.getOrNull()
        val priorUid = storedUid ?: cachedUid

        val cleared = if (priorUid != null && priorUid != cleanTarget) {
            withContext(NonCancellable) {
                sessionWriteMutex.withLock {
                    runCatching { sessionStore.clearCachedAuthSession() }
                }
                invokeClearLocalAccountState(
                    departingUid = priorUid,
                    preserveAutoSignInSuppressed = isSigningOut,
                )
            }
            profileObserveNonce.value += 1
            true
        } else {
            false
        }
        if (storedUid != cleanTarget) {
            withContext(NonCancellable) {
                sessionWriteMutex.withLock {
                    runCatching { sessionStore.setLastActiveFirestoreUid(cleanTarget) }
                }
            }
        }
        cleared
    }

    private suspend fun invokeClearLocalAccountState(
        departingUid: String?,
        preserveAutoSignInSuppressed: Boolean,
    ) {
        val request = LocalAccountCleanupRequest(
            departingUid = departingUid?.takeIf { it.isNotBlank() },
            preserveAutoSignInSuppressed = preserveAutoSignInSuppressed,
        )
        runCatching {
            val callback = onClearLocalAccountStateWithRequest
            if (callback != null) {
                callback(request)
            } else {
                onClearLocalAccountState()
            }
        }
    }

    private suspend fun ensureLocalStateClearedForTransition(
        fromUid: String,
        toUid: String?,
        preserveAutoSignInSuppressed: Boolean = false,
    ) = transitionMutex.withLock {
        val key = "$fromUid->${toUid.orEmpty()}"
        if (lastClearedTransitionKey == key) return@withLock
        lastClearedTransitionKey = key
        withContext(NonCancellable) {
            invokeClearLocalAccountState(
                departingUid = fromUid,
                preserveAutoSignInSuppressed = preserveAutoSignInSuppressed,
            )
            sessionWriteMutex.withLock {
                runCatching { sessionStore.setLastActiveFirestoreUid(toUid) }
            }
        }
        profileObserveNonce.value += 1
    }

    suspend fun retryProfileLink(): Result<Unit> {
        val account = authGateway.currentAccount
            ?: return Result.failure(IllegalStateException("يجب تسجيل الدخول بحساب Google أولاً."))
        profileListenerError.value = null
        profileObserveNonce.value += 1
        return linkAccountInternal(
            account = account,
            forceRefresh = true,
            expectedEpoch = sessionGeneration.get(),
            bypassEpochDedupe = true,
        )
    }

    private suspend fun linkAccountInternal(
        account: AuthenticatedAccount,
        forceRefresh: Boolean,
        expectedEpoch: Long = sessionGeneration.get(),
        bypassEpochDedupe: Boolean = false,
    ): Result<Unit> = profileLinkMutex.withLock {
        if (isSigningOut ||
            sessionGeneration.get() != expectedEpoch ||
            authGateway.currentAccount?.uid != account.uid
        ) {
            return@withLock Result.failure(
                CancellationException("Session changed before profile link started")
            )
        }
        val currentStatus = profileLinkStatus.value
        val alreadyLinkedThisEpoch = !bypassEpochDedupe &&
            lastLinkedUid == account.uid &&
            lastLinkedEpoch == expectedEpoch &&
            currentStatus.uid == account.uid &&
            currentStatus.isLinked &&
            currentStatus.syncError == null
        if (alreadyLinkedThisEpoch) {
            return@withLock Result.success(Unit)
        }
        if (!forceRefresh && currentStatus.uid == account.uid && !currentStatus.isSyncing) {
            if (currentStatus.isLinked && currentStatus.syncError == null) {
                return@withLock Result.success(Unit)
            } else if (currentStatus.syncError != null) {
                return@withLock Result.failure(IllegalStateException(currentStatus.syncError))
            }
        }
        profileLinkStatus.value = ProfileLinkStatus(
            uid = account.uid,
            isSyncing = true,
            isLinked = currentStatus.uid == account.uid && currentStatus.isLinked,
            syncError = null,
        )
        val linkResult = withContext(ioDispatcher) {
            withTimeoutOrNull(profileLinkTimeoutMs) {
                profileGateway.linkGoogleAccountToProfile(account)
            } ?: Result.failure(
                TimeoutException("استغرقت مزامنة الحساب وقتاً طويلاً، يرجى التحقق من الإنترنت والمحاولة مرة أخرى")
            )
        }
        if (isSigningOut ||
            sessionGeneration.get() != expectedEpoch ||
            authGateway.currentAccount?.uid != account.uid
        ) {
            return@withLock Result.failure(
                CancellationException("Session changed during profile link")
            )
        }
        return@withLock linkResult.fold(
            onSuccess = {
                lastLinkedUid = account.uid
                lastLinkedEpoch = expectedEpoch
                profileLinkStatus.value = ProfileLinkStatus(
                    uid = account.uid,
                    isSyncing = false,
                    isLinked = true,
                    syncError = null,
                )
                postLinkJob?.cancel()
                postLinkJob = managerScope.launch(ioDispatcher) {
                    if (isSigningOut ||
                        sessionGeneration.get() != expectedEpoch ||
                        authGateway.currentAccount?.uid != account.uid
                    ) {
                        return@launch
                    }
                    val sessionId = withTimeoutOrNull(DEFAULT_POST_LINK_TASK_TIMEOUT_MS) {
                        runCatching { sessionStore.getOrCreateDeviceSessionId(account.uid) }.getOrDefault("")
                    }.orEmpty()
                    if (sessionId.isNotBlank() &&
                        !isSigningOut &&
                        sessionGeneration.get() == expectedEpoch &&
                        authGateway.currentAccount?.uid == account.uid
                    ) {
                        withTimeoutOrNull(DEFAULT_POST_LINK_TASK_TIMEOUT_MS) {
                            runCatching { profileGateway.registerDeviceSession(sessionId) }
                                .onFailure { err ->
                                    if (err is CancellationException) throw err
                                    Log.w(AUTH_LOG_TAG, "registerDeviceSession failed: ${err.message}")
                                }
                        }
                    }
                    if (!isSigningOut &&
                        sessionGeneration.get() == expectedEpoch &&
                        authGateway.currentAccount?.uid == account.uid
                    ) {
                        withTimeoutOrNull(DEFAULT_POST_LINK_TASK_TIMEOUT_MS) {
                            val activeLang = java.util.Locale.getDefault().language.let {
                                if (it.equals("ar", ignoreCase = true)) "ar" else "en"
                            }
                            runCatching {
                                profileGateway.syncFcmToken(
                                    expectedUid = account.uid,
                                    sessionId = sessionId.takeIf { it.isNotBlank() },
                                    languageTag = activeLang,
                                )
                            }
                                .onFailure { err ->
                                    if (err is CancellationException) throw err
                                    Log.w(AUTH_LOG_TAG, "syncFcmToken failed: ${err.message}")
                                }
                        }
                    }
                }
                Result.success(Unit)
            },
            onFailure = { err ->
                if (err is CancellationException) throw err
                WesalCrashlytics.reportError(
                    domain = ErrorDomain.AUTH,
                    stage = "profile_link",
                    throwable = err,
                )
                val msg = if (err is TimeoutException) {
                    err.message ?: "استغرقت مزامنة الحساب وقتاً طويلاً، يرجى المحاولة مرة أخرى"
                } else {
                    extractProfileSyncFirestoreMessage(err, "تعذر مزامنة بيانات حسابك")
                }
                profileLinkStatus.value = ProfileLinkStatus(
                    uid = account.uid,
                    isSyncing = false,
                    isLinked = false,
                    syncError = msg,
                )
                Result.failure(err)
            }
        )
    }

    suspend fun checkUsernameAvailability(rawUsername: String): UsernameAvailability =
        profileGateway.checkUsernameAvailability(rawUsername)

    suspend fun claimUsername(
        rawUsername: String,
        displayName: String? = null,
        about: String? = null,
    ): Result<String> {
        val expectedAccount = authGateway.currentAccount
        val expectedUid = expectedAccount?.uid
        val expectedEpoch = sessionGeneration.get()
        val signedInTs = activeSignInSessionTimestampMs
        val result = withContext(ioDispatcher) {
            profileGateway.reserveOrUpdateUsername(
                rawUsername = rawUsername,
                displayName = displayName,
                about = about,
            )
        }
        if (result.isSuccess && expectedUid != null && expectedAccount != null) {
            val currentState = authState.value as? AuthSessionState.Authenticated
            val baseUser = currentState?.effectiveProfile?.takeIf { it.uid == expectedUid }
                ?: PrivateUser(
                    id = expectedUid,
                    uid = expectedUid,
                    displayName = displayName?.trim()?.takeIf { n -> n.isNotEmpty() }
                        ?: expectedAccount.displayName
                        ?: "مستخدم وصال",
                    email = expectedAccount.email,
                    photoUrl = expectedAccount.photoUrl,
                )
            val claimedUsername = result.getOrNull()
            val updated = baseUser.copy(
                displayName = displayName?.trim()?.takeIf { it.isNotEmpty() } ?: baseUser.displayName,
                about = about?.trim() ?: baseUser.about,
                username = claimedUsername ?: baseUser.username,
                normalizedUsername = claimedUsername?.lowercase() ?: baseUser.normalizedUsername,
            )
            sessionWriteMutex.withLock {
                if (!isSigningOut &&
                    sessionGeneration.get() == expectedEpoch &&
                    authGateway.currentAccount?.uid == expectedUid
                ) {
                    runCatching {
                        sessionStore.saveCachedAuthSession(
                            user = updated,
                            signedInAtMillis = signedInTs,
                            providerId = expectedAccount.providerId,
                        )
                    }.onFailure { err ->
                        if (err is CancellationException) throw err
                        Log.w(AUTH_LOG_TAG, "Failed saving cached auth session after claimUsername: ${err.message}")
                    }
                }
            }
        }
        return result
    }

    suspend fun enterGuestMode() {
        val expectedEpoch = sessionGeneration.get()
        sessionWriteMutex.withLock {
            if (isSigningOut ||
                sessionGeneration.get() != expectedEpoch ||
                authGateway.currentAccount != null
            ) {
                return@withLock
            }
            operationFlags.value = operationFlags.value.copy(errorMessage = null)
            sessionStore.setGuestModeActive(true)
            WesalCrashlytics.setUserId("guest", authStateLabel = "guest")
            WesalCrashlytics.logBreadcrumb("Entered local guest mode", ErrorDomain.AUTH)
        }
    }

    suspend fun exitGuestMode() {
        val expectedEpoch = sessionGeneration.get()
        sessionWriteMutex.withLock {
            if (isSigningOut || sessionGeneration.get() != expectedEpoch) {
                return@withLock
            }
            sessionStore.setGuestModeActive(false)
            if (authGateway.currentAccount == null) {
                WesalCrashlytics.setUserId(null, authStateLabel = "signed_out")
            }
        }
    }

    fun clearError() {
        operationFlags.value = operationFlags.value.copy(errorMessage = null)
    }

    suspend fun signOut(
        context: Context,
        beforeSignOut: suspend () -> Unit = {},
    ) = performSignOut(context, beforeSignOut)

    internal suspend fun performSignOut(
        context: Context?,
        beforeSignOut: suspend () -> Unit = {},
    ) {
        signOutMutex.withLock {
            withContext(NonCancellable) {
                isSigningOut = true
                postLinkJob?.cancel()
                postLinkJob = null
                lastLinkedUid = null
                lastLinkedEpoch = -1L
                val signOutEpoch = forceAdvanceEpoch(null)
                try {
                    val uid = authGateway.currentAccount?.uid
                    runCatching { beforeSignOut() }
                    if (!uid.isNullOrBlank()) {
                        runCatching { profileGateway.prepareForSignOut(uid) }
                    }
                    activeSignInSessionTimestampMs = null
                    lastObservedUid = null
                    lastClearedTransitionKey = uid?.let { "$it->" }
                    profileLinkStatus.value = ProfileLinkStatus()
                    profileListenerError.value = null
                    operationFlags.value = UiOperationFlags()

                    runCatching { credentialSource.clearCredentialState(context) }
                    sessionWriteMutex.withLock {
                        runCatching { sessionStore.setAutoSignInSuppressed(true) }
                        runCatching { sessionStore.setGuestModeActive(false) }
                        runCatching { sessionStore.clearCachedAuthSession() }
                        runCatching { sessionStore.setLastActiveFirestoreUid(null) }
                    }
                    runCatching { authGateway.signOutFirebase() }
                    invokeClearLocalAccountState(
                        departingUid = uid,
                        preserveAutoSignInSuppressed = true,
                    )
                    sessionWriteMutex.withLock {
                        if (sessionGeneration.get() == signOutEpoch && authGateway.currentAccount == null) {
                            runCatching { sessionStore.setAutoSignInSuppressed(true) }
                        }
                    }
                    _currentAccount.value = null
                } finally {
                    isSigningOut = false
                }
            }
        }
    }

    companion object {
        @Volatile
        private var instance: AuthenticationManager? = null

        fun getInstance(context: Context): AuthenticationManager {
            return instance ?: synchronized(this) {
                instance ?: createDefault(context.applicationContext).also { instance = it }
            }
        }

        private fun isFirebaseInitialized(appContext: Context): Boolean {
            if (FirebaseApp.getApps(appContext).isNotEmpty()) return true
            return runCatching { FirebaseApp.initializeApp(appContext) != null }.getOrDefault(false)
        }

        private fun createDefault(appContext: Context): AuthenticationManager {
            val prefsRepo = ThemePreferencesRepository(appContext)
            val firebaseReady = isFirebaseInitialized(appContext)
            if (!firebaseReady) {
                Log.w(AUTH_LOG_TAG, "FirebaseApp not initialized (google-services.json missing); running in local/guest-capable mode.")
                return AuthenticationManager(
                    authGateway = UnconfiguredAuthBackendGateway(),
                    credentialSource = CredentialManagerGoogleSource(),
                    profileGateway = UnconfiguredFirestoreProfileGateway(),
                    sessionStore = prefsRepo,
                )
            }
            val firebaseAuth = Firebase.auth
            return AuthenticationManager(
                authGateway = FirebaseAuthBackendGateway(firebaseAuth),
                credentialSource = CredentialManagerGoogleSource(),
                profileGateway = AuthRepositoryProfileGateway(
                    dbProvider = { FirestoreProvider.getInstance(appContext) },
                    firebaseAuth = firebaseAuth,
                    readyDbProvider = { FirestoreProvider.getReadyInstance(appContext) },
                ),
                sessionStore = prefsRepo,
                onClearLocalAccountStateWithRequest = { request ->
                    val departingUid = request.departingUid
                    val preserveSuppressed = request.preserveAutoSignInSuppressed
                    com.example.data.work.CloudBackupScheduler.cancelAll(appContext)
                    com.example.data.work.MessageOutboxScheduler.cancelAll(appContext)
                    com.example.data.work.ScheduledMessageScheduler.cancelAll(appContext)
                    com.example.data.work.FcmTokenSyncScheduler.cancelAll(appContext)
                    com.example.data.work.FcmTokenSyncStore.clearPendingForAccount(appContext, departingUid)
                    com.example.data.notifications.WesalNotificationHelper.cancelAllNotifications(appContext)
                    com.example.data.media.SupabaseStorageRepository.getInstance().clearSessionCaches()
                    prefsRepo.clearUserSessionDataOnAccountSwitch(
                        previousUid = departingUid,
                        preserveAutoSignInSuppressed = preserveSuppressed,
                    )
                    com.example.core.storage.WesalStoragePaths.clearTransientMediaCaches(
                        context = appContext,
                        departingUid = departingUid,
                    )
                    com.example.data.WesalAppContainer.clearSessionCaches()
                    FirestoreProvider.resetAndClearPersistence(appContext)
                },
            )
        }

        fun resolveDefaultWebClientId(context: Context): String {
            return try {
                context.getString(R.string.default_web_client_id).trim()
            } catch (_: Exception) {
                ""
            }
        }
    }
}
