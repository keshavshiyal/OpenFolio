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
        fxRateToBase = fxRateToBase,
        includeAnalytics = true,
    )

    override fun calculate(
        asset: EngineAsset,
        transactions: List<EngineTransaction>,
        valuations: List<EngineValuationPoint>,
        marketQuote: MarketQuote?,
        asOfDate: LocalDate,
        fxRateToBase: BigDecimal,
        includeAnalytics: Boolean,
    ): AssetValuationSummary {
        return when (asset.assetClass) {
            EngineAssetClass.GOLD, EngineAssetClass.COMMODITY ->
                calculatePreciousMetal(asset, transactions, valuations, marketQuote, asOfDate, fxRateToBase, includeAnalytics)
            else ->
                calculateRealEstate(asset, transactions, valuations, marketQuote, asOfDate, fxRateToBase, includeAnalytics)
        }
    }

    private fun calculateRealEstate(
        asset: EngineAsset,
        transactions: List<EngineTransaction>,
        valuations: List<EngineValuationPoint>,
        marketQuote: MarketQuote?,
        asOfDate: LocalDate,
        fxRateToBase: BigDecimal,
        includeAnalytics: Boolean,
    ): AssetValuationSummary {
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
        val totalIncome = incomeTxns.fold(BigDecimal.ZERO) { acc, t -> acc.add(t.netAmount) }.setScale(2, RoundingMode.HALF_UP)
        val totalCharges = chargeTxns.fold(BigDecimal.ZERO) { acc, t -> acc.add(t.netAmount) }.setScale(2, RoundingMode.HALF_UP)

        val capitalExtras = (params?.stampDutyAndReg ?: BigDecimal.ZERO)
            .add(params?.improvementCapex ?: BigDecimal.ZERO)

        val rawCostBasis = grossBought.add(capitalExtras)
        val effectiveInvested = rawCostBasis.multiply(ownershipFraction).setScale(2, RoundingMode.HALF_UP)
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
            marketQuote != null && marketQuote.unitPrice > BigDecimal.ZERO -> {
                hasAppraisal = true
                priceSource = marketQuote.source
                priceUpdatedAt = marketQuote.asOfTimestampMillis
                val qty = if (asset.totalQuantity > BigDecimal.ZERO) asset.totalQuantity else BigDecimal.ONE
                qty.multiply(marketQuote.unitPrice)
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
                qty.multiply(asset.currentPrice)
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

        val currentValue = if (isSold) {
            BigDecimal.ZERO
        } else {
            appraisedGrossValue.multiply(ownershipFraction).setScale(2, RoundingMode.HALF_UP)
        }
        val finalInvested = if (isSold) BigDecimal.ZERO else effectiveInvested
        val realizedPnL = if (isSold) {
            grossSold.multiply(ownershipFraction).subtract(effectiveInvested).setScale(2, RoundingMode.HALF_UP)
        } else {
            BigDecimal.ZERO
        }

        val unrealizedPnL = if (!isSold && hasAppraisal) currentValue.subtract(finalInvested) else null
        val effectiveFx = marketQuote?.fxRateToBase ?: fxRateToBase
        val netTotalReturn = (unrealizedPnL ?: BigDecimal.ZERO)
            .add(realizedPnL)
            .add(totalIncome)
            .subtract(totalCharges)
            .setScale(2, RoundingMode.HALF_UP)

        val (xirr, cagr) = StrategySupport.computeXirrAndCagr(
            relevantTxns,
            finalInvested,
            currentValue,
            asOfDate,
            skipAnalytics = !includeAnalytics,
        )
        val earliestDate = buys.minOfOrNull { it.tradeDate } ?: relevantTxns.minOfOrNull { it.tradeDate }
        val cgRule = StrategySupport.resolveCapitalGainsRule(asset)
        val buyDate = params?.purchaseDate ?: earliestDate ?: asOfDate
        val lastSell = sells.lastOrNull()
        val holdingDays = lastSell?.let { ChronoUnit.DAYS.between(buyDate, it.tradeDate).coerceAtLeast(0L) } ?: 0L
        val isLongTermExit = isSold && holdingDays >= cgRule.longTermThresholdDays
        val stcgRealized = if (isSold && !isLongTermExit) realizedPnL else BigDecimal.ZERO
        val ltcgRealized = if (isSold && isLongTermExit) realizedPnL else BigDecimal.ZERO
        val transactionGains = if (isSold && lastSell != null) {
            val proceeds = grossSold.multiply(ownershipFraction).setScale(2, RoundingMode.HALF_UP)
            mapOf(
                lastSell.id to TransactionGainDetail(
                    transactionId = lastSell.id,
                    realizedGain = realizedPnL,
                    matchedCostBasis = effectiveInvested,
                    stcgGain = stcgRealized,
                    ltcgGain = ltcgRealized,
                    holdingThresholdDays = cgRule.longTermThresholdDays,
                    isEquityAsset = cgRule.isEquity,
                    taxRuleDescription = cgRule.ruleDescription,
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
                            taxTerm = if (isLongTermExit) TaxTerm.LONG_TERM else TaxTerm.SHORT_TERM,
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
            totalInvestedBase = finalInvested.multiply(effectiveFx).setScale(2, RoundingMode.HALF_UP),
            averageCost = finalInvested,
            currentUnitPrice = currentValue,
            currentValue = currentValue,
            currentValueBase = currentValue.multiply(effectiveFx).setScale(2, RoundingMode.HALF_UP),
            hasMarketOrAppraisedValue = hasAppraisal,
            unrealizedPnL = unrealizedPnL,
            unrealizedPnLBase = unrealizedPnL?.multiply(effectiveFx)?.setScale(2, RoundingMode.HALF_UP),
            unrealizedPnLPercent = unrealizedPnL?.let { BigDecimalMath.ratioPercent(it, finalInvested) },
            dayChangeAmount = null,
            dayChangeAmountBase = null,
            dayChangePercent = null,
            realizedPnL = realizedPnL,
            realizedPnLBase = realizedPnL.multiply(effectiveFx).setScale(2, RoundingMode.HALF_UP),
            totalIncome = totalIncome,
            totalIncomeBase = totalIncome.multiply(effectiveFx).setScale(2, RoundingMode.HALF_UP),
            totalCharges = totalCharges,
            totalChargesBase = totalCharges.multiply(effectiveFx).setScale(2, RoundingMode.HALF_UP),
            netTotalReturn = netTotalReturn,
            netTotalReturnBase = netTotalReturn.multiply(effectiveFx).setScale(2, RoundingMode.HALF_UP),
            netTotalReturnPercent = if (effectiveInvested > BigDecimal.ZERO) BigDecimalMath.ratioPercent(netTotalReturn, effectiveInvested) else null,
            xirrPercent = xirr,
            cagrPercent = cagr,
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
        )
    }

    private fun calculatePreciousMetal(
        asset: EngineAsset,
        transactions: List<EngineTransaction>,
        valuations: List<EngineValuationPoint>,
        marketQuote: MarketQuote?,
        asOfDate: LocalDate,
        fxRateToBase: BigDecimal,
        includeAnalytics: Boolean,
    ): AssetValuationSummary {
        val metalParams = asset.parameters as? AssetParameters.PreciousMetal
        // If MarketQuote is provided (assumed 24K pure spot per gram), normalize gross quantity * weightUnit * purityFraction
        val adjustedQuote = if (marketQuote != null && metalParams != null && marketQuote.unitPrice > BigDecimal.ZERO) {
            val effectivePerHeldUnit = marketQuote.unitPrice
                .multiply(metalParams.weightUnit.gramsPerUnit)
                .multiply(metalParams.purityFraction)
                .setScale(4, RoundingMode.HALF_UP)
            val prevEffective = marketQuote.previousClosePrice?.let { prev ->
                prev.multiply(metalParams.weightUnit.gramsPerUnit)
                    .multiply(metalParams.purityFraction)
                    .setScale(4, RoundingMode.HALF_UP)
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
            fxRateToBase = fxRateToBase,
            includeAnalytics = includeAnalytics,
        )
    }

    private fun BigDecimal.coerceIn(min: BigDecimal, max: BigDecimal): BigDecimal =
        when {
            this < min -> min
            this > max -> max
            else -> this
        }
}
