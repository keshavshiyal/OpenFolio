package com.openfolio.core.data.remote.ai

import android.util.Log
import com.openfolio.BuildConfig
import com.openfolio.core.data.local.entity.DraftTransactionEntity
import com.openfolio.core.utils.PiiRedactor
import java.io.IOException
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

@Singleton
class GeminiAiProvider internal constructor(
    private val delayFn: suspend (Long) -> Unit,
    private val generateContentFn: (suspend (apiKey: String, rawText: String) -> String)?,
    private val defaultModelName: String = DEFAULT_MODEL_NAME,
    private val httpPostFn: (suspend (endpointUrl: String, apiKey: String, requestBody: String) -> HttpPostResult)? = null,
) : ContextualAiProvider, IdentifierLookupAiProvider {

    @Inject
    constructor() : this(
        delayFn = { millis -> delay(millis) },
        generateContentFn = null,
        defaultModelName = DEFAULT_MODEL_NAME,
        httpPostFn = null,
    )

    internal data class HttpPostResult(
        val statusCode: Int,
        val body: String,
    )

    internal class GeminiApiHttpException(
        val statusCode: Int,
        message: String,
        val isHardQuota: Boolean = false,
    ) : IOException(message)

    @Volatile
    private var groundingQuotaBlocked: Boolean = false

    internal data class ParsedAiResponse(
        val drafts: List<DraftTransactionEntity>,
        val wasTruncated: Boolean,
        val carryOverContext: AiCarryOverContext = AiCarryOverContext(),
    )

    internal fun resolveModelName(modelName: String?): String =
        modelName?.trim()?.takeIf(String::isNotBlank) ?: defaultModelName

    internal fun buildEndpointUrl(modelName: String): String {
        val cleanModel = resolveModelName(modelName).removePrefix("models/")
        val encodedModel = URLEncoder.encode(cleanModel, StandardCharsets.UTF_8.name())
        return "$GEMINI_API_BASE_URL/models/$encodedModel:generateContent"
    }

    internal fun buildGenerateContentRequestJson(
        modelName: String,
        systemPrompt: String,
        userPrompt: String,
        useGoogleSearchGrounding: Boolean = false,
    ): String {
        val generationConfig = JSONObject().apply {
            if (!useGoogleSearchGrounding) {
                put("responseMimeType", "application/json")
            }
            put("maxOutputTokens", maxOutputTokensForModel(modelName))
            if (supportsLegacyTemperature(modelName)) {
                put("temperature", 0.0)
            }
            thinkingConfigForModel(modelName)?.let { put("thinkingConfig", it) }
        }

        val systemInstruction = JSONObject().put(
            "parts",
            JSONArray().put(JSONObject().put("text", systemPrompt)),
        )

        val userContent = JSONObject().apply {
            put("role", "user")
            put("parts", JSONArray().put(JSONObject().put("text", userPrompt)))
        }

        return JSONObject().apply {
            put("systemInstruction", systemInstruction)
            put("contents", JSONArray().put(userContent))
            put("generationConfig", generationConfig)
            if (useGoogleSearchGrounding) {
                put("tools", JSONArray().put(JSONObject().put("google_search", JSONObject())))
            }
        }.toString()
    }

    internal fun extractCandidateText(responseBody: String): Pair<String, String> {
        val root = JSONObject(responseBody)
        val candidates = root.optJSONArray("candidates")
        if (candidates == null || candidates.length() == 0) {
            val blockReason = root.optJSONObject("promptFeedback")
                ?.optString("blockReason", "")
                ?.trim()
                .orEmpty()
            if (blockReason.isNotEmpty()) {
                throw IllegalStateException("Content generation blocked. Reason: $blockReason")
            }
            throw IllegalStateException("Gemini API returned no candidates.")
        }

        val candidate = candidates.optJSONObject(0)
            ?: throw IllegalStateException("Gemini API returned an invalid candidate.")
        val finishReason = candidate.optString("finishReason", "").trim().uppercase()

        val parts = candidate.optJSONObject("content")?.optJSONArray("parts")
        val textBuilder = StringBuilder()
        if (parts != null) {
            for (i in 0 until parts.length()) {
                val part = parts.optJSONObject(i) ?: continue
                if (part.optBoolean("thought", false)) continue
                val text = part.optString("text", "")
                if (text.isNotEmpty()) {
                    textBuilder.append(text)
                }
            }
        }
        val responseText = textBuilder.toString().trim()

        if (finishReason in BLOCKED_FINISH_REASONS) {
            throw IllegalStateException("Content generation blocked. Reason: $finishReason")
        }
        return responseText to finishReason
    }

    internal fun parseGenerateContentResponseJson(
        responseBody: String,
        documentId: String,
    ): ParsedAiResponse {
        val (responseText, finishReason) = extractCandidateText(responseBody)

        if (finishReason == FINISH_REASON_MAX_TOKENS) {
            if (responseText.isBlank()) {
                return ParsedAiResponse(drafts = emptyList(), wasTruncated = true)
            }
            return try {
                parseJsonResponseWithMetadata(responseText, documentId).copy(wasTruncated = true)
            } catch (_: JSONException) {
                ParsedAiResponse(drafts = emptyList(), wasTruncated = true)
            }
        }

        if (responseText.isBlank()) {
            if (finishReason.isNotBlank() && finishReason != FINISH_REASON_STOP) {
                throw IllegalStateException("Content generation stopped. Reason: $finishReason")
            }
            return ParsedAiResponse(drafts = emptyList(), wasTruncated = false)
        }

        return parseJsonResponseWithMetadata(responseText, documentId)
    }

    private fun parseHttpErrorMessage(statusCode: Int, responseBody: String): String {
        val trimmed = responseBody.trim()
        if (trimmed.isNotEmpty()) {
            val parsed = runCatching {
                val errorObj = JSONObject(trimmed).optJSONObject("error")
                if (errorObj != null) {
                    val apiStatus = errorObj.optString("status", "").trim()
                    val apiMsg = errorObj.optString("message", "").trim()
                    when {
                        apiStatus.isNotEmpty() && apiMsg.isNotEmpty() -> "HTTP $statusCode ($apiStatus): $apiMsg"
                        apiMsg.isNotEmpty() -> "HTTP $statusCode: $apiMsg"
                        else -> null
                    }
                } else {
                    null
                }
            }.getOrNull()
            if (parsed != null) return parsed
        }
        return "HTTP $statusCode from Gemini API"
    }

    override suspend fun extractTransactions(
        rawText: String,
        apiKey: String,
        documentId: String,
    ): Result<List<DraftTransactionEntity>> =
        extractTransactionsWithContext(rawText, apiKey, documentId).map { it.drafts }

    override suspend fun extractTransactionsDetailed(
        rawText: String,
        apiKey: String,
        documentId: String,
    ): Result<AiExtractionBatchResult> =
        extractTransactionsWithContext(rawText, apiKey, documentId)

    override suspend fun extractTransactionsWithContext(
        rawText: String,
        apiKey: String,
        documentId: String,
        priorContext: AiCarryOverContext?,
        modelName: String?,
    ): Result<AiExtractionBatchResult> = withContext(Dispatchers.IO) {
        try {
            require(apiKey.isNotBlank()) { "API key must not be blank." }
            require(rawText.isNotBlank()) { "Raw text must not be blank." }

            val resolvedModelName = resolveModelName(modelName)
            val redactedRawText = PiiRedactor.redactForAi(rawText)
            val redactedPriorContext = PiiRedactor.sanitizeCarryOverContextForAi(priorContext)
            val promptInput = buildBatchPrompt(redactedRawText, redactedPriorContext)

            val parsed = executeWithRetry {
                if (generateContentFn != null) {
                    val responseText = generateContentFn.invoke(apiKey, promptInput)
                    parseJsonResponseWithMetadata(responseText, documentId)
                } else {
                    val today = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE)
                    val requestBody = buildGenerateContentRequestJson(
                        modelName = resolvedModelName,
                        systemPrompt = buildSystemPrompt(today),
                        userPrompt = promptInput,
                    )
                    val endpointUrl = buildEndpointUrl(resolvedModelName)
                    val httpResult = httpPostFn?.invoke(endpointUrl, apiKey, requestBody)
                        ?: AiExtractionCodec.executeHttpPost(
                            endpointUrl = endpointUrl,
                            headers = mapOf("x-goog-api-key" to apiKey),
                            requestBody = requestBody,
                        ).let { HttpPostResult(it.statusCode, it.body) }
                    if (httpResult.statusCode !in 200..299) {
                        throw GeminiApiHttpException(
                            statusCode = httpResult.statusCode,
                            message = parseHttpErrorMessage(httpResult.statusCode, httpResult.body),
                            isHardQuota = httpResult.statusCode == 429 && isHardQuotaExhausted(httpResult.body),
                        )
                    }
                    parseGenerateContentResponseJson(httpResult.body, documentId)
                }
            }
            Result.success(
                AiExtractionBatchResult(
                    drafts = parsed.drafts,
                    wasTruncated = parsed.wasTruncated,
                    carryOverContext = parsed.carryOverContext,
                ),
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (exception: Throwable) {
            if (BuildConfig.DEBUG) {
                runCatching {
                    Log.e("GeminiAiProvider", "Gemini API call failed: ${exception::class.java.simpleName}")
                }
            }
            Result.failure(exception)
        }
    }

    override suspend fun lookupAssetIdentifiers(
        assets: List<AiAssetLookupQuery>,
        apiKey: String,
        modelName: String?,
    ): Result<List<AiAssetIdentifierMatch>> = withContext(Dispatchers.IO) {
        try {
            if (assets.isEmpty()) return@withContext Result.success(emptyList())
            require(apiKey.isNotBlank()) { "API key must not be blank." }

            val resolvedModelName = resolveModelName(modelName)
            val systemPrompt = AiExtractionCodec.buildIdentifierLookupSystemPrompt()
            val userPrompt = AiExtractionCodec.buildIdentifierLookupUserPrompt(assets)

            val matches = executeWithRetry {
                if (generateContentFn != null) {
                    val text = generateContentFn.invoke(apiKey, "$systemPrompt\n\n$userPrompt")
                    AiExtractionCodec.parseIdentifierLookupResponse(text)
                } else {
                    val endpointUrl = buildEndpointUrl(resolvedModelName)
                    var groundedSuccess: HttpPostResult? = null

                    if (!groundingQuotaBlocked) {
                        val groundedBody = buildGenerateContentRequestJson(
                            modelName = resolvedModelName,
                            systemPrompt = systemPrompt,
                            userPrompt = userPrompt,
                            useGoogleSearchGrounding = true,
                        )
                        val groundedResult = httpPostFn?.invoke(endpointUrl, apiKey, groundedBody)
                            ?: AiExtractionCodec.executeHttpPost(
                                endpointUrl = endpointUrl,
                                headers = mapOf("x-goog-api-key" to apiKey),
                                requestBody = groundedBody,
                            ).let { HttpPostResult(it.statusCode, it.body) }

                        if (groundedResult.statusCode in GROUNDING_FALLBACK_STATUS_CODES) {
                            if (groundedResult.statusCode == 403 || groundedResult.statusCode == 429) {
                                groundingQuotaBlocked = true
                            }
                        } else {
                            groundedSuccess = groundedResult
                        }
                    }

                    // Fallback to standard JSON mode if search grounding is unsupported or quota-restricted (400/403/429)
                    var httpResult: HttpPostResult = groundedSuccess ?: run {
                        val plainBody = buildGenerateContentRequestJson(
                            modelName = resolvedModelName,
                            systemPrompt = systemPrompt,
                            userPrompt = userPrompt,
                            useGoogleSearchGrounding = false,
                        )
                        httpPostFn?.invoke(endpointUrl, apiKey, plainBody)
                            ?: AiExtractionCodec.executeHttpPost(
                                endpointUrl = endpointUrl,
                                headers = mapOf("x-goog-api-key" to apiKey),
                                requestBody = plainBody,
                            ).let { HttpPostResult(it.statusCode, it.body) }
                    }

                    // If selected model has hard zero-quota (e.g., Pro/Hydrogen free-tier limit: 0), try Flash/Lite fallback
                    if (httpResult.statusCode == 429 && isHardQuotaExhausted(httpResult.body)) {
                        for (fallbackModel in IDENTIFIER_FALLBACK_MODELS) {
                            if (fallbackModel.equals(resolvedModelName, ignoreCase = true)) continue
                            val fallbackUrl = buildEndpointUrl(fallbackModel)
                            val fallbackBody = buildGenerateContentRequestJson(
                                modelName = fallbackModel,
                                systemPrompt = systemPrompt,
                                userPrompt = userPrompt,
                                useGoogleSearchGrounding = false,
                            )
                            val fallbackResult = httpPostFn?.invoke(fallbackUrl, apiKey, fallbackBody)
                                ?: AiExtractionCodec.executeHttpPost(
                                    endpointUrl = fallbackUrl,
                                    headers = mapOf("x-goog-api-key" to apiKey),
                                    requestBody = fallbackBody,
                                ).let { HttpPostResult(it.statusCode, it.body) }
                            httpResult = fallbackResult
                            if (fallbackResult.statusCode in 200..299 || !isHardQuotaExhausted(fallbackResult.body)) {
                                break
                            }
                        }
                    }

                    if (httpResult.statusCode !in 200..299) {
                        throw GeminiApiHttpException(
                            statusCode = httpResult.statusCode,
                            message = parseHttpErrorMessage(httpResult.statusCode, httpResult.body),
                            isHardQuota = httpResult.statusCode == 429 && isHardQuotaExhausted(httpResult.body),
                        )
                    }
                    val (text, _) = extractCandidateText(httpResult.body)
                    AiExtractionCodec.parseIdentifierLookupResponse(text)
                }
            }
            Result.success(matches)
        } catch (ce: CancellationException) {
            throw ce
        } catch (exception: Throwable) {
            Result.failure(exception)
        }
    }

    internal fun buildBatchPrompt(
        rawText: String,
        priorContext: AiCarryOverContext?,
    ): String = AiExtractionCodec.buildBatchPrompt(rawText, priorContext)

    internal suspend fun <T> executeWithRetry(
        maxAttempts: Int = MAX_RETRY_ATTEMPTS,
        initialDelayMs: Long = INITIAL_RETRY_DELAY_MS,
        maxDelayMs: Long = MAX_RETRY_DELAY_MS,
        block: suspend () -> T,
    ): T {
        var delayMillis = initialDelayMs
        var lastError: Throwable? = null
        for (attempt in 1..maxAttempts) {
            currentCoroutineContext().ensureActive()
            try {
                return block()
            } catch (ce: CancellationException) {
                throw ce
            } catch (error: Throwable) {
                lastError = error
                if (attempt == maxAttempts || !isRetryableError(error)) {
                    throw error
                }
                delayFn(delayMillis.coerceAtMost(maxDelayMs))
                delayMillis = (delayMillis * 2).coerceAtMost(maxDelayMs)
            }
        }
        throw lastError ?: IllegalStateException("Retry attempts exhausted.")
    }

    internal fun isRetryableError(error: Throwable): Boolean {
        val chain = generateSequence(error) { it.cause }.toList()
        if (chain.any { it is GeminiApiHttpException }) {
            return chain.filterIsInstance<GeminiApiHttpException>().any {
                it.statusCode in RETRYABLE_HTTP_STATUS_CODES && !it.isHardQuota
            }
        }
        return AiExtractionCodec.isRetryableError(error)
    }

    internal fun isHardQuotaExhausted(responseBody: String): Boolean {
        val lower = responseBody.lowercase()
        if (lower.contains("limit: 0") || lower.contains("limit:0")) return true
        val looksPerMinute = lower.contains("perminute") ||
            lower.contains("per_minute") ||
            lower.contains("requests_per_min") ||
            lower.contains("tokens_per_min")
        if (looksPerMinute) return false
        return lower.contains("exceeded your current quota") &&
            (lower.contains("plan and billing") || lower.contains("billing details"))
    }

    internal fun parseJsonResponse(
        responseText: String,
        documentId: String,
    ): List<DraftTransactionEntity> =
        parseJsonResponseWithMetadata(responseText, documentId).drafts

    internal fun parseJsonResponseWithMetadata(
        responseText: String,
        documentId: String,
    ): ParsedAiResponse =
        AiExtractionCodec.parseJsonResponseWithMetadata(responseText, documentId).let {
            ParsedAiResponse(it.drafts, it.wasTruncated, it.carryOverContext)
        }

    internal fun parseTradeDate(tradeDateStr: String): Long? =
        AiExtractionCodec.parseTradeDate(tradeDateStr)

    companion object {
        const val DEFAULT_MODEL_NAME = "gemini-3.8-flash"
        private const val GEMINI_API_BASE_URL = "https://generativelanguage.googleapis.com/v1beta"
        private const val MAX_OUTPUT_TOKENS = 65_536
        private const val LEGACY_MAX_OUTPUT_TOKENS = 8_192
        private const val MAX_RETRY_ATTEMPTS = AiExtractionCodec.MAX_RETRY_ATTEMPTS
        private const val INITIAL_RETRY_DELAY_MS = AiExtractionCodec.INITIAL_RETRY_DELAY_MS
        private const val MAX_RETRY_DELAY_MS = AiExtractionCodec.MAX_RETRY_DELAY_MS
        private const val FINISH_REASON_STOP = "STOP"
        private const val FINISH_REASON_MAX_TOKENS = "MAX_TOKENS"
        private val RETRYABLE_HTTP_STATUS_CODES = setOf(429, 500, 502, 503, 504)
        private val GROUNDING_FALLBACK_STATUS_CODES = setOf(400, 403, 429)
        private val IDENTIFIER_FALLBACK_MODELS = listOf("gemini-3.8-flash", "gemini-3.5-flash-lite")
        private val BLOCKED_FINISH_REASONS = setOf(
            "SAFETY", "RECITATION", "PROHIBITED_CONTENT", "BLOCKLIST", "SPII", "IMAGE_SAFETY",
        )

        internal fun maxOutputTokensForModel(modelName: String): Int {
            val lower = modelName.trim().lowercase()
            return if (lower.startsWith("gemini-1.") || lower.startsWith("gemini-2.0")) {
                LEGACY_MAX_OUTPUT_TOKENS
            } else {
                MAX_OUTPUT_TOKENS
            }
        }

        internal fun supportsLegacyTemperature(modelName: String): Boolean {
            val lower = modelName.trim().lowercase()
            return lower.startsWith("gemini-1.") || lower.startsWith("gemini-2.")
        }

        internal fun thinkingConfigForModel(modelName: String): JSONObject? {
            val lower = modelName.trim().lowercase()
            return when {
                lower.startsWith("gemini-3.5-flash-lite") ||
                    lower.startsWith("gemini-3.6-flash") ||
                    lower.startsWith("gemini-3.7-flash") ->
                    JSONObject().put("thinkingLevel", "MINIMAL")
                lower.startsWith("gemini-3") || lower.startsWith("gemini-4") ->
                    JSONObject().put("thinkingLevel", "LOW")
                lower.startsWith("gemini-2.5-flash") ->
                    JSONObject().put("thinkingBudget", 0)
                lower.startsWith("gemini-2.5-pro") ->
                    JSONObject().put("thinkingBudget", 128)
                else -> null
            }
        }

        fun buildSystemPrompt(today: String = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE)): String =
            AiExtractionCodec.buildSystemPrompt(today)

        val SYSTEM_PROMPT: String
            get() = buildSystemPrompt()
    }
}
