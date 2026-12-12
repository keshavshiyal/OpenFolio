package com.openfolio.finance

import com.openfolio.finance.engine.PortfolioValuationEngine
import com.openfolio.finance.math.BigDecimalMath
import com.openfolio.finance.math.CashflowPoint
import com.openfolio.finance.math.DraftMathValidator
import com.openfolio.finance.math.ReturnAnalyticsCalculator
import com.openfolio.finance.model.AssetParameters
import com.openfolio.finance.model.CompoundingFrequency
import com.openfolio.finance.model.CustomValuationMode
import com.openfolio.finance.model.DayCountConvention
import com.openfolio.finance.model.DepreciationMethod
import com.openfolio.finance.model.EngineAsset
import com.openfolio.finance.model.EngineAssetClass
import com.openfolio.finance.model.EngineAssetStatus
import com.openfolio.finance.model.EngineTransaction
import com.openfolio.finance.model.EngineTransactionType
import com.openfolio.finance.model.EngineValuationPoint
import com.openfolio.finance.model.FixedIncomeInstrumentType
import com.openfolio.finance.model.MarketQuote
import com.openfolio.finance.model.ValuationMethod
import com.openfolio.finance.model.WeightUnit
import java.math.BigDecimal
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PortfolioValuationEngineTest {

    private fun asset(
        id: String,
        cls: EngineAssetClass,
        currency: String = "INR",
        params: AssetParameters = AssetParameters.None,
    ) = EngineAsset(
        id = id,
        assetClass = cls,
        displayName = id,
        currency = currency,
        parameters = params,
    )

    private fun txn(
        id: String,
        assetId: String,
        type: EngineTransactionType,
        date: LocalDate,
        qty: String? = null,
        price: String? = null,
        net: String,
        currency: String = "INR",
        fxRate: String? = null,
        isSelfTransfer: Boolean = false,
        ratio: String? = null,
    ) = EngineTransaction(
        id = id,
        assetId = assetId,
        type = type,
        tradeDate = date,
        quantity = qty?.let(::BigDecimal),
        unitPrice = price?.let(::BigDecimal),
        grossAmount = BigDecimal(net),
        netAmount = BigDecimal(net),
        currency = currency,
        fxRate = fxRate?.let(::BigDecimal),
        isSelfTransfer = isSelfTransfer,
        splitRatioOrAllocationFactor = ratio?.let(::BigDecimal),
    )

    @Test
    fun stockFifoTracksStcgLtcgTransfersAndUnmatchedSellProportionally() {
        val stock = asset("tcs", EngineAssetClass.STOCK)
        val t1 = txn("b1", "tcs", EngineTransactionType.BUY, LocalDate.of(2023, 1, 1), "10", "100", "1000")
        val t2 = txn("b2", "tcs", EngineTransactionType.BUY, LocalDate.of(2024, 6, 1), "10", "150", "1500")
        // Self transfer out 5 units — must NOT realize capital gain/loss
        val tOut = txn("tr", "tcs", EngineTransactionType.TRANSFER_OUT, LocalDate.of(2024, 7, 1), "5", "200", "1000", isSelfTransfer = true)
        // Sell 10 units @ 200 -> consumes remaining 5 of b1 (LTCG >365d, cost 500, proceeds 1000 -> +500 LTCG)
        // and 5 of b2 (STCG <365d, cost 750, proceeds 1000 -> +250 STCG)
        val sell = txn("s1", "tcs", EngineTransactionType.SELL, LocalDate.of(2024, 8, 1), "10", "200", "2000")
        val div = txn("d1", "tcs", EngineTransactionType.DIVIDEND, LocalDate.of(2024, 9, 1), net = "120")

        val quote = MarketQuote(
            assetId = "tcs",
            unitPrice = BigDecimal("220"),
            previousClosePrice = BigDecimal("200"),
            priceDate = LocalDate.of(2024, 10, 1),
        )

        val res = PortfolioValuationEngine.evaluateAsset(
            asset = stock,
            transactions = listOf(t1, t2, tOut, sell, div),
            marketQuote = quote,
            asOfDate = LocalDate.of(2024, 10, 1),
        )

        assertEquals(0, BigDecimal("5").compareTo(res.totalQuantity))
        assertEquals(0, BigDecimal("750.00").compareTo(res.totalInvested))
        assertEquals(0, BigDecimal("1100.00").compareTo(res.currentValue))
        assertEquals(0, BigDecimal("350.00").compareTo(res.unrealizedPnL))
        assertEquals(0, BigDecimal("100.00").compareTo(res.dayChangeAmount))
        assertEquals(0, BigDecimal("10.00").compareTo(res.dayChangePercent))
        assertEquals(0, BigDecimal("750.00").compareTo(res.realizedPnL))
        assertEquals(0, BigDecimal("500.00").compareTo(res.ltcgRealized))
        assertEquals(0, BigDecimal("250.00").compareTo(res.stcgRealized))
        assertEquals(0, BigDecimal("120.00").compareTo(res.totalIncome))
        assertEquals(BigDecimal.ZERO.setScale(2), res.transactionGains["tr"]?.realizedGain)
    }

    @Test
    fun unmatchedSellDoesNotFabricateFakeGainOnUnmatchedProceeds() {
        val stock = asset("infy", EngineAssetClass.STOCK)
        val buy = txn("b1", "infy", EngineTransactionType.BUY, LocalDate.of(2024, 1, 1), "4", "100", "400")
        // Sell 10 @ 150 = 1500, only 4 matched (proceeds 600, cost 400 -> +200); 6 unmatched must NOT add +900 profit
        val sell = txn("s1", "infy", EngineTransactionType.SELL, LocalDate.of(2024, 2, 1), "10", "150", "1500")

        val res = PortfolioValuationEngine.evaluateAsset(stock, listOf(buy, sell), asOfDate = LocalDate.of(2024, 3, 1))
        assertTrue(res.hasUnknownCostBasis)
        assertEquals(0, BigDecimal("6").compareTo(res.unmatchedSellQuantity))
        assertEquals(0, BigDecimal("200.00").compareTo(res.realizedPnL))
    }

    @Test
    fun cryptoPreservesSatoshisAndMicroTokenCostBasisWithoutRoundingToZero() {
        val pepe = asset("pepe", EngineAssetClass.CRYPTO)
        val buy = txn("b1", "pepe", EngineTransactionType.BUY, LocalDate.of(2024, 1, 1), "1000000", "0.00015", "150")
        val sell = txn("s1", "pepe", EngineTransactionType.SELL, LocalDate.of(2024, 2, 1), "500000", "0.00030", "150")

        val res = PortfolioValuationEngine.evaluateAsset(pepe, listOf(buy, sell), asOfDate = LocalDate.of(2024, 3, 1))
        assertEquals(0, BigDecimal("500000").compareTo(res.totalQuantity))
        assertEquals(0, BigDecimal("75.00").compareTo(res.totalInvested))
        assertEquals(0, BigDecimal("75.00").compareTo(res.realizedPnL))
        assertTrue(res.averageCost > BigDecimal.ZERO)
    }

    @Test
    fun mutualFundIdcwReinvestmentAddsLotAndComputesXirr() {
        val mf = asset(
            "ppfas",
            EngineAssetClass.MUTUAL_FUND,
            params = AssetParameters.MutualFund(lockInDays = 1095L),
        )
        val sip1 = txn("b1", "ppfas", EngineTransactionType.BUY, LocalDate.of(2023, 1, 1), "100", "50", "5000")
        val sip2 = txn("b2", "ppfas", EngineTransactionType.BUY, LocalDate.of(2024, 1, 1), "100", "60", "6000")
        val reinv = txn("r1", "ppfas", EngineTransactionType.REINVESTMENT, LocalDate.of(2024, 6, 1), "10", "65", "650")

        val res = PortfolioValuationEngine.evaluateAsset(
            asset = mf,
            transactions = listOf(sip1, sip2, reinv),
            marketQuote = MarketQuote("ppfas", BigDecimal("70"), priceDate = LocalDate.of(2025, 1, 1)),
            asOfDate = LocalDate.of(2025, 1, 1),
        )

        assertEquals(0, BigDecimal("210").compareTo(res.totalQuantity))
        assertEquals(0, BigDecimal("11650.00").compareTo(res.totalInvested))
        assertEquals(0, BigDecimal("14700.00").compareTo(res.currentValue))
        assertEquals(0, BigDecimal("650.00").compareTo(res.totalIncome))
        assertEquals(LocalDate.of(2026, 1, 1), res.lots.first().lockedUntilDate)
        assertNotNull(res.xirrPercent)
        assertTrue(res.xirrPercent!! > BigDecimal.ZERO)
    }

    @Test
    fun fixedDepositCalculatesQuarterlyCompoundingAndMaturesOnMaturityDate() {
        val fd = asset(
            "hdfc_fd",
            EngineAssetClass.FD,
            params = AssetParameters.FixedIncome(
                principal = BigDecimal("100000"),
                annualRatePct = BigDecimal("8.0"),
                compounding = CompoundingFrequency.QUARTERLY,
                startDate = LocalDate.of(2024, 1, 1),
                maturityDate = LocalDate.of(2025, 1, 1),
                isCumulative = true,
            ),
        )
        val buy = txn("b1", "hdfc_fd", EngineTransactionType.BUY, LocalDate.of(2024, 1, 1), "1", "100000", "100000")

        val midYear = PortfolioValuationEngine.evaluateAsset(fd, listOf(buy), asOfDate = LocalDate.of(2024, 7, 2))
        assertEquals(EngineAssetStatus.ACTIVE, midYear.status)
        assertTrue(midYear.currentValue > BigDecimal("103900.00"))
        assertEquals(ValuationMethod.FIXED_INCOME_ACCRUAL, midYear.valuationMethod)

        val matured = PortfolioValuationEngine.evaluateAsset(fd, listOf(buy), asOfDate = LocalDate.of(2025, 1, 1))
        assertEquals(EngineAssetStatus.MATURED, matured.status)
        // 100000 * (1 + 0.08/4)^4 = 108243.22
        assertTrue(matured.currentValue in BigDecimal("108200.00")..BigDecimal("108300.00"))
    }

    @Test
    fun ppfFollowsFifthOfMonthMinimumBalanceAndMarch31Compounding() {
        val ppf = asset(
            "ppf",
            EngineAssetClass.PPF,
            params = AssetParameters.ProvidentFund(annualRatePct = BigDecimal("7.1")),
        )
        // Deposit on April 3 -> qualifies for April interest; Deposit on May 10 -> does NOT earn May interest
        val apr3 = txn("b1", "ppf", EngineTransactionType.BUY, LocalDate.of(2024, 4, 3), net = "12000")
        val may10 = txn("b2", "ppf", EngineTransactionType.BUY, LocalDate.of(2024, 5, 10), net = "12000")

        val asOfEndMay = PortfolioValuationEngine.evaluateAsset(
            ppf,
            listOf(apr3, may10),
            asOfDate = LocalDate.of(2024, 5, 31),
        )
        // April: 12000 * 7.1%/12 = 71; May: min balance between 5th and 31st was still 12000 (since May 10 was after 5th!) -> +71 = 142
        assertEquals(0, BigDecimal("142.00").compareTo(asOfEndMay.accruedInterest))
        assertEquals(0, BigDecimal("24142.00").compareTo(asOfEndMay.currentValue))
    }

    @Test
    fun recurringDepositCompoundsEachInstallmentFromDepositDate() {
        val rd = asset(
            "icici_rd",
            EngineAssetClass.RD,
            params = AssetParameters.FixedIncome(
                annualRatePct = BigDecimal("7.0"),
                compounding = CompoundingFrequency.QUARTERLY,
            ),
        )
        val m1 = txn("r1", "icici_rd", EngineTransactionType.BUY, LocalDate.of(2024, 1, 1), net = "10000")
        val m2 = txn("r2", "icici_rd", EngineTransactionType.BUY, LocalDate.of(2024, 7, 1), net = "10000")

        val res = PortfolioValuationEngine.evaluateAsset(rd, listOf(m1, m2), asOfDate = LocalDate.of(2025, 1, 1))
        assertEquals(0, BigDecimal("20000.00").compareTo(res.totalInvested))
        // ~718 on m1 + ~350 on m2 => ~21068
        assertTrue(res.currentValue > BigDecimal("21000.00"))
        assertTrue(res.accruedInterest > BigDecimal("1000.00"))
    }

    @Test
    fun realEstateAppliesStampDutyCapexOwnershipPctAndValuationAppraisal() {
        val house = asset(
            "home_blr",
            EngineAssetClass.HOUSE,
            params = AssetParameters.RealEstate(
                stampDutyAndReg = BigDecimal("500000"),
                improvementCapex = BigDecimal("500000"),
                ownershipPct = BigDecimal("50"),
            ),
        )
        val buy = txn("b1", "home_blr", EngineTransactionType.BUY, LocalDate.of(2020, 1, 1), "1", "9000000", "9000000")
        val rent = txn("r1", "home_blr", EngineTransactionType.DIVIDEND, LocalDate.of(2024, 1, 1), net = "200000")
        val valPoint = EngineValuationPoint("v1", "home_blr", LocalDate.of(2024, 6, 1), totalValue = BigDecimal("14000000"))

        val res = PortfolioValuationEngine.evaluateAsset(
            house,
            listOf(buy, rent),
            valuations = listOf(valPoint),
            asOfDate = LocalDate.of(2024, 12, 1),
        )

        // 50% of (9M + 0.5M + 0.5M) = 5M invested; 50% of 14M = 7M current value; +2M unrealized + 200k rent
        assertEquals(0, BigDecimal("5000000.00").compareTo(res.totalInvested))
        assertEquals(0, BigDecimal("7000000.00").compareTo(res.currentValue))
        assertEquals(0, BigDecimal("2000000.00").compareTo(res.unrealizedPnL))
        assertEquals(0, BigDecimal("200000.00").compareTo(res.totalIncome))
    }

    @Test
    fun vehicleAppliesIdvDepreciationScheduleUntilOverriddenByManualValuation() {
        val car = asset(
            "civic",
            EngineAssetClass.VEHICLE,
            params = AssetParameters.Vehicle(
                purchaseDate = LocalDate.of(2022, 1, 1),
                depreciationMethod = DepreciationMethod.IDV_SLAB,
                salvageFloorPct = BigDecimal("10"),
            ),
        )
        val buy = txn("b1", "civic", EngineTransactionType.BUY, LocalDate.of(2022, 1, 1), "1", "1000000", "1000000")

        // After ~2.5 years (between 2y and 3y = 30% depreciation -> 70% IDV = 700,000)
        val res = PortfolioValuationEngine.evaluateAsset(car, listOf(buy), asOfDate = LocalDate.of(2024, 7, 1))
        assertEquals(ValuationMethod.DEPRECIATION_MODEL, res.valuationMethod)
        assertEquals(0, BigDecimal("700000.00").compareTo(res.currentValue))
        assertEquals(0, BigDecimal("-300000.00").compareTo(res.unrealizedPnL))
    }

    @Test
    fun goldNormalizesPurityFor24KSpotQuoteAndDecomposesForeignCurrencyFxReturn() {
        val gold22k = asset(
            "gold_22k",
            EngineAssetClass.GOLD,
            params = AssetParameters.PreciousMetal(
                purityFraction = BigDecimal("0.916"),
                weightUnit = WeightUnit.GRAM,
            ),
        )
        val buyGold = txn("g1", "gold_22k", EngineTransactionType.BUY, LocalDate.of(2024, 1, 1), "10", "5500", "55000")
        val goldQuote24K = MarketQuote("gold_22k", BigDecimal("7500"), priceDate = LocalDate.of(2024, 6, 1))
        val goldRes = PortfolioValuationEngine.evaluateAsset(gold22k, listOf(buyGold), marketQuote = goldQuote24K, asOfDate = LocalDate.of(2024, 6, 1))
        // 10g * 0.916 * 7500 = 68,700.00
        assertEquals(0, BigDecimal("68700.00").compareTo(goldRes.currentValue))

        // Foreign USD stock converted to INR: bought 10 shares @ $100 when USD/INR = 80 -> cost INR 80,000
        // Now $110 when USD/INR = 85 -> market INR 93,500
        // Price gain @ 80 = 10 * (110-100) * 80 = +8,000; FX gain = 1100 * (85-80) = +5,500; Total = +13,500
        val usStock = asset("aapl", EngineAssetClass.STOCK, currency = "USD")
        val buyUsd = txn("u1", "aapl", EngineTransactionType.BUY, LocalDate.of(2024, 1, 1), "10", "100", "1000", currency = "USD", fxRate = "80")
        val usdQuote = MarketQuote("aapl", BigDecimal("110"), currency = "USD", fxRateToBase = BigDecimal("85"), priceDate = LocalDate.of(2024, 6, 1))
        val usdRes = PortfolioValuationEngine.evaluateAsset(usStock, listOf(buyUsd), marketQuote = usdQuote, asOfDate = LocalDate.of(2024, 6, 1), fxRateToBase = BigDecimal("85"))

        assertNotNull(usdRes.fxDecomposition)
        assertEquals(0, BigDecimal("8000.00").compareTo(usdRes.fxDecomposition!!.localPriceGainBase))
        assertEquals(0, BigDecimal("5500.00").compareTo(usdRes.fxDecomposition!!.fxGainBase))
        assertEquals(0, BigDecimal("13500.00").compareTo(usdRes.fxDecomposition!!.totalUnrealizedBase))
    }

    @Test
    fun cashLedgerIncludesInterestAndPortfolioFixesDoubleCountingAndLiabilities() {
        val stock = asset("rel", EngineAssetClass.STOCK)
        val cash = asset("hdfc_bank", EngineAssetClass.CASH)
        val loan = asset(
            "home_loan",
            EngineAssetClass.LOAN,
            params = AssetParameters.Liability(
                sanctionedPrincipal = BigDecimal("500000"),
                annualRatePct = BigDecimal("9.0"),
                tenureMonths = 60,
                startDate = LocalDate.of(2024, 1, 1),
            ),
        )

        val buyRel = txn("t1", "rel", EngineTransactionType.BUY, LocalDate.of(2024, 1, 1), "10", "100", "1000")
        val sellRel = txn("t2", "rel", EngineTransactionType.SELL, LocalDate.of(2024, 2, 1), "10", "150", "1500")
        val feeRel = txn("t3", "rel", EngineTransactionType.FEE, LocalDate.of(2024, 2, 1), net = "20")
        val cashDep = txn("t4", "hdfc_bank", EngineTransactionType.BUY, LocalDate.of(2024, 2, 1), net = "1500")
        val cashInt = txn("t5", "hdfc_bank", EngineTransactionType.INTEREST, LocalDate.of(2024, 3, 1), net = "50")
        val loanDraw = txn("t6", "home_loan", EngineTransactionType.BUY, LocalDate.of(2024, 1, 1), net = "500000")

        val portfolio = PortfolioValuationEngine.evaluatePortfolio(
            assets = listOf(stock, cash, loan),
            transactionsByAsset = mapOf(
                "rel" to listOf(buyRel, sellRel, feeRel),
                "hdfc_bank" to listOf(cashDep, cashInt),
                "home_loan" to listOf(loanDraw),
            ),
            asOfDate = LocalDate.of(2024, 4, 1),
        )

        // Cash = 1550 (does NOT double-count rel's +500 realizedPnL on top of cash!)
        assertEquals(0, BigDecimal("1550.00").compareTo(portfolio.totalAssets))
        assertEquals(0, BigDecimal("500.00").compareTo(portfolio.totalRealizedPnL))
        // totalLiabilities comes from real LOAN balance (<500000 after 3 EMIs), NOT feeRel (20)!
        assertTrue(portfolio.totalLiabilities > BigDecimal("470000.00"))
        assertTrue(portfolio.totalLiabilities < BigDecimal("500000.00"))
        assertTrue(portfolio.totalCharges >= BigDecimal("20.00"))

        // Trajectory on profitable sell must end at exact portfolio.netWorth
        val trajectory = PortfolioValuationEngine.calculateTrajectory(
            period = "1Y",
            assets = listOf(stock, cash),
            transactionsByAsset = mapOf(
                "rel" to listOf(buyRel, sellRel, feeRel),
                "hdfc_bank" to listOf(cashDep, cashInt),
            ),
            asOfDate = LocalDate.of(2024, 4, 1),
        )
        assertEquals(0, BigDecimal("1550.00").compareTo(trajectory.detailedPoints.last().valueBase))
    }

    @Test
    fun allocationsNormalizeToExactly100PercentAndCollapseBeyondFiveSegments() {
        val classes = listOf(
            EngineAssetClass.STOCK to "333",
            EngineAssetClass.MUTUAL_FUND to "333",
            EngineAssetClass.FD to "333",
            EngineAssetClass.GOLD to "100",
            EngineAssetClass.CRYPTO to "50",
            EngineAssetClass.CASH to "25",
        )
        val assets = classes.mapIndexed { idx, (cls, _) -> asset("a$idx", cls) }
        val txns = classes.mapIndexed { idx, (_, amt) ->
            "a$idx" to listOf(txn("t$idx", "a$idx", EngineTransactionType.BUY, LocalDate.of(2024, 1, 1), "1", amt, amt))
        }.toMap()

        val summary = PortfolioValuationEngine.evaluatePortfolio(assets, txns, asOfDate = LocalDate.of(2024, 6, 1))
        assertTrue(summary.allocations.size <= 5)
        assertEquals(100, summary.allocations.sumOf { it.percentage })
    }

    @Test
    fun reitReturnOfCapitalReducesCostBasisAndDraftValidatorIsClassAware() {
        val reit = asset("embassy", EngineAssetClass.REIT_INVIT)
        val buy = txn("b1", "embassy", EngineTransactionType.BUY, LocalDate.of(2024, 1, 1), "100", "300", "30000")
        val roc = txn("r1", "embassy", EngineTransactionType.RETURN_OF_CAPITAL, LocalDate.of(2024, 4, 1), net = "2000")

        val res = PortfolioValuationEngine.evaluateAsset(reit, listOf(buy, roc), asOfDate = LocalDate.of(2024, 6, 1))
        assertEquals(0, BigDecimal("28000.00").compareTo(res.totalInvested))
        assertEquals(0, BigDecimal("280.0000").compareTo(res.averageCost))

        assertFalse(DraftMathValidator.hasMathMismatch(EngineAssetClass.FD, EngineTransactionType.BUY, "1", "0", "100000"))
        assertFalse(DraftMathValidator.hasMathMismatch(EngineAssetClass.GOLD, EngineTransactionType.BUY, "10", "7000", "84000")) // 20% making+GST
        assertTrue(DraftMathValidator.hasMathMismatch(EngineAssetClass.STOCK, EngineTransactionType.BUY, "10", "100", "2500"))
    }

    @Test
    fun bigDecimalMathAndXirrConvergeOnIrregularCashflows() {
        val powVal = BigDecimalMath.pow(BigDecimal("1.08"), BigDecimal("0.5"))
        // sqrt(1.08) ~ 1.03923048
        assertTrue(powVal > BigDecimal("1.0392") && powVal < BigDecimal("1.0393"))

        val xirr = ReturnAnalyticsCalculator.calculateXirrPercent(
            listOf(
                CashflowPoint(LocalDate.of(2024, 1, 1), BigDecimal("-10000")),
                CashflowPoint(LocalDate.of(2025, 1, 1), BigDecimal("11200")),
            ),
            asOfDate = LocalDate.of(2025, 1, 1),
        )
        assertNotNull(xirr)
        // 366 days in 2024 (leap year), so annualized slightly under 12%
        assertTrue(xirr!! > BigDecimal("11.90") && xirr < BigDecimal("12.05"))
    }

    @Test
    fun evaluatesMarketStalenessWeekendExemptionAndManualAppraisalReminders() {
        val stock = asset("rel", EngineAssetClass.STOCK)
        val buyStock = txn("b1", "rel", EngineTransactionType.BUY, LocalDate.of(2024, 1, 1), "10", "2500", "25000")
        val fridayCloseMs = java.time.Instant.parse("2026-12-04T10:30:00Z").toEpochMilli() // Friday 16:00 IST
        val sundayRes = PortfolioValuationEngine.evaluateAsset(
            asset = stock,
            transactions = listOf(buyStock),
            marketQuote = MarketQuote(
                assetId = "rel",
                unitPrice = BigDecimal("2950"),
                asOfTimestampMillis = fridayCloseMs,
                priceDate = LocalDate.of(2026, 12, 4),
            ),
            asOfDate = LocalDate.of(2026, 12, 6), // Sunday
        )
        assertFalse(sundayRes.isPriceStale)

        val wednesdayStaleRes = PortfolioValuationEngine.evaluateAsset(
            asset = stock,
            transactions = listOf(buyStock),
            marketQuote = MarketQuote(
                assetId = "rel",
                unitPrice = BigDecimal("2950"),
                asOfTimestampMillis = fridayCloseMs,
                priceDate = LocalDate.of(2026, 12, 4),
            ),
            asOfDate = LocalDate.of(2026, 12, 9), // Wednesday (>5 days old)
        )
        assertTrue(wednesdayStaleRes.isPriceStale)

        // Real estate reminder after 180 days, suppressed by snoozeReminderUntil
        val houseDue = asset("house", EngineAssetClass.HOUSE)
        val buyHouse = txn("h1", "house", EngineTransactionType.BUY, LocalDate.of(2025, 1, 1), "1", "5000000", "5000000")
        val houseRes = PortfolioValuationEngine.evaluateAsset(houseDue, listOf(buyHouse), asOfDate = LocalDate.of(2025, 8, 1))
        assertTrue(houseRes.needsManualValuationReminder)

        val houseSnoozed = houseDue.copy(
            parameters = AssetParameters.RealEstate(snoozeReminderUntil = LocalDate.of(2025, 11, 1)),
        )
        val snoozedRes = PortfolioValuationEngine.evaluateAsset(houseSnoozed, listOf(buyHouse), asOfDate = LocalDate.of(2025, 8, 1))
        assertFalse(snoozedRes.needsManualValuationReminder)
    }

    @Test
    fun newerAssetCurrentPriceOverridesOlderValuationSnapshot() {
        val stock = asset("rel", EngineAssetClass.STOCK).copy(
            currentPrice = BigDecimal("3100.00"),
            currentPriceUpdatedAt = 2_000L,
            currentPriceSource = "YAHOO_FINANCE",
        )
        val buyStock = txn("b1", "rel", EngineTransactionType.BUY, LocalDate.of(2024, 1, 1), "10", "2500", "25000")
        val olderManualVal = EngineValuationPoint(
            id = "v1",
            assetId = "rel",
            valuationDate = LocalDate.of(2026, 12, 6),
            unitPrice = BigDecimal("2800.00"),
            totalValue = BigDecimal("28000.00"),
            source = "MANUAL",
            createdAt = 1_000L,
        )

        val res = PortfolioValuationEngine.evaluateAsset(
            asset = stock,
            transactions = listOf(buyStock),
            valuations = listOf(olderManualVal),
            asOfDate = LocalDate.of(2026, 12, 6),
        )
        assertEquals(0, BigDecimal("31000.00").compareTo(res.currentValue))
        assertEquals("YAHOO_FINANCE", res.priceSource)
    }

    @Test
    fun allAssetClassesComputeCurrentValuesFromTermRateAppreciationAndCustomModels() {
        // 1. FD with tenureMonths (term) instead of explicit maturityDate + autoRenew
        val fdWithTerm = asset(
            "fd_term",
            EngineAssetClass.FD,
            params = AssetParameters.FixedIncome(
                annualRatePct = BigDecimal("8.0"),
                compounding = CompoundingFrequency.QUARTERLY,
                startDate = LocalDate.of(2024, 1, 1),
                tenureMonths = 12,
                autoRenew = false,
            ),
        )
        val fdBuy = txn("b1", "fd_term", EngineTransactionType.BUY, LocalDate.of(2024, 1, 1), net = "100000")
        val fdMatured = PortfolioValuationEngine.evaluateAsset(fdWithTerm, listOf(fdBuy), asOfDate = LocalDate.of(2025, 1, 1))
        assertEquals(EngineAssetStatus.MATURED, fdMatured.status)
        assertTrue(fdMatured.currentValue > BigDecimal("108200.00"))
        assertNotNull(fdMatured.projectedMaturityValue)

        // Auto-renew continues accruing past 12-month term
        val fdAutoRenew = fdWithTerm.copy(
            parameters = (fdWithTerm.parameters as AssetParameters.FixedIncome).copy(autoRenew = true),
        )
        val fdRenewed = PortfolioValuationEngine.evaluateAsset(fdAutoRenew, listOf(fdBuy), asOfDate = LocalDate.of(2026, 1, 1))
        assertEquals(EngineAssetStatus.ACTIVE, fdRenewed.status)
        assertTrue(fdRenewed.currentValue > BigDecimal("117000.00"))

        // 2. Vehicle declining balance vs straight line
        val carDeclining = asset(
            "car_db",
            EngineAssetClass.VEHICLE,
            params = AssetParameters.Vehicle(
                purchaseDate = LocalDate.of(2024, 1, 1),
                depreciationMethod = DepreciationMethod.DECLINING_BALANCE,
                annualDepreciationRatePct = BigDecimal("20"),
                salvageFloorPct = BigDecimal("10"),
            ),
        )
        val carBuy = txn("c1", "car_db", EngineTransactionType.BUY, LocalDate.of(2024, 1, 1), net = "1000000")
        val carAfter1Y = PortfolioValuationEngine.evaluateAsset(carDeclining, listOf(carBuy), asOfDate = LocalDate.of(2025, 1, 1))
        assertEquals(ValuationMethod.DEPRECIATION_MODEL, carAfter1Y.valuationMethod)
        assertTrue(carAfter1Y.currentValue in BigDecimal("799000.00")..BigDecimal("801000.00"))

        // 3. Real Estate appreciation model when no manual appraisal exists
        val houseAppreciated = asset(
            "house_appr",
            EngineAssetClass.HOUSE,
            params = AssetParameters.RealEstate(
                purchaseDate = LocalDate.of(2024, 1, 1),
                annualAppreciationPct = BigDecimal("10"),
                ownershipPct = BigDecimal("100"),
            ),
        )
        val houseBuy = txn("h1", "house_appr", EngineTransactionType.BUY, LocalDate.of(2024, 1, 1), net = "5000000")
        val houseAfter1Y = PortfolioValuationEngine.evaluateAsset(houseAppreciated, listOf(houseBuy), asOfDate = LocalDate.of(2025, 1, 1))
        assertEquals(ValuationMethod.APPRAISAL, houseAfter1Y.valuationMethod)
        assertEquals("APPRECIATION_MODEL", houseAfter1Y.priceSource)
        assertTrue(houseAfter1Y.currentValue > BigDecimal("5490000.00"))

        // 4. NPS / Insurance expected annual return model
        val nps = asset(
            "nps_1",
            EngineAssetClass.NPS,
            params = AssetParameters.MutualFund(expectedAnnualReturnPct = BigDecimal("10")),
        )
        val npsBuy = txn("n1", "nps_1", EngineTransactionType.BUY, LocalDate.of(2024, 1, 1), "100", "100", "10000")
        val npsRes = PortfolioValuationEngine.evaluateAsset(nps, listOf(npsBuy), asOfDate = LocalDate.of(2025, 1, 1))
        assertEquals(ValuationMethod.FIXED_INCOME_ACCRUAL, npsRes.valuationMethod)
        assertTrue(npsRes.currentValue > BigDecimal("10990.00"))

        // 5. OTHER with CustomValuationMode.FIXED_INCOME and DEPRECIATING
        val otherFi = asset(
            "other_fi",
            EngineAssetClass.OTHER,
            params = AssetParameters.Custom(
                valuationMode = CustomValuationMode.FIXED_INCOME,
                annualRatePct = BigDecimal("9"),
            ),
        )
        val otherFiBuy = txn("of1", "other_fi", EngineTransactionType.BUY, LocalDate.of(2024, 1, 1), net = "50000")
        val otherFiRes = PortfolioValuationEngine.evaluateAsset(otherFi, listOf(otherFiBuy), asOfDate = LocalDate.of(2025, 1, 1))
        assertEquals(ValuationMethod.FIXED_INCOME_ACCRUAL, otherFiRes.valuationMethod)
        assertTrue(otherFiRes.currentValue > BigDecimal("54400.00"))

        val otherDep = asset(
            "other_dep",
            EngineAssetClass.OTHER,
            params = AssetParameters.Custom(
                valuationMode = CustomValuationMode.DEPRECIATING,
                depreciationRatePct = BigDecimal("25"),
                salvageFloorPct = BigDecimal("10"),
            ),
        )
        val otherDepBuy = txn("od1", "other_dep", EngineTransactionType.BUY, LocalDate.of(2024, 1, 1), net = "40000")
        val otherDepRes = PortfolioValuationEngine.evaluateAsset(otherDep, listOf(otherDepBuy), asOfDate = LocalDate.of(2025, 1, 1))
        assertEquals(ValuationMethod.DEPRECIATION_MODEL, otherDepRes.valuationMethod)
        assertTrue(otherDepRes.currentValue in BigDecimal("29900.00")..BigDecimal("30100.00"))
    }

    @Test
    fun sovereignBondAndCorporateDebentureComputeDistinctAccrualsAndTds() {
        val govBond = asset(
            "gsec_2034",
            EngineAssetClass.BOND,
            params = AssetParameters.FixedIncome(
                instrumentType = FixedIncomeInstrumentType.SOVEREIGN_BOND,
                annualRatePct = BigDecimal("7.20"),
                compounding = CompoundingFrequency.HALF_YEARLY,
                startDate = LocalDate.of(2026, 1, 1),
                maturityDate = LocalDate.of(2034, 1, 1),
                isCumulative = false,
                faceValue = BigDecimal("1000"),
                tdsRatePct = BigDecimal("10"), // ignored for sovereign bonds
                isListed = true,
            ),
        )
        val govBuy = txn(
            id = "gb1",
            assetId = "gsec_2034",
            type = EngineTransactionType.BUY,
            date = LocalDate.of(2026, 1, 1),
            qty = "10",
            price = "1000",
            net = "10000",
        )
        // 30/360: 2026-01-01 to 2026-04-01 = 90/360 = 0.25yr => 10000 * 7.20% * 0.25 = 180.00 (0 TDS)
        val govSummary = PortfolioValuationEngine.evaluateAsset(
            asset = govBond,
            transactions = listOf(govBuy),
            asOfDate = LocalDate.of(2026, 4, 1),
        )
        assertEquals("SOVEREIGN_BOND_ACCRUAL", govSummary.priceSource)
        assertEquals(0, BigDecimal("180.00").compareTo(govSummary.accruedInterest))

        val corpNcd = asset(
            "ncd_hdfc",
            EngineAssetClass.BOND,
            params = AssetParameters.FixedIncome(
                instrumentType = FixedIncomeInstrumentType.CORPORATE_DEBENTURE,
                annualRatePct = BigDecimal("10"),
                compounding = CompoundingFrequency.ANNUAL,
                startDate = LocalDate.of(2026, 1, 1),
                maturityDate = LocalDate.of(2029, 1, 1),
                isCumulative = true,
                faceValue = BigDecimal("1000"),
                accruedInterestPaidOnBuy = BigDecimal("50"),
                dayCountConvention = DayCountConvention.ACTUAL_365,
                tdsRatePct = BigDecimal("10"),
                isListed = false,
            ),
        )
        val ncdBuy = txn(
            id = "nb1",
            assetId = "ncd_hdfc",
            type = EngineTransactionType.BUY,
            date = LocalDate.of(2026, 1, 1),
            qty = "10",
            price = "980",
            net = "9800",
        )
        val ncdSummary = PortfolioValuationEngine.evaluateAsset(
            asset = corpNcd,
            transactions = listOf(ncdBuy),
            asOfDate = LocalDate.of(2027, 1, 1),
        )
        assertEquals("DEBENTURE_ACCRUAL", ncdSummary.priceSource)
        assertEquals(0, BigDecimal("850.00").compareTo(ncdSummary.accruedInterest))
        assertEquals(0, BigDecimal("10650.00").compareTo(ncdSummary.currentValue))
    }

    @Test
    fun capitalGainsDifferentiatesEquityVsNonEquityFifoHoldingPeriods() {
        val stock = EngineAsset(
            id = "infy",
            assetClass = EngineAssetClass.STOCK,
            displayName = "Infosys",
            currency = "INR",
            currentPrice = BigDecimal("200"),
        )
        val sellDate = LocalDate.of(2026, 6, 1)
        val eqSummary = PortfolioValuationEngine.evaluateAsset(
            asset = stock,
            transactions = listOf(
                txn("eb1", "infy", EngineTransactionType.BUY, sellDate.minusDays(400), "5", "100", "500"),
                txn("eb2", "infy", EngineTransactionType.BUY, sellDate.minusDays(100), "5", "120", "600"),
                txn("es1", "infy", EngineTransactionType.SELL, sellDate, "8", "200", "1600"),
            ),
            asOfDate = sellDate,
        )
        val eqDetail = eqSummary.transactionGains["es1"]!!
        assertEquals(2, eqDetail.lotSlices.size)
        assertEquals(true, eqDetail.isEquityAsset)
        assertEquals(365L, eqDetail.holdingThresholdDays)
        assertEquals(0, BigDecimal("500.00").compareTo(eqDetail.ltcgGain))
        assertEquals(0, BigDecimal("240.00").compareTo(eqDetail.stcgGain))

        val flat = asset("flat_1", EngineAssetClass.HOUSE)
        val flatSummary = PortfolioValuationEngine.evaluateAsset(
            asset = flat,
            transactions = listOf(
                txn("hb1", "flat_1", EngineTransactionType.BUY, sellDate.minusDays(500), net = "5000000"),
                txn("hs1", "flat_1", EngineTransactionType.SELL, sellDate, net = "5500000"),
            ),
            asOfDate = sellDate,
        )
        val flatDetail = flatSummary.transactionGains["hs1"]!!
        assertEquals(false, flatDetail.isEquityAsset)
        assertEquals(730L, flatDetail.holdingThresholdDays)
        assertEquals(0, BigDecimal("500000.00").compareTo(flatDetail.stcgGain))
        assertEquals(0, BigDecimal.ZERO.compareTo(flatDetail.ltcgGain))
    }

    @Test
    fun calculateInvestedTrajectoryTracksCostBasisIndependentOfMarketPrice() {
        val stock = EngineAsset(
            id = "tcs",
            assetClass = EngineAssetClass.STOCK,
            displayName = "TCS",
            currency = "INR",
            currentPrice = BigDecimal("500"), // Huge market surge must not inflate invested capital curve
        )
        val loan = asset("home_loan", EngineAssetClass.LOAN)
        val b1 = txn("b1", "tcs", EngineTransactionType.BUY, LocalDate.of(2026, 8, 1), "10", "100", "1000")
        val s1 = txn("s1", "tcs", EngineTransactionType.SELL, LocalDate.of(2026, 9, 15), "4", "300", "1200")
        val b2 = txn("b2", "tcs", EngineTransactionType.BUY, LocalDate.of(2026, 10, 20), "5", "200", "1000")
        val l1 = txn("l1", "home_loan", EngineTransactionType.BUY, LocalDate.of(2026, 8, 1), net = "500000")

        val invested = PortfolioValuationEngine.calculateInvestedTrajectory(
            period = "6M",
            assets = listOf(stock, loan),
            transactionsByAsset = mapOf(
                "tcs" to listOf(b1, s1, b2),
                "home_loan" to listOf(l1),
            ),
            asOfDate = LocalDate.of(2026, 11, 17),
        )

        // Initially 0 -> 1000 after Aug 1 buy -> drops to 600 after Sep 15 partial sell -> ends at 1600 after Oct 20 buy
        // Loan is excluded and 500 market price surge is excluded.
        assertEquals(0, BigDecimal.ZERO.compareTo(invested.minAmount))
        assertEquals(0, BigDecimal("1600.00").compareTo(invested.maxAmount))
        assertEquals(0, BigDecimal("1600.00").compareTo(invested.detailedPoints.last().valueBase))
    }
}
