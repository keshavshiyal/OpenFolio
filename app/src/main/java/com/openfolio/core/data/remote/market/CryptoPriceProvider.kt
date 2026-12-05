package com.openfolio.core.data.remote.market

import com.openfolio.core.data.local.AssetIdentifiersCodec
import com.openfolio.core.data.local.entity.AssetClass
import com.openfolio.core.data.local.entity.AssetEntity
import com.openfolio.core.domain.market.AssetIdentifierPatch
import com.openfolio.core.domain.market.AssetPriceError
import com.openfolio.core.domain.market.MarketPriceProvider
import com.openfolio.core.domain.market.ProviderFetchResult
import com.openfolio.finance.model.MarketQuote
import java.math.BigDecimal
import java.math.RoundingMode
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.ZoneOffset
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import org.json.JSONObject

/**
 * Batched cryptocurrency price provider using CoinGecko keyless Simple Price API,
 * static top-150 ticker mapping, and CoinCap v2 fallback on rate limits.
 *
 * Privacy: transmits ONLY public CoinGecko coin IDs or standardized uppercase ticker symbols.
 */
@Singleton
class CryptoPriceProvider(
    private val httpClient: MarketHttpClient,
    private val nowMillisProvider: () -> Long = { System.currentTimeMillis() },
) : MarketPriceProvider {

    @Inject
    constructor(httpClient: MarketHttpClient) : this(
        httpClient = httpClient,
        nowMillisProvider = { System.currentTimeMillis() },
    )

    override val providerId: String = SOURCE_COINGECKO
    override val supportedClasses: Set<AssetClass> = setOf(AssetClass.CRYPTO)

    override suspend fun fetchQuotes(
        assets: List<AssetEntity>,
        fxRatesToBase: Map<String, BigDecimal>,
        baseCurrency: String,
    ): ProviderFetchResult {
        if (assets.isEmpty()) return ProviderFetchResult()

        val resolvedPairs = mutableListOf<Pair<AssetEntity, String>>()
        val patches = mutableListOf<AssetIdentifierPatch>()
        val errors = mutableListOf<AssetPriceError>()

        for (asset in assets) {
            val ids = AssetIdentifiersCodec.decode(
                identifiersJson = asset.identifiersJson,
                fallbackDisplayName = asset.displayName,
                fallbackAssetId = asset.id,
            )
            val explicitId = ids.coingeckoId?.takeIf { SAFE_COINGECKO_ID_REGEX.matches(it) }
            val ticker = ids.ticker?.takeIf { SAFE_TICKER_REGEX.matches(it) }
            val mappedId = explicitId
                ?: ticker?.let { STATIC_TICKER_TO_ID[it] }
                ?: ticker?.let { searchCoinGeckoId(it) }

            if (mappedId == null) {
                errors.add(
                    AssetPriceError.MissingIdentifier(
                        assetId = asset.id,
                        hint = "Add CoinGecko ID or standard ticker (e.g. BTC, ETH) in Edit Details.",
                    ),
                )
                continue
            }

            if (explicitId == null) {
                patches.add(AssetIdentifierPatch(assetId = asset.id, coingeckoId = mappedId))
            }
            resolvedPairs.add(asset to mappedId)
        }

        if (resolvedPairs.isEmpty()) {
            return ProviderFetchResult(identifierPatches = patches, errors = errors)
        }

        val uniqueIds = resolvedPairs.map { it.second }.distinct()
        val targetCurrencies = (resolvedPairs.map { it.first.currency.uppercase() } + baseCurrency.uppercase() + "USD")
            .distinct()

        // Primary: batched CoinGecko Simple Price call
        val geckoResp = fetchCoinGeckoBatch(uniqueIds, targetCurrencies)
        if (geckoResp.parsedJson != null) {
            val quotes = buildQuotesFromCoinGecko(
                assetsWithId = resolvedPairs,
                json = geckoResp.parsedJson,
                fxRatesToBase = fxRatesToBase,
                baseCurrency = baseCurrency,
                errors = errors,
            )
            return ProviderFetchResult(
                quotes = quotes,
                identifierPatches = patches,
                errors = errors,
            )
        }

        // Fallback: CoinCap v2 batch USD endpoint + FX conversion
        val coinCapQuotes = fetchCoinCapBatch(resolvedPairs, fxRatesToBase, baseCurrency)
        if (coinCapQuotes != null) {
            return ProviderFetchResult(
                quotes = coinCapQuotes,
                identifierPatches = patches,
                errors = errors,
            )
        }

        val batchError = geckoResp.error ?: AssetPriceError.NetworkError(
            assetId = resolvedPairs.first().first.id,
            message = "Crypto price endpoints unavailable.",
        )
        for ((asset, _) in resolvedPairs) {
            errors.add(
                when (batchError) {
                    is AssetPriceError.RateLimited -> AssetPriceError.RateLimited(asset.id, batchError.retryAfterSeconds)
                    is AssetPriceError.NetworkError -> AssetPriceError.NetworkError(asset.id, batchError.message)
                    else -> AssetPriceError.UnsupportedOrNotFound(asset.id, null)
                },
            )
        }

        return ProviderFetchResult(identifierPatches = patches, errors = errors)
    }

    private suspend fun searchCoinGeckoId(ticker: String): String? {
        val encoded = URLEncoder.encode(ticker, StandardCharsets.UTF_8.name())
        val url = "https://api.coingecko.com/api/v3/search?query=$encoded"
        return try {
            val resp = httpClient.get(url)
            if (resp.statusCode !in 200..299) return null
            parseCoinGeckoSearch(resp.body, ticker)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            null
        }
    }

    internal fun parseCoinGeckoSearch(body: String, ticker: String): String? = runCatching {
        val coins = JSONObject(body).optJSONArray("coins") ?: return null
        val target = ticker.trim().uppercase()
        var bestId: String? = null
        var bestRank = Int.MAX_VALUE
        for (i in 0 until coins.length()) {
            val c = coins.optJSONObject(i) ?: continue
            val symbol = c.optString("symbol", "").trim().uppercase()
            if (symbol != target) continue
            val id = c.optString("id", "").trim().lowercase()
            if (id.isBlank()) continue
            val rank = c.optInt("market_cap_rank", Int.MAX_VALUE).let { if (it <= 0) Int.MAX_VALUE else it }
            if (rank < bestRank) {
                bestRank = rank
                bestId = id
            }
        }
        bestId
    }.getOrNull()

    private suspend fun fetchCoinGeckoBatch(
        ids: List<String>,
        currencies: List<String>,
    ): CoinGeckoBatchResult {
        val idsParam = URLEncoder.encode(ids.joinToString(","), StandardCharsets.UTF_8.name())
        val vsParam = URLEncoder.encode(currencies.joinToString(",") { it.lowercase() }, StandardCharsets.UTF_8.name())
        val url = "https://api.coingecko.com/api/v3/simple/price?ids=$idsParam&vs_currencies=$vsParam&include_24hr_change=true&include_last_updated_at=true"
        return try {
            val resp = httpClient.get(url)
            when {
                resp.statusCode in 200..299 -> {
                    val obj = runCatching { JSONObject(resp.body) }.getOrNull()
                    if (obj != null) {
                        CoinGeckoBatchResult(parsedJson = obj)
                    } else {
                        CoinGeckoBatchResult(error = AssetPriceError.ParseError("", "Invalid CoinGecko JSON"))
                    }
                }
                resp.statusCode == 429 -> CoinGeckoBatchResult(
                    error = AssetPriceError.RateLimited("", resp.retryAfterSeconds),
                )
                else -> CoinGeckoBatchResult(
                    error = AssetPriceError.NetworkError("", "CoinGecko HTTP ${resp.statusCode}"),
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            CoinGeckoBatchResult(error = AssetPriceError.NetworkError("", t.message ?: "Network error"))
        }
    }

    internal fun buildQuotesFromCoinGecko(
        assetsWithId: List<Pair<AssetEntity, String>>,
        json: JSONObject,
        fxRatesToBase: Map<String, BigDecimal>,
        baseCurrency: String,
        errors: MutableList<AssetPriceError>,
    ): List<MarketQuote> {
        val nowMillis = nowMillisProvider()
        val quotes = mutableListOf<MarketQuote>()

        for ((asset, cgId) in assetsWithId) {
            val coinObj = json.optJSONObject(cgId)
            if (coinObj == null) {
                errors.add(AssetPriceError.UnsupportedOrNotFound(asset.id, cgId))
                continue
            }
            val nativeCode = asset.currency.trim().uppercase().takeIf { it.length == 3 } ?: "INR"
            val nativeKey = nativeCode.lowercase()
            val directPrice = coinObj.optDouble(nativeKey, Double.NaN)

            val (unitPrice, prevClose) = if (!directPrice.isNaN() && directPrice > 0.0) {
                val p = BigDecimal.valueOf(directPrice)
                val change = coinObj.optDouble("${nativeKey}_24h_change", Double.NaN)
                p to computePreviousCloseFromChangePct(p, change)
            } else {
                val usdPrice = coinObj.optDouble("usd", Double.NaN)
                if (usdPrice.isNaN() || usdPrice <= 0.0) {
                    errors.add(AssetPriceError.UnsupportedOrNotFound(asset.id, cgId))
                    continue
                }
                val convRate = MarketCurrencyConverter.conversionRate("USD", nativeCode, baseCurrency, fxRatesToBase)
                if (convRate == null) {
                    errors.add(AssetPriceError.NetworkError(asset.id, "Missing FX rate USD->$nativeCode"))
                    continue
                }
                val p = BigDecimal.valueOf(usdPrice).multiply(convRate)
                val change = coinObj.optDouble("usd_24h_change", Double.NaN)
                p to computePreviousCloseFromChangePct(p, change)
            }

            val lastUpdatedSec = coinObj.optLong("last_updated_at", 0L)
            val tsMillis = if (lastUpdatedSec > 0L) lastUpdatedSec * 1000L else nowMillis
            val priceDate = Instant.ofEpochMilli(tsMillis).atZone(ZoneOffset.UTC).toLocalDate()
            val fx = MarketCurrencyConverter.fxToBase(nativeCode, baseCurrency, fxRatesToBase)

            quotes.add(
                MarketQuote(
                    assetId = asset.id,
                    unitPrice = unitPrice.setScale(8, RoundingMode.HALF_UP),
                    previousClosePrice = prevClose,
                    currency = nativeCode,
                    fxRateToBase = fx,
                    asOfTimestampMillis = tsMillis,
                    priceDate = priceDate,
                    source = SOURCE_COINGECKO,
                ),
            )
        }
        return quotes
    }

    private suspend fun fetchCoinCapBatch(
        assetsWithId: List<Pair<AssetEntity, String>>,
        fxRatesToBase: Map<String, BigDecimal>,
        baseCurrency: String,
    ): List<MarketQuote>? {
        val idsParam = URLEncoder.encode(assetsWithId.map { it.second }.distinct().joinToString(","), StandardCharsets.UTF_8.name())
        val url = "https://api.coincap.io/v2/assets?ids=$idsParam"
        return try {
            val resp = httpClient.get(url)
            if (resp.statusCode !in 200..299) return null
            parseCoinCapResponse(resp.body, assetsWithId, fxRatesToBase, baseCurrency)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            null
        }
    }

    internal fun parseCoinCapResponse(
        body: String,
        assetsWithId: List<Pair<AssetEntity, String>>,
        fxRatesToBase: Map<String, BigDecimal>,
        baseCurrency: String,
    ): List<MarketQuote>? = runCatching {
        val data = JSONObject(body).optJSONArray("data") ?: return null
        val byId = HashMap<String, Pair<BigDecimal, Double>>()
        for (i in 0 until data.length()) {
            val obj = data.optJSONObject(i) ?: continue
            val id = obj.optString("id", "").trim().lowercase()
            val priceUsd = obj.optString("priceUsd", "").toBigDecimalOrNull()?.takeIf { it > BigDecimal.ZERO } ?: continue
            val change = obj.optString("changePercent24Hr", "").toDoubleOrNull() ?: Double.NaN
            byId[id] = priceUsd to change
        }
        if (byId.isEmpty()) return null

        val now = nowMillisProvider()
        val today = Instant.ofEpochMilli(now).atZone(ZoneOffset.UTC).toLocalDate()
        val usdToBase = if (baseCurrency.equals("USD", ignoreCase = true)) {
            BigDecimal.ONE
        } else {
            fxRatesToBase["USD"] ?: BigDecimal.ONE
        }

        assetsWithId.mapNotNull { (asset, id) ->
            val (priceUsd, change) = byId[id] ?: return@mapNotNull null
            val targetCurrency = asset.currency.trim().uppercase().takeIf { it.length == 3 } ?: "USD"
            val convRate = MarketCurrencyConverter.conversionRate("USD", targetCurrency, baseCurrency, fxRatesToBase)
                ?: return@mapNotNull null
            val finalPrice = priceUsd.multiply(convRate).setScale(8, RoundingMode.HALF_UP)
            val fxToBase = MarketCurrencyConverter.fxToBase(targetCurrency, baseCurrency, fxRatesToBase)

            MarketQuote(
                assetId = asset.id,
                unitPrice = finalPrice,
                previousClosePrice = computePreviousCloseFromChangePct(finalPrice, change),
                currency = targetCurrency,
                fxRateToBase = fxToBase,
                asOfTimestampMillis = now,
                priceDate = today,
                source = SOURCE_COINCAP,
            )
        }
    }.getOrNull()

    internal fun computePreviousCloseFromChangePct(
        price: BigDecimal,
        change24hPct: Double,
    ): BigDecimal? {
        if (change24hPct.isNaN() || change24hPct <= -99.9) return null
        val divisor = BigDecimal.ONE.add(BigDecimal.valueOf(change24hPct).divide(HUNDRED, 8, RoundingMode.HALF_UP))
        if (divisor <= BigDecimal.ZERO) return null
        return price.divide(divisor, 8, RoundingMode.HALF_UP)
    }

    private data class CoinGeckoBatchResult(
        val parsedJson: JSONObject? = null,
        val error: AssetPriceError? = null,
    )

    companion object {
        const val SOURCE_COINGECKO = "COINGECKO"
        const val SOURCE_COINCAP = "COINCAP"
        private val HUNDRED = BigDecimal("100")
        private val SAFE_TICKER_REGEX = Regex("^[A-Z0-9._-]{1,20}$")
        private val SAFE_COINGECKO_ID_REGEX = Regex("^[a-z0-9-]{1,64}$")

        internal val STATIC_TICKER_TO_ID: Map<String, String> = mapOf(
            "BTC" to "bitcoin",
            "XBT" to "bitcoin",
            "ETH" to "ethereum",
            "USDT" to "tether",
            "BNB" to "binancecoin",
            "SOL" to "solana",
            "USDC" to "usd-coin",
            "XRP" to "ripple",
            "DOGE" to "dogecoin",
            "TON" to "the-open-network",
            "ADA" to "cardano",
            "TRX" to "tron",
            "AVAX" to "avalanche-2",
            "SHIB" to "shiba-inu",
            "DOT" to "polkadot",
            "LINK" to "chainlink",
            "BCH" to "bitcoin-cash",
            "NEAR" to "near",
            "LTC" to "litecoin",
            "MATIC" to "matic-network",
            "POL" to "polygon-ecosystem-token",
            "UNI" to "uniswap",
            "ICP" to "internet-computer",
            "APT" to "aptos",
            "ETC" to "ethereum-classic",
            "XLM" to "stellar",
            "ATOM" to "cosmos",
            "ARB" to "arbitrum",
            "OP" to "optimism",
            "FIL" to "filecoin",
            "HBAR" to "hedera-hashgraph",
            "VET" to "vechain",
            "SUI" to "sui",
            "INJ" to "injective-protocol",
            "RUNE" to "thorchain",
            "AAVE" to "aave",
            "MKR" to "maker",
            "ALGO" to "algorand",
            "GRT" to "the-graph",
            "FTM" to "fantom",
            "SAND" to "the-sandbox",
            "MANA" to "decentraland",
            "AXS" to "axie-infinity",
            "PEPE" to "pepe",
            "WIF" to "dogwifcoin",
            "BONK" to "bonk",
            "FLOKI" to "floki",
            "DAI" to "dai",
            "WBTC" to "wrapped-bitcoin",
            "STETH" to "staked-ether",
        )
    }
}
