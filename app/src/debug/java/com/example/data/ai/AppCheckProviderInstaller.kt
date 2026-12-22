package com.example.data.ai

import android.content.Context
import com.example.BuildConfig
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory

internal fun resolveDefaultDebugAppCheckToken(): String? =
    BuildConfig.FIREBASE_APPCHECK_DEBUG_TOKEN.trim().takeIf { it.isNotEmpty() }

internal fun installDebugAppCheckProvider(): Boolean {
    FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
        DebugAppCheckProviderFactory.getInstance()
    )
    return true
}

internal fun installReleaseAppCheckProvider(context: Context): Boolean = false
