package com.openfolio.core.domain.model

import com.openfolio.core.data.local.DocumentVaultAuditResult
import com.openfolio.core.data.local.entity.AssetEntity
import com.openfolio.core.data.local.entity.DocumentEntity
import com.openfolio.core.data.local.entity.TransactionEntity
import java.math.BigDecimal

enum class SourceTrailOrigin {
    NET_WORTH,
    ASSET,
    TRANSACTION,
}

data class SourceTrailTransactionEntry(
    val transaction: TransactionEntity,
    val linkedDocument: DocumentEntity?,
    val auditResult: DocumentVaultAuditResult?,
    val effectivePage: Int?,
)

data class SourceTrailDocumentEntry(
    val document: DocumentEntity,
    val auditResult: DocumentVaultAuditResult?,
    val matchedPages: List<Int>,
    val linkedTransactionsCount: Int,
)

data class SourceTrailData(
    val origin: SourceTrailOrigin,
    val portfolioNetWorth: BigDecimal?,
    val portfolioCurrency: String = "INR",
    val asset: AssetEntity? = null,
    val focusedTransaction: TransactionEntity? = null,
    val focusedDocument: DocumentEntity? = null,
    val focusedAuditResult: DocumentVaultAuditResult? = null,
    val focusedPage: Int? = null,
    val recentTransactions: List<SourceTrailTransactionEntry> = emptyList(),
    val linkedDocuments: List<SourceTrailDocumentEntry> = emptyList(),
    val topAssets: List<AssetEntity> = emptyList(),
    val isManualOnly: Boolean = false,
    val summaryNote: String? = null,
)

sealed interface SourceTrailUiState {
    data object Loading : SourceTrailUiState
    data class Loaded(val data: SourceTrailData) : SourceTrailUiState
    data class Error(val message: String) : SourceTrailUiState
}
