package com.example.core.error

import com.example.data.network.NetworkErrorKind
import com.example.data.network.WesalHttpClients
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import java.util.concurrent.ConcurrentHashMap

enum class AppErrorCategory {
    CANCELLED,
    SECURITY_TLS,
    PERMISSION_DENIED,
    AUTH_REQUIRED,
    DNS,
    TIMEOUT,
    OFFLINE,
    RATE_LIMIT,
    SERVER,
    VALIDATION,
    STORAGE,
    UNKNOWN,
}

data class WesalUserError(
    val category: AppErrorCategory,
    val messageAr: String,
    val messageEn: String,
    val isSecurityFailure: Boolean = false,
    val retryable: Boolean = false,
    val code: String = category.name,
) {
    fun message(preferArabic: Boolean = true): String =
        if (preferArabic) messageAr else messageEn
}

/**
 * Centralized bilingual (Arabic / English) error mapper.
 *
 * Guarantees:
 * - Never leaks raw backend exceptions, stack traces, internal rule names, or credentials.
 * - Never suppresses security, TLS, or permission-denied failures.
 */
object WesalErrorMapper {

    fun map(
        error: Throwable?,
        httpCode: Int? = null,
        fallbackAr: String = "حدث خطأ غير متوقع، يرجى المحاولة مرة أخرى.",
        fallbackEn: String = "An unexpected error occurred. Please try again.",
    ): WesalUserError {
        if (error != null) {
            val chain = generateSequence(error) { it.cause }.toList()
            if (chain.any { it is CancellationException }) {
                return WesalUserError(
                    category = AppErrorCategory.CANCELLED,
                    messageAr = "تم إلغاء العملية.",
                    messageEn = "Operation cancelled.",
                    retryable = false,
                )
            }

            val fsError = chain.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
            if (fsError != null) {
                return mapFirestoreCode(fsError.code, fallbackAr, fallbackEn)
            }

            val authError = chain.filterIsInstance<FirebaseAuthException>().firstOrNull()
            if (authError != null) {
                return mapAuthCode(authError.errorCode)
            }

            if (chain.any { it is FirebaseTooManyRequestsException }) {
                return WesalUserError(
                    category = AppErrorCategory.RATE_LIMIT,
                    messageAr = "طلبات كثيرة خلال وقت قصير، يرجى الانتظار قليلاً ثم المحاولة.",
                    messageEn = "Too many requests. Please wait a moment and try again.",
                    retryable = true,
                )
            }

            if (chain.any { it is FirebaseNetworkException }) {
                return WesalUserError(
                    category = AppErrorCategory.OFFLINE,
                    messageAr = "لا يوجد اتصال مستقر بالإنترنت، يرجى التحقق من الشبكة.",
                    messageEn = "No stable internet connection. Please check your network.",
                    retryable = true,
                )
            }
        }

        val kind = WesalHttpClients.classifyNetworkError(error, httpCode)
        return when (kind.name) {
            NetworkErrorKind.SSL_TLS.name -> WesalUserError(
                category = AppErrorCategory.SECURITY_TLS,
                messageAr = "تعذر التحقق من أمان الاتصال المشفّر (TLS). تأكد من تاريخ الجهاز والشبكة.",
                messageEn = "Could not verify secure TLS connection. Check your device date and network.",
                isSecurityFailure = true,
                retryable = false,
            )
            NetworkErrorKind.DNS.name -> WesalUserError(
                category = AppErrorCategory.DNS,
                messageAr = "تعذر الوصول إلى الخادم (DNS)، يرجى التحقق من اتصال الإنترنت.",
                messageEn = "Unable to resolve server address (DNS). Check your internet connection.",
                retryable = true,
            )
            NetworkErrorKind.TIMEOUT.name -> WesalUserError(
                category = AppErrorCategory.TIMEOUT,
                messageAr = "انتهت مهلة الاتصال بالخادم، يرجى المحاولة مرة أخرى.",
                messageEn = "Connection timed out. Please try again.",
                retryable = true,
            )
            NetworkErrorKind.OFFLINE.name -> WesalUserError(
                category = AppErrorCategory.OFFLINE,
                messageAr = "تعذر الاتصال بالشبكة حالياً، سيتم الحفظ والمحاولة عند عودة الاتصال.",
                messageEn = "Currently offline. Changes will retry when connectivity returns.",
                retryable = true,
            )
            NetworkErrorKind.AUTH.name -> WesalUserError(
                category = AppErrorCategory.AUTH_REQUIRED,
                messageAr = "انتهت صلاحية الجلسة أو ليس لديك إذن، يرجى إعادة تسجيل الدخول.",
                messageEn = "Session expired or unauthorized. Please sign in again.",
                isSecurityFailure = true,
                retryable = false,
            )
            NetworkErrorKind.RATE_LIMIT.name -> WesalUserError(
                category = AppErrorCategory.RATE_LIMIT,
                messageAr = "تم تجاوز الحد المؤقت للطلبات، يرجى الانتظار قليلاً.",
                messageEn = "Temporary request limit reached. Please wait a moment.",
                retryable = true,
            )
            NetworkErrorKind.SERVER.name -> WesalUserError(
                category = AppErrorCategory.SERVER,
                messageAr = "الخدمة غير متاحة مؤقتاً، يرجى المحاولة بعد قليل.",
                messageEn = "Service is temporarily unavailable. Please try again shortly.",
                retryable = true,
            )
            NetworkErrorKind.CLIENT.name -> WesalUserError(
                category = AppErrorCategory.VALIDATION,
                messageAr = "تعذر تنفيذ الطلب لأن البيانات غير صالحة.",
                messageEn = "Request could not be completed due to invalid input.",
                retryable = false,
            )
            NetworkErrorKind.CANCELLED.name -> WesalUserError(
                category = AppErrorCategory.CANCELLED,
                messageAr = "تم إلغاء العملية.",
                messageEn = "Operation cancelled.",
                retryable = false,
            )
            else -> WesalUserError(
                category = AppErrorCategory.UNKNOWN,
                messageAr = fallbackAr,
                messageEn = fallbackEn,
                retryable = false,
            )
        }
    }

    private fun mapFirestoreCode(
        code: FirebaseFirestoreException.Code,
        fallbackAr: String,
        fallbackEn: String,
    ): WesalUserError = when (code.name) {
        "PERMISSION_DENIED" -> WesalUserError(
            category = AppErrorCategory.PERMISSION_DENIED,
            messageAr = "ليس لديك صلاحية للوصول إلى هذه البيانات.",
            messageEn = "You do not have permission to access this data.",
            isSecurityFailure = true,
            retryable = false,
            code = code.name,
        )
        "UNAUTHENTICATED" -> WesalUserError(
            category = AppErrorCategory.AUTH_REQUIRED,
            messageAr = "يلزم تسجيل الدخول للمتابعة.",
            messageEn = "Please sign in to continue.",
            isSecurityFailure = true,
            retryable = false,
            code = code.name,
        )
        "UNAVAILABLE" -> WesalUserError(
            category = AppErrorCategory.OFFLINE,
            messageAr = "تعذر الاتصال بالخادم حالياً، يرجى المحاولة لاحقاً.",
            messageEn = "Server is currently unavailable. Please try again later.",
            retryable = true,
            code = code.name,
        )
        "DEADLINE_EXCEEDED" -> WesalUserError(
            category = AppErrorCategory.TIMEOUT,
            messageAr = "انتهت مهلة الاتصال بالخادم، يرجى المحاولة مرة أخرى.",
            messageEn = "Request timed out. Please try again.",
            retryable = true,
            code = code.name,
        )
        "RESOURCE_EXHAUSTED" -> WesalUserError(
            category = AppErrorCategory.RATE_LIMIT,
            messageAr = "الخدمة مشغولة حالياً، يرجى المحاولة بعد قليل.",
            messageEn = "Service is busy right now. Please try again shortly.",
            retryable = true,
            code = code.name,
        )
        "NOT_FOUND" -> WesalUserError(
            category = AppErrorCategory.UNKNOWN,
            messageAr = "المحتوى المطلوب غير متوفر حالياً.",
            messageEn = "The requested item is no longer available.",
            retryable = false,
            code = code.name,
        )
        "ALREADY_EXISTS" -> WesalUserError(
            category = AppErrorCategory.VALIDATION,
            messageAr = "هذا العنصر موجود مسبقاً.",
            messageEn = "This item already exists.",
            retryable = false,
            code = code.name,
        )
        "INVALID_ARGUMENT",
        "FAILED_PRECONDITION",
        -> WesalUserError(
            category = AppErrorCategory.VALIDATION,
            messageAr = "تعذر إتمام العملية بسبب بيانات أو حالة غير صالحة.",
            messageEn = "Operation could not be completed due to invalid data or state.",
            retryable = false,
            code = code.name,
        )
        "ABORTED" -> WesalUserError(
            category = AppErrorCategory.SERVER,
            messageAr = "تعارض مؤقت أثناء الحفظ، يرجى إعادة المحاولة.",
            messageEn = "Temporary write conflict. Please try again.",
            retryable = true,
            code = code.name,
        )
        "CANCELLED" -> WesalUserError(
            category = AppErrorCategory.CANCELLED,
            messageAr = "تم إلغاء العملية.",
            messageEn = "Operation cancelled.",
            retryable = false,
            code = code.name,
        )
        else -> WesalUserError(
            category = AppErrorCategory.UNKNOWN,
            messageAr = fallbackAr,
            messageEn = fallbackEn,
            retryable = false,
            code = code.name,
        )
    }

    private fun mapAuthCode(errorCode: String): WesalUserError = when (errorCode.uppercase()) {
        "ERROR_NETWORK_REQUEST_FAILED" -> WesalUserError(
            category = AppErrorCategory.OFFLINE,
            messageAr = "تعذر التحقق من الحساب بسبب ضعف الاتصال بالشبكة.",
            messageEn = "Unable to verify account due to a network error.",
            retryable = true,
            code = errorCode,
        )
        "ERROR_TOO_MANY_REQUESTS" -> WesalUserError(
            category = AppErrorCategory.RATE_LIMIT,
            messageAr = "محاولات تسجيل دخول كثيرة، يرجى الانتظار قليلاً.",
            messageEn = "Too many sign-in attempts. Please wait a moment.",
            retryable = true,
            code = errorCode,
        )
        "ERROR_USER_DISABLED",
        "ERROR_INVALID_CREDENTIAL",
        "ERROR_USER_TOKEN_EXPIRED",
        -> WesalUserError(
            category = AppErrorCategory.AUTH_REQUIRED,
            messageAr = "تعذر التحقق من صلاحية الحساب، يرجى إعادة تسجيل الدخول.",
            messageEn = "Account session is no longer valid. Please sign in again.",
            isSecurityFailure = true,
            retryable = false,
            code = errorCode,
        )
        else -> WesalUserError(
            category = AppErrorCategory.AUTH_REQUIRED,
            messageAr = "تعذر إتمام المصادقة، يرجى المحاولة مرة أخرى.",
            messageEn = "Authentication failed. Please try again.",
            isSecurityFailure = true,
            retryable = false,
            code = errorCode,
        )
    }
}

/**
 * Thread-safe bounded alert deduplicator to avoid spamming users with identical
 * repeated error banners or toasts during transient outages.
 */
class ErrorAlertDeduplicator(
    private val cooldownMs: Long = 5_000L,
    private val maxEntries: Int = 64,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    private val lastShownAt = ConcurrentHashMap<String, Long>()

    fun shouldShow(key: String): Boolean {
        val cleanKey = key.trim()
        if (cleanKey.isEmpty()) return false
        val now = clock()
        pruneIfNeeded(now)
        val previous = lastShownAt[cleanKey]
        if (previous != null && (now - previous) < cooldownMs) {
            return false
        }
        lastShownAt[cleanKey] = now
        return true
    }

    fun clear() {
        lastShownAt.clear()
    }

    private fun pruneIfNeeded(now: Long) {
        if (lastShownAt.size <= maxEntries) return
        val cutoff = now - cooldownMs
        lastShownAt.entries.removeIf { it.value < cutoff }
        if (lastShownAt.size > maxEntries) {
            val overflow = lastShownAt.entries.sortedBy { it.value }.take(lastShownAt.size - maxEntries)
            overflow.forEach { lastShownAt.remove(it.key) }
        }
    }
}
