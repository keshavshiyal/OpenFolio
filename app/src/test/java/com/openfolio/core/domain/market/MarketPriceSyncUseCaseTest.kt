package com.openfolio.core.domain.market

import com.openfolio.core.data.local.entity.AssetClass
import com.openfolio.core.data.local.entity.AssetEntity
import com.openfolio.core.data.local.entity.AssetStatus
import com.openfolio.core.data.local.entity.TransactionEntity
import com.openfolio.core.data.repository.SettingsRepository
import com.openfolio.core.domain.repository.AssetRepository
import com.openfolio.finance.model.MarketQuote
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

class MarketPriceSyncUseCaseTest {

    @Test
    fun schedulePolicySkipsWeekendNseAndAlreadyUpdatedAmfiNav() {
        // Sunday 2026-12-06 11:00 IST = 2026-12-06T05:30:00Z
        val sundayMs = Instant.parse("2026-12-06T05:30:00Z").toEpochMilli()
        // Friday 2026-12-04 16:00 IST = 2026-12-04T10:30:00Z (after NSE close)
        val fridayAfterCloseMs = Instant.parse("2026-12-04T10:30:00Z").toEpochMilli()

        val nseStock = AssetEntity(
            id = "rel",
            assetClass = AssetClass.STOCK,
            displayName = "Reliance",
            currency = "INR",
            currentPrice = BigDecimal("2950"),
            currentPriceUpdatedAt = fridayAfterCloseMs,
        )
        assertFalse(MarketSchedulePolicy.shouldFetchAsset(nseStock, forceRefresh = false, syncIntervalHours = 4, nowMillis = sundayMs))
        assertTrue(MarketSchedulePolicy.shouldFetchAsset(nseStock, forceRefresh = true, syncIntervalHours = 4, nowMillis = sundayMs))

        // MF updated Friday 22:00 IST -> fresh on Sunday
        val fridayAfterAmfiMs = Instant.parse("2026-12-04T16:30:00Z").toEpochMilli()
        val mf = AssetEntity(
            id = "mf",
            assetClass = AssetClass.MUTUAL_FUND,
            displayName = "PPFAS",
            currency = "INR",
            currentPrice = BigDecimal("88"),
            currentPriceUpdatedAt = fridayAfterAmfiMs,
        )
        assertFalse(MarketSchedulePolicy.shouldFetchAsset(mf, forceRefresh = false, syncIntervalHours = 6, nowMillis = sundayMs))

        // Crypto updated 5h ago with 4h interval -> should fetch
        val crypto = AssetEntity(
            id = "btc",
            assetClass = AssetClass.CRYPTO,
            displayName = "Bitcoin",
            currency = "INR",
            currentPrice = BigDecimal("8200000"),
            currentPriceUpdatedAt = sundayMs - 5 * 3_600_000L,
        )
        assertTrue(MarketSchedulePolicy.shouldFetchAsset(crypto, forceRefresh = false, syncIntervalHours = 4, nowMillis = sundayMs))
    }

    @Test
    fun syncUseCaseHandlesOfflineGracefullyWithoutClearingCachedPrices() = runTest {
        val repo = mock<AssetRepository>()
        val fxProvider = mock<FxRateProvider>()
        val settings = mock<SettingsRepository>()
        val useCase = MarketPriceSyncUseCase(
            assetRepository = repo,
            fxRateProvider = fxProvider,
            providers = emptySet(),
            settingsRepository = settings,
            connectivityChecker = { false },
        )

        val summary = useCase.syncPortfolioPrices(forceRefresh = true)
        assertTrue(summary.wasOfflineOrSkipped)
        assertEquals("Offline — showing cached prices", summary.statusMessage)
    }

    @Test
    fun syncUseCaseSavesFxPatchesIdentifiersAndAppliesValidQuotesOnly() = runTest {
        val stockAsset = AssetEntity(
            id = "aapl",
            assetClass = AssetClass.STOCK,
            displayName = "Apple",
            currency = "USD",
            status = AssetStatus.ACTIVE,
            identifiersJson = """{"ticker":"AAPL"}""",
        )
        val assetsFlow = MutableStateFlow(listOf(stockAsset))
        val appliedQuotes = mutableListOf<MarketQuote>()
        val updatedAssets = mutableListOf<AssetEntity>()
        val savedFx = mutableListOf<Triple<String, String, BigDecimal>>()

        val fakeRepo = object : AssetRepository {
            override fun getAllAssets(): Flow<List<AssetEntity>> = assetsFlow
            override fun getAssetById(id: String): Flow<AssetEntity?> = flowOf(null)
            override suspend fun getAssetByIdOnce(id: String): AssetEntity? = null
            override fun getTransactionsForAsset(assetId: String): Flow<List<TransactionEntity>> = flowOf(emptyList())
            override suspend fun getTransactionsForAssetOnce(assetId: String): List<TransactionEntity> = emptyList()
            override suspend fun saveTransaction(transaction: TransactionEntity) {}
            override suspend fun updateTransaction(transaction: TransactionEntity) {}
            override suspend fun deleteTransaction(transactionId: String) {}
            override suspend fun recalculateAsset(assetId: String) {}
            override suspend fun deleteAsset(assetId: String) {}
            override suspend fun updateAsset(asset: AssetEntity) {
                updatedAssets.add(asset)
            }
            override suspend fun applyMarketQuotes(quotes: List<MarketQuote>) {
                appliedQuotes.addAll(quotes)
            }
            override suspend fun saveFxRate(
                fromCurrency: String,
                toCurrency: String,
                rate: BigDecimal,
                rateDate: LocalDate,
                source: String,
            ) {
                savedFx.add(Triple(fromCurrency, toCurrency, rate))
            }
        }

        val fxProvider = object : FxRateProvider {
            override suspend fun fetchLatestRates(
                baseCurrency: String,
                targetCurrencies: Set<String>,
            ): Result<FxRatesFetchResult> = Result.success(
                FxRatesFetchResult(
                    baseCurrency = baseCurrency,
                    ratesToBase = mapOf("USD" to BigDecimal("85.0")),
                    rateDate = LocalDate.of(2026, 12, 4),
                    source = "FRANKFURTER",
                ),
            )
        }
        val fakeStockProvider = object : MarketPriceProvider {
            override val providerId: String = "TEST"
            override val supportedClasses: Set<AssetClass> = setOf(AssetClass.STOCK)
            override suspend fun fetchQuotes(
                assets: List<AssetEntity>,
                fxRatesToBase: Map<String, BigDecimal>,
                baseCurrency: String,
            ): ProviderFetchResult = ProviderFetchResult(
                quotes = listOf(
                    MarketQuote("aapl", BigDecimal("230.00"), currency = "USD", fxRateToBase = fxRatesToBase["USD"] ?: BigDecimal.ONE),
                    MarketQuote("invalid_zero", BigDecimal.ZERO, currency = "USD"),
                ),
                identifierPatches = listOf(AssetIdentifierPatch("aapl", yahooSymbol = "AAPL", exchange = "US")),
            )
        }

        val settings = mock<SettingsRepository>()
        whenever(settings.getBaseCurrency()).thenReturn("INR")
        whenever(settings.getPriceSyncIntervalHours()).thenReturn(6)

        val useCase = MarketPriceSyncUseCase(
            assetRepository = fakeRepo,
            fxRateProvider = fxProvider,
            providers = setOf(fakeStockProvider),
            settingsRepository = settings,
            connectivityChecker = { true },
        )

        val summary = useCase.syncPortfolioPrices(forceRefresh = true)
        assertEquals(1, summary.updatedCount)
        assertEquals(1, appliedQuotes.size)
        assertEquals(0, BigDecimal("230.00").compareTo(appliedQuotes.single().unitPrice))
        assertTrue(updatedAssets.single().identifiersJson.contains("\"yahooSymbol\":\"AAPL\""))
        assertTrue(savedFx.any { it.first == "USD" && it.second == "INR" })
        verify(settings).recordMarketSyncResult(any(), anyOrNull())
    }
}
