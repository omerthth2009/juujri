package com.example.data.ai

import android.content.Context
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory

private const val REGISTERED_DEBUG_TOKEN = "172254ff-b851-49ae-a0bc-0b48680d696f"

internal fun resolveDefaultDebugAppCheckToken(): String? = REGISTERED_DEBUG_TOKEN

internal fun installDebugAppCheckProvider(): Boolean {
    FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
        DebugAppCheckProviderFactory.getInstance()
    )
    return true
}

internal fun installReleaseAppCheckProvider(context: Context): Boolean = false
