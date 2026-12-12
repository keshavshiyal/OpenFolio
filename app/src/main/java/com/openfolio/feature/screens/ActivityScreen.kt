package com.openfolio.feature.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallSplit
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.ShowChart
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Paid
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.openfolio.core.data.local.entity.AssetClass
import com.openfolio.core.data.local.entity.TransactionEntity
import com.openfolio.core.data.local.entity.TransactionStatus
import com.openfolio.core.data.local.entity.TransactionType
import com.openfolio.core.domain.model.SourceTrailUiState
import com.openfolio.core.ui.components.AnimatedSearchField
import com.openfolio.core.ui.components.CircleHeaderIconButton
import com.openfolio.core.ui.components.DeltaIndicator
import com.openfolio.core.ui.components.EditTransactionDialog
import com.openfolio.core.ui.components.GroupedListCard
import com.openfolio.core.ui.components.MoneyText
import com.openfolio.core.ui.components.MoneyTextStyle
import com.openfolio.core.ui.components.OpenFolioScreenHeader
import com.openfolio.core.ui.components.SectionSurfaceCard
import com.openfolio.core.ui.components.SourceTrailBottomSheet
import com.openfolio.core.ui.components.StatusPill
import com.openfolio.core.ui.components.SummaryMetricTile
import com.openfolio.core.ui.components.formatCurrency
import com.openfolio.core.ui.components.formatIndianRupees
import com.openfolio.core.ui.components.formatUnitPrice
import com.openfolio.core.ui.components.responsiveHorizontalPadding
import com.openfolio.core.ui.components.withTabularFigures
import com.openfolio.core.ui.theme.LocalOpenFolioColors
import com.openfolio.feature.activity.ActivityDateRange
import com.openfolio.feature.activity.ActivityProvenance
import com.openfolio.feature.activity.ActivityStatusFilter
import com.openfolio.feature.activity.ActivityTransactionItem
import com.openfolio.feature.activity.ActivityViewModel
import com.openfolio.feature.assets.toDisplayTitle
import java.math.BigDecimal
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ActivityScreen(
    viewModel: ActivityViewModel,
    onNavigateToInbox: () -> Unit,
    onNavigateToAsset: (String) -> Unit,
    modifier: Modifier = Modifier,
    compactMode: Boolean = false,
    onOpenDocumentPage: (String, Int?) -> Unit = { _, _ -> },
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val sourceTrailState by viewModel.sourceTrailState.collectAsStateWithLifecycle()
    val colors = LocalOpenFolioColors.current
    val snackbarHostState = remember { SnackbarHostState() }
    var searchVisible by rememberSaveable { mutableStateOf(false) }
    var filtersExpanded by rememberSaveable { mutableStateOf(false) }
    var transactionToEdit by remember { mutableStateOf<TransactionEntity?>(null) }
    var assetClassEditTarget by remember { mutableStateOf<ActivityTransactionItem?>(null) }

    LaunchedEffect(uiState.userMessage) {
        uiState.userMessage?.let { message ->
            snackbarHostState.showSnackbar(message)
            viewModel.clearMessage()
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = colors.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            OpenFolioScreenHeader(
                title = "Activity",
                subtitle = if (!uiState.isLoading && uiState.transactions.isNotEmpty()) {
                    "${uiState.filteredTransactions.size} of ${uiState.totalCount} transactions"
                } else {
                    "Your recent transactions and portfolio activity"
                },
            ) {
                if (!uiState.isEmpty) {
                    CircleHeaderIconButton(
                        icon = Icons.Filled.Search,
                        contentDescription = "Search activity",
                        onClick = {
                            if (searchVisible && searchQuery.isNotEmpty()) {
                                viewModel.onSearchQueryChange("")
                            }
                            searchVisible = !searchVisible
                        },
                        isActive = searchVisible || searchQuery.isNotEmpty(),
                    )
                    CircleHeaderIconButton(
                        icon = Icons.Filled.FilterList,
                        contentDescription = "Filter transactions",
                        onClick = { filtersExpanded = !filtersExpanded },
                        isActive = filtersExpanded || uiState.selectedTypeFilter != null || uiState.selectedAssetClassFilter != null,
                    )
                    CircleHeaderIconButton(
                        icon = if (uiState.showValues) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                        contentDescription = if (uiState.showValues) "Hide values" else "Show values",
                        onClick = viewModel::toggleShowValues,
                        isActive = !uiState.showValues,
                    )
                }
            }
        },
    ) { innerPadding ->
        when {
            uiState.isLoading -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = colors.brand)
                }
            }

            uiState.isEmpty -> {
                EmptyActivityView(
                    onImportClick = onNavigateToInbox,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                )
            }

            else -> {
                val verticalGap = if (compactMode) 12.dp else 16.dp
                val listState = rememberLazyListState()

                LaunchedEffect(
                    listState,
                    uiState.hasMoreBelow,
                    uiState.hasMoreAbove,
                    uiState.visibleTransactions.size,
                ) {
                    snapshotFlow {
                        val layoutInfo = listState.layoutInfo
                        val totalItems = layoutInfo.totalItemsCount
                        val firstVisible = layoutInfo.visibleItemsInfo.firstOrNull()?.index ?: 0
                        val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                        Triple(firstVisible, lastVisible, totalItems)
                    }
                        .distinctUntilChanged()
                        .filter { (_, _, totalItems) -> totalItems > 0 }
                        .collect { (firstVisible, lastVisible, totalItems) ->
                            if (uiState.hasMoreBelow && lastVisible >= totalItems - 6) {
                                viewModel.loadMoreBelow()
                            }
                            if (uiState.hasMoreAbove && firstVisible <= 4) {
                                viewModel.loadMoreAbove()
                            }
                        }
                }

                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                ) {
                    val horizontalPadding = responsiveHorizontalPadding(maxWidth)
                    LaunchedEffect(searchQuery) {
                        if (searchQuery.isNotBlank()) {
                            listState.scrollToItem(0)
                        }
                    }
                    Column(modifier = Modifier.fillMaxSize()) {
                        AnimatedSearchField(
                            visible = searchVisible || searchQuery.isNotEmpty(),
                            query = searchQuery,
                            onQueryChange = viewModel::onSearchQueryChange,
                            placeholder = "Search by asset, type, broker, or note...",
                            contentPadding = PaddingValues(
                                start = horizontalPadding,
                                top = 4.dp,
                                end = horizontalPadding,
                                bottom = 10.dp,
                            ),
                            showBottomDivider = true,
                        )

                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            contentPadding = PaddingValues(
                                start = horizontalPadding,
                                top = 6.dp,
                                end = horizontalPadding,
                                bottom = 96.dp,
                            ),
                            verticalArrangement = Arrangement.spacedBy(verticalGap),
                        ) {
                            if (searchQuery.isBlank()) {
                                item(key = "activity_summary_grid") {
                                    ActivityKpiGrid(
                                        totalBuyVolume = uiState.totalBuyVolume,
                                        totalSellVolume = uiState.totalSellVolume,
                                        totalRealizedGain = uiState.totalRealizedGain,
                                        totalCount = uiState.totalCount,
                                        showValues = uiState.showValues,
                                    )
                                }
                            }

                            item(key = "activity_filters") {
                                ActivityFilterSection(
                                    selectedDateRange = uiState.selectedDateRange,
                                    onSelectDateRange = viewModel::onSelectDateRange,
                                    selectedStatusFilter = uiState.selectedStatusFilter,
                                    draftCount = uiState.draftCount,
                                    onSelectStatusFilter = viewModel::onSelectStatusFilter,
                                    selectedTypeFilter = uiState.selectedTypeFilter,
                                    onSelectTypeFilter = viewModel::onSelectTypeFilter,
                                    selectedAssetClassFilter = uiState.selectedAssetClassFilter,
                                    onSelectAssetClassFilter = viewModel::onSelectAssetClassFilter,
                                    showAdvancedFilters = filtersExpanded || uiState.selectedTypeFilter != null || uiState.selectedAssetClassFilter != null,
                                    isFilterActive = uiState.isFilterActive,
                                    onClearFilters = viewModel::clearFilters,
                                )
                            }

                            if (uiState.filteredTransactions.isEmpty()) {
                                item(key = "activity_no_matches") {
                                    NoMatchesView(onClearFilters = viewModel::clearFilters)
                                }
                            } else {
                                if (uiState.hasMoreAbove) {
                                    item(key = "activity_load_above") {
                                        ActivityPaginationBanner(
                                            label = "Loading newer transactions…",
                                            onClick = viewModel::loadMoreAbove,
                                        )
                                    }
                                }

                                val dayEntries = uiState.dayGroupedTransactions.ifEmpty { uiState.groupedTransactions }
                                dayEntries.forEach { (dayHeader, itemsInDay) ->
                                    stickyHeader(key = "day_header_$dayHeader") {
                                        Surface(
                                            modifier = Modifier.fillMaxWidth(),
                                            color = colors.background,
                                        ) {
                                            Surface(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(top = 2.dp, bottom = 2.dp),
                                                shape = RoundedCornerShape(14.dp),
                                                color = colors.surfaceSubtle,
                                                border = BorderStroke(1.dp, colors.border),
                                            ) {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(horizontal = 16.dp, vertical = 10.dp),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically,
                                                ) {
                                                    Text(
                                                        text = dayHeader,
                                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                                        color = colors.content,
                                                    )
                                                    Surface(
                                                        shape = CircleShape,
                                                        color = colors.surface,
                                                        border = BorderStroke(1.dp, colors.border),
                                                    ) {
                                                        Text(
                                                            text = "${itemsInDay.size} txn${if (itemsInDay.size == 1) "" else "s"}",
                                                            style = MaterialTheme.typography.labelSmall.withTabularFigures(),
                                                            color = colors.muted,
                                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    itemsIndexed(
                                        items = itemsInDay,
                                        key = { _, item -> item.transaction.id },
                                    ) { _, item ->
                                        Surface(
                                            modifier = Modifier.fillMaxWidth(),
                                            shape = RoundedCornerShape(16.dp),
                                            color = colors.surface,
                                            border = BorderStroke(1.dp, colors.border),
                                        ) {
                                            ActivityTransactionRow(
                                                item = item,
                                                showValues = uiState.showValues,
                                                compactMode = compactMode,
                                                onClick = { viewModel.onTransactionClick(item) },
                                                onLongClick = { viewModel.openTransactionSourceTrail(item.transaction) },
                                            )
                                        }
                                    }
                                }

                                if (uiState.hasMoreBelow) {
                                    item(key = "activity_load_below") {
                                        ActivityPaginationBanner(
                                            label = "Showing ${uiState.visibleTransactions.size} of ${uiState.totalFilteredCount} • Tap or scroll for more",
                                            onClick = viewModel::loadMoreBelow,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Transaction Details Sheet
    uiState.selectedTransactionForDetails?.let { selectedItem ->
        TransactionDetailsSheet(
            item = selectedItem,
            showValues = uiState.showValues,
            onDismiss = viewModel::onDismissDetails,
            onViewAsset = {
                viewModel.onDismissDetails()
                onNavigateToAsset(selectedItem.transaction.assetId)
            },
            onOpenSourceTrail = {
                viewModel.onDismissDetails()
                viewModel.openTransactionSourceTrail(selectedItem.transaction)
            },
            onEditTransaction = {
                transactionToEdit = selectedItem.transaction
            },
            onChangeAssetClass = {
                assetClassEditTarget = selectedItem
            },
            onConfirmDraft = if (selectedItem.transaction.status == TransactionStatus.DRAFT) {
                { viewModel.confirmDraftTransaction(selectedItem.transaction.id) }
            } else null,
            onDelete = {
                viewModel.onDeleteTransactionRequested(selectedItem.transaction)
            },
        )
    }

    transactionToEdit?.let { editingTxn ->
        EditTransactionDialog(
            transaction = editingTxn,
            onDismiss = { transactionToEdit = null },
            onSave = { updated ->
                viewModel.updateTransaction(updated)
                transactionToEdit = null
            },
        )
    }

    assetClassEditTarget?.let { targetItem ->
        ChangeActivityAssetClassDialog(
            assetDisplayName = targetItem.assetDisplayName,
            currentAssetClass = targetItem.assetClass,
            onDismiss = { assetClassEditTarget = null },
            onSelectClass = { selectedClass ->
                viewModel.updateAssetClass(targetItem.transaction.assetId, selectedClass)
                assetClassEditTarget = null
            },
        )
    }

    sourceTrailState?.let { trailState ->
        SourceTrailBottomSheet(
            state = trailState,
            showValues = uiState.showValues,
            onDismiss = viewModel::dismissSourceTrail,
            onOpenDocumentPage = onOpenDocumentPage,
            onNavigateToAsset = onNavigateToAsset,
        )
    }

    // Delete Confirmation Dialog
    uiState.transactionToDelete?.let { txnToDelete ->
        AlertDialog(
            onDismissRequest = viewModel::onDismissDeleteDialog,
            shape = RoundedCornerShape(20.dp),
            title = { Text("Delete Transaction", color = colors.content) },
            text = {
                Text(
                    text = "Are you sure you want to delete this ${txnToDelete.type.name} transaction? The asset's holdings, cost basis, and realized profit/loss will be automatically recalculated on FIFO basis.",
                    color = colors.muted,
                )
            },
            confirmButton = {
                Button(
                    onClick = viewModel::onConfirmDeleteTransaction,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.lossGlyph,
                        contentColor = colors.onAccent,
                    ),
                    enabled = !uiState.isDeleting,
                    shape = RoundedCornerShape(10.dp),
                ) {
                    if (uiState.isDeleting) {
                        CircularProgressIndicator(
                            color = colors.onAccent,
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Text("Delete")
                    }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = viewModel::onDismissDeleteDialog,
                    enabled = !uiState.isDeleting,
                ) {
                    Text("Cancel", color = colors.muted)
                }
            },
            containerColor = colors.surface,
        )
    }
}

@Composable
private fun ActivityKpiGrid(
    totalBuyVolume: BigDecimal,
    totalSellVolume: BigDecimal,
    totalRealizedGain: BigDecimal,
    totalCount: Int,
    showValues: Boolean,
) {
    val colors = LocalOpenFolioColors.current

    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val stack = maxWidth < 330.dp
        if (stack) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ActivityBuysTile(totalBuyVolume, showValues, Modifier.fillMaxWidth())
                ActivitySellsTile(totalSellVolume, showValues, Modifier.fillMaxWidth())
                ActivityRealizedTile(totalRealizedGain, showValues, Modifier.fillMaxWidth())
                ActivityCountTile(totalCount, Modifier.fillMaxWidth())
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    ActivityBuysTile(totalBuyVolume, showValues, Modifier.weight(1f))
                    ActivitySellsTile(totalSellVolume, showValues, Modifier.weight(1f))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    ActivityRealizedTile(totalRealizedGain, showValues, Modifier.weight(1f))
                    ActivityCountTile(totalCount, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun ActivityBuysTile(
    totalBuyVolume: BigDecimal,
    showValues: Boolean,
    modifier: Modifier,
) {
    val colors = LocalOpenFolioColors.current
    SummaryMetricTile(
        label = "Total Buys",
        valueContent = {
            MoneyText(
                amount = totalBuyVolume,
                style = MoneyTextStyle.Body,
                textStyleOverride = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                showValues = showValues,
                fitToWidth = true,
            )
        },
        icon = Icons.Filled.ArrowDownward,
        iconTint = colors.gainGlyph,
        iconBackground = colors.gainSubtle,
        modifier = modifier,
    )
}

@Composable
private fun ActivitySellsTile(
    totalSellVolume: BigDecimal,
    showValues: Boolean,
    modifier: Modifier,
) {
    val colors = LocalOpenFolioColors.current
    SummaryMetricTile(
        label = "Total Sells",
        valueContent = {
            MoneyText(
                amount = totalSellVolume,
                style = MoneyTextStyle.Body,
                textStyleOverride = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                showValues = showValues,
                fitToWidth = true,
            )
        },
        icon = Icons.Filled.ArrowUpward,
        iconTint = colors.lossGlyph,
        iconBackground = colors.lossSubtle,
        modifier = modifier,
    )
}

@Composable
private fun ActivityRealizedTile(
    totalRealizedGain: BigDecimal,
    showValues: Boolean,
    modifier: Modifier,
) {
    val colors = LocalOpenFolioColors.current
    val isPositive = totalRealizedGain >= BigDecimal.ZERO
    SummaryMetricTile(
        label = "Realized Profit",
        valueContent = {
            if (showValues) {
                DeltaIndicator(
                    text = formatIndianRupees(totalRealizedGain.abs()),
                    isPositive = isPositive,
                    textStyle = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                )
            } else {
                Text(
                    text = "— — —",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold).withTabularFigures(),
                    color = colors.content,
                )
            }
        },
        icon = Icons.AutoMirrored.Outlined.ShowChart,
        iconTint = colors.brand,
        iconBackground = colors.brandSubtle,
        modifier = modifier,
    )
}

@Composable
private fun ActivityCountTile(
    totalCount: Int,
    modifier: Modifier,
) {
    val colors = LocalOpenFolioColors.current
    SummaryMetricTile(
        label = "Total Transactions",
        valueContent = {
            Text(
                text = totalCount.toString(),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold).withTabularFigures(),
                color = colors.content,
            )
        },
        icon = Icons.Filled.AccountBalanceWallet,
        iconTint = colors.infoGlyph,
        iconBackground = colors.infoSubtle,
        modifier = modifier,
    )
}

@Composable
private fun ActivityFilterSection(
    selectedDateRange: ActivityDateRange,
    onSelectDateRange: (ActivityDateRange) -> Unit,
    selectedStatusFilter: ActivityStatusFilter = ActivityStatusFilter.ALL,
    draftCount: Int = 0,
    onSelectStatusFilter: (ActivityStatusFilter) -> Unit = {},
    selectedTypeFilter: TransactionType?,
    onSelectTypeFilter: (TransactionType?) -> Unit,
    selectedAssetClassFilter: AssetClass?,
    onSelectAssetClassFilter: (AssetClass?) -> Unit,
    showAdvancedFilters: Boolean,
    isFilterActive: Boolean,
    onClearFilters: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalOpenFolioColors.current

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (isFilterActive) {
                Surface(
                    onClick = onClearFilters,
                    shape = CircleShape,
                    color = colors.lossSubtle,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Clear,
                            contentDescription = null,
                            tint = colors.lossGlyph,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = "Clear",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.lossGlyph,
                        )
                    }
                }
            }

            ActivityDateRange.entries.forEach { range ->
                val selected = selectedDateRange == range
                Surface(
                    onClick = { onSelectDateRange(range) },
                    shape = CircleShape,
                    color = if (selected) colors.brand else colors.surface,
                    border = if (selected) null else BorderStroke(1.dp, colors.border),
                ) {
                    Text(
                        text = range.label,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        color = if (selected) colors.onAccent else colors.content,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ActivityStatusFilter.entries.forEach { statusFilter ->
                val selected = selectedStatusFilter == statusFilter
                val label = if (statusFilter == ActivityStatusFilter.DRAFT && draftCount > 0) {
                    "${statusFilter.label} ($draftCount)"
                } else {
                    statusFilter.label
                }
                FilterChip(
                    selected = selected,
                    onClick = { onSelectStatusFilter(statusFilter) },
                    label = { Text(label) },
                    shape = CircleShape,
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = colors.brandSubtle,
                        selectedLabelColor = colors.brand,
                        containerColor = colors.surface,
                        labelColor = colors.muted,
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = selected,
                        borderColor = colors.border,
                        selectedBorderColor = colors.brand,
                    ),
                )
            }
        }

        if (showAdvancedFilters) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                listOf(
                    TransactionType.BUY to "Buys",
                    TransactionType.SELL to "Sells",
                    TransactionType.REINVESTMENT to "Reinvest",
                    TransactionType.DIVIDEND to "Dividends",
                    TransactionType.INTEREST to "Interest",
                    TransactionType.REPAYMENT to "EMI / Repay",
                ).forEach { (type, label) ->
                    FilterChip(
                        selected = selectedTypeFilter == type,
                        onClick = {
                            onSelectTypeFilter(if (selectedTypeFilter == type) null else type)
                        },
                        label = { Text(label) },
                        shape = CircleShape,
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = colors.brandSubtle,
                            selectedLabelColor = colors.brand,
                            containerColor = colors.surface,
                            labelColor = colors.muted,
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = selectedTypeFilter == type,
                            borderColor = colors.border,
                            selectedBorderColor = colors.brand,
                        ),
                    )
                }

                listOf(
                    AssetClass.STOCK to "Stocks",
                    AssetClass.MUTUAL_FUND to "Mutual Funds",
                    AssetClass.CRYPTO to "Crypto",
                    AssetClass.FD to "FD",
                    AssetClass.PPF to "PPF",
                    AssetClass.GOLD to "Gold",
                    AssetClass.LOAN to "Loans",
                    AssetClass.CASH to "Cash",
                ).forEach { (assetClass, label) ->
                    FilterChip(
                        selected = selectedAssetClassFilter == assetClass,
                        onClick = {
                            onSelectAssetClassFilter(if (selectedAssetClassFilter == assetClass) null else assetClass)
                        },
                        label = { Text(label) },
                        shape = CircleShape,
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = colors.brandSubtle,
                            selectedLabelColor = colors.brand,
                            containerColor = colors.surface,
                            labelColor = colors.muted,
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = selectedAssetClassFilter == assetClass,
                            borderColor = colors.border,
                            selectedBorderColor = colors.brand,
                        ),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ActivityTransactionRow(
    item: ActivityTransactionItem,
    showValues: Boolean,
    compactMode: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val colors = LocalOpenFolioColors.current
    val tx = item.transaction
    val dateFormatter = remember { DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.getDefault()) }
    val (icon, tint, iconBg) = getTransactionTypeVisuals(tx.type, colors)
    val amountPillBg = when (tx.type) {
        TransactionType.SELL, TransactionType.TRANSFER_OUT, TransactionType.REPAYMENT -> colors.lossSubtle
        TransactionType.BUY, TransactionType.TRANSFER_IN, TransactionType.REINVESTMENT,
        TransactionType.DIVIDEND, TransactionType.INTEREST, TransactionType.RETURN_OF_CAPITAL,
        -> colors.gainSubtle
        else -> colors.surfaceSubtle
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .padding(
                horizontal = 16.dp,
                vertical = if (compactMode) 10.dp else 13.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(iconBg),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = tx.type.name,
                tint = tint,
                modifier = Modifier.size(19.dp),
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = item.assetDisplayName,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.content,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = colors.brandSubtle,
                ) {
                    Text(
                        text = item.assetClass.toDisplayTitle(),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.brand,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
                if (tx.status == TransactionStatus.DRAFT) {
                    StatusPill(
                        label = "DRAFT",
                        foreground = colors.warningGlyph,
                        background = colors.warningSubtle,
                    )
                }
            }

            val brokerPart = tx.broker?.let { " • $it" } ?: ""
            val provenanceColor = when (item.provenance) {
                ActivityProvenance.MANUAL -> colors.brand
                ActivityProvenance.AI_EXTRACTED -> colors.infoGlyph
                ActivityProvenance.STRUCTURED -> colors.muted
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(
                    text = item.provenance.symbol,
                    style = MaterialTheme.typography.labelSmall,
                    color = provenanceColor,
                )
                Text(
                    text = "${tx.tradeDate.format(dateFormatter)} • ${item.provenance.label}$brokerPart",
                    style = MaterialTheme.typography.bodySmall.withTabularFigures(),
                    color = colors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (tx.quantity != null && tx.unitPrice != null && tx.quantity > BigDecimal.ZERO) {
                Text(
                    text = "${tx.quantity.stripTrailingZeros().toPlainString()} units @ ${formatUnitPrice(tx.unitPrice, item.currency)}",
                    style = MaterialTheme.typography.bodySmall.withTabularFigures(),
                    color = colors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Spacer(modifier = Modifier.width(10.dp))

        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = amountPillBg,
            ) {
                MoneyText(
                    amount = tx.netAmount,
                    style = MoneyTextStyle.Body,
                    textStyleOverride = MaterialTheme.typography.labelLarge,
                    showValues = showValues,
                    currencyCode = item.currency,
                    color = colors.content,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = tx.type.name,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.muted,
                )
                if (item.realizedPnL != null) {
                    if (showValues) {
                        DeltaIndicator(
                            text = formatCurrency(item.realizedPnL.abs(), item.currency),
                            isPositive = item.realizedPnL >= BigDecimal.ZERO,
                            textStyle = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        )
                    } else {
                        Text(
                            text = "••••",
                            style = MaterialTheme.typography.labelSmall.withTabularFigures(),
                            color = colors.muted,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TransactionDetailsSheet(
    item: ActivityTransactionItem,
    showValues: Boolean,
    onDismiss: () -> Unit,
    onViewAsset: () -> Unit,
    onOpenSourceTrail: () -> Unit,
    onEditTransaction: () -> Unit,
    onChangeAssetClass: () -> Unit,
    onConfirmDraft: (() -> Unit)? = null,
    onDelete: () -> Unit,
) {
    val colors = LocalOpenFolioColors.current
    val tx = item.transaction
    val dateFormatter = remember { DateTimeFormatter.ofPattern("dd MMMM yyyy", Locale.getDefault()) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = item.assetDisplayName,
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = colors.content,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = item.assetClass.toDisplayTitle(),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.muted,
                    )
                }

                Surface(
                    shape = RoundedCornerShape(50.dp),
                    color = colors.brandSubtle,
                ) {
                    Text(
                        text = tx.type.name,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = colors.brand,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                    )
                }
            }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = colors.surfaceSubtle,
                border = BorderStroke(1.dp, colors.border),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    DetailRow(label = "Date", value = tx.tradeDate.format(dateFormatter))

                    if (tx.quantity != null) {
                        DetailRow(label = "Quantity", value = tx.quantity.stripTrailingZeros().toPlainString())
                    }

                    if (tx.unitPrice != null) {
                        DetailRow(
                            label = "Unit Price",
                            value = formatUnitPrice(tx.unitPrice, item.currency),
                        )
                    }

                    DetailRow(
                        label = "Net Amount",
                        value = if (showValues) formatCurrency(tx.netAmount, item.currency) else "— — —",
                        isBold = true,
                    )

                    if (item.realizedPnL != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Realized P&L (FIFO)",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.muted,
                            )
                            if (showValues) {
                                ActivityPnLText(
                                    amount = item.realizedPnL,
                                    currencyCode = item.currency,
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold).withTabularFigures(),
                                )
                            } else {
                                Text(
                                    text = "— — —",
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold).withTabularFigures(),
                                    color = colors.muted,
                                )
                            }
                        }
                    }

                    if (tx.fees != null && tx.fees > BigDecimal.ZERO) {
                        DetailRow(label = "Fees", value = formatCurrency(tx.fees, item.currency))
                    }

                    if (tx.taxes != null && tx.taxes > BigDecimal.ZERO) {
                        DetailRow(label = "Taxes", value = formatCurrency(tx.taxes, item.currency))
                    }

                    if (!tx.broker.isNullOrBlank()) {
                        DetailRow(label = "Broker / Institution", value = tx.broker)
                    }

                    if (!tx.externalRef.isNullOrBlank()) {
                        DetailRow(label = "Ref / Order ID", value = tx.externalRef)
                    }

                    if (!tx.notes.isNullOrBlank()) {
                        DetailRow(label = "Notes", value = tx.notes)
                    }
                }
            }

            if (onConfirmDraft != null) {
                Button(
                    onClick = onConfirmDraft,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.gainGlyph,
                        contentColor = colors.onAccent,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Confirm Draft & Include in Portfolio")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onEditTransaction,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 44.dp),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, colors.border),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.content),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Edit,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Edit Entry")
                }

                OutlinedButton(
                    onClick = onChangeAssetClass,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 44.dp),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, colors.border),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.content),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Category,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Asset Type")
                }
            }

            OutlinedButton(
                onClick = onOpenSourceTrail,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, colors.border),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.brand),
            ) {
                Icon(
                    imageVector = Icons.Filled.History,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("View Source Trail & SHA-256 Proof")
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedButton(
                    onClick = onViewAsset,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, colors.brand),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.brand),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("View Asset")
                }

                Button(
                    onClick = onDelete,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.lossSubtle,
                        contentColor = colors.lossGlyph,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Delete,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Delete")
                }
            }
        }
    }
}

@Composable
private fun DetailRow(
    label: String,
    value: String,
    isBold: Boolean = false,
) {
    val colors = LocalOpenFolioColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = colors.muted,
            modifier = Modifier.padding(end = 12.dp),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(
                fontWeight = if (isBold) FontWeight.Bold else FontWeight.Medium,
            ).withTabularFigures(),
            color = colors.content,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f, fill = false),
        )
    }
}

@Composable
private fun EmptyActivityView(
    onImportClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalOpenFolioColors.current

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.padding(32.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(colors.brandSubtle),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.History,
                    contentDescription = null,
                    tint = colors.brand,
                    modifier = Modifier.size(34.dp),
                )
            }

            Text(
                text = "No Activity Recorded",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = colors.content,
            )

            Text(
                text = "Transactions from your imported statements and manual entries will appear here chronologically.",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.muted,
                textAlign = TextAlign.Center,
            )

            Spacer(modifier = Modifier.height(6.dp))

            Button(
                onClick = onImportClick,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.brand,
                    contentColor = colors.onAccent,
                ),
                shape = RoundedCornerShape(12.dp),
            ) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Import Statement")
            }
        }
    }
}

@Composable
private fun NoMatchesView(
    onClearFilters: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalOpenFolioColors.current

    SectionSurfaceCard(
        modifier = modifier,
        contentPadding = PaddingValues(vertical = 28.dp, horizontal = 20.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "No transactions match your filters",
                style = MaterialTheme.typography.titleMedium,
                color = colors.content,
                textAlign = TextAlign.Center,
            )
            Text(
                text = "Try adjusting your search query or clearing active date and type filters.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.muted,
                textAlign = TextAlign.Center,
            )
            OutlinedButton(
                onClick = onClearFilters,
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.brand),
                border = BorderStroke(1.dp, colors.brand),
            ) {
                Text("Clear Filters")
            }
        }
    }
}

@Composable
private fun ActivityPnLText(
    amount: BigDecimal,
    style: TextStyle,
    modifier: Modifier = Modifier,
    currencyCode: String = "INR",
) {
    val colors = LocalOpenFolioColors.current
    val isPositive = amount >= BigDecimal.ZERO
    DeltaIndicator(
        text = formatCurrency(amount.abs(), currencyCode),
        isPositive = isPositive,
        textStyle = style,
        textColor = colors.content,
        modifier = modifier,
    )
}

private fun getTransactionTypeVisuals(
    type: TransactionType,
    colors: com.openfolio.core.ui.theme.OpenFolioColors,
): Triple<ImageVector, Color, Color> = when (type) {
    TransactionType.BUY, TransactionType.TRANSFER_IN, TransactionType.REINVESTMENT ->
        Triple(Icons.Filled.ArrowDownward, colors.gainGlyph, colors.gainSubtle)
    TransactionType.SELL, TransactionType.TRANSFER_OUT, TransactionType.REPAYMENT ->
        Triple(Icons.Filled.ArrowUpward, colors.lossGlyph, colors.lossSubtle)
    TransactionType.DIVIDEND, TransactionType.INTEREST, TransactionType.RETURN_OF_CAPITAL ->
        Triple(Icons.Filled.Paid, colors.gainGlyph, colors.gainSubtle)
    TransactionType.SPLIT ->
        Triple(Icons.AutoMirrored.Filled.CallSplit, colors.infoGlyph, colors.infoSubtle)
    TransactionType.BONUS ->
        Triple(Icons.Filled.CardGiftcard, colors.warningGlyph, colors.warningSubtle)
    else ->
        Triple(Icons.Filled.Receipt, colors.muted, colors.surfaceSubtle)
}

@Composable
private fun ActivityPaginationBanner(
    label: String,
    onClick: () -> Unit,
) {
    val colors = LocalOpenFolioColors.current
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = colors.surfaceSubtle,
        border = BorderStroke(1.dp, colors.border),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(14.dp),
                color = colors.brand,
                strokeWidth = 2.dp,
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.withTabularFigures(),
                color = colors.muted,
            )
        }
    }
}

@Composable
private fun ChangeActivityAssetClassDialog(
    assetDisplayName: String,
    currentAssetClass: AssetClass,
    onDismiss: () -> Unit,
    onSelectClass: (AssetClass) -> Unit,
) {
    val colors = LocalOpenFolioColors.current
    var selected by remember(currentAssetClass) { mutableStateOf(currentAssetClass) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(20.dp),
        containerColor = colors.surface,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Change Asset Type",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = colors.content,
                )
                Text(
                    text = assetDisplayName,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                AssetClass.entries.forEach { assetClass ->
                    val isSelected = selected == assetClass
                    Surface(
                        onClick = { selected = assetClass },
                        shape = RoundedCornerShape(10.dp),
                        color = if (isSelected) colors.brandSubtle else colors.surfaceSubtle,
                        border = BorderStroke(
                            1.dp,
                            if (isSelected) colors.brand else colors.border,
                        ),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = assetClass.toDisplayTitle(),
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                ),
                                color = if (isSelected) colors.brand else colors.content,
                            )
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Filled.CheckCircle,
                                    contentDescription = null,
                                    tint = colors.brand,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSelectClass(selected) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.brand,
                    contentColor = colors.onAccent,
                ),
            ) {
                Text("Update Type")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = colors.muted)
            }
        },
    )
}
