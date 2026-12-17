package com.example.data.ai

import android.content.Context
import android.util.Log
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory

private const val TAG = "AppCheckProvider"

internal fun resolveDefaultDebugAppCheckToken(): String? = null

internal fun installDebugAppCheckProvider(): Boolean = false

internal fun installReleaseAppCheckProvider(context: Context): Boolean {
    FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
        PlayIntegrityAppCheckProviderFactory.getInstance()
    )
    Log.d(TAG, "PlayIntegrityAppCheckProviderFactory installed.")
    return true
}
