package com.openfolio.feature.home

import android.content.Context
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import com.openfolio.core.data.local.dao.TransactionDao
import com.openfolio.core.data.local.entity.AssetClass
import com.openfolio.core.data.local.entity.ColumnMappingEntity
import com.openfolio.core.data.local.entity.DocumentEntity
import com.openfolio.core.data.local.entity.DraftTransactionEntity
import com.openfolio.core.data.local.entity.TransactionEntity
import com.openfolio.core.data.local.entity.TransactionStatus
import com.openfolio.core.data.local.entity.TransactionType
import com.openfolio.core.domain.repository.AssetRepository
import com.openfolio.core.domain.repository.DocumentRepository
import com.openfolio.core.domain.repository.DuplicateDocumentException
import com.openfolio.core.domain.repository.DuplicateTransactionException
import com.openfolio.core.domain.repository.DuplicateMatchInfo
import com.openfolio.core.domain.repository.SaveDraftTransactionsResult
import com.openfolio.core.domain.usecase.GetDashboardDataUseCase
import com.openfolio.core.ui.components.ManualTransactionInput
import java.math.BigDecimal
import java.time.LocalDate
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {
    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var viewModel: HomeViewModel
    private val sampleTxn = TransactionEntity(
        id = "txn-1",
        accountId = "acc-1",
        assetId = "RELIANCE",
        type = TransactionType.BUY,
        tradeDate = LocalDate.now(),
        grossAmount = BigDecimal("12500"),
        netAmount = BigDecimal("12500"),
        currency = "INR",
        fingerprint = "fp-1",
        status = TransactionStatus.CONFIRMED,
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        viewModel = createViewModel()
    }

    @After
    fun tearDown() {
        viewModel.clearIngestionState()
        Dispatchers.resetMain()
    }

    private fun TestScope.collectUiState(target: HomeViewModel) {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            target.uiState.collect {}
        }
    }

    @Test
    fun togglesValuesVisibility() = runTest {
        val vm = createViewModel(defaultDispatcher = UnconfinedTestDispatcher(testScheduler))
        collectUiState(vm)
        assertTrue(vm.uiState.value.showValues)

        vm.toggleValuesVisibility()
        assertFalse(vm.uiState.value.showValues)

        vm.toggleValuesVisibility()
        assertTrue(vm.uiState.value.showValues)
    }

    @Test
    fun selectsSupportedChartPeriod() = runTest {
        val vm = createViewModel(defaultDispatcher = UnconfinedTestDispatcher(testScheduler))
        collectUiState(vm)
        vm.selectPeriod("6M")

        val state = vm.uiState.value
        assertTrue(state is HomeUiState.Success)
        val success = state as HomeUiState.Success
        assertEquals("6M", success.selectedPeriod)
        assertEquals("past 6 months", success.asOf)

        vm.selectPeriod("1Y")
        val state1Y = vm.uiState.value as HomeUiState.Success
        assertEquals("1Y", state1Y.selectedPeriod)
        assertEquals("past year", state1Y.asOf)

        vm.selectPeriod("ALL")
        val stateAll = vm.uiState.value as HomeUiState.Success
        assertEquals("ALL", stateAll.selectedPeriod)
        assertEquals("all time", stateAll.asOf)
    }

    @Test
    fun recentActivityReflectsLatestTransactionsInDescendingOrder() = runTest {
        val olderTxn = sampleTxn.copy(
            id = "txn-old",
            createdAt = 1000L,
            tradeDate = LocalDate.now().minusDays(10),
        )
        val newerTxn = sampleTxn.copy(
            id = "txn-new",
            createdAt = 2000L,
            tradeDate = LocalDate.now().minusDays(20), // tradeDate is older, but createdAt is newer!
        )
        val dao = FakeTransactionDao(
            assets = BigDecimal("10000.0"),
            liabilities = BigDecimal.ZERO,
            recentTransactions = listOf(newerTxn, olderTxn), // ordered by createdAt DESC
        )
        val useCase = GetDashboardDataUseCase(dao)
        val vm = HomeViewModel(
            context = mock(),
            documentRepository = FakeDocumentRepository(),
            getDashboardDataUseCase = useCase,
            defaultDispatcher = UnconfinedTestDispatcher(testScheduler),
        )
        collectUiState(vm)

        val state = vm.uiState.value
        assertTrue(state is HomeUiState.Success)
        val success = state as HomeUiState.Success
        assertEquals("txn-new", success.data.recentTransactions.first().id)
    }

    @Test
    fun providesTrajectoryPoints() = runTest {
        val vm = createViewModel(defaultDispatcher = UnconfinedTestDispatcher(testScheduler))
        collectUiState(vm)
        val state = vm.uiState.value
        assertTrue(state is HomeUiState.Success)
        val success = state as HomeUiState.Success

        assertTrue(success.trajectoryPoints.size >= 2)
    }

    @Test
    fun mapsAllocationsWhenTransactionsProvided() = runTest {
        val stockTxn = sampleTxn.copy(grossAmount = BigDecimal("10000"))
        val mfTxn = sampleTxn.copy(id = "txn-2", assetId = "NIFTY_50_INDEX", grossAmount = BigDecimal("10000"))
        val fakeAssetDao = FakeAssetDao(
            listOf(
                com.openfolio.core.data.local.entity.AssetEntity(
                    id = "RELIANCE",
                    assetClass = com.openfolio.core.data.local.entity.AssetClass.STOCK,
                    displayName = "Reliance",
                    currency = "INR",
                ),
                com.openfolio.core.data.local.entity.AssetEntity(
                    id = "NIFTY_50_INDEX",
                    assetClass = com.openfolio.core.data.local.entity.AssetClass.MUTUAL_FUND,
                    displayName = "Nifty 50 Index",
                    currency = "INR",
                ),
            ),
        )
        val dao = FakeTransactionDao(
            assets = BigDecimal("20000.0"),
            liabilities = BigDecimal.ZERO,
            recentTransactions = listOf(stockTxn, mfTxn),
            allTransactions = listOf(stockTxn, mfTxn),
        )
        val useCase = GetDashboardDataUseCase(dao, fakeAssetDao)
        val vm = HomeViewModel(
            context = mock(),
            documentRepository = FakeDocumentRepository(),
            getDashboardDataUseCase = useCase,
            defaultDispatcher = UnconfinedTestDispatcher(testScheduler),
        )
        collectUiState(vm)

        val state = vm.uiState.value
        assertTrue(state is HomeUiState.Success)
        val success = state as HomeUiState.Success
        assertEquals(2, success.allocations.size)
        assertEquals("Equity", success.allocations[0].label)
        assertEquals(50, success.allocations[0].percentage)
        assertEquals("Mutual funds", success.allocations[1].label)
        assertEquals(50, success.allocations[1].percentage)
    }

    @Test
    fun emitsEmptyStateWhenAssetsZeroAndNoTransactions() = runTest {
        val emptyViewModel = createViewModel(
            assets = null,
            liabilities = BigDecimal.ZERO,
            recentTransactions = emptyList(),
            defaultDispatcher = UnconfinedTestDispatcher(testScheduler),
        )
        collectUiState(emptyViewModel)

        assertEquals(HomeUiState.Empty, emptyViewModel.uiState.value)
    }

    @Test
    fun emitsSuccessStateWhenAssetsPresent() = runTest {
        val vm = createViewModel(defaultDispatcher = UnconfinedTestDispatcher(testScheduler))
        collectUiState(vm)
        val state = vm.uiState.value
        assertTrue(state is HomeUiState.Success)
        val success = state as HomeUiState.Success

        assertEquals(0, BigDecimal("3120000.0").compareTo(success.data.totalAssets))
        assertEquals(0, BigDecimal("661700.0").compareTo(success.data.totalLiabilities))
        assertEquals(0, BigDecimal("2458300.0").compareTo(success.data.netWorth))
        assertEquals(1, success.data.recentTransactions.size)
    }

    @Test
    fun emitsSuccessStateWhenOnlyTransactionsPresent() = runTest {
        val successViewModel = createViewModel(
            assets = null,
            liabilities = BigDecimal.ZERO,
            recentTransactions = listOf(sampleTxn),
            defaultDispatcher = UnconfinedTestDispatcher(testScheduler),
        )
        collectUiState(successViewModel)

        val state = successViewModel.uiState.value
        assertTrue(state is HomeUiState.Success)
        val success = state as HomeUiState.Success
        assertEquals(1, success.data.recentTransactions.size)
    }

    @Test
    fun reportsDuplicateFileErrorsInIngestionState() {
        viewModel = createViewModel(
            documentRepository = FakeDocumentRepository {
                throw DuplicateDocumentException("duplicate-hash")
            },
        )

        viewModel.ingestFile(mock())

        assertEquals(IngestionState.Error("File already imported"), viewModel.ingestionState.value)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsUnsupportedChartPeriod() {
        viewModel.selectPeriod("2Y")
    }

    @Test
    fun recordManualTransactionResultReturnsSuccessAndFailureWithoutCrashing() = runTest {
        val assetRepo = mock<AssetRepository>()
        whenever(assetRepo.getAllAssets()).thenReturn(flowOf(emptyList()))
        whenever(
            assetRepo.recordManualTransaction(
                assetName = anyOrNull(),
                assetClass = anyOrNull(),
                type = anyOrNull(),
                tradeDate = anyOrNull(),
                quantity = anyOrNull(),
                unitPrice = anyOrNull(),
                netAmount = anyOrNull(),
                fees = anyOrNull(),
                taxes = anyOrNull(),
                notes = anyOrNull(),
                broker = anyOrNull(),
                tickerOrIsin = anyOrNull(),
                selectedAssetId = anyOrNull(),
            ),
        ).thenReturn(sampleTxn)
            .thenAnswer { throw DuplicateTransactionException("Already recorded") }

        val vm = HomeViewModel(
            context = mock(),
            documentRepository = FakeDocumentRepository(),
            getDashboardDataUseCase = GetDashboardDataUseCase(FakeTransactionDao(BigDecimal("1000.0"), BigDecimal.ZERO, emptyList())),
            assetRepository = assetRepo,
            defaultDispatcher = testDispatcher,
        )

        val input = ManualTransactionInput(
            assetName = "Reliance",
            assetClass = com.openfolio.core.data.local.entity.AssetClass.STOCK,
            type = TransactionType.BUY,
            tradeDate = LocalDate.of(2025, 1, 10),
            quantity = BigDecimal("10"),
            unitPrice = BigDecimal("1250"),
            netAmount = BigDecimal("12500"),
        )

        val first = vm.recordManualTransactionResult(input)
        assertTrue(first.isSuccess)

        val second = vm.recordManualTransactionResult(input)
        assertTrue(second.isFailure)
        assertEquals("Already recorded", second.exceptionOrNull()?.message)
    }

    private fun createViewModel(
        documentRepository: DocumentRepository = FakeDocumentRepository(),
        assets: BigDecimal? = BigDecimal("3120000.0"),
        liabilities: BigDecimal = BigDecimal("661700.0"),
        recentTransactions: List<TransactionEntity> = listOf(sampleTxn),
        defaultDispatcher: CoroutineDispatcher = testDispatcher,
    ): HomeViewModel {
        val dao = FakeTransactionDao(assets, liabilities, recentTransactions)
        val useCase = GetDashboardDataUseCase(dao)
        return HomeViewModel(
            context = mock(),
            documentRepository = documentRepository,
            getDashboardDataUseCase = useCase,
            defaultDispatcher = defaultDispatcher,
        )
    }

    private class FakeTransactionDao(
        private val assets: BigDecimal?,
        private val liabilities: BigDecimal?,
        private val recentTransactions: List<TransactionEntity>,
        private val allTransactions: List<TransactionEntity> = emptyList(),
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
        override fun getTotalTransactionCount(): Flow<Int> = flowOf(allTransactions.size)
        override fun getRecentTransactions(limit: Int): Flow<List<TransactionEntity>> = flowOf(recentTransactions)
        override fun getAllocationEntriesFlow(): Flow<List<com.openfolio.core.data.local.dao.AllocationEntryRow>> {
            val list = allTransactions
                .filter { it.type.name in setOf("BUY", "DIVIDEND", "INTEREST") }
                .map { txn ->
                    val cls = when (txn.assetId) {
                        "NIFTY_50_INDEX" -> com.openfolio.core.data.local.entity.AssetClass.MUTUAL_FUND
                        else -> com.openfolio.core.data.local.entity.AssetClass.STOCK
                    }
                    com.openfolio.core.data.local.dao.AllocationEntryRow(cls, txn.grossAmount)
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

    private class FakeAssetDao(
        private val assets: List<com.openfolio.core.data.local.entity.AssetEntity> = emptyList(),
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
            assets.filter { it.status == com.openfolio.core.data.local.entity.AssetStatus.ACTIVE }
                .map { it.totalInvested },
        )
    }

    private class FakeDocumentRepository(
        private val ingest: suspend () -> DocumentEntity = { error("Not used in this test") },
    ) : DocumentRepository {
        override fun getAllDocuments(): Flow<List<DocumentEntity>> = flowOf(emptyList())

        override suspend fun getDocumentById(id: String): DocumentEntity? = null

        override fun observeDocumentById(id: String): Flow<DocumentEntity?> = flowOf(null)

        override fun getDraftTransactions(
            documentId: String,
        ): Flow<List<DraftTransactionEntity>> = flowOf(emptyList())

        override suspend fun insertDraftTransactionsIfEmpty(
            documentId: String,
            drafts: List<DraftTransactionEntity>,
        ) = Unit

        override suspend fun insertDraftTransaction(draft: DraftTransactionEntity) = Unit

        override suspend fun updateDraftTransaction(draft: DraftTransactionEntity) = Unit

        override suspend fun setDraftAccepted(draftId: String, accepted: Boolean) = Unit

        override suspend fun acceptHighConfidenceDrafts(
            documentId: String,
            minimumConfidence: Int,
        ) = Unit

        override suspend fun saveDraftTransactions(
            documentId: String,
            selectedDraftIds: Set<String>?,
        ): SaveDraftTransactionsResult = SaveDraftTransactionsResult(0, 0)

        override suspend fun findDuplicateDrafts(
            documentId: String,
        ): Map<String, DuplicateMatchInfo> = emptyMap()

        override suspend fun updateDocumentStatus(documentId: String, status: String) = Unit

        override suspend fun processDocumentWithAi(documentId: String) = Unit

        override suspend fun getStructuredFileHeaders(
            documentId: String,
            headerRowNumber: Int,
        ): List<String> = emptyList()

        override suspend fun processStructuredDocument(
            documentId: String,
            mapping: ColumnMappingEntity,
        ) = Unit

        override suspend fun ingestFile(
            uri: Uri,
            context: Context,
        ): DocumentEntity = ingest()

        override suspend fun unlockAndProcessPdf(
            documentId: String,
            password: String,
        ): Result<Unit> = Result.success(Unit)
    }

    @Test
    fun restoresSelectedPeriodAndPendingAssetClassFromSavedStateHandle() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val handle = SavedStateHandle()
        val firstVm = HomeViewModel(
            context = mock(),
            documentRepository = FakeDocumentRepository(),
            getDashboardDataUseCase = GetDashboardDataUseCase(FakeTransactionDao(BigDecimal("1000.0"), BigDecimal.ZERO, emptyList())),
            savedStateHandle = handle,
            defaultDispatcher = dispatcher,
        )
        firstVm.selectPeriod("6M")
        firstVm.setPendingAssetClass(AssetClass.MUTUAL_FUND)

        val recreatedVm = HomeViewModel(
            context = mock(),
            documentRepository = FakeDocumentRepository(),
            getDashboardDataUseCase = GetDashboardDataUseCase(FakeTransactionDao(BigDecimal("1000.0"), BigDecimal.ZERO, emptyList())),
            savedStateHandle = handle,
            defaultDispatcher = dispatcher,
        )
        collectUiState(recreatedVm)
        val success = recreatedVm.uiState.value as HomeUiState.Success
        assertEquals("6M", success.selectedPeriod)
        assertEquals(AssetClass.MUTUAL_FUND, recreatedVm.pendingAssetClass.value)
    }

    @Test
    fun uiStateRemainsLoadingUntilSubscribedAndUsesInjectedDispatcher() = runTest {
        val standardDefault = StandardTestDispatcher(testScheduler)
        val vm = createViewModel(defaultDispatcher = standardDefault)

        // Lazy WhileSubscribed: must not eagerly collect/compute before any subscriber
        assertEquals(HomeUiState.Loading, vm.uiState.value)

        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.uiState.collect {}
        }
        // StandardTestDispatcher hasn't run yet
        assertEquals(HomeUiState.Loading, vm.uiState.value)

        advanceUntilIdle()
        assertTrue(vm.uiState.value is HomeUiState.Success)
    }

    @Test
    fun ignoresConcurrentIngestFileWhileLoading() = runTest {
        val gate = CompletableDeferred<DocumentEntity>()
        var ingestCallCount = 0
        val docRepo = FakeDocumentRepository {
            ingestCallCount++
            gate.await()
        }
        val vm = HomeViewModel(
            context = mock(),
            documentRepository = docRepo,
            getDashboardDataUseCase = GetDashboardDataUseCase(FakeTransactionDao(BigDecimal("1000.0"), BigDecimal.ZERO, emptyList())),
            defaultDispatcher = UnconfinedTestDispatcher(testScheduler),
        )

        vm.ingestFile(mock(), AssetClass.STOCK)
        assertEquals(IngestionState.Loading, vm.ingestionState.value)

        // Second rapid call while Loading must be dropped synchronously
        vm.ingestFile(mock(), AssetClass.STOCK)
        assertEquals(1, ingestCallCount)

        gate.complete(
            DocumentEntity(
                fileName = "stmt.pdf",
                localPath = "/docs/stmt.pdf",
                fileHash = "h1",
                fileSize = 10L,
                importDate = 1L,
            ),
        )
        assertEquals(IngestionState.Success("stmt.pdf"), vm.ingestionState.value)
    }

    @Test
    fun mapsPortfolioTelemetryDayChangeAndXirrIntoHomeUiStateSuccess() = runTest {
        val dashboardData = com.openfolio.core.domain.model.DashboardData(
            netWorth = BigDecimal("500000.00"),
            totalAssets = BigDecimal("700000.00"),
            totalLiabilities = BigDecimal("200000.00"),
            recentTransactions = listOf(sampleTxn),
            baseCurrency = "USD",
            totalInvested = BigDecimal("600000.00"),
            totalUnrealizedPnL = BigDecimal("100000.00"),
            totalUnrealizedPnLPercent = BigDecimal("16.67"),
            totalRealizedPnL = BigDecimal("15000.00"),
            totalIncome = BigDecimal("5000.00"),
            dayChangeAmount = BigDecimal("4200.00"),
            dayChangePercent = BigDecimal("0.85"),
            portfolioXirrPercent = BigDecimal("14.25"),
        )
        val mockUseCase = mock<GetDashboardDataUseCase>()
        whenever(mockUseCase.invoke()).thenReturn(flowOf(dashboardData))

        val vm = HomeViewModel(
            context = mock(),
            documentRepository = FakeDocumentRepository(),
            getDashboardDataUseCase = mockUseCase,
            defaultDispatcher = UnconfinedTestDispatcher(testScheduler),
        )
        collectUiState(vm)

        val state = vm.uiState.value as HomeUiState.Success
        assertEquals("USD", state.baseCurrency)
        assertEquals(0, BigDecimal("600000.00").compareTo(state.totalInvested))
        assertEquals(0, BigDecimal("100000.00").compareTo(state.unrealizedPnL!!))
        assertEquals(0, BigDecimal("4200.00").compareTo(state.dayChangeAmount!!))
        assertEquals(0, BigDecimal("14.25").compareTo(state.portfolioXirrPercent!!))
        assertEquals(0, BigDecimal("20000.00").compareTo(state.realizedAndIncome))
    }

    @Test
    fun initDoesNotAutomaticallyTriggerMarketSyncAndManualRefreshDoes() = runTest {
        val syncUseCase = mock<com.openfolio.core.domain.market.MarketPriceSyncUseCase>()
        whenever(syncUseCase.syncState).thenReturn(
            kotlinx.coroutines.flow.MutableStateFlow(com.openfolio.core.domain.market.MarketSyncState()),
        )
        whenever(syncUseCase.syncPortfolioPrices(forceRefresh = true, targetAssetIds = null)).thenReturn(
            com.openfolio.core.domain.market.MarketSyncSummary(statusMessage = "Synced"),
        )
        val settingsRepo = mock<com.openfolio.core.data.repository.SettingsRepository>()
        whenever(settingsRepo.showValuesFlow).thenReturn(kotlinx.coroutines.flow.MutableStateFlow(true))
        whenever(settingsRepo.getAutoPriceSyncEnabled()).thenReturn(true)

        val vm = HomeViewModel(
            context = mock(),
            documentRepository = FakeDocumentRepository(),
            getDashboardDataUseCase = GetDashboardDataUseCase(
                FakeTransactionDao(BigDecimal("1000.0"), BigDecimal.ZERO, emptyList()),
            ),
            settingsRepository = settingsRepo,
            marketPriceSyncUseCase = syncUseCase,
            defaultDispatcher = UnconfinedTestDispatcher(testScheduler),
        )
        collectUiState(vm)
        advanceUntilIdle()

        org.mockito.kotlin.verify(syncUseCase, org.mockito.kotlin.never()).syncPortfolioPrices(
            forceRefresh = anyOrNull(),
            targetAssetIds = anyOrNull(),
        )

        var completedMessage: String? = null
        vm.refreshMarketPrices(forceRefresh = true) { summary ->
            completedMessage = summary.statusMessage
        }
        advanceUntilIdle()

        org.mockito.kotlin.verify(syncUseCase).syncPortfolioPrices(forceRefresh = true, targetAssetIds = null)
        assertEquals("Synced", completedMessage)
    }
}
