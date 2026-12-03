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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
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
import androidx.compose.material.icons.filled.SettingsBrightness
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.ViewCompact
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.openfolio.R
import com.openfolio.core.data.local.export.CsvReportType
import com.openfolio.core.data.repository.SettingsRepository
import com.openfolio.core.data.repository.ThemeMode
import com.openfolio.core.ui.components.CircleHeaderIconButton
import com.openfolio.core.ui.components.GroupedListCard
import com.openfolio.core.ui.components.OpenFolioScreenHeader
import com.openfolio.core.ui.components.SectionSurfaceCard
import com.openfolio.core.ui.components.StatusPill
import com.openfolio.core.ui.components.currencySymbolFor
import com.openfolio.core.ui.components.withTabularFigures
import com.openfolio.core.ui.theme.LocalOpenFolioColors
import com.openfolio.feature.settings.SettingsEvent
import com.openfolio.feature.settings.SettingsViewModel
import kotlinx.coroutines.launch

private const val DEVELOPER_ATTRIBUTION = "Developed by : Keshav shiyal"
private const val DEVELOPER_GITHUB_URL = "https://www.github.com/keshavshiyal"

private enum class BackupExportMode {
    SAVE_FILE,
    SHARE,
}

@OptIn(ExperimentalLayoutApi::class)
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

    var currencyExpanded by rememberSaveable { mutableStateOf(false) }
    var geminiExpanded by rememberSaveable { mutableStateOf(uiState.apiKey.isBlank()) }
    var backupExpanded by rememberSaveable { mutableStateOf(true) }
    var jsonExportExpanded by rememberSaveable { mutableStateOf(false) }
    var dossierExpanded by rememberSaveable { mutableStateOf(false) }
    var csvExpanded by rememberSaveable { mutableStateOf(false) }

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
                subtitle = "Configure preferences, AI keys & backups",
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
            // Local Vault Overview Card (Truthful local-first replacement for cloud profile)
            SectionSurfaceCard(
                cornerRadius = 20.dp,
                contentPadding = PaddingValues(18.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.brandSubtle),
                        contentAlignment = Alignment.Center,
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_openfolio_logo),
                            contentDescription = "OpenFolio",
                            modifier = Modifier.size(32.dp),
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "OpenFolio Local Vault",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = colors.content,
                        )
                        Text(
                            text = "SQLCipher AES-256 Encrypted • Offline-First",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.muted,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            StatusPill(
                                label = "v$appVersion",
                                foreground = colors.brand,
                                background = colors.brandSubtle,
                            )
                            uiState.databaseVersion?.let { version ->
                                StatusPill(
                                    label = "Schema v$version",
                                    foreground = colors.content,
                                    background = colors.surfaceSubtle,
                                )
                            }
                            uiState.totalRowCount?.let { rows ->
                                StatusPill(
                                    label = "$rows Records",
                                    foreground = colors.content,
                                    background = colors.surfaceSubtle,
                                )
                            }
                        }
                    }
                }
            }

            // Section 1: Appearance & Experience
            SettingsSectionLabel(
                icon = Icons.Filled.WbSunny,
                title = "Appearance & Display",
                subtitle = "Personalize eye comfort and portfolio presentation",
            )
            GroupedListCard {
                // Theme Mode Segmented Pill Row
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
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
                                text = "Theme",
                                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.content,
                            )
                            Text(
                                text = "Light, Dark, or follow System appearance",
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

                // Hide Monetary Values Switch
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

                // Compact List Mode Switch
                SettingsToggleRow(
                    icon = Icons.Filled.ViewCompact,
                    iconTint = colors.warningGlyph,
                    iconBg = colors.warningSubtle,
                    title = "Compact Mode",
                    subtitle = "Tighter vertical density in portfolio & activity lists",
                    checked = uiState.compactMode,
                    onCheckedChange = viewModel::onCompactModeChanged,
                )

                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = colors.divider)

                // Base Currency Expandable Row
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateContentSize(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { currencyExpanded = !currencyExpanded }
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        SettingsRowIconBadge(
                            icon = Icons.Filled.Paid,
                            tint = colors.gainGlyph,
                            background = colors.gainSubtle,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Portfolio Base Currency",
                                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.content,
                            )
                            Text(
                                text = "Used for Net Worth, allocations, and XIRR",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.muted,
                            )
                        }
                        StatusPill(
                            label = "${currencySymbolFor(uiState.baseCurrency)} ${uiState.baseCurrency}",
                            foreground = colors.brand,
                            background = colors.brandSubtle,
                        )
                        Icon(
                            imageVector = if (currencyExpanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                            contentDescription = null,
                            tint = colors.muted,
                            modifier = Modifier.size(20.dp),
                        )
                    }

                    AnimatedVisibility(visible = currencyExpanded) {
                        FlowRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            SettingsRepository.SUPPORTED_BASE_CURRENCIES.forEach { code ->
                                FilterChip(
                                    selected = uiState.baseCurrency.equals(code, ignoreCase = true),
                                    onClick = { viewModel.onBaseCurrencySelected(code) },
                                    shape = CircleShape,
                                    label = {
                                        Text(
                                            text = "${currencySymbolFor(code)} $code",
                                            style = MaterialTheme.typography.labelMedium,
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = colors.brand,
                                        selectedLabelColor = colors.onAccent,
                                        containerColor = colors.surfaceSubtle,
                                        labelColor = colors.content,
                                    ),
                                )
                            }
                        }
                    }
                }
            }

            // Section 2: AI Extraction (BYOK)
            SettingsSectionLabel(
                icon = Icons.Filled.Key,
                title = "AI Extraction (BYOK)",
                subtitle = "Local-first Gemini document parsing configuration",
            )
            GroupedListCard {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateContentSize(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { geminiExpanded = !geminiExpanded }
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        SettingsRowIconBadge(
                            icon = Icons.Filled.Key,
                            tint = colors.brand,
                            background = colors.brandSubtle,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Gemini API (BYOK)",
                                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.content,
                            )
                            Text(
                                text = uiState.modelName,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (uiState.apiKey.isNotBlank()) {
                            StatusPill(
                                label = "Configured",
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
                            imageVector = if (geminiExpanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                            contentDescription = null,
                            tint = colors.muted,
                            modifier = Modifier.size(20.dp),
                        )
                    }

                    AnimatedVisibility(visible = geminiExpanded) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            OutlinedTextField(
                                value = uiState.apiKey,
                                onValueChange = viewModel::onApiKeyChange,
                                modifier = Modifier.fillMaxWidth(),
                                label = { Text("Gemini API Key") },
                                placeholder = { Text("AIzaSy...") },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                visualTransformation = if (uiState.isKeyVisible) {
                                    VisualTransformation.None
                                } else {
                                    PasswordVisualTransformation()
                                },
                                trailingIcon = {
                                    IconButton(onClick = viewModel::toggleKeyVisibility) {
                                        Icon(
                                            imageVector = if (uiState.isKeyVisible) {
                                                Icons.Filled.VisibilityOff
                                            } else {
                                                Icons.Filled.Visibility
                                            },
                                            contentDescription = if (uiState.isKeyVisible) {
                                                "Hide API Key"
                                            } else {
                                                "Show API Key"
                                            },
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
                                value = uiState.modelName,
                                onValueChange = viewModel::onModelNameChange,
                                modifier = Modifier.fillMaxWidth(),
                                label = { Text("Gemini Model") },
                                placeholder = { Text(SettingsRepository.DEFAULT_GEMINI_MODEL_NAME) },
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
                                SettingsRepository.SUPPORTED_GEMINI_MODELS.forEach { preset ->
                                    FilterChip(
                                        selected = uiState.modelName.equals(preset, ignoreCase = true),
                                        onClick = { viewModel.onModelNameChange(preset) },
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
                                onClick = viewModel::saveApiKey,
                                enabled = !uiState.isSaving,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colors.brand,
                                    contentColor = colors.onAccent,
                                ),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                if (uiState.isSaving) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        color = colors.onAccent,
                                        strokeWidth = 2.dp,
                                    )
                                    Spacer(Modifier.width(8.dp))
                                }
                                Text(
                                    text = "Save Key",
                                    style = MaterialTheme.typography.labelLarge,
                                )
                            }

                            if (!uiState.apiKeyStorageError.isNullOrBlank()) {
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
                                        text = uiState.apiKeyStorageError.orEmpty(),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.content,
                                    )
                                    TextButton(
                                        onClick = viewModel::clearCorruptedApiKeyStorage,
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
                                text = "Your key is encrypted with Android Keystore and never leaves your device.",
                            )
                        }
                    }
                }
            }

            // Section 3: Backup, Export & Financial Reports
            SettingsSectionLabel(
                icon = Icons.Filled.Storage,
                title = "Backup, Export & Reports",
                subtitle = "Encrypted archives, JSON dumps, succession dossier & CSVs",
            )
            GroupedListCard {
                // 3a. Encrypted Full App Backup & Restore
                ExpandableSettingsBlock(
                    icon = Icons.Filled.Lock,
                    iconTint = colors.brand,
                    iconBg = colors.brandSubtle,
                    title = "Encrypted App Backup & Restore",
                    subtitle = "Password-protected .ofbackup archive with DB, Inbox files & settings",
                    expanded = backupExpanded,
                    onToggle = { backupExpanded = !backupExpanded },
                ) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Button(
                            onClick = {
                                backupCreateLauncher.launch(viewModel.getDefaultBackupFileName())
                            },
                            enabled = !uiState.isExportingBackup && !uiState.isImportingBackup,
                            modifier = Modifier
                                .weight(1f)
                                .widthIn(min = 136.dp)
                                .height(46.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.brand,
                                contentColor = colors.onAccent,
                            ),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            if (uiState.isExportingBackup) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    color = colors.onAccent,
                                    strokeWidth = 2.dp,
                                )
                                Spacer(Modifier.width(8.dp))
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.FileDownload,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                            }
                            Text("Export Backup", style = MaterialTheme.typography.labelLarge, maxLines = 1)
                        }

                        OutlinedButton(
                            onClick = { viewModel.setPendingBackupShare(true) },
                            enabled = !uiState.isExportingBackup && !uiState.isImportingBackup,
                            modifier = Modifier
                                .weight(1f)
                                .widthIn(min = 120.dp)
                                .height(46.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.brand),
                            border = BorderStroke(1.dp, colors.brand),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Share,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = colors.brand,
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Share", style = MaterialTheme.typography.labelLarge, color = colors.brand, maxLines = 1)
                        }
                    }

                    OutlinedButton(
                        onClick = { backupOpenLauncher.launch(arrayOf("*/*")) },
                        enabled = !uiState.isExportingBackup && !uiState.isImportingBackup,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.content),
                        border = BorderStroke(1.dp, colors.border),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        if (uiState.isImportingBackup) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = colors.brand,
                                strokeWidth = 2.dp,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Restoring Archive...")
                        } else {
                            Icon(
                                imageVector = Icons.Filled.FileUpload,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = colors.brand,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Import & Restore (.ofbackup)",
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.content,
                                maxLines = 1,
                            )
                        }
                    }

                    SecurityNoteBanner(
                        icon = Icons.Filled.Info,
                        text = "Encrypted with AES-256-GCM + PBKDF2. Passwords are never stored — keep yours safe.",
                    )
                }

                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = colors.divider)

                // 3b. Database Export (JSON)
                ExpandableSettingsBlock(
                    icon = Icons.Filled.Storage,
                    iconTint = colors.infoGlyph,
                    iconBg = colors.infoSubtle,
                    title = "Database Export (JSON)",
                    subtitle = "Full structured schema & data export for migrations",
                    expanded = jsonExportExpanded,
                    onToggle = { jsonExportExpanded = !jsonExportExpanded },
                ) {
                    if (uiState.databaseVersion != null || uiState.tableCount != null) {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            uiState.databaseVersion?.let { version ->
                                StatusPill("Schema v$version", colors.brand, colors.brandSubtle)
                            }
                            uiState.tableCount?.let { count ->
                                StatusPill("$count Tables", colors.content, colors.surfaceSubtle)
                            }
                            uiState.totalRowCount?.let { rows ->
                                StatusPill("$rows Records", colors.content, colors.surfaceSubtle)
                            }
                        }
                    }

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Button(
                            onClick = { exportLauncher.launch(viewModel.getDefaultExportFileName()) },
                            enabled = !uiState.isExporting,
                            modifier = Modifier
                                .weight(1f)
                                .widthIn(min = 132.dp)
                                .height(46.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.brand,
                                contentColor = colors.onAccent,
                            ),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            if (uiState.isExporting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    color = colors.onAccent,
                                    strokeWidth = 2.dp,
                                )
                                Spacer(Modifier.width(8.dp))
                            } else {
                                Icon(Icons.Filled.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                            }
                            Text("Export File", style = MaterialTheme.typography.labelLarge, maxLines = 1)
                        }

                        OutlinedButton(
                            onClick = viewModel::exportAndShareDatabase,
                            enabled = !uiState.isExporting,
                            modifier = Modifier
                                .weight(1f)
                                .widthIn(min = 120.dp)
                                .height(46.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.brand),
                            border = BorderStroke(1.dp, colors.brand),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp), tint = colors.brand)
                            Spacer(Modifier.width(6.dp))
                            Text("Share", style = MaterialTheme.typography.labelLarge, color = colors.brand, maxLines = 1)
                        }
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = colors.divider)

                // 3c. Succession & Legal Claim Dossier
                ExpandableSettingsBlock(
                    icon = Icons.Filled.Shield,
                    iconTint = colors.gainGlyph,
                    iconBg = colors.gainSubtle,
                    title = "Succession & Legal Claim Dossier",
                    subtitle = "Tamper-evident manifest with folios, Demat IDs & SHA-256 hashes",
                    expanded = dossierExpanded,
                    onToggle = { dossierExpanded = !dossierExpanded },
                ) {
                    Text(
                        text = "Generate a readable Markdown source-of-truth dossier containing Folio numbers, Demat accounts, Certificate IDs, and statement SHA-256 hashes for legal heirs and succession claims.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.muted,
                    )

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Button(
                            onClick = { dossierLauncher.launch(viewModel.getDefaultDossierFileName()) },
                            enabled = !uiState.isExportingDossier,
                            modifier = Modifier
                                .weight(1f)
                                .widthIn(min = 140.dp)
                                .height(46.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.brand,
                                contentColor = colors.onAccent,
                            ),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            if (uiState.isExportingDossier) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    color = colors.onAccent,
                                    strokeWidth = 2.dp,
                                )
                                Spacer(Modifier.width(8.dp))
                            } else {
                                Icon(Icons.Filled.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                            }
                            Text("Export Dossier", style = MaterialTheme.typography.labelLarge, maxLines = 1)
                        }

                        OutlinedButton(
                            onClick = viewModel::exportAndShareDossier,
                            enabled = !uiState.isExportingDossier,
                            modifier = Modifier
                                .weight(1f)
                                .widthIn(min = 120.dp)
                                .height(46.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.brand),
                            border = BorderStroke(1.dp, colors.brand),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp), tint = colors.brand)
                            Spacer(Modifier.width(6.dp))
                            Text("Share", style = MaterialTheme.typography.labelLarge, color = colors.brand, maxLines = 1)
                        }
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = colors.divider)

                // 3d. CSV Financial Reports
                ExpandableSettingsBlock(
                    icon = Icons.Filled.Description,
                    iconTint = colors.warningGlyph,
                    iconBg = colors.warningSubtle,
                    title = "CSV Financial Reports",
                    subtitle = "Download or share spreadsheet-ready portfolio & tax statements",
                    expanded = csvExpanded,
                    onToggle = { csvExpanded = !csvExpanded },
                ) {
                    CsvReportType.entries.forEachIndexed { index, reportType ->
                        val isBusy = uiState.activeCsvReportType == reportType
                        val anyBusy = uiState.activeCsvReportType != null
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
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
                            )
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        viewModel.setPendingCsvReportType(reportType)
                                        csvCreateLauncher.launch(viewModel.getDefaultCsvFileName(reportType))
                                    },
                                    enabled = !anyBusy,
                                    border = BorderStroke(1.dp, colors.brand),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.brand),
                                    shape = RoundedCornerShape(10.dp),
                                ) {
                                    if (isBusy) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            color = colors.brand,
                                            strokeWidth = 2.dp,
                                        )
                                        Spacer(Modifier.width(6.dp))
                                    } else {
                                        Icon(Icons.Filled.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                    }
                                    Text("Download CSV", maxLines = 1)
                                }

                                OutlinedButton(
                                    onClick = { viewModel.exportAndShareCsvReport(reportType) },
                                    enabled = !anyBusy,
                                    border = BorderStroke(1.dp, colors.border),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.content),
                                    shape = RoundedCornerShape(10.dp),
                                ) {
                                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp), tint = colors.muted)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Share", maxLines = 1)
                                }
                            }
                        }
                        if (index < CsvReportType.entries.lastIndex) {
                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = 4.dp),
                                color = colors.divider,
                            )
                        }
                    }
                }
            }

            // Section 4: About OpenFolio
            SettingsSectionLabel(
                icon = Icons.Filled.Info,
                title = "About OpenFolio",
                subtitle = "Open-source wealth ledger & developer links",
            )
            GroupedListCard {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        SettingsRowIconBadge(
                            icon = Icons.Filled.Info,
                            tint = colors.brand,
                            background = colors.brandSubtle,
                        )
                        Column {
                            Text(
                                text = "About OpenFolio",
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.content,
                            )
                            Text(
                                text = "Version $appVersion • Local-first encrypted portfolio tracker",
                                style = MaterialTheme.typography.bodySmall.withTabularFigures(),
                                color = colors.muted,
                            )
                        }
                    }

                    HorizontalDivider(color = colors.divider)

                    Text(
                        text = DEVELOPER_ATTRIBUTION,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.content,
                    )

                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                runCatching {
                                    uriHandler.openUri(DEVELOPER_GITHUB_URL)
                                }.onFailure {
                                    coroutineScope.launch {
                                        snackbarHostState.showSnackbar("Unable to open $DEVELOPER_GITHUB_URL")
                                    }
                                }
                            },
                        shape = RoundedCornerShape(12.dp),
                        color = colors.brandSubtle,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Code,
                                contentDescription = null,
                                tint = colors.brand,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = DEVELOPER_GITHUB_URL,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = FontWeight.Medium,
                                    textDecoration = TextDecoration.Underline,
                                ),
                                color = colors.brand,
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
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
private fun ExpandableSettingsBlock(
    icon: ImageVector,
    iconTint: Color,
    iconBg: Color,
    title: String,
    subtitle: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable () -> Unit,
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
                .clickable(onClick = onToggle)
                .padding(16.dp),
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
                content()
            }
        }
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
                            text = "Include Gemini API key",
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
