package com.example.data.media

import com.example.BuildConfig
import com.example.core.error.WesalErrorMapper
import com.example.data.network.WesalHttpClients
import com.example.lifecycle.ErrorDomain
import com.example.lifecycle.WesalCrashlytics
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.BufferedSink
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class SupabaseStorageConfig(
    val baseUrl: String,
    val anonKey: String,
    val allowHttpForTest: Boolean = false,
) {
    val normalizedBaseUrl: String
        get() = baseUrl.trim().trimEnd('/')

    fun isConfigured(): Boolean {
        val url = normalizedBaseUrl
        val key = anonKey.trim()
        if (url.isBlank() || key.isBlank()) return false
        if (url.endsWith("_DEFAULT_VALUE") || key.endsWith("_DEFAULT_VALUE")) return false
        val parsed = url.toHttpUrlOrNull() ?: return false
        if (parsed.username.isNotEmpty() || parsed.password.isNotEmpty() || parsed.host.isBlank()) return false
        val host = parsed.host.lowercase()
        return parsed.scheme.equals("https", ignoreCase = true) ||
            (allowHttpForTest && parsed.scheme.equals("http", ignoreCase = true) && (host == "127.0.0.1" || host == "localhost"))
    }

    fun mediaGateUrl(): String = "$normalizedBaseUrl/functions/v1/media-gate"

    companion object {
        fun fromBuildConfig(): SupabaseStorageConfig = SupabaseStorageConfig(
            baseUrl = BuildConfig.SUPABASE_URL,
            anonKey = BuildConfig.SUPABASE_ANON_KEY,
            allowHttpForTest = false,
        )
    }
}

sealed class SupabaseStorageException(
    message: String,
    val httpCode: Int? = null,
    cause: Throwable? = null,
) : Exception(message, cause)

class SupabaseConfigurationException(
    message: String,
    cause: Throwable? = null,
) : SupabaseStorageException(message, null, cause)

class SupabaseAccessDeniedException(
    httpCode: Int,
    message: String,
    cause: Throwable? = null,
) : SupabaseStorageException(message, httpCode, cause)

class SupabaseBadRequestException(
    httpCode: Int,
    message: String,
    cause: Throwable? = null,
) : SupabaseStorageException(message, httpCode, cause)

class SupabaseNetworkException(
    httpCode: Int? = null,
    message: String,
    cause: Throwable? = null,
) : SupabaseStorageException(message, httpCode, cause)

data class SupabaseUploadResult(
    val mediaUrl: String,
    val storagePath: String,
    val bucket: String,
    val fileSizeBytes: Long,
)

private data class CachedSignedUrl(
    val url: String,
    val expiresAtMs: Long,
)

private data class SignedUploadTicket(
    val signedUrl: String,
    val bucket: String,
    val normalizedPath: String,
    val publicUrl: String?,
)

class SupabaseStorageRepository(
    private val configProvider: () -> SupabaseStorageConfig = { SupabaseStorageConfig.fromBuildConfig() },
    private val okHttpClient: OkHttpClient = defaultOkHttpClient(),
    private val firebaseTokenProvider: suspend (forceRefresh: Boolean) -> String = defaultFirebaseTokenProvider(),
    private val currentUidProvider: () -> String? = { runCatching { Firebase.auth.currentUser?.uid }.getOrNull() },
    private val clockMillis: () -> Long = { System.currentTimeMillis() },
) {
    private val signedDownloadCache = ConcurrentHashMap<Pair<String, String>, CachedSignedUrl>()
    private val signedDownloadCacheLock = Any()
    private val activeCalls = ConcurrentHashMap<String, Call>()
    private val cancelledOperations = ConcurrentHashMap.newKeySet<String>()

    internal fun signedDownloadCacheSizeForTest(): Int = signedDownloadCache.size

    fun isConfigured(): Boolean = configProvider().isConfigured()

    fun clearSessionCaches() {
        signedDownloadCache.clear()
        val pending = activeCalls.keys.toList()
        pending.forEach { key ->
            cancelledOperations.add(key)
            activeCalls.remove(key)?.cancel()
        }
    }

    fun cancelTransfer(operationId: String) {
        if (operationId.isBlank()) return
        cancelledOperations.add(operationId)
        activeCalls.remove(operationId)?.cancel()
    }

    private fun requireConfig(): SupabaseStorageConfig {
        val cfg = configProvider()
        if (!cfg.isConfigured()) {
            throw SupabaseConfigurationException(
                "التخزين السحابي (Supabase) غير مهيّأ بعد. أضف SUPABASE_URL و SUPABASE_ANON_KEY في لوحة الأسرار (Secrets)."
            )
        }
        return cfg
    }

    suspend fun uploadFile(
        storagePath: String,
        file: File,
        contentType: String,
        durationMs: Long? = null,
        operationId: String? = null,
        onProgress: (bytesUploaded: Long, totalBytes: Long) -> Unit = { _, _ -> },
        onPhaseChange: (UploadPhase) -> Unit = {},
        chatId: String? = null,
        messageId: String? = null,
    ): Result<SupabaseUploadResult> = withContext(Dispatchers.IO) {
        if (!operationId.isNullOrBlank()) {
            cancelledOperations.remove(operationId)
        }
        try {
            if (!file.exists() || file.length() <= 0L) {
                return@withContext Result.failure(
                    SupabaseBadRequestException(400, "الملف المحلي غير موجود أو فارغ")
                )
            }
            val cfg = requireConfig()
            val cleanPath = normalizeAndValidatePath(storagePath)
            val uid = currentUidProvider()?.takeIf { it.isNotBlank() }
                ?: return@withContext Result.failure(
                    SupabaseAccessDeniedException(401, "يجب تسجيل الدخول بحساب Google أولاً.")
                )
            val totalBytes = file.length()

            onPhaseChange(UploadPhase.HANDSHAKE)
            val ticket = requestSignedUploadUrl(
                cfg = cfg,
                storagePath = cleanPath,
                contentType = contentType,
                fileSizeBytes = totalBytes,
                durationMs = durationMs,
                operationId = operationId,
                chatId = chatId,
                messageId = messageId,
            )

            if (!operationId.isNullOrBlank() && operationId in cancelledOperations) {
                throw CancellationException("تم إلغاء الرفع")
            }

            onPhaseChange(UploadPhase.UPLOADING)
            onProgress(0L, totalBytes)
            putFileToSignedUrl(
                signedUrl = ticket.signedUrl,
                file = file,
                contentType = contentType,
                operationId = operationId,
                onProgress = onProgress,
            )

            if (!operationId.isNullOrBlank() && operationId in cancelledOperations) {
                throw CancellationException("تم إلغاء الرفع")
            }

            onPhaseChange(UploadPhase.FINALIZING)
            val resolvedDownloadUrl = ticket.publicUrl?.takeIf { it.isNotBlank() }
                ?: fetchSignedDownloadUrlInternal(
                    cfg = cfg,
                    uid = uid,
                    storagePath = cleanPath,
                    forceRefresh = true,
                    operationId = operationId,
                    chatId = chatId,
                    messageId = messageId,
                )

            Result.success(
                SupabaseUploadResult(
                    mediaUrl = resolvedDownloadUrl,
                    storagePath = cleanPath,
                    bucket = ticket.bucket,
                    fileSizeBytes = totalBytes,
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            if (!operationId.isNullOrBlank() && operationId in cancelledOperations) {
                throw CancellationException("تم إلغاء الرفع", e)
            }
            val mapped = mapToStorageException(e)
            WesalCrashlytics.reportError(
                domain = ErrorDomain.STORAGE,
                stage = "storage_upload",
                throwable = mapped,
                extras = buildMap {
                    put("storage_path", storagePath.substringBefore('?').take(120))
                    (mapped as? SupabaseStorageException)?.httpCode?.let { put("http_code", it.toString()) }
                },
            )
            Result.failure(mapped)
        } finally {
            if (!operationId.isNullOrBlank()) {
                cancelledOperations.remove(operationId)
                activeCalls.remove(operationId)
            }
        }
    }

    suspend fun createSignedDownloadUrl(
        storagePath: String,
        forceRefresh: Boolean = false,
        chatId: String? = null,
        messageId: String? = null,
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val cfg = requireConfig()
            val cleanPath = normalizeAndValidatePath(storagePath)
            val uid = currentUidProvider()?.takeIf { it.isNotBlank() }
                ?: return@withContext Result.failure(
                    SupabaseAccessDeniedException(401, "يجب تسجيل الدخول بحساب Google أولاً.")
                )
            val url = fetchSignedDownloadUrlInternal(
                cfg = cfg,
                uid = uid,
                storagePath = cleanPath,
                forceRefresh = forceRefresh,
                chatId = chatId,
                messageId = messageId,
            )
            Result.success(url)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            val mapped = mapToStorageException(e)
            WesalCrashlytics.reportError(
                domain = ErrorDomain.STORAGE,
                stage = "storage_signed_url",
                throwable = mapped,
                extras = buildMap {
                    put("storage_path", storagePath.substringBefore('?').take(120))
                    (mapped as? SupabaseStorageException)?.httpCode?.let { put("http_code", it.toString()) }
                },
            )
            Result.failure(mapped)
        }
    }

    suspend fun downloadToFile(
        storagePath: String?,
        mediaUrl: String?,
        destFile: File,
        operationId: String? = null,
        chatId: String? = null,
        messageId: String? = null,
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            if (destFile.exists() && destFile.length() > 0L) {
                return@withContext Result.success(destFile)
            }
            destFile.parentFile?.mkdirs()

            var lastError: Throwable? = null
            val cfg = configProvider()
            val directUrl = mediaUrl?.trim()?.takeIf {
                WesalHttpClients.isAllowedSupabaseMediaUrl(
                    rawUrl = it,
                    configuredBaseUrl = cfg.normalizedBaseUrl,
                    allowHttpForTest = cfg.allowHttpForTest,
                )
            }
            if (directUrl != null) {
                try {
                    streamGetToFile(directUrl, destFile, operationId)
                    return@withContext Result.success(destFile)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    lastError = mapToStorageException(e)
                    // If expired signed URL (400/401/403/404) or transient URL issue, fall through to fresh signed download URL
                }
            }

            val cleanPath = storagePath?.trim()?.takeIf { it.isNotBlank() }
            if (cleanPath != null) {
                val freshUrl = createSignedDownloadUrl(
                    storagePath = cleanPath,
                    forceRefresh = true,
                    chatId = chatId,
                    messageId = messageId,
                ).getOrElse { err ->
                    throw (lastError ?: err)
                }
                streamGetToFile(freshUrl, destFile, operationId)
                return@withContext Result.success(destFile)
            }

            throw (lastError ?: SupabaseBadRequestException(404, "تعذر العثور على رابط التحميل"))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            val mapped = mapToStorageException(e)
            WesalCrashlytics.reportError(
                domain = ErrorDomain.STORAGE,
                stage = "storage_download",
                throwable = mapped,
                extras = buildMap {
                    put("storage_path", storagePath?.substringBefore('?')?.take(120) ?: "direct_url")
                    (mapped as? SupabaseStorageException)?.httpCode?.let { put("http_code", it.toString()) }
                },
            )
            Result.failure(mapped)
        }
    }

    suspend fun deleteObject(storagePath: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val cfg = requireConfig()
            val cleanPath = normalizeAndValidatePath(storagePath)
            val uid = currentUidProvider()?.takeIf { it.isNotBlank() }
                ?: return@withContext Result.failure(
                    SupabaseAccessDeniedException(401, "يجب تسجيل الدخول بحساب Google أولاً.")
                )
            val payload = JSONObject().apply {
                put("action", "delete")
                put("storagePath", cleanPath)
            }
            callMediaGate(cfg, payload)
            signedDownloadCache.remove(uid to cleanPath)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            val mapped = mapToStorageException(e)
            WesalCrashlytics.reportError(
                domain = ErrorDomain.STORAGE,
                stage = "storage_delete",
                throwable = mapped,
                extras = buildMap {
                    put("storage_path", storagePath.substringBefore('?').take(120))
                    (mapped as? SupabaseStorageException)?.httpCode?.let { put("http_code", it.toString()) }
                },
            )
            Result.failure(mapped)
        }
    }

    private suspend fun requestSignedUploadUrl(
        cfg: SupabaseStorageConfig,
        storagePath: String,
        contentType: String,
        fileSizeBytes: Long,
        durationMs: Long?,
        operationId: String? = null,
        chatId: String? = null,
        messageId: String? = null,
    ): SignedUploadTicket {
        val payload = JSONObject().apply {
            put("action", "sign-upload")
            put("storagePath", storagePath)
            put("contentType", contentType)
            put("fileSizeBytes", fileSizeBytes)
            if (durationMs != null && durationMs > 0L) {
                put("durationMs", durationMs)
            }
            if (!chatId.isNullOrBlank()) {
                put("chatId", chatId.trim())
            }
            if (!messageId.isNullOrBlank()) {
                put("messageId", messageId.trim())
            }
        }
        val json = callMediaGate(cfg, payload, operationId)
        val rawSignedUrl = json.optString("signedUrl").trim()
        if (rawSignedUrl.isBlank()) {
            throw SupabaseNetworkException(500, "تعذر الحصول على رابط الرفع الموقّع من الخادم")
        }
        val resolvedSignedUrl = resolveStorageUrl(cfg, rawSignedUrl)
        val publicUrl = json.optString("publicUrl").trim().takeIf { it.isNotBlank() && it != "null" }
            ?.let { resolveStorageUrl(cfg, it) }
        val bucket = json.optString("bucket").ifBlank { resolveBucketForPath(storagePath) }
        val normalized = json.optString("path").ifBlank { storagePath }
        return SignedUploadTicket(
            signedUrl = resolvedSignedUrl,
            bucket = bucket,
            normalizedPath = normalized,
            publicUrl = publicUrl,
        )
    }

    private suspend fun fetchSignedDownloadUrlInternal(
        cfg: SupabaseStorageConfig,
        uid: String,
        storagePath: String,
        forceRefresh: Boolean,
        chatId: String? = null,
        messageId: String? = null,
        operationId: String? = null,
    ): String {
        val cacheKey = uid to storagePath
        val now = clockMillis()
        if (!forceRefresh) {
            val cached = signedDownloadCache[cacheKey]
            if (cached != null && cached.expiresAtMs > now + 30_000L) {
                return cached.url
            }
        }

        val payload = JSONObject().apply {
            put("action", "sign-download")
            put("storagePath", storagePath)
            val cleanChatId = chatId?.trim()?.takeIf { it.isNotBlank() }
            val cleanMessageId = messageId?.trim()?.takeIf { it.isNotBlank() }
            if (cleanChatId != null && cleanMessageId != null) {
                put("chatId", cleanChatId)
                put("messageId", cleanMessageId)
            }
        }
        val json = callMediaGate(cfg, payload, operationId)
        val rawUrl = json.optString("signedUrl").trim()
        if (rawUrl.isBlank()) {
            throw SupabaseNetworkException(500, "تعذر الحصول على رابط التحميل الموقّع من الخادم")
        }
        val resolved = resolveStorageUrl(cfg, rawUrl)
        val ttlSeconds = json.optLong("expiresInSeconds", 3600L)
        val expiresAt = if (ttlSeconds <= 0L) {
            now + 6L * 60L * 60L * 1000L
        } else {
            now + (ttlSeconds * 1000L).coerceAtLeast(60_000L)
        }
        cacheSignedDownloadEntry(cacheKey, resolved, expiresAt, now)
        return resolved
    }

    private fun cacheSignedDownloadEntry(
        cacheKey: Pair<String, String>,
        resolvedUrl: String,
        expiresAt: Long,
        now: Long,
    ) {
        synchronized(signedDownloadCacheLock) {
            if (signedDownloadCache.size >= MAX_SIGNED_URL_CACHE_ENTRIES && !signedDownloadCache.containsKey(cacheKey)) {
                val expiredKeys = signedDownloadCache.entries
                    .filter { it.value.expiresAtMs <= now + 30_000L }
                    .map { it.key }
                expiredKeys.forEach { signedDownloadCache.remove(it) }
                if (signedDownloadCache.size >= MAX_SIGNED_URL_CACHE_ENTRIES) {
                    val toEvict = (signedDownloadCache.size - MAX_SIGNED_URL_CACHE_ENTRIES) + 1
                    signedDownloadCache.entries
                        .sortedBy { it.value.expiresAtMs }
                        .take(toEvict)
                        .forEach { signedDownloadCache.remove(it.key) }
                }
            }
            signedDownloadCache[cacheKey] = CachedSignedUrl(resolvedUrl, expiresAt)
        }
    }

    private suspend fun callMediaGate(
        cfg: SupabaseStorageConfig,
        payload: JSONObject,
        operationId: String? = null,
    ): JSONObject {
        val token = try {
            firebaseTokenProvider(false)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            throw SupabaseAccessDeniedException(401, "تعذر التحقق من جلسة Firebase الحالية", e)
        }
        if (token.isBlank()) {
            throw SupabaseAccessDeniedException(401, "جلسة تسجيل الدخول منتهية، يرجى إعادة تسجيل الدخول")
        }

        suspend fun postWithRetry(bearerToken: String): Pair<Int, String> =
            WesalHttpClients.executeWithBackoff(
                maxRetries = 2,
                shouldRetryResult = { (code, _) -> WesalHttpClients.isRetryableHttpCode(code) },
            ) {
                executeGatePost(cfg, bearerToken, payload, operationId)
            }

        var response = postWithRetry(token)
        if (response.first == 401) {
            val refreshedToken = runCatching { firebaseTokenProvider(true) }.getOrNull()
            if (!refreshedToken.isNullOrBlank() && refreshedToken != token) {
                response = postWithRetry(refreshedToken)
            }
        }

        val (code, bodyStr) = response
        val json = runCatching { JSONObject(bodyStr) }.getOrNull()
        val serverMsg = json?.optString("error")?.takeIf { it.isNotBlank() }
            ?: json?.optString("message")?.takeIf { it.isNotBlank() }

        if (code in 200..299 && json != null) {
            return json
        }
        throw when (code) {
            401, 403 -> SupabaseAccessDeniedException(
                httpCode = code,
                message = serverMsg ?: "لا توجد صلاحية للوصول إلى هذا الملف السحابي",
            )
            400, 404, 413, 415 -> SupabaseBadRequestException(
                httpCode = code,
                message = when {
                    code == 404 && (bodyStr.contains("NOT_FOUND") || bodyStr.contains("Function", ignoreCase = true)) ->
                        "دالة الحماية media-gate غير منشورة على مشروع Supabase بعد"
                    code == 404 ->
                        serverMsg ?: "الملف المطلوب غير موجود في التخزين السحابي"
                    code == 413 -> "حجم الملف يتجاوز الحد الأقصى المسموح به"
                    else -> serverMsg ?: "طلب غير صالح للتخزين السحابي ($code)"
                },
            )
            408, 429, in 500..599 -> SupabaseNetworkException(
                httpCode = code,
                message = serverMsg ?: "خطأ مؤقت في خدمة التخزين السحابي ($code)، ستُعاد المحاولة",
            )
            else -> SupabaseNetworkException(
                httpCode = code,
                message = serverMsg ?: "تعذر إتمام عملية التخزين السحابي ($code)",
            )
        }
    }

    private suspend fun executeGatePost(
        cfg: SupabaseStorageConfig,
        firebaseToken: String,
        payload: JSONObject,
        operationId: String? = null,
    ): Pair<Int, String> {
        val body = payload.toString().toRequestBody("application/json; charset=utf-8".toMediaTypeOrNull())
        val anonKey = cfg.anonKey.trim()
        val reqBuilder = Request.Builder()
            .url(cfg.mediaGateUrl())
            .header("apikey", anonKey)
            .header("X-Firebase-Auth", "Bearer $firebaseToken")
            .header("Content-Type", "application/json")
            .post(body)
        WesalHttpClients.sanitizeIdempotencyKey(operationId)?.let { idempKey ->
            reqBuilder.header(WesalHttpClients.HEADER_IDEMPOTENCY_KEY, idempKey)
        }
        if (!anonKey.startsWith("sb_publishable_")) {
            reqBuilder.header("Authorization", "Bearer $anonKey")
        }
        val req = reqBuilder.build()
        val call = clientFor(req.url.toString()).newCall(req)
        if (!operationId.isNullOrBlank()) {
            if (operationId in cancelledOperations) {
                call.cancel()
                throw CancellationException("تم إلغاء الطلب")
            }
            activeCalls[operationId] = call
        }
        return try {
            executeCallCancellable(call).use { resp ->
                val respBody = resp.body?.string().orEmpty()
                resp.code to respBody
            }
        } finally {
            if (!operationId.isNullOrBlank()) {
                activeCalls.remove(operationId)
            }
        }
    }

    private suspend fun putFileToSignedUrl(
        signedUrl: String,
        file: File,
        contentType: String,
        operationId: String?,
        onProgress: (bytesUploaded: Long, totalBytes: Long) -> Unit,
    ) {
        val total = file.length().coerceAtLeast(1L)
        val body = ProgressFileRequestBody(
            file = file,
            contentType = contentType,
            onProgress = { uploaded -> onProgress(uploaded, total) },
        )
        val req = Request.Builder()
            .url(signedUrl)
            .header("Content-Type", contentType)
            .header("x-upsert", "true")
            .put(body)
            .build()
        val call = clientFor(signedUrl).newCall(req)
        if (!operationId.isNullOrBlank()) {
            if (operationId in cancelledOperations) {
                call.cancel()
                throw CancellationException("تم إلغاء الرفع")
            }
            activeCalls[operationId] = call
        }
        try {
            executeCallCancellable(call).use { resp ->
                if (!resp.isSuccessful) {
                    val errBody = resp.body?.string().orEmpty()
                    val code = resp.code
                    throw when (code) {
                        401, 403 -> SupabaseAccessDeniedException(code, "انتهت صلاحية رابط الرفع أو رُفض الوصول ($code)")
                        400, 404, 413, 415 -> SupabaseBadRequestException(code, errBody.ifBlank { "رفض الخادم رفع الملف ($code)" })
                        else -> SupabaseNetworkException(code, "تعذر رفع الملف إلى التخزين ($code)")
                    }
                }
            }
        } finally {
            if (!operationId.isNullOrBlank()) {
                activeCalls.remove(operationId)
            }
        }
    }

    private suspend fun streamGetToFile(
        url: String,
        destFile: File,
        operationId: String?,
    ) {
        val tmp = File(destFile.parentFile, "${destFile.name}.${System.nanoTime()}.tmp")
        val req = Request.Builder().url(url).get().build()
        val call = clientFor(url).newCall(req)
        if (!operationId.isNullOrBlank()) {
            activeCalls[operationId] = call
        }
        try {
            executeCallCancellable(call).use { resp ->
                if (!resp.isSuccessful) {
                    val code = resp.code
                    throw when (code) {
                        401, 403 -> SupabaseAccessDeniedException(code, "انتهت صلاحية رابط التنزيل أو لا تملك صلاحية الوصول")
                        400, 404 -> SupabaseBadRequestException(code, "الملف غير موجود أو انتهى الرابط")
                        else -> SupabaseNetworkException(code, "تعذر تنزيل الملف ($code)")
                    }
                }
                val body = resp.body ?: throw SupabaseNetworkException(500, "استجابة تنزيل فارغة")
                body.byteStream().use { input ->
                    FileOutputStream(tmp).use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var zeroReadCount = 0
                        while (true) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            if (read == 0) {
                                zeroReadCount++
                                if (zeroReadCount > 32) {
                                    throw IOException("Download stream stalled returning 0 bytes")
                                }
                                continue
                            }
                            zeroReadCount = 0
                            output.write(buffer, 0, read)
                        }
                        output.flush()
                    }
                }
            }
            if (!tmp.exists() || tmp.length() <= 0L) {
                runCatching { tmp.delete() }
                throw SupabaseNetworkException(null, "فشل حفظ الملف الذي تم تنزيله")
            }
            MediaCompressor.safeReplaceFile(tmp, destFile).getOrElse { err ->
                runCatching { tmp.delete() }
                throw err
            }
        } catch (t: Throwable) {
            runCatching { tmp.delete() }
            throw t
        } finally {
            if (!operationId.isNullOrBlank()) {
                activeCalls.remove(operationId)
            }
        }
    }

    private suspend fun executeCallCancellable(call: Call): Response =
        suspendCancellableCoroutine { cont ->
            cont.invokeOnCancellation {
                runCatching { call.cancel() }
            }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isCancelled || call.isCanceled()) {
                        if (cont.isActive) {
                            cont.resumeWithException(CancellationException("تم إلغاء الطلب", e))
                        }
                    } else if (cont.isActive) {
                        cont.resumeWithException(e)
                    }
                }

                override fun onResponse(call: Call, response: Response) {
                    if (cont.isActive) {
                        cont.resume(response)
                    } else {
                        response.close()
                    }
                }
            })
        }

    private fun resolveStorageUrl(cfg: SupabaseStorageConfig, rawUrl: String): String {
        val trimmed = rawUrl.trim()
        val candidate = if (trimmed.startsWith("https://", ignoreCase = true) ||
            trimmed.startsWith("http://", ignoreCase = true)
        ) {
            trimmed
        } else {
            val base = cfg.normalizedBaseUrl
            when {
                trimmed.startsWith("/storage/v1") -> "$base$trimmed"
                trimmed.startsWith("/") -> "$base/storage/v1$trimmed"
                else -> "$base/storage/v1/$trimmed"
            }
        }
        if (!WesalHttpClients.isAllowedSupabaseMediaUrl(candidate, cfg.normalizedBaseUrl, cfg.allowHttpForTest)) {
            throw SupabaseAccessDeniedException(403, "رابط التخزين السحابي غير موثوق أو خارج النطاق المصرّح به")
        }
        return candidate
    }

    private fun clientFor(url: String): OkHttpClient {
        if (okHttpClient !== WesalHttpClients.mediaTransferClient) return okHttpClient
        val allowLoopbackHttp = configProvider().allowHttpForTest &&
            (url.startsWith("http://127.0.0.1") || url.startsWith("http://localhost"))
        return WesalHttpClients.mediaTransferClientFor(allowLoopbackHttp)
    }

    private fun mapToStorageException(error: Throwable): Throwable {
        if (error is CancellationException || error is SupabaseStorageException) return error
        val mapped = WesalErrorMapper.map(
            error = error,
            fallbackAr = "تعذر إتمام عملية التخزين السحابي",
        )
        return if (mapped.isSecurityFailure) {
            SupabaseAccessDeniedException(403, mapped.messageAr, error)
        } else {
            SupabaseNetworkException(null, mapped.messageAr, error)
        }
    }

    private class ProgressFileRequestBody(
        private val file: File,
        private val contentType: String,
        private val onProgress: (bytesTransferred: Long) -> Unit,
    ) : RequestBody() {
        override fun contentType() = contentType.toMediaTypeOrNull()

        override fun contentLength(): Long = file.length()

        override fun writeTo(sink: BufferedSink) {
            val buffer = ByteArray(16 * 1024)
            var uploaded = 0L
            var lastReported = -1L
            val total = contentLength().coerceAtLeast(0L)
            file.inputStream().use { input ->
                var zeroReadCount = 0
                while (true) {
                    val read = input.read(buffer)
                    if (read == -1) break
                    if (read == 0) {
                        zeroReadCount++
                        if (zeroReadCount > 32) {
                            throw IOException("Upload source stream stalled returning 0 bytes")
                        }
                        continue
                    }
                    zeroReadCount = 0
                    sink.write(buffer, 0, read)
                    uploaded += read
                    if (lastReported < 0L || uploaded == total || uploaded - lastReported >= 24 * 1024L) {
                        lastReported = uploaded
                        onProgress(uploaded)
                    }
                }
                sink.flush()
                if (uploaded > lastReported) {
                    onProgress(uploaded)
                }
            }
        }
    }

    companion object {
        internal const val MAX_SIGNED_URL_CACHE_ENTRIES = 250
        const val BUCKET_VOICE = "wesal-voice"
        const val BUCKET_CHAT_MEDIA = "wesal-chat-media"
        const val BUCKET_STATUSES = "wesal-statuses"
        const val BUCKET_AVATARS = "wesal-avatars"

        @Volatile
        private var sharedInstance: SupabaseStorageRepository? = null

        fun getInstance(): SupabaseStorageRepository {
            return sharedInstance ?: synchronized(this) {
                sharedInstance ?: SupabaseStorageRepository().also { sharedInstance = it }
            }
        }

        fun resolveBucketForPath(storagePath: String): String {
            val clean = storagePath.trim().trimStart('/')
            return when {
                clean.startsWith("voice_messages/") -> BUCKET_VOICE
                clean.startsWith("chat_media/") || clean.startsWith("chats/") -> BUCKET_CHAT_MEDIA
                clean.startsWith("statuses/") -> BUCKET_STATUSES
                clean.startsWith("avatars/") -> BUCKET_AVATARS
                else -> throw SupabaseBadRequestException(400, "مسار تخزين غير صالح: $clean")
            }
        }

        fun normalizeAndValidatePath(rawPath: String): String {
            val clean = rawPath.trim().trimStart('/')
            if (clean.isBlank() || clean.length > 300 || clean.contains("..") || clean.contains("\\")) {
                throw SupabaseBadRequestException(400, "مسار ملف غير صالح")
            }
            resolveBucketForPath(clean)
            return clean
        }

        private fun defaultOkHttpClient(): OkHttpClient = WesalHttpClients.mediaTransferClient

        private fun defaultFirebaseTokenProvider(
            auth: FirebaseAuth = Firebase.auth,
        ): suspend (Boolean) -> String = { forceRefresh ->
            val user = auth.currentUser
                ?: throw SupabaseAccessDeniedException(401, "يجب تسجيل الدخول بحساب Google أولاً.")
            user.getIdToken(forceRefresh).await()?.token.orEmpty()
        }
    }
}
