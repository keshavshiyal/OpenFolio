package com.openfolio.core.domain.calculator

import com.openfolio.core.data.local.entity.AssetClass
import com.openfolio.core.data.local.entity.AssetEntity
import com.openfolio.core.data.local.entity.AssetStatus
import com.openfolio.core.data.local.entity.TransactionEntity
import com.openfolio.core.data.local.entity.TransactionStatus
import com.openfolio.core.data.local.entity.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

class FifoCostBasisCalculatorTest {

    private fun createTxn(
        id: String,
        type: TransactionType,
        tradeDate: LocalDate,
        quantity: BigDecimal?,
        unitPrice: BigDecimal?,
        netAmount: BigDecimal,
        createdAt: Long = 1000L,
    ): TransactionEntity {
        return TransactionEntity(
            id = id,
            accountId = "acc_default",
            assetId = "asset_rel",
            type = type,
            tradeDate = tradeDate,
            quantity = quantity,
            unitPrice = unitPrice,
            grossAmount = netAmount,
            netAmount = netAmount,
            currency = "INR",
            fingerprint = "fp_$id",
            status = TransactionStatus.CONFIRMED,
            createdAt = createdAt,
        )
    }

    @Test
    fun calculatesCorrectlyForEmptyTransactions() {
        val result = FifoCostBasisCalculator.calculate("asset_rel", emptyList())

        assertEquals("asset_rel", result.assetId)
        assertEquals(BigDecimal.ZERO, result.totalQuantity)
        assertEquals(BigDecimal.ZERO, result.totalInvested)
        assertEquals(BigDecimal.ZERO, result.averageCost)
        assertEquals(BigDecimal.ZERO, result.realizedPnL)
        assertEquals(AssetStatus.CLOSED, result.status)
        assertTrue(result.lots.isEmpty())
    }

    @Test
    fun calculatesCorrectlyForSingleBuy() {
        val buy = createTxn(
            id = "t1",
            type = TransactionType.BUY,
            tradeDate = LocalDate.of(2024, 1, 1),
            quantity = BigDecimal("100"),
            unitPrice = BigDecimal("50"),
            netAmount = BigDecimal("5000"),
        )

        val result = FifoCostBasisCalculator.calculate("asset_rel", listOf(buy))

        assertEquals(0, BigDecimal("100").compareTo(result.totalQuantity))
        assertEquals(0, BigDecimal("5000.00").compareTo(result.totalInvested))
        assertEquals(0, BigDecimal("50.0000").compareTo(result.averageCost))
        assertEquals(0, BigDecimal.ZERO.compareTo(result.realizedPnL))
        assertEquals(AssetStatus.ACTIVE, result.status)
        assertEquals(1, result.lots.size)
        assertEquals(0, BigDecimal("100").compareTo(result.lots[0].remainingQuantity))
    }

    @Test
    fun calculatesWeightedAverageCostForMultipleBuys() {
        val buy1 = createTxn(
            id = "t1",
            type = TransactionType.BUY,
            tradeDate = LocalDate.of(2024, 1, 1),
            quantity = BigDecimal("50"),
            unitPrice = BigDecimal("100"),
            netAmount = BigDecimal("5000"),
        )
        val buy2 = createTxn(
            id = "t2",
            type = TransactionType.BUY,
            tradeDate = LocalDate.of(2024, 1, 10),
            quantity = BigDecimal("50"),
            unitPrice = BigDecimal("120"),
            netAmount = BigDecimal("6000"),
        )

        val result = FifoCostBasisCalculator.calculate("asset_rel", listOf(buy1, buy2))

        assertEquals(0, BigDecimal("100").compareTo(result.totalQuantity))
        assertEquals(0, BigDecimal("11000.00").compareTo(result.totalInvested))
        assertEquals(0, BigDecimal("110.0000").compareTo(result.averageCost))
        assertEquals(0, BigDecimal.ZERO.compareTo(result.realizedPnL))
        assertEquals(AssetStatus.ACTIVE, result.status)
        assertEquals(2, result.lots.size)
    }

    @Test
    fun calculatesFifoRealizedGainAndRemainingBasisOnPartialSell() {
        // Buy 50 @ 100 = 5000 (Lot 1)
        val buy1 = createTxn(
            id = "t1",
            type = TransactionType.BUY,
            tradeDate = LocalDate.of(2024, 1, 1),
            quantity = BigDecimal("50"),
            unitPrice = BigDecimal("100"),
            netAmount = BigDecimal("5000"),
        )
        // Buy 50 @ 120 = 6000 (Lot 2)
        val buy2 = createTxn(
            id = "t2",
            type = TransactionType.BUY,
            tradeDate = LocalDate.of(2024, 1, 10),
            quantity = BigDecimal("50"),
            unitPrice = BigDecimal("120"),
            netAmount = BigDecimal("6000"),
        )
        // Sell 60 @ 150 = 9000
        // FIFO: 50 from Lot 1 (cost 5000) + 10 from Lot 2 (cost 1200) = total cost 6200
        // Realized Gain = 9000 - 6200 = 2800.00
        // Remaining: 40 in Lot 2 @ 120 = 4800.00
        val sell = createTxn(
            id = "t3",
            type = TransactionType.SELL,
            tradeDate = LocalDate.of(2024, 1, 20),
            quantity = BigDecimal("60"),
            unitPrice = BigDecimal("150"),
            netAmount = BigDecimal("9000"),
        )

        val result = FifoCostBasisCalculator.calculate("asset_rel", listOf(buy1, buy2, sell))

        assertEquals(0, BigDecimal("40").compareTo(result.totalQuantity))
        assertEquals(0, BigDecimal("4800.00").compareTo(result.totalInvested))
        assertEquals(0, BigDecimal("120.0000").compareTo(result.averageCost))
        assertEquals(0, BigDecimal("2800.00").compareTo(result.realizedPnL))
        assertEquals(AssetStatus.ACTIVE, result.status)

        // Lot 1 fully consumed, Lot 2 has 40 remaining
        assertEquals(0, BigDecimal.ZERO.compareTo(result.lots[0].remainingQuantity))
        assertEquals(0, BigDecimal("40").compareTo(result.lots[1].remainingQuantity))
    }

    @Test
    fun calculatesFullLiquidationToZeroHoldings() {
        val buy = createTxn(
            id = "t1",
            type = TransactionType.BUY,
            tradeDate = LocalDate.of(2024, 1, 1),
            quantity = BigDecimal("100"),
            unitPrice = BigDecimal("10"),
            netAmount = BigDecimal("1000"),
        )
        val sell = createTxn(
            id = "t2",
            type = TransactionType.SELL,
            tradeDate = LocalDate.of(2024, 1, 15),
            quantity = BigDecimal("100"),
            unitPrice = BigDecimal("15"),
            netAmount = BigDecimal("1500"),
        )

        val result = FifoCostBasisCalculator.calculate("asset_rel", listOf(buy, sell))

        assertEquals(0, BigDecimal.ZERO.compareTo(result.totalQuantity))
        assertEquals(0, BigDecimal.ZERO.compareTo(result.totalInvested))
        assertEquals(0, BigDecimal.ZERO.compareTo(result.averageCost))
        assertEquals(0, BigDecimal("500.00").compareTo(result.realizedPnL))
        assertEquals(AssetStatus.SOLD, result.status)
        assertEquals(0, BigDecimal.ZERO.compareTo(result.lots[0].remainingQuantity))
    }

    @Test
    fun calculatesBonusSharesIssueWithZeroCostBasis() {
        val buy = createTxn(
            id = "t1",
            type = TransactionType.BUY,
            tradeDate = LocalDate.of(2024, 1, 1),
            quantity = BigDecimal("100"),
            unitPrice = BigDecimal("100"),
            netAmount = BigDecimal("10000"),
        )
        val bonus = createTxn(
            id = "t2",
            type = TransactionType.BONUS,
            tradeDate = LocalDate.of(2024, 2, 1),
            quantity = BigDecimal("100"),
            unitPrice = BigDecimal.ZERO,
            netAmount = BigDecimal.ZERO,
        )

        val afterBonus = FifoCostBasisCalculator.calculate("asset_rel", listOf(buy, bonus))
        assertEquals(0, BigDecimal("200").compareTo(afterBonus.totalQuantity))
        assertEquals(0, BigDecimal("10000.00").compareTo(afterBonus.totalInvested))
        assertEquals(0, BigDecimal("50.0000").compareTo(afterBonus.averageCost))

        // Sell 150 shares @ 80 = 12000
        // Consumes 100 from Buy (cost 10000) + 50 from Bonus (cost 0) = total cost 10000
        // Realized gain = 12000 - 10000 = 2000.00
        val sell = createTxn(
            id = "t3",
            type = TransactionType.SELL,
            tradeDate = LocalDate.of(2024, 3, 1),
            quantity = BigDecimal("150"),
            unitPrice = BigDecimal("80"),
            netAmount = BigDecimal("12000"),
        )

        val afterSell = FifoCostBasisCalculator.calculate("asset_rel", listOf(buy, bonus, sell))
        assertEquals(0, BigDecimal("50").compareTo(afterSell.totalQuantity))
        assertEquals(0, BigDecimal.ZERO.compareTo(afterSell.totalInvested))
        assertEquals(0, BigDecimal.ZERO.compareTo(afterSell.averageCost))
        assertEquals(0, BigDecimal("2000.00").compareTo(afterSell.realizedPnL))
    }

    @Test
    fun nonTradeTransactionsDoNotAlterHoldingsOrCostBasis() {
        val buy = createTxn(
            id = "t1",
            type = TransactionType.BUY,
            tradeDate = LocalDate.of(2024, 1, 1),
            quantity = BigDecimal("100"),
            unitPrice = BigDecimal("50"),
            netAmount = BigDecimal("5000"),
        )
        val dividend = createTxn(
            id = "t2",
            type = TransactionType.DIVIDEND,
            tradeDate = LocalDate.of(2024, 2, 1),
            quantity = null,
            unitPrice = null,
            netAmount = BigDecimal("400"),
        )
        val fee = createTxn(
            id = "t3",
            type = TransactionType.FEE,
            tradeDate = LocalDate.of(2024, 2, 5),
            quantity = null,
            unitPrice = null,
            netAmount = BigDecimal("20"),
        )

        val result = FifoCostBasisCalculator.calculate("asset_rel", listOf(buy, dividend, fee))
        assertEquals(0, BigDecimal("100").compareTo(result.totalQuantity))
        assertEquals(0, BigDecimal("5000.00").compareTo(result.totalInvested))
        assertEquals(0, BigDecimal("50.0000").compareTo(result.averageCost))
    }

    @Test
    fun handlesOversellGracefullyWithoutNegativeHoldings() {
        // Sell without prior buy
        val sell = createTxn(
            id = "t1",
            type = TransactionType.SELL,
            tradeDate = LocalDate.of(2024, 1, 1),
            quantity = BigDecimal("50"),
            unitPrice = BigDecimal("100"),
            netAmount = BigDecimal("5000"),
        )

        val result = FifoCostBasisCalculator.calculate("asset_rel", listOf(sell))
        assertEquals(0, BigDecimal.ZERO.compareTo(result.totalQuantity))
        assertEquals(0, BigDecimal.ZERO.compareTo(result.totalInvested))
        // Unmatched sells must not fabricate 100% pure-profit gains without a cost basis
        assertEquals(0, BigDecimal.ZERO.compareTo(result.realizedPnL))
        assertTrue(result.hasUnknownCostBasis)
        assertEquals(0, BigDecimal("50").compareTo(result.unmatchedSellQuantity))

        val detailed = FifoCostBasisCalculator.calculateTransactionGainsDetailed(listOf(sell))
        assertTrue("t1" in detailed.unmatchedSellTransactionIds)
    }

    @Test
    fun sortsTransactionsChronologicallyEvenIfDeliveredOutOfOrder() {
        val buy2 = createTxn(
            id = "t2",
            type = TransactionType.BUY,
            tradeDate = LocalDate.of(2024, 2, 1),
            quantity = BigDecimal("50"),
            unitPrice = BigDecimal("120"),
            netAmount = BigDecimal("6000"),
        )
        val sell = createTxn(
            id = "t3",
            type = TransactionType.SELL,
            tradeDate = LocalDate.of(2024, 3, 1),
            quantity = BigDecimal("60"),
            unitPrice = BigDecimal("150"),
            netAmount = BigDecimal("9000"),
        )
        val buy1 = createTxn(
            id = "t1",
            type = TransactionType.BUY,
            tradeDate = LocalDate.of(2024, 1, 1),
            quantity = BigDecimal("50"),
            unitPrice = BigDecimal("100"),
            netAmount = BigDecimal("5000"),
        )

        // Pass out of chronological order: buy2, sell, buy1
        val result = FifoCostBasisCalculator.calculate("asset_rel", listOf(buy2, sell, buy1))

        // Same result as chronological partial sell
        assertEquals(0, BigDecimal("40").compareTo(result.totalQuantity))
        assertEquals(0, BigDecimal("4800.00").compareTo(result.totalInvested))
        assertEquals(0, BigDecimal("2800.00").compareTo(result.realizedPnL))
    }

    @Test
    fun fifoUserExampleNmdcBuyAndSellCalculatesRealizedGainAndRemainingHolding() {
        // 1-1-2020 buy NMDC 10 rs/share 10 qty amounts to 100. Dashboard status 100 networth
        val buy = createTxn(
            id = "nmdc_buy_1",
            type = TransactionType.BUY,
            tradeDate = LocalDate.of(2020, 1, 1),
            quantity = BigDecimal("10"),
            unitPrice = BigDecimal("10"),
            netAmount = BigDecimal("100"),
        )

        val buyResult = FifoCostBasisCalculator.calculate("nmdc", listOf(buy))
        assertEquals(0, BigDecimal("10").compareTo(buyResult.totalQuantity))
        assertEquals(0, BigDecimal("100.00").compareTo(buyResult.totalInvested))
        assertEquals(0, BigDecimal("10.0000").compareTo(buyResult.averageCost))
        assertEquals(0, BigDecimal.ZERO.compareTo(buyResult.realizedPnL))
        assertEquals(AssetStatus.ACTIVE, buyResult.status)

        // 3-1-2020 sell NMDC 20 rs/share 5 qty amounts to 100. Dashboard status 50 networth, realised Gain 50 rs
        val sell = createTxn(
            id = "nmdc_sell_1",
            type = TransactionType.SELL,
            tradeDate = LocalDate.of(2020, 1, 3),
            quantity = BigDecimal("5"),
            unitPrice = BigDecimal("20"),
            netAmount = BigDecimal("100"),
        )

        val sellResult = FifoCostBasisCalculator.calculate("nmdc", listOf(buy, sell))
        assertEquals(0, BigDecimal("5").compareTo(sellResult.totalQuantity))
        assertEquals(0, BigDecimal("50.00").compareTo(sellResult.totalInvested))
        assertEquals(0, BigDecimal("10.0000").compareTo(sellResult.averageCost))
        assertEquals(0, BigDecimal("50.00").compareTo(sellResult.realizedPnL))
        assertEquals(AssetStatus.ACTIVE, sellResult.status)

        // Verify per-transaction gain mapping
        val gains = FifoCostBasisCalculator.calculateTransactionGains(listOf(buy, sell))
        assertEquals(0, BigDecimal("50.00").compareTo(gains[sell.id]))
    }

    @Test
    fun fifoSellAtALossCalculatesNegativeRealizedPnL() {
        val buy = createTxn(
            id = "buy_1",
            type = TransactionType.BUY,
            tradeDate = LocalDate.of(2020, 1, 1),
            quantity = BigDecimal("10"),
            unitPrice = BigDecimal("10"),
            netAmount = BigDecimal("100"),
        )
        // Sell 5 units @ 8 = 40 (cost basis was 5 * 10 = 50, so loss is -10)
        val sell = createTxn(
            id = "sell_loss_1",
            type = TransactionType.SELL,
            tradeDate = LocalDate.of(2020, 1, 3),
            quantity = BigDecimal("5"),
            unitPrice = BigDecimal("8"),
            netAmount = BigDecimal("40"),
        )

        val result = FifoCostBasisCalculator.calculate("asset_rel", listOf(buy, sell))
        assertEquals(0, BigDecimal("5").compareTo(result.totalQuantity))
        assertEquals(0, BigDecimal("50.00").compareTo(result.totalInvested))
        assertEquals(0, BigDecimal("10.0000").compareTo(result.averageCost))
        assertEquals(0, BigDecimal("-10.00").compareTo(result.realizedPnL))

        val gains = FifoCostBasisCalculator.calculateTransactionGains(listOf(buy, sell))
        assertEquals(0, BigDecimal("-10.00").compareTo(gains[sell.id]))
    }

    @Test
    fun fifoStockSplitAdjustsRemainingLotsAndCostBasisPerShare() {
        val buy = createTxn(
            id = "buy_1",
            type = TransactionType.BUY,
            tradeDate = LocalDate.of(2020, 1, 1),
            quantity = BigDecimal("10"),
            unitPrice = BigDecimal("100"),
            netAmount = BigDecimal("1000"),
        )
        val split = createTxn(
            id = "split_1",
            type = TransactionType.SPLIT,
            tradeDate = LocalDate.of(2020, 2, 1),
            quantity = BigDecimal("2"), // 2:1 split
            unitPrice = null,
            netAmount = BigDecimal.ZERO,
        )
        val sell = createTxn(
            id = "sell_1",
            type = TransactionType.SELL,
            tradeDate = LocalDate.of(2020, 3, 1),
            quantity = BigDecimal("10"),
            unitPrice = BigDecimal("80"),
            netAmount = BigDecimal("800"),
        )

        val result = FifoCostBasisCalculator.calculate("asset_rel", listOf(buy, split, sell))
        // 10 bought -> split to 20 @ 50 avg cost. Sold 10 @ 80.
        // Proceeds: 800. Cost of 10 shares: 10 * 50 = 500. Gain: 300.
        // Remaining: 10 shares @ 50 = 500 invested.
        assertEquals(0, BigDecimal("10").compareTo(result.totalQuantity))
        assertEquals(0, BigDecimal("500.00").compareTo(result.totalInvested))
        assertEquals(0, BigDecimal("50.0000").compareTo(result.averageCost))
        assertEquals(0, BigDecimal("300.00").compareTo(result.realizedPnL))
    }

    @Test
    fun fifoCrossAssetTransferLinkingViaTransferLinkIdPreservesAcquisitionDateAndCostBasis() {
        val assetA = AssetEntity(id = "broker_a_rel", assetClass = AssetClass.STOCK, displayName = "Reliance A")
        val assetB = AssetEntity(id = "broker_b_rel", assetClass = AssetClass.STOCK, displayName = "Reliance B")

        val buyA = createTxn(
            id = "buy_a",
            type = TransactionType.BUY,
            tradeDate = LocalDate.of(2020, 1, 10),
            quantity = BigDecimal("10"),
            unitPrice = BigDecimal("1000"),
            netAmount = BigDecimal("10000"),
        ).copy(assetId = assetA.id, accountId = "zerodha")
        val xferOut = createTxn(
            id = "xfer_out",
            type = TransactionType.TRANSFER_OUT,
            tradeDate = LocalDate.of(2023, 6, 1),
            quantity = BigDecimal("10"),
            unitPrice = BigDecimal.ZERO,
            netAmount = BigDecimal.ZERO,
        ).copy(assetId = assetA.id, accountId = "zerodha", transferLinkId = "xfer_pair_1")
        val xferIn = createTxn(
            id = "xfer_in",
            type = TransactionType.TRANSFER_IN,
            tradeDate = LocalDate.of(2023, 6, 1),
            quantity = BigDecimal("10"),
            unitPrice = BigDecimal.ZERO,
            netAmount = BigDecimal.ZERO,
        ).copy(assetId = assetB.id, accountId = "groww", transferLinkId = "xfer_pair_1")
        val sellB = createTxn(
            id = "sell_b",
            type = TransactionType.SELL,
            tradeDate = LocalDate.of(2024, 3, 1),
            quantity = BigDecimal("10"),
            unitPrice = BigDecimal("1600"),
            netAmount = BigDecimal("16000"),
        ).copy(assetId = assetB.id, accountId = "groww")

        val result = FifoCostBasisCalculator.calculateTransactionGainsDetailed(
            transactions = listOf(buyA, xferOut, xferIn, sellB),
            assetsById = mapOf(assetA.id to assetA, assetB.id to assetB),
        )
        assertTrue(result.selfTransferTransactionIds.contains("xfer_out"))
        assertEquals(0, BigDecimal.ZERO.compareTo(result.gainsByTransactionId["xfer_out"]!!))
        assertEquals(0, BigDecimal("6000.00").compareTo(result.gainsByTransactionId["sell_b"]!!))
    }
}
