package com.example.data.webrtc

import android.util.Log
import com.example.core.error.WesalErrorMapper
import com.example.data.media.SupabaseStorageConfig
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
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class IceFetchResult(
    val specs: List<IceServerSpec>,
    val hasTurnRelay: Boolean,
    val fromServer: Boolean,
    val ttlSeconds: Long = 0L,
    val failureReason: String? = null,
    val httpStatusCode: Int? = null,
)

class IceServerRepository(
    private val configProvider: () -> SupabaseStorageConfig = { SupabaseStorageConfig.fromBuildConfig() },
    private val okHttpClient: OkHttpClient = defaultOkHttpClient(),
    private val firebaseTokenProvider: suspend (forceRefresh: Boolean) -> String = defaultFirebaseTokenProvider(),
) {
    suspend fun fetchIceServersForCall(
        callId: String,
        isGroupCall: Boolean = false,
    ): IceFetchResult = withContext(Dispatchers.IO) {
        val defaultStun = IceServerConfigBuilder.defaultStunSpecs()
        val cleanCallId = callId.trim()
        if (cleanCallId.isBlank()) {
            return@withContext IceFetchResult(
                specs = defaultStun,
                hasTurnRelay = false,
                fromServer = false,
                ttlSeconds = 0L,
                failureReason = "معرّف المكالمة غير صالح للحصول على خادم التتابع (TURN)",
            )
        }
        if (isGroupCall) {
            return@withContext IceFetchResult(
                specs = defaultStun,
                hasTurnRelay = false,
                fromServer = false,
                ttlSeconds = 0L,
                failureReason = GROUP_CALL_STUN_ONLY_NOTICE_AR,
            )
        }
        val cfg = configProvider()
        if (!cfg.isConfigured()) {
            return@withContext IceFetchResult(
                specs = defaultStun,
                hasTurnRelay = false,
                fromServer = false,
                ttlSeconds = 0L,
                failureReason = "إعدادات خادم TURN (Supabase) غير مكتملة؛ الاتصال يقتصر على STUN",
            )
        }

        try {
            var token = firebaseTokenProvider(false)
            if (token.isBlank()) {
                return@withContext IceFetchResult(
                    specs = defaultStun,
                    hasTurnRelay = false,
                    fromServer = false,
                    ttlSeconds = 0L,
                    failureReason = "تعذر التحقق من جلسة تسجيل الدخول لطلب خادم TURN",
                    httpStatusCode = 401,
                )
            }

            suspend fun postTurnIceWithRetry(bearerToken: String): Pair<Int, String> =
                WesalHttpClients.executeWithBackoff(
                    maxRetries = 2,
                    shouldRetryResult = { (httpCode, _) -> WesalHttpClients.isRetryableHttpCode(httpCode) },
                ) {
                    executeTurnIcePost(cfg, bearerToken, cleanCallId)
                }

            var (code, bodyStr) = postTurnIceWithRetry(token)
            if (code == 401) {
                val refreshed = runCatching { firebaseTokenProvider(true) }.getOrNull().orEmpty()
                if (refreshed.isNotBlank() && refreshed != token) {
                    token = refreshed
                    val retryResult = postTurnIceWithRetry(token)
                    code = retryResult.first
                    bodyStr = retryResult.second
                }
            }

            if (code !in 200..299) {
                val parsedError = parseEdgeIceServersJson(
                    rawJson = bodyStr,
                    fromServer = false,
                    httpStatusCode = code,
                )
                val isExpectedGroupPolicy = code == 403 &&
                    bodyStr.contains("Group calls are not supported", ignoreCase = true)
                if (!isExpectedGroupPolicy) {
                    runCatching { Log.w(TAG, "turn-ice endpoint returned HTTP $code; falling back to STUN only") }
                    WesalCrashlytics.logWarning(
                        domain = ErrorDomain.WEBRTC,
                        stage = "turn_ice_http_fallback",
                        message = "turn-ice HTTP $code",
                    )
                }
                return@withContext parsedError
            }

            return@withContext parseEdgeIceServersJson(
                rawJson = bodyStr,
                fromServer = true,
                httpStatusCode = code,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            runCatching { Log.w(TAG, "turn-ice request failed (${t.javaClass.simpleName}); falling back to STUN only") }
            WesalCrashlytics.logWarning(
                domain = ErrorDomain.WEBRTC,
                stage = "turn_ice_network_fallback",
                message = "turn-ice fallback: ${t.javaClass.simpleName}",
            )
            val mapped = WesalErrorMapper.map(
                error = t,
                fallbackAr = "تعذر الاتصال بخادم TURN",
            )
            IceFetchResult(
                specs = defaultStun,
                hasTurnRelay = false,
                fromServer = false,
                ttlSeconds = 0L,
                failureReason = "${mapped.messageAr}؛ سيتم المحاولة عبر STUN فقط",
            )
        }
    }

    private suspend fun executeTurnIcePost(
        cfg: SupabaseStorageConfig,
        firebaseToken: String,
        callId: String,
    ): Pair<Int, String> {
        val payload = JSONObject().apply {
            put("callId", callId)
        }
        val body = payload.toString().toRequestBody(JSON_MEDIA_TYPE)
        val anonKey = cfg.anonKey.trim()
        val reqBuilder = Request.Builder()
            .url("${cfg.normalizedBaseUrl}/functions/v1/turn-ice")
            .header("apikey", anonKey)
            .header("X-Firebase-Auth", "Bearer $firebaseToken")
            .header("Content-Type", "application/json")
            .header("Cache-Control", "no-store")
            .post(body)
        WesalHttpClients.sanitizeIdempotencyKey("turn-ice:$callId")?.let { idempKey ->
            reqBuilder.header(WesalHttpClients.HEADER_IDEMPOTENCY_KEY, idempKey)
        }
        if (!anonKey.startsWith("sb_publishable_")) {
            reqBuilder.header("Authorization", "Bearer $anonKey")
        }
        val activeClient = if (okHttpClient === WesalHttpClients.edgeControlClient) {
            WesalHttpClients.edgeControlClientFor(cfg.allowHttpForTest)
        } else {
            okHttpClient
        }
        val call = activeClient.newCall(reqBuilder.build())
        return executeCallCancellable(call).use { resp ->
            resp.code to resp.body?.string().orEmpty()
        }
    }

    private suspend fun executeCallCancellable(call: Call): Response =
        suspendCancellableCoroutine { cont ->
            cont.invokeOnCancellation { runCatching { call.cancel() } }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isCancelled || call.isCanceled()) {
                        if (cont.isActive) {
                            cont.resumeWithException(CancellationException("Cancelled", e))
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

    companion object {
        private const val TAG = "IceServerRepository"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val ALLOWED_SCHEMES = listOf("stun:", "stuns:", "turn:", "turns:")

        const val GROUP_CALL_STUN_ONLY_NOTICE_AR =
            "تعمل المكالمات الجماعية عبر الاتصال المباشر (STUN) بدون خادم التتابع TURN"
        const val GROUP_CALL_ICE_FAILED_NOTICE_AR =
            "تعذر إكمال الاتصال المباشر في المكالمة الجماعية على هذه الشبكة"

        @Volatile
        private var sharedInstance: IceServerRepository? = null

        fun getInstance(): IceServerRepository {
            return sharedInstance ?: synchronized(this) {
                sharedInstance ?: IceServerRepository().also { sharedInstance = it }
            }
        }

        fun parseEdgeIceServersJson(
            rawJson: String,
            fromServer: Boolean = true,
            httpStatusCode: Int? = null,
        ): IceFetchResult {
            val defaults = IceServerConfigBuilder.defaultStunSpecs()
            val root = runCatching { JSONObject(rawJson) }.getOrNull()
            val rawServerError = root?.optString("error")?.trim()?.takeIf { it.isNotEmpty() && it != "null" }
            val serverError = if (httpStatusCode == 403 &&
                rawServerError?.contains("Group calls are not supported", ignoreCase = true) == true
            ) {
                GROUP_CALL_STUN_ONLY_NOTICE_AR
            } else {
                rawServerError
            }
            val array = root?.optJSONArray("iceServers")
                ?: return IceFetchResult(
                    specs = defaults,
                    hasTurnRelay = false,
                    fromServer = false,
                    ttlSeconds = 0L,
                    failureReason = serverError ?: if (httpStatusCode != null) {
                        "تعذر جلب إعدادات خادم التتابع TURN (HTTP $httpStatusCode)"
                    } else {
                        "استجابة خادم TURN غير صالحة"
                    },
                    httpStatusCode = httpStatusCode,
                )

            val merged = mutableListOf<IceServerSpec>()
            val seenStun = mutableSetOf<String>()

            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val urls = extractUrls(obj)
                    .filter { url -> ALLOWED_SCHEMES.any { scheme -> url.startsWith(scheme, ignoreCase = true) } }
                if (urls.isEmpty()) continue

                val isTurnEntry = urls.any {
                    it.startsWith("turn:", ignoreCase = true) || it.startsWith("turns:", ignoreCase = true)
                }
                val username = obj.optString("username").trim().takeIf { it.isNotEmpty() && it != "null" }
                val credential = obj.optString("credential").trim().takeIf { it.isNotEmpty() && it != "null" }

                if (isTurnEntry) {
                    if (!username.isNullOrBlank() && !credential.isNullOrBlank()) {
                        merged.add(
                            IceServerSpec(
                                urls = urls,
                                username = username,
                                credential = credential,
                            )
                        )
                    }
                } else {
                    val freshStun = urls.filter { seenStun.add(it.lowercase()) }
                    if (freshStun.isNotEmpty()) {
                        merged.add(IceServerSpec(urls = freshStun))
                    }
                }
            }

            // Ensure baseline STUN servers are always present as well
            defaults.forEach { defaultSpec ->
                val fresh = defaultSpec.urls.filter { seenStun.add(it.lowercase()) }
                if (fresh.isNotEmpty()) {
                    merged.add(0, IceServerSpec(urls = fresh))
                }
            }

            val finalSpecs = if (merged.isEmpty()) defaults else merged
            val hasTurn = finalSpecs.any { spec ->
                spec.urls.any {
                    it.startsWith("turn:", ignoreCase = true) || it.startsWith("turns:", ignoreCase = true)
                } && !spec.username.isNullOrBlank() && !spec.credential.isNullOrBlank()
            }
            val serverConfigured = fromServer && root.optBoolean("configured", hasTurn)
            val parsedTtl = if (root.has("ttlSeconds")) {
                root.optLong("ttlSeconds", 0L).coerceAtLeast(0L)
            } else if (serverConfigured && hasTurn) {
                3600L
            } else {
                0L
            }
            val effectiveFromServer = serverConfigured && hasTurn && parsedTtl > 0L
            val failureReason = when {
                effectiveFromServer -> null
                serverError != null -> serverError
                !fromServer && httpStatusCode != null ->
                    "خادم التتابع TURN غير متاح (HTTP $httpStatusCode)؛ سيتم استخدام STUN فقط وقد تفشل المكالمة خلف الشبكات المقيدة"
                hasTurn && parsedTtl <= 0L ->
                    "بيانات اعتماد خادم التتابع TURN منتهية الصلاحية (ttlSeconds=0)"
                else ->
                    "خادم التتابع TURN غير مهيّأ؛ المكالمة تعتمد على STUN فقط وقد تفشل خلف جدران الحماية"
            }
            return IceFetchResult(
                specs = finalSpecs,
                hasTurnRelay = hasTurn && parsedTtl > 0L,
                fromServer = effectiveFromServer,
                ttlSeconds = parsedTtl,
                failureReason = failureReason,
                httpStatusCode = httpStatusCode,
            )
        }

        private fun extractUrls(obj: JSONObject): List<String> {
            val raw = obj.opt("urls") ?: return emptyList()
            return when (raw) {
                is JSONArray -> buildList {
                    for (j in 0 until raw.length()) {
                        val value = raw.optString(j).trim()
                        if (value.isNotEmpty()) add(value)
                    }
                }
                is String -> raw.trim().takeIf { it.isNotEmpty() }?.let(::listOf) ?: emptyList()
                else -> emptyList()
            }
        }

        private fun defaultOkHttpClient(): OkHttpClient = WesalHttpClients.edgeControlClient

        private fun defaultFirebaseTokenProvider(
            auth: FirebaseAuth = Firebase.auth,
        ): suspend (Boolean) -> String = { forceRefresh ->
            auth.currentUser?.getIdToken(forceRefresh)?.await()?.token.orEmpty()
        }
    }
}
