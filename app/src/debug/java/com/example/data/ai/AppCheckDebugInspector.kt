package com.example.data.ai

import android.content.Context
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

private const val TAG = "AppCheckDebugInspector"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"

data class AppCheckDebugSnapshot(
    val isLoading: Boolean = false,
    val firebaseInitialized: Boolean = false,
    val appCheckToken: String? = null,
    val expireTimeMillis: Long? = null,
    val sdkStoredDebugSecret: String? = null,
    val errorMessage: String? = null,
)

object AppCheckDebugInspector {
    fun readSdkStoredDebugSecret(context: Context): String? {
        val appContext = context.applicationContext ?: context
        val firebaseApp = runCatching {
            FirebaseApp.getApps(appContext).firstOrNull() ?: FirebaseApp.initializeApp(appContext)
        }.getOrNull() ?: return null
        val prefs = appContext.getSharedPreferences(
            "$DEBUG_STORE_PREFIX${firebaseApp.persistenceKey}",
            Context.MODE_PRIVATE,
        )
        return prefs.getString(DEBUG_SECRET_KEY, null)?.trim()?.takeIf { it.isNotEmpty() }
    }

    fun fetchTokenAsync(
        context: Context,
        forceRefresh: Boolean = false,
        onResult: (AppCheckDebugSnapshot) -> Unit,
    ) {
        val appContext = context.applicationContext ?: context
        val firebaseApp = runCatching {
            FirebaseApp.getApps(appContext).firstOrNull() ?: FirebaseApp.initializeApp(appContext)
        }.getOrNull()

        if (firebaseApp == null) {
            onResult(
                AppCheckDebugSnapshot(
                    isLoading = false,
                    firebaseInitialized = false,
                    errorMessage = "FirebaseApp غير مهيأ حالياً (ملف google-services.json مفقود).",
                ),
            )
            return
        }

        // Ensure DebugAppCheckProviderFactory is installed in debug builds before requesting a token.
        configureAppCheck(appContext, null)

        try {
            FirebaseAppCheck.getInstance()
                .getToken(forceRefresh)
                .addOnSuccessListener { tokenResult ->
                    val actualToken = tokenResult.token
                    val tokenError = tokenResult.error
                    val sdkSecret = readSdkStoredDebugSecret(appContext)
                    if (tokenError != null) {
                        Log.w(
                            TAG,
                            "FirebaseAppCheck.getToken($forceRefresh) returned error: ${tokenError.message}",
                            tokenError,
                        )
                        onResult(
                            AppCheckDebugSnapshot(
                                isLoading = false,
                                firebaseInitialized = true,
                                appCheckToken = null,
                                expireTimeMillis = null,
                                sdkStoredDebugSecret = sdkSecret,
                                errorMessage = tokenError.localizedMessage ?: tokenError::class.java.simpleName,
                            ),
                        )
                    } else {
                        Log.d(
                            TAG,
                            "FirebaseAppCheck.getToken($forceRefresh) succeeded (tokenLength=${actualToken.length})",
                        )
                        onResult(
                            AppCheckDebugSnapshot(
                                isLoading = false,
                                firebaseInitialized = true,
                                appCheckToken = actualToken,
                                expireTimeMillis = null,
                                sdkStoredDebugSecret = sdkSecret,
                                errorMessage = null,
                            ),
                        )
                    }
                }
                .addOnFailureListener { error ->
                    val sdkSecret = readSdkStoredDebugSecret(appContext)
                    Log.w(TAG, "FirebaseAppCheck.getToken($forceRefresh) failed: ${error.message}", error)
                    onResult(
                        AppCheckDebugSnapshot(
                            isLoading = false,
                            firebaseInitialized = true,
                            appCheckToken = null,
                            expireTimeMillis = null,
                            sdkStoredDebugSecret = sdkSecret,
                            errorMessage = error.localizedMessage ?: error::class.java.simpleName,
                        ),
                    )
                }
        } catch (t: Throwable) {
            val sdkSecret = readSdkStoredDebugSecret(appContext)
            Log.e(TAG, "Failed invoking FirebaseAppCheck.getToken($forceRefresh)", t)
            onResult(
                AppCheckDebugSnapshot(
                    isLoading = false,
                    firebaseInitialized = true,
                    appCheckToken = null,
                    expireTimeMillis = null,
                    sdkStoredDebugSecret = sdkSecret,
                    errorMessage = t.localizedMessage ?: t::class.java.simpleName,
                ),
            )
        }
    }

    suspend fun fetchToken(
        context: Context,
        forceRefresh: Boolean = false,
    ): AppCheckDebugSnapshot = suspendCancellableCoroutine { continuation ->
        fetchTokenAsync(context = context, forceRefresh = forceRefresh) { snapshot ->
            if (continuation.isActive) {
                continuation.resume(snapshot)
            }
        }
    }
}
