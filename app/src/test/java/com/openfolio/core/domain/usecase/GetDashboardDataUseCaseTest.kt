package com.openfolio.core.domain.usecase

import com.openfolio.core.data.local.dao.TransactionDao
import com.openfolio.core.data.local.entity.TransactionEntity
import com.openfolio.core.data.local.entity.TransactionStatus
import com.openfolio.core.data.local.entity.TransactionType
import java.math.BigDecimal
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GetDashboardDataUseCaseTest {
    @Test
    fun combinesAssetsAndLiabilitiesAndCalculatesNetWorth() = runTest {
        val sampleTxn = TransactionEntity(
            id = "txn-1",
            accountId = "acc-1",
            assetId = "Reliance",
            type = TransactionType.BUY,
            tradeDate = LocalDate.now(),
            grossAmount = BigDecimal("150000.00"),
            netAmount = BigDecimal("150000.00"),
            currency = "INR",
            fingerprint = "fp-1",
            status = TransactionStatus.CONFIRMED,
        )
        val dao = FakeTransactionDao(
            assets = BigDecimal("150000.00"),
            liabilities = BigDecimal("50000.00"),
            recentTransactions = listOf(sampleTxn),
        )
        val useCase = GetDashboardDataUseCase(dao)

        val result = useCase().first()

        assertEquals(0, BigDecimal("150000.0").compareTo(result.totalAssets))
        assertEquals(0, BigDecimal("50000.0").compareTo(result.totalLiabilities))
        assertEquals(0, BigDecimal("100000.0").compareTo(result.netWorth))
        assertEquals(1, result.recentTransactions.size)
        assertEquals("Reliance", result.recentTransactions.first().assetId)
        assertEquals("Reliance", result.recentActivityItems.first().assetDisplayName)
    }

    @Test
    fun handlesNullAssetsSafely() = runTest {
        val dao = FakeTransactionDao(
            assets = null,
            liabilities = BigDecimal.ZERO,
            recentTransactions = emptyList(),
        )
        val useCase = GetDashboardDataUseCase(dao)

        val result = useCase().first()

        assertEquals(0, BigDecimal.ZERO.compareTo(result.totalAssets))
        assertEquals(0, BigDecimal.ZERO.compareTo(result.totalLiabilities))
        assertEquals(0, BigDecimal.ZERO.compareTo(result.netWorth))
        assertEquals(BigDecimal.ZERO, result.totalAssets)
        assertEquals(BigDecimal.ZERO, result.totalLiabilities)
        assertEquals(BigDecimal.ZERO, result.netWorth)
        assertTrue(result.recentTransactions.isEmpty())
    }

    @Test
    fun mapsAssetIdToDisplayNameFromAssetEntity() = runTest {
        val sampleTxn = TransactionEntity(
            id = "txn-1",
            accountId = "acc-1",
            assetId = "hdfc_bank_ltd",
            type = TransactionType.BUY,
            tradeDate = LocalDate.now(),
            grossAmount = BigDecimal("50000.00"),
            netAmount = BigDecimal("50000.00"),
            currency = "INR",
            fingerprint = "fp-1",
            status = TransactionStatus.CONFIRMED,
        )
        val dao = FakeTransactionDao(
            assets = BigDecimal("50000.00"),
            liabilities = BigDecimal.ZERO,
            recentTransactions = listOf(sampleTxn),
            allTransactions = listOf(sampleTxn),
        )
        val assetDao = FakeAssetDao(
            listOf(
                com.openfolio.core.data.local.entity.AssetEntity(
                    id = "hdfc_bank_ltd",
                    assetClass = com.openfolio.core.data.local.entity.AssetClass.STOCK,
                    displayName = "HDFC Bank Ltd",
                    currency = "INR",
                    totalQuantity = BigDecimal("10"),
                    totalInvested = BigDecimal("50000.00"),
                ),
            ),
        )
        val useCase = GetDashboardDataUseCase(dao, assetDao)

        val result = useCase().first()

        assertEquals("hdfc_bank_ltd", result.recentTransactions.first().assetId)
        assertEquals("HDFC Bank Ltd", result.recentActivityItems.first().assetDisplayName)
        assertEquals(1, result.allocations.size)
        assertEquals("Equity", result.allocations.first().label)
        assertEquals(100, result.allocations.first().percentage)
    }

    @Test
    fun formatsAssetIdNicelyWhenAssetEntityNotFound() = runTest {
        val sampleTxn = TransactionEntity(
            id = "txn-1",
            accountId = "acc-1",
            assetId = "tata_consultancy_services",
            type = TransactionType.BUY,
            tradeDate = LocalDate.now(),
            grossAmount = BigDecimal("35000.00"),
            netAmount = BigDecimal("35000.00"),
            currency = "INR",
            fingerprint = "fp-1",
            status = TransactionStatus.CONFIRMED,
        )
        val dao = FakeTransactionDao(
            assets = BigDecimal("35000.00"),
            liabilities = BigDecimal.ZERO,
            recentTransactions = listOf(sampleTxn),
        )
        val useCase = GetDashboardDataUseCase(dao)

        val result = useCase().first()

        assertEquals("tata_consultancy_services", result.recentTransactions.first().assetId)
        assertEquals("Tata Consultancy Services", result.recentActivityItems.first().assetDisplayName)
    }

    @Test
    fun returnsTotalTransactionCountFromTransactionDaoFlow() = runTest {
        val dao = FakeTransactionDao(
            assets = BigDecimal("1000.00"),
            liabilities = BigDecimal.ZERO,
            recentTransactions = emptyList(),
            totalCount = 42,
        )
        val useCase = GetDashboardDataUseCase(dao)

        val result = useCase().first()
        assertEquals(42, result.totalTransactions)
    }

    private class FakeTransactionDao(
        private val assets: BigDecimal?,
        private val liabilities: BigDecimal?,
        private val recentTransactions: List<TransactionEntity>,
        private val allTransactions: List<TransactionEntity> = emptyList(),
        private val totalCount: Int = allTransactions.size,
    ) : TransactionDao {
        override suspend fun insert(transaction: TransactionEntity) = Unit
        override suspend fun insertAll(transactions: List<TransactionEntity>) = Unit
        override suspend fun update(transaction: TransactionEntity) = Unit
        override suspend fun delete(transaction: TransactionEntity) = Unit
        override suspend fun deleteById(id: String) = Unit
        override suspend fun getByFingerprint(fingerprint: String): TransactionEntity? = null
        override suspend fun containsFingerprint(fingerprint: String): Boolean = false
        override suspend fun getExistingFingerprints(fingerprints: List<String>): List<String> = emptyList()
        override suspend fun getByFingerprints(fingerprints: List<String>): List<TransactionEntity> =
            allTransactions.filter { it.fingerprint in fingerprints }
        override suspend fun getByAssetIds(assetIds: List<String>): List<TransactionEntity> =
            allTransactions.filter { it.assetId in assetIds }
        override suspend fun getByDocumentIdOnce(documentId: String): List<TransactionEntity> =
            allTransactions.filter { it.documentId == documentId }
        override fun getByDocumentId(documentId: String): Flow<List<TransactionEntity>> =
            flowOf(allTransactions.filter { it.documentId == documentId })
        override suspend fun deleteByDocumentId(documentId: String): Int = 0
        override suspend fun getById(id: String): TransactionEntity? = null
        override fun getAll(): Flow<List<TransactionEntity>> = flowOf(allTransactions)
        override suspend fun getAllOnce(): List<TransactionEntity> = allTransactions
        override suspend fun getByAssetIdOnce(assetId: String): List<TransactionEntity> = emptyList()
        override fun getByAssetId(assetId: String): Flow<List<TransactionEntity>> = flowOf(emptyList())
        override fun getByAccountId(accountId: String): Flow<List<TransactionEntity>> = flowOf(emptyList())
        override fun getTotalAssetAmountsFlow(): Flow<List<BigDecimal>> =
            flowOf(listOfNotNull(assets))
        override fun getTotalLiabilityAmountsFlow(): Flow<List<BigDecimal>> =
            flowOf(listOfNotNull(liabilities))
        override fun getTotalTransactionCount(): Flow<Int> = flowOf(totalCount)
        override fun getRecentTransactions(limit: Int): Flow<List<TransactionEntity>> = flowOf(recentTransactions)
        override fun getAllocationEntriesFlow(): Flow<List<com.openfolio.core.data.local.dao.AllocationEntryRow>> {
            val list = allTransactions
                .filter { it.type.name in setOf("BUY", "DIVIDEND", "INTEREST") }
                .map { txn ->
                    com.openfolio.core.data.local.dao.AllocationEntryRow(
                        assetClass = com.openfolio.core.data.local.entity.AssetClass.STOCK,
                        grossAmount = txn.grossAmount,
                    )
                }
            return flowOf(list)
        }
        override fun getDailyDeltaEntriesFlow(): Flow<List<com.openfolio.core.data.local.dao.DailyDeltaEntryRow>> {
            return flowOf(
                allTransactions.map { txn ->
                    com.openfolio.core.data.local.dao.DailyDeltaEntryRow(
                        tradeDate = txn.tradeDate.toEpochDay(),
                        type = txn.type,
                        grossAmount = txn.grossAmount,
                    )
                }.sortedBy { it.tradeDate },
            )
        }
    }

    @Test
    fun returnsTotalPortfolioValueFromAssetDaoFlow() = runTest {
        val sampleTxn = TransactionEntity(
            id = "txn-1",
            accountId = "acc-1",
            assetId = "reliance",
            type = TransactionType.BUY,
            tradeDate = LocalDate.now(),
            grossAmount = BigDecimal("200000.00"),
            netAmount = BigDecimal("200000.00"),
            currency = "INR",
            fingerprint = "fp-1",
            status = TransactionStatus.CONFIRMED,
        )
        val dao = FakeTransactionDao(
            assets = BigDecimal.ZERO,
            liabilities = BigDecimal.ZERO,
            recentTransactions = listOf(sampleTxn),
        )
        val assetDao = FakeAssetDao(
            assets = listOf(
                com.openfolio.core.data.local.entity.AssetEntity(
                    id = "reliance",
                    displayName = "Reliance Industries",
                    assetClass = com.openfolio.core.data.local.entity.AssetClass.STOCK,
                    totalQuantity = BigDecimal("10"),
                    totalInvested = BigDecimal("250000.00"),
                ),
            ),
            portfolioValue = BigDecimal("250000.00"),
        )
        val useCase = GetDashboardDataUseCase(dao, assetDao)

        val result = useCase().first()
        assertEquals(0, BigDecimal("250000.00").compareTo(result.totalAssets))
        assertEquals(0, BigDecimal("250000.00").compareTo(result.netWorth))
    }

    private class FakeAssetDao(
        private val assets: List<com.openfolio.core.data.local.entity.AssetEntity> = emptyList(),
        private val portfolioValue: BigDecimal? = null,
    ) : com.openfolio.core.data.local.dao.AssetDao {
        override suspend fun insert(asset: com.openfolio.core.data.local.entity.AssetEntity) = Unit
        override suspend fun insertAll(assets: List<com.openfolio.core.data.local.entity.AssetEntity>) = Unit
        override suspend fun update(asset: com.openfolio.core.data.local.entity.AssetEntity) = Unit
        override suspend fun delete(asset: com.openfolio.core.data.local.entity.AssetEntity) = Unit
        override suspend fun getById(id: String): com.openfolio.core.data.local.entity.AssetEntity? =
            assets.firstOrNull { it.id == id }
        override fun observeById(id: String): Flow<com.openfolio.core.data.local.entity.AssetEntity?> =
            flowOf(assets.firstOrNull { it.id == id })
        override suspend fun deleteById(id: String) = Unit
        override fun getAll(): Flow<List<com.openfolio.core.data.local.entity.AssetEntity>> = flowOf(assets)
        override suspend fun getAllOnce(): List<com.openfolio.core.data.local.entity.AssetEntity> = assets
        override fun getByAssetClass(assetClass: com.openfolio.core.data.local.entity.AssetClass): Flow<List<com.openfolio.core.data.local.entity.AssetEntity>> =
            flowOf(assets.filter { it.assetClass == assetClass })
        override suspend fun updateAggregates(
            assetId: String,
            qty: BigDecimal,
            invested: BigDecimal,
            avgCost: BigDecimal,
            realizedPnL: BigDecimal,
            timestamp: Long,
        ) = Unit
        override suspend fun updateDisplayName(id: String, displayName: String, updatedAt: Long) = Unit
        override suspend fun updateNotes(id: String, notes: String?, updatedAt: Long) = Unit
        override fun getActiveInvestedAmountsFlow(): Flow<List<BigDecimal>> = flowOf(
            portfolioValue?.let { listOf(it) } ?: assets
                .filter { it.status == com.openfolio.core.data.local.entity.AssetStatus.ACTIVE }
                .map { it.totalInvested },
        )
    }

    @Test
    fun usesCurrentPriceRealizedPnlAndExactBigDecimalPrecision() = runTest {
        val largeTxn = TransactionEntity(
            id = "txn-large",
            accountId = "acc-1",
            assetId = "reliance",
            type = TransactionType.BUY,
            tradeDate = LocalDate.now(),
            grossAmount = BigDecimal("1000000000000.01"),
            netAmount = BigDecimal("1000000000000.01"),
            currency = "INR",
            fingerprint = "fp-large",
            status = TransactionStatus.CONFIRMED,
        )
        val dao = FakeTransactionDao(
            assets = null,
            liabilities = BigDecimal("125.50"),
            recentTransactions = listOf(largeTxn),
            allTransactions = emptyList(),
        )
        val assetDao = FakeAssetDao(
            assets = listOf(
                com.openfolio.core.data.local.entity.AssetEntity(
                    id = "reliance",
                    displayName = "Reliance Industries",
                    assetClass = com.openfolio.core.data.local.entity.AssetClass.STOCK,
                    totalQuantity = BigDecimal("10.00"),
                    totalInvested = BigDecimal("1000000000000.01"),
                    currentPrice = BigDecimal("100000000000.02"),
                    realizedPnL = BigDecimal("500.25"),
                ),
                com.openfolio.core.data.local.entity.AssetEntity(
                    id = "sold_stock",
                    displayName = "Sold Co",
                    assetClass = com.openfolio.core.data.local.entity.AssetClass.STOCK,
                    status = com.openfolio.core.data.local.entity.AssetStatus.SOLD,
                    realizedPnL = BigDecimal("250.00"),
                ),
            ),
        )
        val result = GetDashboardDataUseCase(dao, assetDao)().first()
        // PortfolioValuationEngine values active holdings cleanly without double-counting historical realized P&L
        // or classifying trade FEE/TAX/CHARGE outflows as ongoing Liabilities.
        assertEquals(0, BigDecimal("1000000000000.20").compareTo(result.totalAssets))
        assertEquals(0, BigDecimal.ZERO.compareTo(result.totalLiabilities))
        assertEquals(0, BigDecimal("1000000000000.20").compareTo(result.netWorth))
        assertEquals(0, BigDecimal("750.25").compareTo(result.totalRealizedPnL))
    }

    @Test
    fun subtractsLoanLiabilityAndExcludesBrokerageFeesFromLiabilities() = runTest {
        val stockBuy = TransactionEntity(
            id = "b1",
            accountId = "acc-1",
            assetId = "tcs",
            type = TransactionType.BUY,
            tradeDate = LocalDate.now().minusMonths(1),
            quantity = BigDecimal("100"),
            unitPrice = BigDecimal("1000"),
            grossAmount = BigDecimal("100000"),
            fees = BigDecimal("250"),
            netAmount = BigDecimal("100250"),
            currency = "INR",
            fingerprint = "fp-b1",
            status = TransactionStatus.CONFIRMED,
        )
        val loanDraw = TransactionEntity(
            id = "l1",
            accountId = "acc-1",
            assetId = "home_loan",
            type = TransactionType.BUY,
            tradeDate = LocalDate.now().minusMonths(1),
            grossAmount = BigDecimal("40000"),
            netAmount = BigDecimal("40000"),
            currency = "INR",
            fingerprint = "fp-l1",
            status = TransactionStatus.CONFIRMED,
        )
        val dao = FakeTransactionDao(
            assets = null,
            liabilities = BigDecimal("250"),
            recentTransactions = listOf(stockBuy, loanDraw),
            allTransactions = listOf(stockBuy, loanDraw),
        )
        val assetDao = FakeAssetDao(
            assets = listOf(
                com.openfolio.core.data.local.entity.AssetEntity(
                    id = "tcs",
                    displayName = "TCS",
                    assetClass = com.openfolio.core.data.local.entity.AssetClass.STOCK,
                    currentPrice = BigDecimal("1100"),
                ),
                com.openfolio.core.data.local.entity.AssetEntity(
                    id = "home_loan",
                    displayName = "Home Loan",
                    assetClass = com.openfolio.core.data.local.entity.AssetClass.LOAN,
                ),
            ),
        )
        val result = GetDashboardDataUseCase(dao, assetDao)().first()
        assertEquals(0, BigDecimal("110000.00").compareTo(result.totalAssets))
        assertEquals(0, BigDecimal("40000.00").compareTo(result.totalLiabilities))
        assertEquals(0, BigDecimal("70000.00").compareTo(result.netWorth))
    }
}
