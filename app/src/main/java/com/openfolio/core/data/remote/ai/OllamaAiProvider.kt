package com.openfolio.core.data.remote.ai

import android.util.Log
import com.openfolio.BuildConfig
import com.openfolio.core.data.local.entity.DraftTransactionEntity
import com.openfolio.core.data.repository.SettingsRepository
import com.openfolio.core.utils.PiiRedactor
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * Local / self-hosted Ollama AI provider (`/api/chat`) requiring no mandatory API key
 * while supporting an optional Bearer token for reverse-proxied deployments.
 */
@Singleton
class OllamaAiProvider internal constructor(
    private val baseUrlProvider: () -> String,
    private val delayFn: suspend (Long) -> Unit,
    private val defaultModelName: String = DEFAULT_MODEL_NAME,
    private val httpPostFn: (suspend (endpointUrl: String, apiKey: String, requestBody: String) -> AiHttpPostResult)? = null,
) : ContextualAiProvider, IdentifierLookupAiProvider {

    @Inject
    constructor(settingsRepository: SettingsRepository) : this(
        baseUrlProvider = { settingsRepository.getOllamaBaseUrl() },
        delayFn = { millis -> delay(millis) },
        defaultModelName = DEFAULT_MODEL_NAME,
        httpPostFn = null,
    )

    internal fun resolveModelName(modelName: String?): String =
        modelName?.trim()?.takeIf(String::isNotBlank) ?: defaultModelName

    internal fun buildEndpointUrl(): String =
        OpenAiChatCompletionsSupport.normalizeEndpointUrl(
            rawBaseUrl = baseUrlProvider(),
            expectedSuffix = "/api/chat",
            defaultUrl = DEFAULT_BASE_URL,
        )

    internal fun buildOllamaChatRequestJson(
        modelName: String,
        systemPrompt: String,
        userPrompt: String,
    ): String {
        val messages = JSONArray()
            .put(JSONObject().put("role", "system").put("content", systemPrompt))
            .put(JSONObject().put("role", "user").put("content", userPrompt))

        return JSONObject().apply {
            put("model", resolveModelName(modelName))
            put("messages", messages)
            put("stream", false)
            put("format", "json")
            put("options", JSONObject().put("temperature", 0.0).put("num_predict", 8192))
        }.toString()
    }

    internal fun parseOllamaResponseJson(
        responseBody: String,
        documentId: String,
    ): ParsedAiResponse {
        val root = JSONObject(responseBody)
        if (root.has("choices")) {
            return OpenAiChatCompletionsSupport.parseChatCompletionResponseJson(
                responseBody = responseBody,
                documentId = documentId,
                providerLabel = "Ollama",
            )
        }
        val content = root.optJSONObject("message")?.optString("content", "")?.trim().orEmpty()
        val doneReason = root.optString("done_reason", "").trim().lowercase(Locale.ROOT)
        if (doneReason == "length") {
            if (content.isBlank()) return ParsedAiResponse(emptyList(), wasTruncated = true)
            return try {
                AiExtractionCodec.parseJsonResponseWithMetadata(content, documentId).copy(wasTruncated = true)
            } catch (_: JSONException) {
                ParsedAiResponse(emptyList(), wasTruncated = true)
            }
        }
        if (content.isBlank()) {
            return ParsedAiResponse(drafts = emptyList(), wasTruncated = false)
        }
        return AiExtractionCodec.parseJsonResponseWithMetadata(content, documentId)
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
            require(rawText.isNotBlank()) { "Raw text must not be blank." }
            val endpointUrl = buildEndpointUrl()
            val resolvedModelName = resolveModelName(modelName)
            val redactedRawText = PiiRedactor.redactForAi(rawText)
            val redactedPriorContext = PiiRedactor.sanitizeCarryOverContextForAi(priorContext)
            val promptInput = AiExtractionCodec.buildBatchPrompt(redactedRawText, redactedPriorContext)
            val headers = if (apiKey.isNotBlank()) {
                mapOf("Authorization" to "Bearer $apiKey")
            } else {
                emptyMap()
            }

            val parsed = AiExtractionCodec.executeWithRetry(delayFn = delayFn) {
                val today = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE)
                val requestBody = buildOllamaChatRequestJson(
                    modelName = resolvedModelName,
                    systemPrompt = AiExtractionCodec.buildSystemPrompt(today),
                    userPrompt = promptInput,
                )
                val httpResult = httpPostFn?.invoke(endpointUrl, apiKey, requestBody)
                    ?: AiExtractionCodec.executeHttpPost(endpointUrl, headers, requestBody)
                if (httpResult.statusCode !in 200..299) {
                    throw AiApiHttpException(
                        statusCode = httpResult.statusCode,
                        message = OpenAiChatCompletionsSupport.parseHttpErrorMessage(
                            httpResult.statusCode,
                            httpResult.body,
                            "Ollama",
                        ),
                    )
                }
                parseOllamaResponseJson(httpResult.body, documentId)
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
                    Log.e("OllamaAiProvider", "Ollama call failed: ${exception::class.java.simpleName}")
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
            val endpointUrl = buildEndpointUrl()
            val resolvedModelName = resolveModelName(modelName)
            val headers = if (apiKey.isNotBlank()) {
                mapOf("Authorization" to "Bearer $apiKey")
            } else {
                emptyMap()
            }
            val requestBody = buildOllamaChatRequestJson(
                modelName = resolvedModelName,
                systemPrompt = AiExtractionCodec.buildIdentifierLookupSystemPrompt(),
                userPrompt = AiExtractionCodec.buildIdentifierLookupUserPrompt(assets),
            )
            val matches = AiExtractionCodec.executeWithRetry(delayFn = delayFn) {
                val httpResult = httpPostFn?.invoke(endpointUrl, apiKey, requestBody)
                    ?: AiExtractionCodec.executeHttpPost(endpointUrl, headers, requestBody)
                if (httpResult.statusCode !in 200..299) {
                    throw AiApiHttpException(
                        statusCode = httpResult.statusCode,
                        message = OpenAiChatCompletionsSupport.parseHttpErrorMessage(
                            httpResult.statusCode,
                            httpResult.body,
                            "Ollama",
                        ),
                    )
                }
                val root = JSONObject(httpResult.body)
                val content = if (root.has("choices")) {
                    OpenAiChatCompletionsSupport.extractChatCompletionContent(httpResult.body, "Ollama").first
                } else {
                    root.optJSONObject("message")?.optString("content", "")?.trim().orEmpty()
                }
                AiExtractionCodec.parseIdentifierLookupResponse(content)
            }
            Result.success(matches)
        } catch (ce: CancellationException) {
            throw ce
        } catch (exception: Throwable) {
            Result.failure(exception)
        }
    }

    companion object {
        const val DEFAULT_BASE_URL = "http://127.0.0.1:11434"
        const val DEFAULT_MODEL_NAME = "qwen2.5:7b"
    }
}
