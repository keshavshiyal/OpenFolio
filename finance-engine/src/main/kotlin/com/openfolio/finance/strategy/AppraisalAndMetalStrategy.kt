package com.openfolio.finance.strategy

import com.openfolio.finance.math.BigDecimalMath
import com.openfolio.finance.model.AssetParameters
import com.openfolio.finance.model.AssetValuationSummary
import com.openfolio.finance.model.CompoundingFrequency
import com.openfolio.finance.model.EngineAsset
import com.openfolio.finance.model.EngineAssetClass
import com.openfolio.finance.model.EngineAssetStatus
import com.openfolio.finance.model.EngineTransaction
import com.openfolio.finance.model.EngineTransactionType
import com.openfolio.finance.model.EngineValuationPoint
import com.openfolio.finance.model.MarketQuote
import com.openfolio.finance.model.RealizedLotSlice
import com.openfolio.finance.model.TaxTerm
import com.openfolio.finance.model.TransactionGainDetail
import com.openfolio.finance.model.ValuationMethod
import com.openfolio.finance.tax.IndianTaxRuleEngine
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Strategy for Real Estate (HOUSE, LAND) and Precious Metals (GOLD, COMMODITY).
 * - HOUSE/LAND: Includes stamp duty/registration + improvement capex in cost basis, scales by ownership %,
 *   tracks rental income (DIVIDEND/INTEREST) and maintenance/property tax (FEE/TAX/CHARGE), uses VALUATION appraisals.
 * - GOLD/COMMODITY: Supports purity (24K/22K/18K) & weight-unit normalization for 24K spot quotes while tracking making charges.
 */
class AppraisalAndMetalStrategy(
    private val lotStrategy: LotBasedMarketStrategy = LotBasedMarketStrategy(),
) : AssetCalculationStrategy {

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
        return when (asset.assetClass) {
            EngineAssetClass.GOLD, EngineAssetClass.COMMODITY ->
                calculatePreciousMetal(asset, transactions, valuations, marketQuote, asOfDate, context)
            else ->
                calculateRealEstate(asset, transactions, valuations, marketQuote, asOfDate, context)
        }
    }

    private fun calculateRealEstate(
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

        val params = asset.parameters as? AssetParameters.RealEstate
        val ownershipFraction = (params?.ownershipPct ?: BigDecimal("100"))
            .coerceIn(BigDecimal.ZERO, BigDecimal("100"))
            .divide(BigDecimalMath.HUNDRED, BigDecimalMath.CALC_CONTEXT)

        val relevantTxns = transactions
            .filter { !it.tradeDate.isAfter(asOfDate) }
            .sortedWith(compareBy<EngineTransaction> { it.tradeDate }.thenBy { it.createdAt }.thenBy { it.id })

        val buys = relevantTxns.filter { it.type == EngineTransactionType.BUY || it.type == EngineTransactionType.TRANSFER_IN }
        val sells = relevantTxns.filter { it.type == EngineTransactionType.SELL || it.type == EngineTransactionType.TRANSFER_OUT }
        val incomeTxns = relevantTxns.filter { it.type == EngineTransactionType.DIVIDEND || it.type == EngineTransactionType.INTEREST }
        val chargeTxns = relevantTxns.filter {
            it.type == EngineTransactionType.FEE ||
                it.type == EngineTransactionType.TAX ||
                it.type == EngineTransactionType.CHARGE
        }

        val grossBought = if (relevantTxns.isEmpty()) {
            params?.purchasePrice ?: asset.totalInvested
        } else {
            buys.fold(BigDecimal.ZERO) { acc, t -> acc.add(t.netAmount) }
        }
        val grossSold = sells.fold(BigDecimal.ZERO) { acc, t -> acc.add(t.netAmount) }
        val totalIncomeRaw = incomeTxns.fold(BigDecimal.ZERO) { acc, t -> acc.add(t.netAmount) }
        val totalIncome = totalIncomeRaw.setScale(2, RoundingMode.HALF_UP)
        val totalChargesRaw = chargeTxns.fold(BigDecimal.ZERO) { acc, t -> acc.add(t.netAmount) }
        val totalCharges = totalChargesRaw.setScale(2, RoundingMode.HALF_UP)

        val capitalExtras = (params?.stampDutyAndReg ?: BigDecimal.ZERO)
            .add(params?.improvementCapex ?: BigDecimal.ZERO)

        val rawCostBasis = grossBought.add(capitalExtras)
        val effectiveInvestedRaw = rawCostBasis.multiply(ownershipFraction, BigDecimalMath.CALC_CONTEXT)
        val effectiveInvested = effectiveInvestedRaw.setScale(2, RoundingMode.HALF_UP)
        val isSold = relevantTxns.isNotEmpty() && grossBought > BigDecimal.ZERO && grossSold >= grossBought

        val latestVal = StrategySupport.resolveLatestValuation(valuations, asOfDate)
        val latestTxnVal = relevantTxns.lastOrNull { it.type == EngineTransactionType.VALUATION }

        var hasAppraisal = false
        var priceSource: String? = null
        var priceUpdatedAt: Long? = null
        val appraisedGrossValue: BigDecimal = when {
            isSold -> {
                hasAppraisal = true
                BigDecimal.ZERO
            }
            validatedQuote != null && validatedQuote.unitPrice > BigDecimal.ZERO -> {
                hasAppraisal = true
                priceSource = validatedQuote.source
                priceUpdatedAt = validatedQuote.asOfTimestampMillis
                val qty = if (asset.totalQuantity > BigDecimal.ZERO) asset.totalQuantity else BigDecimal.ONE
                qty.multiply(validatedQuote.unitPrice, BigDecimalMath.CALC_CONTEXT)
            }
            latestVal != null && latestVal.totalValue > BigDecimal.ZERO -> {
                hasAppraisal = true
                priceSource = latestVal.source
                priceUpdatedAt = latestVal.createdAt
                latestVal.totalValue
            }
            asset.currentPrice != null && asset.currentPrice > BigDecimal.ZERO -> {
                hasAppraisal = true
                priceSource = asset.currentPriceSource ?: "MANUAL"
                priceUpdatedAt = asset.currentPriceUpdatedAt
                val qty = if (asset.totalQuantity > BigDecimal.ZERO) asset.totalQuantity else BigDecimal.ONE
                qty.multiply(asset.currentPrice, BigDecimalMath.CALC_CONTEXT)
            }
            latestTxnVal != null && latestTxnVal.netAmount > BigDecimal.ZERO -> {
                hasAppraisal = true
                priceSource = "TRANSACTION"
                priceUpdatedAt = latestTxnVal.createdAt
                latestTxnVal.netAmount
            }
            params != null && params.annualAppreciationPct > BigDecimal.ZERO && rawCostBasis > BigDecimal.ZERO -> {
                val startDate = params.purchaseDate ?: buys.minOfOrNull { it.tradeDate } ?: asOfDate
                hasAppraisal = true
                priceSource = "APPRECIATION_MODEL"
                if (asOfDate.isAfter(startDate)) {
                    val factor = BigDecimalMath.compoundFactor(
                        annualRatePct = params.annualAppreciationPct,
                        compounding = CompoundingFrequency.ANNUAL,
                        startDate = startDate,
                        endDate = asOfDate,
                    )
                    rawCostBasis.multiply(factor, BigDecimalMath.CALC_CONTEXT)
                } else {
                    rawCostBasis
                }
            }
            else -> rawCostBasis
        }

        val currentValueRaw = if (isSold) {
            BigDecimal.ZERO
        } else {
            appraisedGrossValue.multiply(ownershipFraction, BigDecimalMath.CALC_CONTEXT)
        }
        val currentValue = currentValueRaw.setScale(2, RoundingMode.HALF_UP)
        val finalInvestedRaw = if (isSold) BigDecimal.ZERO else effectiveInvestedRaw
        val finalInvested = finalInvestedRaw.setScale(2, RoundingMode.HALF_UP)
        val realizedPnLRaw = if (isSold) {
            grossSold.multiply(ownershipFraction, BigDecimalMath.CALC_CONTEXT).subtract(effectiveInvestedRaw, BigDecimalMath.CALC_CONTEXT)
        } else {
            BigDecimal.ZERO
        }
        val realizedPnL = realizedPnLRaw.setScale(2, RoundingMode.HALF_UP)

        val unrealizedPnLRaw = if (!isSold && hasAppraisal) currentValueRaw.subtract(finalInvestedRaw, BigDecimalMath.CALC_CONTEXT) else null
        val unrealizedPnL = unrealizedPnLRaw?.setScale(2, RoundingMode.HALF_UP)
        val netTotalReturnRaw = (unrealizedPnLRaw ?: BigDecimal.ZERO)
            .add(realizedPnLRaw, BigDecimalMath.CALC_CONTEXT)
            .add(totalIncomeRaw, BigDecimalMath.CALC_CONTEXT)
            .subtract(totalChargesRaw, BigDecimalMath.CALC_CONTEXT)
        val netTotalReturn = netTotalReturnRaw.setScale(2, RoundingMode.HALF_UP)

        val analytics = StrategySupport.computeXirrAndCagr(
            relevantTxns,
            finalInvestedRaw,
            currentValueRaw,
            asOfDate,
            skipAnalytics = !context.includeAnalytics,
        )
        val earliestDate = buys.minOfOrNull { it.tradeDate } ?: relevantTxns.minOfOrNull { it.tradeDate }
        val cgRule = StrategySupport.resolveCapitalGainsRule(asset, asOfDate)
        val buyDate = params?.purchaseDate ?: earliestDate ?: asOfDate
        val lastSell = sells.lastOrNull()
        var stcgRealized = BigDecimal.ZERO
        var ltcgRealized = BigDecimal.ZERO
        var estimatedTax: BigDecimal? = null
        val transactionGains = if (isSold && lastSell != null) {
            val taxOutcome = IndianTaxRuleEngine.evaluateSlice(
                asset = asset,
                buyDate = buyDate,
                sellDate = lastSell.tradeDate,
                realizedGain = realizedPnLRaw,
            )
            val holdingDays = ChronoUnit.DAYS.between(buyDate, lastSell.tradeDate).coerceAtLeast(0L)
            when (taxOutcome.taxTerm) {
                TaxTerm.LONG_TERM -> ltcgRealized = realizedPnL
                TaxTerm.SHORT_TERM, TaxTerm.VDA_FLAT_30 -> stcgRealized = realizedPnL
                TaxTerm.EXEMPT, TaxTerm.UNKNOWN -> Unit
            }
            estimatedTax = taxOutcome.estimatedTax?.setScale(2, RoundingMode.HALF_UP)
            val proceeds = grossSold.multiply(ownershipFraction, BigDecimalMath.CALC_CONTEXT).setScale(2, RoundingMode.HALF_UP)
            mapOf(
                lastSell.id to TransactionGainDetail(
                    transactionId = lastSell.id,
                    realizedGain = realizedPnL,
                    matchedCostBasis = effectiveInvested,
                    stcgGain = stcgRealized,
                    ltcgGain = ltcgRealized,
                    holdingThresholdDays = cgRule.longTermThresholdDays,
                    isEquityAsset = cgRule.isEquity,
                    taxRuleDescription = taxOutcome.ruleDescription,
                    taxableGain = taxOutcome.taxableGain.setScale(2, RoundingMode.HALF_UP),
                    estimatedTax = estimatedTax,
                    isProvisionalTax = taxOutcome.isProvisional,
                    taxRuleVersion = taxOutcome.ruleVersion,
                    lotSlices = listOf(
                        RealizedLotSlice(
                            buyDate = buyDate,
                            sellDate = lastSell.tradeDate,
                            quantity = BigDecimal.ONE,
                            costPerUnit = effectiveInvested,
                            costBasis = effectiveInvested,
                            proceeds = proceeds,
                            realizedGain = realizedPnL,
                            holdingDays = holdingDays,
                            taxTerm = taxOutcome.taxTerm,
                            taxableGain = taxOutcome.taxableGain.setScale(2, RoundingMode.HALF_UP),
                            estimatedTax = estimatedTax,
                            taxRuleVersion = taxOutcome.ruleVersion,
                            isProvisionalTax = taxOutcome.isProvisional,
                        ),
                    ),
                ),
            )
        } else {
            emptyMap()
        }
        val lastAppraisalDate = latestVal?.valuationDate ?: latestTxnVal?.tradeDate
        val (needsReminder, daysSinceVal) = if (isSold) {
            false to null
        } else {
            StrategySupport.evaluateManualValuationReminder(
                lastValuationDate = lastAppraisalDate,
                earliestTxnDate = earliestDate,
                asOfDate = asOfDate,
                intervalDays = StrategySupport.REAL_ESTATE_REMINDER_DAYS,
                snoozeUntil = params?.snoozeReminderUntil,
            )
        }

        return AssetValuationSummary(
            assetId = asset.id,
            assetClass = asset.assetClass,
            valuationMethod = if (hasAppraisal) ValuationMethod.APPRAISAL else ValuationMethod.COST_BASIS_FALLBACK,
            isLiability = false,
            currency = asset.currency,
            fxRateToBase = effectiveFx,
            totalQuantity = if (isSold) BigDecimal.ZERO else BigDecimal.ONE,
            totalInvested = finalInvested,
            totalInvestedBase = if (isFxUnresolved) BigDecimal.ZERO else finalInvestedRaw.multiply(effectiveFx, BigDecimalMath.CALC_CONTEXT).setScale(2, RoundingMode.HALF_UP),
            averageCost = finalInvested,
            currentUnitPrice = currentValue,
            currentValue = currentValue,
            currentValueBase = if (isFxUnresolved) BigDecimal.ZERO else currentValueRaw.multiply(effectiveFx, BigDecimalMath.CALC_CONTEXT).setScale(2, RoundingMode.HALF_UP),
            hasMarketOrAppraisedValue = hasAppraisal,
            unrealizedPnL = unrealizedPnL,
            unrealizedPnLBase = if (isFxUnresolved) null else unrealizedPnLRaw?.multiply(effectiveFx, BigDecimalMath.CALC_CONTEXT)?.setScale(2, RoundingMode.HALF_UP),
            unrealizedPnLPercent = unrealizedPnLRaw?.let { BigDecimalMath.ratioPercent(it, finalInvestedRaw) },
            dayChangeAmount = null,
            dayChangeAmountBase = null,
            dayChangePercent = null,
            realizedPnL = realizedPnL,
            realizedPnLBase = if (isFxUnresolved) BigDecimal.ZERO else realizedPnLRaw.multiply(effectiveFx, BigDecimalMath.CALC_CONTEXT).setScale(2, RoundingMode.HALF_UP),
            totalIncome = totalIncome,
            totalIncomeBase = if (isFxUnresolved) BigDecimal.ZERO else totalIncomeRaw.multiply(effectiveFx, BigDecimalMath.CALC_CONTEXT).setScale(2, RoundingMode.HALF_UP),
            totalCharges = totalCharges,
            totalChargesBase = if (isFxUnresolved) BigDecimal.ZERO else totalChargesRaw.multiply(effectiveFx, BigDecimalMath.CALC_CONTEXT).setScale(2, RoundingMode.HALF_UP),
            netTotalReturn = netTotalReturn,
            netTotalReturnBase = if (isFxUnresolved) BigDecimal.ZERO else netTotalReturnRaw.multiply(effectiveFx, BigDecimalMath.CALC_CONTEXT).setScale(2, RoundingMode.HALF_UP),
            netTotalReturnPercent = if (effectiveInvestedRaw > BigDecimal.ZERO) BigDecimalMath.ratioPercent(netTotalReturnRaw, effectiveInvestedRaw) else null,
            xirrPercent = analytics.xirrPercent,
            cagrPercent = analytics.cagrPercent,
            xirrStatus = analytics.xirrStatus,
            stcgRealized = stcgRealized,
            ltcgRealized = ltcgRealized,
            accruedInterest = BigDecimal.ZERO,
            projectedMaturityValue = null,
            priceSource = priceSource,
            priceUpdatedAt = priceUpdatedAt,
            needsManualValuationReminder = needsReminder,
            daysSinceLastValuation = daysSinceVal,
            status = when {
                isSold -> EngineAssetStatus.SOLD
                finalInvested > BigDecimal.ZERO || currentValue > BigDecimal.ZERO -> EngineAssetStatus.ACTIVE
                else -> EngineAssetStatus.CLOSED
            },
            transactionGains = transactionGains,
            warnings = warnings.distinct(),
            isFxUnresolved = isFxUnresolved,
            cashIncome = totalIncome,
            cashIncomeBase = if (isFxUnresolved) BigDecimal.ZERO else totalIncomeRaw.multiply(effectiveFx, BigDecimalMath.CALC_CONTEXT).setScale(2, RoundingMode.HALF_UP),
            estimatedTax = estimatedTax,
        )
    }

    private fun calculatePreciousMetal(
        asset: EngineAsset,
        transactions: List<EngineTransaction>,
        valuations: List<EngineValuationPoint>,
        marketQuote: MarketQuote?,
        asOfDate: LocalDate,
        context: EvaluationContext,
    ): AssetValuationSummary {
        val metalParams = asset.parameters as? AssetParameters.PreciousMetal
        // Normalize gross quantity * weightUnit * purityFraction at full BigDecimal precision (no premature rounding)
        val adjustedQuote = if (marketQuote != null && metalParams != null && marketQuote.unitPrice > BigDecimal.ZERO) {
            val effectivePerHeldUnit = marketQuote.unitPrice
                .multiply(metalParams.weightUnit.gramsPerUnit, BigDecimalMath.CALC_CONTEXT)
                .multiply(metalParams.purityFraction, BigDecimalMath.CALC_CONTEXT)
            val prevEffective = marketQuote.previousClosePrice?.let { prev ->
                prev.multiply(metalParams.weightUnit.gramsPerUnit, BigDecimalMath.CALC_CONTEXT)
                    .multiply(metalParams.purityFraction, BigDecimalMath.CALC_CONTEXT)
            }
            marketQuote.copy(unitPrice = effectivePerHeldUnit, previousClosePrice = prevEffective)
        } else {
            marketQuote
        }
        return lotStrategy.calculate(
            asset = asset,
            transactions = transactions,
            valuations = valuations,
            marketQuote = adjustedQuote,
            asOfDate = asOfDate,
            context = context,
        )
    }

    private fun BigDecimal.coerceIn(min: BigDecimal, max: BigDecimal): BigDecimal =
        when {
            this < min -> min
            this > max -> max
            else -> this
        }
}
