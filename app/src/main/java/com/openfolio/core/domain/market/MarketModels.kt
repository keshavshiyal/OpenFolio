package com.openfolio.core.domain.market

import com.openfolio.core.data.local.entity.AssetClass
import com.openfolio.core.data.local.entity.AssetEntity
import com.openfolio.finance.model.MarketQuote
import java.math.BigDecimal
import java.time.LocalDate

enum class GoldPriceBasis(val label: String, val description: String) {
    INTERNATIONAL_SPOT(
        label = "International 24K Spot",
        description = "Global XAU/XAG spot converted to base currency per gram",
    ),
    INDIA_LANDED_PARITY(
        label = "India Landed / IBJA Parity",
        description = "Includes Indian domestic bullion import duty & GST parity (~9.18%)",
    ),
}

sealed interface AssetPriceError {
    val assetId: String

    data class MissingIdentifier(
        override val assetId: String,
        val hint: String,
    ) : AssetPriceError

    data class RateLimited(
        override val assetId: String,
        val retryAfterSeconds: Long? = null,
    ) : AssetPriceError

    data class NetworkError(
        override val assetId: String,
        val message: String,
    ) : AssetPriceError

    data class UnsupportedOrNotFound(
        override val assetId: String,
        val symbol: String? = null,
    ) : AssetPriceError

    data class ParseError(
        override val assetId: String,
        val message: String,
    ) : AssetPriceError
}

data class AssetIdentifierPatch(
    val assetId: String,
    val isin: String? = null,
    val yahooSymbol: String? = null,
    val amfiSchemeCode: String? = null,
    val coingeckoId: String? = null,
    val exchange: String? = null,
) {
    val isEmpty: Boolean
        get() = isin.isNullOrBlank() &&
            yahooSymbol.isNullOrBlank() &&
            amfiSchemeCode.isNullOrBlank() &&
            coingeckoId.isNullOrBlank() &&
            exchange.isNullOrBlank()
}

data class ProviderFetchResult(
    val quotes: List<MarketQuote> = emptyList(),
    val identifierPatches: List<AssetIdentifierPatch> = emptyList(),
    val errors: List<AssetPriceError> = emptyList(),
)

/**
 * Batch-capable market quote provider for an asset class family.
 *
 * Privacy guarantee: implementations may ONLY transmit standardized public identifiers
 * (ticker, ISIN, AMFI scheme code, CoinGecko coin ID, or ISO currency codes) —
 * NEVER holding quantities, invested amounts, user names, notes, or broker metadata.
 */
interface MarketPriceProvider {
    val providerId: String
    val supportedClasses: Set<AssetClass>

    suspend fun fetchQuotes(
        assets: List<AssetEntity>,
        fxRatesToBase: Map<String, BigDecimal>,
        baseCurrency: String,
    ): ProviderFetchResult
}

data class FxRatesFetchResult(
    val baseCurrency: String,
    val ratesToBase: Map<String, BigDecimal>,
    val rateDate: LocalDate,
    val source: String,
)

interface FxRateProvider {
    suspend fun fetchLatestRates(
        baseCurrency: String,
        targetCurrencies: Set<String>,
    ): Result<FxRatesFetchResult>
}

data class MarketSyncSummary(
    val updatedCount: Int = 0,
    val unchangedCount: Int = 0,
    val missingIdentifierAssetIds: Set<String> = emptySet(),
    val errors: List<AssetPriceError> = emptyList(),
    val syncedAtMillis: Long = System.currentTimeMillis(),
    val wasOfflineOrSkipped: Boolean = false,
    val statusMessage: String? = null,
)

data class MarketSyncState(
    val isSyncing: Boolean = false,
    val lastAttemptAtMillis: Long? = null,
    val lastSuccessAtMillis: Long? = null,
    val lastSummaryMessage: String? = null,
    val lastErrorMessage: String? = null,
)
