package com.openfolio.feature.navigation

import android.content.Context
import android.net.Uri
import com.openfolio.core.data.local.DatabasePassphraseProviderTest.InMemorySharedPreferences
import com.openfolio.core.data.local.entity.AssetClass
import com.openfolio.core.data.local.entity.ColumnMappingEntity
import com.openfolio.core.data.local.entity.DocumentEntity
import com.openfolio.core.data.local.entity.DocumentStatus
import com.openfolio.core.data.local.entity.DraftTransactionEntity
import com.openfolio.core.data.remote.ai.AiCarryOverContext
import com.openfolio.core.data.repository.SettingsRepository
import com.openfolio.core.domain.repository.AiBatchProcessResult
import com.openfolio.core.domain.repository.DocumentRepository
import com.openfolio.core.domain.repository.DuplicateMatchInfo
import com.openfolio.core.domain.repository.SaveDraftTransactionsResult
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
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

@OptIn(ExperimentalCoroutinesApi::class)
class NavigationChromeViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val docsFlow = MutableStateFlow<List<DocumentEntity>>(emptyList())

    private fun testKey(): SecretKey =
        SecretKeySpec(ByteArray(32) { i -> (i + 1).toByte() }, "AES")

    private val fakeDocRepo = object : DocumentRepository {
        override fun getAllDocuments(): Flow<List<DocumentEntity>> = docsFlow
        override suspend fun getDocumentById(id: String): DocumentEntity? = null
        override fun observeDocumentById(id: String): Flow<DocumentEntity?> = flowOf(null)
        override fun getDraftTransactions(documentId: String): Flow<List<DraftTransactionEntity>> = flowOf(emptyList())
        override suspend fun insertDraftTransactionsIfEmpty(documentId: String, drafts: List<DraftTransactionEntity>) {}
        override suspend fun insertDraftTransaction(draft: DraftTransactionEntity) {}
        override suspend fun updateDraftTransaction(draft: DraftTransactionEntity) {}
        override suspend fun setDraftAccepted(draftId: String, accepted: Boolean) {}
        override suspend fun acceptHighConfidenceDrafts(documentId: String, minimumConfidence: Int) {}
        override suspend fun saveDraftTransactions(documentId: String, selectedDraftIds: Set<String>?): SaveDraftTransactionsResult =
            SaveDraftTransactionsResult(0, 0)
        override suspend fun findDuplicateDrafts(documentId: String): Map<String, DuplicateMatchInfo> = emptyMap()
        override suspend fun updateDocumentStatus(documentId: String, status: String) {}
        override suspend fun ingestFile(uri: Uri, context: Context): DocumentEntity = error("unused")
        override suspend fun ingestFile(uri: Uri, context: Context, assetClass: AssetClass): DocumentEntity = error("unused")
        override suspend fun processDocumentWithAi(documentId: String) {}
        override suspend fun unlockAndProcessPdf(documentId: String, password: String): Result<Unit> =
            Result.success(Unit)
        override suspend fun getStructuredFileHeaders(documentId: String, headerRow: Int): List<String> = emptyList()
        override suspend fun processStructuredDocument(documentId: String, mapping: ColumnMappingEntity) {}
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun pendingInboxCountCountsOnlyIncompleteDocumentsAndCompactModeTracksSetting() = runTest {
        val settingsRepo = SettingsRepository(
            securePrefs = InMemorySharedPreferences(),
            uiPrefs = InMemorySharedPreferences(),
            legacyFallbackPrefs = null,
            keyProvider = ::testKey,
            ioDispatcher = testDispatcher,
        )
        val viewModel = NavigationChromeViewModel(fakeDocRepo, settingsRepo)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.pendingInboxCount.collect {}
        }
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.compactMode.collect {}
        }

        docsFlow.value = listOf(
            DocumentEntity(
                id = "doc-1",
                fileName = "done.pdf",
                localPath = "/docs/1",
                fileHash = "h1",
                fileSize = 10L,
                importDate = 1L,
                status = DocumentStatus.COMPLETED.name,
            ),
            DocumentEntity(
                id = "doc-2",
                fileName = "review.pdf",
                localPath = "/docs/2",
                fileHash = "h2",
                fileSize = 10L,
                importDate = 2L,
                status = DocumentStatus.AI_COMPLETE.name,
            ),
            DocumentEntity(
                id = "doc-3",
                fileName = "failed.pdf",
                localPath = "/docs/3",
                fileHash = "h3",
                fileSize = 10L,
                importDate = 3L,
                status = DocumentStatus.FAILED.name,
            ),
        )
        advanceUntilIdle()
        assertEquals(2, viewModel.pendingInboxCount.value)
        assertFalse(viewModel.compactMode.value)

        settingsRepo.setCompactMode(true)
        advanceUntilIdle()
        assertTrue(viewModel.compactMode.value)
    }
}
