package com.openfolio.core.domain.market

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.openfolio.core.data.local.AssetDetailsCodec
import com.openfolio.core.data.local.AssetIdentifiersCodec
import com.openfolio.core.data.local.entity.AssetClass
import com.openfolio.core.data.local.entity.AssetStatus
import com.openfolio.core.data.repository.SettingsRepository
import com.openfolio.core.domain.calculator.buildFxRateMap
import com.openfolio.core.domain.repository.AssetRepository
import com.openfolio.finance.engine.PortfolioValuationEngine
import com.openfolio.finance.model.AssetParameters
import dagger.hilt.android.qualifiers.ApplicationContext
import java.math.BigDecimal
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

fun interface NetworkConnectivityChecker {
    fun isConnected(): Boolean
}

@Singleton
class AndroidNetworkConnectivityChecker @Inject constructor(
    @ApplicationContext private val context: Context,
) : NetworkConnectivityChecker {
    override fun isConnected(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
}

/**
 * Coordinates FX rate retrieval and parallel, privacy-safe market price fetching across all
 * registered [MarketPriceProvider]s, validating quotes and gracefully retaining cached prices on error.
 */
@Singleton
class MarketPriceSyncUseCase(
    private val assetRepository: AssetRepository,
    private val fxRateProvider: FxRateProvider,
    private val providers: Set<@JvmSuppressWildcards MarketPriceProvider>,
    private val settingsRepository: SettingsRepository,
    private val connectivityChecker: NetworkConnectivityChecker,
    private val nowMillisProvider: () -> Long = { System.currentTimeMillis() },
) {
    @Inject
    constructor(
        assetRepository: AssetRepository,
        fxRateProvider: FxRateProvider,
        providers: Set<@JvmSuppressWildcards MarketPriceProvider>,
        settingsRepository: SettingsRepository,
        connectivityChecker: NetworkConnectivityChecker,
    ) : this(
        assetRepository = assetRepository,
        fxRateProvider = fxRateProvider,
        providers = providers,
        settingsRepository = settingsRepository,
        connectivityChecker = connectivityChecker,
        nowMillisProvider = { System.currentTimeMillis() },
    )
    private val syncMutex = Mutex()

    private val _syncState = MutableStateFlow(
        MarketSyncState(
            isSyncing = false,
            lastSuccessAtMillis = runCatching { settingsRepository.getLastMarketSyncAtMillis() }.getOrNull(),
            lastSummaryMessage = runCatching { settingsRepository.lastMarketSyncSummaryFlow.value }.getOrNull(),
        ),
    )
    val syncState: StateFlow<MarketSyncState> = _syncState.asStateFlow()

    suspend fun syncPortfolioPrices(
        forceRefresh: Boolean = false,
        targetAssetIds: Set<String>? = null,
    ): MarketSyncSummary {
        if (settingsRepository.getLocalOnlyMode()) {
            val msg = "Local-Only Mode active — external market sync skipped"
            _syncState.update { it.copy(isSyncing = false, lastSummaryMessage = msg) }
            return MarketSyncSummary(
                wasOfflineOrSkipped = true,
                syncedAtMillis = nowMillisProvider(),
                statusMessage = msg,
            )
        }
        if (!connectivityChecker.isConnected()) {
            val msg = "Offline — showing cached prices"
            _syncState.update { it.copy(isSyncing = false, lastErrorMessage = msg) }
            return MarketSyncSummary(
                wasOfflineOrSkipped = true,
                syncedAtMillis = nowMillisProvider(),
                statusMessage = msg,
            )
        }

        return syncMutex.withLock {
            val startMillis = nowMillisProvider()
            _syncState.update {
                it.copy(
                    isSyncing = true,
                    lastAttemptAtMillis = startMillis,
                    lastErrorMessage = null,
                )
            }

            try {
                val baseCurrency = settingsRepository.getBaseCurrency()
                val intervalHours = settingsRepository.getPriceSyncIntervalHours()
                val allAssets = assetRepository.getAllAssets().first()
                val activeAssets = allAssets.filter { asset ->
                    if (targetAssetIds != null) {
                        asset.id in targetAssetIds
                    } else if (asset.status != AssetStatus.ACTIVE || asset.assetClass !in MARKET_SYNC_CLASSES) {
                        false
                    } else if (asset.assetClass == AssetClass.BOND) {
                        // Only sync bonds/debentures that are explicitly listed or have a market key.
                        val decodedIds = AssetIdentifiersCodec.decode(asset.identifiersJson, asset.displayName, asset.id)
                        val fixedParams = AssetDetailsCodec.decode(asset.assetClass, asset.detailsJson) as? AssetParameters.FixedIncome
                        decodedIds.hasAnyMarketKey || fixedParams?.isListed == true
                    } else {
                        true
                    }
                }

                // Skip network calls altogether on non-forced syncs when every eligible asset is still within interval.
                val lastGlobalSuccess = _syncState.value.lastSuccessAtMillis
                val globalWithinCooldown = !forceRefresh &&
                    targetAssetIds == null &&
                    lastGlobalSuccess != null &&
                    startMillis - lastGlobalSuccess < intervalHours * 3_600_000L &&
                    activeAssets.none { asset ->
                        MarketSchedulePolicy.shouldFetchAsset(
                            asset = asset,
                            forceRefresh = false,
                            syncIntervalHours = intervalHours,
                            nowMillis = startMillis,
                        )
                    }
                if (globalWithinCooldown) {
                    val msg = "Market prices are up to date"
                    _syncState.update { it.copy(isSyncing = false, lastSummaryMessage = msg) }
                    return MarketSyncSummary(
                        unchangedCount = activeAssets.size,
                        wasOfflineOrSkipped = true,
                        syncedAtMillis = startMillis,
                        statusMessage = msg,
                    )
                }

                // Step 1: Refresh FX rates for any foreign currency held (plus USD for cross-rate fallbacks)
                val neededCurrencies = buildSet {
                    add("USD")
                    add("INR")
                    allAssets.filter { it.status == AssetStatus.ACTIVE }.forEach {
                        add(it.currency.trim().uppercase())
                    }
                }.filter { it.length == 3 && !it.equals(baseCurrency, ignoreCase = true) }.toSet()

                val cachedFxMap = assetRepository.getAllFxRates().first().buildFxRateMap(baseCurrency)
                val fxMap = if (neededCurrencies.isNotEmpty()) {
                    val fxResult = fxRateProvider.fetchLatestRates(baseCurrency, neededCurrencies).getOrNull()
                    if (fxResult != null) {
                        for ((from, rate) in fxResult.ratesToBase) {
                            if (!from.equals(baseCurrency, ignoreCase = true) && rate > BigDecimal.ZERO) {
                                runCatching {
                                    assetRepository.saveFxRate(
                                        fromCurrency = from,
                                        toCurrency = baseCurrency,
                                        rate = rate,
                                        rateDate = fxResult.rateDate,
                                        source = fxResult.source,
                                    )
                                }
                            }
                        }
                        cachedFxMap + fxResult.ratesToBase
                    } else {
                        cachedFxMap
                    }
                } else {
                    cachedFxMap
                }

                // Step 2: Filter eligible assets by smart market-hours & cooldown policy
                val assetsToFetch = activeAssets.filter { asset ->
                    targetAssetIds != null || MarketSchedulePolicy.shouldFetchAsset(
                        asset = asset,
                        forceRefresh = forceRefresh,
                        syncIntervalHours = intervalHours,
                        nowMillis = startMillis,
                    )
                }
                val skippedCount = activeAssets.size - assetsToFetch.size

                if (assetsToFetch.isEmpty()) {
                    val msg = if (activeAssets.isEmpty()) {
                        "No active market-linked assets"
                    } else {
                        "All market prices are up to date"
                    }
                    _syncState.update {
                        it.copy(
                            isSyncing = false,
                            lastSummaryMessage = msg,
                            lastErrorMessage = null,
                        )
                    }
                    return@withLock MarketSyncSummary(
                        updatedCount = 0,
                        unchangedCount = skippedCount,
                        syncedAtMillis = startMillis,
                        statusMessage = msg,
                    )
                }

                // Step 3: Dispatch providers in parallel by AssetClass
                val providerResults = coroutineScope {
                    providers.mapNotNull { provider ->
                        val matching = assetsToFetch.filter { it.assetClass in provider.supportedClasses }
                        if (matching.isEmpty()) {
                            null
                        } else {
                            async {
                                try {
                                    provider.fetchQuotes(
                                        assets = matching,
                                        fxRatesToBase = fxMap,
                                        baseCurrency = baseCurrency,
                                    )
                                } catch (ce: CancellationException) {
                                    throw ce
                                } catch (t: Throwable) {
                                    ProviderFetchResult(
                                        errors = matching.map {
                                            AssetPriceError.NetworkError(
                                                assetId = it.id,
                                                message = t.message ?: "Provider ${provider.providerId} failed",
                                            )
                                        },
                                    )
                                }
                            }
                        }
                    }.awaitAll()
                }

                val allQuotes = providerResults.flatMap { it.quotes }
                val allPatches = providerResults.flatMap { it.identifierPatches }
                val allErrors = providerResults.flatMap { it.errors }

                // Step 4: Persist auto-resolved symbols (yahooSymbol / amfiSchemeCode / coingeckoId)
                val assetsById = allAssets.associateBy { it.id }
                for (patch in allPatches) {
                    if (patch.isEmpty) continue
                    val existing = assetsById[patch.assetId] ?: continue
                    val mergedIds = AssetIdentifiersCodec.merge(
                        existingJson = existing.identifiersJson,
                        isin = patch.isin,
                        yahooSymbol = patch.yahooSymbol,
                        amfiSchemeCode = patch.amfiSchemeCode,
                        coingeckoId = patch.coingeckoId,
                        exchange = patch.exchange,
                    )
                    if (mergedIds != existing.identifiersJson) {
                        runCatching {
                            assetRepository.updateAsset(
                                existing.copy(
                                    identifiersJson = mergedIds,
                                    updatedAt = startMillis,
                                ),
                            )
                        }
                    }
                }

                // Step 5: Validate and batch-apply market quotes (never clearing cached prices on failure)
                val validQuotes = allQuotes
                    .filter { quote ->
                        PortfolioValuationEngine.isValidMarketQuote(quote) &&
                            quote.unitPrice <= MAX_SANE_UNIT_PRICE
                    }
                    .distinctBy { it.assetId }

                if (validQuotes.isNotEmpty()) {
                    assetRepository.applyMarketQuotes(validQuotes)
                }

                val missingIds = allErrors
                    .filterIsInstance<AssetPriceError.MissingIdentifier>()
                    .map { it.assetId }
                    .toSet()

                val rateLimitedCount = allErrors.count { it is AssetPriceError.RateLimited }
                val summaryMessage = buildSummaryMessage(
                    updatedCount = validQuotes.size,
                    skippedCount = skippedCount,
                    missingCount = missingIds.size,
                    rateLimitedCount = rateLimitedCount,
                    totalErrors = allErrors.size,
                )

                val endMillis = nowMillisProvider()
                if (validQuotes.isNotEmpty() || allErrors.isEmpty()) {
                    settingsRepository.recordMarketSyncResult(endMillis, summaryMessage)
                    _syncState.update {
                        it.copy(
                            isSyncing = false,
                            lastSuccessAtMillis = endMillis,
                            lastSummaryMessage = summaryMessage,
                            lastErrorMessage = if (rateLimitedCount > 0) "Some endpoints rate-limited; using cached quotes" else null,
                        )
                    }
                } else {
                    _syncState.update {
                        it.copy(
                            isSyncing = false,
                            lastSummaryMessage = summaryMessage,
                            lastErrorMessage = summaryMessage,
                        )
                    }
                }

                MarketSyncSummary(
                    updatedCount = validQuotes.size,
                    unchangedCount = skippedCount,
                    missingIdentifierAssetIds = missingIds,
                    errors = allErrors,
                    syncedAtMillis = endMillis,
                    statusMessage = summaryMessage,
                )
            } catch (ce: CancellationException) {
                _syncState.update { it.copy(isSyncing = false) }
                throw ce
            } catch (t: Throwable) {
                val err = t.message ?: "Price sync failed — showing cached prices"
                _syncState.update { it.copy(isSyncing = false, lastErrorMessage = err) }
                MarketSyncSummary(
                    errors = emptyList(),
                    syncedAtMillis = nowMillisProvider(),
                    statusMessage = err,
                )
            }
        }
    }

    private fun buildSummaryMessage(
        updatedCount: Int,
        skippedCount: Int,
        missingCount: Int,
        rateLimitedCount: Int,
        totalErrors: Int,
    ): String = buildString {
        when {
            updatedCount > 0 -> append("Updated $updatedCount holding${if (updatedCount == 1) "" else "s"}")
            skippedCount > 0 && totalErrors == 0 -> append("All market prices up to date")
            rateLimitedCount > 0 -> append("Rate-limited — using cached prices")
            totalErrors > 0 -> append("Could not refresh prices — using cached values")
            else -> append("No quotes updated")
        }
        if (missingCount > 0) {
            append(" • $missingCount missing ticker/ISIN")
        }
    }

    companion object {
        private val MAX_SANE_UNIT_PRICE = BigDecimal("1000000000000")
        val MARKET_SYNC_CLASSES = setOf(
            AssetClass.STOCK,
            AssetClass.MUTUAL_FUND,
            AssetClass.SGB,
            AssetClass.CRYPTO,
            AssetClass.GOLD,
            AssetClass.COMMODITY,
            AssetClass.REIT_INVIT,
            AssetClass.ESOP_RSU,
            AssetClass.BOND,
        )
    }
}
