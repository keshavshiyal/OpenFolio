package com.openfolio.finance.strategy

import com.openfolio.finance.math.BigDecimalMath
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
 * Event-driven amortization strategy for term LOAN / mortgage liabilities.
 * Tracks remaining payoff balance (principal + unpaid accrued interest), additional disbursements on
 * exact trade dates, and interest accrued through `asOfDate` (`isLiability = true`).
 */
class LiabilityAmortizationStrategy : AssetCalculationStrategy {

    override fun calculate(
        asset: EngineAsset,
        transactions: List<EngineTransaction>,
        valuations: List<EngineValuationPoint>,
        marketQuote: MarketQuote?,
        asOfDate: LocalDate,
        fxRateToBase: BigDecimal,
    ): AssetValuationSummary = calculate(
        asset = asset,
        transactions = transactions,
        valuations = valuations,
        marketQuote = marketQuote,
        asOfDate = asOfDate,
        context = EvaluationContext(
            baseCurrency = "INR",
            fxRateToBase = fxRateToBase,
            includeAnalytics = true,
        ),
    )

    override fun calculate(
        asset: EngineAsset,
        transactions: List<EngineTransaction>,
        valuations: List<EngineValuationPoint>,
        marketQuote: MarketQuote?,
        asOfDate: LocalDate,
        fxRateToBase: BigDecimal,
        includeAnalytics: Boolean,
    ): AssetValuationSummary = calculate(
        asset = asset,
        transactions = transactions,
        valuations = valuations,
        marketQuote = marketQuote,
        asOfDate = asOfDate,
        context = EvaluationContext(
            baseCurrency = "INR",
            fxRateToBase = fxRateToBase,
            includeAnalytics = includeAnalytics,
        ),
    )

    override fun calculate(
        asset: EngineAsset,
        transactions: List<EngineTransaction>,
        valuations: List<EngineValuationPoint>,
        marketQuote: MarketQuote?,
        asOfDate: LocalDate,
        context: EvaluationContext,
    ): AssetValuationSummary {
        val warnings = mutableListOf<String>()
        val fxResolution = StrategySupport.resolveFxAndValidateQuote(
            asset = asset,
            marketQuote = null,
            asOfDate = asOfDate,
            context = context,
            warnings = warnings,
        )
        val isFxUnresolved = fxResolution.isFxUnresolved
        val effectiveFx = fxResolution.effectiveFx ?: BigDecimal.ZERO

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
        val hasSnapshotOverride = latestVal != null && (lastTxnDate == null || !latestVal.valuationDate.isBefore(lastTxnDate))
        val outstanding = if (hasSnapshotOverride) {
            latestVal!!.totalValue.max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP)
        } else {
            amort.totalPayoffBalance
        }
        val accruedUnpaid = if (hasSnapshotOverride) BigDecimal.ZERO else amort.accruedInterest
        val totalInterestCost = maxOf(amort.totalInterestPaid, amort.totalInterestAccrued)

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
            fxRateToBase = effectiveFx,
            totalQuantity = if (outstanding > BigDecimal.ZERO) BigDecimal.ONE else BigDecimal.ZERO,
            totalInvested = sanctioned.setScale(2, RoundingMode.HALF_UP),
            totalInvestedBase = if (isFxUnresolved) BigDecimal.ZERO else sanctioned.multiply(effectiveFx, BigDecimalMath.CALC_CONTEXT).setScale(2, RoundingMode.HALF_UP),
            averageCost = amort.computedMonthlyEmi,
            currentUnitPrice = outstanding,
            currentValue = outstanding,
            currentValueBase = if (isFxUnresolved) BigDecimal.ZERO else outstanding.multiply(effectiveFx, BigDecimalMath.CALC_CONTEXT).setScale(2, RoundingMode.HALF_UP),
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
            totalCharges = totalInterestCost,
            totalChargesBase = if (isFxUnresolved) BigDecimal.ZERO else totalInterestCost.multiply(effectiveFx, BigDecimalMath.CALC_CONTEXT).setScale(2, RoundingMode.HALF_UP),
            netTotalReturn = totalInterestCost.negate(),
            netTotalReturnBase = if (isFxUnresolved) BigDecimal.ZERO else totalInterestCost.negate().multiply(effectiveFx, BigDecimalMath.CALC_CONTEXT).setScale(2, RoundingMode.HALF_UP),
            netTotalReturnPercent = null,
            xirrPercent = null,
            cagrPercent = null,
            stcgRealized = BigDecimal.ZERO,
            ltcgRealized = BigDecimal.ZERO,
            accruedInterest = accruedUnpaid,
            projectedMaturityValue = null,
            priceSource = if (hasSnapshotOverride) "VALUATION_SNAPSHOT" else "LOAN_AMORTIZATION",
            status = status,
            warnings = warnings.distinct(),
            isFxUnresolved = isFxUnresolved,
            accruedIncome = accruedUnpaid,
            accruedIncomeBase = if (isFxUnresolved) BigDecimal.ZERO else accruedUnpaid.multiply(effectiveFx, BigDecimalMath.CALC_CONTEXT).setScale(2, RoundingMode.HALF_UP),
        )
    }
}
