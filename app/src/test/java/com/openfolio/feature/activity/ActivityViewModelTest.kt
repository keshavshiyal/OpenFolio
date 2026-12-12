package com.openfolio.feature.activity

import androidx.lifecycle.SavedStateHandle
import com.openfolio.core.data.local.dao.AssetDao
import com.openfolio.core.data.local.dao.TransactionDao
import com.openfolio.core.data.local.entity.AssetClass
import com.openfolio.core.data.local.entity.AssetEntity
import com.openfolio.core.data.local.entity.AssetStatus
import com.openfolio.core.data.local.entity.TransactionEntity
import com.openfolio.core.data.local.entity.TransactionStatus
import com.openfolio.core.data.local.entity.TransactionType
import com.openfolio.core.domain.repository.AssetRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import java.math.BigDecimal
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
class ActivityViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    private val transactionsFlow = MutableStateFlow<List<TransactionEntity>>(emptyList())
    private val assetsFlow = MutableStateFlow<List<AssetEntity>>(emptyList())
    private val deletedTransactionIds = mutableListOf<String>()

    private val transactionDao = mock<TransactionDao>()
    private val assetDao = mock<AssetDao>()

    private val fakeAssetRepository = object : AssetRepository {
        override fun getAllAssets(): Flow<List<AssetEntity>> = assetsFlow
        override fun getAssetById(id: String): Flow<AssetEntity?> = flowOf(null)
        override suspend fun getAssetByIdOnce(id: String): AssetEntity? = null
        override fun getTransactionsForAsset(assetId: String): Flow<List<TransactionEntity>> = flowOf(emptyList())
        override suspend fun getTransactionsForAssetOnce(assetId: String): List<TransactionEntity> = emptyList()
        override suspend fun saveTransaction(transaction: TransactionEntity) {}
        override suspend fun updateTransaction(transaction: TransactionEntity) {
            updatedTransactions.add(transaction)
        }
        val updatedTransactions = mutableListOf<TransactionEntity>()
        val updatedAssetClasses = mutableListOf<Pair<String, AssetClass>>()
        override suspend fun updateAssetClass(assetId: String, newAssetClass: AssetClass) {
            updatedAssetClasses.add(assetId to newAssetClass)
        }
        var confirmedDraftIds = mutableListOf<String>()
        override suspend fun confirmDraftTransaction(transactionId: String) {
            confirmedDraftIds.add(transactionId)
        }
        override suspend fun deleteTransaction(transactionId: String) {
            deletedTransactionIds.add(transactionId)
        }
        override suspend fun recalculateAsset(assetId: String) {}
        override suspend fun deleteAsset(assetId: String) {}
    }

    private val assetStock = AssetEntity(
        id = "nmdc",
        displayName = "NMDC Ltd",
        assetClass = AssetClass.STOCK,
        totalQuantity = BigDecimal("5"),
        totalInvested = BigDecimal("50.00"),
        averageCost = BigDecimal("10.00"),
        realizedPnL = BigDecimal("50.00"),
        status = AssetStatus.ACTIVE,
    )

    private val assetMf = AssetEntity(
        id = "ppfas_flexi",
        displayName = "Parag Parikh Flexi Cap",
        assetClass = AssetClass.MUTUAL_FUND,
        totalQuantity = BigDecimal("100"),
        totalInvested = BigDecimal("5000.00"),
        averageCost = BigDecimal("50.00"),
        realizedPnL = BigDecimal.ZERO,
        status = AssetStatus.ACTIVE,
    )

    private val buyNmdc = TransactionEntity(
        id = "tx-1",
        accountId = "acc-1",
        assetId = "nmdc",
        type = TransactionType.BUY,
        tradeDate = LocalDate.now().withDayOfMonth(1),
        settlementDate = LocalDate.now().withDayOfMonth(1),
        quantity = BigDecimal("10"),
        unitPrice = BigDecimal("10.00"),
        grossAmount = BigDecimal("100.00"),
        netAmount = BigDecimal("100.00"),
        currency = "INR",
        fingerprint = "fp-1",
        status = TransactionStatus.CONFIRMED,
        createdAt = 1000L,
    )

    private val sellNmdc = TransactionEntity(
        id = "tx-2",
        accountId = "acc-1",
        assetId = "nmdc",
        type = TransactionType.SELL,
        tradeDate = LocalDate.now(),
        settlementDate = LocalDate.now(),
        quantity = BigDecimal("5"),
        unitPrice = BigDecimal("20.00"),
        grossAmount = BigDecimal("100.00"),
        netAmount = BigDecimal("100.00"),
        currency = "INR",
        fingerprint = "fp-2",
        status = TransactionStatus.CONFIRMED,
        createdAt = 2000L,
    )

    private val buyMf = TransactionEntity(
        id = "tx-3",
        accountId = "acc-1",
        assetId = "ppfas_flexi",
        type = TransactionType.BUY,
        tradeDate = LocalDate.now().minusMonths(2),
        quantity = BigDecimal("100"),
        unitPrice = BigDecimal("50.00"),
        grossAmount = BigDecimal("5000.00"),
        netAmount = BigDecimal("5000.00"),
        currency = "INR",
        notes = "SIP investment",
        fingerprint = "fp-3",
        status = TransactionStatus.CONFIRMED,
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        deletedTransactionIds.clear()
        whenever(transactionDao.getAll()).thenReturn(transactionsFlow)
        whenever(assetDao.getAll()).thenReturn(assetsFlow)
        assetsFlow.value = listOf(assetStock, assetMf)
        transactionsFlow.value = listOf(sellNmdc, buyNmdc, buyMf)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun createViewModel() = ActivityViewModel(
        transactionDao = transactionDao,
        assetDao = assetDao,
        assetRepository = fakeAssetRepository,
        defaultDispatcher = testDispatcher,
    )

    @Test
    fun loadsTransactionsAndCalculatesFifoRealizedPnL() = runTest {
        val viewModel = createViewModel()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect {}
        }
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertEquals(3, state.transactions.size)
        assertEquals(3, state.totalCount)

        // Buy volume = 100 + 5000 = 5100
        assertEquals(BigDecimal("5100.00"), state.totalBuyVolume)
        // Sell volume = 100
        assertEquals(BigDecimal("100.00"), state.totalSellVolume)
        // Realized gain on sell: 5 qty * (20 - 10) = 50.00
        assertEquals(BigDecimal("50.00"), state.totalRealizedGain)

        // Check the individual SELL transaction item has realizedPnL = 50.00
        val sellItem = state.transactions.first { it.transaction.id == "tx-2" }
        assertEquals(BigDecimal("50.00"), sellItem.realizedPnL)
        assertEquals("NMDC Ltd", sellItem.assetDisplayName)
        assertEquals(AssetClass.STOCK, sellItem.assetClass)

        // Check BUY item has null realizedPnL
        val buyItem = state.transactions.first { it.transaction.id == "tx-1" }
        assertNull(buyItem.realizedPnL)
    }

    @Test
    fun searchFiltersByAssetDisplayNameAndNotes() = runTest {
        val viewModel = createViewModel()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect {}
        }
        advanceUntilIdle()

        // Filter by asset name "Parag"
        viewModel.onSearchQueryChange("Parag")
        advanceUntilIdle()
        assertEquals(1, viewModel.uiState.value.filteredTransactions.size)
        assertEquals("ppfas_flexi", viewModel.uiState.value.filteredTransactions[0].transaction.assetId)

        // Filter by note "SIP"
        viewModel.onSearchQueryChange("SIP")
        advanceUntilIdle()
        assertEquals(1, viewModel.uiState.value.filteredTransactions.size)
        assertEquals("tx-3", viewModel.uiState.value.filteredTransactions[0].transaction.id)

        // Clear filter
        viewModel.onSearchQueryChange("")
        advanceUntilIdle()
        assertEquals(3, viewModel.uiState.value.filteredTransactions.size)
    }

    @Test
    fun typeFilterFiltersCorrectly() = runTest {
        val viewModel = createViewModel()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect {}
        }
        advanceUntilIdle()

        viewModel.onSelectTypeFilter(TransactionType.SELL)
        advanceUntilIdle()
        assertEquals(1, viewModel.uiState.value.filteredTransactions.size)
        assertEquals("tx-2", viewModel.uiState.value.filteredTransactions[0].transaction.id)

        viewModel.onSelectTypeFilter(TransactionType.BUY)
        advanceUntilIdle()
        assertEquals(2, viewModel.uiState.value.filteredTransactions.size)
    }

    @Test
    fun assetClassFilterFiltersMutualFundsAndStocks() = runTest {
        val viewModel = createViewModel()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect {}
        }
        advanceUntilIdle()

        // Filter by MUTUAL_FUND
        viewModel.onSelectAssetClassFilter(AssetClass.MUTUAL_FUND)
        advanceUntilIdle()
        assertEquals(1, viewModel.uiState.value.filteredTransactions.size)
        assertEquals(AssetClass.MUTUAL_FUND, viewModel.uiState.value.filteredTransactions[0].assetClass)

        // Filter by STOCK
        viewModel.onSelectAssetClassFilter(AssetClass.STOCK)
        advanceUntilIdle()
        assertEquals(2, viewModel.uiState.value.filteredTransactions.size)
    }

    @Test
    fun dateRangeFiltersCorrectly() = runTest {
        val viewModel = createViewModel()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect {}
        }
        advanceUntilIdle()

        // THIS_MONTH includes transactions from this month (tx-1 and tx-2)
        viewModel.onSelectDateRange(ActivityDateRange.THIS_MONTH)
        advanceUntilIdle()
        val thisMonth = viewModel.uiState.value.filteredTransactions
        assertTrue(thisMonth.any { it.transaction.id == "tx-1" })
        assertTrue(thisMonth.any { it.transaction.id == "tx-2" })
    }

    @Test
    fun clearFiltersResetsAllFilters() = runTest {
        val viewModel = createViewModel()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect {}
        }
        advanceUntilIdle()

        viewModel.onSearchQueryChange("NMDC")
        viewModel.onSelectTypeFilter(TransactionType.SELL)
        viewModel.onSelectAssetClassFilter(AssetClass.STOCK)
        viewModel.onSelectDateRange(ActivityDateRange.THIS_MONTH)
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.isFilterActive)

        viewModel.clearFilters()
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.isFilterActive)
        assertEquals("", viewModel.uiState.value.searchQuery)
        assertNull(viewModel.uiState.value.selectedTypeFilter)
        assertNull(viewModel.uiState.value.selectedAssetClassFilter)
        assertEquals(ActivityDateRange.ALL, viewModel.uiState.value.selectedDateRange)
        assertEquals(3, viewModel.uiState.value.filteredTransactions.size)
    }

    @Test
    fun transactionClickAndDismissDetails() = runTest {
        val viewModel = createViewModel()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect {}
        }
        advanceUntilIdle()

        val item = viewModel.uiState.value.transactions[0]
        viewModel.onTransactionClick(item)
        advanceUntilIdle()
        assertEquals(item, viewModel.uiState.value.selectedTransactionForDetails)

        viewModel.onDismissDetails()
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.selectedTransactionForDetails)
    }

    @Test
    fun deleteTransactionCallsRepositoryAndRecalculates() = runTest {
        val viewModel = createViewModel()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect {}
        }
        advanceUntilIdle()

        viewModel.onDeleteTransactionRequested(sellNmdc)
        advanceUntilIdle()
        assertEquals(sellNmdc, viewModel.uiState.value.transactionToDelete)

        viewModel.onConfirmDeleteTransaction()
        advanceUntilIdle()

        assertEquals(listOf("tx-2"), deletedTransactionIds)
        assertNull(viewModel.uiState.value.transactionToDelete)
        assertNotNull(viewModel.uiState.value.userMessage)
    }

    @Test
    fun restoresFiltersAndQueryFromSavedStateHandle() = runTest {
        val handle = SavedStateHandle()
        val firstVm = ActivityViewModel(
            transactionDao = transactionDao,
            assetDao = assetDao,
            assetRepository = fakeAssetRepository,
            savedStateHandle = handle,
            defaultDispatcher = testDispatcher,
        )
        firstVm.onSearchQueryChange("NMDC")
        firstVm.onSelectTypeFilter(TransactionType.SELL)
        firstVm.onSelectAssetClassFilter(AssetClass.STOCK)
        firstVm.onSelectDateRange(ActivityDateRange.THIS_MONTH)

        val recreatedVm = ActivityViewModel(
            transactionDao = transactionDao,
            assetDao = assetDao,
            assetRepository = fakeAssetRepository,
            savedStateHandle = handle,
            defaultDispatcher = testDispatcher,
        )
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            recreatedVm.uiState.collect {}
        }
        advanceUntilIdle()

        val state = recreatedVm.uiState.value
        assertEquals("NMDC", state.searchQuery)
        assertEquals(TransactionType.SELL, state.selectedTypeFilter)
        assertEquals(AssetClass.STOCK, state.selectedAssetClassFilter)
        assertEquals(ActivityDateRange.THIS_MONTH, state.selectedDateRange)
        assertEquals(1, state.filteredTransactions.size)
        assertEquals("tx-2", state.filteredTransactions.single().transaction.id)
    }

    @Test
    fun flagsUnmatchedSellAsUnknownCostBasis() = runTest {
        val unmatchedSell = TransactionEntity(
            id = "tx-unmatched",
            accountId = "acc-1",
            assetId = "mystery_stock",
            type = TransactionType.SELL,
            tradeDate = LocalDate.now(),
            quantity = BigDecimal("5"),
            unitPrice = BigDecimal("100.00"),
            grossAmount = BigDecimal("500.00"),
            netAmount = BigDecimal("500.00"),
            currency = "INR",
            fingerprint = "fp-unmatched",
            status = TransactionStatus.CONFIRMED,
        )
        transactionsFlow.value = listOf(buyNmdc, sellNmdc, unmatchedSell)

        val viewModel = createViewModel()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect {}
        }
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state.hasUnknownCostBasisWarning)
        assertTrue(state.transactions.first { it.transaction.id == "tx-unmatched" }.hasUnknownCostBasis)
        assertFalse(state.transactions.first { it.transaction.id == "tx-2" }.hasUnknownCostBasis)
    }

    @Test
    fun confirmDeleteGuardsDoubleTapAndRethrowsCancellation() = runTest {
        val gate = CompletableDeferred<Unit>()
        var deleteCalls = 0
        val slowRepo = object : AssetRepository by fakeAssetRepository {
            override suspend fun deleteTransaction(transactionId: String) {
                deleteCalls++
                gate.await()
            }
        }
        val viewModel = ActivityViewModel(
            transactionDao = transactionDao,
            assetDao = assetDao,
            assetRepository = slowRepo,
            defaultDispatcher = testDispatcher,
        )
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect {}
        }
        advanceUntilIdle()

        viewModel.onDeleteTransactionRequested(sellNmdc)
        viewModel.onConfirmDeleteTransaction()
        viewModel.onConfirmDeleteTransaction()
        testScheduler.runCurrent()
        assertEquals(1, deleteCalls)

        gate.complete(Unit)
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.isDeleting)

        val cancellingRepo = object : AssetRepository by fakeAssetRepository {
            override suspend fun deleteTransaction(transactionId: String) {
                throw CancellationException("cancelled")
            }
        }
        val cancelVm = ActivityViewModel(
            transactionDao = transactionDao,
            assetDao = assetDao,
            assetRepository = cancellingRepo,
            defaultDispatcher = testDispatcher,
        )
        cancelVm.onDeleteTransactionRequested(sellNmdc)
        cancelVm.onConfirmDeleteTransaction()
        advanceUntilIdle()
        assertNull(cancelVm.userMessage.value)
    }

    @Test
    fun formatsMonthHeadersUsingCurrentLocaleDynamicallyAndOffloadsToDefaultDispatcher() = runTest {
        val originalLocale = java.util.Locale.getDefault()
        try {
            java.util.Locale.setDefault(java.util.Locale.US)
            val separateDefaultDispatcher = StandardTestDispatcher(testScheduler)
            val vm = ActivityViewModel(
                transactionDao = transactionDao,
                assetDao = assetDao,
                assetRepository = fakeAssetRepository,
                defaultDispatcher = separateDefaultDispatcher,
            )
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                vm.uiState.collect {}
            }
            assertTrue(vm.uiState.value.isLoading)

            advanceUntilIdle()
            val expectedFormatterEn = java.time.format.DateTimeFormatter.ofPattern("MMMM yyyy", java.util.Locale.US)
            val expectedKeyEn = buyNmdc.tradeDate.format(expectedFormatterEn)
            assertTrue(vm.uiState.value.groupedTransactions.containsKey(expectedKeyEn))

            // Switch runtime Locale and trigger re-emission
            java.util.Locale.setDefault(java.util.Locale.FRANCE)
            vm.onSearchQueryChange("")
            vm.onSelectDateRange(ActivityDateRange.THIS_YEAR)
            advanceUntilIdle()
            val expectedFormatterFr = java.time.format.DateTimeFormatter.ofPattern("MMMM yyyy", java.util.Locale.FRANCE)
            val expectedKeyFr = buyNmdc.tradeDate.format(expectedFormatterFr)
            assertTrue(vm.uiState.value.groupedTransactions.containsKey(expectedKeyFr))
        } finally {
            java.util.Locale.setDefault(originalLocale)
        }
    }

    @Test
    fun transferOutDoesNotShowSyntheticRealizedGain() = runTest {
        val transferOut = TransactionEntity(
            id = "tx-transfer",
            accountId = "acc-1",
            assetId = "nmdc",
            type = TransactionType.TRANSFER_OUT,
            tradeDate = LocalDate.now(),
            quantity = BigDecimal("5"),
            unitPrice = BigDecimal("25.00"),
            grossAmount = BigDecimal("125.00"),
            netAmount = BigDecimal("125.00"),
            currency = "INR",
            fingerprint = "fp-tr-out",
            status = TransactionStatus.CONFIRMED,
        )
        transactionsFlow.value = listOf(buyNmdc, transferOut)
        val vm = createViewModel()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.uiState.collect {}
        }
        advanceUntilIdle()

        val transferItem = vm.uiState.value.transactions.first { it.transaction.id == "tx-transfer" }
        assertNull(transferItem.realizedPnL)
        assertEquals(0, BigDecimal.ZERO.compareTo(vm.uiState.value.totalRealizedGain))
    }

    @Test
    fun filtersDraftsAndConfirmedTransactionsComputesProvenanceAndExcludesDraftsFromKpiTotals() = runTest {
        val draftTx = buyNmdc.copy(
            id = "tx-draft-ai",
            netAmount = BigDecimal("99999.00"),
            documentId = "doc-ai-1",
            confidence = 0.91,
            status = TransactionStatus.DRAFT,
        )
        val parsedTx = buyMf.copy(
            id = "tx-parsed-csv",
            documentId = "doc-csv-1",
            confidence = null,
            status = TransactionStatus.CONFIRMED,
        )
        transactionsFlow.value = listOf(buyNmdc, parsedTx, draftTx)

        val vm = createViewModel()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.uiState.collect {}
        }
        advanceUntilIdle()

        val initialState = vm.uiState.value
        assertEquals(1, initialState.draftCount)
        assertEquals(2, initialState.totalCount)
        assertEquals(0, BigDecimal("5100.00").compareTo(initialState.totalBuyVolume))
        assertTrue(initialState.dayGroupedTransactions.isNotEmpty())

        assertEquals(
            ActivityProvenance.MANUAL,
            initialState.transactions.first { it.transaction.id == buyNmdc.id }.provenance,
        )
        assertEquals(
            ActivityProvenance.AI_EXTRACTED,
            initialState.transactions.first { it.transaction.id == draftTx.id }.provenance,
        )
        assertEquals(
            ActivityProvenance.STRUCTURED,
            initialState.transactions.first { it.transaction.id == parsedTx.id }.provenance,
        )

        vm.onSelectStatusFilter(ActivityStatusFilter.DRAFT)
        advanceUntilIdle()
        assertEquals(listOf(draftTx.id), vm.uiState.value.filteredTransactions.map { it.transaction.id })

        vm.onSelectStatusFilter(ActivityStatusFilter.CONFIRMED)
        advanceUntilIdle()
        assertEquals(listOf(buyNmdc.id, parsedTx.id), vm.uiState.value.filteredTransactions.map { it.transaction.id })
    }

    @Test
    fun incrementalScrollPaginationLoadsInPagesAndResetsOnFilterChange() = runTest {
        val total = 60
        val baseDate = LocalDate.of(2026, 12, 1)
        transactionsFlow.value = (0 until total).map { index ->
            buyNmdc.copy(
                id = "tx-page-$index",
                tradeDate = baseDate.minusDays(index.toLong()),
                fingerprint = "fp-page-$index",
                createdAt = 10_000L - index,
            )
        }

        val vm = createViewModel()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.uiState.collect {}
        }
        advanceUntilIdle()

        val initial = vm.uiState.value
        assertEquals(total, initial.totalFilteredCount)
        assertEquals(ActivityViewModel.PAGE_SIZE, initial.visibleTransactions.size)
        assertFalse(initial.hasMoreAbove)
        assertTrue(initial.hasMoreBelow)
        assertEquals(
            ActivityViewModel.PAGE_SIZE,
            initial.dayGroupedTransactions.values.sumOf { it.size },
        )

        vm.loadMoreBelow()
        advanceUntilIdle()
        val afterFirstLoad = vm.uiState.value
        assertEquals(ActivityViewModel.PAGE_SIZE * 2, afterFirstLoad.visibleTransactions.size)
        assertTrue(afterFirstLoad.hasMoreBelow)

        vm.loadMoreBelow()
        advanceUntilIdle()
        val afterSecondLoad = vm.uiState.value
        assertEquals(total, afterSecondLoad.visibleTransactions.size)
        assertFalse(afterSecondLoad.hasMoreBelow)

        // Changing a filter resets the window back to PAGE_SIZE
        vm.onSelectTypeFilter(TransactionType.BUY)
        advanceUntilIdle()
        val afterFilter = vm.uiState.value
        assertEquals(ActivityViewModel.PAGE_SIZE, afterFilter.visibleTransactions.size)
        assertTrue(afterFilter.hasMoreBelow)
    }

    @Test
    fun loadMoreAbovePrependsEarlierTransactionsWhenAnchoredBelowTop() = runTest {
        val total = 60
        val baseDate = LocalDate.of(2026, 12, 1)
        transactionsFlow.value = (0 until total).map { index ->
            buyNmdc.copy(
                id = "tx-up-$index",
                tradeDate = baseDate.minusDays(index.toLong()),
                fingerprint = "fp-up-$index",
                createdAt = 10_000L - index,
            )
        }

        val vm = createViewModel()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.uiState.collect {}
        }
        advanceUntilIdle()

        vm.setWindowAnchorForTesting(start = 30, end = 55)
        advanceUntilIdle()
        val anchored = vm.uiState.value
        assertEquals(30, anchored.visibleStartIndex)
        assertTrue(anchored.hasMoreAbove)
        assertTrue(anchored.hasMoreBelow)
        assertEquals("tx-up-30", anchored.visibleTransactions.first().transaction.id)

        vm.loadMoreAbove()
        advanceUntilIdle()
        val afterScrollUp = vm.uiState.value
        assertEquals(30 - ActivityViewModel.PAGE_SIZE, afterScrollUp.visibleStartIndex)
        assertTrue(afterScrollUp.hasMoreAbove)
        assertEquals("tx-up-5", afterScrollUp.visibleTransactions.first().transaction.id)

        vm.loadMoreAbove()
        advanceUntilIdle()
        val atTop = vm.uiState.value
        assertEquals(0, atTop.visibleStartIndex)
        assertFalse(atTop.hasMoreAbove)
        assertEquals("tx-up-0", atTop.visibleTransactions.first().transaction.id)
    }

    @Test
    fun updateTransactionAndUpdateAssetClassDelegateToRepository() = runTest {
        val vm = createViewModel()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.uiState.collect {}
        }
        advanceUntilIdle()

        val edited = buyNmdc.copy(netAmount = BigDecimal("1234.00"), broker = "Zerodha")
        vm.updateTransaction(edited)
        vm.updateAssetClass("nmdc", AssetClass.MUTUAL_FUND)
        advanceUntilIdle()

        assertEquals(listOf(edited), fakeAssetRepository.updatedTransactions)
        assertEquals(listOf("nmdc" to AssetClass.MUTUAL_FUND), fakeAssetRepository.updatedAssetClasses)
    }

    @Test
    fun searchQueryMatchesBrokerAndAmount() = runTest {
        val customTxn = buyNmdc.copy(
            id = "tx-broker",
            broker = "Kuvera",
            netAmount = BigDecimal("4321.50"),
        )
        transactionsFlow.value = listOf(customTxn, buyNmdc.copy(id = "tx-other", assetId = "ppfas_flexi"))
        val vm = createViewModel()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.uiState.collect {}
        }
        advanceUntilIdle()

        vm.onSearchQueryChange("kuvera")
        advanceUntilIdle()
        assertEquals(listOf("tx-broker"), vm.uiState.value.filteredTransactions.map { it.transaction.id })

        vm.onSearchQueryChange("4321.50")
        advanceUntilIdle()
        assertEquals(listOf("tx-broker"), vm.uiState.value.filteredTransactions.map { it.transaction.id })
    }
}
