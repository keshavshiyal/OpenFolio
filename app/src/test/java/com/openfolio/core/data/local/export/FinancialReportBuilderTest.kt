package com.openfolio.core.data.local.export

import com.openfolio.core.data.local.AssetDetailsCodec
import com.openfolio.core.data.local.entity.AssetClass
import com.openfolio.core.data.local.entity.AssetEntity
import com.openfolio.core.data.local.entity.AssetStatus
import com.openfolio.core.data.local.entity.TransactionEntity
import com.openfolio.core.data.local.entity.TransactionStatus
import com.openfolio.core.data.local.entity.TransactionType
import com.openfolio.finance.model.AssetParameters
import java.math.BigDecimal
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FinancialReportBuilderTest {

    private val builder = FinancialReportBuilder()

    @Test
    fun buildsCapitalGainsWithEquityVsNonEquityFifoHoldingRules() {
        val asOf = LocalDate.of(2026, 6, 1)

        // Equity Stock (LTCG >= 365 days) with 2 lots split across a single FIFO sell
        val equityAsset = AssetEntity(
            id = "rel",
            assetClass = AssetClass.STOCK,
            displayName = "Reliance Industries",
            currency = "INR",
            status = AssetStatus.ACTIVE,
            totalQuantity = BigDecimal("2"),
            currentPrice = BigDecimal("3000"),
        )
        // Debt Mutual Fund (>65% debt -> Non-Equity, always STCG in Indian post-Apr-2023 rules)
        val debtMfAsset = AssetEntity(
            id = "debt_mf",
            assetClass = AssetClass.MUTUAL_FUND,
            displayName = "HDFC Liquid Fund",
            currency = "INR",
            status = AssetStatus.ACTIVE,
            totalQuantity = BigDecimal("0"),
            detailsJson = AssetDetailsCodec.encode(AssetParameters.MutualFund(isDebtOrHybrid = true)),
        )
        // Physical Gold (Non-Equity, LTCG >= 730 days)
        val goldAsset = AssetEntity(
            id = "gold_1",
            assetClass = AssetClass.GOLD,
            displayName = "24K Gold Bars",
            currency = "INR",
            status = AssetStatus.SOLD,
            totalQuantity = BigDecimal.ZERO,
        )

        val txns = listOf(
            // Equity lot 1: held 500d (LTCG)
            TransactionEntity(
                id = "e_b1",
                accountId = "acc-1",
                assetId = "rel",
                type = TransactionType.BUY,
                tradeDate = asOf.minusDays(500),
                quantity = BigDecimal("5"),
                unitPrice = BigDecimal("2000"),
                grossAmount = BigDecimal("10000"),
                netAmount = BigDecimal("10000"),
                currency = "INR",
                fingerprint = "eb1",
                status = TransactionStatus.CONFIRMED,
            ),
            // Equity lot 2: held 100d (STCG)
            TransactionEntity(
                id = "e_b2",
                accountId = "acc-1",
                assetId = "rel",
                type = TransactionType.BUY,
                tradeDate = asOf.minusDays(100),
                quantity = BigDecimal("5"),
                unitPrice = BigDecimal("2400"),
                grossAmount = BigDecimal("12000"),
                netAmount = BigDecimal("12000"),
                currency = "INR",
                fingerprint = "eb2",
                status = TransactionStatus.CONFIRMED,
            ),
            // Equity sell 8 units @ 3000 -> 5 LTCG units (+5000) + 3 STCG units (+1800)
            TransactionEntity(
                id = "e_s1",
                accountId = "acc-1",
                assetId = "rel",
                type = TransactionType.SELL,
                tradeDate = asOf,
                quantity = BigDecimal("8"),
                unitPrice = BigDecimal("3000"),
                grossAmount = BigDecimal("24000"),
                netAmount = BigDecimal("24000"),
                currency = "INR",
                fingerprint = "es1",
                status = TransactionStatus.CONFIRMED,
            ),
            // Debt MF bought 900 days ago, sold today -> Non-Equity STCG (+1000)
            TransactionEntity(
                id = "d_b1",
                accountId = "acc-1",
                assetId = "debt_mf",
                type = TransactionType.BUY,
                tradeDate = asOf.minusDays(900),
                quantity = BigDecimal("10"),
                unitPrice = BigDecimal("1000"),
                grossAmount = BigDecimal("10000"),
                netAmount = BigDecimal("10000"),
                currency = "INR",
                fingerprint = "db1",
                status = TransactionStatus.CONFIRMED,
            ),
            TransactionEntity(
                id = "d_s1",
                accountId = "acc-1",
                assetId = "debt_mf",
                type = TransactionType.SELL,
                tradeDate = asOf,
                quantity = BigDecimal("10"),
                unitPrice = BigDecimal("1100"),
                grossAmount = BigDecimal("11000"),
                netAmount = BigDecimal("11000"),
                currency = "INR",
                fingerprint = "ds1",
                status = TransactionStatus.CONFIRMED,
            ),
            // Gold bought 800 days ago (>= 730d) -> Non-Equity LTCG (+2000)
            TransactionEntity(
                id = "g_b1",
                accountId = "acc-1",
                assetId = "gold_1",
                type = TransactionType.BUY,
                tradeDate = asOf.minusDays(800),
                quantity = BigDecimal("2"),
                unitPrice = BigDecimal("5000"),
                grossAmount = BigDecimal("10000"),
                netAmount = BigDecimal("10000"),
                currency = "INR",
                fingerprint = "gb1",
                status = TransactionStatus.CONFIRMED,
            ),
            TransactionEntity(
                id = "g_s1",
                accountId = "acc-1",
                assetId = "gold_1",
                type = TransactionType.SELL,
                tradeDate = asOf,
                quantity = BigDecimal("2"),
                unitPrice = BigDecimal("6000"),
                grossAmount = BigDecimal("12000"),
                netAmount = BigDecimal("12000"),
                currency = "INR",
                fingerprint = "gs1",
                status = TransactionStatus.CONFIRMED,
            ),
        )

        val snapshot = ReportInputSnapshot(
            assets = listOf(equityAsset, debtMfAsset, goldAsset),
            transactions = txns,
            valuations = emptyList(),
            fxRates = emptyList(),
            documentsById = emptyMap(),
            baseCurrency = "INR",
            asOfDate = asOf,
        )
        val portfolio = builder.evaluatePortfolio(snapshot)
        val cgReport = builder.buildCapitalGainsReport(snapshot, portfolio)

        assertEquals(0, BigDecimal("1800.00").compareTo(cgReport.equityStcgTotal))
        assertEquals(0, BigDecimal("5000.00").compareTo(cgReport.equityLtcgTotal))
        assertEquals(0, BigDecimal("1000.00").compareTo(cgReport.nonEquityStcgTotal))
        assertEquals(0, BigDecimal("2000.00").compareTo(cgReport.nonEquityLtcgTotal))
        assertEquals(4, cgReport.rows.size)

        val snapshotReport = builder.buildPortfolioSnapshot(snapshot, portfolio)
        assertEquals(1, snapshotReport.holdings.size) // Only Reliance still has active quantity
        assertEquals("Reliance Industries", snapshotReport.holdings.single().assetName)

        val ledger = builder.buildTransactionLedger(snapshot)
        assertEquals(7, ledger.totalCount)
    }

    @Test
    fun legalNoticesContainApacheLicenseAndAsIsPdfFooterDisclaimer() {
        assertEquals("Apache License 2.0", LegalNotices.APP_LICENSE_TITLE)
        assertTrue(LegalNotices.APACHE_2_LICENSE_TEXT.contains("TERMS AND CONDITIONS FOR USE, REPRODUCTION, AND DISTRIBUTION"))
        assertTrue(LegalNotices.PDF_FOOTER_DISCLAIMER.contains("AS-IS"))
        assertTrue(LegalNotices.PDF_FOOTER_DISCLAIMER.contains("not liable"))
        assertTrue(LegalNotices.AS_IS_DISCLAIMER_TEXT.contains("informational purposes only"))
    }
}
