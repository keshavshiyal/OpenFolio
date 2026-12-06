package com.openfolio.core.data.remote.ai

import com.openfolio.core.data.local.entity.DraftTransactionEntity
import com.openfolio.core.data.repository.SettingsRepository
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Routes AI document extraction requests to the currently active BYOK provider
 * configured in [SettingsRepository] ([AiProviderType.GEMINI] or [AiProviderType.GROK]).
 */
@Singleton
class RoutingAiProvider @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val geminiAiProvider: GeminiAiProvider,
    private val grokAiProvider: GrokAiProvider,
) : ContextualAiProvider, IdentifierLookupAiProvider {

    private fun activeProvider(): ContextualAiProvider =
        when (settingsRepository.getAiProviderType()) {
            AiProviderType.GEMINI -> geminiAiProvider
            AiProviderType.GROK -> grokAiProvider
        }

    private fun activeLookupProvider(): IdentifierLookupAiProvider =
        when (settingsRepository.getAiProviderType()) {
            AiProviderType.GEMINI -> geminiAiProvider
            AiProviderType.GROK -> grokAiProvider
        }

    override suspend fun extractTransactions(
        rawText: String,
        apiKey: String,
        documentId: String,
    ): Result<List<DraftTransactionEntity>> =
        activeProvider().extractTransactions(rawText, apiKey, documentId)

    override suspend fun extractTransactionsDetailed(
        rawText: String,
        apiKey: String,
        documentId: String,
    ): Result<AiExtractionBatchResult> =
        activeProvider().extractTransactionsDetailed(rawText, apiKey, documentId)

    override suspend fun extractTransactionsWithContext(
        rawText: String,
        apiKey: String,
        documentId: String,
        priorContext: AiCarryOverContext?,
        modelName: String?,
    ): Result<AiExtractionBatchResult> =
        activeProvider().extractTransactionsWithContext(
            rawText = rawText,
            apiKey = apiKey,
            documentId = documentId,
            priorContext = priorContext,
            modelName = modelName,
        )

    override suspend fun lookupAssetIdentifiers(
        assets: List<AiAssetLookupQuery>,
        apiKey: String,
        modelName: String?,
    ): Result<List<AiAssetIdentifierMatch>> =
        activeLookupProvider().lookupAssetIdentifiers(
            assets = assets,
            apiKey = apiKey,
            modelName = modelName,
        )
}
