package com.example.data.network

import android.content.Context
import com.example.R
import com.example.core.i18n.AppLocaleHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import okhttp3.ConnectionPool
import okhttp3.ConnectionSpec
import okhttp3.Dispatcher
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import kotlin.math.min
import kotlin.random.Random

/**
 * Classification of networking failures used to decide retry eligibility
 * and drive safe bilingual user error mapping without exposing raw internals.
 */
enum class NetworkErrorKind(val retryable: Boolean) {
    CANCELLED(false),
    SSL_TLS(false),
    DNS(true),
    TIMEOUT(true),
    OFFLINE(true),
    AUTH(false),
    RATE_LIMIT(true),
    SERVER(true),
    CLIENT(false),
    UNKNOWN(false),
}

/**
 * Shared OkHttp networking foundation for Wesal backend calls (Supabase Storage,
 * Edge Functions `media-gate` and `turn-ice`).
 *
 * Security notes:
 * - Enforces [ConnectionSpec.MODERN_TLS] on all production clients; never disables
 *   certificate validation or hostname verification.
 * - Never claims transport TLS is end-to-end encryption (E2EE).
 */
object WesalHttpClients {
    const val HEADER_IDEMPOTENCY_KEY = "X-Idempotency-Key"
    const val DEFAULT_MAX_RETRIES = 2
    const val DEFAULT_INITIAL_BACKOFF_MS = 350L
    const val DEFAULT_MAX_BACKOFF_MS = 4_000L

    private val sharedConnectionPool = ConnectionPool(
        maxIdleConnections = 8,
        keepAliveDuration = 5,
        timeUnit = TimeUnit.MINUTES,
    )

    private val sharedDispatcher = Dispatcher().apply {
        maxRequests = 32
        maxRequestsPerHost = 12
    }

    /**
     * Base client enforcing modern TLS and sharing the pooled connections and dispatcher.
     */
    private val baseClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectionPool(sharedConnectionPool)
            .dispatcher(sharedDispatcher)
            .connectionSpecs(listOf(ConnectionSpec.MODERN_TLS))
            .protocols(listOf(Protocol.HTTP_2, Protocol.HTTP_1_1))
            .retryOnConnectionFailure(true)
            .followRedirects(false)
            .followSslRedirects(false)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .callTimeout(40, TimeUnit.SECONDS)
            .build()
    }

    /**
     * Short-timeout pooled client for Edge Function control calls (`turn-ice`, `media-gate` metadata).
     */
    val edgeControlClient: OkHttpClient by lazy {
        baseClient.newBuilder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .callTimeout(25, TimeUnit.SECONDS)
            .build()
    }

    /**
     * Extended-timeout pooled client for large media uploads/downloads against signed URLs.
     */
    val mediaTransferClient: OkHttpClient by lazy {
        baseClient.newBuilder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(120, TimeUnit.SECONDS)
            .callTimeout(180, TimeUnit.SECONDS)
            .build()
    }

    /**
     * Returns the strict [ConnectionSpec.MODERN_TLS] client in production.
     * Cleartext is enabled ONLY when [allowHttpForTest] is explicitly true for loopback unit tests.
     */
    internal fun edgeControlClientFor(allowHttpForTest: Boolean): OkHttpClient =
        if (!allowHttpForTest) {
            edgeControlClient
        } else {
            edgeControlClient.newBuilder()
                .connectionSpecs(listOf(ConnectionSpec.MODERN_TLS, ConnectionSpec.CLEARTEXT))
                .build()
        }

    /**
     * Returns the strict [ConnectionSpec.MODERN_TLS] media client in production.
     * Cleartext is enabled ONLY when [allowHttpForTest] is explicitly true for loopback unit tests.
     */
    internal fun mediaTransferClientFor(allowHttpForTest: Boolean): OkHttpClient =
        if (!allowHttpForTest) {
            mediaTransferClient
        } else {
            mediaTransferClient.newBuilder()
                .connectionSpecs(listOf(ConnectionSpec.MODERN_TLS, ConnectionSpec.CLEARTEXT))
                .build()
        }

    fun isRetryableHttpCode(code: Int): Boolean =
        code == 408 || code == 429 || code in 500..599

    fun classifyNetworkError(throwable: Throwable?, httpCode: Int? = null): NetworkErrorKind {
        if (throwable != null) {
            val chain = generateSequence(throwable) { it.cause }.toList()
            if (chain.any { it is CancellationException }) return NetworkErrorKind.CANCELLED
            // TLS/certificate failures must NEVER be downgraded or retried blindly.
            if (chain.any { it is SSLException }) return NetworkErrorKind.SSL_TLS
            if (chain.any { it is UnknownHostException }) return NetworkErrorKind.DNS
            if (chain.any { it is SocketTimeoutException }) return NetworkErrorKind.TIMEOUT
            if (chain.any { it is ConnectException }) return NetworkErrorKind.OFFLINE
        }
        return when (httpCode) {
            401, 403 -> NetworkErrorKind.AUTH
            429 -> NetworkErrorKind.RATE_LIMIT
            408 -> NetworkErrorKind.TIMEOUT
            in 500..599 -> NetworkErrorKind.SERVER
            in 400..499 -> NetworkErrorKind.CLIENT
            else -> if (throwable is IOException) NetworkErrorKind.OFFLINE else NetworkErrorKind.UNKNOWN
        }
    }

    fun isRetryableFailure(throwable: Throwable?, httpCode: Int? = null): Boolean =
        classifyNetworkError(throwable, httpCode).retryable

    fun formatLocalizedNetworkError(context: Context, kind: NetworkErrorKind): String {
        val localized = AppLocaleHelper.localizedContext(context)
        val resId = when (kind) {
            NetworkErrorKind.OFFLINE -> R.string.err_network_offline
            NetworkErrorKind.DNS -> R.string.err_network_dns
            NetworkErrorKind.TIMEOUT -> R.string.err_network_timeout
            NetworkErrorKind.AUTH -> R.string.err_network_auth
            NetworkErrorKind.RATE_LIMIT -> R.string.err_network_rate_limit
            NetworkErrorKind.SERVER -> R.string.err_network_server
            NetworkErrorKind.SSL_TLS -> R.string.err_network_ssl
            NetworkErrorKind.CLIENT -> R.string.err_network_client
            NetworkErrorKind.CANCELLED, NetworkErrorKind.UNKNOWN -> R.string.err_network_unknown
        }
        return localized.getString(resId)
    }

    fun formatLocalizedNetworkError(
        context: Context,
        throwable: Throwable?,
        httpCode: Int? = null,
    ): String = formatLocalizedNetworkError(context, classifyNetworkError(throwable, httpCode))

    /**
     * Computes bounded exponential backoff with optional jitter.
     */
    fun computeBackoffDelayMillis(
        attemptIndex: Int,
        initialDelayMs: Long = DEFAULT_INITIAL_BACKOFF_MS,
        maxDelayMs: Long = DEFAULT_MAX_BACKOFF_MS,
        jitterRatio: Double = 0.2,
        randomDouble: () -> Double = { Random.nextDouble() },
    ): Long {
        val clampedAttempt = attemptIndex.coerceIn(0, 8)
        val raw = min(initialDelayMs * (1L shl clampedAttempt), maxDelayMs)
        val boundedJitter = jitterRatio.coerceIn(0.0, 0.5)
        if (boundedJitter == 0.0) return raw
        val offset = ((randomDouble().coerceIn(0.0, 1.0) * 2.0) - 1.0) * boundedJitter
        return (raw * (1.0 + offset)).toLong().coerceIn(1L, maxDelayMs)
    }

    /**
     * Executes an idempotent network operation with bounded retries and exponential backoff.
     * Immediately propagates [CancellationException] and never retries TLS/auth/client errors.
     */
    suspend fun <T> executeWithBackoff(
        maxRetries: Int = DEFAULT_MAX_RETRIES,
        initialDelayMs: Long = DEFAULT_INITIAL_BACKOFF_MS,
        maxDelayMs: Long = DEFAULT_MAX_BACKOFF_MS,
        shouldRetryResult: (T) -> Boolean = { false },
        shouldRetryException: (Throwable) -> Boolean = { isRetryableFailure(it) },
        sleeper: suspend (Long) -> Unit = { delay(it) },
        block: suspend (attempt: Int) -> T,
    ): T {
        val safeMaxRetries = maxRetries.coerceIn(0, 5)
        var attempt = 0
        while (true) {
            try {
                val result = block(attempt)
                if (attempt < safeMaxRetries && shouldRetryResult(result)) {
                    sleeper(computeBackoffDelayMillis(attempt, initialDelayMs, maxDelayMs))
                    attempt++
                    continue
                }
                return result
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                if (attempt >= safeMaxRetries || !shouldRetryException(t)) {
                    throw t
                }
                sleeper(computeBackoffDelayMillis(attempt, initialDelayMs, maxDelayMs))
                attempt++
            }
        }
    }

    /**
     * Sanitizes an idempotency key so only safe ASCII header characters are transmitted.
     */
    fun sanitizeIdempotencyKey(raw: String?): String? {
        val cleaned = raw?.trim().orEmpty()
            .filter { it.isLetterOrDigit() || it == '-' || it == '_' || it == ':' }
            .take(96)
        return cleaned.takeIf { it.isNotEmpty() }
    }

    private val TRUSTED_IMAGE_EXACT_HOSTS = setOf(
        "firebasestorage.googleapis.com",
        "storage.googleapis.com",
        "tile.openstreetmap.org",
    )

    private val TRUSTED_IMAGE_ROOT_DOMAINS = setOf(
        "googleusercontent.com",
        "ggpht.com",
        "supabase.co",
        "supabase.in",
    )

    fun isAllowedRemoteUrl(
        rawUrl: String?,
        allowedExactHosts: Set<String> = emptySet(),
        allowedRootDomains: Set<String> = emptySet(),
        allowLoopbackHttp: Boolean = false,
    ): Boolean {
        val trimmed = rawUrl?.trim().orEmpty()
        if (trimmed.isEmpty() || trimmed.length > 2048) return false
        val parsed = trimmed.toHttpUrlOrNull() ?: return false
        if (parsed.username.isNotEmpty() || parsed.password.isNotEmpty()) return false
        val host = parsed.host.lowercase()
        if (host.isEmpty()) return false

        val isLoopback = host == "127.0.0.1" || host == "localhost"
        when (parsed.scheme.lowercase()) {
            "https" -> Unit
            "http" -> if (!allowLoopbackHttp || !isLoopback) return false
            else -> return false
        }

        val normalizedExact = allowedExactHosts.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
        if (host in normalizedExact) return true
        return allowedRootDomains.any { root ->
            val cleanRoot = root.trim().lowercase().trimStart('.')
            cleanRoot.isNotEmpty() && (host == cleanRoot || host.endsWith(".$cleanRoot"))
        }
    }

    fun isAllowedSupabaseMediaUrl(
        rawUrl: String?,
        configuredBaseUrl: String?,
        allowHttpForTest: Boolean = false,
    ): Boolean {
        val baseHost = configuredBaseUrl?.trim()?.toHttpUrlOrNull()?.host?.lowercase()?.takeIf { it.isNotEmpty() }
            ?: return false
        val baseScheme = configuredBaseUrl.trim().toHttpUrlOrNull()?.scheme?.lowercase() ?: return false
        val allowLoopback = allowHttpForTest && baseScheme == "http" && (baseHost == "127.0.0.1" || baseHost == "localhost")
        return isAllowedRemoteUrl(
            rawUrl = rawUrl,
            allowedExactHosts = setOf(baseHost),
            allowedRootDomains = emptySet(),
            allowLoopbackHttp = allowLoopback,
        )
    }

    fun isAllowedTrustedRemoteImageUrl(
        rawUrl: String?,
        configuredSupabaseBaseUrl: String?,
    ): Boolean {
        val configuredHost = configuredSupabaseBaseUrl?.trim()?.toHttpUrlOrNull()?.host?.lowercase()
        val exactHosts = if (configuredHost.isNullOrBlank()) {
            TRUSTED_IMAGE_EXACT_HOSTS
        } else {
            TRUSTED_IMAGE_EXACT_HOSTS + configuredHost
        }
        return isAllowedRemoteUrl(
            rawUrl = rawUrl,
            allowedExactHosts = exactHosts,
            allowedRootDomains = TRUSTED_IMAGE_ROOT_DOMAINS,
            allowLoopbackHttp = false,
        )
    }

    fun imageLoaderClient(configuredSupabaseBaseUrl: String?): OkHttpClient {
        return edgeControlClient.newBuilder()
            .addInterceptor(Interceptor { chain ->
                val req = chain.request()
                val urlStr = req.url.toString()
                if (!isAllowedTrustedRemoteImageUrl(urlStr, configuredSupabaseBaseUrl)) {
                    return@Interceptor Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(403)
                        .message("Blocked untrusted remote image host")
                        .body("Blocked untrusted remote image host".toResponseBody("text/plain".toMediaType()))
                        .build()
                }
                chain.proceed(req)
            })
            .build()
    }
}
