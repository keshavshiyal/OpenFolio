package com.openfolio.core.domain.calculator

import com.openfolio.core.data.local.entity.AssetClass
import com.openfolio.core.data.local.entity.AssetEntity
import com.openfolio.core.data.local.entity.AssetStatus
import com.openfolio.core.data.local.entity.AssetValuationEntity
import com.openfolio.core.data.local.entity.LotEntity
import com.openfolio.core.data.local.entity.TransactionEntity
import com.openfolio.core.data.local.entity.TransactionType
import com.openfolio.finance.engine.PortfolioValuationEngine
import com.openfolio.finance.model.AssetValuationSummary
import java.math.BigDecimal
import java.time.LocalDate
import java.util.NavigableMap

data class RecalculationResult(
    val assetId: String,
    val totalQuantity: BigDecimal,
    val totalInvested: BigDecimal,
    val averageCost: BigDecimal,
    val realizedPnL: BigDecimal,
    val status: AssetStatus,
    val lots: List<LotEntity>,
    val unmatchedSellQuantity: BigDecimal = BigDecimal.ZERO,
    val hasUnknownCostBasis: Boolean = false,
    val summary: AssetValuationSummary? = null,
)

data class TransactionGainResult(
    val gainsByTransactionId: Map<String, BigDecimal>,
    val unmatchedSellTransactionIds: Set<String> = emptySet(),
    val selfTransferTransactionIds: Set<String> = emptySet(),
)

/**
 * Adapter over `:finance-engine` [PortfolioValuationEngine] for Room entities and legacy callers.
 */
object FifoCostBasisCalculator {

    fun calculate(
        asset: AssetEntity,
        transactions: List<TransactionEntity>,
        valuations: List<AssetValuationEntity> = emptyList(),
        asOfDate: LocalDate = LocalDate.now(),
        fxRateToBase: BigDecimal? = null,
        allowSnapshotFallback: Boolean = true,
        historicalFxRates: Map<String, NavigableMap<LocalDate, BigDecimal>> = emptyMap(),
    ): RecalculationResult {
        val activeTransactions = transactions.filter {
            it.status != com.openfolio.core.data.local.entity.TransactionStatus.DRAFT
        }
        val effectiveAsset = if (activeTransactions.isEmpty() && !allowSnapshotFallback) {
            asset.copy(
                totalQuantity = BigDecimal.ZERO,
                totalInvested = BigDecimal.ZERO,
                averageCost = BigDecimal.ZERO,
                realizedPnL = BigDecimal.ZERO,
                status = AssetStatus.CLOSED,
            )
        } else {
            asset
        }
        val summary = PortfolioValuationEngine.evaluateAsset(
            asset = effectiveAsset.toEngineAsset(),
            transactions = activeTransactions.map { it.toEngineTransaction() },
            valuations = valuations.map { it.toEngineValuationPoint() },
            asOfDate = asOfDate,
            fxRateToBase = fxRateToBase,
            historicalFxRates = historicalFxRates,
        )
        return RecalculationResult(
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
    }

    fun calculate(
        assetId: String,
        transactions: List<TransactionEntity>,
    ): RecalculationResult {
        if (transactions.isEmpty()) {
            return RecalculationResult(
                assetId = assetId,
                totalQuantity = BigDecimal.ZERO,
                totalInvested = BigDecimal.ZERO,
                averageCost = BigDecimal.ZERO,
                realizedPnL = BigDecimal.ZERO,
                status = AssetStatus.CLOSED,
                lots = emptyList(),
            )
        }
        val syntheticAsset = AssetEntity(
            id = assetId,
            assetClass = AssetClass.STOCK,
            displayName = assetId,
        )
        return calculate(syntheticAsset, transactions)
    }

    fun calculateTransactionGainsDetailed(
        transactions: List<TransactionEntity>,
        assetsById: Map<String, AssetEntity> = emptyMap(),
        historicalFxRates: Map<String, NavigableMap<LocalDate, BigDecimal>> = emptyMap(),
    ): TransactionGainResult {
        val activeTxns = transactions.filter {
            it.status != com.openfolio.core.data.local.entity.TransactionStatus.DRAFT
        }
        if (activeTxns.isEmpty()) {
            return TransactionGainResult(emptyMap(), emptySet(), emptySet())
        }
        val gains = mutableMapOf<String, BigDecimal>()
        val unmatched = mutableSetOf<String>()
        val selfTransfers = mutableSetOf<String>()

        val hasCrossAssetTransfers = activeTxns.any { !it.transferLinkId.isNullOrBlank() }
        if (hasCrossAssetTransfers) {
            val grouped = activeTxns.groupBy { it.assetId }
            val engineAssets = grouped.keys.map { assetId ->
                (assetsById[assetId] ?: AssetEntity(
                    id = assetId,
                    assetClass = AssetClass.STOCK,
                    displayName = assetId,
                )).toEngineAsset()
            }
            val portfolio = PortfolioValuationEngine.evaluatePortfolio(
                assets = engineAssets,
                transactionsByAsset = grouped.mapValues { (_, list) -> list.map { it.toEngineTransaction() } },
                includeAnalytics = false,
                historicalFxRates = historicalFxRates,
            )
            for ((assetId, assetTxns) in grouped) {
                val summary = portfolio.assetSummaries[assetId] ?: continue
                for ((txnId, detail) in summary.transactionGains) {
                    gains[txnId] = detail.realizedGain
                    if (detail.hasUnknownCostBasis) unmatched.add(txnId)
                    if (detail.isSelfTransfer) selfTransfers.add(txnId)
                }
                if (summary.transactionGains.isEmpty()) {
                    for (tx in assetTxns) {
                        if (tx.type == TransactionType.SELL && summary.realizedPnL.compareTo(BigDecimal.ZERO) != 0) {
                            gains[tx.id] = summary.realizedPnL
                        }
                    }
                }
            }
            return TransactionGainResult(gains, unmatched, selfTransfers)
        }

        for ((assetId, assetTxns) in activeTxns.groupBy { it.assetId }) {
            val asset = assetsById[assetId] ?: AssetEntity(
                id = assetId,
                assetClass = AssetClass.STOCK,
                displayName = assetId,
            )
            val summary = PortfolioValuationEngine.evaluateAsset(
                asset = asset.toEngineAsset(),
                transactions = assetTxns.map { it.toEngineTransaction() },
                historicalFxRates = historicalFxRates,
            )
            for ((txnId, detail) in summary.transactionGains) {
                gains[txnId] = detail.realizedGain
                if (detail.hasUnknownCostBasis) unmatched.add(txnId)
                if (detail.isSelfTransfer) selfTransfers.add(txnId)
            }
            // Balance-ledger / Fixed-income / Real-estate / Depreciation sell transactions fallback
            if (summary.transactionGains.isEmpty()) {
                for (tx in assetTxns) {
                    if (tx.type == TransactionType.SELL && summary.realizedPnL.compareTo(BigDecimal.ZERO) != 0) {
                        gains[tx.id] = summary.realizedPnL
                    }
                }
            }
        }
        return TransactionGainResult(
            gainsByTransactionId = gains,
            unmatchedSellTransactionIds = unmatched,
            selfTransferTransactionIds = selfTransfers,
        )
    }

    fun calculateTransactionGains(
        transactions: List<TransactionEntity>,
    ): Map<String, BigDecimal> = calculateTransactionGainsDetailed(transactions).gainsByTransactionId
}
