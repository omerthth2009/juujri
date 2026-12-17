package com.example.data.config

import android.content.Context
import android.util.Log
import com.example.BuildConfig
import com.example.R
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions

data class BackendConfigSnapshot(
    val applicationId: String,
    val firebaseProjectId: String?,
    val firebaseApplicationId: String?,
    val firestoreDatabaseId: String?,
    val webOAuthClientId: String?,
    val supabaseUrl: String,
    val supabaseAnonKey: String,
)

data class BackendValidationResult(
    val errors: List<String>,
    val warnings: List<String> = emptyList(),
) {
    val isValid: Boolean get() = errors.isEmpty()

    fun requireValid() {
        if (errors.isNotEmpty()) {
            throw IllegalStateException(
                "Wesal backend configuration mismatch:\n" +
                    errors.joinToString(separator = "\n") { " - $it" },
            )
        }
    }
}

/**
 * Authoritative runtime & unit-test validator ensuring Firebase, Google Sign-In,
 * Firestore, and Supabase client configuration never silently drift across environments
 * or GitHub imports.
 */
object BackendConfigValidator {
    private const val TAG = "BackendConfigValidator"

    const val EXPECTED_PACKAGE_NAME = "com.wesal.messaging.wesalff549"
    const val EXPECTED_FIREBASE_PROJECT_ID = "wesal-ff549"
    const val EXPECTED_FIREBASE_PROJECT_NUMBER = "88281940418"
    const val EXPECTED_FIREBASE_ANDROID_APP_ID = "1:88281940418:android:09cc7d6eff5f30b85f965b"
    const val EXPECTED_WEB_OAUTH_CLIENT_ID =
        "88281940418-s96d4im4tfvbt0am8tgjr333ohu6q3eu.apps.googleusercontent.com"
    const val EXPECTED_FIRESTORE_DATABASE_ID = "(default)"
    const val EXPECTED_SUPABASE_REF = "fdljfaohfwlqdcroxpen"
    const val EXPECTED_SUPABASE_URL = "https://fdljfaohfwlqdcroxpen.supabase.co"
    const val EXPECTED_SUPABASE_PUBLISHABLE_KEY = "sb_publishable_HtPkF9lBmXfhqV1LhQH4cw_JLu61cFq"

    @Volatile
    var lastStartupValidation: BackendValidationResult? = null
        private set

    fun captureSnapshot(context: Context): BackendConfigSnapshot {
        val appContext = context.applicationContext
        val firebaseApp = runCatching {
            FirebaseApp.getApps(appContext).firstOrNull() ?: FirebaseApp.getInstance()
        }.getOrNull()
        val options: FirebaseOptions? = firebaseApp?.options

        val firestoreDbId = runCatching {
            appContext.getString(R.string.firestore_database_id).trim()
        }.getOrNull()

        val webClientId = runCatching {
            val resId = appContext.resources.getIdentifier(
                "default_web_client_id",
                "string",
                appContext.packageName,
            )
            if (resId != 0) appContext.getString(resId).trim() else null
        }.getOrNull()

        return BackendConfigSnapshot(
            applicationId = BuildConfig.APPLICATION_ID.trim(),
            firebaseProjectId = options?.projectId?.trim(),
            firebaseApplicationId = options?.applicationId?.trim(),
            firestoreDatabaseId = firestoreDbId,
            webOAuthClientId = webClientId,
            supabaseUrl = BuildConfig.SUPABASE_URL.trim().trimEnd('/'),
            supabaseAnonKey = BuildConfig.SUPABASE_ANON_KEY.trim(),
        )
    }

    fun validateSnapshot(
        snapshot: BackendConfigSnapshot,
        requireFirebaseInitialized: Boolean = true,
        requireWebOAuthClientId: Boolean = true,
    ): BackendValidationResult {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()

        if (snapshot.applicationId != EXPECTED_PACKAGE_NAME) {
            errors += "BuildConfig.APPLICATION_ID='${snapshot.applicationId}' (expected '$EXPECTED_PACKAGE_NAME')."
        }

        if (snapshot.firestoreDatabaseId != EXPECTED_FIRESTORE_DATABASE_ID) {
            errors += "R.string.firestore_database_id='${snapshot.firestoreDatabaseId}' (expected '$EXPECTED_FIRESTORE_DATABASE_ID')."
        }

        if (snapshot.firebaseProjectId == null || snapshot.firebaseApplicationId == null) {
            val msg = "FirebaseApp is not initialized with project/application ID."
            if (requireFirebaseInitialized) {
                errors += msg
            } else {
                warnings += msg
            }
        } else {
            if (snapshot.firebaseProjectId != EXPECTED_FIREBASE_PROJECT_ID) {
                errors += "FirebaseOptions.projectId='${snapshot.firebaseProjectId}' (expected '$EXPECTED_FIREBASE_PROJECT_ID')."
            }
            if (snapshot.firebaseApplicationId != EXPECTED_FIREBASE_ANDROID_APP_ID) {
                errors += "FirebaseOptions.applicationId='${snapshot.firebaseApplicationId}' (expected '$EXPECTED_FIREBASE_ANDROID_APP_ID')."
            }
        }

        if (snapshot.webOAuthClientId.isNullOrBlank()) {
            val msg = "R.string.default_web_client_id is missing (google-services plugin did not inject Web OAuth client)."
            if (requireWebOAuthClientId) {
                errors += msg
            } else {
                warnings += msg
            }
        } else if (snapshot.webOAuthClientId != EXPECTED_WEB_OAUTH_CLIENT_ID) {
            errors += "default_web_client_id='${snapshot.webOAuthClientId}' (expected '$EXPECTED_WEB_OAUTH_CLIENT_ID')."
        }

        if (snapshot.supabaseUrl != EXPECTED_SUPABASE_URL) {
            errors += "BuildConfig.SUPABASE_URL='${snapshot.supabaseUrl}' (expected '$EXPECTED_SUPABASE_URL')."
        }

        if (snapshot.supabaseAnonKey.isBlank()) {
            errors += "BuildConfig.SUPABASE_ANON_KEY is empty."
        } else {
            if (
                snapshot.supabaseAnonKey.contains("sb_secret_") ||
                snapshot.supabaseAnonKey.contains("service_role")
            ) {
                errors += "CRITICAL: Privileged Supabase secret key detected in client BuildConfig."
            } else if (snapshot.supabaseAnonKey != EXPECTED_SUPABASE_PUBLISHABLE_KEY) {
                errors += "BuildConfig.SUPABASE_ANON_KEY does not match expected publishable key for '$EXPECTED_SUPABASE_REF'."
            }
        }

        return BackendValidationResult(errors = errors, warnings = warnings)
    }

    fun validate(
        context: Context,
        requireFirebaseInitialized: Boolean = true,
        requireWebOAuthClientId: Boolean = true,
    ): BackendValidationResult = validateSnapshot(
        snapshot = captureSnapshot(context),
        requireFirebaseInitialized = requireFirebaseInitialized,
        requireWebOAuthClientId = requireWebOAuthClientId,
    )

    fun validateStartup(context: Context): BackendValidationResult {
        val snapshot = captureSnapshot(context)
        val result = validateSnapshot(
            snapshot = snapshot,
            requireFirebaseInitialized = false,
            requireWebOAuthClientId = snapshot.firebaseProjectId != null,
        )
        lastStartupValidation = result
        result.warnings.forEach { Log.w(TAG, it) }
        result.errors.forEach { Log.e(TAG, it) }
        return result
    }
}
