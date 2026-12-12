package com.openfolio.feature.assets

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.openfolio.core.data.local.AssetDetailsCodec
import com.openfolio.core.data.local.AssetIdentifiersCodec
import com.openfolio.core.data.local.entity.AccountEntity
import com.openfolio.core.data.local.entity.AssetClass
import com.openfolio.core.data.local.entity.AssetEntity
import com.openfolio.core.data.local.entity.AssetStatus
import com.openfolio.core.data.local.entity.AssetValuationEntity
import com.openfolio.core.data.local.entity.FxRateEntity
import com.openfolio.core.data.local.entity.TransactionEntity
import com.openfolio.core.data.local.entity.TransactionStatus
import com.openfolio.core.data.repository.SettingsRepository
import com.openfolio.core.di.DefaultDispatcher
import com.openfolio.core.domain.calculator.buildFxRateMap
import com.openfolio.core.domain.calculator.buildHistoricalFxRateMap
import com.openfolio.core.domain.calculator.toEngineAsset
import com.openfolio.core.domain.calculator.toEngineTransaction
import com.openfolio.core.domain.calculator.toEngineValuationPoint
import com.openfolio.core.domain.market.MarketPriceSyncUseCase
import com.openfolio.core.domain.market.MarketSyncState
import com.openfolio.core.domain.market.MarketSyncSummary
import com.openfolio.core.domain.repository.AssetRepository
import com.openfolio.core.domain.usecase.DocumentIngestionUseCase
import com.openfolio.core.domain.usecase.ManualTransactionUseCase
import com.openfolio.core.ui.components.ManualTransactionInput
import com.openfolio.core.utils.runSuspendCatching
import com.openfolio.feature.home.IngestionState
import com.openfolio.finance.engine.PortfolioValuationEngine
import com.openfolio.finance.model.AssetParameters
import com.openfolio.finance.model.PortfolioSummary
import com.openfolio.finance.model.ValuationMethod
import dagger.hilt.android.lifecycle.HiltViewModel
import java.math.BigDecimal
import java.math.RoundingMode
import javax.inject.Inject
import com.openfolio.core.domain.model.SourceTrailUiState
import com.openfolio.core.domain.usecase.SourceTrailUseCase
import com.openfolio.core.ui.components.SourceTrailStateHolder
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
    CURRENT_VALUE_DESC("Value (High–Low)"),
    INVESTED_DESC("Invested (High–Low)"),
    INVESTED_ASC("Invested (Low–High)"),
    UNREALIZED_PNL_DESC("Unrealized Gain (High–Low)"),
    REALIZED_PNL_DESC("Realized P&L (High–Low)"),
    XIRR_DESC("XIRR (High–Low)"),
    QUANTITY_DESC("Quantity (High–Low)"),
}

enum class AssetGroupingMode(val label: String) {
    BY_CLASS("By Class"),
    BY_ACCOUNT("By Account"),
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
    val currentValueBase: BigDecimal? = currentValue,
    val unrealizedPnLPercent: BigDecimal? = null,
    val dayChangeAmount: BigDecimal? = null,
    val dayChangePercent: BigDecimal? = null,
    val xirrPercent: BigDecimal? = null,
    val valuationMethod: ValuationMethod = ValuationMethod.COST_BASIS_FALLBACK,
    val isLiability: Boolean = false,
    val totalIncome: BigDecimal = BigDecimal.ZERO,
    val accruedInterest: BigDecimal = BigDecimal.ZERO,
    val isPriceStale: Boolean = false,
    val priceAgeHours: Long? = null,
    val needsManualValuationReminder: Boolean = false,
    val daysSinceLastValuation: Long? = null,
    val hasMarketKey: Boolean = false,
    val displayIdentifier: String? = null,
    val badgeSymbol: String? = null,
    val primaryAccountId: String? = null,
)

data class AssetGroup(
    val assetClass: AssetClass,
    val title: String,
    val assets: List<AssetUiModel>,
    val totalInvested: BigDecimal,
    val totalRealizedPnL: BigDecimal,
    val totalCurrentValue: BigDecimal = totalInvested,
    val totalUnrealizedPnL: BigDecimal? = null,
    val baseCurrency: String = "INR",
    val groupKey: String = assetClass.name,
    val isAccountGroup: Boolean = false,
)

data class AssetsUiState(
    val isLoading: Boolean = false,
    val searchQuery: String = "",
    val selectedClass: AssetClass? = null,
    val selectedAccountId: String? = null,
    val groupingMode: AssetGroupingMode = AssetGroupingMode.BY_CLASS,
    val sortOption: AssetSortOption = AssetSortOption.NAME_ASC,
    val showValues: Boolean = true,
    val availableClasses: List<AssetClass> = emptyList(),
    val availableAccounts: List<AccountEntity> = emptyList(),
    val groupedAssets: List<AssetGroup> = emptyList(),
    val totalPortfolioInvested: BigDecimal = BigDecimal.ZERO,
    val totalPortfolioRealizedPnL: BigDecimal = BigDecimal.ZERO,
    val totalHoldingsCount: Int = 0,
    val isEmpty: Boolean = true,
    val baseCurrency: String = "INR",
    val totalPortfolioCurrentValue: BigDecimal = BigDecimal.ZERO,
    val totalPortfolioUnrealizedPnL: BigDecimal? = null,
    val totalPortfolioLiabilities: BigDecimal = BigDecimal.ZERO,
    val marketSyncState: MarketSyncState = MarketSyncState(),
)

fun AssetClass.toDisplayTitle(): String = when (this) {
    AssetClass.STOCK -> "Stocks"
    AssetClass.MUTUAL_FUND -> "Mutual Funds"
    AssetClass.BOND -> "Bonds"
    AssetClass.SGB -> "Sovereign Gold Bonds"
    AssetClass.FD -> "Fixed Deposits"
    AssetClass.RD -> "Recurring Deposits"
    AssetClass.PPF -> "Public Provident Fund"
    AssetClass.EPF -> "Employee Provident Fund"
    AssetClass.NPS -> "National Pension System"
    AssetClass.REIT_INVIT -> "REITs & InvITs"
    AssetClass.INSURANCE -> "Insurance / ULIP"
    AssetClass.ESOP_RSU -> "ESOPs & RSUs"
    AssetClass.HOUSE -> "Real Estate (House)"
    AssetClass.LAND -> "Real Estate (Land)"
    AssetClass.VEHICLE -> "Vehicles"
    AssetClass.CRYPTO -> "Crypto"
    AssetClass.GOLD -> "Gold"
    AssetClass.COMMODITY -> "Commodities"
    AssetClass.CASH -> "Cash & Bank"
    AssetClass.LOAN -> "Loans"
    AssetClass.CREDIT_CARD -> "Credit Cards"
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
    private val marketPriceSyncUseCase: MarketPriceSyncUseCase? = null,
    private val sourceTrailUseCase: SourceTrailUseCase? = null,
) : ViewModel() {

    private val _searchQuery = savedStateHandle.getStateFlow(KEY_SEARCH_QUERY, "")
    val searchQuery: StateFlow<String> = _searchQuery
    private val _selectedClass = MutableStateFlow(
        savedStateHandle.get<String?>(KEY_SELECTED_CLASS)?.let {
            runCatching { AssetClass.valueOf(it) }.getOrNull()
        },
    )
    private val _selectedAccountId = MutableStateFlow(
        savedStateHandle.get<String?>(KEY_SELECTED_ACCOUNT),
    )
    private val _groupingMode = MutableStateFlow(
        savedStateHandle.get<String?>(KEY_GROUPING_MODE)?.let {
            runCatching { AssetGroupingMode.valueOf(it) }.getOrNull()
        } ?: AssetGroupingMode.BY_CLASS,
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
    private val sourceTrailHolder = SourceTrailStateHolder(viewModelScope, sourceTrailUseCase)
    val sourceTrailState: StateFlow<SourceTrailUiState?> = sourceTrailHolder.state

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

    private data class EngineBundle(
        val assets: List<AssetEntity>,
        val transactions: List<TransactionEntity>,
        val valuations: List<AssetValuationEntity>,
        val fxRates: List<FxRateEntity>,
        val accounts: List<AccountEntity>,
        val baseCurrency: String,
    )

    private data class FilterBundle(
        val query: String,
        val selectedClass: AssetClass?,
        val selectedAccountId: String?,
        val groupingMode: AssetGroupingMode,
        val sortOption: AssetSortOption,
        val showValues: Boolean,
    )

    private data class EvaluatedBundle(
        val engine: EngineBundle,
        val availableClasses: List<AssetClass>,
        val accountsById: Map<String, AccountEntity>,
        val primaryAccountByAssetId: Map<String, String?>,
        val portfolio: PortfolioSummary,
        val totalInvested: BigDecimal,
        val totalRealized: BigDecimal,
        val holdingsCount: Int,
    )

    private val evaluatedBundleFlow = combine(
        combine(
            assetRepository.getAllAssets(),
            assetRepository.getAllTransactions(),
            assetRepository.getAllValuations(),
            assetRepository.getAllFxRates(),
            settingsRepository?.baseCurrencyFlow ?: kotlinx.coroutines.flow.flowOf("INR"),
        ) { assets, transactions, valuations, fxRates, baseCurrency ->
            EngineBundle(assets, transactions, valuations, fxRates, emptyList(), baseCurrency)
        },
        assetRepository.getAllAccounts(),
    ) { bundle, accounts ->
        val engine = bundle.copy(accounts = accounts)
        val allAssets = engine.assets
        val availableClasses = allAssets.map { it.assetClass }.distinct().sortedBy { it.name }
        val confirmedTxns = engine.transactions.filter { it.status != TransactionStatus.DRAFT }
        val accountsById = engine.accounts.associateBy { it.id }

        val primaryAccountByAssetId = confirmedTxns
            .sortedWith(compareByDescending<TransactionEntity> { it.tradeDate }.thenByDescending { it.createdAt })
            .groupBy { it.assetId }
            .mapValues { (_, txns) -> txns.firstOrNull()?.accountId }

        val portfolio = PortfolioValuationEngine.evaluatePortfolio(
            assets = allAssets.map { it.toEngineAsset() },
            transactionsByAsset = confirmedTxns.map { it.toEngineTransaction() }.groupBy { it.assetId },
            valuationsByAsset = engine.valuations.map { it.toEngineValuationPoint() }.groupBy { it.assetId },
            fxRatesToBase = engine.fxRates.buildFxRateMap(engine.baseCurrency),
            baseCurrency = engine.baseCurrency,
            historicalFxRates = engine.fxRates.buildHistoricalFxRateMap(engine.baseCurrency),
        )

        val totalInvested = allAssets.fold(BigDecimal.ZERO) { acc, a ->
            acc.add(portfolio.assetSummaries[a.id]?.totalInvested ?: a.totalInvested)
        }
        val totalRealized = allAssets.fold(BigDecimal.ZERO) { acc, a ->
            acc.add(portfolio.assetSummaries[a.id]?.realizedPnL ?: a.realizedPnL)
        }
        val holdingsCount = allAssets.count { it.totalQuantity > BigDecimal.ZERO || it.status == AssetStatus.ACTIVE }

        EvaluatedBundle(
            engine = engine,
            availableClasses = availableClasses,
            accountsById = accountsById,
            primaryAccountByAssetId = primaryAccountByAssetId,
            portfolio = portfolio,
            totalInvested = totalInvested,
            totalRealized = totalRealized,
            holdingsCount = holdingsCount,
        )
    }.flowOn(defaultDispatcher)

    private val filterBundleFlow = combine(
        combine(
            _searchQuery,
            _selectedClass,
            _sortOption,
            settingsRepository?.showValuesFlow ?: _localShowValues,
        ) { query, selectedClass, sortOption, showValues ->
            FilterBundle(query, selectedClass, null, AssetGroupingMode.BY_CLASS, sortOption, showValues)
        },
        _groupingMode,
        _selectedAccountId,
    ) { base, groupingMode, selectedAccountId ->
        base.copy(groupingMode = groupingMode, selectedAccountId = selectedAccountId)
    }

    private val marketSyncStateFlow = marketPriceSyncUseCase?.syncState ?: kotlinx.coroutines.flow.flowOf(MarketSyncState())

    val uiState: StateFlow<AssetsUiState> = combine(
        evaluatedBundleFlow,
        filterBundleFlow,
        marketSyncStateFlow,
    ) { evaluated, filter, syncState ->
        mapToUiState(evaluated, filter, syncState)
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

    fun onSelectGroupingMode(mode: AssetGroupingMode) {
        _groupingMode.value = mode
        savedStateHandle[KEY_GROUPING_MODE] = mode.name
        if (mode == AssetGroupingMode.BY_CLASS) {
            _selectedAccountId.value = null
            savedStateHandle[KEY_SELECTED_ACCOUNT] = null
        } else {
            _selectedClass.value = null
            savedStateHandle[KEY_SELECTED_CLASS] = null
        }
    }

    fun onSelectAccountId(accountId: String?) {
        _selectedAccountId.value = accountId
        savedStateHandle[KEY_SELECTED_ACCOUNT] = accountId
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
                if (input.currency == "INR" && input.fxRate == null && input.detailsJson == null) {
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
                } else {
                    assetRepository.recordManualTransactionWithDetails(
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
                        currency = input.currency,
                        fxRate = input.fxRate,
                        detailsJson = input.detailsJson,
                    )
                }
                Unit
            }
        } finally {
            _isRecordingManual.value = false
        }
    }

    fun clearIngestionState() {
        _ingestionState.value = IngestionState.Idle
    }

    fun openAssetSourceTrail(assetId: String) {
        val state = uiState.value
        sourceTrailHolder.openForAsset(
            assetId = assetId,
            netWorth = state.totalPortfolioCurrentValue,
            currency = state.baseCurrency,
        )
    }

    fun dismissSourceTrail() {
        sourceTrailHolder.dismiss()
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

    fun refreshMarketPrices(
        forceRefresh: Boolean = true,
        onComplete: ((MarketSyncSummary) -> Unit)? = null,
    ) {
        val syncUseCase = marketPriceSyncUseCase ?: return
        viewModelScope.launch {
            val summary = syncUseCase.syncPortfolioPrices(forceRefresh = forceRefresh)
            onComplete?.invoke(summary)
        }
    }

    private fun mapToUiState(
        evaluated: EvaluatedBundle,
        filter: FilterBundle,
        syncState: MarketSyncState = MarketSyncState(),
    ): AssetsUiState {
        val engine = evaluated.engine
        val allAssets = engine.assets
        val query = filter.query
        val selectedClass = filter.selectedClass
        val selectedAccountId = filter.selectedAccountId
        val groupingMode = filter.groupingMode
        val sortOption = filter.sortOption
        val showValues = filter.showValues
        val availableClasses = evaluated.availableClasses
        val accountsById = evaluated.accountsById
        val primaryAccountByAssetId = evaluated.primaryAccountByAssetId
        val portfolio = evaluated.portfolio

        // Filter by search query
        val trimmedQuery = query.trim()
        val queryFiltered = if (trimmedQuery.isEmpty()) {
            allAssets
        } else {
            allAssets.filter { asset ->
                val accountName = primaryAccountByAssetId[asset.id]?.let { acctId -> accountsById[acctId]?.name }
                asset.displayName.contains(trimmedQuery, ignoreCase = true) ||
                    asset.assetClass.name.contains(trimmedQuery, ignoreCase = true) ||
                    asset.assetClass.toDisplayTitle().contains(trimmedQuery, ignoreCase = true) ||
                    asset.identifiersJson.contains(trimmedQuery, ignoreCase = true) ||
                    asset.notes?.contains(trimmedQuery, ignoreCase = true) == true ||
                    accountName?.contains(trimmedQuery, ignoreCase = true) == true
            }
        }

        // Filter by selected class or account
        val filteredAssets = queryFiltered.filter { asset ->
            val matchesClass = selectedClass == null || asset.assetClass == selectedClass
            val matchesAccount = selectedAccountId == null ||
                (primaryAccountByAssetId[asset.id] ?: UNASSIGNED_ACCOUNT_ID) == selectedAccountId
            matchesClass && matchesAccount
        }

        // Map to UI models
        val uiModels = filteredAssets.map { asset ->
            val summary = portfolio.assetSummaries[asset.id]
            val currentValue = summary?.let { s ->
                if (s.hasMarketOrAppraisedValue || s.valuationMethod != ValuationMethod.COST_BASIS_FALLBACK) {
                    s.currentValue
                } else {
                    null
                }
            } ?: asset.currentPrice?.let { price ->
                asset.totalQuantity.multiply(price).setScale(2, RoundingMode.HALF_UP)
            }

            val decodedIds = AssetIdentifiersCodec.decode(
                identifiersJson = asset.identifiersJson,
                fallbackDisplayName = asset.displayName,
                fallbackAssetId = asset.id,
            )

            val displayIdentifier = decodedIds.yahooSymbol
                ?: decodedIds.ticker
                ?: decodedIds.amfiSchemeCode?.let { "AMFI $it" }
                ?: decodedIds.coingeckoId?.uppercase()
                ?: decodedIds.isin
            val badgeSymbol = resolveBadgeSymbol(
                ticker = decodedIds.ticker,
                yahooSymbol = decodedIds.yahooSymbol,
                displayName = asset.displayName,
            )

            AssetUiModel(
                id = asset.id,
                displayName = asset.displayName,
                assetClass = asset.assetClass,
                currency = asset.currency,
                totalQuantity = summary?.totalQuantity ?: asset.totalQuantity,
                totalInvested = summary?.totalInvested ?: asset.totalInvested,
                averageCost = summary?.averageCost ?: asset.averageCost,
                realizedPnL = summary?.realizedPnL ?: asset.realizedPnL,
                currentPrice = summary?.currentUnitPrice ?: asset.currentPrice,
                currentValue = currentValue,
                unrealizedPnL = summary?.unrealizedPnL,
                status = asset.status,
                currentValueBase = currentValue?.let { summary?.currentValueBase ?: it },
                unrealizedPnLPercent = summary?.unrealizedPnLPercent,
                dayChangeAmount = summary?.dayChangeAmount,
                dayChangePercent = summary?.dayChangePercent,
                xirrPercent = summary?.xirrPercent,
                valuationMethod = summary?.valuationMethod ?: ValuationMethod.COST_BASIS_FALLBACK,
                isLiability = summary?.isLiability ?: (asset.assetClass == AssetClass.LOAN || asset.assetClass == AssetClass.CREDIT_CARD),
                totalIncome = summary?.totalIncome ?: BigDecimal.ZERO,
                accruedInterest = summary?.accruedInterest ?: BigDecimal.ZERO,
                isPriceStale = summary?.isPriceStale ?: false,
                priceAgeHours = summary?.priceAgeHours,
                needsManualValuationReminder = summary?.needsManualValuationReminder ?: false,
                daysSinceLastValuation = summary?.daysSinceLastValuation,
                hasMarketKey = decodedIds.hasAnyMarketKey ||
                    asset.assetClass == AssetClass.GOLD ||
                    asset.assetClass == AssetClass.SGB ||
                    (asset.assetClass == AssetClass.BOND &&
                        (AssetDetailsCodec.decode(asset.assetClass, asset.detailsJson) as? AssetParameters.FixedIncome)?.isListed != true),
                displayIdentifier = displayIdentifier,
                badgeSymbol = badgeSymbol,
                primaryAccountId = primaryAccountByAssetId[asset.id],
            )
        }

        // Sort items
        val comparator = when (sortOption) {
            AssetSortOption.NAME_ASC -> compareBy<AssetUiModel> { it.displayName.lowercase() }
            AssetSortOption.NAME_DESC -> compareByDescending<AssetUiModel> { it.displayName.lowercase() }
            AssetSortOption.CURRENT_VALUE_DESC -> compareByDescending<AssetUiModel> {
                it.currentValueBase ?: it.totalInvested
            }
            AssetSortOption.INVESTED_DESC -> compareByDescending<AssetUiModel> { it.totalInvested }
            AssetSortOption.INVESTED_ASC -> compareBy<AssetUiModel> { it.totalInvested }
            AssetSortOption.UNREALIZED_PNL_DESC -> compareByDescending<AssetUiModel> {
                it.unrealizedPnL ?: BigDecimal("-999999999999")
            }
            AssetSortOption.REALIZED_PNL_DESC -> compareByDescending<AssetUiModel> { it.realizedPnL }
            AssetSortOption.XIRR_DESC -> compareByDescending<AssetUiModel> {
                it.xirrPercent ?: BigDecimal("-999999")
            }
            AssetSortOption.QUANTITY_DESC -> compareByDescending<AssetUiModel> { it.totalQuantity }
        }
        val sortedModels = uiModels.sortedWith(comparator)

        // Group by asset class visually
        val grouped = if (groupingMode == AssetGroupingMode.BY_ACCOUNT) {
            sortedModels
                .groupBy { it.primaryAccountId ?: UNASSIGNED_ACCOUNT_ID }
                .map { (accountId, assetsInGroup) ->
                    val account = accountsById[accountId]
                    val title = when {
                        account == null -> "Default / Manual Account"
                        !account.institution.isNullOrBlank() &&
                            !account.name.contains(account.institution, ignoreCase = true) ->
                            "${account.name} (${account.institution})"
                        else -> account.name
                    }
                    val groupInvested = assetsInGroup.fold(BigDecimal.ZERO) { acc, a -> acc.add(a.totalInvested) }
                    val groupRealized = assetsInGroup.fold(BigDecimal.ZERO) { acc, a -> acc.add(a.realizedPnL) }
                    val groupValue = assetsInGroup.fold(BigDecimal.ZERO) { acc, a ->
                        acc.add(a.currentValueBase ?: a.totalInvested)
                    }
                    val unrealizedItems = assetsInGroup.mapNotNull { it.unrealizedPnL }
                    val groupUnrealized = if (unrealizedItems.isNotEmpty()) {
                        unrealizedItems.fold(BigDecimal.ZERO) { acc, v -> acc.add(v) }
                    } else {
                        null
                    }
                    AssetGroup(
                        assetClass = assetsInGroup.firstOrNull()?.assetClass ?: AssetClass.STOCK,
                        title = title,
                        assets = assetsInGroup,
                        totalInvested = groupInvested,
                        totalRealizedPnL = groupRealized,
                        totalCurrentValue = groupValue,
                        totalUnrealizedPnL = groupUnrealized,
                        baseCurrency = engine.baseCurrency,
                        groupKey = "acct_$accountId",
                        isAccountGroup = true,
                    )
                }
                .sortedBy { it.title }
        } else {
            sortedModels
                .groupBy { it.assetClass }
                .map { (assetClass, assetsInGroup) ->
                    val groupInvested = assetsInGroup.fold(BigDecimal.ZERO) { acc, a -> acc.add(a.totalInvested) }
                    val groupRealized = assetsInGroup.fold(BigDecimal.ZERO) { acc, a -> acc.add(a.realizedPnL) }
                    val groupValue = assetsInGroup.fold(BigDecimal.ZERO) { acc, a ->
                        acc.add(a.currentValueBase ?: a.totalInvested)
                    }
                    val unrealizedItems = assetsInGroup.mapNotNull { it.unrealizedPnL }
                    val groupUnrealized = if (unrealizedItems.isNotEmpty()) {
                        unrealizedItems.fold(BigDecimal.ZERO) { acc, v -> acc.add(v) }
                    } else {
                        null
                    }
                    AssetGroup(
                        assetClass = assetClass,
                        title = assetClass.toDisplayTitle(),
                        assets = assetsInGroup,
                        totalInvested = groupInvested,
                        totalRealizedPnL = groupRealized,
                        totalCurrentValue = groupValue,
                        totalUnrealizedPnL = groupUnrealized,
                        baseCurrency = engine.baseCurrency,
                        groupKey = assetClass.name,
                        isAccountGroup = false,
                    )
                }
                .sortedBy { it.title }
        }

        val totalInvested = evaluated.totalInvested
        val totalRealized = evaluated.totalRealized
        val holdingsCount = evaluated.holdingsCount

        return AssetsUiState(
            isLoading = false,
            searchQuery = query,
            selectedClass = selectedClass,
            selectedAccountId = selectedAccountId,
            groupingMode = groupingMode,
            sortOption = sortOption,
            showValues = showValues,
            availableClasses = availableClasses,
            availableAccounts = engine.accounts,
            groupedAssets = grouped,
            totalPortfolioInvested = totalInvested,
            totalPortfolioRealizedPnL = totalRealized,
            totalHoldingsCount = holdingsCount,
            isEmpty = allAssets.isEmpty(),
            baseCurrency = portfolio.baseCurrency,
            totalPortfolioCurrentValue = portfolio.totalAssets,
            totalPortfolioUnrealizedPnL = portfolio.totalUnrealizedPnL,
            totalPortfolioLiabilities = portfolio.totalLiabilities,
            marketSyncState = syncState,
        )
    }

    private fun resolveBadgeSymbol(
        ticker: String?,
        yahooSymbol: String?,
        displayName: String,
    ): String {
        val symbolCandidate = (ticker ?: yahooSymbol)
            ?.substringBefore('.')
            ?.substringBefore('-')
            ?.trim()
            ?.filter { it.isLetterOrDigit() }
        if (!symbolCandidate.isNullOrBlank()) {
            return symbolCandidate.take(4).uppercase()
        }

        val words = displayName
            .trim()
            .split(Regex("[\\s\\-_/()]+"))
            .map { token -> token.filter { it.isLetterOrDigit() } }
            .filter { it.isNotBlank() }

        if (words.isEmpty()) return "AST"

        val firstWord = words.first()
        if (firstWord.length in 2..4 && firstWord.all { it.isUpperCase() || it.isDigit() }) {
            return firstWord
        }
        return if (words.size >= 2) {
            words.take(3).joinToString("") { it.first().uppercase() }
        } else {
            firstWord.take(3).uppercase()
        }
    }

    private companion object {
        const val KEY_SEARCH_QUERY = "assets_search_query"
        const val KEY_SELECTED_CLASS = "assets_selected_class"
        const val KEY_SELECTED_ACCOUNT = "assets_selected_account"
        const val KEY_GROUPING_MODE = "assets_grouping_mode"
        const val KEY_SORT_OPTION = "assets_sort_option"
        const val KEY_PENDING_ASSET_CLASS = "assets_pending_asset_class"
        const val UNASSIGNED_ACCOUNT_ID = "__unassigned__"
    }
}
