package com.openfolio.feature.assets

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.openfolio.core.data.local.AssetDetailsCodec
import com.openfolio.core.data.local.entity.AssetClass
import com.openfolio.core.data.local.entity.AssetEntity
import com.openfolio.core.data.local.entity.AssetValuationEntity
import com.openfolio.core.data.local.entity.FxRateEntity
import com.openfolio.core.data.local.entity.TransactionEntity
import com.openfolio.core.data.local.entity.TransactionStatus
import com.openfolio.core.data.local.entity.TransactionType
import com.openfolio.core.data.repository.SettingsRepository
import com.openfolio.core.domain.calculator.buildFxRateMap
import com.openfolio.core.domain.calculator.toEngineAsset
import com.openfolio.core.domain.calculator.toEngineTransaction
import com.openfolio.core.domain.calculator.toEngineValuationPoint
import com.openfolio.core.domain.repository.AssetRepository
import com.openfolio.finance.engine.PortfolioValuationEngine
import com.openfolio.finance.model.AssetParameters
import com.openfolio.finance.model.AssetValuationSummary
import com.openfolio.finance.model.ValuationMethod
import dagger.hilt.android.lifecycle.HiltViewModel
import java.math.BigDecimal
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AssetDetailUiState(
    val isLoading: Boolean = true,
    val asset: AssetEntity? = null,
    val transactions: List<TransactionEntity> = emptyList(),
    val showValues: Boolean = true,
    val currentValue: BigDecimal? = null,
    val unrealizedPnL: BigDecimal? = null,
    val editingTransaction: TransactionEntity? = null,
    val deletingTransaction: TransactionEntity? = null,
    val isSaving: Boolean = false,
    val isDeleted: Boolean = false,
    val errorMessage: String? = null,
    val valuations: List<AssetValuationEntity> = emptyList(),
    val valuationSummary: AssetValuationSummary? = null,
    val parameters: AssetParameters = AssetParameters.None,
    val baseCurrency: String = "INR",
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class AssetDetailViewModel @Inject constructor(
    private val assetRepository: AssetRepository,
    private val settingsRepository: SettingsRepository? = null,
    private val savedStateHandle: SavedStateHandle = SavedStateHandle(),
) : ViewModel() {

    private val _assetId = MutableStateFlow(
        savedStateHandle.get<String>(KEY_ASSET_ID).orEmpty(),
    )
    private val _localShowValues = MutableStateFlow(true)
    private val _editingTransaction = MutableStateFlow<TransactionEntity?>(null)
    private val _deletingTransaction = MutableStateFlow<TransactionEntity?>(null)
    private val _isSaving = MutableStateFlow(false)
    private val _isDeleted = MutableStateFlow(false)
    private val _errorMessage = MutableStateFlow<String?>(null)

    private data class DetailDataBundle(
        val asset: AssetEntity?,
        val transactions: List<TransactionEntity>,
        val valuations: List<AssetValuationEntity>,
        val fxRates: List<FxRateEntity>,
        val baseCurrency: String,
    )

    private data class DetailActionBundle(
        val showValues: Boolean,
        val editing: TransactionEntity?,
        val deleting: TransactionEntity?,
        val isSaving: Boolean,
        val isDeleted: Boolean,
        val error: String?,
    )

    val uiState: StateFlow<AssetDetailUiState> = _assetId.flatMapLatest { id ->
        if (id.isBlank()) {
            flowOf(AssetDetailUiState(isLoading = false))
        } else {
            val dataFlow = combine(
                assetRepository.getAssetById(id),
                assetRepository.getTransactionsForAsset(id),
                assetRepository.getValuationsForAsset(id),
                assetRepository.getAllFxRates(),
                settingsRepository?.baseCurrencyFlow ?: flowOf("INR"),
            ) { asset, transactions, valuations, fxRates, baseCurrency ->
                DetailDataBundle(asset, transactions, valuations, fxRates, baseCurrency)
            }

            val actionFlow = combine(
                settingsRepository?.showValuesFlow ?: _localShowValues,
                _editingTransaction,
                _deletingTransaction,
                _isSaving,
                _isDeleted,
            ) { showValues, editing, deleting, isSaving, isDeleted ->
                DetailActionBundle(showValues, editing, deleting, isSaving, isDeleted, null)
            }.combine(_errorMessage) { action, error ->
                action.copy(error = error)
            }

            combine(dataFlow, actionFlow) { data, action ->
                val asset = data.asset
                val fxMap = data.fxRates.buildFxRateMap(data.baseCurrency)
                val summary = asset?.let {
                    val fxRate = if (it.currency.equals(data.baseCurrency, ignoreCase = true)) {
                        BigDecimal.ONE
                    } else {
                        fxMap[it.currency.uppercase()] ?: BigDecimal.ONE
                    }
                    PortfolioValuationEngine.evaluateAsset(
                        asset = it.toEngineAsset(),
                        transactions = data.transactions.map { tx -> tx.toEngineTransaction() },
                        valuations = data.valuations.map { valPt -> valPt.toEngineValuationPoint() },
                        fxRateToBase = fxRate,
                    )
                }
                val currentValue = summary?.let { s ->
                    if (s.hasMarketOrAppraisedValue || s.valuationMethod != ValuationMethod.COST_BASIS_FALLBACK) {
                        s.currentValue
                    } else {
                        null
                    }
                }
                val parameters = asset?.let {
                    AssetDetailsCodec.decode(it.assetClass, it.detailsJson)
                } ?: AssetParameters.None

                AssetDetailUiState(
                    isLoading = false,
                    asset = asset,
                    transactions = data.transactions,
                    showValues = action.showValues,
                    currentValue = currentValue,
                    unrealizedPnL = summary?.unrealizedPnL,
                    editingTransaction = action.editing,
                    deletingTransaction = action.deleting,
                    isSaving = action.isSaving,
                    isDeleted = action.isDeleted,
                    errorMessage = action.error,
                    valuations = data.valuations,
                    valuationSummary = summary,
                    parameters = parameters,
                    baseCurrency = data.baseCurrency,
                )
            }
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = AssetDetailUiState(isLoading = true),
    )

    fun loadAsset(assetId: String) {
        _assetId.value = assetId
        savedStateHandle[KEY_ASSET_ID] = assetId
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

    fun startEditTransaction(transaction: TransactionEntity) {
        _editingTransaction.value = transaction
    }

    fun dismissEditTransaction() {
        _editingTransaction.value = null
    }

    fun saveEditedTransaction(updatedTransaction: TransactionEntity) {
        if (!_isSaving.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                assetRepository.updateTransaction(updatedTransaction)
                _editingTransaction.value = null
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                _errorMessage.value = e.message ?: "Failed to update transaction"
            } finally {
                _isSaving.value = false
            }
        }
    }

    fun startDeleteTransaction(transaction: TransactionEntity) {
        _deletingTransaction.value = transaction
    }

    fun dismissDeleteTransaction() {
        _deletingTransaction.value = null
    }

    fun confirmDeleteTransaction() {
        val toDelete = _deletingTransaction.value ?: return
        if (!_isSaving.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                assetRepository.deleteTransaction(toDelete.id)
                _deletingTransaction.value = null
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                _errorMessage.value = e.message ?: "Failed to delete transaction"
            } finally {
                _isSaving.value = false
            }
        }
    }

    fun deleteAsset() {
        val assetId = _assetId.value
        if (assetId.isBlank()) return
        if (!_isSaving.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                assetRepository.deleteAsset(assetId)
                _isDeleted.value = true
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                _errorMessage.value = e.message ?: "Failed to delete asset"
            } finally {
                _isSaving.value = false
            }
        }
    }

    fun recordSell(
        quantity: BigDecimal,
        unitPrice: BigDecimal,
        netAmount: BigDecimal,
        tradeDate: LocalDate,
        fees: BigDecimal = BigDecimal.ZERO,
        taxes: BigDecimal = BigDecimal.ZERO,
    ) {
        val currentAsset = uiState.value.asset ?: return
        if (quantity <= BigDecimal.ZERO) {
            _errorMessage.value = "Sell quantity must be greater than zero."
            return
        }
        if (quantity > currentAsset.totalQuantity) {
            _errorMessage.value = "Cannot sell more than available quantity (${currentAsset.totalQuantity})."
            return
        }
        if (!_isSaving.compareAndSet(false, true)) return

        val sellFingerprint = buildString {
            append("SELL_")
            append(currentAsset.id)
            append("_")
            append(tradeDate)
            append("_")
            append(quantity.stripTrailingZeros().toPlainString())
            append("_")
            append(unitPrice.stripTrailingZeros().toPlainString())
            append("_")
            append(netAmount.stripTrailingZeros().toPlainString())
            append("_")
            append(fees.stripTrailingZeros().toPlainString())
            append("_")
            append(taxes.stripTrailingZeros().toPlainString())
        }

        viewModelScope.launch {
            try {
                val sellTransaction = TransactionEntity(
                    accountId = "default_account",
                    assetId = currentAsset.id,
                    type = TransactionType.SELL,
                    tradeDate = tradeDate,
                    quantity = quantity,
                    unitPrice = unitPrice,
                    grossAmount = quantity.multiply(unitPrice),
                    fees = fees,
                    taxes = taxes,
                    netAmount = netAmount,
                    currency = currentAsset.currency,
                    fingerprint = sellFingerprint,
                    status = TransactionStatus.CONFIRMED,
                    confidence = 1.0,
                )
                assetRepository.saveTransaction(sellTransaction)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                _errorMessage.value = e.message ?: "Failed to record sell transaction"
            } finally {
                _isSaving.value = false
            }
        }
    }

    fun updateAssetClass(newClass: AssetClass) {
        val currentAsset = uiState.value.asset ?: return
        if (!_isSaving.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                assetRepository.updateAsset(currentAsset.copy(assetClass = newClass))
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                _errorMessage.value = e.message ?: "Failed to update asset class"
            } finally {
                _isSaving.value = false
            }
        }
    }

    fun updateAssetDetails(
        displayName: String,
        ticker: String?,
        isin: String?,
        assetClass: AssetClass,
    ) {
        val trimmed = displayName.trim()
        if (trimmed.isBlank()) {
            _errorMessage.value = "Asset name cannot be blank."
            return
        }
        val currentAsset = uiState.value.asset ?: return
        if (!_isSaving.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                val cleanTicker = ticker?.trim()?.uppercase()?.takeIf(String::isNotBlank)
                val cleanIsin = isin?.trim()?.uppercase()?.takeIf(String::isNotBlank)
                val idObj = runCatching { org.json.JSONObject(currentAsset.identifiersJson) }
                    .getOrDefault(org.json.JSONObject())
                if (cleanTicker != null) {
                    idObj.put("ticker", cleanTicker)
                } else {
                    idObj.remove("ticker")
                }
                if (cleanIsin != null) {
                    idObj.put("isin", cleanIsin)
                } else {
                    idObj.remove("isin")
                }

                val updatedAsset = currentAsset.copy(
                    displayName = trimmed,
                    assetClass = assetClass,
                    identifiersJson = idObj.toString(),
                    updatedAt = System.currentTimeMillis(),
                )
                assetRepository.updateAsset(updatedAsset)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                _errorMessage.value = e.message ?: "Failed to update asset details"
            } finally {
                _isSaving.value = false
            }
        }
    }

    fun updateDisplayName(newDisplayName: String) {
        val trimmed = newDisplayName.trim()
        if (trimmed.isBlank()) {
            _errorMessage.value = "Asset name cannot be blank."
            return
        }
        val currentAsset = uiState.value.asset ?: return
        if (!_isSaving.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                assetRepository.updateAssetDisplayName(currentAsset.id, trimmed)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                _errorMessage.value = e.message ?: "Failed to update asset name"
            } finally {
                _isSaving.value = false
            }
        }
    }

    fun updateAssetMetadata(identifiersJson: String, detailsJson: String) {
        val currentAsset = uiState.value.asset ?: return
        if (!_isSaving.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                assetRepository.updateAsset(
                    currentAsset.copy(
                        identifiersJson = identifiersJson,
                        detailsJson = detailsJson,
                    ),
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                _errorMessage.value = e.message ?: "Failed to update asset metadata"
            } finally {
                _isSaving.value = false
            }
        }
    }

    fun recordValuation(
        unitPrice: BigDecimal?,
        totalValue: BigDecimal?,
        previousClosePrice: BigDecimal? = null,
        valuationDate: LocalDate = LocalDate.now(),
        notes: String? = null,
    ) {
        val assetId = uiState.value.asset?.id ?: return
        if (unitPrice == null && totalValue == null) {
            _errorMessage.value = "Enter a valid unit price or valuation amount."
            return
        }
        if (!_isSaving.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                assetRepository.recordAssetValuation(
                    assetId = assetId,
                    unitPrice = unitPrice,
                    totalValue = totalValue,
                    previousClosePrice = previousClosePrice,
                    valuationDate = valuationDate,
                    source = "MANUAL",
                    notes = notes,
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                _errorMessage.value = e.message ?: "Failed to record valuation"
            } finally {
                _isSaving.value = false
            }
        }
    }

    fun updateParameters(
        parameters: AssetParameters,
        currency: String? = null,
    ) {
        val assetId = uiState.value.asset?.id ?: return
        if (!_isSaving.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                assetRepository.updateAssetParameters(
                    assetId = assetId,
                    parameters = parameters,
                    currency = currency,
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                _errorMessage.value = e.message ?: "Failed to update asset parameters"
            } finally {
                _isSaving.value = false
            }
        }
    }

    fun clearErrorMessage() {
        _errorMessage.value = null
    }

    private companion object {
        const val KEY_ASSET_ID = "assetId"
    }
}
