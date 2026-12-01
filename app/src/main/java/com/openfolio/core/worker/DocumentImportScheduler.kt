package com.openfolio.core.worker

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

interface DocumentImportScheduler {
    fun enqueueLocalExtract(documentId: String, fileSize: Long = 0L)

    fun enqueueAiExtract(documentId: String, fileSize: Long = 0L)

    fun enqueueAiBatch(documentId: String, fileSize: Long = 0L) {}

    fun enqueueAiAutoProcess(documentId: String, fileSize: Long = 0L) {}

    fun cancelImportWork(documentId: String) {}

    suspend fun isImportWorkActive(documentId: String): Boolean
}

@Singleton
class WorkManagerDocumentImportScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
) : DocumentImportScheduler {

    override fun enqueueLocalExtract(documentId: String, fileSize: Long) {
        enqueue(
            documentId = documentId,
            mode = DocumentImportWorker.MODE_LOCAL_EXTRACT,
            fileSize = fileSize,
        )
    }

    override fun enqueueAiExtract(documentId: String, fileSize: Long) {
        enqueue(
            documentId = documentId,
            mode = DocumentImportWorker.MODE_AI_EXTRACT,
            fileSize = fileSize,
        )
    }

    override fun enqueueAiBatch(documentId: String, fileSize: Long) {
        enqueue(
            documentId = documentId,
            mode = DocumentImportWorker.MODE_AI_BATCH,
            fileSize = fileSize,
        )
    }

    override fun enqueueAiAutoProcess(documentId: String, fileSize: Long) {
        enqueue(
            documentId = documentId,
            mode = DocumentImportWorker.MODE_AI_AUTO,
            fileSize = fileSize,
        )
    }

    override fun cancelImportWork(documentId: String) {
        runCatching {
            WorkManager.getInstance(context).cancelUniqueWork(uniqueWorkName(documentId))
        }
    }

    override suspend fun isImportWorkActive(documentId: String): Boolean = withContext(Dispatchers.IO) {
        com.openfolio.core.utils.runSuspendCatching {
            val future = WorkManager.getInstance(context)
                .getWorkInfosForUniqueWork(uniqueWorkName(documentId))
            val workInfos = kotlinx.coroutines.suspendCancellableCoroutine<List<androidx.work.WorkInfo>> { continuation ->
                future.addListener(
                    {
                        try {
                            continuation.resumeWith(Result.success(future.get()))
                        } catch (t: Throwable) {
                            if (t is java.util.concurrent.CancellationException || t is kotlinx.coroutines.CancellationException) {
                                continuation.cancel(t)
                            } else {
                                continuation.resumeWith(Result.failure(t))
                            }
                        }
                    },
                    java.util.concurrent.Executor { runnable -> runnable.run() },
                )
                continuation.invokeOnCancellation {
                    future.cancel(false)
                }
            }
            workInfos.any { !it.state.isFinished }
        }.getOrDefault(false)
    }

    private fun enqueue(documentId: String, mode: String, fileSize: Long) {
        val request = buildImportWorkRequest(
            documentId = documentId,
            mode = mode,
            fileSize = fileSize,
        )

        WorkManager.getInstance(context).enqueueUniqueWork(
            uniqueWorkName(documentId),
            ExistingWorkPolicy.APPEND_OR_REPLACE,
            request,
        )
    }

    companion object {
        const val TAG_IMPORT_WORK = "openfolio_import"
        fun uniqueWorkName(documentId: String): String = "openfolio_import_$documentId"

        internal fun buildImportWorkRequest(
            documentId: String,
            mode: String,
            fileSize: Long,
        ): OneTimeWorkRequest {
            val requiresNetwork = mode in AI_NETWORK_MODES
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(
                    if (requiresNetwork) NetworkType.CONNECTED else NetworkType.NOT_REQUIRED,
                )
                .build()
            return OneTimeWorkRequestBuilder<DocumentImportWorker>()
                .setInputData(
                    workDataOf(
                        DocumentImportWorker.KEY_DOCUMENT_ID to documentId,
                        DocumentImportWorker.KEY_MODE to mode,
                        DocumentImportWorker.KEY_FILE_SIZE to fileSize,
                    ),
                )
                .setConstraints(constraints)
                .addTag(TAG_IMPORT_WORK)
                .addTag(uniqueWorkName(documentId))
                .build()
        }

        private val AI_NETWORK_MODES = setOf(
            DocumentImportWorker.MODE_AI_EXTRACT,
            DocumentImportWorker.MODE_AI_BATCH,
            DocumentImportWorker.MODE_AI_AUTO,
        )
    }
}
