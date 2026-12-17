package com.example.data.ai

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.BuildConfig
import com.example.lifecycle.ErrorDomain
import com.example.lifecycle.WesalCrashlytics
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory

private const val TAG = "AppCheckInit"

private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

private val appCheckLock = Any()
@Volatile
private var appCheckConfigured = false

internal fun isAppCheckConfigured(): Boolean = appCheckConfigured

@androidx.annotation.VisibleForTesting
internal fun resetAppCheckForTest() {
    synchronized(appCheckLock) {
        appCheckConfigured = false
    }
}

fun configureAppCheck(context: Context, intent: Intent?) {
    if (appCheckConfigured && intent?.hasExtra(DEBUG_TOKEN_EXTRA) != true) return
    synchronized(appCheckLock) {
        if (appCheckConfigured && intent?.hasExtra(DEBUG_TOKEN_EXTRA) != true) return
        val appContext = context.applicationContext ?: context
        try {
            if (FirebaseApp.getApps(appContext).isEmpty()) {
                FirebaseApp.initializeApp(appContext)
            }
            if (FirebaseApp.getApps(appContext).isEmpty()) {
                appCheckConfigured = true
                Log.i(TAG, "Skipping Firebase App Check setup because FirebaseApp is not configured.")
                return
            }

            if (BuildConfig.DEBUG) {
                val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
                    ?: resolveDefaultDebugAppCheckToken()

                if (!debugToken.isNullOrEmpty()) {
                    val persistenceKey = FirebaseApp.getInstance().persistenceKey
                    val prefs = appContext.getSharedPreferences(
                        "$DEBUG_STORE_PREFIX$persistenceKey",
                        Context.MODE_PRIVATE
                    )
                    // apply() updates the in-memory SharedPreferences map synchronously before returning
                    // while flushing to disk asynchronously so MainActivity.onCreate() stays non-blocking.
                    if (prefs.getString(DEBUG_SECRET_KEY, null) != debugToken) {
                        prefs.edit()
                            .putString(DEBUG_SECRET_KEY, debugToken)
                            .apply()
                    }
                    Log.d(TAG, "App Check debug secret configured successfully.")
                } else {
                    Log.w(TAG, "No debug token found in Intent extra or debug default.")
                }

                if (installDebugAppCheckProvider()) {
                    appCheckConfigured = true
                    Log.d(TAG, "DebugAppCheckProviderFactory installed.")
                }
            } else {
                if (installReleaseAppCheckProvider(appContext)) {
                    appCheckConfigured = true
                    Log.d(TAG, "PlayIntegrityAppCheckProviderFactory installed.")
                } else {
                    val resId = appContext.resources.getIdentifier(RECAPTCHA_SITE_KEY_RES, "string", appContext.packageName)
                    if (resId != 0) {
                        val siteKey = appContext.getString(resId)
                        if (siteKey.isNotBlank()) {
                            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                                RecaptchaAppCheckProviderFactory.getInstance(siteKey)
                            )
                            appCheckConfigured = true
                            Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
                        } else {
                            Log.e(TAG, "Release App Check provider could not be installed and recaptcha_site_key is blank.")
                            WesalCrashlytics.logWarning(
                                domain = ErrorDomain.SYSTEM,
                                stage = "app_check_init",
                                message = "Release App Check provider unavailable in release build",
                            )
                        }
                    } else {
                        Log.e(TAG, "Release App Check provider could not be installed.")
                        WesalCrashlytics.logWarning(
                            domain = ErrorDomain.SYSTEM,
                            stage = "app_check_init",
                            message = "Release App Check provider unavailable in release build",
                        )
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize Firebase App Check", e)
            WesalCrashlytics.reportError(
                domain = ErrorDomain.SYSTEM,
                stage = "app_check_init",
                throwable = e,
            )
        }
    }
}
