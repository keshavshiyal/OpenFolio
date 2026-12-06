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
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import org.json.JSONObject

/**
 * Mutual Fund NAV provider combining:
 * 1. Official AMFI `NAVAll.txt` bulk catalog ([AmfiNavIndexStore]) — 1 daily request for all Indian MFs,
 *    auto-resolving ISIN -> AMFI scheme code locally with zero user-holding leakage.
 * 2. `api.mfapi.in` fallback when `amfiindia.com` is unreachable and `amfiSchemeCode` is known.
 */
@Singleton
class MutualFundNavProvider(
    private val amfiStore: AmfiNavIndexStore,
    private val httpClient: MarketHttpClient,
    private val nowMillisProvider: () -> Long = { System.currentTimeMillis() },
) : MarketPriceProvider {

    @Inject
    constructor(
        amfiStore: AmfiNavIndexStore,
        httpClient: MarketHttpClient,
    ) : this(
        amfiStore = amfiStore,
        httpClient = httpClient,
        nowMillisProvider = { System.currentTimeMillis() },
    )

    override val providerId: String = SOURCE_AMFI
    override val supportedClasses: Set<AssetClass> = setOf(AssetClass.MUTUAL_FUND)

    override suspend fun fetchQuotes(
        assets: List<AssetEntity>,
        fxRatesToBase: Map<String, BigDecimal>,
        baseCurrency: String,
    ): ProviderFetchResult {
        if (assets.isEmpty()) return ProviderFetchResult()

        val indexResult = amfiStore.getOrRefreshIndex(forceRefresh = false)
        val index = indexResult.getOrNull()

        val quotes = mutableListOf<MarketQuote>()
        val patches = mutableListOf<AssetIdentifierPatch>()
        val errors = mutableListOf<AssetPriceError>()

        for (asset in assets) {
            val ids = AssetIdentifiersCodec.decode(
                identifiersJson = asset.identifiersJson,
                fallbackDisplayName = asset.displayName,
                fallbackAssetId = asset.id,
            )
            val schemeCode = ids.amfiSchemeCode
            val isin = ids.isin

            val amfiMatch = if (index != null) {
                schemeCode?.let { index.bySchemeCode[it] }
                    ?: isin?.let { index.byIsin[it] }
                    ?: if (schemeCode == null && isin == null) {
                        index.findBestSchemeByName(asset.displayName)
                    } else {
                        null
                    }
            } else {
                null
            }

            if (schemeCode == null && isin == null && amfiMatch == null) {
                errors.add(
                    AssetPriceError.MissingIdentifier(
                        assetId = asset.id,
                        hint = "Link AMFI Scheme Code or ISIN in Edit Details for daily NAV sync.",
                    ),
                )
                continue
            }

            if (amfiMatch != null) {
                val resolvedIsinPatch = if (isin == null) amfiMatch.isinPrimary else null
                val resolvedCodePatch = if (schemeCode == null) amfiMatch.schemeCode else null
                if (resolvedIsinPatch != null || resolvedCodePatch != null) {
                    patches.add(
                        AssetIdentifierPatch(
                            assetId = asset.id,
                            isin = resolvedIsinPatch,
                            amfiSchemeCode = resolvedCodePatch,
                        ),
                    )
                }
                val prevClose = resolvePreviousClose(asset, amfiMatch.navDate)
                val targetCurrency = asset.currency.trim().uppercase().takeIf { it.length == 3 } ?: "INR"
                val convRate = MarketCurrencyConverter.conversionRate(
                    fromCurrency = "INR",
                    toCurrency = targetCurrency,
                    baseCurrency = baseCurrency,
                    fxRatesToBase = fxRatesToBase,
                )
                if (convRate == null) {
                    errors.add(AssetPriceError.NetworkError(asset.id, "Missing FX rate INR->$targetCurrency"))
                    continue
                }
                val unitPrice = amfiMatch.nav.multiply(convRate)
                val fx = MarketCurrencyConverter.fxToBase(targetCurrency, baseCurrency, fxRatesToBase)
                quotes.add(
                    MarketQuote(
                        assetId = asset.id,
                        unitPrice = unitPrice,
                        previousClosePrice = prevClose,
                        currency = targetCurrency,
                        fxRateToBase = fx,
                        asOfTimestampMillis = nowMillisProvider(),
                        priceDate = amfiMatch.navDate,
                        source = SOURCE_AMFI,
                    ),
                )
                continue
            }

            // Fallback: if schemeCode is known and AMFI bulk failed or lacked entry, query api.mfapi.in
            if (schemeCode != null) {
                val mfApiQuote = fetchFromMfApi(asset, schemeCode, fxRatesToBase, baseCurrency)
                if (mfApiQuote != null) {
                    quotes.add(mfApiQuote)
                } else {
                    errors.add(AssetPriceError.UnsupportedOrNotFound(asset.id, schemeCode))
                }
            } else if (index == null) {
                errors.add(
                    AssetPriceError.NetworkError(
                        assetId = asset.id,
                        message = indexResult.exceptionOrNull()?.message ?: "AMFI NAV feed unavailable.",
                    ),
                )
            } else {
                errors.add(AssetPriceError.UnsupportedOrNotFound(asset.id, isin))
            }
        }

        return ProviderFetchResult(
            quotes = quotes,
            identifierPatches = patches,
            errors = errors,
        )
    }

    private suspend fun fetchFromMfApi(
        asset: AssetEntity,
        schemeCode: String,
        fxRatesToBase: Map<String, BigDecimal>,
        baseCurrency: String,
    ): MarketQuote? {
        val cleanCode = schemeCode.filter(Char::isDigit).takeIf(String::isNotBlank) ?: return null
        val url = "https://api.mfapi.in/mf/$cleanCode"
        return try {
            val resp = httpClient.get(url)
            if (resp.statusCode !in 200..299) return null
            parseMfApiResponse(resp.body, asset, fxRatesToBase, baseCurrency)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            null
        }
    }

    internal fun parseMfApiResponse(
        body: String,
        asset: AssetEntity,
        fxRatesToBase: Map<String, BigDecimal>,
        baseCurrency: String,
    ): MarketQuote? = runCatching {
        val root = JSONObject(body)
        val dataArr = root.optJSONArray("data") ?: return null
        if (dataArr.length() == 0) return null
        val latestObj = dataArr.optJSONObject(0) ?: return null
        val nav = latestObj.optString("nav", "").trim().replace(",", "").toBigDecimalOrNull()
            ?.takeIf { it > BigDecimal.ZERO } ?: return null
        val navDate = runCatching {
            LocalDate.parse(latestObj.optString("date", "").trim(), MFAPI_DATE_FORMAT)
        }.getOrElse { LocalDate.now(IST_ZONE) }

        val prevNav = if (dataArr.length() > 1) {
            dataArr.optJSONObject(1)?.optString("nav", "")?.trim()?.replace(",", "")
                ?.toBigDecimalOrNull()?.takeIf { it > BigDecimal.ZERO }
        } else {
            resolvePreviousClose(asset, navDate)
        }

        val targetCurrency = asset.currency.trim().uppercase().takeIf { it.length == 3 } ?: "INR"
        val convRate = MarketCurrencyConverter.conversionRate(
            fromCurrency = "INR",
            toCurrency = targetCurrency,
            baseCurrency = baseCurrency,
            fxRatesToBase = fxRatesToBase,
        ) ?: return null
        val fx = MarketCurrencyConverter.fxToBase(targetCurrency, baseCurrency, fxRatesToBase)

        MarketQuote(
            assetId = asset.id,
            unitPrice = nav.multiply(convRate),
            previousClosePrice = prevNav?.multiply(convRate),
            currency = targetCurrency,
            fxRateToBase = fx,
            asOfTimestampMillis = nowMillisProvider(),
            priceDate = navDate,
            source = SOURCE_MFAPI,
        )
    }.getOrNull()

    private fun resolvePreviousClose(asset: AssetEntity, newNavDate: LocalDate): BigDecimal? {
        val existingPrice = asset.currentPrice?.takeIf { it > BigDecimal.ZERO } ?: return asset.previousClosePrice
        val updatedAt = asset.currentPriceUpdatedAt ?: return asset.previousClosePrice
        val prevDate = Instant.ofEpochMilli(updatedAt).atZone(IST_ZONE).toLocalDate()
        return if (newNavDate.isAfter(prevDate)) existingPrice else asset.previousClosePrice
    }

    companion object {
        const val SOURCE_AMFI = "AMFI_NAV"
        const val SOURCE_MFAPI = "MFAPI_IN"
        private val IST_ZONE = ZoneId.of("Asia/Kolkata")
        private val MFAPI_DATE_FORMAT = DateTimeFormatter.ofPattern("dd-MM-yyyy")
    }
}
