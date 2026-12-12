package com.openfolio.core.domain.calculator

import com.openfolio.core.data.local.dao.AssetDao
import com.openfolio.core.data.local.dao.AssetValuationDao
import com.openfolio.core.data.local.dao.LotDao
import com.openfolio.core.data.local.dao.TransactionDao
import com.openfolio.core.data.local.entity.AssetClass
import com.openfolio.core.data.local.entity.AssetEntity
import com.openfolio.core.data.local.entity.AssetStatus
import com.openfolio.core.data.local.entity.TransactionStatus
import com.openfolio.finance.engine.PortfolioValuationEngine

/**
 * Shared ledger recalculation helper used by both [AssetRepositoryImpl] and [DocumentRepositoryImpl]
 * so asset aggregates and FIFO lots are always derived through `:finance-engine` identically.
 */
internal object AssetLedgerSynchronizer {

    suspend fun recalculateAndPersist(
        assetId: String,
        assetDao: AssetDao,
        transactionDao: TransactionDao,
        lotDao: LotDao?,
        assetValuationDao: AssetValuationDao? = null,
        preferUpdateAggregates: Boolean = false,
    ): RecalculationResult {
        val asset = assetDao.getById(assetId) ?: AssetEntity(
            id = assetId,
            assetClass = AssetClass.STOCK,
            displayName = assetId,
            status = AssetStatus.CLOSED,
        )
        val txns = transactionDao.getByAssetIdOnce(assetId)
            .filter { it.status != TransactionStatus.DRAFT }
        val valuations = assetValuationDao?.let {
            runCatching { it.getByAssetIdOnce(assetId) }.getOrDefault(emptyList())
        }.orEmpty()

        val hasTransferLinks = txns.any { !it.transferLinkId.isNullOrBlank() }
        val result = if (hasTransferLinks) {
            val allAssets = assetDao.getAllOnce().let { list ->
                if (list.any { it.id == assetId }) list else list + asset
            }
            val allTxnsByAsset = transactionDao.getAllOnce()
                .filter { it.status != TransactionStatus.DRAFT }
                .groupBy { it.assetId }
            val portfolio = PortfolioValuationEngine.evaluatePortfolio(
                assets = allAssets.map { it.toEngineAsset() },
                transactionsByAsset = allTxnsByAsset.mapValues { (_, list) -> list.map { it.toEngineTransaction() } },
                valuationsByAsset = mapOf(assetId to valuations.map { it.toEngineValuationPoint() }),
                includeAnalytics = false,
            )
            val summary = portfolio.assetSummaries[assetId]
            if (summary != null) {
                RecalculationResult(
                    assetId = asset.id,
                    totalQuantity = summary.totalQuantity,
                    totalInvested = summary.totalInvested,
                    averageCost = summary.averageCost,
                    realizedPnL = summary.realizedPnL,
                    status = summary.status.toAppStatus(),
                    lots = summary.lots.map { it.toLotEntity() },
                    unmatchedSellQuantity = summary.unmatchedSellQuantity,
                    hasUnknownCostBasis = summary.hasUnknownCostBasis,
                    summary = summary,
                )
            } else {
                FifoCostBasisCalculator.calculate(
                    asset = asset,
                    transactions = txns,
                    valuations = valuations,
                    allowSnapshotFallback = false,
                )
            }
        } else {
            FifoCostBasisCalculator.calculate(
                asset = asset,
                transactions = txns,
                valuations = valuations,
                allowSnapshotFallback = false,
            )
        }

        lotDao?.deleteByAssetId(assetId)
        if (result.lots.isNotEmpty()) {
            lotDao?.insertAll(result.lots)
        }

        val existing = assetDao.getById(assetId)
        if (preferUpdateAggregates) {
            assetDao.updateAggregates(
                assetId = assetId,
                qty = result.totalQuantity,
                invested = result.totalInvested,
                avgCost = result.averageCost,
                realizedPnL = result.realizedPnL,
                timestamp = System.currentTimeMillis(),
            )
            if (existing != null && existing.status != result.status) {
                assetDao.update(existing.copy(status = result.status))
            }
        } else if (existing != null) {
            val updated = existing.copy(
                totalQuantity = result.totalQuantity,
                totalInvested = result.totalInvested,
                averageCost = result.averageCost,
                realizedPnL = result.realizedPnL,
                status = result.status,
                updatedAt = System.currentTimeMillis(),
            )
            assetDao.update(updated)
        }
        return result
    }
}
