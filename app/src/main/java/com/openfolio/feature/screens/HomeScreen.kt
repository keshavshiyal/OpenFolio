package com.openfolio.feature.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.ShowChart
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Balance
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.openfolio.core.data.local.entity.AssetClass
import com.openfolio.core.data.local.entity.AssetEntity
import com.openfolio.core.data.local.entity.TransactionEntity
import com.openfolio.core.data.local.entity.TransactionType
import com.openfolio.core.domain.model.SourceTrailUiState
import com.openfolio.core.ui.components.AssetTypeSelectionBottomSheet
import com.openfolio.core.ui.components.CircleHeaderIconButton
import com.openfolio.core.ui.components.DeltaIndicator
import com.openfolio.core.ui.components.GroupedListCard
import com.openfolio.core.ui.components.ImportOptionsBottomSheet
import com.openfolio.core.ui.components.ManualEntryBottomSheet
import com.openfolio.core.ui.components.ManualTransactionInput
import com.openfolio.core.ui.components.MoneyText
import com.openfolio.core.ui.components.MoneyTextStyle
import com.openfolio.core.ui.components.OpenFolioBrandHeader
import com.openfolio.core.ui.components.SectionHeaderRow
import com.openfolio.core.ui.components.SectionSurfaceCard
import com.openfolio.core.ui.components.SourceTrailBottomSheet
import com.openfolio.core.ui.components.SummaryMetricTile
import com.openfolio.core.ui.components.formatCompactCurrency
import com.openfolio.core.ui.components.formatCurrency
import com.openfolio.core.ui.components.withTabularFigures
import com.openfolio.core.ui.theme.LocalOpenFolioColors
import com.openfolio.feature.home.AllocationColor
import com.openfolio.feature.home.AssetAllocation
import com.openfolio.feature.home.HomeUiState
import com.openfolio.feature.home.HomeViewModel
import com.openfolio.feature.home.IngestionState
import com.openfolio.feature.navigation.AppDestination
import com.openfolio.feature.security.LocalAppLockSessionGuard
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.launch

@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onImportSuccess: () -> Unit,
    onSettings: () -> Unit,
    onOpenHelp: () -> Unit = {},
    onOpenInbox: () -> Unit = onImportSuccess,
    onAddManually: () -> Unit = {},
    onViewAllAssets: () -> Unit = {},
    onViewAllActivity: () -> Unit = {},
    onAssetClick: (String) -> Unit = {},
    onOpenDocumentPage: (String, Int?) -> Unit = { _, _ -> },
    compactMode: Boolean = false,
    isSyncingPrices: Boolean = false,
    onRefreshPrices: (((String?) -> Unit) -> Unit)? = null,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val ingestionState by viewModel.ingestionState.collectAsStateWithLifecycle()
    val existingAssets by viewModel.existingAssets.collectAsStateWithLifecycle()
    val pendingAssetClass by viewModel.pendingAssetClass.collectAsStateWithLifecycle()
    val marketSyncState by viewModel.marketSyncState.collectAsStateWithLifecycle()
    val sourceTrailState by viewModel.sourceTrailState.collectAsStateWithLifecycle()

    HomeScreen(
        uiState = uiState,
        ingestionState = ingestionState,
        onToggleValues = viewModel::toggleValuesVisibility,
        onSelectPeriod = viewModel::selectPeriod,
        onImport = { uri, assetClass -> viewModel.ingestFile(uri, assetClass) },
        onImportSuccess = onImportSuccess,
        onIngestionHandled = viewModel::clearIngestionState,
        onSettings = onSettings,
        onOpenHelp = onOpenHelp,
        onOpenInbox = onOpenInbox,
        onAddManually = onAddManually,
        existingAssets = existingAssets,
        pendingAssetClass = pendingAssetClass,
        onPendingAssetClassChange = viewModel::setPendingAssetClass,
        onSaveManualTransaction = viewModel::recordManualTransaction,
        onSaveManualTransactionResult = viewModel::recordManualTransactionResult,
        onViewAllAssets = onViewAllAssets,
        onViewAllActivity = onViewAllActivity,
        onAssetClick = onAssetClick,
        onOpenDocumentPage = onOpenDocumentPage,
        sourceTrailState = sourceTrailState,
        onOpenNetWorthSourceTrail = viewModel::openNetWorthSourceTrail,
        onOpenTransactionSourceTrail = viewModel::openTransactionSourceTrail,
        onDismissSourceTrail = viewModel::dismissSourceTrail,
        compactMode = compactMode,
        isSyncingPrices = marketSyncState.isSyncing,
        onRefreshPrices = { onDone ->
            viewModel.refreshMarketPrices(forceRefresh = true) { summary ->
                onDone(summary.statusMessage)
            }
        },
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    uiState: HomeUiState,
    ingestionState: IngestionState,
    onToggleValues: () -> Unit,
    onSelectPeriod: (String) -> Unit,
    onImport: (Uri, AssetClass) -> Unit,
    onImportSuccess: () -> Unit,
    onIngestionHandled: () -> Unit,
    onSettings: () -> Unit,
    onOpenHelp: () -> Unit = {},
    onOpenInbox: () -> Unit = onImportSuccess,
    onAddManually: () -> Unit = {},
    existingAssets: List<AssetEntity> = emptyList(),
    pendingAssetClass: AssetClass = AssetClass.STOCK,
    onPendingAssetClassChange: ((AssetClass) -> Unit)? = null,
    onSaveManualTransaction: ((String, AssetClass, TransactionType, LocalDate, BigDecimal, BigDecimal, BigDecimal, BigDecimal, BigDecimal, String?, String?, String?) -> Unit)? = null,
    onSaveManualTransactionResult: (suspend (ManualTransactionInput) -> Result<Unit>)? = null,
    onViewAllAssets: () -> Unit = {},
    onViewAllActivity: () -> Unit = {},
    onAssetClick: (String) -> Unit = {},
    onOpenDocumentPage: (String, Int?) -> Unit = { _, _ -> },
    sourceTrailState: SourceTrailUiState? = null,
    onOpenNetWorthSourceTrail: (() -> Unit)? = null,
    onOpenTransactionSourceTrail: ((TransactionEntity) -> Unit)? = null,
    onDismissSourceTrail: (() -> Unit)? = null,
    compactMode: Boolean = false,
    isSyncingPrices: Boolean = false,
    onRefreshPrices: (((String?) -> Unit) -> Unit)? = null,
) {
    val colors = LocalOpenFolioColors.current
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    var showImportOptionsSheet by rememberSaveable { mutableStateOf(false) }
    var showAssetTypeSheet by rememberSaveable { mutableStateOf(false) }
    var showManualTransactionDialog by rememberSaveable { mutableStateOf(false) }
    var localPendingAssetClass by rememberSaveable { mutableStateOf(pendingAssetClass) }
    val resolvedPendingAssetClass = if (onPendingAssetClassChange != null) {
        pendingAssetClass
    } else {
        localPendingAssetClass
    }

    val appLockSessionGuard = LocalAppLockSessionGuard.current
    val documentPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            appLockSessionGuard?.onExternalFlowCompleted()
            uri?.let { onImport(it, resolvedPendingAssetClass) }
        },
    )

    LaunchedEffect(ingestionState) {
        when (val state = ingestionState) {
            is IngestionState.Error -> {
                snackbarHostState.showSnackbar(state.message)
                onIngestionHandled()
            }
            is IngestionState.Success -> {
                onImportSuccess()
                onIngestionHandled()
            }
            IngestionState.Idle, IngestionState.Loading -> Unit
        }
    }

    Scaffold(
        containerColor = colors.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            OpenFolioBrandHeader {
                if (onRefreshPrices != null && uiState is HomeUiState.Success) {
                    CircleHeaderIconButton(
                        icon = Icons.Filled.Refresh,
                        contentDescription = "Refresh market prices",
                        onClick = {
                            if (!isSyncingPrices) {
                                onRefreshPrices { msg ->
                                    msg?.let { text ->
                                        coroutineScope.launch { snackbarHostState.showSnackbar(text) }
                                    }
                                }
                            }
                        },
                        isActive = isSyncingPrices,
                    )
                }
                CircleHeaderIconButton(
                    icon = if (uiState.showValues) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                    contentDescription = if (uiState.showValues) "Hide values" else "Show values",
                    onClick = onToggleValues,
                    isActive = !uiState.showValues,
                )
                HomeQuickMenuButton(
                    showValues = uiState.showValues,
                    canRefreshPrices = onRefreshPrices != null && uiState is HomeUiState.Success,
                    isSyncingPrices = isSyncingPrices,
                    isImportBusy = ingestionState == IngestionState.Loading,
                    onImportStatement = { showAssetTypeSheet = true },
                    onAddManualEntry = { showManualTransactionDialog = true },
                    onRefreshPrices = {
                        if (!isSyncingPrices && onRefreshPrices != null) {
                            onRefreshPrices { msg ->
                                msg?.let { text ->
                                    coroutineScope.launch { snackbarHostState.showSnackbar(text) }
                                }
                            }
                        }
                    },
                    onViewAssets = onViewAllAssets,
                    onViewActivity = onViewAllActivity,
                    onOpenInbox = onOpenInbox,
                    onToggleValues = onToggleValues,
                    onOpenHelp = onOpenHelp,
                    onOpenSettings = onSettings,
                )
            }
        },
        floatingActionButton = {
            if (uiState is HomeUiState.Success) {
                ExtendedFloatingActionButton(
                    onClick = {
                        if (ingestionState != IngestionState.Loading) {
                            showImportOptionsSheet = true
                        }
                    },
                    icon = {
                        if (ingestionState == IngestionState.Loading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                color = colors.onAccent,
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(Icons.Filled.Add, contentDescription = null)
                        }
                    },
                    text = {
                        Text(if (ingestionState == IngestionState.Loading) "Importing" else "Import")
                    },
                    containerColor = colors.brand,
                    contentColor = colors.onAccent,
                    shape = RoundedCornerShape(16.dp),
                    expanded = true,
                )
            }
        },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { innerPadding ->
        when (uiState) {
            is HomeUiState.Loading -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = colors.brand)
                }
            }
            is HomeUiState.Empty -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                ) {
                    EmptyScreen(
                        destination = AppDestination.Home,
                        message = "No assets yet. Import a statement or add one manually.",
                        actionLabel = "Import",
                        onAction = {
                            if (ingestionState != IngestionState.Loading) {
                                showImportOptionsSheet = true
                            }
                        },
                        secondaryActionLabel = "Add Manually",
                        onSecondaryAction = { showManualTransactionDialog = true },
                        showTitle = false,
                        showLogo = true,
                    )
                }
            }
            is HomeUiState.Success -> {
                val sectionSpacing = if (compactMode) 14.dp else 18.dp
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentPadding = PaddingValues(
                        start = 20.dp,
                        top = 6.dp,
                        end = 20.dp,
                        bottom = 120.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(sectionSpacing),
                ) {
                    item(key = "home_hero") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(22.dp))
                                .combinedClickable(
                                    onClick = {},
                                    onLongClick = { onOpenNetWorthSourceTrail?.invoke() },
                                ),
                        ) {
                            NetWorthHeroCard(
                                netWorth = uiState.data.netWorth,
                                baseCurrency = uiState.baseCurrency,
                                selectedPeriod = uiState.selectedPeriod,
                                changePercent = uiState.changePercent,
                                isChangePositive = uiState.isChangePositive,
                                asOf = uiState.asOf,
                                showValues = uiState.showValues,
                                uniqueTransactionsCount = uiState.data.totalTransactions,
                                dayChangeAmount = uiState.dayChangeAmount,
                                dayChangePercent = uiState.dayChangePercent,
                            )
                        }
                    }

                    if (hasTelemetryMetrics(uiState)) {
                        item(key = "home_telemetry") {
                            HomeTelemetryGrid(uiState = uiState)
                        }
                    }

                    if (uiState.data.totalAssets > BigDecimal.ZERO) {
                        item(key = "home_period_selector") {
                            PeriodSelector(
                                selectedPeriod = uiState.selectedPeriod,
                                onSelectPeriod = onSelectPeriod,
                            )
                        }
                        item(key = "home_trend_chart") {
                            TrajectoryChartCard(
                                points = uiState.trajectoryPoints,
                                showValues = uiState.showValues,
                                baseCurrency = uiState.baseCurrency,
                                minAmount = uiState.trajectoryMinAmount,
                                maxAmount = uiState.trajectoryMaxAmount,
                                startLabel = uiState.trajectoryStartLabel,
                                endLabel = uiState.trajectoryEndLabel,
                            )
                        }
                    }

                    item(key = "home_assets_liabilities") {
                        AssetLiabilityPair(
                            totalAssets = uiState.data.totalAssets,
                            totalLiabilities = uiState.data.totalLiabilities,
                            baseCurrency = uiState.baseCurrency,
                            showValues = uiState.showValues,
                        )
                    }

                    if (uiState.data.totalAssets > BigDecimal.ZERO) {
                        item(key = "home_allocation") {
                            AllocationCard(
                                allocations = uiState.allocations,
                                onViewAll = onViewAllAssets,
                            )
                        }
                    }

                    if (uiState.data.recentActivityItems.isNotEmpty()) {
                        item(key = "home_recent_activity") {
                            RecentActivityCard(
                                items = uiState.data.recentActivityItems.take(5),
                                showValues = uiState.showValues,
                                compactMode = compactMode,
                                onViewAll = onViewAllActivity,
                                onAssetClick = onAssetClick,
                                onTransactionLongClick = onOpenTransactionSourceTrail,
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
                                "Manual entry saved. Open Inbox anytime to Undo.",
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
                    onAddManually()
                    Result.failure(IllegalStateException("Manual entry saving is not configured."))
                }
            },
        )
    }

    if (sourceTrailState != null && onDismissSourceTrail != null) {
        SourceTrailBottomSheet(
            state = sourceTrailState,
            showValues = uiState.showValues,
            onDismiss = onDismissSourceTrail,
            onOpenDocumentPage = onOpenDocumentPage,
            onNavigateToAsset = onAssetClick,
        )
    }
}

private fun hasTelemetryMetrics(uiState: HomeUiState.Success): Boolean =
    uiState.totalInvested > BigDecimal.ZERO ||
        uiState.unrealizedPnL != null ||
        uiState.portfolioXirrPercent != null ||
        uiState.realizedAndIncome.compareTo(BigDecimal.ZERO) != 0

private val DOCUMENT_MIME_TYPES = arrayOf(
    "application/pdf",
    "image/*",
    "text/csv",
    "text/comma-separated-values",
    "application/csv",
    "application/vnd.ms-excel",
    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NetWorthHeroCard(
    netWorth: BigDecimal,
    baseCurrency: String,
    selectedPeriod: String,
    changePercent: String,
    isChangePositive: Boolean,
    asOf: String,
    showValues: Boolean,
    uniqueTransactionsCount: Int,
    dayChangeAmount: BigDecimal?,
    dayChangePercent: BigDecimal?,
) {
    val colors = LocalOpenFolioColors.current
    val heroShape = RoundedCornerShape(22.dp)

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = heroShape,
        color = Color.Transparent,
        border = BorderStroke(
            1.dp,
            if (colors.isDark) colors.border else colors.heroStart.copy(alpha = 0.3f),
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    brush = Brush.linearGradient(
                        colors = listOf(colors.heroStart, colors.heroEnd),
                    ),
                ),
        ) {
            // Subtle architectural growth bar motif + ambient glow in the right corner
            val glowColor = colors.onHero.copy(alpha = if (colors.isDark) 0.07f else 0.12f)
            val motifColor = colors.onHero.copy(alpha = 0.11f)
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .padding(end = 18.dp, bottom = 14.dp)
                    .drawWithCache {
                        val center = Offset(size.width * 0.92f, size.height * 0.15f)
                        val radius = size.width * 0.55f
                        val glowBrush = Brush.radialGradient(
                            colors = listOf(glowColor, Color.Transparent),
                            center = center,
                            radius = radius,
                        )
                        val barWidth = 10.dp.toPx()
                        val barGap = 6.dp.toPx()
                        val corner = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                        val heights = floatArrayOf(0.32f, 0.45f, 0.58f, 0.76f, 1.0f)
                        val totalBarsWidth = heights.size * barWidth + (heights.size - 1) * barGap
                        val startX = (size.width - totalBarsWidth).coerceAtLeast(0f)
                        val maxBarHeight = size.height * 0.48f
                        val bars = Array(heights.size) { idx ->
                            val h = maxBarHeight * heights[idx]
                            Offset(startX + idx * (barWidth + barGap), size.height - h) to Size(barWidth, h)
                        }
                        onDrawBehind {
                            drawCircle(brush = glowBrush, center = center, radius = radius)
                            bars.forEach { (topLeft, rectSize) ->
                                drawRoundRect(
                                    color = motifColor,
                                    topLeft = topLeft,
                                    size = rectSize,
                                    cornerRadius = corner,
                                )
                            }
                        }
                    },
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Your Net Worth",
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.onHeroMuted,
                    )
                    Surface(
                        shape = RoundedCornerShape(50.dp),
                        color = colors.onHero.copy(alpha = 0.14f),
                    ) {
                        Text(
                            text = baseCurrency,
                            style = MaterialTheme.typography.labelSmall.withTabularFigures(),
                            color = colors.onHero,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }

                MoneyText(
                    amount = netWorth,
                    style = MoneyTextStyle.Display,
                    showValues = showValues,
                    currencyCode = baseCurrency,
                    color = colors.onHero,
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    DeltaIndicator(
                        text = if (showValues) "$changePercent ($selectedPeriod)" else "— —",
                        isPositive = isChangePositive,
                        textStyle = MaterialTheme.typography.labelMedium,
                        textColor = colors.onHero,
                        glyphColorOverride = if (isChangePositive) colors.heroGainGlyph else colors.heroLossGlyph,
                        pillBackground = colors.onHero.copy(alpha = 0.12f),
                    )

                    if (dayChangeAmount != null) {
                        val isDayGain = dayChangeAmount >= BigDecimal.ZERO
                        val dayAbs = dayChangeAmount.abs()
                        val dayPctStr = dayChangePercent?.let {
                            val sign = if (it >= BigDecimal.ZERO) "+" else ""
                            " ($sign${it.setScale(2, RoundingMode.HALF_UP).toPlainString()}%)"
                        }.orEmpty()
                        DeltaIndicator(
                            text = if (showValues) {
                                "1D ${formatCurrency(dayAbs, baseCurrency)}$dayPctStr"
                            } else {
                                "1D — —"
                            },
                            isPositive = isDayGain,
                            textStyle = MaterialTheme.typography.labelMedium,
                            textColor = colors.onHero,
                            glyphColorOverride = if (isDayGain) colors.heroGainGlyph else colors.heroLossGlyph,
                            pillBackground = colors.onHero.copy(alpha = 0.12f),
                        )
                    }
                }

                Text(
                    text = "$asOf • Based on $uniqueTransactionsCount unique transactions",
                    style = MaterialTheme.typography.bodySmall.withTabularFigures(),
                    color = colors.onHeroMuted,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HomeTelemetryGrid(uiState: HomeUiState.Success) {
    val colors = LocalOpenFolioColors.current
    val items = buildList {
        if (uiState.totalInvested > BigDecimal.ZERO) {
            add(
                TelemetryItem(
                    label = "Invested",
                    valueText = if (uiState.showValues) {
                        formatCurrency(uiState.totalInvested, uiState.baseCurrency)
                    } else {
                        "— — —"
                    },
                ),
            )
        }
        uiState.unrealizedPnL?.let { pnl ->
            val isGain = pnl >= BigDecimal.ZERO
            val pctSuffix = uiState.unrealizedPnLPercent?.let {
                " (${it.abs().setScale(1, RoundingMode.HALF_UP).toPlainString()}%)"
            }.orEmpty()
            add(
                TelemetryItem(
                    label = "Unrealized P&L",
                    valueText = if (uiState.showValues) {
                        "${formatCurrency(pnl.abs(), uiState.baseCurrency)}$pctSuffix"
                    } else {
                        "— — —"
                    },
                    isPositive = isGain,
                    showDeltaGlyph = uiState.showValues,
                ),
            )
        }
        uiState.portfolioXirrPercent?.let { xirr ->
            val isPos = xirr >= BigDecimal.ZERO
            add(
                TelemetryItem(
                    label = "Portfolio XIRR",
                    valueText = if (uiState.showValues) {
                        "${xirr.abs().setScale(1, RoundingMode.HALF_UP).toPlainString()}%"
                    } else {
                        "— —"
                    },
                    isPositive = isPos,
                    showDeltaGlyph = uiState.showValues,
                ),
            )
        }
        if (uiState.realizedAndIncome.compareTo(BigDecimal.ZERO) != 0) {
            val isPos = uiState.realizedAndIncome >= BigDecimal.ZERO
            add(
                TelemetryItem(
                    label = "Realized + Income",
                    valueText = if (uiState.showValues) {
                        formatCurrency(uiState.realizedAndIncome.abs(), uiState.baseCurrency)
                    } else {
                        "— — —"
                    },
                    isPositive = isPos,
                    showDeltaGlyph = uiState.showValues,
                ),
            )
        }
    }

    if (items.isEmpty()) return

    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        maxItemsInEachRow = 2,
    ) {
        items.forEachIndexed { idx, metric ->
            val accentColor = when {
                metric.showDeltaGlyph && metric.isPositive -> colors.gainGlyph
                metric.showDeltaGlyph && !metric.isPositive -> colors.lossGlyph
                idx == 0 -> colors.brand
                else -> colors.infoGlyph
            }
            Surface(
                modifier = Modifier
                    .weight(1f, fill = true),
                shape = RoundedCornerShape(16.dp),
                color = colors.surface,
                border = BorderStroke(1.dp, colors.border),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(accentColor),
                        )
                        Text(
                            text = metric.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (metric.showDeltaGlyph) {
                        DeltaIndicator(
                            text = metric.valueText,
                            isPositive = metric.isPositive,
                            textStyle = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        )
                    } else {
                        Text(
                            text = metric.valueText,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold).withTabularFigures(),
                            color = colors.content,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

private data class TelemetryItem(
    val label: String,
    val valueText: String,
    val isPositive: Boolean = true,
    val showDeltaGlyph: Boolean = false,
)

@Composable
private fun PeriodSelector(
    selectedPeriod: String,
    onSelectPeriod: (String) -> Unit,
) {
    val colors = LocalOpenFolioColors.current
    val periods = listOf("1M", "6M", "1Y", "ALL")

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = CircleShape,
        color = colors.surface,
        border = BorderStroke(1.dp, colors.border),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            periods.forEach { period ->
                val selected = selectedPeriod == period
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .clip(CircleShape)
                        .clickable { onSelectPeriod(period) },
                    shape = CircleShape,
                    color = if (selected) colors.brand else Color.Transparent,
                ) {
                    Text(
                        text = period,
                        modifier = Modifier.padding(vertical = 9.dp),
                        style = MaterialTheme.typography.labelLarge.withTabularFigures(),
                        color = if (selected) colors.onAccent else colors.muted,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Composable
private fun TrajectoryChartCard(
    points: List<Float>,
    showValues: Boolean,
    baseCurrency: String,
    minAmount: BigDecimal?,
    maxAmount: BigDecimal?,
    startLabel: String?,
    endLabel: String?,
) {
    val colors = LocalOpenFolioColors.current
    val hasRange = minAmount != null && maxAmount != null && maxAmount > BigDecimal.ZERO
    val midAmount = if (minAmount != null && maxAmount != null) {
        minAmount.add(maxAmount).divide(BigDecimal("2"), 2, RoundingMode.HALF_UP)
    } else {
        null
    }
    val rangeDelta = if (minAmount != null && maxAmount != null) {
        maxAmount.subtract(minAmount)
    } else {
        null
    }

    SectionSurfaceCard(
        cornerRadius = 20.dp,
        contentPadding = PaddingValues(18.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Net Worth Trend",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = colors.content,
            )
            if (rangeDelta != null && rangeDelta > BigDecimal.ZERO) {
                DeltaIndicator(
                    text = if (showValues) {
                        formatCompactCurrency(rangeDelta, baseCurrency)
                    } else {
                        "— —"
                    },
                    isPositive = (points.lastOrNull() ?: 0f) >= (points.firstOrNull() ?: 0f),
                    textStyle = MaterialTheme.typography.labelSmall,
                    pillBackground = colors.brandSubtle,
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(132.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (hasRange) {
                Column(
                    modifier = Modifier.fillMaxHeight(),
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.End,
                ) {
                    Text(
                        text = if (showValues) formatCompactCurrency(maxAmount!!, baseCurrency) else "—",
                        style = MaterialTheme.typography.labelSmall.withTabularFigures(),
                        color = colors.muted,
                    )
                    Text(
                        text = if (showValues && midAmount != null) {
                            formatCompactCurrency(midAmount, baseCurrency)
                        } else {
                            "—"
                        },
                        style = MaterialTheme.typography.labelSmall.withTabularFigures(),
                        color = colors.muted,
                    )
                    Text(
                        text = if (showValues) formatCompactCurrency(minAmount!!, baseCurrency) else "—",
                        style = MaterialTheme.typography.labelSmall.withTabularFigures(),
                        color = colors.muted,
                    )
                }
            }

            val brandColor = colors.brand
            val surfaceColor = colors.surface
            val guideColor = colors.divider
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .drawWithCache {
                        val topPadding = 8.dp.toPx()
                        val bottomPadding = 8.dp.toPx()
                        val chartHeight = (size.height - topPadding - bottomPadding).coerceAtLeast(1f)
                        val rightInset = 6.dp.toPx()
                        val chartWidth = (size.width - rightInset).coerceAtLeast(1f)
                        val horizontalStep = if (points.size >= 2) chartWidth / (points.size - 1) else 0f

                        fun point(index: Int): Offset = Offset(
                            x = index * horizontalStep,
                            y = topPadding + (1f - points[index].coerceIn(0f, 1f)) * chartHeight,
                        )

                        val linePath = Path().apply {
                            if (points.size >= 2) {
                                moveTo(point(0).x, point(0).y)
                                for (index in 1 until points.lastIndex) {
                                    val current = point(index)
                                    val next = point(index + 1)
                                    val midpoint = Offset(
                                        x = (current.x + next.x) / 2f,
                                        y = (current.y + next.y) / 2f,
                                    )
                                    quadraticTo(current.x, current.y, midpoint.x, midpoint.y)
                                }
                                val lastPoint = point(points.lastIndex)
                                lineTo(lastPoint.x, lastPoint.y)
                            }
                        }

                        val fillPath = Path().apply {
                            if (points.size >= 2) {
                                val last = point(points.lastIndex)
                                addPath(linePath)
                                lineTo(last.x, size.height - bottomPadding)
                                lineTo(0f, size.height - bottomPadding)
                                close()
                            }
                        }

                        val fillBrush = Brush.verticalGradient(
                            colors = listOf(brandColor.copy(alpha = 0.20f), Color.Transparent),
                            startY = topPadding,
                            endY = size.height - bottomPadding,
                        )

                        val lineStroke = Stroke(
                            width = 2.5.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                        )
                        val dashEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))
                        val endPoint = if (points.size >= 2) point(points.lastIndex) else null
                        val guideYPositions = listOf(
                            topPadding,
                            topPadding + chartHeight * 0.5f,
                            size.height - bottomPadding,
                        )
                        val guideStrokePx = 1.dp.toPx()

                        onDrawBehind {
                            // Subtle horizontal guidelines (top, mid, bottom)
                            guideYPositions.forEach { y ->
                                drawLine(
                                    color = guideColor,
                                    start = Offset(0f, y),
                                    end = Offset(chartWidth, y),
                                    strokeWidth = guideStrokePx,
                                    pathEffect = dashEffect,
                                )
                            }

                            if (points.size < 2) return@onDrawBehind

                            drawPath(path = fillPath, brush = fillBrush, style = Fill)
                            drawPath(path = linePath, color = brandColor, style = lineStroke)

                            endPoint?.let { pt ->
                                drawCircle(
                                    color = brandColor.copy(alpha = 0.22f),
                                    radius = 7.dp.toPx(),
                                    center = pt,
                                )
                                drawCircle(
                                    color = surfaceColor,
                                    radius = 4.5.dp.toPx(),
                                    center = pt,
                                )
                                drawCircle(
                                    color = brandColor,
                                    radius = 3.dp.toPx(),
                                    center = pt,
                                )
                            }
                        }
                    },
            )
        }

        if (startLabel != null && endLabel != null) {
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = startLabel,
                    style = MaterialTheme.typography.labelSmall.withTabularFigures(),
                    color = colors.muted,
                )
                Text(
                    text = endLabel,
                    style = MaterialTheme.typography.labelSmall.withTabularFigures(),
                    color = colors.muted,
                )
            }
        }
    }
}

@Composable
private fun AssetLiabilityPair(
    totalAssets: BigDecimal,
    totalLiabilities: BigDecimal,
    baseCurrency: String,
    showValues: Boolean,
) {
    val colors = LocalOpenFolioColors.current
    val metricValueStyle = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)

    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        if (maxWidth < 310.dp) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SummaryMetricTile(
                    label = "Assets",
                    valueContent = {
                        MoneyText(
                            amount = totalAssets,
                            textStyleOverride = metricValueStyle,
                            showValues = showValues,
                            currencyCode = baseCurrency,
                            fitToWidth = true,
                        )
                    },
                    icon = Icons.Filled.AccountBalanceWallet,
                    iconTint = colors.brand,
                    iconBackground = colors.brandSubtle,
                    modifier = Modifier.fillMaxWidth(),
                )
                SummaryMetricTile(
                    label = "Liabilities",
                    valueContent = {
                        MoneyText(
                            amount = totalLiabilities,
                            textStyleOverride = metricValueStyle,
                            showValues = showValues,
                            currencyCode = baseCurrency,
                            fitToWidth = true,
                        )
                    },
                    icon = Icons.Filled.Balance,
                    iconTint = if (totalLiabilities > BigDecimal.ZERO) colors.lossGlyph else colors.muted,
                    iconBackground = if (totalLiabilities > BigDecimal.ZERO) colors.lossSubtle else colors.surfaceSubtle,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SummaryMetricTile(
                    label = "Assets",
                    valueContent = {
                        MoneyText(
                            amount = totalAssets,
                            textStyleOverride = metricValueStyle,
                            showValues = showValues,
                            currencyCode = baseCurrency,
                            fitToWidth = true,
                        )
                    },
                    icon = Icons.Filled.AccountBalanceWallet,
                    iconTint = colors.brand,
                    iconBackground = colors.brandSubtle,
                    modifier = Modifier.weight(1f),
                )
                SummaryMetricTile(
                    label = "Liabilities",
                    valueContent = {
                        MoneyText(
                            amount = totalLiabilities,
                            textStyleOverride = metricValueStyle,
                            showValues = showValues,
                            currencyCode = baseCurrency,
                            fitToWidth = true,
                        )
                    },
                    icon = Icons.Filled.Balance,
                    iconTint = if (totalLiabilities > BigDecimal.ZERO) colors.lossGlyph else colors.muted,
                    iconBackground = if (totalLiabilities > BigDecimal.ZERO) colors.lossSubtle else colors.surfaceSubtle,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun AllocationCard(
    allocations: List<AssetAllocation>,
    onViewAll: () -> Unit,
) {
    val colors = LocalOpenFolioColors.current
    val visibleAllocations = allocations.filter { it.percentage > 0 }

    SectionSurfaceCard(
        cornerRadius = 20.dp,
        contentPadding = PaddingValues(18.dp),
    ) {
        SectionHeaderRow(
            title = "Asset Allocation",
            actionLabel = "View All →",
            onActionClick = onViewAll,
        )

        Spacer(modifier = Modifier.height(14.dp))

        if (visibleAllocations.isEmpty()) {
            Text(
                text = "Allocation breakdown updates once holdings are valued.",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.muted,
                modifier = Modifier.padding(vertical = 8.dp),
            )
        } else {
            val totalPct = visibleAllocations.sumOf { it.percentage }.coerceAtLeast(1)
            val sliceColors = visibleAllocations.map { allocationColor(it.color) }

            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val stackVertically = maxWidth < 330.dp
                if (stackVertically) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        AllocationDonutRing(
                            allocations = visibleAllocations,
                            sliceColors = sliceColors,
                            totalPct = totalPct,
                        )
                        AllocationLegendColumn(
                            allocations = visibleAllocations,
                            sliceColors = sliceColors,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                    ) {
                        AllocationDonutRing(
                            allocations = visibleAllocations,
                            sliceColors = sliceColors,
                            totalPct = totalPct,
                        )
                        AllocationLegendColumn(
                            allocations = visibleAllocations,
                            sliceColors = sliceColors,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AllocationDonutRing(
    allocations: List<AssetAllocation>,
    sliceColors: List<Color>,
    totalPct: Int,
) {
    val colors = LocalOpenFolioColors.current

    Box(
        modifier = Modifier.size(124.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val strokePx = 16.dp.toPx()
                    val strokeStyle = Stroke(width = strokePx, cap = StrokeCap.Butt)
                    val gapDegrees = if (allocations.size > 1) 3f else 0f
                    val totalSweepAvailable = 360f - gapDegrees * allocations.size
                    val inset = strokePx / 2f
                    val arcTopLeft = Offset(inset, inset)
                    val arcSize = Size(size.width - strokePx, size.height - strokePx)
                    var currentAngle = -90f
                    val segments = buildList {
                        allocations.forEachIndexed { index, allocation ->
                            val sweep = (allocation.percentage.toFloat() / totalPct.toFloat()) * totalSweepAvailable
                            if (sweep > 0f) {
                                add(Triple(sliceColors[index], currentAngle, sweep))
                                currentAngle += sweep + gapDegrees
                            }
                        }
                    }
                    onDrawBehind {
                        segments.forEach { (sliceColor, startAngle, sweep) ->
                            drawArc(
                                color = sliceColor,
                                startAngle = startAngle,
                                sweepAngle = sweep,
                                useCenter = false,
                                topLeft = arcTopLeft,
                                size = arcSize,
                                style = strokeStyle,
                            )
                        }
                    }
                },
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "100%",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold).withTabularFigures(),
                color = colors.content,
            )
            Text(
                text = "Assets",
                style = MaterialTheme.typography.labelSmall,
                color = colors.muted,
            )
        }
    }
}

@Composable
private fun AllocationLegendColumn(
    allocations: List<AssetAllocation>,
    sliceColors: List<Color>,
    modifier: Modifier = Modifier,
) {
    val colors = LocalOpenFolioColors.current

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        allocations.forEachIndexed { index, allocation ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(sliceColors[index]),
                    )
                    Text(
                        text = allocation.label,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.content,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = "${allocation.percentage}%",
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold).withTabularFigures(),
                    color = colors.content,
                )
            }
        }
    }
}

@Composable
private fun allocationColor(color: AllocationColor): Color {
    val colors = LocalOpenFolioColors.current
    return when (color) {
        AllocationColor.Slot1 -> colors.chartPalette[0]
        AllocationColor.Slot2 -> colors.chartPalette[1]
        AllocationColor.Slot3 -> colors.chartPalette[2]
        AllocationColor.Slot4 -> colors.chartPalette[3]
        AllocationColor.Slot5 -> colors.chartPalette[4]
    }
}

@Composable
private fun RecentActivityCard(
    items: List<com.openfolio.core.domain.model.RecentTransactionSummary>,
    showValues: Boolean,
    compactMode: Boolean,
    onViewAll: () -> Unit,
    onAssetClick: (String) -> Unit,
    onTransactionLongClick: ((TransactionEntity) -> Unit)? = null,
) {
    val colors = LocalOpenFolioColors.current

    GroupedListCard(
        cornerRadius = 20.dp,
        header = {
            SectionHeaderRow(
                title = "Recent Activity",
                actionLabel = "View All →",
                onActionClick = onViewAll,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
            )
        },
    ) {
        items.forEachIndexed { index, activityItem ->
            RecentActivityRow(
                transaction = activityItem.transaction,
                assetDisplayName = activityItem.assetDisplayName,
                showValues = showValues,
                compactMode = compactMode,
                onClick = { onAssetClick(activityItem.transaction.assetId) },
                onLongClick = { onTransactionLongClick?.invoke(activityItem.transaction) },
            )
            if (index < items.lastIndex) {
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 18.dp),
                    thickness = 1.dp,
                    color = colors.divider,
                )
            }
        }
    }
}

private val RECENT_ACTIVITY_DATE_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.getDefault())

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecentActivityRow(
    transaction: TransactionEntity,
    assetDisplayName: String,
    showValues: Boolean,
    compactMode: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    val colors = LocalOpenFolioColors.current
    val dateFormatter = RECENT_ACTIVITY_DATE_FORMATTER
    val (icon, tint, iconBg) = when (transaction.type) {
        TransactionType.BUY,
        TransactionType.REINVESTMENT,
        TransactionType.TRANSFER_IN,
        TransactionType.BONUS,
        TransactionType.SPLIT,
        TransactionType.MERGER,
        -> Triple(Icons.AutoMirrored.Outlined.ShowChart, colors.gainGlyph, colors.gainSubtle)
        TransactionType.SELL,
        TransactionType.TRANSFER_OUT,
        TransactionType.REPAYMENT,
        -> Triple(Icons.AutoMirrored.Outlined.ShowChart, colors.lossGlyph, colors.lossSubtle)
        else -> Triple(Icons.Filled.AccountBalance, colors.brand, colors.brandSubtle)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .padding(
                horizontal = 18.dp,
                vertical = if (compactMode) 10.dp else 13.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(iconBg),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(18.dp),
            )
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = "${transaction.type.name} $assetDisplayName",
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = colors.content,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = runCatching { transaction.tradeDate.format(dateFormatter) }
                    .getOrElse { transaction.tradeDate.toString() },
                style = MaterialTheme.typography.bodySmall.withTabularFigures(),
                color = colors.muted,
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            MoneyText(
                amount = transaction.netAmount,
                style = MoneyTextStyle.Body,
                showValues = showValues,
                currencyCode = transaction.currency,
                color = colors.content,
            )
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = colors.muted,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

private enum class HomeMenuSection {
    ROOT,
    QUICK_ACTIONS,
    NAVIGATE,
    PRIVACY,
}

@Composable
private fun HomeQuickMenuButton(
    showValues: Boolean,
    canRefreshPrices: Boolean,
    isSyncingPrices: Boolean,
    isImportBusy: Boolean,
    onImportStatement: () -> Unit,
    onAddManualEntry: () -> Unit,
    onRefreshPrices: () -> Unit,
    onViewAssets: () -> Unit,
    onViewActivity: () -> Unit,
    onOpenInbox: () -> Unit,
    onToggleValues: () -> Unit,
    onOpenHelp: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val colors = LocalOpenFolioColors.current
    var expanded by remember { mutableStateOf(false) }
    var activeSection by remember { mutableStateOf(HomeMenuSection.ROOT) }

    Box {
        CircleHeaderIconButton(
            icon = Icons.Filled.Menu,
            contentDescription = "Menu",
            onClick = {
                activeSection = HomeMenuSection.ROOT
                expanded = true
            },
            isActive = expanded,
        )

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = {
                expanded = false
                activeSection = HomeMenuSection.ROOT
            },
            modifier = Modifier
                .widthIn(min = 236.dp)
                .background(colors.surface),
        ) {
            AnimatedContent(
                targetState = activeSection,
                label = "home_menu_section",
            ) { section ->
                Column {
                    when (section) {
                        HomeMenuSection.ROOT -> {
                            HomeSubmenuTriggerItem(
                                icon = Icons.Filled.Add,
                                label = "Quick Actions",
                                onClick = { activeSection = HomeMenuSection.QUICK_ACTIONS },
                            )
                            HomeSubmenuTriggerItem(
                                icon = Icons.Filled.AccountBalanceWallet,
                                label = "Go To",
                                onClick = { activeSection = HomeMenuSection.NAVIGATE },
                            )
                            HomeSubmenuTriggerItem(
                                icon = Icons.Filled.Shield,
                                label = "Privacy & Display",
                                onClick = { activeSection = HomeMenuSection.PRIVACY },
                            )
                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = 4.dp),
                                color = colors.divider,
                            )
                            DropdownMenuItem(
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.HelpOutline,
                                        contentDescription = null,
                                        tint = colors.brand,
                                    )
                                },
                                text = {
                                    Text(
                                        text = "Help & Guide",
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                        color = colors.content,
                                    )
                                },
                                onClick = {
                                    expanded = false
                                    activeSection = HomeMenuSection.ROOT
                                    onOpenHelp()
                                },
                            )
                            DropdownMenuItem(
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.Settings,
                                        contentDescription = null,
                                        tint = colors.muted,
                                    )
                                },
                                text = {
                                    Text(
                                        text = "Settings",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colors.content,
                                    )
                                },
                                onClick = {
                                    expanded = false
                                    activeSection = HomeMenuSection.ROOT
                                    onOpenSettings()
                                },
                            )
                        }

                        HomeMenuSection.QUICK_ACTIONS -> {
                            HomeSubmenuHeaderItem(
                                title = "Quick Actions",
                                onBack = { activeSection = HomeMenuSection.ROOT },
                            )
                            HorizontalDivider(color = colors.divider)
                            DropdownMenuItem(
                                enabled = !isImportBusy,
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.Description,
                                        contentDescription = null,
                                        tint = colors.brand,
                                    )
                                },
                                text = { Text("Import Statement", color = colors.content) },
                                onClick = {
                                    expanded = false
                                    activeSection = HomeMenuSection.ROOT
                                    onImportStatement()
                                },
                            )
                            DropdownMenuItem(
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.Edit,
                                        contentDescription = null,
                                        tint = colors.brand,
                                    )
                                },
                                text = { Text("Add Manual Trade", color = colors.content) },
                                onClick = {
                                    expanded = false
                                    activeSection = HomeMenuSection.ROOT
                                    onAddManualEntry()
                                },
                            )
                            if (canRefreshPrices) {
                                DropdownMenuItem(
                                    enabled = !isSyncingPrices,
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Filled.Refresh,
                                            contentDescription = null,
                                            tint = colors.brand,
                                        )
                                    },
                                    text = {
                                        Text(
                                            text = if (isSyncingPrices) "Refreshing Prices…" else "Refresh Market Prices",
                                            color = colors.content,
                                        )
                                    },
                                    onClick = {
                                        expanded = false
                                        activeSection = HomeMenuSection.ROOT
                                        onRefreshPrices()
                                    },
                                )
                            }
                        }

                        HomeMenuSection.NAVIGATE -> {
                            HomeSubmenuHeaderItem(
                                title = "Go To",
                                onBack = { activeSection = HomeMenuSection.ROOT },
                            )
                            HorizontalDivider(color = colors.divider)
                            DropdownMenuItem(
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.AccountBalanceWallet,
                                        contentDescription = null,
                                        tint = colors.brand,
                                    )
                                },
                                text = { Text("Assets & Holdings", color = colors.content) },
                                onClick = {
                                    expanded = false
                                    activeSection = HomeMenuSection.ROOT
                                    onViewAssets()
                                },
                            )
                            DropdownMenuItem(
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.History,
                                        contentDescription = null,
                                        tint = colors.brand,
                                    )
                                },
                                text = { Text("Transaction Activity", color = colors.content) },
                                onClick = {
                                    expanded = false
                                    activeSection = HomeMenuSection.ROOT
                                    onViewActivity()
                                },
                            )
                            DropdownMenuItem(
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.Inbox,
                                        contentDescription = null,
                                        tint = colors.brand,
                                    )
                                },
                                text = { Text("Document Inbox", color = colors.content) },
                                onClick = {
                                    expanded = false
                                    activeSection = HomeMenuSection.ROOT
                                    onOpenInbox()
                                },
                            )
                        }

                        HomeMenuSection.PRIVACY -> {
                            HomeSubmenuHeaderItem(
                                title = "Privacy & Display",
                                onBack = { activeSection = HomeMenuSection.ROOT },
                            )
                            HorizontalDivider(color = colors.divider)
                            DropdownMenuItem(
                                leadingIcon = {
                                    Icon(
                                        imageVector = if (showValues) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                        contentDescription = null,
                                        tint = colors.brand,
                                    )
                                },
                                text = {
                                    Text(
                                        text = if (showValues) "Hide Portfolio Values" else "Show Portfolio Values",
                                        color = colors.content,
                                    )
                                },
                                onClick = {
                                    expanded = false
                                    activeSection = HomeMenuSection.ROOT
                                    onToggleValues()
                                },
                            )
                            DropdownMenuItem(
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.Settings,
                                        contentDescription = null,
                                        tint = colors.muted,
                                    )
                                },
                                text = { Text("Security & Screenshot Settings", color = colors.content) },
                                onClick = {
                                    expanded = false
                                    activeSection = HomeMenuSection.ROOT
                                    onOpenSettings()
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeSubmenuTriggerItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    val colors = LocalOpenFolioColors.current
    DropdownMenuItem(
        leadingIcon = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.brand,
            )
        },
        text = {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.content,
            )
        },
        trailingIcon = {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = colors.muted,
            )
        },
        onClick = onClick,
    )
}

@Composable
private fun HomeSubmenuHeaderItem(
    title: String,
    onBack: () -> Unit,
) {
    val colors = LocalOpenFolioColors.current
    DropdownMenuItem(
        leadingIcon = {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Back to menu",
                tint = colors.muted,
                modifier = Modifier.size(18.dp),
            )
        },
        text = {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = colors.brand,
            )
        },
        onClick = onBack,
    )
}
