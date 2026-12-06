package com.openfolio.feature.screens

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Paid
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Person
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.openfolio.R
import com.openfolio.core.data.local.export.CsvReportType
import com.openfolio.core.data.remote.ai.AiProviderType
import com.openfolio.core.data.repository.SettingsRepository
import com.openfolio.core.data.repository.ThemeMode
import com.openfolio.core.domain.market.AssetIdentifierSuggestion
import com.openfolio.core.domain.market.GoldPriceBasis
import com.openfolio.core.domain.market.IdentifierLookupMode
import com.openfolio.core.ui.components.CircleHeaderIconButton
import com.openfolio.core.ui.components.GroupedListCard
import com.openfolio.core.ui.components.OpenFolioScreenHeader
import com.openfolio.core.ui.components.SectionSurfaceCard
import com.openfolio.core.ui.components.StatusPill
import com.openfolio.core.ui.components.currencySymbolFor
import com.openfolio.core.ui.components.withTabularFigures
import com.openfolio.core.ui.theme.LocalOpenFolioColors
import com.openfolio.feature.assets.toDisplayTitle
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
    IDENTIFIER_LOOKUP,
    ENCRYPTED_BACKUP,
    JSON_EXPORT,
    LEGAL_DOSSIER,
    CSV_REPORTS,
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = LocalOpenFolioColors.current
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val scrollState = rememberScrollState()

    val pendingBackupSaveUri by viewModel.pendingBackupSaveUri.collectAsStateWithLifecycle()
    val pendingBackupShare by viewModel.pendingBackupShare.collectAsStateWithLifecycle()
    val pendingRestoreUri by viewModel.pendingRestoreUri.collectAsStateWithLifecycle()
    val pendingCsvReportType by viewModel.pendingCsvReportType.collectAsStateWithLifecycle()

    var activeSheet by rememberSaveable { mutableStateOf<SettingsSheet?>(null) }
    var expandedProvider by rememberSaveable { mutableStateOf<AiProviderType?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) {
            viewModel.exportDatabaseToUri(uri)
        }
    }

    val dossierLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/markdown"),
    ) { uri ->
        if (uri != null) {
            viewModel.exportDossierToUri(uri)
        }
    }

    val backupCreateLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri ->
        if (uri != null) {
            viewModel.setPendingBackupSaveUri(uri)
        }
    }

    val backupOpenLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            viewModel.setPendingRestoreUri(uri)
        }
    }

    val csvCreateLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv"),
    ) { uri ->
        val reportType = viewModel.pendingCsvReportType.value ?: pendingCsvReportType
        viewModel.setPendingCsvReportType(null)
        if (uri != null && reportType != null) {
            viewModel.exportCsvReportToUri(reportType, uri)
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is SettingsEvent.ShowSnackbar -> {
                    snackbarHostState.showSnackbar(event.message)
                }
                is SettingsEvent.ShareExportFile -> {
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = event.mimeType
                        putExtra(Intent.EXTRA_STREAM, event.uri)
                        putExtra(Intent.EXTRA_SUBJECT, event.title)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    val chooserIntent = Intent.createChooser(shareIntent, "Share ${event.title}")
                    try {
                        context.startActivity(chooserIntent)
                    } catch (_: ActivityNotFoundException) {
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
                subtitle = "Vault security, AI providers & exports",
            ) {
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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .verticalScroll(scrollState)
                .padding(horizontal = 20.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            // Vault Header Card
            VaultOverviewCard(
                appVersion = appVersion,
                databaseVersion = uiState.databaseVersion ?: 1,
                tableCount = uiState.tableCount,
                totalRowCount = uiState.totalRowCount,
            )

            // Section 1: Appearance & Display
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

            // Section 1.5: Market Data & Live Prices
            SettingsSectionLabel(
                icon = Icons.Filled.Sync,
                title = "Live Market Valuation",
                subtitle = "Keyless quotes via Yahoo, AMFI, CoinGecko & Frankfurter",
            )
            GroupedListCard {
                SettingsToggleRow(
                    icon = Icons.Filled.Sync,
                    iconTint = colors.brand,
                    iconBg = colors.brandSubtle,
                    title = "Auto-Sync Market Prices",
                    subtitle = "Background WorkManager sync during market hours",
                    checked = uiState.autoPriceSyncEnabled,
                    onCheckedChange = viewModel::onAutoPriceSyncChanged,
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
                                    val selected = uiState.priceSyncIntervalHours == hours
                                    FilterChip(
                                        selected = selected,
                                        onClick = { viewModel.onPriceSyncIntervalSelected(hours) },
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
                            subtitle = "Skip background market fetches on metered cellular data",
                            checked = uiState.priceSyncWifiOnly,
                            onCheckedChange = viewModel::onPriceSyncWifiOnlyChanged,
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
                            val selected = uiState.goldPriceBasis == basis
                            FilterChip(
                                selected = selected,
                                onClick = { viewModel.onGoldPriceBasisSelected(basis) },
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

                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = colors.divider)

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = viewModel::syncAllMarketPricesNow,
                        enabled = !uiState.isSyncingMarketPrices,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp),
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
                            Text("Syncing Market Prices...")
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

                    SecurityNoteBanner(
                        icon = Icons.Filled.Shield,
                        text = "Privacy preserved: only public ticker symbols, ISINs, or CoinGecko IDs are queried. Holding quantities, invested amounts, and personal data never leave your device.",
                    )
                }

                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = colors.divider)

                SettingsNavigationRow(
                    icon = Icons.Filled.Search,
                    iconTint = colors.infoGlyph,
                    iconBg = colors.infoSubtle,
                    title = "Find Missing Asset Identifiers",
                    subtitle = "Auto-resolve ISIN, ticker & AMFI codes via AI or online catalogs",
                    trailingPill = if (uiState.candidateIdentifierAssetsCount > 0) {
                        "${uiState.candidateIdentifierAssetsCount} Unlinked"
                    } else {
                        "Lookup"
                    },
                    onClick = {
                        viewModel.refreshIdentifierCandidateCount()
                        activeSheet = SettingsSheet.IDENTIFIER_LOOKUP
                    },
                )
            }

            // Section 2: AI Extraction (BYOK)
            SettingsSectionLabel(
                icon = Icons.Filled.AutoAwesome,
                title = "AI Extraction (BYOK)",
                subtitle = "Select active provider and manage encrypted API keys",
            )
            GroupedListCard {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Active Extraction Provider",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.content,
                    )
                    AiProviderSelector(
                        selectedProvider = uiState.aiProvider,
                        onSelectProvider = { provider ->
                            viewModel.onAiProviderSelected(provider)
                            expandedProvider = provider
                        },
                    )
                }

                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = colors.divider)

                ByokProviderConfigSection(
                    providerLabel = "Gemini API (BYOK)",
                    modelSubtitle = uiState.modelName,
                    isActive = uiState.aiProvider == AiProviderType.GEMINI,
                    isConfigured = uiState.apiKey.isNotBlank(),
                    expanded = expandedProvider == AiProviderType.GEMINI ||
                        (expandedProvider == null && uiState.aiProvider == AiProviderType.GEMINI && uiState.apiKey.isBlank()),
                    onToggleExpand = {
                        expandedProvider = if (expandedProvider == AiProviderType.GEMINI) null else AiProviderType.GEMINI
                    },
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
                    onSave = viewModel::saveApiKey,
                    storageError = uiState.apiKeyStorageError,
                    onResetStorage = viewModel::clearCorruptedApiKeyStorage,
                )

                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = colors.divider)

                ByokProviderConfigSection(
                    providerLabel = "Grok API (BYOK)",
                    modelSubtitle = uiState.grokModelName,
                    isActive = uiState.aiProvider == AiProviderType.GROK,
                    isConfigured = uiState.grokApiKey.isNotBlank(),
                    expanded = expandedProvider == AiProviderType.GROK ||
                        (expandedProvider == null && uiState.aiProvider == AiProviderType.GROK && uiState.grokApiKey.isBlank()),
                    onToggleExpand = {
                        expandedProvider = if (expandedProvider == AiProviderType.GROK) null else AiProviderType.GROK
                    },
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
                    onSave = viewModel::saveGrokApiKey,
                    storageError = uiState.grokApiKeyStorageError,
                    onResetStorage = viewModel::clearCorruptedGrokApiKeyStorage,
                )

                Box(modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp, top = 4.dp)) {
                    SecurityNoteBanner(
                        icon = Icons.Filled.Lock,
                        text = "Keys are encrypted in Android Keystore and sent directly to your selected provider only when parsing documents.",
                    )
                }
            }

            // Section 3: Data, Backups & Reports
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
                    iconTint = colors.warningGlyph,
                    iconBg = colors.warningSubtle,
                    title = "CSV Financial Reports",
                    subtitle = "Holdings, transactions, realized gains & tax sheets",
                    trailingPill = "${CsvReportType.entries.size} Reports",
                    onClick = { activeSheet = SettingsSheet.CSV_REPORTS },
                )
            }

            // Section 4: Security & About
            SettingsSectionLabel(
                icon = Icons.Filled.Info,
                title = "Security & About",
                subtitle = "Local-first architecture & project attribution",
            )
            GroupedListCard {
                SettingsKeyValueRow(
                    icon = Icons.Filled.VerifiedUser,
                    iconTint = colors.brand,
                    iconBg = colors.brandSubtle,
                    title = "Vault Encryption",
                    value = "SQLCipher AES-256",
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
                        .padding(horizontal = 16.dp, vertical = 14.dp),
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

            Spacer(modifier = Modifier.height(28.dp))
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
                    SettingsSheet.IDENTIFIER_LOOKUP -> {
                        IdentifierLookupSheetContent(
                            uiState = uiState,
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
                                backupCreateLauncher.launch(viewModel.getDefaultBackupFileName())
                            },
                            onShare = {
                                activeSheet = null
                                viewModel.setPendingBackupShare(true)
                            },
                            onRestore = {
                                activeSheet = null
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
                                dossierLauncher.launch(viewModel.getDefaultDossierFileName())
                            },
                            onShare = {
                                activeSheet = null
                                viewModel.exportAndShareDossier()
                            },
                        )
                    }
                    SettingsSheet.CSV_REPORTS -> {
                        CsvReportsSheetContent(
                            activeReportType = uiState.activeCsvReportType,
                            onDownload = { reportType ->
                                activeSheet = null
                                viewModel.setPendingCsvReportType(reportType)
                                csvCreateLauncher.launch(viewModel.getDefaultCsvFileName(reportType))
                            },
                            onShare = { reportType ->
                                activeSheet = null
                                viewModel.exportAndShareCsvReport(reportType)
                            },
                        )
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
}

@Composable
private fun VaultOverviewCard(
    appVersion: String,
    databaseVersion: Int,
    tableCount: Int?,
    totalRowCount: Long?,
) {
    val colors = LocalOpenFolioColors.current

    SectionSurfaceCard(
        cornerRadius = 20.dp,
        contentPadding = PaddingValues(18.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(50.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.brandSubtle),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_openfolio_logo),
                        contentDescription = "OpenFolio",
                        modifier = Modifier.size(30.dp),
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = "OpenFolio Local Vault",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = colors.content,
                    )
                    Text(
                        text = "Offline-first encrypted ledger",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.muted,
                    )
                }
                StatusPill(
                    label = "AES-256",
                    foreground = colors.gainGlyph,
                    background = colors.gainSubtle,
                    leadingIcon = Icons.Filled.Shield,
                )
            }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = colors.surfaceSubtle,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 10.dp, horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    VaultMetricCell(
                        label = "App",
                        value = "v$appVersion",
                        modifier = Modifier.weight(1f),
                    )
                    Box(modifier = Modifier.width(1.dp).height(26.dp).background(colors.divider))
                    VaultMetricCell(
                        label = "Database",
                        value = "v$databaseVersion",
                        modifier = Modifier.weight(1f),
                    )
                    Box(modifier = Modifier.width(1.dp).height(26.dp).background(colors.divider))
                    VaultMetricCell(
                        label = tableCount?.let { "$it Tables" } ?: "Records",
                        value = totalRowCount?.toString() ?: "—",
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun VaultMetricCell(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    val colors = LocalOpenFolioColors.current
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = colors.muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge.withTabularFigures(),
            color = colors.content,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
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

@Composable
private fun AiProviderSelector(
    selectedProvider: AiProviderType,
    onSelectProvider: (AiProviderType) -> Unit,
) {
    val colors = LocalOpenFolioColors.current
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
            AiProviderType.entries.forEach { provider ->
                val selected = selectedProvider == provider
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .clip(CircleShape)
                        .clickable { onSelectProvider(provider) },
                    shape = CircleShape,
                    color = if (selected) colors.brand else Color.Transparent,
                ) {
                    Row(
                        modifier = Modifier.padding(vertical = 9.dp, horizontal = 8.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = provider.displayName,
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ByokProviderConfigSection(
    providerLabel: String,
    modelSubtitle: String,
    isActive: Boolean,
    isConfigured: Boolean,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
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
) {
    val colors = LocalOpenFolioColors.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggleExpand)
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SettingsRowIconBadge(
                icon = Icons.Filled.Key,
                tint = if (isActive) colors.brand else colors.muted,
                background = if (isActive) colors.brandSubtle else colors.surfaceSubtle,
            )
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = providerLabel,
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.content,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (isActive) {
                        StatusPill(
                            label = "Active",
                            foreground = colors.brand,
                            background = colors.brandSubtle,
                        )
                    }
                }
                Text(
                    text = modelSubtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (isConfigured) {
                StatusPill(
                    label = "Set",
                    foreground = colors.gainGlyph,
                    background = colors.gainSubtle,
                    leadingIcon = Icons.Filled.CheckCircle,
                )
            } else {
                StatusPill(
                    label = "Not Set",
                    foreground = colors.muted,
                    background = colors.surfaceSubtle,
                )
            }
            Icon(
                imageVector = if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                contentDescription = null,
                tint = colors.muted,
                modifier = Modifier.size(20.dp),
            )
        }

        AnimatedVisibility(visible = expanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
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
                        .height(46.dp),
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
            }
        }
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
    onClick: () -> Unit,
) {
    val colors = LocalOpenFolioColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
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
                foreground = colors.content,
                background = colors.surfaceSubtle,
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
            .padding(horizontal = 16.dp, vertical = 14.dp),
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
                .height(48.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = colors.brand,
                contentColor = colors.onAccent,
            ),
            shape = RoundedCornerShape(12.dp),
        ) {
            Icon(Icons.Filled.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Export Backup", maxLines = 1)
        }
        OutlinedButton(
            onClick = onShare,
            enabled = !isExporting && !isImporting,
            modifier = Modifier
                .weight(1f)
                .widthIn(min = 120.dp)
                .height(48.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.brand),
            border = BorderStroke(1.dp, colors.brand),
            shape = RoundedCornerShape(12.dp),
        ) {
            Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Share", maxLines = 1)
        }
    }
    OutlinedButton(
        onClick = onRestore,
        enabled = !isExporting && !isImporting,
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.content),
        border = BorderStroke(1.dp, colors.border),
        shape = RoundedCornerShape(12.dp),
    ) {
        Icon(Icons.Filled.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp), tint = colors.brand)
        Spacer(Modifier.width(8.dp))
        Text("Import & Restore (.ofbackup)", maxLines = 1)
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
                .height(48.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = colors.brand,
                contentColor = colors.onAccent,
            ),
            shape = RoundedCornerShape(12.dp),
        ) {
            Icon(Icons.Filled.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Export File", maxLines = 1)
        }
        OutlinedButton(
            onClick = onShare,
            enabled = !isExporting,
            modifier = Modifier
                .weight(1f)
                .widthIn(min = 120.dp)
                .height(48.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.brand),
            border = BorderStroke(1.dp, colors.brand),
            shape = RoundedCornerShape(12.dp),
        ) {
            Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Share", maxLines = 1)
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
                .height(48.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = colors.brand,
                contentColor = colors.onAccent,
            ),
            shape = RoundedCornerShape(12.dp),
        ) {
            Icon(Icons.Filled.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Export Dossier", maxLines = 1)
        }
        OutlinedButton(
            onClick = onShare,
            enabled = !isExporting,
            modifier = Modifier
                .weight(1f)
                .widthIn(min = 120.dp)
                .height(48.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.brand),
            border = BorderStroke(1.dp, colors.brand),
            shape = RoundedCornerShape(12.dp),
        ) {
            Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Share", maxLines = 1)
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
) {
    val colors = LocalOpenFolioColors.current

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 14.dp),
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
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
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
    onResolveWithAi: () -> Unit,
    onResolveOnline: () -> Unit,
    onToggleSelection: (String) -> Unit,
    onApplySelected: () -> Unit,
) {
    val colors = LocalOpenFolioColors.current
    val hasActiveAiKey = when (uiState.aiProvider) {
        AiProviderType.GEMINI -> uiState.apiKey.isNotBlank()
        AiProviderType.GROK -> uiState.grokApiKey.isNotBlank()
    }
    val busy = uiState.isResolvingIdentifiers || uiState.isApplyingIdentifiers

    Text(
        text = "Find Asset Identifiers",
        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
        color = colors.content,
    )
    Text(
        text = "Discover missing ISINs, exchange tickers, Yahoo symbols, AMFI codes, and CoinGecko IDs for your unlinked holdings.",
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

    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Button(
            onClick = onResolveWithAi,
            enabled = !busy && hasActiveAiKey,
            modifier = Modifier
                .weight(1f)
                .widthIn(min = 148.dp)
                .height(48.dp),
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
                Text("Searching AI…", maxLines = 1)
            } else {
                Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Lookup with AI", maxLines = 1)
            }
        }
        OutlinedButton(
            onClick = onResolveOnline,
            enabled = !busy,
            modifier = Modifier
                .weight(1f)
                .widthIn(min = 148.dp)
                .height(48.dp),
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
                Text("Searching…", maxLines = 1)
            } else {
                Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Online Catalogs", maxLines = 1)
            }
        }
    }

    if (!hasActiveAiKey) {
        Text(
            text = "Configure your ${uiState.aiProvider.displayName} API key in AI Extraction below to use AI Lookup, or use Online Catalogs for free.",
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
                .heightIn(max = 280.dp),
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
                .height(48.dp),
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

    SecurityNoteBanner(
        icon = Icons.Filled.Lock,
        text = "Only public asset names, asset classes, and currencies are queried—quantities, values, and account details stay on your device.",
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
