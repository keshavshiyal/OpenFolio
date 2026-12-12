package com.openfolio.feature.review

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.openfolio.core.data.local.NormalizedBoundingBox
import com.openfolio.core.data.local.entity.AssetClass
import com.openfolio.core.data.local.entity.ColumnMappingEntity
import com.openfolio.core.data.local.entity.DocumentEntity
import com.openfolio.core.data.local.entity.DocumentStatus
import com.openfolio.core.data.local.entity.DraftTransactionEntity
import com.openfolio.core.data.local.entity.TransactionEntity
import com.openfolio.core.data.local.entity.TransactionType
import com.openfolio.core.data.remote.ai.AiCarryOverContext
import com.openfolio.core.domain.calculator.toEngineAssetClass
import com.openfolio.core.domain.calculator.toEngineTransactionType
import com.openfolio.core.domain.repository.AiBatchProcessResult
import com.openfolio.core.domain.repository.AiBatchStopReason
import com.openfolio.core.domain.repository.AiExtractionException
import com.openfolio.core.domain.repository.DocumentRepository
import com.openfolio.core.domain.repository.EmptyExtractedTextException
import com.openfolio.core.domain.repository.MissingApiKeyException
import com.openfolio.core.domain.repository.NoFinancialDataException
import com.openfolio.core.domain.repository.SaveDraftTransactionsResult
import com.openfolio.core.utils.AssetNameNormalizer
import com.openfolio.core.utils.runSuspendCatching
import dagger.hilt.android.lifecycle.HiltViewModel
import java.math.BigDecimal
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class ReviewViewModel @Inject constructor(
    private val documentRepository: DocumentRepository,
    private val savedStateHandle: SavedStateHandle = SavedStateHandle(),
) : ViewModel() {
    private val _uiState = MutableStateFlow<ReviewUiState>(ReviewUiState.Loading)
    val uiState: StateFlow<ReviewUiState> = _uiState.asStateFlow()

    private val _drafts = MutableStateFlow<List<DraftTransactionEntity>>(emptyList())
    val drafts: StateFlow<List<DraftTransactionEntity>> = _drafts.asStateFlow()

    private val _draftReviewItems = MutableStateFlow<List<DraftReviewItem>>(emptyList())
    val draftReviewItems: StateFlow<List<DraftReviewItem>> = _draftReviewItems.asStateFlow()

    private val _committedTransactions = MutableStateFlow<List<CommittedDocumentTransactionItem>>(emptyList())
    val committedTransactions: StateFlow<List<CommittedDocumentTransactionItem>> = _committedTransactions.asStateFlow()

    private val _selectedDraftIds = MutableStateFlow(
        savedStateHandle.get<ArrayList<String>>(KEY_SELECTED_DRAFT_IDS)?.toSet() ?: emptySet(),
    )
    val selectedDraftIds: StateFlow<Set<String>> = _selectedDraftIds.asStateFlow()

    private val _rejectedDraftIds = MutableStateFlow(
        savedStateHandle.get<ArrayList<String>>(KEY_REJECTED_DRAFT_IDS)?.toSet() ?: emptySet(),
    )
    val rejectedDraftIds: StateFlow<Set<String>> = _rejectedDraftIds.asStateFlow()

    private val _focusedPreviewPage = MutableStateFlow<Int?>(null)
    val focusedPreviewPage: StateFlow<Int?> = _focusedPreviewPage.asStateFlow()

    private val _focusedHighlightBox = MutableStateFlow<NormalizedBoundingBox?>(null)
    val focusedHighlightBox: StateFlow<NormalizedBoundingBox?> = _focusedHighlightBox.asStateFlow()

    private val _hasExplicitUserSelection = MutableStateFlow(
        savedStateHandle.get<Boolean>(KEY_HAS_EXPLICIT_SELECTION) ?: false,
    )

    private val _structuredHeaders = MutableStateFlow<List<String>>(emptyList())
    val structuredHeaders: StateFlow<List<String>> = _structuredHeaders.asStateFlow()

    private val _isPasswordProtected = MutableStateFlow(false)
    val isPasswordProtected: StateFlow<Boolean> = _isPasswordProtected.asStateFlow()

    private val _unlockedPassword = MutableStateFlow<String?>(null)
    val unlockedPassword: StateFlow<String?> = _unlockedPassword.asStateFlow()

    private val _passwordError = MutableStateFlow<String?>(null)
    val passwordError: StateFlow<String?> = _passwordError.asStateFlow()

    private val _actionState = MutableStateFlow<ReviewActionState>(ReviewActionState.Idle)
    val actionState: StateFlow<ReviewActionState> = _actionState.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _batchBannerMessage = MutableStateFlow<String?>(null)
    val batchBannerMessage: StateFlow<String?> = _batchBannerMessage.asStateFlow()

    private val _activeAiProviderLabel = MutableStateFlow("AI")
    val activeAiProviderLabel: StateFlow<String> = _activeAiProviderLabel.asStateFlow()

    val savedColumnMappings: StateFlow<List<ColumnMappingEntity>> =
        documentRepository.observeColumnMappings()
            .catch { emit(emptyList()) }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = emptyList(),
            )

    private var loadJob: Job? = null
    private var draftsJob: Job? = null
    private var committedTxnsJob: Job? = null
    private var documentJob: Job? = null
    private var aiActionJob: Job? = null
    private var headerLoadJob: Job? = null
    private var currentDocumentId: String? = savedStateHandle.get<String>(KEY_DOCUMENT_ID)
    private val _isStartingAiAction = MutableStateFlow(false)

    init {
        val restoredDocId = currentDocumentId
        if (!restoredDocId.isNullOrBlank()) {
            loadDocument(restoredDocId, forceReload = true)
        }
        viewModelScope.launch {
            runSuspendCatching { documentRepository.getActiveAiProviderLabel() }
                .getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?.let { _activeAiProviderLabel.value = it }
        }
    }

    fun ensureDocumentLoaded(documentId: String, initialPage: Int? = null) {
        if (initialPage != null && initialPage > 0) {
            _focusedPreviewPage.value = initialPage
        }
        loadDocument(documentId, forceReload = false)
    }

    fun setInitialPreviewPage(page: Int?) {
        if (page != null && page > 0) {
            _focusedPreviewPage.value = page
        }
    }

    fun focusDraftOnPreview(draft: DraftTransactionEntity) {
        val box = NormalizedBoundingBox.fromJson(draft.boundingBoxJson)
        val page = box?.page ?: draft.sourcePage
        if (page != null && page > 0) {
            _focusedPreviewPage.value = page
        }
        _focusedHighlightBox.value = box
    }

    fun focusTransactionOnPreview(transaction: TransactionEntity) {
        val page = transaction.sourcePage
        if (page != null && page > 0) {
            _focusedPreviewPage.value = page
        }
        _focusedHighlightBox.value = null
    }

    fun onPreviewPasswordSubmitted(password: String) {
        val trimmed = password.trim()
        if (trimmed.isNotEmpty()) {
            _unlockedPassword.value = trimmed
        }
    }

    fun onPreviewUnlocked(password: String) {
        val docId = currentDocumentId ?: return
        val trimmed = password.trim()
        if (trimmed.isNotEmpty()) {
            _unlockedPassword.value = trimmed
            documentRepository.cachePdfPassword(docId, trimmed)
        }
    }

    fun loadDocument(documentId: String, forceReload: Boolean = true) {
        val decodedId = documentId
        if (!forceReload &&
            currentDocumentId == decodedId &&
            _uiState.value !is ReviewUiState.Error &&
            (loadJob?.isActive == true || _uiState.value is ReviewUiState.Loaded)
        ) {
            return
        }
        val switchingDocument = currentDocumentId != null && currentDocumentId != decodedId
        currentDocumentId = decodedId
        savedStateHandle[KEY_DOCUMENT_ID] = decodedId

        loadJob?.cancel()
        draftsJob?.cancel()
        committedTxnsJob?.cancel()
        documentJob?.cancel()
        aiActionJob?.cancel()
        _isStartingAiAction.value = false
        _uiState.value = ReviewUiState.Loading
        _drafts.value = emptyList()
        _draftReviewItems.value = emptyList()
        _committedTransactions.value = emptyList()
        if (switchingDocument) {
            _selectedDraftIds.value = emptySet()
            _rejectedDraftIds.value = emptySet()
            _hasExplicitUserSelection.value = false
            _focusedHighlightBox.value = null
            savedStateHandle[KEY_SELECTED_DRAFT_IDS] = arrayListOf<String>()
            savedStateHandle[KEY_REJECTED_DRAFT_IDS] = arrayListOf<String>()
            savedStateHandle[KEY_HAS_EXPLICIT_SELECTION] = false
        }
        _structuredHeaders.value = emptyList()
        _isPasswordProtected.value = false
        _unlockedPassword.value = runCatching { documentRepository.getCachedPdfPassword(decodedId) }.getOrNull()
        _passwordError.value = null
        _actionState.value = ReviewActionState.Idle
        _errorMessage.value = null
        _batchBannerMessage.value = null
        loadJob = viewModelScope.launch {
            try {
                val document = documentRepository.getDocumentById(decodedId)
                if (document == null) {
                    _uiState.value = ReviewUiState.NotFound
                    return@launch
                }
                _uiState.value = ReviewUiState.Loaded(document)
                if (document.extractedText == "[PASSWORD_PROTECTED]") {
                    _isPasswordProtected.value = true
                }
                documentJob = viewModelScope.launch {
                    var prevStatus = document.status
                    documentRepository.observeDocumentById(decodedId).collect { updated ->
                        if (updated != null) {
                            _uiState.value = ReviewUiState.Loaded(updated)
                            if (updated.extractedText == "[PASSWORD_PROTECTED]") {
                                _isPasswordProtected.value = true
                            }
                            if (prevStatus == DocumentStatus.PROCESSING.name &&
                                updated.status != DocumentStatus.PROCESSING.name
                            ) {
                                _batchBannerMessage.value = when (updated.status) {
                                    DocumentStatus.AI_PAUSED.name -> updated.extractionError
                                        ?: "Batch complete (Page ${updated.processedPages} of ${updated.pageCount}). Review drafts, then continue."
                                    DocumentStatus.AI_COMPLETE.name ->
                                        if (updated.pageCount > 1) "All ${updated.pageCount} pages extracted. Review and save to portfolio." else null
                                    else -> _batchBannerMessage.value
                                }
                            }
                            prevStatus = updated.status
                        }
                    }
                }
                draftsJob = viewModelScope.launch {
                    documentRepository.getDraftTransactions(decodedId).collect { items ->
                        _drafts.value = items
                        val duplicateMap = runSuspendCatching {
                            documentRepository.findDuplicateDrafts(decodedId)
                        }.getOrDefault(emptyMap())

                        val currentSelections = _selectedDraftIds.value
                        val currentRejections = _rejectedDraftIds.value
                        val hasSelectionHistory = _hasExplicitUserSelection.value

                        val reviewItems = items.map { item ->
                            val dupInfo = duplicateMap[item.id]
                            val isDup = dupInfo?.isDuplicate == true
                            val isRejected = item.id in currentRejections
                            val isSelected = when {
                                isRejected -> false
                                hasSelectionHistory -> item.id in currentSelections
                                else -> !isDup
                            }
                            DraftReviewItem(
                                draft = item,
                                isDuplicate = isDup,
                                duplicateReason = dupInfo?.reason,
                                isSelected = isSelected,
                                isFlagged = isDraftFlaggedForReview(item),
                                isRejectedAsDraft = isRejected,
                            )
                        }

                        if (!hasSelectionHistory) {
                            val defaultSelected = reviewItems.filter { it.isSelected }.map { it.draft.id }.toSet()
                            _selectedDraftIds.value = defaultSelected
                            savedStateHandle[KEY_SELECTED_DRAFT_IDS] = ArrayList(defaultSelected)
                        }
                        _draftReviewItems.value = reviewItems
                    }
                }
                committedTxnsJob = viewModelScope.launch {
                    val txnsFlow = documentRepository.getTransactionsForDocument(decodedId) ?: emptyFlow()
                    val assetsFlow = documentRepository.getAllAssetsFlow() ?: emptyFlow()
                    combine(txnsFlow, assetsFlow) { txns, assets ->
                        val assetMap = assets.associateBy { it.id }
                        txns.map { tx ->
                            val asset = assetMap[tx.assetId]
                            CommittedDocumentTransactionItem(
                                transaction = tx,
                                assetDisplayName = asset?.displayName ?: tx.assetId,
                                assetClass = asset?.assetClass ?: AssetClass.STOCK,
                            )
                        }
                    }.collect { committed ->
                        _committedTransactions.value = committed
                    }
                }
                if (document.status == DocumentStatus.READY_FOR_MAPPING.name) {
                    runAction(ReviewActionState.LoadingMapping) {
                        _structuredHeaders.value =
                            documentRepository.getStructuredFileHeaders(decodedId, 1)
                    }
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (throwable: Throwable) {
                _uiState.value = ReviewUiState.Error(
                    throwable.message ?: "Unable to load this document.",
                )
            }
        }
    }

    fun onProcessWithAi() {
        val document = (uiState.value as? ReviewUiState.Loaded)?.document ?: return
        if (_actionState.value == ReviewActionState.ProcessingAi ||
            document.status == DocumentStatus.PROCESSING.name
        ) {
            return
        }
        val canResume = document.status == DocumentStatus.FAILED.name ||
            document.status == DocumentStatus.AI_PAUSED.name
        if (_drafts.value.isNotEmpty() && !canResume) return
        if (documentRepository.hasBackgroundScheduler()) {
            enqueueBackgroundAi(document, autoAll = false)
        } else {
            runAiBatchAction(document) {
                documentRepository.processNextAiBatch(document.id)
            }
        }
    }

    fun onProcessNextAiBatch() {
        val document = (uiState.value as? ReviewUiState.Loaded)?.document ?: return
        if (_actionState.value == ReviewActionState.ProcessingAi ||
            document.status == DocumentStatus.PROCESSING.name
        ) {
            return
        }
        if (documentRepository.hasBackgroundScheduler()) {
            enqueueBackgroundAi(document, autoAll = false)
        } else {
            runAiBatchAction(document) {
                documentRepository.processNextAiBatch(document.id)
            }
        }
    }

    fun onAutoProcessRemainingAi() {
        val document = (uiState.value as? ReviewUiState.Loaded)?.document ?: return
        if (_actionState.value == ReviewActionState.ProcessingAi ||
            document.status == DocumentStatus.PROCESSING.name
        ) {
            return
        }
        if (documentRepository.hasBackgroundScheduler()) {
            enqueueBackgroundAi(document, autoAll = true)
        } else {
            runAiBatchAction(document) {
                documentRepository.autoProcessRemainingAiBatches(document.id)
            }
        }
    }

    fun onCancelAiProcessing() {
        val document = (uiState.value as? ReviewUiState.Loaded)?.document ?: return
        aiActionJob?.cancel()
        aiActionJob = null
        if (_actionState.value == ReviewActionState.ProcessingAi) {
            _actionState.value = ReviewActionState.Idle
        }
        viewModelScope.launch {
            documentRepository.cancelAiProcessing(document.id)
        }
    }

    private fun enqueueBackgroundAi(document: DocumentEntity, autoAll: Boolean) {
        val allowedStatuses = setOf(
            DocumentStatus.OCR_COMPLETE.name,
            DocumentStatus.AI_PAUSED.name,
            DocumentStatus.AI_COMPLETE.name,
            DocumentStatus.FAILED.name,
        )
        if (document.status !in allowedStatuses) {
            val message = "Wait for page text extraction to finish before starting AI."
            _errorMessage.value = message
            _actionState.value = ReviewActionState.Error(message)
            return
        }
        if (!_isStartingAiAction.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                if (!documentRepository.hasGeminiApiKey()) {
                    _actionState.value = ReviewActionState.MissingApiKey
                    return@launch
                }
                _batchBannerMessage.value = null
                if (autoAll) {
                    documentRepository.enqueueAiAutoProcess(document.id)
                } else {
                    documentRepository.enqueueAiBatch(document.id)
                }
            } finally {
                _isStartingAiAction.value = false
            }
        }
    }

    private fun runAiBatchAction(
        document: DocumentEntity,
        block: suspend () -> AiBatchProcessResult,
    ) {
        val allowedStatuses = setOf(
            DocumentStatus.OCR_COMPLETE.name,
            DocumentStatus.AI_PAUSED.name,
            DocumentStatus.AI_COMPLETE.name,
            DocumentStatus.FAILED.name,
        )
        if (document.status !in allowedStatuses) {
            val message = "Wait for local text extraction to finish before processing."
            _errorMessage.value = message
            _actionState.value = ReviewActionState.Error(message)
            return
        }
        if (!tryEnterActionState(ReviewActionState.ProcessingAi)) return
        aiActionJob = viewModelScope.launch {
            _batchBannerMessage.value = null
            try {
                val result = block()
                documentRepository.getDocumentById(document.id)?.let { updated ->
                    _uiState.value = ReviewUiState.Loaded(updated)
                }
                _batchBannerMessage.value = when (result.stopReason) {
                    AiBatchStopReason.PAUSED_AFTER_BATCH ->
                        "Batch complete (Pages ${result.startPage}–${result.endPage} of ${result.totalPages}). Review drafts, then continue."
                    AiBatchStopReason.AUTO_PAUSED_NEEDS_REVIEW ->
                        result.message ?: "Paused at page ${result.endPage} of ${result.totalPages}: flagged rows need review."
                    AiBatchStopReason.COMPLETED_ALL_PAGES ->
                        if (result.totalPages > 1) "All ${result.totalPages} pages extracted. Review and save to portfolio." else null
                }
                _actionState.value = ReviewActionState.Idle
            } catch (e: CancellationException) {
                _actionState.value = ReviewActionState.Idle
                throw e
            } catch (e: NoFinancialDataException) {
                documentRepository.updateDocumentStatus(document.id, DocumentStatus.FAILED.name)
                val message = e.message ?: "No financial transactions found in this document."
                _errorMessage.value = message
                _actionState.value = ReviewActionState.NoFinancialData(message)
            } catch (e: EmptyExtractedTextException) {
                val message = e.message ?: "No text found in document."
                _errorMessage.value = message
                _actionState.value = ReviewActionState.Error(message)
            } catch (e: MissingApiKeyException) {
                _actionState.value = ReviewActionState.MissingApiKey
            } catch (aiException: AiExtractionException) {
                val message = aiException.message ?: "AI extraction failed."
                _errorMessage.value = message
                _actionState.value = ReviewActionState.Error(message)
            } catch (e: Exception) {
                val message = "Network error: ${e.localizedMessage ?: e.message}"
                _errorMessage.value = message
                _actionState.value = ReviewActionState.Error(message)
            }
        }
    }

    fun retryLocalExtraction() {
        val document = (uiState.value as? ReviewUiState.Loaded)?.document ?: return
        viewModelScope.launch {
            documentRepository.retryLocalExtraction(document.id)
        }
    }

    fun unlockPdf(password: String) {
        val document = (uiState.value as? ReviewUiState.Loaded)?.document ?: return
        if (password.isBlank()) {
            _passwordError.value = "Enter the PDF password."
            return
        }
        if (!tryEnterActionState(ReviewActionState.ProcessingMapping)) return
        viewModelScope.launch {
            _passwordError.value = null
            try {
                val trimmed = password.trim()
                val result = documentRepository.unlockAndProcessPdf(document.id, trimmed)
                if (result.isSuccess) {
                    _unlockedPassword.value = trimmed
                    documentRepository.cachePdfPassword(document.id, trimmed)
                    _isPasswordProtected.value = false
                    _actionState.value = ReviewActionState.Idle
                    if (documentRepository.hasBackgroundScheduler() && documentRepository.hasGeminiApiKey()) {
                        documentRepository.enqueueAiBatch(document.id)
                    }
                } else {
                    _actionState.value = ReviewActionState.Idle
                    _passwordError.value = result.exceptionOrNull()?.message?.takeIf { it.isNotBlank() }
                        ?: "Incorrect password. Please verify and try again."
                }
            } catch (ce: CancellationException) {
                _actionState.compareAndSet(ReviewActionState.ProcessingMapping, ReviewActionState.Idle)
                throw ce
            } finally {
                if (_actionState.value == ReviewActionState.ProcessingMapping) {
                    _actionState.value = ReviewActionState.Idle
                }
            }
        }
    }

    fun clearPasswordError() {
        _passwordError.value = null
    }

    fun dismissMissingApiKeyDialog() {
        if (_actionState.value == ReviewActionState.MissingApiKey) {
            _actionState.value = ReviewActionState.Idle
        }
    }

    fun dismissError() {
        _errorMessage.value = null
        if (_actionState.value is ReviewActionState.Error) {
            _actionState.value = ReviewActionState.Idle
        }
    }

    fun clearErrorMessage() {
        _errorMessage.value = null
    }

    fun loadHeadersForHeaderRow(headerRowNumber: Int) {
        val document = (uiState.value as? ReviewUiState.Loaded)?.document ?: return
        if (document.status != DocumentStatus.READY_FOR_MAPPING.name) return
        if (headerRowNumber < 1) return
        headerLoadJob?.cancel()
        headerLoadJob = viewModelScope.launch {
            runAction(ReviewActionState.LoadingMapping) {
                try {
                    _structuredHeaders.value =
                        documentRepository.getStructuredFileHeaders(document.id, headerRowNumber)
                } catch (throwable: Throwable) {
                    _structuredHeaders.value = emptyList()
                    throw throwable
                }
            }
        }
    }

    fun processMappedData(
        brokerName: String,
        assetColumn: String,
        typeColumn: String,
        quantityColumn: String,
        priceColumn: String,
        amountColumn: String,
        dateColumn: String,
        headerRowNumber: Int = 1,
        corporateActionFactorColumn: String = "",
    ) {
        val document = (uiState.value as? ReviewUiState.Loaded)?.document ?: return
        if (document.status != DocumentStatus.READY_FOR_MAPPING.name) return
        if (!tryEnterActionState(ReviewActionState.ProcessingMapping)) return
        viewModelScope.launch {
            runAction(ReviewActionState.ProcessingMapping) {
                documentRepository.processStructuredDocument(
                    documentId = document.id,
                    mapping = ColumnMappingEntity(
                        brokerName = brokerName.trim(),
                        assetColumn = assetColumn,
                        typeColumn = typeColumn,
                        quantityColumn = quantityColumn,
                        priceColumn = priceColumn,
                        amountColumn = amountColumn,
                        dateColumn = dateColumn,
                        headerRowNumber = headerRowNumber,
                        corporateActionFactorColumn = corporateActionFactorColumn,
                    ),
                )
                documentRepository.getDocumentById(document.id)?.let { updated ->
                    _uiState.value = ReviewUiState.Loaded(updated)
                }
            }
        }
    }

    fun reopenColumnMapping() {
        val document = (uiState.value as? ReviewUiState.Loaded)?.document ?: return
        if (!tryEnterActionState(ReviewActionState.LoadingMapping)) return
        viewModelScope.launch {
            runAction(ReviewActionState.LoadingMapping) {
                documentRepository.resetDocumentToMapping(document.id)
                _selectedDraftIds.value = emptySet()
                _rejectedDraftIds.value = emptySet()
                _hasExplicitUserSelection.value = false
                savedStateHandle[KEY_SELECTED_DRAFT_IDS] = arrayListOf<String>()
                savedStateHandle[KEY_REJECTED_DRAFT_IDS] = arrayListOf<String>()
                savedStateHandle[KEY_HAS_EXPLICIT_SELECTION] = false
                documentRepository.getDocumentById(document.id)?.let { updated ->
                    _uiState.value = ReviewUiState.Loaded(updated)
                }
                _structuredHeaders.value = documentRepository.getStructuredFileHeaders(document.id, 1)
            }
        }
    }

    fun deleteColumnMapping(mappingId: String) {
        viewModelScope.launch {
            runSuspendCatching { documentRepository.deleteColumnMapping(mappingId) }
        }
    }

    fun saveDraft(
        draftId: String?,
        assetName: String,
        transactionType: String,
        quantity: String,
        price: String,
        netAmount: String,
        assetClass: String? = null,
        broker: String? = null,
        tradeDateMillis: Long? = null,
        currency: String? = null,
        splitRatioOrAllocationFactor: String? = null,
        fees: String? = null,
        taxes: String? = null,
    ) {
        val loadedDoc = (uiState.value as? ReviewUiState.Loaded)?.document ?: return
        val documentId = loadedDoc.id
        if (!tryEnterActionState(ReviewActionState.Saving)) return
        viewModelScope.launch {
            runAction(ReviewActionState.Saving) {
                require(assetName.isNotBlank()) { "Asset name is required." }
                val normalizedType = transactionType.trim().uppercase()
                require(normalizedType in SUPPORTED_TRANSACTION_TYPES) {
                    "Choose a valid transaction type."
                }
                val parsedQty = quantity.trim().takeIf(String::isNotBlank)?.toBigDecimalOrNull()
                    ?: if (normalizedType in CASH_OR_EVENT_TYPES) BigDecimal.ZERO else null
                val parsedPrice = price.trim().takeIf(String::isNotBlank)?.toBigDecimalOrNull()
                    ?: BigDecimal.ZERO
                val parsedAmount = netAmount.trim().takeIf(String::isNotBlank)?.toBigDecimalOrNull()
                    ?: if (parsedQty != null && parsedPrice > BigDecimal.ZERO) parsedQty.multiply(parsedPrice) else null

                if (normalizedType in CASH_OR_EVENT_TYPES) {
                    require(parsedQty != null && parsedQty >= BigDecimal.ZERO) {
                        "Quantity must be zero or positive."
                    }
                } else {
                    require(parsedQty != null && parsedQty > BigDecimal.ZERO) {
                        "Quantity must be a positive number."
                    }
                }
                require(parsedPrice >= BigDecimal.ZERO) {
                    "Price must be a valid non-negative number."
                }
                require(parsedAmount != null && parsedAmount >= BigDecimal.ZERO) {
                    "Amount must be a valid non-negative number."
                }
                val previous = draftId?.let { id ->
                    _drafts.value.firstOrNull { it.id == id }
                }
                val resolvedAssetClass = assetClass
                    ?: previous?.assetClass
                    ?: loadedDoc.assetClass
                val resolvedBroker = broker?.trim()?.takeIf(String::isNotBlank)
                    ?: if (broker == null) previous?.broker else null
                val resolvedIsin = AssetNameNormalizer.extractIsin(assetName) ?: previous?.isin
                val resolvedCurrency = currency?.trim()?.uppercase()?.takeIf { it.length == 3 }
                    ?: previous?.currency
                    ?: "INR"
                val resolvedTradeDate = tradeDateMillis ?: previous?.tradeDate
                val resolvedFactor = splitRatioOrAllocationFactor?.trim()?.takeIf(String::isNotBlank)
                    ?: if (splitRatioOrAllocationFactor == null) previous?.splitRatioOrAllocationFactor else null
                val resolvedFees = fees?.trim()?.takeIf(String::isNotBlank)
                    ?: if (fees == null) previous?.fees else null
                val resolvedTaxes = taxes?.trim()?.takeIf(String::isNotBlank)
                    ?: if (taxes == null) previous?.taxes else null
                val draft = DraftTransactionEntity(
                    id = previous?.id ?: java.util.UUID.randomUUID().toString(),
                    documentId = documentId,
                    assetName = assetName.trim(),
                    transactionType = normalizedType,
                    quantity = parsedQty.toPlainString(),
                    price = parsedPrice.toPlainString(),
                    netAmount = parsedAmount.toPlainString(),
                    confidence = if (previous == null) 100 else maxOf(previous.confidence, 95),
                    isAccepted = previous?.isAccepted ?: false,
                    isManual = true,
                    tradeDate = resolvedTradeDate,
                    assetClass = resolvedAssetClass,
                    broker = resolvedBroker,
                    isin = resolvedIsin,
                    ticker = previous?.ticker,
                    sourcePage = previous?.sourcePage,
                    currency = resolvedCurrency,
                    boundingBoxJson = previous?.boundingBoxJson,
                    splitRatioOrAllocationFactor = resolvedFactor,
                    fees = resolvedFees,
                    taxes = resolvedTaxes,
                    transferLinkId = previous?.transferLinkId,
                    originalAcquisitionDate = previous?.originalAcquisitionDate,
                )
                if (previous == null) {
                    documentRepository.insertDraftTransaction(draft)
                } else {
                    documentRepository.updateDraftTransaction(draft)
                }

                syncCarryOverContextAfterEdit(
                    document = loadedDoc,
                    previous = previous,
                    updated = draft,
                )
            }
        }
    }

    private suspend fun syncCarryOverContextAfterEdit(
        document: DocumentEntity,
        previous: DraftTransactionEntity?,
        updated: DraftTransactionEntity,
    ) {
        val existingCtx = AiCarryOverContext.fromJson(document.carryOverContextJson) ?: AiCarryOverContext()
        val schemeChanged = previous == null ||
            !updated.assetName.equals(previous.assetName, ignoreCase = true) ||
            previous.assetName.equals(existingCtx.activeScheme, ignoreCase = true)
        val brokerChanged = updated.broker != null && updated.broker != previous?.broker

        val nextCtx = existingCtx.copy(
            activeScheme = if (schemeChanged && updated.assetName.isNotBlank()) {
                updated.assetName
            } else {
                existingCtx.activeScheme
            },
            activeIsin = updated.isin ?: existingCtx.activeIsin,
            activeBroker = if (brokerChanged) {
                updated.broker.orEmpty()
            } else {
                existingCtx.activeBroker.ifBlank { updated.broker.orEmpty() }
            },
        )
        if (nextCtx != existingCtx && !nextCtx.isEmpty()) {
            documentRepository.updateCarryOverContext(document.id, nextCtx)
        }
        if (updated.assetClass != document.assetClass &&
            (previous == null || updated.assetClass != previous.assetClass)
        ) {
            runCatching { AssetClass.valueOf(updated.assetClass.trim().uppercase()) }
                .getOrNull()
                ?.let { documentRepository.updateDocumentAssetClass(document.id, it) }
        }
    }

    fun updateDraftAssetClass(draftId: String, newAssetClass: AssetClass) {
        val draft = _drafts.value.firstOrNull { it.id == draftId } ?: return
        if (draft.assetClass == newAssetClass.name) return
        viewModelScope.launch {
            runSuspendCatching {
                documentRepository.updateDraftTransaction(draft.copy(assetClass = newAssetClass.name))
            }
        }
    }

    fun updateDraftTransactionType(draftId: String, newType: TransactionType) {
        val draft = _drafts.value.firstOrNull { it.id == draftId } ?: return
        if (draft.transactionType == newType.name) return
        viewModelScope.launch {
            runSuspendCatching {
                documentRepository.updateDraftTransaction(draft.copy(transactionType = newType.name))
            }
        }
    }

    fun deleteDraft(draftId: String) {
        viewModelScope.launch {
            runSuspendCatching {
                documentRepository.deleteDraftTransaction(draftId)
                _selectedDraftIds.value = _selectedDraftIds.value - draftId
                _rejectedDraftIds.value = _rejectedDraftIds.value - draftId
                savedStateHandle[KEY_SELECTED_DRAFT_IDS] = ArrayList(_selectedDraftIds.value)
                savedStateHandle[KEY_REJECTED_DRAFT_IDS] = ArrayList(_rejectedDraftIds.value)
            }
        }
    }

    fun updateAllDraftsAssetClass(newAssetClass: AssetClass) {
        val document = (uiState.value as? ReviewUiState.Loaded)?.document
        viewModelScope.launch {
            val currentDrafts = _drafts.value
            for (draft in currentDrafts) {
                if (draft.assetClass != newAssetClass.name) {
                    documentRepository.updateDraftTransaction(draft.copy(assetClass = newAssetClass.name))
                }
            }
            if (document != null && document.assetClass != newAssetClass.name) {
                documentRepository.updateDocumentAssetClass(document.id, newAssetClass)
                _uiState.value = ReviewUiState.Loaded(document.copy(assetClass = newAssetClass.name))
            }
        }
    }

    fun toggleDraftSelection(draftId: String) {
        _hasExplicitUserSelection.value = true
        savedStateHandle[KEY_HAS_EXPLICIT_SELECTION] = true
        val current = _selectedDraftIds.value.toMutableSet()
        val rejected = _rejectedDraftIds.value.toMutableSet()
        if (current.contains(draftId)) {
            current.remove(draftId)
        } else {
            current.add(draftId)
            rejected.remove(draftId)
        }
        _selectedDraftIds.value = current
        _rejectedDraftIds.value = rejected
        savedStateHandle[KEY_SELECTED_DRAFT_IDS] = ArrayList(current)
        savedStateHandle[KEY_REJECTED_DRAFT_IDS] = ArrayList(rejected)
        _draftReviewItems.value = _draftReviewItems.value.map {
            if (it.draft.id == draftId) {
                it.copy(isSelected = draftId in current, isRejectedAsDraft = draftId in rejected)
            } else it
        }
    }

    fun toggleRejectAsDraft(draftId: String) {
        _hasExplicitUserSelection.value = true
        savedStateHandle[KEY_HAS_EXPLICIT_SELECTION] = true
        val current = _selectedDraftIds.value.toMutableSet()
        val rejected = _rejectedDraftIds.value.toMutableSet()
        if (rejected.contains(draftId)) {
            rejected.remove(draftId)
        } else {
            rejected.add(draftId)
            current.remove(draftId)
        }
        _selectedDraftIds.value = current
        _rejectedDraftIds.value = rejected
        savedStateHandle[KEY_SELECTED_DRAFT_IDS] = ArrayList(current)
        savedStateHandle[KEY_REJECTED_DRAFT_IDS] = ArrayList(rejected)
        _draftReviewItems.value = _draftReviewItems.value.map {
            if (it.draft.id == draftId) {
                it.copy(isSelected = draftId in current, isRejectedAsDraft = draftId in rejected)
            } else it
        }
    }

    fun selectAllDrafts() {
        _hasExplicitUserSelection.value = true
        savedStateHandle[KEY_HAS_EXPLICIT_SELECTION] = true
        val allIds = _draftReviewItems.value.map { it.draft.id }.toSet()
        _selectedDraftIds.value = allIds
        _rejectedDraftIds.value = emptySet()
        savedStateHandle[KEY_SELECTED_DRAFT_IDS] = ArrayList(allIds)
        savedStateHandle[KEY_REJECTED_DRAFT_IDS] = arrayListOf<String>()
        _draftReviewItems.value = _draftReviewItems.value.map {
            it.copy(isSelected = true, isRejectedAsDraft = false)
        }
    }

    fun deselectAllDrafts() {
        _hasExplicitUserSelection.value = true
        savedStateHandle[KEY_HAS_EXPLICIT_SELECTION] = true
        _selectedDraftIds.value = emptySet()
        savedStateHandle[KEY_SELECTED_DRAFT_IDS] = arrayListOf<String>()
        _draftReviewItems.value = _draftReviewItems.value.map { it.copy(isSelected = false) }
    }

    fun skipAllDuplicates() {
        _hasExplicitUserSelection.value = true
        savedStateHandle[KEY_HAS_EXPLICIT_SELECTION] = true
        val nonDuplicates = _draftReviewItems.value.filter { !it.isDuplicate }.map { it.draft.id }.toSet()
        _selectedDraftIds.value = nonDuplicates
        savedStateHandle[KEY_SELECTED_DRAFT_IDS] = ArrayList(nonDuplicates)
        _draftReviewItems.value = _draftReviewItems.value.map {
            it.copy(isSelected = !it.isDuplicate)
        }
    }

    fun saveConfirmed(overrideDuplicates: Boolean = false) {
        if (_actionState.value == ReviewActionState.Saving ||
            _actionState.value == ReviewActionState.ProcessingAi ||
            _actionState.value == ReviewActionState.ProcessingMapping
        ) {
            return
        }
        val document = (uiState.value as? ReviewUiState.Loaded)?.document ?: return
        val documentId = document.id
        if (_drafts.value.isEmpty()) return
        val isBatchPending = document.pageCount > 0 &&
            document.processedPages in 1 until document.pageCount &&
            document.status in setOf(
                DocumentStatus.AI_PAUSED.name,
                DocumentStatus.PROCESSING.name,
                DocumentStatus.FAILED.name,
            )
        if (isBatchPending) {
            _errorMessage.value = "Finish all ${document.pageCount} pages before committing to portfolio."
            return
        }

        val currentItems = _draftReviewItems.value
        val selectedItems = currentItems.filter { it.isSelected }
        val selectedDuplicates = selectedItems.filter { it.isDuplicate }

        if (!overrideDuplicates && selectedDuplicates.isNotEmpty()) {
            _actionState.value = ReviewActionState.PromptDuplicateReview(
                duplicateCount = selectedDuplicates.size,
                totalSelectedCount = selectedItems.size,
            )
            return
        }

        if (!tryEnterActionState(ReviewActionState.Saving)) return
        viewModelScope.launch {
            runAction(ReviewActionState.Saving) {
                val selectedIds = selectedItems.map { it.draft.id }.toSet()
                val rejectedIds = currentItems.filter { it.isRejectedAsDraft }.map { it.draft.id }.toSet()
                val result = if (rejectedIds.isNotEmpty()) {
                    documentRepository.saveDraftTransactionsWithDecisions(documentId, selectedIds, rejectedIds)
                } else {
                    documentRepository.saveDraftTransactions(documentId, selectedIds)
                }
                _actionState.value = ReviewActionState.Saved(result)
            }
        }
    }

    fun confirmSkipDuplicatesAndSave() {
        skipAllDuplicates()
        saveConfirmed(overrideDuplicates = true)
    }

    fun confirmSaveAllAnyway() {
        saveConfirmed(overrideDuplicates = true)
    }

    fun dismissDuplicatePrompt() {
        if (_actionState.value is ReviewActionState.PromptDuplicateReview) {
            _actionState.value = ReviewActionState.Idle
        }
    }

    fun rollbackCompletedImport(removeFile: Boolean = false) {
        val document = (uiState.value as? ReviewUiState.Loaded)?.document ?: return
        if (document.status != DocumentStatus.COMPLETED.name) return
        if (!tryEnterActionState(ReviewActionState.Saving)) return
        viewModelScope.launch {
            try {
                val isManualDoc = document.id.startsWith("manual_") ||
                    document.fileHash.startsWith("manual_") ||
                    document.localPath.isBlank()
                val shouldRemoveDoc = removeFile || isManualDoc
                val result = documentRepository.rollbackDocumentImport(
                    documentId = document.id,
                    removeDocument = removeFile,
                )
                val message = if (shouldRemoveDoc) {
                    "Undid import and removed file: ${result.deletedTransactionCount} transaction(s) removed and ${result.recalculatedAssetCount} asset(s) updated."
                } else {
                    "Undid import: removed ${result.deletedTransactionCount} transaction(s) and recalculated ${result.recalculatedAssetCount} asset(s)."
                }
                _actionState.value = ReviewActionState.RolledBack(
                    message = message,
                    removedDocument = shouldRemoveDoc,
                )
            } catch (ce: CancellationException) {
                _actionState.value = ReviewActionState.Idle
                throw ce
            } catch (t: Throwable) {
                val msg = t.message ?: "Unable to undo import."
                _errorMessage.value = msg
                _actionState.value = ReviewActionState.Error(msg)
            }
        }
    }

    fun clearRolledBackState() {
        if (_actionState.value is ReviewActionState.RolledBack) {
            _actionState.value = ReviewActionState.Idle
        }
    }

    private suspend fun runAction(
        runningState: ReviewActionState,
        action: suspend () -> Unit,
    ) {
        _actionState.value = runningState
        try {
            action()
            if (_actionState.value == runningState) _actionState.value = ReviewActionState.Idle
        } catch (exception: CancellationException) {
            _actionState.value = ReviewActionState.Idle
            throw exception
        } catch (missingKey: MissingApiKeyException) {
            _actionState.value = ReviewActionState.MissingApiKey
        } catch (noData: NoFinancialDataException) {
            val docId = (uiState.value as? ReviewUiState.Loaded)?.document?.id
            if (docId != null) {
                documentRepository.updateDocumentStatus(docId, DocumentStatus.FAILED.name)
            }
            val message = noData.message ?: "No financial transactions found in this document."
            _errorMessage.value = message
            _actionState.value = ReviewActionState.NoFinancialData(message)
        } catch (emptyText: EmptyExtractedTextException) {
            val message = emptyText.message ?: "No text found in document."
            _errorMessage.value = message
            _actionState.value = ReviewActionState.Error(message)
        } catch (aiException: AiExtractionException) {
            val message = aiException.message ?: "AI extraction failed."
            _errorMessage.value = message
            _actionState.value = ReviewActionState.Error(message)
        } catch (throwable: Throwable) {
            val message = throwable.localizedMessage ?: throwable.message ?: "Unable to complete this action."
            _errorMessage.value = message
            _actionState.value = ReviewActionState.Error(message)
        } finally {
            if (_actionState.value == runningState) {
                _actionState.value = ReviewActionState.Idle
            }
        }
    }

    private fun isDraftFlaggedForReview(draft: DraftTransactionEntity): Boolean {
        val appClass = runCatching {
            AssetClass.valueOf(draft.assetClass.trim().uppercase())
        }.getOrDefault(AssetClass.STOCK)
        val (txType, _) = TransactionType.normalizeOrOther(draft.transactionType)
        return com.openfolio.finance.math.DraftMathValidator.isFlaggedForReview(
            confidence = draft.confidence,
            assetClass = appClass.toEngineAssetClass(),
            transactionType = txType.toEngineTransactionType(),
            quantityRaw = draft.quantity,
            priceRaw = draft.price,
            netAmountRaw = draft.netAmount,
            feesRaw = draft.fees.orEmpty(),
            taxesRaw = draft.taxes.orEmpty(),
            splitFactorRaw = draft.splitRatioOrAllocationFactor.orEmpty(),
        )
    }

    private fun tryEnterActionState(target: ReviewActionState): Boolean {
        while (true) {
            val current = _actionState.value
            if (current == ReviewActionState.Saving ||
                current == ReviewActionState.ProcessingAi ||
                current == ReviewActionState.ProcessingMapping ||
                current == ReviewActionState.LoadingMapping
            ) {
                return false
            }
            if (_actionState.compareAndSet(current, target)) return true
        }
    }

    override fun onCleared() {
        _unlockedPassword.value = null
        super.onCleared()
    }

    private companion object {
        const val KEY_DOCUMENT_ID = "documentId"
        const val KEY_SELECTED_DRAFT_IDS = "review_selected_draft_ids"
        const val KEY_REJECTED_DRAFT_IDS = "review_rejected_draft_ids"
        const val KEY_HAS_EXPLICIT_SELECTION = "review_has_explicit_selection"
        val SUPPORTED_TRANSACTION_TYPES = TransactionType.entries.map { it.name }.toSet()
        val CASH_OR_EVENT_TYPES = setOf(
            TransactionType.DIVIDEND.name,
            TransactionType.INTEREST.name,
            TransactionType.FEE.name,
            TransactionType.TAX.name,
            TransactionType.CHARGE.name,
            TransactionType.VALUATION.name,
            TransactionType.RETURN_OF_CAPITAL.name,
            TransactionType.REPAYMENT.name,
            TransactionType.SPLIT.name,
            TransactionType.BONUS.name,
            TransactionType.MERGER.name,
            TransactionType.OTHER.name,
        )
    }
}

sealed interface ReviewUiState {
    data object Loading : ReviewUiState
    data object NotFound : ReviewUiState
    data class Loaded(val document: DocumentEntity) : ReviewUiState
    data class Error(val message: String) : ReviewUiState
}

sealed interface ReviewActionState {
    data object Idle : ReviewActionState
    data object ProcessingAi : ReviewActionState
    data object MissingApiKey : ReviewActionState
    data object LoadingMapping : ReviewActionState
    data object ProcessingMapping : ReviewActionState
    data object Saving : ReviewActionState
    data class Saved(val result: SaveDraftTransactionsResult) : ReviewActionState
    data class RolledBack(val message: String, val removedDocument: Boolean) : ReviewActionState
    data class PromptDuplicateReview(val duplicateCount: Int, val totalSelectedCount: Int) : ReviewActionState
    data class NoFinancialData(val message: String = "No financial transactions found in this document.") : ReviewActionState
    data class Error(val message: String) : ReviewActionState
}

data class DraftReviewItem(
    val draft: DraftTransactionEntity,
    val isDuplicate: Boolean = false,
    val duplicateReason: String? = null,
    val isSelected: Boolean = !isDuplicate,
    val isFlagged: Boolean = false,
    val isRejectedAsDraft: Boolean = false,
)

data class CommittedDocumentTransactionItem(
    val transaction: TransactionEntity,
    val assetDisplayName: String,
    val assetClass: AssetClass,
)
