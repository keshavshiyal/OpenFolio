package com.openfolio.feature.activity

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.openfolio.core.data.local.dao.AssetDao
import com.openfolio.core.data.local.dao.TransactionDao
import com.openfolio.core.data.local.entity.AssetClass
import com.openfolio.core.data.local.entity.TransactionEntity
import com.openfolio.core.data.local.entity.TransactionStatus
import com.openfolio.core.data.local.entity.TransactionType
import com.openfolio.core.data.repository.SettingsRepository
import com.openfolio.core.di.DefaultDispatcher
import com.openfolio.core.domain.calculator.FifoCostBasisCalculator
import com.openfolio.core.domain.repository.AssetRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import java.math.BigDecimal
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import com.openfolio.core.domain.model.SourceTrailUiState
import com.openfolio.core.domain.usecase.SourceTrailUseCase
import com.openfolio.core.ui.components.SourceTrailStateHolder
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
class ActivityViewModel @Inject constructor(
    private val transactionDao: TransactionDao,
    private val assetDao: AssetDao,
    private val assetRepository: AssetRepository,
    private val settingsRepository: SettingsRepository? = null,
    private val savedStateHandle: SavedStateHandle = SavedStateHandle(),
    @DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val sourceTrailUseCase: SourceTrailUseCase? = null,
) : ViewModel() {

    val searchQuery: StateFlow<String> = savedStateHandle.getStateFlow(KEY_SEARCH_QUERY, "")

    private val _selectedTypeFilter = MutableStateFlow(
        savedStateHandle.get<String?>(KEY_TYPE_FILTER)?.let {
            runCatching { TransactionType.valueOf(it) }.getOrNull()
        },
    )
    val selectedTypeFilter: StateFlow<TransactionType?> = _selectedTypeFilter.asStateFlow()

    private val _selectedAssetClassFilter = MutableStateFlow(
        savedStateHandle.get<String?>(KEY_ASSET_CLASS_FILTER)?.let {
            runCatching { AssetClass.valueOf(it) }.getOrNull()
        },
    )
    val selectedAssetClassFilter: StateFlow<AssetClass?> = _selectedAssetClassFilter.asStateFlow()

    private val _selectedDateRange = MutableStateFlow(
        savedStateHandle.get<String?>(KEY_DATE_RANGE)?.let {
            runCatching { ActivityDateRange.valueOf(it) }.getOrNull()
        } ?: ActivityDateRange.ALL,
    )
    val selectedDateRange: StateFlow<ActivityDateRange> = _selectedDateRange.asStateFlow()

    private val _selectedStatusFilter = MutableStateFlow(
        savedStateHandle.get<String?>(KEY_STATUS_FILTER)?.let {
            runCatching { ActivityStatusFilter.valueOf(it) }.getOrNull()
        } ?: ActivityStatusFilter.ALL,
    )
    val selectedStatusFilter: StateFlow<ActivityStatusFilter> = _selectedStatusFilter.asStateFlow()

    private val _localShowValues = MutableStateFlow(true)
    private val sourceTrailHolder = SourceTrailStateHolder(viewModelScope, sourceTrailUseCase)
    val sourceTrailState: StateFlow<SourceTrailUiState?> = sourceTrailHolder.state

    private val _selectedTransactionForDetails = MutableStateFlow<ActivityTransactionItem?>(null)
    val selectedTransactionForDetails: StateFlow<ActivityTransactionItem?> =
        _selectedTransactionForDetails.asStateFlow()

    private val _transactionToDelete = MutableStateFlow<TransactionEntity?>(null)
    val transactionToDelete: StateFlow<TransactionEntity?> = _transactionToDelete.asStateFlow()

    private val _isDeleting = MutableStateFlow(false)
    val isDeleting: StateFlow<Boolean> = _isDeleting.asStateFlow()

    private val _userMessage = MutableStateFlow<String?>(null)
    val userMessage: StateFlow<String?> = _userMessage.asStateFlow()

    private val _windowBounds = MutableStateFlow(WindowBounds(start = 0, end = PAGE_SIZE))
    @Volatile
    private var latestFilteredCount: Int = 0

    private val mappedBaseFlow = combine(
        transactionDao.getAll(),
        assetDao.getAll(),
    ) { rawTxns, allAssets ->
        val assetsById = allAssets.associateBy { it.id }

        // Compute realized gains and unmatched cost basis flags across confirmed transactions only
        val confirmedTxns = rawTxns.filter { it.status != TransactionStatus.DRAFT }
        val txnsByAsset = confirmedTxns.groupBy { it.assetId }
        val allGainsMap = mutableMapOf<String, BigDecimal>()
        val unmatchedTxnIds = mutableSetOf<String>()
        val selfTransferTxnIds = mutableSetOf<String>()
        for ((_, assetTxns) in txnsByAsset) {
            val gainResult = FifoCostBasisCalculator.calculateTransactionGainsDetailed(
                transactions = assetTxns,
                assetsById = assetsById,
            )
            allGainsMap.putAll(gainResult.gainsByTransactionId)
            unmatchedTxnIds.addAll(gainResult.unmatchedSellTransactionIds)
            selfTransferTxnIds.addAll(gainResult.selfTransferTransactionIds)
        }

        // Map raw transactions to rich UI items
        val allItems = rawTxns.map { tx ->
            val asset = assetsById[tx.assetId]
            val displayName = asset?.displayName ?: formatAssetIdNicely(tx.assetId)
            val assetClass = asset?.assetClass ?: AssetClass.STOCK
            val isSelfTransfer = tx.id in selfTransferTxnIds
            val isConfirmed = tx.status != TransactionStatus.DRAFT
            val realizedPnL = if (isConfirmed && (tx.type == TransactionType.SELL || tx.type == TransactionType.TRANSFER_OUT) && !isSelfTransfer) {
                allGainsMap[tx.id] ?: BigDecimal.ZERO
            } else null

            val provenance = when {
                tx.documentId.isNullOrBlank() || tx.documentId.startsWith("manual_") -> ActivityProvenance.MANUAL
                tx.confidence != null -> ActivityProvenance.AI_EXTRACTED
                else -> ActivityProvenance.STRUCTURED
            }

            ActivityTransactionItem(
                transaction = tx,
                assetDisplayName = displayName,
                assetClass = assetClass,
                currency = tx.currency,
                realizedPnL = realizedPnL,
                hasUnknownCostBasis = isConfirmed && (tx.id in unmatchedTxnIds),
                provenance = provenance,
            )
        }

        // Summary metrics across confirmed transactions only
        var totalBuyVolume = BigDecimal.ZERO
        var totalSellVolume = BigDecimal.ZERO
        var totalRealizedGain = BigDecimal.ZERO
        var draftCount = 0

        for (item in allItems) {
            if (item.transaction.status == TransactionStatus.DRAFT) {
                draftCount++
                continue
            }
            when (item.transaction.type) {
                TransactionType.BUY, TransactionType.TRANSFER_IN, TransactionType.REINVESTMENT -> {
                    totalBuyVolume = totalBuyVolume.add(item.transaction.netAmount)
                }
                TransactionType.SELL, TransactionType.TRANSFER_OUT -> {
                    totalSellVolume = totalSellVolume.add(item.transaction.netAmount)
                    item.realizedPnL?.let { totalRealizedGain = totalRealizedGain.add(it) }
                }
                else -> Unit
            }
        }

        MappedActivityData(
            allItems = allItems,
            totalBuyVolume = totalBuyVolume,
            totalSellVolume = totalSellVolume,
            totalRealizedGain = totalRealizedGain,
            draftCount = draftCount,
            hasUnknownCostBasisWarning = allItems.any { it.hasUnknownCostBasis },
        )
    }.catch {
        emit(
            MappedActivityData(
                allItems = emptyList(),
                totalBuyVolume = BigDecimal.ZERO,
                totalSellVolume = BigDecimal.ZERO,
                totalRealizedGain = BigDecimal.ZERO,
                draftCount = 0,
                hasUnknownCostBasisWarning = false,
            ),
        )
    }.flowOn(defaultDispatcher)

    private val filterParamsFlow = combine(
        searchQuery,
        _selectedTypeFilter,
        _selectedAssetClassFilter,
        _selectedDateRange,
        _selectedStatusFilter,
    ) { query, typeFilter, classFilter, dateRange, statusFilter ->
        FilterParams(query, typeFilter, classFilter, dateRange, statusFilter)
    }.distinctUntilChanged()

    private val filteredActivityFlow = combine(
        mappedBaseFlow,
        filterParamsFlow,
    ) { base, filters ->
        val filtered = base.allItems.filter { item ->
            matchesQuery(item, filters.query) &&
                matchesType(item, filters.typeFilter) &&
                matchesAssetClass(item, filters.classFilter) &&
                matchesDateRange(item, filters.dateRange) &&
                matchesStatusFilter(item, filters.statusFilter)
        }
        FilteredActivityData(base = base, filters = filters, filtered = filtered)
    }.onEach { latestFilteredCount = it.filtered.size }
        .flowOn(defaultDispatcher)

    val uiState: StateFlow<ActivityUiState> = combine(
        filteredActivityFlow,
        _windowBounds,
        settingsRepository?.showValuesFlow ?: _localShowValues,
        combine(
            _selectedTransactionForDetails,
            _transactionToDelete,
            _isDeleting,
            _userMessage,
        ) { details, toDelete, deleting, message ->
            UiDialogParams(details, toDelete, deleting, message)
        },
    ) { filteredData, bounds, showValues, dialogs ->
        val base = filteredData.base
        val filters = filteredData.filters
        val filtered = filteredData.filtered

        val safeStart = bounds.start.coerceIn(0, filtered.size)
        val safeEnd = bounds.end.coerceIn(safeStart, filtered.size)
        val visibleItems = if (safeStart < safeEnd) {
            filtered.subList(safeStart, safeEnd)
        } else {
            emptyList()
        }

        // Group only the visible window items by Month & Year and by Day in reverse chronological order
        val monthYearFormatter = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault())
        val dayFormatter = DateTimeFormatter.ofPattern("EEEE, dd MMM yyyy", Locale.getDefault())
        val shortDayFormatter = DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.getDefault())
        val today = LocalDate.now()
        val yesterday = today.minusDays(1)
        val grouped = linkedMapOf<String, MutableList<ActivityTransactionItem>>()
        val dayGrouped = linkedMapOf<String, MutableList<ActivityTransactionItem>>()
        for (item in visibleItems) {
            val d = item.transaction.tradeDate
            val monthKey = d.format(monthYearFormatter)
            grouped.getOrPut(monthKey) { mutableListOf() }.add(item)
            val dayKey = when (d) {
                today -> "Today • ${d.format(shortDayFormatter)}"
                yesterday -> "Yesterday • ${d.format(shortDayFormatter)}"
                else -> d.format(dayFormatter)
            }
            dayGrouped.getOrPut(dayKey) { mutableListOf() }.add(item)
        }

        ActivityUiState(
            isLoading = false,
            transactions = base.allItems,
            filteredTransactions = filtered,
            visibleTransactions = visibleItems,
            groupedTransactions = grouped,
            dayGroupedTransactions = dayGrouped,
            visibleStartIndex = safeStart,
            hasMoreAbove = safeStart > 0,
            hasMoreBelow = safeEnd < filtered.size,
            totalFilteredCount = filtered.size,
            searchQuery = filters.query,
            selectedTypeFilter = filters.typeFilter,
            selectedAssetClassFilter = filters.classFilter,
            selectedDateRange = filters.dateRange,
            selectedStatusFilter = filters.statusFilter,
            draftCount = base.draftCount,
            showValues = showValues,
            totalCount = base.allItems.size - base.draftCount,
            totalBuyVolume = base.totalBuyVolume,
            totalSellVolume = base.totalSellVolume,
            totalRealizedGain = base.totalRealizedGain,
            hasUnknownCostBasisWarning = base.hasUnknownCostBasisWarning,
            selectedTransactionForDetails = dialogs.details,
            transactionToDelete = dialogs.toDelete,
            isDeleting = dialogs.deleting,
            userMessage = dialogs.message,
        )
    }.flowOn(defaultDispatcher)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = ActivityUiState(isLoading = true),
        )

    private fun resetWindow() {
        _windowBounds.value = WindowBounds(start = 0, end = PAGE_SIZE)
    }

    fun loadMoreBelow() {
        val total = maxOf(uiState.value.totalFilteredCount, latestFilteredCount)
        _windowBounds.update { current ->
            val currentEnd = current.end.coerceAtMost(total)
            if (currentEnd >= total) {
                current
            } else {
                val nextEnd = (currentEnd + PAGE_SIZE).coerceAtMost(total)
                current.copy(end = nextEnd)
            }
        }
    }

    fun loadMoreAbove() {
        _windowBounds.update { current ->
            if (current.start <= 0) {
                current
            } else {
                val nextStart = (current.start - PAGE_SIZE).coerceAtLeast(0)
                current.copy(start = nextStart)
            }
        }
    }

    fun setWindowAnchorForTesting(start: Int, end: Int) {
        _windowBounds.value = WindowBounds(start = start.coerceAtLeast(0), end = end.coerceAtLeast(start))
    }

    fun onSearchQueryChange(query: String) {
        savedStateHandle[KEY_SEARCH_QUERY] = query
        resetWindow()
    }

    fun onSelectTypeFilter(type: TransactionType?) {
        _selectedTypeFilter.value = type
        savedStateHandle[KEY_TYPE_FILTER] = type?.name
        resetWindow()
    }

    fun onSelectAssetClassFilter(assetClass: AssetClass?) {
        _selectedAssetClassFilter.value = assetClass
        savedStateHandle[KEY_ASSET_CLASS_FILTER] = assetClass?.name
        resetWindow()
    }

    fun onSelectDateRange(range: ActivityDateRange) {
        _selectedDateRange.value = range
        savedStateHandle[KEY_DATE_RANGE] = range.name
        resetWindow()
    }

    fun onSelectStatusFilter(status: ActivityStatusFilter) {
        _selectedStatusFilter.value = status
        savedStateHandle[KEY_STATUS_FILTER] = status.name
        resetWindow()
    }

    fun clearFilters() {
        savedStateHandle[KEY_SEARCH_QUERY] = ""
        _selectedTypeFilter.value = null
        savedStateHandle[KEY_TYPE_FILTER] = null
        _selectedAssetClassFilter.value = null
        savedStateHandle[KEY_ASSET_CLASS_FILTER] = null
        _selectedDateRange.value = ActivityDateRange.ALL
        savedStateHandle[KEY_DATE_RANGE] = ActivityDateRange.ALL.name
        _selectedStatusFilter.value = ActivityStatusFilter.ALL
        savedStateHandle[KEY_STATUS_FILTER] = ActivityStatusFilter.ALL.name
        resetWindow()
    }

    fun toggleShowValues() {
        if (settingsRepository != null) {
            viewModelScope.launch {
                settingsRepository.toggleShowValues()
            }
        } else {
            _localShowValues.update { !it }
        }
    }

    fun onTransactionClick(item: ActivityTransactionItem) {
        _selectedTransactionForDetails.value = item
    }

    fun onDismissDetails() {
        _selectedTransactionForDetails.value = null
    }

    fun onDeleteTransactionRequested(transaction: TransactionEntity) {
        _transactionToDelete.value = transaction
    }

    fun onDismissDeleteDialog() {
        _transactionToDelete.value = null
    }

    fun onConfirmDeleteTransaction() {
        val toDelete = _transactionToDelete.value ?: return
        if (!_isDeleting.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                assetRepository.deleteTransaction(toDelete.id)
                _userMessage.value = "Transaction deleted and asset recalculated."
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                _userMessage.value = e.message ?: "Failed to delete transaction."
            } finally {
                _isDeleting.value = false
                _transactionToDelete.value = null
                _selectedTransactionForDetails.value = null
            }
        }
    }

    fun clearMessage() {
        _userMessage.value = null
    }

    fun confirmDraftTransaction(transactionId: String) {
        viewModelScope.launch {
            try {
                assetRepository.confirmDraftTransaction(transactionId)
                _selectedTransactionForDetails.value = null
                _userMessage.value = "Draft confirmed and included in portfolio valuation."
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                _userMessage.value = e.message ?: "Failed to confirm draft."
            }
        }
    }

    fun updateTransaction(updatedTransaction: TransactionEntity) {
        viewModelScope.launch {
            try {
                assetRepository.updateTransaction(updatedTransaction)
                _selectedTransactionForDetails.value = null
                _userMessage.value = "Transaction updated and asset recalculated."
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                _userMessage.value = e.message ?: "Failed to update transaction."
            }
        }
    }

    fun updateAssetClass(assetId: String, newAssetClass: AssetClass) {
        viewModelScope.launch {
            try {
                assetRepository.updateAssetClass(assetId, newAssetClass)
                _selectedTransactionForDetails.value = null
                _userMessage.value = "Asset category updated to ${newAssetClass.name.replace('_', ' ')}."
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                _userMessage.value = e.message ?: "Failed to update asset category."
            }
        }
    }

    fun openTransactionSourceTrail(transaction: TransactionEntity) {
        sourceTrailHolder.openForTransaction(
            transaction = transaction,
            currency = transaction.currency,
        )
    }

    fun dismissSourceTrail() {
        sourceTrailHolder.dismiss()
    }

    private fun matchesQuery(item: ActivityTransactionItem, query: String): Boolean {
        if (query.isBlank()) return true
        val trimmed = query.trim()
        val tx = item.transaction
        return item.assetDisplayName.contains(trimmed, ignoreCase = true) ||
            tx.type.name.contains(trimmed, ignoreCase = true) ||
            tx.type.name.replace("_", " ").contains(trimmed, ignoreCase = true) ||
            item.assetClass.name.contains(trimmed, ignoreCase = true) ||
            item.assetClass.name.replace("_", " ").contains(trimmed, ignoreCase = true) ||
            tx.broker?.contains(trimmed, ignoreCase = true) == true ||
            tx.tradeDate.toString().contains(trimmed, ignoreCase = true) ||
            tx.netAmount.toPlainString().contains(trimmed, ignoreCase = true) ||
            tx.notes?.contains(trimmed, ignoreCase = true) == true ||
            tx.description?.contains(trimmed, ignoreCase = true) == true
    }

    private fun matchesType(item: ActivityTransactionItem, type: TransactionType?): Boolean {
        if (type == null) return true
        return item.transaction.type == type
    }

    private fun matchesAssetClass(item: ActivityTransactionItem, assetClass: AssetClass?): Boolean {
        if (assetClass == null) return true
        return item.assetClass == assetClass
    }

    private fun matchesStatusFilter(
        item: ActivityTransactionItem,
        statusFilter: ActivityStatusFilter,
    ): Boolean = when (statusFilter) {
        ActivityStatusFilter.ALL -> true
        ActivityStatusFilter.CONFIRMED -> item.transaction.status != TransactionStatus.DRAFT
        ActivityStatusFilter.DRAFT -> item.transaction.status == TransactionStatus.DRAFT
    }

    private fun matchesDateRange(item: ActivityTransactionItem, range: ActivityDateRange): Boolean {
        if (range == ActivityDateRange.ALL) return true
        val now = LocalDate.now()
        val txDate = item.transaction.tradeDate
        return when (range) {
            ActivityDateRange.ALL -> true
            ActivityDateRange.THIS_MONTH -> {
                txDate.year == now.year && txDate.month == now.month
            }
            ActivityDateRange.LAST_3_MONTHS -> {
                val threeMonthsAgo = now.minusMonths(3).withDayOfMonth(1)
                !txDate.isBefore(threeMonthsAgo)
            }
            ActivityDateRange.THIS_YEAR -> {
                txDate.year == now.year
            }
        }
    }

    private fun formatAssetIdNicely(assetId: String): String {
        if (assetId.isBlank()) return assetId
        return assetId
            .replace('_', ' ')
            .split(' ')
            .filter { it.isNotBlank() }
            .joinToString(" ") { word ->
                word.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
            }
    }

    private data class MappedActivityData(
        val allItems: List<ActivityTransactionItem>,
        val totalBuyVolume: BigDecimal,
        val totalSellVolume: BigDecimal,
        val totalRealizedGain: BigDecimal,
        val draftCount: Int,
        val hasUnknownCostBasisWarning: Boolean,
    )

    private data class FilteredActivityData(
        val base: MappedActivityData,
        val filters: FilterParams,
        val filtered: List<ActivityTransactionItem>,
    )

    private data class WindowBounds(
        val start: Int,
        val end: Int,
    )

    private data class FilterParams(
        val query: String,
        val typeFilter: TransactionType?,
        val classFilter: AssetClass?,
        val dateRange: ActivityDateRange,
        val statusFilter: ActivityStatusFilter,
    )

    private data class UiDialogParams(
        val details: ActivityTransactionItem?,
        val toDelete: TransactionEntity?,
        val deleting: Boolean,
        val message: String?,
    )

    companion object {
        const val PAGE_SIZE = 25
        private const val KEY_SEARCH_QUERY = "activity_search_query"
        private const val KEY_TYPE_FILTER = "activity_type_filter"
        private const val KEY_ASSET_CLASS_FILTER = "activity_asset_class_filter"
        private const val KEY_DATE_RANGE = "activity_date_range"
        private const val KEY_STATUS_FILTER = "activity_status_filter"
    }
}
