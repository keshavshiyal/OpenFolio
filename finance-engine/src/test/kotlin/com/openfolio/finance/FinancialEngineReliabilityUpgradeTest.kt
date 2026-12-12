package com.openfolio.finance

import com.openfolio.finance.engine.PortfolioValuationEngine
import com.openfolio.finance.math.DraftMathValidator
import com.openfolio.finance.math.CashflowPoint
import com.openfolio.finance.math.ReturnAnalyticsCalculator
import com.openfolio.finance.model.AssetParameters
import com.openfolio.finance.model.CompoundingFrequency
import com.openfolio.finance.model.DayCountConvention
import com.openfolio.finance.model.EngineAsset
import com.openfolio.finance.model.EngineAssetClass
import com.openfolio.finance.model.EngineAssetStatus
import com.openfolio.finance.model.EngineTransaction
import com.openfolio.finance.model.EngineTransactionType
import com.openfolio.finance.model.FixedIncomeInstrumentType
import com.openfolio.finance.model.MarketQuote
import com.openfolio.finance.model.MutualFundTaxCategory
import com.openfolio.finance.model.TaxTerm
import com.openfolio.finance.model.XirrStatus
import com.openfolio.finance.tax.IndianTaxRuleEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate
import java.util.TreeMap

class FinancialEngineReliabilityUpgradeTest {

    private fun stock(id: String, currency: String = "INR") = EngineAsset(
        id = id,
        assetClass = EngineAssetClass.STOCK,
        displayName = id,
        currency = currency,
    )

    private fun tx(
        id: String,
        assetId: String,
        type: EngineTransactionType,
        date: LocalDate,
        qty: String? = null,
        price: String? = null,
        gross: String = "0",
        fees: String = "0",
        taxes: String = "0",
        net: String = gross,
        currency: String = "INR",
        fxRate: String? = null,
        baseCurrencyAmount: String? = null,
        isSelfTransfer: Boolean = false,
        splitFactor: String? = null,
        accountId: String = "default_account",
        transferLinkId: String? = null,
        origAcqDate: LocalDate? = null,
    ) = EngineTransaction(
        id = id,
        accountId = accountId,
        assetId = assetId,
        type = type,
        tradeDate = date,
        quantity = qty?.let(::BigDecimal),
        unitPrice = price?.let(::BigDecimal),
        grossAmount = BigDecimal(gross),
        fees = BigDecimal(fees),
        taxes = BigDecimal(taxes),
        netAmount = BigDecimal(net),
        currency = currency,
        fxRate = fxRate?.let(::BigDecimal),
        baseCurrencyAmount = baseCurrencyAmount?.let(::BigDecimal),
        isSelfTransfer = isSelfTransfer,
        splitRatioOrAllocationFactor = splitFactor?.let(::BigDecimal),
        transferLinkId = transferLinkId,
        originalAcquisitionDate = origAcqDate,
    )

    @Test
    fun fifoCrossAssetTransferPreservesCostBasisAcquisitionDateAndGeneratesNoArtificialGains() {
        val brokerA = stock("rel_zerodha")
        val brokerB = stock("rel_groww")

        val buyA = tx(
            id = "b1",
            assetId = "rel_zerodha",
            type = EngineTransactionType.BUY,
            date = LocalDate.of(2020, 1, 10),
            qty = "100",
            price = "1000",
            gross = "100000",
            net = "100000",
            accountId = "zerodha",
        )
        val xferOut = tx(
            id = "xo1",
            assetId = "rel_zerodha",
            type = EngineTransactionType.TRANSFER_OUT,
            date = LocalDate.of(2023, 6, 1),
            qty = "100",
            net = "0",
            isSelfTransfer = true,
            accountId = "zerodha",
            transferLinkId = "xfer_rel_01",
        )
        val xferIn = tx(
            id = "xi1",
            assetId = "rel_groww",
            type = EngineTransactionType.TRANSFER_IN,
            date = LocalDate.of(2023, 6, 1),
            qty = "100",
            net = "0",
            isSelfTransfer = true,
            accountId = "groww",
            transferLinkId = "xfer_rel_01",
        )
        val partialSellB = tx(
            id = "s1",
            assetId = "rel_groww",
            type = EngineTransactionType.SELL,
            date = LocalDate.of(2024, 1, 15),
            qty = "40",
            price = "1500",
            gross = "60000",
            net = "60000",
            accountId = "groww",
        )

        // Verify pure transfer state first (no sell yet)
        val transferOnly = PortfolioValuationEngine.evaluatePortfolio(
            assets = listOf(brokerA, brokerB),
            transactionsByAsset = mapOf(
                "rel_zerodha" to listOf(buyA, xferOut),
                "rel_groww" to listOf(xferIn),
            ),
            asOfDate = LocalDate.of(2023, 12, 1),
        )
        assertEquals(0, BigDecimal.ZERO.compareTo(transferOnly.totalRealizedPnL))
        val sumA = transferOnly.assetSummaries["rel_zerodha"]!!
        val sumB = transferOnly.assetSummaries["rel_groww"]!!
        assertEquals(0, BigDecimal.ZERO.compareTo(sumA.totalQuantity))
        assertEquals(0, BigDecimal.ZERO.compareTo(sumA.totalInvested))
        assertEquals(0, BigDecimal("100").compareTo(sumB.totalQuantity))
        assertEquals(0, BigDecimal("100000.00").compareTo(sumB.totalInvested))
        assertEquals(LocalDate.of(2020, 1, 10), sumB.lots.single().acquiredDate)
        assertEquals(0, BigDecimal("1000").compareTo(sumB.lots.single().costPerUnit.stripTrailingZeros()))

        // Subsequent sell in Broker B must classify gain as LTCG using 2020-01-10 original buy date
        val postSell = PortfolioValuationEngine.evaluatePortfolio(
            assets = listOf(brokerA, brokerB),
            transactionsByAsset = mapOf(
                "rel_zerodha" to listOf(buyA, xferOut),
                "rel_groww" to listOf(xferIn, partialSellB),
            ),
            asOfDate = LocalDate.of(2024, 2, 1),
        )
        val postB = postSell.assetSummaries["rel_groww"]!!
        assertEquals(0, BigDecimal("60").compareTo(postB.totalQuantity))
        assertEquals(0, BigDecimal("60000.00").compareTo(postB.totalInvested))
        // Gain on 40 units sold at 1500 vs original cost 1000 = +20,000 LTCG
        assertEquals(0, BigDecimal("20000.00").compareTo(postB.realizedPnL))
        assertEquals(0, BigDecimal.ZERO.compareTo(postB.stcgRealized))
        assertEquals(0, BigDecimal("20000.00").compareTo(postB.ltcgRealized))
        assertTrue(postSell.reconciliation?.isReconciled == true)
    }

    @Test
    fun unlinkedZeroCostTransferInNeverCreatesZeroCostArtificialLots() {
        val s = stock("unlinked_stk")
        val rogueTransfer = tx(
            id = "ti1",
            assetId = "unlinked_stk",
            type = EngineTransactionType.TRANSFER_IN,
            date = LocalDate.of(2024, 5, 1),
            qty = "25",
            net = "0",
            isSelfTransfer = true,
        )
        val summary = PortfolioValuationEngine.evaluateAsset(s, listOf(rogueTransfer), asOfDate = LocalDate.of(2024, 6, 1))
        assertTrue(summary.lots.isEmpty())
        assertEquals(0, BigDecimal.ZERO.compareTo(summary.totalQuantity))
        assertEquals(0, BigDecimal("25").compareTo(summary.unlinkedTransferInQuantity))
        assertTrue(summary.unlinkedTransferInTransactionIds.contains("ti1"))
        assertTrue(summary.isProvisional)
        assertTrue(summary.hasUnknownCostBasis)
    }

    @Test
    fun stockSplitAndBonusAdjustLotsAndPreserveCostBasis() {
        val asset = stock("infy")
        val buy = tx("b1", "infy", EngineTransactionType.BUY, LocalDate.of(2021, 1, 10), qty = "10", price = "1000", gross = "10000")
        val split2for1 = tx("sp1", "infy", EngineTransactionType.SPLIT, LocalDate.of(2022, 1, 10), splitFactor = "2")
        val bonus1for1 = tx("bn1", "infy", EngineTransactionType.BONUS, LocalDate.of(2023, 6, 1), splitFactor = "1")

        val quote = MarketQuote("infy", BigDecimal("400"), priceDate = LocalDate.of(2024, 8, 1))
        val res = PortfolioValuationEngine.evaluateAsset(
            asset,
            listOf(buy, split2for1, bonus1for1),
            marketQuote = quote,
            asOfDate = LocalDate.of(2024, 8, 1),
        )
        // 10 * 2 (split) = 20 @ 500 cost; then 1:1 bonus adds 20 free shares on 2023-06-01 -> total 40 shares, total cost still 10,000
        assertEquals(0, BigDecimal("40").compareTo(res.totalQuantity))
        assertEquals(0, BigDecimal("10000.00").compareTo(res.totalInvested))
        assertEquals(0, BigDecimal("250.0000").compareTo(res.averageCost))
        assertEquals(0, BigDecimal("16000.00").compareTo(res.currentValue))
        assertEquals(0, BigDecimal("6000.00").compareTo(res.unrealizedPnL))
        assertEquals(2, res.lots.size)
        assertEquals(LocalDate.of(2021, 1, 10), res.lots[0].acquiredDate)
        assertEquals(LocalDate.of(2023, 6, 1), res.lots[1].acquiredDate)
        assertEquals(0, BigDecimal.ZERO.compareTo(res.lots[1].costPerUnit))
        assertTrue(res.reconciliation?.isReconciled == true)
    }

    @Test
    fun missingFxRateNeverDefaultsToOneAndQuoteDefaultDoesNotOverrideFxTable() {
        val usStock = stock("msft", currency = "USD")
        val buy = tx("b1", "msft", EngineTransactionType.BUY, LocalDate.of(2024, 1, 5), qty = "10", price = "400", gross = "4000", currency = "USD")
        val quoteDefaultFx = MarketQuote("msft", BigDecimal("450"), currency = "USD", priceDate = LocalDate.of(2024, 6, 1))
        assertNull(quoteDefaultFx.fxRateToBase)

        // 1. Missing FX completely -> unresolved state, NEVER 1.0!
        val unresolvedSummary = PortfolioValuationEngine.evaluatePortfolio(
            assets = listOf(usStock),
            transactionsByAsset = mapOf("msft" to listOf(buy)),
            marketQuotesByAsset = mapOf("msft" to quoteDefaultFx),
            fxRatesToBase = emptyMap(),
            baseCurrency = "INR",
            asOfDate = LocalDate.of(2024, 6, 1),
        )
        assertTrue(unresolvedSummary.hasUnresolvedFx)
        assertTrue(unresolvedSummary.unresolvedFxCurrencies.contains("USD"))
        assertEquals(0, BigDecimal.ZERO.compareTo(unresolvedSummary.totalAssets))
        val msftSummary = unresolvedSummary.assetSummaries["msft"]!!
        assertTrue(msftSummary.isFxUnresolved)
        assertEquals(0, BigDecimal.ZERO.compareTo(msftSummary.fxRateToBase))
        assertEquals(0, BigDecimal("4500.00").compareTo(msftSummary.currentValue))

        // 2. Quote with null fxRateToBase must NOT override fxRatesToBase["USD"] = 84.0
        val resolvedPortfolio = PortfolioValuationEngine.evaluatePortfolio(
            assets = listOf(usStock),
            transactionsByAsset = mapOf("msft" to listOf(buy)),
            marketQuotesByAsset = mapOf("msft" to quoteDefaultFx),
            fxRatesToBase = mapOf("USD" to BigDecimal("84.0")),
            baseCurrency = "INR",
            asOfDate = LocalDate.of(2024, 6, 1),
        )
        assertFalse(resolvedPortfolio.hasUnresolvedFx)
        assertEquals(0, BigDecimal("378000.00").compareTo(resolvedPortfolio.totalAssets))

        // 3. Mismatched quote currency (EUR) on USD asset with no EUR FX must ignore mismatched quote & warn
        val mismatchQuote = MarketQuote("msft", BigDecimal("999"), currency = "EUR", priceDate = LocalDate.of(2024, 6, 1))
        val mismatchPortfolio = PortfolioValuationEngine.evaluatePortfolio(
            assets = listOf(usStock),
            transactionsByAsset = mapOf("msft" to listOf(buy)),
            marketQuotesByAsset = mapOf("msft" to mismatchQuote),
            fxRatesToBase = mapOf("USD" to BigDecimal("84.0")),
            baseCurrency = "INR",
            asOfDate = LocalDate.of(2024, 6, 1),
        )
        val mismatchAsset = mismatchPortfolio.assetSummaries["msft"]!!
        assertTrue(mismatchAsset.warnings.any { it.contains("Quote currency") })
        // Fallback to cost basis (4000 USD * 84 = 336000 INR), NOT 999 * 10!
        assertEquals(0, BigDecimal("4000.00").compareTo(mismatchAsset.currentValue))
    }

    @Test
    fun historicalTransactionDateFxMapsComputeAccurateBaseCostBasisAndFxGain() {
        val usStock = stock("nvda", currency = "USD")
        val buy = tx("b1", "nvda", EngineTransactionType.BUY, LocalDate.of(2023, 1, 10), qty = "10", price = "100", gross = "1000", currency = "USD")
        val sell = tx("s1", "nvda", EngineTransactionType.SELL, LocalDate.of(2024, 6, 10), qty = "4", price = "150", gross = "600", currency = "USD")
        val histMap = mapOf(
            "USD" to TreeMap<LocalDate, BigDecimal>().apply {
                put(LocalDate.of(2023, 1, 1), BigDecimal("80"))
                put(LocalDate.of(2024, 6, 1), BigDecimal("85"))
            },
        )
        val quote = MarketQuote("nvda", BigDecimal("160"), currency = "USD", priceDate = LocalDate.of(2024, 12, 1))

        val portfolio = PortfolioValuationEngine.evaluatePortfolio(
            assets = listOf(usStock),
            transactionsByAsset = mapOf("nvda" to listOf(buy, sell)),
            marketQuotesByAsset = mapOf("nvda" to quote),
            fxRatesToBase = mapOf("USD" to BigDecimal("86")),
            baseCurrency = "INR",
            asOfDate = LocalDate.of(2024, 12, 1),
            historicalFxRates = histMap,
        )
        val summary = portfolio.assetSummaries["nvda"]!!
        // Remaining 6 shares bought @ $100 * 80 FX = 48,000 INR invested
        assertEquals(0, BigDecimal("48000.00").compareTo(summary.totalInvestedBase))
        // Sold 4 shares: proceeds $600 * 85 FX = 51,000 INR; cost $400 * 80 FX = 32,000 INR => realized INR = 19,000
        assertEquals(0, BigDecimal("19000.00").compareTo(summary.realizedPnLBase))
        // Current 6 shares @ $160 * 86 spot FX = 82,560 INR
        assertEquals(0, BigDecimal("82560.00").compareTo(summary.currentValueBase))
    }

    @Test
    fun fixedIncomeAndPpfCapitalizedInterestCountedExactlyOnceAndReconciled() {
        val ppf = EngineAsset(
            id = "ppf_1",
            assetClass = EngineAssetClass.PPF,
            displayName = "PPF Account",
            parameters = AssetParameters.ProvidentFund(annualRatePct = BigDecimal("7.1")),
        )
        val depositApr1 = tx("d1", "ppf_1", EngineTransactionType.BUY, LocalDate.of(2023, 4, 1), net = "100000")
        // Delayed FY 2023-24 passbook interest credited in August 2024
        val delayedPassbookInterest = tx("i1", "ppf_1", EngineTransactionType.INTEREST, LocalDate.of(2024, 8, 15), net = "7100")

        val nonCumFd = EngineAsset(
            id = "fd_payout",
            assetClass = EngineAssetClass.FD,
            displayName = "Payout FD",
            parameters = AssetParameters.FixedIncome(
                principal = BigDecimal("100000"),
                annualRatePct = BigDecimal("8.0"),
                startDate = LocalDate.of(2024, 1, 1),
                maturityDate = LocalDate.of(2025, 1, 1),
                isCumulative = false,
                compounding = CompoundingFrequency.QUARTERLY,
            ),
        )
        val fdBuy = tx("fb1", "fd_payout", EngineTransactionType.BUY, LocalDate.of(2024, 1, 1), net = "100000")
        val fdCashCoupon = tx("fi1", "fd_payout", EngineTransactionType.INTEREST, LocalDate.of(2024, 4, 1), net = "2000")

        val portfolio = PortfolioValuationEngine.evaluatePortfolio(
            assets = listOf(ppf, nonCumFd),
            transactionsByAsset = mapOf(
                "ppf_1" to listOf(depositApr1, delayedPassbookInterest),
                "fd_payout" to listOf(fdBuy, fdCashCoupon),
            ),
            asOfDate = LocalDate.of(2024, 9, 30),
        )

        val ppfSummary = portfolio.assetSummaries["ppf_1"]!!
        // Capitalized interest must be counted ONCE as 7100, NOT 7100 + 7100!
        assertEquals(0, BigDecimal("7100.00").compareTo(ppfSummary.capitalizedIncome))
        assertEquals(0, BigDecimal.ZERO.compareTo(ppfSummary.cashIncome))
        assertTrue(ppfSummary.accruedIncome > BigDecimal.ZERO)
        // Expected PPF balance ~ 100000 + 7100 + (6 months Apr..Sep on 107100 = 3802.05) = 110902.05
        assertEquals(0, BigDecimal("110902.05").compareTo(ppfSummary.currentValue))
        assertEquals(0, BigDecimal("10902.05").compareTo(ppfSummary.netTotalReturn))
        // Asset XIRR must reflect ~7.1% annualized yield, not ~11.8% from double-counting capitalized interest
        assertNotNull(ppfSummary.xirrPercent)
        assertTrue(ppfSummary.xirrPercent!! >= BigDecimal("6.80") && ppfSummary.xirrPercent!! <= BigDecimal("7.50"))

        // Cash income only counts distributed interest (2000 from payout FD), NOT capitalized PPF interest!
        assertEquals(0, BigDecimal("2000.00").compareTo(portfolio.totalCashIncome))
        assertEquals(0, BigDecimal("7100.00").compareTo(portfolio.totalCapitalizedIncome))
        assertTrue(portfolio.reconciliation?.isReconciled == true)
    }

    @Test
    fun loanAccruesInterestAfterLastRepaymentAndAppliesDisbursementsOnActualDates() {
        // Test 1: Additional disbursement on Jul 1 must NOT accrue interest retroactively from Jan 1
        val draws = listOf(
            tx("d1", "loan_1", EngineTransactionType.BUY, LocalDate.of(2024, 1, 1), net = "500000"),
            tx("d2", "loan_1", EngineTransactionType.BUY, LocalDate.of(2024, 7, 1), net = "300000"),
        )
        val singleAsset = EngineAsset(
            id = "loan_1",
            assetClass = EngineAssetClass.LOAN,
            displayName = "Construction Loan",
            parameters = AssetParameters.Liability(
                sanctionedPrincipal = BigDecimal("500000"),
                annualRatePct = BigDecimal("10.0"),
                tenureMonths = 60,
                startDate = LocalDate.of(2024, 1, 1),
            ),
        )
        val summary = PortfolioValuationEngine.evaluateAsset(
            asset = singleAsset,
            transactions = draws,
            asOfDate = LocalDate.of(2024, 10, 1),
        )
        // Interest on 500k (Jan 1..Jul 1 = 182 days @ 10% = ~24931) + 800k (Jul 1..Oct 1 = 92 days @ 10% = ~20164)
        // Must be clearly below 800k * 10% * 274/365 (~60,054) because 300k only started Jul 1!
        assertTrue(summary.totalCharges < BigDecimal("48000.00"))
        assertTrue(summary.totalCharges > BigDecimal("42000.00"))

        // Test 2: Interest continues accruing after last repayment up to asOfDate, with partial repayment hitting interest first
        val amortAfterStop = ReturnAnalyticsCalculator.calculateLoanAmortization(
            sanctionedPrincipal = BigDecimal("100000"),
            annualRatePct = BigDecimal("12.0"),
            tenureMonths = 12,
            explicitEmi = null,
            startDate = LocalDate.of(2024, 1, 1),
            transactions = listOf(
                tx("l1", "l", EngineTransactionType.BUY, LocalDate.of(2024, 1, 1), net = "100000"),
                tx("r1", "l", EngineTransactionType.REPAYMENT, LocalDate.of(2024, 2, 1), net = "5000"),
            ),
            asOfDate = LocalDate.of(2024, 8, 1),
        )
        // Repayments stopped Feb 1, valuation on Aug 1 -> ~6 months of unpaid accrued interest must exist!
        assertTrue(amortAfterStop.accruedInterest > BigDecimal("5000.00"))
        assertEquals(
            0,
            amortAfterStop.outstandingPrincipal.add(amortAfterStop.accruedInterest).compareTo(amortAfterStop.totalPayoffBalance),
        )
    }

    @Test
    fun transactionQuantityUsesGrossAmountNotNetAndFlagsIncompleteTransactions() {
        val stk = stock("tcs")
        // Buy with unitPrice=100, gross=1000, fees=20, taxes=5, net=1025, quantity omitted
        val buyOmittedQty = tx(
            id = "b_no_qty",
            assetId = "tcs",
            type = EngineTransactionType.BUY,
            date = LocalDate.of(2024, 1, 10),
            qty = null,
            price = "100",
            gross = "1000",
            fees = "20",
            taxes = "5",
            net = "1025",
        )
        val res = PortfolioValuationEngine.evaluateAsset(stk, listOf(buyOmittedQty), asOfDate = LocalDate.of(2024, 6, 1))
        // Derived qty MUST be 10 (gross 1000 / 100), NOT 10.25 (net 1025 / 100)!
        assertEquals(0, BigDecimal("10").compareTo(res.totalQuantity))
        assertEquals(0, BigDecimal("1025.00").compareTo(res.totalInvested))
        assertFalse(res.hasIncompleteTransactions)

        // Missing BOTH qty and unitPrice must flag incomplete and NEVER invent qty = 1
        val incompleteBuy = tx(
            id = "b_incomplete",
            assetId = "tcs",
            type = EngineTransactionType.BUY,
            date = LocalDate.of(2024, 2, 1),
            qty = null,
            price = null,
            gross = "5000",
            net = "5000",
        )
        val incRes = PortfolioValuationEngine.evaluateAsset(stk, listOf(incompleteBuy), asOfDate = LocalDate.of(2024, 6, 1))
        assertTrue(incRes.hasIncompleteTransactions)
        assertEquals(0, BigDecimal.ZERO.compareTo(incRes.totalQuantity))
        assertTrue(
            DraftMathValidator.isFlaggedForReview(
                confidence = 95,
                assetClass = EngineAssetClass.STOCK,
                transactionType = EngineTransactionType.BUY,
                quantityRaw = "0",
                priceRaw = "0",
                netAmountRaw = "5000",
            ),
        )
    }

    @Test
    fun exactIndianTaxHoldingBoundariesHybridFundsSgbAndVdaRules() {
        val eq = stock("eq")
        val leapBuy = LocalDate.of(2023, 2, 28)
        // Exact 12-month anniversary (2024-02-28) -> STILL STCG! Day after (2024-02-29) -> LTCG!
        val preBoundary = IndianTaxRuleEngine.evaluateSlice(eq, leapBuy, LocalDate.of(2024, 2, 28), BigDecimal("10000"))
        val postBoundary = IndianTaxRuleEngine.evaluateSlice(eq, leapBuy, LocalDate.of(2024, 2, 29), BigDecimal("10000"))
        assertEquals(TaxTerm.SHORT_TERM, preBoundary.taxTerm)
        assertEquals(TaxTerm.LONG_TERM, postBoundary.taxTerm)

        // Pre vs Post Finance Act 2024 tax rates on equity LTCG
        val postFA24Ltcg = IndianTaxRuleEngine.evaluateSlice(eq, LocalDate.of(2023, 1, 1), LocalDate.of(2024, 7, 25), BigDecimal("10000"))
        assertEquals(0, BigDecimal("1250.00").compareTo(postFA24Ltcg.estimatedTax!!)) // 12.5%

        // Balanced Hybrid MF (35-65% Eq) must NOT be treated as Debt MF under Sec 50AA
        val balancedHybrid = EngineAsset(
            id = "bh_mf",
            assetClass = EngineAssetClass.MUTUAL_FUND,
            displayName = "Balanced Hybrid",
            parameters = AssetParameters.MutualFund(taxCategory = MutualFundTaxCategory.HYBRID_BALANCED),
        )
        val hybridEval = IndianTaxRuleEngine.evaluateSlice(
            balancedHybrid,
            LocalDate.of(2023, 5, 1), // post Apr 1 2023!
            LocalDate.of(2025, 6, 1), // >24 months post-FA24 -> LTCG!
            BigDecimal("20000"),
        )
        assertEquals(TaxTerm.LONG_TERM, hybridEval.taxTerm)
        assertEquals(0, BigDecimal("2500.00").compareTo(hybridEval.estimatedTax!!))

        // SGB held until 8Y maturity -> EXEMPT!
        val sgb = EngineAsset(
            id = "sgb_1",
            assetClass = EngineAssetClass.SGB,
            displayName = "SGB 2016",
            parameters = AssetParameters.SovereignGoldBond(
                issueDate = LocalDate.of(2016, 8, 5),
                maturityDate = LocalDate.of(2024, 8, 5),
            ),
        )
        val sgbMat = IndianTaxRuleEngine.evaluateSlice(sgb, LocalDate.of(2016, 8, 5), LocalDate.of(2024, 8, 5), BigDecimal("50000"))
        assertEquals(TaxTerm.EXEMPT, sgbMat.taxTerm)
        assertEquals(0, BigDecimal.ZERO.compareTo(sgbMat.taxableGain))

        // Crypto/VDA Section 115BBH: always 30% flat, and VDA loss CANNOT offset VDA gain!
        val btc = EngineAsset(id = "btc", assetClass = EngineAssetClass.CRYPTO, displayName = "Bitcoin")
        val btcRes = PortfolioValuationEngine.evaluateAsset(
            asset = btc,
            transactions = listOf(
                tx("b1", "btc", EngineTransactionType.BUY, LocalDate.of(2022, 6, 1), qty = "1", price = "2000000", gross = "2000000"),
                tx("b2", "btc", EngineTransactionType.BUY, LocalDate.of(2023, 6, 1), qty = "1", price = "3000000", gross = "3000000"),
                tx("s1", "btc", EngineTransactionType.SELL, LocalDate.of(2024, 1, 1), qty = "1", price = "2500000", gross = "2500000"), // +500k gain
                tx("s2", "btc", EngineTransactionType.SELL, LocalDate.of(2024, 2, 1), qty = "1", price = "2800000", gross = "2800000"), // -200k loss
            ),
            asOfDate = LocalDate.of(2024, 3, 1),
        )
        // Accounting net gain = 500k - 200k = 300k, BUT VDA taxable gain under Sec 115BBH = 500k (loss ignored), tax = 150k!
        assertEquals(0, BigDecimal("300000.00").compareTo(btcRes.vdaRealized))
        assertEquals(0, BigDecimal("500000.00").compareTo(btcRes.vdaTaxableGain))
        assertEquals(0, BigDecimal("150000.00").compareTo(btcRes.estimatedTax!!))
    }

    @Test
    fun unknownBondIsNeverClassifiedAsSovereignAndMarkedProvisional() {
        val unclassifiedBond = EngineAsset(
            id = "bond_unknown",
            assetClass = EngineAssetClass.BOND,
            displayName = "Unspecified Bond 2030",
            parameters = AssetParameters.FixedIncome(
                principal = BigDecimal("100000"),
                annualRatePct = BigDecimal("8.0"),
                startDate = LocalDate.of(2024, 1, 1),
                instrumentType = null,
            ),
        )
        val summary = PortfolioValuationEngine.evaluateAsset(
            unclassifiedBond,
            listOf(tx("b1", "bond_unknown", EngineTransactionType.BUY, LocalDate.of(2024, 1, 1), net = "100000")),
            asOfDate = LocalDate.of(2024, 7, 1),
        )
        assertTrue(summary.isProvisional)
        assertEquals("UNKNOWN_BOND_PROVISIONAL", summary.priceSource)
        assertTrue(summary.warnings.any { it.contains("UNKNOWN") })
    }

    @Test
    fun xirrDetectsMultipleRootsExcludesFutureCashflowsAndHandlesInvalidFlows() {
        // -1000, +2300, -1320 (exact annual roots at +10% and +20%)
        val d0 = LocalDate.of(2020, 1, 1)
        val multi = ReturnAnalyticsCalculator.calculateXirrDetailed(
            cashflows = listOf(
                CashflowPoint(d0, BigDecimal("-1000")),
                CashflowPoint(d0.plusDays(365), BigDecimal("2300")),
                CashflowPoint(d0.plusDays(730), BigDecimal("-1320")),
            ),
            asOfDate = d0.plusDays(730),
        )
        assertEquals(XirrStatus.MULTIPLE_ROOTS, multi.status)
        assertNull(multi.ratePercent)
        assertEquals(2, multi.candidateRatesPercent.size)

        // Future cashflow beyond asOfDate must be ignored
        val withFuture = ReturnAnalyticsCalculator.calculateXirrDetailed(
            cashflows = listOf(
                CashflowPoint(d0, BigDecimal("-1000")),
                CashflowPoint(d0.plusDays(365), BigDecimal("1100")),
                CashflowPoint(d0.plusDays(730), BigDecimal("999999")),
            ),
            asOfDate = d0.plusDays(365),
        )
        assertEquals(XirrStatus.CONVERGED, withFuture.status)
        assertTrue(withFuture.ratePercent!! in BigDecimal("9.5")..BigDecimal("10.5"))

        // Same-sign cashflows -> insufficient / no root
        val oneSided = ReturnAnalyticsCalculator.calculateXirrDetailed(
            cashflows = listOf(
                CashflowPoint(d0, BigDecimal("-1000")),
                CashflowPoint(d0.plusDays(100), BigDecimal("-500")),
            ),
            asOfDate = d0.plusDays(200),
        )
        assertNull(oneSided.ratePercent)
        assertEquals(XirrStatus.NO_ROOT_OR_INVALID, oneSided.status)
    }

    @Test
    fun bigDecimalPrecisionPreservesSatoshiScaleAndReconcilesPortfolio() {
        val btc = EngineAsset(id = "btc_sat", assetClass = EngineAssetClass.CRYPTO, displayName = "BTC Satoshi")
        val microBuy1 = tx(
            id = "m1",
            assetId = "btc_sat",
            type = EngineTransactionType.BUY,
            date = LocalDate.of(2024, 1, 1),
            qty = "0.00000001",
            price = "8000000",
            gross = "0.08",
            net = "0.08",
        )
        val microBuy2 = tx(
            id = "m2",
            assetId = "btc_sat",
            type = EngineTransactionType.BUY,
            date = LocalDate.of(2024, 2, 1),
            qty = "0.00000002",
            price = "9000000",
            gross = "0.18",
            net = "0.18",
        )
        val res = PortfolioValuationEngine.evaluateAsset(
            btc,
            listOf(microBuy1, microBuy2),
            marketQuote = MarketQuote("btc_sat", BigDecimal("10000000"), priceDate = LocalDate.of(2024, 6, 1)),
            asOfDate = LocalDate.of(2024, 6, 1),
        )
        assertEquals(0, BigDecimal("0.00000003").compareTo(res.totalQuantity))
        assertEquals(0, BigDecimal("0.26").compareTo(res.totalInvested))
        assertEquals(0, BigDecimal("0.30").compareTo(res.currentValue))
        assertEquals(0, BigDecimal("0.04").compareTo(res.unrealizedPnL!!))
        assertTrue(res.reconciliation?.isReconciled == true)
    }
}
