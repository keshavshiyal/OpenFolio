package com.openfolio.feature.screens

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Paid
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Pin
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SettingsBrightness
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.ViewCompact
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.openfolio.core.data.local.export.CsvReportType
import com.openfolio.core.data.local.export.LegalNotices
import com.openfolio.core.data.local.export.PdfReportType
import com.openfolio.core.data.local.entity.AssetClass
import com.openfolio.core.data.remote.ai.AiProviderType
import com.openfolio.core.data.remote.ai.OllamaAiProvider
import com.openfolio.core.data.remote.ai.OpenAiChatCompletionsSupport
import com.openfolio.core.data.remote.ai.OpenAiCompatibleAiProvider
import com.openfolio.core.data.remote.market.AmfiSchemeQuote
import com.openfolio.core.data.repository.SettingsRepository
import com.openfolio.core.data.repository.ThemeMode
import com.openfolio.core.domain.market.AssetIdentifierSuggestion
import com.openfolio.core.domain.market.GoldPriceBasis
import com.openfolio.core.domain.market.IdentifierLookupMode
import com.openfolio.core.ui.components.AnimatedSearchField
import com.openfolio.core.ui.components.CircleHeaderIconButton
import com.openfolio.core.ui.components.GroupedListCard
import com.openfolio.core.ui.components.OpenFolioScreenHeader
import com.openfolio.core.ui.components.SectionSurfaceCard
import com.openfolio.core.ui.components.StatusPill
import com.openfolio.core.ui.components.currencySymbolFor
import com.openfolio.core.ui.components.responsiveHorizontalPadding
import com.openfolio.core.ui.components.withTabularFigures
import com.openfolio.core.ui.theme.LocalOpenFolioColors
import com.openfolio.feature.assets.toDisplayTitle
import com.openfolio.feature.security.LocalAppLockSessionGuard
import com.openfolio.feature.settings.IdentifierCandidateAsset
import com.openfolio.feature.settings.SettingsEvent
import com.openfolio.feature.settings.SettingsUiState
import com.openfolio.feature.settings.SettingsViewModel
import kotlinx.coroutines.launch

private const val DEVELOPER_NAME = "Keshav shiyal"
private const val DEVELOPER_GITHUB_URL = "https://www.github.com/keshavshiyal"

private enum class BackupExportMode {
    SAVE_FILE,
    SHARE,
}

private enum class SettingsSheet {
    CURRENCY,
    MARKET_SYNC,
    AI_GEMINI,
    AI_GROK,
    AI_OPENAI,
    AI_OLLAMA,
    IDENTIFIER_LOOKUP,
    ENCRYPTED_BACKUP,
    JSON_EXPORT,
    LEGAL_DOSSIER,
    PDF_REPORTS,
    CSV_REPORTS,
    THREAT_MODEL,
    LEGAL_DISCLAIMER,
    OPEN_SOURCE_LICENSE,
}

private enum class SettingsQuickSection(
    val label: String,
    val itemIndex: Int,
) {
    DISPLAY("Display", 0),
    MARKET_AI("Market & AI", 1),
    SECURITY("Security", 3),
    DATA("Backups & Reports", 4),
    HELP_ABOUT("Help & Legal", 5),
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onOpenHelp: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = LocalOpenFolioColors.current
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val appLockSessionGuard = LocalAppLockSessionGuard.current
    val listState = rememberLazyListState()

    val pendingBackupSaveUri by viewModel.pendingBackupSaveUri.collectAsStateWithLifecycle()
    val pendingBackupShare by viewModel.pendingBackupShare.collectAsStateWithLifecycle()
    val pendingRestoreUri by viewModel.pendingRestoreUri.collectAsStateWithLifecycle()
    val pendingCsvReportType by viewModel.pendingCsvReportType.collectAsStateWithLifecycle()
    val pendingPdfReportType by viewModel.pendingPdfReportType.collectAsStateWithLifecycle()

    var activeSheet by rememberSaveable { mutableStateOf<SettingsSheet?>(null) }
    var editingManualCandidateId by rememberSaveable { mutableStateOf<String?>(null) }
    var showPinDialog by rememberSaveable { mutableStateOf(false) }
    var showWipeDialog by rememberSaveable { mutableStateOf(false) }
    var searchVisible by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        appLockSessionGuard?.onExternalFlowCompleted()
        if (uri != null) {
            viewModel.exportDatabaseToUri(uri)
        }
    }

    val dossierLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/markdown"),
    ) { uri ->
        appLockSessionGuard?.onExternalFlowCompleted()
        if (uri != null) {
            viewModel.exportDossierToUri(uri)
        }
    }

    val backupCreateLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri ->
        appLockSessionGuard?.onExternalFlowCompleted()
        if (uri != null) {
            viewModel.setPendingBackupSaveUri(uri)
        }
    }

    val backupOpenLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        appLockSessionGuard?.onExternalFlowCompleted()
        if (uri != null) {
            viewModel.setPendingRestoreUri(uri)
        }
    }

    val csvCreateLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv"),
    ) { uri ->
        appLockSessionGuard?.onExternalFlowCompleted()
        val reportType = viewModel.pendingCsvReportType.value ?: pendingCsvReportType
        viewModel.setPendingCsvReportType(null)
        if (uri != null && reportType != null) {
            viewModel.exportCsvReportToUri(reportType, uri)
        }
    }

    val pdfCreateLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf"),
    ) { uri ->
        appLockSessionGuard?.onExternalFlowCompleted()
        val reportType = viewModel.pendingPdfReportType.value ?: pendingPdfReportType
        viewModel.setPendingPdfReportType(null)
        if (uri != null && reportType != null) {
            viewModel.exportPdfReportToUri(reportType, uri)
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is SettingsEvent.ShowSnackbar -> {
                    snackbarHostState.showSnackbar(event.message)
                }
                is SettingsEvent.VaultWipedRestart -> {
                    val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)?.apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                    }
                    if (launchIntent != null) {
                        context.startActivity(launchIntent)
                    }
                    context.findActivity()?.finishAffinity()
                    Runtime.getRuntime().exit(0)
                }
                is SettingsEvent.ShareExportFile -> {
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = event.mimeType
                        putExtra(Intent.EXTRA_STREAM, event.uri)
                        putExtra(Intent.EXTRA_SUBJECT, event.title)
                        clipData = ClipData.newUri(context.contentResolver, event.title, event.uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    val chooserIntent = Intent.createChooser(shareIntent, "Share ${event.title}").apply {
                        clipData = ClipData.newUri(context.contentResolver, event.title, event.uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    val activity = context.findActivity()
                    try {
                        appLockSessionGuard?.beginExternalFlow()
                        if (activity != null) {
                            activity.startActivity(chooserIntent)
                        } else {
                            chooserIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            context.startActivity(chooserIntent)
                        }
                    } catch (_: ActivityNotFoundException) {
                        appLockSessionGuard?.onExternalFlowCompleted()
                        snackbarHostState.showSnackbar("No app available to share or open this file.")
                    }
                }
            }
        }
    }

    val appVersion = remember(context) {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: "0.1.0"
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = colors.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            OpenFolioScreenHeader(
                title = "Settings",
                subtitle = "Preferences, security, AI & exports",
            ) {
                CircleHeaderIconButton(
                    icon = Icons.Filled.Search,
                    contentDescription = "Search settings",
                    onClick = {
                        if (searchVisible && searchQuery.isNotEmpty()) {
                            searchQuery = ""
                        }
                        searchVisible = !searchVisible
                    },
                    isActive = searchVisible || searchQuery.isNotEmpty(),
                )
                CircleHeaderIconButton(
                    icon = Icons.AutoMirrored.Filled.HelpOutline,
                    contentDescription = "Help & Guide",
                    onClick = onOpenHelp,
                )
                CircleHeaderIconButton(
                    icon = when (uiState.themeMode) {
                        ThemeMode.LIGHT -> Icons.Filled.WbSunny
                        ThemeMode.DARK -> Icons.Filled.DarkMode
                        ThemeMode.SYSTEM -> Icons.Filled.SettingsBrightness
                    },
                    contentDescription = "Cycle theme mode",
                    onClick = {
                        val next = when (uiState.themeMode) {
                            ThemeMode.SYSTEM -> ThemeMode.LIGHT
                            ThemeMode.LIGHT -> ThemeMode.DARK
                            ThemeMode.DARK -> ThemeMode.SYSTEM
                        }
                        viewModel.onThemeModeSelected(next)
                    },
                )
            }
        },
    ) { paddingValues ->
        val activeQuickSection by remember {
            derivedStateOf {
                when (listState.firstVisibleItemIndex) {
                    0 -> SettingsQuickSection.DISPLAY
                    1, 2 -> SettingsQuickSection.MARKET_AI
                    3 -> SettingsQuickSection.SECURITY
                    4 -> SettingsQuickSection.DATA
                    else -> SettingsQuickSection.HELP_ABOUT
                }
            }
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
        ) {
            val horizontalPadding = responsiveHorizontalPadding(maxWidth)
            val normalizedQuery = remember(searchQuery) { searchQuery.trim().lowercase() }
            fun matchesQuery(vararg keywords: String): Boolean {
                if (normalizedQuery.isEmpty()) return true
                return keywords.any { it.contains(normalizedQuery, ignoreCase = true) }
            }
            val showDisplaySection = matchesQuery("appearance", "theme", "dark", "light", "hide monetary", "privacy", "compact", "density", "base currency", "inr", "usd")
            val showMarketSection = matchesQuery("market", "price sync", "benchmarks", "interval", "identifiers", "isin", "ticker", "amfi", "coingecko")
            val showAiSection = matchesQuery("ai", "extraction", "gemini", "grok", "openai", "ollama", "local", "api key", "model")
            val showSecuritySection = matchesQuery("security", "app lock", "biometric", "fingerprint", "pin", "screenshot", "flag_secure", "local-only", "air-gapped", "network")
            val showDataSection = matchesQuery("data", "backup", "ofbackup", "restore", "json", "export", "legal dossier", "succession", "pdf", "csv", "wipe", "delete", "reset")
            val showHelpSection = matchesQuery("help", "guide", "onboarding", "threat model", "privacy", "version", "sqlcipher", "developer", "github")
            val showLegalSection = matchesQuery("legal", "license", "disclaimer", "as-is", "apache", "open source")
            val hasAnySearchMatch = showDisplaySection || showMarketSection || showAiSection ||
                showSecuritySection || showDataSection || showHelpSection || showLegalSection

            Column(modifier = Modifier.fillMaxSize()) {
                AnimatedSearchField(
                    visible = searchVisible || searchQuery.isNotEmpty(),
                    query = searchQuery,
                    onQueryChange = { searchQuery = it },
                    placeholder = "Search settings (currency, backup, AI, lock...)",
                    contentPadding = PaddingValues(
                        start = horizontalPadding,
                        top = 4.dp,
                        end = horizontalPadding,
                        bottom = 8.dp,
                    ),
                    showBottomDivider = true,
                )
                if (normalizedQuery.isEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(colors.background)
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = horizontalPadding, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SettingsQuickSection.entries.forEach { section ->
                            val selected = activeQuickSection == section
                            val pillContainer by animateColorAsState(
                                targetValue = if (selected) colors.brand else colors.surface,
                                animationSpec = tween(durationMillis = 180),
                                label = "settings_nav_pill_bg",
                            )
                            val pillText by animateColorAsState(
                                targetValue = if (selected) colors.onAccent else colors.content,
                                animationSpec = tween(durationMillis = 180),
                                label = "settings_nav_pill_fg",
                            )
                            Surface(
                                onClick = {
                                    coroutineScope.launch {
                                        listState.animateScrollToItem(section.itemIndex)
                                    }
                                },
                                shape = CircleShape,
                                color = pillContainer,
                                border = if (selected) null else BorderStroke(1.dp, colors.border),
                            ) {
                                Text(
                                    text = section.label,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    ),
                                    color = pillText,
                                    modifier = Modifier.padding(horizontal = 13.dp, vertical = 6.dp),
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                    HorizontalDivider(thickness = 1.dp, color = colors.divider)
                }

                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(
                        start = horizontalPadding,
                        top = 10.dp,
                        end = horizontalPadding,
                        bottom = 100.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    if (!hasAnySearchMatch) {
                        item(key = "settings_no_matches") {
                            SectionSurfaceCard(
                                contentPadding = PaddingValues(vertical = 24.dp, horizontal = 18.dp),
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = "No matching settings",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = colors.content,
                                    )
                                    Text(
                                        text = "Try searching for theme, currency, Gemini, Ollama, backup, PDF, or PIN.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.muted,
                                    )
                                    TextButton(onClick = { searchQuery = "" }) {
                                        Text("Clear Search", color = colors.brand)
                                    }
                                }
                            }
                        }
                    }

                    // Section 0: Appearance & Display
                    if (showDisplaySection) {
                        item(key = "section_display") {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            SettingsSectionLabel(
                                icon = Icons.Filled.Palette,
                                title = "Appearance & Display",
                                subtitle = "Theme, privacy masking, density & base currency",
                            )
                            GroupedListCard {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        SettingsRowIconBadge(
                                            icon = Icons.Filled.SettingsBrightness,
                                            tint = colors.brand,
                                            background = colors.brandSubtle,
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "Appearance Theme",
                                                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                                                color = colors.content,
                                            )
                                            Text(
                                                text = "Choose Light, Dark, or follow System setting",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = colors.muted,
                                            )
                                        }
                                    }

                                    ThemeModeSelector(
                                        selectedMode = uiState.themeMode,
                                        onSelectMode = viewModel::onThemeModeSelected,
                                    )
                                }

                                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = colors.divider)

                                SettingsToggleRow(
                                    icon = Icons.Filled.VisibilityOff,
                                    iconTint = colors.infoGlyph,
                                    iconBg = colors.infoSubtle,
                                    title = "Hide Monetary Values",
                                    subtitle = "Mask balances across Home, Assets, Activity & Detail",
                                    checked = !uiState.showValues,
                                    onCheckedChange = { hide -> viewModel.onShowValuesChanged(!hide) },
                                )

                                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = colors.divider)

                                SettingsToggleRow(
                                    icon = Icons.Filled.ViewCompact,
                                    iconTint = colors.warningGlyph,
                                    iconBg = colors.warningSubtle,
                                    title = "Compact List Density",
                                    subtitle = "Tighter vertical spacing in holdings & transaction lists",
                                    checked = uiState.compactMode,
                                    onCheckedChange = viewModel::onCompactModeChanged,
                                )

                                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = colors.divider)

                                SettingsNavigationRow(
                                    icon = Icons.Filled.Paid,
                                    iconTint = colors.gainGlyph,
                                    iconBg = colors.gainSubtle,
                                    title = "Portfolio Base Currency",
                                    subtitle = "Used for Net Worth, allocations & XIRR",
                                    trailingPill = "${currencySymbolFor(uiState.baseCurrency)} ${uiState.baseCurrency}",
                                    onClick = { activeSheet = SettingsSheet.CURRENCY },
                                )
                            }
                        }
                    }
                    }

                    // Section 1: Market Data & Identifiers
                    if (showMarketSection) {
                        item(key = "section_market") {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            SettingsSectionLabel(
                                icon = Icons.Filled.Sync,
                                title = "Market Data & Identifiers",
                                subtitle = "Price sync schedule, benchmarks & holding lookup",
                            )
                            GroupedListCard {
                                val marketSubtitle = remember(
                                    uiState.autoPriceSyncEnabled,
                                    uiState.priceSyncIntervalHours,
                                    uiState.lastMarketSyncAtMillis,
                                ) {
                                    val schedule = if (uiState.autoPriceSyncEnabled) {
                                        "Auto every ${uiState.priceSyncIntervalHours}h"
                                    } else {
                                        "Manual sync"
                                    }
                                    val lastSync = uiState.lastMarketSyncAtMillis?.let { ts ->
                                        java.text.DateFormat.getDateTimeInstance(
                                            java.text.DateFormat.SHORT,
                                            java.text.DateFormat.SHORT,
                                        ).format(java.util.Date(ts))
                                    }
                                    if (lastSync != null) "$schedule • Last: $lastSync" else "$schedule • Tap to sync or configure"
                                }

                                SettingsNavigationRow(
                                    icon = Icons.Filled.Sync,
                                    iconTint = colors.brand,
                                    iconBg = colors.brandSubtle,
                                    title = "Market Price Sync & Benchmarks",
                                    subtitle = marketSubtitle,
                                    trailingPill = when {
                                        uiState.isSyncingMarketPrices -> "Syncing"
                                        uiState.autoPriceSyncEnabled -> "Every ${uiState.priceSyncIntervalHours}h"
                                        else -> "Manual"
                                    },
                                    onClick = { activeSheet = SettingsSheet.MARKET_SYNC },
                                )

                                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = colors.divider)

                                SettingsNavigationRow(
                                    icon = Icons.Filled.Search,
                                    iconTint = colors.infoGlyph,
                                    iconBg = colors.infoSubtle,
                                    title = "Find Missing Asset Identifiers",
                                    subtitle = "Resolve ISIN, ticker, AMFI & CoinGecko IDs",
                                    trailingPill = if (uiState.candidateIdentifierAssetsCount > 0) {
                                        "${uiState.candidateIdentifierAssetsCount} Unlinked"
                                    } else {
                                        "All Linked"
                                    },
                                    onClick = {
                                        viewModel.refreshIdentifierCandidateCount()
                                        activeSheet = SettingsSheet.IDENTIFIER_LOOKUP
                                    },
                                )
                            }
                        }
                    }
                    }

                    // Section 2: AI Extraction (BYOK & Local)
                    if (showAiSection) {
                        item(key = "section_ai") {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            SettingsSectionLabel(
                                icon = Icons.Filled.AutoAwesome,
                                title = "AI Extraction (BYOK & Local)",
                                subtitle = "Active provider, local Ollama & Keystore-encrypted keys",
                            )
                            GroupedListCard {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = "Active AI Provider",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = colors.content,
                                    )
                                    AiProviderSelector(
                                        selectedProvider = uiState.aiProvider,
                                        onSelectProvider = viewModel::onAiProviderSelected,
                                    )
                                }

                                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = colors.divider)

                                SettingsNavigationRow(
                                    icon = Icons.Filled.Key,
                                    iconTint = if (uiState.aiProvider == AiProviderType.GEMINI) colors.brand else colors.muted,
                                    iconBg = if (uiState.aiProvider == AiProviderType.GEMINI) colors.brandSubtle else colors.surfaceSubtle,
                                    title = "Gemini API",
                                    subtitle = buildString {
                                        append(uiState.modelName)
                                        if (!uiState.apiKeyStorageError.isNullOrBlank()) append(" • Reset needed")
                                    },
                                    trailingPill = when {
                                        uiState.aiProvider == AiProviderType.GEMINI -> "Active"
                                        uiState.apiKey.isNotBlank() -> "Key Set"
                                        else -> "Not Set"
                                    },
                                    pillForeground = if (uiState.aiProvider == AiProviderType.GEMINI) colors.brand else null,
                                    pillBackground = if (uiState.aiProvider == AiProviderType.GEMINI) colors.brandSubtle else null,
                                    onClick = { activeSheet = SettingsSheet.AI_GEMINI },
                                )

                                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = colors.divider)

                                SettingsNavigationRow(
                                    icon = Icons.Filled.Key,
                                    iconTint = if (uiState.aiProvider == AiProviderType.GROK) colors.brand else colors.muted,
                                    iconBg = if (uiState.aiProvider == AiProviderType.GROK) colors.brandSubtle else colors.surfaceSubtle,
                                    title = "Grok API",
                                    subtitle = buildString {
                                        append(uiState.grokModelName)
                                        if (!uiState.grokApiKeyStorageError.isNullOrBlank()) append(" • Reset needed")
                                    },
                                    trailingPill = when {
                                        uiState.aiProvider == AiProviderType.GROK -> "Active"
                                        uiState.grokApiKey.isNotBlank() -> "Key Set"
                                        else -> "Not Set"
                                    },
                                    pillForeground = if (uiState.aiProvider == AiProviderType.GROK) colors.brand else null,
                                    pillBackground = if (uiState.aiProvider == AiProviderType.GROK) colors.brandSubtle else null,
                                    onClick = { activeSheet = SettingsSheet.AI_GROK },
                                )

                                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = colors.divider)

                                SettingsNavigationRow(
                                    icon = Icons.Filled.Key,
                                    iconTint = if (uiState.aiProvider == AiProviderType.OPENAI_COMPATIBLE) colors.brand else colors.muted,
                                    iconBg = if (uiState.aiProvider == AiProviderType.OPENAI_COMPATIBLE) colors.brandSubtle else colors.surfaceSubtle,
                                    title = "OpenAI-Compatible Endpoint",
                                    subtitle = buildString {
                                        append(uiState.openAiModelName)
                                        if (!uiState.openAiApiKeyStorageError.isNullOrBlank()) append(" • Reset needed")
                                    },
                                    trailingPill = when {
                                        uiState.aiProvider == AiProviderType.OPENAI_COMPATIBLE -> "Active"
                                        uiState.openAiApiKey.isNotBlank() -> "Configured"
                                        else -> "Endpoint"
                                    },
                                    pillForeground = if (uiState.aiProvider == AiProviderType.OPENAI_COMPATIBLE) colors.brand else null,
                                    pillBackground = if (uiState.aiProvider == AiProviderType.OPENAI_COMPATIBLE) colors.brandSubtle else null,
                                    onClick = { activeSheet = SettingsSheet.AI_OPENAI },
                                )

                                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = colors.divider)

                                SettingsNavigationRow(
                                    icon = Icons.Filled.Storage,
                                    iconTint = if (uiState.aiProvider == AiProviderType.OLLAMA) colors.brand else colors.muted,
                                    iconBg = if (uiState.aiProvider == AiProviderType.OLLAMA) colors.brandSubtle else colors.surfaceSubtle,
                                    title = "Ollama (Local / Self-Hosted)",
                                    subtitle = "${uiState.ollamaModelName} • ${uiState.ollamaBaseUrl}",
                                    trailingPill = if (uiState.aiProvider == AiProviderType.OLLAMA) "Active" else "Local",
                                    pillForeground = if (uiState.aiProvider == AiProviderType.OLLAMA) colors.brand else null,
                                    pillBackground = if (uiState.aiProvider == AiProviderType.OLLAMA) colors.brandSubtle else null,
                                    onClick = { activeSheet = SettingsSheet.AI_OLLAMA },
                                )
                            }
                        }
                    }
                    }

                    // Section 3: Security & Privacy
                    if (showSecuritySection) {
                        item(key = "section_security") {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            SettingsSectionLabel(
                                icon = Icons.Filled.Lock,
                                title = "Security & Privacy",
                                subtitle = "Biometric/PIN app lock & air-gapped network control",
                            )
                            GroupedListCard {
                                SettingsToggleRow(
                                    icon = Icons.Filled.Fingerprint,
                                    iconTint = colors.brand,
                                    iconBg = colors.brandSubtle,
                                    title = "App Lock (Biometrics / Device PIN)",
                                    subtitle = "Lock vault on launch, hide screen previews & require auth",
                                    checked = uiState.appLockEnabled,
                                    onCheckedChange = viewModel::onAppLockEnabledChanged,
                                )

                                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = colors.divider)

                                SettingsToggleRow(
                                    icon = Icons.Filled.Visibility,
                                    iconTint = if (!uiState.appLockEnabled || uiState.allowScreenshots) colors.brand else colors.muted,
                                    iconBg = if (!uiState.appLockEnabled || uiState.allowScreenshots) colors.brandSubtle else colors.surfaceSubtle,
                                    title = "Allow Screenshots",
                                    subtitle = when {
                                        !uiState.appLockEnabled -> "Allowed automatically while App Lock is off"
                                        uiState.allowScreenshots -> "Screenshots & screen capture permitted while App Lock is active"
                                        else -> "Blocked by App Lock (FLAG_SECURE) to protect sensitive data"
                                    },
                                    checked = !uiState.appLockEnabled || uiState.allowScreenshots,
                                    enabled = uiState.appLockEnabled,
                                    onCheckedChange = viewModel::onAllowScreenshotsChanged,
                                )

                                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = colors.divider)

                                SettingsNavigationRow(
                                    icon = Icons.Filled.Pin,
                                    iconTint = colors.infoGlyph,
                                    iconBg = colors.infoSubtle,
                                    title = if (uiState.hasVaultPin) "Vault Fallback PIN" else "Set Vault Fallback PIN",
                                    subtitle = if (uiState.hasVaultPin) {
                                        "4–8 digit PBKDF2-protected PIN active for App Lock"
                                    } else {
                                        "Optional fallback PIN if device biometrics aren't used"
                                    },
                                    trailingPill = if (uiState.hasVaultPin) "Configured" else "Optional",
                                    onClick = { showPinDialog = true },
                                )

                                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = colors.divider)

                                SettingsToggleRow(
                                    icon = Icons.Filled.WifiOff,
                                    iconTint = colors.warningGlyph,
                                    iconBg = colors.warningSubtle,
                                    title = "Local-Only Mode",
                                    subtitle = "Block outbound cloud AI & internet market/identifier calls",
                                    checked = uiState.localOnlyMode,
                                    onCheckedChange = viewModel::onLocalOnlyModeChanged,
                                )
                            }
                        }
                    }
                    }

                    // Section 4: Data, Backups & Reports
                    if (showDataSection) {
                        item(key = "section_data") {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            SettingsSectionLabel(
                                icon = Icons.Filled.Storage,
                                title = "Data, Backups & Reports",
                                subtitle = "Encrypted vault backups, JSON schema export & reports",
                            )
                            GroupedListCard {
                                SettingsNavigationRow(
                                    icon = Icons.Filled.Lock,
                                    iconTint = colors.brand,
                                    iconBg = colors.brandSubtle,
                                    title = "Encrypted App Backup",
                                    subtitle = "Export, share, or restore .ofbackup archives",
                                    trailingPill = if (uiState.isExportingBackup || uiState.isImportingBackup) "Working" else ".ofbackup",
                                    onClick = { activeSheet = SettingsSheet.ENCRYPTED_BACKUP },
                                )

                                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = colors.divider)

                                SettingsNavigationRow(
                                    icon = Icons.Filled.Storage,
                                    iconTint = colors.infoGlyph,
                                    iconBg = colors.infoSubtle,
                                    title = "Database Export (JSON)",
                                    subtitle = "Full SQLCipher v${uiState.databaseVersion ?: 1} schema & records",
                                    trailingPill = if (uiState.isExporting) "Exporting" else "JSON",
                                    onClick = { activeSheet = SettingsSheet.JSON_EXPORT },
                                )

                                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = colors.divider)

                                SettingsNavigationRow(
                                    icon = Icons.Filled.Shield,
                                    iconTint = colors.gainGlyph,
                                    iconBg = colors.gainSubtle,
                                    title = "Succession & Legal Dossier",
                                    subtitle = "Tamper-evident claim manifest with SHA-256 hashes",
                                    trailingPill = if (uiState.isExportingDossier) "Generating" else "Markdown",
                                    onClick = { activeSheet = SettingsSheet.LEGAL_DOSSIER },
                                )

                                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = colors.divider)

                                SettingsNavigationRow(
                                    icon = Icons.Filled.Description,
                                    iconTint = colors.brand,
                                    iconBg = colors.brandSubtle,
                                    title = "PDF Financial Reports",
                                    subtitle = "Print-ready Capital Gains (STCG/LTCG), Snapshot & Ledger PDFs",
                                    trailingPill = "${PdfReportType.entries.size} PDFs",
                                    onClick = { activeSheet = SettingsSheet.PDF_REPORTS },
                                )

                                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = colors.divider)

                                SettingsNavigationRow(
                                    icon = Icons.Filled.Description,
                                    iconTint = colors.warningGlyph,
                                    iconBg = colors.warningSubtle,
                                    title = "CSV Financial Reports",
                                    subtitle = "Excel-ready holdings, transactions & STCG/LTCG sheets",
                                    trailingPill = "${CsvReportType.entries.size} Reports",
                                    onClick = { activeSheet = SettingsSheet.CSV_REPORTS },
                                )

                                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = colors.divider)

                                SettingsNavigationRow(
                                    icon = Icons.Filled.DeleteForever,
                                    iconTint = colors.lossGlyph,
                                    iconBg = colors.lossSubtle,
                                    title = "Wipe All Local Data",
                                    subtitle = "Permanently erase SQLCipher DB, documents, keys & settings",
                                    trailingPill = if (uiState.isWipingVault) "Wiping" else "Danger",
                                    pillForeground = colors.lossGlyph,
                                    pillBackground = colors.lossSubtle,
                                    onClick = { showWipeDialog = true },
                                )
                            }
                        }
                    }
                    }

                    // Section 5: Help & About
                    if (showHelpSection) {
                        item(key = "section_help_about") {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            SettingsSectionLabel(
                                icon = Icons.AutoMirrored.Filled.HelpOutline,
                                title = "Help & About",
                                subtitle = "Quick start guide, threat model & app details",
                            )
                            GroupedListCard {
                                SettingsNavigationRow(
                                    icon = Icons.AutoMirrored.Filled.HelpOutline,
                                    iconTint = colors.brand,
                                    iconBg = colors.brandSubtle,
                                    title = "Help & Guide",
                                    subtitle = "6-step quick start, PDF unlock, source trail & backup tips",
                                    trailingPill = "Guide",
                                    pillForeground = colors.brand,
                                    pillBackground = colors.brandSubtle,
                                    onClick = onOpenHelp,
                                )
                                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = colors.divider)
                                SettingsNavigationRow(
                                    icon = Icons.Filled.Info,
                                    iconTint = colors.infoGlyph,
                                    iconBg = colors.infoSubtle,
                                    title = "Privacy Onboarding Guide",
                                    subtitle = "Re-open local-first intro and default vault setup",
                                    trailingPill = "View",
                                    onClick = { viewModel.reopenOnboarding() },
                                )
                                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = colors.divider)
                                SettingsNavigationRow(
                                    icon = Icons.Filled.Shield,
                                    iconTint = colors.gainGlyph,
                                    iconBg = colors.gainSubtle,
                                    title = "Privacy & Threat Model",
                                    subtitle = "What is encrypted on-device vs sent when syncing/parsing",
                                    trailingPill = "Read",
                                    onClick = { activeSheet = SettingsSheet.THREAT_MODEL },
                                )
                                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = colors.divider)
                                SettingsKeyValueRow(
                                    icon = Icons.Filled.VerifiedUser,
                                    iconTint = colors.brand,
                                    iconBg = colors.brandSubtle,
                                    title = "App Version & Vault",
                                    value = "v$appVersion • SQLCipher AES-256",
                                )
                                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = colors.divider)
                                SettingsKeyValueRow(
                                    icon = Icons.Filled.Person,
                                    iconTint = colors.infoGlyph,
                                    iconBg = colors.infoSubtle,
                                    title = "Developed by",
                                    value = DEVELOPER_NAME,
                                )
                                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = colors.divider)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            runCatching {
                                                uriHandler.openUri(DEVELOPER_GITHUB_URL)
                                            }.onFailure {
                                                coroutineScope.launch {
                                                    snackbarHostState.showSnackbar("Unable to open $DEVELOPER_GITHUB_URL")
                                                }
                                            }
                                        }
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    SettingsRowIconBadge(
                                        icon = Icons.Filled.Code,
                                        tint = colors.brand,
                                        background = colors.brandSubtle,
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Source & Profile",
                                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                                            color = colors.content,
                                        )
                                        Text(
                                            text = DEVELOPER_GITHUB_URL,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.brand,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                        contentDescription = "Open GitHub",
                                        tint = colors.muted,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                    }

                    // Section 6: Legal & License
                    if (showLegalSection) {
                        item(key = "section_legal") {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            SettingsSectionLabel(
                                icon = Icons.Filled.Shield,
                                title = "Legal & License",
                                subtitle = "Open-source software license & informational \"As-Is\" disclaimer",
                            )
                            GroupedListCard {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(colors.warningSubtle.copy(alpha = 0.55f))
                                        .clickable { activeSheet = SettingsSheet.LEGAL_DISCLAIMER }
                                        .padding(horizontal = 16.dp, vertical = 14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Warning,
                                            contentDescription = null,
                                            tint = colors.warningGlyph,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Text(
                                            text = "Important \"As-Is\" Disclaimer",
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                            color = colors.content,
                                            modifier = Modifier.weight(1f),
                                        )
                                        StatusPill(
                                            label = "As-Is",
                                            foreground = colors.warningGlyph,
                                            background = colors.surface,
                                        )
                                    }
                                    Text(
                                        text = "OpenFolio is provided \"As-Is\" for informational purposes only and does not constitute financial, tax, or legal advice. Developers assume no liability for any data loss, financial loss, or damages.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.content,
                                    )
                                    Text(
                                        text = "Tap to read full terms",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = colors.brand,
                                    )
                                }
                                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = colors.divider)
                                SettingsNavigationRow(
                                    icon = Icons.Filled.Code,
                                    iconTint = colors.brand,
                                    iconBg = colors.brandSubtle,
                                    title = "Open Source License",
                                    subtitle = LegalNotices.APP_LICENSE_TITLE,
                                    trailingPill = "Apache 2.0",
                                    onClick = { activeSheet = SettingsSheet.OPEN_SOURCE_LICENSE },
                                )
                            }
                        }
                    }
                    }
                }
            }
        }
    }

    // Dedicated Bottom Sheets for Clean Information Architecture
    activeSheet?.let { sheet ->
        ModalBottomSheet(
            onDismissRequest = { activeSheet = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = colors.surface,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                when (sheet) {
                    SettingsSheet.CURRENCY -> {
                        BaseCurrencySheetContent(
                            selectedCurrency = uiState.baseCurrency,
                            onSelectCurrency = { code ->
                                viewModel.onBaseCurrencySelected(code)
                                activeSheet = null
                            },
                        )
                    }
                    SettingsSheet.MARKET_SYNC -> {
                        MarketSyncSheetContent(
                            uiState = uiState,
                            onSyncNow = viewModel::syncAllMarketPricesNow,
                            onAutoSyncChanged = viewModel::onAutoPriceSyncChanged,
                            onIntervalSelected = viewModel::onPriceSyncIntervalSelected,
                            onWifiOnlyChanged = viewModel::onPriceSyncWifiOnlyChanged,
                            onGoldBasisSelected = viewModel::onGoldPriceBasisSelected,
                        )
                    }
                    SettingsSheet.AI_GEMINI -> {
                        AiProviderSheetContent(
                            providerLabel = "Gemini API (BYOK)",
                            isActive = uiState.aiProvider == AiProviderType.GEMINI,
                            onMakeActive = { viewModel.onAiProviderSelected(AiProviderType.GEMINI) },
                            apiKey = uiState.apiKey,
                            onApiKeyChange = viewModel::onApiKeyChange,
                            apiKeyPlaceholder = "AIzaSy...",
                            apiKeyLabel = "Gemini API Key",
                            isKeyVisible = uiState.isKeyVisible,
                            onToggleKeyVisibility = viewModel::toggleKeyVisibility,
                            modelName = uiState.modelName,
                            onModelNameChange = viewModel::onModelNameChange,
                            modelLabel = "Gemini Model",
                            defaultModel = SettingsRepository.DEFAULT_GEMINI_MODEL_NAME,
                            presetModels = SettingsRepository.SUPPORTED_GEMINI_MODELS,
                            isSaving = uiState.isSaving,
                            saveButtonLabel = "Save Gemini Key",
                            onSave = {
                                viewModel.saveApiKey()
                                activeSheet = null
                            },
                            storageError = uiState.apiKeyStorageError,
                            onResetStorage = viewModel::clearCorruptedApiKeyStorage,
                        )
                    }
                    SettingsSheet.AI_GROK -> {
                        AiProviderSheetContent(
                            providerLabel = "Grok API (BYOK)",
                            isActive = uiState.aiProvider == AiProviderType.GROK,
                            onMakeActive = { viewModel.onAiProviderSelected(AiProviderType.GROK) },
                            apiKey = uiState.grokApiKey,
                            onApiKeyChange = viewModel::onGrokApiKeyChange,
                            apiKeyPlaceholder = "xai-...",
                            apiKeyLabel = "Grok API Key",
                            isKeyVisible = uiState.isGrokKeyVisible,
                            onToggleKeyVisibility = viewModel::toggleGrokKeyVisibility,
                            modelName = uiState.grokModelName,
                            onModelNameChange = viewModel::onGrokModelNameChange,
                            modelLabel = "Grok Model",
                            defaultModel = SettingsRepository.DEFAULT_GROK_MODEL_NAME,
                            presetModels = SettingsRepository.SUPPORTED_GROK_MODELS,
                            isSaving = uiState.isSavingGrok,
                            saveButtonLabel = "Save Grok Key",
                            onSave = {
                                viewModel.saveGrokApiKey()
                                activeSheet = null
                            },
                            storageError = uiState.grokApiKeyStorageError,
                            onResetStorage = viewModel::clearCorruptedGrokApiKeyStorage,
                        )
                    }
                    SettingsSheet.AI_OPENAI -> {
                        AiProviderSheetContent(
                            providerLabel = "OpenAI-Compatible Endpoint",
                            isActive = uiState.aiProvider == AiProviderType.OPENAI_COMPATIBLE,
                            onMakeActive = { viewModel.onAiProviderSelected(AiProviderType.OPENAI_COMPATIBLE) },
                            baseUrl = uiState.openAiBaseUrl,
                            onBaseUrlChange = viewModel::onOpenAiBaseUrlChange,
                            baseUrlLabel = "Base URL (v1)",
                            baseUrlPlaceholder = OpenAiCompatibleAiProvider.DEFAULT_BASE_URL,
                            apiKey = uiState.openAiApiKey,
                            onApiKeyChange = viewModel::onOpenAiApiKeyChange,
                            apiKeyPlaceholder = "sk-... (optional for localhost)",
                            apiKeyLabel = "API Key / Bearer Token",
                            isKeyVisible = uiState.isOpenAiKeyVisible,
                            onToggleKeyVisibility = viewModel::toggleOpenAiKeyVisibility,
                            modelName = uiState.openAiModelName,
                            onModelNameChange = viewModel::onOpenAiModelNameChange,
                            modelLabel = "Model Name",
                            defaultModel = OpenAiCompatibleAiProvider.DEFAULT_MODEL_NAME,
                            presetModels = SettingsRepository.SUPPORTED_OPENAI_MODELS,
                            isSaving = uiState.isSavingOpenAi,
                            saveButtonLabel = "Save Endpoint",
                            onSave = {
                                viewModel.saveOpenAiSettings()
                                activeSheet = null
                            },
                            storageError = uiState.openAiApiKeyStorageError,
                            onResetStorage = viewModel::clearCorruptedOpenAiKeyStorage,
                            securityNote = "Supports OpenAI, OpenRouter, DeepSeek, LM Studio & vLLM. HTTPS is enforced for remote endpoints.",
                        )
                    }
                    SettingsSheet.AI_OLLAMA -> {
                        AiProviderSheetContent(
                            providerLabel = "Ollama (Local / Self-Hosted)",
                            isActive = uiState.aiProvider == AiProviderType.OLLAMA,
                            onMakeActive = { viewModel.onAiProviderSelected(AiProviderType.OLLAMA) },
                            baseUrl = uiState.ollamaBaseUrl,
                            onBaseUrlChange = viewModel::onOllamaBaseUrlChange,
                            baseUrlLabel = "Ollama Server URL",
                            baseUrlPlaceholder = OllamaAiProvider.DEFAULT_BASE_URL,
                            apiKey = uiState.ollamaApiKey,
                            onApiKeyChange = viewModel::onOllamaApiKeyChange,
                            apiKeyPlaceholder = "Optional proxy token",
                            apiKeyLabel = "Optional Bearer Token",
                            isKeyVisible = uiState.isOllamaKeyVisible,
                            onToggleKeyVisibility = viewModel::toggleOllamaKeyVisibility,
                            modelName = uiState.ollamaModelName,
                            onModelNameChange = viewModel::onOllamaModelNameChange,
                            modelLabel = "Ollama Model",
                            defaultModel = OllamaAiProvider.DEFAULT_MODEL_NAME,
                            presetModels = SettingsRepository.SUPPORTED_OLLAMA_MODELS,
                            isSaving = uiState.isSavingOllama,
                            saveButtonLabel = "Save Ollama Settings",
                            onSave = {
                                viewModel.saveOllamaSettings()
                                activeSheet = null
                            },
                            storageError = uiState.ollamaApiKeyStorageError,
                            onResetStorage = viewModel::clearCorruptedOllamaKeyStorage,
                            securityNote = "Local HTTP is permitted for localhost / 127.0.0.1 / 10.0.2.2 (e.g. via adb reverse tcp:11434 tcp:11434). Works in Local-Only Mode.",
                        )
                    }
                    SettingsSheet.THREAT_MODEL -> {
                        ThreatModelSheetContent(appVersion = appVersion)
                    }
                    SettingsSheet.IDENTIFIER_LOOKUP -> {
                        IdentifierLookupSheetContent(
                            uiState = uiState,
                            onToggleCandidate = viewModel::toggleCandidateAssetSelection,
                            onSelectAllCandidates = viewModel::selectAllCandidateAssets,
                            onOpenManualEntry = { assetId -> editingManualCandidateId = assetId },
                            onResolveWithAi = { viewModel.resolveMissingIdentifiers(IdentifierLookupMode.AI_ASSISTED) },
                            onResolveOnline = { viewModel.resolveMissingIdentifiers(IdentifierLookupMode.PUBLIC_CATALOG) },
                            onToggleSelection = viewModel::toggleIdentifierSuggestionSelection,
                            onApplySelected = { viewModel.applySelectedIdentifierSuggestions(syncPricesAfter = true) },
                        )
                    }
                    SettingsSheet.ENCRYPTED_BACKUP -> {
                        EncryptedBackupSheetContent(
                            isExporting = uiState.isExportingBackup,
                            isImporting = uiState.isImportingBackup,
                            onExport = {
                                activeSheet = null
                                appLockSessionGuard?.beginExternalFlow()
                                backupCreateLauncher.launch(viewModel.getDefaultBackupFileName())
                            },
                            onShare = {
                                activeSheet = null
                                viewModel.setPendingBackupShare(true)
                            },
                            onRestore = {
                                activeSheet = null
                                appLockSessionGuard?.beginExternalFlow()
                                backupOpenLauncher.launch(arrayOf("*/*"))
                            },
                        )
                    }
                    SettingsSheet.JSON_EXPORT -> {
                        JsonExportSheetContent(
                            databaseVersion = uiState.databaseVersion ?: 1,
                            tableCount = uiState.tableCount,
                            totalRowCount = uiState.totalRowCount,
                            isExporting = uiState.isExporting,
                            onExport = {
                                activeSheet = null
                                appLockSessionGuard?.beginExternalFlow()
                                exportLauncher.launch(viewModel.getDefaultExportFileName())
                            },
                            onShare = {
                                activeSheet = null
                                viewModel.exportAndShareDatabase()
                            },
                        )
                    }
                    SettingsSheet.LEGAL_DOSSIER -> {
                        LegalDossierSheetContent(
                            isExporting = uiState.isExportingDossier,
                            onExport = {
                                activeSheet = null
                                appLockSessionGuard?.beginExternalFlow()
                                dossierLauncher.launch(viewModel.getDefaultDossierFileName())
                            },
                            onShare = {
                                activeSheet = null
                                viewModel.exportAndShareDossier()
                            },
                        )
                    }
                    SettingsSheet.PDF_REPORTS -> {
                        PdfReportsSheetContent(
                            activeReportType = uiState.activePdfReportType,
                            onDownload = { reportType ->
                                activeSheet = null
                                viewModel.setPendingPdfReportType(reportType)
                                appLockSessionGuard?.beginExternalFlow()
                                pdfCreateLauncher.launch(viewModel.getDefaultPdfFileName(reportType))
                            },
                            onShare = { reportType ->
                                activeSheet = null
                                viewModel.exportAndSharePdfReport(reportType)
                            },
                        )
                    }
                    SettingsSheet.CSV_REPORTS -> {
                        CsvReportsSheetContent(
                            activeReportType = uiState.activeCsvReportType,
                            onDownload = { reportType ->
                                activeSheet = null
                                viewModel.setPendingCsvReportType(reportType)
                                appLockSessionGuard?.beginExternalFlow()
                                csvCreateLauncher.launch(viewModel.getDefaultCsvFileName(reportType))
                            },
                            onShare = { reportType ->
                                activeSheet = null
                                viewModel.exportAndShareCsvReport(reportType)
                            },
                        )
                    }
                    SettingsSheet.LEGAL_DISCLAIMER -> {
                        LegalDisclaimerSheetContent()
                    }
                    SettingsSheet.OPEN_SOURCE_LICENSE -> {
                        OpenSourceLicenseSheetContent()
                    }
                }
            }
        }
    }

    pendingBackupSaveUri?.let { saveUri ->
        BackupExportPasswordDialog(
            mode = BackupExportMode.SAVE_FILE,
            onDismiss = { viewModel.cancelPendingBackupSave() },
            onConfirm = { password, includeApiKey ->
                viewModel.setPendingBackupSaveUri(null)
                viewModel.exportEncryptedBackupToUri(
                    uri = saveUri,
                    password = password,
                    includeApiKey = includeApiKey,
                )
            },
        )
    }

    if (pendingBackupShare && pendingBackupSaveUri == null) {
        BackupExportPasswordDialog(
            mode = BackupExportMode.SHARE,
            onDismiss = { viewModel.setPendingBackupShare(false) },
            onConfirm = { password, includeApiKey ->
                viewModel.setPendingBackupShare(false)
                viewModel.exportAndShareEncryptedBackup(
                    password = password,
                    includeApiKey = includeApiKey,
                )
            },
        )
    }

    pendingRestoreUri?.let { targetUri ->
        BackupRestorePasswordDialog(
            onDismiss = { viewModel.setPendingRestoreUri(null) },
            onConfirm = { password ->
                viewModel.setPendingRestoreUri(null)
                viewModel.importEncryptedBackupFromUri(targetUri, password)
            },
        )
    }

    editingManualCandidateId?.let { targetId ->
        val candidate = uiState.candidateIdentifierAssets.firstOrNull { it.assetId == targetId }
        if (candidate != null) {
            ManualIdentifierEntryDialog(
                candidate = candidate,
                amfiSearchResults = uiState.amfiSearchResults,
                isSaving = uiState.isSavingManualIdentifier,
                onSearchAmfi = viewModel::searchAmfiSchemes,
                onDismiss = {
                    viewModel.clearAmfiSearchResults()
                    editingManualCandidateId = null
                },
                onSave = { isin, ticker, yahooSymbol, amfiCode, coingeckoId ->
                    editingManualCandidateId = null
                    viewModel.saveManualAssetIdentifier(
                        assetId = candidate.assetId,
                        isin = isin,
                        ticker = ticker,
                        yahooSymbol = yahooSymbol,
                        amfiSchemeCode = amfiCode,
                        coingeckoId = coingeckoId,
                        syncPriceAfter = true,
                    )
                },
            )
        }
    }

    if (showPinDialog) {
        VaultPinSetupDialog(
            hasExistingPin = uiState.hasVaultPin,
            onDismiss = { showPinDialog = false },
            onSavePin = { pin ->
                showPinDialog = false
                viewModel.setVaultPin(pin)
            },
            onRemovePin = {
                showPinDialog = false
                viewModel.clearVaultPin()
            },
        )
    }

    if (showWipeDialog) {
        WipeVaultConfirmationDialog(
            isWiping = uiState.isWipingVault,
            onDismiss = { if (!uiState.isWipingVault) showWipeDialog = false },
            onConfirmWipe = {
                showWipeDialog = false
                viewModel.wipeAllLocalData()
            },
        )
    }
}

@Composable
private fun SettingsSectionLabel(
    icon: ImageVector,
    title: String,
    subtitle: String,
) {
    val colors = LocalOpenFolioColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colors.brand,
            modifier = Modifier.size(18.dp),
        )
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = colors.content,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = colors.muted,
            )
        }
    }
}

@Composable
private fun SettingsRowIconBadge(
    icon: ImageVector,
    tint: Color,
    background: Color,
) {
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(background),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(20.dp),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AiProviderSelector(
    selectedProvider: AiProviderType,
    onSelectProvider: (AiProviderType) -> Unit,
) {
    val colors = LocalOpenFolioColors.current
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        AiProviderType.entries.forEach { provider ->
            val selected = selectedProvider == provider
            Surface(
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable { onSelectProvider(provider) },
                shape = CircleShape,
                color = if (selected) colors.brand else colors.surfaceSubtle,
                border = BorderStroke(1.dp, if (selected) colors.brand else colors.border),
            ) {
                Row(
                    modifier = Modifier.padding(vertical = 8.dp, horizontal = 14.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = provider.shortLabel,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        color = if (selected) colors.onAccent else colors.content,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MarketSyncSheetContent(
    uiState: SettingsUiState,
    onSyncNow: () -> Unit,
    onAutoSyncChanged: (Boolean) -> Unit,
    onIntervalSelected: (Int) -> Unit,
    onWifiOnlyChanged: (Boolean) -> Unit,
    onGoldBasisSelected: (GoldPriceBasis) -> Unit,
) {
    val colors = LocalOpenFolioColors.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 560.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            text = "Market Price Sync & Benchmarks",
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            color = colors.content,
        )
        Text(
            text = "Keyless quotes via Yahoo Finance, AMFI, CoinGecko & Frankfurter.",
            style = MaterialTheme.typography.bodySmall,
            color = colors.muted,
        )

        Button(
            onClick = onSyncNow,
            enabled = !uiState.isSyncingMarketPrices,
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = colors.brand,
                contentColor = colors.onAccent,
            ),
            shape = RoundedCornerShape(12.dp),
        ) {
            if (uiState.isSyncingMarketPrices) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    color = colors.onAccent,
                    strokeWidth = 2.dp,
                )
                Spacer(Modifier.width(8.dp))
                Text("Syncing Market Prices…")
            } else {
                Icon(
                    imageVector = Icons.Filled.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text("Sync Market Prices Now")
            }
        }

        val syncStatusLine = when {
            uiState.lastMarketSyncAtMillis != null -> {
                val formattedTime = java.text.DateFormat.getDateTimeInstance(
                    java.text.DateFormat.MEDIUM,
                    java.text.DateFormat.SHORT,
                ).format(java.util.Date(uiState.lastMarketSyncAtMillis!!))
                val suffix = uiState.lastMarketSyncSummary?.let { " • $it" }.orEmpty()
                "Last synced: $formattedTime$suffix"
            }
            else -> "Not synced yet. Tap above to fetch latest quotes."
        }
        Text(
            text = syncStatusLine,
            style = MaterialTheme.typography.labelSmall.withTabularFigures(),
            color = colors.muted,
        )

        GroupedListCard(cornerRadius = 16.dp) {
            SettingsToggleRow(
                icon = Icons.Filled.Sync,
                iconTint = colors.brand,
                iconBg = colors.brandSubtle,
                title = "Auto-Sync Market Prices",
                subtitle = "Background WorkManager sync during market hours",
                checked = uiState.autoPriceSyncEnabled,
                onCheckedChange = onAutoSyncChanged,
            )

            AnimatedVisibility(visible = uiState.autoPriceSyncEnabled) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = colors.divider)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "Sync Frequency",
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.content,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            SettingsRepository.SUPPORTED_PRICE_SYNC_INTERVALS.forEach { hours ->
                                FilterChip(
                                    selected = uiState.priceSyncIntervalHours == hours,
                                    onClick = { onIntervalSelected(hours) },
                                    shape = CircleShape,
                                    label = {
                                        Text(
                                            text = "Every ${hours}h",
                                            style = MaterialTheme.typography.labelSmall.withTabularFigures(),
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = colors.brandSubtle,
                                        selectedLabelColor = colors.brand,
                                        containerColor = colors.surfaceSubtle,
                                        labelColor = colors.content,
                                    ),
                                )
                            }
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = colors.divider)

                    SettingsToggleRow(
                        icon = Icons.Filled.Wifi,
                        iconTint = colors.infoGlyph,
                        iconBg = colors.infoSubtle,
                        title = "Wi-Fi Only Sync",
                        subtitle = "Skip background fetches on metered cellular data",
                        checked = uiState.priceSyncWifiOnly,
                        onCheckedChange = onWifiOnlyChanged,
                    )
                }
            }

            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = colors.divider)

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Gold Price Benchmark",
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.content,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    GoldPriceBasis.entries.forEach { basis ->
                        FilterChip(
                            selected = uiState.goldPriceBasis == basis,
                            onClick = { onGoldBasisSelected(basis) },
                            shape = CircleShape,
                            label = {
                                Text(
                                    text = basis.label,
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = colors.brandSubtle,
                                selectedLabelColor = colors.brand,
                                containerColor = colors.surfaceSubtle,
                                labelColor = colors.content,
                            ),
                        )
                    }
                }
            }
        }

        SecurityNoteBanner(
            icon = Icons.Filled.Shield,
            text = "Only public ticker symbols, ISINs, or CoinGecko IDs are queried. Quantities, invested amounts, and personal data never leave your device.",
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AiProviderSheetContent(
    providerLabel: String,
    isActive: Boolean,
    onMakeActive: () -> Unit,
    apiKey: String,
    onApiKeyChange: (String) -> Unit,
    apiKeyPlaceholder: String,
    apiKeyLabel: String,
    isKeyVisible: Boolean,
    onToggleKeyVisibility: () -> Unit,
    modelName: String,
    onModelNameChange: (String) -> Unit,
    modelLabel: String,
    defaultModel: String,
    presetModels: List<String>,
    isSaving: Boolean,
    saveButtonLabel: String,
    onSave: () -> Unit,
    storageError: String?,
    onResetStorage: () -> Unit,
    baseUrl: String? = null,
    onBaseUrlChange: ((String) -> Unit)? = null,
    baseUrlLabel: String = "Server Base URL",
    baseUrlPlaceholder: String = "",
    securityNote: String = "Encrypted with Android Keystore and sent directly to your selected provider only when parsing statements or looking up public symbols.",
) {
    val colors = LocalOpenFolioColors.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 580.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = providerLabel,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = colors.content,
            )
            if (isActive) {
                StatusPill(
                    label = "Active",
                    foreground = colors.brand,
                    background = colors.brandSubtle,
                )
            } else {
                TextButton(onClick = onMakeActive) {
                    Text("Set Active", color = colors.brand)
                }
            }
        }

        if (baseUrl != null && onBaseUrlChange != null) {
            OutlinedTextField(
                value = baseUrl,
                onValueChange = onBaseUrlChange,
                modifier = Modifier.fillMaxWidth(),
                label = { Text(baseUrlLabel) },
                placeholder = { Text(baseUrlPlaceholder) },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = colors.brand,
                    unfocusedBorderColor = colors.border,
                    focusedLabelColor = colors.brand,
                    cursorColor = colors.brand,
                    focusedTextColor = colors.content,
                    unfocusedTextColor = colors.content,
                ),
            )
        }

        OutlinedTextField(
            value = apiKey,
            onValueChange = onApiKeyChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text(apiKeyLabel) },
            placeholder = { Text(apiKeyPlaceholder) },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            visualTransformation = if (isKeyVisible) {
                VisualTransformation.None
            } else {
                PasswordVisualTransformation()
            },
            trailingIcon = {
                IconButton(onClick = onToggleKeyVisibility) {
                    Icon(
                        imageVector = if (isKeyVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                        contentDescription = if (isKeyVisible) "Hide API Key" else "Show API Key",
                        tint = colors.muted,
                    )
                }
            },
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = colors.brand,
                unfocusedBorderColor = colors.border,
                focusedLabelColor = colors.brand,
                cursorColor = colors.brand,
                focusedTextColor = colors.content,
                unfocusedTextColor = colors.content,
            ),
        )

        OutlinedTextField(
            value = modelName,
            onValueChange = onModelNameChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text(modelLabel) },
            placeholder = { Text(defaultModel) },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = colors.brand,
                unfocusedBorderColor = colors.border,
                focusedLabelColor = colors.brand,
                cursorColor = colors.brand,
                focusedTextColor = colors.content,
                unfocusedTextColor = colors.content,
            ),
        )

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            presetModels.forEach { preset ->
                FilterChip(
                    selected = modelName.equals(preset, ignoreCase = true),
                    onClick = { onModelNameChange(preset) },
                    shape = CircleShape,
                    label = {
                        Text(
                            text = preset,
                            style = MaterialTheme.typography.labelSmall,
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = colors.brandSubtle,
                        selectedLabelColor = colors.brand,
                        containerColor = colors.surfaceSubtle,
                        labelColor = colors.content,
                    ),
                )
            }
        }

        Button(
            onClick = onSave,
            enabled = !isSaving,
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = colors.brand,
                contentColor = colors.onAccent,
            ),
            shape = RoundedCornerShape(12.dp),
        ) {
            if (isSaving) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    color = colors.onAccent,
                    strokeWidth = 2.dp,
                )
                Spacer(Modifier.width(8.dp))
            }
            Text(
                text = saveButtonLabel,
                style = MaterialTheme.typography.labelLarge,
            )
        }

        if (!storageError.isNullOrBlank()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        color = colors.lossSubtle,
                        shape = RoundedCornerShape(10.dp),
                    )
                    .border(
                        width = 1.dp,
                        color = colors.lossGlyph.copy(alpha = 0.35f),
                        shape = RoundedCornerShape(10.dp),
                    )
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = storageError,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.content,
                )
                TextButton(
                    onClick = onResetStorage,
                    contentPadding = PaddingValues(0.dp),
                ) {
                    Text(
                        text = "Reset Key Storage",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.lossGlyph,
                    )
                }
            }
        }

        SecurityNoteBanner(
            icon = Icons.Filled.Lock,
            text = securityNote,
        )
    }
}

@Composable
private fun SettingsNavigationRow(
    icon: ImageVector,
    iconTint: Color,
    iconBg: Color,
    title: String,
    subtitle: String,
    trailingPill: String? = null,
    pillForeground: Color? = null,
    pillBackground: Color? = null,
    onClick: () -> Unit,
) {
    val colors = LocalOpenFolioColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SettingsRowIconBadge(icon = icon, tint = iconTint, background = iconBg)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                color = colors.content,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = colors.muted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (!trailingPill.isNullOrBlank()) {
            StatusPill(
                label = trailingPill,
                foreground = pillForeground ?: colors.content,
                background = pillBackground ?: colors.surfaceSubtle,
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = colors.muted,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun SettingsKeyValueRow(
    icon: ImageVector,
    iconTint: Color,
    iconBg: Color,
    title: String,
    value: String,
) {
    val colors = LocalOpenFolioColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SettingsRowIconBadge(icon = icon, tint = iconTint, background = iconBg)
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
            color = colors.content,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium).withTabularFigures(),
            color = colors.muted,
        )
    }
}

@Composable
private fun BaseCurrencySheetContent(
    selectedCurrency: String,
    onSelectCurrency: (String) -> Unit,
) {
    val colors = LocalOpenFolioColors.current
    val currencyNames = mapOf(
        "INR" to "Indian Rupee",
        "USD" to "US Dollar",
        "EUR" to "Euro",
        "GBP" to "British Pound",
        "AED" to "UAE Dirham",
        "SGD" to "Singapore Dollar",
    )

    Text(
        text = "Portfolio Base Currency",
        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
        color = colors.content,
    )
    Text(
        text = "All Net Worth totals, allocations, and analytics convert into this base currency.",
        style = MaterialTheme.typography.bodySmall,
        color = colors.muted,
    )
    GroupedListCard(cornerRadius = 16.dp) {
        SettingsRepository.SUPPORTED_BASE_CURRENCIES.forEachIndexed { index, code ->
            val selected = selectedCurrency.equals(code, ignoreCase = true)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSelectCurrency(code) }
                    .background(if (selected) colors.brandSubtle.copy(alpha = 0.45f) else Color.Transparent)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(if (selected) colors.brand else colors.surfaceSubtle),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = currencySymbolFor(code),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = if (selected) colors.onAccent else colors.content,
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = code,
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.content,
                    )
                    Text(
                        text = currencyNames[code] ?: code,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.muted,
                    )
                }
                if (selected) {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = "Selected",
                        tint = colors.brand,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            if (index < SettingsRepository.SUPPORTED_BASE_CURRENCIES.lastIndex) {
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = colors.divider)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EncryptedBackupSheetContent(
    isExporting: Boolean,
    isImporting: Boolean,
    onExport: () -> Unit,
    onShare: () -> Unit,
    onRestore: () -> Unit,
) {
    val colors = LocalOpenFolioColors.current
    Text(
        text = "Encrypted App Backup",
        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
        color = colors.content,
    )
    Text(
        text = "Creates a password-protected .ofbackup archive containing your database, Inbox documents, extracted text, and app preferences.",
        style = MaterialTheme.typography.bodySmall,
        color = colors.muted,
    )
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Button(
            onClick = onExport,
            enabled = !isExporting && !isImporting,
            modifier = Modifier
                .weight(1f)
                .widthIn(min = 136.dp)
                .defaultMinSize(minHeight = 48.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = colors.brand,
                contentColor = colors.onAccent,
            ),
            shape = RoundedCornerShape(12.dp),
        ) {
            Icon(Icons.Filled.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Export Backup", maxLines = 2)
        }
        OutlinedButton(
            onClick = onShare,
            enabled = !isExporting && !isImporting,
            modifier = Modifier
                .weight(1f)
                .widthIn(min = 120.dp)
                .defaultMinSize(minHeight = 48.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.brand),
            border = BorderStroke(1.dp, colors.brand),
            shape = RoundedCornerShape(12.dp),
        ) {
            Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Share", maxLines = 2)
        }
    }
    OutlinedButton(
        onClick = onRestore,
        enabled = !isExporting && !isImporting,
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.content),
        border = BorderStroke(1.dp, colors.border),
        shape = RoundedCornerShape(12.dp),
    ) {
        Icon(Icons.Filled.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp), tint = colors.brand)
        Spacer(Modifier.width(8.dp))
        Text("Import & Restore (.ofbackup)", maxLines = 2)
    }
    SecurityNoteBanner(
        icon = Icons.Filled.Info,
        text = "Encrypted with AES-256-GCM + PBKDF2. Passwords are never stored — keep yours safe.",
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun JsonExportSheetContent(
    databaseVersion: Int,
    tableCount: Int?,
    totalRowCount: Long?,
    isExporting: Boolean,
    onExport: () -> Unit,
    onShare: () -> Unit,
) {
    val colors = LocalOpenFolioColors.current
    Text(
        text = "Database Export (JSON)",
        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
        color = colors.content,
    )
    Text(
        text = "Exports an unencrypted structured JSON snapshot of your local SQLCipher schema and records for inspection or migration.",
        style = MaterialTheme.typography.bodySmall,
        color = colors.muted,
    )
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        StatusPill("Schema v$databaseVersion", colors.brand, colors.brandSubtle)
        tableCount?.let { StatusPill("$it Tables", colors.content, colors.surfaceSubtle) }
        totalRowCount?.let { StatusPill("$it Records", colors.content, colors.surfaceSubtle) }
    }
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Button(
            onClick = onExport,
            enabled = !isExporting,
            modifier = Modifier
                .weight(1f)
                .widthIn(min = 132.dp)
                .defaultMinSize(minHeight = 48.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = colors.brand,
                contentColor = colors.onAccent,
            ),
            shape = RoundedCornerShape(12.dp),
        ) {
            Icon(Icons.Filled.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Export File", maxLines = 2)
        }
        OutlinedButton(
            onClick = onShare,
            enabled = !isExporting,
            modifier = Modifier
                .weight(1f)
                .widthIn(min = 120.dp)
                .defaultMinSize(minHeight = 48.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.brand),
            border = BorderStroke(1.dp, colors.brand),
            shape = RoundedCornerShape(12.dp),
        ) {
            Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Share", maxLines = 2)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LegalDossierSheetContent(
    isExporting: Boolean,
    onExport: () -> Unit,
    onShare: () -> Unit,
) {
    val colors = LocalOpenFolioColors.current
    Text(
        text = "Succession & Legal Claim Dossier",
        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
        color = colors.content,
    )
    Text(
        text = "Generates a human-readable Markdown source-of-truth manifest listing Folio numbers, Demat accounts, asset identifiers, and statement SHA-256 hashes for legal heirs and estate claims.",
        style = MaterialTheme.typography.bodySmall,
        color = colors.muted,
    )
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Button(
            onClick = onExport,
            enabled = !isExporting,
            modifier = Modifier
                .weight(1f)
                .widthIn(min = 140.dp)
                .defaultMinSize(minHeight = 48.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = colors.brand,
                contentColor = colors.onAccent,
            ),
            shape = RoundedCornerShape(12.dp),
        ) {
            Icon(Icons.Filled.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Export Dossier", maxLines = 2)
        }
        OutlinedButton(
            onClick = onShare,
            enabled = !isExporting,
            modifier = Modifier
                .weight(1f)
                .widthIn(min = 120.dp)
                .defaultMinSize(minHeight = 48.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.brand),
            border = BorderStroke(1.dp, colors.brand),
            shape = RoundedCornerShape(12.dp),
        ) {
            Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Share", maxLines = 2)
        }
    }
}

@Composable
private fun CsvReportsSheetContent(
    activeReportType: CsvReportType?,
    onDownload: (CsvReportType) -> Unit,
    onShare: (CsvReportType) -> Unit,
) {
    val colors = LocalOpenFolioColors.current
    val anyBusy = activeReportType != null

    Text(
        text = "CSV Financial Reports",
        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
        color = colors.content,
    )
    Text(
        text = "Export spreadsheet-ready statements for Excel, tax filing, or auditing.",
        style = MaterialTheme.typography.bodySmall,
        color = colors.muted,
    )
    GroupedListCard(cornerRadius = 16.dp) {
        CsvReportType.entries.forEachIndexed { index, reportType ->
            val isBusy = activeReportType == reportType
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = reportType.title,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.content,
                    )
                    Text(
                        text = reportType.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.muted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(
                    onClick = { onDownload(reportType) },
                    enabled = !anyBusy,
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = colors.brand,
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.FileDownload,
                            contentDescription = "Download ${reportType.title}",
                            tint = colors.brand,
                        )
                    }
                }
                IconButton(
                    onClick = { onShare(reportType) },
                    enabled = !anyBusy,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Share,
                        contentDescription = "Share ${reportType.title}",
                        tint = colors.muted,
                    )
                }
            }
            if (index < CsvReportType.entries.lastIndex) {
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = colors.divider)
            }
        }
    }
}

@Composable
private fun PdfReportsSheetContent(
    activeReportType: PdfReportType?,
    onDownload: (PdfReportType) -> Unit,
    onShare: (PdfReportType) -> Unit,
) {
    val colors = LocalOpenFolioColors.current
    val anyBusy = activeReportType != null

    Text(
        text = "PDF Financial Reports",
        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
        color = colors.content,
    )
    Text(
        text = "Generate print-ready A4 PDFs with FIFO STCG/LTCG rules, valuation summaries, and page-footer disclaimers.",
        style = MaterialTheme.typography.bodySmall,
        color = colors.muted,
    )
    GroupedListCard(cornerRadius = 16.dp) {
        PdfReportType.entries.forEachIndexed { index, reportType ->
            val isBusy = activeReportType == reportType
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = reportType.title,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.content,
                    )
                    Text(
                        text = reportType.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.muted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(
                    onClick = { onDownload(reportType) },
                    enabled = !anyBusy,
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = colors.brand,
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.FileDownload,
                            contentDescription = "Save ${reportType.title} PDF",
                            tint = colors.brand,
                        )
                    }
                }
                IconButton(
                    onClick = { onShare(reportType) },
                    enabled = !anyBusy,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Share,
                        contentDescription = "Share ${reportType.title} PDF",
                        tint = colors.muted,
                    )
                }
            }
            if (index < PdfReportType.entries.lastIndex) {
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = colors.divider)
            }
        }
    }
}

@Composable
private fun LegalDisclaimerSheetContent() {
    val colors = LocalOpenFolioColors.current
    Text(
        text = "Legal Disclaimer (\"As-Is\")",
        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
        color = colors.content,
    )
    Text(
        text = "Informational Use Only • No Financial or Tax Advice",
        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
        color = colors.warningGlyph,
    )
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 380.dp),
        shape = RoundedCornerShape(14.dp),
        color = colors.surfaceSubtle,
        border = BorderStroke(1.dp, colors.border),
    ) {
        Text(
            text = LegalNotices.AS_IS_DISCLAIMER_TEXT,
            style = MaterialTheme.typography.bodySmall,
            color = colors.content,
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
        )
    }
}

@Composable
private fun OpenSourceLicenseSheetContent() {
    val colors = LocalOpenFolioColors.current
    Text(
        text = LegalNotices.APP_LICENSE_TITLE,
        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
        color = colors.content,
    )
    Text(
        text = LegalNotices.APP_LICENSE_SUMMARY,
        style = MaterialTheme.typography.bodySmall,
        color = colors.muted,
    )
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 380.dp),
        shape = RoundedCornerShape(14.dp),
        color = colors.surfaceSubtle,
        border = BorderStroke(1.dp, colors.border),
    ) {
        Text(
            text = LegalNotices.APACHE_2_LICENSE_TEXT,
            style = MaterialTheme.typography.bodySmall,
            color = colors.content,
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
        )
    }
}

@Composable
private fun ThemeModeSelector(
    selectedMode: ThemeMode,
    onSelectMode: (ThemeMode) -> Unit,
) {
    val colors = LocalOpenFolioColors.current
    val options = listOf(
        Triple(ThemeMode.LIGHT, "Light", Icons.Filled.WbSunny),
        Triple(ThemeMode.DARK, "Dark", Icons.Filled.DarkMode),
        Triple(ThemeMode.SYSTEM, "System", Icons.Filled.SettingsBrightness),
    )

    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val compactIconsOnly = maxWidth < 290.dp
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = CircleShape,
            color = colors.surfaceSubtle,
            border = BorderStroke(1.dp, colors.border),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                options.forEach { (mode, label, icon) ->
                    val selected = selectedMode == mode
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .clip(CircleShape)
                            .clickable { onSelectMode(mode) },
                        shape = CircleShape,
                        color = if (selected) colors.brand else Color.Transparent,
                    ) {
                        Row(
                            modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = label,
                                tint = if (selected) colors.onAccent else colors.muted,
                                modifier = Modifier.size(16.dp),
                            )
                            if (!compactIconsOnly) {
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    ),
                                    color = if (selected) colors.onAccent else colors.muted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsToggleRow(
    icon: ImageVector,
    iconTint: Color,
    iconBg: Color,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    val colors = LocalOpenFolioColors.current

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SettingsRowIconBadge(icon = icon, tint = iconTint, background = iconBg)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                color = if (enabled) colors.content else colors.muted,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = colors.muted,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedThumbColor = colors.onAccent,
                checkedTrackColor = colors.brand,
                uncheckedThumbColor = colors.muted,
                uncheckedTrackColor = colors.surfaceSubtle,
                uncheckedBorderColor = colors.border,
            ),
        )
    }
}

@Composable
private fun SecurityNoteBanner(
    icon: ImageVector,
    text: String,
) {
    val colors = LocalOpenFolioColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .background(
                color = colors.brandSubtle,
                shape = RoundedCornerShape(10.dp),
            )
            .padding(12.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colors.brand,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = colors.content,
        )
    }
}

@Composable
private fun BackupExportPasswordDialog(
    mode: BackupExportMode,
    onDismiss: () -> Unit,
    onConfirm: (password: String, includeApiKey: Boolean) -> Unit,
) {
    val colors = LocalOpenFolioColors.current
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var showPassword by rememberSaveable { mutableStateOf(false) }
    var includeApiKey by rememberSaveable { mutableStateOf(false) }
    var validationError by rememberSaveable { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        shape = RoundedCornerShape(20.dp),
        title = {
            Text(
                text = if (mode == BackupExportMode.SAVE_FILE) {
                    "Encrypt & Save Backup"
                } else {
                    "Encrypt & Share Backup"
                },
                style = MaterialTheme.typography.titleMedium,
                color = colors.content,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Set a strong password to encrypt your database, Inbox documents, extracted text, and settings.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.muted,
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = {
                        password = it
                        validationError = null
                    },
                    label = { Text("Backup Password") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                imageVector = if (showPassword) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = if (showPassword) "Hide password" else "Show password",
                                tint = colors.muted,
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = confirmPassword,
                    onValueChange = {
                        confirmPassword = it
                        validationError = null
                    },
                    label = { Text("Confirm Password") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            text = "Include AI API keys (Gemini & Grok)",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.content,
                        )
                        Text(
                            text = "Keep off when sharing with others",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.muted,
                        )
                    }
                    Switch(
                        checked = includeApiKey,
                        onCheckedChange = { includeApiKey = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = colors.onAccent,
                            checkedTrackColor = colors.brand,
                        ),
                    )
                }
                validationError?.let { error ->
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.loss,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    when {
                        password.length < 6 ->
                            validationError = "Password must be at least 6 characters."
                        password != confirmPassword ->
                            validationError = "Passwords do not match."
                        else -> onConfirm(password, includeApiKey)
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.brand,
                    contentColor = colors.onAccent,
                ),
                shape = RoundedCornerShape(10.dp),
            ) {
                Text(if (mode == BackupExportMode.SAVE_FILE) "Encrypt & Save" else "Encrypt & Share")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = colors.muted)
            }
        },
    )
}

@Composable
private fun BackupRestorePasswordDialog(
    onDismiss: () -> Unit,
    onConfirm: (password: String) -> Unit,
) {
    val colors = LocalOpenFolioColors.current
    var password by remember { mutableStateOf("") }
    var showPassword by rememberSaveable { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        shape = RoundedCornerShape(20.dp),
        title = {
            Text(
                text = "Restore Encrypted Backup",
                style = MaterialTheme.typography.titleMedium,
                color = colors.content,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            color = colors.lossSubtle,
                            shape = RoundedCornerShape(10.dp),
                        )
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Warning,
                        contentDescription = null,
                        tint = colors.loss,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "Restoring replaces your current portfolio database, Inbox documents, extracted text, and settings.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.content,
                    )
                }
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Backup Password") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                imageVector = if (showPassword) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = if (showPassword) "Hide password" else "Show password",
                                tint = colors.muted,
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(password) },
                enabled = password.isNotEmpty(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.brand,
                    contentColor = colors.onAccent,
                ),
                shape = RoundedCornerShape(10.dp),
            ) {
                Text("Restore")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = colors.muted)
            }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun IdentifierLookupSheetContent(
    uiState: SettingsUiState,
    onToggleCandidate: (String) -> Unit,
    onSelectAllCandidates: (Boolean) -> Unit,
    onOpenManualEntry: (String) -> Unit,
    onResolveWithAi: () -> Unit,
    onResolveOnline: () -> Unit,
    onToggleSelection: (String) -> Unit,
    onApplySelected: () -> Unit,
) {
    val colors = LocalOpenFolioColors.current
    val hasActiveAiKey = when (uiState.aiProvider) {
        AiProviderType.GEMINI -> !uiState.localOnlyMode && uiState.apiKey.isNotBlank()
        AiProviderType.GROK -> !uiState.localOnlyMode && uiState.grokApiKey.isNotBlank()
        AiProviderType.OPENAI_COMPATIBLE ->
            OpenAiChatCompletionsSupport.isLocalOrLoopbackUrl(uiState.openAiBaseUrl) ||
                (!uiState.localOnlyMode && uiState.openAiApiKey.isNotBlank())
        AiProviderType.OLLAMA -> uiState.ollamaBaseUrl.isNotBlank()
    }
    val busy = uiState.isResolvingIdentifiers || uiState.isApplyingIdentifiers || uiState.isSavingManualIdentifier
    val selectedCandidateCount = uiState.candidateIdentifierAssets.count { it.assetId in uiState.selectedCandidateAssetIds }
    var showManualGuide by rememberSaveable { mutableStateOf(false) }
    val shouldHighlightManualGuide = showManualGuide ||
        uiState.identifierResolutionError != null ||
        uiState.unresolvedCandidateAssetIds.isNotEmpty()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 580.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "Find Asset Identifiers",
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            color = colors.content,
        )
        Text(
            text = "Discover missing ISINs, exchange tickers, Yahoo symbols, AMFI codes, and CoinGecko IDs for accurate live quotes.",
            style = MaterialTheme.typography.bodySmall,
            color = colors.muted,
        )

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StatusPill(
                label = if (uiState.candidateIdentifierAssetsCount > 0) {
                    "${uiState.candidateIdentifierAssetsCount} Unlinked Holdings"
                } else {
                    "All Holdings Linked"
                },
                foreground = if (uiState.candidateIdentifierAssetsCount > 0) colors.warningGlyph else colors.gainGlyph,
                background = if (uiState.candidateIdentifierAssetsCount > 0) colors.warningSubtle else colors.gainSubtle,
            )
            StatusPill(
                label = "Active AI: ${uiState.aiProvider.displayName}",
                foreground = colors.brand,
                background = colors.brandSubtle,
            )
        }

        // Candidate Assets List (explicitly shows which assets will be queried)
        if (uiState.candidateIdentifierAssets.isNotEmpty()) {
            val allSelected = selectedCandidateCount == uiState.candidateIdentifierAssets.size
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Assets to Look Up ($selectedCandidateCount/${uiState.candidateIdentifierAssets.size})",
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.content,
                )
                TextButton(
                    onClick = { onSelectAllCandidates(!allSelected) },
                    enabled = !busy,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = if (allSelected) "Clear All" else "Select All",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.brand,
                    )
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 210.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(
                    items = uiState.candidateIdentifierAssets,
                    key = { it.assetId },
                ) { candidate ->
                    CandidateAssetRow(
                        candidate = candidate,
                        selected = candidate.assetId in uiState.selectedCandidateAssetIds,
                        isUnresolved = candidate.assetId in uiState.unresolvedCandidateAssetIds,
                        enabled = !busy,
                        onToggle = { onToggleCandidate(candidate.assetId) },
                        onManualEdit = { onOpenManualEntry(candidate.assetId) },
                    )
                }
            }
        }

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Button(
                onClick = onResolveWithAi,
                enabled = !busy && hasActiveAiKey && (uiState.candidateIdentifierAssets.isEmpty() || selectedCandidateCount > 0),
                modifier = Modifier
                    .weight(1f)
                    .widthIn(min = 148.dp)
                    .defaultMinSize(minHeight = 48.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.brand,
                    contentColor = colors.onAccent,
                ),
                shape = RoundedCornerShape(12.dp),
            ) {
                if (uiState.isResolvingIdentifiers && uiState.activeLookupMode == IdentifierLookupMode.AI_ASSISTED) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = colors.onAccent,
                        strokeWidth = 2.dp,
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Searching AI…", maxLines = 2)
                } else {
                    Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Lookup with AI", maxLines = 2)
                }
            }
            OutlinedButton(
                onClick = onResolveOnline,
                enabled = !busy && (uiState.candidateIdentifierAssets.isEmpty() || selectedCandidateCount > 0),
                modifier = Modifier
                    .weight(1f)
                    .widthIn(min = 148.dp)
                    .defaultMinSize(minHeight = 48.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.brand),
                border = BorderStroke(1.dp, colors.brand),
                shape = RoundedCornerShape(12.dp),
            ) {
                if (uiState.isResolvingIdentifiers && uiState.activeLookupMode == IdentifierLookupMode.PUBLIC_CATALOG) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = colors.brand,
                        strokeWidth = 2.dp,
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Searching…", maxLines = 2)
                } else {
                    Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Online Catalogs", maxLines = 2)
                }
            }
        }

        if (!hasActiveAiKey) {
            Text(
                text = "Configure your ${uiState.aiProvider.displayName} API key in AI Extraction settings to use AI Lookup, or use Online Catalogs for free.",
                style = MaterialTheme.typography.labelSmall,
                color = colors.muted,
            )
        }

        uiState.identifierResolutionError?.let { errorMsg ->
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                color = colors.lossSubtle,
            ) {
                Text(
                    text = errorMsg,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.lossGlyph,
                    modifier = Modifier.padding(12.dp),
                )
            }
        }

        uiState.identifierResolutionMessage?.let { statusMsg ->
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                color = colors.brandSubtle,
            ) {
                Text(
                    text = statusMsg,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.content,
                    modifier = Modifier.padding(12.dp),
                )
            }
        }

        if (uiState.identifierSuggestions.isNotEmpty()) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 240.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(
                    items = uiState.identifierSuggestions,
                    key = { it.assetId },
                ) { suggestion ->
                    IdentifierSuggestionCard(
                        suggestion = suggestion,
                        selected = suggestion.assetId in uiState.selectedSuggestionAssetIds,
                        onToggle = { onToggleSelection(suggestion.assetId) },
                    )
                }
            }

            val selectedCount = uiState.identifierSuggestions.count { it.assetId in uiState.selectedSuggestionAssetIds }
            Button(
                onClick = onApplySelected,
                enabled = !busy && selectedCount > 0,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.brand,
                    contentColor = colors.onAccent,
                ),
                shape = RoundedCornerShape(12.dp),
            ) {
                if (uiState.isApplyingIdentifiers) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = colors.onAccent,
                        strokeWidth = 2.dp,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Applying & Syncing…")
                } else {
                    Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Apply ($selectedCount) & Sync Prices")
                }
            }
        }

        // Manual Identifier Guide (prominent if AI/Search fails or misses assets; toggleable anytime)
        if (uiState.candidateIdentifierAssets.isNotEmpty()) {
            if (!shouldHighlightManualGuide) {
                TextButton(
                    onClick = { showManualGuide = true },
                    contentPadding = PaddingValues(0.dp),
                ) {
                    Text(
                        text = "Need help finding an identifier manually?",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.brand,
                    )
                }
            } else {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = colors.surfaceSubtle,
                    border = BorderStroke(1.dp, colors.warningGlyph.copy(alpha = 0.45f)),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "Manual Identifier Guide (For Live Prices)",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = colors.content,
                        )
                        Text(
                            text = "• Stocks / ETFs / REITs / Bonds: Enter 12-char ISIN (from CDSL/NSDL/broker statement) or Yahoo Symbol (`RELIANCE.NS` for NSE, `500325.BO` for BSE, `AAPL` for US).\n" +
                                "• Mutual Funds: Tap 'Add ID' on the fund above to search the built-in AMFI catalog or enter the 6-digit AMFI code (e.g., `122639`).\n" +
                                "• Crypto: Enter the lowercase CoinGecko ID (e.g., `bitcoin`, `ethereum`, `solana`).",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.muted,
                        )
                        val firstUnresolved = uiState.candidateIdentifierAssets.firstOrNull {
                            it.assetId in uiState.unresolvedCandidateAssetIds
                        } ?: uiState.candidateIdentifierAssets.firstOrNull()
                        if (firstUnresolved != null) {
                            OutlinedButton(
                                onClick = { onOpenManualEntry(firstUnresolved.assetId) },
                                enabled = !busy,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, colors.brand),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.brand),
                            ) {
                                Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Add Manually for ${firstUnresolved.displayName}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }

        SecurityNoteBanner(
            icon = Icons.Filled.Lock,
            text = "Only public asset names, asset classes, and currencies are queried—quantities, values, and account details stay on your device.",
        )
    }
}

@Composable
private fun CandidateAssetRow(
    candidate: IdentifierCandidateAsset,
    selected: Boolean,
    isUnresolved: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit,
    onManualEdit: () -> Unit,
) {
    val colors = LocalOpenFolioColors.current
    val existingParts = buildList {
        candidate.identifiers.isin?.let { add("ISIN: $it") }
        candidate.identifiers.ticker?.let { add("Ticker: $it") }
        candidate.identifiers.yahooSymbol?.let { add("Yahoo: $it") }
        candidate.identifiers.amfiSchemeCode?.let { add("AMFI: $it") }
        candidate.identifiers.coingeckoId?.let { add("CG: $it") }
    }
    val statusText = when {
        isUnresolved -> "Not matched — tap Add ID"
        existingParts.isNotEmpty() -> "Partial: ${existingParts.joinToString(" • ")}"
        else -> "No identifiers linked"
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onToggle),
        shape = RoundedCornerShape(10.dp),
        color = colors.surfaceSubtle,
        border = BorderStroke(
            width = 1.dp,
            color = when {
                isUnresolved -> colors.warningGlyph.copy(alpha = 0.65f)
                selected -> colors.brand.copy(alpha = 0.6f)
                else -> colors.border
            },
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Checkbox(
                checked = selected,
                onCheckedChange = { if (enabled) onToggle() },
                enabled = enabled,
                colors = CheckboxDefaults.colors(
                    checkedColor = colors.brand,
                    uncheckedColor = colors.muted,
                ),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = candidate.displayName,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.content,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${candidate.assetClass.toDisplayTitle()} (${candidate.currency}) • $statusText",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isUnresolved) colors.warningGlyph else colors.muted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            TextButton(
                onClick = onManualEdit,
                enabled = enabled,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
            ) {
                Text(
                    text = if (existingParts.isEmpty()) "Add ID" else "Edit",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.brand,
                )
            }
        }
    }
}

@Composable
private fun ManualIdentifierEntryDialog(
    candidate: IdentifierCandidateAsset,
    amfiSearchResults: List<AmfiSchemeQuote>,
    isSaving: Boolean,
    onSearchAmfi: (String) -> Unit,
    onDismiss: () -> Unit,
    onSave: (
        isin: String?,
        ticker: String?,
        yahooSymbol: String?,
        amfiSchemeCode: String?,
        coingeckoId: String?,
    ) -> Unit,
) {
    val colors = LocalOpenFolioColors.current
    var tickerText by rememberSaveable(candidate.assetId) { mutableStateOf(candidate.identifiers.ticker.orEmpty()) }
    var isinText by rememberSaveable(candidate.assetId) { mutableStateOf(candidate.identifiers.isin.orEmpty()) }
    var yahooSymbolText by rememberSaveable(candidate.assetId) { mutableStateOf(candidate.identifiers.yahooSymbol.orEmpty()) }
    var amfiCodeText by rememberSaveable(candidate.assetId) { mutableStateOf(candidate.identifiers.amfiSchemeCode.orEmpty()) }
    var amfiQuery by rememberSaveable(candidate.assetId) { mutableStateOf("") }
    var coingeckoIdText by rememberSaveable(candidate.assetId) { mutableStateOf(candidate.identifiers.coingeckoId.orEmpty()) }
    var validationError by rememberSaveable(candidate.assetId) { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        shape = RoundedCornerShape(20.dp),
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Add Identifier Manually",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = colors.content,
                )
                Text(
                    text = "${candidate.displayName} (${candidate.assetClass.toDisplayTitle()})",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.muted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                validationError?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.lossGlyph,
                    )
                }

                manualIdentifierGuideForClass(candidate.assetClass)?.let { guide ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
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

                when (candidate.assetClass) {
                    AssetClass.MUTUAL_FUND -> {
                        OutlinedTextField(
                            value = amfiCodeText,
                            onValueChange = {
                                amfiCodeText = it.filter(Char::isDigit)
                                validationError = null
                            },
                            label = { Text("AMFI Scheme Code (e.g., 122639)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = amfiQuery,
                            onValueChange = {
                                amfiQuery = it
                                onSearchAmfi(it)
                            },
                            label = { Text("Search AMFI Catalog by Scheme Name") },
                            placeholder = { Text("e.g., Parag Parikh Flexi Cap Direct") },
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth(),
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
                                                amfiCodeText = scheme.schemeCode
                                                if (isinText.isBlank() && !scheme.isinPrimary.isNullOrBlank()) {
                                                    isinText = scheme.isinPrimary
                                                }
                                                amfiQuery = ""
                                                validationError = null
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
                                            text = "Code ${scheme.schemeCode} • NAV ₹${scheme.nav.toPlainString()}",
                                            style = MaterialTheme.typography.labelSmall.withTabularFigures(),
                                            color = colors.muted,
                                        )
                                    }
                                }
                            }
                        }
                        OutlinedTextField(
                            value = isinText,
                            onValueChange = {
                                isinText = it
                                validationError = null
                            },
                            label = { Text("ISIN (optional, e.g., INF879O01027)") },
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    AssetClass.CRYPTO -> {
                        OutlinedTextField(
                            value = coingeckoIdText,
                            onValueChange = {
                                coingeckoIdText = it
                                validationError = null
                            },
                            label = { Text("CoinGecko Coin ID (e.g., bitcoin, ethereum)") },
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = tickerText,
                            onValueChange = {
                                tickerText = it
                                validationError = null
                            },
                            label = { Text("Ticker (e.g., BTC, ETH)") },
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    else -> {
                        OutlinedTextField(
                            value = yahooSymbolText,
                            onValueChange = {
                                yahooSymbolText = it
                                validationError = null
                            },
                            label = { Text("Yahoo Finance Symbol (e.g., RELIANCE.NS, AAPL)") },
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = tickerText,
                            onValueChange = {
                                tickerText = it
                                validationError = null
                            },
                            label = { Text("Exchange Ticker (e.g., RELIANCE, AAPL)") },
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = isinText,
                            onValueChange = {
                                isinText = it
                                validationError = null
                            },
                            label = { Text("12-Char ISIN (e.g., INE002A01018)") },
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cleanIsin = isinText.trim().uppercase().takeIf(String::isNotBlank)
                    if (cleanIsin != null && cleanIsin.length != 12) {
                        validationError = "ISIN must be exactly 12 characters (e.g., INE002A01018)."
                        return@Button
                    }
                    val cleanTicker = tickerText.trim().uppercase().takeIf(String::isNotBlank)
                    val cleanYahoo = yahooSymbolText.trim().uppercase().takeIf(String::isNotBlank)
                    val cleanAmfi = amfiCodeText.trim().filter(Char::isDigit).takeIf(String::isNotBlank)
                    val cleanCg = coingeckoIdText.trim().lowercase().takeIf(String::isNotBlank)

                    if (cleanIsin == null && cleanTicker == null && cleanYahoo == null && cleanAmfi == null && cleanCg == null) {
                        validationError = "Enter at least one identifier to save."
                        return@Button
                    }
                    onSave(cleanIsin, cleanTicker, cleanYahoo, cleanAmfi, cleanCg)
                },
                enabled = !isSaving,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.brand,
                    contentColor = colors.onAccent,
                ),
                shape = RoundedCornerShape(10.dp),
            ) {
                Text("Save & Fetch Price")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = colors.muted)
            }
        },
    )
}

@Composable
private fun IdentifierSuggestionCard(
    suggestion: AssetIdentifierSuggestion,
    selected: Boolean,
    onToggle: () -> Unit,
) {
    val colors = LocalOpenFolioColors.current
    val summaryParts = buildList {
        suggestion.suggestedIsin?.let { add("ISIN: $it") }
        suggestion.suggestedTicker?.let { add("Ticker: $it") }
        suggestion.suggestedYahooSymbol?.let { add("Yahoo: $it") }
        suggestion.suggestedAmfiSchemeCode?.let { add("AMFI: $it") }
        suggestion.suggestedCoingeckoId?.let { add("CoinGecko: $it") }
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onToggle),
        shape = RoundedCornerShape(12.dp),
        color = colors.surfaceSubtle,
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) colors.brand else colors.border,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Checkbox(
                checked = selected,
                onCheckedChange = { onToggle() },
                colors = CheckboxDefaults.colors(
                    checkedColor = colors.brand,
                    uncheckedColor = colors.muted,
                ),
            )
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
                        text = suggestion.assetName,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.content,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(6.dp))
                    StatusPill(
                        label = if (suggestion.isVerifiedOnline) "Verified" else "Unverified",
                        foreground = if (suggestion.isVerifiedOnline) colors.gainGlyph else colors.warningGlyph,
                        background = if (suggestion.isVerifiedOnline) colors.gainSubtle else colors.warningSubtle,
                    )
                }
                Text(
                    text = "${suggestion.assetClass.toDisplayTitle()} • ${suggestion.sourceLabel}",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.muted,
                )
                if (summaryParts.isNotEmpty()) {
                    Text(
                        text = summaryParts.joinToString("  •  "),
                        style = MaterialTheme.typography.labelSmall.withTabularFigures(),
                        color = colors.content,
                    )
                }
                suggestion.verificationNote?.let { note ->
                    Text(
                        text = note,
                        style = MaterialTheme.typography.labelSmall.withTabularFigures(),
                        color = if (suggestion.isVerifiedOnline) colors.gainGlyph else colors.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun ThreatModelSheetContent(appVersion: String) {
    val colors = LocalOpenFolioColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 560.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "OpenFolio Threat Model (v$appVersion)",
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            color = colors.content,
        )
        Text(
            text = "OpenFolio uses local-first cryptographic isolation to protect personal wealth records on Android:",
            style = MaterialTheme.typography.bodySmall,
            color = colors.muted,
        )
        val sections = listOf(
            "Database & Files at Rest" to "SQLCipher AES-256 database encrypted with a random 256-bit passphrase wrapped in Android Keystore. Documents and extracted text sidecars are stored in private app storage with chunked AES-256-GCM (.enc). Cloud backups and device-to-device extraction are disabled.",
            "App Lock & Screen Capture Guard" to "When enabled, BiometricPrompt / Vault PIN gates app entry and background resume, and FLAG_SECURE blocks OS Recents thumbnails & screenshots unless Allow Screenshots is toggled on in Security & Privacy.",
            "Outbound Network Surface" to "No developer servers, telemetry, or ads. Network traffic only leaves the device when you invoke Market Price Sync / Identifier Lookup (public symbols only) or AI statement parsing (Gemini/Grok/OpenAI). Enable Local-Only Mode + Ollama for air-gapped operation.",
            "PII Redaction Boundaries" to "PiiRedactor masks PAN, Aadhaar, Indian phone numbers, IFSC codes, and labeled folio/account IDs via regex before AI requests, though free-form unstructured text should always be reviewed before upload or parsed via local Ollama.",
        )
        sections.forEach { (title, body) ->
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = colors.surfaceSubtle,
                border = BorderStroke(1.dp, colors.border),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.content,
                    )
                    Text(
                        text = body,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.muted,
                    )
                }
            }
        }
    }
}

@Composable
private fun VaultPinSetupDialog(
    hasExistingPin: Boolean,
    onDismiss: () -> Unit,
    onSavePin: (String) -> Unit,
    onRemovePin: () -> Unit,
) {
    val colors = LocalOpenFolioColors.current
    var pin by rememberSaveable { mutableStateOf("") }
    var confirmPin by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        shape = RoundedCornerShape(20.dp),
        title = {
            Text(
                text = if (hasExistingPin) "Update Vault Fallback PIN" else "Set Vault Fallback PIN",
                style = MaterialTheme.typography.titleLarge,
                color = colors.content,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Enter a 4–8 digit PIN stored as a salted PBKDF2-HMAC-SHA256 hash.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.muted,
                )
                OutlinedTextField(
                    value = pin,
                    onValueChange = { next ->
                        if (next.length <= 8 && next.all(Char::isDigit)) {
                            pin = next
                            error = null
                        }
                    },
                    label = { Text("New PIN (4–8 digits)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = confirmPin,
                    onValueChange = { next ->
                        if (next.length <= 8 && next.all(Char::isDigit)) {
                            confirmPin = next
                            error = null
                        }
                    },
                    label = { Text("Confirm PIN") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    isError = error != null,
                    supportingText = error?.let { msg -> { Text(msg, color = colors.lossGlyph) } },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (hasExistingPin) {
                    TextButton(onClick = onRemovePin) {
                        Text("Remove Vault PIN", color = colors.lossGlyph)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    when {
                        pin.length !in 4..8 -> error = "PIN must be 4 to 8 digits."
                        pin != confirmPin -> error = "PIN entries do not match."
                        else -> onSavePin(pin)
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.brand,
                    contentColor = colors.onAccent,
                ),
            ) {
                Text("Save PIN")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = colors.muted)
            }
        },
    )
}

@Composable
private fun WipeVaultConfirmationDialog(
    isWiping: Boolean,
    onDismiss: () -> Unit,
    onConfirmWipe: () -> Unit,
) {
    val colors = LocalOpenFolioColors.current
    var confirmationText by rememberSaveable { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        shape = RoundedCornerShape(20.dp),
        title = {
            Text(
                text = "Wipe All Local Data?",
                style = MaterialTheme.typography.titleLarge,
                color = colors.lossGlyph,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "This permanently deletes your encrypted SQLCipher database, imported statement files, extracted text, Keystore encryption keys, and settings. Export an .ofbackup archive first if you want to restore later.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.content,
                )
                OutlinedTextField(
                    value = confirmationText,
                    onValueChange = { confirmationText = it },
                    label = { Text("Type WIPE to confirm") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirmWipe,
                enabled = !isWiping && confirmationText.trim().equals("WIPE", ignoreCase = false),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.lossGlyph,
                    contentColor = colors.onAccent,
                ),
            ) {
                Text(if (isWiping) "Wiping…" else "Permanently Wipe")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isWiping) {
                Text("Cancel", color = colors.muted)
            }
        },
    )
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
