package com.openfolio.feature.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.openfolio.core.data.local.entity.AssetClass
import com.openfolio.core.data.local.entity.AssetEntity
import com.openfolio.core.data.local.entity.AssetStatus
import com.openfolio.core.data.local.entity.TransactionType
import com.openfolio.core.ui.components.ManualEntryBottomSheet
import com.openfolio.core.ui.components.ManualTransactionInput
import com.openfolio.core.ui.components.MoneyText
import com.openfolio.core.ui.components.MoneyTextStyle
import com.openfolio.core.ui.components.formatCurrency
import com.openfolio.core.ui.theme.LocalOpenFolioColors
import com.openfolio.finance.model.ValuationMethod
import java.math.RoundingMode
import com.openfolio.feature.assets.AssetGroup
import com.openfolio.feature.assets.AssetSortOption
import com.openfolio.feature.assets.AssetUiModel
import com.openfolio.feature.assets.AssetsUiState
import com.openfolio.feature.assets.AssetsViewModel
import com.openfolio.feature.assets.toDisplayTitle
import java.math.BigDecimal
import java.time.LocalDate
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AssetsScreen(
    viewModel: AssetsViewModel,
    onAssetClick: (String) -> Unit,
    onImportClick: () -> Unit,
    modifier: Modifier = Modifier,
    existingAssets: List<AssetEntity> = emptyList(),
    onSaveManualTransaction: ((String, AssetClass, TransactionType, LocalDate, BigDecimal, BigDecimal, BigDecimal, BigDecimal, BigDecimal, String?, String?, String?) -> Unit)? = null,
    onSaveManualTransactionResult: (suspend (ManualTransactionInput) -> Result<Unit>)? = null,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val viewExistingAssets by viewModel.existingAssets.collectAsStateWithLifecycle()
    val resolvedExistingAssets = existingAssets.ifEmpty { viewExistingAssets }
    val colors = LocalOpenFolioColors.current
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    var showManualTransactionDialog by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = colors.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Assets",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = colors.content,
                        )
                        if (!uiState.isEmpty) {
                            Text(
                                text = "${uiState.totalHoldingsCount} active holdings",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFeatureSettings = "tnum",
                                ),
                                color = colors.muted,
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = viewModel::toggleValuesVisibility) {
                        Icon(
                            imageVector = if (uiState.showValues) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                            contentDescription = if (uiState.showValues) "Hide values" else "Show values",
                            tint = colors.content,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = colors.background,
                ),
            )
        },
    ) { innerPadding ->
        if (uiState.isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(color = colors.brand)
            }
        } else if (uiState.isEmpty) {
            EmptyAssetsView(
                onImportClick = onImportClick,
                onAddManually = { showManualTransactionDialog = true },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            )
        } else {
            AssetsContent(
                uiState = uiState,
                onSearchQueryChange = viewModel::onSearchQueryChange,
                onSelectAssetClass = viewModel::onSelectAssetClass,
                onSelectSortOption = viewModel::onSelectSortOption,
                onAssetClick = onAssetClick,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            )
        }

        if (showManualTransactionDialog) {
            ManualEntryBottomSheet(
                existingAssets = resolvedExistingAssets,
                onDismiss = { showManualTransactionDialog = false },
                onSave = { input ->
                    val saveFn = onSaveManualTransactionResult ?: viewModel::recordManualTransactionResult
                    val result = saveFn(input)
                    if (result.isSuccess) {
                        coroutineScope.launch {
                            snackbarHostState.showSnackbar(
                                "Manual entry saved. Open Inbox anytime to Undo.",
                            )
                        }
                    }
                    result
                },
            )
        }
    }
}

@Composable
private fun AssetsContent(
    uiState: AssetsUiState,
    onSearchQueryChange: (String) -> Unit,
    onSelectAssetClass: (AssetClass?) -> Unit,
    onSelectSortOption: (AssetSortOption) -> Unit,
    onAssetClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalOpenFolioColors.current
    var sortMenuExpanded by rememberSaveable { mutableStateOf(false) }

    BoxWithConstraints(modifier = modifier) {
        val isWide = maxWidth >= 600.dp
        val columns = if (isWide) 2 else 1
        val horizontalPadding = if (isWide) 24.dp else 16.dp

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = horizontalPadding,
                top = 8.dp,
                end = horizontalPadding,
                bottom = 96.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
        // Controls: Search & Sort Row
        item(key = "controls_header") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // Search Input
                OutlinedTextField(
                    value = uiState.searchQuery,
                    onValueChange = onSearchQueryChange,
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = {
                        Text(
                            text = "Search assets by name or class...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.muted,
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Search,
                            contentDescription = "Search",
                            tint = colors.muted,
                        )
                    },
                    trailingIcon = {
                        if (uiState.searchQuery.isNotEmpty()) {
                            IconButton(onClick = { onSearchQueryChange("") }) {
                                Icon(
                                    imageVector = Icons.Filled.Clear,
                                    contentDescription = "Clear search",
                                    tint = colors.muted,
                                )
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = colors.surface,
                        unfocusedContainerColor = colors.surface,
                        focusedBorderColor = colors.brand,
                        unfocusedBorderColor = colors.border,
                        focusedTextColor = colors.content,
                        unfocusedTextColor = colors.content,
                    ),
                )

                // Sort & Filter Bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // Sort Dropdown Button
                    Box {
                        OutlinedButton(
                            onClick = { sortMenuExpanded = true },
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            border = BorderStroke(1.dp, colors.border),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = colors.surface,
                                contentColor = colors.content,
                            ),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Sort,
                                contentDescription = "Sort",
                                modifier = Modifier.size(16.dp),
                                tint = colors.brand,
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = uiState.sortOption.displayName,
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.content,
                            )
                            Icon(
                                imageVector = Icons.Filled.ArrowDropDown,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = colors.muted,
                            )
                        }

                        DropdownMenu(
                            expanded = sortMenuExpanded,
                            onDismissRequest = { sortMenuExpanded = false },
                            modifier = Modifier.background(colors.surface),
                        ) {
                            AssetSortOption.entries.forEach { option ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = option.displayName,
                                            style = MaterialTheme.typography.bodyMedium.copy(
                                                fontWeight = if (option == uiState.sortOption) FontWeight.Bold else FontWeight.Normal,
                                            ),
                                            color = if (option == uiState.sortOption) colors.brand else colors.content,
                                        )
                                    },
                                    onClick = {
                                        onSelectSortOption(option)
                                        sortMenuExpanded = false
                                    },
                                )
                            }
                        }
                    }

                    // Class filter count label
                    if (uiState.selectedClass != null) {
                        Text(
                            text = "Filtered by ${uiState.selectedClass.toDisplayTitle()}",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.brand,
                        )
                    }
                }

                // Filter Chips Row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = uiState.selectedClass == null,
                        onClick = { onSelectAssetClass(null) },
                        label = { Text("All") },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = colors.surface,
                            labelColor = colors.content,
                            selectedContainerColor = colors.brandSubtle,
                            selectedLabelColor = colors.brand,
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = uiState.selectedClass == null,
                            borderColor = colors.border,
                            selectedBorderColor = colors.brand,
                        ),
                    )

                    uiState.availableClasses.forEach { assetClass ->
                        FilterChip(
                            selected = uiState.selectedClass == assetClass,
                            onClick = {
                                onSelectAssetClass(if (uiState.selectedClass == assetClass) null else assetClass)
                            },
                            label = { Text(assetClass.toDisplayTitle()) },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = colors.surface,
                                labelColor = colors.content,
                                selectedContainerColor = colors.brandSubtle,
                                selectedLabelColor = colors.brand,
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = uiState.selectedClass == assetClass,
                                borderColor = colors.border,
                                selectedBorderColor = colors.brand,
                            ),
                        )
                    }
                }
            }
        }

        // Search Results Check
        if (uiState.groupedAssets.isEmpty()) {
            item(key = "no_search_results") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 48.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "No matching assets found",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.content,
                        )
                        Text(
                            text = "Try adjusting your search query or filter chips",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.muted,
                        )
                    }
                }
            }
        } else {
            // Grouped Assets
            uiState.groupedAssets.forEach { group ->
                item(key = "group_header_${group.assetClass.name}") {
                    AssetGroupHeader(
                        group = group,
                        showValues = uiState.showValues,
                    )
                }

                if (columns == 1) {
                    items(
                        items = group.assets,
                        key = { it.id },
                    ) { asset ->
                        AssetCard(
                            asset = asset,
                            showValues = uiState.showValues,
                            onClick = { onAssetClick(asset.id) },
                        )
                    }
                } else {
                    val rows = group.assets.chunked(2)
                    items(
                        items = rows,
                        key = { row -> row.joinToString("_") { it.id } },
                    ) { rowAssets ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            AssetCard(
                                asset = rowAssets[0],
                                showValues = uiState.showValues,
                                onClick = { onAssetClick(rowAssets[0].id) },
                                modifier = Modifier.weight(1f),
                            )
                            if (rowAssets.size > 1) {
                                AssetCard(
                                    asset = rowAssets[1],
                                    showValues = uiState.showValues,
                                    onClick = { onAssetClick(rowAssets[1].id) },
                                    modifier = Modifier.weight(1f),
                                )
                            } else {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AssetGroupHeader(
    group: AssetGroup,
    showValues: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = LocalOpenFolioColors.current

    FlowRow(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 12.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.align(Alignment.CenterVertically),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = group.title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = colors.content,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(colors.brandSubtle)
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            ) {
                Text(
                    text = "${group.assets.size}",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontFeatureSettings = "tnum",
                    ),
                    color = colors.brand,
                )
            }
        }

        // Subtotal value & invested
        Row(
            modifier = Modifier.align(Alignment.CenterVertically),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (group.totalUnrealizedPnL != null || group.totalCurrentValue.compareTo(group.totalInvested) != 0) {
                Text(
                    text = "Value:",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.muted,
                )
                MoneyText(
                    amount = group.totalCurrentValue,
                    showValues = showValues,
                    style = MoneyTextStyle.Body,
                    currencyCode = group.baseCurrency,
                )
            } else {
                Text(
                    text = "Invested:",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.muted,
                )
                MoneyText(
                    amount = group.totalInvested,
                    showValues = showValues,
                    style = MoneyTextStyle.Body,
                    currencyCode = group.baseCurrency,
                )
            }
        }
    }
}

@Composable
private fun AssetCard(
    asset: AssetUiModel,
    showValues: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalOpenFolioColors.current
    val typography = MaterialTheme.typography
    val isNonUnitized = asset.assetClass in NON_UNITIZED_CLASSES

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .border(1.dp, colors.border, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        color = colors.surface,
        tonalElevation = 1.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Row 1: Name, Class Badge, Status
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = asset.displayName,
                        style = typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.content,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    val methodTag = when (asset.valuationMethod) {
                        ValuationMethod.FIXED_INCOME_ACCRUAL -> " • Accrued"
                        ValuationMethod.DEPRECIATION_MODEL -> " • IDV"
                        ValuationMethod.LIABILITY_AMORTIZATION -> " • Liability"
                        ValuationMethod.APPRAISAL -> " • Appraised"
                        ValuationMethod.BALANCE_LEDGER -> " • Balance"
                        else -> ""
                    }
                    Text(
                        text = "${asset.assetClass.toDisplayTitle()}$methodTag",
                        style = typography.labelSmall,
                        color = colors.muted,
                    )
                }

                val statusBadgeText = when {
                    asset.status == AssetStatus.SOLD || (!isNonUnitized && asset.totalQuantity.compareTo(BigDecimal.ZERO) == 0 && asset.totalInvested.compareTo(BigDecimal.ZERO) == 0) -> "Sold Out"
                    asset.status == AssetStatus.MATURED -> "Matured"
                    asset.status == AssetStatus.CLOSED -> "Closed"
                    else -> null
                }
                if (statusBadgeText != null) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(colors.border)
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = statusBadgeText,
                            style = typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                            color = colors.muted,
                        )
                    }
                }
            }

            // Row 2: Metrics Grid
            val firstColLabel = when {
                asset.isLiability -> "OUTSTANDING"
                asset.assetClass == AssetClass.CASH -> "BALANCE"
                isNonUnitized -> "PRINCIPAL"
                else -> "HOLDINGS"
            }
            val firstColValueText = if (!showValues) {
                "— — —"
            } else if (asset.isLiability || isNonUnitized) {
                formatCurrency(asset.currentValue ?: asset.totalInvested, asset.currency)
            } else {
                formatQuantityDisplay(asset.totalQuantity)
            }
            val secondColLabel = if (asset.isLiability) "SANCTIONED" else "INVESTED"
            val thirdColLabel = when {
                asset.isLiability -> "INTEREST PAID"
                asset.valuationMethod == ValuationMethod.FIXED_INCOME_ACCRUAL -> "INCOME"
                else -> "REALIZED P&L"
            }
            val thirdColAmount = when {
                asset.isLiability -> asset.realizedPnL
                asset.valuationMethod == ValuationMethod.FIXED_INCOME_ACCRUAL ->
                    asset.totalIncome.add(asset.realizedPnL)
                else -> asset.realizedPnL
            }

            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                if (maxWidth < 300.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = firstColLabel,
                                    style = typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                    color = colors.muted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = firstColValueText,
                                    style = typography.bodyMedium.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        fontFeatureSettings = "tnum",
                                    ),
                                    color = colors.content,
                                )
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                horizontalAlignment = Alignment.End,
                            ) {
                                Text(
                                    text = secondColLabel,
                                    style = typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                    color = colors.muted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                MoneyText(
                                    amount = asset.totalInvested,
                                    showValues = showValues,
                                    style = MoneyTextStyle.Body,
                                    currencyCode = asset.currency,
                                )
                            }
                        }
                        Column {
                            Text(
                                text = thirdColLabel,
                                style = typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                color = colors.muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            RealizedPnLDisplay(
                                realizedPnL = thirdColAmount,
                                showValues = showValues,
                                currencyCode = asset.currency,
                            )
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = firstColLabel,
                                style = typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                color = colors.muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = firstColValueText,
                                style = typography.bodyMedium.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontFeatureSettings = "tnum",
                                ),
                                color = colors.content,
                            )
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = secondColLabel,
                                style = typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                color = colors.muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            MoneyText(
                                amount = asset.totalInvested,
                                showValues = showValues,
                                style = MoneyTextStyle.Body,
                                currencyCode = asset.currency,
                            )
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.End,
                        ) {
                            Text(
                                text = thirdColLabel,
                                style = typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                color = colors.muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            RealizedPnLDisplay(
                                realizedPnL = thirdColAmount,
                                showValues = showValues,
                                currencyCode = asset.currency,
                            )
                        }
                    }
                }
            }

            // Row 3: Live Current Value / Accrued Value, Unrealized P&L & XIRR
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = colors.background,
                shape = RoundedCornerShape(8.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text(
                            text = if (asset.isLiability) "REMAINING DEBT" else "CURRENT VALUE",
                            style = typography.labelSmall.copy(fontSize = typography.labelSmall.fontSize * 0.9f),
                            color = colors.muted,
                        )
                        if (asset.currentValue != null) {
                            MoneyText(
                                amount = asset.currentValue,
                                showValues = showValues,
                                style = MoneyTextStyle.Body,
                                currencyCode = asset.currency,
                            )
                            if (showValues && asset.dayChangePercent != null) {
                                val isDayUp = asset.dayChangePercent >= BigDecimal.ZERO
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = "1D ${if (isDayUp) "▲" else "▼"}",
                                        style = typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                        color = if (isDayUp) colors.gainGlyph else colors.lossGlyph,
                                    )
                                    Text(
                                        text = "${asset.dayChangePercent.abs().setScale(2, RoundingMode.HALF_UP).toPlainString()}%",
                                        style = typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                        color = colors.content,
                                    )
                                }
                            }
                        } else {
                            Text(
                                text = "Unquoted (Tap to update)",
                                style = typography.bodySmall.copy(
                                    fontFeatureSettings = "tnum",
                                    fontWeight = FontWeight.Medium,
                                ),
                                color = colors.muted,
                            )
                        }
                    }

                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = if (asset.xirrPercent != null) "UNREALIZED • XIRR" else "UNREALIZED P&L",
                            style = typography.labelSmall.copy(fontSize = typography.labelSmall.fontSize * 0.9f),
                            color = colors.muted,
                        )
                        if (asset.unrealizedPnL != null) {
                            RealizedPnLDisplay(
                                realizedPnL = asset.unrealizedPnL,
                                showValues = showValues,
                                currencyCode = asset.currency,
                                percent = asset.unrealizedPnLPercent,
                            )
                        } else {
                            Text(
                                text = "— — —",
                                style = typography.bodySmall.copy(
                                    fontFeatureSettings = "tnum",
                                    fontWeight = FontWeight.Medium,
                                ),
                                color = colors.muted,
                            )
                        }
                        if (showValues && asset.xirrPercent != null) {
                            val xirrPos = asset.xirrPercent >= BigDecimal.ZERO
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = if (xirrPos) "▲" else "▼",
                                    style = typography.labelSmall,
                                    color = if (xirrPos) colors.gainGlyph else colors.lossGlyph,
                                )
                                Text(
                                    text = "XIRR ${asset.xirrPercent.abs().setScale(1, RoundingMode.HALF_UP).toPlainString()}%",
                                    style = typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    color = colors.content,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private val NON_UNITIZED_CLASSES = setOf(
    AssetClass.FD,
    AssetClass.RD,
    AssetClass.PPF,
    AssetClass.EPF,
    AssetClass.HOUSE,
    AssetClass.LAND,
    AssetClass.VEHICLE,
    AssetClass.CASH,
    AssetClass.LOAN,
    AssetClass.CREDIT_CARD,
)

@Composable
fun RealizedPnLDisplay(
    realizedPnL: BigDecimal,
    showValues: Boolean,
    modifier: Modifier = Modifier,
    currencyCode: String = "INR",
    percent: BigDecimal? = null,
) {
    val colors = LocalOpenFolioColors.current
    val typography = MaterialTheme.typography
    val isPositive = realizedPnL > BigDecimal.ZERO
    val isNegative = realizedPnL < BigDecimal.ZERO

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (showValues && (isPositive || isNegative)) {
            Text(
                text = if (isPositive) "▲" else "▼",
                style = typography.bodySmall,
                color = if (isPositive) colors.gainGlyph else colors.lossGlyph,
            )
        }
        MoneyText(
            amount = realizedPnL.abs(),
            showValues = showValues,
            style = MoneyTextStyle.Body,
            currencyCode = currencyCode,
        )
        if (showValues && percent != null) {
            Text(
                text = "(${percent.abs().setScale(1, RoundingMode.HALF_UP).toPlainString()}%)",
                style = typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = colors.muted,
            )
        }
    }
}

@Composable
private fun EmptyAssetsView(
    onImportClick: () -> Unit,
    modifier: Modifier = Modifier,
    onAddManually: (() -> Unit)? = null,
) {
    val colors = LocalOpenFolioColors.current

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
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
                    imageVector = Icons.Filled.AccountBalanceWallet,
                    contentDescription = null,
                    tint = colors.brand,
                    modifier = Modifier.size(36.dp),
                )
            }

            Text(
                text = "No assets yet",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = colors.content,
                textAlign = TextAlign.Center,
            )

            Text(
                text = "Import a statement or add transactions to see your holdings, cost basis, and realized returns.",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.muted,
                textAlign = TextAlign.Center,
            )

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (onAddManually != null) {
                    Button(
                        onClick = onAddManually,
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.brand,
                            contentColor = colors.onAccent,
                        ),
                    ) {
                        Text("Add Manually")
                    }
                }
                OutlinedButton(
                    onClick = onImportClick,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, colors.brand),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = colors.brand,
                    ),
                ) {
                    Text("Import a statement")
                }
            }
        }
    }
}

internal fun formatQuantityDisplay(quantity: BigDecimal): String {
    val clean = quantity.stripTrailingZeros().toPlainString()
    return clean
}
