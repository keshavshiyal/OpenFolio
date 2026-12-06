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
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject

/**
 * Keyless stock/ETF/REIT/ESOP/listed-bond quote provider backed by Yahoo Finance v8 Chart API
 * (`query1` primary, `query2` mirror) plus ISIN/ticker search resolution.
 *
 * Privacy: transmits ONLY validated public ticker/ISIN/Yahoo symbols. Never transmits displayName,
 * quantities, account details, or invested amounts.
 */
@Singleton
class StockMarketPriceProvider(
    private val httpClient: MarketHttpClient,
    private val delayFn: suspend (Long) -> Unit = { millis -> delay(millis) },
    private val amfiStore: AmfiNavIndexStore? = null,
) : MarketPriceProvider {

    @Inject
    constructor(
        httpClient: MarketHttpClient,
        amfiStore: AmfiNavIndexStore,
    ) : this(
        httpClient = httpClient,
        delayFn = { millis -> delay(millis) },
        amfiStore = amfiStore,
    )

    constructor(
        httpClient: MarketHttpClient,
        delayFn: suspend (Long) -> Unit = { millis -> delay(millis) },
    ) : this(
        httpClient = httpClient,
        delayFn = delayFn,
        amfiStore = null,
    )

    private val yahooRateLimitMutex = Mutex()
    private var lastYahooCallAtMs: Long = 0L

    override val providerId: String = SOURCE_YAHOO
    override val supportedClasses: Set<AssetClass> = setOf(
        AssetClass.STOCK,
        AssetClass.REIT_INVIT,
        AssetClass.ESOP_RSU,
        AssetClass.BOND,
    )

    override suspend fun fetchQuotes(
        assets: List<AssetEntity>,
        fxRatesToBase: Map<String, BigDecimal>,
        baseCurrency: String,
    ): ProviderFetchResult {
        if (assets.isEmpty()) return ProviderFetchResult()

        val quotes = mutableListOf<MarketQuote>()
        val patches = mutableListOf<AssetIdentifierPatch>()
        val errors = mutableListOf<AssetPriceError>()

        for ((index, asset) in assets.withIndex()) {
            val outcome = fetchSingleAssetQuote(asset, fxRatesToBase, baseCurrency)
            outcome.quote?.let(quotes::add)
            outcome.patch?.takeIf { !it.isEmpty }?.let(patches::add)
            val err = outcome.error
            if (err != null) {
                errors.add(err)
                if (err is AssetPriceError.RateLimited) {
                    // Circuit-break remaining batch after backoff retries still hit 429
                    assets.drop(index + 1).forEach { remaining ->
                        errors.add(AssetPriceError.RateLimited(remaining.id, err.retryAfterSeconds))
                    }
                    break
                }
            }
        }

        return ProviderFetchResult(
            quotes = quotes,
            identifierPatches = patches,
            errors = errors,
        )
    }

    internal suspend fun fetchSingleAssetQuote(
        asset: AssetEntity,
        fxRatesToBase: Map<String, BigDecimal>,
        baseCurrency: String,
    ): SingleAssetQuoteOutcome {
        val ids = AssetIdentifiersCodec.decode(
            identifiersJson = asset.identifiersJson,
            fallbackDisplayName = asset.displayName,
            fallbackAssetId = asset.id,
        )

        // Listed bonds only fetch market quotes if an explicit symbol or ISIN is attached; otherwise hold-to-maturity accrual applies
        if (asset.assetClass == AssetClass.BOND && !ids.hasAnyMarketKey) {
            return SingleAssetQuoteOutcome()
        }

        val resolution = resolveCandidateSymbols(asset, ids)
        if (resolution.candidates.isEmpty()) {
            // Secondary fallback: INF... ISINs misclassified under STOCK/OTHER may exist in AMFI NAV catalog
            val isin = ids.isin?.takeIf { SAFE_ISIN_REGEX.matches(it) }
            if (isin != null && isin.startsWith("INF", ignoreCase = true) && amfiStore != null) {
                val amfiQuote = resolveFromAmfiByIsin(asset, isin, fxRatesToBase, baseCurrency)
                if (amfiQuote != null) {
                    return SingleAssetQuoteOutcome(
                        quote = amfiQuote.first,
                        patch = AssetIdentifierPatch(assetId = asset.id, amfiSchemeCode = amfiQuote.second),
                    )
                }
            }
            return SingleAssetQuoteOutcome(
                error = resolution.error ?: AssetPriceError.MissingIdentifier(
                    assetId = asset.id,
                    hint = "Add ticker or ISIN in Edit Details to enable live quotes.",
                ),
            )
        }

        var lastError: AssetPriceError? = null
        for (candidate in resolution.candidates) {
            val result = fetchYahooChart(candidate.symbol, asset, fxRatesToBase, baseCurrency)
            if (result.quote != null) {
                val patch = if (ids.yahooSymbol != candidate.symbol && candidate.shouldCache) {
                    AssetIdentifierPatch(
                        assetId = asset.id,
                        yahooSymbol = candidate.symbol,
                        exchange = candidate.exchange,
                    )
                } else null
                return SingleAssetQuoteOutcome(quote = result.quote, patch = patch)
            }
            lastError = result.error
            if (lastError is AssetPriceError.RateLimited || lastError is AssetPriceError.NetworkError) {
                break
            }
        }

        return SingleAssetQuoteOutcome(
            error = lastError ?: AssetPriceError.UnsupportedOrNotFound(asset.id, resolution.candidates.firstOrNull()?.symbol),
        )
    }

    private suspend fun resolveFromAmfiByIsin(
        asset: AssetEntity,
        isin: String,
        fxRatesToBase: Map<String, BigDecimal>,
        baseCurrency: String,
    ): Pair<MarketQuote, String>? {
        val index = amfiStore?.getOrRefreshIndex(forceRefresh = false)?.getOrNull() ?: return null
        val match = index.byIsin[isin.uppercase()] ?: return null
        val targetCurrency = asset.currency.trim().uppercase().takeIf { it.length == 3 } ?: "INR"
        val convRate = MarketCurrencyConverter.conversionRate(
            fromCurrency = "INR",
            toCurrency = targetCurrency,
            baseCurrency = baseCurrency,
            fxRatesToBase = fxRatesToBase,
        ) ?: return null
        val fx = MarketCurrencyConverter.fxToBase(targetCurrency, baseCurrency, fxRatesToBase)
        return MarketQuote(
            assetId = asset.id,
            unitPrice = match.nav.multiply(convRate),
            previousClosePrice = asset.previousClosePrice,
            currency = targetCurrency,
            fxRateToBase = fx,
            asOfTimestampMillis = System.currentTimeMillis(),
            priceDate = match.navDate,
            source = MutualFundNavProvider.SOURCE_AMFI,
        ) to match.schemeCode
    }

    private suspend fun resolveCandidateSymbols(
        asset: AssetEntity,
        ids: com.openfolio.core.data.local.AssetIdentifiers,
    ): CandidateResolution {
        ids.yahooSymbol?.takeIf { it.isNotBlank() }?.let { explicit ->
            return CandidateResolution(
                candidates = listOf(SymbolCandidate(explicit, inferExchangeFromSymbol(explicit), shouldCache = false)),
            )
        }

        val ticker = ids.ticker?.takeIf { SAFE_SYMBOL_REGEX.matches(it) }
        val isin = ids.isin?.takeIf { SAFE_ISIN_REGEX.matches(it) }
        val hasIndianIsin = isin?.startsWith("IN", ignoreCase = true) == true
        val hasForeignIsin = isin != null && !hasIndianIsin
        val isInr = hasIndianIsin || (!hasForeignIsin && asset.currency.equals("INR", ignoreCase = true))

        if (ticker != null && KNOWN_SUFFIX_REGEX.containsMatchIn(ticker)) {
            return CandidateResolution(
                candidates = listOf(SymbolCandidate(ticker, inferExchangeFromSymbol(ticker), shouldCache = true)),
            )
        }

        // If we have an ISIN (or INR ticker without exchange suffix), resolve via Yahoo Search first using ONLY ISIN/ticker
        val searchQuery = isin ?: ticker
        var searchError: AssetPriceError? = null
        if (searchQuery != null && (isin != null || isInr)) {
            val searchResult = searchYahooSymbol(asset.id, searchQuery, preferIndianExchange = isInr)
            if (searchResult.candidate != null) {
                val searched = searchResult.candidate
                val candidates = mutableListOf(searched)
                if (ticker != null && isInr && searched.symbol != "$ticker.NS") {
                    candidates.add(SymbolCandidate("$ticker.NS", "NSE", shouldCache = true))
                }
                return CandidateResolution(candidates = candidates)
            }
            searchError = searchResult.error
        }

        if (ticker != null) {
            val fallbackCandidates = if (isInr) {
                buildList {
                    add(SymbolCandidate("$ticker.NS", "NSE", shouldCache = true))
                    add(SymbolCandidate("$ticker.BO", "BSE", shouldCache = true))
                    if (!hasIndianIsin) {
                        add(SymbolCandidate(ticker, ids.exchange ?: "GLOBAL", shouldCache = true))
                    }
                }
            } else {
                listOf(SymbolCandidate(ticker, ids.exchange ?: "US", shouldCache = true))
            }
            return CandidateResolution(candidates = fallbackCandidates)
        }

        if (isin != null) {
            return CandidateResolution(
                error = searchError ?: AssetPriceError.UnsupportedOrNotFound(asset.id, isin),
            )
        }

        return CandidateResolution()
    }

    private suspend fun throttledYahooGet(url: String): MarketHttpResponse =
        yahooRateLimitMutex.withLock {
            val now = System.currentTimeMillis()
            val remainingWait = REQUEST_SPACING_MS - (now - lastYahooCallAtMs)
            if (remainingWait > 0L) {
                delayFn(remainingWait)
            }
            try {
                httpClient.get(url)
            } finally {
                lastYahooCallAtMs = System.currentTimeMillis()
            }
        }

    private suspend fun searchYahooSymbol(
        assetId: String,
        publicQuery: String,
        preferIndianExchange: Boolean,
    ): YahooSearchResult {
        val encoded = URLEncoder.encode(publicQuery, StandardCharsets.UTF_8.name())
        val hosts = listOf("query1.finance.yahoo.com", "query2.finance.yahoo.com")
        var lastError: AssetPriceError? = null

        for ((idx, host) in hosts.withIndex()) {
            val url = "https://$host/v1/finance/search?q=$encoded&quotesCount=8&newsCount=0"
            try {
                val resp = throttledYahooGet(url)
                when {
                    resp.statusCode in 200..299 -> {
                        val candidate = parseYahooSearchBestSymbol(resp.body, preferIndianExchange)
                        return YahooSearchResult(candidate = candidate)
                    }
                    resp.statusCode == 429 -> {
                        lastError = AssetPriceError.RateLimited(assetId, resp.retryAfterSeconds)
                        if (idx < hosts.lastIndex) {
                            val backoffMs = ((resp.retryAfterSeconds ?: 2L) * 1000L)
                                .coerceIn(MIN_429_BACKOFF_MS, MAX_429_BACKOFF_MS)
                            delayFn(backoffMs)
                        }
                    }
                    else -> {
                        lastError = AssetPriceError.NetworkError(assetId, "Yahoo search HTTP ${resp.statusCode}")
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                lastError = AssetPriceError.NetworkError(assetId, t.message ?: "Yahoo search network error")
            }
        }
        return YahooSearchResult(error = lastError)
    }

    internal fun parseYahooSearchBestSymbol(
        body: String,
        preferIndianExchange: Boolean,
    ): SymbolCandidate? = runCatching {
        val quotes = JSONObject(body).optJSONArray("quotes") ?: return null
        val candidates = buildList {
            for (i in 0 until quotes.length()) {
                val item = quotes.optJSONObject(i) ?: continue
                val symbol = item.optString("symbol", "").trim().uppercase()
                if (symbol.isBlank()) continue
                val quoteType = item.optString("quoteType", "").trim().uppercase()
                if (quoteType.isNotBlank() && quoteType !in ALLOWED_QUOTE_TYPES) continue
                val exchange = item.optString("exchange", "").trim().uppercase()
                add(SymbolCandidate(symbol, exchange.ifBlank { inferExchangeFromSymbol(symbol) }, shouldCache = true))
            }
        }
        if (candidates.isEmpty()) return null
        if (preferIndianExchange) {
            candidates.firstOrNull { it.symbol.endsWith(".NS") }
                ?: candidates.firstOrNull { it.symbol.endsWith(".BO") }
                ?: candidates.first()
        } else {
            candidates.first()
        }
    }.getOrNull()

    private suspend fun fetchYahooChart(
        symbol: String,
        asset: AssetEntity,
        fxRatesToBase: Map<String, BigDecimal>,
        baseCurrency: String,
    ): ChartFetchResult {
        val encoded = URLEncoder.encode(symbol, StandardCharsets.UTF_8.name())
        val hosts = listOf("query1.finance.yahoo.com", "query2.finance.yahoo.com")
        var lastError: AssetPriceError? = null

        for ((idx, host) in hosts.withIndex()) {
            val url = "https://$host/v8/finance/chart/$encoded?interval=1d&range=5d"
            try {
                val resp = throttledYahooGet(url)
                when {
                    resp.statusCode in 200..299 -> {
                        val quote = parseYahooChartResponse(
                            body = resp.body,
                            asset = asset,
                            fxRatesToBase = fxRatesToBase,
                            baseCurrency = baseCurrency,
                            source = SOURCE_YAHOO,
                        )
                        return if (quote != null) {
                            ChartFetchResult(quote = quote)
                        } else {
                            ChartFetchResult(error = AssetPriceError.UnsupportedOrNotFound(asset.id, symbol))
                        }
                    }
                    resp.statusCode == 429 -> {
                        lastError = AssetPriceError.RateLimited(asset.id, resp.retryAfterSeconds)
                        if (idx < hosts.lastIndex) {
                            val backoffMs = ((resp.retryAfterSeconds ?: 2L) * 1000L)
                                .coerceIn(MIN_429_BACKOFF_MS, MAX_429_BACKOFF_MS)
                            delayFn(backoffMs)
                        }
                    }
                    resp.statusCode == 404 -> {
                        return ChartFetchResult(error = AssetPriceError.UnsupportedOrNotFound(asset.id, symbol))
                    }
                    else -> {
                        lastError = AssetPriceError.NetworkError(asset.id, "HTTP ${resp.statusCode} for $symbol")
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                lastError = AssetPriceError.NetworkError(asset.id, t.message ?: "Network error")
            }
        }
        return ChartFetchResult(error = lastError)
    }

    internal fun parseYahooChartResponse(
        body: String,
        asset: AssetEntity,
        fxRatesToBase: Map<String, BigDecimal>,
        baseCurrency: String,
        source: String = SOURCE_YAHOO,
    ): MarketQuote? = runCatching {
        val root = JSONObject(body)
        val resultArr = root.optJSONObject("chart")?.optJSONArray("result") ?: return null
        if (resultArr.length() == 0) return null
        val first = resultArr.optJSONObject(0) ?: return null
        val meta = first.optJSONObject("meta") ?: return null

        val regularPriceRaw = meta.optDouble("regularMarketPrice", Double.NaN)
        if (regularPriceRaw.isNaN() || regularPriceRaw <= 0.0) return null
        val rawPriceUnscaled = BigDecimal.valueOf(regularPriceRaw)
        val rawCurrency = meta.optString("currency", asset.currency).trim()
        val isSubUnitPence = rawCurrency == "GBp" || rawCurrency == "GBX"
        val rawPrice = if (isSubUnitPence) rawPriceUnscaled.divide(BigDecimal("100"), 6, RoundingMode.HALF_UP) else rawPriceUnscaled

        val quoteCurrency = when {
            isSubUnitPence -> "GBP"
            rawCurrency.uppercase().length == 3 -> rawCurrency.uppercase()
            else -> asset.currency
        }

        val targetCurrency = asset.currency.trim().uppercase().takeIf { it.length == 3 } ?: quoteCurrency
        val convRate = MarketCurrencyConverter.conversionRate(
            fromCurrency = quoteCurrency,
            toCurrency = targetCurrency,
            baseCurrency = baseCurrency,
            fxRatesToBase = fxRatesToBase,
        ) ?: return null

        val price = rawPrice.multiply(convRate).setScale(4, RoundingMode.HALF_UP)

        val marketEpochSeconds = meta.optLong("regularMarketTime", 0L)
        val asOfMillis = if (marketEpochSeconds > 0L) marketEpochSeconds * 1000L else System.currentTimeMillis()
        val exchangeZone = ZoneId.of(
            meta.optString("exchangeTimezoneName", "UTC").ifBlank { "UTC" },
        )
        val priceDate = Instant.ofEpochMilli(asOfMillis).atZone(exchangeZone).toLocalDate()

        val rawPrevClose = resolvePreviousTradingClose(first, meta, priceDate, exchangeZone)?.let {
            if (isSubUnitPence) it.divide(BigDecimal("100"), 6, RoundingMode.HALF_UP) else it
        }
        val prevClose = rawPrevClose?.multiply(convRate)?.setScale(4, RoundingMode.HALF_UP)
        val fx = MarketCurrencyConverter.fxToBase(targetCurrency, baseCurrency, fxRatesToBase)

        MarketQuote(
            assetId = asset.id,
            unitPrice = price,
            previousClosePrice = prevClose,
            currency = targetCurrency,
            fxRateToBase = fx,
            asOfTimestampMillis = asOfMillis,
            priceDate = priceDate,
            source = source,
        )
    }.getOrNull()

    private fun resolvePreviousTradingClose(
        resultObj: JSONObject,
        meta: JSONObject,
        priceDate: LocalDate,
        exchangeZone: ZoneId,
    ): BigDecimal? {
        // Explicit previousClose / regularMarketPreviousClose in meta when available
        val metaPrev = listOf("regularMarketPreviousClose", "previousClose")
            .asSequence()
            .map { meta.optDouble(it, Double.NaN) }
            .firstOrNull { !it.isNaN() && it > 0.0 }
        if (metaPrev != null) {
            return BigDecimal.valueOf(metaPrev).setScale(4, RoundingMode.HALF_UP)
        }

        // Otherwise extract the most recent prior trading day's close from 5d bar series
        val timestamps = resultObj.optJSONArray("timestamp")
        val closes = resultObj.optJSONObject("indicators")
            ?.optJSONArray("quote")
            ?.optJSONObject(0)
            ?.optJSONArray("close")

        if (timestamps != null && closes != null) {
            val len = minOf(timestamps.length(), closes.length())
            for (i in (len - 1) downTo 0) {
                val tsSec = timestamps.optLong(i, 0L)
                val closeVal = closes.optDouble(i, Double.NaN)
                if (tsSec <= 0L || closeVal.isNaN() || closeVal <= 0.0) continue
                val barDate = Instant.ofEpochSecond(tsSec).atZone(exchangeZone).toLocalDate()
                if (barDate.isBefore(priceDate)) {
                    return BigDecimal.valueOf(closeVal).setScale(4, RoundingMode.HALF_UP)
                }
            }
        }

        val chartPrev = meta.optDouble("chartPreviousClose", Double.NaN)
        if (!chartPrev.isNaN() && chartPrev > 0.0) {
            return BigDecimal.valueOf(chartPrev).setScale(4, RoundingMode.HALF_UP)
        }
        return null
    }

    private fun inferExchangeFromSymbol(symbol: String): String = when {
        symbol.endsWith(".NS", ignoreCase = true) -> "NSE"
        symbol.endsWith(".BO", ignoreCase = true) -> "BSE"
        else -> "GLOBAL"
    }

    internal data class SymbolCandidate(
        val symbol: String,
        val exchange: String,
        val shouldCache: Boolean,
    )

    internal data class SingleAssetQuoteOutcome(
        val quote: MarketQuote? = null,
        val patch: AssetIdentifierPatch? = null,
        val error: AssetPriceError? = null,
    )

    private data class ChartFetchResult(
        val quote: MarketQuote? = null,
        val error: AssetPriceError? = null,
    )

    private data class YahooSearchResult(
        val candidate: SymbolCandidate? = null,
        val error: AssetPriceError? = null,
    )

    private data class CandidateResolution(
        val candidates: List<SymbolCandidate> = emptyList(),
        val error: AssetPriceError? = null,
    )

    companion object {
        const val SOURCE_YAHOO = "YAHOO_FINANCE"
        private const val REQUEST_SPACING_MS = 500L
        private const val MIN_429_BACKOFF_MS = 1_500L
        private const val MAX_429_BACKOFF_MS = 4_000L
        private val SAFE_SYMBOL_REGEX = Regex("^[A-Z0-9._\\-&]{1,20}$")
        private val SAFE_ISIN_REGEX = Regex("^[A-Z]{2}[A-Z0-9]{9}[0-9]$")
        private val KNOWN_SUFFIX_REGEX = Regex("\\.(NS|BO|L|TO|AX|SI|PA|DE|HK|KS|T)$", RegexOption.IGNORE_CASE)
        private val ALLOWED_QUOTE_TYPES = setOf("EQUITY", "ETF", "MUTUALFUND", "INDEX")
    }
}
