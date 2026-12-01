package com.openfolio.core.worker

import androidx.work.NetworkType
import org.junit.Assert.assertEquals
import org.junit.Test

class DocumentImportSchedulerTest {

    @Test
    fun localExtractDoesNotRequireNetworkConstraint() {
        val request = WorkManagerDocumentImportScheduler.buildImportWorkRequest(
            documentId = "doc-local",
            mode = DocumentImportWorker.MODE_LOCAL_EXTRACT,
            fileSize = 1024L,
        )

        assertEquals(NetworkType.NOT_REQUIRED, request.workSpec.constraints.requiredNetworkType)
    }

    @Test
    fun aiModesRequireConnectedNetworkConstraint() {
        val aiModes = listOf(
            DocumentImportWorker.MODE_AI_EXTRACT,
            DocumentImportWorker.MODE_AI_BATCH,
            DocumentImportWorker.MODE_AI_AUTO,
        )

        aiModes.forEach { mode ->
            val request = WorkManagerDocumentImportScheduler.buildImportWorkRequest(
                documentId = "doc-$mode",
                mode = mode,
                fileSize = 2048L,
            )
            assertEquals(
                "Expected CONNECTED constraint for mode=$mode",
                NetworkType.CONNECTED,
                request.workSpec.constraints.requiredNetworkType,
            )
        }
    }
}
