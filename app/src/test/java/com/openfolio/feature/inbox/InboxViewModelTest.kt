package com.openfolio.feature.inbox

import android.content.Context
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import com.openfolio.core.data.local.entity.AssetClass
import com.openfolio.core.data.local.entity.DocumentEntity
import com.openfolio.core.data.local.entity.DraftTransactionEntity
import com.openfolio.core.data.local.entity.ColumnMappingEntity
import com.openfolio.core.domain.repository.DocumentRepository
import com.openfolio.core.domain.repository.DuplicateMatchInfo
import com.openfolio.core.domain.repository.RollbackImportResult
import com.openfolio.core.domain.repository.SaveDraftTransactionsResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class InboxViewModelTest {
    private val pendingDocument = DocumentEntity(
        fileName = "statement.pdf",
        localPath = "/documents/statement.pdf",
        fileHash = "hash",
        fileSize = 100L,
        importDate = 1L,
    )
    private lateinit var viewModel: InboxViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        viewModel = InboxViewModel(FakeDocumentRepository(listOf(pendingDocument)))
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun exposesDocumentsFromRepository() {
        assertEquals(listOf(pendingDocument), viewModel.documents.value)
    }

    @Test
    fun rollbackImportUpdatesActionMessage() {
        viewModel.rollbackImport(pendingDocument.id)
        assertEquals(
            "Undid import: removed 4 transaction(s) and recalculated 2 asset(s).",
            viewModel.actionMessage.value,
        )
    }

    @Test
    fun rollbackImportWithRemoveFileDeletesDocumentAndUpdatesActionMessage() {
        val repo = FakeDocumentRepository(listOf(pendingDocument))
        val vm = InboxViewModel(repo)
        vm.rollbackImport(pendingDocument.id, removeFile = true)
        assertEquals(listOf(pendingDocument.id), repo.deletedDocumentIds)
        assertEquals(
            "Undid import and removed file: 4 transaction(s) removed and 2 asset(s) updated.",
            vm.actionMessage.value,
        )
    }

    @Test
    fun deleteDocumentInvokesRepositoryAndSetsMessage() {
        val repo = FakeDocumentRepository(listOf(pendingDocument))
        val vm = InboxViewModel(repo)
        vm.deleteDocument(pendingDocument.id)
        assertEquals(listOf(pendingDocument.id), repo.deletedDocumentIds)
        assertEquals("Removed document from Inbox.", vm.actionMessage.value)
    }

    private class FakeDocumentRepository(
        private val items: List<DocumentEntity>,
        private val throwOnRollback: Throwable? = null,
    ) : DocumentRepository {
        val deletedDocumentIds = mutableListOf<String>()
        override fun getAllDocuments(): Flow<List<DocumentEntity>> = flowOf(items)

        override suspend fun getDocumentById(id: String): DocumentEntity? =
            items.firstOrNull { it.id == id }

        override fun observeDocumentById(id: String): Flow<DocumentEntity?> =
            flowOf(items.firstOrNull { it.id == id })

        override fun getDraftTransactions(
            documentId: String,
        ): Flow<List<DraftTransactionEntity>> = flowOf(emptyList())

        override suspend fun insertDraftTransactionsIfEmpty(
            documentId: String,
            drafts: List<DraftTransactionEntity>,
        ) = Unit

        override suspend fun insertDraftTransaction(draft: DraftTransactionEntity) = Unit

        override suspend fun updateDraftTransaction(draft: DraftTransactionEntity) = Unit

        override suspend fun setDraftAccepted(draftId: String, accepted: Boolean) = Unit

        override suspend fun acceptHighConfidenceDrafts(
            documentId: String,
            minimumConfidence: Int,
        ) = Unit

        override suspend fun saveDraftTransactions(
            documentId: String,
            selectedDraftIds: Set<String>?,
        ): SaveDraftTransactionsResult = SaveDraftTransactionsResult(0, 0)

        override suspend fun findDuplicateDrafts(
            documentId: String,
        ): Map<String, DuplicateMatchInfo> = emptyMap()

        override suspend fun updateDocumentStatus(documentId: String, status: String) = Unit

        override suspend fun processDocumentWithAi(documentId: String) = Unit

        override suspend fun getStructuredFileHeaders(
            documentId: String,
            headerRowNumber: Int,
        ): List<String> = emptyList()

        override suspend fun processStructuredDocument(
            documentId: String,
            mapping: ColumnMappingEntity,
        ) = Unit

        override suspend fun ingestFile(uri: Uri, context: Context): DocumentEntity =
            error("Not used in this test")

        override suspend fun unlockAndProcessPdf(
            documentId: String,
            password: String,
        ): Result<Unit> = Result.success(Unit)

        override suspend fun rollbackDocumentImport(documentId: String): RollbackImportResult {
            throwOnRollback?.let { throw it }
            return RollbackImportResult(deletedTransactionCount = 4, recalculatedAssetCount = 2)
        }

        override suspend fun deleteDocument(documentId: String) {
            deletedDocumentIds.add(documentId)
        }
    }

    @Test
    fun restoresPendingAssetClassFromSavedStateHandle() {
        val handle = SavedStateHandle()
        val firstVm = InboxViewModel(FakeDocumentRepository(listOf(pendingDocument)), savedStateHandle = handle)
        firstVm.setPendingAssetClass(AssetClass.GOLD)

        val recreatedVm = InboxViewModel(FakeDocumentRepository(listOf(pendingDocument)), savedStateHandle = handle)
        assertEquals(AssetClass.GOLD, recreatedVm.pendingAssetClass.value)
    }

    @Test
    fun rollbackImportPropagatesCancellationWithoutSettingErrorMessage() {
        val cancellingVm = InboxViewModel(
            FakeDocumentRepository(
                items = listOf(pendingDocument),
                throwOnRollback = CancellationException("cancelled"),
            ),
        )
        cancellingVm.rollbackImport(pendingDocument.id)
        assertNull(cancellingVm.actionMessage.value)
    }
}
