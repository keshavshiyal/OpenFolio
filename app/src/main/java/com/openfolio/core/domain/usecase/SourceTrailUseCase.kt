package com.openfolio.core.domain.usecase

import com.openfolio.core.data.local.CryptographicVaultAuditor
import com.openfolio.core.data.local.DocumentVaultAuditResult
import com.openfolio.core.data.local.VaultAuditStatus
import com.openfolio.core.data.local.entity.AssetEntity
import com.openfolio.core.data.local.entity.DocumentEntity
import com.openfolio.core.data.local.entity.TransactionEntity
import com.openfolio.core.data.local.entity.TransactionStatus
import com.openfolio.core.domain.model.SourceTrailData
import com.openfolio.core.domain.model.SourceTrailDocumentEntry
import com.openfolio.core.domain.model.SourceTrailOrigin
import com.openfolio.core.domain.model.SourceTrailTransactionEntry
import com.openfolio.core.domain.repository.AssetRepository
import com.openfolio.core.domain.repository.DocumentRepository
import java.math.BigDecimal
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/**
 * Resolves full data-lineage source trails from Net Worth or Asset or Transaction down to the
 * encrypted source Document and performs live SHA-256 cryptographic verification via
 * [CryptographicVaultAuditor].
 */
@Singleton
class SourceTrailUseCase @Inject constructor(
    private val assetRepository: AssetRepository,
    private val documentRepository: DocumentRepository,
    private val vaultAuditor: CryptographicVaultAuditor,
) {
    suspend fun loadForTransactionId(
        transactionId: String,
        netWorth: BigDecimal? = null,
        currency: String = "INR",
    ): SourceTrailData? = withContext(Dispatchers.IO) {
        val tx = assetRepository.getTransactionByIdOnce(transactionId) ?: return@withContext null
        loadForTransaction(
            transaction = tx,
            asset = null,
            netWorth = netWorth,
            currency = currency,
        )
    }

    suspend fun loadForTransaction(
        transaction: TransactionEntity,
        asset: AssetEntity? = null,
        netWorth: BigDecimal? = null,
        currency: String = "INR",
    ): SourceTrailData = withContext(Dispatchers.IO) {
        val resolvedAsset = asset ?: assetRepository.getAssetByIdOnce(transaction.assetId)
        val docId = transaction.documentId?.takeIf { it.isNotBlank() }
        val focusedDoc = docId?.let { documentRepository.getDocumentById(it) }
        val focusedAudit = focusedDoc?.let { vaultAuditor.verifyDocument(it) }
        val assetDocs = assetRepository.getDocumentsForAsset(transaction.assetId).first()
        val assetTxns = assetRepository.getTransactionsForAssetOnce(transaction.assetId)
            .filter { it.status != TransactionStatus.DRAFT }

        val auditCache = mutableMapOf<String, DocumentVaultAuditResult>()
        if (focusedDoc != null && focusedAudit != null) {
            auditCache[focusedDoc.id] = focusedAudit
        }

        val docEntries = buildDocumentEntries(
            documents = (listOfNotNull(focusedDoc) + assetDocs).distinctBy { it.id }.take(8),
            transactions = assetTxns,
            auditCache = auditCache,
        )

        val resolvedPage = resolveEffectivePage(transaction.sourcePage, focusedDoc)
        val isManual = focusedDoc == null ||
            focusedDoc.id.startsWith("manual_") ||
            focusedAudit?.status == VaultAuditStatus.MANUAL_ENTRY

        val summary = when {
            isManual -> "Recorded via manual entry without an attached file in Vault."
            resolvedPage != null -> "Verified against ${focusedDoc?.fileName ?: "document"} (Page $resolvedPage)."
            else -> "Verified against ${focusedDoc?.fileName ?: "Vault document"}."
        }

        SourceTrailData(
            origin = SourceTrailOrigin.TRANSACTION,
            portfolioNetWorth = netWorth,
            portfolioCurrency = resolvedAsset?.currency ?: currency,
            asset = resolvedAsset,
            focusedTransaction = transaction,
            focusedDocument = focusedDoc,
            focusedAuditResult = focusedAudit,
            focusedPage = resolvedPage,
            linkedDocuments = docEntries,
            isManualOnly = isManual,
            summaryNote = summary,
        )
    }

    suspend fun loadForAsset(
        assetId: String,
        netWorth: BigDecimal? = null,
        currency: String = "INR",
    ): SourceTrailData = withContext(Dispatchers.IO) {
        val asset = assetRepository.getAssetByIdOnce(assetId)
        val transactions = assetRepository.getTransactionsForAssetOnce(assetId)
            .filter { it.status != TransactionStatus.DRAFT }
            .sortedWith(compareByDescending<TransactionEntity> { it.tradeDate }.thenByDescending { it.createdAt })
        val documents = assetRepository.getDocumentsForAsset(assetId).first()
            .sortedByDescending { it.importDate }

        val docById = documents.associateBy { it.id }.toMutableMap()
        val missingDocIds = transactions.mapNotNull { it.documentId?.takeIf(String::isNotBlank) }
            .distinct()
            .filterNot { docById.containsKey(it) }
        for (docId in missingDocIds.take(10)) {
            documentRepository.getDocumentById(docId)?.let { docById[it.id] = it }
        }

        val allDocs = docById.values
            .distinctBy { it.id }
            .sortedByDescending { it.importDate }
            .take(10)

        val auditCache = mutableMapOf<String, DocumentVaultAuditResult>()
        val docEntries = buildDocumentEntries(
            documents = allDocs,
            transactions = transactions,
            auditCache = auditCache,
        )

        val txEntries = transactions.take(8).map { tx ->
            val doc = tx.documentId?.let { docById[it] }
            val audit = doc?.let { getOrVerify(it, auditCache) }
            SourceTrailTransactionEntry(
                transaction = tx,
                linkedDocument = doc,
                auditResult = audit,
                effectivePage = resolveEffectivePage(tx.sourcePage, doc),
            )
        }

        val primaryTx = transactions.firstOrNull { !it.documentId.isNullOrBlank() && !it.documentId!!.startsWith("manual_") }
            ?: transactions.firstOrNull()
        val primaryDoc = primaryTx?.documentId?.let { docById[it] } ?: docEntries.firstOrNull()?.document
        val primaryAudit = primaryDoc?.let { auditCache[it.id] }
        val primaryPage = primaryTx?.let { resolveEffectivePage(it.sourcePage, primaryDoc) }
            ?: docEntries.firstOrNull()?.matchedPages?.firstOrNull()
            ?: resolveEffectivePage(null, primaryDoc)

        val isManual = allDocs.none { !it.id.startsWith("manual_") && it.localPath.isNotBlank() }

        SourceTrailData(
            origin = SourceTrailOrigin.ASSET,
            portfolioNetWorth = netWorth,
            portfolioCurrency = asset?.currency ?: currency,
            asset = asset,
            focusedTransaction = primaryTx,
            focusedDocument = primaryDoc,
            focusedAuditResult = primaryAudit,
            focusedPage = primaryPage,
            recentTransactions = txEntries,
            linkedDocuments = docEntries,
            isManualOnly = isManual,
            summaryNote = if (isManual) {
                "All transactions for this holding were entered manually."
            } else {
                "${docEntries.size} Vault document(s) verified across ${transactions.size} confirmed transaction(s)."
            },
        )
    }

    suspend fun loadForNetWorth(
        netWorth: BigDecimal,
        currency: String = "INR",
    ): SourceTrailData = withContext(Dispatchers.IO) {
        val topAssets = assetRepository.getAllAssets().first()
            .sortedByDescending { it.totalInvested }
            .take(5)
        val docs = documentRepository.getAllDocuments().first()
            .filter { !it.id.startsWith("manual_") && it.localPath.isNotBlank() }
            .sortedByDescending { it.importDate }
            .take(6)

        val auditCache = mutableMapOf<String, DocumentVaultAuditResult>()
        val docEntries = buildDocumentEntries(
            documents = docs,
            transactions = emptyList(),
            auditCache = auditCache,
        )

        val primaryDoc = docEntries.firstOrNull()?.document
        val primaryAudit = primaryDoc?.let { auditCache[it.id] }
        val primaryPage = resolveEffectivePage(null, primaryDoc)

        SourceTrailData(
            origin = SourceTrailOrigin.NET_WORTH,
            portfolioNetWorth = netWorth,
            portfolioCurrency = currency,
            focusedDocument = primaryDoc,
            focusedAuditResult = primaryAudit,
            focusedPage = primaryPage,
            linkedDocuments = docEntries,
            topAssets = topAssets,
            isManualOnly = docEntries.isEmpty(),
            summaryNote = if (docEntries.isEmpty()) {
                "Net worth is backed by manual ledger entries in your local encrypted vault."
            } else {
                "Portfolio Net Worth traces to ${topAssets.size} core holding(s) and ${docEntries.size} audited Vault document(s)."
            },
        )
    }

    private suspend fun buildDocumentEntries(
        documents: List<DocumentEntity>,
        transactions: List<TransactionEntity>,
        auditCache: MutableMap<String, DocumentVaultAuditResult>,
    ): List<SourceTrailDocumentEntry> {
        return documents.map { doc ->
            val audit = getOrVerify(doc, auditCache)
            val linkedTxns = transactions.filter { it.documentId == doc.id }
            val pages = linkedTxns.mapNotNull { it.sourcePage?.takeIf { p -> p > 0 } }
                .distinct()
                .sorted()
            SourceTrailDocumentEntry(
                document = doc,
                auditResult = audit,
                matchedPages = pages,
                linkedTransactionsCount = linkedTxns.size,
            )
        }
    }

    private suspend fun getOrVerify(
        document: DocumentEntity,
        cache: MutableMap<String, DocumentVaultAuditResult>,
    ): DocumentVaultAuditResult {
        return cache[document.id] ?: vaultAuditor.verifyDocument(document).also {
            cache[document.id] = it
        }
    }

    private fun resolveEffectivePage(sourcePage: Int?, document: DocumentEntity?): Int? {
        if (sourcePage != null && sourcePage > 0) return sourcePage
        if (document != null && !document.id.startsWith("manual_") && document.localPath.isNotBlank()) {
            return 1
        }
        return null
    }
}
