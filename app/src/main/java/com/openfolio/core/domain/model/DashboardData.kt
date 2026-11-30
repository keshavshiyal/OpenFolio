package com.openfolio.core.domain.model

import com.openfolio.core.data.local.dao.DailyNetWorthDelta
import com.openfolio.core.data.local.entity.TransactionEntity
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
)

data class DashboardAllocation(
    val label: String,
    val percentage: Int,
)
