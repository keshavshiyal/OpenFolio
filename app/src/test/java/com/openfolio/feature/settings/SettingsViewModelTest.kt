package com.openfolio.feature.settings

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import com.openfolio.core.data.local.export.AppBackupManager
import com.openfolio.core.data.local.export.BackupDecryptionException
import com.openfolio.core.data.local.export.BackupExportSummary
import com.openfolio.core.data.local.export.BackupRestoreSummary
import com.openfolio.core.data.local.export.CsvReportExportResult
import com.openfolio.core.data.local.export.CsvReportExporter
import com.openfolio.core.data.local.export.CsvReportType
import com.openfolio.core.data.local.export.DatabaseExportMetadata
import com.openfolio.core.data.local.export.DatabaseExporter
import com.openfolio.core.data.local.export.ExportResult
import com.openfolio.core.data.local.export.PdfReportExportResult
import com.openfolio.core.data.local.export.PdfReportExporter
import com.openfolio.core.data.local.export.PdfReportType
import com.openfolio.core.data.repository.SettingsRepository
import com.openfolio.core.data.repository.ThemeMode
import java.io.ByteArrayInputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import java.io.ByteArrayOutputStream

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {
    private val testDispatcher = StandardTestDispatcher()
    private val repository = mock<SettingsRepository>()
    private val databaseExporter = mock<DatabaseExporter>()
    private val context = mock<Context>()
    private val contentResolver = mock<ContentResolver>()
    private val apiKeyFlow = MutableStateFlow("initial-key")
    private val modelNameFlow = MutableStateFlow(SettingsRepository.DEFAULT_GEMINI_MODEL_NAME)

    @Before
    fun setUp() = runTest {
        Dispatchers.setMain(testDispatcher)
        whenever(repository.geminiApiKeyFlow).thenReturn(apiKeyFlow)
        whenever(repository.geminiModelNameFlow).thenReturn(modelNameFlow)
        whenever(context.contentResolver).thenReturn(contentResolver)
        whenever(databaseExporter.getExportMetadata()).thenReturn(
            DatabaseExportMetadata(
                databaseVersion = 9,
                tableCount = 10,
                totalRowCount = 42L,
                roomIdentityHash = "hash123",
                tables = emptyList(),
            )
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun initialStateLoadsApiKeyAndDatabaseMetadata() = runTest {
        val viewModel = SettingsViewModel(repository, databaseExporter, context, testDispatcher)
        advanceUntilIdle()

        assertEquals("initial-key", viewModel.uiState.value.apiKey)
        assertFalse(viewModel.uiState.value.isKeyVisible)
        assertEquals(9, viewModel.uiState.value.databaseVersion)
        assertEquals(10, viewModel.uiState.value.tableCount)
        assertEquals(42L, viewModel.uiState.value.totalRowCount)
    }

    @Test
    fun onApiKeyChangeUpdatesState() = runTest {
        val viewModel = SettingsViewModel(repository, databaseExporter, context, testDispatcher)
        advanceUntilIdle()

        viewModel.onApiKeyChange("new-key-123")
        assertEquals("new-key-123", viewModel.uiState.value.apiKey)
    }

    @Test
    fun toggleKeyVisibilityFlipsVisibility() = runTest {
        val viewModel = SettingsViewModel(repository, databaseExporter, context, testDispatcher)
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isKeyVisible)
        viewModel.toggleKeyVisibility()
        assertTrue(viewModel.uiState.value.isKeyVisible)
        viewModel.toggleKeyVisibility()
        assertFalse(viewModel.uiState.value.isKeyVisible)
    }

    @Test
    fun saveApiKeyInvokesRepositoryAndEmitsSnackbarEvent() = runTest {
        val viewModel = SettingsViewModel(repository, databaseExporter, context, testDispatcher)
        advanceUntilIdle()

        viewModel.onApiKeyChange("saved-key")
        viewModel.onModelNameChange("gemini-3.6-flash")
        val events = mutableListOf<SettingsEvent>()
        val job = launch { viewModel.events.collect { events.add(it) } }

        viewModel.saveApiKey()
        advanceUntilIdle()

        verify(repository).setGeminiApiKey("saved-key")
        verify(repository).setGeminiModelName("gemini-3.6-flash")
        assertEquals("gemini-3.8-flash", SettingsRepository.DEFAULT_GEMINI_MODEL_NAME)
        assertEquals("gemini-3.8-flash", SettingsRepository.resolveMigratedModelName("gemini-2.5-flash"))
        assertEquals("gemini-3.6-flash", SettingsRepository.resolveMigratedModelName("gemini-3.6-flash"))
        assertEquals(1, events.size)
        assertTrue(events[0] is SettingsEvent.ShowSnackbar)
        assertEquals("API key saved securely.", (events[0] as SettingsEvent.ShowSnackbar).message)
        job.cancel()
    }

    @Test
    fun exportDatabaseToUriSuccessUpdatesStateAndEmitsSnackbar() = runTest {
        val testUri = mock<Uri>()
        val outputStream = ByteArrayOutputStream()
        whenever(contentResolver.openOutputStream(testUri)).thenReturn(outputStream)
        whenever(databaseExporter.exportToJson(any())).thenReturn(
            ExportResult(
                tableCount = 10,
                totalRowCount = 42L,
                databaseVersion = 9,
                defaultFileName = "openfolio_db_v9_20261116.json",
                exportedAt = "2026-11-16T15:00:00Z",
            )
        )

        val viewModel = SettingsViewModel(repository, databaseExporter, context, testDispatcher)
        advanceUntilIdle()

        val events = mutableListOf<SettingsEvent>()
        val job = launch { viewModel.events.collect { events.add(it) } }

        viewModel.exportDatabaseToUri(testUri)
        advanceUntilIdle()

        assertEquals("openfolio_db_v9_20261116.json", viewModel.uiState.value.lastExportedFileName)
        assertFalse(viewModel.uiState.value.isExporting)
        assertEquals(1, events.size)
        assertTrue(events[0] is SettingsEvent.ShowSnackbar)
        assertTrue((events[0] as SettingsEvent.ShowSnackbar).message.contains("Exported 10 tables"))
        job.cancel()
    }

    @Test
    fun exportDatabaseToUriFailureEmitsErrorSnackbar() = runTest {
        val testUri = mock<Uri>()
        whenever(contentResolver.openOutputStream(testUri)).thenReturn(null)

        val viewModel = SettingsViewModel(repository, databaseExporter, context, testDispatcher)
        advanceUntilIdle()

        val events = mutableListOf<SettingsEvent>()
        val job = launch { viewModel.events.collect { events.add(it) } }

        viewModel.exportDatabaseToUri(testUri)
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isExporting)
        assertEquals(1, events.size)
        assertTrue(events[0] is SettingsEvent.ShowSnackbar)
        assertTrue((events[0] as SettingsEvent.ShowSnackbar).message.contains("Failed to export"))
        job.cancel()
    }

    @Test
    fun getDefaultExportFileNameContainsDbVersion() = runTest {
        val viewModel = SettingsViewModel(repository, databaseExporter, context, testDispatcher)
        advanceUntilIdle()

        val fileName = viewModel.getDefaultExportFileName()
        assertTrue(fileName.startsWith("openfolio_db_v9_"))
        assertTrue(fileName.endsWith(".json"))
    }

    @Test
    fun exportAndImportEncryptedBackupEmitExpectedSnackbarsAndRefreshMetadata() = runTest {
        val backupManager = mock<AppBackupManager>()
        val csvExporter = mock<CsvReportExporter>()
        val exportUri = mock<Uri>()
        val importUri = mock<Uri>()

        whenever(contentResolver.openOutputStream(exportUri)).thenReturn(ByteArrayOutputStream())
        whenever(contentResolver.openInputStream(importUri)).thenReturn(ByteArrayInputStream(byteArrayOf(1, 2, 3)))
        whenever(backupManager.exportEncryptedBackup(any(), any(), any())).thenReturn(
            BackupExportSummary("backup.ofbackup", 10, 42L, 3, 2, "now"),
        )
        whenever(backupManager.importEncryptedBackup(any(), any())).thenReturn(
            BackupRestoreSummary(10, 42L, 3, 2, true),
        )

        val viewModel = SettingsViewModel(
            settingsRepository = repository,
            databaseExporter = databaseExporter,
            context = context,
            ioDispatcher = testDispatcher,
            appBackupManager = backupManager,
            csvReportExporter = csvExporter,
        )
        advanceUntilIdle()

        val events = mutableListOf<SettingsEvent>()
        val job = launch { viewModel.events.collect { events.add(it) } }

        viewModel.exportEncryptedBackupToUri(exportUri, "secret123", includeApiKey = false)
        advanceUntilIdle()
        viewModel.importEncryptedBackupFromUri(importUri, "secret123")
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isExportingBackup)
        assertFalse(viewModel.uiState.value.isImportingBackup)
        assertEquals(2, events.size)
        assertTrue((events[0] as SettingsEvent.ShowSnackbar).message.contains("Encrypted backup saved"))
        assertTrue((events[1] as SettingsEvent.ShowSnackbar).message.contains("Restored 42 records"))
        job.cancel()
    }

    @Test
    fun wrongBackupPasswordEmitsFriendlyDecryptionMessage() = runTest {
        val backupManager = mock<AppBackupManager>()
        val importUri = mock<Uri>()
        whenever(contentResolver.openInputStream(importUri)).thenReturn(ByteArrayInputStream(byteArrayOf(1, 2, 3)))
        whenever(backupManager.importEncryptedBackup(any(), any())).thenAnswer {
            throw BackupDecryptionException("Bad tag")
        }

        val viewModel = SettingsViewModel(
            settingsRepository = repository,
            databaseExporter = databaseExporter,
            context = context,
            ioDispatcher = testDispatcher,
            appBackupManager = backupManager,
        )
        advanceUntilIdle()

        val events = mutableListOf<SettingsEvent>()
        val job = launch { viewModel.events.collect { events.add(it) } }

        viewModel.importEncryptedBackupFromUri(importUri, "wrong")
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isImportingBackup)
        assertEquals(
            "Incorrect backup password or corrupted archive.",
            (events.single() as SettingsEvent.ShowSnackbar).message,
        )
        job.cancel()
    }

    @Test
    fun exportCsvReportToUriWritesReportAndEmitsConfirmation() = runTest {
        val csvExporter = mock<CsvReportExporter>()
        val csvUri = mock<Uri>()
        whenever(contentResolver.openOutputStream(csvUri)).thenReturn(ByteArrayOutputStream())
        whenever(csvExporter.exportReport(any(), any())).thenReturn(
            CsvReportExportResult(CsvReportType.CURRENT_HOLDINGS, 5, "holdings.csv"),
        )

        val viewModel = SettingsViewModel(
            settingsRepository = repository,
            databaseExporter = databaseExporter,
            context = context,
            ioDispatcher = testDispatcher,
            csvReportExporter = csvExporter,
        )
        advanceUntilIdle()

        val events = mutableListOf<SettingsEvent>()
        val job = launch { viewModel.events.collect { events.add(it) } }

        viewModel.exportCsvReportToUri(CsvReportType.CURRENT_HOLDINGS, csvUri)
        advanceUntilIdle()

        assertEquals(null, viewModel.uiState.value.activeCsvReportType)
        assertEquals(
            "Exported Current Holdings (5 rows) to CSV.",
            (events.single() as SettingsEvent.ShowSnackbar).message,
        )
        job.cancel()
    }

    @Test
    fun restoresPendingBackupAndCsvSelectionFromSavedStateHandle() = runTest {
        val handle = SavedStateHandle()
        val firstVm = SettingsViewModel(
            settingsRepository = repository,
            databaseExporter = databaseExporter,
            context = context,
            ioDispatcher = testDispatcher,
            savedStateHandle = handle,
        )
        firstVm.setPendingBackupShare(true)
        firstVm.setPendingCsvReportType(CsvReportType.TRANSACTIONS)

        val recreatedVm = SettingsViewModel(
            settingsRepository = repository,
            databaseExporter = databaseExporter,
            context = context,
            ioDispatcher = testDispatcher,
            savedStateHandle = handle,
        )
        assertTrue(recreatedVm.pendingBackupShare.value)
        assertEquals(CsvReportType.TRANSACTIONS, recreatedVm.pendingCsvReportType.value)
    }

    @Test
    fun doubleTapExportBackupExecutesOnlyOnce() = runTest {
        val gate = CompletableDeferred<Unit>()
        var calls = 0
        val backupManager = mock<AppBackupManager>()
        val targetUri = mock<Uri>()
        whenever(contentResolver.openOutputStream(targetUri)).thenReturn(ByteArrayOutputStream())
        whenever(backupManager.exportEncryptedBackup(any(), any(), any())).thenAnswer {
            calls++
            kotlinx.coroutines.runBlocking { gate.await() }
            BackupExportSummary("backup.ofbackup", 5, 10L, 1, 1, "now")
        }

        val viewModel = SettingsViewModel(
            settingsRepository = repository,
            databaseExporter = databaseExporter,
            context = context,
            ioDispatcher = testDispatcher,
            appBackupManager = backupManager,
        )
        advanceUntilIdle()

        viewModel.exportEncryptedBackupToUri(targetUri, "pass", includeApiKey = false)
        assertTrue(viewModel.uiState.value.isExportingBackup)
        // Second call while busy is ignored synchronously
        viewModel.exportEncryptedBackupToUri(targetUri, "pass", includeApiKey = false)

        gate.complete(Unit)
        advanceUntilIdle()

        assertEquals(1, calls)
        assertFalse(viewModel.uiState.value.isExportingBackup)
    }

    @Test
    fun cancellationDuringExportDoesNotEmitErrorSnackbar() = runTest {
        val targetUri = mock<Uri>()
        whenever(contentResolver.openOutputStream(targetUri)).thenAnswer {
            throw CancellationException("cancelled")
        }

        val viewModel = SettingsViewModel(
            settingsRepository = repository,
            databaseExporter = databaseExporter,
            context = context,
            ioDispatcher = testDispatcher,
        )
        advanceUntilIdle()

        val events = mutableListOf<SettingsEvent>()
        val job = launch { viewModel.events.collect { events.add(it) } }

        viewModel.exportDatabaseToUri(targetUri)
        advanceUntilIdle()

        assertTrue(events.isEmpty())
        assertFalse(viewModel.uiState.value.isExporting)
        job.cancel()
    }

    @Test
    fun baseCurrencySelectionPersistsAndUpdatesUiState() = runTest {
        val baseCurrencyFlow = MutableStateFlow("INR")
        whenever(repository.baseCurrencyFlow).thenReturn(baseCurrencyFlow)
        val viewModel = SettingsViewModel(repository, databaseExporter, context, testDispatcher)
        advanceUntilIdle()

        assertEquals("INR", viewModel.uiState.value.baseCurrency)
        viewModel.onBaseCurrencySelected("USD")
        advanceUntilIdle()

        verify(repository).setBaseCurrency("USD")
        assertEquals("USD", viewModel.uiState.value.baseCurrency)
    }

    @Test
    fun themeModeShowValuesAndCompactModePersistToRepository() = runTest {
        val themeFlow = MutableStateFlow(ThemeMode.SYSTEM)
        val showValuesFlow = MutableStateFlow(true)
        val compactFlow = MutableStateFlow(false)
        whenever(repository.themeModeFlow).thenReturn(themeFlow)
        whenever(repository.showValuesFlow).thenReturn(showValuesFlow)
        whenever(repository.compactModeFlow).thenReturn(compactFlow)

        val viewModel = SettingsViewModel(repository, databaseExporter, context, testDispatcher)
        advanceUntilIdle()

        viewModel.onThemeModeSelected(ThemeMode.DARK)
        viewModel.onShowValuesChanged(false)
        viewModel.onCompactModeChanged(true)
        advanceUntilIdle()

        verify(repository).setThemeMode(ThemeMode.DARK)
        verify(repository).setShowValues(false)
        verify(repository).setCompactMode(true)
        assertEquals(ThemeMode.DARK, viewModel.uiState.value.themeMode)
        assertFalse(viewModel.uiState.value.showValues)
        assertTrue(viewModel.uiState.value.compactMode)
    }

    @Test
    fun grokProviderSelectionAndKeySavingInvokeRepositoryAndEmitEvents() = runTest {
        val providerFlow = MutableStateFlow(com.openfolio.core.data.remote.ai.AiProviderType.GEMINI)
        val grokKeyFlow = MutableStateFlow("")
        val grokModelFlow = MutableStateFlow(SettingsRepository.DEFAULT_GROK_MODEL_NAME)
        whenever(repository.aiProviderFlow).thenReturn(providerFlow)
        whenever(repository.grokApiKeyFlow).thenReturn(grokKeyFlow)
        whenever(repository.grokModelNameFlow).thenReturn(grokModelFlow)

        val viewModel = SettingsViewModel(repository, databaseExporter, context, testDispatcher)
        advanceUntilIdle()

        val events = mutableListOf<SettingsEvent>()
        val job = launch { viewModel.events.collect { events.add(it) } }

        viewModel.onAiProviderSelected(com.openfolio.core.data.remote.ai.AiProviderType.GROK)
        viewModel.onGrokApiKeyChange("xai-key-123")
        viewModel.onGrokModelNameChange("grok-4.7")
        viewModel.toggleGrokKeyVisibility()
        viewModel.saveGrokApiKey()
        advanceUntilIdle()

        verify(repository).setAiProviderType(com.openfolio.core.data.remote.ai.AiProviderType.GROK)
        verify(repository).setGrokApiKey("xai-key-123")
        verify(repository).setGrokModelName("grok-4.7")
        assertTrue(viewModel.uiState.value.isGrokKeyVisible)
        assertEquals(com.openfolio.core.data.remote.ai.AiProviderType.GROK, viewModel.uiState.value.aiProvider)
        assertTrue(events.any { it is SettingsEvent.ShowSnackbar && it.message.contains("Grok API key saved") })
        job.cancel()
    }

    @Test
    fun marketSyncControlsUpdateSettingsAndScheduleWorker() = runTest {
        val syncUseCase = mock<com.openfolio.core.domain.market.MarketPriceSyncUseCase>()
        val scheduler = mock<com.openfolio.core.worker.MarketPriceSyncScheduler>()
        whenever(syncUseCase.syncState).thenReturn(MutableStateFlow(com.openfolio.core.domain.market.MarketSyncState()))
        whenever(syncUseCase.syncPortfolioPrices(forceRefresh = true, targetAssetIds = null))
            .thenReturn(com.openfolio.core.domain.market.MarketSyncSummary(updatedCount = 3, statusMessage = "Updated 3 holdings"))

        val viewModel = SettingsViewModel(
            settingsRepository = repository,
            databaseExporter = databaseExporter,
            context = context,
            ioDispatcher = testDispatcher,
            marketPriceSyncUseCase = syncUseCase,
            marketPriceSyncScheduler = scheduler,
        )
        advanceUntilIdle()

        viewModel.onPriceSyncIntervalSelected(12)
        viewModel.onPriceSyncWifiOnlyChanged(true)
        viewModel.onAutoPriceSyncChanged(false)
        viewModel.syncAllMarketPricesNow()
        advanceUntilIdle()

        verify(repository).setPriceSyncIntervalHours(12)
        verify(repository).setPriceSyncWifiOnly(true)
        verify(repository).setAutoPriceSyncEnabled(false)
        verify(scheduler).cancelPeriodicSync()
        verify(syncUseCase).syncPortfolioPrices(forceRefresh = true, targetAssetIds = null)
    }

    @Test
    fun identifierResolutionWorkflowResolvesTogglesAndAppliesSelectedSuggestions() = runTest {
        val resolver = mock<com.openfolio.core.domain.market.ResolveAssetIdentifiersUseCase>()
        val syncUseCase = mock<com.openfolio.core.domain.market.MarketPriceSyncUseCase>()
        whenever(syncUseCase.syncState).thenReturn(MutableStateFlow(com.openfolio.core.domain.market.MarketSyncState()))

        val stockSuggestion = com.openfolio.core.domain.market.AssetIdentifierSuggestion(
            assetId = "a_stock",
            assetName = "Infosys Limited",
            assetClass = com.openfolio.core.data.local.entity.AssetClass.STOCK,
            currency = "INR",
            currentIdentifiers = com.openfolio.core.data.local.AssetIdentifiers(),
            suggestedTicker = "INFY",
            suggestedYahooSymbol = "INFY.NS",
            confidence = 92,
            sourceLabel = "Yahoo Search",
            isVerifiedOnline = true,
            verificationNote = "Live quote: 1910.25",
        )
        val mfSuggestion = com.openfolio.core.domain.market.AssetIdentifierSuggestion(
            assetId = "a_mf",
            assetName = "Parag Parikh Flexi Cap",
            assetClass = com.openfolio.core.data.local.entity.AssetClass.MUTUAL_FUND,
            currency = "INR",
            currentIdentifiers = com.openfolio.core.data.local.AssetIdentifiers(),
            suggestedAmfiSchemeCode = "122639",
            suggestedIsin = "INF879O01027",
            confidence = 65,
            sourceLabel = "Gemini AI",
            isVerifiedOnline = false,
            verificationNote = "Unverified",
        )
        val candidateEntity = com.openfolio.core.data.local.entity.AssetEntity(
            id = "a_stock",
            assetClass = com.openfolio.core.data.local.entity.AssetClass.STOCK,
            displayName = "Infosys Limited",
        )
        whenever(resolver.findCandidateAssets(includeUnquotedWithPartialId = true))
            .thenReturn(listOf(candidateEntity, candidateEntity.copy(id = "a_mf")))
            .thenReturn(listOf(candidateEntity.copy(id = "a_mf")))
        whenever(resolver.resolveIdentifiers(mode = com.openfolio.core.domain.market.IdentifierLookupMode.PUBLIC_CATALOG))
            .thenReturn(
                Result.success(
                    com.openfolio.core.domain.market.IdentifierResolutionResult(
                        suggestions = listOf(stockSuggestion, mfSuggestion),
                        scannedAssetCount = 2,
                        statusMessage = "Found 2 matches (1 verified live).",
                    ),
                ),
            )
        whenever(resolver.applySuggestions(listOf(stockSuggestion))).thenReturn(1)
        whenever(syncUseCase.syncPortfolioPrices(forceRefresh = true, targetAssetIds = setOf("a_stock")))
            .thenReturn(com.openfolio.core.domain.market.MarketSyncSummary(updatedCount = 1, statusMessage = "Updated 1 holding"))

        val viewModel = SettingsViewModel(
            settingsRepository = repository,
            databaseExporter = databaseExporter,
            context = context,
            ioDispatcher = testDispatcher,
            marketPriceSyncUseCase = syncUseCase,
            resolveAssetIdentifiersUseCase = resolver,
        )
        advanceUntilIdle()

        assertEquals(2, viewModel.uiState.value.candidateIdentifierAssetsCount)

        viewModel.resolveMissingIdentifiers(com.openfolio.core.domain.market.IdentifierLookupMode.PUBLIC_CATALOG)
        advanceUntilIdle()

        assertEquals(2, viewModel.uiState.value.identifierSuggestions.size)
        // Verified high-confidence match auto-selected; low-confidence unverified excluded by default
        assertEquals(setOf("a_stock"), viewModel.uiState.value.selectedSuggestionAssetIds)

        viewModel.toggleIdentifierSuggestionSelection("a_mf")
        assertEquals(setOf("a_stock", "a_mf"), viewModel.uiState.value.selectedSuggestionAssetIds)
        viewModel.toggleIdentifierSuggestionSelection("a_mf")
        assertEquals(setOf("a_stock"), viewModel.uiState.value.selectedSuggestionAssetIds)

        viewModel.applySelectedIdentifierSuggestions(syncPricesAfter = true)
        advanceUntilIdle()

        verify(resolver).applySuggestions(listOf(stockSuggestion))
        verify(syncUseCase).syncPortfolioPrices(forceRefresh = true, targetAssetIds = setOf("a_stock"))
        assertEquals(listOf(mfSuggestion), viewModel.uiState.value.identifierSuggestions)
        assertEquals(1, viewModel.uiState.value.candidateIdentifierAssetsCount)
        assertTrue(viewModel.uiState.value.identifierResolutionMessage?.contains("Updated 1 holding") == true)

        whenever(resolver.resolveIdentifiers(mode = com.openfolio.core.domain.market.IdentifierLookupMode.AI_ASSISTED))
            .thenReturn(Result.failure(IllegalStateException("Gemini key missing")))
        viewModel.resolveMissingIdentifiers(com.openfolio.core.domain.market.IdentifierLookupMode.AI_ASSISTED)
        advanceUntilIdle()
        assertEquals("Gemini key missing", viewModel.uiState.value.identifierResolutionError)
    }

    @Test
    fun candidateListSelectionManualIdentifierSaveAndAmfiSearchWorkTogether() = runTest {
        val resolver = mock<com.openfolio.core.domain.market.ResolveAssetIdentifiersUseCase>()
        val syncUseCase = mock<com.openfolio.core.domain.market.MarketPriceSyncUseCase>()
        whenever(syncUseCase.syncState).thenReturn(MutableStateFlow(com.openfolio.core.domain.market.MarketSyncState()))

        val stockEntity = com.openfolio.core.data.local.entity.AssetEntity(
            id = "a_stock",
            assetClass = com.openfolio.core.data.local.entity.AssetClass.STOCK,
            displayName = "Tata Motors",
        )
        val mfEntity = com.openfolio.core.data.local.entity.AssetEntity(
            id = "a_mf",
            assetClass = com.openfolio.core.data.local.entity.AssetClass.MUTUAL_FUND,
            displayName = "Parag Parikh Flexi Cap",
        )
        whenever(resolver.findCandidateAssets(includeUnquotedWithPartialId = true))
            .thenReturn(listOf(stockEntity, mfEntity))
            .thenReturn(listOf(mfEntity))
        whenever(resolver.resolveIdentifiers(mode = com.openfolio.core.domain.market.IdentifierLookupMode.PUBLIC_CATALOG, targetAssetIds = setOf("a_stock")))
            .thenReturn(
                Result.success(
                    com.openfolio.core.domain.market.IdentifierResolutionResult(
                        suggestions = emptyList(),
                        scannedAssetCount = 1,
                        statusMessage = "No additional identifiers found for 1 holding.",
                    ),
                ),
            )
        whenever(
            resolver.saveManualIdentifiers(
                assetId = "a_stock",
                isin = null,
                ticker = "TATAMOTORS",
                yahooSymbol = "TATAMOTORS.NS",
                amfiSchemeCode = null,
                coingeckoId = null,
            ),
        ).thenReturn(true)
        whenever(syncUseCase.syncPortfolioPrices(forceRefresh = true, targetAssetIds = setOf("a_stock")))
            .thenReturn(com.openfolio.core.domain.market.MarketSyncSummary(updatedCount = 1, statusMessage = "Updated 1 holding"))
        whenever(resolver.searchAmfiSchemes("Parag", 15)).thenReturn(
            listOf(
                com.openfolio.core.data.remote.market.AmfiSchemeQuote(
                    schemeCode = "122639",
                    isinPrimary = "INF879O01027",
                    isinReinvestment = null,
                    schemeName = "Parag Parikh Flexi Cap Fund Direct Growth",
                    nav = java.math.BigDecimal("88.50"),
                    navDate = java.time.LocalDate.of(2026, 12, 6),
                ),
            ),
        )

        val viewModel = SettingsViewModel(
            settingsRepository = repository,
            databaseExporter = databaseExporter,
            context = context,
            ioDispatcher = testDispatcher,
            marketPriceSyncUseCase = syncUseCase,
            resolveAssetIdentifiersUseCase = resolver,
        )
        advanceUntilIdle()

        assertEquals(2, viewModel.uiState.value.candidateIdentifierAssets.size)
        assertEquals(setOf("a_stock", "a_mf"), viewModel.uiState.value.selectedCandidateAssetIds)

        // Deselect MF and scan only stock
        viewModel.toggleCandidateAssetSelection("a_mf")
        assertEquals(setOf("a_stock"), viewModel.uiState.value.selectedCandidateAssetIds)

        viewModel.resolveMissingIdentifiers(com.openfolio.core.domain.market.IdentifierLookupMode.PUBLIC_CATALOG)
        advanceUntilIdle()
        assertEquals(setOf("a_stock"), viewModel.uiState.value.unresolvedCandidateAssetIds)

        // Search AMFI catalog and save manual identifier
        viewModel.searchAmfiSchemes("Parag")
        advanceUntilIdle()
        assertEquals("122639", viewModel.uiState.value.amfiSearchResults.single().schemeCode)

        viewModel.saveManualAssetIdentifier(
            assetId = "a_stock",
            isin = null,
            ticker = "TATAMOTORS",
            yahooSymbol = "TATAMOTORS.NS",
            amfiSchemeCode = null,
            coingeckoId = null,
            syncPriceAfter = true,
        )
        advanceUntilIdle()

        assertEquals(1, viewModel.uiState.value.candidateIdentifierAssetsCount)
        assertFalse("a_stock" in viewModel.uiState.value.unresolvedCandidateAssetIds)
        assertTrue(viewModel.uiState.value.identifierResolutionMessage?.contains("Updated 1 holding") == true)
    }

    @Test
    fun exportPdfReportToUriWritesPdfAndEmitsCompletionSnackbar() = runTest {
        val pdfExporter = mock<PdfReportExporter>()
        val destUri = mock<Uri>()
        val outStream = java.io.ByteArrayOutputStream()

        whenever(contentResolver.openOutputStream(destUri)).thenReturn(outStream)
        whenever(pdfExporter.getDefaultFileName(PdfReportType.CAPITAL_GAINS)).thenReturn("cg.pdf")
        whenever(pdfExporter.exportReport(org.mockito.kotlin.eq(PdfReportType.CAPITAL_GAINS), org.mockito.kotlin.any()))
            .thenReturn(
                PdfReportExportResult(
                    reportType = PdfReportType.CAPITAL_GAINS,
                    pageCount = 2,
                    rowCount = 5,
                    fileName = "cg.pdf",
                ),
            )

        val viewModel = SettingsViewModel(
            settingsRepository = repository,
            databaseExporter = databaseExporter,
            context = context,
            ioDispatcher = testDispatcher,
            pdfReportExporter = pdfExporter,
        )
        advanceUntilIdle()

        val events = mutableListOf<SettingsEvent>()
        val job = launch { viewModel.events.collect { events.add(it) } }
        viewModel.exportPdfReportToUri(PdfReportType.CAPITAL_GAINS, destUri)
        advanceUntilIdle()
        job.cancel()

        assertEquals("cg.pdf", viewModel.getDefaultPdfFileName(PdfReportType.CAPITAL_GAINS))
        assertTrue(events.any { it is SettingsEvent.ShowSnackbar && it.message.contains("2 pages") })
        assertEquals(null, viewModel.uiState.value.activePdfReportType)
    }

    @Test
    fun allowScreenshotsTogglePersistsAndUpdatesUiState() = runTest {
        val allowFlow = MutableStateFlow(false)
        whenever(repository.allowScreenshotsFlow).thenReturn(allowFlow)

        val viewModel = SettingsViewModel(repository, databaseExporter, context, testDispatcher)
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.allowScreenshots)
        viewModel.onAllowScreenshotsChanged(true)
        advanceUntilIdle()

        verify(repository).setAllowScreenshots(true)
        assertTrue(viewModel.uiState.value.allowScreenshots)
    }
}
