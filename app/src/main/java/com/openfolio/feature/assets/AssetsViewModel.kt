package com.openfolio.feature.assets

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.openfolio.core.data.local.entity.AssetClass
import com.openfolio.core.data.local.entity.AssetEntity
import com.openfolio.core.data.local.entity.AssetStatus
import com.openfolio.core.data.repository.SettingsRepository
import com.openfolio.core.di.DefaultDispatcher
import com.openfolio.core.domain.repository.AssetRepository
import com.openfolio.core.domain.usecase.DocumentIngestionUseCase
import com.openfolio.core.domain.usecase.ManualTransactionUseCase
import com.openfolio.core.ui.components.ManualTransactionInput
import com.openfolio.core.utils.runSuspendCatching
import com.openfolio.feature.home.IngestionState
import dagger.hilt.android.lifecycle.HiltViewModel
import java.math.BigDecimal
import java.math.RoundingMode
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AssetSortOption(val displayName: String) {
    NAME_ASC("Name (A–Z)"),
    NAME_DESC("Name (Z–A)"),
    INVESTED_DESC("Invested (High–Low)"),
    INVESTED_ASC("Invested (Low–High)"),
    REALIZED_PNL_DESC("Realized P&L (High–Low)"),
    QUANTITY_DESC("Quantity (High–Low)"),
}

data class AssetUiModel(
    val id: String,
    val displayName: String,
    val assetClass: AssetClass,
    val currency: String,
    val totalQuantity: BigDecimal,
    val totalInvested: BigDecimal,
    val averageCost: BigDecimal,
    val realizedPnL: BigDecimal,
    val currentPrice: BigDecimal?,
    val currentValue: BigDecimal?,
    val unrealizedPnL: BigDecimal?,
    val status: AssetStatus,
)

data class AssetGroup(
    val assetClass: AssetClass,
    val title: String,
    val assets: List<AssetUiModel>,
    val totalInvested: BigDecimal,
    val totalRealizedPnL: BigDecimal,
)

data class AssetsUiState(
    val isLoading: Boolean = false,
    val searchQuery: String = "",
    val selectedClass: AssetClass? = null,
    val sortOption: AssetSortOption = AssetSortOption.NAME_ASC,
    val showValues: Boolean = true,
    val availableClasses: List<AssetClass> = emptyList(),
    val groupedAssets: List<AssetGroup> = emptyList(),
    val totalPortfolioInvested: BigDecimal = BigDecimal.ZERO,
    val totalPortfolioRealizedPnL: BigDecimal = BigDecimal.ZERO,
    val totalHoldingsCount: Int = 0,
    val isEmpty: Boolean = true,
)

fun AssetClass.toDisplayTitle(): String = when (this) {
    AssetClass.STOCK -> "Stocks"
    AssetClass.MUTUAL_FUND -> "Mutual Funds"
    AssetClass.BOND -> "Bonds"
    AssetClass.SGB -> "Sovereign Gold Bonds"
    AssetClass.FD -> "Fixed Deposits"
    AssetClass.HOUSE -> "Real Estate (House)"
    AssetClass.LAND -> "Real Estate (Land)"
    AssetClass.VEHICLE -> "Vehicles"
    AssetClass.CRYPTO -> "Crypto"
    AssetClass.GOLD -> "Gold"
    AssetClass.CASH -> "Cash"
    AssetClass.OTHER -> "Other"
}

@HiltViewModel
class AssetsViewModel @Inject constructor(
    private val assetRepository: AssetRepository,
    private val settingsRepository: SettingsRepository? = null,
    private val documentIngestionUseCase: DocumentIngestionUseCase? = null,
    private val manualTransactionUseCase: ManualTransactionUseCase? = null,
    private val savedStateHandle: SavedStateHandle = SavedStateHandle(),
    @DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {

    private val _searchQuery = savedStateHandle.getStateFlow(KEY_SEARCH_QUERY, "")
    private val _selectedClass = MutableStateFlow(
        savedStateHandle.get<String?>(KEY_SELECTED_CLASS)?.let {
            runCatching { AssetClass.valueOf(it) }.getOrNull()
        },
    )
    private val _sortOption = MutableStateFlow(
        savedStateHandle.get<String?>(KEY_SORT_OPTION)?.let {
            runCatching { AssetSortOption.valueOf(it) }.getOrNull()
        } ?: AssetSortOption.NAME_ASC,
    )
    private val _localShowValues = MutableStateFlow(true)
    private val _ingestionState = MutableStateFlow<IngestionState>(IngestionState.Idle)
    val ingestionState: StateFlow<IngestionState> = _ingestionState.asStateFlow()
    private val _isRecordingManual = MutableStateFlow(false)

    private val _pendingAssetClass = MutableStateFlow(
        savedStateHandle.get<String?>(KEY_PENDING_ASSET_CLASS)?.let {
            runCatching { AssetClass.valueOf(it) }.getOrNull()
        } ?: AssetClass.STOCK,
    )
    val pendingAssetClass: StateFlow<AssetClass> = _pendingAssetClass.asStateFlow()

    val existingAssets: StateFlow<List<AssetEntity>> = assetRepository.getAllAssets()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList(),
        )

    val uiState: StateFlow<AssetsUiState> = combine(
        assetRepository.getAllAssets(),
        _searchQuery,
        _selectedClass,
        _sortOption,
        settingsRepository?.showValuesFlow ?: _localShowValues,
    ) { assets, query, selectedClass, sortOption, showValues ->
        mapToUiState(assets, query, selectedClass, sortOption, showValues)
    }.flowOn(defaultDispatcher)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = AssetsUiState(isLoading = true),
        )

    fun onSearchQueryChange(query: String) {
        savedStateHandle[KEY_SEARCH_QUERY] = query
    }

    fun onSelectAssetClass(assetClass: AssetClass?) {
        _selectedClass.value = assetClass
        savedStateHandle[KEY_SELECTED_CLASS] = assetClass?.name
    }

    fun onSelectSortOption(sortOption: AssetSortOption) {
        _sortOption.value = sortOption
        savedStateHandle[KEY_SORT_OPTION] = sortOption.name
    }

    fun setPendingAssetClass(assetClass: AssetClass) {
        _pendingAssetClass.value = assetClass
        savedStateHandle[KEY_PENDING_ASSET_CLASS] = assetClass.name
    }

    fun ingestFile(uri: Uri, assetClass: AssetClass = pendingAssetClass.value) {
        val useCase = documentIngestionUseCase ?: return
        while (true) {
            val current = _ingestionState.value
            if (current == IngestionState.Loading) return
            if (_ingestionState.compareAndSet(current, IngestionState.Loading)) break
        }
        viewModelScope.launch {
            try {
                val result = useCase(uri, assetClass)
                _ingestionState.value = result.fold(
                    onSuccess = { document -> IngestionState.Success(document.fileName) },
                    onFailure = { throwable ->
                        IngestionState.Error(DocumentIngestionUseCase.mapFailureMessage(throwable))
                    },
                )
            } catch (ce: CancellationException) {
                _ingestionState.compareAndSet(IngestionState.Loading, IngestionState.Idle)
                throw ce
            }
        }
    }

    suspend fun recordManualTransactionResult(input: ManualTransactionInput): Result<Unit> {
        if (!_isRecordingManual.compareAndSet(false, true)) {
            return Result.failure(IllegalStateException("Save already in progress."))
        }
        return try {
            manualTransactionUseCase?.invoke(input) ?: runSuspendCatching {
                assetRepository.recordManualTransaction(
                    assetName = input.assetName,
                    assetClass = input.assetClass,
                    type = input.type,
                    tradeDate = input.tradeDate,
                    quantity = input.quantity,
                    unitPrice = input.unitPrice,
                    netAmount = input.netAmount,
                    fees = input.fees,
                    taxes = input.taxes,
                    notes = input.notes,
                    broker = input.broker,
                    tickerOrIsin = input.tickerOrIsin,
                    selectedAssetId = input.selectedAssetId,
                )
                Unit
            }
        } finally {
            _isRecordingManual.value = false
        }
    }

    fun clearIngestionState() {
        _ingestionState.value = IngestionState.Idle
    }

    fun toggleValuesVisibility() {
        if (settingsRepository != null) {
            viewModelScope.launch {
                settingsRepository.toggleShowValues()
            }
        } else {
            _localShowValues.update { !it }
        }
    }

    private fun mapToUiState(
        allAssets: List<AssetEntity>,
        query: String,
        selectedClass: AssetClass?,
        sortOption: AssetSortOption,
        showValues: Boolean,
    ): AssetsUiState {
        val availableClasses = allAssets.map { it.assetClass }.distinct().sortedBy { it.name }

        // Filter by search query
        val trimmedQuery = query.trim()
        val queryFiltered = if (trimmedQuery.isEmpty()) {
            allAssets
        } else {
            allAssets.filter {
                it.displayName.contains(trimmedQuery, ignoreCase = true) ||
                    it.assetClass.name.contains(trimmedQuery, ignoreCase = true)
            }
        }

        // Filter by selected asset class
        val classFiltered = if (selectedClass == null) {
            queryFiltered
        } else {
            queryFiltered.filter { it.assetClass == selectedClass }
        }

        // Map to UI models
        val uiModels = classFiltered.map { asset ->
            val currentValue = asset.currentPrice?.let { price ->
                asset.totalQuantity.multiply(price).setScale(2, RoundingMode.HALF_UP)
            }
            val unrealizedPnL = if (currentValue != null) {
                currentValue.subtract(asset.totalInvested)
            } else null

            AssetUiModel(
                id = asset.id,
                displayName = asset.displayName,
                assetClass = asset.assetClass,
                currency = asset.currency,
                totalQuantity = asset.totalQuantity,
                totalInvested = asset.totalInvested,
                averageCost = asset.averageCost,
                realizedPnL = asset.realizedPnL,
                currentPrice = asset.currentPrice,
                currentValue = currentValue,
                unrealizedPnL = unrealizedPnL,
                status = asset.status,
            )
        }

        // Sort items
        val comparator = when (sortOption) {
            AssetSortOption.NAME_ASC -> compareBy<AssetUiModel> { it.displayName.lowercase() }
            AssetSortOption.NAME_DESC -> compareByDescending<AssetUiModel> { it.displayName.lowercase() }
            AssetSortOption.INVESTED_DESC -> compareByDescending<AssetUiModel> { it.totalInvested }
            AssetSortOption.INVESTED_ASC -> compareBy<AssetUiModel> { it.totalInvested }
            AssetSortOption.REALIZED_PNL_DESC -> compareByDescending<AssetUiModel> { it.realizedPnL }
            AssetSortOption.QUANTITY_DESC -> compareByDescending<AssetUiModel> { it.totalQuantity }
        }
        val sortedModels = uiModels.sortedWith(comparator)

        // Group by asset class visually
        val grouped = sortedModels
            .groupBy { it.assetClass }
            .map { (assetClass, assetsInGroup) ->
                val groupInvested = assetsInGroup.fold(BigDecimal.ZERO) { acc, a -> acc.add(a.totalInvested) }
                val groupRealized = assetsInGroup.fold(BigDecimal.ZERO) { acc, a -> acc.add(a.realizedPnL) }
                AssetGroup(
                    assetClass = assetClass,
                    title = assetClass.toDisplayTitle(),
                    assets = assetsInGroup,
                    totalInvested = groupInvested,
                    totalRealizedPnL = groupRealized,
                )
            }
            .sortedBy { it.title }

        val totalInvested = allAssets.fold(BigDecimal.ZERO) { acc, a -> acc.add(a.totalInvested) }
        val totalRealized = allAssets.fold(BigDecimal.ZERO) { acc, a -> acc.add(a.realizedPnL) }
        val holdingsCount = allAssets.count { it.totalQuantity > BigDecimal.ZERO }

        return AssetsUiState(
            isLoading = false,
            searchQuery = query,
            selectedClass = selectedClass,
            sortOption = sortOption,
            showValues = showValues,
            availableClasses = availableClasses,
            groupedAssets = grouped,
            totalPortfolioInvested = totalInvested,
            totalPortfolioRealizedPnL = totalRealized,
            totalHoldingsCount = holdingsCount,
            isEmpty = allAssets.isEmpty(),
        )
    }

    private companion object {
        const val KEY_SEARCH_QUERY = "assets_search_query"
        const val KEY_SELECTED_CLASS = "assets_selected_class"
        const val KEY_SORT_OPTION = "assets_sort_option"
        const val KEY_PENDING_ASSET_CLASS = "assets_pending_asset_class"
    }
}
