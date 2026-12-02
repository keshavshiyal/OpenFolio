package com.openfolio.feature.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.automirrored.outlined.ShowChart
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.openfolio.R
import com.openfolio.core.data.local.entity.AssetClass
import com.openfolio.core.data.local.entity.AssetEntity
import com.openfolio.core.data.local.entity.TransactionEntity
import com.openfolio.core.data.local.entity.TransactionType
import com.openfolio.core.ui.components.AssetTypeSelectionBottomSheet
import com.openfolio.core.ui.components.ImportOptionsBottomSheet
import com.openfolio.core.ui.components.ManualEntryBottomSheet
import com.openfolio.core.ui.components.ManualTransactionInput
import com.openfolio.core.ui.components.MoneyText
import com.openfolio.core.ui.components.MoneyTextStyle
import com.openfolio.core.ui.components.formatCurrency
import com.openfolio.core.ui.theme.LocalOpenFolioColors
import java.math.RoundingMode
import com.openfolio.feature.home.AllocationColor
import com.openfolio.feature.home.AssetAllocation
import com.openfolio.feature.home.HomeUiState
import com.openfolio.feature.home.HomeViewModel
import com.openfolio.feature.home.IngestionState
import com.openfolio.feature.navigation.AppDestination
import java.math.BigDecimal
import java.time.LocalDate
import kotlinx.coroutines.launch

@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onImportSuccess: () -> Unit,
    onSettings: () -> Unit,
    onAddManually: () -> Unit = {},
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val ingestionState by viewModel.ingestionState.collectAsStateWithLifecycle()
    val existingAssets by viewModel.existingAssets.collectAsStateWithLifecycle()
    val pendingAssetClass by viewModel.pendingAssetClass.collectAsStateWithLifecycle()

    HomeScreen(
        uiState = uiState,
        ingestionState = ingestionState,
        onToggleValues = viewModel::toggleValuesVisibility,
        onSelectPeriod = viewModel::selectPeriod,
        onImport = { uri, assetClass -> viewModel.ingestFile(uri, assetClass) },
        onImportSuccess = onImportSuccess,
        onIngestionHandled = viewModel::clearIngestionState,
        onSettings = onSettings,
        onAddManually = onAddManually,
        existingAssets = existingAssets,
        pendingAssetClass = pendingAssetClass,
        onPendingAssetClassChange = viewModel::setPendingAssetClass,
        onSaveManualTransaction = viewModel::recordManualTransaction,
        onSaveManualTransactionResult = viewModel::recordManualTransactionResult,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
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
    onAddManually: () -> Unit = {},
    existingAssets: List<AssetEntity> = emptyList(),
    pendingAssetClass: AssetClass = AssetClass.STOCK,
    onPendingAssetClassChange: ((AssetClass) -> Unit)? = null,
    onSaveManualTransaction: ((String, AssetClass, TransactionType, LocalDate, BigDecimal, BigDecimal, BigDecimal, BigDecimal, BigDecimal, String?, String?, String?) -> Unit)? = null,
    onSaveManualTransactionResult: (suspend (ManualTransactionInput) -> Result<Unit>)? = null,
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

    val documentPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri -> uri?.let { onImport(it, resolvedPendingAssetClass) } },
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
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_openfolio_logo),
                            contentDescription = "OpenFolio logo",
                            modifier = Modifier.size(28.dp),
                        )
                        Text("OpenFolio")
                    }
                },
                windowInsets = TopAppBarDefaults.windowInsets,
                actions = {
                    IconButton(onClick = onToggleValues) {
                        Icon(
                            imageVector = if (uiState.showValues) {
                                Icons.Filled.Visibility
                            } else {
                                Icons.Filled.VisibilityOff
                            },
                            contentDescription = if (uiState.showValues) {
                                "Hide values"
                            } else {
                                "Show values"
                            },
                        )
                    }
                    IconButton(onClick = onSettings) {
                        Icon(
                            imageVector = Icons.Filled.Settings,
                            contentDescription = "Settings",
                        )
                    }
                },
            )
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
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentPadding = PaddingValues(
                        start = 20.dp,
                        top = 8.dp,
                        end = 20.dp,
                        bottom = 160.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    item {
                        NetWorthSection(
                            netWorth = uiState.data.netWorth,
                            baseCurrency = uiState.baseCurrency,
                            changePercent = uiState.changePercent,
                            isChangePositive = uiState.isChangePositive,
                            asOf = uiState.asOf,
                            showValues = uiState.showValues,
                            uniqueTransactionsCount = uiState.data.totalTransactions,
                            totalInvested = uiState.totalInvested,
                            unrealizedPnL = uiState.unrealizedPnL,
                            unrealizedPnLPercent = uiState.unrealizedPnLPercent,
                            dayChangeAmount = uiState.dayChangeAmount,
                            dayChangePercent = uiState.dayChangePercent,
                            portfolioXirrPercent = uiState.portfolioXirrPercent,
                            realizedAndIncome = uiState.realizedAndIncome,
                        )
                    }
                    if (uiState.data.totalAssets > BigDecimal.ZERO) {
                        item {
                            PeriodSelector(
                                selectedPeriod = uiState.selectedPeriod,
                                onSelectPeriod = onSelectPeriod,
                            )
                        }
                        item {
                            Box(modifier = Modifier.fillMaxWidth()) {
                                TrajectoryChart(
                                    points = uiState.trajectoryPoints,
                                    showValues = uiState.showValues,
                                    minAmount = uiState.trajectoryMinAmount,
                                    maxAmount = uiState.trajectoryMaxAmount,
                                    startLabel = uiState.trajectoryStartLabel,
                                    endLabel = uiState.trajectoryEndLabel,
                                )
                            }
                        }
                    }
                    item {
                        AssetLiabilityPair(
                            totalAssets = uiState.data.totalAssets,
                            totalLiabilities = uiState.data.totalLiabilities,
                            baseCurrency = uiState.baseCurrency,
                            showValues = uiState.showValues,
                        )
                    }
                    if (uiState.data.totalAssets > BigDecimal.ZERO) {
                        item {
                            Box(modifier = Modifier.fillMaxWidth()) {
                                AllocationSection(uiState.allocations)
                            }
                        }
                    }
                    if (uiState.data.recentActivityItems.isNotEmpty()) {
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = "Recent Activity",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = colors.content,
                                )
                                uiState.data.recentActivityItems.take(5).forEach { activityItem ->
                                    RecentActivityRow(
                                        transaction = activityItem.transaction,
                                        assetDisplayName = activityItem.assetDisplayName,
                                        showValues = uiState.showValues,
                                    )
                                }
                            }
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
}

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
private fun NetWorthSection(
    netWorth: BigDecimal,
    baseCurrency: String = "INR",
    changePercent: String,
    isChangePositive: Boolean,
    asOf: String,
    showValues: Boolean,
    uniqueTransactionsCount: Int,
    totalInvested: BigDecimal = BigDecimal.ZERO,
    unrealizedPnL: BigDecimal? = null,
    unrealizedPnLPercent: BigDecimal? = null,
    dayChangeAmount: BigDecimal? = null,
    dayChangePercent: BigDecimal? = null,
    portfolioXirrPercent: BigDecimal? = null,
    realizedAndIncome: BigDecimal = BigDecimal.ZERO,
) {
    val colors = LocalOpenFolioColors.current
    val trendStyle = MaterialTheme.typography.labelMedium.copy(
        fontFeatureSettings = "tnum",
    )

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Net worth",
            style = MaterialTheme.typography.titleMedium,
            color = colors.muted,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            MoneyText(
                amount = netWorth,
                style = MoneyTextStyle.Display,
                showValues = showValues,
                currencyCode = baseCurrency,
                modifier = Modifier.align(Alignment.CenterVertically),
            )
            Row(
                modifier = Modifier.align(Alignment.CenterVertically),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = if (isChangePositive) "▲" else "▼",
                    style = trendStyle,
                    color = if (isChangePositive) colors.gainGlyph else colors.lossGlyph,
                )
                Text(
                    text = if (showValues) changePercent else "— —",
                    style = trendStyle,
                    color = colors.content,
                )
            }
        }
        if (dayChangeAmount != null) {
            val isDayGain = dayChangeAmount >= BigDecimal.ZERO
            val dayAbs = dayChangeAmount.abs()
            val dayPctStr = dayChangePercent?.let {
                val sign = if (it >= BigDecimal.ZERO) "+" else ""
                " ($sign${it.setScale(2, RoundingMode.HALF_UP).toPlainString()}%)"
            }.orEmpty()
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "1D",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.muted,
                )
                Text(
                    text = if (isDayGain) "▲" else "▼",
                    style = trendStyle,
                    color = if (isDayGain) colors.gainGlyph else colors.lossGlyph,
                )
                Text(
                    text = if (showValues) "${formatCurrency(dayAbs, baseCurrency)}$dayPctStr" else "— — —",
                    style = trendStyle,
                    color = colors.content,
                )
            }
        }
        Text(
            text = "$asOf • Based on $uniqueTransactionsCount unique transactions",
            style = MaterialTheme.typography.bodySmall.copy(
                fontFeatureSettings = "tnum",
            ),
            color = colors.muted,
        )

        if (totalInvested > BigDecimal.ZERO || unrealizedPnL != null || portfolioXirrPercent != null || realizedAndIncome.compareTo(BigDecimal.ZERO) != 0) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (totalInvested > BigDecimal.ZERO) {
                    HomeTelemetryPill(
                        label = "Invested",
                        valueText = if (showValues) formatCurrency(totalInvested, baseCurrency) else "— —",
                    )
                }
                if (unrealizedPnL != null) {
                    val isGain = unrealizedPnL >= BigDecimal.ZERO
                    val pctSuffix = unrealizedPnLPercent?.let {
                        " (${it.abs().setScale(1, RoundingMode.HALF_UP).toPlainString()}%)"
                    }.orEmpty()
                    HomeTelemetryPill(
                        label = "Unrealized",
                        glyph = if (isGain) "▲" else "▼",
                        isPositive = isGain,
                        valueText = if (showValues) "${formatCurrency(unrealizedPnL.abs(), baseCurrency)}$pctSuffix" else "— —",
                    )
                }
                if (portfolioXirrPercent != null) {
                    val isPositiveXirr = portfolioXirrPercent >= BigDecimal.ZERO
                    HomeTelemetryPill(
                        label = "XIRR",
                        glyph = if (isPositiveXirr) "▲" else "▼",
                        isPositive = isPositiveXirr,
                        valueText = if (showValues) "${portfolioXirrPercent.abs().setScale(1, RoundingMode.HALF_UP).toPlainString()}%" else "— —",
                    )
                }
                if (realizedAndIncome.compareTo(BigDecimal.ZERO) != 0) {
                    val isPos = realizedAndIncome >= BigDecimal.ZERO
                    HomeTelemetryPill(
                        label = "Realized + Income",
                        glyph = if (isPos) "▲" else "▼",
                        isPositive = isPos,
                        valueText = if (showValues) formatCurrency(realizedAndIncome.abs(), baseCurrency) else "— —",
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeTelemetryPill(
    label: String,
    valueText: String,
    glyph: String? = null,
    isPositive: Boolean = true,
) {
    val colors = LocalOpenFolioColors.current
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = colors.surface,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = colors.muted,
            )
            if (glyph != null) {
                Text(
                    text = glyph,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isPositive) colors.gainGlyph else colors.lossGlyph,
                )
            }
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontFeatureSettings = "tnum",
                ),
                color = colors.content,
            )
        }
    }
}

@Composable
private fun PeriodSelector(
    selectedPeriod: String,
    onSelectPeriod: (String) -> Unit,
) {
    val colors = LocalOpenFolioColors.current
    val periods = listOf("1M", "6M", "1Y", "ALL")

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        periods.forEach { period ->
            val selected = selectedPeriod == period
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .clickable { onSelectPeriod(period) },
                shape = CircleShape,
                color = if (selected) colors.brand else Color.Transparent,
            ) {
                Text(
                    text = period,
                    modifier = Modifier.padding(vertical = 10.dp),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (selected) colors.onAccent else colors.muted,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun TrajectoryChart(
    points: List<Float>,
    showValues: Boolean = true,
    minAmount: BigDecimal? = null,
    maxAmount: BigDecimal? = null,
    startLabel: String? = null,
    endLabel: String? = null,
) {
    val colors = LocalOpenFolioColors.current

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .height(176.dp),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = colors.surface),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            if (minAmount != null && maxAmount != null && maxAmount > BigDecimal.ZERO) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Low:",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.muted,
                        )
                        MoneyText(
                            amount = minAmount,
                            style = MoneyTextStyle.Body,
                            showValues = showValues,
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "High:",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.muted,
                        )
                        MoneyText(
                            amount = maxAmount,
                            style = MoneyTextStyle.Body,
                            showValues = showValues,
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(vertical = 4.dp),
            ) {
                val brandColor = colors.brand
                val borderColor = colors.border
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .drawWithCache {
                            val horizontalStep = if (points.size >= 2) size.width / (points.size - 1) else 0f
                            val topPadding = 4.dp.toPx()
                            val bottomPadding = 4.dp.toPx()
                            val chartHeight = (size.height - topPadding - bottomPadding).coerceAtLeast(1f)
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
                                    addPath(linePath)
                                    lineTo(size.width, size.height - bottomPadding)
                                    lineTo(0f, size.height - bottomPadding)
                                    close()
                                }
                            }
                            val fillBrush = Brush.verticalGradient(
                                colors = listOf(brandColor.copy(alpha = 0.16f), Color.Transparent),
                                startY = topPadding,
                                endY = size.height - bottomPadding,
                            )
                            val lineStroke = Stroke(
                                width = 3.dp.toPx(),
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round,
                            )
                            val dashEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 4.dp.toPx()))

                            onDrawBehind {
                                if (points.size < 2) return@onDrawBehind

                                drawPath(
                                    path = fillPath,
                                    brush = fillBrush,
                                    style = Fill,
                                )
                                drawPath(
                                    path = linePath,
                                    color = brandColor,
                                    style = lineStroke,
                                )
                                drawLine(
                                    color = borderColor,
                                    start = Offset(0f, size.height - bottomPadding),
                                    end = Offset(size.width, size.height - bottomPadding),
                                    strokeWidth = 1.dp.toPx(),
                                    pathEffect = dashEffect,
                                )
                            }
                        },
                )
            }

            if (startLabel != null && endLabel != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = startLabel,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFeatureSettings = "tnum",
                        ),
                        color = colors.muted,
                    )
                    Text(
                        text = endLabel,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFeatureSettings = "tnum",
                        ),
                        color = colors.muted,
                    )
                }
            }
        }
    }
}

@Composable
private fun AssetLiabilityPair(
    totalAssets: BigDecimal,
    totalLiabilities: BigDecimal,
    baseCurrency: String = "INR",
    showValues: Boolean,
) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        if (maxWidth < 340.dp) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                StatCard(
                    modifier = Modifier.fillMaxWidth(),
                    label = "Assets",
                    amount = totalAssets,
                    currencyCode = baseCurrency,
                    showValues = showValues,
                )
                StatCard(
                    modifier = Modifier.fillMaxWidth(),
                    label = "Liabilities",
                    amount = totalLiabilities,
                    currencyCode = baseCurrency,
                    showValues = showValues,
                )
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                StatCard(
                    modifier = Modifier.weight(1f),
                    label = "Assets",
                    amount = totalAssets,
                    currencyCode = baseCurrency,
                    showValues = showValues,
                )
                StatCard(
                    modifier = Modifier.weight(1f),
                    label = "Liabilities",
                    amount = totalLiabilities,
                    currencyCode = baseCurrency,
                    showValues = showValues,
                )
            }
        }
    }
}

@Composable
private fun StatCard(
    modifier: Modifier,
    label: String,
    amount: BigDecimal,
    currencyCode: String = "INR",
    showValues: Boolean,
) {
    val colors = LocalOpenFolioColors.current

    Card(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = colors.surface),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            MoneyText(
                amount = amount,
                style = MoneyTextStyle.Title,
                showValues = showValues,
                currencyCode = currencyCode,
            )
        }
    }
}

@Composable
private fun AllocationSection(allocations: List<AssetAllocation>) {
    val colors = LocalOpenFolioColors.current
    val segmentGap = 2.dp
    val segmentShape = RoundedCornerShape(4.dp)

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = "Allocation",
            style = MaterialTheme.typography.titleLarge,
            color = colors.content,
        )
        if (allocations.isEmpty() || allocations.all { it.percentage <= 0 }) {
            Text(
                text = "Allocation data loading...",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.muted,
                modifier = Modifier.padding(vertical = 4.dp),
            )
        } else {
            val visibleAllocations = allocations.filter { it.percentage > 0 }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(12.dp),
                horizontalArrangement = Arrangement.spacedBy(segmentGap),
            ) {
                visibleAllocations.forEach { allocation ->
                    Box(
                        modifier = Modifier
                            .weight(allocation.percentage.toFloat())
                            .fillMaxSize()
                            .background(allocationColor(allocation.color), segmentShape),
                    )
                }
            }
            visibleAllocations.chunked(2).forEach { rowAllocations ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    rowAllocations.forEach { allocation ->
                        AllocationLegendItem(
                            modifier = Modifier.weight(1f),
                            allocation = allocation,
                        )
                    }
                    if (rowAllocations.size == 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun AllocationLegendItem(
    modifier: Modifier,
    allocation: AssetAllocation,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .background(allocationColor(allocation.color), RoundedCornerShape(4.dp)),
        )
        Text(
            text = "${allocation.label} ${allocation.percentage}%",
            style = MaterialTheme.typography.bodySmall.copy(
                fontFeatureSettings = "tnum",
            ),
            color = LocalOpenFolioColors.current.content,
        )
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
private fun RecentActivityRow(
    transaction: TransactionEntity,
    assetDisplayName: String,
    showValues: Boolean,
) {
    val colors = LocalOpenFolioColors.current
    val icon = when (transaction.type) {
        TransactionType.BUY,
        TransactionType.SELL,
        TransactionType.REINVESTMENT,
        TransactionType.BONUS,
        TransactionType.SPLIT,
        TransactionType.MERGER,
        -> Icons.AutoMirrored.Outlined.ShowChart
        else -> Icons.Filled.AccountBalanceWallet
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colors.content,
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "${transaction.type.name} $assetDisplayName",
                style = MaterialTheme.typography.bodyLarge,
                color = colors.content,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = transaction.tradeDate.toString(),
                style = MaterialTheme.typography.bodySmall,
                color = colors.muted,
            )
        }
        MoneyText(
            amount = transaction.netAmount,
            style = MoneyTextStyle.Body,
            showValues = showValues,
            currencyCode = transaction.currency,
        )
    }
}
