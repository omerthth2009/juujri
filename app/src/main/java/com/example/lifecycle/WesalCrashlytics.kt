package com.example.lifecycle

import android.content.Context
import android.os.Build
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.crashlytics.FirebaseCrashlytics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Application lifecycle diagnostics and non-fatal crash telemetry layer.
 *
 * Package `com.example.lifecycle` records breadcrumb history, redacted fatal exceptions,
 * and domain-tagged Firebase Crashlytics reports safely even in unit-test environments.
 */
enum class ErrorDomain(val key: String) {
    LIFECYCLE("lifecycle"),
    UI("ui"),
    AUTH("auth"),
    FIRESTORE("firestore"),
    STORAGE("storage"),
    AI("ai"),
    WEBRTC("webrtc"),
    WORKER("worker"),
    NOTIFICATION("notification"),
    NETWORK("network"),
    SYSTEM("system"),
    GENERAL("general"),
}

enum class ErrorSeverity(val key: String) {
    INFO("info"),
    WARNING("warning"),
    ERROR("error"),
    FATAL("fatal"),
}

data class CrashlyticsRecordedEvent(
    val timestampMs: Long,
    val type: String,
    val stage: String,
    val message: String,
    val stackTracePreview: String = "",
    val domain: ErrorDomain = ErrorDomain.GENERAL,
    val severity: ErrorSeverity = ErrorSeverity.INFO,
    val extras: Map<String, String> = emptyMap(),
    val suppressedAsDuplicate: Boolean = false,
)

/**
 * Abstraction over the Crashlytics SDK so runtime forwarding can be verified
 * deterministically in JVM unit tests without network dependency.
 */
interface CrashlyticsBackend {
    fun configure(
        appVersionName: String,
        appVersionCode: Int,
        buildType: String,
        sdkInt: Int,
    ): Boolean

    fun setUserId(userId: String)
    fun setCustomKey(key: String, value: String)
    fun setCustomKey(key: String, value: Boolean)
    fun setCustomKey(key: String, value: Int)
    fun setCustomKey(key: String, value: Long)
    fun log(message: String)
    fun recordException(throwable: Throwable)
    fun sendUnsentReports()
}

private class FirebaseCrashlyticsBackend(
    private val contextProvider: () -> Context?,
) : CrashlyticsBackend {

    @Volatile
    private var cachedInstance: FirebaseCrashlytics? = null

    private val worker = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "WesalCrashlyticsWorker").apply { isDaemon = true }
    }

    private fun isFirebaseReady(): Boolean = runCatching {
        val ctx = contextProvider()
        if (ctx != null) {
            FirebaseApp.getApps(ctx).isNotEmpty()
        } else {
            FirebaseApp.getInstance()
            true
        }
    }.getOrDefault(false)

    private fun instanceOrNull(): FirebaseCrashlytics? {
        cachedInstance?.let { return it }
        return runCatching {
            if (!isFirebaseReady()) return null
            FirebaseCrashlytics.getInstance().also { cachedInstance = it }
        }.getOrNull()
    }

    private fun enqueue(block: (FirebaseCrashlytics) -> Unit) {
        runCatching {
            worker.execute {
                val crashlytics = instanceOrNull() ?: return@execute
                runCatching { block(crashlytics) }
            }
        }
    }

    override fun configure(
        appVersionName: String,
        appVersionCode: Int,
        buildType: String,
        sdkInt: Int,
    ): Boolean {
        if (!isFirebaseReady()) return false
        enqueue { crashlytics ->
            crashlytics.isCrashlyticsCollectionEnabled = true
            crashlytics.setCustomKey("app_version_name", appVersionName)
            crashlytics.setCustomKey("app_version_code", appVersionCode)
            crashlytics.setCustomKey("build_type", buildType)
            crashlytics.setCustomKey("device_sdk_int", sdkInt)
            crashlytics.log("WesalCrashlytics initialized")
        }
        return true
    }

    override fun setUserId(userId: String) {
        enqueue { it.setUserId(userId) }
    }

    override fun setCustomKey(key: String, value: String) {
        enqueue { it.setCustomKey(key, value) }
    }

    override fun setCustomKey(key: String, value: Boolean) {
        enqueue { it.setCustomKey(key, value) }
    }

    override fun setCustomKey(key: String, value: Int) {
        enqueue { it.setCustomKey(key, value) }
    }

    override fun setCustomKey(key: String, value: Long) {
        enqueue { it.setCustomKey(key, value) }
    }

    override fun log(message: String) {
        enqueue { it.log(message) }
    }

    override fun recordException(throwable: Throwable) {
        enqueue { crashlytics ->
            runCatching { crashlytics.recordException(throwable) }
                .onFailure { err ->
                    Log.w(WesalCrashlytics.TAG, "Failed forwarding exception to Crashlytics: ${err.message}")
                }
        }
    }

    override fun sendUnsentReports() {
        runCatching {
            val future = worker.submit {
                instanceOrNull()?.let { crashlytics ->
                    runCatching { crashlytics.sendUnsentReports() }
                }
            }
            future.get(250, TimeUnit.MILLISECONDS)
        }
    }
}

/**
 * Centralized runtime error logging & monitoring service backed by Firebase Crashlytics.
 *
 * Responsibilities:
 * - Configures Crashlytics collection & baseline app/device keys safely once Firebase is ready.
 * - Sanitizes all messages, keys, breadcrumbs, and URLs to prevent PII/token leakage.
 * - Categorizes runtime issues by [ErrorDomain] and [ErrorSeverity] with structured custom keys.
 * - Filters [CancellationException] and deduplicates bursty identical non-fatal failures.
 * - Binds authenticated user IDs cleanly (and clears them on sign-out).
 * - Maintains a bounded in-memory diagnostic ring buffer for tests and live inspection.
 */
object WesalCrashlytics {

    const val TAG = "WesalCrashlytics"
    private const val MAX_EVENTS = 64
    private const val MAX_KEY_LENGTH = 64
    private const val MAX_VALUE_LENGTH = 256
    private const val MAX_MESSAGE_LENGTH = 512
    private const val MAX_STACK_PREVIEW = 1500
    internal const val DEFAULT_DEDUP_WINDOW_MS = 10_000L

    private val QUERY_SECRET_REGEX = Regex("""(\?[^\s"'<>]*)""")
    private val BEARER_TOKEN_REGEX = Regex("""(?i)\bBearer\s+[A-Za-z0-9._~+/=-]+""")
    private val EMAIL_REGEX = Regex("""[A-Za-z0-9._%+\-]+@[A-Za-z0-9.\-]+\.[A-Za-z]{2,}""")

    private val eventsInitialized = AtomicBoolean(false)
    private val crashlyticsConfigured = AtomicBoolean(false)
    private val lock = Any()
    private val recordedEvents = ArrayDeque<CrashlyticsRecordedEvent>(MAX_EVENTS)
    private val recentFingerprints = ConcurrentHashMap<String, Long>()
    private val pendingCustomKeys = ConcurrentHashMap<String, Any>()

    @Volatile
    private var appContextRef: Context? = null

    @Volatile
    private var currentUserId: String = ""

    @Volatile
    private var clockMillis: () -> Long = { System.currentTimeMillis() }

    @Volatile
    private var backend: CrashlyticsBackend = FirebaseCrashlyticsBackend { appContextRef }

    fun initialize(context: Context) {
        val appCtx = context.applicationContext ?: context
        appContextRef = appCtx

        if (!crashlyticsConfigured.get()) {
            val configured = backend.configure(
                appVersionName = BuildConfig.VERSION_NAME,
                appVersionCode = BuildConfig.VERSION_CODE,
                buildType = if (BuildConfig.DEBUG) "debug" else "release",
                sdkInt = Build.VERSION.SDK_INT,
            )
            if (configured) {
                crashlyticsConfigured.set(true)
                flushPendingStateToBackend()
            }
        }

        if (eventsInitialized.compareAndSet(false, true)) {
            appendEvent(
                type = "INIT",
                stage = "application",
                message = "Crashlytics initialized (debug=${BuildConfig.DEBUG})",
                domain = ErrorDomain.SYSTEM,
                severity = ErrorSeverity.INFO,
            )
        }
    }

    fun setUserId(uid: String?, authStateLabel: String? = null) {
        val sanitizedUid = uid?.trim()?.take(128).orEmpty()
        currentUserId = sanitizedUid
        backend.setUserId(sanitizedUid)
        val authState = authStateLabel ?: if (sanitizedUid.isBlank()) "signed_out" else "authenticated"
        setCustomKey("auth_state", authState)
    }

    fun setCurrentRoute(route: String) {
        if (route.isBlank()) return
        setCustomKey("current_route", route)
    }

    fun setNetworkStatus(isOnline: Boolean) {
        setCustomKey("network_online", isOnline)
    }

    fun logBreadcrumb(message: String) {
        logBreadcrumb(message = message, domain = ErrorDomain.GENERAL)
    }

    fun logBreadcrumb(message: String, domain: ErrorDomain = ErrorDomain.GENERAL) {
        val sanitized = sanitizeDiagnosticText(message)
        if (sanitized.isBlank()) return
        val formatted = if (domain == ErrorDomain.GENERAL) sanitized else "[${domain.key}] $sanitized"
        backend.log(formatted)
        appendEvent(
            type = "BREADCRUMB",
            stage = "trace",
            message = formatted,
            domain = domain,
            severity = ErrorSeverity.INFO,
        )
    }

    fun setCustomKey(key: String, value: String) {
        val cleanKey = key.trim().take(MAX_KEY_LENGTH)
        if (cleanKey.isBlank()) return
        val cleanVal = sanitizeDiagnosticText(value, MAX_VALUE_LENGTH)
        pendingCustomKeys[cleanKey] = cleanVal
        backend.setCustomKey(cleanKey, cleanVal)
    }

    fun setCustomKey(key: String, value: Boolean) {
        val cleanKey = key.trim().take(MAX_KEY_LENGTH)
        if (cleanKey.isBlank()) return
        pendingCustomKeys[cleanKey] = value
        backend.setCustomKey(cleanKey, value)
    }

    fun setCustomKey(key: String, value: Int) {
        val cleanKey = key.trim().take(MAX_KEY_LENGTH)
        if (cleanKey.isBlank()) return
        pendingCustomKeys[cleanKey] = value
        backend.setCustomKey(cleanKey, value)
    }

    fun setCustomKey(key: String, value: Long) {
        val cleanKey = key.trim().take(MAX_KEY_LENGTH)
        if (cleanKey.isBlank()) return
        pendingCustomKeys[cleanKey] = value
        backend.setCustomKey(cleanKey, value)
    }

    fun setCustomKeys(keys: Map<String, String>) {
        keys.forEach { (k, v) -> setCustomKey(k, v) }
    }

    fun logWarning(
        domain: ErrorDomain,
        stage: String,
        message: String,
        throwable: Throwable? = null,
        extras: Map<String, String> = emptyMap(),
    ) {
        val sanitizedStage = stage.trim().take(MAX_KEY_LENGTH).ifBlank { "unknown" }
        val sanitizedMsg = sanitizeDiagnosticText(message)
        val sanitizedExtras = sanitizeExtras(extras)
        val detail = if (throwable != null) {
            "$sanitizedMsg (${throwable.javaClass.simpleName}: ${sanitizeDiagnosticText(throwable.message.orEmpty())})"
        } else {
            sanitizedMsg
        }
        runCatching { Log.w(TAG, "Warning [${domain.key}/$sanitizedStage]: $detail") }
        backend.setCustomKey("error_domain", domain.key)
        backend.setCustomKey("error_severity", ErrorSeverity.WARNING.key)
        backend.setCustomKey("error_stage", sanitizedStage)
        sanitizedExtras.forEach { (k, v) -> backend.setCustomKey(k, v) }
        backend.log("Warning[${domain.key}/$sanitizedStage]: $detail")
        appendEvent(
            type = "WARNING",
            stage = sanitizedStage,
            message = detail,
            stackTracePreview = throwable?.stackTraceToString()?.let { sanitizeDiagnosticText(it, MAX_STACK_PREVIEW) }.orEmpty(),
            domain = domain,
            severity = ErrorSeverity.WARNING,
            extras = sanitizedExtras,
        )
    }

    fun recordNonFatal(
        stage: String,
        throwable: Throwable,
        extras: Map<String, String> = emptyMap(),
    ) {
        reportError(
            domain = inferDomainFromStage(stage),
            stage = stage,
            throwable = throwable,
            extras = extras,
            severity = ErrorSeverity.ERROR,
            deduplicate = false,
        )
    }

    fun reportError(
        domain: ErrorDomain,
        stage: String,
        throwable: Throwable,
        extras: Map<String, String> = emptyMap(),
        severity: ErrorSeverity = ErrorSeverity.ERROR,
        deduplicate: Boolean = true,
    ) {
        if (throwable is CancellationException) return

        val sanitizedStage = stage.trim().take(MAX_KEY_LENGTH).ifBlank { "unknown" }
        val sanitizedMessage = sanitizeDiagnosticText(throwable.message.orEmpty())
        val sanitizedExtras = sanitizeExtras(extras)
        val stackPreview = sanitizeDiagnosticText(throwable.stackTraceToString(), MAX_STACK_PREVIEW)
        val errorSummary = "${throwable.javaClass.simpleName}: $sanitizedMessage"

        val now = clockMillis()
        val fingerprint = "${domain.key}|$sanitizedStage|${throwable.javaClass.name}|$sanitizedMessage"
        val isDuplicate = deduplicate && shouldSuppressDuplicate(fingerprint, now)

        if (isDuplicate) {
            runCatching { Log.w(TAG, "Suppressed duplicate error [${domain.key}/$sanitizedStage]: $errorSummary") }
            backend.log("Duplicate[${domain.key}/$sanitizedStage]: $errorSummary")
            appendEvent(
                type = "NON_FATAL",
                stage = sanitizedStage,
                message = errorSummary,
                stackTracePreview = stackPreview,
                domain = domain,
                severity = severity,
                extras = sanitizedExtras,
                suppressedAsDuplicate = true,
            )
            return
        }

        backend.setCustomKey("error_domain", domain.key)
        backend.setCustomKey("error_severity", severity.key)
        backend.setCustomKey("error_stage", sanitizedStage)
        backend.setCustomKey("last_lifecycle", WesalActivityLifecycleLogger.lastTransitionSummary)
        sanitizedExtras.forEach { (k, v) -> backend.setCustomKey(k, v) }
        backend.log("NonFatal[${domain.key}/$sanitizedStage]: $errorSummary")
        backend.recordException(throwable)

        runCatching { Log.e(TAG, "Recorded non-fatal [${domain.key}/$sanitizedStage]: $errorSummary", throwable) }
        appendEvent(
            type = "NON_FATAL",
            stage = sanitizedStage,
            message = errorSummary,
            stackTracePreview = stackPreview,
            domain = domain,
            severity = severity,
            extras = sanitizedExtras,
            suppressedAsDuplicate = false,
        )
    }

    fun recordFatalContext(threadName: String, throwable: Throwable) {
        val cleanThread = threadName.trim().take(MAX_KEY_LENGTH).ifBlank { "unknown" }
        val sanitizedMessage = sanitizeDiagnosticText(throwable.message.orEmpty())
        val stackPreview = sanitizeDiagnosticText(throwable.stackTraceToString(), MAX_STACK_PREVIEW)

        backend.setCustomKey("error_domain", ErrorDomain.LIFECYCLE.key)
        backend.setCustomKey("error_severity", ErrorSeverity.FATAL.key)
        backend.setCustomKey("fatal_thread", cleanThread)
        backend.setCustomKey("last_lifecycle", WesalActivityLifecycleLogger.lastTransitionSummary)
        backend.log("Uncaught[$cleanThread]: ${throwable.javaClass.simpleName}: $sanitizedMessage")
        backend.sendUnsentReports()

        appendEvent(
            type = "FATAL_CONTEXT",
            stage = "uncaught_exception",
            message = "thread=$cleanThread ${throwable.javaClass.simpleName}: $sanitizedMessage",
            stackTracePreview = stackPreview,
            domain = ErrorDomain.LIFECYCLE,
            severity = ErrorSeverity.FATAL,
        )
    }

    fun coroutineExceptionHandler(
        domain: ErrorDomain,
        stage: String,
        onUnhandled: ((Throwable) -> Unit)? = null,
    ): CoroutineExceptionHandler = CoroutineExceptionHandler { _, throwable ->
        if (throwable !is CancellationException) {
            reportError(domain = domain, stage = stage, throwable = throwable)
            onUnhandled?.invoke(throwable)
        }
    }

    fun flushUnsentReports() {
        backend.sendUnsentReports()
    }

    fun recentEvents(): List<CrashlyticsRecordedEvent> = synchronized(lock) {
        recordedEvents.toList()
    }

    fun clearEventsForTest() {
        synchronized(lock) {
            recordedEvents.clear()
        }
        recentFingerprints.clear()
    }

    internal fun sanitizeDiagnosticText(raw: String, maxLength: Int = MAX_MESSAGE_LENGTH): String {
        if (raw.isEmpty()) return ""
        val cleaned = raw
            .replace(QUERY_SECRET_REGEX, "?<redacted>")
            .replace(BEARER_TOKEN_REGEX, "Bearer <redacted>")
            .replace(EMAIL_REGEX, "<redacted_email>")
            .trim()
        return if (cleaned.length <= maxLength) cleaned else cleaned.take(maxLength)
    }

    internal fun installTestHooks(
        testBackend: CrashlyticsBackend,
        testClock: () -> Long = { System.currentTimeMillis() },
    ) {
        backend = testBackend
        clockMillis = testClock
        eventsInitialized.set(false)
        crashlyticsConfigured.set(false)
        pendingCustomKeys.clear()
        clearEventsForTest()
    }

    internal fun resetDefaultHooksForTest() {
        backend = FirebaseCrashlyticsBackend { appContextRef }
        clockMillis = { System.currentTimeMillis() }
        eventsInitialized.set(false)
        crashlyticsConfigured.set(false)
        pendingCustomKeys.clear()
        currentUserId = ""
        clearEventsForTest()
    }

    private fun sanitizeExtras(extras: Map<String, String>): Map<String, String> =
        extras.entries
            .mapNotNull { (rawKey, rawVal) ->
                val cleanKey = rawKey.trim().take(MAX_KEY_LENGTH)
                if (cleanKey.isBlank()) null
                else cleanKey to sanitizeDiagnosticText(rawVal, MAX_VALUE_LENGTH)
            }
            .toMap()

    private fun shouldSuppressDuplicate(fingerprint: String, nowMs: Long): Boolean {
        val previous = recentFingerprints[fingerprint]
        if (previous != null && (nowMs - previous) < DEFAULT_DEDUP_WINDOW_MS) {
            return true
        }
        recentFingerprints[fingerprint] = nowMs
        if (recentFingerprints.size > 128) {
            recentFingerprints.entries.removeIf { (_, ts) -> (nowMs - ts) >= DEFAULT_DEDUP_WINDOW_MS }
        }
        return false
    }

    private fun flushPendingStateToBackend() {
        val uid = currentUserId
        if (uid.isNotBlank()) {
            backend.setUserId(uid)
        }
        pendingCustomKeys.forEach { (key, value) ->
            when (value) {
                is String -> backend.setCustomKey(key, value)
                is Boolean -> backend.setCustomKey(key, value)
                is Int -> backend.setCustomKey(key, value)
                is Long -> backend.setCustomKey(key, value)
            }
        }
    }

    private fun inferDomainFromStage(stage: String): ErrorDomain {
        val lower = stage.lowercase()
        return when {
            lower.startsWith("firestore") -> ErrorDomain.FIRESTORE
            lower.contains("auth") || lower.contains("google_sign") -> ErrorDomain.AUTH
            lower.contains("storage") || lower.contains("supabase") -> ErrorDomain.STORAGE
            lower.contains("ai_") -> ErrorDomain.AI
            lower.contains("webrtc") -> ErrorDomain.WEBRTC
            lower.contains("worker") -> ErrorDomain.WORKER
            lower.contains("fcm") || lower.contains("notif") -> ErrorDomain.NOTIFICATION
            lower.contains("app_check") || lower.contains("apk") -> ErrorDomain.SYSTEM
            lower.contains("agsl") || lower.contains("compose") || lower.contains("ui") -> ErrorDomain.UI
            else -> ErrorDomain.GENERAL
        }
    }

    private fun appendEvent(
        type: String,
        stage: String,
        message: String,
        stackTracePreview: String = "",
        domain: ErrorDomain = ErrorDomain.GENERAL,
        severity: ErrorSeverity = ErrorSeverity.INFO,
        extras: Map<String, String> = emptyMap(),
        suppressedAsDuplicate: Boolean = false,
    ) {
        synchronized(lock) {
            if (recordedEvents.size >= MAX_EVENTS) recordedEvents.removeFirst()
            recordedEvents.addLast(
                CrashlyticsRecordedEvent(
                    timestampMs = clockMillis(),
                    type = type,
                    stage = stage,
                    message = message,
                    stackTracePreview = stackTracePreview,
                    domain = domain,
                    severity = severity,
                    extras = extras,
                    suppressedAsDuplicate = suppressedAsDuplicate,
                )
            )
        }
    }
}
