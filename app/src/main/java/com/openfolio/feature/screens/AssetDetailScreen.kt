package com.openfolio.feature.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.openfolio.core.data.local.AssetDetailsCodec
import com.openfolio.core.data.local.AssetIdentifiersCodec
import com.openfolio.core.data.local.VaultAuditStatus
import com.openfolio.core.data.local.entity.AssetClass
import com.openfolio.core.data.local.entity.AssetEntity
import com.openfolio.core.data.local.entity.AssetStatus
import com.openfolio.core.data.local.entity.TransactionEntity
import com.openfolio.core.data.local.entity.TransactionStatus
import com.openfolio.core.data.local.entity.TransactionType
import com.openfolio.core.data.remote.market.AmfiSchemeQuote
import com.openfolio.core.domain.market.MarketPriceSyncUseCase
import com.openfolio.core.domain.model.SourceTrailUiState
import com.openfolio.core.ui.components.MoneyText
import com.openfolio.core.ui.components.MoneyTextStyle
import com.openfolio.core.ui.components.SectionSurfaceCard
import com.openfolio.core.ui.components.SourceTrailBottomSheet
import com.openfolio.core.ui.components.StatusPill
import com.openfolio.core.ui.components.currencySymbolFor
import com.openfolio.core.ui.components.formatCurrency
import com.openfolio.core.ui.components.formatUnitPrice
import com.openfolio.core.ui.components.withTabularFigures
import com.openfolio.core.ui.theme.LocalOpenFolioColors
import com.openfolio.core.utils.AssetNameNormalizer
import com.openfolio.core.utils.DateParser
import com.openfolio.feature.assets.AssetDetailUiState
import com.openfolio.feature.assets.AssetDetailViewModel
import com.openfolio.feature.assets.AssetLinkedDocumentItem
import com.openfolio.feature.assets.toDisplayTitle
import com.openfolio.finance.model.AssetParameters
import com.openfolio.finance.model.AssetValuationSummary
import com.openfolio.finance.model.CompoundingFrequency
import com.openfolio.finance.model.CustomValuationMode
import com.openfolio.finance.model.DayCountConvention
import com.openfolio.finance.model.DepreciationMethod
import com.openfolio.finance.model.FixedIncomeInstrumentType
import com.openfolio.finance.model.ValuationMethod
import com.openfolio.finance.model.WeightUnit
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.temporal.ChronoUnit

private val DISPLAY_DATE_FORMATTER = DateTimeFormatter.ofPattern("dd MMM yyyy")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AssetDetailScreen(
    viewModel: AssetDetailViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenDocumentPage: (String, Int?) -> Unit = { _, _ -> },
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val amfiSearchResults by viewModel.amfiSearchResults.collectAsStateWithLifecycle()
    val sourceTrailState by viewModel.sourceTrailState.collectAsStateWithLifecycle()
    val colors = LocalOpenFolioColors.current
    val snackbarHostState = remember { SnackbarHostState() }
    var showMenu by rememberSaveable { mutableStateOf(false) }
    var showDeleteAssetConfirm by rememberSaveable { mutableStateOf(false) }
    var showEditAssetDialog by rememberSaveable { mutableStateOf(false) }
    var showRenameDialog by rememberSaveable { mutableStateOf(false) }
    var showSellDialog by rememberSaveable { mutableStateOf(false) }
    var showChangeAssetClassDialog by rememberSaveable { mutableStateOf(false) }
    var showValuationDialog by rememberSaveable { mutableStateOf(false) }
    var showParametersDialog by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(uiState.isDeleted) {
        if (uiState.isDeleted) {
            onBack()
        }
    }

    LaunchedEffect(uiState.errorMessage) {
        uiState.errorMessage?.let { error ->
            snackbarHostState.showSnackbar(error)
            viewModel.clearErrorMessage()
        }
    }

    LaunchedEffect(uiState.statusMessage) {
        uiState.statusMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusMessage()
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = colors.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = uiState.asset?.displayName ?: "Asset Details",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = colors.content,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        uiState.asset?.let { asset ->
                            Text(
                                text = "${asset.assetClass.toDisplayTitle()} • ${asset.currency}",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.muted,
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = colors.content,
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { showEditAssetDialog = true }) {
                        Icon(
                            imageVector = Icons.Filled.Edit,
                            contentDescription = "Edit Asset",
                            tint = colors.content,
                        )
                    }
                    IconButton(onClick = viewModel::toggleValuesVisibility) {
                        Icon(
                            imageVector = if (uiState.showValues) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                            contentDescription = if (uiState.showValues) "Hide values" else "Show values",
                            tint = colors.content,
                        )
                    }
                    Box {
                        IconButton(onClick = { showMenu = true }) {
                            Icon(
                                imageVector = Icons.Filled.MoreVert,
                                contentDescription = "More options",
                                tint = colors.content,
                            )
                        }
                        DropdownMenu(
                            expanded = showMenu,
                            onDismissRequest = { showMenu = false },
                            modifier = Modifier.background(colors.surface),
                        ) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "Edit Details",
                                        color = colors.content,
                                    )
                                },
                                onClick = {
                                    showMenu = false
                                    showEditAssetDialog = true
                                },
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "Rename Asset",
                                        color = colors.content,
                                    )
                                },
                                onClick = {
                                    showMenu = false
                                    showRenameDialog = true
                                },
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "Update Price / Valuation",
                                        color = colors.content,
                                    )
                                },
                                onClick = {
                                    showMenu = false
                                    showValuationDialog = true
                                },
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "Configure Parameters",
                                        color = colors.content,
                                    )
                                },
                                onClick = {
                                    showMenu = false
                                    showParametersDialog = true
                                },
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "Change Asset Class",
                                        color = colors.content,
                                    )
                                },
                                onClick = {
                                    showMenu = false
                                    showChangeAssetClassDialog = true
                                },
                            )
                            if (uiState.asset != null && uiState.asset!!.totalQuantity > BigDecimal.ZERO) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = "Record Sale / Exit",
                                            color = colors.brand,
                                        )
                                    },
                                    onClick = {
                                        showMenu = false
                                        showSellDialog = true
                                    },
                                )
                            }
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "Delete Asset",
                                        color = colors.lossGlyph,
                                    )
                                },
                                onClick = {
                                    showMenu = false
                                    showDeleteAssetConfirm = true
                                },
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = colors.background,
                ),
            )
        },
    ) { innerPadding ->
        if (uiState.isLoading && uiState.asset == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(color = colors.brand)
            }
        } else {
            AssetDetailContent(
                uiState = uiState,
                onEditTransaction = viewModel::startEditTransaction,
                onDeleteTransaction = viewModel::startDeleteTransaction,
                onDeleteAsset = { showDeleteAssetConfirm = true },
                onSellClick = { showSellDialog = true },
                onUpdateValuationClick = { showValuationDialog = true },
                onRefreshQuoteClick = viewModel::refreshSingleAssetQuote,
                onSnoozeReminderClick = { viewModel.snoozeValuationReminder(90L) },
                onEditParametersClick = { showParametersDialog = true },
                onOpenAssetSourceTrail = viewModel::openAssetSourceTrail,
                onOpenTransactionSourceTrail = viewModel::openTransactionSourceTrail,
                onConfirmDraftTransaction = viewModel::confirmDraftTransaction,
                onSaveNotes = viewModel::updateAssetNotes,
                onRunDocumentsAudit = viewModel::runDocumentsAudit,
                onOpenDocumentPage = onOpenDocumentPage,
                onBack = onBack,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            )
        }

        // Sell Asset Dialog
        if (showSellDialog && uiState.asset != null) {
            SellAssetDialog(
                asset = uiState.asset!!,
                transactions = uiState.transactions,
                isSaving = uiState.isSaving,
                onDismiss = { showSellDialog = false },
                onConfirmSell = { qty, price, proceeds, date, fees, taxes ->
                    viewModel.recordSell(qty, price, proceeds, date, fees, taxes)
                },
            )
        }

        // Update Price / Valuation Dialog
        if (showValuationDialog && uiState.asset != null) {
            UpdateValuationDialog(
                asset = uiState.asset!!,
                summary = uiState.valuationSummary,
                isSaving = uiState.isSaving,
                onDismiss = { showValuationDialog = false },
                onSave = { unitPrice, totalVal, prevClose, valDate, notes ->
                    showValuationDialog = false
                    viewModel.recordValuation(unitPrice, totalVal, prevClose, valDate, notes)
                },
            )
        }

        // Configure Asset Parameters Dialog
        if (showParametersDialog && uiState.asset != null) {
            EditAssetParametersDialog(
                asset = uiState.asset!!,
                currentParams = uiState.parameters,
                isSaving = uiState.isSaving,
                onDismiss = { showParametersDialog = false },
                onSave = { params ->
                    showParametersDialog = false
                    viewModel.updateParameters(params)
                },
            )
        }

        // Change Asset Class Dialog
        if (showChangeAssetClassDialog && uiState.asset != null) {
            ChangeAssetClassDialog(
                currentClass = uiState.asset!!.assetClass,
                onDismiss = { showChangeAssetClassDialog = false },
                onConfirm = { newClass ->
                    viewModel.updateAssetClass(newClass)
                },
            )
        }

        // Edit Asset Details Dialog
        if (showEditAssetDialog && uiState.asset != null) {
            EditAssetDetailsDialog(
                asset = uiState.asset!!,
                amfiSearchResults = amfiSearchResults,
                onSearchAmfiSchemes = viewModel::searchAmfiSchemes,
                onDismiss = {
                    viewModel.clearAmfiSearchResults()
                    showEditAssetDialog = false
                },
                onSaveExtended = { newName, newTicker, newIsin, newClass, yahooSym, amfiCode, cgId ->
                    viewModel.clearAmfiSearchResults()
                    showEditAssetDialog = false
                    viewModel.updateAssetDetailsExtended(
                        displayName = newName,
                        ticker = newTicker,
                        isin = newIsin,
                        assetClass = newClass,
                        yahooSymbol = yahooSym,
                        amfiSchemeCode = amfiCode,
                        coingeckoId = cgId,
                        preserveUnspecifiedMarketIds = false,
                    )
                },
            )
        }

        // Rename Asset Dialog
        if (showRenameDialog && uiState.asset != null) {
            RenameAssetDialog(
                currentName = uiState.asset!!.displayName,
                onDismiss = { showRenameDialog = false },
                onConfirm = { newName ->
                    showRenameDialog = false
                    viewModel.updateDisplayName(newName)
                },
            )
        }

        // Edit Transaction Dialog
        uiState.editingTransaction?.let { txn ->
            EditTransactionDialog(
                transaction = txn,
                onDismiss = viewModel::dismissEditTransaction,
                onSave = viewModel::saveEditedTransaction,
            )
        }

        // Delete Transaction Confirmation Dialog
        uiState.deletingTransaction?.let { txn ->
            DeleteTransactionConfirmDialog(
                transaction = txn,
                onDismiss = viewModel::dismissDeleteTransaction,
                onConfirm = viewModel::confirmDeleteTransaction,
            )
        }

        // Delete Asset Confirmation Dialog
        if (showDeleteAssetConfirm) {
            AlertDialog(
                onDismissRequest = { showDeleteAssetConfirm = false },
                title = {
                    Text(
                        text = "Delete Asset?",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = colors.content,
                    )
                },
                text = {
                    Text(
                        text = "Are you sure you want to delete '${uiState.asset?.displayName}'? All associated transactions and lots will also be removed.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.content,
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            showDeleteAssetConfirm = false
                            viewModel.deleteAsset()
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.lossGlyph,
                            contentColor = colors.onAccent,
                        ),
                    ) {
                        Text("Delete")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showDeleteAssetConfirm = false }) {
                        Text("Cancel", color = colors.muted)
                    }
                },
                containerColor = colors.surface,
            )
        }

        sourceTrailState?.let { trailState ->
            SourceTrailBottomSheet(
                state = trailState,
                showValues = uiState.showValues,
                onDismiss = viewModel::dismissSourceTrail,
                onOpenDocumentPage = onOpenDocumentPage,
            )
        }
    }
}

private enum class AssetDetailTab(val label: String) {
    OVERVIEW("Overview"),
    TRANSACTIONS("Transactions"),
    DOCUMENTS("Documents"),
    NOTES("Notes"),
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AssetDetailContent(
    uiState: AssetDetailUiState,
    onEditTransaction: (TransactionEntity) -> Unit,
    onDeleteTransaction: (TransactionEntity) -> Unit,
    onDeleteAsset: () -> Unit,
    onSellClick: () -> Unit,
    onUpdateValuationClick: () -> Unit,
    onRefreshQuoteClick: () -> Unit,
    onSnoozeReminderClick: () -> Unit,
    onEditParametersClick: () -> Unit,
    onOpenAssetSourceTrail: () -> Unit = {},
    onOpenTransactionSourceTrail: (TransactionEntity) -> Unit = {},
    onConfirmDraftTransaction: (String) -> Unit = {},
    onSaveNotes: (String) -> Unit = {},
    onRunDocumentsAudit: () -> Unit = {},
    onOpenDocumentPage: (String, Int?) -> Unit = { _, _ -> },
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalOpenFolioColors.current
    val asset = uiState.asset
    val summary = uiState.valuationSummary
    var selectedTab by rememberSaveable { mutableStateOf(AssetDetailTab.OVERVIEW) }

    LaunchedEffect(selectedTab, uiState.documents.size) {
        if (selectedTab == AssetDetailTab.DOCUMENTS &&
            uiState.documents.any { it.auditResult == null }
        ) {
            onRunDocumentsAudit()
        }
    }

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "asset_detail_tabs") {
            val draftCount = uiState.transactions.count { it.status == TransactionStatus.DRAFT }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AssetDetailTab.entries.forEach { tab ->
                    val suffix = when (tab) {
                        AssetDetailTab.OVERVIEW -> ""
                        AssetDetailTab.TRANSACTIONS -> if (draftCount > 0) " (${uiState.transactions.size} • $draftCount draft)" else " (${uiState.transactions.size})"
                        AssetDetailTab.DOCUMENTS -> " (${uiState.documents.size})"
                        AssetDetailTab.NOTES -> if (!asset?.notes.isNullOrBlank()) " •" else ""
                    }
                    FilterChip(
                        selected = selectedTab == tab,
                        onClick = { selectedTab = tab },
                        label = {
                            Text(
                                text = "${tab.label}$suffix",
                                style = MaterialTheme.typography.labelMedium,
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = colors.brandSubtle,
                            selectedLabelColor = colors.brand,
                        ),
                    )
                }
            }
        }

        when (selectedTab) {
            AssetDetailTab.OVERVIEW -> {
                if (asset != null) {
                    item(key = "asset_summary_card") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(20.dp))
                                .combinedClickable(
                                    onClick = {},
                                    onLongClick = onOpenAssetSourceTrail,
                                ),
                        ) {
                            AssetSummaryCard(
                                asset = asset,
                                summary = summary,
                                parameters = uiState.parameters,
                                currentValue = uiState.currentValue,
                                unrealizedPnL = uiState.unrealizedPnL,
                                showValues = uiState.showValues,
                                isRefreshingQuote = uiState.isRefreshingQuote,
                                onSellClick = onSellClick,
                                onUpdateValuationClick = onUpdateValuationClick,
                                onRefreshQuoteClick = onRefreshQuoteClick,
                                onSnoozeReminderClick = onSnoozeReminderClick,
                                onEditParametersClick = onEditParametersClick,
                            )
                        }
                    }
                }

                val activeLots = summary?.lots?.filter { it.remainingQuantity > BigDecimal.ZERO }.orEmpty()
                if (activeLots.isNotEmpty() && asset != null) {
                    item(key = "fifo_lots_section") {
                        FifoLotsCard(
                            lots = activeLots,
                            currencyCode = asset.currency,
                            showValues = uiState.showValues,
                        )
                    }
                }

                if (!asset?.notes.isNullOrBlank()) {
                    item(key = "overview_notes_preview") {
                        SectionSurfaceCard(
                            containerColor = colors.surfaceSubtle,
                            cornerRadius = 14.dp,
                            onClick = { selectedTab = AssetDetailTab.NOTES },
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "Holding Notes",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = colors.brand,
                                )
                                Text(
                                    text = asset?.notes.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.content,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }

                if (uiState.transactions.isNotEmpty()) {
                    item(key = "overview_recent_header") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Recent Transactions",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = colors.content,
                            )
                            TextButton(onClick = { selectedTab = AssetDetailTab.TRANSACTIONS }) {
                                Text("View All (${uiState.transactions.size})", color = colors.brand)
                            }
                        }
                    }
                    items(
                        items = uiState.transactions.take(3),
                        key = { "overview_${it.id}" },
                    ) { txn ->
                        TransactionLedgerRow(
                            transaction = txn,
                            gainDetail = summary?.transactionGains?.get(txn.id),
                            showValues = uiState.showValues,
                            onEdit = { onEditTransaction(txn) },
                            onDelete = { onDeleteTransaction(txn) },
                            onLongClick = { onOpenTransactionSourceTrail(txn) },
                            onConfirmDraft = if (txn.status == TransactionStatus.DRAFT) {
                                { onConfirmDraftTransaction(txn.id) }
                            } else null,
                        )
                    }
                }
            }

            AssetDetailTab.TRANSACTIONS -> {
                val draftCount = uiState.transactions.count { it.status == TransactionStatus.DRAFT }
                item(key = "ledger_header") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = "Transaction History",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = colors.content,
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(colors.brandSubtle)
                                        .padding(horizontal = 8.dp, vertical = 2.dp),
                                ) {
                                    Text(
                                        text = "${uiState.transactions.size}",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = FontWeight.Bold,
                                            fontFeatureSettings = "tnum",
                                        ),
                                        color = colors.brand,
                                    )
                                }
                            }
                        }
                        if (draftCount > 0) {
                            SectionSurfaceCard(
                                containerColor = colors.warningSubtle,
                                borderColor = colors.warningGlyph.copy(alpha = 0.3f),
                                cornerRadius = 12.dp,
                                contentPadding = PaddingValues(12.dp),
                            ) {
                                Text(
                                    text = "$draftCount draft transaction(s) are excluded from cost basis and Net Worth calculations until you confirm them.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.content,
                                )
                            }
                        }
                    }
                }

                if (uiState.transactions.isEmpty()) {
                    item(key = "empty_ledger") {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = colors.surface,
                            border = androidx.compose.foundation.BorderStroke(1.dp, colors.border),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(32.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(56.dp)
                                        .clip(CircleShape)
                                        .background(colors.brandSubtle),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.History,
                                        contentDescription = null,
                                        tint = colors.brand,
                                        modifier = Modifier.size(28.dp),
                                    )
                                }

                                Text(
                                    text = "No transactions remaining",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = colors.content,
                                    textAlign = TextAlign.Center,
                                )

                                Text(
                                    text = "All historical transactions for this asset have been deleted. Holdings and cost basis are currently zero.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.muted,
                                    textAlign = TextAlign.Center,
                                )

                                Spacer(modifier = Modifier.height(4.dp))

                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    OutlinedButton(
                                        onClick = onDeleteAsset,
                                        colors = ButtonDefaults.outlinedButtonColors(
                                            contentColor = colors.lossGlyph,
                                        ),
                                        border = BorderStroke(1.dp, colors.lossGlyph),
                                    ) {
                                        Text("Delete Asset")
                                    }

                                    Button(
                                        onClick = onBack,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = colors.brand,
                                            contentColor = colors.onAccent,
                                        ),
                                    ) {
                                        Text("Back to Assets")
                                    }
                                }
                            }
                        }
                    }
                } else {
                    items(
                        items = uiState.transactions,
                        key = { it.id },
                    ) { txn ->
                        TransactionLedgerRow(
                            transaction = txn,
                            gainDetail = summary?.transactionGains?.get(txn.id),
                            showValues = uiState.showValues,
                            onEdit = { onEditTransaction(txn) },
                            onDelete = { onDeleteTransaction(txn) },
                            onLongClick = { onOpenTransactionSourceTrail(txn) },
                            onConfirmDraft = if (txn.status == TransactionStatus.DRAFT) {
                                { onConfirmDraftTransaction(txn.id) }
                            } else null,
                        )
                    }
                }
            }

            AssetDetailTab.DOCUMENTS -> {
                item(key = "asset_documents_header") {
                    SectionSurfaceCard(
                        containerColor = colors.brandSubtle,
                        borderColor = colors.brand.copy(alpha = 0.28f),
                        cornerRadius = 14.dp,
                        contentPadding = PaddingValues(14.dp),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = "Linked Vault Documents (${uiState.documents.size})",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = colors.content,
                            )
                            Text(
                                text = "Inspect the exact imported statements and SHA-256 digests backing this holding.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.muted,
                            )
                            if (uiState.documents.isNotEmpty()) {
                                Button(
                                    onClick = onRunDocumentsAudit,
                                    enabled = !uiState.isAuditingDocuments,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = colors.brand,
                                        contentColor = colors.onAccent,
                                    ),
                                ) {
                                    if (uiState.isAuditingDocuments) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            color = colors.onAccent,
                                            strokeWidth = 2.dp,
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Verifying Digests...")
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

                if (uiState.documents.isEmpty()) {
                    item(key = "asset_documents_empty") {
                        SectionSurfaceCard(cornerRadius = 14.dp) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Description,
                                    contentDescription = null,
                                    tint = colors.muted,
                                    modifier = Modifier.size(32.dp),
                                )
                                Text(
                                    text = "No linked statement documents",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = colors.content,
                                )
                                Text(
                                    text = "Transactions recorded via manual entry do not have attached source files.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.muted,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                } else {
                    items(
                        items = uiState.documents,
                        key = { "doc_${it.document.id}" },
                    ) { docItem ->
                        AssetLinkedDocumentCard(
                            item = docItem,
                            onOpenPage = { page -> onOpenDocumentPage(docItem.document.id, page) },
                        )
                    }
                }
            }

            AssetDetailTab.NOTES -> {
                item(key = "asset_notes_editor") {
                    AssetNotesEditorCard(
                        assetId = asset?.id.orEmpty(),
                        savedNotes = asset?.notes.orEmpty(),
                        isSaving = uiState.isSaving,
                        onSaveNotes = onSaveNotes,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AssetSummaryCard(
    asset: AssetEntity,
    summary: AssetValuationSummary?,
    parameters: AssetParameters,
    currentValue: BigDecimal?,
    unrealizedPnL: BigDecimal?,
    showValues: Boolean,
    isRefreshingQuote: Boolean = false,
    onSellClick: () -> Unit,
    onUpdateValuationClick: () -> Unit,
    onRefreshQuoteClick: () -> Unit = {},
    onSnoozeReminderClick: () -> Unit = {},
    onEditParametersClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalOpenFolioColors.current
    val typography = MaterialTheme.typography
    val isLiability = summary?.isLiability == true || asset.assetClass == AssetClass.LOAN || asset.assetClass == AssetClass.CREDIT_CARD
    val isFixedIncome = asset.assetClass in setOf(AssetClass.FD, AssetClass.RD, AssetClass.BOND, AssetClass.PPF, AssetClass.EPF)
    val isNonUnitized = asset.assetClass in setOf(
        AssetClass.FD, AssetClass.RD, AssetClass.PPF, AssetClass.EPF,
        AssetClass.HOUSE, AssetClass.LAND, AssetClass.VEHICLE,
        AssetClass.CASH, AssetClass.LOAN, AssetClass.CREDIT_CARD,
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .border(1.dp, colors.border, RoundedCornerShape(20.dp)),
        color = colors.surface,
        tonalElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Top: Holdings / Principal Status & Average Buy Price / Rate
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when {
                            isLiability -> "OUTSTANDING"
                            asset.assetClass == AssetClass.CASH -> "BALANCE"
                            asset.assetClass in setOf(AssetClass.HOUSE, AssetClass.LAND, AssetClass.VEHICLE) -> "EST. VALUE"
                            isNonUnitized -> "PRINCIPAL"
                            else -> "HOLDINGS"
                        },
                        style = typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                        color = colors.muted,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    val heroValue = if (!showValues) {
                        "— — —"
                    } else if (isLiability || isNonUnitized) {
                        formatCurrency(currentValue ?: asset.totalInvested, asset.currency)
                    } else {
                        "${formatQuantityDisplay(summary?.totalQuantity ?: asset.totalQuantity)} units"
                    }
                    Text(
                        text = heroValue,
                        style = typography.headlineSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum",
                        ),
                        color = colors.content,
                    )
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = when {
                            asset.assetClass == AssetClass.LOAN -> "MONTHLY EMI"
                            isFixedIncome -> "RATE P.A."
                            else -> "AVG BUY PRICE"
                        },
                        style = typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                        color = colors.muted,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    when {
                        asset.assetClass == AssetClass.FD || asset.assetClass == AssetClass.RD || asset.assetClass == AssetClass.BOND -> {
                            val rate = (parameters as? AssetParameters.FixedIncome)?.annualRatePct ?: BigDecimal.ZERO
                            Text(
                                text = "${rate.stripTrailingZeros().toPlainString()}%",
                                style = typography.titleLarge.copy(fontFeatureSettings = "tnum", fontWeight = FontWeight.SemiBold),
                                color = colors.content,
                            )
                        }
                        asset.assetClass == AssetClass.PPF || asset.assetClass == AssetClass.EPF -> {
                            val rate = (parameters as? AssetParameters.ProvidentFund)?.annualRatePct ?: BigDecimal.ZERO
                            Text(
                                text = "${rate.stripTrailingZeros().toPlainString()}%",
                                style = typography.titleLarge.copy(fontFeatureSettings = "tnum", fontWeight = FontWeight.SemiBold),
                                color = colors.content,
                            )
                        }
                        else -> {
                            Text(
                                text = if (showValues) {
                                    formatUnitPrice(summary?.averageCost ?: asset.averageCost, asset.currency)
                                } else {
                                    "— — —"
                                },
                                style = typography.titleLarge.copy(fontFeatureSettings = "tnum", fontWeight = FontWeight.SemiBold),
                                color = colors.content,
                            )
                        }
                    }
                }
            }

            // Divider
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(colors.border),
            )

            // 2x2 Core Metrics Grid
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isLiability) "SANCTIONED / DRAWN" else "TOTAL INVESTED",
                        style = typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                        color = colors.muted,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    MoneyText(
                        amount = summary?.totalInvested ?: asset.totalInvested,
                        showValues = showValues,
                        style = MoneyTextStyle.Title,
                        currencyCode = asset.currency,
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.End,
                ) {
                    Text(
                        text = when {
                            isLiability -> "INTEREST / CHARGES"
                            summary?.totalIncome != null && summary.totalIncome > BigDecimal.ZERO && (summary.realizedPnL.compareTo(BigDecimal.ZERO) == 0) -> "INCOME EARNED"
                            else -> "REALIZED P&L"
                        },
                        style = typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                        color = colors.muted,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    val rightMetricAmount = when {
                        isLiability -> summary?.totalCharges ?: BigDecimal.ZERO
                        summary?.totalIncome != null && summary.totalIncome > BigDecimal.ZERO && (summary.realizedPnL.compareTo(BigDecimal.ZERO) == 0) -> summary.totalIncome
                        else -> summary?.realizedPnL ?: asset.realizedPnL
                    }
                    RealizedPnLDisplay(
                        realizedPnL = rightMetricAmount,
                        showValues = showValues,
                        currencyCode = asset.currency,
                    )
                }
            }

            // Metric 3 & 4: Current Value, Unrealized P&L & Update Price/Valuation trigger
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = colors.surfaceSubtle,
                shape = RoundedCornerShape(12.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                        val stackMetrics = maxWidth < 360.dp
                        if (stackMetrics) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                ValuationPlaceholderBlock(
                                    title = if (isLiability) "REMAINING PRINCIPAL" else "CURRENT VALUE",
                                    amount = currentValue,
                                    currencyCode = asset.currency,
                                    showValues = showValues,
                                    fallbackText = "No price yet",
                                    badgeText = summary?.valuationMethod?.name?.replace("_", " ")
                                        ?.takeIf { summary.valuationMethod != ValuationMethod.COST_BASIS_FALLBACK },
                                    isPnL = false,
                                    alignEnd = false,
                                )
                                ValuationPlaceholderBlock(
                                    title = "UNREALIZED P&L",
                                    amount = unrealizedPnL,
                                    currencyCode = asset.currency,
                                    percent = summary?.unrealizedPnLPercent,
                                    showValues = showValues,
                                    fallbackText = "— — —",
                                    isPnL = true,
                                    alignEnd = false,
                                )
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                ValuationPlaceholderBlock(
                                    title = if (isLiability) "REMAINING PRINCIPAL" else "CURRENT VALUE",
                                    amount = currentValue,
                                    currencyCode = asset.currency,
                                    showValues = showValues,
                                    fallbackText = "No price yet",
                                    badgeText = summary?.valuationMethod?.name?.replace("_", " ")
                                        ?.takeIf { summary.valuationMethod != ValuationMethod.COST_BASIS_FALLBACK },
                                    isPnL = false,
                                    alignEnd = false,
                                    modifier = Modifier.weight(1f),
                                )
                                ValuationPlaceholderBlock(
                                    title = "UNREALIZED P&L",
                                    amount = unrealizedPnL,
                                    currencyCode = asset.currency,
                                    percent = summary?.unrealizedPnLPercent,
                                    showValues = showValues,
                                    fallbackText = "— — —",
                                    isPnL = true,
                                    alignEnd = true,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }

                    // 1D Change & Update Price / Valuation Action Row
                    val canRefreshMarketQuote = asset.assetClass in MarketPriceSyncUseCase.MARKET_SYNC_CLASSES
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val dayChangeAmt = summary?.dayChangeAmount
                        val dayChangePct = summary?.dayChangePercent
                        Column(modifier = Modifier.weight(1f)) {
                            if (showValues && dayChangeAmt != null && dayChangePct != null) {
                                val dayUp = dayChangeAmt >= BigDecimal.ZERO
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        text = "1D",
                                        style = typography.labelSmall,
                                        color = colors.muted,
                                    )
                                    Text(
                                        text = if (dayUp) "▲" else "▼",
                                        style = typography.labelSmall,
                                        color = if (dayUp) colors.gainGlyph else colors.lossGlyph,
                                    )
                                    Text(
                                        text = "${formatCurrency(dayChangeAmt.abs(), asset.currency)} (${dayChangePct.abs().setScale(2, RoundingMode.HALF_UP).toPlainString()}%)",
                                        style = typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                        color = colors.content,
                                    )
                                }
                            } else if (summary?.isPriceStale == true) {
                                val ageSuffix = summary.priceAgeHours?.let { h ->
                                    if (h < 48L) " (${h}h ago)" else " (${h / 24L}d ago)"
                                }.orEmpty()
                                Text(
                                    text = "Quote older than 24h$ageSuffix",
                                    style = typography.labelSmall,
                                    color = colors.warningGlyph,
                                )
                            } else {
                                Text(
                                    text = summary?.priceSource?.let { "Source: $it" }
                                        ?: if (asset.assetClass in setOf(
                                                AssetClass.FD, AssetClass.RD, AssetClass.BOND,
                                                AssetClass.HOUSE, AssetClass.LAND, AssetClass.VEHICLE,
                                                AssetClass.NPS, AssetClass.INSURANCE, AssetClass.OTHER,
                                            )
                                        ) {
                                            "Configure rate, term, or update valuation to compute current value"
                                        } else {
                                            "Tap Refresh or Update Price to mark to market"
                                        },
                                    style = typography.labelSmall,
                                    color = colors.muted,
                                )
                            }
                            if (summary?.isPriceStale == true && dayChangeAmt != null) {
                                Text(
                                    text = "Cached quote >24h old • Source: ${summary.priceSource ?: "MARKET"}",
                                    style = typography.labelSmall,
                                    color = colors.warningGlyph,
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            if (canRefreshMarketQuote) {
                                IconButton(
                                    onClick = onRefreshQuoteClick,
                                    enabled = !isRefreshingQuote,
                                    modifier = Modifier.size(34.dp),
                                ) {
                                    if (isRefreshingQuote) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            color = colors.brand,
                                            strokeWidth = 2.dp,
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Filled.Refresh,
                                            contentDescription = "Refresh live quote",
                                            tint = colors.brand,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }
                            TextButton(
                                onClick = onUpdateValuationClick,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            ) {
                                Text(
                                    text = "Update Valuation",
                                    style = typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = colors.brand,
                                )
                            }
                        }
                    }

                    if (summary?.needsManualValuationReminder == true) {
                        val daysAgo = summary.daysSinceLastValuation ?: 180L
                        val monthsAgo = (daysAgo / 30L).coerceAtLeast(1L)
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            color = colors.infoSubtle,
                            border = BorderStroke(1.dp, colors.infoGlyph.copy(alpha = 0.25f)),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Schedule,
                                    contentDescription = null,
                                    tint = colors.infoGlyph,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = "Last appraised ${monthsAgo}mo ago. Update current value?",
                                    style = typography.labelSmall,
                                    color = colors.content,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(
                                    onClick = onSnoozeReminderClick,
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                ) {
                                    Text("90d", style = typography.labelSmall, color = colors.muted)
                                }
                                TextButton(
                                    onClick = onUpdateValuationClick,
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                ) {
                                    Text("Update", style = typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = colors.brand)
                                }
                            }
                        }
                    }
                }
            }

            // Return, Tax & Maturity Analytics Strip
            if (summary != null) {
                val hasAnalytics = summary.xirrPercent != null ||
                    summary.cagrPercent != null ||
                    summary.stcgRealized.compareTo(BigDecimal.ZERO) != 0 ||
                    summary.ltcgRealized.compareTo(BigDecimal.ZERO) != 0 ||
                    summary.accruedInterest > BigDecimal.ZERO ||
                    summary.projectedMaturityValue != null ||
                    summary.totalIncome > BigDecimal.ZERO ||
                    summary.fxDecomposition != null
                if (hasAnalytics) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        summary.xirrPercent?.let { xirr ->
                            AnalyticsChip(
                                label = "XIRR",
                                value = if (showValues) "${xirr.setScale(1, RoundingMode.HALF_UP).toPlainString()}%" else "— —",
                            )
                        }
                        summary.cagrPercent?.let { cagr ->
                            AnalyticsChip(
                                label = "CAGR",
                                value = if (showValues) "${cagr.setScale(1, RoundingMode.HALF_UP).toPlainString()}%" else "— —",
                            )
                        }
                        if (summary.stcgRealized.compareTo(BigDecimal.ZERO) != 0) {
                            AnalyticsChip(
                                label = "STCG",
                                value = if (showValues) formatCurrency(summary.stcgRealized, asset.currency) else "— —",
                            )
                        }
                        if (summary.ltcgRealized.compareTo(BigDecimal.ZERO) != 0) {
                            AnalyticsChip(
                                label = "LTCG",
                                value = if (showValues) formatCurrency(summary.ltcgRealized, asset.currency) else "— —",
                            )
                        }
                        if (summary.totalIncome > BigDecimal.ZERO) {
                            AnalyticsChip(
                                label = "Income",
                                value = if (showValues) formatCurrency(summary.totalIncome, asset.currency) else "— —",
                            )
                        }
                        if (summary.accruedInterest > BigDecimal.ZERO) {
                            AnalyticsChip(
                                label = "Accrued Int.",
                                value = if (showValues) formatCurrency(summary.accruedInterest, asset.currency) else "— —",
                            )
                        }
                        summary.projectedMaturityValue?.let { mat ->
                            AnalyticsChip(
                                label = "Maturity Est.",
                                value = if (showValues) formatCurrency(mat, asset.currency) else "— —",
                            )
                        }
                        summary.fxDecomposition?.let { fx ->
                            AnalyticsChip(
                                label = "FX Impact",
                                value = if (showValues) formatCurrency(fx.fxGainBase, summary.currency) else "— —",
                            )
                        }
                    }
                }
            }

            // Parameters Action Link + Identifiers Summary
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val idSummary = remember(asset.identifiersJson) {
                    runCatching {
                        val obj = org.json.JSONObject(asset.identifiersJson)
                        obj.keys().asSequence().map { "$it: ${obj.getString(it)}" }.joinToString(" • ")
                    }.getOrNull().orEmpty()
                }
                val paramSummary = describeParametersShort(asset.assetClass, parameters)
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    if (idSummary.isNotBlank()) {
                        Text(
                            text = idSummary,
                            style = typography.bodySmall,
                            color = colors.muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        text = "Parameters: $paramSummary",
                        style = typography.bodySmall,
                        color = colors.muted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                TextButton(
                    onClick = onEditParametersClick,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = "Configure",
                        style = typography.labelMedium,
                        color = colors.brand,
                    )
                }
            }

            // Sell / Exit Asset Button
            if (asset.totalQuantity > BigDecimal.ZERO && !isLiability) {
                Button(
                    onClick = onSellClick,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.brand,
                        contentColor = colors.onAccent,
                    ),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text("Sell / Exit Asset")
                }
            }
        }
    }
}

@Composable
private fun AnalyticsChip(
    label: String,
    value: String,
) {
    val colors = LocalOpenFolioColors.current
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = colors.surfaceSubtle,
        border = BorderStroke(1.dp, colors.border),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = colors.muted,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum",
                ),
                color = colors.content,
            )
        }
    }
}

private fun describeParametersShort(assetClass: AssetClass, params: AssetParameters): String = when (params) {
    is AssetParameters.FixedIncome -> buildString {
        if (assetClass == AssetClass.BOND) {
            val typeLabel = if (params.instrumentType == FixedIncomeInstrumentType.SOVEREIGN_BOND) "Sov. Bond" else "Debenture"
            append("$typeLabel • ")
        }
        append("${params.annualRatePct.stripTrailingZeros().toPlainString()}% (${params.compounding.name.lowercase()})")
        params.faceValue?.takeIf { it > BigDecimal.ZERO }?.let {
            append(" • FV ${it.stripTrailingZeros().toPlainString()}")
        }
        if (params.tenureMonths > 0) append(" • ${params.tenureMonths}m")
        params.maturityDate?.let { append(" • Mat: $it") }
        if (params.autoRenew) append(" • Auto-renew")
    }
    is AssetParameters.ProvidentFund ->
        "${params.annualRatePct.stripTrailingZeros().toPlainString()}% p.a. • FY start month ${params.fiscalYearStartMonth}"
    is AssetParameters.MutualFund -> buildString {
        if (assetClass in setOf(AssetClass.NPS, AssetClass.INSURANCE)) {
            append("Expected return ${params.expectedAnnualReturnPct.stripTrailingZeros().toPlainString()}% p.a.")
        } else {
            append(if (params.isDebtOrHybrid) "Debt/Hybrid" else "Equity")
            if (params.lockInDays > 0) append(" • Lock-in ${params.lockInDays}d")
        }
    }
    is AssetParameters.SovereignGoldBond ->
        "Coupon ${params.couponRatePct}% • Mat: ${params.maturityDate ?: "8Y"}"
    is AssetParameters.RealEstate -> buildString {
        append("Ownership ${params.ownershipPct.stripTrailingZeros().toPlainString()}%")
        if (params.annualAppreciationPct > BigDecimal.ZERO) {
            append(" • Est. +${params.annualAppreciationPct.stripTrailingZeros().toPlainString()}%/yr")
        }
        val extras = params.stampDutyAndReg.add(params.improvementCapex)
        if (extras > BigDecimal.ZERO) append(" • Extras $extras")
    }
    is AssetParameters.Vehicle ->
        "${params.depreciationMethod.name.replace("_", " ")} • ${params.annualDepreciationRatePct.stripTrailingZeros().toPlainString()}%/yr"
    is AssetParameters.PreciousMetal ->
        "${params.weightUnit.name} • Purity ${params.purityFraction.stripTrailingZeros().toPlainString()}"
    is AssetParameters.Liability ->
        "${params.annualRatePct.stripTrailingZeros().toPlainString()}% • Tenure ${params.tenureMonths}m"
    is AssetParameters.Custom -> buildString {
        append(params.valuationMode.name.replace("_", " "))
        when (params.valuationMode) {
            CustomValuationMode.FIXED_INCOME -> append(" • ${params.annualRatePct.stripTrailingZeros().toPlainString()}%/yr")
            CustomValuationMode.DEPRECIATING -> append(" • -${params.depreciationRatePct.stripTrailingZeros().toPlainString()}%/yr")
            else -> Unit
        }
    }
    AssetParameters.None -> "${assetClass.toDisplayTitle()} defaults"
}

@Composable
private fun FifoLotsCard(
    lots: List<com.openfolio.finance.model.CalculatedLot>,
    currencyCode: String,
    showValues: Boolean,
) {
    val colors = LocalOpenFolioColors.current
    val today = remember { LocalDate.now() }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.border),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "Active Cost Lots (${lots.size})",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = colors.content,
            )
            lots.take(8).forEach { lot ->
                val holdingDays = ChronoUnit.DAYS.between(lot.acquiredDate, today).coerceAtLeast(0L)
                val isLocked = lot.lockedUntilDate != null && lot.lockedUntilDate!!.isAfter(today)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${lot.acquiredDate} • ${holdingDays}d held${if (isLocked) " • Locked until ${lot.lockedUntilDate}" else ""}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = colors.muted,
                        )
                        Text(
                            text = if (showValues) {
                                "${lot.remainingQuantity.stripTrailingZeros().toPlainString()} units @ ${formatUnitPrice(lot.costPerUnit, currencyCode)}"
                            } else {
                                "— — —"
                            },
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontFeatureSettings = "tnum",
                            ),
                            color = colors.content,
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = colors.brandSubtle,
                    ) {
                        Text(
                            text = if (holdingDays >= 365L) "LTCG" else "STCG",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = colors.brand,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
private fun TransactionLedgerRow(
    transaction: TransactionEntity,
    gainDetail: com.openfolio.finance.model.TransactionGainDetail? = null,
    showValues: Boolean,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    onConfirmDraft: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val colors = LocalOpenFolioColors.current
    val typography = MaterialTheme.typography
    val formattedDate = remember(transaction.tradeDate) {
        try {
            transaction.tradeDate.format(DISPLAY_DATE_FORMATTER)
        } catch (_: Exception) {
            transaction.tradeDate.toString()
        }
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(
                onClick = {},
                onLongClick = onLongClick,
            )
            .border(1.dp, colors.border, RoundedCornerShape(16.dp)),
        color = colors.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Top: Date, Type Badge, Amount
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TransactionTypeBadge(type = transaction.type)

                    if (transaction.status == TransactionStatus.DRAFT) {
                        StatusPill(
                            label = "DRAFT",
                            foreground = colors.warningGlyph,
                            background = colors.warningSubtle,
                        )
                    }

                    Text(
                        text = formattedDate,
                        style = typography.bodySmall.copy(
                            fontFeatureSettings = "tnum",
                            fontWeight = FontWeight.Medium,
                        ),
                        color = colors.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Column(horizontalAlignment = Alignment.End) {
                    MoneyText(
                        amount = transaction.netAmount,
                        showValues = showValues,
                        style = MoneyTextStyle.Title,
                        currencyCode = transaction.currency,
                    )
                    if (showValues && gainDetail != null && !gainDetail.isSelfTransfer && gainDetail.realizedGain.compareTo(BigDecimal.ZERO) != 0) {
                        val isGain = gainDetail.realizedGain >= BigDecimal.ZERO
                        val tag = if (gainDetail.ltcgGain.abs() >= gainDetail.stcgGain.abs()) "LTCG" else "STCG"
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Text(
                                text = if (isGain) "▲" else "▼",
                                style = typography.labelSmall,
                                color = if (isGain) colors.gainGlyph else colors.lossGlyph,
                            )
                            Text(
                                text = "$tag ${formatCurrency(gainDetail.realizedGain.abs(), transaction.currency)}",
                                style = typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                color = colors.muted,
                            )
                        }
                    }
                }
            }

            // Middle: Quantity & Price
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val qtyStr = transaction.quantity?.let { formatQuantityDisplay(it) } ?: "—"
                val unitPriceStr = transaction.unitPrice?.let { formatUnitPrice(it, transaction.currency) } ?: "—"

                Text(
                    text = if (showValues) {
                        "$qtyStr units @ $unitPriceStr"
                    } else {
                        "— — —"
                    },
                    style = typography.bodyMedium.copy(
                        fontFeatureSettings = "tnum",
                    ),
                    color = colors.content,
                )

                val provenanceText = if (transaction.documentId != null) {
                    val conf = transaction.confidence?.let { " (${(it * 100).toInt()}%)" } ?: ""
                    "Statement$conf"
                } else {
                    "Manual"
                }
                val brokerSuffix = transaction.broker?.let { " • $it" } ?: ""
                Text(
                    text = "$provenanceText$brokerSuffix",
                    style = typography.labelSmall,
                    color = colors.muted,
                )
            }

            // Notes / Description if present
            if (!transaction.notes.isNullOrBlank() || !transaction.description.isNullOrBlank()) {
                Text(
                    text = transaction.notes ?: transaction.description.orEmpty(),
                    style = typography.bodySmall,
                    color = colors.muted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // Divider & Action buttons
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(colors.border),
            )

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (onConfirmDraft != null) {
                    TextButton(
                        onClick = onConfirmDraft,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = "Confirm Draft",
                            tint = colors.gainGlyph,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Confirm Draft",
                            style = typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = colors.gainGlyph,
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                }
                if (onLongClick != null) {
                    TextButton(
                        onClick = onLongClick,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.History,
                            contentDescription = "Source Trail",
                            tint = colors.muted,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Source",
                            style = typography.labelMedium,
                            color = colors.muted,
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                }
                // Edit Button
                TextButton(
                    onClick = onEdit,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Edit,
                        contentDescription = "Edit",
                        tint = colors.brand,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Edit",
                        style = typography.labelMedium,
                        color = colors.brand,
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                // Delete Button
                TextButton(
                    onClick = onDelete,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Delete,
                        contentDescription = "Delete",
                        tint = colors.lossGlyph,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Delete",
                        style = typography.labelMedium,
                        color = colors.lossGlyph,
                    )
                }
            }
        }
    }
}

private data class DocAuditBadge(
    val label: String,
    val foreground: androidx.compose.ui.graphics.Color,
    val background: androidx.compose.ui.graphics.Color,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AssetLinkedDocumentCard(
    item: AssetLinkedDocumentItem,
    onOpenPage: (Int?) -> Unit,
) {
    val colors = LocalOpenFolioColors.current
    val clipboard = LocalClipboardManager.current
    var copiedHash by remember(item.document.id) { mutableStateOf(false) }
    val doc = item.document
    val isPhysical = !doc.id.startsWith("manual_") && doc.localPath.isNotBlank()
    val defaultPage = item.matchedPages.firstOrNull() ?: 1.takeIf { isPhysical }
    val badge = when (item.auditResult?.status) {
        VaultAuditStatus.VERIFIED_INTACT -> DocAuditBadge(
            label = "Verified Intact",
            foreground = colors.gainGlyph,
            background = colors.gainSubtle,
            icon = Icons.Filled.VerifiedUser,
        )
        VaultAuditStatus.ENCRYPTED_HASH_MISMATCH -> DocAuditBadge(
            label = "Hash Mismatch",
            foreground = colors.lossGlyph,
            background = colors.lossSubtle,
            icon = Icons.Filled.Warning,
        )
        VaultAuditStatus.FILE_MISSING -> DocAuditBadge(
            label = "File Missing",
            foreground = colors.lossGlyph,
            background = colors.lossSubtle,
            icon = Icons.Filled.Warning,
        )
        VaultAuditStatus.MANUAL_ENTRY -> DocAuditBadge(
            label = "Manual Ledger",
            foreground = colors.muted,
            background = colors.surfaceSubtle,
            icon = Icons.Filled.Description,
        )
        null -> DocAuditBadge(
            label = "${item.linkedTransactionCount} txn",
            foreground = colors.brand,
            background = colors.brandSubtle,
            icon = Icons.Filled.CheckCircle,
        )
    }

    SectionSurfaceCard(cornerRadius = 16.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = doc.fileName,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = colors.content,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                )
                StatusPill(
                    label = badge.label,
                    foreground = badge.foreground,
                    background = badge.background,
                    leadingIcon = badge.icon,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "SHA-256: ${doc.fileHash}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace).withTabularFigures(),
                    color = colors.muted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(doc.fileHash))
                        copiedHash = true
                    },
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = if (copiedHash) Icons.Filled.CheckCircle else Icons.Filled.ContentCopy,
                        contentDescription = "Copy SHA-256",
                        tint = if (copiedHash) colors.gainGlyph else colors.brand,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }

            if (isPhysical) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (item.auditResult?.isEncryptedAtRest == true) {
                        StatusPill(
                            label = "AES-256",
                            foreground = colors.brand,
                            background = colors.brandSubtle,
                            leadingIcon = Icons.Filled.Lock,
                        )
                    }
                    item.matchedPages.forEach { page ->
                        OutlinedButton(
                            onClick = { onOpenPage(page) },
                            modifier = Modifier.defaultMinSize(minHeight = 40.dp),
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Text("Open Page $page")
                        }
                    }
                    if (item.matchedPages.isEmpty()) {
                        OutlinedButton(
                            onClick = { onOpenPage(defaultPage) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Open in Viewer")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AssetNotesEditorCard(
    assetId: String,
    savedNotes: String,
    isSaving: Boolean,
    onSaveNotes: (String) -> Unit,
) {
    val colors = LocalOpenFolioColors.current
    var draftNotes by remember(assetId, savedNotes) { mutableStateOf(savedNotes) }
    val isDirty = draftNotes.trim() != savedNotes.trim()

    SectionSurfaceCard(cornerRadius = 16.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Holding Notes & Investment Thesis",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = colors.content,
                )
                if (isDirty) {
                    StatusPill(
                        label = "Unsaved",
                        foreground = colors.warningGlyph,
                        background = colors.warningSubtle,
                    )
                }
            }

            OutlinedTextField(
                value = draftNotes,
                onValueChange = { draftNotes = it },
                label = { Text("Notes (stored encrypted locally)") },
                placeholder = { Text("Add conviction notes, target exit, tax harvesting reminders...") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 6,
                maxLines = 14,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = colors.brand,
                    unfocusedBorderColor = colors.border,
                    focusedTextColor = colors.content,
                    unfocusedTextColor = colors.content,
                ),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (draftNotes.isNotBlank()) {
                    OutlinedButton(
                        onClick = { draftNotes = "" },
                        enabled = !isSaving,
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text("Clear")
                    }
                }
                Button(
                    onClick = { onSaveNotes(draftNotes) },
                    enabled = isDirty && !isSaving,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.brand,
                        contentColor = colors.onAccent,
                    ),
                ) {
                    Text(if (isSaving) "Saving..." else "Save Notes")
                }
            }
        }
    }
}

@Composable
private fun TransactionTypeBadge(type: TransactionType) {
    val colors = LocalOpenFolioColors.current
    val (bgColor, textColor) = when (type) {
        TransactionType.BUY, TransactionType.TRANSFER_IN, TransactionType.REINVESTMENT ->
            colors.brandSubtle to colors.brand
        TransactionType.SELL, TransactionType.TRANSFER_OUT, TransactionType.UNIT_DEDUCTION ->
            colors.border to colors.lossGlyph
        TransactionType.DIVIDEND, TransactionType.INTEREST, TransactionType.RETURN_OF_CAPITAL ->
            colors.brandSubtle to colors.gainGlyph
        TransactionType.BONUS, TransactionType.SPLIT, TransactionType.MERGER, TransactionType.VALUATION ->
            colors.surface to colors.brand
        else -> colors.border to colors.muted
    }

    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bgColor)
            .padding(horizontal = 8.dp, vertical = 2.dp),
    ) {
        Text(
            text = type.name.replace("_", " "),
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = textColor,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditTransactionDialog(
    transaction: TransactionEntity,
    onDismiss: () -> Unit,
    onSave: (TransactionEntity) -> Unit,
) {
    val colors = LocalOpenFolioColors.current
    var selectedType by rememberSaveable(transaction.id) { mutableStateOf(transaction.type) }
    var typeDropdownExpanded by rememberSaveable(transaction.id) { mutableStateOf(false) }

    var tradeDateText by rememberSaveable(transaction.id) { mutableStateOf(transaction.tradeDate.toString()) }
    var quantityText by rememberSaveable(transaction.id) { mutableStateOf(transaction.quantity?.stripTrailingZeros()?.toPlainString() ?: "") }
    var unitPriceText by rememberSaveable(transaction.id) { mutableStateOf(transaction.unitPrice?.stripTrailingZeros()?.toPlainString() ?: "") }
    var netAmountText by rememberSaveable(transaction.id) { mutableStateOf(transaction.netAmount.stripTrailingZeros().toPlainString()) }
    var feesText by rememberSaveable(transaction.id) { mutableStateOf(transaction.fees?.stripTrailingZeros()?.toPlainString() ?: "0") }
    var taxesText by rememberSaveable(transaction.id) { mutableStateOf(transaction.taxes?.stripTrailingZeros()?.toPlainString() ?: "0") }
    var brokerText by rememberSaveable(transaction.id) { mutableStateOf(transaction.broker.orEmpty()) }
    var notesText by rememberSaveable(transaction.id) { mutableStateOf(transaction.notes ?: "") }

    var errorMessage by rememberSaveable(transaction.id) { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Edit Transaction",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = colors.content,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .imePadding()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                errorMessage?.let { error ->
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.lossGlyph,
                    )
                }

                // Transaction Type Dropdown
                ExposedDropdownMenuBox(
                    expanded = typeDropdownExpanded,
                    onExpandedChange = { typeDropdownExpanded = it },
                ) {
                    OutlinedTextField(
                        value = selectedType.name,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Transaction Type") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = typeDropdownExpanded) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable, true),
                        shape = RoundedCornerShape(8.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = colors.surface,
                            unfocusedContainerColor = colors.surface,
                            focusedBorderColor = colors.brand,
                            unfocusedBorderColor = colors.border,
                            focusedTextColor = colors.content,
                            unfocusedTextColor = colors.content,
                        ),
                    )

                    ExposedDropdownMenu(
                        expanded = typeDropdownExpanded,
                        onDismissRequest = { typeDropdownExpanded = false },
                        modifier = Modifier.background(colors.surface),
                    ) {
                        TransactionType.entries.forEach { type ->
                            DropdownMenuItem(
                                text = { Text(type.name.replace("_", " "), color = colors.content) },
                                onClick = {
                                    selectedType = type
                                    typeDropdownExpanded = false
                                },
                            )
                        }
                    }
                }

                // Trade Date
                OutlinedTextField(
                    value = tradeDateText,
                    onValueChange = { tradeDateText = it },
                    label = { Text("Trade Date (YYYY-MM-DD)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = colors.surface,
                        unfocusedContainerColor = colors.surface,
                        focusedBorderColor = colors.brand,
                        unfocusedBorderColor = colors.border,
                        focusedTextColor = colors.content,
                        unfocusedTextColor = colors.content,
                    ),
                )

                // Quantity
                OutlinedTextField(
                    value = quantityText,
                    onValueChange = { newQty ->
                        quantityText = newQty
                        val qty = newQty.toBigDecimalOrNull()
                        val price = unitPriceText.toBigDecimalOrNull()
                        if (qty != null && price != null) {
                            netAmountText = qty.multiply(price).setScale(2, RoundingMode.HALF_UP).toPlainString()
                        }
                    },
                    label = { Text("Quantity") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = colors.surface,
                        unfocusedContainerColor = colors.surface,
                        focusedBorderColor = colors.brand,
                        unfocusedBorderColor = colors.border,
                        focusedTextColor = colors.content,
                        unfocusedTextColor = colors.content,
                    ),
                )

                // Unit Price
                OutlinedTextField(
                    value = unitPriceText,
                    onValueChange = { newPrice ->
                        unitPriceText = newPrice
                        val qty = quantityText.toBigDecimalOrNull()
                        val price = newPrice.toBigDecimalOrNull()
                        if (qty != null && price != null) {
                            netAmountText = qty.multiply(price).setScale(2, RoundingMode.HALF_UP).toPlainString()
                        }
                    },
                    label = { Text("Unit Price (₹)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = colors.surface,
                        unfocusedContainerColor = colors.surface,
                        focusedBorderColor = colors.brand,
                        unfocusedBorderColor = colors.border,
                        focusedTextColor = colors.content,
                        unfocusedTextColor = colors.content,
                    ),
                )

                // Net Amount
                OutlinedTextField(
                    value = netAmountText,
                    onValueChange = { netAmountText = it },
                    label = { Text("Net Total Amount (₹)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = colors.surface,
                        unfocusedContainerColor = colors.surface,
                        focusedBorderColor = colors.brand,
                        unfocusedBorderColor = colors.border,
                        focusedTextColor = colors.content,
                        unfocusedTextColor = colors.content,
                    ),
                )

                // Fees
                OutlinedTextField(
                    value = feesText,
                    onValueChange = { feesText = it },
                    label = { Text("Fees (₹)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = colors.surface,
                        unfocusedContainerColor = colors.surface,
                        focusedBorderColor = colors.brand,
                        unfocusedBorderColor = colors.border,
                        focusedTextColor = colors.content,
                        unfocusedTextColor = colors.content,
                    ),
                )

                // Taxes
                OutlinedTextField(
                    value = taxesText,
                    onValueChange = { taxesText = it },
                    label = { Text("Taxes (₹)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = colors.surface,
                        unfocusedContainerColor = colors.surface,
                        focusedBorderColor = colors.brand,
                        unfocusedBorderColor = colors.border,
                        focusedTextColor = colors.content,
                        unfocusedTextColor = colors.content,
                    ),
                )

                // Broker
                OutlinedTextField(
                    value = brokerText,
                    onValueChange = { brokerText = it },
                    label = { Text("Broker / Institution (Optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = colors.surface,
                        unfocusedContainerColor = colors.surface,
                        focusedBorderColor = colors.brand,
                        unfocusedBorderColor = colors.border,
                        focusedTextColor = colors.content,
                        unfocusedTextColor = colors.content,
                    ),
                )

                // Notes
                OutlinedTextField(
                    value = notesText,
                    onValueChange = { notesText = it },
                    label = { Text("Notes / Reference (Optional)") },
                    singleLine = false,
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = colors.surface,
                        unfocusedContainerColor = colors.surface,
                        focusedBorderColor = colors.brand,
                        unfocusedBorderColor = colors.border,
                        focusedTextColor = colors.content,
                        unfocusedTextColor = colors.content,
                    ),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val parsedDate = DateParser.parseToLocalDate(tradeDateText.trim())
                    if (parsedDate == null) {
                        errorMessage = "Invalid date format. Use YYYY-MM-DD or DD-MM-YYYY."
                        return@Button
                    }

                    val cleanQty = quantityText.trim().toBigDecimalOrNull()
                    if (cleanQty == null || cleanQty < BigDecimal.ZERO) {
                        errorMessage = "Quantity must be a positive number."
                        return@Button
                    }

                    val cleanPrice = unitPriceText.trim().toBigDecimalOrNull() ?: BigDecimal.ZERO
                    val cleanNetAmount = netAmountText.trim().toBigDecimalOrNull()
                    if (cleanNetAmount == null || cleanNetAmount < BigDecimal.ZERO) {
                        errorMessage = "Net Amount must be a positive number."
                        return@Button
                    }

                    val cleanFees = feesText.trim().toBigDecimalOrNull() ?: BigDecimal.ZERO
                    val cleanTaxes = taxesText.trim().toBigDecimalOrNull() ?: BigDecimal.ZERO

                    val updatedTxn = transaction.copy(
                        type = selectedType,
                        tradeDate = parsedDate,
                        quantity = cleanQty,
                        unitPrice = cleanPrice,
                        grossAmount = cleanQty.multiply(cleanPrice).setScale(2, RoundingMode.HALF_UP),
                        fees = cleanFees,
                        taxes = cleanTaxes,
                        netAmount = cleanNetAmount,
                        broker = brokerText.trim().ifEmpty { null },
                        notes = notesText.trim().ifEmpty { null },
                        updatedAt = System.currentTimeMillis(),
                    )
                    onSave(updatedTxn)
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.brand,
                    contentColor = colors.onAccent,
                ),
            ) {
                Text("Save Changes")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = colors.muted)
            }
        },
        containerColor = colors.surface,
    )
}

@Composable
private fun DeleteTransactionConfirmDialog(
    transaction: TransactionEntity,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val colors = LocalOpenFolioColors.current
    val formattedDate = remember(transaction.tradeDate) {
        try {
            transaction.tradeDate.format(DISPLAY_DATE_FORMATTER)
        } catch (_: Exception) {
            transaction.tradeDate.toString()
        }
    }
    val qtyStr = transaction.quantity?.let { formatQuantityDisplay(it) } ?: "0"

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Delete Transaction?",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = colors.content,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Are you sure you want to delete this ${transaction.type.name} transaction of $qtyStr units on $formattedDate?",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.content,
                )
                Text(
                    text = "The parent asset's holding quantity, total invested, average cost, and realized P&L will be automatically recalculated and synchronized.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.muted,
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.lossGlyph,
                    contentColor = colors.onAccent,
                ),
            ) {
                Text("Delete")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = colors.muted)
            }
        },
        containerColor = colors.surface,
    )
}

@Composable
private fun RenameAssetDialog(
    currentName: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    val colors = LocalOpenFolioColors.current
    var nameText by rememberSaveable(currentName) { mutableStateOf(currentName) }
    var errorMessage by rememberSaveable(currentName) { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Rename Asset",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = colors.content,
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                errorMessage?.let { error ->
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.lossGlyph,
                    )
                }
                OutlinedTextField(
                    value = nameText,
                    onValueChange = {
                        nameText = it
                        if (it.isNotBlank()) errorMessage = null
                    },
                    label = { Text("Display Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = colors.surface,
                        unfocusedContainerColor = colors.surface,
                        focusedBorderColor = colors.brand,
                        unfocusedBorderColor = colors.border,
                        focusedTextColor = colors.content,
                        unfocusedTextColor = colors.content,
                    ),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmed = nameText.trim()
                    if (trimmed.isEmpty()) {
                        errorMessage = "Asset name cannot be empty."
                        return@Button
                    }
                    onConfirm(trimmed)
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.brand,
                    contentColor = colors.onAccent,
                ),
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = colors.muted)
            }
        },
        containerColor = colors.surface,
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EditAssetDetailsDialog(
    asset: AssetEntity,
    onDismiss: () -> Unit,
    onSave: ((displayName: String, ticker: String?, isin: String?, assetClass: AssetClass) -> Unit)? = null,
    amfiSearchResults: List<AmfiSchemeQuote> = emptyList(),
    onSearchAmfiSchemes: ((String) -> Unit)? = null,
    onSaveExtended: ((displayName: String, ticker: String?, isin: String?, assetClass: AssetClass, yahooSymbol: String?, amfiSchemeCode: String?, coingeckoId: String?) -> Unit)? = null,
) {
    val colors = LocalOpenFolioColors.current
    var nameText by rememberSaveable(asset.id) { mutableStateOf(asset.displayName) }

    val decodedIds = remember(asset.identifiersJson, asset.displayName, asset.id) {
        AssetIdentifiersCodec.decode(
            identifiersJson = asset.identifiersJson,
            fallbackDisplayName = asset.displayName,
            fallbackAssetId = asset.id,
        )
    }
    var tickerText by rememberSaveable(asset.id) { mutableStateOf(decodedIds.ticker ?: "") }
    var isinText by rememberSaveable(asset.id) { mutableStateOf(decodedIds.isin ?: "") }
    var yahooSymbolText by rememberSaveable(asset.id) { mutableStateOf(decodedIds.yahooSymbol ?: "") }
    var amfiSchemeCodeText by rememberSaveable(asset.id) { mutableStateOf(decodedIds.amfiSchemeCode ?: "") }
    var amfiSearchQuery by rememberSaveable(asset.id) { mutableStateOf("") }
    var coingeckoIdText by rememberSaveable(asset.id) { mutableStateOf(decodedIds.coingeckoId ?: "") }

    var selectedClass by rememberSaveable(asset.id) { mutableStateOf(asset.assetClass) }
    val existingFixedParams = remember(asset.assetClass, asset.detailsJson) {
        AssetDetailsCodec.decode(asset.assetClass, asset.detailsJson) as? AssetParameters.FixedIncome
    }
    var showBondIdentifiers by rememberSaveable(asset.id) {
        mutableStateOf(
            existingFixedParams?.isListed == true ||
                existingFixedParams?.instrumentType == FixedIncomeInstrumentType.SOVEREIGN_BOND ||
                !decodedIds.ticker.isNullOrBlank() ||
                !decodedIds.isin.isNullOrBlank() ||
                !decodedIds.yahooSymbol.isNullOrBlank(),
        )
    }
    var classDropdownExpanded by rememberSaveable(asset.id) { mutableStateOf(false) }
    var errorMessage by rememberSaveable(asset.id) { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Edit Asset Details",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = colors.content,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                errorMessage?.let { error ->
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.lossGlyph,
                    )
                }

                // Display Name
                OutlinedTextField(
                    value = nameText,
                    onValueChange = {
                        nameText = it
                        if (it.isNotBlank()) errorMessage = null
                    },
                    label = { Text("Asset Name *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = colors.surface,
                        unfocusedContainerColor = colors.surface,
                        focusedBorderColor = colors.brand,
                        unfocusedBorderColor = colors.border,
                        focusedTextColor = colors.content,
                        unfocusedTextColor = colors.content,
                    ),
                )

                if (selectedClass == AssetClass.BOND) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Listed / Exchange-Traded Bond",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.content,
                            modifier = Modifier.weight(1f),
                        )
                        androidx.compose.material3.Switch(
                            checked = showBondIdentifiers,
                            onCheckedChange = { showBondIdentifiers = it },
                        )
                    }
                }

                val showMarketIdentifierFields = selectedClass in setOf(
                    AssetClass.STOCK,
                    AssetClass.MUTUAL_FUND,
                    AssetClass.REIT_INVIT,
                    AssetClass.ESOP_RSU,
                    AssetClass.CRYPTO,
                    AssetClass.SGB,
                ) || (selectedClass == AssetClass.BOND && showBondIdentifiers)

                if (showMarketIdentifierFields) {
                    // Ticker / Symbol
                    OutlinedTextField(
                        value = tickerText,
                        onValueChange = { tickerText = it },
                        label = { Text("Ticker / Symbol (e.g., RELIANCE, BTC)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = colors.surface,
                            unfocusedContainerColor = colors.surface,
                            focusedBorderColor = colors.brand,
                            unfocusedBorderColor = colors.border,
                            focusedTextColor = colors.content,
                            unfocusedTextColor = colors.content,
                        ),
                    )

                    // ISIN
                    OutlinedTextField(
                        value = isinText,
                        onValueChange = { isinText = it },
                        label = { Text("ISIN (e.g., INE002A01018)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = colors.surface,
                            unfocusedContainerColor = colors.surface,
                            focusedBorderColor = colors.brand,
                            unfocusedBorderColor = colors.border,
                            focusedTextColor = colors.content,
                            unfocusedTextColor = colors.content,
                        ),
                    )
                }

                // Contextual Market Quote Identifier Fields
                when {
                    selectedClass in setOf(AssetClass.STOCK, AssetClass.REIT_INVIT, AssetClass.ESOP_RSU, AssetClass.SGB) ||
                        (selectedClass == AssetClass.BOND && showBondIdentifiers) -> {
                        OutlinedTextField(
                            value = yahooSymbolText,
                            onValueChange = { yahooSymbolText = it },
                            label = { Text("Exchange / Yahoo Symbol (e.g., RELIANCE.NS, AAPL)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(8.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = colors.surface,
                                unfocusedContainerColor = colors.surface,
                                focusedBorderColor = colors.brand,
                                unfocusedBorderColor = colors.border,
                                focusedTextColor = colors.content,
                                unfocusedTextColor = colors.content,
                            ),
                        )
                    }
                    selectedClass == AssetClass.MUTUAL_FUND -> {
                        OutlinedTextField(
                            value = amfiSchemeCodeText,
                            onValueChange = { amfiSchemeCodeText = it.filter(Char::isDigit) },
                            label = { Text("AMFI Scheme Code (e.g., 122639)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(8.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = colors.surface,
                                unfocusedContainerColor = colors.surface,
                                focusedBorderColor = colors.brand,
                                unfocusedBorderColor = colors.border,
                                focusedTextColor = colors.content,
                                unfocusedTextColor = colors.content,
                            ),
                        )
                        if (onSearchAmfiSchemes != null) {
                            OutlinedTextField(
                                value = amfiSearchQuery,
                                onValueChange = {
                                    amfiSearchQuery = it
                                    onSearchAmfiSchemes(it)
                                },
                                label = { Text("Search AMFI Scheme Catalog") },
                                placeholder = { Text("Type fund name (e.g., Parag Parikh Direct)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(8.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = colors.surface,
                                    unfocusedContainerColor = colors.surface,
                                    focusedBorderColor = colors.brand,
                                    unfocusedBorderColor = colors.border,
                                    focusedTextColor = colors.content,
                                    unfocusedTextColor = colors.content,
                                ),
                            )
                            if (amfiSearchResults.isNotEmpty()) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(colors.surfaceSubtle)
                                        .padding(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    amfiSearchResults.take(5).forEach { scheme ->
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(6.dp))
                                                .clickable {
                                                    amfiSchemeCodeText = scheme.schemeCode
                                                    if (isinText.isBlank() && !scheme.isinPrimary.isNullOrBlank()) {
                                                        isinText = scheme.isinPrimary
                                                    }
                                                    amfiSearchQuery = ""
                                                }
                                                .padding(horizontal = 8.dp, vertical = 6.dp),
                                        ) {
                                            Text(
                                                text = scheme.schemeName,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = colors.content,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = "Code ${scheme.schemeCode} • NAV ₹${scheme.nav.toPlainString()} (${scheme.navDate})",
                                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                                color = colors.muted,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    selectedClass == AssetClass.CRYPTO -> {
                        OutlinedTextField(
                            value = coingeckoIdText,
                            onValueChange = { coingeckoIdText = it },
                            label = { Text("CoinGecko Coin ID (e.g., bitcoin, ethereum)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(8.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = colors.surface,
                                unfocusedContainerColor = colors.surface,
                                focusedBorderColor = colors.brand,
                                unfocusedBorderColor = colors.border,
                                focusedTextColor = colors.content,
                                unfocusedTextColor = colors.content,
                            ),
                        )
                    }
                    else -> Unit
                }

                manualIdentifierGuideForClass(selectedClass)?.let { guide ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp),
                        color = colors.brandSubtle,
                    ) {
                        Text(
                            text = guide,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.content,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }

                // Asset Class Dropdown
                ExposedDropdownMenuBox(
                    expanded = classDropdownExpanded,
                    onExpandedChange = { classDropdownExpanded = it },
                ) {
                    OutlinedTextField(
                        value = selectedClass.toDisplayTitle(),
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Asset Class") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = classDropdownExpanded) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable),
                        shape = RoundedCornerShape(8.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = colors.surface,
                            unfocusedContainerColor = colors.surface,
                            focusedBorderColor = colors.brand,
                            unfocusedBorderColor = colors.border,
                            focusedTextColor = colors.content,
                            unfocusedTextColor = colors.content,
                        ),
                    )
                    ExposedDropdownMenu(
                        expanded = classDropdownExpanded,
                        onDismissRequest = { classDropdownExpanded = false },
                        modifier = Modifier.background(colors.surface),
                    ) {
                        AssetClass.entries.forEach { assetClass ->
                            DropdownMenuItem(
                                text = { Text(assetClass.toDisplayTitle(), color = colors.content) },
                                onClick = {
                                    selectedClass = assetClass
                                    classDropdownExpanded = false
                                },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmed = nameText.trim()
                    if (trimmed.isEmpty()) {
                        errorMessage = "Asset name cannot be blank."
                        return@Button
                    }
                    val showMarketIdentifiersForSave = selectedClass in setOf(
                        AssetClass.STOCK,
                        AssetClass.MUTUAL_FUND,
                        AssetClass.REIT_INVIT,
                        AssetClass.ESOP_RSU,
                        AssetClass.CRYPTO,
                        AssetClass.SGB,
                    ) || (selectedClass == AssetClass.BOND && showBondIdentifiers)
                    val cleanIsin = if (showMarketIdentifiersForSave) {
                        isinText.trim().uppercase().takeIf(String::isNotBlank)
                    } else null
                    if (cleanIsin != null && cleanIsin.length != 12) {
                        errorMessage = "ISIN must be 12 characters (e.g., INE002A01018)."
                        return@Button
                    }
                    val cleanTicker = if (showMarketIdentifiersForSave) tickerText.trim().uppercase().takeIf(String::isNotBlank) else null
                    val cleanYahoo = if (showMarketIdentifiersForSave) yahooSymbolText.trim().uppercase().takeIf(String::isNotBlank) else null
                    val cleanAmfi = if (selectedClass == AssetClass.MUTUAL_FUND) amfiSchemeCodeText.trim().filter(Char::isDigit).takeIf(String::isNotBlank) else null
                    val cleanCg = if (selectedClass == AssetClass.CRYPTO) coingeckoIdText.trim().lowercase().takeIf(String::isNotBlank) else null
                    if (onSaveExtended != null) {
                        onSaveExtended(trimmed, cleanTicker, cleanIsin, selectedClass, cleanYahoo, cleanAmfi, cleanCg)
                    } else {
                        onSave?.invoke(trimmed, cleanTicker, cleanIsin, selectedClass)
                    }
                },
                enabled = nameText.isNotBlank(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.brand,
                    contentColor = colors.onAccent,
                ),
            ) {
                Text("Save Changes")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = colors.muted)
            }
        },
        containerColor = colors.surface,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ValuationPlaceholderBlock(
    title: String,
    amount: BigDecimal?,
    currencyCode: String = "INR",
    percent: BigDecimal? = null,
    badgeText: String? = null,
    showValues: Boolean,
    fallbackText: String,
    isPnL: Boolean,
    alignEnd: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = LocalOpenFolioColors.current
    val typography = MaterialTheme.typography

    Column(
        modifier = modifier,
        horizontalAlignment = if (alignEnd) Alignment.End else Alignment.Start,
    ) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = title,
                style = typography.labelSmall,
                color = colors.muted,
                modifier = Modifier.align(Alignment.CenterVertically),
            )
            if (amount == null || badgeText != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterVertically)
                        .clip(RoundedCornerShape(4.dp))
                        .background(colors.border)
                        .padding(horizontal = 6.dp, vertical = 1.dp),
                ) {
                    Text(
                        text = badgeText ?: "Unquoted",
                        style = typography.labelSmall.copy(fontSize = typography.labelSmall.fontSize * 0.85f),
                        color = colors.muted,
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(2.dp))
        if (amount != null) {
            if (isPnL) {
                RealizedPnLDisplay(
                    realizedPnL = amount,
                    showValues = showValues,
                    currencyCode = currencyCode,
                    percent = percent,
                )
            } else {
                MoneyText(
                    amount = amount,
                    showValues = showValues,
                    style = MoneyTextStyle.Body,
                    currencyCode = currencyCode,
                )
            }
        } else {
            Text(
                text = fallbackText,
                style = typography.bodyMedium.copy(
                    fontFeatureSettings = "tnum",
                    fontWeight = FontWeight.Medium,
                ),
                color = colors.muted,
            )
        }
    }
}

@Composable
private fun UpdateValuationDialog(
    asset: AssetEntity,
    summary: AssetValuationSummary?,
    isSaving: Boolean,
    onDismiss: () -> Unit,
    onSave: (
        unitPrice: BigDecimal?,
        totalValue: BigDecimal?,
        previousClosePrice: BigDecimal?,
        valuationDate: LocalDate,
        notes: String?,
    ) -> Unit,
) {
    val colors = LocalOpenFolioColors.current
    val hasQty = (summary?.totalQuantity ?: asset.totalQuantity) > BigDecimal.ZERO
    var isUnitMode by rememberSaveable(asset.id) { mutableStateOf(hasQty) }
    var valueText by rememberSaveable(asset.id) {
        val initial = if (isUnitMode) {
            summary?.currentUnitPrice ?: asset.currentPrice ?: asset.averageCost
        } else {
            summary?.currentValue ?: asset.totalInvested
        }
        mutableStateOf(
            initial.takeIf { it > BigDecimal.ZERO }?.stripTrailingZeros()?.toPlainString().orEmpty(),
        )
    }
    var prevCloseText by rememberSaveable(asset.id) {
        mutableStateOf(
            asset.previousClosePrice?.takeIf { it > BigDecimal.ZERO }?.stripTrailingZeros()?.toPlainString().orEmpty(),
        )
    }
    var dateText by rememberSaveable(asset.id) {
        mutableStateOf(LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE))
    }
    var notesText by rememberSaveable(asset.id) { mutableStateOf("") }

    val parsedAmount = valueText.replace(",", "").trim().toBigDecimalOrNull()
    val parsedPrevClose = prevCloseText.replace(",", "").trim().takeIf(String::isNotBlank)?.toBigDecimalOrNull()
    val parsedDate = remember(dateText) { DateParser.parseToLocalDate(dateText.trim()) }
    val currencySymbol = currencySymbolFor(asset.currency)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(
                    text = "Update Valuation",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = colors.content,
                )
                Text(
                    text = asset.displayName,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.muted,
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (hasQty) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { isUnitMode = true },
                            modifier = Modifier.weight(1f),
                            border = BorderStroke(1.dp, if (isUnitMode) colors.brand else colors.border),
                        ) {
                            Text("Per Unit Price", color = if (isUnitMode) colors.brand else colors.muted)
                        }
                        OutlinedButton(
                            onClick = { isUnitMode = false },
                            modifier = Modifier.weight(1f),
                            border = BorderStroke(1.dp, if (!isUnitMode) colors.brand else colors.border),
                        ) {
                            Text("Total Value", color = if (!isUnitMode) colors.brand else colors.muted)
                        }
                    }
                }

                OutlinedTextField(
                    value = valueText,
                    onValueChange = { valueText = it },
                    label = {
                        Text(if (isUnitMode) "Current Unit Price / NAV ($currencySymbol)" else "Current Total Value ($currencySymbol)")
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.brand,
                        unfocusedBorderColor = colors.border,
                        focusedTextColor = colors.content,
                        unfocusedTextColor = colors.content,
                    ),
                )

                if (isUnitMode) {
                    OutlinedTextField(
                        value = prevCloseText,
                        onValueChange = { prevCloseText = it },
                        label = { Text("Previous Close Price ($currencySymbol, optional)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = colors.brand,
                            unfocusedBorderColor = colors.border,
                            focusedTextColor = colors.content,
                            unfocusedTextColor = colors.content,
                        ),
                    )
                }

                OutlinedTextField(
                    value = dateText,
                    onValueChange = { dateText = it },
                    label = { Text("Valuation Date (YYYY-MM-DD)") },
                    isError = parsedDate == null,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.brand,
                        unfocusedBorderColor = colors.border,
                        focusedTextColor = colors.content,
                        unfocusedTextColor = colors.content,
                    ),
                )

                OutlinedTextField(
                    value = notesText,
                    onValueChange = { notesText = it },
                    label = { Text("Notes / Source (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.brand,
                        unfocusedBorderColor = colors.border,
                        focusedTextColor = colors.content,
                        unfocusedTextColor = colors.content,
                    ),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val amt = parsedAmount ?: return@Button
                    val d = parsedDate ?: LocalDate.now()
                    if (isUnitMode) {
                        onSave(amt, null, parsedPrevClose, d, notesText.takeIf(String::isNotBlank))
                    } else {
                        onSave(null, amt, parsedPrevClose, d, notesText.takeIf(String::isNotBlank))
                    }
                },
                enabled = !isSaving && parsedAmount != null && parsedAmount >= BigDecimal.ZERO && parsedDate != null,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.brand,
                    contentColor = colors.onAccent,
                ),
            ) {
                Text("Save Valuation")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = colors.muted)
            }
        },
        containerColor = colors.surface,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditAssetParametersDialog(
    asset: AssetEntity,
    currentParams: AssetParameters,
    isSaving: Boolean,
    onDismiss: () -> Unit,
    onSave: (AssetParameters) -> Unit,
) {
    val colors = LocalOpenFolioColors.current
    val paramFieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = colors.brand,
        unfocusedBorderColor = colors.border,
        focusedTextColor = colors.content,
        unfocusedTextColor = colors.content,
    )

    var rateText by rememberSaveable(asset.id) {
        val initial = when (currentParams) {
            is AssetParameters.FixedIncome -> currentParams.annualRatePct.stripTrailingZeros().toPlainString()
            is AssetParameters.ProvidentFund -> currentParams.annualRatePct.stripTrailingZeros().toPlainString()
            is AssetParameters.SovereignGoldBond -> currentParams.couponRatePct.stripTrailingZeros().toPlainString()
            is AssetParameters.Vehicle -> currentParams.annualDepreciationRatePct.stripTrailingZeros().toPlainString()
            is AssetParameters.Liability -> currentParams.annualRatePct.stripTrailingZeros().toPlainString()
            is AssetParameters.RealEstate -> currentParams.ownershipPct.stripTrailingZeros().toPlainString()
            is AssetParameters.PreciousMetal -> currentParams.purityFraction.stripTrailingZeros().toPlainString()
            is AssetParameters.MutualFund -> if (asset.assetClass in setOf(AssetClass.NPS, AssetClass.INSURANCE)) {
                currentParams.expectedAnnualReturnPct.stripTrailingZeros().toPlainString()
            } else {
                (currentParams.longTermHoldingDaysOverride ?: 0L).toString()
            }
            is AssetParameters.Custom -> if (currentParams.valuationMode == CustomValuationMode.DEPRECIATING) {
                currentParams.depreciationRatePct.stripTrailingZeros().toPlainString()
            } else {
                currentParams.annualRatePct.stripTrailingZeros().toPlainString()
            }
            else -> "0"
        }
        mutableStateOf(initial)
    }
    var secondaryNumberText by rememberSaveable(asset.id) {
        val initial = when (currentParams) {
            is AssetParameters.MutualFund -> currentParams.lockInDays.toString()
            is AssetParameters.Liability -> currentParams.tenureMonths.toString()
            is AssetParameters.RealEstate -> currentParams.stampDutyAndReg.stripTrailingZeros().toPlainString()
            is AssetParameters.Vehicle -> currentParams.salvageFloorPct.stripTrailingZeros().toPlainString()
            is AssetParameters.PreciousMetal -> currentParams.makingCharges.stripTrailingZeros().toPlainString()
            is AssetParameters.FixedIncome -> currentParams.tdsDeducted.stripTrailingZeros().toPlainString()
            is AssetParameters.SovereignGoldBond -> currentParams.issuePricePerGram?.stripTrailingZeros()?.toPlainString().orEmpty()
            is AssetParameters.Custom -> currentParams.salvageFloorPct.stripTrailingZeros().toPlainString()
            else -> "0"
        }
        mutableStateOf(initial)
    }
    var tertiaryNumberText by rememberSaveable(asset.id) {
        val initial = when (currentParams) {
            is AssetParameters.FixedIncome -> currentParams.tenureMonths.takeIf { it > 0 }?.toString().orEmpty()
            is AssetParameters.RealEstate -> currentParams.annualAppreciationPct.takeIf { it > BigDecimal.ZERO }?.stripTrailingZeros()?.toPlainString().orEmpty()
            is AssetParameters.Liability -> currentParams.emiAmount?.stripTrailingZeros()?.toPlainString().orEmpty()
            else -> ""
        }
        mutableStateOf(initial)
    }
    var extraCapexText by rememberSaveable(asset.id) {
        val initial = (currentParams as? AssetParameters.RealEstate)?.improvementCapex?.takeIf { it > BigDecimal.ZERO }?.stripTrailingZeros()?.toPlainString().orEmpty()
        mutableStateOf(initial)
    }
    var dateText by rememberSaveable(asset.id) {
        val initial = when (currentParams) {
            is AssetParameters.FixedIncome -> currentParams.maturityDate?.toString().orEmpty()
            is AssetParameters.SovereignGoldBond -> currentParams.maturityDate?.toString().orEmpty()
            is AssetParameters.Vehicle -> currentParams.purchaseDate?.toString().orEmpty()
            is AssetParameters.RealEstate -> currentParams.purchaseDate?.toString().orEmpty()
            is AssetParameters.Liability -> currentParams.startDate?.toString().orEmpty()
            else -> ""
        }
        mutableStateOf(initial)
    }
    var startDateText by rememberSaveable(asset.id) {
        val initial = when (currentParams) {
            is AssetParameters.FixedIncome -> currentParams.startDate?.toString().orEmpty()
            is AssetParameters.SovereignGoldBond -> currentParams.issueDate?.toString().orEmpty()
            else -> ""
        }
        mutableStateOf(initial)
    }
    var compoundingFreq by rememberSaveable(asset.id) {
        val initial = (currentParams as? AssetParameters.FixedIncome)?.compounding ?: CompoundingFrequency.QUARTERLY
        mutableStateOf(initial)
    }
    var depreciationMethod by rememberSaveable(asset.id) {
        val initial = (currentParams as? AssetParameters.Vehicle)?.depreciationMethod ?: DepreciationMethod.IDV_SLAB
        mutableStateOf(initial)
    }
    var weightUnit by rememberSaveable(asset.id) {
        val initial = (currentParams as? AssetParameters.PreciousMetal)?.weightUnit ?: WeightUnit.GRAM
        mutableStateOf(initial)
    }
    var customValuationMode by rememberSaveable(asset.id) {
        val initial = (currentParams as? AssetParameters.Custom)?.valuationMode ?: CustomValuationMode.UNIT_FIFO
        mutableStateOf(initial)
    }
    var flagValue by rememberSaveable(asset.id) {
        val initial = when (currentParams) {
            is AssetParameters.FixedIncome -> currentParams.isCumulative
            is AssetParameters.MutualFund -> currentParams.isDebtOrHybrid
            is AssetParameters.Liability -> currentParams.isRevolving
            else -> false
        }
        mutableStateOf(initial)
    }
    var autoRenewFlag by rememberSaveable(asset.id) {
        mutableStateOf((currentParams as? AssetParameters.FixedIncome)?.autoRenew == true)
    }
    var bondInstrumentType by rememberSaveable(asset.id) {
        val fi = currentParams as? AssetParameters.FixedIncome
        val defaultType = when {
            fi?.instrumentType != null -> fi.instrumentType
            asset.assetClass == AssetClass.RD -> FixedIncomeInstrumentType.RECURRING_DEPOSIT
            asset.assetClass == AssetClass.BOND -> FixedIncomeInstrumentType.CORPORATE_DEBENTURE
            else -> FixedIncomeInstrumentType.FIXED_DEPOSIT
        }
        mutableStateOf(defaultType)
    }
    var dayCountConvention by rememberSaveable(asset.id) {
        val fi = currentParams as? AssetParameters.FixedIncome
        val defaultConv = fi?.dayCountConvention ?: if (bondInstrumentType == FixedIncomeInstrumentType.SOVEREIGN_BOND) {
            DayCountConvention.THIRTY_360
        } else {
            DayCountConvention.ACTUAL_365
        }
        mutableStateOf(defaultConv)
    }
    var faceValueText by rememberSaveable(asset.id) {
        mutableStateOf(
            (currentParams as? AssetParameters.FixedIncome)?.faceValue
                ?.takeIf { it > BigDecimal.ZERO }
                ?.stripTrailingZeros()
                ?.toPlainString()
                .orEmpty(),
        )
    }
    var accruedIntPaidText by rememberSaveable(asset.id) {
        mutableStateOf(
            (currentParams as? AssetParameters.FixedIncome)?.accruedInterestPaidOnBuy
                ?.takeIf { it > BigDecimal.ZERO }
                ?.stripTrailingZeros()
                ?.toPlainString()
                .orEmpty(),
        )
    }
    var tdsRatePctText by rememberSaveable(asset.id) {
        mutableStateOf(
            (currentParams as? AssetParameters.FixedIncome)?.tdsRatePct
                ?.takeIf { it > BigDecimal.ZERO }
                ?.stripTrailingZeros()
                ?.toPlainString()
                .orEmpty(),
        )
    }
    var isBondListed by rememberSaveable(asset.id) {
        mutableStateOf((currentParams as? AssetParameters.FixedIncome)?.isListed == true)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(
                    text = "Configure Parameters",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = colors.content,
                )
                Text(
                    text = "${asset.displayName} (${asset.assetClass.toDisplayTitle()})",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.muted,
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (asset.assetClass == AssetClass.OTHER) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Valuation Model",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.muted,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            listOf(
                                CustomValuationMode.UNIT_FIFO to "Unit FIFO",
                                CustomValuationMode.MANUAL_VALUATION to "Appraisal",
                                CustomValuationMode.FIXED_INCOME to "Fixed Income %",
                                CustomValuationMode.DEPRECIATING to "Depreciating %",
                                CustomValuationMode.BALANCE_LEDGER to "Balance",
                            ).forEach { (mode, label) ->
                                FilterChip(
                                    selected = customValuationMode == mode,
                                    onClick = { customValuationMode = mode },
                                    label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = colors.brandSubtle,
                                        selectedLabelColor = colors.brand,
                                    ),
                                )
                            }
                        }
                    }
                }

                if (asset.assetClass == AssetClass.VEHICLE) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Depreciation Schedule",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.muted,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            listOf(
                                DepreciationMethod.IDV_SLAB to "IDV Slab (India)",
                                DepreciationMethod.DECLINING_BALANCE to "Declining %",
                                DepreciationMethod.STRAIGHT_LINE to "Straight Line",
                                DepreciationMethod.MANUAL_ONLY to "Manual Only",
                            ).forEach { (method, label) ->
                                FilterChip(
                                    selected = depreciationMethod == method,
                                    onClick = { depreciationMethod = method },
                                    label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = colors.brandSubtle,
                                        selectedLabelColor = colors.brand,
                                    ),
                                )
                            }
                        }
                        if (depreciationMethod == DepreciationMethod.IDV_SLAB) {
                            Text(
                                text = "IDV Slab uses standard Indian insurance retention (95% → 85% → 80% → 70% → 60% → 50%). Choose Declining % or Straight Line to apply a custom rate.",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.muted,
                            )
                        }
                    }
                }

                val primaryLabel = when (asset.assetClass) {
                    AssetClass.HOUSE, AssetClass.LAND -> "Ownership Share (%)"
                    AssetClass.VEHICLE -> "Annual Depreciation Rate (%)"
                    AssetClass.GOLD, AssetClass.COMMODITY -> "Purity Fraction (e.g., 0.916 for 22K)"
                    AssetClass.MUTUAL_FUND -> "Long-Term Threshold Override (days, 0 = auto)"
                    AssetClass.NPS, AssetClass.INSURANCE -> "Expected Annual Return / Bonus Rate (%)"
                    AssetClass.OTHER -> if (customValuationMode == CustomValuationMode.DEPRECIATING) {
                        "Annual Depreciation Rate (%)"
                    } else {
                        "Annual Interest / Growth Rate (%)"
                    }
                    else -> "Annual Interest / Coupon / Return Rate (%)"
                }
                OutlinedTextField(
                    value = rateText,
                    onValueChange = { rateText = it },
                    label = { Text(primaryLabel) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = paramFieldColors,
                )

                if (asset.assetClass in setOf(AssetClass.GOLD, AssetClass.COMMODITY)) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        listOf("24K (0.999)" to "0.999", "22K (0.916)" to "0.916", "18K (0.750)" to "0.750").forEach { (label, frac) ->
                            FilterChip(
                                selected = rateText.trim() == frac,
                                onClick = { rateText = frac },
                                label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = colors.brandSubtle,
                                    selectedLabelColor = colors.brand,
                                ),
                            )
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Weight Unit",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.muted,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            WeightUnit.entries.forEach { unit ->
                                FilterChip(
                                    selected = weightUnit == unit,
                                    onClick = { weightUnit = unit },
                                    label = {
                                        Text(
                                            text = unit.name.lowercase().replaceFirstChar(Char::titlecase),
                                            style = MaterialTheme.typography.labelSmall,
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = colors.brandSubtle,
                                        selectedLabelColor = colors.brand,
                                    ),
                                )
                            }
                        }
                    }
                }

                if (asset.assetClass !in setOf(AssetClass.NPS, AssetClass.INSURANCE, AssetClass.PPF, AssetClass.EPF, AssetClass.CASH)) {
                    val secondaryLabel = when (asset.assetClass) {
                        AssetClass.MUTUAL_FUND -> "Lock-In Days (1095 = 3Y ELSS)"
                        AssetClass.LOAN, AssetClass.CREDIT_CARD -> "Tenure (months)"
                        AssetClass.HOUSE, AssetClass.LAND -> "Stamp Duty & Registration"
                        AssetClass.VEHICLE, AssetClass.OTHER -> "Salvage Floor (%)"
                        AssetClass.GOLD, AssetClass.COMMODITY -> "Making Charges"
                        AssetClass.FD, AssetClass.RD, AssetClass.BOND -> "TDS Deducted"
                        AssetClass.SGB -> "Issue Price / Gram (optional)"
                        else -> "Additional Metric (0)"
                    }
                    OutlinedTextField(
                        value = secondaryNumberText,
                        onValueChange = { secondaryNumberText = it },
                        label = { Text(secondaryLabel) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = paramFieldColors,
                    )
                }

                if (asset.assetClass in setOf(AssetClass.FD, AssetClass.RD, AssetClass.BOND)) {
                    OutlinedTextField(
                        value = tertiaryNumberText,
                        onValueChange = { tertiaryNumberText = it.filter(Char::isDigit) },
                        label = { Text("Term / Tenure (months, optional)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = paramFieldColors,
                    )
                } else if (asset.assetClass in setOf(AssetClass.HOUSE, AssetClass.LAND)) {
                    OutlinedTextField(
                        value = tertiaryNumberText,
                        onValueChange = { tertiaryNumberText = it },
                        label = { Text("Estimated Annual Appreciation % (optional)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = paramFieldColors,
                    )
                    OutlinedTextField(
                        value = extraCapexText,
                        onValueChange = { extraCapexText = it },
                        label = { Text("Improvement / Renovation Capex (optional)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = paramFieldColors,
                    )
                } else if (asset.assetClass == AssetClass.LOAN) {
                    OutlinedTextField(
                        value = tertiaryNumberText,
                        onValueChange = { tertiaryNumberText = it },
                        label = { Text("Monthly EMI (optional)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = paramFieldColors,
                    )
                }

                val showDateField = asset.assetClass in setOf(
                    AssetClass.FD, AssetClass.RD, AssetClass.BOND, AssetClass.SGB,
                    AssetClass.VEHICLE, AssetClass.HOUSE, AssetClass.LAND, AssetClass.LOAN,
                )
                if (showDateField) {
                    val dateLabel = when (asset.assetClass) {
                        AssetClass.VEHICLE, AssetClass.HOUSE, AssetClass.LAND -> "Purchase Date (YYYY-MM-DD)"
                        AssetClass.LOAN -> "Loan Start Date (YYYY-MM-DD)"
                        else -> "Maturity Date (YYYY-MM-DD, optional)"
                    }
                    OutlinedTextField(
                        value = dateText,
                        onValueChange = { dateText = it },
                        label = { Text(dateLabel) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = paramFieldColors,
                    )
                }

                if (asset.assetClass in setOf(AssetClass.FD, AssetClass.RD, AssetClass.BOND, AssetClass.SGB)) {
                    OutlinedTextField(
                        value = startDateText,
                        onValueChange = { startDateText = it },
                        label = {
                            Text(
                                if (asset.assetClass == AssetClass.SGB) "Issue Date (YYYY-MM-DD, optional)"
                                else "Start Date (YYYY-MM-DD, optional)",
                            )
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = paramFieldColors,
                    )
                }

                if (asset.assetClass == AssetClass.BOND) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Instrument Type",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.muted,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            listOf(
                                FixedIncomeInstrumentType.SOVEREIGN_BOND to "Sovereign / Govt Bond",
                                FixedIncomeInstrumentType.CORPORATE_DEBENTURE to "Corporate Debenture / NCD",
                            ).forEach { (instType, label) ->
                                FilterChip(
                                    selected = bondInstrumentType == instType,
                                    onClick = {
                                        bondInstrumentType = instType
                                        if (instType == FixedIncomeInstrumentType.SOVEREIGN_BOND) {
                                            dayCountConvention = DayCountConvention.THIRTY_360
                                            compoundingFreq = CompoundingFrequency.HALF_YEARLY
                                            isBondListed = true
                                            tdsRatePctText = ""
                                        } else {
                                            dayCountConvention = DayCountConvention.ACTUAL_365
                                            compoundingFreq = CompoundingFrequency.ANNUAL
                                        }
                                    },
                                    label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = colors.brandSubtle,
                                        selectedLabelColor = colors.brand,
                                    ),
                                )
                            }
                        }
                        Text(
                            text = if (bondInstrumentType == FixedIncomeInstrumentType.SOVEREIGN_BOND) {
                                "Sovereign/G-Sec bonds use 30/360 convention, semi-annual coupons on face value, and 0% TDS."
                            } else {
                                "Corporate Debentures/NCDs use Actual/365 accrual on face value and support TDS & clean/dirty buy adjustments."
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.muted,
                        )
                    }
                    OutlinedTextField(
                        value = faceValueText,
                        onValueChange = { faceValueText = it },
                        label = { Text("Face Value per Unit (optional)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = paramFieldColors,
                    )
                    OutlinedTextField(
                        value = accruedIntPaidText,
                        onValueChange = { accruedIntPaidText = it },
                        label = { Text("Accrued Interest Paid on Buy (optional)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = paramFieldColors,
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Day-Count Convention",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.muted,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            listOf(
                                DayCountConvention.THIRTY_360 to "30/360",
                                DayCountConvention.ACTUAL_365 to "Actual/365",
                                DayCountConvention.ACTUAL_ACTUAL to "Actual/Actual",
                            ).forEach { (conv, label) ->
                                FilterChip(
                                    selected = dayCountConvention == conv,
                                    onClick = { dayCountConvention = conv },
                                    label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = colors.brandSubtle,
                                        selectedLabelColor = colors.brand,
                                    ),
                                )
                            }
                        }
                    }
                }

                if (asset.assetClass in setOf(AssetClass.FD, AssetClass.RD) ||
                    (asset.assetClass == AssetClass.BOND && bondInstrumentType == FixedIncomeInstrumentType.CORPORATE_DEBENTURE)
                ) {
                    OutlinedTextField(
                        value = tdsRatePctText,
                        onValueChange = { tdsRatePctText = it },
                        label = { Text("TDS Rate % on Accrued Interest (optional)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = paramFieldColors,
                    )
                }

                if (asset.assetClass == AssetClass.BOND) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Listed on Exchange (enable market lookup)",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.content,
                            modifier = Modifier.weight(1f),
                        )
                        androidx.compose.material3.Switch(
                            checked = isBondListed,
                            onCheckedChange = { isBondListed = it },
                        )
                    }
                }

                if (asset.assetClass in setOf(AssetClass.FD, AssetClass.RD, AssetClass.BOND)) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Compounding Frequency",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.muted,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            listOf(
                                CompoundingFrequency.QUARTERLY,
                                CompoundingFrequency.MONTHLY,
                                CompoundingFrequency.HALF_YEARLY,
                                CompoundingFrequency.ANNUAL,
                                CompoundingFrequency.SIMPLE,
                            ).forEach { freq ->
                                FilterChip(
                                    selected = compoundingFreq == freq,
                                    onClick = { compoundingFreq = freq },
                                    label = {
                                        Text(
                                            text = freq.name.lowercase().replaceFirstChar(Char::titlecase).replace("_", "-"),
                                            style = MaterialTheme.typography.labelSmall,
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = colors.brandSubtle,
                                        selectedLabelColor = colors.brand,
                                    ),
                                )
                            }
                        }
                    }
                }

                if (asset.assetClass in setOf(AssetClass.FD, AssetClass.RD, AssetClass.BOND, AssetClass.MUTUAL_FUND)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (asset.assetClass == AssetClass.MUTUAL_FUND) "Debt / Hybrid Category (>65% debt)" else "Cumulative Compounding",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.content,
                            modifier = Modifier.weight(1f),
                        )
                        androidx.compose.material3.Switch(
                            checked = flagValue,
                            onCheckedChange = { flagValue = it },
                        )
                    }
                }
                if (asset.assetClass in setOf(AssetClass.FD, AssetClass.RD)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Auto-Renew on Maturity",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.content,
                            modifier = Modifier.weight(1f),
                        )
                        androidx.compose.material3.Switch(
                            checked = autoRenewFlag,
                            onCheckedChange = { autoRenewFlag = it },
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val primaryBd = rateText.replace(",", "").trim().toBigDecimalOrNull() ?: BigDecimal.ZERO
                    val secondaryBd = secondaryNumberText.replace(",", "").trim().toBigDecimalOrNull() ?: BigDecimal.ZERO
                    val tertiaryBd = tertiaryNumberText.replace(",", "").trim().toBigDecimalOrNull() ?: BigDecimal.ZERO
                    val extraCapexBd = extraCapexText.replace(",", "").trim().toBigDecimalOrNull() ?: BigDecimal.ZERO
                    val parsedDate = dateText.trim().takeIf(String::isNotBlank)?.let {
                        runCatching { LocalDate.parse(it) }.getOrNull()
                    }
                    val parsedStartDate = startDateText.trim().takeIf(String::isNotBlank)?.let {
                        runCatching { LocalDate.parse(it) }.getOrNull()
                    }
                    val updated: AssetParameters = when (asset.assetClass) {
                        AssetClass.FD, AssetClass.RD, AssetClass.BOND -> {
                            val prev = currentParams as? AssetParameters.FixedIncome ?: AssetParameters.FixedIncome()
                            val tenure = tertiaryBd.toInt().coerceAtLeast(0)
                            val effectiveStart = parsedStartDate ?: prev.startDate
                            val effectiveMaturity = parsedDate
                                ?: if (tenure > 0 && effectiveStart != null) effectiveStart.plusMonths(tenure.toLong()) else prev.maturityDate
                            prev.copy(
                                annualRatePct = primaryBd.max(BigDecimal.ZERO),
                                compounding = compoundingFreq,
                                tdsDeducted = secondaryBd.max(BigDecimal.ZERO),
                                startDate = effectiveStart,
                                maturityDate = effectiveMaturity,
                                tenureMonths = tenure,
                                isCumulative = flagValue,
                                autoRenew = autoRenewFlag,
                                instrumentType = if (asset.assetClass == AssetClass.BOND) bondInstrumentType else prev.instrumentType,
                                faceValue = faceValueText.replace(",", "").trim().toBigDecimalOrNull()?.takeIf { it > BigDecimal.ZERO },
                                accruedInterestPaidOnBuy = accruedIntPaidText.replace(",", "").trim().toBigDecimalOrNull()?.max(BigDecimal.ZERO) ?: BigDecimal.ZERO,
                                dayCountConvention = dayCountConvention,
                                tdsRatePct = tdsRatePctText.replace(",", "").trim().toBigDecimalOrNull()?.coerceIn(BigDecimal.ZERO, BigDecimal("100")) ?: BigDecimal.ZERO,
                                isListed = isBondListed,
                            )
                        }
                        AssetClass.PPF, AssetClass.EPF -> {
                            val prev = currentParams as? AssetParameters.ProvidentFund ?: AssetParameters.ProvidentFund()
                            prev.copy(annualRatePct = primaryBd.max(BigDecimal.ZERO))
                        }
                        AssetClass.MUTUAL_FUND -> {
                            val prev = currentParams as? AssetParameters.MutualFund ?: AssetParameters.MutualFund()
                            prev.copy(
                                isDebtOrHybrid = flagValue,
                                lockInDays = secondaryBd.toLong().coerceAtLeast(0L),
                                longTermHoldingDaysOverride = primaryBd.toLong().takeIf { it > 0L },
                            )
                        }
                        AssetClass.NPS, AssetClass.INSURANCE -> {
                            val prev = currentParams as? AssetParameters.MutualFund ?: AssetParameters.MutualFund()
                            prev.copy(expectedAnnualReturnPct = primaryBd.max(BigDecimal.ZERO))
                        }
                        AssetClass.SGB -> {
                            val prev = currentParams as? AssetParameters.SovereignGoldBond ?: AssetParameters.SovereignGoldBond()
                            prev.copy(
                                couponRatePct = primaryBd.max(BigDecimal.ZERO),
                                issuePricePerGram = secondaryBd.takeIf { it > BigDecimal.ZERO },
                                issueDate = parsedStartDate ?: prev.issueDate,
                                maturityDate = parsedDate ?: prev.maturityDate,
                            )
                        }
                        AssetClass.HOUSE, AssetClass.LAND -> {
                            val prev = currentParams as? AssetParameters.RealEstate ?: AssetParameters.RealEstate()
                            prev.copy(
                                ownershipPct = primaryBd.coerceIn(BigDecimal.ZERO, BigDecimal("100")),
                                stampDutyAndReg = secondaryBd.max(BigDecimal.ZERO),
                                annualAppreciationPct = tertiaryBd.max(BigDecimal.ZERO),
                                improvementCapex = extraCapexBd.max(BigDecimal.ZERO),
                                purchaseDate = parsedDate ?: prev.purchaseDate,
                            )
                        }
                        AssetClass.VEHICLE -> {
                            val prev = currentParams as? AssetParameters.Vehicle ?: AssetParameters.Vehicle()
                            prev.copy(
                                depreciationMethod = depreciationMethod,
                                annualDepreciationRatePct = primaryBd.coerceIn(BigDecimal.ZERO, BigDecimal("100")),
                                salvageFloorPct = secondaryBd.coerceIn(BigDecimal.ZERO, BigDecimal("100")),
                                purchaseDate = parsedDate ?: prev.purchaseDate,
                            )
                        }
                        AssetClass.GOLD, AssetClass.COMMODITY -> {
                            val prev = currentParams as? AssetParameters.PreciousMetal ?: AssetParameters.PreciousMetal()
                            prev.copy(
                                purityFraction = primaryBd.coerceIn(BigDecimal("0.001"), BigDecimal.ONE),
                                weightUnit = weightUnit,
                                makingCharges = secondaryBd.max(BigDecimal.ZERO),
                            )
                        }
                        AssetClass.LOAN, AssetClass.CREDIT_CARD -> {
                            val prev = currentParams as? AssetParameters.Liability ?: AssetParameters.Liability()
                            prev.copy(
                                annualRatePct = primaryBd.max(BigDecimal.ZERO),
                                tenureMonths = secondaryBd.toInt().coerceAtLeast(0),
                                emiAmount = tertiaryBd.takeIf { it > BigDecimal.ZERO },
                                startDate = parsedDate ?: prev.startDate,
                                isRevolving = flagValue || asset.assetClass == AssetClass.CREDIT_CARD,
                            )
                        }
                        AssetClass.OTHER -> {
                            val prev = currentParams as? AssetParameters.Custom ?: AssetParameters.Custom()
                            prev.copy(
                                valuationMode = customValuationMode,
                                annualRatePct = if (customValuationMode == CustomValuationMode.DEPRECIATING) prev.annualRatePct else primaryBd.max(BigDecimal.ZERO),
                                depreciationRatePct = if (customValuationMode == CustomValuationMode.DEPRECIATING) primaryBd.coerceIn(BigDecimal.ZERO, BigDecimal("100")) else prev.depreciationRatePct,
                                salvageFloorPct = secondaryBd.coerceIn(BigDecimal.ZERO, BigDecimal("100")),
                            )
                        }
                        else -> currentParams
                    }
                    onSave(updated)
                },
                enabled = !isSaving,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.brand,
                    contentColor = colors.onAccent,
                ),
            ) {
                Text("Save Parameters")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = colors.muted)
            }
        },
        containerColor = colors.surface,
    )
}

internal fun manualIdentifierGuideForClass(assetClass: AssetClass): String? = when (assetClass) {
    AssetClass.STOCK, AssetClass.REIT_INVIT, AssetClass.ESOP_RSU ->
        "Tip: Enter the 12-char ISIN (from broker/CDSL/NSDL) or Yahoo symbol — Indian NSE stocks use `.NS` (e.g., `RELIANCE.NS`), BSE uses `.BO` (e.g., `500325.BO`), US stocks use ticker directly (e.g., `AAPL`)."
    AssetClass.MUTUAL_FUND ->
        "Tip: Search the built-in AMFI catalog above by scheme name, or enter the 6-digit AMFI scheme code (e.g., `122639`) or `INF...` ISIN from your CAS/AMC statement."
    AssetClass.CRYPTO ->
        "Tip: Enter the lowercase CoinGecko ID from the coin's coingecko.com URL (e.g., `bitcoin`, `ethereum`, `solana`) and ticker (`BTC`, `ETH`)."
    AssetClass.SGB ->
        "Tip: Add the NSE tranche symbol (e.g., `SGBFEB32IV.NS`) if listed, or leave unlinked to value automatically using live 24K Gold spot per gram."
    AssetClass.BOND ->
        "Tip: For listed bonds, add Yahoo symbol or ISIN; for hold-to-maturity bonds, configure interest rate & maturity in Configure Parameters."
    else -> null
}
