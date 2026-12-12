package com.openfolio.feature.home

import com.openfolio.core.data.local.dao.DailyNetWorthDelta
import java.math.BigDecimal
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TrajectoryCalculatorTest {

    private val baseDate = LocalDate.of(2026, 11, 17).toEpochDay()

    @Test
    fun returnsAtLeastTwoPointsForEmptyData() {
        val result = TrajectoryCalculator.calculate(
            period = "1M",
            dailyDeltas = emptyList(),
            currentNetWorth = BigDecimal("100000.00"),
            todayEpochDay = baseDate,
        )

        assertTrue(result.points.size >= 2)
        assertEquals("0.0%", result.changePercent)
        assertTrue(result.isPositive)
        assertEquals("past month", result.asOf)
    }

    @Test
    fun handlesZeroNetWorthGracefully() {
        val result = TrajectoryCalculator.calculate(
            period = "1M",
            dailyDeltas = emptyList(),
            currentNetWorth = BigDecimal.ZERO,
            todayEpochDay = baseDate,
        )

        assertTrue(result.points.size >= 2)
        assertTrue(result.points.all { it == 0.0f })
        assertEquals("0.0%", result.changePercent)
    }

    @Test
    fun updatesVisuallyWhenDifferentFilterSelected() {
        // User has transactions over the last 6 months
        val deltas = listOf(
            DailyNetWorthDelta(baseDate - 150, BigDecimal("50000.00")), // ~5 months ago
            DailyNetWorthDelta(baseDate - 90, BigDecimal("30000.00")),  // ~3 months ago
            DailyNetWorthDelta(baseDate - 20, BigDecimal("20000.00")),  // 20 days ago
        )

        val result1M = TrajectoryCalculator.calculate("1M", deltas, BigDecimal("100000"), baseDate)
        val result6M = TrajectoryCalculator.calculate("6M", deltas, BigDecimal("100000"), baseDate)
        val result1Y = TrajectoryCalculator.calculate("1Y", deltas, BigDecimal("100000"), baseDate)

        // Trajectory curves across different periods must not be identical
        assertNotEquals(result1M.points, result6M.points)
        assertNotEquals(result6M.points, result1Y.points)
        assertEquals("past month", result1M.asOf)
        assertEquals("past 6 months", result6M.asOf)
        assertEquals("past year", result1Y.asOf)
    }

    @Test
    fun handlesEdgeCaseOneMonthOfDataWithOneYearFilterSelected() {
        // User has only 1 month of data (transaction 20 days ago)
        val deltas = listOf(
            DailyNetWorthDelta(baseDate - 20, BigDecimal("100000.00")),
        )

        val result1Y = TrajectoryCalculator.calculate("1Y", deltas, BigDecimal("100000"), baseDate)

        // Across 1 year (365 days), early sample points (from day 365 to day 21 ago) must be 0
        // and then jump up to 100000
        val earlyPoints = result1Y.points.take(15)
        // Earliest points should be at the lower bound
        assertEquals(earlyPoints.first(), earlyPoints[5], 0.01f)
        // Later points should be higher
        assertTrue(result1Y.points.last() > earlyPoints.first())
        assertEquals("+100.0%", "+${result1Y.changePercent}")
    }

    @Test
    fun calculatesNegativeChangeCorrectly() {
        // Net worth dropped due to fee/tax/loss
        val deltas = listOf(
            DailyNetWorthDelta(baseDate - 60, BigDecimal("100000.00")),
            DailyNetWorthDelta(baseDate - 10, BigDecimal("-20000.00")),
        )

        val result = TrajectoryCalculator.calculate("1M", deltas, BigDecimal("80000"), baseDate)

        // From 1M ago (net worth was 100k) to today (80k), change is -20%
        assertFalse(result.isPositive)
        assertEquals("20.0%", result.changePercent)
        assertEquals(BigDecimal("80000.00"), result.minAmount)
        assertEquals(BigDecimal("100000.00"), result.maxAmount)
    }

    @Test
    fun formatsLabelsForPeriods() {
        val result1M = TrajectoryCalculator.calculate("1M", emptyList(), BigDecimal.ZERO, baseDate)
        assertEquals("Today", result1M.endLabel)
        assertEquals("17 Oct", result1M.startLabel)

        val result1Y = TrajectoryCalculator.calculate("1Y", emptyList(), BigDecimal.ZERO, baseDate)
        assertEquals("Today", result1Y.endLabel)
        assertEquals("Nov 2025", result1Y.startLabel)
    }

    @Test
    fun preservesExactBigDecimalPrecisionAcrossLargeAmounts() {
        val deltas = listOf(
            DailyNetWorthDelta(baseDate - 40, BigDecimal("9999999999999.10")),
            DailyNetWorthDelta(baseDate - 5, BigDecimal("0.25")),
        )

        val result = TrajectoryCalculator.calculate("1M", deltas, BigDecimal("9999999999999.35"), baseDate)

        assertEquals(0, BigDecimal("9999999999999.10").compareTo(result.minAmount))
        assertEquals(0, BigDecimal("9999999999999.35").compareTo(result.maxAmount))
    }

    @Test
    fun calculateFromEngineReflectsProfitableSaleWithoutDippingBelowCost() {
        val asset = com.openfolio.finance.model.EngineAsset(
            id = "tcs",
            assetClass = com.openfolio.finance.model.EngineAssetClass.STOCK,
            displayName = "TCS",
            currentPrice = BigDecimal("150"),
        )
        val buyDate = LocalDate.of(2026, 9, 1)
        val sellDate = LocalDate.of(2026, 10, 15)
        val txns = listOf(
            com.openfolio.finance.model.EngineTransaction(
                id = "b1",
                assetId = "tcs",
                type = com.openfolio.finance.model.EngineTransactionType.BUY,
                tradeDate = buyDate,
                quantity = BigDecimal("10"),
                unitPrice = BigDecimal("100"),
                grossAmount = BigDecimal("1000"),
                netAmount = BigDecimal("1000"),
            ),
            com.openfolio.finance.model.EngineTransaction(
                id = "s1",
                assetId = "tcs",
                type = com.openfolio.finance.model.EngineTransactionType.SELL,
                tradeDate = sellDate,
                quantity = BigDecimal("5"),
                unitPrice = BigDecimal("150"),
                grossAmount = BigDecimal("750"),
                netAmount = BigDecimal("750"),
            ),
        )
        val result = TrajectoryCalculator.calculateFromEngine(
            period = "6M",
            assets = listOf(asset),
            transactionsByAsset = mapOf("tcs" to txns),
            asOfDate = LocalDate.of(2026, 11, 17),
        )
        // Before selling 5 shares on Oct 15, peak holding invested cost was 1000.00; today remaining 5 @ 150 = 750.00
        assertTrue(result.points.size >= 2)
        assertEquals(0, BigDecimal("1000.00").compareTo(result.maxAmount))
    }

    @Test
    fun calculateFromEngineHonorsPrecomputedCurrentNetWorthWithoutChangingBounds() {
        val asset = com.openfolio.finance.model.EngineAsset(
            id = "infy",
            assetClass = com.openfolio.finance.model.EngineAssetClass.STOCK,
            displayName = "Infosys",
            currentPrice = BigDecimal("200"),
        )
        val buy = com.openfolio.finance.model.EngineTransaction(
            id = "b1",
            assetId = "infy",
            type = com.openfolio.finance.model.EngineTransactionType.BUY,
            tradeDate = LocalDate.of(2026, 9, 1),
            quantity = BigDecimal("10"),
            unitPrice = BigDecimal("100"),
            grossAmount = BigDecimal("1000"),
            netAmount = BigDecimal("1000"),
        )
        val result = TrajectoryCalculator.calculateFromEngine(
            period = "6M",
            assets = listOf(asset),
            transactionsByAsset = mapOf("infy" to listOf(buy)),
            asOfDate = LocalDate.of(2026, 11, 17),
            precomputedCurrentNetWorth = BigDecimal("2000.00"),
        )
        assertEquals(0, BigDecimal("2000.00").compareTo(result.maxAmount))
    }

    @Test
    fun calculateInvestedFromEngineReflectsDeployedCostBasisAcrossTime() {
        val asset = com.openfolio.finance.model.EngineAsset(
            id = "infy",
            assetClass = com.openfolio.finance.model.EngineAssetClass.STOCK,
            displayName = "Infosys",
            currentPrice = BigDecimal("400"), // Market price double cost basis
        )
        val buy1 = com.openfolio.finance.model.EngineTransaction(
            id = "b1",
            assetId = "infy",
            type = com.openfolio.finance.model.EngineTransactionType.BUY,
            tradeDate = LocalDate.of(2026, 9, 1),
            quantity = BigDecimal("10"),
            unitPrice = BigDecimal("100"),
            grossAmount = BigDecimal("1000"),
            netAmount = BigDecimal("1000"),
        )
        val buy2 = com.openfolio.finance.model.EngineTransaction(
            id = "b2",
            assetId = "infy",
            type = com.openfolio.finance.model.EngineTransactionType.BUY,
            tradeDate = LocalDate.of(2026, 11, 1),
            quantity = BigDecimal("5"),
            unitPrice = BigDecimal("120"),
            grossAmount = BigDecimal("600"),
            netAmount = BigDecimal("600"),
        )
        val invested = TrajectoryCalculator.calculateInvestedFromEngine(
            period = "6M",
            assets = listOf(asset),
            transactionsByAsset = mapOf("infy" to listOf(buy1, buy2)),
            asOfDate = LocalDate.of(2026, 11, 17),
        )
        assertTrue(invested.points.size >= 2)
        assertEquals(0, BigDecimal("1600.00").compareTo(invested.maxAmount))
    }
}
