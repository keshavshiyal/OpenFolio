package com.openfolio.core.data.remote.ai

import com.openfolio.core.data.local.entity.DraftTransactionEntity
import com.openfolio.core.data.repository.SettingsRepository
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Routes AI document extraction requests to the currently active provider configured in
 * [SettingsRepository] ([AiProviderType.GEMINI], [AiProviderType.GROK],
 * [AiProviderType.OPENAI_COMPATIBLE], or [AiProviderType.OLLAMA]), enforcing Local-Only Mode.
 */
@Singleton
class RoutingAiProvider @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val geminiAiProvider: GeminiAiProvider,
    private val grokAiProvider: GrokAiProvider,
    private val openAiCompatibleAiProvider: OpenAiCompatibleAiProvider,
    private val ollamaAiProvider: OllamaAiProvider,
) : ContextualAiProvider, IdentifierLookupAiProvider {

    private fun checkLocalOnlyPolicy(providerType: AiProviderType): String? {
        if (!settingsRepository.getLocalOnlyMode()) return null
        return when (providerType) {
            AiProviderType.OLLAMA -> {
                val url = settingsRepository.getOllamaBaseUrl()
                if (OpenAiChatCompletionsSupport.isLocalOrLoopbackUrl(url)) null
                else "Local-Only Mode allows only loopback or local-network Ollama hosts."
            }
            AiProviderType.OPENAI_COMPATIBLE -> {
                val url = settingsRepository.getOpenAiBaseUrl()
                if (OpenAiChatCompletionsSupport.isLocalOrLoopbackUrl(url)) null
                else "Local-Only Mode blocks external OpenAI-compatible endpoints."
            }
            AiProviderType.GEMINI, AiProviderType.GROK ->
                "Local-Only Mode is active. Switch to local Ollama or disable Local-Only Mode in Settings."
        }
    }

    private fun activeProvider(): ContextualAiProvider =
        when (settingsRepository.getAiProviderType()) {
            AiProviderType.GEMINI -> geminiAiProvider
            AiProviderType.GROK -> grokAiProvider
            AiProviderType.OPENAI_COMPATIBLE -> openAiCompatibleAiProvider
            AiProviderType.OLLAMA -> ollamaAiProvider
        }

    private fun activeLookupProvider(): IdentifierLookupAiProvider =
        when (settingsRepository.getAiProviderType()) {
            AiProviderType.GEMINI -> geminiAiProvider
            AiProviderType.GROK -> grokAiProvider
            AiProviderType.OPENAI_COMPATIBLE -> openAiCompatibleAiProvider
            AiProviderType.OLLAMA -> ollamaAiProvider
        }

    override suspend fun extractTransactions(
        rawText: String,
        apiKey: String,
        documentId: String,
    ): Result<List<DraftTransactionEntity>> {
        checkLocalOnlyPolicy(settingsRepository.getAiProviderType())?.let {
            return Result.failure(IllegalStateException(it))
        }
        return activeProvider().extractTransactions(rawText, apiKey, documentId)
    }

    override suspend fun extractTransactionsDetailed(
        rawText: String,
        apiKey: String,
        documentId: String,
    ): Result<AiExtractionBatchResult> {
        checkLocalOnlyPolicy(settingsRepository.getAiProviderType())?.let {
            return Result.failure(IllegalStateException(it))
        }
        return activeProvider().extractTransactionsDetailed(rawText, apiKey, documentId)
    }

    override suspend fun extractTransactionsWithContext(
        rawText: String,
        apiKey: String,
        documentId: String,
        priorContext: AiCarryOverContext?,
        modelName: String?,
    ): Result<AiExtractionBatchResult> {
        checkLocalOnlyPolicy(settingsRepository.getAiProviderType())?.let {
            return Result.failure(IllegalStateException(it))
        }
        return activeProvider().extractTransactionsWithContext(
            rawText = rawText,
            apiKey = apiKey,
            documentId = documentId,
            priorContext = priorContext,
            modelName = modelName,
        )
    }

    override suspend fun lookupAssetIdentifiers(
        assets: List<AiAssetLookupQuery>,
        apiKey: String,
        modelName: String?,
    ): Result<List<AiAssetIdentifierMatch>> {
        checkLocalOnlyPolicy(settingsRepository.getAiProviderType())?.let {
            return Result.failure(IllegalStateException(it))
        }
        return activeLookupProvider().lookupAssetIdentifiers(
            assets = assets,
            apiKey = apiKey,
            modelName = modelName,
        )
    }
}
