package com.example.data.ai

import android.util.Base64
import android.util.Log
import com.example.data.model.Message
import com.example.data.model.MessageType
import com.example.lifecycle.ErrorDomain
import com.example.lifecycle.WesalCrashlytics
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "SmartAiRepository"
private const val PRIMARY_MODEL_NAME = "gemini-4-hydrogen"
private const val FALLBACK_MODEL_NAME = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

internal fun isTransientFirebaseAiServerMessage(rawMessage: String?): Boolean {
    val message = rawMessage.orEmpty().lowercase()
    if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
        return false
    }
    return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
        TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
}

internal fun isTransientFirebaseAiFailure(error: Throwable): Boolean {
    if (error is RequestTimeoutException || error is QuotaExceededException) {
        return true
    }
    if (error is ServerException) {
        return isTransientFirebaseAiServerMessage(error.message)
    }
    return false
}

data class SmartThreadToolsResult(
    val summary: String,
    val keyPoints: List<String> = emptyList(),
    val topics: List<String> = emptyList(),
    val smartReplies: List<String> = emptyList(),
    val isPlaceholder: Boolean = false,
)

interface AiRepository {
    suspend fun translateMessage(text: String, targetLanguageAr: String): String
    suspend fun summarizeSingleMessage(text: String): SmartThreadToolsResult
    suspend fun transcribeAudioNote(base64Audio: String): String
    suspend fun transcribeAudioBytes(bytes: ByteArray, mimeType: String = "audio/mp4"): String
    suspend fun analyzeThread(messages: List<Message>, currentUserId: String): SmartThreadToolsResult
}

class FirebaseAiRepository : AiRepository {
    private fun createTextModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
        )

    private val primaryTextModel by lazy {
        createTextModel(PRIMARY_MODEL_NAME, ThinkingLevel.LOW)
    }

    private val fallbackTextModel by lazy {
        createTextModel(FALLBACK_MODEL_NAME, ThinkingLevel.MINIMAL)
    }

    private val threadToolsSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "summary" to Schema.string(description = "ملخص واضح ومختصر باللغة العربية"),
                "keyPoints" to Schema.array(
                    items = Schema.string(description = "معلومة مهمة أو موعد أو قرار أو مهمة مستخلصة"),
                    description = "أهم المعلومات والتفاصيل المستخرجة من النص أو المحادثة (حتى 5 نقاط)",
                ),
                "topics" to Schema.array(
                    items = Schema.string(description = "محور رئيسي أو تصنيف لتنظيم المحادثة الطويلة"),
                    description = "تنظيم المحادثة في محاور أو أقسام واضحة (حتى 4 محاور)",
                ),
                "replies" to Schema.array(
                    items = Schema.string(description = "رد مقترح قصير وطبيعي باللغة العربية"),
                    description = "قائمة من ٣ ردود قصيرة ومفيدة مناسبة",
                ),
            ),
            optionalProperties = listOf("topics"),
        )
    }

    private fun createStructuredModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = threadToolsSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
        )

    private val primaryStructuredModel by lazy {
        createStructuredModel(PRIMARY_MODEL_NAME, ThinkingLevel.LOW)
    }

    private val fallbackStructuredModel by lazy {
        createStructuredModel(FALLBACK_MODEL_NAME, ThinkingLevel.MINIMAL)
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T,
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back to $FALLBACK_MODEL_NAME", e)
            WesalCrashlytics.logWarning(
                domain = ErrorDomain.AI,
                stage = "ai_primary_timeout_fallback",
                message = "Primary AI model timed out; falling back to $FALLBACK_MODEL_NAME",
                throwable = e,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientFirebaseAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back to $FALLBACK_MODEL_NAME", e)
            WesalCrashlytics.logWarning(
                domain = ErrorDomain.AI,
                stage = "ai_primary_transient_fallback",
                message = "Primary AI model transient failure; falling back to $FALLBACK_MODEL_NAME",
                throwable = e,
            )
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    override suspend fun translateMessage(text: String, targetLanguageAr: String): String {
        val clean = text.trim()
        require(clean.isNotEmpty()) { "النص فارغ ولا يمكن ترجمته." }
        val boundedText = clean.take(4000)
        val safeTargetLang = targetLanguageAr.trim().ifBlank { "العربية" }.take(40)
        val prompt = """
            ترجم الرسالة التالية بدقة وأسلوب طبيعي إلى اللغة: $safeTargetLang.
            أعد النص المترجم فقط دون أي مقدمات أو شروحات إضافية.

            النص:
            $boundedText
        """.trimIndent()
        return try {
            val result = runWithFallback(primaryTextModel, fallbackTextModel) { model ->
                val buffer = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        buffer.append(delta)
                    }
                }
                buffer.toString().trim()
            }
            if (result.isBlank()) {
                throw IllegalStateException("لم يُرجِع النموذج نصاً مترجماً.")
            }
            result
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Translation timed out", e)
            WesalCrashlytics.reportError(ErrorDomain.AI, "ai_translate_timeout", e)
            throw IllegalStateException("انتهت مهلة الترجمة. يرجى المحاولة مرة أخرى.", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Translation failed", e)
            WesalCrashlytics.reportError(ErrorDomain.AI, "ai_translate", e)
            throw IllegalStateException(SmartAiRepository.mapUserFacingError(e, "تعذر إتمام الترجمة الذكية."), e)
        }
    }

    override suspend fun summarizeSingleMessage(text: String): SmartThreadToolsResult {
        val clean = text.trim()
        require(clean.isNotEmpty()) { "النص فارغ ولا يمكن تلخيصه." }
        val prompt = """
            لخّص الرسالة الطويلة التالية باللغة العربية مع استخراج أهم المعلومات والمواعيد أو الطلبات، واقتراح ٣ ردود مناسبة:

            الرسالة:
            ${clean.take(4000)}
        """.trimIndent()
        return executeStructuredAnalysis(prompt, "تعذر تلخيص الرسالة.")
    }

    override suspend fun transcribeAudioNote(base64Audio: String): String {
        val clean = base64Audio.trim()
        require(clean.isNotEmpty()) { "الملف الصوتي فارغ." }
        val bytes = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            runCatching { Base64.decode(clean, Base64.DEFAULT) }.getOrElse {
                throw IllegalArgumentException("تعذر قراءة بيانات الصوت.")
            }
        }
        return transcribeAudioBytes(bytes, "audio/mp4")
    }

    override suspend fun transcribeAudioBytes(bytes: ByteArray, mimeType: String): String {
        if (bytes.isEmpty() || bytes.size > 18 * 1024 * 1024) {
            throw IllegalArgumentException("حجم الصوت غير مدعوم للتفريغ المباشر.")
        }
        return try {
            val transcript = runWithFallback(primaryTextModel, fallbackTextModel) { model ->
                val response = model.generateContent(
                    content {
                        inlineData(bytes, mimeType)
                        text("فرّغ الكلام المنطوق في هذا المقطع الصوتي بدقة وبنفس لغته دون إضافات أو مقدمات. إذا لم يوجد كلام واضح اكتب: (لا يوجد كلام واضح في التسجيل).")
                    }
                )
                response.text?.trim().orEmpty()
            }
            if (transcript.isBlank()) {
                throw IllegalStateException("لم يُرجِع النموذج نصاً مفرّغاً.")
            }
            transcript
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Audio transcription timed out", e)
            WesalCrashlytics.reportError(ErrorDomain.AI, "ai_transcribe_timeout", e)
            throw IllegalStateException("انتهت مهلة تفريغ الصوت. حاول مجدداً.", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Audio transcription failed", e)
            WesalCrashlytics.reportError(ErrorDomain.AI, "ai_transcribe", e)
            throw IllegalStateException(SmartAiRepository.mapUserFacingError(e, "تعذر تفريغ الرسالة الصوتية."), e)
        }
    }

    override suspend fun analyzeThread(messages: List<Message>, currentUserId: String): SmartThreadToolsResult {
        val transcriptLines = messages
            .filter { !it.deleted && it.resolvedType() != MessageType.SYSTEM }
            .takeLast(40)
            .mapNotNull { msg ->
                val body = when {
                    msg.ephemeral -> "[وسائط للعرض لمرة واحدة]"
                    msg.resolvedType() == MessageType.LOCATION -> "[موقع: ${msg.locationLabel ?: "محدد"}]"
                    msg.resolvedType() == MessageType.POLL -> "[استطلاع: ${msg.pollQuestion ?: msg.text}]"
                    msg.text.isNotBlank() -> msg.text.take(400)
                    msg.resolvedType() == MessageType.IMAGE -> "[صورة]"
                    msg.resolvedType() == MessageType.VIDEO -> "[فيديو]"
                    msg.resolvedType() == MessageType.AUDIO -> "[رسالة صوتية]"
                    msg.resolvedType() == MessageType.FILE -> "[ملف: ${msg.fileName ?: "مستند"}]"
                    else -> ""
                }
                if (body.isBlank()) null
                else {
                    val speaker = if (msg.senderId == currentUserId) "أنا" else msg.senderName.ifBlank { "عضو" }
                    "$speaker: $body"
                }
            }

        if (transcriptLines.isEmpty()) {
            throw IllegalStateException("لا توجد رسائل نصية كافية لتحليلها حالياً.")
        }

        val prompt = """
            حلّل مقتطف المحادثة التالي وقدم بصيغة منظمة:
            1) summary: ملخص عربي واضح ومختصر.
            2) keyPoints: أهم المعلومات والتفاصيل والقرارات والمهام والمواعيد المذكورة.
            3) topics: تنظيم المحادثة الطويلة إلى محاور أو موضوعات واضحة.
            4) replies: ثلاثة ردود سريعة قصيرة ومناسبة باللغة العربية يرسلها المستخدم ("أنا") استكمالاً للحوار.

            المحادثة:
            ${transcriptLines.joinToString("\n")}
        """.trimIndent()

        return executeStructuredAnalysis(prompt, "تعذر تشغيل المساعد الذكي.")
    }

    private suspend fun executeStructuredAnalysis(prompt: String, fallbackError: String): SmartThreadToolsResult {
        return try {
            val rawJson = runWithFallback(primaryStructuredModel, fallbackStructuredModel) { model ->
                val buffer = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        buffer.append(delta)
                    }
                }
                buffer.toString().trim()
            }
            if (rawJson.isBlank()) {
                throw IllegalStateException("أعاد المساعد الذكي استجابة فارغة.")
            }
            val parsed = SmartAiRepository.parseThreadToolsJson(rawJson)
            if (parsed.summary.isBlank() && parsed.keyPoints.isEmpty() && parsed.smartReplies.isEmpty()) {
                throw IllegalStateException("تعذر استخلاص الملخص أو الردود المقترحة.")
            }
            parsed
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Thread analysis timed out", e)
            WesalCrashlytics.reportError(ErrorDomain.AI, "ai_analyze_timeout", e)
            throw IllegalStateException("انتهت مهلة التحليل الذكي. حاول مجدداً.", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Thread analysis failed", e)
            WesalCrashlytics.reportError(ErrorDomain.AI, "ai_analyze", e)
            throw IllegalStateException(SmartAiRepository.mapUserFacingError(e, fallbackError), e)
        }
    }
}

class SmartAiRepository(
    private val delegate: AiRepository = FirebaseAiRepository(),
) : AiRepository by delegate {

    companion object {
        fun isFirebaseAiAvailable(): Boolean {
            return runCatching { FirebaseApp.getInstance() }.isSuccess
        }

        internal fun mapUserFacingError(error: Throwable, fallback: String): String {
            if (error is QuotaExceededException) {
                return "تم بلوغ الحد المؤقت للذكاء الاصطناعي. حاول بعد قليل."
            }
            if (error is RequestTimeoutException) {
                return "انتهت مهلة الاتصال بخدمة الذكاء الاصطناعي."
            }
            val msg = error.message.orEmpty().lowercase()
            if ("app check" in msg || "403" in msg || "attestation" in msg) {
                return "تعذر التحقق من صلاحية التطبيق (App Check). تأكد من تحديث التطبيق."
            }
            if ("responsestopped" in error.javaClass.simpleName.lowercase() || "max_tokens" in msg) {
                return "تجاوز التحليل الحد الأقصى للطول المسموح. جرّب نصاً أقصر."
            }
            return error.localizedMessage?.takeIf { it.isNotBlank() } ?: fallback
        }

        fun parseThreadToolsJson(rawJson: String): SmartThreadToolsResult {
            val cleaned = rawJson.trim()
                .removePrefix("```json")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()
            val json = try {
                JSONObject(cleaned)
            } catch (_: Exception) {
                // Do not leak truncated/malformed JSON object syntax directly into the UI summary.
                return if (cleaned.startsWith("{") || cleaned.startsWith("[")) {
                    SmartThreadToolsResult(summary = "")
                } else {
                    SmartThreadToolsResult(summary = cleaned)
                }
            }
            val summary = json.optString("summary").trim()
            val keyPoints = extractStringList(json, "keyPoints", max = 6)
            val topics = extractStringList(json, "topics", max = 5)
            val replies = extractStringList(json, "replies", max = 4)
            return SmartThreadToolsResult(
                summary = summary,
                keyPoints = keyPoints,
                topics = topics,
                smartReplies = replies,
            )
        }

        private fun extractStringList(json: JSONObject, key: String, max: Int): List<String> {
            val arr = json.optJSONArray(key) ?: return emptyList()
            return buildList {
                for (i in 0 until arr.length()) {
                    val value = arr.optString(i).trim()
                    if (value.isNotBlank()) add(value)
                }
            }.take(max)
        }
    }
}
