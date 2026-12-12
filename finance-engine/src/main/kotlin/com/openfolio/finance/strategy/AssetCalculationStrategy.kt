package com.openfolio.finance.strategy

import com.openfolio.finance.math.BigDecimalMath
import com.openfolio.finance.math.CashflowPoint
import com.openfolio.finance.math.ReturnAnalyticsCalculator
import com.openfolio.finance.model.AssetParameters
import com.openfolio.finance.model.AssetValuationSummary
import com.openfolio.finance.model.CapitalGainsRule
import com.openfolio.finance.model.EngineAsset
import com.openfolio.finance.model.EngineAssetClass
import com.openfolio.finance.model.EngineTransaction
import com.openfolio.finance.model.EngineTransactionType
import com.openfolio.finance.model.EngineValuationPoint
import com.openfolio.finance.model.FixedIncomeInstrumentType
import com.openfolio.finance.model.FxDecomposition
import com.openfolio.finance.model.MarketQuote
import com.openfolio.finance.model.XirrStatus
import com.openfolio.finance.tax.IndianTaxRuleEngine
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.NavigableMap

data class EvaluationContext(
    val baseCurrency: String = "INR",
    val fxRateToBase: BigDecimal? = null,
    val historicalFxRates: Map<String, NavigableMap<LocalDate, BigDecimal>> = emptyMap(),
    val includeAnalytics: Boolean = true,
)

interface AssetCalculationStrategy {
    fun calculate(
        asset: EngineAsset,
        transactions: List<EngineTransaction>,
        valuations: List<EngineValuationPoint>,
        marketQuote: MarketQuote?,
        asOfDate: LocalDate,
        fxRateToBase: BigDecimal,
    ): AssetValuationSummary

    fun calculate(
        asset: EngineAsset,
        transactions: List<EngineTransaction>,
        valuations: List<EngineValuationPoint>,
        marketQuote: MarketQuote?,
        asOfDate: LocalDate,
        fxRateToBase: BigDecimal,
        includeAnalytics: Boolean,
    ): AssetValuationSummary = calculate(asset, transactions, valuations, marketQuote, asOfDate, fxRateToBase)

    fun calculate(
        asset: EngineAsset,
        transactions: List<EngineTransaction>,
        valuations: List<EngineValuationPoint>,
        marketQuote: MarketQuote?,
        asOfDate: LocalDate,
        context: EvaluationContext,
    ): AssetValuationSummary = calculate(
        asset = asset,
        transactions = transactions,
        valuations = valuations,
        marketQuote = marketQuote,
        asOfDate = asOfDate,
        fxRateToBase = context.fxRateToBase ?: BigDecimal.ONE,
        includeAnalytics = context.includeAnalytics,
    )
}

internal object StrategySupport {
    private const val STALE_MARKET_HOURS = 24L
    const val REAL_ESTATE_REMINDER_DAYS = 180L
    const val VEHICLE_AUTO_REMINDER_DAYS = 365L

    data class QuoteStaleness(
        val isStale: Boolean,
        val ageHours: Long?,
    )

    data class ResolvedFxAndQuote(
        val effectiveFx: BigDecimal?,
        val isFxUnresolved: Boolean,
        val validatedQuote: MarketQuote?,
    )

    data class AnalyticsOutcome(
        val xirrPercent: BigDecimal?,
        val cagrPercent: BigDecimal?,
        val xirrStatus: XirrStatus?,
    )

    fun resolveFxAndValidateQuote(
        asset: EngineAsset,
        marketQuote: MarketQuote?,
        asOfDate: LocalDate,
        context: EvaluationContext,
        warnings: MutableList<String>,
    ): ResolvedFxAndQuote {
        val assetCurrency = asset.currency.trim().uppercase().ifBlank { context.baseCurrency }
        val baseCurrency = context.baseCurrency.trim().uppercase().ifBlank { "INR" }

        // Validate quote currency against asset currency
        val validatedQuote = if (marketQuote != null) {
            val quoteCurrency = marketQuote.currency.trim().uppercase().ifBlank { assetCurrency }
            if (quoteCurrency == assetCurrency) {
                marketQuote
            } else {
                // Attempt explicit conversion only if both currencies exist in historicalFxRates
                val qToBase = if (quoteCurrency == baseCurrency) BigDecimal.ONE
                else context.historicalFxRates[quoteCurrency]?.floorEntry(asOfDate)?.value?.takeIf { it > BigDecimal.ZERO }
                val aToBase = if (assetCurrency == baseCurrency) BigDecimal.ONE
                else context.fxRateToBase?.takeIf { it > BigDecimal.ZERO }
                    ?: context.historicalFxRates[assetCurrency]?.floorEntry(asOfDate)?.value?.takeIf { it > BigDecimal.ZERO }

                if (qToBase != null && aToBase != null) {
                    val conv = qToBase.divide(aToBase, BigDecimalMath.CALC_CONTEXT)
                    marketQuote.copy(
                        unitPrice = marketQuote.unitPrice.multiply(conv, BigDecimalMath.CALC_CONTEXT),
                        previousClosePrice = marketQuote.previousClosePrice?.multiply(conv, BigDecimalMath.CALC_CONTEXT),
                        currency = assetCurrency,
                        fxRateToBase = aToBase,
                    )
                } else {
                    warnings.add(
                        "Quote currency ($quoteCurrency) does not match asset currency ($assetCurrency) and FX conversion is unavailable; quote ignored.",
                    )
                    null
                }
            }
        } else {
            null
        }

        if (assetCurrency.equals(baseCurrency, ignoreCase = true)) {
            return ResolvedFxAndQuote(
                effectiveFx = BigDecimal.ONE,
                isFxUnresolved = false,
                validatedQuote = validatedQuote,
            )
        }

        // Priority: 1. Explicit context/table FX rate, 2. Historical FX rate <= asOfDate, 3. Validated quote FX
        val tableOrExplicitFx = context.fxRateToBase?.takeIf { it > BigDecimal.ZERO }
        val historicalAsOfFx = context.historicalFxRates[assetCurrency]?.floorEntry(asOfDate)?.value?.takeIf { it > BigDecimal.ZERO }
        val quoteFx = validatedQuote?.fxRateToBase?.takeIf { it > BigDecimal.ZERO }

        val effectiveFx = tableOrExplicitFx ?: historicalAsOfFx ?: quoteFx
        val unresolved = effectiveFx == null
        if (unresolved) {
            warnings.add("Missing FX rate for $assetCurrency -> $baseCurrency; base-currency valuation is unresolved.")
        }

        return ResolvedFxAndQuote(
            effectiveFx = effectiveFx,
            isFxUnresolved = unresolved,
            validatedQuote = validatedQuote,
        )
    }

    fun resolveTransactionFxRate(
        tx: EngineTransaction,
        baseCurrency: String,
        historicalFxRates: Map<String, NavigableMap<LocalDate, BigDecimal>>,
        fallbackCurrentFx: BigDecimal?,
        warnings: MutableList<String>,
    ): BigDecimal? {
        val txCurrency = tx.currency.trim().uppercase().ifBlank { baseCurrency }
        if (txCurrency.equals(baseCurrency, ignoreCase = true)) return BigDecimal.ONE

        val baseAmt = tx.baseCurrencyAmount?.takeIf { it > BigDecimal.ZERO }
        if (baseAmt != null && tx.netAmount > BigDecimal.ZERO) {
            return baseAmt.divide(tx.netAmount, BigDecimalMath.CALC_CONTEXT)
        }
        tx.fxRate?.takeIf { it > BigDecimal.ZERO }?.let { return it }

        val historical = historicalFxRates[txCurrency]?.floorEntry(tx.tradeDate)?.value?.takeIf { it > BigDecimal.ZERO }
        if (historical != null) return historical

        if (fallbackCurrentFx != null && fallbackCurrentFx > BigDecimal.ZERO) {
            warnings.add("Missing historical FX rate for $txCurrency on ${tx.tradeDate}; using spot FX for cost basis.")
            return fallbackCurrentFx
        }
        return null
    }

    fun resolveLatestValuation(
        valuations: List<EngineValuationPoint>,
        asOfDate: LocalDate,
    ): EngineValuationPoint? =
        valuations
            .filter { !it.valuationDate.isAfter(asOfDate) }
            .maxWithOrNull(compareBy<EngineValuationPoint> { it.valuationDate }.thenBy { it.createdAt })

    fun evaluateMarketQuoteStaleness(
        assetClass: EngineAssetClass,
        updatedAtMillis: Long?,
        priceDate: LocalDate?,
        asOfDate: LocalDate,
        nowMillis: Long = System.currentTimeMillis(),
    ): QuoteStaleness {
        if (!assetClass.isMarketPriced && assetClass != EngineAssetClass.BOND) {
            return QuoteStaleness(isStale = false, ageHours = null)
        }

        val effectivePriceDate = priceDate ?: updatedAtMillis?.takeIf { it > 0L }?.let {
            java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneOffset.UTC).toLocalDate()
        }

        val isWeekendAfterFridayQuote = assetClass != EngineAssetClass.CRYPTO &&
            effectivePriceDate != null &&
            effectivePriceDate.dayOfWeek == java.time.DayOfWeek.FRIDAY &&
            (asOfDate.dayOfWeek == java.time.DayOfWeek.SATURDAY || asOfDate.dayOfWeek == java.time.DayOfWeek.SUNDAY) &&
            ChronoUnit.DAYS.between(effectivePriceDate, asOfDate) <= 2L

        if (updatedAtMillis != null && updatedAtMillis > 0L) {
            val referenceMillis = if (asOfDate == LocalDate.now()) {
                nowMillis
            } else {
                asOfDate.atTime(23, 59, 59).toInstant(java.time.ZoneOffset.UTC).toEpochMilli()
            }
            val ageHours = ((referenceMillis - updatedAtMillis).coerceAtLeast(0L)) / 3_600_000L
            val stale = if (isWeekendAfterFridayQuote) {
                false
            } else {
                ageHours > STALE_MARKET_HOURS
            }
            return QuoteStaleness(isStale = stale, ageHours = ageHours)
        }

        if (effectivePriceDate != null) {
            val dayDiff = ChronoUnit.DAYS.between(effectivePriceDate, asOfDate).coerceAtLeast(0L)
            val stale = !isWeekendAfterFridayQuote && dayDiff > 1L
            return QuoteStaleness(isStale = stale, ageHours = dayDiff * 24L)
        }

        return QuoteStaleness(isStale = true, ageHours = null)
    }

    fun evaluateManualValuationReminder(
        lastValuationDate: LocalDate?,
        earliestTxnDate: LocalDate?,
        asOfDate: LocalDate,
        intervalDays: Long,
        snoozeUntil: LocalDate?,
    ): Pair<Boolean, Long?> {
        val reference = lastValuationDate ?: earliestTxnDate ?: return false to null
        val daysSince = ChronoUnit.DAYS.between(reference, asOfDate).coerceAtLeast(0L)
        if (snoozeUntil != null && !asOfDate.isAfter(snoozeUntil)) {
            return false to daysSince
        }
        return (daysSince >= intervalDays) to daysSince
    }

    fun computeWeightedHistoricalFxRate(
        transactions: List<EngineTransaction>,
        baseCurrency: String,
        historicalFxRates: Map<String, NavigableMap<LocalDate, BigDecimal>>,
        fallbackRate: BigDecimal?,
        warnings: MutableList<String> = mutableListOf(),
    ): BigDecimal? {
        var nativeSum = BigDecimal.ZERO
        var baseSum = BigDecimal.ZERO
        for (tx in transactions) {
            if (tx.type == EngineTransactionType.BUY ||
                tx.type == EngineTransactionType.TRANSFER_IN ||
                tx.type == EngineTransactionType.REINVESTMENT
            ) {
                val txFx = resolveTransactionFxRate(tx, baseCurrency, historicalFxRates, null, warnings)
                if (txFx != null && tx.netAmount > BigDecimal.ZERO) {
                    nativeSum = nativeSum.add(tx.netAmount)
                    baseSum = baseSum.add(tx.netAmount.multiply(txFx, BigDecimalMath.CALC_CONTEXT))
                }
            }
        }
        return if (nativeSum > BigDecimal.ZERO && baseSum > BigDecimal.ZERO) {
            baseSum.divide(nativeSum, BigDecimalMath.CALC_CONTEXT)
        } else {
            fallbackRate
        }
    }

    fun computeTotalInvestedBase(
        totalInvestedNative: BigDecimal,
        historicalFxRate: BigDecimal?,
    ): BigDecimal = if (historicalFxRate != null) {
        totalInvestedNative.multiply(historicalFxRate, BigDecimalMath.CALC_CONTEXT).setScale(2, RoundingMode.HALF_UP)
    } else {
        BigDecimal.ZERO
    }

    fun decomposeFxReturn(
        totalInvestedNative: BigDecimal,
        currentValueNative: BigDecimal,
        historicalFxRate: BigDecimal?,
        currentFxRate: BigDecimal?,
    ): FxDecomposition? {
        if (historicalFxRate == null || currentFxRate == null) return null
        if (historicalFxRate.compareTo(currentFxRate) == 0) return null
        val costBase = totalInvestedNative.multiply(historicalFxRate, BigDecimalMath.CALC_CONTEXT).setScale(2, RoundingMode.HALF_UP)
        val marketBase = currentValueNative.multiply(currentFxRate, BigDecimalMath.CALC_CONTEXT).setScale(2, RoundingMode.HALF_UP)
        val totalUnrealizedBase = marketBase.subtract(costBase)
        val localPriceGainBase = currentValueNative.subtract(totalInvestedNative)
            .multiply(historicalFxRate, BigDecimalMath.CALC_CONTEXT)
            .setScale(2, RoundingMode.HALF_UP)
        val fxGainBase = totalUnrealizedBase.subtract(localPriceGainBase)
        return FxDecomposition(
            totalUnrealizedBase = totalUnrealizedBase,
            localPriceGainBase = localPriceGainBase,
            fxGainBase = fxGainBase,
        )
    }

    fun buildAssetCashflows(
        transactions: List<EngineTransaction>,
        terminalValueNative: BigDecimal,
        asOfDate: LocalDate,
        isLiability: Boolean = false,
        capitalizeInterest: Boolean = false,
    ): List<CashflowPoint> {
        val list = mutableListOf<CashflowPoint>()
        val hasBuyOrNonTransfer = transactions.any { it.type == EngineTransactionType.BUY }
        for (tx in transactions) {
            if (tx.tradeDate.isAfter(asOfDate)) continue
            if (tx.type == EngineTransactionType.TRANSFER_IN && tx.isSelfTransfer && tx.transferredLots.isNotEmpty() && !hasBuyOrNonTransfer) {
                // Cross-asset self-transfer: represent original lot outflows on their original acquisition dates
                for (lot in tx.transferredLots) {
                    val cost = lot.quantity.multiply(lot.costPerUnit, BigDecimalMath.CALC_CONTEXT)
                    if (cost > BigDecimal.ZERO && !lot.acquiredDate.isAfter(asOfDate)) {
                        list.add(CashflowPoint(lot.acquiredDate, if (isLiability) cost else cost.negate()))
                    }
                }
                continue
            }
            val signed = when (tx.type) {
                EngineTransactionType.BUY -> if (isLiability) tx.netAmount else tx.netAmount.negate()
                EngineTransactionType.TRANSFER_IN ->
                    if (tx.isSelfTransfer || tx.netAmount.compareTo(BigDecimal.ZERO) <= 0) BigDecimal.ZERO
                    else if (isLiability) tx.netAmount else tx.netAmount.negate()

                EngineTransactionType.TRANSFER_OUT ->
                    if (tx.isSelfTransfer || tx.netAmount.compareTo(BigDecimal.ZERO) <= 0) BigDecimal.ZERO
                    else if (isLiability) tx.netAmount.negate() else tx.netAmount

                EngineTransactionType.REINVESTMENT -> BigDecimal.ZERO
                EngineTransactionType.INTEREST ->
                    if (capitalizeInterest) BigDecimal.ZERO
                    else if (isLiability) tx.netAmount.negate() else tx.netAmount

                EngineTransactionType.SELL,
                EngineTransactionType.DIVIDEND,
                EngineTransactionType.RETURN_OF_CAPITAL,
                EngineTransactionType.REPAYMENT,
                -> if (isLiability) tx.netAmount.negate() else tx.netAmount

                EngineTransactionType.FEE,
                EngineTransactionType.TAX,
                EngineTransactionType.CHARGE,
                -> tx.netAmount.negate()

                else -> BigDecimal.ZERO
            }
            if (signed.compareTo(BigDecimal.ZERO) != 0) {
                list.add(CashflowPoint(tx.tradeDate, signed))
            }
        }
        if (terminalValueNative > BigDecimal.ZERO) {
            list.add(
                CashflowPoint(
                    date = asOfDate,
                    amount = if (isLiability) terminalValueNative.negate() else terminalValueNative,
                ),
            )
        }
        return list
    }

    fun computeXirrAndCagr(
        transactions: List<EngineTransaction>,
        totalInvestedNative: BigDecimal,
        terminalValueNative: BigDecimal,
        asOfDate: LocalDate,
        isLiability: Boolean = false,
        skipAnalytics: Boolean = false,
        capitalizeInterest: Boolean = false,
    ): AnalyticsOutcome {
        if (skipAnalytics || transactions.isEmpty()) return AnalyticsOutcome(null, null, null)
        val cashflows = buildAssetCashflows(transactions, terminalValueNative, asOfDate, isLiability, capitalizeInterest)
        val xirrResult = ReturnAnalyticsCalculator.calculateXirrDetailed(cashflows, asOfDate)

        val buyTxns = transactions.filter {
            !it.tradeDate.isAfter(asOfDate) &&
                (it.type == EngineTransactionType.BUY || (it.type == EngineTransactionType.TRANSFER_IN && !it.isSelfTransfer && it.netAmount > BigDecimal.ZERO))
        }
        val firstBuyDate = buyTxns.minOfOrNull { it.tradeDate }
        val cagr = if (firstBuyDate != null && buyTxns.size == 1 && totalInvestedNative > BigDecimal.ZERO && terminalValueNative > BigDecimal.ZERO) {
            ReturnAnalyticsCalculator.calculateCagrPercent(
                startValue = buyTxns.first().netAmount,
                endValue = terminalValueNative,
                startDate = firstBuyDate,
                endDate = asOfDate,
            )
        } else {
            null
        }
        return AnalyticsOutcome(
            xirrPercent = xirrResult.ratePercent,
            cagrPercent = cagr,
            xirrStatus = xirrResult.status,
        )
    }

    /**
     * Resolves the fixed income instrument type.
     * NEVER silently classifies an unknown BOND as SOVEREIGN_BOND; returns UNKNOWN when unspecified.
     */
    fun resolveFixedIncomeInstrumentType(asset: EngineAsset): FixedIncomeInstrumentType {
        val fiParams = asset.parameters as? AssetParameters.FixedIncome
        fiParams?.instrumentType?.let { return it }
        return when (asset.assetClass) {
            EngineAssetClass.RD -> FixedIncomeInstrumentType.RECURRING_DEPOSIT
            EngineAssetClass.FD -> FixedIncomeInstrumentType.FIXED_DEPOSIT
            EngineAssetClass.BOND -> FixedIncomeInstrumentType.UNKNOWN
            else -> FixedIncomeInstrumentType.FIXED_DEPOSIT
        }
    }

    fun resolveCapitalGainsRule(
        asset: EngineAsset,
        asOfDate: LocalDate = LocalDate.now(),
    ): CapitalGainsRule = IndianTaxRuleEngine.resolveSummaryRule(
        asset = asset,
        asOfDate = asOfDate,
        resolvedBondType = if (asset.assetClass == EngineAssetClass.BOND) resolveFixedIncomeInstrumentType(asset) else null,
    )

    fun longTermThresholdDays(asset: EngineAsset): Long =
        resolveCapitalGainsRule(asset).longTermThresholdDays

    fun computeDayChange(
        quantity: BigDecimal,
        effectivePrice: BigDecimal?,
        previousClosePrice: BigDecimal?,
        fxRateToBase: BigDecimal?,
        previousFxRateToBase: BigDecimal?,
    ): Triple<BigDecimal?, BigDecimal?, BigDecimal?> {
        if (quantity <= BigDecimal.ZERO || effectivePrice == null || previousClosePrice == null || previousClosePrice <= BigDecimal.ZERO) {
            return Triple(null, null, null)
        }
        val deltaPerUnit = effectivePrice.subtract(previousClosePrice, BigDecimalMath.CALC_CONTEXT)
        val dayNative = quantity.multiply(deltaPerUnit, BigDecimalMath.CALC_CONTEXT).setScale(2, RoundingMode.HALF_UP)
        val dayBase = if (fxRateToBase != null) {
            val prevFx = previousFxRateToBase ?: fxRateToBase
            val todayBase = quantity.multiply(effectivePrice, BigDecimalMath.CALC_CONTEXT).multiply(fxRateToBase, BigDecimalMath.CALC_CONTEXT)
            val prevBase = quantity.multiply(previousClosePrice, BigDecimalMath.CALC_CONTEXT).multiply(prevFx, BigDecimalMath.CALC_CONTEXT)
            todayBase.subtract(prevBase, BigDecimalMath.CALC_CONTEXT).setScale(2, RoundingMode.HALF_UP)
        } else {
            null
        }
        val dayPct = BigDecimalMath.percentChange(effectivePrice, previousClosePrice, scale = 2)
        return Triple(dayNative, dayBase, dayPct)
    }
}
