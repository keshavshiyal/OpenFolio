package com.openfolio.finance.engine

import com.openfolio.finance.math.BigDecimalMath
import com.openfolio.finance.math.CashflowPoint
import com.openfolio.finance.math.ReturnAnalyticsCalculator
import com.openfolio.finance.model.AllocationSlice
import com.openfolio.finance.model.AssetParameters
import com.openfolio.finance.model.AssetValuationSummary
import com.openfolio.finance.model.CapitalGainsRule
import com.openfolio.finance.model.CustomValuationMode
import com.openfolio.finance.model.EngineAsset
import com.openfolio.finance.model.EngineAssetClass
import com.openfolio.finance.model.EngineTransaction
import com.openfolio.finance.model.EngineTransactionType
import com.openfolio.finance.model.EngineValuationPoint
import com.openfolio.finance.model.MarketQuote
import com.openfolio.finance.model.PortfolioReconciliation
import com.openfolio.finance.model.PortfolioSummary
import com.openfolio.finance.model.PortfolioTrajectory
import com.openfolio.finance.model.TrajectoryPoint
import com.openfolio.finance.model.TransferredLotSlice
import com.openfolio.finance.model.ValuationMethod
import com.openfolio.finance.strategy.AppraisalAndMetalStrategy
import com.openfolio.finance.strategy.AssetCalculationStrategy
import com.openfolio.finance.strategy.BalanceLedgerStrategy
import com.openfolio.finance.strategy.DepreciatingAssetStrategy
import com.openfolio.finance.strategy.EvaluationContext
import com.openfolio.finance.strategy.FixedIncomeAccrualStrategy
import com.openfolio.finance.strategy.LiabilityAmortizationStrategy
import com.openfolio.finance.strategy.LotBasedMarketStrategy
import com.openfolio.finance.strategy.StrategySupport
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.NavigableMap

data class SellFifoPreview(
    val matchedCostBasis: BigDecimal,
    val estimatedRealizedPnL: BigDecimal,
    val stcgEstimate: BigDecimal,
    val ltcgEstimate: BigDecimal,
    val hasUnknownCostBasis: Boolean,
)

/**
 * Pure-Kotlin stateless calculation engine powering every asset class, portfolio dashboard metric,
 * allocation chart, historical trajectory, return analytics (XIRR/CAGR), and live market quote math.
 */
object PortfolioValuationEngine {
    fun resolveCapitalGainsRule(asset: EngineAsset): CapitalGainsRule =
        StrategySupport.resolveCapitalGainsRule(asset)

    private const val DEFAULT_SAMPLE_COUNT = 20
    private const val MAX_ALLOCATION_SEGMENTS = 5
    private val MONTH_DAY_FORMATTER = DateTimeFormatter.ofPattern("d MMM", Locale.US)
    private val MONTH_YEAR_FORMATTER = DateTimeFormatter.ofPattern("MMM yyyy", Locale.US)

    private val lotStrategy = LotBasedMarketStrategy()
    private val fixedIncomeStrategy = FixedIncomeAccrualStrategy(lotStrategy)
    private val balanceStrategy = BalanceLedgerStrategy()
    private val appraisalStrategy = AppraisalAndMetalStrategy(lotStrategy)
    private val depreciatingStrategy = DepreciatingAssetStrategy()
    private val liabilityStrategy = LiabilityAmortizationStrategy()

    fun strategyFor(asset: EngineAsset): AssetCalculationStrategy = when (asset.assetClass) {
        EngineAssetClass.STOCK,
        EngineAssetClass.MUTUAL_FUND,
        EngineAssetClass.SGB,
        EngineAssetClass.CRYPTO,
        EngineAssetClass.REIT_INVIT,
        EngineAssetClass.INSURANCE,
        EngineAssetClass.ESOP_RSU,
        EngineAssetClass.NPS,
        -> lotStrategy

        EngineAssetClass.FD,
        EngineAssetClass.RD,
        EngineAssetClass.BOND,
        EngineAssetClass.PPF,
        EngineAssetClass.EPF,
        -> fixedIncomeStrategy

        EngineAssetClass.CASH,
        EngineAssetClass.CREDIT_CARD,
        -> balanceStrategy

        EngineAssetClass.HOUSE,
        EngineAssetClass.LAND,
        EngineAssetClass.GOLD,
        EngineAssetClass.COMMODITY,
        -> appraisalStrategy

        EngineAssetClass.VEHICLE -> depreciatingStrategy
        EngineAssetClass.LOAN -> liabilityStrategy
        EngineAssetClass.OTHER -> {
            val mode = (asset.parameters as? AssetParameters.Custom)?.valuationMode ?: CustomValuationMode.UNIT_FIFO
            when (mode) {
                CustomValuationMode.UNIT_FIFO -> lotStrategy
                CustomValuationMode.BALANCE_LEDGER -> balanceStrategy
                CustomValuationMode.MANUAL_VALUATION -> appraisalStrategy
                CustomValuationMode.FIXED_INCOME -> fixedIncomeStrategy
                CustomValuationMode.DEPRECIATING -> depreciatingStrategy
            }
        }
    }

    fun evaluateAsset(
        asset: EngineAsset,
        transactions: List<EngineTransaction>,
        valuations: List<EngineValuationPoint> = emptyList(),
        marketQuote: MarketQuote? = null,
        asOfDate: LocalDate = LocalDate.now(),
        fxRateToBase: BigDecimal? = null,
        includeAnalytics: Boolean = true,
        baseCurrency: String = "INR",
        historicalFxRates: Map<String, NavigableMap<LocalDate, BigDecimal>> = emptyMap(),
    ): AssetValuationSummary =
        strategyFor(asset).calculate(
            asset = asset,
            transactions = transactions,
            valuations = valuations,
            marketQuote = marketQuote,
            asOfDate = asOfDate,
            context = EvaluationContext(
                baseCurrency = baseCurrency,
                fxRateToBase = fxRateToBase,
                historicalFxRates = historicalFxRates,
                includeAnalytics = includeAnalytics,
            ),
        )

    fun evaluatePortfolio(
        assets: List<EngineAsset>,
        transactionsByAsset: Map<String, List<EngineTransaction>>,
        valuationsByAsset: Map<String, List<EngineValuationPoint>> = emptyMap(),
        marketQuotesByAsset: Map<String, MarketQuote> = emptyMap(),
        fxRatesToBase: Map<String, BigDecimal> = emptyMap(),
        baseCurrency: String = "INR",
        asOfDate: LocalDate = LocalDate.now(),
        includeAnalytics: Boolean = true,
        historicalFxRates: Map<String, NavigableMap<LocalDate, BigDecimal>> = emptyMap(),
    ): PortfolioSummary {
        val normalizedFxMap = fxRatesToBase.mapKeys { it.key.trim().uppercase() }
        val effectiveTxnsByAsset = LinkedHashMap<String, List<EngineTransaction>>(assets.size)
        for (asset in assets) {
            effectiveTxnsByAsset[asset.id] = transactionsByAsset[asset.id].orEmpty()
        }

        val summaries = LinkedHashMap<String, AssetValuationSummary>(assets.size)

        fun evaluateSingle(asset: EngineAsset, txns: List<EngineTransaction>): AssetValuationSummary {
            val assetCcy = asset.currency.trim().uppercase().ifBlank { baseCurrency }
            val explicitFx = if (assetCcy.equals(baseCurrency, ignoreCase = true)) {
                BigDecimal.ONE
            } else {
                normalizedFxMap[assetCcy]?.takeIf { it > BigDecimal.ZERO }
            }
            return strategyFor(asset).calculate(
                asset = asset,
                transactions = txns,
                valuations = valuationsByAsset[asset.id].orEmpty(),
                marketQuote = marketQuotesByAsset[asset.id],
                asOfDate = asOfDate,
                context = EvaluationContext(
                    baseCurrency = baseCurrency,
                    fxRateToBase = explicitFx,
                    historicalFxRates = historicalFxRates,
                    includeAnalytics = includeAnalytics,
                ),
            )
        }

        // Pass 1: evaluate all assets and collect outgoing transferred lot slices keyed by transferLinkId
        for (asset in assets) {
            summaries[asset.id] = evaluateSingle(asset, effectiveTxnsByAsset[asset.id].orEmpty())
        }

        // Cross-asset FIFO transfer linking (handles direct transfers and multi-hop chains)
        val maxPasses = assets.size.coerceAtLeast(1)
        for (pass in 0 until maxPasses) {
            val outLotsByLinkId = mutableMapOf<String, List<TransferredLotSlice>>()
            for (summary in summaries.values) {
                summary.transferredOutLotsByLinkId.forEach { (linkId, slices) ->
                    if (linkId.isNotBlank() && slices.isNotEmpty()) {
                        outLotsByLinkId[linkId] = slices
                    }
                }
            }
            if (outLotsByLinkId.isEmpty()) break

            var anyUpdated = false
            for (asset in assets) {
                val txns = effectiveTxnsByAsset[asset.id].orEmpty()
                var assetChanged = false
                val updatedTxns = txns.map { tx ->
                    val linkId = tx.transferLinkId
                    if (tx.type == EngineTransactionType.TRANSFER_IN &&
                        !linkId.isNullOrBlank() &&
                        tx.transferredLots.isEmpty()
                    ) {
                        val linkedSlices = outLotsByLinkId[linkId].orEmpty()
                        if (linkedSlices.isNotEmpty()) {
                            assetChanged = true
                            tx.copy(
                                isSelfTransfer = true,
                                transferredLots = linkedSlices,
                            )
                        } else {
                            tx
                        }
                    } else {
                        tx
                    }
                }
                if (assetChanged) {
                    anyUpdated = true
                    effectiveTxnsByAsset[asset.id] = updatedTxns
                    summaries[asset.id] = evaluateSingle(asset, updatedTxns)
                }
            }
            if (!anyUpdated) break
        }

        var totalAssets = BigDecimal.ZERO
        var totalInvested = BigDecimal.ZERO
        var totalLiabilities = BigDecimal.ZERO
        var totalRealizedPnL = BigDecimal.ZERO
        var totalIncome = BigDecimal.ZERO
        var totalCashIncome = BigDecimal.ZERO
        var totalCapitalizedIncome = BigDecimal.ZERO
        var totalAccruedIncome = BigDecimal.ZERO
        var totalCharges = BigDecimal.ZERO

        var anyUnrealizedPresent = false
        var totalUnrealizedPnL = BigDecimal.ZERO
        var investedWithValuation = BigDecimal.ZERO

        var anyDayChangePresent = false
        var totalDayChange = BigDecimal.ZERO
        var priorDayValue = BigDecimal.ZERO

        var assetNetReturnSumBase = BigDecimal.ZERO
        var totalOpeningCostBase = BigDecimal.ZERO
        var totalPurchasesCostBase = BigDecimal.ZERO
        var totalDisposalsCostBase = BigDecimal.ZERO
        var totalAdjustmentsCostBase = BigDecimal.ZERO
        var totalClosingCostBase = BigDecimal.ZERO

        var hasUnresolvedFx = false
        val unresolvedFxCurrencies = linkedSetOf<String>()
        var hasProvisionalData = false
        val portfolioWarnings = linkedSetOf<String>()

        val portfolioCashflows = mutableListOf<CashflowPoint>()

        for (summary in summaries.values) {
            if (summary.isFxUnresolved) {
                hasUnresolvedFx = true
                unresolvedFxCurrencies.add(summary.currency.trim().uppercase())
            }
            if (summary.isProvisional) {
                hasProvisionalData = true
            }
            portfolioWarnings.addAll(summary.warnings)

            if (summary.isLiability) {
                if (summary.currentValueBase > BigDecimal.ZERO) {
                    totalLiabilities = totalLiabilities.add(summary.currentValueBase)
                }
                totalCharges = totalCharges.add(summary.totalChargesBase)
                totalAccruedIncome = totalAccruedIncome.add(summary.accruedIncomeBase)
                assetNetReturnSumBase = assetNetReturnSumBase.subtract(summary.totalChargesBase)
                continue
            }

            if (summary.currentValueBase > BigDecimal.ZERO) {
                totalAssets = totalAssets.add(summary.currentValueBase)
                totalInvested = totalInvested.add(summary.totalInvestedBase)
            }
            totalRealizedPnL = totalRealizedPnL.add(summary.realizedPnLBase)
            totalIncome = totalIncome.add(summary.totalIncomeBase)
            totalCashIncome = totalCashIncome.add(summary.cashIncomeBase)
            totalCapitalizedIncome = totalCapitalizedIncome.add(summary.capitalizedIncomeBase)
            totalAccruedIncome = totalAccruedIncome.add(summary.accruedIncomeBase)
            totalCharges = totalCharges.add(summary.totalChargesBase)
            assetNetReturnSumBase = assetNetReturnSumBase.add(summary.netTotalReturnBase)

            summary.reconciliation?.let { rec ->
                val fx = if (!summary.isFxUnresolved && summary.fxRateToBase > BigDecimal.ZERO) {
                    summary.fxRateToBase
                } else {
                    BigDecimal.ZERO
                }
                totalOpeningCostBase = totalOpeningCostBase.add(rec.openingCost.multiply(fx, BigDecimalMath.CALC_CONTEXT))
                totalPurchasesCostBase = totalPurchasesCostBase.add(rec.purchasesCost.multiply(fx, BigDecimalMath.CALC_CONTEXT))
                totalDisposalsCostBase = totalDisposalsCostBase.add(rec.disposalsCost.multiply(fx, BigDecimalMath.CALC_CONTEXT))
                totalAdjustmentsCostBase = totalAdjustmentsCostBase.add(rec.adjustmentsCost.multiply(fx, BigDecimalMath.CALC_CONTEXT))
                totalClosingCostBase = totalClosingCostBase.add(rec.closingCost.multiply(fx, BigDecimalMath.CALC_CONTEXT))
            }

            summary.unrealizedPnLBase?.let { unrl ->
                anyUnrealizedPresent = true
                totalUnrealizedPnL = totalUnrealizedPnL.add(unrl)
                investedWithValuation = investedWithValuation.add(summary.totalInvestedBase)
            }

            summary.dayChangeAmountBase?.let { dc ->
                anyDayChangePresent = true
                totalDayChange = totalDayChange.add(dc)
                priorDayValue = priorDayValue.add(summary.currentValueBase.subtract(dc))
            }

            // Collect base-currency cashflows for portfolio XIRR
            if (includeAnalytics) {
                val txns = effectiveTxnsByAsset[summary.assetId].orEmpty()
                for (tx in txns) {
                    if (tx.tradeDate.isAfter(asOfDate)) continue
                    val isLinkedTransferIn = tx.type == EngineTransactionType.TRANSFER_IN &&
                        (tx.isSelfTransfer || tx.transferredLots.isNotEmpty() || !tx.transferLinkId.isNullOrBlank())
                    val isLinkedTransferOut = tx.type == EngineTransactionType.TRANSFER_OUT &&
                        (tx.isSelfTransfer || !tx.transferLinkId.isNullOrBlank() || tx.netAmount.compareTo(BigDecimal.ZERO) == 0)
                    if (isLinkedTransferIn || isLinkedTransferOut) continue

                    val txFx = if (tx.currency.equals(baseCurrency, ignoreCase = true)) {
                        BigDecimal.ONE
                    } else {
                        StrategySupport.resolveTransactionFxRate(
                            tx = tx,
                            baseCurrency = baseCurrency,
                            historicalFxRates = historicalFxRates,
                            fallbackCurrentFx = if (!summary.isFxUnresolved && summary.fxRateToBase > BigDecimal.ZERO) summary.fxRateToBase else null,
                            warnings = mutableListOf(),
                        )
                    }
                    if (txFx == null && tx.baseCurrencyAmount == null) continue
                    val baseAmt = tx.baseCurrencyAmount ?: tx.netAmount.multiply(txFx!!, BigDecimalMath.CALC_CONTEXT)
                    val isInternalLedgerCredit = summary.valuationMethod == ValuationMethod.BALANCE_LEDGER && !summary.isLiability
                    val isCapitalizedInterest = (summary.capitalizedIncomeBase > BigDecimal.ZERO &&
                        summary.cashIncomeBase.compareTo(BigDecimal.ZERO) == 0) || isInternalLedgerCredit
                    val signed = when (tx.type) {
                        EngineTransactionType.BUY,
                        EngineTransactionType.TRANSFER_IN,
                        -> if (tx.isSelfTransfer) BigDecimal.ZERO else baseAmt.negate()

                        EngineTransactionType.SELL,
                        EngineTransactionType.RETURN_OF_CAPITAL,
                        -> baseAmt

                        EngineTransactionType.DIVIDEND ->
                            if (isInternalLedgerCredit) BigDecimal.ZERO else baseAmt

                        EngineTransactionType.INTEREST ->
                            if (isCapitalizedInterest) BigDecimal.ZERO else baseAmt

                        EngineTransactionType.TRANSFER_OUT -> baseAmt

                        EngineTransactionType.FEE,
                        EngineTransactionType.TAX,
                        EngineTransactionType.CHARGE,
                        -> baseAmt.negate()

                        else -> BigDecimal.ZERO
                    }
                    if (signed.compareTo(BigDecimal.ZERO) != 0) {
                        portfolioCashflows.add(CashflowPoint(tx.tradeDate, signed))
                    }
                }
            }
        }

        if (includeAnalytics && totalAssets > BigDecimal.ZERO) {
            portfolioCashflows.add(CashflowPoint(asOfDate, totalAssets))
        }

        val netWorth = totalAssets.subtract(totalLiabilities).setScale(2, RoundingMode.HALF_UP)
        val finalUnrealized = if (anyUnrealizedPresent) totalUnrealizedPnL.setScale(2, RoundingMode.HALF_UP) else null
        val unrealizedPct = if (finalUnrealized != null && investedWithValuation > BigDecimal.ZERO) {
            BigDecimalMath.ratioPercent(finalUnrealized, investedWithValuation)
        } else null

        val finalDayChange = if (anyDayChangePresent) totalDayChange.setScale(2, RoundingMode.HALF_UP) else null
        val finalDayPct = if (finalDayChange != null && priorDayValue > BigDecimal.ZERO) {
            BigDecimalMath.ratioPercent(finalDayChange, priorDayValue)
        } else null

        val netTotalReturnFromComponents = (finalUnrealized ?: BigDecimal.ZERO)
            .add(totalRealizedPnL)
            .add(totalIncome)
            .subtract(totalCharges)
            .setScale(2, RoundingMode.HALF_UP)
        val assetReturnRounded = assetNetReturnSumBase.setScale(2, RoundingMode.HALF_UP)
        val discrepancy = assetReturnRounded.subtract(netTotalReturnFromComponents).abs()
        val reconciliation = PortfolioReconciliation(
            totalOpeningCostBase = totalOpeningCostBase.setScale(2, RoundingMode.HALF_UP),
            totalPurchasesCostBase = totalPurchasesCostBase.setScale(2, RoundingMode.HALF_UP),
            totalDisposalsCostBase = totalDisposalsCostBase.setScale(2, RoundingMode.HALF_UP),
            totalAdjustmentsCostBase = totalAdjustmentsCostBase.setScale(2, RoundingMode.HALF_UP),
            totalClosingCostBase = totalClosingCostBase.setScale(2, RoundingMode.HALF_UP),
            totalAssetCurrentValueBase = totalAssets.setScale(2, RoundingMode.HALF_UP),
            totalReturnFromSummary = assetReturnRounded,
            totalReturnFromComponents = netTotalReturnFromComponents,
            discrepancy = discrepancy,
            isReconciled = discrepancy <= BigDecimal("0.10"),
        )

        val portfolioXirr = if (includeAnalytics) {
            ReturnAnalyticsCalculator.calculateXirrPercent(portfolioCashflows, asOfDate)
        } else {
            null
        }
        val allocations = if (includeAnalytics) {
            calculateAllocations(summaries.values.toList())
        } else {
            emptyList()
        }

        return PortfolioSummary(
            baseCurrency = baseCurrency,
            totalAssets = totalAssets.setScale(2, RoundingMode.HALF_UP),
            totalInvested = totalInvested.setScale(2, RoundingMode.HALF_UP),
            totalLiabilities = totalLiabilities.setScale(2, RoundingMode.HALF_UP),
            netWorth = netWorth,
            totalUnrealizedPnL = finalUnrealized,
            totalUnrealizedPnLPercent = unrealizedPct,
            totalRealizedPnL = totalRealizedPnL.setScale(2, RoundingMode.HALF_UP),
            totalIncome = totalIncome.setScale(2, RoundingMode.HALF_UP),
            totalCharges = totalCharges.setScale(2, RoundingMode.HALF_UP),
            netTotalReturn = assetReturnRounded,
            dayChangeAmount = finalDayChange,
            dayChangePercent = finalDayPct,
            portfolioXirrPercent = portfolioXirr,
            allocations = allocations,
            assetSummaries = summaries,
            totalCashIncome = totalCashIncome.setScale(2, RoundingMode.HALF_UP),
            totalCapitalizedIncome = totalCapitalizedIncome.setScale(2, RoundingMode.HALF_UP),
            totalAccruedIncome = totalAccruedIncome.setScale(2, RoundingMode.HALF_UP),
            hasUnresolvedFx = hasUnresolvedFx,
            unresolvedFxCurrencies = unresolvedFxCurrencies,
            hasProvisionalData = hasProvisionalData,
            warnings = portfolioWarnings.toList(),
            reconciliation = reconciliation,
        )
    }

    /**
     * Calculates current-value-weighted allocations (max 5 segments) with Hamilton (largest-remainder)
     * integer rounding so segments always sum to 100%.
     */
    fun calculateAllocations(summaries: List<AssetValuationSummary>): List<AllocationSlice> {
        val grouped = summaries
            .filter { !it.isLiability && it.currentValueBase > BigDecimal.ZERO }
            .groupBy { it.assetClass.dashboardGroupLabel }
            .mapValues { (_, list) -> list.fold(BigDecimal.ZERO) { acc, s -> acc.add(s.currentValueBase) } }
            .filterValues { it > BigDecimal.ZERO }
            .entries
            .sortedByDescending { it.value }

        if (grouped.isEmpty()) return emptyList()

        val collapsed: List<Pair<String, BigDecimal>> = if (grouped.size <= MAX_ALLOCATION_SEGMENTS) {
            grouped.map { it.key to it.value }
        } else {
            val topFour = grouped.take(MAX_ALLOCATION_SEGMENTS - 1).map { it.key to it.value }
            val otherSum = grouped.drop(MAX_ALLOCATION_SEGMENTS - 1).fold(BigDecimal.ZERO) { acc, e -> acc.add(e.value) }
            val existingOther = topFour.firstOrNull { it.first == "Other" }
            if (existingOther != null) {
                val merged = topFour.map {
                    if (it.first == "Other") "Other" to it.second.add(otherSum) else it
                }.sortedByDescending { it.second }
                merged
            } else {
                topFour + ("Other" to otherSum)
            }
        }

        val total = collapsed.fold(BigDecimal.ZERO) { acc, (_, amt) -> acc.add(amt) }
        if (total <= BigDecimal.ZERO) return emptyList()

        // Hamilton / Largest-Remainder method to guarantee sum == 100
        data class Share(val label: String, val amount: BigDecimal, val floorPct: Int, val remainder: BigDecimal)
        val shares = collapsed.map { (label, amount) ->
            val exactPct = amount.multiply(BigDecimalMath.HUNDRED).divide(total, 8, RoundingMode.HALF_UP)
            val floor = exactPct.toInt()
            val rem = exactPct.subtract(BigDecimal.valueOf(floor.toLong()))
            Share(label, amount, floor, rem)
        }.toMutableList()

        var assigned = shares.sumOf { it.floorPct }
        val orderByRemainder = shares.indices.sortedByDescending { shares[it].remainder }
        var idx = 0
        while (assigned < 100 && idx < orderByRemainder.size) {
            val i = orderByRemainder[idx]
            shares[i] = shares[i].copy(floorPct = shares[i].floorPct + 1)
            assigned++
            idx++
        }

        return shares
            .filter { it.floorPct > 0 }
            .map { AllocationSlice(label = it.label, amountBase = it.amount.setScale(2, RoundingMode.HALF_UP), percentage = it.floorPct) }
    }

    private data class TrajectoryWindow(
        val startDate: LocalDate,
        val asOfLabel: String,
        val startLabel: String,
        val endLabel: String,
        val earliestTxnByAsset: Map<String, LocalDate>,
        val sampleDates: List<LocalDate>,
    )

    private fun resolveTrajectoryWindow(
        period: String,
        transactionsByAsset: Map<String, List<EngineTransaction>>,
        asOfDate: LocalDate,
    ): TrajectoryWindow {
        var earliestTxnDate: LocalDate? = null
        val earliestTxnByAsset = HashMap<String, LocalDate>(transactionsByAsset.size)
        for ((assetId, txns) in transactionsByAsset) {
            var minDate: LocalDate? = null
            for (tx in txns) {
                if (minDate == null || tx.tradeDate.isBefore(minDate)) {
                    minDate = tx.tradeDate
                }
            }
            if (minDate != null) {
                earliestTxnByAsset[assetId] = minDate
                if (earliestTxnDate == null || minDate.isBefore(earliestTxnDate)) {
                    earliestTxnDate = minDate
                }
            }
        }

        val (startDate, asOfLabel, startLabel) = when (period) {
            "1M" -> {
                val s = asOfDate.minusMonths(1)
                Triple(s, "past month", MONTH_DAY_FORMATTER.format(s))
            }
            "6M" -> {
                val s = asOfDate.minusMonths(6)
                Triple(s, "past 6 months", MONTH_YEAR_FORMATTER.format(s))
            }
            "1Y" -> {
                val s = asOfDate.minusYears(1)
                Triple(s, "past year", MONTH_YEAR_FORMATTER.format(s))
            }
            "ALL" -> {
                val s = if (earliestTxnDate != null && earliestTxnDate.isBefore(asOfDate)) {
                    earliestTxnDate
                } else {
                    asOfDate.minusMonths(1)
                }
                Triple(s, "all time", MONTH_YEAR_FORMATTER.format(s))
            }
            else -> {
                val s = asOfDate.minusMonths(1)
                Triple(s, "past month", MONTH_DAY_FORMATTER.format(s))
            }
        }

        val startEpoch = startDate.toEpochDay()
        val endEpoch = asOfDate.toEpochDay()
        val daySpan = (endEpoch - startEpoch).coerceAtLeast(1L)
        val sampleDates = (0 until DEFAULT_SAMPLE_COUNT).map { i ->
            val epoch = (startEpoch + (daySpan * i) / (DEFAULT_SAMPLE_COUNT - 1)).coerceIn(startEpoch, endEpoch)
            LocalDate.ofEpochDay(epoch)
        }

        return TrajectoryWindow(
            startDate = startDate,
            asOfLabel = asOfLabel,
            startLabel = startLabel,
            endLabel = "Today",
            earliestTxnByAsset = earliestTxnByAsset,
            sampleDates = sampleDates,
        )
    }

    private fun buildPortfolioTrajectory(
        period: String,
        window: TrajectoryWindow,
        values: List<BigDecimal>,
    ): PortfolioTrajectory {
        val minVal = values.minOrNull() ?: BigDecimal.ZERO
        val maxVal = values.maxOrNull() ?: BigDecimal.ZERO

        val normalizedPoints = if (maxVal.compareTo(minVal) == 0) {
            if (maxVal > BigDecimal.ZERO) List(values.size) { 0.5f } else List(values.size) { 0.0f }
        } else {
            val range = maxVal.subtract(minVal)
            val pad = range.multiply(BigDecimal("0.1"))
            val lo = minVal.subtract(pad)
            val hi = maxVal.add(pad)
            val span = hi.subtract(lo)
            values.map { v ->
                if (span.compareTo(BigDecimal.ZERO) == 0) 0.5f
                else v.subtract(lo).divide(span, 6, RoundingMode.HALF_UP).toFloat().coerceIn(0.05f, 0.95f)
            }
        }

        val startVal = values.firstOrNull() ?: BigDecimal.ZERO
        val endVal = values.lastOrNull() ?: BigDecimal.ZERO
        val diff = endVal.subtract(startVal)
        val startAbs = startVal.abs()
        val minThreshold = BigDecimal("0.001")
        val pct = when {
            startAbs > minThreshold -> diff.divide(startAbs, 6, RoundingMode.HALF_UP).multiply(BigDecimalMath.HUNDRED)
            endVal > BigDecimal.ZERO -> BigDecimalMath.HUNDRED
            endVal < BigDecimal.ZERO -> BigDecimalMath.HUNDRED.negate()
            else -> BigDecimal.ZERO
        }

        val detailed = window.sampleDates.indices.map { idx ->
            TrajectoryPoint(
                date = window.sampleDates[idx],
                valueBase = values[idx].setScale(2, RoundingMode.HALF_UP),
                normalized = normalizedPoints[idx],
            )
        }

        return PortfolioTrajectory(
            period = period,
            points = normalizedPoints,
            detailedPoints = detailed,
            changePercent = "${pct.abs().setScale(1, RoundingMode.HALF_UP).toPlainString()}%",
            isPositive = diff >= BigDecimal.ZERO,
            asOf = window.asOfLabel,
            minAmount = minVal.setScale(2, RoundingMode.HALF_UP),
            maxAmount = maxVal.setScale(2, RoundingMode.HALF_UP),
            startLabel = window.startLabel,
            endLabel = window.endLabel,
        )
    }

    /**
     * Computes true historical Net Worth trajectory across [DEFAULT_SAMPLE_COUNT] sample dates.
     * Ensures profitable sales do not subtract proceeds below cost, incorporates accruals & depreciation,
     * and guarantees the final trajectory value equals today's Net Worth.
     */
    fun calculateTrajectory(
        period: String,
        assets: List<EngineAsset>,
        transactionsByAsset: Map<String, List<EngineTransaction>>,
        valuationsByAsset: Map<String, List<EngineValuationPoint>> = emptyMap(),
        marketQuotesByAsset: Map<String, MarketQuote> = emptyMap(),
        fxRatesToBase: Map<String, BigDecimal> = emptyMap(),
        baseCurrency: String = "INR",
        asOfDate: LocalDate = LocalDate.now(),
        precomputedCurrentNetWorth: BigDecimal? = null,
        historicalFxRates: Map<String, NavigableMap<LocalDate, BigDecimal>> = emptyMap(),
    ): PortfolioTrajectory {
        val window = resolveTrajectoryWindow(period, transactionsByAsset, asOfDate)

        if (assets.isEmpty()) {
            return PortfolioTrajectory(
                period = period,
                points = listOf(0f, 0f),
                detailedPoints = listOf(
                    TrajectoryPoint(window.startDate, BigDecimal.ZERO, 0f),
                    TrajectoryPoint(asOfDate, BigDecimal.ZERO, 0f),
                ),
                changePercent = "0.0%",
                isPositive = true,
                asOf = window.asOfLabel,
                minAmount = BigDecimal.ZERO,
                maxAmount = BigDecimal.ZERO,
                startLabel = window.startLabel,
                endLabel = window.endLabel,
            )
        }

        val currentNetWorth = precomputedCurrentNetWorth ?: evaluatePortfolio(
            assets = assets,
            transactionsByAsset = transactionsByAsset,
            valuationsByAsset = valuationsByAsset,
            marketQuotesByAsset = marketQuotesByAsset,
            fxRatesToBase = fxRatesToBase,
            baseCurrency = baseCurrency,
            asOfDate = asOfDate,
            includeAnalytics = false,
            historicalFxRates = historicalFxRates,
        ).netWorth

        val priceUpdatedDateByAssetId = assets.associate { asset ->
            val d = asset.currentPriceUpdatedAt?.let {
                java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneOffset.UTC).toLocalDate()
            }
            asset.id to d
        }

        val values = window.sampleDates.mapIndexed { idx, sampleDate ->
            if (idx == window.sampleDates.lastIndex) {
                currentNetWorth
            } else {
                // On historical sample dates < asOfDate, only apply quotes whose priceDate <= sampleDate
                val scopedQuotes = if (marketQuotesByAsset.isEmpty()) {
                    emptyMap()
                } else {
                    marketQuotesByAsset.filterValues { q ->
                        q.priceDate != null && !q.priceDate.isAfter(sampleDate)
                    }
                }
                val scopedAssets = ArrayList<EngineAsset>(assets.size)
                for (asset in assets) {
                    val txns = transactionsByAsset[asset.id].orEmpty()
                    val earliest = window.earliestTxnByAsset[asset.id]
                    if (txns.isNotEmpty() && earliest != null && earliest.isAfter(sampleDate)) {
                        // Asset had no transactions yet on sampleDate -> contributes 0
                        continue
                    }
                    // Do not leak today's live currentPrice onto earlier dates unless transactions are empty
                    if (txns.isNotEmpty() && asset.currentPrice != null) {
                        val updatedDate = priceUpdatedDateByAssetId[asset.id]
                        if (updatedDate == null || updatedDate.isAfter(sampleDate)) {
                            scopedAssets.add(asset.copy(currentPrice = null, previousClosePrice = null))
                        } else {
                            scopedAssets.add(asset)
                        }
                    } else {
                        scopedAssets.add(asset)
                    }
                }
                if (scopedAssets.isEmpty()) {
                    BigDecimal.ZERO
                } else {
                    evaluatePortfolio(
                        assets = scopedAssets,
                        transactionsByAsset = transactionsByAsset,
                        valuationsByAsset = valuationsByAsset,
                        marketQuotesByAsset = scopedQuotes,
                        fxRatesToBase = fxRatesToBase,
                        baseCurrency = baseCurrency,
                        asOfDate = sampleDate,
                        includeAnalytics = false,
                        historicalFxRates = historicalFxRates,
                    ).netWorth
                }
            }
        }

        return buildPortfolioTrajectory(period = period, window = window, values = values)
    }

    /**
     * Computes actual historical time series of deployed invested capital (FIFO cost basis across
     * active non-liability holdings) across [DEFAULT_SAMPLE_COUNT] sample dates.
     */
    fun calculateInvestedTrajectory(
        period: String,
        assets: List<EngineAsset>,
        transactionsByAsset: Map<String, List<EngineTransaction>>,
        fxRatesToBase: Map<String, BigDecimal> = emptyMap(),
        baseCurrency: String = "INR",
        asOfDate: LocalDate = LocalDate.now(),
        precomputedTotalInvested: BigDecimal? = null,
    ): PortfolioTrajectory {
        val window = resolveTrajectoryWindow(period, transactionsByAsset, asOfDate)

        if (assets.isEmpty()) {
            return PortfolioTrajectory(
                period = period,
                points = listOf(0f, 0f),
                detailedPoints = listOf(
                    TrajectoryPoint(window.startDate, BigDecimal.ZERO, 0f),
                    TrajectoryPoint(asOfDate, BigDecimal.ZERO, 0f),
                ),
                changePercent = "0.0%",
                isPositive = true,
                asOf = window.asOfLabel,
                minAmount = BigDecimal.ZERO,
                maxAmount = BigDecimal.ZERO,
                startLabel = window.startLabel,
                endLabel = window.endLabel,
            )
        }

        val currentInvested = precomputedTotalInvested ?: evaluatePortfolio(
            assets = assets,
            transactionsByAsset = transactionsByAsset,
            fxRatesToBase = fxRatesToBase,
            baseCurrency = baseCurrency,
            asOfDate = asOfDate,
            includeAnalytics = false,
        ).totalInvested

        val costBasisAssets = assets.map { it.copy(currentPrice = null, previousClosePrice = null) }

        val values = window.sampleDates.mapIndexed { idx, sampleDate ->
            if (idx == window.sampleDates.lastIndex) {
                currentInvested
            } else {
                var dayInvested = BigDecimal.ZERO
                for (asset in costBasisAssets) {
                    val txns = transactionsByAsset[asset.id].orEmpty()
                    val earliest = window.earliestTxnByAsset[asset.id]
                    if (txns.isNotEmpty() && earliest != null && earliest.isAfter(sampleDate)) {
                        continue
                    }
                    val fxRate = if (asset.currency.equals(baseCurrency, ignoreCase = true)) {
                        BigDecimal.ONE
                    } else {
                        fxRatesToBase[asset.currency.uppercase()]
                    }
                    val summary = evaluateAsset(
                        asset = asset,
                        transactions = txns,
                        asOfDate = sampleDate,
                        fxRateToBase = fxRate,
                        includeAnalytics = false,
                        baseCurrency = baseCurrency,
                    )
                    if (!summary.isLiability && summary.totalInvestedBase > BigDecimal.ZERO) {
                        dayInvested = dayInvested.add(summary.totalInvestedBase)
                    }
                }
                dayInvested
            }
        }

        return buildPortfolioTrajectory(period = period, window = window, values = values)
    }

    /**
     * Exact FIFO cost-basis & STCG/LTCG preview for SellAssetDialog prior to committing a sale.
     */
    fun estimateSellFifoPreview(
        asset: EngineAsset,
        transactions: List<EngineTransaction>,
        sellQuantity: BigDecimal,
        sellProceeds: BigDecimal,
        sellDate: LocalDate = LocalDate.now(),
    ): SellFifoPreview {
        if (sellQuantity <= BigDecimal.ZERO) {
            return SellFifoPreview(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, false)
        }
        val beforeSell = evaluateAsset(asset, transactions, asOfDate = sellDate)
        val simulatedSell = EngineTransaction(
            id = "__preview_sell__",
            assetId = asset.id,
            type = EngineTransactionType.SELL,
            tradeDate = sellDate,
            quantity = sellQuantity,
            unitPrice = sellProceeds.divide(sellQuantity, 8, RoundingMode.HALF_UP),
            grossAmount = sellProceeds,
            netAmount = sellProceeds,
            currency = asset.currency,
            createdAt = Long.MAX_VALUE,
        )
        val afterSell = evaluateAsset(asset, transactions + simulatedSell, asOfDate = sellDate)
        val detail = afterSell.transactionGains["__preview_sell__"]
        return if (detail != null) {
            SellFifoPreview(
                matchedCostBasis = detail.matchedCostBasis,
                estimatedRealizedPnL = detail.realizedGain,
                stcgEstimate = detail.stcgGain,
                ltcgEstimate = detail.ltcgGain,
                hasUnknownCostBasis = detail.hasUnknownCostBasis,
            )
        } else {
            val fallbackBasis = sellQuantity.multiply(beforeSell.averageCost).setScale(2, RoundingMode.HALF_UP)
            SellFifoPreview(
                matchedCostBasis = fallbackBasis,
                estimatedRealizedPnL = sellProceeds.subtract(fallbackBasis).setScale(2, RoundingMode.HALF_UP),
                stcgEstimate = BigDecimal.ZERO,
                ltcgEstimate = BigDecimal.ZERO,
                hasUnknownCostBasis = false,
            )
        }
    }

    /**
     * Sanity-checks an incoming market quote before persisting from a future price fetcher.
     */
    fun isValidMarketQuote(quote: MarketQuote): Boolean =
        quote.assetId.isNotBlank() &&
            quote.unitPrice > BigDecimal.ZERO &&
            (quote.fxRateToBase == null || quote.fxRateToBase > BigDecimal.ZERO) &&
            (quote.previousClosePrice == null || quote.previousClosePrice > BigDecimal.ZERO)

    fun isQuoteStale(
        quoteTimestampMillis: Long?,
        maxAgeHours: Long = 24L,
        nowMillis: Long = System.currentTimeMillis(),
    ): Boolean {
        if (quoteTimestampMillis == null || quoteTimestampMillis <= 0L) return true
        return (nowMillis - quoteTimestampMillis) > (maxAgeHours * 3_600_000L)
    }
}
