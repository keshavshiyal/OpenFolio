package com.openfolio.finance.strategy

import com.openfolio.finance.math.BigDecimalMath
import com.openfolio.finance.model.AssetParameters
import com.openfolio.finance.model.AssetValuationSummary
import com.openfolio.finance.model.CompoundingFrequency
import com.openfolio.finance.model.DayCountConvention
import com.openfolio.finance.model.EngineAsset
import com.openfolio.finance.model.EngineAssetClass
import com.openfolio.finance.model.EngineAssetStatus
import com.openfolio.finance.model.EngineTransaction
import com.openfolio.finance.model.EngineTransactionType
import com.openfolio.finance.model.EngineValuationPoint
import com.openfolio.finance.model.FixedIncomeInstrumentType
import com.openfolio.finance.model.MarketQuote
import com.openfolio.finance.model.RealizedLotSlice
import com.openfolio.finance.model.TaxTerm
import com.openfolio.finance.model.TransactionGainDetail
import com.openfolio.finance.model.ValuationMethod
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/**
 * Strategy for FD, RD, BOND (Sovereign/Govt Bonds & Corporate Debentures/NCDs), PPF, and EPF instruments.
 * Supports compounding accrual, RD installment summation, PPF/EPF 5th-of-month rule + Mar 31 capitalization,
 * day-count conventions (30/360 for Sovereign Bonds, Actual/365 for Debentures/FDs), face-value coupon &
 * redemption math, clean/dirty accrued interest offsets, TDS deduction, and market-quoted Bond valuations.
 */
class FixedIncomeAccrualStrategy(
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
        // Listed/market-quoted bonds follow FIFO lot tracking + market quote + accrued coupon enrichment
        if (asset.assetClass == EngineAssetClass.BOND &&
            (marketQuote?.unitPrice?.let { it > BigDecimal.ZERO } == true ||
                asset.currentPrice?.let { it > BigDecimal.ZERO } == true)
        ) {
            return calculateMarketQuotedBond(
                asset = asset,
                transactions = transactions,
                valuations = valuations,
                marketQuote = marketQuote,
                asOfDate = asOfDate,
                fxRateToBase = fxRateToBase,
                includeAnalytics = includeAnalytics,
            )
        }

        val relevantTxns = transactions
            .filter { !it.tradeDate.isAfter(asOfDate) }
            .sortedWith(compareBy<EngineTransaction> { it.tradeDate }.thenBy { it.createdAt }.thenBy { it.id })

        return when (asset.assetClass) {
            EngineAssetClass.PPF, EngineAssetClass.EPF ->
                calculateProvidentFund(asset, relevantTxns, valuations, asOfDate, fxRateToBase, includeAnalytics)
            EngineAssetClass.RD ->
                calculateRecurringDeposit(asset, relevantTxns, valuations, asOfDate, fxRateToBase, includeAnalytics)
            else ->
                calculateFixedDepositOrHoldBond(asset, relevantTxns, valuations, asOfDate, fxRateToBase, includeAnalytics)
        }
    }

    private fun calculateMarketQuotedBond(
        asset: EngineAsset,
        transactions: List<EngineTransaction>,
        valuations: List<EngineValuationPoint>,
        marketQuote: MarketQuote?,
        asOfDate: LocalDate,
        fxRateToBase: BigDecimal,
        includeAnalytics: Boolean,
    ): AssetValuationSummary {
        val base = lotStrategy.calculate(
            asset = asset,
            transactions = transactions,
            valuations = valuations,
            marketQuote = marketQuote,
            asOfDate = asOfDate,
            fxRateToBase = fxRateToBase,
            includeAnalytics = includeAnalytics,
        )
        val fiParams = asset.parameters as? AssetParameters.FixedIncome
        val instrumentType = StrategySupport.resolveFixedIncomeInstrumentType(asset)
        val dayCount = resolveDayCountConvention(fiParams, instrumentType)
        val couponFreq = resolveCouponFrequency(fiParams, instrumentType)

        val accrued = if (fiParams != null && base.totalQuantity > BigDecimal.ZERO && fiParams.annualRatePct > BigDecimal.ZERO) {
            val face = fiParams.faceValue?.takeIf { it > BigDecimal.ZERO } ?: base.averageCost
            val start = fiParams.startDate ?: transactions.minOfOrNull { it.tradeDate } ?: asOfDate
            val effectiveAsOf = fiParams.maturityDate?.let { minOf(asOfDate, it) } ?: asOfDate
            val lastCoupon = lastCouponAnniversary(start, couponFreq, effectiveAsOf)
            val yearFraction = BigDecimalMath.dayCountFraction(lastCoupon, effectiveAsOf, dayCount)
            val grossAccrued = base.totalQuantity.multiply(face)
                .multiply(fiParams.annualRatePct.divide(BigDecimalMath.HUNDRED, BigDecimalMath.CALC_CONTEXT))
                .multiply(yearFraction, BigDecimalMath.CALC_CONTEXT)
            val tdsCut = resolveTdsDeduction(
                grossInterest = grossAccrued,
                instrumentType = instrumentType,
                explicitTds = fiParams.tdsDeducted,
                tdsRatePct = fiParams.tdsRatePct,
            )
            grossAccrued
                .subtract(tdsCut)
                .subtract(fiParams.accruedInterestPaidOnBuy)
                .max(BigDecimal.ZERO)
                .setScale(2, RoundingMode.HALF_UP)
        } else {
            BigDecimal.ZERO
        }
        val matured = fiParams?.maturityDate != null && !asOfDate.isBefore(fiParams.maturityDate) && base.totalQuantity > BigDecimal.ZERO
        val redemptionFace = fiParams?.faceValue?.takeIf { it > BigDecimal.ZERO } ?: base.averageCost
        val maturityEstimate = if (base.totalQuantity > BigDecimal.ZERO && redemptionFace > BigDecimal.ZERO) {
            base.totalQuantity.multiply(redemptionFace).setScale(2, RoundingMode.HALF_UP)
        } else {
            null
        }
        return base.copy(
            accruedInterest = accrued,
            status = if (matured) EngineAssetStatus.MATURED else base.status,
            projectedMaturityValue = maturityEstimate,
        )
    }

    private fun calculateFixedDepositOrHoldBond(
        asset: EngineAsset,
        relevantTxns: List<EngineTransaction>,
        valuations: List<EngineValuationPoint>,
        asOfDate: LocalDate,
        fxRateToBase: BigDecimal,
        includeAnalytics: Boolean,
    ): AssetValuationSummary {
        val params = asset.parameters as? AssetParameters.FixedIncome
        val customParams = asset.parameters as? AssetParameters.Custom
        val instrumentType = StrategySupport.resolveFixedIncomeInstrumentType(asset)
        val dayCount = resolveDayCountConvention(params, instrumentType)
        val compounding = resolveCouponFrequency(params, instrumentType)
        val isCumulative = params?.isCumulative ?: if (asset.assetClass == EngineAssetClass.BOND) {
            instrumentType.defaultIsCumulative
        } else {
            true
        }

        val buys = relevantTxns.filter {
            it.type == EngineTransactionType.BUY || it.type == EngineTransactionType.TRANSFER_IN
        }
        val sells = relevantTxns.filter {
            it.type == EngineTransactionType.SELL || it.type == EngineTransactionType.TRANSFER_OUT
        }
        val interestTxns = relevantTxns.filter { it.type == EngineTransactionType.INTEREST }
        val chargeTxns = relevantTxns.filter {
            it.type == EngineTransactionType.FEE ||
                it.type == EngineTransactionType.TAX ||
                it.type == EngineTransactionType.CHARGE
        }

        val totalBought = buys.fold(BigDecimal.ZERO) { acc, t -> acc.add(t.netAmount) }
        val totalSold = sells.fold(BigDecimal.ZERO) { acc, t -> acc.add(t.netAmount) }
        val boughtQty = buys.fold(BigDecimal.ZERO) { acc, t -> acc.add(t.quantity ?: BigDecimal.ZERO) }
        val soldQty = sells.fold(BigDecimal.ZERO) { acc, t -> acc.add(t.quantity ?: BigDecimal.ZERO) }
        val heldUnits = boughtQty.subtract(soldQty).max(BigDecimal.ZERO)
        val explicitInterest = interestTxns.fold(BigDecimal.ZERO) { acc, t -> acc.add(t.netAmount) }
        val totalCharges = chargeTxns.fold(BigDecimal.ZERO) { acc, t -> acc.add(t.netAmount) }

        val snapshotPrincipal = if (relevantTxns.isEmpty()) asset.totalInvested else BigDecimal.ZERO
        val ledgerPrincipal = totalBought.subtract(totalSold)
        val activePrincipal = when {
            relevantTxns.isNotEmpty() && totalBought > BigDecimal.ZERO -> ledgerPrincipal
            params?.principal != null -> params.principal
            else -> snapshotPrincipal
        }.max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP)

        val isClosed = relevantTxns.isNotEmpty() && totalBought > BigDecimal.ZERO && (
            totalSold >= totalBought || (boughtQty > BigDecimal.ZERO && heldUnits.compareTo(BigDecimal.ZERO) == 0)
        )
        val startDate = params?.startDate ?: buys.minOfOrNull { it.tradeDate } ?: asOfDate
        val maturityDate = params?.maturityDate
            ?: if (params != null && params.tenureMonths > 0) {
                startDate.plusMonths(params.tenureMonths.toLong())
            } else {
                null
            }
        val effectiveDate = if (params?.autoRenew == true) {
            asOfDate
        } else {
            maturityDate?.let { minOf(asOfDate, it) } ?: asOfDate
        }

        val ratePct = params?.annualRatePct ?: customParams?.annualRatePct ?: BigDecimal.ZERO
        val explicitTds = params?.tdsDeducted ?: BigDecimal.ZERO
        val tdsRatePct = params?.tdsRatePct ?: BigDecimal.ZERO
        val accruedPaidOnBuy = params?.accruedInterestPaidOnBuy ?: BigDecimal.ZERO

        // For Sovereign Bonds & Corporate Debentures, coupons & maturity redemption accrue on Face Value (par),
        // not the purchase price when bought at a discount or premium.
        val faceValuePerUnit = params?.faceValue?.takeIf { it > BigDecimal.ZERO }
        val couponBase = if (asset.assetClass == EngineAssetClass.BOND && faceValuePerUnit != null) {
            val units = if (heldUnits > BigDecimal.ZERO) heldUnits else if (asset.totalQuantity > BigDecimal.ZERO) asset.totalQuantity else BigDecimal.ONE
            faceValuePerUnit.multiply(units).setScale(2, RoundingMode.HALF_UP)
        } else {
            activePrincipal
        }

        val latestVal = StrategySupport.resolveLatestValuation(valuations, asOfDate)

        var accruedInterest = BigDecimal.ZERO
        var currentValue = activePrincipal
        var valuationMethod = ValuationMethod.FIXED_INCOME_ACCRUAL
        var hasModelValue = false

        if (!isClosed && activePrincipal > BigDecimal.ZERO) {
            if (latestVal != null && latestVal.totalValue > BigDecimal.ZERO &&
                (ratePct <= BigDecimal.ZERO || !effectiveDate.isAfter(latestVal.valuationDate))
            ) {
                currentValue = latestVal.totalValue.setScale(2, RoundingMode.HALF_UP)
                accruedInterest = currentValue.subtract(activePrincipal).max(BigDecimal.ZERO)
                valuationMethod = ValuationMethod.VALUATION_SNAPSHOT
                hasModelValue = true
            } else if (ratePct > BigDecimal.ZERO && effectiveDate.isAfter(startDate)) {
                val factor = BigDecimalMath.compoundFactor(ratePct, compounding, startDate, effectiveDate, dayCount)
                if (isCumulative) {
                    val compounded = couponBase.multiply(factor, BigDecimalMath.CALC_CONTEXT)
                    val grossModelInterest = compounded.subtract(couponBase).max(BigDecimal.ZERO)
                    val tdsAmount = resolveTdsDeduction(grossModelInterest, instrumentType, explicitTds, tdsRatePct)
                    val netModelInterest = grossModelInterest.subtract(tdsAmount).subtract(accruedPaidOnBuy).max(BigDecimal.ZERO)
                    val totalCumulativeInterest = maxOf(netModelInterest, explicitInterest).setScale(2, RoundingMode.HALF_UP)
                    accruedInterest = totalCumulativeInterest.subtract(explicitInterest).max(BigDecimal.ZERO)
                    val principalAtMaturedRedemption = if (asset.assetClass == EngineAssetClass.BOND &&
                        maturityDate != null && !asOfDate.isBefore(maturityDate) && faceValuePerUnit != null
                    ) {
                        couponBase
                    } else {
                        activePrincipal
                    }
                    currentValue = principalAtMaturedRedemption.add(totalCumulativeInterest).setScale(2, RoundingMode.HALF_UP)
                    hasModelValue = true
                } else {
                    // Payout Bond/FD: explicit interest is realized income; compute unpaid stub since last coupon date
                    val lastCoupon = lastCouponAnniversary(startDate, compounding, effectiveDate)
                    val yearFraction = BigDecimalMath.dayCountFraction(lastCoupon, effectiveDate, dayCount)
                    val grossUnpaid = couponBase
                        .multiply(ratePct.divide(BigDecimalMath.HUNDRED, BigDecimalMath.CALC_CONTEXT), BigDecimalMath.CALC_CONTEXT)
                        .multiply(yearFraction, BigDecimalMath.CALC_CONTEXT)
                    val stubTds = if (explicitTds <= BigDecimal.ZERO && tdsRatePct > BigDecimal.ZERO &&
                        instrumentType != FixedIncomeInstrumentType.SOVEREIGN_BOND
                    ) {
                        grossUnpaid.multiply(tdsRatePct.divide(BigDecimalMath.HUNDRED, BigDecimalMath.CALC_CONTEXT), BigDecimalMath.CALC_CONTEXT)
                    } else {
                        BigDecimal.ZERO
                    }
                    val unpaid = grossUnpaid.subtract(stubTds).subtract(accruedPaidOnBuy).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP)
                    accruedInterest = unpaid
                    val baseCarryingPrincipal = if (asset.assetClass == EngineAssetClass.BOND &&
                        maturityDate != null && !asOfDate.isBefore(maturityDate) && faceValuePerUnit != null
                    ) {
                        couponBase
                    } else {
                        activePrincipal
                    }
                    currentValue = baseCarryingPrincipal.add(unpaid).setScale(2, RoundingMode.HALF_UP)
                    hasModelValue = true
                }
            } else if (explicitInterest > BigDecimal.ZERO && isCumulative) {
                currentValue = activePrincipal.add(explicitInterest).setScale(2, RoundingMode.HALF_UP)
                accruedInterest = explicitInterest.setScale(2, RoundingMode.HALF_UP)
                hasModelValue = true
            }
        } else if (isClosed) {
            currentValue = BigDecimal.ZERO
            hasModelValue = true
        }

        val projectedMaturity = if (maturityDate != null && couponBase > BigDecimal.ZERO) {
            if (ratePct > BigDecimal.ZERO && isCumulative) {
                val matFactor = BigDecimalMath.compoundFactor(ratePct, compounding, startDate, maturityDate, dayCount)
                val matGross = couponBase.multiply(matFactor, BigDecimalMath.CALC_CONTEXT)
                val matGrossInt = matGross.subtract(couponBase).max(BigDecimal.ZERO)
                val matTds = resolveTdsDeduction(matGrossInt, instrumentType, explicitTds, tdsRatePct)
                matGross.subtract(matTds).subtract(accruedPaidOnBuy).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP)
            } else {
                couponBase.setScale(2, RoundingMode.HALF_UP)
            }
        } else {
            null
        }

        val isMatured = !isClosed && maturityDate != null && !asOfDate.isBefore(maturityDate) && params?.autoRenew != true
        val status = when {
            isClosed -> EngineAssetStatus.SOLD
            isMatured -> EngineAssetStatus.MATURED
            activePrincipal > BigDecimal.ZERO -> EngineAssetStatus.ACTIVE
            else -> EngineAssetStatus.CLOSED
        }

        val realizedPnL = if (isClosed) {
            totalSold.subtract(totalBought).setScale(2, RoundingMode.HALF_UP)
        } else {
            BigDecimal.ZERO
        }

        val cgRule = StrategySupport.resolveCapitalGainsRule(asset)
        val holdingDays = sells.lastOrNull()?.let { sellTx ->
            ChronoUnit.DAYS.between(startDate, sellTx.tradeDate).coerceAtLeast(0L)
        } ?: 0L
        val isLongTermExit = isClosed && holdingDays >= cgRule.longTermThresholdDays
        val stcgRealized = if (isClosed && !isLongTermExit) realizedPnL else BigDecimal.ZERO
        val ltcgRealized = if (isClosed && isLongTermExit) realizedPnL else BigDecimal.ZERO
        val transactionGains = if (isClosed && sells.isNotEmpty()) {
            val lastSell = sells.last()
            mapOf(
                lastSell.id to TransactionGainDetail(
                    transactionId = lastSell.id,
                    realizedGain = realizedPnL,
                    matchedCostBasis = totalBought.setScale(2, RoundingMode.HALF_UP),
                    stcgGain = stcgRealized,
                    ltcgGain = ltcgRealized,
                    holdingThresholdDays = cgRule.longTermThresholdDays,
                    isEquityAsset = cgRule.isEquity,
                    taxRuleDescription = cgRule.ruleDescription,
                    lotSlices = listOf(
                        RealizedLotSlice(
                            buyDate = startDate,
                            sellDate = lastSell.tradeDate,
                            quantity = if (boughtQty > BigDecimal.ZERO) boughtQty else BigDecimal.ONE,
                            costPerUnit = totalBought,
                            costBasis = totalBought.setScale(2, RoundingMode.HALF_UP),
                            proceeds = totalSold.setScale(2, RoundingMode.HALF_UP),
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

        val unrealizedPnL = if (hasModelValue && !isClosed) {
            currentValue.subtract(activePrincipal).setScale(2, RoundingMode.HALF_UP)
        } else if (ratePct > BigDecimal.ZERO) {
            BigDecimal.ZERO
        } else {
            null
        }

        val effectiveFx = fxRateToBase
        val investedBase = activePrincipal.multiply(effectiveFx).setScale(2, RoundingMode.HALF_UP)
        val currentBase = currentValue.multiply(effectiveFx).setScale(2, RoundingMode.HALF_UP)
        val unrealizedBase = unrealizedPnL?.multiply(effectiveFx)?.setScale(2, RoundingMode.HALF_UP)
        val totalIncomeScaled = explicitInterest.setScale(2, RoundingMode.HALF_UP)
        val totalChargesScaled = totalCharges.setScale(2, RoundingMode.HALF_UP)
        val netTotalReturn = (unrealizedPnL ?: BigDecimal.ZERO)
            .add(realizedPnL)
            .add(if (isCumulative) BigDecimal.ZERO else totalIncomeScaled) // For cumulative, explicitInterest is already in currentValue
            .subtract(totalChargesScaled)
            .setScale(2, RoundingMode.HALF_UP)

        val (xirr, cagr) = StrategySupport.computeXirrAndCagr(
            transactions = relevantTxns,
            totalInvestedNative = activePrincipal,
            terminalValueNative = currentValue,
            asOfDate = asOfDate,
            skipAnalytics = !includeAnalytics,
        )

        val displayQuantity = when {
            isClosed -> BigDecimal.ZERO
            asset.assetClass == EngineAssetClass.BOND && heldUnits > BigDecimal.ZERO -> heldUnits
            else -> BigDecimal.ONE
        }
        val displayAvgCost = if (displayQuantity > BigDecimal.ZERO) {
            activePrincipal.divide(displayQuantity, 4, RoundingMode.HALF_UP)
        } else {
            BigDecimal.ZERO
        }
        val displayUnitPrice = if (displayQuantity > BigDecimal.ZERO) {
            currentValue.divide(displayQuantity, 4, RoundingMode.HALF_UP)
        } else {
            currentValue
        }
        val sourceTag = when {
            !hasModelValue -> null
            valuationMethod == ValuationMethod.VALUATION_SNAPSHOT -> "VALUATION_SNAPSHOT"
            instrumentType == FixedIncomeInstrumentType.SOVEREIGN_BOND -> "SOVEREIGN_BOND_ACCRUAL"
            instrumentType == FixedIncomeInstrumentType.CORPORATE_DEBENTURE -> "DEBENTURE_ACCRUAL"
            else -> "ACCRUAL_MODEL"
        }

        return AssetValuationSummary(
            assetId = asset.id,
            assetClass = asset.assetClass,
            valuationMethod = if (hasModelValue) valuationMethod else ValuationMethod.COST_BASIS_FALLBACK,
            isLiability = false,
            currency = asset.currency,
            fxRateToBase = effectiveFx,
            totalQuantity = displayQuantity,
            totalInvested = activePrincipal,
            totalInvestedBase = investedBase,
            averageCost = displayAvgCost,
            currentUnitPrice = displayUnitPrice,
            currentValue = currentValue,
            currentValueBase = currentBase,
            hasMarketOrAppraisedValue = hasModelValue,
            unrealizedPnL = unrealizedPnL,
            unrealizedPnLBase = unrealizedBase,
            unrealizedPnLPercent = unrealizedPnL?.let { BigDecimalMath.ratioPercent(it, activePrincipal) },
            dayChangeAmount = null,
            dayChangeAmountBase = null,
            dayChangePercent = null,
            realizedPnL = realizedPnL,
            realizedPnLBase = realizedPnL.multiply(effectiveFx).setScale(2, RoundingMode.HALF_UP),
            totalIncome = totalIncomeScaled,
            totalIncomeBase = totalIncomeScaled.multiply(effectiveFx).setScale(2, RoundingMode.HALF_UP),
            totalCharges = totalChargesScaled,
            totalChargesBase = totalChargesScaled.multiply(effectiveFx).setScale(2, RoundingMode.HALF_UP),
            netTotalReturn = netTotalReturn,
            netTotalReturnBase = netTotalReturn.multiply(effectiveFx).setScale(2, RoundingMode.HALF_UP),
            netTotalReturnPercent = if (totalBought > BigDecimal.ZERO) BigDecimalMath.ratioPercent(netTotalReturn, totalBought) else null,
            xirrPercent = xirr,
            cagrPercent = cagr,
            stcgRealized = stcgRealized,
            ltcgRealized = ltcgRealized,
            accruedInterest = accruedInterest,
            projectedMaturityValue = projectedMaturity,
            priceSource = sourceTag,
            status = status,
            transactionGains = transactionGains,
        )
    }

    private fun resolveDayCountConvention(
        params: AssetParameters.FixedIncome?,
        instrumentType: FixedIncomeInstrumentType,
    ): DayCountConvention = params?.dayCountConvention ?: when (instrumentType) {
        FixedIncomeInstrumentType.SOVEREIGN_BOND -> DayCountConvention.THIRTY_360
        else -> DayCountConvention.ACTUAL_365
    }

    private fun resolveCouponFrequency(
        params: AssetParameters.FixedIncome?,
        instrumentType: FixedIncomeInstrumentType,
    ): CompoundingFrequency = params?.compounding ?: instrumentType.defaultCompounding

    private fun resolveTdsDeduction(
        grossInterest: BigDecimal,
        instrumentType: FixedIncomeInstrumentType,
        explicitTds: BigDecimal,
        tdsRatePct: BigDecimal,
    ): BigDecimal {
        if (explicitTds > BigDecimal.ZERO) return explicitTds
        if (instrumentType == FixedIncomeInstrumentType.SOVEREIGN_BOND) return BigDecimal.ZERO
        if (tdsRatePct > BigDecimal.ZERO && grossInterest > BigDecimal.ZERO) {
            return grossInterest
                .multiply(tdsRatePct.divide(BigDecimalMath.HUNDRED, BigDecimalMath.CALC_CONTEXT), BigDecimalMath.CALC_CONTEXT)
        }
        return BigDecimal.ZERO
    }

    private fun calculateRecurringDeposit(
        asset: EngineAsset,
        relevantTxns: List<EngineTransaction>,
        valuations: List<EngineValuationPoint>,
        asOfDate: LocalDate,
        fxRateToBase: BigDecimal,
        includeAnalytics: Boolean,
    ): AssetValuationSummary {
        val params = asset.parameters as? AssetParameters.FixedIncome
        val deposits = relevantTxns.filter {
            it.type == EngineTransactionType.BUY || it.type == EngineTransactionType.TRANSFER_IN
        }
        val withdrawals = relevantTxns.filter {
            it.type == EngineTransactionType.SELL || it.type == EngineTransactionType.TRANSFER_OUT
        }
        val explicitInterest = relevantTxns
            .filter { it.type == EngineTransactionType.INTEREST }
            .fold(BigDecimal.ZERO) { acc, t -> acc.add(t.netAmount) }
        val totalCharges = relevantTxns
            .filter { it.type in setOf(EngineTransactionType.FEE, EngineTransactionType.TAX, EngineTransactionType.CHARGE) }
            .fold(BigDecimal.ZERO) { acc, t -> acc.add(t.netAmount) }

        val totalDeposited = deposits.fold(BigDecimal.ZERO) { acc, t -> acc.add(t.netAmount) }
        val totalWithdrawn = withdrawals.fold(BigDecimal.ZERO) { acc, t -> acc.add(t.netAmount) }
        val netPrincipal = totalDeposited.subtract(totalWithdrawn).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP)

        val firstDepositDate = deposits.minOfOrNull { it.tradeDate } ?: params?.startDate
        val maturityDate = params?.maturityDate
            ?: if (params != null && params.tenureMonths > 0 && firstDepositDate != null) {
                firstDepositDate.plusMonths(params.tenureMonths.toLong())
            } else {
                null
            }
        val effectiveDate = if (params?.autoRenew == true) {
            asOfDate
        } else {
            maturityDate?.let { minOf(asOfDate, it) } ?: asOfDate
        }
        val ratePct = params?.annualRatePct ?: BigDecimal.ZERO
        val compounding = params?.compounding ?: CompoundingFrequency.QUARTERLY
        val tdsDeducted = params?.tdsDeducted ?: BigDecimal.ZERO

        var compoundedGross = BigDecimal.ZERO
        for (dep in deposits) {
            val factor = if (ratePct > BigDecimal.ZERO && effectiveDate.isAfter(dep.tradeDate)) {
                BigDecimalMath.compoundFactor(ratePct, compounding, dep.tradeDate, effectiveDate)
            } else BigDecimal.ONE
            compoundedGross = compoundedGross.add(dep.netAmount.multiply(factor, BigDecimalMath.CALC_CONTEXT))
        }
        for (wd in withdrawals) {
            val factor = if (ratePct > BigDecimal.ZERO && effectiveDate.isAfter(wd.tradeDate)) {
                BigDecimalMath.compoundFactor(ratePct, compounding, wd.tradeDate, effectiveDate)
            } else BigDecimal.ONE
            compoundedGross = compoundedGross.subtract(wd.netAmount.multiply(factor, BigDecimalMath.CALC_CONTEXT))
        }

        val isClosed = relevantTxns.isNotEmpty() && totalDeposited > BigDecimal.ZERO && totalWithdrawn >= totalDeposited
        val latestVal = StrategySupport.resolveLatestValuation(valuations, asOfDate)
        val modelValue = compoundedGross.subtract(tdsDeducted).max(netPrincipal).setScale(2, RoundingMode.HALF_UP)
        val hasModel = !isClosed && (ratePct > BigDecimal.ZERO || latestVal != null || explicitInterest > BigDecimal.ZERO)

        val currentValue = when {
            isClosed -> BigDecimal.ZERO
            latestVal != null && latestVal.totalValue > BigDecimal.ZERO && ratePct <= BigDecimal.ZERO ->
                latestVal.totalValue.setScale(2, RoundingMode.HALF_UP)
            ratePct > BigDecimal.ZERO -> maxOf(modelValue, netPrincipal.add(explicitInterest).setScale(2, RoundingMode.HALF_UP))
            else -> netPrincipal.add(explicitInterest).setScale(2, RoundingMode.HALF_UP)
        }
        val accrued = currentValue.subtract(netPrincipal).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP)
        val unrealized = if (hasModel && !isClosed) accrued else null
        val isMatured = !isClosed && maturityDate != null && !asOfDate.isBefore(maturityDate)
        val status = when {
            isClosed -> EngineAssetStatus.SOLD
            isMatured -> EngineAssetStatus.MATURED
            netPrincipal > BigDecimal.ZERO -> EngineAssetStatus.ACTIVE
            else -> EngineAssetStatus.CLOSED
        }

        val (xirr, _) = StrategySupport.computeXirrAndCagr(
            relevantTxns,
            netPrincipal,
            currentValue,
            asOfDate,
            skipAnalytics = !includeAnalytics,
        )

        return AssetValuationSummary(
            assetId = asset.id,
            assetClass = asset.assetClass,
            valuationMethod = if (hasModel) ValuationMethod.FIXED_INCOME_ACCRUAL else ValuationMethod.COST_BASIS_FALLBACK,
            isLiability = false,
            currency = asset.currency,
            fxRateToBase = fxRateToBase,
            totalQuantity = if (isClosed) BigDecimal.ZERO else BigDecimal.ONE,
            totalInvested = netPrincipal,
            totalInvestedBase = netPrincipal.multiply(fxRateToBase).setScale(2, RoundingMode.HALF_UP),
            averageCost = netPrincipal,
            currentUnitPrice = currentValue,
            currentValue = currentValue,
            currentValueBase = currentValue.multiply(fxRateToBase).setScale(2, RoundingMode.HALF_UP),
            hasMarketOrAppraisedValue = hasModel,
            unrealizedPnL = unrealized,
            unrealizedPnLBase = unrealized?.multiply(fxRateToBase)?.setScale(2, RoundingMode.HALF_UP),
            unrealizedPnLPercent = unrealized?.let { BigDecimalMath.ratioPercent(it, netPrincipal) },
            dayChangeAmount = null,
            dayChangeAmountBase = null,
            dayChangePercent = null,
            realizedPnL = BigDecimal.ZERO,
            realizedPnLBase = BigDecimal.ZERO,
            totalIncome = explicitInterest.setScale(2, RoundingMode.HALF_UP),
            totalIncomeBase = explicitInterest.multiply(fxRateToBase).setScale(2, RoundingMode.HALF_UP),
            totalCharges = totalCharges.setScale(2, RoundingMode.HALF_UP),
            totalChargesBase = totalCharges.multiply(fxRateToBase).setScale(2, RoundingMode.HALF_UP),
            netTotalReturn = (unrealized ?: BigDecimal.ZERO).subtract(totalCharges).setScale(2, RoundingMode.HALF_UP),
            netTotalReturnBase = (unrealized ?: BigDecimal.ZERO).subtract(totalCharges).multiply(fxRateToBase).setScale(2, RoundingMode.HALF_UP),
            netTotalReturnPercent = if (totalDeposited > BigDecimal.ZERO) BigDecimalMath.ratioPercent(accrued.subtract(totalCharges), totalDeposited) else null,
            xirrPercent = xirr,
            cagrPercent = null,
            stcgRealized = BigDecimal.ZERO,
            ltcgRealized = BigDecimal.ZERO,
            accruedInterest = accrued,
            projectedMaturityValue = maturityDate?.let { mDate ->
                deposits.fold(BigDecimal.ZERO) { acc, d ->
                    acc.add(d.netAmount.multiply(BigDecimalMath.compoundFactor(ratePct, compounding, d.tradeDate, mDate), BigDecimalMath.CALC_CONTEXT))
                }.setScale(2, RoundingMode.HALF_UP)
            },
            priceSource = if (hasModel) "RD_ACCRUAL" else null,
            status = status,
        )
    }

    /**
     * Implements Indian PPF / EPF interest calculation:
     * Monthly interest = lowest balance between 5th and end of month * (rate / 12).
     * Capitalized annually on March 31 (or replaced by explicit INTEREST entry for that fiscal year).
     */
    private fun calculateProvidentFund(
        asset: EngineAsset,
        relevantTxns: List<EngineTransaction>,
        valuations: List<EngineValuationPoint>,
        asOfDate: LocalDate,
        fxRateToBase: BigDecimal,
        includeAnalytics: Boolean,
    ): AssetValuationSummary {
        val params = asset.parameters as? AssetParameters.ProvidentFund
        val annualRatePct = params?.annualRatePct ?: if (asset.assetClass == EngineAssetClass.EPF) BigDecimal("8.25") else BigDecimal("7.1")
        val monthlyRate = annualRatePct.divide(BigDecimalMath.HUNDRED, BigDecimalMath.CALC_CONTEXT)
            .divide(BigDecimal("12"), BigDecimalMath.CALC_CONTEXT)

        if (relevantTxns.isEmpty()) {
            val invested = asset.totalInvested.setScale(2, RoundingMode.HALF_UP)
            return AssetValuationSummary(
                assetId = asset.id,
                assetClass = asset.assetClass,
                valuationMethod = ValuationMethod.COST_BASIS_FALLBACK,
                isLiability = false,
                currency = asset.currency,
                fxRateToBase = fxRateToBase,
                totalQuantity = if (invested > BigDecimal.ZERO) BigDecimal.ONE else BigDecimal.ZERO,
                totalInvested = invested,
                totalInvestedBase = invested.multiply(fxRateToBase).setScale(2, RoundingMode.HALF_UP),
                averageCost = invested,
                currentUnitPrice = invested,
                currentValue = invested,
                currentValueBase = invested.multiply(fxRateToBase).setScale(2, RoundingMode.HALF_UP),
                hasMarketOrAppraisedValue = false,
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
                totalCharges = BigDecimal.ZERO,
                totalChargesBase = BigDecimal.ZERO,
                netTotalReturn = BigDecimal.ZERO,
                netTotalReturnBase = BigDecimal.ZERO,
                netTotalReturnPercent = null,
                xirrPercent = null,
                cagrPercent = null,
                stcgRealized = BigDecimal.ZERO,
                ltcgRealized = BigDecimal.ZERO,
                accruedInterest = BigDecimal.ZERO,
                projectedMaturityValue = null,
                status = if (invested > BigDecimal.ZERO) EngineAssetStatus.ACTIVE else EngineAssetStatus.CLOSED,
            )
        }

        val firstDate = relevantTxns.first().tradeDate
        var ym = YearMonth.from(firstDate)
        val endYm = YearMonth.from(asOfDate)

        val txnsByMonth = relevantTxns.groupBy { YearMonth.from(it.tradeDate) }
        var principalContributed = BigDecimal.ZERO
        var runningBalance = BigDecimal.ZERO
        var currentFyInterest = BigDecimal.ZERO
        var totalCapitalizedInterest = BigDecimal.ZERO
        var totalCharges = BigDecimal.ZERO

        while (!ym.isAfter(endYm)) {
            val monthTxns = txnsByMonth[ym].orEmpty()
            var explicitInterestInMonth = BigDecimal.ZERO

            // Apply transactions on days 1..5 before computing qualifying min balance
            for (tx in monthTxns.filter { it.tradeDate.dayOfMonth <= 5 }) {
                when (tx.type) {
                    EngineTransactionType.BUY, EngineTransactionType.TRANSFER_IN -> {
                        runningBalance = runningBalance.add(tx.netAmount)
                        principalContributed = principalContributed.add(tx.netAmount)
                    }
                    EngineTransactionType.SELL, EngineTransactionType.TRANSFER_OUT -> {
                        runningBalance = runningBalance.subtract(tx.netAmount).max(BigDecimal.ZERO)
                        principalContributed = principalContributed.subtract(tx.netAmount).max(BigDecimal.ZERO)
                    }
                    EngineTransactionType.INTEREST -> {
                        explicitInterestInMonth = explicitInterestInMonth.add(tx.netAmount)
                    }
                    EngineTransactionType.FEE, EngineTransactionType.TAX, EngineTransactionType.CHARGE -> {
                        totalCharges = totalCharges.add(tx.netAmount)
                        runningBalance = runningBalance.subtract(tx.netAmount).max(BigDecimal.ZERO)
                    }
                    else -> Unit
                }
            }

            var minQualifyingBalance = runningBalance
            // Apply transactions on days 6..monthEnd (withdrawals lower minQualifyingBalance; deposits earn from next month)
            for (tx in monthTxns.filter { it.tradeDate.dayOfMonth > 5 }) {
                when (tx.type) {
                    EngineTransactionType.BUY, EngineTransactionType.TRANSFER_IN -> {
                        runningBalance = runningBalance.add(tx.netAmount)
                        principalContributed = principalContributed.add(tx.netAmount)
                    }
                    EngineTransactionType.SELL, EngineTransactionType.TRANSFER_OUT -> {
                        runningBalance = runningBalance.subtract(tx.netAmount).max(BigDecimal.ZERO)
                        principalContributed = principalContributed.subtract(tx.netAmount).max(BigDecimal.ZERO)
                        minQualifyingBalance = minOf(minQualifyingBalance, runningBalance)
                    }
                    EngineTransactionType.INTEREST -> {
                        explicitInterestInMonth = explicitInterestInMonth.add(tx.netAmount)
                    }
                    EngineTransactionType.FEE, EngineTransactionType.TAX, EngineTransactionType.CHARGE -> {
                        totalCharges = totalCharges.add(tx.netAmount)
                        runningBalance = runningBalance.subtract(tx.netAmount).max(BigDecimal.ZERO)
                        minQualifyingBalance = minOf(minQualifyingBalance, runningBalance)
                    }
                    else -> Unit
                }
            }

            // Accrue monthly interest for completed months or current month up to asOfDate
            val isFullMonth = ym.isBefore(endYm) || asOfDate.dayOfMonth == ym.lengthOfMonth()
            if (isFullMonth && minQualifyingBalance > BigDecimal.ZERO && monthlyRate > BigDecimal.ZERO) {
                currentFyInterest = currentFyInterest.add(minQualifyingBalance.multiply(monthlyRate, BigDecimalMath.CALC_CONTEXT))
            }

            // If explicit INTEREST transaction exists in this month (e.g., March 31 passbook credit), use it cleanly
            if (explicitInterestInMonth > BigDecimal.ZERO) {
                runningBalance = runningBalance.add(explicitInterestInMonth)
                totalCapitalizedInterest = totalCapitalizedInterest.add(explicitInterestInMonth)
                if (ym.monthValue == 3) {
                    currentFyInterest = BigDecimal.ZERO
                }
            } else if (ym.monthValue == 3 && ym.isBefore(endYm)) {
                // Fiscal year-end capitalization on March 31
                val roundedFyInt = currentFyInterest.setScale(0, RoundingMode.HALF_UP)
                runningBalance = runningBalance.add(roundedFyInt)
                totalCapitalizedInterest = totalCapitalizedInterest.add(roundedFyInt)
                currentFyInterest = BigDecimal.ZERO
            }

            ym = ym.plusMonths(1)
        }

        val uncreditedAccrued = currentFyInterest.setScale(2, RoundingMode.HALF_UP)
        val latestVal = StrategySupport.resolveLatestValuation(valuations, asOfDate)
        val computedValue = runningBalance.add(uncreditedAccrued).setScale(2, RoundingMode.HALF_UP)
        val currentValue = if (latestVal != null && latestVal.totalValue > BigDecimal.ZERO && latestVal.valuationDate >= relevantTxns.last().tradeDate) {
            latestVal.totalValue.setScale(2, RoundingMode.HALF_UP)
        } else {
            computedValue
        }

        val totalInterestEarned = currentValue.subtract(principalContributed).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP)
        val (xirr, _) = StrategySupport.computeXirrAndCagr(
            relevantTxns,
            principalContributed,
            currentValue,
            asOfDate,
            skipAnalytics = !includeAnalytics,
        )

        return AssetValuationSummary(
            assetId = asset.id,
            assetClass = asset.assetClass,
            valuationMethod = ValuationMethod.FIXED_INCOME_ACCRUAL,
            isLiability = false,
            currency = asset.currency,
            fxRateToBase = fxRateToBase,
            totalQuantity = if (currentValue > BigDecimal.ZERO) BigDecimal.ONE else BigDecimal.ZERO,
            totalInvested = principalContributed.setScale(2, RoundingMode.HALF_UP),
            totalInvestedBase = principalContributed.multiply(fxRateToBase).setScale(2, RoundingMode.HALF_UP),
            averageCost = principalContributed.setScale(2, RoundingMode.HALF_UP),
            currentUnitPrice = currentValue,
            currentValue = currentValue,
            currentValueBase = currentValue.multiply(fxRateToBase).setScale(2, RoundingMode.HALF_UP),
            hasMarketOrAppraisedValue = true,
            unrealizedPnL = totalInterestEarned,
            unrealizedPnLBase = totalInterestEarned.multiply(fxRateToBase).setScale(2, RoundingMode.HALF_UP),
            unrealizedPnLPercent = BigDecimalMath.ratioPercent(totalInterestEarned, principalContributed),
            dayChangeAmount = null,
            dayChangeAmountBase = null,
            dayChangePercent = null,
            realizedPnL = BigDecimal.ZERO,
            realizedPnLBase = BigDecimal.ZERO,
            totalIncome = totalCapitalizedInterest.setScale(2, RoundingMode.HALF_UP),
            totalIncomeBase = totalCapitalizedInterest.multiply(fxRateToBase).setScale(2, RoundingMode.HALF_UP),
            totalCharges = totalCharges.setScale(2, RoundingMode.HALF_UP),
            totalChargesBase = totalCharges.multiply(fxRateToBase).setScale(2, RoundingMode.HALF_UP),
            netTotalReturn = totalInterestEarned.subtract(totalCharges).setScale(2, RoundingMode.HALF_UP),
            netTotalReturnBase = totalInterestEarned.subtract(totalCharges).multiply(fxRateToBase).setScale(2, RoundingMode.HALF_UP),
            netTotalReturnPercent = BigDecimalMath.ratioPercent(totalInterestEarned.subtract(totalCharges), principalContributed),
            xirrPercent = xirr,
            cagrPercent = null,
            stcgRealized = BigDecimal.ZERO,
            ltcgRealized = BigDecimal.ZERO,
            accruedInterest = uncreditedAccrued,
            projectedMaturityValue = null,
            priceSource = "PROVIDENT_ACCRUAL",
            status = if (currentValue > BigDecimal.ZERO) EngineAssetStatus.ACTIVE else EngineAssetStatus.CLOSED,
        )
    }

    private fun lastCouponAnniversary(
        startDate: LocalDate,
        frequency: CompoundingFrequency,
        asOfDate: LocalDate,
    ): LocalDate {
        val stepMonths = when (frequency) {
            CompoundingFrequency.MONTHLY -> 1L
            CompoundingFrequency.QUARTERLY -> 3L
            CompoundingFrequency.HALF_YEARLY -> 6L
            else -> 12L
        }
        var cursor = startDate
        while (!cursor.plusMonths(stepMonths).isAfter(asOfDate)) {
            cursor = cursor.plusMonths(stepMonths)
        }
        return cursor
    }
}
