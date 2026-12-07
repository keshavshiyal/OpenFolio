package com.openfolio.core.data.remote.market

import com.openfolio.core.data.local.AssetIdentifiersCodec
import com.openfolio.core.data.local.entity.AssetClass
import com.openfolio.core.data.local.entity.AssetEntity
import com.openfolio.core.data.repository.SettingsRepository
import com.openfolio.core.domain.market.AssetPriceError
import com.openfolio.core.domain.market.GoldPriceBasis
import com.openfolio.core.domain.market.MarketPriceProvider
import com.openfolio.core.domain.market.ProviderFetchResult
import com.openfolio.finance.model.MarketQuote
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import org.json.JSONObject

/**
 * Market provider for:
 * - **SGB**: Attempts live NSE tranche quote via Yahoo Finance first (if tranche symbol/ticker exists),
 *   gracefully falling back to 24K Gold per-gram spot price in INR.
 * - **GOLD / COMMODITY**: Fetches 24K pure spot price per gram (XAU / XAG) via keyless goldprice.org JSON
 *   with Yahoo `GC=F` / `SI=F` + FX fallback, supporting International Spot vs India Landed Parity.
 *
 * Privacy: transmits ONLY currency codes and generic spot symbols (`GC=F`, `SI=F`) or validated NSE SGB tickers.
 */
@Singleton
class PreciousMetalAndSgbProvider(
    private val httpClient: MarketHttpClient,
    private val stockMarketPriceProvider: StockMarketPriceProvider,
    private val settingsRepository: SettingsRepository? = null,
    private val nowMillisProvider: () -> Long = { System.currentTimeMillis() },
) : MarketPriceProvider {

    @Inject
    constructor(
        httpClient: MarketHttpClient,
        stockMarketPriceProvider: StockMarketPriceProvider,
        settingsRepository: SettingsRepository,
    ) : this(
        httpClient = httpClient,
        stockMarketPriceProvider = stockMarketPriceProvider,
        settingsRepository = settingsRepository,
        nowMillisProvider = { System.currentTimeMillis() },
    )

    override val providerId: String = SOURCE_GOLD_SPOT
    override val supportedClasses: Set<AssetClass> = setOf(
        AssetClass.GOLD,
        AssetClass.COMMODITY,
        AssetClass.SGB,
    )

    override suspend fun fetchQuotes(
        assets: List<AssetEntity>,
        fxRatesToBase: Map<String, BigDecimal>,
        baseCurrency: String,
    ): ProviderFetchResult {
        if (assets.isEmpty()) return ProviderFetchResult()

        val quotes = mutableListOf<MarketQuote>()
        val patches = mutableListOf<com.openfolio.core.domain.market.AssetIdentifierPatch>()
        val errors = mutableListOf<AssetPriceError>()
        val spotCache = mutableMapOf<Pair<MetalKind, String>, SpotPerGram?>()
        val goldBasis = settingsRepository?.getGoldPriceBasis() ?: GoldPriceBasis.INTERNATIONAL_SPOT

        for (asset in assets) {
            if (asset.assetClass == AssetClass.SGB) {
                val ids = AssetIdentifiersCodec.decode(
                    identifiersJson = asset.identifiersJson,
                    fallbackDisplayName = asset.displayName,
                    fallbackAssetId = asset.id,
                )
                val hasSgbExchangeSymbol = !ids.yahooSymbol.isNullOrBlank() ||
                    (ids.ticker?.startsWith("SGB", ignoreCase = true) == true)

                if (hasSgbExchangeSymbol) {
                    val stockOutcome = stockMarketPriceProvider.fetchSingleAssetQuote(asset, fxRatesToBase, baseCurrency)
                    if (stockOutcome.quote != null) {
                        quotes.add(stockOutcome.quote)
                        stockOutcome.patch?.takeIf { !it.isEmpty }?.let(patches::add)
                        continue
                    }
                }
                // Fallback for unlisted / illiquid SGB tranches: value 1 unit (1g) at 24K Gold spot in INR
                val targetCurrency = asset.currency.trim().uppercase().takeIf { it.length == 3 } ?: "INR"
                val spot = getOrFetchSpot(MetalKind.GOLD, targetCurrency, goldBasis, fxRatesToBase, baseCurrency, spotCache)
                if (spot != null) {
                    val fx = MarketCurrencyConverter.fxToBase(targetCurrency, baseCurrency, fxRatesToBase)
                    quotes.add(
                        MarketQuote(
                            assetId = asset.id,
                            unitPrice = spot.pricePerGram,
                            previousClosePrice = spot.prevClosePerGram,
                            currency = targetCurrency,
                            fxRateToBase = fx,
                            asOfTimestampMillis = spot.timestampMillis,
                            priceDate = spot.priceDate,
                            source = spot.source,
                        ),
                    )
                } else {
                    errors.add(AssetPriceError.NetworkError(asset.id, "Gold spot price unavailable for SGB fallback."))
                }
                continue
            }

            val metalKind = detectMetalKind(asset) ?: continue
            val targetCurrency = asset.currency.trim().uppercase().takeIf { it.length == 3 } ?: baseCurrency
            val spot = getOrFetchSpot(metalKind, targetCurrency, goldBasis, fxRatesToBase, baseCurrency, spotCache)
            if (spot != null) {
                val fx = MarketCurrencyConverter.fxToBase(targetCurrency, baseCurrency, fxRatesToBase)
                quotes.add(
                    MarketQuote(
                        assetId = asset.id,
                        unitPrice = spot.pricePerGram,
                        previousClosePrice = spot.prevClosePerGram,
                        currency = targetCurrency,
                        fxRateToBase = fx,
                        asOfTimestampMillis = spot.timestampMillis,
                        priceDate = spot.priceDate,
                        source = spot.source,
                    ),
                )
            } else {
                errors.add(AssetPriceError.NetworkError(asset.id, "Unable to fetch ${metalKind.name} spot price."))
            }
        }

        return ProviderFetchResult(
            quotes = quotes,
            identifierPatches = patches,
            errors = errors,
        )
    }

    private suspend fun getOrFetchSpot(
        metal: MetalKind,
        currency: String,
        goldBasis: GoldPriceBasis,
        fxRatesToBase: Map<String, BigDecimal>,
        baseCurrency: String,
        cache: MutableMap<Pair<MetalKind, String>, SpotPerGram?>,
    ): SpotPerGram? {
        val key = metal to currency
        if (key in cache) return cache[key]
        val fetched = fetchSpotPerGram(metal, currency, goldBasis, fxRatesToBase, baseCurrency)
        cache[key] = fetched
        return fetched
    }

    private suspend fun fetchSpotPerGram(
        metal: MetalKind,
        currency: String,
        goldBasis: GoldPriceBasis,
        fxRatesToBase: Map<String, BigDecimal>,
        baseCurrency: String,
    ): SpotPerGram? {
        // Primary: goldprice.org keyless JSON returning XAU & XAG per troy oz in requested currency
        val primary = fetchFromGoldPriceOrg(metal, currency, goldBasis)
        if (primary != null) return primary

        // Secondary: gold-api.com keyless spot JSON in USD/oz * FX (avoids Yahoo rate-limit contention)
        val secondary = fetchFromGoldApi(metal, currency, goldBasis, fxRatesToBase, baseCurrency)
        if (secondary != null) return secondary

        // Fallback: Yahoo Finance futures GC=F (Gold) / SI=F (Silver) in USD/oz * FX
        return fetchFromYahooFutures(metal, currency, goldBasis, fxRatesToBase, baseCurrency)
    }

    private suspend fun fetchFromGoldApi(
        metal: MetalKind,
        currency: String,
        goldBasis: GoldPriceBasis,
        fxRatesToBase: Map<String, BigDecimal>,
        baseCurrency: String,
    ): SpotPerGram? {
        val code = if (metal == MetalKind.GOLD) "XAU" else "XAG"
        val url = "https://api.gold-api.com/price/$code"
        return try {
            val resp = httpClient.get(url)
            if (resp.statusCode !in 200..299) return null
            parseGoldApiResponse(resp.body, metal, currency, goldBasis, fxRatesToBase, baseCurrency)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            null
        }
    }

    internal fun parseGoldApiResponse(
        body: String,
        metal: MetalKind,
        currency: String,
        goldBasis: GoldPriceBasis,
        fxRatesToBase: Map<String, BigDecimal>,
        baseCurrency: String,
    ): SpotPerGram? = runCatching {
        val root = JSONObject(body)
        val usdOzPrice = root.optDouble("price", Double.NaN).takeIf { !it.isNaN() && it > 0.0 } ?: return null
        val usdToTarget = MarketCurrencyConverter.conversionRate(
            fromCurrency = "USD",
            toCurrency = currency,
            baseCurrency = baseCurrency,
            fxRatesToBase = fxRatesToBase,
        ) ?: return null

        var perGram = BigDecimal.valueOf(usdOzPrice)
            .multiply(usdToTarget)
            .divide(TROY_OUNCE_GRAMS, 2, RoundingMode.HALF_UP)
        var source = SOURCE_GOLD_SPOT

        if (metal == MetalKind.GOLD && currency.equals("INR", ignoreCase = true) && goldBasis == GoldPriceBasis.INDIA_LANDED_PARITY) {
            perGram = perGram.multiply(INDIA_LANDED_MULTIPLIER).setScale(2, RoundingMode.HALF_UP)
            source = SOURCE_GOLD_INDIA_PARITY
        }

        val now = nowMillisProvider()
        val today = Instant.ofEpochMilli(now).atZone(ZoneOffset.UTC).toLocalDate()
        SpotPerGram(
            pricePerGram = perGram,
            prevClosePerGram = null,
            timestampMillis = now,
            priceDate = today,
            source = source,
        )
    }.getOrNull()

    private suspend fun fetchFromGoldPriceOrg(
        metal: MetalKind,
        currency: String,
        goldBasis: GoldPriceBasis,
    ): SpotPerGram? {
        val cleanCurrency = currency.trim().uppercase()
        if (!Regex("^[A-Z]{3}$").matches(cleanCurrency)) return null
        val url = "https://data-asg.goldprice.org/dbXRates/$cleanCurrency"
        return try {
            val resp = httpClient.get(url)
            if (resp.statusCode !in 200..299) return null
            parseGoldPriceOrgResponse(resp.body, metal, cleanCurrency, goldBasis)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            null
        }
    }

    internal fun parseGoldPriceOrgResponse(
        body: String,
        metal: MetalKind,
        currency: String,
        goldBasis: GoldPriceBasis,
    ): SpotPerGram? = runCatching {
        val root = JSONObject(body)
        val items = root.optJSONArray("items") ?: return null
        if (items.length() == 0) return null
        val item = items.optJSONObject(0) ?: return null

        val priceField = if (metal == MetalKind.GOLD) "xauPrice" else "xagPrice"
        val prevField = if (metal == MetalKind.GOLD) "xauClose" else "xagClose"

        val ozPrice = item.optDouble(priceField, Double.NaN).takeIf { !it.isNaN() && it > 0.0 } ?: return null
        val ozPrev = item.optDouble(prevField, Double.NaN).takeIf { !it.isNaN() && it > 0.0 }

        var perGram = BigDecimal.valueOf(ozPrice).divide(TROY_OUNCE_GRAMS, 2, RoundingMode.HALF_UP)
        var prevPerGram = ozPrev?.let { BigDecimal.valueOf(it).divide(TROY_OUNCE_GRAMS, 2, RoundingMode.HALF_UP) }
        var source = SOURCE_GOLD_SPOT

        if (metal == MetalKind.GOLD && currency.equals("INR", ignoreCase = true) && goldBasis == GoldPriceBasis.INDIA_LANDED_PARITY) {
            perGram = perGram.multiply(INDIA_LANDED_MULTIPLIER).setScale(2, RoundingMode.HALF_UP)
            prevPerGram = prevPerGram?.multiply(INDIA_LANDED_MULTIPLIER)?.setScale(2, RoundingMode.HALF_UP)
            source = SOURCE_GOLD_INDIA_PARITY
        }

        val now = nowMillisProvider()
        val today = Instant.ofEpochMilli(now).atZone(ZoneOffset.UTC).toLocalDate()
        SpotPerGram(
            pricePerGram = perGram,
            prevClosePerGram = prevPerGram,
            timestampMillis = now,
            priceDate = today,
            source = source,
        )
    }.getOrNull()

    private suspend fun fetchFromYahooFutures(
        metal: MetalKind,
        currency: String,
        goldBasis: GoldPriceBasis,
        fxRatesToBase: Map<String, BigDecimal>,
        baseCurrency: String,
    ): SpotPerGram? {
        val symbol = if (metal == MetalKind.GOLD) "GC=F" else "SI=F"
        val usdAsset = AssetEntity(
            id = "_spot_${metal.name}",
            assetClass = AssetClass.COMMODITY,
            displayName = metal.name,
            currency = "USD",
            identifiersJson = """{"yahooSymbol":"$symbol"}""",
        )
        val outcome = stockMarketPriceProvider.fetchSingleAssetQuote(usdAsset, fxRatesToBase, "USD")
        val quote = outcome.quote ?: return null

        val usdToTarget = MarketCurrencyConverter.conversionRate(
            fromCurrency = "USD",
            toCurrency = currency,
            baseCurrency = baseCurrency,
            fxRatesToBase = fxRatesToBase,
        ) ?: return null

        var perGram = quote.unitPrice
            .multiply(usdToTarget)
            .divide(TROY_OUNCE_GRAMS, 2, RoundingMode.HALF_UP)
        var prevPerGram = quote.previousClosePrice?.let { prev ->
            prev.multiply(usdToTarget).divide(TROY_OUNCE_GRAMS, 2, RoundingMode.HALF_UP)
        }
        var source = "YAHOO_$symbol"

        if (metal == MetalKind.GOLD && currency.equals("INR", ignoreCase = true) && goldBasis == GoldPriceBasis.INDIA_LANDED_PARITY) {
            perGram = perGram.multiply(INDIA_LANDED_MULTIPLIER).setScale(2, RoundingMode.HALF_UP)
            prevPerGram = prevPerGram?.multiply(INDIA_LANDED_MULTIPLIER)?.setScale(2, RoundingMode.HALF_UP)
            source = SOURCE_GOLD_INDIA_PARITY
        }

        return SpotPerGram(
            pricePerGram = perGram,
            prevClosePerGram = prevPerGram,
            timestampMillis = quote.asOfTimestampMillis ?: nowMillisProvider(),
            priceDate = quote.priceDate ?: LocalDate.now(ZoneOffset.UTC),
            source = source,
        )
    }

    internal fun detectMetalKind(asset: AssetEntity): MetalKind? {
        if (asset.assetClass == AssetClass.GOLD) return MetalKind.GOLD
        val ids = AssetIdentifiersCodec.decode(asset.identifiersJson)
        val localText = "${asset.displayName} ${ids.ticker.orEmpty()}".lowercase()
        return when {
            localText.contains("silver") || localText.contains("xag") || localText.contains("slv") -> MetalKind.SILVER
            localText.contains("gold") || localText.contains("xau") -> MetalKind.GOLD
            else -> null
        }
    }

    internal enum class MetalKind {
        GOLD,
        SILVER,
    }

    internal data class SpotPerGram(
        val pricePerGram: BigDecimal,
        val prevClosePerGram: BigDecimal?,
        val timestampMillis: Long,
        val priceDate: LocalDate,
        val source: String,
    )

    companion object {
        const val SOURCE_GOLD_SPOT = "GOLD_SPOT_24K"
        const val SOURCE_GOLD_INDIA_PARITY = "GOLD_INDIA_PARITY_24K"
        private val TROY_OUNCE_GRAMS = BigDecimal("31.1034768")
        // 6% customs duty + 3% GST compounded = 1.06 * 1.03 = 1.0918
        private val INDIA_LANDED_MULTIPLIER = BigDecimal("1.0918")
    }
}
