package com.openfolio.core.domain.usecase

import com.openfolio.core.data.local.dao.AssetDao
import com.openfolio.core.data.local.dao.DailyNetWorthDelta
import com.openfolio.core.data.local.dao.TransactionDao
import com.openfolio.core.data.local.entity.AssetClass
import com.openfolio.core.data.local.entity.AssetStatus
import com.openfolio.core.data.local.entity.TransactionType
import com.openfolio.core.domain.model.DashboardAllocation
import com.openfolio.core.domain.model.DashboardData
import com.openfolio.core.domain.model.RecentTransactionSummary
import java.math.BigDecimal
import java.math.RoundingMode
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

class GetDashboardDataUseCase @Inject constructor(
    private val transactionDao: TransactionDao,
    private val assetDao: AssetDao? = null,
) {
    operator fun invoke(): Flow<DashboardData> {
        val assetAmountsFlow = transactionDao.getTotalAssetAmountsFlow().map { amounts ->
            amounts.fold(BigDecimal.ZERO) { acc, value -> acc.add(value) }
        }
        val liabilities = transactionDao.getTotalLiabilityAmountsFlow().map { amounts ->
            amounts.fold(BigDecimal.ZERO) { acc, value -> acc.add(value) }
        }
        val totalCountFlow = transactionDao.getTotalTransactionCount()
        val recentTxnsFlow = transactionDao.getRecentTransactions(5)
        val allocationEntriesFlow = transactionDao.getAllocationEntriesFlow()
        val deltaEntriesFlow = transactionDao.getDailyDeltaEntriesFlow()
        val assetEntitiesFlow = assetDao?.getAll() ?: flowOf(emptyList())

        return combine(
            combine(assetAmountsFlow, liabilities, totalCountFlow) { a, l, c -> Triple(a, l, c) },
            recentTxnsFlow,
            allocationEntriesFlow,
            deltaEntriesFlow,
            assetEntitiesFlow,
        ) { (fallbackAssetTotal, totalLiabilities, totalCount), recentTransactions, allocationEntries, deltaEntries, assetEntities ->
            val totalAssets = if (assetDao != null) {
                val activeHoldingsValuation = assetEntities
                    .filter { it.status == AssetStatus.ACTIVE }
                    .fold(BigDecimal.ZERO) { acc, asset ->
                        val marketOrCost = asset.currentPrice
                            ?.takeIf { it > BigDecimal.ZERO && asset.totalQuantity > BigDecimal.ZERO }
                            ?.multiply(asset.totalQuantity)
                            ?.setScale(2, RoundingMode.HALF_UP)
                            ?: asset.totalInvested
                        acc.add(marketOrCost)
                    }
                val totalRealizedPnL = assetEntities.fold(BigDecimal.ZERO) { acc, asset ->
                    acc.add(asset.realizedPnL)
                }
                activeHoldingsValuation.add(totalRealizedPnL).max(BigDecimal.ZERO)
            } else {
                fallbackAssetTotal
            }
            val netWorth = totalAssets.subtract(totalLiabilities)
            val assetsById = assetEntities.associateBy { it.id }

            val recentActivityItems = recentTransactions.map { txn ->
                val displayName = assetsById[txn.assetId]?.displayName
                    ?: formatAssetIdNicely(txn.assetId)
                RecentTransactionSummary(
                    transaction = txn,
                    assetDisplayName = displayName,
                )
            }

            val allocationsByClass = allocationEntries
                .groupBy { it.assetClass }
                .mapNotNull { (assetClass, entries) ->
                    val sum = entries.fold(BigDecimal.ZERO) { acc, entry -> acc.add(entry.grossAmount) }
                    if (sum > BigDecimal.ZERO) assetClass to sum else null
                }
                .sortedByDescending { it.second }

            val totalAllocAmount = allocationsByClass.fold(BigDecimal.ZERO) { acc, (_, sum) -> acc.add(sum) }
            val hundred = BigDecimal("100")
            val allocations = if (totalAllocAmount > BigDecimal.ZERO) {
                allocationsByClass.map { (assetClass, sum) ->
                    val pct = sum.multiply(hundred)
                        .divide(totalAllocAmount, 0, RoundingMode.HALF_UP)
                        .toInt()
                    DashboardAllocation(
                        label = assetClass.toDisplayName(),
                        percentage = pct,
                    )
                }.filter { it.percentage > 0 }
            } else {
                emptyList()
            }

            val dailyDeltas = deltaEntries
                .groupBy { it.tradeDate }
                .toSortedMap()
                .map { (tradeDate, entries) ->
                    val delta = entries.fold(BigDecimal.ZERO) { acc, entry ->
                        val signed = when (entry.type) {
                            TransactionType.BUY,
                            TransactionType.TRANSFER_IN,
                            TransactionType.INTEREST,
                            TransactionType.DIVIDEND,
                            TransactionType.BONUS,
                            -> entry.grossAmount
                            TransactionType.SELL,
                            TransactionType.TRANSFER_OUT,
                            TransactionType.FEE,
                            TransactionType.TAX,
                            TransactionType.CHARGE,
                            -> entry.grossAmount.negate()
                            else -> BigDecimal.ZERO
                        }
                        acc.add(signed)
                    }
                    DailyNetWorthDelta(tradeDate = tradeDate, delta = delta)
                }

            DashboardData(
                netWorth = netWorth,
                totalAssets = totalAssets,
                totalLiabilities = totalLiabilities,
                recentTransactions = recentTransactions,
                recentActivityItems = recentActivityItems,
                allocations = allocations,
                totalTransactions = totalCount,
                dailyDeltas = dailyDeltas,
            )
        }
    }

    private fun formatAssetIdNicely(assetId: String): String {
        if (assetId.isBlank()) return assetId
        return assetId
            .replace('_', ' ')
            .split(' ')
            .filter { it.isNotBlank() }
            .joinToString(" ") { word ->
                word.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
            }
    }

    private fun AssetClass.toDisplayName(): String = when (this) {
        AssetClass.STOCK -> "Equity"
        AssetClass.MUTUAL_FUND -> "Mutual funds"
        AssetClass.BOND -> "Bonds"
        AssetClass.SGB -> "SGB"
        AssetClass.FD -> "Fixed deposits"
        AssetClass.HOUSE, AssetClass.LAND -> "Real estate"
        AssetClass.VEHICLE -> "Vehicles"
        AssetClass.CRYPTO -> "Crypto"
        AssetClass.GOLD -> "Gold"
        AssetClass.CASH -> "Cash"
        AssetClass.OTHER -> "Other"
    }
}
