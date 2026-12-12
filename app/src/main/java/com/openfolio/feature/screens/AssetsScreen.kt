package com.openfolio.feature.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.outlined.ShowChart
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.CurrencyBitcoin
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.openfolio.core.data.local.entity.AssetClass
import com.openfolio.core.data.local.entity.AssetEntity
import com.openfolio.core.data.local.entity.AssetStatus
import com.openfolio.core.data.local.entity.TransactionType
import com.openfolio.core.ui.components.AnimatedSearchField
import com.openfolio.core.ui.components.CircleHeaderIconButton
import com.openfolio.core.ui.components.DeltaIndicator
import com.openfolio.core.ui.components.ManualEntryBottomSheet
import com.openfolio.core.ui.components.ManualTransactionInput
import com.openfolio.core.ui.components.MarketSyncHeaderButton
import com.openfolio.core.ui.components.MoneyText
import com.openfolio.core.ui.components.MoneyTextStyle
import com.openfolio.core.ui.components.OpenFolioScreenHeader
import com.openfolio.core.ui.components.SectionSurfaceCard
import com.openfolio.core.ui.components.SourceTrailBottomSheet
import com.openfolio.core.ui.components.StatusPill
import com.openfolio.core.ui.components.formatCurrency
import com.openfolio.core.ui.components.responsiveHorizontalPadding
import com.openfolio.core.ui.components.withTabularFigures
import com.openfolio.core.ui.theme.LocalOpenFolioColors
import com.openfolio.feature.assets.AssetGroup
import com.openfolio.feature.assets.AssetGroupingMode
import com.openfolio.feature.assets.AssetSortOption
import com.openfolio.feature.assets.AssetUiModel
import com.openfolio.feature.assets.AssetsUiState
import com.openfolio.feature.assets.AssetsViewModel
import com.openfolio.feature.assets.toDisplayTitle
import com.openfolio.finance.model.ValuationMethod
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import kotlinx.coroutines.launch

@Composable
fun AssetsScreen(
    viewModel: AssetsViewModel,
    onAssetClick: (String) -> Unit,
    onImportClick: () -> Unit,
    modifier: Modifier = Modifier,
    existingAssets: List<AssetEntity> = emptyList(),
    onSaveManualTransaction: ((String, AssetClass, TransactionType, LocalDate, BigDecimal, BigDecimal, BigDecimal, BigDecimal, BigDecimal, String?, String?, String?) -> Unit)? = null,
    onSaveManualTransactionResult: (suspend (ManualTransactionInput) -> Result<Unit>)? = null,
    compactMode: Boolean = false,
    onOpenDocumentPage: (String, Int?) -> Unit = { _, _ -> },
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val viewExistingAssets by viewModel.existingAssets.collectAsStateWithLifecycle()
    val sourceTrailState by viewModel.sourceTrailState.collectAsStateWithLifecycle()
    val resolvedExistingAssets = existingAssets.ifEmpty { viewExistingAssets }
    val colors = LocalOpenFolioColors.current
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    var showManualTransactionDialog by rememberSaveable { mutableStateOf(false) }
    var searchVisible by rememberSaveable { mutableStateOf(false) }
    var sortMenuExpanded by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = colors.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            OpenFolioScreenHeader(
                title = "Assets",
                subtitle = if (!uiState.isEmpty) {
                    "Your portfolio at a glance • ${uiState.totalHoldingsCount} holdings"
                } else {
                    "Your portfolio at a glance"
                },
            ) {
                if (!uiState.isEmpty) {
                    MarketSyncHeaderButton(
                        isSyncing = uiState.marketSyncState.isSyncing,
                        onClick = {
                            viewModel.refreshMarketPrices(forceRefresh = true) { summary ->
                                summary.statusMessage?.let { msg ->
                                    coroutineScope.launch { snackbarHostState.showSnackbar(msg) }
                                }
                            }
                        },
                    )
                    CircleHeaderIconButton(
                        icon = Icons.Filled.Search,
                        contentDescription = "Search assets",
                        onClick = {
                            if (searchVisible && searchQuery.isNotEmpty()) {
                                viewModel.onSearchQueryChange("")
                            }
                            searchVisible = !searchVisible
                        },
                        isActive = searchVisible || searchQuery.isNotEmpty(),
                    )
                    Box {
                        CircleHeaderIconButton(
                            icon = Icons.AutoMirrored.Filled.Sort,
                            contentDescription = "Sort assets",
                            onClick = { sortMenuExpanded = true },
                            isActive = sortMenuExpanded,
                        )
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
                                        viewModel.onSelectSortOption(option)
                                        sortMenuExpanded = false
                                    },
                                )
                            }
                        }
                    }
                    CircleHeaderIconButton(
                        icon = if (uiState.showValues) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                        contentDescription = if (uiState.showValues) "Hide values" else "Show values",
                        onClick = viewModel::toggleValuesVisibility,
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
                EmptyAssetsView(
                    onImportClick = onImportClick,
                    onAddManually = { showManualTransactionDialog = true },
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                )
            }
            else -> {
                AssetsContent(
                    uiState = uiState,
                    searchQuery = searchQuery,
                    searchVisible = searchVisible || searchQuery.isNotEmpty(),
                    compactMode = compactMode,
                    onSearchQueryChange = viewModel::onSearchQueryChange,
                    onSelectAssetClass = viewModel::onSelectAssetClass,
                    onSelectGroupingMode = viewModel::onSelectGroupingMode,
                    onSelectAccountId = viewModel::onSelectAccountId,
                    onAssetClick = onAssetClick,
                    onAssetLongClick = viewModel::openAssetSourceTrail,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                )
            }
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

        sourceTrailState?.let { trailState ->
            SourceTrailBottomSheet(
                state = trailState,
                showValues = uiState.showValues,
                onDismiss = viewModel::dismissSourceTrail,
                onOpenDocumentPage = onOpenDocumentPage,
                onNavigateToAsset = onAssetClick,
            )
        }
    }
}

@Composable
private fun AssetsContent(
    uiState: AssetsUiState,
    searchQuery: String,
    searchVisible: Boolean,
    compactMode: Boolean,
    onSearchQueryChange: (String) -> Unit,
    onSelectAssetClass: (AssetClass?) -> Unit,
    onSelectGroupingMode: (AssetGroupingMode) -> Unit = {},
    onSelectAccountId: (String?) -> Unit = {},
    onAssetClick: (String) -> Unit,
    onAssetLongClick: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val colors = LocalOpenFolioColors.current
    val listState = rememberLazyListState()
    val expandedGroups = remember { mutableStateMapOf<String, Boolean>() }

    LaunchedEffect(searchQuery) {
        if (searchQuery.isNotBlank()) {
            listState.scrollToItem(0)
        }
    }

    fun isGroupExpanded(groupKey: String): Boolean {
        if (uiState.selectedClass != null ||
            uiState.selectedAccountId != null ||
            searchQuery.isNotBlank() ||
            uiState.groupedAssets.size <= 1
        ) {
            return true
        }
        return expandedGroups[groupKey] ?: true
    }

    BoxWithConstraints(modifier = modifier) {
        val isWide = maxWidth >= 600.dp
        val columns = if (isWide) 2 else 1
        val horizontalPadding = responsiveHorizontalPadding(maxWidth)
        val verticalGap = if (compactMode) 10.dp else 12.dp

        Column(modifier = Modifier.fillMaxSize()) {
            AnimatedSearchField(
                visible = searchVisible,
                query = searchQuery,
                onQueryChange = onSearchQueryChange,
                placeholder = "Search assets by name, ticker, or class...",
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
                item(key = "assets_hero_banner") {
                    PortfolioSummaryBanner(uiState = uiState)
                }

                if (uiState.marketSyncState.isSyncing ||
                    uiState.marketSyncState.lastSuccessAtMillis != null ||
                    uiState.marketSyncState.lastErrorMessage != null
                ) {
                    item(key = "assets_sync_status") {
                        MarketSyncStatusStrip(syncState = uiState.marketSyncState)
                    }
                }
            }

            item(key = "assets_filter_pills") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AssetGroupingMode.entries.forEach { mode ->
                            AssetFilterPill(
                                label = mode.label,
                                selected = uiState.groupingMode == mode,
                                onClick = { onSelectGroupingMode(mode) },
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (uiState.groupingMode == AssetGroupingMode.BY_CLASS) {
                            AssetFilterPill(
                                label = "All",
                                selected = uiState.selectedClass == null,
                                onClick = { onSelectAssetClass(null) },
                            )
                            uiState.availableClasses.forEach { assetClass ->
                                AssetFilterPill(
                                    label = assetClass.toDisplayTitle(),
                                    selected = uiState.selectedClass == assetClass,
                                    onClick = {
                                        onSelectAssetClass(if (uiState.selectedClass == assetClass) null else assetClass)
                                    },
                                )
                            }
                        } else {
                            AssetFilterPill(
                                label = "All Accounts",
                                selected = uiState.selectedAccountId == null,
                                onClick = { onSelectAccountId(null) },
                            )
                            uiState.availableAccounts.forEach { account ->
                                AssetFilterPill(
                                    label = account.name,
                                    selected = uiState.selectedAccountId == account.id,
                                    onClick = {
                                        onSelectAccountId(if (uiState.selectedAccountId == account.id) null else account.id)
                                    },
                                )
                            }
                        }
                    }

                    if (uiState.groupedAssets.size > 1 &&
                        uiState.selectedClass == null &&
                        uiState.selectedAccountId == null &&
                        uiState.searchQuery.isBlank()
                    ) {
                        val allExpanded = uiState.groupedAssets.all { isGroupExpanded(it.groupKey) }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Sorted by ${uiState.sortOption.displayName}",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.muted,
                            )
                            TextButton(
                                onClick = {
                                    val target = !allExpanded
                                    uiState.groupedAssets.forEach { g ->
                                        expandedGroups[g.groupKey] = target
                                    }
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            ) {
                                Text(
                                    text = if (allExpanded) "Collapse All" else "Expand All",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.brand,
                                )
                            }
                        }
                    }
                }
            }

            if (uiState.groupedAssets.isEmpty()) {
                item(key = "no_search_results") {
                    SectionSurfaceCard(
                        contentPadding = PaddingValues(vertical = 32.dp, horizontal = 20.dp),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "No matching assets found",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.content,
                            )
                            Text(
                                text = "Try adjusting your search query or class filter.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.muted,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            } else {
                uiState.groupedAssets.forEachIndexed { groupIndex, group ->
                    val expanded = isGroupExpanded(group.groupKey)
                    val groupColor = colors.chartPalette[groupIndex % colors.chartPalette.size]

                    if (groupIndex > 0) {
                        item(key = "group_spacer_${group.groupKey}") {
                            Spacer(modifier = Modifier.height(6.dp))
                        }
                    }

                    item(key = "group_card_${group.groupKey}") {
                        AssetClassGroupCard(
                            group = group,
                            portfolioTotalValue = uiState.totalPortfolioCurrentValue,
                            accentColor = groupColor,
                            showValues = uiState.showValues,
                            expanded = expanded,
                            onToggleExpand = {
                                expandedGroups[group.groupKey] = !expanded
                            },
                        )
                    }

                    if (expanded) {
                        if (columns == 1) {
                            items(
                                items = group.assets,
                                key = { it.id },
                            ) { asset ->
                                IndentedGroupChildContainer(accentColor = groupColor) {
                                    AssetCard(
                                        asset = asset,
                                        accentColor = groupColor,
                                        showValues = uiState.showValues,
                                        compactMode = compactMode,
                                        onClick = { onAssetClick(asset.id) },
                                        onLongClick = { onAssetLongClick(asset.id) },
                                    )
                                }
                            }
                        } else {
                            val rows = group.assets.chunked(2)
                            items(
                                items = rows,
                                key = { row -> row.joinToString("_") { it.id } },
                            ) { rowAssets ->
                                IndentedGroupChildContainer(accentColor = groupColor) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        AssetCard(
                                            asset = rowAssets[0],
                                            accentColor = groupColor,
                                            showValues = uiState.showValues,
                                            compactMode = compactMode,
                                            onClick = { onAssetClick(rowAssets[0].id) },
                                            onLongClick = { onAssetLongClick(rowAssets[0].id) },
                                            modifier = Modifier.weight(1f),
                                        )
                                        if (rowAssets.size > 1) {
                                            AssetCard(
                                                asset = rowAssets[1],
                                                accentColor = groupColor,
                                                showValues = uiState.showValues,
                                                compactMode = compactMode,
                                                onClick = { onAssetClick(rowAssets[1].id) },
                                                onLongClick = { onAssetLongClick(rowAssets[1].id) },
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

                item(key = "assets_insight_strip") {
                    PortfolioInsightStrip(uiState = uiState)
                }
            }
        }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PortfolioSummaryBanner(uiState: AssetsUiState) {
    val colors = LocalOpenFolioColors.current
    val shape = RoundedCornerShape(20.dp)

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = shape,
        color = Color.Transparent,
        border = BorderStroke(1.dp, colors.border),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    brush = Brush.linearGradient(
                        colors = listOf(colors.heroSoftStart, colors.heroSoftEnd),
                    ),
                ),
        ) {
            // Subtle rising-bar & trend graphic on the right
            Canvas(
                modifier = Modifier
                    .matchParentSize()
                    .padding(end = 18.dp, bottom = 14.dp),
            ) {
                val barCount = 5
                val barWidth = 10.dp.toPx()
                val gap = 6.dp.toPx()
                val totalWidth = barCount * barWidth + (barCount - 1) * gap
                val startX = (size.width - totalWidth).coerceAtLeast(0f)
                val maxH = size.height * 0.56f
                val factors = listOf(0.28f, 0.42f, 0.56f, 0.72f, 0.96f)
                val topCenters = mutableListOf<Offset>()

                factors.forEachIndexed { i, factor ->
                    val h = maxH * factor
                    val x = startX + i * (barWidth + gap)
                    val y = size.height - h
                    drawRoundRect(
                        color = colors.brand.copy(alpha = 0.14f + i * 0.04f),
                        topLeft = Offset(x, y),
                        size = Size(barWidth, h),
                        cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                    )
                    topCenters.add(Offset(x + barWidth / 2f, y - 6.dp.toPx()))
                }
                if (topCenters.size >= 2) {
                    val linePath = Path().apply {
                        moveTo(topCenters.first().x, topCenters.first().y)
                        topCenters.drop(1).forEach { lineTo(it.x, it.y) }
                    }
                    drawPath(
                        path = linePath,
                        color = colors.brand.copy(alpha = 0.35f),
                        style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Total Portfolio Value",
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.muted,
                )

                MoneyText(
                    amount = uiState.totalPortfolioCurrentValue,
                    style = MoneyTextStyle.Display,
                    showValues = uiState.showValues,
                    currencyCode = uiState.baseCurrency,
                    color = colors.content,
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (uiState.totalPortfolioUnrealizedPnL != null) {
                        val pnl = uiState.totalPortfolioUnrealizedPnL
                        val isGain = pnl >= BigDecimal.ZERO
                        val pct = if (uiState.totalPortfolioInvested > BigDecimal.ZERO) {
                            pnl.multiply(BigDecimal("100"))
                                .divide(uiState.totalPortfolioInvested, 1, RoundingMode.HALF_UP)
                                .abs()
                                .toPlainString() + "%"
                        } else {
                            ""
                        }
                        val pctPart = if (pct.isNotEmpty()) " ($pct)" else ""
                        DeltaIndicator(
                            text = if (uiState.showValues) {
                                "${formatCurrency(pnl.abs(), uiState.baseCurrency)}$pctPart unrealized"
                            } else {
                                "— — unrealized"
                            },
                            isPositive = isGain,
                            textStyle = MaterialTheme.typography.labelMedium,
                            pillBackground = colors.surface.copy(alpha = 0.85f),
                        )
                    } else if (uiState.totalPortfolioInvested > BigDecimal.ZERO) {
                        Surface(
                            shape = RoundedCornerShape(50.dp),
                            color = colors.surface.copy(alpha = 0.85f),
                        ) {
                            Text(
                                text = if (uiState.showValues) {
                                    "Invested ${formatCurrency(uiState.totalPortfolioInvested, uiState.baseCurrency)}"
                                } else {
                                    "Invested — —"
                                },
                                style = MaterialTheme.typography.labelMedium.withTabularFigures(),
                                color = colors.content,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }

                    if (uiState.totalPortfolioLiabilities > BigDecimal.ZERO) {
                        Surface(
                            shape = RoundedCornerShape(50.dp),
                            color = colors.lossSubtle,
                        ) {
                            Text(
                                text = if (uiState.showValues) {
                                    "Debt ${formatCurrency(uiState.totalPortfolioLiabilities, uiState.baseCurrency)}"
                                } else {
                                    "Debt — —"
                                },
                                style = MaterialTheme.typography.labelMedium.withTabularFigures(),
                                color = colors.content,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AssetFilterPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalOpenFolioColors.current
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (selected) colors.brand else colors.surface,
        border = if (selected) null else BorderStroke(1.dp, colors.border),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = if (selected) colors.onAccent else colors.content,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            maxLines = 1,
        )
    }
}

@Composable
private fun IndentedGroupChildContainer(
    accentColor: Color,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .drawBehind {
                val railX = 5.dp.toPx()
                val verticalInset = 4.dp.toPx()
                if (size.height > verticalInset * 2f) {
                    drawLine(
                        color = accentColor.copy(alpha = 0.36f),
                        start = Offset(railX, verticalInset),
                        end = Offset(railX, size.height - verticalInset),
                        strokeWidth = 2.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }
            }
            .padding(start = 14.dp),
    ) {
        content()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AssetClassGroupCard(
    group: AssetGroup,
    portfolioTotalValue: BigDecimal,
    accentColor: Color,
    showValues: Boolean,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
) {
    val colors = LocalOpenFolioColors.current
    val typography = MaterialTheme.typography
    val gainLoss = group.totalUnrealizedPnL ?: group.totalRealizedPnL
    val returnPct = if (group.totalInvested > BigDecimal.ZERO) {
        gainLoss.multiply(BigDecimal("100"))
            .divide(group.totalInvested, 1, RoundingMode.HALF_UP)
    } else {
        null
    }
    val weightFraction = if (portfolioTotalValue > BigDecimal.ZERO) {
        group.totalCurrentValue
            .divide(portfolioTotalValue, 4, RoundingMode.HALF_UP)
            .toFloat()
            .coerceIn(0f, 1f)
    } else {
        0f
    }
    val weightPercentLabel = if (portfolioTotalValue > BigDecimal.ZERO && group.totalCurrentValue > BigDecimal.ZERO) {
        group.totalCurrentValue
            .multiply(BigDecimal("100"))
            .divide(portfolioTotalValue, 1, RoundingMode.HALF_UP)
            .stripTrailingZeros()
            .toPlainString()
    } else {
        null
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(),
        shape = RoundedCornerShape(16.dp),
        color = colors.surfaceSubtle,
        border = BorderStroke(
            width = 1.dp,
            color = accentColor.copy(alpha = if (colors.isDark) 0.42f else 0.28f),
        ),
        onClick = onToggleExpand,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(accentColor.copy(alpha = if (colors.isDark) 0.14f else 0.08f))
                .drawBehind {
                    drawRect(
                        color = accentColor,
                        topLeft = Offset.Zero,
                        size = Size(4.dp.toPx(), size.height),
                    )
                }
                .padding(start = 16.dp, end = 14.dp, top = 14.dp, bottom = 12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(accentColor.copy(alpha = if (colors.isDark) 0.24f else 0.16f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (group.isAccountGroup) {
                            Icons.Filled.AccountBalance
                        } else {
                            assetClassIcon(group.assetClass)
                        },
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(21.dp),
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = group.title,
                        style = typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = colors.content,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(50.dp),
                            color = colors.surface,
                            border = BorderStroke(1.dp, colors.border),
                        ) {
                            Text(
                                text = "${group.assets.size} holding${if (group.assets.size == 1) "" else "s"}",
                                style = typography.labelSmall.withTabularFigures(),
                                color = colors.muted,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                        if (weightPercentLabel != null) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50.dp))
                                    .background(accentColor.copy(alpha = if (colors.isDark) 0.24f else 0.14f))
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                            ) {
                                Text(
                                    text = "$weightPercentLabel% share",
                                    style = typography.labelSmall.copy(fontWeight = FontWeight.SemiBold).withTabularFigures(),
                                    color = accentColor,
                                )
                            }
                        }
                    }
                }

                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    MoneyText(
                        amount = group.totalCurrentValue,
                        showValues = showValues,
                        textStyleOverride = typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        currencyCode = group.baseCurrency,
                        color = colors.content,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (returnPct != null && showValues) {
                        val isPos = returnPct >= BigDecimal.ZERO
                        DeltaIndicator(
                            text = "${returnPct.abs().toPlainString()}%",
                            isPositive = isPos,
                            textStyle = typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        )
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.border),
                    modifier = Modifier.size(28.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                            contentDescription = if (expanded) "Collapse" else "Expand",
                            tint = colors.content,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            if (weightFraction > 0f) {
                Spacer(modifier = Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(CircleShape)
                        .background(colors.surface.copy(alpha = 0.85f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(weightFraction)
                            .height(5.dp)
                            .clip(CircleShape)
                            .background(accentColor),
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(thickness = 1.dp, color = colors.border.copy(alpha = 0.7f))
            Spacer(modifier = Modifier.height(8.dp))

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "Invested",
                        style = typography.labelSmall,
                        color = colors.muted,
                    )
                    MoneyText(
                        amount = group.totalInvested,
                        showValues = showValues,
                        textStyleOverride = typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                        currencyCode = group.baseCurrency,
                        color = colors.content,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = if (group.totalUnrealizedPnL != null) "Unrealized" else "Realized",
                        style = typography.labelSmall,
                        color = colors.muted,
                    )
                    RealizedPnLDisplay(
                        realizedPnL = gainLoss,
                        showValues = showValues,
                        currencyCode = group.baseCurrency,
                        textStyleOverride = typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
private fun AssetCard(
    asset: AssetUiModel,
    accentColor: Color,
    showValues: Boolean,
    compactMode: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val colors = LocalOpenFolioColors.current
    val typography = MaterialTheme.typography
    val isNonUnitized = asset.assetClass in NON_UNITIZED_CLASSES
    val isMarketTrackable = asset.assetClass in MARKET_TRACKED_IDENTIFIER_CLASSES &&
        asset.status == AssetStatus.ACTIVE &&
        asset.totalQuantity > BigDecimal.ZERO

    val statusBadgeText = when {
        asset.status == AssetStatus.SOLD ||
            (!isNonUnitized && asset.totalQuantity.compareTo(BigDecimal.ZERO) == 0 && asset.totalInvested.compareTo(BigDecimal.ZERO) == 0) ->
            "Sold Out"
        asset.status == AssetStatus.MATURED -> "Matured"
        asset.status == AssetStatus.CLOSED -> "Closed"
        else -> null
    }
    val methodTag = when (asset.valuationMethod) {
        ValuationMethod.FIXED_INCOME_ACCRUAL -> "Accrued"
        ValuationMethod.DEPRECIATION_MODEL -> "IDV"
        ValuationMethod.LIABILITY_AMORTIZATION -> "Liability"
        ValuationMethod.APPRAISAL -> "Appraised"
        ValuationMethod.BALANCE_LEDGER -> "Balance"
        else -> null
    }
    val subtitleText = listOfNotNull(
        asset.displayIdentifier ?: asset.assetClass.toDisplayTitle(),
        methodTag,
    ).joinToString(" • ")

    val badgeLabel = asset.badgeSymbol
        ?.takeIf { it.isNotBlank() }
        ?: asset.displayName.filter { it.isLetterOrDigit() }.take(3).uppercase().ifBlank { "AST" }

    val firstColLabel = when {
        asset.isLiability -> "OUTSTANDING"
        asset.assetClass == AssetClass.CASH -> "BALANCE"
        asset.assetClass in setOf(AssetClass.HOUSE, AssetClass.LAND, AssetClass.VEHICLE) -> "EST. VALUE"
        isNonUnitized -> "PRINCIPAL"
        else -> "QTY"
    }
    val firstColValueText = if (!showValues) {
        "— — —"
    } else if (asset.isLiability || isNonUnitized) {
        formatCurrency(asset.currentValue ?: asset.totalInvested, asset.currency)
    } else {
        formatQuantityDisplay(asset.totalQuantity)
    }
    val avgCostText = if (
        showValues &&
        !compactMode &&
        !isNonUnitized &&
        !asset.isLiability &&
        asset.averageCost > BigDecimal.ZERO
    ) {
        "Avg ${formatCurrency(asset.averageCost, asset.currency)}"
    } else {
        null
    }

    val secondColLabel = if (asset.isLiability) "SANCTIONED" else "INVESTED"
    val showUnrealized = asset.unrealizedPnL != null
    val thirdColLabel = when {
        showUnrealized && asset.xirrPercent != null -> "GAIN • XIRR"
        showUnrealized -> "UNREALIZED"
        asset.isLiability -> "INTEREST"
        asset.valuationMethod == ValuationMethod.FIXED_INCOME_ACCRUAL -> "INCOME"
        else -> "REALIZED"
    }
    val thirdColAmount = when {
        showUnrealized -> asset.unrealizedPnL!!
        asset.isLiability -> asset.realizedPnL
        asset.valuationMethod == ValuationMethod.FIXED_INCOME_ACCRUAL ->
            asset.totalIncome.add(asset.realizedPnL)
        else -> asset.realizedPnL
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            ),
        shape = RoundedCornerShape(14.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.border),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(if (compactMode) 11.dp else 13.dp),
            verticalArrangement = Arrangement.spacedBy(if (compactMode) 8.dp else 10.dp),
        ) {
            // Top Identity + Value Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    modifier = Modifier.size(if (compactMode) 32.dp else 36.dp),
                    shape = RoundedCornerShape(10.dp),
                    color = accentColor.copy(alpha = if (colors.isDark) 0.22f else 0.12f),
                    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.26f)),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = badgeLabel,
                            style = typography.labelSmall.copy(fontWeight = FontWeight.Bold).withTabularFigures(),
                            color = accentColor,
                            maxLines = 1,
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = asset.displayName,
                        style = typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.content,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = subtitleText,
                        style = typography.labelSmall.withTabularFigures(),
                        color = colors.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val hasStatusBadges = statusBadgeText != null ||
                        asset.isPriceStale ||
                        asset.needsManualValuationReminder ||
                        (isMarketTrackable && !asset.hasMarketKey)
                    if (hasStatusBadges) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            if (statusBadgeText != null) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50.dp))
                                        .background(colors.surfaceSubtle)
                                        .padding(horizontal = 7.dp, vertical = 2.dp),
                                ) {
                                    Text(
                                        text = statusBadgeText,
                                        style = typography.labelSmall,
                                        color = colors.muted,
                                    )
                                }
                            } else if (asset.isPriceStale) {
                                StatusPill(
                                    label = formatStaleAgeBadge(asset.priceAgeHours),
                                    foreground = colors.warningGlyph,
                                    background = colors.warningSubtle,
                                    leadingIcon = Icons.Filled.Schedule,
                                )
                            } else if (asset.needsManualValuationReminder) {
                                val months = ((asset.daysSinceLastValuation ?: 180L) / 30L).coerceAtLeast(1L)
                                StatusPill(
                                    label = "Update (${months}mo)",
                                    foreground = colors.infoGlyph,
                                    background = colors.infoSubtle,
                                    leadingIcon = Icons.Filled.Schedule,
                                )
                            } else if (isMarketTrackable && !asset.hasMarketKey) {
                                StatusPill(
                                    label = "Unlinked",
                                    foreground = colors.warningGlyph,
                                    background = colors.warningSubtle,
                                )
                            }
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        if (asset.currentValue != null) {
                            MoneyText(
                                amount = asset.currentValue,
                                showValues = showValues,
                                textStyleOverride = typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                currencyCode = asset.currency,
                                color = colors.content,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (showValues && asset.dayChangePercent != null) {
                                val isDayUp = asset.dayChangePercent >= BigDecimal.ZERO
                                DeltaIndicator(
                                    text = "1D ${asset.dayChangePercent.abs().setScale(2, RoundingMode.HALF_UP).toPlainString()}%",
                                    isPositive = isDayUp,
                                    textStyle = typography.labelSmall,
                                )
                            }
                        } else {
                            val isParameterizedClass = asset.assetClass in setOf(
                                AssetClass.FD, AssetClass.RD, AssetClass.BOND,
                                AssetClass.HOUSE, AssetClass.LAND, AssetClass.VEHICLE,
                                AssetClass.NPS, AssetClass.INSURANCE, AssetClass.OTHER,
                            )
                            Text(
                                text = if (isParameterizedClass) "Cost Basis" else "Unquoted",
                                style = typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.muted,
                            )
                            Text(
                                text = if (isParameterizedClass) "Tap to configure" else "Tap to update",
                                style = typography.labelSmall,
                                color = colors.muted,
                            )
                        }
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = colors.muted,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }

            // Compact Child Metric Strip
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = colors.surfaceSubtle,
                shape = RoundedCornerShape(10.dp),
            ) {
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    val stacked = maxWidth < 280.dp
                    if (stacked) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                HoldingMetricTextColumn(
                                    label = firstColLabel,
                                    value = firstColValueText,
                                    secondaryValue = avgCostText,
                                    modifier = Modifier.weight(1f),
                                )
                                HoldingMetricMoneyColumn(
                                    label = secondColLabel,
                                    amount = asset.totalInvested,
                                    currencyCode = asset.currency,
                                    showValues = showValues,
                                    alignEnd = true,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            HoldingMetricGainColumn(
                                label = thirdColLabel,
                                amount = thirdColAmount,
                                percent = if (showUnrealized) asset.unrealizedPnLPercent else null,
                                xirrPercent = asset.xirrPercent,
                                currencyCode = asset.currency,
                                showValues = showValues,
                                alignEnd = false,
                            )
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            HoldingMetricTextColumn(
                                label = firstColLabel,
                                value = firstColValueText,
                                secondaryValue = avgCostText,
                                modifier = Modifier.weight(1f),
                            )
                            HoldingMetricMoneyColumn(
                                label = secondColLabel,
                                amount = asset.totalInvested,
                                currencyCode = asset.currency,
                                showValues = showValues,
                                alignEnd = false,
                                modifier = Modifier.weight(1f),
                            )
                            HoldingMetricGainColumn(
                                label = thirdColLabel,
                                amount = thirdColAmount,
                                percent = if (showUnrealized) asset.unrealizedPnLPercent else null,
                                xirrPercent = asset.xirrPercent,
                                currencyCode = asset.currency,
                                showValues = showValues,
                                alignEnd = true,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HoldingMetricTextColumn(
    label: String,
    value: String,
    secondaryValue: String?,
    modifier: Modifier = Modifier,
) {
    val colors = LocalOpenFolioColors.current
    val typography = MaterialTheme.typography
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = typography.labelSmall,
            color = colors.muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = value,
            style = typography.bodySmall.copy(fontWeight = FontWeight.SemiBold).withTabularFigures(),
            color = colors.content,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (secondaryValue != null) {
            Text(
                text = secondaryValue,
                style = typography.labelSmall.withTabularFigures(),
                color = colors.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun HoldingMetricMoneyColumn(
    label: String,
    amount: BigDecimal,
    currencyCode: String,
    showValues: Boolean,
    alignEnd: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = LocalOpenFolioColors.current
    val typography = MaterialTheme.typography
    Column(
        modifier = modifier,
        horizontalAlignment = if (alignEnd) Alignment.End else Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = label,
            style = typography.labelSmall,
            color = colors.muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        MoneyText(
            amount = amount,
            showValues = showValues,
            textStyleOverride = typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
            currencyCode = currencyCode,
            color = colors.content,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun HoldingMetricGainColumn(
    label: String,
    amount: BigDecimal,
    percent: BigDecimal?,
    xirrPercent: BigDecimal?,
    currencyCode: String,
    showValues: Boolean,
    alignEnd: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = LocalOpenFolioColors.current
    val typography = MaterialTheme.typography
    Column(
        modifier = modifier,
        horizontalAlignment = if (alignEnd) Alignment.End else Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = label,
            style = typography.labelSmall,
            color = colors.muted,
            textAlign = if (alignEnd) TextAlign.End else TextAlign.Start,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        RealizedPnLDisplay(
            realizedPnL = amount,
            showValues = showValues,
            currencyCode = currencyCode,
            percent = percent,
            textStyleOverride = typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
        )
        if (showValues && xirrPercent != null) {
            val xirrPos = xirrPercent >= BigDecimal.ZERO
            DeltaIndicator(
                text = "XIRR ${xirrPercent.abs().setScale(1, RoundingMode.HALF_UP).toPlainString()}%",
                isPositive = xirrPos,
                textStyle = typography.labelSmall,
            )
        }
    }
}

@Composable
private fun PortfolioInsightStrip(uiState: AssetsUiState) {
    val colors = LocalOpenFolioColors.current
    val allAssets = uiState.groupedAssets.flatMap { it.assets }
    val reminderCount = allAssets.count { it.needsManualValuationReminder && it.status == AssetStatus.ACTIVE }
    val missingKeyCount = allAssets.count {
        it.status == AssetStatus.ACTIVE &&
            it.assetClass in setOf(AssetClass.STOCK, AssetClass.MUTUAL_FUND, AssetClass.CRYPTO, AssetClass.REIT_INVIT, AssetClass.ESOP_RSU) &&
            !it.hasMarketKey
    }
    val staleCount = allAssets.count { it.isPriceStale && it.status == AssetStatus.ACTIVE }
    val unquotedCount = allAssets.count { it.currentValue == null && !it.isLiability }
    val topGroup = uiState.groupedAssets.maxByOrNull { it.totalCurrentValue }

    val insightTitle: String
    val insightBody: String
    when {
        reminderCount > 0 -> {
            insightTitle = "Periodic Appraisal Reminder"
            insightBody = "$reminderCount private or illiquid holding${if (reminderCount == 1) " hasn't" else "s haven't"} been valued in 6+ months — tap to update current estimate."
        }
        missingKeyCount > 0 -> {
            insightTitle = "Link Identifiers for Live Prices"
            insightBody = "$missingKeyCount market holding${if (missingKeyCount == 1) " needs" else "s need"} a ticker, ISIN, or AMFI code in Edit Details to fetch live quotes."
        }
        staleCount > 0 -> {
            insightTitle = "Stale Quotes Detected"
            insightBody = "$staleCount holding${if (staleCount == 1) " has" else "s have"} a cached quote older than 24h — tap Refresh above to sync."
        }
        unquotedCount > 0 -> {
            insightTitle = "Valuation Reminder"
            insightBody = "$unquotedCount holding${if (unquotedCount == 1) "" else "s"} await a market valuation — tap any card to update."
        }
        topGroup != null && uiState.totalPortfolioCurrentValue > BigDecimal.ZERO -> {
            val pct = topGroup.totalCurrentValue
                .multiply(BigDecimal("100"))
                .divide(uiState.totalPortfolioCurrentValue, 0, RoundingMode.HALF_UP)
                .toInt()
            insightTitle = "Portfolio Breakdown"
            insightBody = "${topGroup.title} represent $pct% of your portfolio across ${uiState.groupedAssets.size} asset class${if (uiState.groupedAssets.size == 1) "" else "es"}."
        }
        else -> return
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.brandSubtle,
        border = BorderStroke(1.dp, colors.brand.copy(alpha = 0.2f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(colors.surface),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.Lightbulb,
                    contentDescription = null,
                    tint = colors.brand,
                    modifier = Modifier.size(18.dp),
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = insightTitle,
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.content,
                )
                Text(
                    text = insightBody,
                    style = MaterialTheme.typography.bodySmall.withTabularFigures(),
                    color = colors.muted,
                )
            }
        }
    }
}

private fun assetClassIcon(assetClass: AssetClass): ImageVector = when (assetClass) {
    AssetClass.MUTUAL_FUND -> Icons.Filled.PieChart
    AssetClass.STOCK, AssetClass.ESOP_RSU, AssetClass.REIT_INVIT -> Icons.AutoMirrored.Outlined.ShowChart
    AssetClass.BOND, AssetClass.SGB -> Icons.Filled.Shield
    AssetClass.FD, AssetClass.RD, AssetClass.PPF, AssetClass.EPF, AssetClass.NPS, AssetClass.CASH -> Icons.Filled.AccountBalance
    AssetClass.CRYPTO -> Icons.Filled.CurrencyBitcoin
    AssetClass.HOUSE, AssetClass.LAND -> Icons.Filled.Home
    AssetClass.VEHICLE -> Icons.Filled.DirectionsCar
    AssetClass.CREDIT_CARD, AssetClass.LOAN -> Icons.Filled.CreditCard
    AssetClass.INSURANCE -> Icons.Filled.Description
    AssetClass.GOLD, AssetClass.COMMODITY, AssetClass.OTHER -> Icons.Filled.Category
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

private val MARKET_TRACKED_IDENTIFIER_CLASSES = setOf(
    AssetClass.STOCK,
    AssetClass.MUTUAL_FUND,
    AssetClass.CRYPTO,
    AssetClass.REIT_INVIT,
    AssetClass.ESOP_RSU,
)

@Composable
fun RealizedPnLDisplay(
    realizedPnL: BigDecimal,
    showValues: Boolean,
    modifier: Modifier = Modifier,
    currencyCode: String = "INR",
    percent: BigDecimal? = null,
    textStyleOverride: TextStyle? = null,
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
            textStyleOverride = textStyleOverride,
            color = colors.content,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (showValues && percent != null) {
            Text(
                text = "(${percent.abs().setScale(1, RoundingMode.HALF_UP).toPlainString()}%)",
                style = typography.labelSmall.withTabularFigures(),
                color = colors.muted,
                maxLines = 1,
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
                    modifier = Modifier.size(34.dp),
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

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (onAddManually != null) {
                    Button(
                        onClick = onAddManually,
                        shape = RoundedCornerShape(12.dp),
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
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, colors.brand),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = colors.brand,
                    ),
                ) {
                    Text("Import Statement")
                }
            }
        }
    }
}

internal fun formatQuantityDisplay(quantity: BigDecimal): String {
    val clean = quantity.stripTrailingZeros().toPlainString()
    return clean
}

@Composable
private fun MarketSyncStatusStrip(
    syncState: com.openfolio.core.domain.market.MarketSyncState,
) {
    val colors = LocalOpenFolioColors.current
    val label = when {
        syncState.isSyncing -> "Refreshing live market quotes…"
        !syncState.lastErrorMessage.isNullOrBlank() -> syncState.lastErrorMessage
        syncState.lastSuccessAtMillis != null -> {
            val ageText = formatRelativeSyncTime(syncState.lastSuccessAtMillis)
            val summary = syncState.lastSummaryMessage?.let { " • $it" }.orEmpty()
            "Quotes synced $ageText$summary"
        }
        else -> return
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (!syncState.lastErrorMessage.isNullOrBlank()) colors.warningSubtle else colors.surfaceSubtle)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (syncState.isSyncing) {
            CircularProgressIndicator(
                modifier = Modifier.size(14.dp),
                color = colors.brand,
                strokeWidth = 2.dp,
            )
        } else {
            Icon(
                imageVector = Icons.Filled.Schedule,
                contentDescription = null,
                tint = if (!syncState.lastErrorMessage.isNullOrBlank()) colors.warningGlyph else colors.muted,
                modifier = Modifier.size(14.dp),
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.withTabularFigures(),
            color = colors.content,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun formatStaleAgeBadge(ageHours: Long?): String = when {
    ageHours == null -> "Stale"
    ageHours < 48L -> "${ageHours}h old"
    else -> "${ageHours / 24L}d old"
}

private fun formatRelativeSyncTime(timestampMillis: Long): String {
    val diffMins = ((System.currentTimeMillis() - timestampMillis).coerceAtLeast(0L)) / 60_000L
    return when {
        diffMins < 1L -> "just now"
        diffMins < 60L -> "${diffMins}m ago"
        diffMins < 1_440L -> "${diffMins / 60L}h ago"
        else -> "${diffMins / 1_440L}d ago"
    }
}
