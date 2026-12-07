package com.openfolio.core.data.remote.market

import com.openfolio.core.domain.market.FxRateProvider
import com.openfolio.core.domain.market.FxRatesFetchResult
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import org.json.JSONObject

/**
 * Keyless FX rate provider backed by Frankfurter (ECB reference rates) with USD->AED peg
 * triangulation and open.er-api.com fallback for broader currency coverage.
 *
 * Privacy: transmits only 3-letter ISO currency codes.
 */
@Singleton
class FrankfurterFxRateProvider @Inject constructor(
    private val httpClient: MarketHttpClient,
) : FxRateProvider {

    override suspend fun fetchLatestRates(
        baseCurrency: String,
        targetCurrencies: Set<String>,
    ): Result<FxRatesFetchResult> {
        val cleanBase = baseCurrency.trim().uppercase()
        val cleanTargets = targetCurrencies
            .map { it.trim().uppercase() }
            .filter { CURRENCY_CODE_REGEX.matches(it) && !it.equals(cleanBase, ignoreCase = true) }
            .toSet()

        if (!CURRENCY_CODE_REGEX.matches(cleanBase)) {
            return Result.failure(IllegalArgumentException("Invalid base currency: $baseCurrency"))
        }
        if (cleanTargets.isEmpty()) {
            return Result.success(
                FxRatesFetchResult(
                    baseCurrency = cleanBase,
                    ratesToBase = mapOf(cleanBase to BigDecimal.ONE),
                    rateDate = LocalDate.now(),
                    source = SOURCE_FRANKFURTER,
                ),
            )
        }

        // Primary: Frankfurter (queries base=USD so we get a single star-topology USD->X table + AED peg)
        val primary = fetchFromFrankfurterViaUsd(cleanBase, cleanTargets)
        if (primary != null) {
            return Result.success(primary)
        }

        // Secondary fallback: ExchangeRate-API Open Access (supports 160+ currencies incl. AED)
        val secondary = fetchFromOpenErApi(cleanBase, cleanTargets)
        if (secondary != null) {
            return Result.success(secondary)
        }

        return Result.failure(IllegalStateException("Unable to fetch FX rates for $cleanBase from public endpoints."))
    }

    private suspend fun fetchFromFrankfurterViaUsd(
        baseCurrency: String,
        targetCurrencies: Set<String>,
    ): FxRatesFetchResult? {
        val neededNonUsd = (targetCurrencies + baseCurrency)
            .filter { it != "USD" && it != "AED" }
            .toSortedSet()

        if (neededNonUsd.isEmpty()) {
            // Only USD / AED involved -> exact USD-AED peg (1 USD = 3.6725 AED)
            val usdMap = mapOf("USD" to BigDecimal.ONE, "AED" to USD_TO_AED_PEG)
            return buildFromUsdBase(baseCurrency, targetCurrencies, usdMap, LocalDate.now(), SOURCE_FRANKFURTER)
        }

        val symbolsParam = neededNonUsd.joinToString(",")
        val urls = listOf(
            "https://api.frankfurter.dev/v1/latest?base=USD&symbols=$symbolsParam",
            "https://api.frankfurter.app/latest?base=USD&symbols=$symbolsParam",
        )
        for (url in urls) {
            try {
                val resp = httpClient.get(url)
                if (resp.statusCode in 200..299) {
                    val parsed = parseFrankfurterUsdResponse(resp.body, baseCurrency, targetCurrencies)
                    if (parsed != null) return parsed
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                // Try next mirror / fallback
            }
        }
        return null
    }

    internal fun parseFrankfurterUsdResponse(
        body: String,
        baseCurrency: String,
        targetCurrencies: Set<String>,
    ): FxRatesFetchResult? = runCatching {
        val json = JSONObject(body)
        val dateStr = json.optString("date", "").trim()
        val rateDate = runCatching { LocalDate.parse(dateStr) }.getOrElse { LocalDate.now() }
        val ratesObj = json.optJSONObject("rates") ?: return null
        val usdRates = mutableMapOf(
            "USD" to BigDecimal.ONE,
            "AED" to USD_TO_AED_PEG,
        )
        val keys = ratesObj.keys()
        while (keys.hasNext()) {
            val code = keys.next().trim().uppercase()
            val value = ratesObj.optDouble(code, Double.NaN)
            if (!value.isNaN() && value > 0.0) {
                usdRates[code] = BigDecimal.valueOf(value)
            }
        }
        buildFromUsdBase(baseCurrency, targetCurrencies, usdRates, rateDate, SOURCE_FRANKFURTER)
    }.getOrNull()

    private suspend fun fetchFromOpenErApi(
        baseCurrency: String,
        targetCurrencies: Set<String>,
    ): FxRatesFetchResult? {
        return try {
            val resp = httpClient.get("https://open.er-api.com/v6/latest/USD")
            if (resp.statusCode !in 200..299) return null
            parseOpenErApiResponse(resp.body, baseCurrency, targetCurrencies)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            null
        }
    }

    internal fun parseOpenErApiResponse(
        body: String,
        baseCurrency: String,
        targetCurrencies: Set<String>,
    ): FxRatesFetchResult? = runCatching {
        val json = JSONObject(body)
        if (!json.optString("result", "").equals("success", ignoreCase = true)) return null
        val ratesObj = json.optJSONObject("rates") ?: return null
        val usdRates = mutableMapOf("USD" to BigDecimal.ONE)
        val keys = ratesObj.keys()
        while (keys.hasNext()) {
            val code = keys.next().trim().uppercase()
            val value = ratesObj.optDouble(code, Double.NaN)
            if (!value.isNaN() && value > 0.0) {
                usdRates[code] = BigDecimal.valueOf(value)
            }
        }
        buildFromUsdBase(baseCurrency, targetCurrencies, usdRates, LocalDate.now(), SOURCE_ER_API)
    }.getOrNull()

    private fun buildFromUsdBase(
        baseCurrency: String,
        targetCurrencies: Set<String>,
        usdToCurrency: Map<String, BigDecimal>,
        rateDate: LocalDate,
        source: String,
    ): FxRatesFetchResult? {
        val usdToBase = usdToCurrency[baseCurrency] ?: return null
        if (usdToBase <= BigDecimal.ZERO) return null

        val resultMap = mutableMapOf<String, BigDecimal>()
        resultMap[baseCurrency] = BigDecimal.ONE
        for (currency in targetCurrencies) {
            if (currency == baseCurrency) {
                resultMap[currency] = BigDecimal.ONE
                continue
            }
            val usdToSource = usdToCurrency[currency] ?: continue
            if (usdToSource <= BigDecimal.ZERO) continue
            // 1 unit of source = (usdToBase / usdToSource) units of baseCurrency
            resultMap[currency] = usdToBase.divide(usdToSource, 8, RoundingMode.HALF_UP)
        }

        val hasRequestedTargets = targetCurrencies.all { it in resultMap }
        if (!hasRequestedTargets && resultMap.size <= 1) return null

        return FxRatesFetchResult(
            baseCurrency = baseCurrency,
            ratesToBase = resultMap,
            rateDate = rateDate,
            source = source,
        )
    }

    companion object {
        const val SOURCE_FRANKFURTER = "FRANKFURTER"
        const val SOURCE_ER_API = "OPEN_ER_API"
        private val CURRENCY_CODE_REGEX = Regex("^[A-Z]{3}$")
        private val USD_TO_AED_PEG = BigDecimal("3.6725")
    }
}
