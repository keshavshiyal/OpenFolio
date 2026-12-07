package com.openfolio.feature.home

import android.content.Context
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.openfolio.core.data.local.entity.AssetClass
import com.openfolio.core.data.local.entity.AssetEntity
import com.openfolio.core.data.local.entity.AssetValuationEntity
import com.openfolio.core.data.local.entity.DocumentEntity
import com.openfolio.core.data.local.entity.FxRateEntity
import com.openfolio.core.data.local.entity.TransactionEntity
import com.openfolio.core.data.local.entity.TransactionType
import com.openfolio.core.data.repository.SettingsRepository
import com.openfolio.core.di.DefaultDispatcher
import com.openfolio.core.domain.calculator.buildFxRateMap
import com.openfolio.core.domain.calculator.toEngineAsset
import com.openfolio.core.domain.calculator.toEngineTransaction
import com.openfolio.core.domain.calculator.toEngineValuationPoint
import com.openfolio.core.domain.market.MarketPriceSyncUseCase
import com.openfolio.core.domain.market.MarketSyncState
import com.openfolio.core.domain.market.MarketSyncSummary
import com.openfolio.core.domain.model.DashboardData
import com.openfolio.core.domain.repository.AssetRepository
import com.openfolio.core.domain.repository.DocumentRepository
import com.openfolio.core.domain.repository.DuplicateDocumentException
import com.openfolio.core.domain.usecase.DocumentIngestionUseCase
import com.openfolio.core.domain.usecase.GetDashboardDataUseCase
import com.openfolio.core.domain.usecase.ManualTransactionUseCase
import com.openfolio.core.ui.components.ManualTransactionInput
import com.openfolio.core.utils.runSuspendCatching
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.math.BigDecimal
import java.time.LocalDate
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
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
class HomeViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val documentRepository: DocumentRepository,
    private val getDashboardDataUseCase: GetDashboardDataUseCase,
    private val settingsRepository: SettingsRepository? = null,
    private val assetRepository: AssetRepository? = null,
    private val documentIngestionUseCase: DocumentIngestionUseCase? = null,
    private val manualTransactionUseCase: ManualTransactionUseCase? = null,
    private val savedStateHandle: SavedStateHandle = SavedStateHandle(),
    @DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val marketPriceSyncUseCase: MarketPriceSyncUseCase? = null,
    private val sourceTrailUseCase: SourceTrailUseCase? = null,
) : ViewModel() {
    private val _localShowValues = MutableStateFlow(true)
    private val _selectedPeriod: StateFlow<String> = savedStateHandle.getStateFlow(
        KEY_SELECTED_PERIOD,
        "1M",
    )

    private val _pendingAssetClass = MutableStateFlow(
        savedStateHandle.get<String?>(KEY_PENDING_ASSET_CLASS)?.let {
            runCatching { AssetClass.valueOf(it) }.getOrNull()
        } ?: AssetClass.STOCK,
    )
    val pendingAssetClass: StateFlow<AssetClass> = _pendingAssetClass.asStateFlow()

    private val _isRecordingManual = MutableStateFlow(false)
    private val sourceTrailHolder = SourceTrailStateHolder(viewModelScope, sourceTrailUseCase)
    val sourceTrailState: StateFlow<SourceTrailUiState?> = sourceTrailHolder.state
    private val _ingestionState = MutableStateFlow<IngestionState>(IngestionState.Idle)
    val ingestionState: StateFlow<IngestionState> = _ingestionState.asStateFlow()

    val marketSyncState: StateFlow<MarketSyncState> = marketPriceSyncUseCase?.syncState
        ?: MutableStateFlow(MarketSyncState()).asStateFlow()

    init {
        if (marketPriceSyncUseCase != null && settingsRepository != null) {
            viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                if (settingsRepository.getAutoPriceSyncEnabled()) {
                    runCatching {
                        marketPriceSyncUseCase.syncPortfolioPrices(forceRefresh = false)
                    }
                }
            }
        }
    }

    val documents: StateFlow<List<DocumentEntity>> = documentRepository.getAllDocuments()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList(),
        )

    private data class TrajectoryInputs(
        val assets: List<AssetEntity> = emptyList(),
        val transactions: List<TransactionEntity> = emptyList(),
        val valuations: List<AssetValuationEntity> = emptyList(),
        val fxRates: List<FxRateEntity> = emptyList(),
    )

    val existingAssets: StateFlow<List<AssetEntity>> =
        (assetRepository?.getAllAssets() ?: flowOf(emptyList()))
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = emptyList(),
            )

    private val trajectoryInputs = combine(
        assetRepository?.getAllAssets() ?: flowOf(emptyList()),
        assetRepository?.getAllTransactions() ?: flowOf(emptyList()),
        assetRepository?.getAllValuations() ?: flowOf(emptyList()),
        assetRepository?.getAllFxRates() ?: flowOf(emptyList()),
    ) { assets, txns, valuations, fxRates ->
        TrajectoryInputs(assets, txns, valuations, fxRates)
    }

    val uiState: StateFlow<HomeUiState> = combine(
        getDashboardDataUseCase(),
        settingsRepository?.showValuesFlow ?: _localShowValues,
        _selectedPeriod,
        trajectoryInputs,
    ) { data, showValues, period, inputs ->
        mapToUiState(data, showValues, period, inputs)
    }.flowOn(defaultDispatcher)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = HomeUiState.Loading,
        )

    fun toggleValuesVisibility() {
        if (settingsRepository != null) {
            viewModelScope.launch {
                settingsRepository.toggleShowValues()
            }
        } else {
            _localShowValues.update { !it }
        }
    }

    fun selectPeriod(period: String) {
        require(period in PERIODS) { "Unsupported chart period: $period" }
        savedStateHandle[KEY_SELECTED_PERIOD] = period
    }

    fun setPendingAssetClass(assetClass: AssetClass) {
        _pendingAssetClass.value = assetClass
        savedStateHandle[KEY_PENDING_ASSET_CLASS] = assetClass.name
    }

    private fun mapToUiState(
        data: DashboardData,
        showValues: Boolean,
        period: String,
        trajectoryInputs: TrajectoryInputs,
    ): HomeUiState {
        return if ((data.totalAssets == BigDecimal.ZERO || data.totalAssets.compareTo(BigDecimal.ZERO) == 0) &&
            (data.totalLiabilities == BigDecimal.ZERO || data.totalLiabilities.compareTo(BigDecimal.ZERO) == 0) &&
            data.recentTransactions.isEmpty()
        ) {
            HomeUiState.Empty
        } else {
            val allocations = data.allocations.mapIndexed { index, alloc ->
                val color = AllocationColor.entries.getOrElse(index) { AllocationColor.Slot5 }
                AssetAllocation(
                    label = alloc.label,
                    percentage = alloc.percentage,
                    color = color,
                )
            }
            val trajectoryResult = if (data.portfolioSummary != null && trajectoryInputs.assets.isNotEmpty()) {
                TrajectoryCalculator.calculateFromEngine(
                    period = period,
                    assets = trajectoryInputs.assets.map { it.toEngineAsset() },
                    transactionsByAsset = trajectoryInputs.transactions.map { it.toEngineTransaction() }.groupBy { it.assetId },
                    valuationsByAsset = trajectoryInputs.valuations.map { it.toEngineValuationPoint() }.groupBy { it.assetId },
                    fxRatesToBase = trajectoryInputs.fxRates.buildFxRateMap(data.baseCurrency),
                    baseCurrency = data.baseCurrency,
                )
            } else {
                TrajectoryCalculator.calculate(
                    period = period,
                    dailyDeltas = data.dailyDeltas,
                    currentNetWorth = data.netWorth,
                )
            }
            HomeUiState.Success(
                data = data,
                showValues = showValues,
                selectedPeriod = period,
                allocations = allocations,
                trajectoryPoints = trajectoryResult.points,
                changePercent = trajectoryResult.changePercent,
                isChangePositive = trajectoryResult.isPositive,
                asOf = trajectoryResult.asOf,
                trajectoryMinAmount = trajectoryResult.minAmount,
                trajectoryMaxAmount = trajectoryResult.maxAmount,
                trajectoryStartLabel = trajectoryResult.startLabel,
                trajectoryEndLabel = trajectoryResult.endLabel,
                baseCurrency = data.baseCurrency,
                totalInvested = data.totalInvested,
                unrealizedPnL = data.totalUnrealizedPnL,
                unrealizedPnLPercent = data.totalUnrealizedPnLPercent,
                realizedAndIncome = data.totalRealizedPnL.add(data.totalIncome),
                totalCharges = data.totalCharges,
                dayChangeAmount = data.dayChangeAmount,
                dayChangePercent = data.dayChangePercent,
                portfolioXirrPercent = data.portfolioXirrPercent,
            )
        }
    }

    private fun tryStartIngestion(): Boolean {
        while (true) {
            val current = _ingestionState.value
            if (current == IngestionState.Loading) return false
            if (_ingestionState.compareAndSet(current, IngestionState.Loading)) return true
        }
    }

    fun ingestFile(uri: Uri, assetClass: AssetClass = pendingAssetClass.value) {
        if (!tryStartIngestion()) return
        viewModelScope.launch {
            try {
                val result = documentIngestionUseCase?.invoke(uri, assetClass)
                    ?: runSuspendCatching { documentRepository.ingestFile(uri, context, assetClass) }
                _ingestionState.value = result.fold(
                    onSuccess = { document -> IngestionState.Success(document.fileName) },
                    onFailure = { throwable ->
                        IngestionState.Error(DocumentIngestionUseCase.mapFailureMessage(throwable))
                    },
                )
            } catch (exception: CancellationException) {
                _ingestionState.compareAndSet(IngestionState.Loading, IngestionState.Idle)
                throw exception
            }
        }
    }

    suspend fun recordManualTransactionResult(input: ManualTransactionInput): Result<Unit> {
        if (!_isRecordingManual.compareAndSet(false, true)) {
            return Result.failure(IllegalStateException("Save already in progress."))
        }
        return try {
            manualTransactionUseCase?.invoke(input) ?: run {
                val repo = assetRepository
                    ?: return Result.failure(IllegalStateException("Asset repository is unavailable."))
                runSuspendCatching {
                    if (input.currency == "INR" && input.fxRate == null && input.detailsJson == null) {
                        repo.recordManualTransaction(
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
                        repo.recordManualTransactionWithDetails(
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
            }
        } finally {
            _isRecordingManual.value = false
        }
    }

    fun recordManualTransaction(
        assetName: String,
        assetClass: AssetClass,
        type: TransactionType,
        tradeDate: LocalDate,
        quantity: BigDecimal,
        unitPrice: BigDecimal,
        netAmount: BigDecimal,
        fees: BigDecimal = BigDecimal.ZERO,
        taxes: BigDecimal = BigDecimal.ZERO,
        notes: String? = null,
        broker: String? = null,
        tickerOrIsin: String? = null,
        selectedAssetId: String? = null,
    ) {
        if (!tryStartIngestion()) return
        viewModelScope.launch {
            try {
                val result = recordManualTransactionResult(
                    ManualTransactionInput(
                        assetName = assetName,
                        assetClass = assetClass,
                        type = type,
                        tradeDate = tradeDate,
                        quantity = quantity,
                        unitPrice = unitPrice,
                        netAmount = netAmount,
                        fees = fees,
                        taxes = taxes,
                        notes = notes,
                        broker = broker,
                        tickerOrIsin = tickerOrIsin,
                        selectedAssetId = selectedAssetId,
                    ),
                )
                _ingestionState.value = result.fold(
                    onSuccess = { IngestionState.Success("Manual: $assetName") },
                    onFailure = { IngestionState.Error(it.message ?: "Failed to save manual transaction") },
                )
            } catch (ce: CancellationException) {
                _ingestionState.compareAndSet(IngestionState.Loading, IngestionState.Idle)
                throw ce
            }
        }
    }

    fun clearIngestionState() {
        _ingestionState.value = IngestionState.Idle
    }

    fun openNetWorthSourceTrail() {
        val success = uiState.value as? HomeUiState.Success ?: return
        sourceTrailHolder.openForNetWorth(
            netWorth = success.data.netWorth,
            currency = success.baseCurrency,
        )
    }

    fun openTransactionSourceTrail(transaction: TransactionEntity) {
        val success = uiState.value as? HomeUiState.Success
        sourceTrailHolder.openForTransaction(
            transaction = transaction,
            netWorth = success?.data?.netWorth,
            currency = success?.baseCurrency ?: transaction.currency,
        )
    }

    fun dismissSourceTrail() {
        sourceTrailHolder.dismiss()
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

    private companion object {
        const val KEY_SELECTED_PERIOD = "home_selected_period"
        const val KEY_PENDING_ASSET_CLASS = "home_pending_asset_class"
        val PERIODS = setOf("1M", "6M", "1Y", "ALL")
    }
}

sealed interface IngestionState {
    data object Idle : IngestionState
    data object Loading : IngestionState
    data class Success(val fileName: String) : IngestionState
    data class Error(val message: String) : IngestionState
}
