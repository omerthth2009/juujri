package com.example.data.ai

import android.content.Context

data class AppCheckDebugSnapshot(
    val isLoading: Boolean = false,
    val firebaseInitialized: Boolean = false,
    val appCheckToken: String? = null,
    val expireTimeMillis: Long? = null,
    val sdkStoredDebugSecret: String? = null,
    val errorMessage: String? = null,
)

object AppCheckDebugInspector {
    fun readSdkStoredDebugSecret(context: Context): String? = null

    fun fetchTokenAsync(
        context: Context,
        forceRefresh: Boolean = false,
        onResult: (AppCheckDebugSnapshot) -> Unit,
    ) {
        onResult(AppCheckDebugSnapshot())
    }

    suspend fun fetchToken(
        context: Context,
        forceRefresh: Boolean = false,
    ): AppCheckDebugSnapshot = AppCheckDebugSnapshot()
}
