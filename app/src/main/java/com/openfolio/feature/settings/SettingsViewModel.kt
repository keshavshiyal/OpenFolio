package com.openfolio.feature.settings

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.content.FileProvider
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.openfolio.core.data.local.AssetIdentifiers
import com.openfolio.core.data.local.AssetIdentifiersCodec
import com.openfolio.core.data.local.VaultWipeManager
import com.openfolio.core.data.local.entity.AssetClass
import com.openfolio.core.data.local.export.AppBackupManager
import com.openfolio.core.data.local.export.BackupDecryptionException
import com.openfolio.core.data.local.export.CsvReportExporter
import com.openfolio.core.data.local.export.CsvReportType
import com.openfolio.core.data.local.export.DatabaseExporter
import com.openfolio.core.data.local.export.InvalidBackupFormatException
import com.openfolio.core.data.local.export.LegalDossierGenerator
import com.openfolio.core.data.local.export.PdfReportExporter
import com.openfolio.core.data.local.export.PdfReportType
import com.openfolio.core.data.remote.ai.AiProviderType
import com.openfolio.core.data.remote.ai.OllamaAiProvider
import com.openfolio.core.data.remote.ai.OpenAiCompatibleAiProvider
import com.openfolio.core.data.remote.market.AmfiSchemeQuote
import com.openfolio.core.data.repository.SettingsRepository
import com.openfolio.core.data.repository.ThemeMode
import com.openfolio.core.domain.market.AssetIdentifierSuggestion
import com.openfolio.core.domain.market.GoldPriceBasis
import com.openfolio.core.domain.market.IdentifierLookupMode
import com.openfolio.core.domain.market.MarketPriceSyncUseCase
import com.openfolio.core.domain.market.ResolveAssetIdentifiersUseCase
import com.openfolio.core.worker.MarketPriceSyncScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import javax.inject.Inject

data class IdentifierCandidateAsset(
    val assetId: String,
    val displayName: String,
    val assetClass: AssetClass,
    val currency: String,
    val identifiers: AssetIdentifiers,
    val hasMarketPrice: Boolean,
)

data class SettingsUiState(
    val aiProvider: AiProviderType = AiProviderType.GEMINI,
    val apiKey: String = "",
    val modelName: String = SettingsRepository.DEFAULT_GEMINI_MODEL_NAME,
    val grokApiKey: String = "",
    val grokModelName: String = SettingsRepository.DEFAULT_GROK_MODEL_NAME,
    val openAiBaseUrl: String = OpenAiCompatibleAiProvider.DEFAULT_BASE_URL,
    val openAiApiKey: String = "",
    val openAiModelName: String = OpenAiCompatibleAiProvider.DEFAULT_MODEL_NAME,
    val ollamaBaseUrl: String = OllamaAiProvider.DEFAULT_BASE_URL,
    val ollamaApiKey: String = "",
    val ollamaModelName: String = OllamaAiProvider.DEFAULT_MODEL_NAME,
    val localOnlyMode: Boolean = false,
    val appLockEnabled: Boolean = false,
    val allowScreenshots: Boolean = false,
    val hasVaultPin: Boolean = false,
    val baseCurrency: String = SettingsRepository.DEFAULT_BASE_CURRENCY,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val showValues: Boolean = true,
    val compactMode: Boolean = false,
    val isKeyVisible: Boolean = false,
    val isGrokKeyVisible: Boolean = false,
    val isOpenAiKeyVisible: Boolean = false,
    val isOllamaKeyVisible: Boolean = false,
    val isSaving: Boolean = false,
    val isSavingGrok: Boolean = false,
    val isSavingOpenAi: Boolean = false,
    val isSavingOllama: Boolean = false,
    val isWipingVault: Boolean = false,
    val isExporting: Boolean = false,
    val isExportingDossier: Boolean = false,
    val isExportingBackup: Boolean = false,
    val isImportingBackup: Boolean = false,
    val activeCsvReportType: CsvReportType? = null,
    val activePdfReportType: PdfReportType? = null,
    val databaseVersion: Int? = null,
    val tableCount: Int? = null,
    val totalRowCount: Long? = null,
    val lastExportedFileName: String? = null,
    val apiKeyStorageError: String? = null,
    val grokApiKeyStorageError: String? = null,
    val openAiApiKeyStorageError: String? = null,
    val ollamaApiKeyStorageError: String? = null,
    val autoPriceSyncEnabled: Boolean = true,
    val priceSyncIntervalHours: Int = SettingsRepository.DEFAULT_PRICE_SYNC_INTERVAL_HOURS,
    val priceSyncWifiOnly: Boolean = false,
    val goldPriceBasis: GoldPriceBasis = GoldPriceBasis.INTERNATIONAL_SPOT,
    val lastMarketSyncAtMillis: Long? = null,
    val lastMarketSyncSummary: String? = null,
    val isSyncingMarketPrices: Boolean = false,
    val candidateIdentifierAssetsCount: Int = 0,
    val candidateIdentifierAssets: List<IdentifierCandidateAsset> = emptyList(),
    val selectedCandidateAssetIds: Set<String> = emptySet(),
    val unresolvedCandidateAssetIds: Set<String> = emptySet(),
    val amfiSearchResults: List<AmfiSchemeQuote> = emptyList(),
    val isSavingManualIdentifier: Boolean = false,
    val isResolvingIdentifiers: Boolean = false,
    val isApplyingIdentifiers: Boolean = false,
    val activeLookupMode: IdentifierLookupMode? = null,
    val identifierSuggestions: List<AssetIdentifierSuggestion> = emptyList(),
    val selectedSuggestionAssetIds: Set<String> = emptySet(),
    val identifierResolutionMessage: String? = null,
    val identifierResolutionError: String? = null,
)

sealed interface SettingsEvent {
    data class ShowSnackbar(val message: String) : SettingsEvent
    data object VaultWipedRestart : SettingsEvent
    data class ShareExportFile(
        val uri: Uri,
        val title: String,
        val mimeType: String = "application/json",
    ) : SettingsEvent
}

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val databaseExporter: DatabaseExporter,
    @ApplicationContext private val context: Context,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val legalDossierGenerator: LegalDossierGenerator? = null,
    private val appBackupManager: AppBackupManager? = null,
    private val csvReportExporter: CsvReportExporter? = null,
    private val savedStateHandle: SavedStateHandle = SavedStateHandle(),
    private val marketPriceSyncUseCase: MarketPriceSyncUseCase? = null,
    private val marketPriceSyncScheduler: MarketPriceSyncScheduler? = null,
    private val resolveAssetIdentifiersUseCase: ResolveAssetIdentifiersUseCase? = null,
    private val vaultWipeManager: VaultWipeManager? = null,
    private val pdfReportExporter: PdfReportExporter? = null,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<SettingsEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<SettingsEvent> = _events.asSharedFlow()

    private val _pendingBackupSaveUri = MutableStateFlow(
        savedStateHandle.get<String?>(KEY_PENDING_BACKUP_SAVE_URI)?.let {
            runCatching { Uri.parse(it) }.getOrNull()
        },
    )
    val pendingBackupSaveUri: StateFlow<Uri?> = _pendingBackupSaveUri.asStateFlow()

    val pendingBackupShare: StateFlow<Boolean> = savedStateHandle.getStateFlow(
        KEY_PENDING_BACKUP_SHARE,
        false,
    )

    private val _pendingRestoreUri = MutableStateFlow(
        savedStateHandle.get<String?>(KEY_PENDING_RESTORE_URI)?.let {
            runCatching { Uri.parse(it) }.getOrNull()
        },
    )
    val pendingRestoreUri: StateFlow<Uri?> = _pendingRestoreUri.asStateFlow()

    private val _pendingCsvReportType = MutableStateFlow(
        savedStateHandle.get<String?>(KEY_PENDING_CSV_REPORT_TYPE)?.let {
            runCatching { CsvReportType.valueOf(it) }.getOrNull()
        },
    )
    val pendingCsvReportType: StateFlow<CsvReportType?> = _pendingCsvReportType.asStateFlow()

    private val _pendingPdfReportType = MutableStateFlow(
        savedStateHandle.get<String?>(KEY_PENDING_PDF_REPORT_TYPE)?.let {
            runCatching { PdfReportType.valueOf(it) }.getOrNull()
        },
    )
    val pendingPdfReportType: StateFlow<PdfReportType?> = _pendingPdfReportType.asStateFlow()

    init {
        viewModelScope.launch {
            val providerFlow: StateFlow<AiProviderType>? = settingsRepository.aiProviderFlow
            providerFlow?.collect { provider ->
                _uiState.update { it.copy(aiProvider = provider) }
            }
        }
        viewModelScope.launch {
            settingsRepository.geminiApiKeyFlow.collect { key ->
                _uiState.update { it.copy(apiKey = key) }
            }
        }
        viewModelScope.launch {
            val modelFlow: StateFlow<String>? = settingsRepository.geminiModelNameFlow
            modelFlow?.collect { model ->
                _uiState.update { it.copy(modelName = model) }
            }
        }
        viewModelScope.launch {
            val errorFlow: StateFlow<String?>? = settingsRepository.apiKeyStorageError
            errorFlow?.collect { error ->
                _uiState.update { it.copy(apiKeyStorageError = error) }
            }
        }
        viewModelScope.launch {
            val grokKeyFlow: StateFlow<String>? = settingsRepository.grokApiKeyFlow
            grokKeyFlow?.collect { key ->
                _uiState.update { it.copy(grokApiKey = key) }
            }
        }
        viewModelScope.launch {
            val grokModelFlow: StateFlow<String>? = settingsRepository.grokModelNameFlow
            grokModelFlow?.collect { model ->
                _uiState.update { it.copy(grokModelName = model) }
            }
        }
        viewModelScope.launch {
            val grokErrorFlow: StateFlow<String?>? = settingsRepository.grokApiKeyStorageError
            grokErrorFlow?.collect { error ->
                _uiState.update { it.copy(grokApiKeyStorageError = error) }
            }
        }
        viewModelScope.launch {
            val f: StateFlow<String>? = settingsRepository.openAiBaseUrlFlow
            f?.collect { v -> _uiState.update { it.copy(openAiBaseUrl = v) } }
        }
        viewModelScope.launch {
            val f: StateFlow<String>? = settingsRepository.openAiApiKeyFlow
            f?.collect { v -> _uiState.update { it.copy(openAiApiKey = v) } }
        }
        viewModelScope.launch {
            val f: StateFlow<String>? = settingsRepository.openAiModelNameFlow
            f?.collect { v -> _uiState.update { it.copy(openAiModelName = v) } }
        }
        viewModelScope.launch {
            val f: StateFlow<String?>? = settingsRepository.openAiApiKeyStorageError
            f?.collect { v -> _uiState.update { it.copy(openAiApiKeyStorageError = v) } }
        }
        viewModelScope.launch {
            val f: StateFlow<String>? = settingsRepository.ollamaBaseUrlFlow
            f?.collect { v -> _uiState.update { it.copy(ollamaBaseUrl = v) } }
        }
        viewModelScope.launch {
            val f: StateFlow<String>? = settingsRepository.ollamaApiKeyFlow
            f?.collect { v -> _uiState.update { it.copy(ollamaApiKey = v) } }
        }
        viewModelScope.launch {
            val f: StateFlow<String>? = settingsRepository.ollamaModelNameFlow
            f?.collect { v -> _uiState.update { it.copy(ollamaModelName = v) } }
        }
        viewModelScope.launch {
            val f: StateFlow<String?>? = settingsRepository.ollamaApiKeyStorageError
            f?.collect { v -> _uiState.update { it.copy(ollamaApiKeyStorageError = v) } }
        }
        viewModelScope.launch {
            val f: StateFlow<Boolean>? = settingsRepository.localOnlyModeFlow
            f?.collect { v -> _uiState.update { it.copy(localOnlyMode = v) } }
        }
        viewModelScope.launch {
            val f: StateFlow<Boolean>? = settingsRepository.appLockEnabledFlow
            f?.collect { v -> _uiState.update { it.copy(appLockEnabled = v) } }
        }
        viewModelScope.launch {
            val f: StateFlow<Boolean>? = settingsRepository.allowScreenshotsFlow
            f?.collect { v -> _uiState.update { it.copy(allowScreenshots = v) } }
        }
        viewModelScope.launch {
            val f: StateFlow<Boolean>? = settingsRepository.hasVaultPinFlow
            f?.collect { v -> _uiState.update { it.copy(hasVaultPin = v) } }
        }
        viewModelScope.launch {
            val currencyFlow: StateFlow<String>? = settingsRepository.baseCurrencyFlow
            currencyFlow?.collect { currency ->
                _uiState.update { it.copy(baseCurrency = currency) }
            }
        }
        viewModelScope.launch {
            val themeFlow: StateFlow<ThemeMode>? = settingsRepository.themeModeFlow
            themeFlow?.collect { mode ->
                _uiState.update { it.copy(themeMode = mode) }
            }
        }
        viewModelScope.launch {
            val showValuesFlow: StateFlow<Boolean>? = settingsRepository.showValuesFlow
            showValuesFlow?.collect { show ->
                _uiState.update { it.copy(showValues = show) }
            }
        }
        viewModelScope.launch {
            val compactFlow: StateFlow<Boolean>? = settingsRepository.compactModeFlow
            compactFlow?.collect { compact ->
                _uiState.update { it.copy(compactMode = compact) }
            }
        }
        viewModelScope.launch {
            val autoSyncFlow: StateFlow<Boolean>? = settingsRepository.autoPriceSyncEnabledFlow
            autoSyncFlow?.collect { enabled ->
                _uiState.update { it.copy(autoPriceSyncEnabled = enabled) }
            }
        }
        viewModelScope.launch {
            val intervalFlow: StateFlow<Int>? = settingsRepository.priceSyncIntervalHoursFlow
            intervalFlow?.collect { hours ->
                _uiState.update { it.copy(priceSyncIntervalHours = hours) }
            }
        }
        viewModelScope.launch {
            val wifiFlow: StateFlow<Boolean>? = settingsRepository.priceSyncWifiOnlyFlow
            wifiFlow?.collect { wifiOnly ->
                _uiState.update { it.copy(priceSyncWifiOnly = wifiOnly) }
            }
        }
        viewModelScope.launch {
            val goldBasisFlow: StateFlow<GoldPriceBasis>? = settingsRepository.goldPriceBasisFlow
            goldBasisFlow?.collect { basis ->
                _uiState.update { it.copy(goldPriceBasis = basis) }
            }
        }
        viewModelScope.launch {
            val lastSyncAtFlow: StateFlow<Long?>? = settingsRepository.lastMarketSyncAtMillisFlow
            lastSyncAtFlow?.collect { ts ->
                _uiState.update { it.copy(lastMarketSyncAtMillis = ts) }
            }
        }
        viewModelScope.launch {
            val lastSummaryFlow: StateFlow<String?>? = settingsRepository.lastMarketSyncSummaryFlow
            lastSummaryFlow?.collect { msg ->
                _uiState.update { it.copy(lastMarketSyncSummary = msg) }
            }
        }
        viewModelScope.launch {
            marketPriceSyncUseCase?.syncState?.collect { syncState ->
                _uiState.update { it.copy(isSyncingMarketPrices = syncState.isSyncing) }
            }
        }
        loadDatabaseSummary()
        refreshIdentifierCandidateCount()
    }

    private inline fun tryStartStateTransition(
        isBusy: (SettingsUiState) -> Boolean,
        markBusy: (SettingsUiState) -> SettingsUiState,
    ): Boolean {
        while (true) {
            val current = _uiState.value
            if (isBusy(current)) return false
            if (_uiState.compareAndSet(current, markBusy(current))) return true
        }
    }

    fun setPendingBackupSaveUri(uri: Uri?) {
        _pendingBackupSaveUri.value = uri
        savedStateHandle[KEY_PENDING_BACKUP_SAVE_URI] = uri?.toString()
    }

    fun setPendingBackupShare(share: Boolean) {
        savedStateHandle[KEY_PENDING_BACKUP_SHARE] = share
    }

    fun setPendingRestoreUri(uri: Uri?) {
        _pendingRestoreUri.value = uri
        savedStateHandle[KEY_PENDING_RESTORE_URI] = uri?.toString()
    }

    fun setPendingCsvReportType(reportType: CsvReportType?) {
        _pendingCsvReportType.value = reportType
        savedStateHandle[KEY_PENDING_CSV_REPORT_TYPE] = reportType?.name
    }

    fun setPendingPdfReportType(reportType: PdfReportType?) {
        _pendingPdfReportType.value = reportType
        savedStateHandle[KEY_PENDING_PDF_REPORT_TYPE] = reportType?.name
    }

    fun cancelPendingBackupSave() {
        val uriString = savedStateHandle.get<String?>(KEY_PENDING_BACKUP_SAVE_URI)
        _pendingBackupSaveUri.value = null
        savedStateHandle[KEY_PENDING_BACKUP_SAVE_URI] = null
        if (!uriString.isNullOrBlank()) {
            viewModelScope.launch(ioDispatcher) {
                withContext(NonCancellable) {
                    runCatching {
                        DocumentsContract.deleteDocument(context.contentResolver, Uri.parse(uriString))
                    }
                }
            }
        }
    }

    fun loadDatabaseSummary() {
        viewModelScope.launch(ioDispatcher) {
            try {
                val metadata = databaseExporter.getExportMetadata()
                _uiState.update {
                    it.copy(
                        databaseVersion = metadata.databaseVersion,
                        tableCount = metadata.tableCount,
                        totalRowCount = metadata.totalRowCount,
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                // Ignore metadata preview failures silently
            }
        }
    }

    fun onAiProviderSelected(provider: AiProviderType) {
        viewModelScope.launch {
            settingsRepository.setAiProviderType(provider)
            _uiState.update { it.copy(aiProvider = provider) }
            _events.emit(SettingsEvent.ShowSnackbar("Active AI provider set to ${provider.displayName}."))
        }
    }

    fun onApiKeyChange(newKey: String) {
        _uiState.update { it.copy(apiKey = newKey) }
    }

    fun onModelNameChange(newModelName: String) {
        _uiState.update { it.copy(modelName = newModelName) }
    }

    fun onGrokApiKeyChange(newKey: String) {
        _uiState.update { it.copy(grokApiKey = newKey) }
    }

    fun onGrokModelNameChange(newModelName: String) {
        _uiState.update { it.copy(grokModelName = newModelName) }
    }

    fun toggleGrokKeyVisibility() {
        _uiState.update { it.copy(isGrokKeyVisible = !it.isGrokKeyVisible) }
    }

    fun saveGrokApiKey() {
        val snapshot = _uiState.value
        if (!tryStartStateTransition({ it.isSavingGrok }, { it.copy(isSavingGrok = true) })) return
        viewModelScope.launch {
            try {
                settingsRepository.setGrokApiKey(snapshot.grokApiKey)
                val resolvedModel = snapshot.grokModelName.trim()
                    .ifBlank { SettingsRepository.DEFAULT_GROK_MODEL_NAME }
                settingsRepository.setGrokModelName(resolvedModel)
                _events.emit(SettingsEvent.ShowSnackbar("Grok API key saved securely."))
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _events.emit(SettingsEvent.ShowSnackbar(t.message ?: "Failed to save Grok key."))
            } finally {
                _uiState.update { it.copy(isSavingGrok = false) }
            }
        }
    }

    fun clearCorruptedGrokApiKeyStorage() {
        viewModelScope.launch {
            settingsRepository.clearCorruptedGrokApiKey()
            _uiState.update { it.copy(grokApiKey = "", grokApiKeyStorageError = null) }
            _events.emit(SettingsEvent.ShowSnackbar("Grok secure key storage reset. Please re-enter your API key."))
        }
    }

    fun onOpenAiBaseUrlChange(newUrl: String) {
        _uiState.update { it.copy(openAiBaseUrl = newUrl) }
    }

    fun onOpenAiApiKeyChange(newKey: String) {
        _uiState.update { it.copy(openAiApiKey = newKey) }
    }

    fun onOpenAiModelNameChange(newModelName: String) {
        _uiState.update { it.copy(openAiModelName = newModelName) }
    }

    fun toggleOpenAiKeyVisibility() {
        _uiState.update { it.copy(isOpenAiKeyVisible = !it.isOpenAiKeyVisible) }
    }

    fun saveOpenAiSettings() {
        val snapshot = _uiState.value
        if (!tryStartStateTransition({ it.isSavingOpenAi }, { it.copy(isSavingOpenAi = true) })) return
        viewModelScope.launch {
            try {
                settingsRepository.setOpenAiBaseUrl(snapshot.openAiBaseUrl)
                settingsRepository.setOpenAiApiKey(snapshot.openAiApiKey)
                val resolvedModel = snapshot.openAiModelName.trim()
                    .ifBlank { OpenAiCompatibleAiProvider.DEFAULT_MODEL_NAME }
                settingsRepository.setOpenAiModelName(resolvedModel)
                _events.emit(SettingsEvent.ShowSnackbar("OpenAI-compatible endpoint settings saved."))
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _events.emit(SettingsEvent.ShowSnackbar(t.message ?: "Failed to save OpenAI-compatible settings."))
            } finally {
                _uiState.update { it.copy(isSavingOpenAi = false) }
            }
        }
    }

    fun clearCorruptedOpenAiKeyStorage() {
        viewModelScope.launch {
            settingsRepository.clearCorruptedOpenAiApiKey()
            _uiState.update { it.copy(openAiApiKey = "", openAiApiKeyStorageError = null) }
            _events.emit(SettingsEvent.ShowSnackbar("OpenAI key storage reset."))
        }
    }

    fun onOllamaBaseUrlChange(newUrl: String) {
        _uiState.update { it.copy(ollamaBaseUrl = newUrl) }
    }

    fun onOllamaApiKeyChange(newKey: String) {
        _uiState.update { it.copy(ollamaApiKey = newKey) }
    }

    fun onOllamaModelNameChange(newModelName: String) {
        _uiState.update { it.copy(ollamaModelName = newModelName) }
    }

    fun toggleOllamaKeyVisibility() {
        _uiState.update { it.copy(isOllamaKeyVisible = !it.isOllamaKeyVisible) }
    }

    fun saveOllamaSettings() {
        val snapshot = _uiState.value
        if (!tryStartStateTransition({ it.isSavingOllama }, { it.copy(isSavingOllama = true) })) return
        viewModelScope.launch {
            try {
                settingsRepository.setOllamaBaseUrl(snapshot.ollamaBaseUrl)
                settingsRepository.setOllamaApiKey(snapshot.ollamaApiKey)
                val resolvedModel = snapshot.ollamaModelName.trim()
                    .ifBlank { OllamaAiProvider.DEFAULT_MODEL_NAME }
                settingsRepository.setOllamaModelName(resolvedModel)
                _events.emit(SettingsEvent.ShowSnackbar("Ollama settings saved."))
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _events.emit(SettingsEvent.ShowSnackbar(t.message ?: "Failed to save Ollama settings."))
            } finally {
                _uiState.update { it.copy(isSavingOllama = false) }
            }
        }
    }

    fun clearCorruptedOllamaKeyStorage() {
        viewModelScope.launch {
            settingsRepository.clearCorruptedOllamaApiKey()
            _uiState.update { it.copy(ollamaApiKey = "", ollamaApiKeyStorageError = null) }
            _events.emit(SettingsEvent.ShowSnackbar("Ollama key storage reset."))
        }
    }

    fun onLocalOnlyModeChanged(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setLocalOnlyMode(enabled)
            _uiState.update { it.copy(localOnlyMode = enabled) }
            val msg = if (enabled) {
                "Local-Only Mode enabled: external cloud AI & market sync disabled."
            } else {
                "Local-Only Mode disabled."
            }
            _events.emit(SettingsEvent.ShowSnackbar(msg))
        }
    }

    fun onAppLockEnabledChanged(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setAppLockEnabled(enabled)
            _uiState.update { it.copy(appLockEnabled = enabled) }
            val msg = if (enabled) {
                "App Lock enabled."
            } else {
                "App Lock disabled."
            }
            _events.emit(SettingsEvent.ShowSnackbar(msg))
        }
    }

    fun onAllowScreenshotsChanged(allow: Boolean) {
        viewModelScope.launch {
            settingsRepository.setAllowScreenshots(allow)
            _uiState.update { it.copy(allowScreenshots = allow) }
            val msg = if (allow) {
                "Screenshots permitted while App Lock is active."
            } else {
                "Screen capture guard active (screenshots blocked by App Lock)."
            }
            _events.emit(SettingsEvent.ShowSnackbar(msg))
        }
    }

    fun setVaultPin(pin: String) {
        viewModelScope.launch {
            try {
                settingsRepository.setVaultPin(pin)
                settingsRepository.setAppLockEnabled(true)
                _uiState.update { it.copy(hasVaultPin = true, appLockEnabled = true) }
                _events.emit(SettingsEvent.ShowSnackbar("Vault PIN set and App Lock enabled."))
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _events.emit(SettingsEvent.ShowSnackbar(t.message ?: "Unable to set PIN."))
            }
        }
    }

    fun clearVaultPin() {
        viewModelScope.launch {
            settingsRepository.clearVaultPin()
            _uiState.update { it.copy(hasVaultPin = false) }
            _events.emit(SettingsEvent.ShowSnackbar("Vault PIN removed."))
        }
    }

    fun reopenOnboarding() {
        viewModelScope.launch {
            settingsRepository.setOnboardingCompleted(false)
        }
    }

    fun wipeAllLocalData() {
        val manager = vaultWipeManager
        if (manager == null) {
            viewModelScope.launch {
                _events.emit(SettingsEvent.ShowSnackbar("Vault wipe service unavailable."))
            }
            return
        }
        if (!tryStartStateTransition({ it.isWipingVault }, { it.copy(isWipingVault = true) })) return
        viewModelScope.launch(ioDispatcher) {
            val result = manager.wipeAllVaultData()
            _uiState.update { it.copy(isWipingVault = false) }
            if (result.isSuccess) {
                _events.emit(SettingsEvent.VaultWipedRestart)
            } else {
                _events.emit(
                    SettingsEvent.ShowSnackbar(
                        result.exceptionOrNull()?.localizedMessage ?: "Failed to wipe vault cleanly.",
                    ),
                )
            }
        }
    }

    fun onBaseCurrencySelected(currencyCode: String) {
        viewModelScope.launch {
            settingsRepository.setBaseCurrency(currencyCode)
            _uiState.update { it.copy(baseCurrency = currencyCode.trim().uppercase()) }
            _events.emit(SettingsEvent.ShowSnackbar("Display currency set to ${currencyCode.trim().uppercase()}."))
        }
    }

    fun onThemeModeSelected(mode: ThemeMode) {
        viewModelScope.launch {
            settingsRepository.setThemeMode(mode)
            _uiState.update { it.copy(themeMode = mode) }
        }
    }

    fun onShowValuesChanged(show: Boolean) {
        viewModelScope.launch {
            settingsRepository.setShowValues(show)
            _uiState.update { it.copy(showValues = show) }
        }
    }

    fun onCompactModeChanged(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setCompactMode(enabled)
            _uiState.update { it.copy(compactMode = enabled) }
        }
    }

    fun onAutoPriceSyncChanged(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setAutoPriceSyncEnabled(enabled)
            _uiState.update { it.copy(autoPriceSyncEnabled = enabled) }
            if (enabled) {
                marketPriceSyncScheduler?.schedulePeriodicSync(
                    intervalHours = _uiState.value.priceSyncIntervalHours,
                    wifiOnly = _uiState.value.priceSyncWifiOnly,
                )
            } else {
                marketPriceSyncScheduler?.cancelPeriodicSync()
            }
        }
    }

    fun onPriceSyncIntervalSelected(hours: Int) {
        viewModelScope.launch {
            settingsRepository.setPriceSyncIntervalHours(hours)
            _uiState.update { it.copy(priceSyncIntervalHours = hours) }
            if (_uiState.value.autoPriceSyncEnabled) {
                marketPriceSyncScheduler?.schedulePeriodicSync(
                    intervalHours = hours,
                    wifiOnly = _uiState.value.priceSyncWifiOnly,
                )
            }
        }
    }

    fun onPriceSyncWifiOnlyChanged(wifiOnly: Boolean) {
        viewModelScope.launch {
            settingsRepository.setPriceSyncWifiOnly(wifiOnly)
            _uiState.update { it.copy(priceSyncWifiOnly = wifiOnly) }
            if (_uiState.value.autoPriceSyncEnabled) {
                marketPriceSyncScheduler?.schedulePeriodicSync(
                    intervalHours = _uiState.value.priceSyncIntervalHours,
                    wifiOnly = wifiOnly,
                )
            }
        }
    }

    fun onGoldPriceBasisSelected(basis: GoldPriceBasis) {
        viewModelScope.launch {
            settingsRepository.setGoldPriceBasis(basis)
            _uiState.update { it.copy(goldPriceBasis = basis) }
            _events.emit(SettingsEvent.ShowSnackbar("Gold benchmark set to ${basis.label}."))
        }
    }

    fun syncAllMarketPricesNow() {
        val syncUseCase = marketPriceSyncUseCase ?: return
        if (_uiState.value.isSyncingMarketPrices) return
        viewModelScope.launch {
            val summary = syncUseCase.syncPortfolioPrices(forceRefresh = true)
            _events.emit(
                SettingsEvent.ShowSnackbar(
                    summary.statusMessage ?: "Market quote refresh complete.",
                ),
            )
        }
    }

    fun refreshIdentifierCandidateCount() {
        val resolver = resolveAssetIdentifiersUseCase ?: return
        viewModelScope.launch(ioDispatcher) {
            runCatching { resolver.findCandidateAssets(includeUnquotedWithPartialId = true) }
                .onSuccess { entities ->
                    val mapped = entities.map { entity ->
                        IdentifierCandidateAsset(
                            assetId = entity.id,
                            displayName = entity.displayName,
                            assetClass = entity.assetClass,
                            currency = entity.currency,
                            identifiers = AssetIdentifiersCodec.decode(
                                identifiersJson = entity.identifiersJson,
                                fallbackDisplayName = entity.displayName,
                                fallbackAssetId = entity.id,
                            ),
                            hasMarketPrice = entity.currentPrice != null,
                        )
                    }
                    _uiState.update { state ->
                        val previousAllIds = state.candidateIdentifierAssets.map { it.assetId }.toSet()
                        val newIds = mapped.map { it.assetId }.toSet()
                        val preserved = state.selectedCandidateAssetIds.intersect(newIds)
                        val newlyAdded = newIds - previousAllIds
                        val nextSelected = if (previousAllIds.isEmpty()) newIds else (preserved + newlyAdded)
                        state.copy(
                            candidateIdentifierAssets = mapped,
                            candidateIdentifierAssetsCount = mapped.size,
                            selectedCandidateAssetIds = nextSelected,
                            unresolvedCandidateAssetIds = state.unresolvedCandidateAssetIds.intersect(newIds),
                        )
                    }
                }
        }
    }

    fun toggleCandidateAssetSelection(assetId: String) {
        _uiState.update { state ->
            val next = if (assetId in state.selectedCandidateAssetIds) {
                state.selectedCandidateAssetIds - assetId
            } else {
                state.selectedCandidateAssetIds + assetId
            }
            state.copy(selectedCandidateAssetIds = next)
        }
    }

    fun selectAllCandidateAssets(selectAll: Boolean) {
        _uiState.update { state ->
            val next = if (selectAll) state.candidateIdentifierAssets.map { it.assetId }.toSet() else emptySet()
            state.copy(selectedCandidateAssetIds = next)
        }
    }

    fun resolveMissingIdentifiers(mode: IdentifierLookupMode) {
        val resolver = resolveAssetIdentifiersUseCase ?: return
        val initialSnapshot = _uiState.value
        if (initialSnapshot.candidateIdentifierAssets.isNotEmpty() && initialSnapshot.selectedCandidateAssetIds.isEmpty()) {
            _uiState.update {
                it.copy(identifierResolutionError = "Select at least one holding from the list above to search.")
            }
            return
        }
        if (!tryStartStateTransition(
                { it.isResolvingIdentifiers || it.isApplyingIdentifiers || it.isSavingManualIdentifier },
                {
                    it.copy(
                        isResolvingIdentifiers = true,
                        activeLookupMode = mode,
                        identifierResolutionError = null,
                        identifierResolutionMessage = null,
                    )
                },
            )
        ) {
            return
        }
        viewModelScope.launch(ioDispatcher) {
            try {
                val snapshot = _uiState.value
                val allCandidateIds = snapshot.candidateIdentifierAssets.map { it.assetId }.toSet()
                val targetIds: Set<String>? = if (
                    allCandidateIds.isNotEmpty() &&
                    snapshot.selectedCandidateAssetIds.isNotEmpty() &&
                    snapshot.selectedCandidateAssetIds != allCandidateIds
                ) {
                    snapshot.selectedCandidateAssetIds
                } else {
                    null
                }
                val result = if (targetIds != null) {
                    resolver.resolveIdentifiers(mode = mode, targetAssetIds = targetIds)
                } else {
                    resolver.resolveIdentifiers(mode = mode)
                }
                result.fold(
                    onSuccess = { resolved ->
                        val defaultSelected = resolved.suggestions
                            .filter { it.isVerifiedOnline || it.confidence >= 80 }
                            .map { it.assetId }
                            .toSet()
                            .ifEmpty { resolved.suggestions.map { it.assetId }.toSet() }
                        val scannedIds = targetIds ?: allCandidateIds
                        val matchedIds = resolved.suggestions.map { it.assetId }.toSet()
                        val unresolved = (scannedIds - matchedIds)
                        _uiState.update {
                            it.copy(
                                identifierSuggestions = resolved.suggestions,
                                selectedSuggestionAssetIds = defaultSelected,
                                unresolvedCandidateAssetIds = unresolved,
                                identifierResolutionMessage = resolved.statusMessage,
                                identifierResolutionError = null,
                            )
                        }
                    },
                    onFailure = { err ->
                        val scannedIds = targetIds ?: allCandidateIds
                        _uiState.update {
                            it.copy(
                                unresolvedCandidateAssetIds = scannedIds,
                                identifierResolutionError = err.message ?: "Failed to resolve asset identifiers.",
                            )
                        }
                    },
                )
            } catch (ce: CancellationException) {
                throw ce
            } finally {
                _uiState.update {
                    it.copy(
                        isResolvingIdentifiers = false,
                        activeLookupMode = null,
                    )
                }
            }
        }
    }

    fun searchAmfiSchemes(query: String) {
        val resolver = resolveAssetIdentifiersUseCase ?: return
        if (query.trim().length < 2) {
            _uiState.update { it.copy(amfiSearchResults = emptyList()) }
            return
        }
        viewModelScope.launch(ioDispatcher) {
            val results = runCatching { resolver.searchAmfiSchemes(query, limit = 15) }.getOrDefault(emptyList())
            _uiState.update { it.copy(amfiSearchResults = results) }
        }
    }

    fun clearAmfiSearchResults() {
        _uiState.update { it.copy(amfiSearchResults = emptyList()) }
    }

    fun saveManualAssetIdentifier(
        assetId: String,
        isin: String?,
        ticker: String?,
        yahooSymbol: String?,
        amfiSchemeCode: String?,
        coingeckoId: String?,
        syncPriceAfter: Boolean = true,
    ) {
        val resolver = resolveAssetIdentifiersUseCase ?: return
        if (!tryStartStateTransition(
                { it.isSavingManualIdentifier || it.isResolvingIdentifiers || it.isApplyingIdentifiers },
                { it.copy(isSavingManualIdentifier = true, identifierResolutionError = null) },
            )
        ) {
            return
        }
        viewModelScope.launch(ioDispatcher) {
            try {
                val saved = resolver.saveManualIdentifiers(
                    assetId = assetId,
                    isin = isin,
                    ticker = ticker,
                    yahooSymbol = yahooSymbol,
                    amfiSchemeCode = amfiSchemeCode,
                    coingeckoId = coingeckoId,
                )
                val updatedCandidates = runCatching {
                    resolver.findCandidateAssets(includeUnquotedWithPartialId = true)
                }.getOrDefault(emptyList()).map { entity ->
                    IdentifierCandidateAsset(
                        assetId = entity.id,
                        displayName = entity.displayName,
                        assetClass = entity.assetClass,
                        currency = entity.currency,
                        identifiers = AssetIdentifiersCodec.decode(
                            identifiersJson = entity.identifiersJson,
                            fallbackDisplayName = entity.displayName,
                            fallbackAssetId = entity.id,
                        ),
                        hasMarketPrice = entity.currentPrice != null,
                    )
                }

                val syncMessage = if (syncPriceAfter && saved && marketPriceSyncUseCase != null) {
                    val summary = marketPriceSyncUseCase.syncPortfolioPrices(
                        forceRefresh = true,
                        targetAssetIds = setOf(assetId),
                    )
                    summary.statusMessage?.let { " • $it" }.orEmpty()
                } else {
                    ""
                }

                val msg = if (saved) {
                    "Saved manual identifier$syncMessage"
                } else {
                    "No identifier changes detected."
                }
                _uiState.update { state ->
                    val newIds = updatedCandidates.map { it.assetId }.toSet()
                    state.copy(
                        candidateIdentifierAssets = updatedCandidates,
                        candidateIdentifierAssetsCount = updatedCandidates.size,
                        selectedCandidateAssetIds = state.selectedCandidateAssetIds.intersect(newIds),
                        unresolvedCandidateAssetIds = (state.unresolvedCandidateAssetIds - assetId).intersect(newIds),
                        identifierSuggestions = state.identifierSuggestions.filterNot { it.assetId == assetId },
                        selectedSuggestionAssetIds = state.selectedSuggestionAssetIds - assetId,
                        amfiSearchResults = emptyList(),
                        identifierResolutionMessage = msg,
                    )
                }
                _events.emit(SettingsEvent.ShowSnackbar(msg))
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(identifierResolutionError = t.message ?: "Failed to save manual identifier.")
                }
            } finally {
                _uiState.update { it.copy(isSavingManualIdentifier = false) }
            }
        }
    }

    fun toggleIdentifierSuggestionSelection(assetId: String) {
        _uiState.update { state ->
            val next = if (assetId in state.selectedSuggestionAssetIds) {
                state.selectedSuggestionAssetIds - assetId
            } else {
                state.selectedSuggestionAssetIds + assetId
            }
            state.copy(selectedSuggestionAssetIds = next)
        }
    }

    fun applySelectedIdentifierSuggestions(syncPricesAfter: Boolean = true) {
        val resolver = resolveAssetIdentifiersUseCase ?: return
        val snapshot = _uiState.value
        val toApply = snapshot.identifierSuggestions.filter { it.assetId in snapshot.selectedSuggestionAssetIds }
        if (toApply.isEmpty()) return
        if (!tryStartStateTransition(
                { it.isApplyingIdentifiers || it.isResolvingIdentifiers || it.isSavingManualIdentifier },
                { it.copy(isApplyingIdentifiers = true, identifierResolutionError = null) },
            )
        ) {
            return
        }
        viewModelScope.launch(ioDispatcher) {
            try {
                val updatedCount = resolver.applySuggestions(toApply)
                val remaining = snapshot.identifierSuggestions.filterNot { it.assetId in snapshot.selectedSuggestionAssetIds }
                val remainingCandidates = runCatching {
                    resolver.findCandidateAssets(includeUnquotedWithPartialId = true)
                }.getOrDefault(emptyList()).map { entity ->
                    IdentifierCandidateAsset(
                        assetId = entity.id,
                        displayName = entity.displayName,
                        assetClass = entity.assetClass,
                        currency = entity.currency,
                        identifiers = AssetIdentifiersCodec.decode(
                            identifiersJson = entity.identifiersJson,
                            fallbackDisplayName = entity.displayName,
                            fallbackAssetId = entity.id,
                        ),
                        hasMarketPrice = entity.currentPrice != null,
                    )
                }

                val syncMessage = if (syncPricesAfter && updatedCount > 0 && marketPriceSyncUseCase != null) {
                    val appliedIds = toApply.map { it.assetId }.toSet()
                    val summary = marketPriceSyncUseCase.syncPortfolioPrices(
                        forceRefresh = true,
                        targetAssetIds = appliedIds,
                    )
                    summary.statusMessage?.let { " • $it" }.orEmpty()
                } else {
                    ""
                }

                _uiState.update { state ->
                    val newIds = remainingCandidates.map { it.assetId }.toSet()
                    state.copy(
                        identifierSuggestions = remaining,
                        selectedSuggestionAssetIds = remaining.map { s -> s.assetId }.toSet(),
                        candidateIdentifierAssets = remainingCandidates,
                        candidateIdentifierAssetsCount = remainingCandidates.size,
                        selectedCandidateAssetIds = state.selectedCandidateAssetIds.intersect(newIds),
                        unresolvedCandidateAssetIds = state.unresolvedCandidateAssetIds.intersect(newIds),
                        identifierResolutionMessage = "Saved identifiers for $updatedCount holding${if (updatedCount == 1) "" else "s"}$syncMessage",
                    )
                }
                _events.emit(
                    SettingsEvent.ShowSnackbar(
                        "Saved identifiers for $updatedCount holding${if (updatedCount == 1) "" else "s"}$syncMessage",
                    ),
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(identifierResolutionError = t.message ?: "Failed to save identifiers.")
                }
            } finally {
                _uiState.update { it.copy(isApplyingIdentifiers = false) }
            }
        }
    }

    fun toggleKeyVisibility() {
        _uiState.update { it.copy(isKeyVisible = !it.isKeyVisible) }
    }

    fun saveApiKey() {
        val snapshot = _uiState.value
        if (!tryStartStateTransition({ it.isSaving }, { it.copy(isSaving = true) })) return
        viewModelScope.launch {
            try {
                settingsRepository.setGeminiApiKey(snapshot.apiKey)
                val resolvedModel = snapshot.modelName.trim()
                    .ifBlank { SettingsRepository.DEFAULT_GEMINI_MODEL_NAME }
                settingsRepository.setGeminiModelName(resolvedModel)
                _events.emit(SettingsEvent.ShowSnackbar("API key saved securely."))
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _events.emit(SettingsEvent.ShowSnackbar(t.message ?: "Failed to save key."))
            } finally {
                _uiState.update { it.copy(isSaving = false) }
            }
        }
    }

    fun clearCorruptedApiKeyStorage() {
        viewModelScope.launch {
            settingsRepository.clearCorruptedApiKey()
            _uiState.update { it.copy(apiKey = "", apiKeyStorageError = null) }
            _events.emit(SettingsEvent.ShowSnackbar("Secure key storage reset. Please re-enter your API key."))
        }
    }

    fun getDefaultExportFileName(): String {
        val now = Instant.now()
        val timestamp = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")
            .withZone(ZoneOffset.UTC)
            .format(now)
        val version = _uiState.value.databaseVersion ?: 1
        return "openfolio_db_v${version}_${timestamp}.json"
    }

    fun exportDatabaseToUri(uri: Uri) {
        if (!tryStartStateTransition({ it.isExporting }, { it.copy(isExporting = true) })) return
        viewModelScope.launch(ioDispatcher) {
            try {
                val outputStream = context.contentResolver.openOutputStream(uri)
                    ?: throw IllegalStateException("Could not open destination file for writing.")
                val result = outputStream.use { stream ->
                    databaseExporter.exportToJson(stream)
                }
                _uiState.update {
                    it.copy(
                        databaseVersion = result.databaseVersion,
                        tableCount = result.tableCount,
                        totalRowCount = result.totalRowCount,
                        lastExportedFileName = result.defaultFileName,
                    )
                }
                _events.emit(
                    SettingsEvent.ShowSnackbar(
                        "Exported ${result.tableCount} tables (${result.totalRowCount} records) successfully."
                    )
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _events.emit(
                    SettingsEvent.ShowSnackbar(
                        "Failed to export database: ${t.localizedMessage ?: t.message ?: "Unknown error"}"
                    )
                )
            } finally {
                _uiState.update { it.copy(isExporting = false) }
            }
        }
    }

    fun exportAndShareDatabase() {
        if (!tryStartStateTransition({ it.isExporting }, { it.copy(isExporting = true) })) return
        viewModelScope.launch(ioDispatcher) {
            try {
                val exportDir = prepareExportDir()
                val metadata = databaseExporter.getExportMetadata()
                val timestamp = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")
                    .withZone(ZoneOffset.UTC)
                    .format(Instant.now())
                val fileName = "openfolio_db_v${metadata.databaseVersion}_${timestamp}.json"
                val targetFile = File(exportDir, fileName)
                val result = targetFile.outputStream().use { stream ->
                    databaseExporter.exportToJson(stream)
                }
                _uiState.update {
                    it.copy(
                        databaseVersion = result.databaseVersion,
                        tableCount = result.tableCount,
                        totalRowCount = result.totalRowCount,
                        lastExportedFileName = result.defaultFileName,
                    )
                }
                val shareUri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    targetFile,
                )
                _events.emit(SettingsEvent.ShareExportFile(shareUri, fileName))
                _events.emit(
                    SettingsEvent.ShowSnackbar(
                        "Export ready: ${result.tableCount} tables (${result.totalRowCount} records)."
                    )
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _events.emit(
                    SettingsEvent.ShowSnackbar(
                        "Failed to share export: ${t.localizedMessage ?: t.message ?: "Unknown error"}"
                    )
                )
            } finally {
                _uiState.update { it.copy(isExporting = false) }
            }
        }
    }

    fun getDefaultDossierFileName(): String {
        val timestamp = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")
            .withZone(ZoneOffset.UTC)
            .format(Instant.now())
        return "openfolio_succession_manifest_${timestamp}.md"
    }

    fun exportDossierToUri(uri: Uri) {
        val generator = legalDossierGenerator ?: return
        if (!tryStartStateTransition({ it.isExportingDossier }, { it.copy(isExportingDossier = true) })) return
        viewModelScope.launch(ioDispatcher) {
            try {
                val outputStream = context.contentResolver.openOutputStream(uri)
                    ?: throw IllegalStateException("Could not open destination file for writing.")
                outputStream.use { stream ->
                    generator.writeDossierToStream(stream)
                }
                _events.emit(SettingsEvent.ShowSnackbar("Succession & Legal Dossier exported successfully."))
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _events.emit(
                    SettingsEvent.ShowSnackbar(
                        "Failed to export dossier: ${t.localizedMessage ?: t.message ?: "Unknown error"}"
                    )
                )
            } finally {
                _uiState.update { it.copy(isExportingDossier = false) }
            }
        }
    }

    fun exportAndShareDossier() {
        val generator = legalDossierGenerator ?: return
        if (!tryStartStateTransition({ it.isExportingDossier }, { it.copy(isExportingDossier = true) })) return
        viewModelScope.launch(ioDispatcher) {
            try {
                val exportDir = prepareExportDir()
                val fileName = getDefaultDossierFileName()
                val targetFile = File(exportDir, fileName)
                targetFile.outputStream().use { stream ->
                    generator.writeDossierToStream(stream)
                }
                val shareUri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    targetFile,
                )
                _events.emit(SettingsEvent.ShareExportFile(shareUri, fileName, "text/markdown"))
                _events.emit(SettingsEvent.ShowSnackbar("Succession Dossier ready to share."))
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _events.emit(
                    SettingsEvent.ShowSnackbar(
                        "Failed to share dossier: ${t.localizedMessage ?: t.message ?: "Unknown error"}"
                    )
                )
            } finally {
                _uiState.update { it.copy(isExportingDossier = false) }
            }
        }
    }

    fun getDefaultBackupFileName(): String {
        appBackupManager?.let { return it.getDefaultBackupFileName() }
        val timestamp = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")
            .withZone(ZoneOffset.UTC)
            .format(Instant.now())
        return "openfolio_backup_${timestamp}.ofbackup"
    }

    fun exportEncryptedBackupToUri(
        uri: Uri,
        password: String,
        includeApiKey: Boolean = false,
    ) {
        val manager = appBackupManager
        if (manager == null) {
            viewModelScope.launch {
                _events.emit(SettingsEvent.ShowSnackbar("Backup service is unavailable."))
            }
            return
        }
        if (!tryStartStateTransition(
                { it.isExportingBackup || it.isImportingBackup },
                { it.copy(isExportingBackup = true) },
            )
        ) {
            return
        }
        viewModelScope.launch(ioDispatcher) {
            try {
                val outputStream = context.contentResolver.openOutputStream(uri)
                    ?: throw IllegalStateException("Could not open destination file for writing.")
                val summary = outputStream.use { stream ->
                    manager.exportEncryptedBackup(stream, password, includeApiKey)
                }
                _events.emit(
                    SettingsEvent.ShowSnackbar(
                        "Encrypted backup saved (${summary.totalRows} records, ${summary.inboxDocumentFilesCount} inbox file(s))."
                    )
                )
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                _events.emit(
                    SettingsEvent.ShowSnackbar(
                        "Failed to export backup: ${t.localizedMessage ?: t.message ?: "Unknown error"}"
                    )
                )
            } finally {
                _uiState.update { it.copy(isExportingBackup = false) }
            }
        }
    }

    fun exportAndShareEncryptedBackup(
        password: String,
        includeApiKey: Boolean = false,
    ) {
        val manager = appBackupManager
        if (manager == null) {
            viewModelScope.launch {
                _events.emit(SettingsEvent.ShowSnackbar("Backup service is unavailable."))
            }
            return
        }
        if (!tryStartStateTransition(
                { it.isExportingBackup || it.isImportingBackup },
                { it.copy(isExportingBackup = true) },
            )
        ) {
            return
        }
        viewModelScope.launch(ioDispatcher) {
            try {
                val exportDir = prepareExportDir()
                val fileName = getDefaultBackupFileName()
                val targetFile = File(exportDir, fileName)
                val summary = targetFile.outputStream().use { stream ->
                    manager.exportEncryptedBackup(stream, password, includeApiKey)
                }
                val shareUri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    targetFile,
                )
                _events.emit(
                    SettingsEvent.ShareExportFile(
                        uri = shareUri,
                        title = fileName,
                        mimeType = "application/octet-stream",
                    )
                )
                _events.emit(
                    SettingsEvent.ShowSnackbar(
                        "Encrypted backup ready (${summary.totalRows} records, ${summary.inboxDocumentFilesCount} inbox file(s))."
                    )
                )
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                _events.emit(
                    SettingsEvent.ShowSnackbar(
                        "Failed to share backup: ${t.localizedMessage ?: t.message ?: "Unknown error"}"
                    )
                )
            } finally {
                _uiState.update { it.copy(isExportingBackup = false) }
            }
        }
    }

    fun importEncryptedBackupFromUri(
        uri: Uri,
        password: String,
    ) {
        val manager = appBackupManager
        if (manager == null) {
            viewModelScope.launch {
                _events.emit(SettingsEvent.ShowSnackbar("Restore service is unavailable."))
            }
            return
        }
        if (!tryStartStateTransition(
                { it.isImportingBackup || it.isExportingBackup },
                { it.copy(isImportingBackup = true) },
            )
        ) {
            return
        }
        viewModelScope.launch(ioDispatcher) {
            try {
                val inputStream = context.contentResolver.openInputStream(uri)
                    ?: throw IllegalStateException("Could not open backup archive for reading.")
                val summary = inputStream.use { stream ->
                    manager.importEncryptedBackup(stream, password)
                }
                loadDatabaseSummary()
                _events.emit(
                    SettingsEvent.ShowSnackbar(
                        "Restored ${summary.totalRows} records across ${summary.tableCount} tables (${summary.restoredDocumentFilesCount} inbox file(s))."
                    )
                )
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                val errorText = when (t) {
                    is BackupDecryptionException -> "Incorrect backup password or corrupted archive."
                    is InvalidBackupFormatException -> t.message ?: "Selected file is not a valid OpenFolio backup."
                    else -> "Restore failed: ${t.localizedMessage ?: t.message ?: "Unknown error"}"
                }
                _events.emit(SettingsEvent.ShowSnackbar(errorText))
            } finally {
                _uiState.update { it.copy(isImportingBackup = false) }
            }
        }
    }

    fun getDefaultCsvFileName(reportType: CsvReportType): String {
        csvReportExporter?.let { return it.getDefaultFileName(reportType) }
        val timestamp = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")
            .withZone(ZoneOffset.UTC)
            .format(Instant.now())
        return "openfolio_${reportType.name.lowercase()}_${timestamp}.csv"
    }

    fun exportCsvReportToUri(reportType: CsvReportType, uri: Uri) {
        val exporter = csvReportExporter
        if (exporter == null) {
            viewModelScope.launch {
                _events.emit(SettingsEvent.ShowSnackbar("CSV exporter is unavailable."))
            }
            return
        }
        if (!tryStartStateTransition(
                { it.activeCsvReportType != null },
                { it.copy(activeCsvReportType = reportType) },
            )
        ) {
            return
        }
        viewModelScope.launch(ioDispatcher) {
            try {
                val outputStream = context.contentResolver.openOutputStream(uri)
                    ?: throw IllegalStateException("Could not open destination CSV file for writing.")
                val result = outputStream.use { stream ->
                    exporter.exportReport(reportType, stream)
                }
                _events.emit(
                    SettingsEvent.ShowSnackbar(
                        "Exported ${result.reportType.title} (${result.rowCount} rows) to CSV."
                    )
                )
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                _events.emit(
                    SettingsEvent.ShowSnackbar(
                        "Failed to export ${reportType.title}: ${t.localizedMessage ?: t.message ?: "Unknown error"}"
                    )
                )
            } finally {
                _uiState.update { it.copy(activeCsvReportType = null) }
            }
        }
    }

    fun exportAndShareCsvReport(reportType: CsvReportType) {
        val exporter = csvReportExporter
        if (exporter == null) {
            viewModelScope.launch {
                _events.emit(SettingsEvent.ShowSnackbar("CSV exporter is unavailable."))
            }
            return
        }
        if (!tryStartStateTransition(
                { it.activeCsvReportType != null },
                { it.copy(activeCsvReportType = reportType) },
            )
        ) {
            return
        }
        viewModelScope.launch(ioDispatcher) {
            try {
                val exportDir = prepareExportDir()
                val fileName = getDefaultCsvFileName(reportType)
                val targetFile = File(exportDir, fileName)
                val result = targetFile.outputStream().use { stream ->
                    exporter.exportReport(reportType, stream)
                }
                val shareUri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    targetFile,
                )
                _events.emit(
                    SettingsEvent.ShareExportFile(
                        uri = shareUri,
                        title = fileName,
                        mimeType = "text/csv",
                    )
                )
                _events.emit(
                    SettingsEvent.ShowSnackbar(
                        "${result.reportType.title} CSV ready (${result.rowCount} rows)."
                    )
                )
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                _events.emit(
                    SettingsEvent.ShowSnackbar(
                        "Failed to share ${reportType.title}: ${t.localizedMessage ?: t.message ?: "Unknown error"}"
                    )
                )
            } finally {
                _uiState.update { it.copy(activeCsvReportType = null) }
            }
        }
    }

    fun getDefaultPdfFileName(reportType: PdfReportType): String {
        pdfReportExporter?.let { return it.getDefaultFileName(reportType) }
        val timestamp = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")
            .withZone(ZoneOffset.UTC)
            .format(Instant.now())
        return "${reportType.filePrefix}_${timestamp}.pdf"
    }

    fun exportPdfReportToUri(reportType: PdfReportType, uri: Uri) {
        val exporter = pdfReportExporter
        if (exporter == null) {
            viewModelScope.launch {
                _events.emit(SettingsEvent.ShowSnackbar("PDF exporter is unavailable."))
            }
            return
        }
        if (!tryStartStateTransition(
                { it.activePdfReportType != null },
                { it.copy(activePdfReportType = reportType) },
            )
        ) {
            return
        }
        viewModelScope.launch(ioDispatcher) {
            try {
                val outputStream = context.contentResolver.openOutputStream(uri)
                    ?: throw IllegalStateException("Could not open destination PDF file for writing.")
                val result = outputStream.use { stream ->
                    exporter.exportReport(reportType, stream)
                }
                _events.emit(
                    SettingsEvent.ShowSnackbar(
                        "Exported ${result.reportType.title} (${result.pageCount} page${if (result.pageCount == 1) "" else "s"}) to PDF.",
                    ),
                )
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                _events.emit(
                    SettingsEvent.ShowSnackbar(
                        "Failed to export ${reportType.title}: ${t.localizedMessage ?: t.message ?: "Unknown error"}",
                    ),
                )
            } finally {
                _uiState.update { it.copy(activePdfReportType = null) }
            }
        }
    }

    fun exportAndSharePdfReport(reportType: PdfReportType) {
        val exporter = pdfReportExporter
        if (exporter == null) {
            viewModelScope.launch {
                _events.emit(SettingsEvent.ShowSnackbar("PDF exporter is unavailable."))
            }
            return
        }
        if (!tryStartStateTransition(
                { it.activePdfReportType != null },
                { it.copy(activePdfReportType = reportType) },
            )
        ) {
            return
        }
        viewModelScope.launch(ioDispatcher) {
            try {
                val exportDir = prepareExportDir()
                val fileName = getDefaultPdfFileName(reportType)
                val targetFile = File(exportDir, fileName)
                val result = targetFile.outputStream().use { stream ->
                    exporter.exportReport(reportType, stream)
                }
                val shareUri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    targetFile,
                )
                _events.emit(
                    SettingsEvent.ShareExportFile(
                        uri = shareUri,
                        title = fileName,
                        mimeType = "application/pdf",
                    ),
                )
                _events.emit(
                    SettingsEvent.ShowSnackbar(
                        "${result.reportType.title} PDF ready (${result.pageCount} page${if (result.pageCount == 1) "" else "s"}).",
                    ),
                )
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                _events.emit(
                    SettingsEvent.ShowSnackbar(
                        "Failed to share ${reportType.title}: ${t.localizedMessage ?: t.message ?: "Unknown error"}",
                    ),
                )
            } finally {
                _uiState.update { it.copy(activePdfReportType = null) }
            }
        }
    }

    private fun prepareExportDir(): File {
        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val cutoffMillis = System.currentTimeMillis() - STALE_EXPORT_MAX_AGE_MS
        exportDir.listFiles()?.forEach { file ->
            if (file.isFile && file.lastModified() < cutoffMillis) {
                runCatching { file.delete() }
            }
        }
        return exportDir
    }

    private companion object {
        const val KEY_PENDING_BACKUP_SAVE_URI = "settings_pending_backup_save_uri"
        const val KEY_PENDING_BACKUP_SHARE = "settings_pending_backup_share"
        const val KEY_PENDING_RESTORE_URI = "settings_pending_restore_uri"
        const val KEY_PENDING_CSV_REPORT_TYPE = "settings_pending_csv_report_type"
        const val KEY_PENDING_PDF_REPORT_TYPE = "settings_pending_pdf_report_type"
        const val STALE_EXPORT_MAX_AGE_MS = 15L * 60L * 1000L
    }
}
