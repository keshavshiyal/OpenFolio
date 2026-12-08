package com.openfolio.core.domain.market

import com.openfolio.core.data.local.AssetIdentifiersCodec
import com.openfolio.core.data.local.entity.AssetClass
import com.openfolio.core.data.local.entity.AssetEntity
import com.openfolio.core.data.local.entity.AssetStatus
import com.openfolio.core.data.remote.ai.AiAssetIdentifierMatch
import com.openfolio.core.data.remote.ai.AiAssetLookupQuery
import com.openfolio.core.data.remote.ai.AiProviderType
import com.openfolio.core.data.remote.ai.IdentifierLookupAiProvider
import com.openfolio.core.data.remote.market.AmfiNavIndexStore
import com.openfolio.core.data.remote.market.MarketHttpClient
import com.openfolio.core.data.remote.market.MarketHttpResponse
import com.openfolio.core.data.repository.SettingsRepository
import com.openfolio.core.domain.repository.AssetRepository
import com.openfolio.core.domain.repository.MissingApiKeyException
import java.math.BigDecimal
import java.nio.file.Files
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

class ResolveAssetIdentifiersUseCaseTest {

    private class FakeHttpClient(
        private val responder: (String) -> MarketHttpResponse = { MarketHttpResponse(404, "{}") },
        private val streamLinesResponse: List<String> = emptyList(),
        private val streamStatus: Int = 200,
    ) : MarketHttpClient {
        val requestedUrls = mutableListOf<String>()

        override suspend fun get(url: String, headers: Map<String, String>, timeoutMs: Int): MarketHttpResponse {
            requestedUrls.add(url)
            return responder(url)
        }

        override suspend fun streamLines(
            url: String,
            headers: Map<String, String>,
            timeoutMs: Int,
            onLine: (String) -> Unit,
        ): Int {
            requestedUrls.add(url)
            if (streamStatus in 200..299) {
                streamLinesResponse.forEach(onLine)
            }
            return streamStatus
        }
    }

    @Test
    fun returnsFailureWhenOffline() = runTest {
        val useCase = ResolveAssetIdentifiersUseCase(
            assetRepository = mock(),
            settingsRepository = mock(),
            identifierLookupAiProvider = mock(),
            amfiNavIndexStore = AmfiNavIndexStore(
                cacheFile = Files.createTempFile("amfi-offline", ".tsv").toFile().apply { delete() },
                httpClient = FakeHttpClient(),
            ),
            httpClient = FakeHttpClient(),
            connectivityChecker = { false },
            delayFn = {},
        )

        val result = useCase.resolveIdentifiers(IdentifierLookupMode.PUBLIC_CATALOG)
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("Internet connection") == true)
    }

    @Test
    fun publicCatalogModeResolvesAmfiScreenerYahooAndCoinGeckoAndAppliesSuggestions() = runTest {
        val mfAsset = AssetEntity(
            id = "mf_ppfas",
            assetClass = AssetClass.MUTUAL_FUND,
            displayName = "Parag Parikh Flexi Cap Direct Growth",
            currency = "INR",
            status = AssetStatus.ACTIVE,
            totalQuantity = BigDecimal("120"),
        )
        val inStockAsset = AssetEntity(
            id = "stock_infy",
            assetClass = AssetClass.STOCK,
            displayName = "Infosys Limited",
            currency = "INR",
            status = AssetStatus.ACTIVE,
            totalQuantity = BigDecimal("10"),
        )
        val usStockAsset = AssetEntity(
            id = "stock_aapl",
            assetClass = AssetClass.STOCK,
            displayName = "Apple Inc",
            currency = "USD",
            status = AssetStatus.ACTIVE,
            totalQuantity = BigDecimal("5"),
        )
        val cryptoAsset = AssetEntity(
            id = "crypto_btc",
            assetClass = AssetClass.CRYPTO,
            displayName = "Bitcoin Hardware Wallet",
            currency = "INR",
            status = AssetStatus.ACTIVE,
            totalQuantity = BigDecimal("0.05"),
        )
        val allAssets = listOf(mfAsset, inStockAsset, usStockAsset, cryptoAsset)

        val assetRepository = mock<AssetRepository>()
        whenever(assetRepository.getAllAssets()).thenReturn(flowOf(allAssets))
        whenever(assetRepository.getAssetByIdOnce("mf_ppfas")).thenReturn(mfAsset)
        whenever(assetRepository.getAssetByIdOnce("stock_infy")).thenReturn(inStockAsset)
        whenever(assetRepository.getAssetByIdOnce("stock_aapl")).thenReturn(usStockAsset)
        whenever(assetRepository.getAssetByIdOnce("crypto_btc")).thenReturn(cryptoAsset)

        val httpClient = FakeHttpClient(
            streamLinesResponse = listOf(
                "Scheme Code;ISIN Div Payout/ ISIN Growth;ISIN Div Reinvestment;Scheme Name;Plan;Option;Net Asset Value;Date",
                "122639;INF879O01027;;Parag Parikh Flexi Cap Fund;Direct;Growth;88.50;04-Dec-2026",
            ),
            responder = { url ->
                when {
                    url.contains("finance/search") && url.contains("Apple") -> MarketHttpResponse(
                        200,
                        """{"quotes":[{"symbol":"AAPL","quoteType":"EQUITY","exchange":"NMS"}]}""",
                    )
                    url.contains("screener.in/api/company/search") && url.contains("Infosys") -> MarketHttpResponse(
                        200,
                        """[{"id":123,"name":"Infosys Ltd","url":"/company/INFY/consolidated/"}]""",
                    )
                    url.contains("v8/finance/chart/INFY.NS") -> MarketHttpResponse(
                        200,
                        """{"chart":{"result":[{"meta":{"regularMarketPrice":1910.25}}]}}""",
                    )
                    url.contains("v8/finance/chart/AAPL") -> MarketHttpResponse(
                        200,
                        """{"chart":{"result":[{"meta":{"regularMarketPrice":242.50}}]}}""",
                    )
                    url.contains("api.coingecko.com/api/v3/search") && url.contains("Bitcoin") -> MarketHttpResponse(
                        200,
                        """{"coins":[{"id":"bitcoin","symbol":"btc","name":"Bitcoin","market_cap_rank":1}]}""",
                    )
                    url.contains("api.coingecko.com/api/v3/simple/price") && url.contains("bitcoin") -> MarketHttpResponse(
                        200,
                        """{"bitcoin":{"inr":8200000,"usd":97000}}""",
                    )
                    else -> MarketHttpResponse(404, "{}")
                }
            },
        )

        val amfiStore = AmfiNavIndexStore(
            cacheFile = Files.createTempFile("amfi-public-test", ".tsv").toFile().apply { delete() },
            httpClient = httpClient,
        )

        val useCase = ResolveAssetIdentifiersUseCase(
            assetRepository = assetRepository,
            settingsRepository = mock(),
            identifierLookupAiProvider = mock(),
            amfiNavIndexStore = amfiStore,
            httpClient = httpClient,
            connectivityChecker = { true },
            delayFn = {},
        )

        val resolved = useCase.resolveIdentifiers(IdentifierLookupMode.PUBLIC_CATALOG).getOrThrow()
        assertEquals(4, resolved.scannedAssetCount)
        assertEquals(4, resolved.suggestions.size)

        val byId = resolved.suggestions.associateBy { it.assetId }
        val mfSuggestion = byId.getValue("mf_ppfas")
        assertEquals("122639", mfSuggestion.suggestedAmfiSchemeCode)
        assertEquals("INF879O01027", mfSuggestion.suggestedIsin)
        assertTrue(mfSuggestion.isVerifiedOnline)

        val infySuggestion = byId.getValue("stock_infy")
        assertEquals("INFY", infySuggestion.suggestedTicker)
        assertEquals("INFY.NS", infySuggestion.suggestedYahooSymbol)
        assertEquals("Screener + Yahoo", infySuggestion.sourceLabel)
        assertTrue(infySuggestion.isVerifiedOnline)

        val aaplSuggestion = byId.getValue("stock_aapl")
        assertEquals("AAPL", aaplSuggestion.suggestedYahooSymbol)
        assertEquals("Yahoo Search", aaplSuggestion.sourceLabel)
        assertTrue(aaplSuggestion.isVerifiedOnline)

        val btcSuggestion = byId.getValue("crypto_btc")
        assertEquals("bitcoin", btcSuggestion.suggestedCoingeckoId)
        assertEquals("BTC", btcSuggestion.suggestedTicker)
        assertTrue(btcSuggestion.isVerifiedOnline)

        val updatedCount = useCase.applySuggestions(resolved.suggestions)
        assertEquals(4, updatedCount)

        val updatedCaptor = argumentCaptor<AssetEntity>()
        verify(assetRepository, org.mockito.kotlin.times(4)).updateAsset(updatedCaptor.capture())
        val updatedInfy = updatedCaptor.allValues.first { it.id == "stock_infy" }
        val decodedInfy = AssetIdentifiersCodec.decode(updatedInfy.identifiersJson)
        assertEquals("INFY.NS", decodedInfy.yahooSymbol)
        assertEquals("INFY", decodedInfy.ticker)
    }

    @Test
    fun aiAssistedModeRequiresApiKeyRedactsPiiAndVerifiesMatchesLive() = runTest {
        val stockAsset = AssetEntity(
            id = "stock_ai",
            assetClass = AssetClass.STOCK,
            displayName = "Reliance Industries PAN ABCDE1234F",
            currency = "INR",
            status = AssetStatus.ACTIVE,
            totalQuantity = BigDecimal("25"),
        )
        val assetRepository = mock<AssetRepository>()
        whenever(assetRepository.getAllAssets()).thenReturn(flowOf(listOf(stockAsset)))

        val settingsRepository = mock<SettingsRepository>()
        whenever(settingsRepository.getAiProviderType()).thenReturn(AiProviderType.GEMINI)
        whenever(settingsRepository.getActiveApiKey()).thenReturn("")
        whenever(settingsRepository.getActiveModelName()).thenReturn("gemini-2.5-flash")

        val aiProvider = mock<IdentifierLookupAiProvider>()
        val httpClient = FakeHttpClient(
            responder = { url ->
                if (url.contains("v8/finance/chart/RELIANCE.NS")) {
                    MarketHttpResponse(200, """{"chart":{"result":[{"meta":{"regularMarketPrice":1315.40}}]}}""")
                } else {
                    MarketHttpResponse(404, "{}")
                }
            },
        )
        val useCase = ResolveAssetIdentifiersUseCase(
            assetRepository = assetRepository,
            settingsRepository = settingsRepository,
            identifierLookupAiProvider = aiProvider,
            amfiNavIndexStore = AmfiNavIndexStore(
                cacheFile = Files.createTempFile("amfi-ai-test", ".tsv").toFile().apply { delete() },
                httpClient = httpClient,
            ),
            httpClient = httpClient,
            connectivityChecker = { true },
            delayFn = {},
        )

        val missingKeyResult = useCase.resolveIdentifiers(IdentifierLookupMode.AI_ASSISTED)
        assertTrue(missingKeyResult.isFailure)
        assertTrue(missingKeyResult.exceptionOrNull() is MissingApiKeyException)

        whenever(settingsRepository.getActiveApiKey()).thenReturn("AIza-valid-key")
        whenever(settingsRepository.isActiveAiProviderConfigured()).thenReturn(true)
        val queryCaptor = argumentCaptor<List<AiAssetLookupQuery>>()
        whenever(
            aiProvider.lookupAssetIdentifiers(
                assets = queryCaptor.capture(),
                apiKey = any(),
                modelName = any(),
            ),
        ).thenReturn(
            Result.success(
                listOf(
                    AiAssetIdentifierMatch(
                        assetId = "stock_ai",
                        isin = "INE002A01018",
                        ticker = "RELIANCE",
                        yahooSymbol = "RELIANCE.NS",
                        exchange = "NSE",
                        confidence = 94,
                    ),
                ),
            ),
        )

        val aiResult = useCase.resolveIdentifiers(IdentifierLookupMode.AI_ASSISTED).getOrThrow()
        assertFalse(queryCaptor.firstValue.single().displayName.contains("ABCDE1234F"))
        val suggestion = aiResult.suggestions.single()
        assertTrue(suggestion.isVerifiedOnline)
        assertEquals("RELIANCE.NS", suggestion.suggestedYahooSymbol)
        assertEquals("INE002A01018", suggestion.suggestedIsin)
        assertNotNull(suggestion.verificationNote)
        assertTrue(suggestion.verificationNote!!.contains("RELIANCE.NS"))
    }

    @Test
    fun findCandidateAssetsExcludesNonTradedAssetsAndUnlistedBonds() = runTest {
        val fd = AssetEntity(id = "fd_1", assetClass = AssetClass.FD, displayName = "HDFC FD", currency = "INR", status = AssetStatus.ACTIVE, totalQuantity = BigDecimal.ZERO)
        val house = AssetEntity(id = "house_1", assetClass = AssetClass.HOUSE, displayName = "Bangalore Flat", currency = "INR", status = AssetStatus.ACTIVE, totalQuantity = BigDecimal.ONE)
        val cash = AssetEntity(id = "cash_1", assetClass = AssetClass.CASH, displayName = "Savings Account", currency = "INR", status = AssetStatus.ACTIVE, totalQuantity = BigDecimal.ONE)
        val unlistedBond = AssetEntity(
            id = "bond_unlisted",
            assetClass = AssetClass.BOND,
            displayName = "Navi Unlisted NCD",
            currency = "INR",
            status = AssetStatus.ACTIVE,
            totalQuantity = BigDecimal.TEN,
            detailsJson = """{"instrumentType":"CORPORATE_DEBENTURE","isListed":false}""",
        )
        val listedBond = AssetEntity(
            id = "bond_listed",
            assetClass = AssetClass.BOND,
            displayName = "NHAI Tax Free Bond",
            currency = "INR",
            status = AssetStatus.ACTIVE,
            totalQuantity = BigDecimal.TEN,
            detailsJson = """{"instrumentType":"SOVEREIGN_BOND","isListed":true}""",
        )
        val stock = AssetEntity(
            id = "stock_1",
            assetClass = AssetClass.STOCK,
            displayName = "TCS",
            currency = "INR",
            status = AssetStatus.ACTIVE,
            totalQuantity = BigDecimal.TEN,
        )

        val assetRepository = mock<AssetRepository>()
        whenever(assetRepository.getAllAssets()).thenReturn(flowOf(listOf(fd, house, cash, unlistedBond, listedBond, stock)))
        val settingsRepository = mock<SettingsRepository>()
        val httpClient = FakeHttpClient(responder = { MarketHttpResponse(404, "{}") })
        val useCase = ResolveAssetIdentifiersUseCase(
            assetRepository = assetRepository,
            settingsRepository = settingsRepository,
            identifierLookupAiProvider = mock(),
            amfiNavIndexStore = AmfiNavIndexStore(
                cacheFile = Files.createTempFile("amfi-filter-test", ".tsv").toFile().apply { delete() },
                httpClient = httpClient,
            ),
            httpClient = httpClient,
            connectivityChecker = { true },
            delayFn = {},
        )

        val candidates = useCase.findCandidateAssets(includeUnquotedWithPartialId = true).map { it.id }.toSet()
        assertFalse("fd_1" in candidates)
        assertFalse("house_1" in candidates)
        assertFalse("cash_1" in candidates)
        assertFalse("bond_unlisted" in candidates)
        assertTrue("bond_listed" in candidates)
        assertTrue("stock_1" in candidates)
    }
}
