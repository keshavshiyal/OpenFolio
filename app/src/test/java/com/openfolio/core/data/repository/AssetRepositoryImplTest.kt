package com.openfolio.core.data.repository

import androidx.room.withTransaction
import com.openfolio.core.data.local.OpenFolioDatabase
import com.openfolio.core.data.local.dao.AssetDao
import com.openfolio.core.data.local.dao.DocumentDao
import com.openfolio.core.data.local.dao.LotDao
import com.openfolio.core.data.local.dao.TransactionDao
import com.openfolio.core.data.local.entity.AssetClass
import com.openfolio.core.data.local.entity.AssetEntity
import com.openfolio.core.data.local.entity.AssetStatus
import com.openfolio.core.data.local.entity.DocumentEntity
import com.openfolio.core.data.local.entity.DocumentStatus
import com.openfolio.core.data.local.entity.LotEntity
import com.openfolio.core.data.local.entity.TransactionEntity
import com.openfolio.core.data.local.entity.TransactionStatus
import com.openfolio.core.data.local.entity.TransactionType
import com.openfolio.core.domain.repository.DuplicateTransactionException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import java.math.BigDecimal
import java.time.LocalDate

class AssetRepositoryImplTest {

    private val database = mock<OpenFolioDatabase>()
    private val assetDao = mock<AssetDao>()
    private val transactionDao = mock<TransactionDao>()
    private val lotDao = mock<LotDao>()
    private val accountDao = mock<com.openfolio.core.data.local.dao.AccountDao>()

    private lateinit var repository: AssetRepositoryImpl

    private val sampleAsset = AssetEntity(
        id = "asset_rel",
        displayName = "Reliance Industries",
        assetClass = AssetClass.STOCK,
        totalQuantity = BigDecimal("100"),
        totalInvested = BigDecimal("250000.00"),
        averageCost = BigDecimal("2500.00"),
        realizedPnL = BigDecimal.ZERO,
        status = AssetStatus.ACTIVE,
    )

    private val sampleTxn = TransactionEntity(
        id = "txn_1",
        accountId = "acc_default",
        assetId = "asset_rel",
        type = TransactionType.BUY,
        tradeDate = LocalDate.of(2024, 1, 1),
        quantity = BigDecimal("100"),
        unitPrice = BigDecimal("2500"),
        grossAmount = BigDecimal("250000"),
        netAmount = BigDecimal("250000"),
        currency = "INR",
        fingerprint = "fp_1",
        status = TransactionStatus.CONFIRMED,
    )

    @Before
    fun setUp() = runTest {
        whenever(database.accountDao()).thenReturn(accountDao)
        whenever(assetDao.getById("asset_rel")).thenReturn(sampleAsset)
        whenever(transactionDao.getByAssetIdOnce("asset_rel")).thenReturn(listOf(sampleTxn))
        whenever(transactionDao.getById("txn_1")).thenReturn(sampleTxn)
        whenever(transactionDao.containsFingerprint(any())).thenReturn(false)
        whenever(transactionDao.getByAssetIds(any())).thenReturn(emptyList())

        repository = AssetRepositoryImpl(
            database = database,
            assetDao = assetDao,
            transactionDao = transactionDao,
            lotDao = lotDao,
            runTransaction = { block -> block() },
        )
    }

    @Test
    fun updateTransactionRecalculatesAssetTotalsAndSynchronizesLots() = runTest {
        val updatedTxn = sampleTxn.copy(
            quantity = BigDecimal("150"),
            unitPrice = BigDecimal("2000"),
            grossAmount = BigDecimal("300000"),
            netAmount = BigDecimal("300000"),
        )
        whenever(transactionDao.getByAssetIdOnce("asset_rel")).thenReturn(listOf(updatedTxn))

        repository.updateTransaction(updatedTxn)

        verify(transactionDao).update(updatedTxn)
        verify(lotDao).deleteByAssetId("asset_rel")

        val lotCaptor = argumentCaptor<List<LotEntity>>()
        verify(lotDao).insertAll(lotCaptor.capture())
        assertEquals(1, lotCaptor.firstValue.size)
        assertEquals(0, BigDecimal("150").compareTo(lotCaptor.firstValue[0].remainingQuantity))

        val assetCaptor = argumentCaptor<AssetEntity>()
        verify(assetDao).update(assetCaptor.capture())
        val savedAsset = assetCaptor.firstValue
        assertEquals(0, BigDecimal("150").compareTo(savedAsset.totalQuantity))
        assertEquals(0, BigDecimal("300000.00").compareTo(savedAsset.totalInvested))
        assertEquals(0, BigDecimal("2000.00").compareTo(savedAsset.averageCost))
    }

    @Test
    fun deleteTransactionRecalculatesRemainingTransactionsAndSynchronizesDatabase() = runTest {
        // When txn_1 is deleted, no transactions remain
        whenever(transactionDao.getByAssetIdOnce("asset_rel")).thenReturn(emptyList())

        repository.deleteTransaction("txn_1")

        verify(transactionDao).delete(sampleTxn)
        verify(lotDao).deleteByAssetId("asset_rel")
        verify(lotDao, never()).insertAll(any())

        val assetCaptor = argumentCaptor<AssetEntity>()
        verify(assetDao).update(assetCaptor.capture())
        val savedAsset = assetCaptor.firstValue
        assertEquals(0, BigDecimal.ZERO.compareTo(savedAsset.totalQuantity))
        assertEquals(0, BigDecimal.ZERO.compareTo(savedAsset.totalInvested))
        assertEquals(0, BigDecimal.ZERO.compareTo(savedAsset.averageCost))
        assertEquals(AssetStatus.CLOSED, savedAsset.status)
    }

    @Test
    fun updateAssetDisplayNameCallsDao() = runTest {
        repository.updateAssetDisplayName("asset_rel", "Reliance Industries Limited")
        verify(assetDao).updateDisplayName(
            eq("asset_rel"),
            eq("Reliance Industries Limited"),
            any(),
        )
    }

    @Test
    fun recordManualTransactionThrowsDuplicateTransactionExceptionWhenFingerprintMatches() = runTest {
        whenever(assetDao.getAllOnce()).thenReturn(listOf(sampleAsset))
        whenever(transactionDao.containsFingerprint(any())).thenReturn(true)

        assertThrows(DuplicateTransactionException::class.java) {
            kotlinx.coroutines.runBlocking {
                repository.recordManualTransaction(
                    assetName = "Reliance Industries",
                    assetClass = AssetClass.STOCK,
                    type = TransactionType.BUY,
                    tradeDate = LocalDate.of(2024, 1, 1),
                    quantity = BigDecimal("100"),
                    unitPrice = BigDecimal("2500"),
                    netAmount = BigDecimal("250000"),
                    broker = "Zerodha",
                )
            }
        }
    }

    @Test
    fun recordManualTransactionSucceedsAndStoresBrokerWhenNotDuplicate() = runTest {
        whenever(assetDao.getAllOnce()).thenReturn(listOf(sampleAsset))
        whenever(transactionDao.containsFingerprint(any())).thenReturn(false)
        whenever(assetDao.getById("asset_rel")).thenReturn(sampleAsset)
        whenever(transactionDao.getByAssetIdOnce("asset_rel")).thenReturn(listOf(sampleTxn))

        val createdTxn = repository.recordManualTransaction(
            assetName = "Reliance Industries",
            assetClass = AssetClass.STOCK,
            type = TransactionType.BUY,
            tradeDate = LocalDate.of(2024, 2, 1),
            quantity = BigDecimal("50"),
            unitPrice = BigDecimal("2600"),
            netAmount = BigDecimal("130000"),
            broker = "Groww",
            tickerOrIsin = "INE002A01018",
        )

        assertNotNull(createdTxn)
        assertEquals("Groww", createdTxn.broker)
        assertEquals("asset_rel", createdTxn.assetId)
        verify(transactionDao).insert(createdTxn)
    }

    @Test
    fun recordManualTransactionCreatesInboxDocumentForUndoSupport() = runTest {
        val documentDao = mock<DocumentDao>()
        whenever(database.documentDao()).thenReturn(documentDao)
        whenever(assetDao.getAllOnce()).thenReturn(listOf(sampleAsset))
        whenever(transactionDao.containsFingerprint(any())).thenReturn(false)
        whenever(transactionDao.getByAssetIds(any())).thenReturn(emptyList())
        whenever(transactionDao.getByAssetIdOnce("asset_rel")).thenReturn(listOf(sampleTxn))

        val createdTxn = repository.recordManualTransaction(
            assetName = "Reliance Industries",
            assetClass = AssetClass.STOCK,
            type = TransactionType.BUY,
            tradeDate = LocalDate.of(2024, 3, 10),
            quantity = BigDecimal("10"),
            unitPrice = BigDecimal("2800"),
            netAmount = BigDecimal("28000"),
            broker = "Zerodha",
            selectedAssetId = "asset_rel",
        )

        val docCaptor = argumentCaptor<DocumentEntity>()
        verify(documentDao).insert(docCaptor.capture())
        val insertedDoc = docCaptor.firstValue
        assertTrue(insertedDoc.id.startsWith("manual_"))
        assertEquals(DocumentStatus.COMPLETED.name, insertedDoc.status)
        assertEquals("", insertedDoc.localPath)
        assertEquals(insertedDoc.id, createdTxn.documentId)
    }

    @Test(expected = IllegalArgumentException::class)
    fun recordManualTransactionRejectsFutureDate() = runTest {
        repository.recordManualTransaction(
            assetName = "Reliance Industries",
            assetClass = AssetClass.STOCK,
            type = TransactionType.BUY,
            tradeDate = LocalDate.now().plusDays(2),
            quantity = BigDecimal("5"),
            unitPrice = BigDecimal("2500"),
            netAmount = BigDecimal("12500"),
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun recordManualTransactionRejectsOversellAgainstHeldQuantity() = runTest {
        whenever(assetDao.getAllOnce()).thenReturn(listOf(sampleAsset))
        whenever(transactionDao.getByAssetIdOnce("asset_rel")).thenReturn(listOf(sampleTxn))

        repository.recordManualTransaction(
            assetName = "Reliance Industries",
            assetClass = AssetClass.STOCK,
            type = TransactionType.SELL,
            tradeDate = LocalDate.of(2024, 5, 1),
            quantity = BigDecimal("150"),
            unitPrice = BigDecimal("2900"),
            netAmount = BigDecimal("435000"),
            selectedAssetId = "asset_rel",
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun recordManualTransactionRejectsConflictingIsinForSelectedAsset() = runTest {
        val assetWithIsin = sampleAsset.copy(identifiersJson = """{"isin":"INE002A01018"}""")
        whenever(assetDao.getAllOnce()).thenReturn(listOf(assetWithIsin))

        repository.recordManualTransaction(
            assetName = "Reliance Industries",
            assetClass = AssetClass.STOCK,
            type = TransactionType.BUY,
            tradeDate = LocalDate.of(2024, 4, 1),
            quantity = BigDecimal("5"),
            unitPrice = BigDecimal("2500"),
            netAmount = BigDecimal("12500"),
            tickerOrIsin = "INE467B01029",
            selectedAssetId = "asset_rel",
        )
    }

    @Test(expected = DuplicateTransactionException::class)
    fun recordManualTransactionRejectsSemanticDuplicateEvenWithDifferentCasing() = runTest {
        val existing = sampleTxn.copy(
            broker = "Zerodha",
            tradeDate = LocalDate.of(2024, 6, 15),
            quantity = BigDecimal("10.0000"),
            netAmount = BigDecimal("25000.00"),
        )
        whenever(assetDao.getAllOnce()).thenReturn(listOf(sampleAsset))
        whenever(transactionDao.containsFingerprint(any())).thenReturn(false)
        whenever(transactionDao.getByAssetIds(listOf("asset_rel"))).thenReturn(listOf(existing))

        repository.recordManualTransaction(
            assetName = "Reliance Industries",
            assetClass = AssetClass.STOCK,
            type = TransactionType.BUY,
            tradeDate = LocalDate.of(2024, 6, 15),
            quantity = BigDecimal("10"),
            unitPrice = BigDecimal("2500"),
            netAmount = BigDecimal("25000.02"),
            broker = "zerodha",
            selectedAssetId = "asset_rel",
        )
    }

    @Test
    fun applyMarketQuotesUpdatesCachedPricesAndInsertsValuationHistory() = runTest {
        val valuationDao = mock<com.openfolio.core.data.local.dao.AssetValuationDao>()
        val fxRateDao = mock<com.openfolio.core.data.local.dao.FxRateDao>()
        val repoWithQuotes = AssetRepositoryImpl(
            database = database,
            assetDao = assetDao,
            transactionDao = transactionDao,
            lotDao = lotDao,
            runTransaction = { block -> block() },
            assetValuationDao = valuationDao,
            fxRateDao = fxRateDao,
        )

        repoWithQuotes.applyMarketQuotes(
            listOf(
                com.openfolio.finance.model.MarketQuote(
                    assetId = "asset_rel",
                    unitPrice = BigDecimal("2950.50"),
                    previousClosePrice = BigDecimal("2900.00"),
                    currency = "INR",
                    priceDate = LocalDate.of(2025, 4, 1),
                    source = "YAHOO",
                ),
            ),
        )

        val assetCaptor = argumentCaptor<AssetEntity>()
        verify(assetDao).update(assetCaptor.capture())
        assertEquals(0, BigDecimal("2950.50").compareTo(assetCaptor.firstValue.currentPrice!!))
        assertEquals(0, BigDecimal("2900.00").compareTo(assetCaptor.firstValue.previousClosePrice!!))
        assertEquals("YAHOO", assetCaptor.firstValue.currentPriceSource)

        val valCaptor = argumentCaptor<com.openfolio.core.data.local.entity.AssetValuationEntity>()
        verify(valuationDao).insert(valCaptor.capture())
        assertEquals("mkt_asset_rel_2025-04-01", valCaptor.firstValue.id)
        assertEquals(0, BigDecimal("295050.00").compareTo(valCaptor.firstValue.totalValue))
        assertEquals("YAHOO", valCaptor.firstValue.source)
    }

    @Test
    fun applyMarketQuotesPreservesExistingLedgerCurrencyWhenAssetHasInvestedCost() = runTest {
        val valuationDao = mock<com.openfolio.core.data.local.dao.AssetValuationDao>()
        val repoWithQuotes = AssetRepositoryImpl(
            database = database,
            assetDao = assetDao,
            transactionDao = transactionDao,
            lotDao = lotDao,
            runTransaction = { block -> block() },
            assetValuationDao = valuationDao,
        )

        repoWithQuotes.applyMarketQuotes(
            listOf(
                com.openfolio.finance.model.MarketQuote(
                    assetId = "asset_rel",
                    unitPrice = BigDecimal("2950.50"),
                    currency = "USD",
                    priceDate = LocalDate.of(2025, 4, 1),
                    source = "YAHOO",
                ),
            ),
        )

        val assetCaptor = argumentCaptor<AssetEntity>()
        verify(assetDao).update(assetCaptor.capture())
        assertEquals("INR", assetCaptor.firstValue.currency)
    }

    @Test
    fun recordManualTransactionWithDetailsAllowsNonUnitizedFdDepositWithoutQuantity() = runTest {
        whenever(assetDao.getAllOnce()).thenReturn(emptyList())
        whenever(assetDao.getById("hdfc_fd")).thenReturn(null)
        whenever(database.documentDao()).thenReturn(mock())
        whenever(transactionDao.getByAssetIdOnce("hdfc_fd")).thenReturn(emptyList())

        val txn = repository.recordManualTransactionWithDetails(
            assetName = "HDFC FD",
            assetClass = AssetClass.FD,
            type = TransactionType.BUY,
            tradeDate = LocalDate.of(2025, 1, 1),
            quantity = BigDecimal.ZERO,
            unitPrice = BigDecimal.ZERO,
            netAmount = BigDecimal("100000"),
            currency = "INR",
            detailsJson = """{"annualRatePct":"7.25"}""",
        )

        assertEquals(TransactionType.BUY, txn.type)
        assertEquals(0, BigDecimal("100000").compareTo(txn.netAmount))
        val insertedAssetCaptor = argumentCaptor<AssetEntity>()
        verify(assetDao).insert(insertedAssetCaptor.capture())
        assertEquals("""{"annualRatePct":"7.25"}""", insertedAssetCaptor.firstValue.detailsJson)
    }

    @Test
    fun recordManualTransactionWithDetailsPersistsCorporateActionFactorAndHistoricalFx() = runTest {
        val fxDao = mock<com.openfolio.core.data.local.dao.FxRateDao>()
        whenever(fxDao.getAllOnce()).thenReturn(
            listOf(
                com.openfolio.core.data.local.entity.FxRateEntity(
                    fromCurrency = "USD",
                    toCurrency = "INR",
                    rateDate = LocalDate.of(2023, 5, 1),
                    rate = BigDecimal("82.00"),
                ),
                com.openfolio.core.data.local.entity.FxRateEntity(
                    fromCurrency = "USD",
                    toCurrency = "INR",
                    rateDate = LocalDate.of(2024, 6, 1),
                    rate = BigDecimal("84.00"),
                ),
            ),
        )
        val repoWithFx = AssetRepositoryImpl(
            database = database,
            assetDao = assetDao,
            transactionDao = transactionDao,
            lotDao = lotDao,
            runTransaction = { block -> block() },
            fxRateDao = fxDao,
        )
        whenever(assetDao.getAllOnce()).thenReturn(listOf(sampleAsset))
        whenever(database.documentDao()).thenReturn(mock())
        whenever(transactionDao.getByAssetIdOnce("asset_rel")).thenReturn(emptyList())

        val usdBuy = repoWithFx.recordManualTransactionWithDetails(
            assetName = "Reliance Industries",
            assetClass = AssetClass.STOCK,
            type = TransactionType.BUY,
            tradeDate = LocalDate.of(2023, 5, 15),
            quantity = BigDecimal("10"),
            unitPrice = BigDecimal("100"),
            netAmount = BigDecimal("1000"),
            currency = "USD",
            fxRate = null,
        )
        assertEquals(0, BigDecimal("82.00").compareTo(usdBuy.fxRate!!))
        assertEquals(0, BigDecimal("82000.00").compareTo(usdBuy.baseCurrencyAmount!!))

        val splitTxn = repoWithFx.recordManualTransactionWithDetails(
            assetName = "Reliance Industries",
            assetClass = AssetClass.STOCK,
            type = TransactionType.SPLIT,
            tradeDate = LocalDate.of(2024, 2, 1),
            quantity = BigDecimal.ZERO,
            unitPrice = BigDecimal.ZERO,
            netAmount = BigDecimal.ZERO,
            splitRatioOrAllocationFactor = BigDecimal("5"),
        )
        assertEquals(0, BigDecimal("5").compareTo(splitTxn.splitRatioOrAllocationFactor!!))
    }
}
