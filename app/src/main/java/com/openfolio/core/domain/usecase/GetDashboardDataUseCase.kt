package com.openfolio.core.domain.usecase

import com.openfolio.core.data.local.dao.AssetDao
import com.openfolio.core.data.local.dao.AssetValuationDao
import com.openfolio.core.data.local.dao.DailyDeltaEntryRow
import com.openfolio.core.data.local.dao.DailyNetWorthDelta
import com.openfolio.core.data.local.dao.FxRateDao
import com.openfolio.core.data.local.dao.TransactionDao
import com.openfolio.core.data.local.entity.AssetClass
import com.openfolio.core.data.local.entity.TransactionType
import com.openfolio.core.data.repository.SettingsRepository
import com.openfolio.core.domain.calculator.buildFxRateMap
import com.openfolio.core.domain.calculator.buildHistoricalFxRateMap
import com.openfolio.core.domain.calculator.toEngineAsset
import com.openfolio.core.domain.calculator.toEngineAssetClass
import com.openfolio.core.domain.calculator.toEngineTransaction
import com.openfolio.core.domain.calculator.toEngineValuationPoint
import com.openfolio.core.domain.model.DashboardAllocation
import com.openfolio.core.domain.model.DashboardData
import com.openfolio.core.domain.model.RecentTransactionSummary
import com.openfolio.finance.engine.PortfolioValuationEngine
import java.math.BigDecimal
import java.math.RoundingMode
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

class GetDashboardDataUseCase @Inject constructor(
    private val transactionDao: TransactionDao,
    private val assetDao: AssetDao? = null,
    private val assetValuationDao: AssetValuationDao? = null,
    private val fxRateDao: FxRateDao? = null,
    private val settingsRepository: SettingsRepository? = null,
) {
    operator fun invoke(): Flow<DashboardData> {
        val totalCountFlow = transactionDao.getTotalTransactionCount().distinctUntilChanged()
        val recentTxnsFlow = transactionDao.getRecentTransactions(5).distinctUntilChanged()

        if (assetDao == null) {
            val deltaEntriesFlow = transactionDao.getDailyDeltaEntriesFlow().distinctUntilChanged()
            val assetAmountsFlow = transactionDao.getTotalAssetAmountsFlow().map { amounts ->
                amounts.fold(BigDecimal.ZERO) { acc, value -> acc.add(value) }
            }
            val liabilitiesFlow = transactionDao.getTotalLiabilityAmountsFlow().map { amounts ->
                amounts.fold(BigDecimal.ZERO) { acc, value -> acc.add(value) }
            }
            val allocationEntriesFlow = transactionDao.getAllocationEntriesFlow()

            return combine(
                combine(assetAmountsFlow, liabilitiesFlow, totalCountFlow) { a, l, c -> Triple(a, l, c) },
                recentTxnsFlow,
                allocationEntriesFlow,
                deltaEntriesFlow,
            ) { (fallbackAssetTotal, totalLiabilities, totalCount), recentTransactions, allocationEntries, deltaEntries ->
                val netWorth = fallbackAssetTotal.subtract(totalLiabilities)
                val recentActivityItems = recentTransactions.map { txn ->
                    RecentTransactionSummary(
                        transaction = txn,
                        assetDisplayName = formatAssetIdNicely(txn.assetId),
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
                        val pct = sum.multiply(hundred).divide(totalAllocAmount, 0, RoundingMode.HALF_UP).toInt()
                        DashboardAllocation(
                            label = assetClass.toDisplayName(),
                            percentage = pct,
                            amountBase = sum,
                        )
                    }.filter { it.percentage > 0 }
                } else {
                    emptyList()
                }
                DashboardData(
                    netWorth = netWorth,
                    totalAssets = fallbackAssetTotal,
                    totalLiabilities = totalLiabilities,
                    recentTransactions = recentTransactions,
                    recentActivityItems = recentActivityItems,
                    allocations = allocations,
                    totalTransactions = totalCount,
                    dailyDeltas = buildDailyDeltas(deltaEntries),
                )
            }
        }

        val assetEntitiesFlow = assetDao.getAll()
        val allTransactionsFlow = transactionDao.getAll()
        val valuationsFlow = assetValuationDao?.getAll() ?: flowOf(emptyList())
        val fxRatesFlow = fxRateDao?.getAll() ?: flowOf(emptyList())
        val baseCurrencyFlow = settingsRepository?.baseCurrencyFlow ?: flowOf("INR")

        val engineInputsFlow = combine(
            assetEntitiesFlow.distinctUntilChanged(),
            allTransactionsFlow.distinctUntilChanged(),
            valuationsFlow.distinctUntilChanged(),
            fxRatesFlow.distinctUntilChanged(),
            baseCurrencyFlow.distinctUntilChanged(),
        ) { assets, allTxns, valuations, fxRates, baseCurrency ->
            EngineInputBundle(assets, allTxns, valuations, fxRates, baseCurrency)
        }.distinctUntilChanged()

        return combine(
            engineInputsFlow,
            totalCountFlow,
            recentTxnsFlow,
        ) { bundle, totalCount, recentTransactions ->
            val engineAssets = bundle.assets.map { it.toEngineAsset() }
            val engineTxnsByAsset = bundle.allTxns
                .filter { it.status != com.openfolio.core.data.local.entity.TransactionStatus.DRAFT }
                .map { it.toEngineTransaction() }
                .groupBy { it.assetId }
            val engineValuationsByAsset = bundle.valuations
                .map { it.toEngineValuationPoint() }
                .groupBy { it.assetId }
            val fxMap = bundle.fxRates.buildFxRateMap(bundle.baseCurrency)
            val historicalFxMap = bundle.fxRates.buildHistoricalFxRateMap(bundle.baseCurrency)

            val summary = PortfolioValuationEngine.evaluatePortfolio(
                assets = engineAssets,
                transactionsByAsset = engineTxnsByAsset,
                valuationsByAsset = engineValuationsByAsset,
                fxRatesToBase = fxMap,
                baseCurrency = bundle.baseCurrency,
                historicalFxRates = historicalFxMap,
            )

            val assetsById = bundle.assets.associateBy { it.id }
            val recentActivityItems = recentTransactions.map { txn ->
                val displayName = assetsById[txn.assetId]?.displayName
                    ?: formatAssetIdNicely(txn.assetId)
                RecentTransactionSummary(
                    transaction = txn,
                    assetDisplayName = displayName,
                )
            }

            val allocations = summary.allocations.map { slice ->
                DashboardAllocation(
                    label = slice.label,
                    percentage = slice.percentage,
                    amountBase = slice.amountBase,
                )
            }

            DashboardData(
                netWorth = summary.netWorth,
                totalAssets = summary.totalAssets,
                totalLiabilities = summary.totalLiabilities,
                recentTransactions = recentTransactions,
                recentActivityItems = recentActivityItems,
                allocations = allocations,
                totalTransactions = totalCount,
                dailyDeltas = emptyList(),
                baseCurrency = summary.baseCurrency,
                totalInvested = summary.totalInvested,
                totalUnrealizedPnL = summary.totalUnrealizedPnL,
                totalUnrealizedPnLPercent = summary.totalUnrealizedPnLPercent,
                totalRealizedPnL = summary.totalRealizedPnL,
                totalIncome = summary.totalIncome,
                totalCharges = summary.totalCharges,
                netTotalReturn = summary.netTotalReturn,
                dayChangeAmount = summary.dayChangeAmount,
                dayChangePercent = summary.dayChangePercent,
                portfolioXirrPercent = summary.portfolioXirrPercent,
                portfolioSummary = summary,
                engineAssets = engineAssets,
                engineTransactionsByAsset = engineTxnsByAsset,
                engineValuationsByAsset = engineValuationsByAsset,
                fxRatesToBase = fxMap,
            )
        }
    }

    private fun buildDailyDeltas(deltaEntries: List<DailyDeltaEntryRow>): List<DailyNetWorthDelta> =
        deltaEntries
            .groupBy { it.tradeDate }
            .toSortedMap()
            .map { (tradeDate, entries) ->
                val delta = entries.fold(BigDecimal.ZERO) { acc, entry ->
                    val signed = when (entry.type) {
                        TransactionType.BUY,
                        TransactionType.TRANSFER_IN,
                        TransactionType.REINVESTMENT,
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

    private fun AssetClass.toDisplayName(): String = toEngineAssetClass().dashboardGroupLabel

    private data class EngineInputBundle(
        val assets: List<com.openfolio.core.data.local.entity.AssetEntity>,
        val allTxns: List<com.openfolio.core.data.local.entity.TransactionEntity>,
        val valuations: List<com.openfolio.core.data.local.entity.AssetValuationEntity>,
        val fxRates: List<com.openfolio.core.data.local.entity.FxRateEntity>,
        val baseCurrency: String,
    )
}
