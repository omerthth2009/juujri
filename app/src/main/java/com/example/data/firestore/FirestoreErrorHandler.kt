package com.example.data.firestore

import android.util.Log
import com.example.BuildConfig
import com.example.lifecycle.ErrorDomain
import com.example.lifecycle.WesalCrashlytics
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject

enum class OperationType(val value: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write"),
}

fun handleFirestoreError(exception: Throwable, operationType: OperationType, path: String?): String {
    val causes = generateSequence(exception) { it.cause }
    val rootError = causes.firstOrNull { it is FirebaseFirestoreException }
        ?: causes.firstOrNull { it !is CancellationException }
        ?: exception

    val currentUser = Firebase.auth.currentUser
    val providerInfoList = currentUser?.providerData?.map { provider ->
        JSONObject().apply {
            put("providerId", provider.providerId)
        }
    } ?: emptyList()

    val authInfoJson = JSONObject().apply {
        put("userId", currentUser?.uid)
        put("emailVerified", currentUser?.isEmailVerified)
        put("tenantId", currentUser?.tenantId)
        put("providerInfo", JSONArray(providerInfoList))
    }

    val errorInfoJson = JSONObject().apply {
        put("error", rootError.message ?: rootError.toString())
        put("operationType", operationType.value)
        put("path", path)
        put("authInfo", authInfoJson)
    }

    val jsonString = errorInfoJson.toString()
    if (BuildConfig.DEBUG) {
        Log.e("FirestoreError", "Firestore Error: $jsonString")
    }
    if (rootError !is CancellationException) {
        val sanitizedPath = path?.substringBefore('?')?.take(120) ?: "unknown"
        WesalCrashlytics.reportError(
            domain = ErrorDomain.FIRESTORE,
            stage = "firestore_${operationType.value}",
            throwable = rootError,
            extras = mapOf(
                "firestore_operation" to operationType.value,
                "firestore_path" to sanitizedPath,
            ),
            deduplicate = false,
        )
    }
    return jsonString
}

fun isPermissionDeniedFirestoreError(error: Throwable): Boolean {
    val firestoreError = generateSequence(error) { it.cause }
        .filterIsInstance<FirebaseFirestoreException>()
        .firstOrNull()
    if (firestoreError != null) {
        return firestoreError.code == FirebaseFirestoreException.Code.PERMISSION_DENIED
    }
    return false
}

fun extractRootFirestoreMessage(error: Throwable, fallback: String): String {
    val mapped = com.example.core.error.WesalErrorMapper.map(
        error = error,
        fallbackAr = fallback,
    )
    if (mapped.category == com.example.core.error.AppErrorCategory.UNKNOWN) {
        val raw = error.message?.trim().orEmpty()
        val hasArabic = raw.any { it in '\u0600'..'\u06FF' }
        val looksTechnical = raw.contains("Exception") || raw.contains("PERMISSION_DENIED") || raw.contains("at ")
        if (hasArabic && !looksTechnical && raw.length <= 240) {
            return raw
        }
    }
    return mapped.messageAr
}

fun extractProfileSyncFirestoreMessage(error: Throwable, fallback: String): String {
    val hasPermissionDeniedMarker = generateSequence(error) { it.cause }.any { cause ->
        val msg = cause.message.orEmpty()
        msg.contains("PERMISSION_DENIED", ignoreCase = true) ||
            msg.contains("Missing or insufficient permissions", ignoreCase = true)
    }
    if (isPermissionDeniedFirestoreError(error) || hasPermissionDeniedMarker) {
        return "رفض خادم Firestore قراءة أو إنشاء ملفك الشخصي (PERMISSION_DENIED). يرجى نشر قواعد الأمان firestore.rules على قاعدة البيانات (default) في مشروع wesal-ff549 ضمن Firebase Console والتحقق من إعدادات App Check."
    }
    return extractRootFirestoreMessage(error, fallback)
}

