package com.openfolio.feature.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.openfolio.core.data.local.DocumentVaultAuditResult
import com.openfolio.core.data.local.VaultAuditStatus
import com.openfolio.core.data.local.entity.AssetClass
import com.openfolio.core.data.local.entity.AssetEntity
import com.openfolio.core.data.local.entity.DocumentEntity
import com.openfolio.core.data.local.entity.DocumentStatus
import com.openfolio.core.data.local.entity.TransactionType
import com.openfolio.core.data.repository.DocumentRepositoryImpl
import com.openfolio.core.ui.components.AnimatedSearchField
import com.openfolio.core.ui.components.AssetTypeSelectionBottomSheet
import com.openfolio.core.ui.components.CircleHeaderIconButton
import com.openfolio.core.ui.components.ImportOptionsBottomSheet
import com.openfolio.core.ui.components.ManualEntryBottomSheet
import com.openfolio.core.ui.components.ManualTransactionInput
import com.openfolio.core.ui.components.OpenFolioScreenHeader
import com.openfolio.core.ui.components.SectionSurfaceCard
import com.openfolio.core.ui.components.StatusPill
import com.openfolio.core.ui.components.responsiveHorizontalPadding
import com.openfolio.core.ui.components.withTabularFigures
import com.openfolio.core.ui.theme.LocalOpenFolioColors
import com.openfolio.feature.assets.toDisplayTitle
import com.openfolio.feature.home.IngestionState
import com.openfolio.feature.inbox.InboxViewModel
import com.openfolio.feature.inbox.ValuationReminderItem
import com.openfolio.feature.security.LocalAppLockSessionGuard
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.launch

private val DOCUMENT_MIME_TYPES = arrayOf(
    "application/pdf",
    "image/*",
    "text/csv",
    "text/comma-separated-values",
    "application/csv",
    "application/vnd.ms-excel",
    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
)

private enum class InboxFilter(val label: String) {
    ALL("All"),
    AWAITING_REVIEW("Awaiting Review"),
    NEEDS_ATTENTION("Needs Attention"),
    PROCESSED("Processed"),
    VAULT("Vault"),
}

@Composable
fun InboxScreen(
    viewModel: InboxViewModel,
    onDocumentClick: (String) -> Unit,
    onProcessWithAiClick: ((String) -> Unit)? = null,
    onAssetClick: ((String) -> Unit)? = null,
    compactMode: Boolean = false,
) {
    val documents by viewModel.documents.collectAsStateWithLifecycle()
    val actionMessage by viewModel.actionMessage.collectAsStateWithLifecycle()
    val ingestionState by viewModel.ingestionState.collectAsStateWithLifecycle()
    val pendingAssetClass by viewModel.pendingAssetClass.collectAsStateWithLifecycle()
    val existingAssets by viewModel.existingAssets.collectAsStateWithLifecycle()
    val valuationReminders by viewModel.valuationReminders.collectAsStateWithLifecycle()
    val auditResults by viewModel.auditResults.collectAsStateWithLifecycle()
    val isAuditingVault by viewModel.isAuditingVault.collectAsStateWithLifecycle()

    InboxScreen(
        documents = documents,
        onDocumentClick = onDocumentClick,
        onProcessWithAiClick = onProcessWithAiClick,
        onAssetClick = onAssetClick,
        valuationReminders = valuationReminders,
        onRetryClick = viewModel::retryOrResume,
        onRollbackImport = { doc -> viewModel.rollbackImport(doc.id) },
        onRollbackImportWithOption = { doc, removeFile ->
            viewModel.rollbackImport(doc.id, removeFile = removeFile)
        },
        onDeleteDocument = { doc -> viewModel.deleteDocument(doc.id) },
        actionMessage = actionMessage,
        onDismissActionMessage = viewModel::clearActionMessage,
        onImport = { uri, assetClass -> viewModel.ingestFile(uri, assetClass) },
        ingestionState = ingestionState,
        onIngestionHandled = viewModel::clearIngestionState,
        pendingAssetClass = pendingAssetClass,
        onPendingAssetClassChange = viewModel::setPendingAssetClass,
        existingAssets = existingAssets,
        onSaveManualTransactionResult = viewModel::recordManualTransactionResult,
        auditResults = auditResults,
        isAuditingVault = isAuditingVault,
        onRunVaultAudit = viewModel::runVaultAudit,
        compactMode = compactMode,
    )
}

@Composable
fun InboxScreen(
    documents: List<DocumentEntity>,
    onDocumentClick: (String) -> Unit,
    onProcessWithAiClick: ((String) -> Unit)? = null,
    onRetryClick: ((DocumentEntity) -> Unit)? = null,
    onRollbackImport: ((DocumentEntity) -> Unit)? = null,
    onRollbackImportWithOption: ((DocumentEntity, Boolean) -> Unit)? = null,
    onDeleteDocument: ((DocumentEntity) -> Unit)? = null,
    actionMessage: String? = null,
    onDismissActionMessage: () -> Unit = {},
    onImport: ((Uri, AssetClass) -> Unit)? = null,
    existingAssets: List<AssetEntity> = emptyList(),
    onSaveManualTransaction: ((String, AssetClass, TransactionType, LocalDate, BigDecimal, BigDecimal, BigDecimal, BigDecimal, BigDecimal, String?, String?, String?) -> Unit)? = null,
    onSaveManualTransactionResult: (suspend (ManualTransactionInput) -> Result<Unit>)? = null,
    ingestionState: IngestionState = IngestionState.Idle,
    onIngestionHandled: () -> Unit = {},
    pendingAssetClass: AssetClass = AssetClass.STOCK,
    onPendingAssetClassChange: ((AssetClass) -> Unit)? = null,
    onAssetClick: ((String) -> Unit)? = null,
    valuationReminders: List<ValuationReminderItem> = emptyList(),
    auditResults: Map<String, DocumentVaultAuditResult> = emptyMap(),
    isAuditingVault: Boolean = false,
    onRunVaultAudit: (() -> Unit)? = null,
    compactMode: Boolean = false,
) {
    val colors = LocalOpenFolioColors.current
    val processedCount = documents.count { it.status == DocumentStatus.COMPLETED.name }
    val failedCount = documents.count {
        it.status == DocumentStatus.FAILED.name ||
            it.status == DocumentStatus.OCR_FAILED.name ||
            it.status == DocumentStatus.AI_PAUSED.name
    }
    val pendingCount = documents.count {
        it.status != DocumentStatus.COMPLETED.name &&
            it.status != DocumentStatus.FAILED.name &&
            it.status != DocumentStatus.OCR_FAILED.name &&
            it.status != DocumentStatus.AI_PAUSED.name
    }

    var searchVisible by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var activeFilter by rememberSaveable { mutableStateOf(InboxFilter.ALL) }
    var filterMenuExpanded by rememberSaveable { mutableStateOf(false) }

    var showImportOptionsSheet by rememberSaveable { mutableStateOf(false) }
    var showAssetTypeSheet by rememberSaveable { mutableStateOf(false) }
    var showManualTransactionDialog by rememberSaveable { mutableStateOf(false) }
    var localPendingAssetClass by rememberSaveable { mutableStateOf(pendingAssetClass) }
    val resolvedPendingAssetClass = if (onPendingAssetClassChange != null) {
        pendingAssetClass
    } else {
        localPendingAssetClass
    }
    var documentToRollbackId by rememberSaveable { mutableStateOf<String?>(null) }
    var removeFileOnUndo by rememberSaveable { mutableStateOf(false) }
    val documentToRollback = documentToRollbackId?.let { targetId ->
        documents.firstOrNull { it.id == targetId }
    }
    var documentToDeleteId by rememberSaveable { mutableStateOf<String?>(null) }
    val documentToDelete = documentToDeleteId?.let { targetId ->
        documents.firstOrNull { it.id == targetId }
    }
    val snackbarHostState = remember { SnackbarHostState() }
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()

    val filteredDocuments = remember(documents, activeFilter, searchQuery) {
        documents.filter { doc ->
            val matchesFilter = when (activeFilter) {
                InboxFilter.ALL -> true
                InboxFilter.PROCESSED -> doc.status == DocumentStatus.COMPLETED.name
                InboxFilter.NEEDS_ATTENTION -> doc.status == DocumentStatus.FAILED.name ||
                    doc.status == DocumentStatus.OCR_FAILED.name ||
                    doc.status == DocumentStatus.AI_PAUSED.name
                InboxFilter.AWAITING_REVIEW -> doc.status != DocumentStatus.COMPLETED.name &&
                    doc.status != DocumentStatus.FAILED.name &&
                    doc.status != DocumentStatus.OCR_FAILED.name &&
                    doc.status != DocumentStatus.AI_PAUSED.name
                InboxFilter.VAULT -> !doc.id.startsWith("manual_") && doc.localPath.isNotBlank()
            }
            val q = searchQuery.trim()
            val matchesSearch = q.isEmpty() ||
                doc.fileName.contains(q, ignoreCase = true) ||
                doc.fileHash.contains(q, ignoreCase = true) ||
                doc.assetClass.contains(q, ignoreCase = true) ||
                doc.getAssetClassEnum().toDisplayTitle().contains(q, ignoreCase = true) ||
                doc.status.contains(q, ignoreCase = true) ||
                doc.extractionError?.contains(q, ignoreCase = true) == true ||
                doc.extractedText?.contains(q, ignoreCase = true) == true
            matchesFilter && matchesSearch
        }
    }

    LaunchedEffect(searchQuery, activeFilter) {
        if (searchQuery.isNotBlank() || activeFilter != InboxFilter.ALL) {
            listState.scrollToItem(0)
        }
    }

    LaunchedEffect(actionMessage) {
        if (!actionMessage.isNullOrBlank()) {
            snackbarHostState.showSnackbar(actionMessage)
            onDismissActionMessage()
        }
    }

    LaunchedEffect(ingestionState) {
        when (val state = ingestionState) {
            is IngestionState.Error -> {
                snackbarHostState.showSnackbar(state.message)
                onIngestionHandled()
            }
            is IngestionState.Success -> {
                // Ensure the newly imported document is visible at the top regardless of prior filter/search
                activeFilter = InboxFilter.ALL
                searchQuery = ""
                listState.animateScrollToItem(0)
                snackbarHostState.showSnackbar("Imported ${state.fileName}")
                onIngestionHandled()
            }
            IngestionState.Idle, IngestionState.Loading -> Unit
        }
    }

    val appLockSessionGuard = LocalAppLockSessionGuard.current
    val documentPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            appLockSessionGuard?.onExternalFlowCompleted()
            uri?.let { onImport?.invoke(it, resolvedPendingAssetClass) }
        },
    )

    Scaffold(
        containerColor = colors.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            OpenFolioScreenHeader(
                title = "Inbox",
                subtitle = "$pendingCount awaiting action • ${documents.size} total",
            ) {
                CircleHeaderIconButton(
                    icon = Icons.Filled.Search,
                    contentDescription = "Search documents",
                    onClick = {
                        if (searchVisible && searchQuery.isNotEmpty()) {
                            searchQuery = ""
                        }
                        searchVisible = !searchVisible
                    },
                    isActive = searchVisible || searchQuery.isNotEmpty(),
                )
                Box {
                    Surface(
                        onClick = { filterMenuExpanded = true },
                        shape = CircleShape,
                        color = if (activeFilter != InboxFilter.ALL) colors.brandSubtle else colors.surface,
                        border = BorderStroke(
                            1.dp,
                            if (activeFilter != InboxFilter.ALL) colors.brand.copy(alpha = 0.4f) else colors.border,
                        ),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = activeFilter.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (activeFilter != InboxFilter.ALL) colors.brand else colors.content,
                            )
                            Icon(
                                imageVector = Icons.Filled.KeyboardArrowDown,
                                contentDescription = "Filter Inbox",
                                tint = colors.muted,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                    DropdownMenu(
                        expanded = filterMenuExpanded,
                        onDismissRequest = { filterMenuExpanded = false },
                        modifier = Modifier.background(colors.surface),
                    ) {
                        InboxFilter.entries.forEach { filter ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = filter.label,
                                        color = if (filter == activeFilter) colors.brand else colors.content,
                                        fontWeight = if (filter == activeFilter) FontWeight.Bold else FontWeight.Normal,
                                    )
                                },
                                onClick = {
                                    activeFilter = filter
                                    filterMenuExpanded = false
                                },
                            )
                        }
                    }
                }
            }
        },
        floatingActionButton = {
            if (onImport != null || onSaveManualTransactionResult != null || onSaveManualTransaction != null) {
                ExtendedFloatingActionButton(
                    onClick = { showImportOptionsSheet = true },
                    icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                    text = { Text("Import") },
                    containerColor = colors.brand,
                    contentColor = colors.onAccent,
                    shape = RoundedCornerShape(16.dp),
                )
            }
        },
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            val horizontalPadding = responsiveHorizontalPadding(maxWidth)
            Column(modifier = Modifier.fillMaxSize()) {
                AnimatedSearchField(
                    visible = searchVisible || searchQuery.isNotEmpty(),
                    query = searchQuery,
                    onQueryChange = { searchQuery = it },
                    placeholder = "Search documents by file name, status, or class...",
                    contentPadding = PaddingValues(
                        start = horizontalPadding,
                        top = 4.dp,
                        end = horizontalPadding,
                        bottom = 10.dp,
                    ),
                    showBottomDivider = true,
                )
                if (ingestionState == IngestionState.Loading) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(colors.brandSubtle)
                            .padding(horizontal = horizontalPadding, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "Securing & importing document into your vault...",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.brand,
                        )
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth(),
                            color = colors.brand,
                            trackColor = colors.brand.copy(alpha = 0.2f),
                        )
                    }
                }
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(
                        start = horizontalPadding,
                        top = 6.dp,
                        end = horizontalPadding,
                        bottom = 104.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(if (compactMode) 8.dp else 12.dp),
                ) {

            if (valuationReminders.isNotEmpty() && searchQuery.isBlank()) {
                item(key = "inbox_valuation_reminders") {
                    ValuationRemindersBanner(
                        reminders = valuationReminders,
                        onAssetClick = onAssetClick,
                    )
                }
            }

            if (documents.isNotEmpty()) {
                if (searchQuery.isBlank()) {
                    item(key = "inbox_status_strip") {
                        InboxPipelineSummaryStrip(
                            total = documents.size,
                            processed = processedCount,
                            pending = pendingCount,
                            failed = failedCount,
                            activeFilter = activeFilter,
                            onSelectFilter = { selected ->
                                activeFilter = if (activeFilter == selected) InboxFilter.ALL else selected
                            },
                        )
                    }
                }

                item(key = "inbox_filter_chips") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        InboxFilter.entries.forEach { filter ->
                            val selected = activeFilter == filter
                            FilterChip(
                                selected = selected,
                                onClick = { activeFilter = filter },
                                label = {
                                    Text(
                                        text = filter.label,
                                        style = MaterialTheme.typography.labelMedium,
                                    )
                                },
                                leadingIcon = if (filter == InboxFilter.VAULT) {
                                    {
                                        Icon(
                                            imageVector = Icons.Filled.Lock,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                } else null,
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = colors.brandSubtle,
                                    selectedLabelColor = colors.brand,
                                    selectedLeadingIconColor = colors.brand,
                                ),
                            )
                        }
                    }
                }

                if (activeFilter == InboxFilter.VAULT) {
                    item(key = "inbox_vault_banner") {
                        VaultCryptographicAuditBanner(
                            vaultDocuments = filteredDocuments,
                            auditResults = auditResults,
                            isAuditing = isAuditingVault,
                            onRunAudit = onRunVaultAudit,
                        )
                    }
                }
            }

            if (documents.isEmpty()) {
                item(key = "inbox_empty") {
                    SectionSurfaceCard(
                        contentPadding = PaddingValues(vertical = 36.dp, horizontal = 24.dp),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(CircleShape)
                                    .background(colors.brandSubtle),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Description,
                                    contentDescription = null,
                                    tint = colors.brand,
                                    modifier = Modifier.size(28.dp),
                                )
                            }
                            Text(
                                text = "Your Document Inbox is Empty",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = colors.content,
                                textAlign = TextAlign.Center,
                            )
                            Text(
                                text = "Import broker PDFs, CAMS statements, CSVs, or add manual entries to verify provenance here.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.muted,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            } else if (filteredDocuments.isEmpty()) {
                item(key = "inbox_no_matches") {
                    SectionSurfaceCard(
                        contentPadding = PaddingValues(vertical = 28.dp, horizontal = 20.dp),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "No matching documents",
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.content,
                            )
                            Text(
                                text = "Clear the active status filter or search term to view all documents.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.muted,
                                textAlign = TextAlign.Center,
                            )
                            OutlinedButton(
                                onClick = {
                                    activeFilter = InboxFilter.ALL
                                    searchQuery = ""
                                },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, colors.brand),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.brand),
                            ) {
                                Text("Show All")
                            }
                        }
                    }
                }
            } else {
                items(filteredDocuments, key = DocumentEntity::id) { document ->
                    DocumentCard(
                        document = document,
                        compactMode = compactMode,
                        showFullDigest = activeFilter == InboxFilter.VAULT,
                        auditResult = auditResults[document.id],
                        onClick = { onDocumentClick(document.id) },
                        onProcessWithAi = { (onProcessWithAiClick ?: onDocumentClick)(document.id) },
                        onRetry = {
                            if (onRetryClick != null) {
                                onRetryClick(document)
                            } else {
                                onDocumentClick(document.id)
                            }
                        },
                        onUndoImport = if ((onRollbackImportWithOption != null || onRollbackImport != null) &&
                            document.status == DocumentStatus.COMPLETED.name
                        ) {
                            {
                                removeFileOnUndo = false
                                documentToRollbackId = document.id
                            }
                        } else {
                            null
                        },
                        onDeleteClick = if (onDeleteDocument != null &&
                            document.status != DocumentStatus.COMPLETED.name &&
                            document.status != DocumentStatus.PENDING_OCR.name &&
                            document.status != DocumentStatus.PROCESSING.name
                        ) {
                            { documentToDeleteId = document.id }
                        } else {
                            null
                        },
                    )
                }
            }
                }
            }
        }
    }

    if (showImportOptionsSheet) {
        ImportOptionsBottomSheet(
            onDismissRequest = { showImportOptionsSheet = false },
            onSelectImportStatements = {
                showImportOptionsSheet = false
                showAssetTypeSheet = true
            },
            onSelectManualEntry = {
                showImportOptionsSheet = false
                showManualTransactionDialog = true
            },
        )
    }

    if (showAssetTypeSheet) {
        AssetTypeSelectionBottomSheet(
            onDismissRequest = { showAssetTypeSheet = false },
            onSelectAssetType = { selectedClass ->
                if (onPendingAssetClassChange != null) {
                    onPendingAssetClassChange(selectedClass)
                } else {
                    localPendingAssetClass = selectedClass
                }
                showAssetTypeSheet = false
                appLockSessionGuard?.beginExternalFlow()
                documentPicker.launch(DOCUMENT_MIME_TYPES)
            },
        )
    }

    if (showManualTransactionDialog) {
        ManualEntryBottomSheet(
            existingAssets = existingAssets,
            onDismiss = { showManualTransactionDialog = false },
            onSave = { input ->
                if (onSaveManualTransactionResult != null) {
                    val result = onSaveManualTransactionResult(input)
                    if (result.isSuccess) {
                        coroutineScope.launch {
                            snackbarHostState.showSnackbar(
                                "Manual entry saved. Tap Undo on its card to revert.",
                            )
                        }
                    }
                    result
                } else if (onSaveManualTransaction != null) {
                    onSaveManualTransaction(
                        input.assetName,
                        input.assetClass,
                        input.type,
                        input.tradeDate,
                        input.quantity,
                        input.unitPrice,
                        input.netAmount,
                        input.fees,
                        input.taxes,
                        input.notes,
                        input.broker,
                        input.tickerOrIsin,
                    )
                    Result.success(Unit)
                } else {
                    Result.failure(IllegalStateException("Manual entry saving is not configured."))
                }
            },
        )
    }

    documentToRollback?.let { targetDoc ->
        val isManualDoc = targetDoc.id.startsWith("manual_") ||
            targetDoc.fileHash.startsWith("manual_") ||
            targetDoc.localPath.isBlank()
        AlertDialog(
            onDismissRequest = { documentToRollbackId = null },
            containerColor = colors.surface,
            shape = RoundedCornerShape(20.dp),
            title = {
                Text(
                    text = "Undo Import?",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.content,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Remove all transactions imported from ${targetDoc.fileName}, delete any newly created empty assets, and recalculate FIFO cost basis for remaining holdings?",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.muted,
                    )
                    if (!isManualDoc && onRollbackImportWithOption != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.surfaceSubtle)
                                .clickable { removeFileOnUndo = !removeFileOnUndo }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = removeFileOnUndo,
                                onCheckedChange = { removeFileOnUndo = it },
                                colors = CheckboxDefaults.colors(
                                    checkedColor = colors.brand,
                                    uncheckedColor = colors.muted,
                                    checkmarkColor = colors.onAccent,
                                ),
                            )
                            Text(
                                text = "Also remove file from Inbox",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.content,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (onRollbackImportWithOption != null) {
                            onRollbackImportWithOption(targetDoc, !isManualDoc && removeFileOnUndo)
                        } else {
                            onRollbackImport?.invoke(targetDoc)
                        }
                        documentToRollbackId = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.lossGlyph,
                        contentColor = colors.onAccent,
                    ),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text("Undo Import")
                }
            },
            dismissButton = {
                TextButton(onClick = { documentToRollbackId = null }) {
                    Text("Cancel", color = colors.muted)
                }
            },
        )
    }

    documentToDelete?.let { targetDoc ->
        AlertDialog(
            onDismissRequest = { documentToDeleteId = null },
            containerColor = colors.surface,
            shape = RoundedCornerShape(20.dp),
            title = {
                Text(
                    text = "Remove Document?",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.content,
                )
            },
            text = {
                Text(
                    text = "Delete ${targetDoc.fileName} and its local extracted data from Inbox? You can re-import it anytime.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.muted,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteDocument?.invoke(targetDoc)
                        documentToDeleteId = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.lossGlyph,
                        contentColor = colors.onAccent,
                    ),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text("Remove")
                }
            },
            dismissButton = {
                TextButton(onClick = { documentToDeleteId = null }) {
                    Text("Cancel", color = colors.muted)
                }
            },
        )
    }
}

@Composable
private fun InboxPipelineSummaryStrip(
    total: Int,
    processed: Int,
    pending: Int,
    failed: Int,
    activeFilter: InboxFilter,
    onSelectFilter: (InboxFilter) -> Unit,
) {
    val colors = LocalOpenFolioColors.current

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.border),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PipelineStatCell(
                label = "Total",
                count = total,
                icon = Icons.Filled.Description,
                tint = colors.brand,
                selected = activeFilter == InboxFilter.ALL,
                onClick = { onSelectFilter(InboxFilter.ALL) },
                modifier = Modifier.weight(1f),
            )
            Box(modifier = Modifier.width(1.dp).height(38.dp).background(colors.divider))
            PipelineStatCell(
                label = "Processed",
                count = processed,
                icon = Icons.Filled.CheckCircle,
                tint = colors.gainGlyph,
                selected = activeFilter == InboxFilter.PROCESSED,
                onClick = { onSelectFilter(InboxFilter.PROCESSED) },
                modifier = Modifier.weight(1f),
            )
            Box(modifier = Modifier.width(1.dp).height(38.dp).background(colors.divider))
            PipelineStatCell(
                label = "Pending",
                count = pending,
                icon = Icons.Filled.Schedule,
                tint = colors.warningGlyph,
                selected = activeFilter == InboxFilter.AWAITING_REVIEW,
                onClick = { onSelectFilter(InboxFilter.AWAITING_REVIEW) },
                modifier = Modifier.weight(1f),
            )
            Box(modifier = Modifier.width(1.dp).height(38.dp).background(colors.divider))
            PipelineStatCell(
                label = "Attention",
                count = failed,
                icon = Icons.Filled.ErrorOutline,
                tint = if (failed > 0) colors.lossGlyph else colors.muted,
                selected = activeFilter == InboxFilter.NEEDS_ATTENTION,
                onClick = { onSelectFilter(InboxFilter.NEEDS_ATTENTION) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun PipelineStatCell(
    label: String,
    count: Int,
    icon: ImageVector,
    tint: Color,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalOpenFolioColors.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) colors.brandSubtle.copy(alpha = 0.55f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold).withTabularFigures(),
            color = colors.content,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) colors.brand else colors.muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun DocumentCard(
    document: DocumentEntity,
    onClick: () -> Unit,
    onProcessWithAi: (() -> Unit)? = null,
    onRetry: (() -> Unit)? = null,
    onUndoImport: (() -> Unit)? = null,
    onDeleteClick: (() -> Unit)? = null,
    compactMode: Boolean = false,
    showFullDigest: Boolean = false,
    auditResult: DocumentVaultAuditResult? = null,
) {
    val colors = LocalOpenFolioColors.current
    val clipboard = LocalClipboardManager.current
    var copiedDigest by remember(document.id) { mutableStateOf(false) }
    val isInProgress = document.status == DocumentStatus.PENDING_OCR.name ||
        document.status == DocumentStatus.PROCESSING.name
    val isFailed = document.status == DocumentStatus.FAILED.name ||
        document.status == DocumentStatus.OCR_FAILED.name
    val isLocked = document.extractedText == DocumentRepositoryImpl.PASSWORD_PROTECTED_MARKER

    val ext = document.fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
    val (fileIcon, fileIconTint, fileIconBg) = when {
        ext in setOf("csv", "xls", "xlsx") -> Triple(Icons.Filled.TableChart, colors.infoGlyph, colors.infoSubtle)
        ext in setOf("png", "jpg", "jpeg", "webp") -> Triple(Icons.Outlined.Image, colors.warningGlyph, colors.warningSubtle)
        isLocked -> Triple(Icons.Filled.Lock, colors.lossGlyph, colors.lossSubtle)
        else -> Triple(Icons.Outlined.Description, colors.brand, colors.brandSubtle)
    }

    SectionSurfaceCard(
        cornerRadius = 18.dp,
        contentPadding = PaddingValues(if (compactMode) 12.dp else 16.dp),
        onClick = onClick,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(fileIconBg),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = fileIcon,
                        contentDescription = "Document",
                        tint = fileIconTint,
                        modifier = Modifier.size(22.dp),
                    )
                }

                Spacer(Modifier.width(12.dp))

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = document.fileName,
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.content,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 8.dp),
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            DocumentStatusBadge(status = document.status, isLocked = isLocked)
                            if (onDeleteClick != null) {
                                IconButton(
                                    onClick = onDeleteClick,
                                    modifier = Modifier.size(28.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.DeleteOutline,
                                        contentDescription = "Remove document",
                                        tint = colors.muted,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            } else {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = colors.muted,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = colors.brandSubtle,
                        ) {
                            Text(
                                text = document.getAssetClassEnum().toDisplayTitle(),
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.brand,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                        Text(
                            text = "${formatImportDate(document.importDate)} • ${formatFileSize(document.fileSize)}",
                            style = MaterialTheme.typography.bodySmall.withTabularFigures(),
                            color = colors.muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = when (auditResult?.status) {
                                VaultAuditStatus.ENCRYPTED_HASH_MISMATCH,
                                VaultAuditStatus.FILE_MISSING,
                                -> Icons.Filled.Warning
                                else -> Icons.Filled.VerifiedUser
                            },
                            contentDescription = null,
                            tint = when (auditResult?.status) {
                                VaultAuditStatus.VERIFIED_INTACT -> colors.gainGlyph
                                VaultAuditStatus.ENCRYPTED_HASH_MISMATCH,
                                VaultAuditStatus.FILE_MISSING,
                                -> colors.lossGlyph
                                else -> colors.muted
                            },
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = if (showFullDigest || auditResult != null) {
                                "SHA-256 ${document.fileHash}"
                            } else {
                                "SHA-256 ${document.fileHash.take(12)}…"
                            },
                            style = MaterialTheme.typography.labelSmall.withTabularFigures(),
                            fontFamily = FontFamily.Monospace,
                            color = colors.muted,
                            maxLines = if (showFullDigest || auditResult != null) 2 else 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(document.fileHash))
                                copiedDigest = true
                            },
                            modifier = Modifier.size(28.dp),
                        ) {
                            Icon(
                                imageVector = if (copiedDigest) Icons.Filled.CheckCircle else Icons.Filled.ContentCopy,
                                contentDescription = "Copy SHA-256 digest",
                                tint = if (copiedDigest) colors.gainGlyph else colors.brand,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }

                    if (auditResult != null) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val (label, fg, bg) = when (auditResult.status) {
                                VaultAuditStatus.VERIFIED_INTACT ->
                                    Triple("Cryptographic Audit: Verified", colors.gainGlyph, colors.gainSubtle)
                                VaultAuditStatus.ENCRYPTED_HASH_MISMATCH ->
                                    Triple("Audit: Hash Mismatch", colors.lossGlyph, colors.lossSubtle)
                                VaultAuditStatus.FILE_MISSING ->
                                    Triple("Audit: File Missing", colors.lossGlyph, colors.lossSubtle)
                                VaultAuditStatus.MANUAL_ENTRY ->
                                    Triple("Manual Ledger Entry", colors.muted, colors.surfaceSubtle)
                            }
                            StatusPill(label = label, foreground = fg, background = bg)
                            if (auditResult.isEncryptedAtRest) {
                                StatusPill(
                                    label = "AES-256",
                                    foreground = colors.brand,
                                    background = colors.brandSubtle,
                                )
                            }
                        }
                    }
                }
            }

            if (isInProgress) {
                val progressText = if (document.pageCount > 0) {
                    "Processing page ${document.processedPages} of ${document.pageCount}"
                } else {
                    "Preparing extraction..."
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = progressText,
                        style = MaterialTheme.typography.bodySmall.withTabularFigures(),
                        color = colors.brand,
                    )
                    if (document.pageCount > 0) {
                        val fraction = (document.processedPages.toFloat() / document.pageCount.coerceAtLeast(1))
                            .coerceIn(0f, 1f)
                        LinearProgressIndicator(
                            progress = { fraction },
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(CircleShape),
                            color = colors.brand,
                            trackColor = colors.brandSubtle,
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(CircleShape),
                            color = colors.brand,
                            trackColor = colors.brandSubtle,
                        )
                    }
                }
            }

            if (isFailed && !document.extractionError.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = colors.lossSubtle,
                ) {
                    Text(
                        text = document.extractionError,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.lossGlyph,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                    )
                }
            }

            DocumentCardActionRow(
                document = document,
                isFailed = isFailed,
                isLocked = isLocked,
                onClick = onClick,
                onProcessWithAi = onProcessWithAi,
                onRetry = onRetry,
                onUndoImport = onUndoImport,
            )
        }
    }
}

@Composable
private fun DocumentCardActionRow(
    document: DocumentEntity,
    isFailed: Boolean,
    isLocked: Boolean,
    onClick: () -> Unit,
    onProcessWithAi: (() -> Unit)?,
    onRetry: (() -> Unit)?,
    onUndoImport: (() -> Unit)?,
) {
    val colors = LocalOpenFolioColors.current

    when {
        document.status == DocumentStatus.OCR_COMPLETE.name -> {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = { onProcessWithAi?.invoke() ?: onClick() },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.brand,
                        contentColor = colors.onAccent,
                    ),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text("Process with AI", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                }
                OutlinedButton(
                    onClick = onClick,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, colors.border),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.content),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text("Preview", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                }
            }
        }
        document.status == DocumentStatus.READY_FOR_MAPPING.name -> {
            Button(
                onClick = onClick,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.brand,
                    contentColor = colors.onAccent,
                ),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Text("Map Columns", style = MaterialTheme.typography.labelMedium, maxLines = 1)
            }
        }
        document.status == DocumentStatus.AI_COMPLETE.name -> {
            Button(
                onClick = onClick,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.brand,
                    contentColor = colors.onAccent,
                ),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Text("Review Transactions", style = MaterialTheme.typography.labelMedium, maxLines = 1)
            }
        }
        document.status == DocumentStatus.AI_PAUSED.name -> {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = onClick,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.brand,
                        contentColor = colors.onAccent,
                    ),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = "Continue (${document.processedPages}/${document.pageCount})",
                        style = MaterialTheme.typography.labelMedium.withTabularFigures(),
                        maxLines = 1,
                    )
                }
            }
        }
        isFailed && isLocked -> {
            Button(
                onClick = onClick,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.brand,
                    contentColor = colors.onAccent,
                ),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Text("Unlock PDF", style = MaterialTheme.typography.labelMedium, maxLines = 2)
            }
        }
        isFailed && !isLocked && onRetry != null -> {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = onRetry,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.brand,
                        contentColor = colors.onAccent,
                    ),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = if (document.status == DocumentStatus.FAILED.name && document.processedPages > 0) {
                            "Resume"
                        } else {
                            "Retry"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 2,
                    )
                }
                OutlinedButton(
                    onClick = onClick,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, colors.border),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.content),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text("View", style = MaterialTheme.typography.labelMedium, maxLines = 2)
                }
            }
        }
        document.status == DocumentStatus.COMPLETED.name -> {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onClick,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, colors.border),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.content),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text("View", style = MaterialTheme.typography.labelMedium, maxLines = 2)
                }
                if (onUndoImport != null) {
                    OutlinedButton(
                        onClick = onUndoImport,
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, colors.lossGlyph.copy(alpha = 0.4f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.lossGlyph),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Text("Undo", style = MaterialTheme.typography.labelMedium, maxLines = 2)
                    }
                }
            }
        }
    }
}

@Composable
private fun ValuationRemindersBanner(
    reminders: List<ValuationReminderItem>,
    onAssetClick: ((String) -> Unit)?,
) {
    val colors = LocalOpenFolioColors.current
    SectionSurfaceCard(
        containerColor = colors.infoSubtle,
        borderColor = colors.infoGlyph.copy(alpha = 0.25f),
        contentPadding = PaddingValues(14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Schedule,
                    contentDescription = null,
                    tint = colors.infoGlyph,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = "Periodic Appraisal Check-Ins (${reminders.size})",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = colors.content,
                )
            }
            reminders.take(4).forEach { reminder ->
                val months = (reminder.daysSinceLastValuation / 30L).coerceAtLeast(1L)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.surface.copy(alpha = 0.7f))
                        .clickable(enabled = onAssetClick != null) {
                            onAssetClick?.invoke(reminder.assetId)
                        }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = reminder.displayName,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.content,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${reminder.assetClass.toDisplayTitle()} • Last updated ${months}mo ago",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.muted,
                        )
                    }
                    Text(
                        text = "Update",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = colors.brand,
                    )
                }
            }
        }
    }
}

@Composable
private fun DocumentStatusBadge(status: String, isLocked: Boolean = false) {
    val colors = LocalOpenFolioColors.current
    if (isLocked && (status == DocumentStatus.OCR_FAILED.name || status == DocumentStatus.FAILED.name)) {
        StatusPill(
            label = "Locked",
            foreground = colors.warningGlyph,
            background = colors.warningSubtle,
            leadingIcon = Icons.Filled.Lock,
        )
        return
    }
    when (status) {
        DocumentStatus.PENDING_OCR.name -> StatusPill(
            label = "Extracting",
            foreground = colors.brand,
            background = colors.brandSubtle,
        )
        DocumentStatus.PROCESSING.name -> StatusPill(
            label = "AI Running",
            foreground = colors.brand,
            background = colors.brandSubtle,
        )
        DocumentStatus.OCR_FAILED.name -> StatusPill(
            label = "OCR Failed",
            foreground = colors.lossGlyph,
            background = colors.lossSubtle,
        )
        DocumentStatus.FAILED.name -> StatusPill(
            label = "Failed",
            foreground = colors.lossGlyph,
            background = colors.lossSubtle,
        )
        DocumentStatus.OCR_COMPLETE.name -> StatusPill(
            label = "Ready for AI",
            foreground = colors.brand,
            background = colors.brandSubtle,
        )
        DocumentStatus.AI_PAUSED.name -> StatusPill(
            label = "Paused",
            foreground = colors.warningGlyph,
            background = colors.warningSubtle,
        )
        DocumentStatus.READY_FOR_MAPPING.name -> StatusPill(
            label = "Map Columns",
            foreground = colors.infoGlyph,
            background = colors.infoSubtle,
        )
        DocumentStatus.AI_COMPLETE.name -> StatusPill(
            label = "Ready Review",
            foreground = colors.brand,
            background = colors.brandSubtle,
        )
        DocumentStatus.COMPLETED.name -> StatusPill(
            label = "Processed",
            foreground = colors.gainGlyph,
            background = colors.gainSubtle,
            leadingIcon = Icons.Filled.CheckCircle,
        )
        else -> StatusPill(
            label = status.lowercase().replaceFirstChar { it.uppercase() },
            foreground = colors.muted,
            background = colors.surfaceSubtle,
        )
    }
}

@Composable
private fun VaultCryptographicAuditBanner(
    vaultDocuments: List<DocumentEntity>,
    auditResults: Map<String, DocumentVaultAuditResult>,
    isAuditing: Boolean,
    onRunAudit: (() -> Unit)?,
) {
    val colors = LocalOpenFolioColors.current
    val totalBytes = vaultDocuments.sumOf { it.fileSize.coerceAtLeast(0L) }
    val verifiedCount = vaultDocuments.count {
        auditResults[it.id]?.status == VaultAuditStatus.VERIFIED_INTACT
    }
    val issueCount = vaultDocuments.count {
        val status = auditResults[it.id]?.status
        status == VaultAuditStatus.ENCRYPTED_HASH_MISMATCH || status == VaultAuditStatus.FILE_MISSING
    }

    SectionSurfaceCard(
        containerColor = colors.brandSubtle,
        borderColor = colors.brand.copy(alpha = 0.28f),
        contentPadding = PaddingValues(14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Filled.VerifiedUser,
                        contentDescription = null,
                        tint = colors.brand,
                        modifier = Modifier.size(20.dp),
                    )
                    Column {
                        Text(
                            text = "Encrypted Documents Vault",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = colors.content,
                        )
                        Text(
                            text = "${vaultDocuments.size} AES-256 file(s) • ${formatFileSize(totalBytes)}",
                            style = MaterialTheme.typography.labelSmall.withTabularFigures(),
                            color = colors.muted,
                        )
                    }
                }
            }

            if (auditResults.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatusPill(
                        label = "$verifiedCount Verified Intact",
                        foreground = colors.gainGlyph,
                        background = colors.gainSubtle,
                    )
                    if (issueCount > 0) {
                        StatusPill(
                            label = "$issueCount Integrity Issue(s)",
                            foreground = colors.lossGlyph,
                            background = colors.lossSubtle,
                        )
                    }
                }
            } else {
                Text(
                    text = "Run a streaming SHA-256 verification pass to decrypt and confirm every source document matches its stored digest.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.muted,
                )
            }

            if (onRunAudit != null) {
                Button(
                    onClick = onRunAudit,
                    enabled = !isAuditing && vaultDocuments.isNotEmpty(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.brand,
                        contentColor = colors.onAccent,
                    ),
                ) {
                    if (isAuditing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            color = colors.onAccent,
                            strokeWidth = 2.dp,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Verifying Vault Digests...")
                    } else {
                        Icon(
                            imageVector = Icons.Filled.VerifiedUser,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Cryptographic Audit")
                    }
                }
            }
        }
    }
}

private fun formatFileSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024L * 1024 -> "${bytes / 1024} KB"
    else -> String.format(Locale.ROOT, "%.1f MB", bytes / (1024.0 * 1024.0))
}

private fun formatImportDate(epochMillis: Long): String {
    if (epochMillis <= 0L) return "Imported"
    return runCatching {
        Instant.ofEpochMilli(epochMillis)
            .atZone(ZoneId.systemDefault())
            .toLocalDate()
            .format(DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.getDefault()))
    }.getOrElse { "Imported" }
}
