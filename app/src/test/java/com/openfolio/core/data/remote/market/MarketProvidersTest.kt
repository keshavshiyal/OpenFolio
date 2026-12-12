package com.openfolio.core.data.remote.market

import com.openfolio.core.data.local.entity.AssetClass
import com.openfolio.core.data.local.entity.AssetEntity
import com.openfolio.core.data.repository.SettingsRepository
import com.openfolio.core.domain.market.AssetPriceError
import com.openfolio.core.domain.market.GoldPriceBasis
import java.io.File
import java.math.BigDecimal
import java.nio.file.Files
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

class MarketProvidersTest {

    private class FakeHttpClient(
        private val routes: Map<String, MarketHttpResponse> = emptyMap(),
        private val lineRoutes: Map<String, Pair<Int, List<String>>> = emptyMap(),
    ) : MarketHttpClient {
        val requestedUrls = mutableListOf<String>()

        override suspend fun get(url: String, headers: Map<String, String>, timeoutMs: Int): MarketHttpResponse {
            requestedUrls.add(url)
            routes.entries.firstOrNull { (pattern, _) -> url.contains(pattern) }?.let { return it.value }
            return MarketHttpResponse(404, "{}")
        }

        override suspend fun streamLines(
            url: String,
            headers: Map<String, String>,
            timeoutMs: Int,
            onLine: (String) -> Unit,
        ): Int {
            requestedUrls.add(url)
            val (status, lines) = lineRoutes.entries.firstOrNull { (pattern, _) -> url.contains(pattern) }?.value
                ?: return 404
            if (status in 200..299) {
                lines.forEach(onLine)
            }
            return status
        }
    }

    @Test
    fun frankfurterTriangulatesUsdAndAedPegAndFallsBackToOpenErApi() = runTest {
        val http = FakeHttpClient(
            routes = mapOf(
                "frankfurter.dev" to MarketHttpResponse(
                    200,
                    """{"date":"2026-12-04","base":"USD","rates":{"INR":85.0,"EUR":0.92}}""",
                ),
            ),
        )
        val provider = FrankfurterFxRateProvider(http)
        val res = provider.fetchLatestRates("INR", setOf("USD", "EUR", "AED")).getOrThrow()

        assertEquals(0, BigDecimal("85.00000000").compareTo(res.ratesToBase["USD"]!!))
        // 1 EUR = 85 / 0.92 INR = 92.39130435
        assertTrue(res.ratesToBase["EUR"]!! > BigDecimal("92.30"))
        // 1 AED = 85 / 3.6725 INR = 23.14499660
        assertTrue(res.ratesToBase["AED"]!! > BigDecimal("23.10"))

        val fallbackHttp = FakeHttpClient(
            routes = mapOf(
                "frankfurter" to MarketHttpResponse(503, ""),
                "open.er-api.com" to MarketHttpResponse(
                    200,
                    """{"result":"success","rates":{"USD":1,"INR":86.0,"AED":3.6725}}""",
                ),
            ),
        )
        val fallbackRes = FrankfurterFxRateProvider(fallbackHttp)
            .fetchLatestRates("INR", setOf("USD", "AED"))
            .getOrThrow()
        assertEquals(FrankfurterFxRateProvider.SOURCE_ER_API, fallbackRes.source)
        assertEquals(0, BigDecimal("86.00000000").compareTo(fallbackRes.ratesToBase["USD"]!!))
    }

    @Test
    fun stockProviderResolvesIsinWithoutSendingDisplayNameOrQuantitiesAndHandlesRateLimit() = runTest {
        val reliance = AssetEntity(
            id = "rel_secret_id",
            assetClass = AssetClass.STOCK,
            displayName = "Keshav Private Reliance Holding",
            currency = "INR",
            totalQuantity = BigDecimal("42.5"),
            totalInvested = BigDecimal("120000"),
            identifiersJson = """{"isin":"INE002A01018"}""",
        )
        val tcs = AssetEntity(
            id = "tcs_id",
            assetClass = AssetClass.STOCK,
            displayName = "TCS Private Account",
            currency = "INR",
            identifiersJson = """{"yahooSymbol":"TCS.NS"}""",
        )

        val http = FakeHttpClient(
            routes = mapOf(
                "finance/search" to MarketHttpResponse(
                    200,
                    """{"quotes":[{"symbol":"RELIANCE.NS","quoteType":"EQUITY","exchange":"NSI"}]}""",
                ),
                "chart/RELIANCE.NS" to MarketHttpResponse(
                    200,
                    """{"chart":{"result":[{"meta":{"regularMarketPrice":2950.5,"chartPreviousClose":2900.0,"currency":"INR","regularMarketTime":1764843000,"exchangeTimezoneName":"Asia/Kolkata"}}]}}""",
                ),
                "chart/TCS.NS" to MarketHttpResponse(429, "", retryAfterSeconds = 60L),
            ),
        )
        val provider = StockMarketPriceProvider(http, delayFn = {})
        val result = provider.fetchQuotes(listOf(reliance, tcs), emptyMap(), "INR")

        // Strict privacy assertion: no URL contains displayName, quantity, or invested amount
        http.requestedUrls.forEach { url ->
            assertFalse(url.contains("Keshav", ignoreCase = true))
            assertFalse(url.contains("Private", ignoreCase = true))
            assertFalse(url.contains("42.5"))
            assertFalse(url.contains("120000"))
        }

        assertEquals(1, result.quotes.size)
        val quote = result.quotes.single()
        assertEquals("rel_secret_id", quote.assetId)
        assertEquals(0, BigDecimal("2950.5000").compareTo(quote.unitPrice))
        assertEquals(0, BigDecimal("2900.0000").compareTo(quote.previousClosePrice!!))
        assertEquals("RELIANCE.NS", result.identifierPatches.single().yahooSymbol)
        assertTrue(result.errors.single() is AssetPriceError.RateLimited)
    }

    @Test
    fun amfiNavIndexStreamsNavAllCachesOnDiskAndMfProviderFallsBackToMfApi() = runTest {
        val tempDir = Files.createTempDirectory("amfi_test").toFile()
        try {
            val cacheFile = File(tempDir, "amfi_nav_index.tsv")
            val nowMs = Instant.parse("2026-12-04T16:30:00Z").toEpochMilli() // 22:00 IST
            val http = FakeHttpClient(
                lineRoutes = mapOf(
                    "NAVAll.txt" to (200 to listOf(
                        "Scheme Code;ISIN Div Payout/ ISIN Growth;ISIN Div Reinvestment;Scheme Name;Net Asset Value;Date",
                        "122639;INF879O01027;-;Parag Parikh Flexi Cap Fund - Direct Plan - Growth;88.4521;04-Dec-2026",
                    )),
                ),
                routes = mapOf(
                    "api.mfapi.in/mf/119551" to MarketHttpResponse(
                        200,
                        """{"data":[{"date":"04-12-2026","nav":"102.5000"},{"date":"03-12-2026","nav":"101.0000"}]}""",
                    ),
                ),
            )
            val store = AmfiNavIndexStore(cacheFile, http) { nowMs }
            val mfProvider = MutualFundNavProvider(store, http) { nowMs }

            val ppfas = AssetEntity(
                id = "ppfas",
                assetClass = AssetClass.MUTUAL_FUND,
                displayName = "Parag Parikh Flexi Cap",
                currency = "INR",
                currentPrice = BigDecimal("87.90"),
                currentPriceUpdatedAt = Instant.parse("2026-12-03T16:30:00Z").toEpochMilli(),
                identifiersJson = """{"isin":"INF879O01027"}""",
            )
            val otherWithCode = AssetEntity(
                id = "other_mf",
                assetClass = AssetClass.MUTUAL_FUND,
                displayName = "Axis Bluechip",
                currency = "INR",
                identifiersJson = """{"amfiSchemeCode":"119551"}""",
            )

            val res = mfProvider.fetchQuotes(listOf(ppfas, otherWithCode), emptyMap(), "INR")
            assertEquals(2, res.quotes.size)
            val ppfasQuote = res.quotes.first { it.assetId == "ppfas" }
            assertEquals(0, BigDecimal("88.4521").compareTo(ppfasQuote.unitPrice))
            assertEquals(0, BigDecimal("87.90").compareTo(ppfasQuote.previousClosePrice!!))
            assertEquals("122639", res.identifierPatches.single { it.assetId == "ppfas" }.amfiSchemeCode)

            val otherQuote = res.quotes.first { it.assetId == "other_mf" }
            assertEquals(MutualFundNavProvider.SOURCE_MFAPI, otherQuote.source)
            assertEquals(0, BigDecimal("102.5000").compareTo(otherQuote.unitPrice))
            assertEquals(0, BigDecimal("101.0000").compareTo(otherQuote.previousClosePrice!!))

            // Second call within same NAV cycle hits disk/memory cache (only 1 NAVAll.txt download total)
            val cachedStore = AmfiNavIndexStore(cacheFile, http) { nowMs + 60_000L }
            val index2 = cachedStore.getOrRefreshIndex(forceRefresh = false).getOrThrow()
            assertEquals(1, index2.bySchemeCode.size)
            assertEquals(1, http.requestedUrls.count { it.contains("NAVAll.txt") })
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun cryptoProviderBatchesCoinGeckoAndFallsBackToCoinCapOn429() = runTest {
        val btc = AssetEntity(
            id = "btc",
            assetClass = AssetClass.CRYPTO,
            displayName = "Bitcoin Wallet",
            currency = "INR",
            identifiersJson = """{"ticker":"BTC"}""",
        )
        val http = FakeHttpClient(
            routes = mapOf(
                "simple/price" to MarketHttpResponse(
                    200,
                    """{"bitcoin":{"inr":8200000.0,"inr_24h_change":2.5,"last_updated_at":1764843000}}""",
                ),
            ),
        )
        val provider = CryptoPriceProvider(http)
        val res = provider.fetchQuotes(listOf(btc), mapOf("USD" to BigDecimal("85")), "INR")
        assertEquals(1, res.quotes.size)
        assertEquals("bitcoin", res.identifierPatches.single().coingeckoId)
        assertEquals(0, BigDecimal("8200000.0").compareTo(res.quotes.single().unitPrice))
        // 8200000 / 1.025 = 8000000
        assertEquals(0, BigDecimal("8000000.0").compareTo(res.quotes.single().previousClosePrice!!))

        // Fallback to CoinCap on 429
        val rateLimitedHttp = FakeHttpClient(
            routes = mapOf(
                "simple/price" to MarketHttpResponse(429, ""),
                "api.coincap.io" to MarketHttpResponse(
                    200,
                    """{"data":[{"id":"bitcoin","priceUsd":"100000.00","changePercent24Hr":"0.0"}]}""",
                ),
            ),
        )
        val fallbackRes = CryptoPriceProvider(rateLimitedHttp)
            .fetchQuotes(listOf(btc), mapOf("USD" to BigDecimal("85")), "INR")
        assertEquals(CryptoPriceProvider.SOURCE_COINCAP, fallbackRes.quotes.single().source)
        assertEquals(0, BigDecimal("8500000.00").compareTo(fallbackRes.quotes.single().unitPrice))
    }

    @Test
    fun preciousMetalAndSgbProviderHandlesGoldParitySilverAndUnlistedSgbFallback() = runTest {
        val settings = mock<SettingsRepository>()
        whenever(settings.getGoldPriceBasis()).thenReturn(GoldPriceBasis.INDIA_LANDED_PARITY)

        val http = FakeHttpClient(
            routes = mapOf(
                "goldprice.org/dbXRates/INR" to MarketHttpResponse(
                    200,
                    """{"items":[{"xauPrice":248827.8144,"xauClose":248827.8144,"xagPrice":3110.34768,"xagClose":3110.34768}]}""",
                ),
                "chart/SGBMAR31IV.NS" to MarketHttpResponse(404, "{}"),
            ),
        )
        val stockProvider = StockMarketPriceProvider(http, delayFn = {})
        val metalProvider = PreciousMetalAndSgbProvider(http, stockProvider, settings)

        val gold = AssetEntity(id = "gold", assetClass = AssetClass.GOLD, displayName = "22K Gold", currency = "INR")
        val silver = AssetEntity(id = "silver", assetClass = AssetClass.COMMODITY, displayName = "Silver Bar", currency = "INR")
        val sgb = AssetEntity(
            id = "sgb",
            assetClass = AssetClass.SGB,
            displayName = "SGB 2023-24",
            currency = "INR",
            identifiersJson = """{"ticker":"SGBMAR31IV.NS"}""",
        )

        val res = metalProvider.fetchQuotes(listOf(gold, silver, sgb), emptyMap(), "INR")
        assertEquals(3, res.quotes.size)
        val goldQuote = res.quotes.first { it.assetId == "gold" }
        val silverQuote = res.quotes.first { it.assetId == "silver" }
        val sgbQuote = res.quotes.first { it.assetId == "sgb" }

        // 248827.8144 / 31.1034768 = 8000.00 * 1.0918 = 8734.40
        assertEquals(0, BigDecimal("8734.40").compareTo(goldQuote.unitPrice))
        assertEquals(PreciousMetalAndSgbProvider.SOURCE_GOLD_INDIA_PARITY, goldQuote.source)
        // Silver does not apply gold parity multiplier: 3110.34768 / 31.1034768 = 100.00
        assertEquals(0, BigDecimal("100.00").compareTo(silverQuote.unitPrice))
        // SGB fell back cleanly to 24K gold spot when NSE Yahoo quote 404'd
        assertEquals(0, BigDecimal("8734.40").compareTo(sgbQuote.unitPrice))
        assertTrue(res.errors.isEmpty())
    }

    @Test
    fun amfiNavIndexParsesEightColumnNavAllAndMatchesSchemeNameLocally() = runTest {
        val tempDir = Files.createTempDirectory("amfi_8col_test").toFile()
        try {
            val cacheFile = File(tempDir, "amfi_nav_index.tsv")
            val nowMs = Instant.parse("2026-12-04T16:30:00Z").toEpochMilli()
            val http = FakeHttpClient(
                lineRoutes = mapOf(
                    "NAVAll.txt" to (200 to listOf(
                        "Scheme Code;ISIN Div Payout/ ISIN Growth;ISIN Div Reinvestment;Scheme Name;Plan;Option;Net Asset Value;Date",
                        "135762;INF846K01WO1;-;Axis Children's Fund;Direct Plan;Growth Option;31.6725;04-Dec-2026",
                        "122639;INF879O01027;-;Parag Parikh Flexi Cap Fund;Direct Plan;Growth Option;88.4521;04-Dec-2026",
                    )),
                ),
            )
            val store = AmfiNavIndexStore(cacheFile, http) { nowMs }
            val mfProvider = MutualFundNavProvider(store, http) { nowMs }

            val withIsin = AssetEntity(
                id = "axis_child",
                assetClass = AssetClass.MUTUAL_FUND,
                displayName = "Axis Childrens Fund",
                currency = "INR",
                identifiersJson = """{"isin":"INF846K01WO1"}""",
            )
            val withoutIdentifiers = AssetEntity(
                id = "ppfas_name_only",
                assetClass = AssetClass.MUTUAL_FUND,
                displayName = "Parag Parikh Flexi Cap Direct Growth",
                currency = "INR",
            )

            val res = mfProvider.fetchQuotes(listOf(withIsin, withoutIdentifiers), emptyMap(), "INR")
            assertEquals(2, res.quotes.size)
            assertEquals(0, BigDecimal("31.6725").compareTo(res.quotes.first { it.assetId == "axis_child" }.unitPrice))
            assertEquals(0, BigDecimal("88.4521").compareTo(res.quotes.first { it.assetId == "ppfas_name_only" }.unitPrice))
            assertEquals("122639", res.identifierPatches.first { it.assetId == "ppfas_name_only" }.amfiSchemeCode)
            assertEquals("INF879O01027", res.identifierPatches.first { it.assetId == "ppfas_name_only" }.isin)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun stockProviderRetriesSearch429OnMirrorAndDoesNotReportIsinAsMissingIdentifier() = runTest {
        val http = object : MarketHttpClient {
            override suspend fun get(url: String, headers: Map<String, String>, timeoutMs: Int): MarketHttpResponse =
                when {
                    url.contains("query1.finance.yahoo.com/v1/finance/search") ->
                        MarketHttpResponse(429, "", retryAfterSeconds = 1L)
                    url.contains("query2.finance.yahoo.com/v1/finance/search") && url.contains("INE002A01018") ->
                        MarketHttpResponse(200, """{"quotes":[{"symbol":"RELIANCE.NS","quoteType":"EQUITY","exchange":"NSI"}]}""")
                    url.contains("chart/RELIANCE.NS") ->
                        MarketHttpResponse(200, """{"chart":{"result":[{"meta":{"regularMarketPrice":2955.0,"currency":"INR"}}]}}""")
                    url.contains("v1/finance/search") ->
                        MarketHttpResponse(429, "", retryAfterSeconds = 2L)
                    else -> MarketHttpResponse(404, "{}")
                }

            override suspend fun streamLines(url: String, headers: Map<String, String>, timeoutMs: Int, onLine: (String) -> Unit): Int = 404
        }

        val provider = StockMarketPriceProvider(http, delayFn = {})
        val reliance = AssetEntity(
            id = "rel",
            assetClass = AssetClass.STOCK,
            displayName = "Reliance",
            currency = "INR",
            identifiersJson = """{"isin":"INE002A01018"}""",
        )
        val res1 = provider.fetchQuotes(listOf(reliance), emptyMap(), "INR")
        assertEquals(1, res1.quotes.size)
        assertEquals(0, BigDecimal("2955.0").compareTo(res1.quotes.single().unitPrice))

        val throttledAsset = AssetEntity(
            id = "infy",
            assetClass = AssetClass.STOCK,
            displayName = "Infosys",
            currency = "INR",
            identifiersJson = """{"isin":"INE009A01021"}""",
        )
        val res2 = provider.fetchQuotes(listOf(throttledAsset), emptyMap(), "INR")
        assertTrue(res2.quotes.isEmpty())
        assertTrue(res2.errors.single() is AssetPriceError.RateLimited)
    }

    @Test
    fun goldProviderFallsBackToGoldApiWhenGoldPriceOrgReturns403() = runTest {
        val settings = mock<SettingsRepository>()
        whenever(settings.getGoldPriceBasis()).thenReturn(GoldPriceBasis.INTERNATIONAL_SPOT)

        val http = FakeHttpClient(
            routes = mapOf(
                "goldprice.org" to MarketHttpResponse(403, ""),
                "api.gold-api.com/price/XAU" to MarketHttpResponse(
                    200,
                    """{"currency":"USD","price":3110.34768,"symbol":"XAU"}""",
                ),
            ),
        )
        val stockProvider = StockMarketPriceProvider(http, delayFn = {})
        val metalProvider = PreciousMetalAndSgbProvider(http, stockProvider, settings)
        val gold = AssetEntity(id = "gold", assetClass = AssetClass.GOLD, displayName = "24K Gold", currency = "INR")

        val res = metalProvider.fetchQuotes(listOf(gold), mapOf("USD" to BigDecimal("85.0")), "INR")
        assertEquals(1, res.quotes.size)
        // 3110.34768 * 85 / 31.1034768 = 8500.00
        assertEquals(0, BigDecimal("8500.00").compareTo(res.quotes.single().unitPrice))
    }

    @Test
    fun marketCurrencyConverterNeverDefaultsMissingFxRateToOne() {
        assertNull(MarketCurrencyConverter.fxToBase("USD", "INR", emptyMap()))
        assertEquals(0, BigDecimal.ONE.compareTo(MarketCurrencyConverter.fxToBase("INR", "INR", emptyMap())!!))
        assertEquals(
            0,
            BigDecimal("84.50").compareTo(
                MarketCurrencyConverter.fxToBase("USD", "INR", mapOf("USD" to BigDecimal("84.50")))!!,
            ),
        )
    }
}
