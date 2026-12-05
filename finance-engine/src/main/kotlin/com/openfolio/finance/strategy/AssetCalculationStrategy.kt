package com.openfolio.finance.strategy

import com.openfolio.finance.math.BigDecimalMath
import com.openfolio.finance.math.CashflowPoint
import com.openfolio.finance.math.ReturnAnalyticsCalculator
import com.openfolio.finance.model.AssetValuationSummary
import com.openfolio.finance.model.EngineAsset
import com.openfolio.finance.model.EngineAssetClass
import com.openfolio.finance.model.EngineTransaction
import com.openfolio.finance.model.EngineTransactionType
import com.openfolio.finance.model.EngineValuationPoint
import com.openfolio.finance.model.FxDecomposition
import com.openfolio.finance.model.MarketQuote
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.temporal.ChronoUnit

interface AssetCalculationStrategy {
    fun calculate(
        asset: EngineAsset,
        transactions: List<EngineTransaction>,
        valuations: List<EngineValuationPoint>,
        marketQuote: MarketQuote?,
        asOfDate: LocalDate,
        fxRateToBase: BigDecimal,
    ): AssetValuationSummary
}

internal object StrategySupport {
    private const val STALE_MARKET_HOURS = 24L
    const val REAL_ESTATE_REMINDER_DAYS = 180L
    const val VEHICLE_AUTO_REMINDER_DAYS = 365L

    data class QuoteStaleness(
        val isStale: Boolean,
        val ageHours: Long?,
    )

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

        // Non-24/7 markets (stocks, MF, SGB, gold) remain fresh across Sat/Sun from Friday close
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
        fallbackRate: BigDecimal,
    ): BigDecimal {
        var nativeSum = BigDecimal.ZERO
        var baseSum = BigDecimal.ZERO
        for (tx in transactions) {
            if (tx.type == EngineTransactionType.BUY ||
                tx.type == EngineTransactionType.TRANSFER_IN ||
                tx.type == EngineTransactionType.REINVESTMENT
            ) {
                val fx = tx.fxRate?.takeIf { it > BigDecimal.ZERO }
                val base = tx.baseCurrencyAmount?.takeIf { it > BigDecimal.ZERO }
                if (base != null) {
                    nativeSum = nativeSum.add(tx.netAmount)
                    baseSum = baseSum.add(base)
                } else if (fx != null) {
                    nativeSum = nativeSum.add(tx.netAmount)
                    baseSum = baseSum.add(tx.netAmount.multiply(fx))
                }
            }
        }
        return if (nativeSum > BigDecimal.ZERO && baseSum > BigDecimal.ZERO) {
            baseSum.divide(nativeSum, 8, RoundingMode.HALF_UP)
        } else {
            fallbackRate
        }
    }

    fun computeTotalInvestedBase(
        totalInvestedNative: BigDecimal,
        historicalFxRate: BigDecimal,
    ): BigDecimal = totalInvestedNative.multiply(historicalFxRate).setScale(2, RoundingMode.HALF_UP)

    fun decomposeFxReturn(
        totalInvestedNative: BigDecimal,
        currentValueNative: BigDecimal,
        historicalFxRate: BigDecimal,
        currentFxRate: BigDecimal,
    ): FxDecomposition? {
        if (historicalFxRate.compareTo(currentFxRate) == 0) return null
        val costBase = totalInvestedNative.multiply(historicalFxRate).setScale(2, RoundingMode.HALF_UP)
        val marketBase = currentValueNative.multiply(currentFxRate).setScale(2, RoundingMode.HALF_UP)
        val totalUnrealizedBase = marketBase.subtract(costBase)
        val localPriceGainBase = currentValueNative.subtract(totalInvestedNative)
            .multiply(historicalFxRate)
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
    ): List<CashflowPoint> {
        val list = mutableListOf<CashflowPoint>()
        for (tx in transactions) {
            if (tx.tradeDate.isAfter(asOfDate)) continue
            val signed = when (tx.type) {
                EngineTransactionType.BUY,
                EngineTransactionType.TRANSFER_IN,
                -> if (isLiability) tx.netAmount else tx.netAmount.negate()

                EngineTransactionType.REINVESTMENT -> BigDecimal.ZERO // Internal reinvestment; initial cash already counted
                EngineTransactionType.SELL,
                EngineTransactionType.DIVIDEND,
                EngineTransactionType.INTEREST,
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
    ): Pair<BigDecimal?, BigDecimal?> {
        if (transactions.isEmpty()) return null to null
        val cashflows = buildAssetCashflows(transactions, terminalValueNative, asOfDate, isLiability)
        val xirr = ReturnAnalyticsCalculator.calculateXirrPercent(cashflows, asOfDate)

        // CAGR is meaningful when there is a clean single initial investment or buy-and-hold horizon
        val buyTxns = transactions.filter {
            !it.tradeDate.isAfter(asOfDate) &&
                (it.type == EngineTransactionType.BUY || it.type == EngineTransactionType.TRANSFER_IN)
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
        return xirr to cagr
    }

    fun longTermThresholdDays(asset: EngineAsset): Long {
        val params = asset.parameters
        if (params is com.openfolio.finance.model.AssetParameters.MutualFund) {
            params.longTermHoldingDaysOverride?.let { return it }
            return if (params.isDebtOrHybrid) Long.MAX_VALUE else 365L
        }
        return asset.assetClass.defaultLongTermHoldingDays
    }

    fun computeDayChange(
        quantity: BigDecimal,
        effectivePrice: BigDecimal?,
        previousClosePrice: BigDecimal?,
        fxRateToBase: BigDecimal,
        previousFxRateToBase: BigDecimal?,
    ): Triple<BigDecimal?, BigDecimal?, BigDecimal?> {
        if (quantity <= BigDecimal.ZERO || effectivePrice == null || previousClosePrice == null || previousClosePrice <= BigDecimal.ZERO) {
            return Triple(null, null, null)
        }
        val deltaPerUnit = effectivePrice.subtract(previousClosePrice)
        val dayNative = quantity.multiply(deltaPerUnit).setScale(2, RoundingMode.HALF_UP)
        val prevFx = previousFxRateToBase ?: fxRateToBase
        val todayBase = quantity.multiply(effectivePrice).multiply(fxRateToBase)
        val prevBase = quantity.multiply(previousClosePrice).multiply(prevFx)
        val dayBase = todayBase.subtract(prevBase).setScale(2, RoundingMode.HALF_UP)
        val dayPct = BigDecimalMath.percentChange(effectivePrice, previousClosePrice, scale = 2)
        return Triple(dayNative, dayBase, dayPct)
    }
}
