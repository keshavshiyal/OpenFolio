package com.openfolio.core.domain.model

import com.openfolio.core.data.local.dao.DailyNetWorthDelta
import com.openfolio.core.data.local.entity.TransactionEntity
import com.openfolio.finance.model.EngineAsset
import com.openfolio.finance.model.EngineTransaction
import com.openfolio.finance.model.EngineValuationPoint
import com.openfolio.finance.model.PortfolioSummary
import java.math.BigDecimal

data class RecentTransactionSummary(
    val transaction: TransactionEntity,
    val assetDisplayName: String,
)

data class DashboardData(
    val netWorth: BigDecimal,
    val totalAssets: BigDecimal,
    val totalLiabilities: BigDecimal,
    val recentTransactions: List<TransactionEntity>,
    val recentActivityItems: List<RecentTransactionSummary> = recentTransactions.map {
        RecentTransactionSummary(transaction = it, assetDisplayName = it.assetId)
    },
    val allocations: List<DashboardAllocation> = emptyList(),
    val totalTransactions: Int = 0,
    val dailyDeltas: List<DailyNetWorthDelta> = emptyList(),
    val baseCurrency: String = "INR",
    val totalInvested: BigDecimal = BigDecimal.ZERO,
    val totalUnrealizedPnL: BigDecimal? = null,
    val totalUnrealizedPnLPercent: BigDecimal? = null,
    val totalRealizedPnL: BigDecimal = BigDecimal.ZERO,
    val totalIncome: BigDecimal = BigDecimal.ZERO,
    val totalCharges: BigDecimal = BigDecimal.ZERO,
    val netTotalReturn: BigDecimal = BigDecimal.ZERO,
    val dayChangeAmount: BigDecimal? = null,
    val dayChangePercent: BigDecimal? = null,
    val portfolioXirrPercent: BigDecimal? = null,
    val portfolioSummary: PortfolioSummary? = null,
    val engineAssets: List<EngineAsset> = emptyList(),
    val engineTransactionsByAsset: Map<String, List<EngineTransaction>> = emptyMap(),
    val engineValuationsByAsset: Map<String, List<EngineValuationPoint>> = emptyMap(),
    val fxRatesToBase: Map<String, BigDecimal> = emptyMap(),
)

data class DashboardAllocation(
    val label: String,
    val percentage: Int,
    val amountBase: BigDecimal = BigDecimal.ZERO,
)
