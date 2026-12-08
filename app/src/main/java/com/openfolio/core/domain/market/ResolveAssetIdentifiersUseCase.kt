package com.openfolio.core.domain.market

import com.openfolio.core.data.local.AssetDetailsCodec
import com.openfolio.core.data.local.AssetIdentifiers
import com.openfolio.core.data.local.AssetIdentifiersCodec
import com.openfolio.core.data.local.entity.AssetClass
import com.openfolio.core.data.local.entity.AssetEntity
import com.openfolio.core.data.local.entity.AssetStatus
import com.openfolio.finance.model.AssetParameters
import com.openfolio.core.data.remote.ai.AiAssetIdentifierMatch
import com.openfolio.core.data.remote.ai.AiAssetLookupQuery
import com.openfolio.core.data.remote.ai.AiProviderType
import com.openfolio.core.data.remote.ai.IdentifierLookupAiProvider
import com.openfolio.core.data.remote.market.AmfiNavIndex
import com.openfolio.core.data.remote.market.AmfiNavIndexStore
import com.openfolio.core.data.remote.market.AmfiSchemeQuote
import com.openfolio.core.data.remote.market.CryptoPriceProvider
import com.openfolio.core.data.remote.market.MarketHttpClient
import com.openfolio.core.data.repository.SettingsRepository
import com.openfolio.core.domain.repository.AssetRepository
import com.openfolio.core.domain.repository.MissingApiKeyException
import com.openfolio.core.utils.AssetNameNormalizer
import com.openfolio.core.utils.PiiRedactor
import java.math.BigDecimal
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject

enum class IdentifierLookupMode {
    PUBLIC_CATALOG,
    AI_ASSISTED,
}

data class AssetIdentifierSuggestion(
    val assetId: String,
    val assetName: String,
    val assetClass: AssetClass,
    val currency: String,
    val currentIdentifiers: AssetIdentifiers,
    val suggestedIsin: String? = null,
    val suggestedTicker: String? = null,
    val suggestedYahooSymbol: String? = null,
    val suggestedAmfiSchemeCode: String? = null,
    val suggestedCoingeckoId: String? = null,
    val suggestedExchange: String? = null,
    val confidence: Int = 0,
    val sourceLabel: String = "",
    val isVerifiedOnline: Boolean = false,
    val verificationNote: String? = null,
) {
    val hasNewIdentifiers: Boolean
        get() = (!suggestedIsin.isNullOrBlank() && suggestedIsin != currentIdentifiers.isin) ||
            (!suggestedTicker.isNullOrBlank() && suggestedTicker != currentIdentifiers.ticker) ||
            (!suggestedYahooSymbol.isNullOrBlank() && suggestedYahooSymbol != currentIdentifiers.yahooSymbol) ||
            (!suggestedAmfiSchemeCode.isNullOrBlank() && suggestedAmfiSchemeCode != currentIdentifiers.amfiSchemeCode) ||
            (!suggestedCoingeckoId.isNullOrBlank() && suggestedCoingeckoId != currentIdentifiers.coingeckoId)
}

data class IdentifierResolutionResult(
    val suggestions: List<AssetIdentifierSuggestion>,
    val scannedAssetCount: Int,
    val statusMessage: String,
)

/**
 * Resolves missing market identifiers (ISIN, ticker, Yahoo symbol, AMFI scheme code, CoinGecko ID)
 * either via keyless public catalog/search endpoints or via the configured BYOK AI provider,
 * cross-verifying every candidate against live quote endpoints before user confirmation.
 */
@Singleton
class ResolveAssetIdentifiersUseCase(
    private val assetRepository: AssetRepository,
    private val settingsRepository: SettingsRepository,
    private val identifierLookupAiProvider: IdentifierLookupAiProvider,
    private val amfiNavIndexStore: AmfiNavIndexStore,
    private val httpClient: MarketHttpClient,
    private val connectivityChecker: NetworkConnectivityChecker,
    private val delayFn: suspend (Long) -> Unit = { millis -> delay(millis) },
) {
    @Inject
    constructor(
        assetRepository: AssetRepository,
        settingsRepository: SettingsRepository,
        identifierLookupAiProvider: IdentifierLookupAiProvider,
        amfiNavIndexStore: AmfiNavIndexStore,
        httpClient: MarketHttpClient,
        connectivityChecker: NetworkConnectivityChecker,
    ) : this(
        assetRepository = assetRepository,
        settingsRepository = settingsRepository,
        identifierLookupAiProvider = identifierLookupAiProvider,
        amfiNavIndexStore = amfiNavIndexStore,
        httpClient = httpClient,
        connectivityChecker = connectivityChecker,
        delayFn = { millis -> delay(millis) },
    )

    suspend fun findCandidateAssets(includeUnquotedWithPartialId: Boolean = true): List<AssetEntity> {
        val allAssets = assetRepository.getAllAssets().first()
        return allAssets.filter { asset ->
            if (asset.status != AssetStatus.ACTIVE || !isTradedAssetEligibleForLookup(asset)) {
                return@filter false
            }
            val ids = AssetIdentifiersCodec.decode(
                identifiersJson = asset.identifiersJson,
                fallbackDisplayName = asset.displayName,
                fallbackAssetId = asset.id,
            )
            when (asset.assetClass) {
                AssetClass.BOND -> {
                    val fi = AssetDetailsCodec.decode(asset.assetClass, asset.detailsJson) as? AssetParameters.FixedIncome
                    val isExplicitlyListed = fi?.isListed == true
                    if (!ids.hasAnyMarketKey) {
                        isExplicitlyListed
                    } else {
                        includeUnquotedWithPartialId && ids.yahooSymbol.isNullOrBlank() && asset.currentPrice == null
                    }
                }
                AssetClass.SGB -> {
                    // SGBs price automatically via 24K spot gold; only offer lookup if user attached a partial exchange key
                    includeUnquotedWithPartialId && ids.hasAnyMarketKey && ids.yahooSymbol.isNullOrBlank() && asset.currentPrice == null
                }
                AssetClass.MUTUAL_FUND -> {
                    if (!ids.hasAnyMarketKey) true
                    else includeUnquotedWithPartialId && (ids.amfiSchemeCode.isNullOrBlank() || ids.isin.isNullOrBlank())
                }
                AssetClass.CRYPTO -> {
                    if (!ids.hasAnyMarketKey) true
                    else includeUnquotedWithPartialId && ids.coingeckoId.isNullOrBlank()
                }
                else -> {
                    if (!ids.hasAnyMarketKey) true
                    else includeUnquotedWithPartialId &&
                        ids.yahooSymbol.isNullOrBlank() &&
                        (asset.currentPrice == null || ids.ticker.isNullOrBlank() || ids.isin.isNullOrBlank())
                }
            }
        }
    }

    private fun isTradedAssetEligibleForLookup(asset: AssetEntity): Boolean {
        if (asset.assetClass !in LOOKUP_ELIGIBLE_CLASSES) return false
        if (asset.assetClass == AssetClass.BOND) {
            val fi = AssetDetailsCodec.decode(asset.assetClass, asset.detailsJson) as? AssetParameters.FixedIncome
            if (fi?.isListed == false) return false
        }
        return true
    }

    suspend fun resolveIdentifiers(
        mode: IdentifierLookupMode,
        targetAssetIds: Set<String>? = null,
    ): Result<IdentifierResolutionResult> {
        if (settingsRepository.getLocalOnlyMode()) {
            return Result.failure(
                IllegalStateException("Local-Only Mode is active. External identifier lookups are disabled."),
            )
        }
        if (!connectivityChecker.isConnected()) {
            return Result.failure(IllegalStateException("Internet connection is required to look up market identifiers."))
        }

        val candidates = if (targetAssetIds != null) {
            assetRepository.getAllAssets().first().filter {
                it.id in targetAssetIds && isTradedAssetEligibleForLookup(it)
            }
        } else {
            findCandidateAssets(includeUnquotedWithPartialId = true)
        }

        if (candidates.isEmpty()) {
            return Result.success(
                IdentifierResolutionResult(
                    suggestions = emptyList(),
                    scannedAssetCount = 0,
                    statusMessage = "All active market holdings already have verified identifiers.",
                ),
            )
        }

        return try {
            val suggestions = when (mode) {
                IdentifierLookupMode.AI_ASSISTED -> resolveViaAiAndVerify(candidates)
                IdentifierLookupMode.PUBLIC_CATALOG -> resolveViaPublicCatalogs(candidates)
            }
            val meaningful = suggestions.filter { it.hasNewIdentifiers }
            val verifiedCount = meaningful.count { it.isVerifiedOnline }
            val message = when {
                meaningful.isEmpty() -> "No additional identifiers found for ${candidates.size} holding${if (candidates.size == 1) "" else "s"}."
                verifiedCount == meaningful.size -> "Found & verified identifiers for ${meaningful.size} holding${if (meaningful.size == 1) "" else "s"}."
                else -> "Found ${meaningful.size} match${if (meaningful.size == 1) "" else "es"} ($verifiedCount verified live)."
            }
            Result.success(
                IdentifierResolutionResult(
                    suggestions = meaningful,
                    scannedAssetCount = candidates.size,
                    statusMessage = message,
                ),
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    suspend fun applySuggestions(suggestions: List<AssetIdentifierSuggestion>): Int {
        if (suggestions.isEmpty()) return 0
        var updatedCount = 0
        val now = System.currentTimeMillis()
        for (suggestion in suggestions) {
            if (!suggestion.hasNewIdentifiers) continue
            val existing = assetRepository.getAssetByIdOnce(suggestion.assetId) ?: continue
            val merged = AssetIdentifiersCodec.merge(
                existingJson = existing.identifiersJson,
                isin = suggestion.suggestedIsin,
                ticker = suggestion.suggestedTicker,
                yahooSymbol = suggestion.suggestedYahooSymbol,
                amfiSchemeCode = suggestion.suggestedAmfiSchemeCode,
                coingeckoId = suggestion.suggestedCoingeckoId,
                exchange = suggestion.suggestedExchange,
            )
            if (merged != existing.identifiersJson) {
                assetRepository.updateAsset(
                    existing.copy(
                        identifiersJson = merged,
                        updatedAt = now,
                    ),
                )
                updatedCount++
            }
        }
        return updatedCount
    }

    suspend fun saveManualIdentifiers(
        assetId: String,
        isin: String? = null,
        ticker: String? = null,
        yahooSymbol: String? = null,
        amfiSchemeCode: String? = null,
        coingeckoId: String? = null,
        exchange: String? = null,
    ): Boolean {
        val existing = assetRepository.getAssetByIdOnce(assetId) ?: return false
        val merged = AssetIdentifiersCodec.merge(
            existingJson = existing.identifiersJson,
            isin = isin,
            ticker = ticker,
            yahooSymbol = yahooSymbol,
            amfiSchemeCode = amfiSchemeCode,
            coingeckoId = coingeckoId,
            exchange = exchange,
        )
        if (merged == existing.identifiersJson) return false
        assetRepository.updateAsset(
            existing.copy(
                identifiersJson = merged,
                updatedAt = System.currentTimeMillis(),
            ),
        )
        return true
    }

    suspend fun searchAmfiSchemes(query: String, limit: Int = 15): List<AmfiSchemeQuote> {
        val trimmed = query.trim()
        if (trimmed.length < 2) return emptyList()
        val index = if (!settingsRepository.getLocalOnlyMode() && connectivityChecker.isConnected()) {
            amfiNavIndexStore.getOrRefreshIndex(forceRefresh = false).getOrNull()
        } else {
            null
        }
        return index?.search(trimmed, limit) ?: amfiNavIndexStore.searchCachedSchemes(trimmed, limit)
    }

    private suspend fun resolveViaAiAndVerify(candidates: List<AssetEntity>): List<AssetIdentifierSuggestion> {
        val providerType = settingsRepository.getAiProviderType()
        val apiKey = settingsRepository.getActiveApiKey().trim()
        val configured = when (providerType) {
            AiProviderType.OLLAMA -> settingsRepository.isActiveAiProviderConfigured() ||
                settingsRepository.getOllamaBaseUrl().isNotBlank()
            AiProviderType.OPENAI_COMPATIBLE -> settingsRepository.isActiveAiProviderConfigured() ||
                (apiKey.isNotBlank() && !settingsRepository.getLocalOnlyMode())
            AiProviderType.GEMINI, AiProviderType.GROK ->
                apiKey.isNotBlank() && !settingsRepository.getLocalOnlyMode()
        }
        if (!configured) {
            throw MissingApiKeyException("${providerType.displayName} is not configured or is blocked by Local-Only Mode.")
        }
        val modelName = settingsRepository.getActiveModelName()

        val amfiIndex = if (candidates.any { it.assetClass == AssetClass.MUTUAL_FUND }) {
            amfiNavIndexStore.getOrRefreshIndex(forceRefresh = false).getOrNull()
        } else {
            null
        }

        val allMatches = mutableMapOf<String, AiAssetIdentifierMatch>()
        for ((batchIdx, batch) in candidates.chunked(AI_BATCH_SIZE).withIndex()) {
            if (batchIdx > 0) delayFn(LOOKUP_SPACING_MS)
            val queries = batch.map { asset ->
                val ids = AssetIdentifiersCodec.decode(asset.identifiersJson, asset.displayName, asset.id)
                AiAssetLookupQuery(
                    assetId = asset.id,
                    displayName = cleanDisplayName(asset.displayName),
                    assetClass = asset.assetClass.name,
                    currency = asset.currency,
                    existingIsin = ids.isin,
                    existingTicker = ids.ticker,
                )
            }
            val batchResult = identifierLookupAiProvider.lookupAssetIdentifiers(
                assets = queries,
                apiKey = apiKey,
                modelName = modelName,
            ).getOrElse { err ->
                val msg = err.message.orEmpty()
                if (msg.contains("429") || msg.contains("RESOURCE_EXHAUSTED", ignoreCase = true) || msg.contains("quota", ignoreCase = true)) {
                    throw IllegalStateException(
                        "${providerType.displayName} API quota/rate limit reached ($msg). " +
                            "Try switching to a Flash/Lite model in AI Settings, use free Online Catalogs below, or add identifiers manually.",
                        err,
                    )
                }
                throw err
            }
            batchResult.forEach { match -> allMatches[match.assetId] = match }
        }

        val suggestions = mutableListOf<AssetIdentifierSuggestion>()
        for (asset in candidates) {
            val ids = AssetIdentifiersCodec.decode(asset.identifiersJson, asset.displayName, asset.id)
            val match = allMatches[asset.id] ?: continue
            suggestions.add(
                verifyAndBuildSuggestion(
                    asset = asset,
                    currentIds = ids,
                    rawMatch = match,
                    amfiIndex = amfiIndex,
                    sourceLabel = "${providerType.displayName} AI",
                ),
            )
        }
        return suggestions
    }

    private suspend fun resolveViaPublicCatalogs(candidates: List<AssetEntity>): List<AssetIdentifierSuggestion> {
        val amfiIndex = if (candidates.any { it.assetClass == AssetClass.MUTUAL_FUND }) {
            amfiNavIndexStore.getOrRefreshIndex(forceRefresh = false).getOrNull()
        } else {
            null
        }

        val suggestions = mutableListOf<AssetIdentifierSuggestion>()
        for ((idx, asset) in candidates.withIndex()) {
            if (idx > 0) delayFn(LOOKUP_SPACING_MS)
            val ids = AssetIdentifiersCodec.decode(asset.identifiersJson, asset.displayName, asset.id)
            val suggestion = when (asset.assetClass) {
                AssetClass.MUTUAL_FUND -> resolveMutualFundPublic(asset, ids, amfiIndex)
                AssetClass.CRYPTO -> resolveCryptoPublic(asset, ids)
                else -> resolveEquityOrBondPublic(asset, ids)
            }
            if (suggestion != null && suggestion.hasNewIdentifiers) {
                suggestions.add(suggestion)
            }
        }
        return suggestions
    }

    private suspend fun resolveMutualFundPublic(
        asset: AssetEntity,
        ids: AssetIdentifiers,
        amfiIndex: AmfiNavIndex?,
    ): AssetIdentifierSuggestion? {
        val cleanName = cleanDisplayName(asset.displayName)
        val amfiMatch = if (amfiIndex != null) {
            ids.amfiSchemeCode?.let { amfiIndex.bySchemeCode[it] }
                ?: ids.isin?.let { amfiIndex.byIsin[it] }
                ?: amfiIndex.findBestSchemeByName(cleanName)
        } else {
            null
        }
        if (amfiMatch != null) {
            return AssetIdentifierSuggestion(
                assetId = asset.id,
                assetName = asset.displayName,
                assetClass = asset.assetClass,
                currency = asset.currency,
                currentIdentifiers = ids,
                suggestedIsin = ids.isin ?: amfiMatch.isinPrimary ?: amfiMatch.isinReinvestment,
                suggestedAmfiSchemeCode = amfiMatch.schemeCode,
                suggestedExchange = "AMFI",
                confidence = 95,
                sourceLabel = "AMFI Catalog",
                isVerifiedOnline = true,
                verificationNote = "NAV ₹${amfiMatch.nav.toPlainString()} (${amfiMatch.schemeName})",
            )
        }

        // Fallback: api.mfapi.in/mf/search?q=<name>
        val encoded = URLEncoder.encode(cleanName, StandardCharsets.UTF_8.name())
        val searchUrl = "https://api.mfapi.in/mf/search?q=$encoded"
        val searchResp = runCatching { httpClient.get(searchUrl) }.getOrNull()
        if (searchResp != null && searchResp.statusCode in 200..299) {
            val bestMfApi = parseBestMfApiSearchMatch(searchResp.body, cleanName)
            if (bestMfApi != null) {
                val navPreview = verifyMfApiScheme(bestMfApi.first)
                return AssetIdentifierSuggestion(
                    assetId = asset.id,
                    assetName = asset.displayName,
                    assetClass = asset.assetClass,
                    currency = asset.currency,
                    currentIdentifiers = ids,
                    suggestedAmfiSchemeCode = bestMfApi.first,
                    suggestedExchange = "AMFI",
                    confidence = 85,
                    sourceLabel = "MFAPI Search",
                    isVerifiedOnline = navPreview != null,
                    verificationNote = navPreview?.let { "NAV ₹$it (${bestMfApi.second})" } ?: bestMfApi.second,
                )
            }
        }
        return null
    }

    private suspend fun resolveCryptoPublic(
        asset: AssetEntity,
        ids: AssetIdentifiers,
    ): AssetIdentifierSuggestion? {
        val cleanName = cleanDisplayName(asset.displayName)
            .replace(Regex("(?i)\\b(wallet|cold storage|exchange|account|coin|token)\\b"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        val tokens = cleanName.uppercase().split(Regex("[^A-Z0-9]+")).filter { it.isNotBlank() }
        val staticTicker = ids.ticker ?: tokens.firstOrNull { it in CryptoPriceProvider.STATIC_TICKER_TO_ID }
        val staticCgId = staticTicker?.let { CryptoPriceProvider.STATIC_TICKER_TO_ID[it] }
        if (staticCgId != null) {
            val livePrice = verifyCoinGeckoId(staticCgId, asset.currency)
            return AssetIdentifierSuggestion(
                assetId = asset.id,
                assetName = asset.displayName,
                assetClass = asset.assetClass,
                currency = asset.currency,
                currentIdentifiers = ids,
                suggestedTicker = staticTicker,
                suggestedCoingeckoId = staticCgId,
                suggestedExchange = "COINGECKO",
                confidence = 95,
                sourceLabel = "CoinGecko Catalog",
                isVerifiedOnline = livePrice != null,
                verificationNote = livePrice?.let { "${asset.currency} $it" },
            )
        }

        val query = (ids.ticker ?: cleanName).takeIf { it.isNotBlank() } ?: return null
        val encoded = URLEncoder.encode(query, StandardCharsets.UTF_8.name())
        val resp = runCatching { httpClient.get("https://api.coingecko.com/api/v3/search?query=$encoded") }.getOrNull()
            ?: return null
        if (resp.statusCode !in 200..299) return null

        val match = parseBestCoinGeckoMatch(resp.body, query) ?: return null
        val livePrice = verifyCoinGeckoId(match.first, asset.currency)
        return AssetIdentifierSuggestion(
            assetId = asset.id,
            assetName = asset.displayName,
            assetClass = asset.assetClass,
            currency = asset.currency,
            currentIdentifiers = ids,
            suggestedTicker = match.second,
            suggestedCoingeckoId = match.first,
            suggestedExchange = "COINGECKO",
            confidence = if (livePrice != null) 90 else 75,
            sourceLabel = "CoinGecko Search",
            isVerifiedOnline = livePrice != null,
            verificationNote = livePrice?.let { "${asset.currency} $it" },
        )
    }

    private suspend fun resolveEquityOrBondPublic(
        asset: AssetEntity,
        ids: AssetIdentifiers,
    ): AssetIdentifierSuggestion? {
        val cleanName = cleanDisplayName(asset.displayName)
        val hasIndianIsin = ids.isin?.startsWith("IN", ignoreCase = true) == true
        val hasForeignIsin = ids.isin != null && !hasIndianIsin
        val isInr = hasIndianIsin || (!hasForeignIsin && asset.currency.equals("INR", ignoreCase = true))

        val queries = listOfNotNull(
            ids.isin,
            ids.ticker,
            cleanName.takeIf { it.isNotBlank() },
            AssetNameNormalizer.normalize(cleanName).replace('_', ' ').takeIf { it.isNotBlank() },
        ).distinct()

        for (query in queries) {
            val searchCandidate = searchYahooSymbolForQuery(query, preferIndianExchange = isInr)
            if (searchCandidate != null) {
                val livePrice = verifyYahooChartSymbol(searchCandidate.symbol)
                if (livePrice != null) {
                    val baseTicker = searchCandidate.symbol.substringBefore('.')
                    return AssetIdentifierSuggestion(
                        assetId = asset.id,
                        assetName = asset.displayName,
                        assetClass = asset.assetClass,
                        currency = asset.currency,
                        currentIdentifiers = ids,
                        suggestedTicker = ids.ticker ?: baseTicker,
                        suggestedYahooSymbol = searchCandidate.symbol,
                        suggestedExchange = searchCandidate.exchange,
                        confidence = 92,
                        sourceLabel = "Yahoo Search",
                        isVerifiedOnline = true,
                        verificationNote = "Live quote: $livePrice (${searchCandidate.symbol})",
                    )
                }
            }
            delayFn(LOOKUP_SPACING_MS)
        }

        // Fallback for Indian stocks via Screener.in company search -> verify .NS / .BO on Yahoo
        if (isInr && cleanName.length >= 3) {
            val screenerTicker = searchScreenerTicker(cleanName)
            if (screenerTicker != null) {
                for ((suffix, exchange) in listOf(".NS" to "NSE", ".BO" to "BSE")) {
                    val sym = "$screenerTicker$suffix"
                    val livePrice = verifyYahooChartSymbol(sym)
                    if (livePrice != null) {
                        return AssetIdentifierSuggestion(
                            assetId = asset.id,
                            assetName = asset.displayName,
                            assetClass = asset.assetClass,
                            currency = asset.currency,
                            currentIdentifiers = ids,
                            suggestedTicker = ids.ticker ?: screenerTicker,
                            suggestedYahooSymbol = sym,
                            suggestedExchange = exchange,
                            confidence = 88,
                            sourceLabel = "Screener + Yahoo",
                            isVerifiedOnline = true,
                            verificationNote = "Live quote: $livePrice ($sym)",
                        )
                    }
                    delayFn(LOOKUP_SPACING_MS)
                }
            }
        }

        return null
    }

    private suspend fun verifyAndBuildSuggestion(
        asset: AssetEntity,
        currentIds: AssetIdentifiers,
        rawMatch: AiAssetIdentifierMatch,
        amfiIndex: AmfiNavIndex?,
        sourceLabel: String,
    ): AssetIdentifierSuggestion {
        var isin = rawMatch.isin ?: currentIds.isin
        var ticker = rawMatch.ticker ?: currentIds.ticker
        var yahooSymbol = rawMatch.yahooSymbol ?: currentIds.yahooSymbol
        var amfiCode = rawMatch.amfiSchemeCode ?: currentIds.amfiSchemeCode
        var coingeckoId = rawMatch.coingeckoId ?: currentIds.coingeckoId
        var exchange = rawMatch.exchange ?: currentIds.exchange
        var verified = false
        var note: String? = null

        when (asset.assetClass) {
            AssetClass.MUTUAL_FUND -> {
                val amfiEntry = if (amfiIndex != null) {
                    amfiCode?.let { amfiIndex.bySchemeCode[it] } ?: isin?.let { amfiIndex.byIsin[it] }
                } else null
                if (amfiEntry != null) {
                    amfiCode = amfiEntry.schemeCode
                    isin = isin ?: amfiEntry.isinPrimary ?: amfiEntry.isinReinvestment
                    exchange = "AMFI"
                    verified = true
                    note = "Verified AMFI NAV ₹${amfiEntry.nav.toPlainString()}"
                } else if (amfiCode != null) {
                    val mfNav = verifyMfApiScheme(amfiCode)
                    if (mfNav != null) {
                        verified = true
                        note = "Verified MFAPI NAV ₹$mfNav"
                    } else {
                        note = "AI suggestion (unverified on AMFI/MFAPI)"
                    }
                }
            }
            AssetClass.CRYPTO -> {
                val resolvedCgId = coingeckoId
                    ?: ticker?.let { CryptoPriceProvider.STATIC_TICKER_TO_ID[it] }
                if (resolvedCgId != null) {
                    coingeckoId = resolvedCgId
                    val price = verifyCoinGeckoId(resolvedCgId, asset.currency)
                    if (price != null) {
                        verified = true
                        exchange = exchange ?: "COINGECKO"
                        note = "Verified ${asset.currency} $price"
                    } else {
                        note = "AI suggestion (unverified on CoinGecko)"
                    }
                }
            }
            else -> {
                val isInr = isin?.startsWith("IN", ignoreCase = true) == true ||
                    (isin == null && asset.currency.equals("INR", ignoreCase = true))
                val candidates = buildList {
                    yahooSymbol?.let(::add)
                    if (ticker != null) {
                        if (isInr) {
                            add("$ticker.NS")
                            add("$ticker.BO")
                        } else {
                            add(ticker)
                        }
                    }
                }.distinct()

                for (sym in candidates) {
                    val price = verifyYahooChartSymbol(sym)
                    if (price != null) {
                        yahooSymbol = sym
                        ticker = ticker ?: sym.substringBefore('.')
                        exchange = exchange ?: if (sym.endsWith(".NS")) "NSE" else if (sym.endsWith(".BO")) "BSE" else "GLOBAL"
                        verified = true
                        note = "Verified live quote: $price ($sym)"
                        break
                    }
                    delayFn(LOOKUP_SPACING_MS)
                }

                if (!verified && isin != null) {
                    val searched = searchYahooSymbolForQuery(isin, preferIndianExchange = isInr)
                    if (searched != null) {
                        val price = verifyYahooChartSymbol(searched.symbol)
                        if (price != null) {
                            yahooSymbol = searched.symbol
                            ticker = ticker ?: searched.symbol.substringBefore('.')
                            exchange = searched.exchange
                            verified = true
                            note = "Verified via ISIN: $price (${searched.symbol})"
                        }
                    }
                }
                if (!verified && (yahooSymbol != null || ticker != null || isin != null)) {
                    note = "AI suggestion (not verified on Yahoo)"
                }
            }
        }

        return AssetIdentifierSuggestion(
            assetId = asset.id,
            assetName = asset.displayName,
            assetClass = asset.assetClass,
            currency = asset.currency,
            currentIdentifiers = currentIds,
            suggestedIsin = isin?.takeIf { it != currentIds.isin },
            suggestedTicker = ticker?.takeIf { it != currentIds.ticker },
            suggestedYahooSymbol = yahooSymbol?.takeIf { it != currentIds.yahooSymbol },
            suggestedAmfiSchemeCode = amfiCode?.takeIf { it != currentIds.amfiSchemeCode },
            suggestedCoingeckoId = coingeckoId?.takeIf { it != currentIds.coingeckoId },
            suggestedExchange = exchange?.takeIf { it != currentIds.exchange },
            confidence = rawMatch.confidence,
            sourceLabel = sourceLabel,
            isVerifiedOnline = verified,
            verificationNote = note,
        )
    }

    private suspend fun searchYahooSymbolForQuery(
        query: String,
        preferIndianExchange: Boolean,
    ): YahooSearchCandidate? {
        val encoded = URLEncoder.encode(query, StandardCharsets.UTF_8.name())
        for (host in listOf("query2.finance.yahoo.com", "query1.finance.yahoo.com")) {
            val url = "https://$host/v1/finance/search?q=$encoded&quotesCount=6&newsCount=0"
            val resp = runCatching { httpClient.get(url) }.getOrNull() ?: continue
            if (resp.statusCode in 200..299) {
                val parsed = parseYahooSearchCandidate(resp.body, preferIndianExchange)
                if (parsed != null) return parsed
            }
            if (resp.statusCode == 429) {
                delayFn(1_500L)
            }
        }
        return null
    }

    private suspend fun verifyYahooChartSymbol(symbol: String): String? {
        val encoded = URLEncoder.encode(symbol, StandardCharsets.UTF_8.name())
        for (host in listOf("query1.finance.yahoo.com", "query2.finance.yahoo.com")) {
            val resp = runCatching {
                httpClient.get("https://$host/v8/finance/chart/$encoded?interval=1d&range=5d")
            }.getOrNull() ?: continue
            if (resp.statusCode in 200..299) {
                val price = runCatching {
                    val meta = JSONObject(resp.body)
                        .optJSONObject("chart")
                        ?.optJSONArray("result")
                        ?.optJSONObject(0)
                        ?.optJSONObject("meta")
                        ?: return@runCatching null
                    val rawPrice = meta.optDouble("regularMarketPrice", Double.NaN)
                    if (rawPrice.isNaN() || rawPrice <= 0.0) null
                    else BigDecimal.valueOf(rawPrice).stripTrailingZeros().toPlainString()
                }.getOrNull()
                if (price != null) return price
            }
            if (resp.statusCode == 429) {
                delayFn(1_500L)
            }
        }
        return null
    }

    private suspend fun searchScreenerTicker(cleanName: String): String? {
        val encoded = URLEncoder.encode(cleanName, StandardCharsets.UTF_8.name())
        val resp = runCatching {
            httpClient.get("https://www.screener.in/api/company/search/?q=$encoded")
        }.getOrNull() ?: return null
        if (resp.statusCode !in 200..299) return null
        return runCatching {
            val arr = JSONArray(resp.body)
            if (arr.length() == 0) return@runCatching null
            val firstUrl = arr.optJSONObject(0)?.optString("url", "").orEmpty()
            // Screener URLs look like "/company/RELIANCE/consolidated/" or "/company/TCS/"
            val match = Regex("/company/([A-Z0-9._\\-&]+)/", RegexOption.IGNORE_CASE).find(firstUrl)
            match?.groupValues?.getOrNull(1)?.trim()?.uppercase()?.takeIf { it.isNotBlank() && !it.all(Char::isDigit) }
        }.getOrNull()
    }

    private suspend fun verifyMfApiScheme(schemeCode: String): String? {
        val clean = schemeCode.filter(Char::isDigit).takeIf(String::isNotBlank) ?: return null
        val resp = runCatching { httpClient.get("https://api.mfapi.in/mf/$clean") }.getOrNull() ?: return null
        if (resp.statusCode !in 200..299) return null
        return runCatching {
            val data = JSONObject(resp.body).optJSONArray("data") ?: return@runCatching null
            if (data.length() == 0) return@runCatching null
            data.optJSONObject(0)?.optString("nav", "")?.trim()?.takeIf {
                it.toBigDecimalOrNull()?.let { bd -> bd > BigDecimal.ZERO } == true
            }
        }.getOrNull()
    }

    private suspend fun verifyCoinGeckoId(coingeckoId: String, currency: String): String? {
        val vs = currency.trim().lowercase().takeIf { it.length == 3 } ?: "inr"
        val encodedId = URLEncoder.encode(coingeckoId, StandardCharsets.UTF_8.name())
        val resp = runCatching {
            httpClient.get("https://api.coingecko.com/api/v3/simple/price?ids=$encodedId&vs_currencies=$vs,usd")
        }.getOrNull() ?: return null
        if (resp.statusCode !in 200..299) return null
        return runCatching {
            val coinObj = JSONObject(resp.body).optJSONObject(coingeckoId) ?: return@runCatching null
            val p = coinObj.optDouble(vs, Double.NaN).takeIf { !it.isNaN() && it > 0.0 }
                ?: coinObj.optDouble("usd", Double.NaN).takeIf { !it.isNaN() && it > 0.0 }
                ?: return@runCatching null
            BigDecimal.valueOf(p).stripTrailingZeros().toPlainString()
        }.getOrNull()
    }

    private fun parseBestMfApiSearchMatch(body: String, query: String): Pair<String, String>? = runCatching {
        val arr = JSONArray(body)
        if (arr.length() == 0) return@runCatching null
        val queryTokens = query.lowercase().split(Regex("[^a-z0-9]+")).filter { it.length >= 2 }.toSet()
        var best: Pair<String, String>? = null
        var bestScore = -1.0
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val code = obj.opt("schemeCode")?.toString()?.filter(Char::isDigit).orEmpty()
            val name = obj.optString("schemeName", "").trim()
            if (code.isBlank() || name.isBlank()) continue
            val nameLower = name.lowercase()
            val matched = if (queryTokens.isEmpty()) 1 else queryTokens.count { nameLower.contains(it) }
            val score = matched.toDouble() / queryTokens.size.coerceAtLeast(1) +
                (if ("direct" in queryTokens && nameLower.contains("direct")) 0.2 else 0.0) +
                (if ("growth" in queryTokens && nameLower.contains("growth")) 0.1 else 0.0)
            if (score > bestScore) {
                bestScore = score
                best = code to name
            }
        }
        best
    }.getOrNull()

    private fun parseBestCoinGeckoMatch(body: String, query: String): Pair<String, String>? = runCatching {
        val coins = JSONObject(body).optJSONArray("coins") ?: return@runCatching null
        val target = query.trim().uppercase()
        var bestId: String? = null
        var bestSym: String? = null
        var bestRank = Int.MAX_VALUE
        for (i in 0 until coins.length()) {
            val obj = coins.optJSONObject(i) ?: continue
            val id = obj.optString("id", "").trim().lowercase()
            val symbol = obj.optString("symbol", "").trim().uppercase()
            val name = obj.optString("name", "").trim()
            if (id.isBlank() || symbol.isBlank()) continue
            val exactMatch = symbol == target || name.equals(query.trim(), ignoreCase = true)
            val rank = obj.optInt("market_cap_rank", Int.MAX_VALUE).let { if (it <= 0) Int.MAX_VALUE else it }
            val effectiveRank = if (exactMatch) rank else rank + 10_000
            if (effectiveRank < bestRank || bestId == null) {
                bestRank = effectiveRank
                bestId = id
                bestSym = symbol
            }
        }
        if (bestId != null && bestSym != null) bestId to bestSym else null
    }.getOrNull()

    private fun parseYahooSearchCandidate(body: String, preferIndianExchange: Boolean): YahooSearchCandidate? = runCatching {
        val quotes = JSONObject(body).optJSONArray("quotes") ?: return@runCatching null
        val candidates = buildList {
            for (i in 0 until quotes.length()) {
                val item = quotes.optJSONObject(i) ?: continue
                val symbol = item.optString("symbol", "").trim().uppercase()
                if (symbol.isBlank()) continue
                val quoteType = item.optString("quoteType", "").trim().uppercase()
                if (quoteType.isNotBlank() && quoteType !in ALLOWED_QUOTE_TYPES) continue
                val exchange = item.optString("exchange", "").trim().uppercase()
                add(YahooSearchCandidate(symbol, exchange.ifBlank { inferExchange(symbol) }))
            }
        }
        if (candidates.isEmpty()) return@runCatching null
        if (preferIndianExchange) {
            candidates.firstOrNull { it.symbol.endsWith(".NS") }
                ?: candidates.firstOrNull { it.symbol.endsWith(".BO") }
                ?: candidates.first()
        } else {
            candidates.first()
        }
    }.getOrNull()

    private fun inferExchange(symbol: String): String = when {
        symbol.endsWith(".NS", ignoreCase = true) -> "NSE"
        symbol.endsWith(".BO", ignoreCase = true) -> "BSE"
        else -> "GLOBAL"
    }

    private fun cleanDisplayName(raw: String): String =
        PiiRedactor.redactForAi(raw)
            .replace(Regex("\\([^)]*\\)"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    private data class YahooSearchCandidate(
        val symbol: String,
        val exchange: String,
    )

    companion object {
        private const val AI_BATCH_SIZE = 20
        private const val LOOKUP_SPACING_MS = 450L
        private val ALLOWED_QUOTE_TYPES = setOf("EQUITY", "ETF", "MUTUALFUND", "INDEX")
        val LOOKUP_ELIGIBLE_CLASSES = setOf(
            AssetClass.STOCK,
            AssetClass.MUTUAL_FUND,
            AssetClass.CRYPTO,
            AssetClass.REIT_INVIT,
            AssetClass.ESOP_RSU,
            AssetClass.SGB,
            AssetClass.BOND,
        )
    }
}
