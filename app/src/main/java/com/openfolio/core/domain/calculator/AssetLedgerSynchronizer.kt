package com.openfolio.core.domain.calculator

import com.openfolio.core.data.local.dao.AssetDao
import com.openfolio.core.data.local.dao.AssetValuationDao
import com.openfolio.core.data.local.dao.LotDao
import com.openfolio.core.data.local.dao.TransactionDao
import com.openfolio.core.data.local.entity.AssetClass
import com.openfolio.core.data.local.entity.AssetEntity
import com.openfolio.core.data.local.entity.AssetStatus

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
            .filter { it.status != com.openfolio.core.data.local.entity.TransactionStatus.DRAFT }
        val valuations = assetValuationDao?.let {
            runCatching { it.getByAssetIdOnce(assetId) }.getOrDefault(emptyList())
        }.orEmpty()

        val result = FifoCostBasisCalculator.calculate(
            asset = asset,
            transactions = txns,
            valuations = valuations,
            allowSnapshotFallback = false,
        )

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
