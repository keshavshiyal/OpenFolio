package com.openfolio.finance.strategy

import com.openfolio.finance.math.BigDecimalMath
import com.openfolio.finance.model.AssetParameters
import com.openfolio.finance.model.AssetValuationSummary
import com.openfolio.finance.model.DepreciationMethod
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
import java.time.temporal.ChronoUnit

/**
 * Depreciation-aware strategy for VEHICLE assets.
 * Prevents Net Worth overstatement caused by freezing vehicles at historical purchase price.
 */
class DepreciatingAssetStrategy : AssetCalculationStrategy {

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
            marketQuote = marketQuote,
            asOfDate = asOfDate,
            context = context,
            warnings = warnings,
        )
        val isFxUnresolved = fxResolution.isFxUnresolved
        val effectiveFx = fxResolution.effectiveFx ?: BigDecimal.ZERO
        val validatedQuote = fxResolution.validatedQuote

        val vehicleParams = asset.parameters as? AssetParameters.Vehicle
        val customParams = asset.parameters as? AssetParameters.Custom
        val relevantTxns = transactions
            .filter { !it.tradeDate.isAfter(asOfDate) }
            .sortedWith(compareBy<EngineTransaction> { it.tradeDate }.thenBy { it.createdAt }.thenBy { it.id })

        val buys = relevantTxns.filter { it.type == EngineTransactionType.BUY || it.type == EngineTransactionType.TRANSFER_IN }
        val sells = relevantTxns.filter { it.type == EngineTransactionType.SELL || it.type == EngineTransactionType.TRANSFER_OUT }
        val charges = relevantTxns.filter { it.type in setOf(EngineTransactionType.FEE, EngineTransactionType.TAX, EngineTransactionType.CHARGE) }

        val totalCost = if (relevantTxns.isEmpty()) {
            vehicleParams?.purchasePrice ?: asset.totalInvested
        } else {
            buys.fold(BigDecimal.ZERO) { acc, t -> acc.add(t.netAmount) }
        }.setScale(2, RoundingMode.HALF_UP)

        val totalSold = sells.fold(BigDecimal.ZERO) { acc, t -> acc.add(t.netAmount) }
        val totalCharges = charges.fold(BigDecimal.ZERO) { acc, t -> acc.add(t.netAmount) }.setScale(2, RoundingMode.HALF_UP)
        val isSold = relevantTxns.isNotEmpty() && sells.isNotEmpty()

        val purchaseDate = vehicleParams?.purchaseDate ?: buys.minOfOrNull { it.tradeDate } ?: asOfDate
        val salvageFloorPct = vehicleParams?.salvageFloorPct
            ?: customParams?.salvageFloorPct
            ?: BigDecimal("10")
        val salvageValue = totalCost.multiply(salvageFloorPct)
            .divide(BigDecimalMath.HUNDRED, 2, RoundingMode.HALF_UP)
        val resolvedMethod = vehicleParams?.depreciationMethod
            ?: if (customParams != null) DepreciationMethod.DECLINING_BALANCE else DepreciationMethod.IDV_SLAB
        val resolvedAnnualRate = vehicleParams?.annualDepreciationRatePct
            ?: customParams?.depreciationRatePct
            ?: BigDecimal("15")

        val latestVal = StrategySupport.resolveLatestValuation(valuations, asOfDate)
        val latestTxnVal = relevantTxns.lastOrNull { it.type == EngineTransactionType.VALUATION }

        val method: ValuationMethod
        val currentValue: BigDecimal
        var priceSource: String? = null
        var priceUpdatedAt: Long? = null

        when {
            isSold -> {
                method = ValuationMethod.DEPRECIATION_MODEL
                currentValue = BigDecimal.ZERO
            }
            validatedQuote != null && validatedQuote.unitPrice > BigDecimal.ZERO -> {
                method = ValuationMethod.MARKET_QUOTE
                currentValue = validatedQuote.unitPrice.setScale(2, RoundingMode.HALF_UP)
                priceSource = validatedQuote.source
                priceUpdatedAt = validatedQuote.asOfTimestampMillis
            }
            latestVal != null && latestVal.totalValue > BigDecimal.ZERO -> {
                method = ValuationMethod.APPRAISAL
                currentValue = latestVal.totalValue.setScale(2, RoundingMode.HALF_UP)
                priceSource = latestVal.source
                priceUpdatedAt = latestVal.createdAt
            }
            asset.currentPrice != null && asset.currentPrice > BigDecimal.ZERO -> {
                method = ValuationMethod.APPRAISAL
                currentValue = asset.currentPrice.setScale(2, RoundingMode.HALF_UP)
                priceSource = asset.currentPriceSource ?: "MANUAL"
                priceUpdatedAt = asset.currentPriceUpdatedAt
            }
            latestTxnVal != null && latestTxnVal.netAmount > BigDecimal.ZERO -> {
                method = ValuationMethod.APPRAISAL
                currentValue = latestTxnVal.netAmount.setScale(2, RoundingMode.HALF_UP)
                priceSource = "TRANSACTION"
                priceUpdatedAt = latestTxnVal.createdAt
            }
            totalCost > BigDecimal.ZERO && resolvedMethod != DepreciationMethod.MANUAL_ONLY -> {
                method = ValuationMethod.DEPRECIATION_MODEL
                priceSource = resolvedMethod.name
                currentValue = computeDepreciatedValue(
                    purchaseCost = totalCost,
                    salvageValue = salvageValue,
                    purchaseDate = purchaseDate,
                    asOfDate = asOfDate,
                    depMethod = resolvedMethod,
                    annualRatePct = resolvedAnnualRate,
                )
            }
            else -> {
                method = ValuationMethod.COST_BASIS_FALLBACK
                currentValue = totalCost
            }
        }

        val finalInvested = if (isSold) BigDecimal.ZERO else totalCost
        val realizedPnL = if (isSold) totalSold.subtract(totalCost).setScale(2, RoundingMode.HALF_UP) else BigDecimal.ZERO
        val unrealizedPnL = if (!isSold && method != ValuationMethod.COST_BASIS_FALLBACK) {
            currentValue.subtract(finalInvested).setScale(2, RoundingMode.HALF_UP)
        } else null
        val netReturn = (unrealizedPnL ?: BigDecimal.ZERO).add(realizedPnL).subtract(totalCharges).setScale(2, RoundingMode.HALF_UP)
        val reminderInterval = if (resolvedMethod == DepreciationMethod.MANUAL_ONLY) {
            StrategySupport.REAL_ESTATE_REMINDER_DAYS
        } else {
            StrategySupport.VEHICLE_AUTO_REMINDER_DAYS
        }
        val lastValDate = latestVal?.valuationDate ?: latestTxnVal?.tradeDate
        val (needsReminder, daysSinceVal) = if (isSold) {
            false to null
        } else {
            StrategySupport.evaluateManualValuationReminder(
                lastValuationDate = lastValDate,
                earliestTxnDate = purchaseDate,
                asOfDate = asOfDate,
                intervalDays = reminderInterval,
                snoozeUntil = vehicleParams?.snoozeReminderUntil,
            )
        }

        return AssetValuationSummary(
            assetId = asset.id,
            assetClass = asset.assetClass,
            valuationMethod = method,
            isLiability = false,
            currency = asset.currency,
            fxRateToBase = effectiveFx,
            totalQuantity = if (isSold) BigDecimal.ZERO else BigDecimal.ONE,
            totalInvested = finalInvested,
            totalInvestedBase = if (isFxUnresolved) BigDecimal.ZERO else finalInvested.multiply(effectiveFx, BigDecimalMath.CALC_CONTEXT).setScale(2, RoundingMode.HALF_UP),
            averageCost = finalInvested,
            currentUnitPrice = currentValue,
            currentValue = currentValue,
            currentValueBase = if (isFxUnresolved) BigDecimal.ZERO else currentValue.multiply(effectiveFx, BigDecimalMath.CALC_CONTEXT).setScale(2, RoundingMode.HALF_UP),
            hasMarketOrAppraisedValue = method != ValuationMethod.COST_BASIS_FALLBACK,
            unrealizedPnL = unrealizedPnL,
            unrealizedPnLBase = if (isFxUnresolved) null else unrealizedPnL?.multiply(effectiveFx, BigDecimalMath.CALC_CONTEXT)?.setScale(2, RoundingMode.HALF_UP),
            unrealizedPnLPercent = unrealizedPnL?.let { BigDecimalMath.ratioPercent(it, finalInvested) },
            dayChangeAmount = null,
            dayChangeAmountBase = null,
            dayChangePercent = null,
            realizedPnL = realizedPnL,
            realizedPnLBase = if (isFxUnresolved) BigDecimal.ZERO else realizedPnL.multiply(effectiveFx, BigDecimalMath.CALC_CONTEXT).setScale(2, RoundingMode.HALF_UP),
            totalIncome = BigDecimal.ZERO,
            totalIncomeBase = BigDecimal.ZERO,
            totalCharges = totalCharges,
            totalChargesBase = if (isFxUnresolved) BigDecimal.ZERO else totalCharges.multiply(effectiveFx, BigDecimalMath.CALC_CONTEXT).setScale(2, RoundingMode.HALF_UP),
            netTotalReturn = netReturn,
            netTotalReturnBase = if (isFxUnresolved) BigDecimal.ZERO else netReturn.multiply(effectiveFx, BigDecimalMath.CALC_CONTEXT).setScale(2, RoundingMode.HALF_UP),
            netTotalReturnPercent = if (totalCost > BigDecimal.ZERO) BigDecimalMath.ratioPercent(netReturn, totalCost) else null,
            xirrPercent = null,
            cagrPercent = null,
            stcgRealized = BigDecimal.ZERO,
            ltcgRealized = realizedPnL,
            accruedInterest = BigDecimal.ZERO,
            projectedMaturityValue = null,
            priceSource = priceSource,
            priceUpdatedAt = priceUpdatedAt,
            needsManualValuationReminder = needsReminder,
            daysSinceLastValuation = daysSinceVal,
            status = when {
                isSold -> EngineAssetStatus.SOLD
                finalInvested > BigDecimal.ZERO -> EngineAssetStatus.ACTIVE
                else -> EngineAssetStatus.CLOSED
            },
            warnings = warnings.distinct(),
            isFxUnresolved = isFxUnresolved,
        )
    }

    private fun computeDepreciatedValue(
        purchaseCost: BigDecimal,
        salvageValue: BigDecimal,
        purchaseDate: LocalDate,
        asOfDate: LocalDate,
        depMethod: DepreciationMethod,
        annualRatePct: BigDecimal,
    ): BigDecimal {
        if (!asOfDate.isAfter(purchaseDate)) return purchaseCost
        val days = ChronoUnit.DAYS.between(purchaseDate, asOfDate).coerceAtLeast(0L)
        val years = BigDecimal.valueOf(days).divide(BigDecimalMath.DAYS_IN_YEAR, BigDecimalMath.CALC_CONTEXT)
        val rateDecimal = annualRatePct.divide(BigDecimalMath.HUNDRED, BigDecimalMath.CALC_CONTEXT)

        val rawValue = when (depMethod) {
            DepreciationMethod.STRAIGHT_LINE -> {
                val factor = BigDecimal.ONE.subtract(rateDecimal.multiply(years, BigDecimalMath.CALC_CONTEXT)).max(BigDecimal.ZERO)
                purchaseCost.multiply(factor, BigDecimalMath.CALC_CONTEXT)
            }
            DepreciationMethod.DECLINING_BALANCE -> {
                val oneMinusR = BigDecimal.ONE.subtract(rateDecimal).max(BigDecimal("0.01"))
                val factor = BigDecimalMath.pow(oneMinusR, years)
                purchaseCost.multiply(factor, BigDecimalMath.CALC_CONTEXT)
            }
            DepreciationMethod.IDV_SLAB -> {
                // Indian motor IDV slab schedule up to 5 years, then 10%/yr declining beyond year 5
                val retentionFactor = when {
                    days <= 183L -> BigDecimal("0.95")
                    days <= 365L -> BigDecimal("0.85")
                    days <= 730L -> BigDecimal("0.80")
                    days <= 1095L -> BigDecimal("0.70")
                    days <= 1460L -> BigDecimal("0.60")
                    days <= 1825L -> BigDecimal("0.50")
                    else -> {
                        val extraYears = BigDecimal.valueOf(days - 1825L)
                            .divide(BigDecimalMath.DAYS_IN_YEAR, BigDecimalMath.CALC_CONTEXT)
                        BigDecimal("0.50").multiply(BigDecimalMath.pow(BigDecimal("0.90"), extraYears), BigDecimalMath.CALC_CONTEXT)
                    }
                }
                purchaseCost.multiply(retentionFactor, BigDecimalMath.CALC_CONTEXT)
            }
            DepreciationMethod.MANUAL_ONLY -> purchaseCost
        }

        return rawValue.max(salvageValue).setScale(2, RoundingMode.HALF_UP)
    }
}
