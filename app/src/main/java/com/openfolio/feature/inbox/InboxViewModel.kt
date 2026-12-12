package com.openfolio.feature.inbox

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.openfolio.core.data.local.CryptographicVaultAuditor
import com.openfolio.core.data.local.DocumentVaultAuditResult
import com.openfolio.core.data.local.VaultAuditStatus
import com.openfolio.core.data.local.entity.AssetClass
import com.openfolio.core.data.local.entity.AssetEntity
import com.openfolio.core.data.local.entity.DocumentEntity
import com.openfolio.core.data.local.entity.DocumentStatus
import com.openfolio.core.data.repository.DocumentRepositoryImpl
import com.openfolio.core.domain.calculator.toEngineAsset
import com.openfolio.core.domain.calculator.toEngineTransaction
import com.openfolio.core.domain.calculator.toEngineValuationPoint
import com.openfolio.core.domain.repository.AssetRepository
import com.openfolio.core.domain.repository.DocumentRepository
import com.openfolio.core.domain.usecase.DocumentIngestionUseCase
import com.openfolio.core.domain.usecase.ManualTransactionUseCase
import com.openfolio.core.ui.components.ManualTransactionInput
import com.openfolio.core.utils.runSuspendCatching
import com.openfolio.feature.home.IngestionState
import com.openfolio.finance.engine.PortfolioValuationEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ValuationReminderItem(
    val assetId: String,
    val displayName: String,
    val assetClass: AssetClass,
    val daysSinceLastValuation: Long,
)

@HiltViewModel
class InboxViewModel @Inject constructor(
    private val documentRepository: DocumentRepository,
    private val assetRepository: AssetRepository? = null,
    private val documentIngestionUseCase: DocumentIngestionUseCase? = null,
    private val manualTransactionUseCase: ManualTransactionUseCase? = null,
    private val savedStateHandle: SavedStateHandle = SavedStateHandle(),
    private val vaultAuditor: CryptographicVaultAuditor? = null,
) : ViewModel() {
    private val _documents = MutableStateFlow<List<DocumentEntity>>(emptyList())
    val documents: StateFlow<List<DocumentEntity>> = _documents.asStateFlow()

    private val _actionMessage = MutableStateFlow<String?>(null)
    val actionMessage: StateFlow<String?> = _actionMessage.asStateFlow()

    private val _ingestionState = MutableStateFlow<IngestionState>(IngestionState.Idle)
    val ingestionState: StateFlow<IngestionState> = _ingestionState.asStateFlow()

    private val _isActionBusy = MutableStateFlow(false)
    private val _isRecordingManual = MutableStateFlow(false)
    private val _auditResults = MutableStateFlow<Map<String, DocumentVaultAuditResult>>(emptyMap())
    val auditResults: StateFlow<Map<String, DocumentVaultAuditResult>> = _auditResults.asStateFlow()
    private val _isAuditingVault = MutableStateFlow(false)
    val isAuditingVault: StateFlow<Boolean> = _isAuditingVault.asStateFlow()

    private val _pendingAssetClass = MutableStateFlow(
        savedStateHandle.get<String?>(KEY_PENDING_ASSET_CLASS)?.let {
            runCatching { AssetClass.valueOf(it) }.getOrNull()
        } ?: AssetClass.STOCK,
    )
    val pendingAssetClass: StateFlow<AssetClass> = _pendingAssetClass.asStateFlow()

    val existingAssets: StateFlow<List<AssetEntity>> =
        (assetRepository?.getAllAssets() ?: flowOf(emptyList()))
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = emptyList(),
            )

    val valuationReminders: StateFlow<List<ValuationReminderItem>> =
        if (assetRepository != null) {
            combine(
                assetRepository.getAllAssets(),
                assetRepository.getAllTransactions(),
                assetRepository.getAllValuations(),
            ) { assets, txns, valuations ->
                val txnsByAsset = txns.map { it.toEngineTransaction() }.groupBy { it.assetId }
                val valsByAsset = valuations.map { it.toEngineValuationPoint() }.groupBy { it.assetId }
                assets.filter {
                    it.assetClass in setOf(AssetClass.HOUSE, AssetClass.LAND, AssetClass.VEHICLE)
                }.mapNotNull { asset ->
                    val summary = PortfolioValuationEngine.evaluateAsset(
                        asset = asset.toEngineAsset(),
                        transactions = txnsByAsset[asset.id].orEmpty(),
                        valuations = valsByAsset[asset.id].orEmpty(),
                    )
                    if (summary.needsManualValuationReminder) {
                        ValuationReminderItem(
                            assetId = asset.id,
                            displayName = asset.displayName,
                            assetClass = asset.assetClass,
                            daysSinceLastValuation = summary.daysSinceLastValuation ?: 180L,
                        )
                    } else null
                }
            }.stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = emptyList(),
            )
        } else {
            MutableStateFlow<List<ValuationReminderItem>>(emptyList()).asStateFlow()
        }

    init {
        viewModelScope.launch {
            documentRepository.getAllDocuments()
                .catch { /* Keep existing documents list on transient DB error */ }
                .collect { documents ->
                    _documents.value = documents
                }
        }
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
                    onSuccess = { document ->
                        _documents.update { current ->
                            if (current.any { it.id == document.id }) {
                                current.map { if (it.id == document.id) document else it }
                            } else {
                                listOf(document) + current
                            }
                        }
                        IngestionState.Success(document.fileName)
                    },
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
            manualTransactionUseCase?.invoke(input) ?: run {
                val repo = assetRepository
                    ?: return Result.failure(IllegalStateException("Asset repository is unavailable."))
                runSuspendCatching {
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
                    Unit
                }
            }
        } finally {
            _isRecordingManual.value = false
        }
    }

    fun clearIngestionState() {
        _ingestionState.value = IngestionState.Idle
    }

    fun retryOrResume(document: DocumentEntity) {
        if (!_isActionBusy.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                when (document.status) {
                    DocumentStatus.OCR_FAILED.name -> {
                        if (document.extractedText != DocumentRepositoryImpl.PASSWORD_PROTECTED_MARKER) {
                            documentRepository.retryLocalExtraction(document.id)
                        }
                    }
                    DocumentStatus.FAILED.name,
                    DocumentStatus.AI_PAUSED.name -> {
                        documentRepository.enqueueAiExtraction(document.id)
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _actionMessage.value = t.message ?: "Unable to resume import."
            } finally {
                _isActionBusy.value = false
            }
        }
    }

    fun rollbackImport(documentId: String, removeFile: Boolean = false) {
        if (!_isActionBusy.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                val result = documentRepository.rollbackDocumentImport(documentId, removeDocument = removeFile)
                if (removeFile) {
                    _documents.update { current -> current.filterNot { it.id == documentId } }
                    _actionMessage.value =
                        "Undid import and removed file: ${result.deletedTransactionCount} transaction(s) removed and ${result.recalculatedAssetCount} asset(s) updated."
                } else {
                    documentRepository.getDocumentById(documentId)?.let { refreshed ->
                        _documents.update { current ->
                            current.map { if (it.id == documentId) refreshed else it }
                        }
                    }
                    _actionMessage.value =
                        "Undid import: removed ${result.deletedTransactionCount} transaction(s) and recalculated ${result.recalculatedAssetCount} asset(s)."
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _actionMessage.value = t.message ?: "Unable to undo import."
            } finally {
                _isActionBusy.value = false
            }
        }
    }

    fun deleteDocument(documentId: String) {
        if (!_isActionBusy.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                documentRepository.deleteDocument(documentId)
                _documents.update { current -> current.filterNot { it.id == documentId } }
                _actionMessage.value = "Removed document from Inbox."
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _actionMessage.value = t.message ?: "Unable to remove document."
            } finally {
                _isActionBusy.value = false
            }
        }
    }

    fun clearActionMessage() {
        _actionMessage.value = null
    }

    fun runVaultAudit() {
        val auditor = vaultAuditor
        if (auditor == null) {
            _actionMessage.value = "Cryptographic vault auditor is unavailable."
            return
        }
        if (!_isAuditingVault.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                val docs = _documents.value
                val results = linkedMapOf<String, DocumentVaultAuditResult>()
                for (doc in docs) {
                    results[doc.id] = auditor.verifyDocument(doc)
                }
                _auditResults.value = results
                val verifiedCount = results.values.count { it.status == VaultAuditStatus.VERIFIED_INTACT }
                val warningCount = results.values.count {
                    it.status == VaultAuditStatus.ENCRYPTED_HASH_MISMATCH ||
                        it.status == VaultAuditStatus.FILE_MISSING
                }
                _actionMessage.value = if (warningCount == 0) {
                    "Cryptographic Audit: $verifiedCount file(s) verified intact."
                } else {
                    "Cryptographic Audit: $verifiedCount verified, $warningCount integrity issue(s) found."
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _actionMessage.value = t.message ?: "Vault audit failed."
            } finally {
                _isAuditingVault.value = false
            }
        }
    }

    private companion object {
        const val KEY_PENDING_ASSET_CLASS = "inbox_pending_asset_class"
    }
}
