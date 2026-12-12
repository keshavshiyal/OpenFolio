package com.openfolio.feature.home

import com.openfolio.core.data.local.dao.DailyNetWorthDelta
import com.openfolio.finance.engine.PortfolioValuationEngine
import com.openfolio.finance.model.EngineAsset
import com.openfolio.finance.model.EngineTransaction
import com.openfolio.finance.model.EngineValuationPoint
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

data class TrajectoryResult(
    val points: List<Float>,
    val changePercent: String,
    val isPositive: Boolean,
    val asOf: String,
    val minAmount: BigDecimal,
    val maxAmount: BigDecimal,
    val startLabel: String,
    val endLabel: String,
)

object TrajectoryCalculator {
    private const val DEFAULT_SAMPLE_COUNT = 20

    private val MONTH_DAY_FORMATTER = DateTimeFormatter.ofPattern("d MMM", Locale.US)
    private val MONTH_YEAR_FORMATTER = DateTimeFormatter.ofPattern("MMM yyyy", Locale.US)

    fun calculate(
        period: String,
        dailyDeltas: List<DailyNetWorthDelta>,
        currentNetWorth: BigDecimal,
        todayEpochDay: Long = LocalDate.now().toEpochDay(),
    ): TrajectoryResult {
        val today = LocalDate.ofEpochDay(todayEpochDay)
        val sortedDeltas = dailyDeltas.sortedBy { it.tradeDate }

        val (startEpochDay, asOf, startLabel) = when (period) {
            "1M" -> {
                val start = today.minusMonths(1)
                Triple(start.toEpochDay(), "past month", MONTH_DAY_FORMATTER.format(start))
            }
            "6M" -> {
                val start = today.minusMonths(6)
                Triple(start.toEpochDay(), "past 6 months", MONTH_YEAR_FORMATTER.format(start))
            }
            "1Y" -> {
                val start = today.minusYears(1)
                Triple(start.toEpochDay(), "past year", MONTH_YEAR_FORMATTER.format(start))
            }
            "ALL" -> {
                val earliest = sortedDeltas.firstOrNull()?.tradeDate
                val start = if (earliest != null && earliest < todayEpochDay) {
                    LocalDate.ofEpochDay(earliest)
                } else {
                    today.minusMonths(1)
                }
                Triple(start.toEpochDay(), "all time", MONTH_YEAR_FORMATTER.format(start))
            }
            else -> {
                val start = today.minusMonths(1)
                Triple(start.toEpochDay(), "past month", MONTH_DAY_FORMATTER.format(start))
            }
        }

        val endLabel = "Today"

        if (sortedDeltas.isEmpty()) {
            val netWorthVal = currentNetWorth.max(BigDecimal.ZERO)
            return TrajectoryResult(
                points = if (netWorthVal > BigDecimal.ZERO) listOf(0.5f, 0.5f) else listOf(0f, 0f),
                changePercent = "0.0%",
                isPositive = true,
                asOf = asOf,
                minAmount = netWorthVal,
                maxAmount = netWorthVal,
                startLabel = startLabel,
                endLabel = endLabel,
            )
        }

        val sampleCount = DEFAULT_SAMPLE_COUNT
        val daySpan = (todayEpochDay - startEpochDay).coerceAtLeast(1)

        val sampleDays = (0 until sampleCount).map { i ->
            (startEpochDay + (daySpan * i) / (sampleCount - 1)).coerceIn(startEpochDay, todayEpochDay)
        }

        // Calculate cumulative net worth at each sample day using exact BigDecimal arithmetic
        val values = sampleDays.map { day ->
            sortedDeltas
                .asSequence()
                .filter { it.tradeDate <= day }
                .fold(BigDecimal.ZERO) { acc, item -> acc.add(item.delta) }
        }

        val minVal = values.minOrNull() ?: BigDecimal.ZERO
        val maxVal = values.maxOrNull() ?: BigDecimal.ZERO

        val points = if (maxVal.compareTo(minVal) == 0) {
            if (maxVal > BigDecimal.ZERO) {
                List(sampleCount) { 0.5f }
            } else {
                List(sampleCount) { 0.0f }
            }
        } else {
            val range = maxVal.subtract(minVal)
            val pad = range.multiply(BigDecimal("0.1"))
            val lo = minVal.subtract(pad)
            val hi = maxVal.add(pad)
            val span = hi.subtract(lo)
            values.map { v ->
                if (span.compareTo(BigDecimal.ZERO) == 0) {
                    0.5f
                } else {
                    v.subtract(lo)
                        .divide(span, 6, RoundingMode.HALF_UP)
                        .toFloat()
                        .coerceIn(0.05f, 0.95f)
                }
            }
        }

        val startVal = values.first()
        val endVal = values.last()
        val diff = endVal.subtract(startVal)
        val startAbs = startVal.abs()
        val hundred = BigDecimal("100")
        val minThreshold = BigDecimal("0.001")
        val pct = when {
            startAbs > minThreshold -> diff.divide(startAbs, 6, RoundingMode.HALF_UP).multiply(hundred)
            endVal > BigDecimal.ZERO -> hundred
            endVal < BigDecimal.ZERO -> hundred.negate()
            else -> BigDecimal.ZERO
        }
        val isPositive = diff >= BigDecimal.ZERO
        val changePercent = "${pct.abs().setScale(1, RoundingMode.HALF_UP).toPlainString()}%"

        val minAmount = minVal.setScale(2, RoundingMode.HALF_UP)
        val maxAmount = maxVal.setScale(2, RoundingMode.HALF_UP)

        return TrajectoryResult(
            points = points,
            changePercent = changePercent,
            isPositive = isPositive,
            asOf = asOf,
            minAmount = minAmount,
            maxAmount = maxAmount,
            startLabel = startLabel,
            endLabel = endLabel,
        )
    }

    fun calculateFromEngine(
        period: String,
        assets: List<EngineAsset>,
        transactionsByAsset: Map<String, List<EngineTransaction>>,
        valuationsByAsset: Map<String, List<EngineValuationPoint>> = emptyMap(),
        fxRatesToBase: Map<String, BigDecimal> = emptyMap(),
        baseCurrency: String = "INR",
        asOfDate: LocalDate = LocalDate.now(),
        precomputedCurrentNetWorth: BigDecimal? = null,
    ): TrajectoryResult {
        val result = PortfolioValuationEngine.calculateTrajectory(
            period = period,
            assets = assets,
            transactionsByAsset = transactionsByAsset,
            valuationsByAsset = valuationsByAsset,
            fxRatesToBase = fxRatesToBase,
            baseCurrency = baseCurrency,
            asOfDate = asOfDate,
            precomputedCurrentNetWorth = precomputedCurrentNetWorth,
        )
        return TrajectoryResult(
            points = result.points,
            changePercent = result.changePercent,
            isPositive = result.isPositive,
            asOf = result.asOf,
            minAmount = result.minAmount,
            maxAmount = result.maxAmount,
            startLabel = result.startLabel,
            endLabel = result.endLabel,
        )
    }

    fun calculateInvestedFromEngine(
        period: String,
        assets: List<EngineAsset>,
        transactionsByAsset: Map<String, List<EngineTransaction>>,
        fxRatesToBase: Map<String, BigDecimal> = emptyMap(),
        baseCurrency: String = "INR",
        asOfDate: LocalDate = LocalDate.now(),
        precomputedTotalInvested: BigDecimal? = null,
    ): TrajectoryResult {
        val result = PortfolioValuationEngine.calculateInvestedTrajectory(
            period = period,
            assets = assets,
            transactionsByAsset = transactionsByAsset,
            fxRatesToBase = fxRatesToBase,
            baseCurrency = baseCurrency,
            asOfDate = asOfDate,
            precomputedTotalInvested = precomputedTotalInvested,
        )
        return TrajectoryResult(
            points = result.points,
            changePercent = result.changePercent,
            isPositive = result.isPositive,
            asOf = result.asOf,
            minAmount = result.minAmount,
            maxAmount = result.maxAmount,
            startLabel = result.startLabel,
            endLabel = result.endLabel,
        )
    }
}
