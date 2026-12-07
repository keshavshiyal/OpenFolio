package com.openfolio.core.data.remote.ai

import android.util.Log
import com.openfolio.BuildConfig
import com.openfolio.core.data.local.entity.DraftTransactionEntity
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
 * xAI Grok API (BYOK) provider implementing [ContextualAiProvider] via xAI's
 * OpenAI-compatible Chat Completions endpoint (`https://api.x.ai/v1/chat/completions`).
 */
@Singleton
class GrokAiProvider internal constructor(
    private val delayFn: suspend (Long) -> Unit,
    private val defaultModelName: String = DEFAULT_MODEL_NAME,
    private val httpPostFn: (suspend (endpointUrl: String, apiKey: String, requestBody: String) -> AiHttpPostResult)? = null,
) : ContextualAiProvider, IdentifierLookupAiProvider {

    @Inject
    constructor() : this(
        delayFn = { millis -> delay(millis) },
        defaultModelName = DEFAULT_MODEL_NAME,
        httpPostFn = null,
    )

    internal fun resolveModelName(modelName: String?): String =
        modelName?.trim()?.takeIf(String::isNotBlank) ?: defaultModelName

    internal fun buildEndpointUrl(): String = GROK_CHAT_COMPLETIONS_URL

    internal fun buildChatCompletionRequestJson(
        modelName: String,
        systemPrompt: String,
        userPrompt: String,
    ): String = OpenAiChatCompletionsSupport.buildChatCompletionRequestJson(
        modelName = resolveModelName(modelName),
        systemPrompt = systemPrompt,
        userPrompt = userPrompt,
    )

    internal fun extractChatCompletionContent(responseBody: String): Pair<String, String> =
        OpenAiChatCompletionsSupport.extractChatCompletionContent(responseBody, providerLabel = "Grok")

    internal fun parseChatCompletionResponseJson(
        responseBody: String,
        documentId: String,
    ): ParsedAiResponse = OpenAiChatCompletionsSupport.parseChatCompletionResponseJson(
        responseBody = responseBody,
        documentId = documentId,
        providerLabel = "Grok",
    )

    internal fun parseHttpErrorMessage(statusCode: Int, responseBody: String): String =
        OpenAiChatCompletionsSupport.parseHttpErrorMessage(
            statusCode = statusCode,
            responseBody = responseBody,
            providerLabel = "Grok",
        )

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
            require(apiKey.isNotBlank()) { "Grok API key must not be blank." }
            require(rawText.isNotBlank()) { "Raw text must not be blank." }

            val resolvedModelName = resolveModelName(modelName)
            val redactedRawText = PiiRedactor.redactForAi(rawText)
            val redactedPriorContext = PiiRedactor.sanitizeCarryOverContextForAi(priorContext)
            val promptInput = AiExtractionCodec.buildBatchPrompt(redactedRawText, redactedPriorContext)

            val parsed = AiExtractionCodec.executeWithRetry(delayFn = delayFn) {
                val today = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE)
                val requestBody = buildChatCompletionRequestJson(
                    modelName = resolvedModelName,
                    systemPrompt = AiExtractionCodec.buildSystemPrompt(today),
                    userPrompt = promptInput,
                )
                val endpointUrl = buildEndpointUrl()
                val httpResult = httpPostFn?.invoke(endpointUrl, apiKey, requestBody)
                    ?: AiExtractionCodec.executeHttpPost(
                        endpointUrl = endpointUrl,
                        headers = mapOf("Authorization" to "Bearer $apiKey"),
                        requestBody = requestBody,
                    )
                if (httpResult.statusCode !in 200..299) {
                    throw AiApiHttpException(
                        statusCode = httpResult.statusCode,
                        message = parseHttpErrorMessage(httpResult.statusCode, httpResult.body),
                    )
                }
                parseChatCompletionResponseJson(httpResult.body, documentId)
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
                    Log.e("GrokAiProvider", "Grok API call failed: ${exception::class.java.simpleName}")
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
            require(apiKey.isNotBlank()) { "Grok API key must not be blank." }

            val resolvedModelName = resolveModelName(modelName)
            val requestBody = buildChatCompletionRequestJson(
                modelName = resolvedModelName,
                systemPrompt = AiExtractionCodec.buildIdentifierLookupSystemPrompt(),
                userPrompt = AiExtractionCodec.buildIdentifierLookupUserPrompt(assets),
            )
            val endpointUrl = buildEndpointUrl()
            val matches = AiExtractionCodec.executeWithRetry(delayFn = delayFn) {
                val httpResult = httpPostFn?.invoke(endpointUrl, apiKey, requestBody)
                    ?: AiExtractionCodec.executeHttpPost(
                        endpointUrl = endpointUrl,
                        headers = mapOf("Authorization" to "Bearer $apiKey"),
                        requestBody = requestBody,
                    )
                if (httpResult.statusCode !in 200..299) {
                    throw AiApiHttpException(
                        statusCode = httpResult.statusCode,
                        message = parseHttpErrorMessage(httpResult.statusCode, httpResult.body),
                    )
                }
                val (content, _) = extractChatCompletionContent(httpResult.body)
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
        const val DEFAULT_MODEL_NAME = "grok-4.3"
        const val GROK_CHAT_COMPLETIONS_URL = "https://api.x.ai/v1/chat/completions"
    }
}
