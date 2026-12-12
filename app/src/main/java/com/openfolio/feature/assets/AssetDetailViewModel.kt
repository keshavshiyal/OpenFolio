package com.openfolio.feature.assets

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.openfolio.core.data.local.AssetDetailsCodec
import com.openfolio.core.data.local.AssetIdentifiersCodec
import com.openfolio.core.data.local.CryptographicVaultAuditor
import com.openfolio.core.data.local.DocumentVaultAuditResult
import com.openfolio.core.data.local.VaultAuditStatus
import com.openfolio.core.data.local.entity.AssetClass
import com.openfolio.core.data.local.entity.AssetEntity
import com.openfolio.core.data.local.entity.AssetValuationEntity
import com.openfolio.core.data.local.entity.DocumentEntity
import com.openfolio.core.data.local.entity.FxRateEntity
import com.openfolio.core.data.local.entity.TransactionEntity
import com.openfolio.core.data.local.entity.TransactionStatus
import com.openfolio.core.data.local.entity.TransactionType
import com.openfolio.core.data.remote.market.AmfiNavIndexStore
import com.openfolio.core.data.remote.market.AmfiSchemeQuote
import com.openfolio.core.data.repository.SettingsRepository
import com.openfolio.core.domain.calculator.buildFxRateMap
import com.openfolio.core.domain.calculator.buildHistoricalFxRateMap
import com.openfolio.core.domain.calculator.toEngineAsset
import com.openfolio.core.domain.calculator.toEngineTransaction
import com.openfolio.core.domain.calculator.toEngineValuationPoint
import com.openfolio.core.domain.market.MarketPriceSyncUseCase
import com.openfolio.core.domain.repository.AssetRepository
import com.openfolio.finance.engine.PortfolioValuationEngine
import com.openfolio.finance.model.AssetParameters
import com.openfolio.finance.model.AssetValuationSummary
import com.openfolio.finance.model.ValuationMethod
import dagger.hilt.android.lifecycle.HiltViewModel
import java.math.BigDecimal
import java.time.LocalDate
import javax.inject.Inject
import com.openfolio.core.domain.model.SourceTrailUiState
import com.openfolio.core.domain.usecase.SourceTrailUseCase
import com.openfolio.core.ui.components.SourceTrailStateHolder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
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

data class AssetLinkedDocumentItem(
    val document: DocumentEntity,
    val auditResult: DocumentVaultAuditResult? = null,
    val matchedPages: List<Int> = emptyList(),
    val linkedTransactionCount: Int = 0,
)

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
    val isRefreshingQuote: Boolean = false,
    val statusMessage: String? = null,
    val documents: List<AssetLinkedDocumentItem> = emptyList(),
    val isAuditingDocuments: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class AssetDetailViewModel @Inject constructor(
    private val assetRepository: AssetRepository,
    private val settingsRepository: SettingsRepository? = null,
    private val savedStateHandle: SavedStateHandle = SavedStateHandle(),
    private val marketPriceSyncUseCase: MarketPriceSyncUseCase? = null,
    private val amfiNavIndexStore: AmfiNavIndexStore? = null,
    private val sourceTrailUseCase: SourceTrailUseCase? = null,
    private val vaultAuditor: CryptographicVaultAuditor? = null,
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
    private val _isRefreshingQuote = MutableStateFlow(false)
    private val _statusMessage = MutableStateFlow<String?>(null)
    private val _documentAudits = MutableStateFlow<Map<String, DocumentVaultAuditResult>>(emptyMap())
    private val _isAuditingDocuments = MutableStateFlow(false)
    private val sourceTrailHolder = SourceTrailStateHolder(viewModelScope, sourceTrailUseCase)
    val sourceTrailState: StateFlow<SourceTrailUiState?> = sourceTrailHolder.state
    private val _amfiSearchResults = MutableStateFlow<List<AmfiSchemeQuote>>(emptyList())
    val amfiSearchResults: StateFlow<List<AmfiSchemeQuote>> = _amfiSearchResults.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList(),
    )

    private data class DetailDataBundle(
        val asset: AssetEntity?,
        val transactions: List<TransactionEntity>,
        val valuations: List<AssetValuationEntity>,
        val fxRates: List<FxRateEntity>,
        val documents: List<DocumentEntity>,
        val baseCurrency: String,
    )

    private data class DetailActionBundle(
        val showValues: Boolean,
        val editing: TransactionEntity?,
        val deleting: TransactionEntity?,
        val isSaving: Boolean,
        val isDeleted: Boolean,
        val error: String?,
        val isRefreshingQuote: Boolean = false,
        val statusMessage: String? = null,
        val audits: Map<String, DocumentVaultAuditResult> = emptyMap(),
        val isAuditingDocuments: Boolean = false,
    )

    val uiState: StateFlow<AssetDetailUiState> = _assetId.flatMapLatest { id ->
        if (id.isBlank()) {
            flowOf(AssetDetailUiState(isLoading = false))
        } else {
            val baseStream = combine(
                assetRepository.getAssetById(id),
                assetRepository.getTransactionsForAsset(id),
                assetRepository.getValuationsForAsset(id),
                assetRepository.getAllFxRates(),
                settingsRepository?.baseCurrencyFlow ?: flowOf("INR"),
            ) { asset, transactions, valuations, fxRates, baseCurrency ->
                DetailDataBundle(
                    asset = asset,
                    transactions = transactions,
                    valuations = valuations,
                    fxRates = fxRates,
                    documents = emptyList(),
                    baseCurrency = baseCurrency,
                )
            }
            val dataFlow = combine(
                baseStream,
                assetRepository.getDocumentsForAsset(id),
            ) { bundle, documents ->
                bundle.copy(documents = documents)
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
            }.combine(_isRefreshingQuote) { action, refreshing ->
                action.copy(isRefreshingQuote = refreshing)
            }.combine(_statusMessage) { action, msg ->
                action.copy(statusMessage = msg)
            }.combine(_documentAudits) { action, audits ->
                action.copy(audits = audits)
            }.combine(_isAuditingDocuments) { action, auditing ->
                action.copy(isAuditingDocuments = auditing)
            }

            combine(dataFlow, actionFlow) { data, action ->
                val asset = data.asset
                val fxMap = data.fxRates.buildFxRateMap(data.baseCurrency)
                val historicalFxMap = data.fxRates.buildHistoricalFxRateMap(data.baseCurrency)
                val confirmedTransactions = data.transactions.filter { it.status != TransactionStatus.DRAFT }
                val summary = asset?.let {
                    val fxRate = if (it.currency.equals(data.baseCurrency, ignoreCase = true)) {
                        BigDecimal.ONE
                    } else {
                        fxMap[it.currency.uppercase()]
                    }
                    PortfolioValuationEngine.evaluateAsset(
                        asset = it.toEngineAsset(),
                        transactions = confirmedTransactions.map { tx -> tx.toEngineTransaction() },
                        valuations = data.valuations.map { valPt -> valPt.toEngineValuationPoint() },
                        fxRateToBase = fxRate,
                        baseCurrency = data.baseCurrency,
                        historicalFxRates = historicalFxMap,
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

                val linkedDocs = data.documents.map { doc ->
                    val linkedTxns = data.transactions.filter { it.documentId == doc.id }
                    val matchedPages = linkedTxns.mapNotNull { it.sourcePage?.takeIf { p -> p > 0 } }
                        .distinct()
                        .sorted()
                    AssetLinkedDocumentItem(
                        document = doc,
                        auditResult = action.audits[doc.id],
                        matchedPages = matchedPages,
                        linkedTransactionCount = linkedTxns.size,
                    )
                }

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
                    isRefreshingQuote = action.isRefreshingQuote,
                    statusMessage = action.statusMessage,
                    documents = linkedDocs,
                    isAuditingDocuments = action.isAuditingDocuments,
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
        updateAssetDetailsExtended(
            displayName = displayName,
            ticker = ticker,
            isin = isin,
            assetClass = assetClass,
        )
    }

    fun updateAssetDetailsExtended(
        displayName: String,
        ticker: String?,
        isin: String?,
        assetClass: AssetClass,
        yahooSymbol: String? = null,
        amfiSchemeCode: String? = null,
        coingeckoId: String? = null,
        preserveUnspecifiedMarketIds: Boolean = true,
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
                val updatedIdsJson = AssetIdentifiersCodec.update(currentAsset.identifiersJson) { current ->
                    current.copy(
                        ticker = ticker?.trim()?.uppercase()?.takeIf(String::isNotBlank),
                        isin = isin?.trim()?.uppercase()?.takeIf(String::isNotBlank),
                        yahooSymbol = if (preserveUnspecifiedMarketIds && yahooSymbol == null) {
                            current.yahooSymbol
                        } else {
                            yahooSymbol?.trim()?.uppercase()?.takeIf(String::isNotBlank)
                        },
                        amfiSchemeCode = if (preserveUnspecifiedMarketIds && amfiSchemeCode == null) {
                            current.amfiSchemeCode
                        } else {
                            amfiSchemeCode?.trim()?.filter(Char::isDigit)?.takeIf(String::isNotBlank)
                        },
                        coingeckoId = if (preserveUnspecifiedMarketIds && coingeckoId == null) {
                            current.coingeckoId
                        } else {
                            coingeckoId?.trim()?.lowercase()?.takeIf(String::isNotBlank)
                        },
                    )
                }

                val updatedAsset = currentAsset.copy(
                    displayName = trimmed,
                    assetClass = assetClass,
                    identifiersJson = updatedIdsJson,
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

    fun refreshSingleAssetQuote() {
        val assetId = _assetId.value
        val syncUseCase = marketPriceSyncUseCase ?: return
        if (assetId.isBlank() || !_isRefreshingQuote.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                val summary = syncUseCase.syncPortfolioPrices(
                    forceRefresh = true,
                    targetAssetIds = setOf(assetId),
                )
                _statusMessage.value = summary.statusMessage ?: if (summary.updatedCount > 0) {
                    "Market quote updated"
                } else {
                    "Could not refresh quote — showing cached value"
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _errorMessage.value = t.message ?: "Failed to refresh quote"
            } finally {
                _isRefreshingQuote.value = false
            }
        }
    }

    fun snoozeValuationReminder(days: Long = 90L) {
        val asset = uiState.value.asset ?: return
        val params = uiState.value.parameters
        val until = LocalDate.now().plusDays(days.coerceAtLeast(1L))
        val updated: AssetParameters = when (params) {
            is AssetParameters.RealEstate -> params.copy(snoozeReminderUntil = until)
            is AssetParameters.Vehicle -> params.copy(snoozeReminderUntil = until)
            else -> return
        }
        updateParameters(updated)
        _statusMessage.value = "Valuation reminder snoozed for $days days."
    }

    fun searchAmfiSchemes(query: String) {
        val store = amfiNavIndexStore ?: return
        if (query.trim().length < 2) {
            _amfiSearchResults.value = emptyList()
            return
        }
        viewModelScope.launch {
            _amfiSearchResults.value = runCatching {
                store.searchCachedSchemes(query, limit = 15)
            }.getOrDefault(emptyList())
        }
    }

    fun clearAmfiSearchResults() {
        _amfiSearchResults.value = emptyList()
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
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

    fun updateAssetNotes(notes: String) {
        val assetId = uiState.value.asset?.id ?: return
        if (!_isSaving.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                assetRepository.updateAssetNotes(assetId, notes)
                _statusMessage.value = "Asset notes saved."
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                _errorMessage.value = e.message ?: "Failed to save asset notes."
            } finally {
                _isSaving.value = false
            }
        }
    }

    fun confirmDraftTransaction(transactionId: String) {
        if (!_isSaving.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                assetRepository.confirmDraftTransaction(transactionId)
                _statusMessage.value = "Draft confirmed and included in portfolio math."
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                _errorMessage.value = e.message ?: "Failed to confirm draft transaction."
            } finally {
                _isSaving.value = false
            }
        }
    }

    fun runDocumentsAudit() {
        val auditor = vaultAuditor ?: return
        val docs = uiState.value.documents.map { it.document }
        if (docs.isEmpty() || !_isAuditingDocuments.compareAndSet(false, true)) return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val results = linkedMapOf<String, DocumentVaultAuditResult>()
                for (doc in docs) {
                    results[doc.id] = auditor.verifyDocument(doc)
                }
                _documentAudits.update { it + results }
                val verified = results.values.count { it.status == VaultAuditStatus.VERIFIED_INTACT }
                val warnings = results.values.count {
                    it.status == VaultAuditStatus.ENCRYPTED_HASH_MISMATCH ||
                        it.status == VaultAuditStatus.FILE_MISSING
                }
                _statusMessage.value = if (warnings == 0) {
                    "Document audit complete: $verified verified intact."
                } else {
                    "Document audit complete: $verified verified, $warnings issue(s)."
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                _errorMessage.value = e.message ?: "Document audit failed."
            } finally {
                _isAuditingDocuments.value = false
            }
        }
    }

    fun openAssetSourceTrail() {
        val asset = uiState.value.asset ?: return
        sourceTrailHolder.openForAsset(
            assetId = asset.id,
            netWorth = uiState.value.currentValue,
            currency = asset.currency,
        )
    }

    fun openTransactionSourceTrail(transaction: TransactionEntity) {
        val state = uiState.value
        sourceTrailHolder.openForTransaction(
            transaction = transaction,
            asset = state.asset,
            netWorth = state.currentValue,
            currency = transaction.currency,
        )
    }

    fun dismissSourceTrail() {
        sourceTrailHolder.dismiss()
    }

    private companion object {
        const val KEY_ASSET_ID = "assetId"
    }
}
