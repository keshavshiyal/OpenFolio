package com.openfolio.finance.strategy

import com.openfolio.finance.math.ReturnAnalyticsCalculator
import com.openfolio.finance.model.AssetParameters
import com.openfolio.finance.model.AssetValuationSummary
import com.openfolio.finance.model.EngineAsset
import com.openfolio.finance.model.EngineAssetStatus
import com.openfolio.finance.model.EngineTransaction
import com.openfolio.finance.model.EngineTransactionType
import com.openfolio.finance.model.EngineValuationPoint
import com.openfolio.finance.model.MarketQuote
import com.openfolio.finance.model.ValuationMethod
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate

/**
 * Amortization strategy for term LOAN / mortgage liabilities.
 * Tracks remaining outstanding principal (`isLiability = true`), principal repaid, and interest paid.
 */
class LiabilityAmortizationStrategy : AssetCalculationStrategy {

    override fun calculate(
        asset: EngineAsset,
        transactions: List<EngineTransaction>,
        valuations: List<EngineValuationPoint>,
        marketQuote: MarketQuote?,
        asOfDate: LocalDate,
        fxRateToBase: BigDecimal,
    ): AssetValuationSummary {
        val params = asset.parameters as? AssetParameters.Liability
        val relevantTxns = transactions
            .filter { !it.tradeDate.isAfter(asOfDate) }
            .sortedWith(compareBy<EngineTransaction> { it.tradeDate }.thenBy { it.createdAt }.thenBy { it.id })

        val draws = relevantTxns.filter { it.type == EngineTransactionType.BUY || it.type == EngineTransactionType.TRANSFER_IN }
        val sanctioned = params?.sanctionedPrincipal
            ?: draws.firstOrNull()?.netAmount
            ?: asset.totalInvested

        val startDate = params?.startDate ?: draws.firstOrNull()?.tradeDate ?: asOfDate
        val ratePct = params?.annualRatePct ?: BigDecimal.ZERO
        val tenureMonths = params?.tenureMonths ?: 0
        val emi = params?.emiAmount

        val amort = ReturnAnalyticsCalculator.calculateLoanAmortization(
            sanctionedPrincipal = sanctioned,
            annualRatePct = ratePct,
            tenureMonths = tenureMonths,
            explicitEmi = emi,
            startDate = startDate,
            transactions = relevantTxns,
            asOfDate = asOfDate,
        )

        val latestVal = StrategySupport.resolveLatestValuation(valuations, asOfDate)
        val lastTxnDate = relevantTxns.lastOrNull()?.tradeDate
        val outstanding = if (latestVal != null && (lastTxnDate == null || !latestVal.valuationDate.isBefore(lastTxnDate))) {
            latestVal.totalValue.max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP)
        } else {
            amort.outstandingPrincipal
        }

        val status = when {
            sanctioned > BigDecimal.ZERO && outstanding.compareTo(BigDecimal.ZERO) == 0 -> EngineAssetStatus.CLOSED
            outstanding > BigDecimal.ZERO -> EngineAssetStatus.ACTIVE
            else -> EngineAssetStatus.CLOSED
        }

        return AssetValuationSummary(
            assetId = asset.id,
            assetClass = asset.assetClass,
            valuationMethod = ValuationMethod.LIABILITY_AMORTIZATION,
            isLiability = true,
            currency = asset.currency,
            fxRateToBase = fxRateToBase,
            totalQuantity = if (outstanding > BigDecimal.ZERO) BigDecimal.ONE else BigDecimal.ZERO,
            totalInvested = sanctioned.setScale(2, RoundingMode.HALF_UP),
            totalInvestedBase = sanctioned.multiply(fxRateToBase).setScale(2, RoundingMode.HALF_UP),
            averageCost = amort.computedMonthlyEmi,
            currentUnitPrice = outstanding,
            currentValue = outstanding,
            currentValueBase = outstanding.multiply(fxRateToBase).setScale(2, RoundingMode.HALF_UP),
            hasMarketOrAppraisedValue = true,
            unrealizedPnL = null,
            unrealizedPnLBase = null,
            unrealizedPnLPercent = null,
            dayChangeAmount = null,
            dayChangeAmountBase = null,
            dayChangePercent = null,
            realizedPnL = BigDecimal.ZERO,
            realizedPnLBase = BigDecimal.ZERO,
            totalIncome = BigDecimal.ZERO,
            totalIncomeBase = BigDecimal.ZERO,
            totalCharges = amort.totalInterestPaid,
            totalChargesBase = amort.totalInterestPaid.multiply(fxRateToBase).setScale(2, RoundingMode.HALF_UP),
            netTotalReturn = amort.totalInterestPaid.negate(),
            netTotalReturnBase = amort.totalInterestPaid.negate().multiply(fxRateToBase).setScale(2, RoundingMode.HALF_UP),
            netTotalReturnPercent = null,
            xirrPercent = null,
            cagrPercent = null,
            stcgRealized = BigDecimal.ZERO,
            ltcgRealized = BigDecimal.ZERO,
            accruedInterest = BigDecimal.ZERO,
            projectedMaturityValue = null,
            priceSource = "LOAN_AMORTIZATION",
            status = status,
        )
    }
}
