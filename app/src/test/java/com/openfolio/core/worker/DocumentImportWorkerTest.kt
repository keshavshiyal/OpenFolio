package com.openfolio.core.worker

import android.content.Context
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.openfolio.core.data.local.PdfPasswordStore
import com.openfolio.core.domain.repository.DocumentRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

class DocumentImportWorkerTest {

    @Test
    fun doWorkRethrowsCancellationExceptionFromAiBatchInsteadOfReturningSuccess() = runTest {
        val context = mock<Context>()
        val workerParams = mock<WorkerParameters>()
        val repository = mock<DocumentRepository>()
        val passwordStore = PdfPasswordStore()

        whenever(workerParams.inputData).thenReturn(
            workDataOf(
                DocumentImportWorker.KEY_DOCUMENT_ID to "doc-1",
                DocumentImportWorker.KEY_MODE to DocumentImportWorker.MODE_LOCAL_EXTRACT,
                DocumentImportWorker.KEY_FILE_SIZE to 1024L,
            ),
        )
        whenever(
            repository.runLocalExtraction(
                documentId = any(),
                password = anyOrNull(),
                onProgress = anyOrNull(),
            ),
        ).thenReturn(Result.success(Unit))
        whenever(repository.hasGeminiApiKey()).thenReturn(true)
        whenever(
            repository.processNextAiBatch(
                documentId = any(),
                onProgress = anyOrNull(),
            ),
        ).thenAnswer { throw CancellationException("worker cancelled") }

        val worker = DocumentImportWorker(
            appContext = context,
            workerParams = workerParams,
            documentRepository = repository,
            pdfPasswordStore = passwordStore,
        )

        var caughtCancellation = false
        try {
            worker.doWork()
        } catch (_: CancellationException) {
            caughtCancellation = true
        }
        assertTrue(caughtCancellation)
    }
}
