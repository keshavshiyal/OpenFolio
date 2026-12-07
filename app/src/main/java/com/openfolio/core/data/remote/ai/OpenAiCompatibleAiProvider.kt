package com.openfolio.core.data.remote.ai

import android.util.Log
import com.openfolio.BuildConfig
import com.openfolio.core.data.local.entity.DraftTransactionEntity
import com.openfolio.core.data.repository.SettingsRepository
import com.openfolio.core.utils.PiiRedactor
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Generic OpenAI-compatible Chat Completions AI provider (BYOK), supporting OpenAI,
 * OpenRouter, DeepSeek, Groq, vLLM, LM Studio, or any custom `/chat/completions` base URL.
 */
@Singleton
class OpenAiCompatibleAiProvider internal constructor(
    private val baseUrlProvider: () -> String,
    private val delayFn: suspend (Long) -> Unit,
    private val defaultModelName: String = DEFAULT_MODEL_NAME,
    private val httpPostFn: (suspend (endpointUrl: String, apiKey: String, requestBody: String) -> AiHttpPostResult)? = null,
) : ContextualAiProvider, IdentifierLookupAiProvider {

    @Inject
    constructor(settingsRepository: SettingsRepository) : this(
        baseUrlProvider = { settingsRepository.getOpenAiBaseUrl() },
        delayFn = { millis -> delay(millis) },
        defaultModelName = DEFAULT_MODEL_NAME,
        httpPostFn = null,
    )

    internal fun resolveModelName(modelName: String?): String =
        modelName?.trim()?.takeIf(String::isNotBlank) ?: defaultModelName

    internal fun buildEndpointUrl(): String =
        OpenAiChatCompletionsSupport.normalizeEndpointUrl(
            rawBaseUrl = baseUrlProvider(),
            expectedSuffix = "/chat/completions",
            defaultUrl = DEFAULT_BASE_URL,
        )

    private suspend fun postWithJsonFallback(
        endpointUrl: String,
        apiKey: String,
        modelName: String,
        systemPrompt: String,
        userPrompt: String,
    ): AiHttpPostResult {
        val headers = if (apiKey.isNotBlank()) {
            mapOf("Authorization" to "Bearer $apiKey")
        } else {
            emptyMap()
        }
        val bodyWithJsonFormat = OpenAiChatCompletionsSupport.buildChatCompletionRequestJson(
            modelName = modelName,
            systemPrompt = systemPrompt,
            userPrompt = userPrompt,
            includeJsonResponseFormat = true,
        )
        val firstResult = httpPostFn?.invoke(endpointUrl, apiKey, bodyWithJsonFormat)
            ?: AiExtractionCodec.executeHttpPost(endpointUrl, headers, bodyWithJsonFormat)

        if (firstResult.statusCode == 400 && firstResult.body.contains("response_format", ignoreCase = true)) {
            val fallbackBody = OpenAiChatCompletionsSupport.buildChatCompletionRequestJson(
                modelName = modelName,
                systemPrompt = systemPrompt,
                userPrompt = userPrompt,
                includeJsonResponseFormat = false,
            )
            return httpPostFn?.invoke(endpointUrl, apiKey, fallbackBody)
                ?: AiExtractionCodec.executeHttpPost(endpointUrl, headers, fallbackBody)
        }
        return firstResult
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
            val endpointUrl = buildEndpointUrl()
            val isLocal = OpenAiChatCompletionsSupport.isLocalOrLoopbackUrl(endpointUrl)
            require(isLocal || apiKey.isNotBlank()) { "OpenAI-compatible API key must not be blank for remote endpoints." }
            require(rawText.isNotBlank()) { "Raw text must not be blank." }

            val resolvedModelName = resolveModelName(modelName)
            val redactedRawText = PiiRedactor.redactForAi(rawText)
            val redactedPriorContext = PiiRedactor.sanitizeCarryOverContextForAi(priorContext)
            val promptInput = AiExtractionCodec.buildBatchPrompt(redactedRawText, redactedPriorContext)

            val parsed = AiExtractionCodec.executeWithRetry(delayFn = delayFn) {
                val today = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE)
                val httpResult = postWithJsonFallback(
                    endpointUrl = endpointUrl,
                    apiKey = apiKey,
                    modelName = resolvedModelName,
                    systemPrompt = AiExtractionCodec.buildSystemPrompt(today),
                    userPrompt = promptInput,
                )
                if (httpResult.statusCode !in 200..299) {
                    throw AiApiHttpException(
                        statusCode = httpResult.statusCode,
                        message = OpenAiChatCompletionsSupport.parseHttpErrorMessage(
                            httpResult.statusCode,
                            httpResult.body,
                            "OpenAI-compatible",
                        ),
                    )
                }
                OpenAiChatCompletionsSupport.parseChatCompletionResponseJson(
                    responseBody = httpResult.body,
                    documentId = documentId,
                    providerLabel = "OpenAI-compatible",
                )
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
                    Log.e("OpenAiProvider", "OpenAI-compatible API call failed: ${exception::class.java.simpleName}")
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
            val isLocal = OpenAiChatCompletionsSupport.isLocalOrLoopbackUrl(endpointUrl)
            require(isLocal || apiKey.isNotBlank()) { "OpenAI-compatible API key must not be blank for remote endpoints." }

            val resolvedModelName = resolveModelName(modelName)
            val matches = AiExtractionCodec.executeWithRetry(delayFn = delayFn) {
                val httpResult = postWithJsonFallback(
                    endpointUrl = endpointUrl,
                    apiKey = apiKey,
                    modelName = resolvedModelName,
                    systemPrompt = AiExtractionCodec.buildIdentifierLookupSystemPrompt(),
                    userPrompt = AiExtractionCodec.buildIdentifierLookupUserPrompt(assets),
                )
                if (httpResult.statusCode !in 200..299) {
                    throw AiApiHttpException(
                        statusCode = httpResult.statusCode,
                        message = OpenAiChatCompletionsSupport.parseHttpErrorMessage(
                            httpResult.statusCode,
                            httpResult.body,
                            "OpenAI-compatible",
                        ),
                    )
                }
                val (content, _) = OpenAiChatCompletionsSupport.extractChatCompletionContent(
                    httpResult.body,
                    "OpenAI-compatible",
                )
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
        const val DEFAULT_BASE_URL = "https://api.openai.com/v1"
        const val DEFAULT_MODEL_NAME = "gpt-4o-mini"
    }
}
