package com.openfolio.core.domain.usecase

import android.content.Context
import android.net.Uri
import com.openfolio.core.data.local.entity.AssetClass
import com.openfolio.core.data.local.entity.DocumentEntity
import com.openfolio.core.domain.repository.DocumentRepository
import com.openfolio.core.domain.repository.DuplicateDocumentException
import com.openfolio.core.utils.runSuspendCatching
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Shared use case for ingesting local statement files across screens without ViewModel coupling.
 */
@Singleton
class DocumentIngestionUseCase @Inject constructor(
    @ApplicationContext private val context: Context,
    private val documentRepository: DocumentRepository,
) {
    suspend operator fun invoke(
        uri: Uri,
        assetClass: AssetClass,
    ): Result<DocumentEntity> = runSuspendCatching {
        documentRepository.ingestFile(uri, context, assetClass)
    }

    companion object {
        fun mapFailureMessage(throwable: Throwable): String = when (throwable) {
            is DuplicateDocumentException -> "File already imported"
            else -> throwable.message ?: "Failed to read file"
        }
    }
}
