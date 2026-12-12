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
import com.openfolio.finance.tax.IndianTaxRuleEngine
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
                context = context,
            )
        }

        val relevantTxns = transactions
            .filter { !it.tradeDate.isAfter(asOfDate) }
            .sortedWith(compareBy<EngineTransaction> { it.tradeDate }.thenBy { it.createdAt }.thenBy { it.id })

        return when (asset.assetClass) {
            EngineAssetClass.PPF, EngineAssetClass.EPF ->
                calculateProvidentFund(asset, relevantTxns, valuations, asOfDate, context)
            EngineAssetClass.RD ->
                calculateRecurringDeposit(asset, relevantTxns, valuations, asOfDate, context)
            else ->
                calculateFixedDepositOrHoldBond(asset, relevantTxns, valuations, asOfDate, context)
        }
    }

    private fun calculateMarketQuotedBond(
        asset: EngineAsset,
        transactions: List<EngineTransaction>,
        valuations: List<EngineValuationPoint>,
        marketQuote: MarketQuote?,
        asOfDate: LocalDate,
        context: EvaluationContext,
    ): AssetValuationSummary {
        val base = lotStrategy.calculate(
            asset = asset,
            transactions = transactions,
            valuations = valuations,
            marketQuote = marketQuote,
            asOfDate = asOfDate,
            context = context,
        )
        val fiParams = asset.parameters as? AssetParameters.FixedIncome
        val instrumentType = StrategySupport.resolveFixedIncomeInstrumentType(asset)
        val dayCount = resolveDayCountConvention(fiParams, instrumentType)
        val couponFreq = resolveCouponFrequency(fiParams, instrumentType)
        val warnings = base.warnings.toMutableList()
        val isUnknownBond = asset.assetClass == EngineAssetClass.BOND && instrumentType == FixedIncomeInstrumentType.UNKNOWN
        if (isUnknownBond) {
            warnings.add("Bond classification is unspecified; instrument treated as UNKNOWN (provisional accrual, TDS, and tax).")
        }

        val accruedUnrounded = if (fiParams != null && base.totalQuantity > BigDecimal.ZERO && fiParams.annualRatePct > BigDecimal.ZERO) {
            val face = fiParams.faceValue?.takeIf { it > BigDecimal.ZERO } ?: base.averageCost
            val start = fiParams.startDate ?: transactions.minOfOrNull { it.tradeDate } ?: asOfDate
            val effectiveAsOf = fiParams.maturityDate?.let { minOf(asOfDate, it) } ?: asOfDate
            val lastCoupon = lastCouponAnniversary(start, couponFreq, effectiveAsOf)
            val yearFraction = BigDecimalMath.dayCountFraction(lastCoupon, effectiveAsOf, dayCount)
            val grossAccrued = base.totalQuantity.multiply(face, BigDecimalMath.CALC_CONTEXT)
                .multiply(fiParams.annualRatePct.divide(BigDecimalMath.HUNDRED, BigDecimalMath.CALC_CONTEXT), BigDecimalMath.CALC_CONTEXT)
                .multiply(yearFraction, BigDecimalMath.CALC_CONTEXT)
            val tdsCut = resolveTdsDeduction(
                grossInterest = grossAccrued,
                instrumentType = instrumentType,
                explicitTds = fiParams.tdsDeducted,
                tdsRatePct = fiParams.tdsRatePct,
            )
            grossAccrued
                .subtract(tdsCut, BigDecimalMath.CALC_CONTEXT)
                .subtract(fiParams.accruedInterestPaidOnBuy, BigDecimalMath.CALC_CONTEXT)
                .max(BigDecimal.ZERO)
        } else {
            BigDecimal.ZERO
        }
        val accrued = accruedUnrounded.setScale(2, RoundingMode.HALF_UP)
        val accruedBase = if (base.isFxUnresolved) {
            BigDecimal.ZERO
        } else {
            accruedUnrounded.multiply(base.fxRateToBase, BigDecimalMath.CALC_CONTEXT).setScale(2, RoundingMode.HALF_UP)
        }
        val matured = fiParams?.maturityDate != null && !asOfDate.isBefore(fiParams.maturityDate) && base.totalQuantity > BigDecimal.ZERO
        val redemptionFace = fiParams?.faceValue?.takeIf { it > BigDecimal.ZERO } ?: base.averageCost
        val maturityEstimate = if (base.totalQuantity > BigDecimal.ZERO && redemptionFace > BigDecimal.ZERO) {
            base.totalQuantity.multiply(redemptionFace, BigDecimalMath.CALC_CONTEXT).setScale(2, RoundingMode.HALF_UP)
        } else {
            null
        }
        return base.copy(
            accruedInterest = accrued,
            accruedIncome = accrued,
            accruedIncomeBase = accruedBase,
            status = if (matured) EngineAssetStatus.MATURED else base.status,
            projectedMaturityValue = maturityEstimate,
            isProvisional = base.isProvisional || isUnknownBond,
            warnings = warnings.distinct(),
        )
    }

    private fun calculateFixedDepositOrHoldBond(
        asset: EngineAsset,
        relevantTxns: List<EngineTransaction>,
        valuations: List<EngineValuationPoint>,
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

        val params = asset.parameters as? AssetParameters.FixedIncome
        val customParams = asset.parameters as? AssetParameters.Custom
        val instrumentType = StrategySupport.resolveFixedIncomeInstrumentType(asset)
        val isUnknownBond = asset.assetClass == EngineAssetClass.BOND && instrumentType == FixedIncomeInstrumentType.UNKNOWN
        if (isUnknownBond) {
            warnings.add("Bond classification is unspecified; instrument treated as UNKNOWN (provisional accrual, TDS, and tax).")
        }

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
        val activePrincipalRaw = when {
            relevantTxns.isNotEmpty() && totalBought > BigDecimal.ZERO -> ledgerPrincipal
            params?.principal != null -> params.principal
            else -> snapshotPrincipal
        }.max(BigDecimal.ZERO)
        val activePrincipal = activePrincipalRaw.setScale(2, RoundingMode.HALF_UP)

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

        // For Sovereign Bonds & Corporate Debentures, coupons & maturity redemption accrue on Face Value (par)
        val faceValuePerUnit = params?.faceValue?.takeIf { it > BigDecimal.ZERO }
        val couponBase = if (asset.assetClass == EngineAssetClass.BOND && faceValuePerUnit != null) {
            val units = if (heldUnits > BigDecimal.ZERO) heldUnits else if (asset.totalQuantity > BigDecimal.ZERO) asset.totalQuantity else BigDecimal.ONE
            faceValuePerUnit.multiply(units, BigDecimalMath.CALC_CONTEXT)
        } else {
            activePrincipalRaw
        }

        val latestVal = StrategySupport.resolveLatestValuation(valuations, asOfDate)

        var accruedInterestRaw = BigDecimal.ZERO
        var capitalizedInterestRaw = BigDecimal.ZERO
        var currentValueRaw = activePrincipalRaw
        var valuationMethod = ValuationMethod.FIXED_INCOME_ACCRUAL
        var hasModelValue = false

        if (!isClosed && activePrincipalRaw > BigDecimal.ZERO) {
            if (latestVal != null && latestVal.totalValue > BigDecimal.ZERO &&
                (ratePct <= BigDecimal.ZERO || !effectiveDate.isAfter(latestVal.valuationDate))
            ) {
                currentValueRaw = latestVal.totalValue
                if (isCumulative) {
                    capitalizedInterestRaw = explicitInterest
                    accruedInterestRaw = currentValueRaw.subtract(activePrincipalRaw, BigDecimalMath.CALC_CONTEXT)
                        .subtract(capitalizedInterestRaw, BigDecimalMath.CALC_CONTEXT)
                        .max(BigDecimal.ZERO)
                } else {
                    accruedInterestRaw = currentValueRaw.subtract(activePrincipalRaw, BigDecimalMath.CALC_CONTEXT).max(BigDecimal.ZERO)
                }
                valuationMethod = ValuationMethod.VALUATION_SNAPSHOT
                hasModelValue = true
            } else if (ratePct > BigDecimal.ZERO && effectiveDate.isAfter(startDate)) {
                val factor = BigDecimalMath.compoundFactor(ratePct, compounding, startDate, effectiveDate, dayCount)
                if (isCumulative) {
                    val compounded = couponBase.multiply(factor, BigDecimalMath.CALC_CONTEXT)
                    val grossModelInterest = compounded.subtract(couponBase, BigDecimalMath.CALC_CONTEXT).max(BigDecimal.ZERO)
                    val tdsAmount = resolveTdsDeduction(grossModelInterest, instrumentType, explicitTds, tdsRatePct)
                    val netModelInterest = grossModelInterest
                        .subtract(tdsAmount, BigDecimalMath.CALC_CONTEXT)
                        .subtract(accruedPaidOnBuy, BigDecimalMath.CALC_CONTEXT)
                        .max(BigDecimal.ZERO)
                    val totalCumulativeInterest = maxOf(netModelInterest, explicitInterest)
                    capitalizedInterestRaw = explicitInterest
                    accruedInterestRaw = totalCumulativeInterest.subtract(explicitInterest, BigDecimalMath.CALC_CONTEXT).max(BigDecimal.ZERO)
                    val principalAtMaturedRedemption = if (asset.assetClass == EngineAssetClass.BOND &&
                        maturityDate != null && !asOfDate.isBefore(maturityDate) && faceValuePerUnit != null
                    ) {
                        couponBase
                    } else {
                        activePrincipalRaw
                    }
                    currentValueRaw = principalAtMaturedRedemption.add(totalCumulativeInterest, BigDecimalMath.CALC_CONTEXT)
                    hasModelValue = true
                } else {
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
                    val unpaid = grossUnpaid
                        .subtract(stubTds, BigDecimalMath.CALC_CONTEXT)
                        .subtract(accruedPaidOnBuy, BigDecimalMath.CALC_CONTEXT)
                        .max(BigDecimal.ZERO)
                    accruedInterestRaw = unpaid
                    val baseCarryingPrincipal = if (asset.assetClass == EngineAssetClass.BOND &&
                        maturityDate != null && !asOfDate.isBefore(maturityDate) && faceValuePerUnit != null
                    ) {
                        couponBase
                    } else {
                        activePrincipalRaw
                    }
                    currentValueRaw = baseCarryingPrincipal.add(unpaid, BigDecimalMath.CALC_CONTEXT)
                    hasModelValue = true
                }
            } else if (explicitInterest > BigDecimal.ZERO && isCumulative) {
                capitalizedInterestRaw = explicitInterest
                currentValueRaw = activePrincipalRaw.add(explicitInterest, BigDecimalMath.CALC_CONTEXT)
                accruedInterestRaw = BigDecimal.ZERO
                hasModelValue = true
            }
        } else if (isClosed) {
            currentValueRaw = BigDecimal.ZERO
            if (isCumulative) {
                capitalizedInterestRaw = explicitInterest
            }
            hasModelValue = true
        }

        val currentValue = currentValueRaw.setScale(2, RoundingMode.HALF_UP)
        val accruedInterest = accruedInterestRaw.setScale(2, RoundingMode.HALF_UP)
        val capitalizedIncome = capitalizedInterestRaw.setScale(2, RoundingMode.HALF_UP)
        val cashIncomeRaw = if (isCumulative) BigDecimal.ZERO else explicitInterest
        val cashIncome = cashIncomeRaw.setScale(2, RoundingMode.HALF_UP)

        val projectedMaturity = if (maturityDate != null && couponBase > BigDecimal.ZERO) {
            if (ratePct > BigDecimal.ZERO && isCumulative) {
                val matFactor = BigDecimalMath.compoundFactor(ratePct, compounding, startDate, maturityDate, dayCount)
                val matGross = couponBase.multiply(matFactor, BigDecimalMath.CALC_CONTEXT)
                val matGrossInt = matGross.subtract(couponBase, BigDecimalMath.CALC_CONTEXT).max(BigDecimal.ZERO)
                val matTds = resolveTdsDeduction(matGrossInt, instrumentType, explicitTds, tdsRatePct)
                matGross.subtract(matTds, BigDecimalMath.CALC_CONTEXT)
                    .subtract(accruedPaidOnBuy, BigDecimalMath.CALC_CONTEXT)
                    .max(BigDecimal.ZERO)
                    .setScale(2, RoundingMode.HALF_UP)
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

        val realizedPnLRaw = if (isClosed) {
            totalSold.subtract(totalBought, BigDecimalMath.CALC_CONTEXT)
        } else {
            BigDecimal.ZERO
        }
        val realizedPnL = realizedPnLRaw.setScale(2, RoundingMode.HALF_UP)

        val cgRule = StrategySupport.resolveCapitalGainsRule(asset, asOfDate)
        var stcgRealized = BigDecimal.ZERO
        var ltcgRealized = BigDecimal.ZERO
        var estimatedTaxTotal: BigDecimal? = null
        val transactionGains = if (isClosed && sells.isNotEmpty()) {
            val lastSell = sells.last()
            val qty = if (boughtQty > BigDecimal.ZERO) boughtQty else BigDecimal.ONE
            val taxOutcome = IndianTaxRuleEngine.evaluateSlice(
                asset = asset,
                buyDate = startDate,
                sellDate = lastSell.tradeDate,
                realizedGain = realizedPnLRaw,
                resolvedBondType = if (asset.assetClass == EngineAssetClass.BOND) instrumentType else null,
            )
            val holdingDays = ChronoUnit.DAYS.between(startDate, lastSell.tradeDate).coerceAtLeast(0L)
            when (taxOutcome.taxTerm) {
                TaxTerm.LONG_TERM -> ltcgRealized = realizedPnL
                TaxTerm.SHORT_TERM, TaxTerm.VDA_FLAT_30 -> stcgRealized = realizedPnL
                TaxTerm.EXEMPT, TaxTerm.UNKNOWN -> Unit
            }
            estimatedTaxTotal = taxOutcome.estimatedTax?.setScale(2, RoundingMode.HALF_UP)
            mapOf(
                lastSell.id to TransactionGainDetail(
                    transactionId = lastSell.id,
                    realizedGain = realizedPnL,
                    matchedCostBasis = totalBought.setScale(2, RoundingMode.HALF_UP),
                    stcgGain = stcgRealized,
                    ltcgGain = ltcgRealized,
                    holdingThresholdDays = cgRule.longTermThresholdDays,
                    isEquityAsset = cgRule.isEquity,
                    taxRuleDescription = taxOutcome.ruleDescription,
                    taxableGain = taxOutcome.taxableGain.setScale(2, RoundingMode.HALF_UP),
                    estimatedTax = taxOutcome.estimatedTax?.setScale(2, RoundingMode.HALF_UP),
                    isProvisionalTax = taxOutcome.isProvisional,
                    taxRuleVersion = taxOutcome.ruleVersion,
                    lotSlices = listOf(
                        RealizedLotSlice(
                            buyDate = startDate,
                            sellDate = lastSell.tradeDate,
                            quantity = qty,
                            costPerUnit = if (qty > BigDecimal.ZERO) totalBought.divide(qty, BigDecimalMath.CALC_CONTEXT) else totalBought,
                            costBasis = totalBought.setScale(2, RoundingMode.HALF_UP),
                            proceeds = totalSold.setScale(2, RoundingMode.HALF_UP),
                            realizedGain = realizedPnL,
                            holdingDays = holdingDays,
                            taxTerm = taxOutcome.taxTerm,
                            taxableGain = taxOutcome.taxableGain.setScale(2, RoundingMode.HALF_UP),
                            estimatedTax = taxOutcome.estimatedTax?.setScale(2, RoundingMode.HALF_UP),
                            taxRuleVersion = taxOutcome.ruleVersion,
                            isProvisionalTax = taxOutcome.isProvisional,
                        ),
                    ),
                ),
            )
        } else {
            emptyMap()
        }

        val unrealizedPnLRaw = if (hasModelValue && !isClosed) {
            currentValueRaw.subtract(activePrincipalRaw, BigDecimalMath.CALC_CONTEXT)
        } else if (ratePct > BigDecimal.ZERO) {
            BigDecimal.ZERO
        } else {
            null
        }
        val unrealizedPnL = unrealizedPnLRaw?.setScale(2, RoundingMode.HALF_UP)

        val investedBase = if (isFxUnresolved) {
            BigDecimal.ZERO
        } else {
            computeActivePrincipalBase(
                assetCurrency = asset.currency,
                activePrincipalRaw = activePrincipalRaw,
                buys = buys,
                sells = sells,
                baseCurrency = context.baseCurrency,
                historicalFxRates = context.historicalFxRates,
                fallbackFx = effectiveFx,
                warnings = warnings,
            ).setScale(2, RoundingMode.HALF_UP)
        }
        val currentBase = if (isFxUnresolved) BigDecimal.ZERO else currentValueRaw.multiply(effectiveFx, BigDecimalMath.CALC_CONTEXT).setScale(2, RoundingMode.HALF_UP)
        val unrealizedBase = if (isFxUnresolved) null else unrealizedPnLRaw?.multiply(effectiveFx, BigDecimalMath.CALC_CONTEXT)?.setScale(2, RoundingMode.HALF_UP)
        val realizedBase = if (isFxUnresolved) BigDecimal.ZERO else realizedPnLRaw.multiply(effectiveFx, BigDecimalMath.CALC_CONTEXT).setScale(2, RoundingMode.HALF_UP)
        val totalIncomeRaw = cashIncomeRaw // Capitalized/accrued interest already lives inside unrealizedPnL
        val totalIncomeScaled = cashIncome
        val totalChargesScaled = totalCharges.setScale(2, RoundingMode.HALF_UP)
        val netTotalReturnRaw = (unrealizedPnLRaw ?: BigDecimal.ZERO)
            .add(realizedPnLRaw, BigDecimalMath.CALC_CONTEXT)
            .add(totalIncomeRaw, BigDecimalMath.CALC_CONTEXT)
            .subtract(totalCharges, BigDecimalMath.CALC_CONTEXT)
        val netTotalReturn = netTotalReturnRaw.setScale(2, RoundingMode.HALF_UP)

        val analytics = StrategySupport.computeXirrAndCagr(
            transactions = relevantTxns,
            totalInvestedNative = activePrincipalRaw,
            terminalValueNative = currentValueRaw,
            asOfDate = asOfDate,
            skipAnalytics = !context.includeAnalytics,
            capitalizeInterest = isCumulative,
        )

        val displayQuantity = when {
            isClosed -> BigDecimal.ZERO
            asset.assetClass == EngineAssetClass.BOND && heldUnits > BigDecimal.ZERO -> heldUnits
            else -> BigDecimal.ONE
        }
        val displayAvgCost = if (displayQuantity > BigDecimal.ZERO) {
            activePrincipalRaw.divide(displayQuantity, 4, RoundingMode.HALF_UP)
        } else {
            BigDecimal.ZERO
        }
        val displayUnitPrice = if (displayQuantity > BigDecimal.ZERO) {
            currentValueRaw.divide(displayQuantity, 4, RoundingMode.HALF_UP)
        } else {
            currentValue
        }
        val sourceTag = when {
            !hasModelValue -> null
            valuationMethod == ValuationMethod.VALUATION_SNAPSHOT -> "VALUATION_SNAPSHOT"
            instrumentType == FixedIncomeInstrumentType.SOVEREIGN_BOND -> "SOVEREIGN_BOND_ACCRUAL"
            instrumentType == FixedIncomeInstrumentType.CORPORATE_DEBENTURE -> "DEBENTURE_ACCRUAL"
            instrumentType == FixedIncomeInstrumentType.UNKNOWN -> "UNKNOWN_BOND_PROVISIONAL"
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
            unrealizedPnLPercent = unrealizedPnLRaw?.let { BigDecimalMath.ratioPercent(it, activePrincipalRaw) },
            dayChangeAmount = null,
            dayChangeAmountBase = null,
            dayChangePercent = null,
            realizedPnL = realizedPnL,
            realizedPnLBase = realizedBase,
            totalIncome = totalIncomeScaled,
            totalIncomeBase = if (isFxUnresolved) BigDecimal.ZERO else totalIncomeRaw.multiply(effectiveFx, BigDecimalMath.CALC_CONTEXT).setScale(2, RoundingMode.HALF_UP),
            totalCharges = totalChargesScaled,
            totalChargesBase = if (isFxUnresolved) BigDecimal.ZERO else totalCharges.multiply(effectiveFx, BigDecimalMath.CALC_CONTEXT).setScale(2, RoundingMode.HALF_UP),
            netTotalReturn = netTotalReturn,
            netTotalReturnBase = if (isFxUnresolved) BigDecimal.ZERO else netTotalReturnRaw.multiply(effectiveFx, BigDecimalMath.CALC_CONTEXT).setScale(2, RoundingMode.HALF_UP),
            netTotalReturnPercent = if (totalBought > BigDecimal.ZERO) BigDecimalMath.ratioPercent(netTotalReturnRaw, totalBought) else null,
            xirrPercent = analytics.xirrPercent,
            cagrPercent = analytics.cagrPercent,
            xirrStatus = analytics.xirrStatus,
            stcgRealized = stcgRealized,
            ltcgRealized = ltcgRealized,
            accruedInterest = accruedInterest,
            projectedMaturityValue = projectedMaturity,
            priceSource = sourceTag,
            status = status,
            transactionGains = transactionGains,
            warnings = warnings.distinct(),
            isFxUnresolved = isFxUnresolved,
            isProvisional = isUnknownBond,
            cashIncome = cashIncome,
            cashIncomeBase = if (isFxUnresolved) BigDecimal.ZERO else cashIncomeRaw.multiply(effectiveFx, BigDecimalMath.CALC_CONTEXT).setScale(2, RoundingMode.HALF_UP),
            capitalizedIncome = capitalizedIncome,
            capitalizedIncomeBase = if (isFxUnresolved) BigDecimal.ZERO else capitalizedInterestRaw.multiply(effectiveFx, BigDecimalMath.CALC_CONTEXT).setScale(2, RoundingMode.HALF_UP),
            accruedIncome = accruedInterest,
            accruedIncomeBase = if (isFxUnresolved) BigDecimal.ZERO else accruedInterestRaw.multiply(effectiveFx, BigDecimalMath.CALC_CONTEXT).setScale(2, RoundingMode.HALF_UP),
            estimatedTax = estimatedTaxTotal,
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
        val netPrincipalRaw = totalDeposited.subtract(totalWithdrawn, BigDecimalMath.CALC_CONTEXT).max(BigDecimal.ZERO)
        val netPrincipal = netPrincipalRaw.setScale(2, RoundingMode.HALF_UP)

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
        val modelValueRaw = compoundedGross.subtract(tdsDeducted, BigDecimalMath.CALC_CONTEXT).max(netPrincipalRaw)
        val hasModel = !isClosed && (ratePct > BigDecimal.ZERO || latestVal != null || explicitInterest > BigDecimal.ZERO)

        val currentValueRaw = when {
            isClosed -> BigDecimal.ZERO
            latestVal != null && latestVal.totalValue > BigDecimal.ZERO && ratePct <= BigDecimal.ZERO ->
                latestVal.totalValue
            ratePct > BigDecimal.ZERO -> maxOf(modelValueRaw, netPrincipalRaw.add(explicitInterest, BigDecimalMath.CALC_CONTEXT))
            else -> netPrincipalRaw.add(explicitInterest, BigDecimalMath.CALC_CONTEXT)
        }
        val currentValue = currentValueRaw.setScale(2, RoundingMode.HALF_UP)
        val totalInterestRaw = currentValueRaw.subtract(netPrincipalRaw, BigDecimalMath.CALC_CONTEXT).max(BigDecimal.ZERO)
        val capitalizedRaw = minOf(explicitInterest, totalInterestRaw)
        val accruedUncreditedRaw = totalInterestRaw.subtract(capitalizedRaw, BigDecimalMath.CALC_CONTEXT).max(BigDecimal.ZERO)
        val accrued = accruedUncreditedRaw.setScale(2, RoundingMode.HALF_UP)
        val capitalized = capitalizedRaw.setScale(2, RoundingMode.HALF_UP)
        val unrealizedRaw = if (hasModel && !isClosed) totalInterestRaw else null
        val unrealized = unrealizedRaw?.setScale(2, RoundingMode.HALF_UP)

        val isMatured = !isClosed && maturityDate != null && !asOfDate.isBefore(maturityDate)
        val status = when {
            isClosed -> EngineAssetStatus.SOLD
            isMatured -> EngineAssetStatus.MATURED
            netPrincipal > BigDecimal.ZERO -> EngineAssetStatus.ACTIVE
            else -> EngineAssetStatus.CLOSED
        }

        val analytics = StrategySupport.computeXirrAndCagr(
            relevantTxns,
            netPrincipalRaw,
            currentValueRaw,
            asOfDate,
            skipAnalytics = !context.includeAnalytics,
            capitalizeInterest = true,
        )

        val investedBase = if (isFxUnresolved) {
            BigDecimal.ZERO
        } else {
            computeActivePrincipalBase(
                assetCurrency = asset.currency,
                activePrincipalRaw = netPrincipalRaw,
                buys = deposits,
                sells = withdrawals,
                baseCurrency = context.baseCurrency,
                historicalFxRates = context.historicalFxRates,
                fallbackFx = effectiveFx,
                warnings = warnings,
            ).setScale(2, RoundingMode.HALF_UP)
        }
        val netReturnRaw = (unrealizedRaw ?: BigDecimal.ZERO).subtract(totalCharges, BigDecimalMath.CALC_CONTEXT)

        return AssetValuationSummary(
            assetId = asset.id,
            assetClass = asset.assetClass,
            valuationMethod = if (hasModel) ValuationMethod.FIXED_INCOME_ACCRUAL else ValuationMethod.COST_BASIS_FALLBACK,
            isLiability = false,
            currency = asset.currency,
            fxRateToBase = effectiveFx,
            totalQuantity = if (isClosed) BigDecimal.ZERO else BigDecimal.ONE,
            totalInvested = netPrincipal,
            totalInvestedBase = investedBase,
            averageCost = netPrincipal,
            currentUnitPrice = currentValue,
            currentValue = currentValue,
            currentValueBase = if (isFxUnresolved) BigDecimal.ZERO else currentValueRaw.multiply(effectiveFx, BigDecimalMath.CALC_CONTEXT).setScale(2, RoundingMode.HALF_UP),
            hasMarketOrAppraisedValue = hasModel,
            unrealizedPnL = unrealized,
            unrealizedPnLBase = if (isFxUnresolved) null else unrealizedRaw?.multiply(effectiveFx, BigDecimalMath.CALC_CONTEXT)?.setScale(2, RoundingMode.HALF_UP),
            unrealizedPnLPercent = unrealizedRaw?.let { BigDecimalMath.ratioPercent(it, netPrincipalRaw) },
            dayChangeAmount = null,
            dayChangeAmountBase = null,
            dayChangePercent = null,
            realizedPnL = BigDecimal.ZERO,
            realizedPnLBase = BigDecimal.ZERO,
            totalIncome = BigDecimal.ZERO, // Capitalized/accrued interest is already reflected in currentValue/unrealizedPnL
            totalIncomeBase = BigDecimal.ZERO,
            totalCharges = totalCharges.setScale(2, RoundingMode.HALF_UP),
            totalChargesBase = if (isFxUnresolved) BigDecimal.ZERO else totalCharges.multiply(effectiveFx, BigDecimalMath.CALC_CONTEXT).setScale(2, RoundingMode.HALF_UP),
            netTotalReturn = netReturnRaw.setScale(2, RoundingMode.HALF_UP),
            netTotalReturnBase = if (isFxUnresolved) BigDecimal.ZERO else netReturnRaw.multiply(effectiveFx, BigDecimalMath.CALC_CONTEXT).setScale(2, RoundingMode.HALF_UP),
            netTotalReturnPercent = if (totalDeposited > BigDecimal.ZERO) BigDecimalMath.ratioPercent(netReturnRaw, totalDeposited) else null,
            xirrPercent = analytics.xirrPercent,
            cagrPercent = null,
            xirrStatus = analytics.xirrStatus,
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
            warnings = warnings.distinct(),
            isFxUnresolved = isFxUnresolved,
            cashIncome = BigDecimal.ZERO,
            cashIncomeBase = BigDecimal.ZERO,
            capitalizedIncome = capitalized,
            capitalizedIncomeBase = if (isFxUnresolved) BigDecimal.ZERO else capitalizedRaw.multiply(effectiveFx, BigDecimalMath.CALC_CONTEXT).setScale(2, RoundingMode.HALF_UP),
            accruedIncome = accrued,
            accruedIncomeBase = if (isFxUnresolved) BigDecimal.ZERO else accruedUncreditedRaw.multiply(effectiveFx, BigDecimalMath.CALC_CONTEXT).setScale(2, RoundingMode.HALF_UP),
        )
    }

    /**
     * Implements Indian PPF / EPF interest calculation:
     * Monthly interest = lowest balance between 5th and end of month * (rate / 12).
     * Capitalized annually on March 31 (or replaced by explicit INTEREST entry for that fiscal year,
     * including delayed passbook credits posted in subsequent months without double-counting).
     */
    private fun calculateProvidentFund(
        asset: EngineAsset,
        relevantTxns: List<EngineTransaction>,
        valuations: List<EngineValuationPoint>,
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

        val params = asset.parameters as? AssetParameters.ProvidentFund
        val annualRatePct = params?.annualRatePct ?: if (asset.assetClass == EngineAssetClass.EPF) BigDecimal("8.25") else BigDecimal("7.1")
        val monthlyRate = annualRatePct.divide(BigDecimalMath.HUNDRED, BigDecimalMath.CALC_CONTEXT)
            .divide(BigDecimal("12"), BigDecimalMath.CALC_CONTEXT)

        if (relevantTxns.isEmpty()) {
            val investedRaw = asset.totalInvested
            val invested = investedRaw.setScale(2, RoundingMode.HALF_UP)
            return AssetValuationSummary(
                assetId = asset.id,
                assetClass = asset.assetClass,
                valuationMethod = ValuationMethod.COST_BASIS_FALLBACK,
                isLiability = false,
                currency = asset.currency,
                fxRateToBase = effectiveFx,
                totalQuantity = if (invested > BigDecimal.ZERO) BigDecimal.ONE else BigDecimal.ZERO,
                totalInvested = invested,
                totalInvestedBase = if (isFxUnresolved) BigDecimal.ZERO else investedRaw.multiply(effectiveFx, BigDecimalMath.CALC_CONTEXT).setScale(2, RoundingMode.HALF_UP),
                averageCost = invested,
                currentUnitPrice = invested,
                currentValue = invested,
                currentValueBase = if (isFxUnresolved) BigDecimal.ZERO else investedRaw.multiply(effectiveFx, BigDecimalMath.CALC_CONTEXT).setScale(2, RoundingMode.HALF_UP),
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
                warnings = warnings.distinct(),
                isFxUnresolved = isFxUnresolved,
            )
        }

        val firstDate = relevantTxns.first().tradeDate
        val firstYm = YearMonth.from(firstDate)
        var ym = firstYm
        val endYm = YearMonth.from(asOfDate)

        // Pre-match explicit INTEREST transactions to fiscal years ending March 31 so delayed credits
        // (e.g. EPF interest credited in Aug/Oct for prior FY ending March 31) replace modeled FY interest once.
        val interestTxns = relevantTxns.filter { it.type == EngineTransactionType.INTEREST }
        val marchExplicitFySet = interestTxns
            .filter { it.tradeDate.monthValue == 3 }
            .map { it.tradeDate.year }
            .toSet()

        val settledExplicitFyAmount = mutableMapOf<Int, BigDecimal>()
        val midYearExplicitInterestByYm = mutableMapOf<YearMonth, BigDecimal>()
        val midYearExplicitByCurrFy = mutableMapOf<Int, BigDecimal>()

        for (tx in interestTxns) {
            val txYm = YearMonth.from(tx.tradeDate)
            if (tx.tradeDate.monthValue == 3) {
                val fyEnd = tx.tradeDate.year
                settledExplicitFyAmount[fyEnd] = (settledExplicitFyAmount[fyEnd] ?: BigDecimal.ZERO).add(tx.netAmount)
            } else {
                val currFyEnd = if (tx.tradeDate.monthValue >= 4) tx.tradeDate.year + 1 else tx.tradeDate.year
                val prevFyEnd = currFyEnd - 1
                val prevMarchYm = YearMonth.of(prevFyEnd, 3)
                if (!firstYm.isAfter(prevMarchYm) && prevFyEnd !in marchExplicitFySet && prevMarchYm.isBefore(endYm)) {
                    settledExplicitFyAmount[prevFyEnd] = (settledExplicitFyAmount[prevFyEnd] ?: BigDecimal.ZERO).add(tx.netAmount)
                } else {
                    midYearExplicitInterestByYm[txYm] = (midYearExplicitInterestByYm[txYm] ?: BigDecimal.ZERO).add(tx.netAmount)
                    midYearExplicitByCurrFy[currFyEnd] = (midYearExplicitByCurrFy[currFyEnd] ?: BigDecimal.ZERO).add(tx.netAmount)
                }
            }
        }

        val txnsByMonth = relevantTxns.groupBy { YearMonth.from(it.tradeDate) }
        var principalContributed = BigDecimal.ZERO
        var runningBalance = BigDecimal.ZERO
        var currentFyInterest = BigDecimal.ZERO
        var totalCapitalizedInterest = BigDecimal.ZERO
        var totalCharges = BigDecimal.ZERO

        while (!ym.isAfter(endYm)) {
            val monthTxns = txnsByMonth[ym].orEmpty()

            // Apply deposits/withdrawals/charges on days 1..5 before computing qualifying min balance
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
                    EngineTransactionType.FEE, EngineTransactionType.TAX, EngineTransactionType.CHARGE -> {
                        totalCharges = totalCharges.add(tx.netAmount)
                        runningBalance = runningBalance.subtract(tx.netAmount).max(BigDecimal.ZERO)
                    }
                    else -> Unit
                }
            }

            var minQualifyingBalance = runningBalance
            // Apply deposits/withdrawals/charges on days 6..monthEnd (withdrawals lower minQualifyingBalance)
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

            // Same-FY mid-year explicit INTEREST (not settling a prior closed FY)
            val midYearExplicit = midYearExplicitInterestByYm[ym] ?: BigDecimal.ZERO
            if (midYearExplicit > BigDecimal.ZERO) {
                runningBalance = runningBalance.add(midYearExplicit)
                totalCapitalizedInterest = totalCapitalizedInterest.add(midYearExplicit)
                currentFyInterest = currentFyInterest.subtract(midYearExplicit).max(BigDecimal.ZERO)
            }

            // March 31 FY capitalization (either explicit passbook credit settled to this FY or modeled FY interest)
            if (ym.monthValue == 3) {
                val settledForThisFy = settledExplicitFyAmount[ym.year]
                if (settledForThisFy != null && settledForThisFy > BigDecimal.ZERO) {
                    runningBalance = runningBalance.add(settledForThisFy)
                    totalCapitalizedInterest = totalCapitalizedInterest.add(settledForThisFy)
                    currentFyInterest = BigDecimal.ZERO
                } else if (ym.isBefore(endYm) || asOfDate.dayOfMonth == ym.lengthOfMonth()) {
                    val roundedFyInt = currentFyInterest.setScale(0, RoundingMode.HALF_UP)
                    runningBalance = runningBalance.add(roundedFyInt)
                    totalCapitalizedInterest = totalCapitalizedInterest.add(roundedFyInt)
                    currentFyInterest = BigDecimal.ZERO
                }
            }

            ym = ym.plusMonths(1)
        }

        val uncreditedAccruedRaw = currentFyInterest
        val uncreditedAccrued = uncreditedAccruedRaw.setScale(2, RoundingMode.HALF_UP)
        val latestVal = StrategySupport.resolveLatestValuation(valuations, asOfDate)
        val computedValueRaw = runningBalance.add(uncreditedAccruedRaw, BigDecimalMath.CALC_CONTEXT)
        val currentValueRaw = if (latestVal != null && latestVal.totalValue > BigDecimal.ZERO && latestVal.valuationDate >= relevantTxns.last().tradeDate) {
            latestVal.totalValue
        } else {
            computedValueRaw
        }
        val currentValue = currentValueRaw.setScale(2, RoundingMode.HALF_UP)

        val totalInterestEarnedRaw = currentValueRaw.subtract(principalContributed, BigDecimalMath.CALC_CONTEXT).max(BigDecimal.ZERO)
        val totalInterestEarned = totalInterestEarnedRaw.setScale(2, RoundingMode.HALF_UP)
        val analytics = StrategySupport.computeXirrAndCagr(
            relevantTxns,
            principalContributed,
            currentValueRaw,
            asOfDate,
            skipAnalytics = !context.includeAnalytics,
            capitalizeInterest = true,
        )

        val capitalizedScaled = totalCapitalizedInterest.setScale(2, RoundingMode.HALF_UP)
        val netReturnRaw = totalInterestEarnedRaw.subtract(totalCharges, BigDecimalMath.CALC_CONTEXT)
        val deposits = relevantTxns.filter { it.type == EngineTransactionType.BUY || it.type == EngineTransactionType.TRANSFER_IN }
        val withdrawals = relevantTxns.filter { it.type == EngineTransactionType.SELL || it.type == EngineTransactionType.TRANSFER_OUT }
        val investedBase = if (isFxUnresolved) {
            BigDecimal.ZERO
        } else {
            computeActivePrincipalBase(
                assetCurrency = asset.currency,
                activePrincipalRaw = principalContributed,
                buys = deposits,
                sells = withdrawals,
                baseCurrency = context.baseCurrency,
                historicalFxRates = context.historicalFxRates,
                fallbackFx = effectiveFx,
                warnings = warnings,
            ).setScale(2, RoundingMode.HALF_UP)
        }

        return AssetValuationSummary(
            assetId = asset.id,
            assetClass = asset.assetClass,
            valuationMethod = ValuationMethod.FIXED_INCOME_ACCRUAL,
            isLiability = false,
            currency = asset.currency,
            fxRateToBase = effectiveFx,
            totalQuantity = if (currentValue > BigDecimal.ZERO) BigDecimal.ONE else BigDecimal.ZERO,
            totalInvested = principalContributed.setScale(2, RoundingMode.HALF_UP),
            totalInvestedBase = investedBase,
            averageCost = principalContributed.setScale(2, RoundingMode.HALF_UP),
            currentUnitPrice = currentValue,
            currentValue = currentValue,
            currentValueBase = if (isFxUnresolved) BigDecimal.ZERO else currentValueRaw.multiply(effectiveFx, BigDecimalMath.CALC_CONTEXT).setScale(2, RoundingMode.HALF_UP),
            hasMarketOrAppraisedValue = true,
            unrealizedPnL = totalInterestEarned,
            unrealizedPnLBase = if (isFxUnresolved) null else totalInterestEarnedRaw.multiply(effectiveFx, BigDecimalMath.CALC_CONTEXT).setScale(2, RoundingMode.HALF_UP),
            unrealizedPnLPercent = BigDecimalMath.ratioPercent(totalInterestEarnedRaw, principalContributed),
            dayChangeAmount = null,
            dayChangeAmountBase = null,
            dayChangePercent = null,
            realizedPnL = BigDecimal.ZERO,
            realizedPnLBase = BigDecimal.ZERO,
            totalIncome = BigDecimal.ZERO, // Capitalized/accrued interest is already included in currentValue & unrealizedPnL
            totalIncomeBase = BigDecimal.ZERO,
            totalCharges = totalCharges.setScale(2, RoundingMode.HALF_UP),
            totalChargesBase = if (isFxUnresolved) BigDecimal.ZERO else totalCharges.multiply(effectiveFx, BigDecimalMath.CALC_CONTEXT).setScale(2, RoundingMode.HALF_UP),
            netTotalReturn = netReturnRaw.setScale(2, RoundingMode.HALF_UP),
            netTotalReturnBase = if (isFxUnresolved) BigDecimal.ZERO else netReturnRaw.multiply(effectiveFx, BigDecimalMath.CALC_CONTEXT).setScale(2, RoundingMode.HALF_UP),
            netTotalReturnPercent = BigDecimalMath.ratioPercent(netReturnRaw, principalContributed),
            xirrPercent = analytics.xirrPercent,
            cagrPercent = null,
            xirrStatus = analytics.xirrStatus,
            stcgRealized = BigDecimal.ZERO,
            ltcgRealized = BigDecimal.ZERO,
            accruedInterest = uncreditedAccrued,
            projectedMaturityValue = null,
            priceSource = "PROVIDENT_ACCRUAL",
            status = if (currentValue > BigDecimal.ZERO) EngineAssetStatus.ACTIVE else EngineAssetStatus.CLOSED,
            warnings = warnings.distinct(),
            isFxUnresolved = isFxUnresolved,
            cashIncome = BigDecimal.ZERO,
            cashIncomeBase = BigDecimal.ZERO,
            capitalizedIncome = capitalizedScaled,
            capitalizedIncomeBase = if (isFxUnresolved) BigDecimal.ZERO else totalCapitalizedInterest.multiply(effectiveFx, BigDecimalMath.CALC_CONTEXT).setScale(2, RoundingMode.HALF_UP),
            accruedIncome = uncreditedAccrued,
            accruedIncomeBase = if (isFxUnresolved) BigDecimal.ZERO else uncreditedAccruedRaw.multiply(effectiveFx, BigDecimalMath.CALC_CONTEXT).setScale(2, RoundingMode.HALF_UP),
        )
    }

    private fun computeActivePrincipalBase(
        assetCurrency: String,
        activePrincipalRaw: BigDecimal,
        buys: List<EngineTransaction>,
        sells: List<EngineTransaction>,
        baseCurrency: String,
        historicalFxRates: Map<String, java.util.NavigableMap<LocalDate, BigDecimal>>,
        fallbackFx: BigDecimal,
        warnings: MutableList<String>,
    ): BigDecimal {
        if (assetCurrency.equals(baseCurrency, ignoreCase = true) || activePrincipalRaw <= BigDecimal.ZERO) {
            return activePrincipalRaw.multiply(fallbackFx, BigDecimalMath.CALC_CONTEXT)
        }
        var totalInflowNative = BigDecimal.ZERO
        var totalInflowBase = BigDecimal.ZERO
        for (buy in buys) {
            val txFx = StrategySupport.resolveTransactionFxRate(
                tx = buy,
                baseCurrency = baseCurrency,
                historicalFxRates = historicalFxRates,
                fallbackCurrentFx = fallbackFx,
                warnings = warnings,
            ) ?: fallbackFx
            val txBase = buy.baseCurrencyAmount?.takeIf { it > BigDecimal.ZERO }
                ?: buy.netAmount.multiply(txFx, BigDecimalMath.CALC_CONTEXT)
            totalInflowNative = totalInflowNative.add(buy.netAmount)
            totalInflowBase = totalInflowBase.add(txBase)
        }
        if (totalInflowNative <= BigDecimal.ZERO) {
            return activePrincipalRaw.multiply(fallbackFx, BigDecimalMath.CALC_CONTEXT)
        }
        val weightedFx = totalInflowBase.divide(totalInflowNative, BigDecimalMath.CALC_CONTEXT)
        return activePrincipalRaw.multiply(weightedFx, BigDecimalMath.CALC_CONTEXT)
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
