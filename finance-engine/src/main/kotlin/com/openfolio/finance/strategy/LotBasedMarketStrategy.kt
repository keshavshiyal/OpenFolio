package com.openfolio.finance.strategy

import com.openfolio.finance.math.BigDecimalMath
import com.openfolio.finance.model.AssetParameters
import com.openfolio.finance.model.AssetValuationSummary
import com.openfolio.finance.model.CalculatedLot
import com.openfolio.finance.model.CompoundingFrequency
import com.openfolio.finance.model.EngineAsset
import com.openfolio.finance.model.EngineAssetClass
import com.openfolio.finance.model.EngineAssetStatus
import com.openfolio.finance.model.EngineTransaction
import com.openfolio.finance.model.EngineTransactionType
import com.openfolio.finance.model.EngineValuationPoint
import com.openfolio.finance.model.MarketQuote
import com.openfolio.finance.model.RealizedLotSlice
import com.openfolio.finance.model.TaxTerm
import com.openfolio.finance.model.TransactionGainDetail
import com.openfolio.finance.model.ValuationMethod
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.UUID

/**
 * FIFO lot-based strategy for market-traded & unitized assets:
 * STOCK, MUTUAL_FUND, SGB, CRYPTO, REIT_INVIT, ESOP_RSU, INSURANCE (ULIP), NPS, and unitized OTHER.
 */
class LotBasedMarketStrategy : AssetCalculationStrategy {

    private data class MutableLot(
        val id: String = UUID.randomUUID().toString(),
        val assetId: String,
        val accountId: String,
        val acquiredDate: LocalDate,
        var originalQuantity: BigDecimal,
        var remainingQuantity: BigDecimal,
        var costPerUnit: BigDecimal,
        val sourceTransactionId: String,
        val lockedUntilDate: LocalDate? = null,
    ) {
        fun toCalculatedLot(): CalculatedLot = CalculatedLot(
            id = id,
            assetId = assetId,
            accountId = accountId,
            acquiredDate = acquiredDate,
            originalQuantity = originalQuantity,
            remainingQuantity = remainingQuantity,
            costPerUnit = costPerUnit,
            sourceTransactionId = sourceTransactionId,
            lockedUntilDate = lockedUntilDate,
        )
    }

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
        fxRateToBase = fxRateToBase,
        includeAnalytics = true,
    )

    override fun calculate(
        asset: EngineAsset,
        transactions: List<EngineTransaction>,
        valuations: List<EngineValuationPoint>,
        marketQuote: MarketQuote?,
        asOfDate: LocalDate,
        fxRateToBase: BigDecimal,
        includeAnalytics: Boolean,
    ): AssetValuationSummary {
        val isCrypto = asset.assetClass == EngineAssetClass.CRYPTO
        val internalScale = if (isCrypto) 18 else 12
        val dustThreshold = if (isCrypto) BigDecimal("1e-10") else BigDecimal("1e-6")
        val cgRule = StrategySupport.resolveCapitalGainsRule(asset)
        val longTermDays = cgRule.longTermThresholdDays

        // Snapshot fallback when repository or unit test passes pre-computed AssetEntity without raw txns
        if (transactions.isEmpty()) {
            val hasPrecomputedSnapshot = asset.totalQuantity > BigDecimal.ZERO ||
                asset.totalInvested > BigDecimal.ZERO ||
                asset.realizedPnL.compareTo(BigDecimal.ZERO) != 0
            return if (hasPrecomputedSnapshot) {
                evaluateSnapshotWithoutTransactions(asset, valuations, marketQuote, asOfDate, fxRateToBase)
            } else {
                evaluateEmptyRelevantTransactions(asset, fxRateToBase)
            }
        }

        val relevantTxns = transactions
            .filter { !it.tradeDate.isAfter(asOfDate) }
            .sortedWith(
                compareBy<EngineTransaction> { it.tradeDate }
                    .thenBy { intraDayPriority(it.type) }
                    .thenBy { it.createdAt }
                    .thenBy { it.id },
            )

        if (relevantTxns.isEmpty()) {
            return evaluateEmptyRelevantTransactions(asset, fxRateToBase)
        }

        val lots = mutableListOf<MutableLot>()
        var cumulativeRealizedPnL = BigDecimal.ZERO
        var stcgRealized = BigDecimal.ZERO
        var ltcgRealized = BigDecimal.ZERO
        var totalIncome = BigDecimal.ZERO
        var totalCharges = BigDecimal.ZERO
        var unmatchedSellQuantity = BigDecimal.ZERO
        val gainsMap = mutableMapOf<String, TransactionGainDetail>()
        val unmatchedSellTxnIds = mutableSetOf<String>()
        val warnings = mutableListOf<String>()

        val lockInDays = (asset.parameters as? AssetParameters.MutualFund)?.lockInDays ?: 0L
        val buyLikeCount = relevantTxns.count {
            it.type == EngineTransactionType.BUY ||
                it.type == EngineTransactionType.TRANSFER_IN ||
                it.type == EngineTransactionType.REINVESTMENT
        }

        for (tx in relevantTxns) {
            when (tx.type) {
                EngineTransactionType.BUY,
                EngineTransactionType.TRANSFER_IN,
                EngineTransactionType.REINVESTMENT,
                -> {
                    val qty = resolveBuyQuantity(tx, asset, buyLikeCount, internalScale)
                    val invested = tx.netAmount
                    if (tx.type == EngineTransactionType.REINVESTMENT) {
                        totalIncome = totalIncome.add(invested)
                    }
                    if (qty > BigDecimal.ZERO) {
                        val costPerUnit = invested.divide(qty, internalScale, RoundingMode.HALF_UP)
                        val lockUntil = when {
                            lockInDays == 1095L -> tx.tradeDate.plusYears(3)
                            lockInDays > 0L -> tx.tradeDate.plusDays(lockInDays)
                            else -> null
                        }
                        lots.add(
                            MutableLot(
                                assetId = asset.id,
                                accountId = tx.accountId,
                                acquiredDate = tx.tradeDate,
                                originalQuantity = qty,
                                remainingQuantity = qty,
                                costPerUnit = costPerUnit,
                                sourceTransactionId = tx.id,
                                lockedUntilDate = lockUntil,
                            ),
                        )
                    }
                }

                EngineTransactionType.BONUS -> {
                    val qty = tx.quantity ?: BigDecimal.ZERO
                    if (qty > BigDecimal.ZERO) {
                        lots.add(
                            MutableLot(
                                assetId = asset.id,
                                accountId = tx.accountId,
                                acquiredDate = tx.tradeDate,
                                originalQuantity = qty,
                                remainingQuantity = qty,
                                costPerUnit = BigDecimal.ZERO,
                                sourceTransactionId = tx.id,
                            ),
                        )
                    }
                }

                EngineTransactionType.SPLIT -> {
                    val ratio = tx.splitRatioOrAllocationFactor ?: tx.quantity
                    if (ratio != null && ratio > BigDecimal.ZERO && ratio.compareTo(BigDecimal.ONE) != 0) {
                        for (lot in lots) {
                            if (lot.remainingQuantity > BigDecimal.ZERO) {
                                lot.remainingQuantity = lot.remainingQuantity.multiply(ratio)
                                lot.originalQuantity = lot.originalQuantity.multiply(ratio)
                                lot.costPerUnit = lot.costPerUnit.divide(ratio, internalScale, RoundingMode.HALF_UP)
                            }
                        }
                    }
                }

                EngineTransactionType.MERGER -> {
                    val factor = tx.splitRatioOrAllocationFactor ?: tx.quantity?.takeIf { it > BigDecimal.ZERO && it < BigDecimal.ONE }
                    if (factor != null && factor > BigDecimal.ZERO && factor <= BigDecimal.ONE) {
                        for (lot in lots) {
                            if (lot.remainingQuantity > BigDecimal.ZERO) {
                                lot.costPerUnit = lot.costPerUnit.multiply(factor).setScale(internalScale, RoundingMode.HALF_UP)
                            }
                        }
                    } else if (tx.quantity != null && tx.quantity > BigDecimal.ZERO) {
                        val activeQty = lots.fold(BigDecimal.ZERO) { acc, l -> acc.add(l.remainingQuantity) }
                        if (activeQty > BigDecimal.ZERO) {
                            val ratio = tx.quantity.divide(activeQty, internalScale, RoundingMode.HALF_UP)
                            if (ratio > BigDecimal.ZERO) {
                                for (lot in lots) {
                                    if (lot.remainingQuantity > BigDecimal.ZERO) {
                                        lot.remainingQuantity = lot.remainingQuantity.multiply(ratio)
                                        lot.originalQuantity = lot.originalQuantity.multiply(ratio)
                                        lot.costPerUnit = lot.costPerUnit.divide(ratio, internalScale, RoundingMode.HALF_UP)
                                    }
                                }
                            }
                        }
                    }
                }

                EngineTransactionType.RETURN_OF_CAPITAL -> {
                    val activeLots = lots.filter { it.remainingQuantity > dustThreshold }
                    val activeQty = activeLots.fold(BigDecimal.ZERO) { acc, l -> acc.add(l.remainingQuantity) }
                    if (activeQty > BigDecimal.ZERO && tx.netAmount > BigDecimal.ZERO) {
                        val rocPerUnit = tx.netAmount.divide(activeQty, internalScale, RoundingMode.HALF_UP)
                        var excessGain = BigDecimal.ZERO
                        for (lot in activeLots) {
                            val reduction = minOf(lot.costPerUnit, rocPerUnit)
                            lot.costPerUnit = lot.costPerUnit.subtract(reduction)
                            val overflowPerUnit = rocPerUnit.subtract(reduction)
                            if (overflowPerUnit > BigDecimal.ZERO) {
                                excessGain = excessGain.add(overflowPerUnit.multiply(lot.remainingQuantity))
                            }
                        }
                        if (excessGain > BigDecimal.ZERO) {
                            cumulativeRealizedPnL = cumulativeRealizedPnL.add(excessGain)
                            ltcgRealized = ltcgRealized.add(excessGain)
                        }
                    }
                }

                EngineTransactionType.UNIT_DEDUCTION -> {
                    // Policy / ULIP charge deducted via units: reduce units FIFO while preserving invested cost across surviving units
                    val deductQty = resolveQuantity(tx, internalScale)
                    if (deductQty > BigDecimal.ZERO) {
                        val preQty = lots.fold(BigDecimal.ZERO) { acc, l -> acc.add(l.remainingQuantity) }
                        val preInvested = lots.fold(BigDecimal.ZERO) { acc, l -> acc.add(l.remainingQuantity.multiply(l.costPerUnit)) }
                        var rem = deductQty
                        for (lot in lots) {
                            if (rem <= BigDecimal.ZERO) break
                            if (lot.remainingQuantity <= BigDecimal.ZERO) continue
                            val match = lot.remainingQuantity.min(rem)
                            lot.remainingQuantity = lot.remainingQuantity.subtract(match)
                            if (lot.remainingQuantity <= dustThreshold) lot.remainingQuantity = BigDecimal.ZERO
                            rem = rem.subtract(match)
                        }
                        val postQty = lots.fold(BigDecimal.ZERO) { acc, l -> acc.add(l.remainingQuantity) }
                        if (postQty > BigDecimal.ZERO && preQty > postQty && preInvested > BigDecimal.ZERO) {
                            val scaleFactor = preInvested.divide(
                                lots.fold(BigDecimal.ZERO) { acc, l -> acc.add(l.remainingQuantity.multiply(l.costPerUnit)) }
                                    .takeIf { it > BigDecimal.ZERO } ?: BigDecimal.ONE,
                                internalScale,
                                RoundingMode.HALF_UP,
                            )
                            for (lot in lots) {
                                if (lot.remainingQuantity > BigDecimal.ZERO) {
                                    lot.costPerUnit = lot.costPerUnit.multiply(scaleFactor).setScale(internalScale, RoundingMode.HALF_UP)
                                }
                            }
                        }
                    }
                }

                EngineTransactionType.SELL -> {
                    val sellQty = resolveQuantity(tx, internalScale)
                    val proceeds = tx.netAmount
                    if (sellQty > BigDecimal.ZERO) {
                        var remainingToSell = sellQty
                        var costOfMatchedShares = BigDecimal.ZERO
                        // (sliceQty, sliceCost, holdingDays, buyDate, costPerUnit)
                        val matchedSlices = mutableListOf<SliceMatch>()

                        for (lot in lots) {
                            if (remainingToSell <= BigDecimal.ZERO) break
                            if (lot.remainingQuantity <= BigDecimal.ZERO) continue

                            val matchQty = lot.remainingQuantity.min(remainingToSell)
                            val lotCost = matchQty.multiply(lot.costPerUnit)
                            costOfMatchedShares = costOfMatchedShares.add(lotCost)

                            val holdingDays = ChronoUnit.DAYS.between(lot.acquiredDate, tx.tradeDate).coerceAtLeast(0L)
                            matchedSlices.add(
                                SliceMatch(
                                    qty = matchQty,
                                    cost = lotCost,
                                    holdingDays = holdingDays,
                                    buyDate = lot.acquiredDate,
                                    costPerUnit = lot.costPerUnit,
                                ),
                            )

                            lot.remainingQuantity = lot.remainingQuantity.subtract(matchQty)
                            if (lot.remainingQuantity <= dustThreshold) {
                                lot.remainingQuantity = BigDecimal.ZERO
                            }
                            remainingToSell = remainingToSell.subtract(matchQty)
                        }

                        val matchedQty = sellQty.subtract(remainingToSell).max(BigDecimal.ZERO)
                        val isUnmatched = remainingToSell > dustThreshold
                        if (isUnmatched) {
                            unmatchedSellQuantity = unmatchedSellQuantity.add(remainingToSell)
                            unmatchedSellTxnIds.add(tx.id)
                        } else {
                            remainingToSell = BigDecimal.ZERO
                        }

                        // Allocate proceeds proportionally if sell is partially unmatched, avoiding 100% fake gain on missing buy lots
                        val matchedProceeds = if (matchedQty <= BigDecimal.ZERO) {
                            BigDecimal.ZERO
                        } else if (!isUnmatched) {
                            proceeds
                        } else {
                            proceeds.multiply(matchedQty).divide(sellQty, internalScale, RoundingMode.HALF_UP)
                        }

                        val saleGain = if (matchedQty > BigDecimal.ZERO) {
                            matchedProceeds.subtract(costOfMatchedShares)
                        } else {
                            BigDecimal.ZERO
                        }

                        // Attribute STCG vs LTCG using each matched lot slice's exact cost basis
                        var txStcg = BigDecimal.ZERO
                        var txLtcg = BigDecimal.ZERO
                        val realizedSlices = mutableListOf<RealizedLotSlice>()
                        if (matchedQty > BigDecimal.ZERO) {
                            val sellPricePerMatchedUnit = matchedProceeds.divide(matchedQty, internalScale, RoundingMode.HALF_UP)
                            val sgbParams = asset.parameters as? AssetParameters.SovereignGoldBond
                            val isSgbMaturityExempt = asset.assetClass == EngineAssetClass.SGB &&
                                sgbParams?.maturityDate != null &&
                                !tx.tradeDate.isBefore(sgbParams.maturityDate)

                            for (slice in matchedSlices) {
                                val sliceProceeds = slice.qty.multiply(sellPricePerMatchedUnit)
                                val sliceGain = sliceProceeds.subtract(slice.cost)
                                val taxTerm = when {
                                    isSgbMaturityExempt -> {
                                        txLtcg = txLtcg.add(sliceGain)
                                        TaxTerm.EXEMPT
                                    }
                                    slice.holdingDays >= longTermDays -> {
                                        txLtcg = txLtcg.add(sliceGain)
                                        TaxTerm.LONG_TERM
                                    }
                                    else -> {
                                        txStcg = txStcg.add(sliceGain)
                                        TaxTerm.SHORT_TERM
                                    }
                                }
                                realizedSlices.add(
                                    RealizedLotSlice(
                                        buyDate = slice.buyDate,
                                        sellDate = tx.tradeDate,
                                        quantity = slice.qty,
                                        costPerUnit = slice.costPerUnit,
                                        costBasis = slice.cost.setScale(2, RoundingMode.HALF_UP),
                                        proceeds = sliceProceeds.setScale(2, RoundingMode.HALF_UP),
                                        realizedGain = sliceGain.setScale(2, RoundingMode.HALF_UP),
                                        holdingDays = slice.holdingDays,
                                        taxTerm = taxTerm,
                                    ),
                                )
                            }
                        }

                        cumulativeRealizedPnL = cumulativeRealizedPnL.add(saleGain)
                        stcgRealized = stcgRealized.add(txStcg)
                        ltcgRealized = ltcgRealized.add(txLtcg)

                        gainsMap[tx.id] = TransactionGainDetail(
                            transactionId = tx.id,
                            realizedGain = saleGain.setScale(2, RoundingMode.HALF_UP),
                            matchedCostBasis = costOfMatchedShares.setScale(2, RoundingMode.HALF_UP),
                            unmatchedQuantity = remainingToSell,
                            hasUnknownCostBasis = isUnmatched,
                            stcgGain = txStcg.setScale(2, RoundingMode.HALF_UP),
                            ltcgGain = txLtcg.setScale(2, RoundingMode.HALF_UP),
                            lotSlices = realizedSlices,
                            holdingThresholdDays = longTermDays,
                            isEquityAsset = cgRule.isEquity,
                            taxRuleDescription = cgRule.ruleDescription,
                        )
                    }
                }

                EngineTransactionType.TRANSFER_OUT -> {
                    // Self/custody transfers consume lots FIFO without fabricating realized capital gains
                    val transferQty = resolveQuantity(tx, internalScale)
                    if (transferQty > BigDecimal.ZERO) {
                        var rem = transferQty
                        var transferredCost = BigDecimal.ZERO
                        for (lot in lots) {
                            if (rem <= BigDecimal.ZERO) break
                            if (lot.remainingQuantity <= BigDecimal.ZERO) continue
                            val match = lot.remainingQuantity.min(rem)
                            transferredCost = transferredCost.add(match.multiply(lot.costPerUnit))
                            lot.remainingQuantity = lot.remainingQuantity.subtract(match)
                            if (lot.remainingQuantity <= dustThreshold) lot.remainingQuantity = BigDecimal.ZERO
                            rem = rem.subtract(match)
                        }
                        val isUnmatched = rem > dustThreshold
                        if (isUnmatched) {
                            unmatchedSellQuantity = unmatchedSellQuantity.add(rem)
                            unmatchedSellTxnIds.add(tx.id)
                        }
                        gainsMap[tx.id] = TransactionGainDetail(
                            transactionId = tx.id,
                            realizedGain = BigDecimal.ZERO.setScale(2),
                            matchedCostBasis = transferredCost.setScale(2, RoundingMode.HALF_UP),
                            unmatchedQuantity = if (isUnmatched) rem else BigDecimal.ZERO,
                            hasUnknownCostBasis = isUnmatched,
                            stcgGain = BigDecimal.ZERO.setScale(2),
                            ltcgGain = BigDecimal.ZERO.setScale(2),
                            isSelfTransfer = true,
                        )
                    }
                }

                EngineTransactionType.DIVIDEND,
                EngineTransactionType.INTEREST,
                -> {
                    totalIncome = totalIncome.add(tx.netAmount)
                }

                EngineTransactionType.FEE,
                EngineTransactionType.TAX,
                EngineTransactionType.CHARGE,
                -> {
                    totalCharges = totalCharges.add(tx.netAmount)
                }

                EngineTransactionType.VALUATION,
                EngineTransactionType.REPAYMENT,
                EngineTransactionType.OTHER,
                -> Unit
            }
        }

        // Snap dust quantities cleanly
        for (lot in lots) {
            if (lot.remainingQuantity.abs() <= dustThreshold) {
                lot.remainingQuantity = BigDecimal.ZERO
            }
        }

        val activeLots = lots.filter { it.remainingQuantity > BigDecimal.ZERO }
        val finalQuantity = activeLots.fold(BigDecimal.ZERO) { acc, lot -> acc.add(lot.remainingQuantity) }
        val finalInvested = activeLots.fold(BigDecimal.ZERO) { acc, lot ->
            acc.add(lot.remainingQuantity.multiply(lot.costPerUnit))
        }.setScale(2, RoundingMode.HALF_UP)

        val avgCostScale = if (isCrypto) 12 else 4
        val averageCost = if (finalQuantity > BigDecimal.ZERO) {
            finalInvested.divide(finalQuantity, avgCostScale, RoundingMode.HALF_UP)
        } else {
            BigDecimal.ZERO
        }

        val finalRealizedPnL = cumulativeRealizedPnL.setScale(2, RoundingMode.HALF_UP)

        // SGB specific coupon & maturity handling
        val sgbParams = asset.parameters as? AssetParameters.SovereignGoldBond
        val isSgbMatured = asset.assetClass == EngineAssetClass.SGB &&
            sgbParams?.maturityDate != null &&
            !asOfDate.isBefore(sgbParams.maturityDate)

        val status = when {
            isSgbMatured && finalQuantity > BigDecimal.ZERO -> EngineAssetStatus.MATURED
            finalQuantity > BigDecimal.ZERO -> EngineAssetStatus.ACTIVE
            relevantTxns.isNotEmpty() -> EngineAssetStatus.SOLD
            else -> EngineAssetStatus.CLOSED
        }

        if (unmatchedSellQuantity > BigDecimal.ZERO) {
            warnings.add("Missing buy lots for ${unmatchedSellQuantity.stripTrailingZeros().toPlainString()} sold units.")
        }

        val latestValuation = StrategySupport.resolveLatestValuation(valuations, asOfDate)
        val latestTxnValuation = relevantTxns.lastOrNull { it.type == EngineTransactionType.VALUATION }
        val resolvedPriceAndSource = resolveEffectiveMarketPrice(
            asset = asset,
            finalQuantity = finalQuantity,
            latestValuation = latestValuation,
            latestTxnValuation = latestTxnValuation,
            marketQuote = marketQuote,
            activeLots = activeLots,
            asOfDate = asOfDate,
            internalScale = internalScale,
        )

        val effectiveUnitPrice = resolvedPriceAndSource.unitPrice
        val valuationMethod = resolvedPriceAndSource.method
        val hasPrice = effectiveUnitPrice != null && finalQuantity > BigDecimal.ZERO
        val currentValue = when {
            finalQuantity <= BigDecimal.ZERO -> BigDecimal.ZERO
            hasPrice -> finalQuantity.multiply(effectiveUnitPrice!!).setScale(2, RoundingMode.HALF_UP)
            else -> finalInvested
        }

        val effectiveFx = marketQuote?.fxRateToBase ?: fxRateToBase
        val historicalFx = StrategySupport.computeWeightedHistoricalFxRate(relevantTxns, effectiveFx)
        val totalInvestedBase = StrategySupport.computeTotalInvestedBase(finalInvested, historicalFx)
        val currentValueBase = currentValue.multiply(effectiveFx).setScale(2, RoundingMode.HALF_UP)

        val unrealizedPnL = if (hasPrice) currentValue.subtract(finalInvested) else null
        val unrealizedPnLBase = if (hasPrice) currentValueBase.subtract(totalInvestedBase) else null
        val unrealizedPct = if (unrealizedPnL != null && finalInvested > BigDecimal.ZERO) {
            BigDecimalMath.ratioPercent(unrealizedPnL, finalInvested)
        } else {
            null
        }

        val prevClose = marketQuote?.previousClosePrice ?: latestValuation?.previousClosePrice ?: asset.previousClosePrice
        val (dayChangeNative, dayChangeBase, dayChangePct) = if (hasPrice) {
            StrategySupport.computeDayChange(
                quantity = finalQuantity,
                effectivePrice = effectiveUnitPrice,
                previousClosePrice = prevClose,
                fxRateToBase = effectiveFx,
                previousFxRateToBase = marketQuote?.previousFxRateToBase,
            )
        } else {
            Triple(null, null, null)
        }

        val fxDecomp = if (hasPrice) {
            StrategySupport.decomposeFxReturn(
                totalInvestedNative = finalInvested,
                currentValueNative = currentValue,
                historicalFxRate = historicalFx,
                currentFxRate = effectiveFx,
            )
        } else {
            null
        }

        val totalIncomeScaled = totalIncome.setScale(2, RoundingMode.HALF_UP)
        val totalChargesScaled = totalCharges.setScale(2, RoundingMode.HALF_UP)
        val netTotalReturn = (unrealizedPnL ?: BigDecimal.ZERO)
            .add(finalRealizedPnL)
            .add(totalIncomeScaled)
            .subtract(totalChargesScaled)
            .setScale(2, RoundingMode.HALF_UP)
        val netTotalReturnBase = (unrealizedPnLBase ?: BigDecimal.ZERO)
            .add(finalRealizedPnL.multiply(effectiveFx))
            .add(totalIncomeScaled.multiply(effectiveFx))
            .subtract(totalChargesScaled.multiply(effectiveFx))
            .setScale(2, RoundingMode.HALF_UP)

        val totalCapitalCommitted = relevantTxns
            .filter {
                it.type == EngineTransactionType.BUY ||
                    it.type == EngineTransactionType.TRANSFER_IN
            }
            .fold(BigDecimal.ZERO) { acc, tx -> acc.add(tx.netAmount) }
        val netTotalReturnPct = if (totalCapitalCommitted > BigDecimal.ZERO) {
            BigDecimalMath.ratioPercent(netTotalReturn, totalCapitalCommitted)
        } else {
            null
        }

        val (xirr, cagr) = StrategySupport.computeXirrAndCagr(
            transactions = relevantTxns,
            totalInvestedNative = finalInvested,
            terminalValueNative = currentValue,
            asOfDate = asOfDate,
            skipAnalytics = !includeAnalytics,
        )

        val earliestBuyDate = relevantTxns
            .filter { it.type == EngineTransactionType.BUY || it.type == EngineTransactionType.TRANSFER_IN }
            .minOfOrNull { it.tradeDate }
        val sgbAccruedInterest = computeSgbAccruedInterest(
            sgbParams = sgbParams,
            quantityGrams = finalQuantity,
            fallbackIssuePrice = averageCost.takeIf { it > BigDecimal.ZERO },
            fallbackIssueDate = earliestBuyDate,
            asOfDate = asOfDate,
        )

        val staleness = StrategySupport.evaluateMarketQuoteStaleness(
            assetClass = asset.assetClass,
            updatedAtMillis = resolvedPriceAndSource.updatedAt,
            priceDate = marketQuote?.priceDate ?: latestValuation?.valuationDate,
            asOfDate = asOfDate,
        )

        return AssetValuationSummary(
            assetId = asset.id,
            assetClass = asset.assetClass,
            valuationMethod = valuationMethod,
            isLiability = false,
            currency = asset.currency,
            fxRateToBase = effectiveFx,
            totalQuantity = finalQuantity,
            totalInvested = finalInvested,
            totalInvestedBase = totalInvestedBase,
            averageCost = averageCost,
            currentUnitPrice = effectiveUnitPrice,
            currentValue = currentValue,
            currentValueBase = currentValueBase,
            hasMarketOrAppraisedValue = hasPrice || finalQuantity <= BigDecimal.ZERO,
            unrealizedPnL = unrealizedPnL,
            unrealizedPnLBase = unrealizedPnLBase,
            unrealizedPnLPercent = unrealizedPct,
            dayChangeAmount = dayChangeNative,
            dayChangeAmountBase = dayChangeBase,
            dayChangePercent = dayChangePct,
            realizedPnL = finalRealizedPnL,
            realizedPnLBase = finalRealizedPnL.multiply(effectiveFx).setScale(2, RoundingMode.HALF_UP),
            totalIncome = totalIncomeScaled,
            totalIncomeBase = totalIncomeScaled.multiply(effectiveFx).setScale(2, RoundingMode.HALF_UP),
            totalCharges = totalChargesScaled,
            totalChargesBase = totalChargesScaled.multiply(effectiveFx).setScale(2, RoundingMode.HALF_UP),
            netTotalReturn = netTotalReturn,
            netTotalReturnBase = netTotalReturnBase,
            netTotalReturnPercent = netTotalReturnPct,
            xirrPercent = xirr,
            cagrPercent = cagr,
            stcgRealized = stcgRealized.setScale(2, RoundingMode.HALF_UP),
            ltcgRealized = ltcgRealized.setScale(2, RoundingMode.HALF_UP),
            accruedInterest = sgbAccruedInterest,
            projectedMaturityValue = null,
            fxDecomposition = fxDecomp,
            priceSource = resolvedPriceAndSource.source,
            priceUpdatedAt = resolvedPriceAndSource.updatedAt,
            isPriceStale = hasPrice && staleness.isStale,
            priceAgeHours = if (hasPrice) staleness.ageHours else null,
            status = status,
            lots = lots.map { it.toCalculatedLot() },
            transactionGains = gainsMap,
            unmatchedSellQuantity = unmatchedSellQuantity,
            unmatchedSellTransactionIds = unmatchedSellTxnIds,
            hasUnknownCostBasis = unmatchedSellQuantity > BigDecimal.ZERO,
            warnings = warnings,
        )
    }

    private fun evaluateSnapshotWithoutTransactions(
        asset: EngineAsset,
        valuations: List<EngineValuationPoint>,
        marketQuote: MarketQuote?,
        asOfDate: LocalDate,
        fxRateToBase: BigDecimal,
    ): AssetValuationSummary {
        val qty = asset.totalQuantity
        val invested = asset.totalInvested.setScale(2, RoundingMode.HALF_UP)
        val latestValuation = StrategySupport.resolveLatestValuation(valuations, asOfDate)
        val resolved = resolveEffectiveMarketPrice(asset, qty, latestValuation, null, marketQuote)
        val effectivePrice = resolved.unitPrice
        val hasPrice = effectivePrice != null && qty > BigDecimal.ZERO
        val currentValue = when {
            qty <= BigDecimal.ZERO -> BigDecimal.ZERO
            hasPrice -> qty.multiply(effectivePrice!!).setScale(2, RoundingMode.HALF_UP)
            else -> invested
        }
        val effectiveFx = marketQuote?.fxRateToBase ?: fxRateToBase
        val unrealized = if (hasPrice) currentValue.subtract(invested) else null
        val unrealizedPct = if (unrealized != null && invested > BigDecimal.ZERO) {
            BigDecimalMath.ratioPercent(unrealized, invested)
        } else null
        val (dayNative, dayBase, dayPct) = if (hasPrice) {
            StrategySupport.computeDayChange(
                quantity = qty,
                effectivePrice = effectivePrice,
                previousClosePrice = marketQuote?.previousClosePrice ?: latestValuation?.previousClosePrice ?: asset.previousClosePrice,
                fxRateToBase = effectiveFx,
                previousFxRateToBase = marketQuote?.previousFxRateToBase,
            )
        } else Triple(null, null, null)

        val status = when {
            qty > BigDecimal.ZERO -> EngineAssetStatus.ACTIVE
            asset.status == EngineAssetStatus.SOLD -> EngineAssetStatus.SOLD
            else -> EngineAssetStatus.CLOSED
        }

        val currentBase = currentValue.multiply(effectiveFx).setScale(2, RoundingMode.HALF_UP)
        val investedBase = invested.multiply(effectiveFx).setScale(2, RoundingMode.HALF_UP)
        val unrealizedBase = unrealized?.multiply(effectiveFx)?.setScale(2, RoundingMode.HALF_UP)
        val netReturn = (unrealized ?: BigDecimal.ZERO).add(asset.realizedPnL).setScale(2, RoundingMode.HALF_UP)
        val staleness = StrategySupport.evaluateMarketQuoteStaleness(
            assetClass = asset.assetClass,
            updatedAtMillis = resolved.updatedAt,
            priceDate = marketQuote?.priceDate ?: latestValuation?.valuationDate,
            asOfDate = asOfDate,
        )

        return AssetValuationSummary(
            assetId = asset.id,
            assetClass = asset.assetClass,
            valuationMethod = resolved.method,
            isLiability = false,
            currency = asset.currency,
            fxRateToBase = effectiveFx,
            totalQuantity = qty,
            totalInvested = invested,
            totalInvestedBase = investedBase,
            averageCost = asset.averageCost,
            currentUnitPrice = effectivePrice,
            currentValue = currentValue,
            currentValueBase = currentBase,
            hasMarketOrAppraisedValue = hasPrice || qty <= BigDecimal.ZERO,
            unrealizedPnL = unrealized,
            unrealizedPnLBase = unrealizedBase,
            unrealizedPnLPercent = unrealizedPct,
            dayChangeAmount = dayNative,
            dayChangeAmountBase = dayBase,
            dayChangePercent = dayPct,
            realizedPnL = asset.realizedPnL.setScale(2, RoundingMode.HALF_UP),
            realizedPnLBase = asset.realizedPnL.multiply(effectiveFx).setScale(2, RoundingMode.HALF_UP),
            totalIncome = BigDecimal.ZERO,
            totalIncomeBase = BigDecimal.ZERO,
            totalCharges = BigDecimal.ZERO,
            totalChargesBase = BigDecimal.ZERO,
            netTotalReturn = netReturn,
            netTotalReturnBase = netReturn.multiply(effectiveFx).setScale(2, RoundingMode.HALF_UP),
            netTotalReturnPercent = if (invested > BigDecimal.ZERO) BigDecimalMath.ratioPercent(netReturn, invested) else null,
            xirrPercent = null,
            cagrPercent = null,
            stcgRealized = BigDecimal.ZERO,
            ltcgRealized = BigDecimal.ZERO,
            accruedInterest = BigDecimal.ZERO,
            projectedMaturityValue = null,
            priceSource = resolved.source,
            priceUpdatedAt = resolved.updatedAt,
            isPriceStale = hasPrice && staleness.isStale,
            priceAgeHours = if (hasPrice) staleness.ageHours else null,
            status = status,
        )
    }

    private fun evaluateEmptyRelevantTransactions(
        asset: EngineAsset,
        fxRateToBase: BigDecimal,
    ): AssetValuationSummary = AssetValuationSummary(
        assetId = asset.id,
        assetClass = asset.assetClass,
        valuationMethod = ValuationMethod.COST_BASIS_FALLBACK,
        isLiability = false,
        currency = asset.currency,
        fxRateToBase = fxRateToBase,
        totalQuantity = BigDecimal.ZERO,
        totalInvested = BigDecimal.ZERO,
        totalInvestedBase = BigDecimal.ZERO,
        averageCost = BigDecimal.ZERO,
        currentUnitPrice = null,
        currentValue = BigDecimal.ZERO,
        currentValueBase = BigDecimal.ZERO,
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
        status = EngineAssetStatus.CLOSED,
    )

    private data class SliceMatch(
        val qty: BigDecimal,
        val cost: BigDecimal,
        val holdingDays: Long,
        val buyDate: LocalDate,
        val costPerUnit: BigDecimal,
    )

    private data class ResolvedPrice(
        val unitPrice: BigDecimal?,
        val method: ValuationMethod,
        val source: String?,
        val updatedAt: Long?,
    )

    private fun resolveEffectiveMarketPrice(
        asset: EngineAsset,
        finalQuantity: BigDecimal,
        latestValuation: EngineValuationPoint?,
        latestTxnValuation: EngineTransaction?,
        marketQuote: MarketQuote?,
        activeLots: List<MutableLot> = emptyList(),
        asOfDate: LocalDate = LocalDate.now(),
        internalScale: Int = 12,
    ): ResolvedPrice {
        marketQuote?.unitPrice?.takeIf { it > BigDecimal.ZERO }?.let { price ->
            return ResolvedPrice(price, ValuationMethod.MARKET_QUOTE, marketQuote.source, marketQuote.asOfTimestampMillis)
        }
        val valCandidate = latestValuation?.let { lv ->
            val valUnitPrice = lv.unitPrice?.takeIf { it > BigDecimal.ZERO }
                ?: if (finalQuantity > BigDecimal.ZERO && lv.totalValue > BigDecimal.ZERO) {
                    lv.totalValue.divide(finalQuantity, 8, RoundingMode.HALF_UP)
                } else null
            valUnitPrice?.let {
                ResolvedPrice(it, ValuationMethod.VALUATION_SNAPSHOT, lv.source, lv.createdAt)
            }
        }
        val assetCandidate = asset.currentPrice?.takeIf { it > BigDecimal.ZERO }?.let { price ->
            ResolvedPrice(price, ValuationMethod.MARKET_QUOTE, asset.currentPriceSource ?: "MANUAL", asset.currentPriceUpdatedAt)
        }
        if (valCandidate != null && assetCandidate != null) {
            val valTs = valCandidate.updatedAt ?: 0L
            val assetTs = assetCandidate.updatedAt ?: 0L
            return if (valTs > 0L && assetTs > valTs) assetCandidate else valCandidate
        }
        if (valCandidate != null) return valCandidate
        if (assetCandidate != null) return assetCandidate
        if (latestTxnValuation != null) {
            val txnUnitPrice = latestTxnValuation.unitPrice?.takeIf { it > BigDecimal.ZERO }
                ?: if (finalQuantity > BigDecimal.ZERO && latestTxnValuation.netAmount > BigDecimal.ZERO) {
                    latestTxnValuation.netAmount.divide(finalQuantity, 8, RoundingMode.HALF_UP)
                } else null
            if (txnUnitPrice != null) {
                return ResolvedPrice(txnUnitPrice, ValuationMethod.VALUATION_SNAPSHOT, "TRANSACTION", latestTxnValuation.createdAt)
            }
        }
        val expectedRate = (asset.parameters as? AssetParameters.MutualFund)?.expectedAnnualReturnPct
            ?: (asset.parameters as? AssetParameters.Custom)?.annualRatePct
        if (asset.assetClass in setOf(EngineAssetClass.NPS, EngineAssetClass.INSURANCE, EngineAssetClass.OTHER) &&
            expectedRate != null &&
            expectedRate > BigDecimal.ZERO &&
            finalQuantity > BigDecimal.ZERO &&
            activeLots.isNotEmpty()
        ) {
            val projectedTotal = activeLots.fold(BigDecimal.ZERO) { acc, lot ->
                val principal = lot.remainingQuantity.multiply(lot.costPerUnit)
                val factor = if (asOfDate.isAfter(lot.acquiredDate)) {
                    BigDecimalMath.compoundFactor(expectedRate, CompoundingFrequency.ANNUAL, lot.acquiredDate, asOfDate)
                } else {
                    BigDecimal.ONE
                }
                acc.add(principal.multiply(factor, BigDecimalMath.CALC_CONTEXT))
            }
            if (projectedTotal > BigDecimal.ZERO) {
                val unitPrice = projectedTotal.divide(finalQuantity, internalScale, RoundingMode.HALF_UP)
                return ResolvedPrice(unitPrice, ValuationMethod.FIXED_INCOME_ACCRUAL, "EXPECTED_RETURN_MODEL", null)
            }
        }
        return ResolvedPrice(null, ValuationMethod.COST_BASIS_FALLBACK, null, null)
    }

    private fun computeSgbAccruedInterest(
        sgbParams: AssetParameters.SovereignGoldBond?,
        quantityGrams: BigDecimal,
        fallbackIssuePrice: BigDecimal?,
        fallbackIssueDate: LocalDate?,
        asOfDate: LocalDate,
    ): BigDecimal {
        val issuePrice = sgbParams?.issuePricePerGram ?: fallbackIssuePrice ?: return BigDecimal.ZERO
        val issueDate = sgbParams?.issueDate ?: fallbackIssueDate ?: return BigDecimal.ZERO
        if (quantityGrams <= BigDecimal.ZERO || issuePrice <= BigDecimal.ZERO || !asOfDate.isAfter(issueDate)) {
            return BigDecimal.ZERO
        }
        val effectiveDate = sgbParams?.maturityDate?.let { minOf(asOfDate, it) } ?: asOfDate
        // Find most recent semi-annual coupon anniversary since issueDate
        var lastCouponDate = issueDate
        while (!lastCouponDate.plusMonths(6).isAfter(effectiveDate)) {
            lastCouponDate = lastCouponDate.plusMonths(6)
        }
        val daysSinceCoupon = ChronoUnit.DAYS.between(lastCouponDate, effectiveDate).coerceAtLeast(0L)
        val nominalPrincipal = quantityGrams.multiply(issuePrice)
        val annualRate = (sgbParams?.couponRatePct ?: BigDecimal("2.5")).divide(BigDecimalMath.HUNDRED, BigDecimalMath.CALC_CONTEXT)
        return nominalPrincipal
            .multiply(annualRate, BigDecimalMath.CALC_CONTEXT)
            .multiply(BigDecimal.valueOf(daysSinceCoupon), BigDecimalMath.CALC_CONTEXT)
            .divide(BigDecimalMath.DAYS_IN_YEAR, 2, RoundingMode.HALF_UP)
    }

    private fun resolveBuyQuantity(
        tx: EngineTransaction,
        asset: EngineAsset,
        buyLikeCount: Int,
        internalScale: Int,
    ): BigDecimal {
        tx.quantity?.takeIf { it > BigDecimal.ZERO }?.let { return it }
        if (tx.unitPrice != null && tx.unitPrice > BigDecimal.ZERO) {
            return tx.netAmount.divide(tx.unitPrice, internalScale, RoundingMode.HALF_UP)
        }
        if (tx.netAmount > BigDecimal.ZERO) {
            return asset.totalQuantity.takeIf { it > BigDecimal.ZERO && buyLikeCount == 1 } ?: BigDecimal.ONE
        }
        return BigDecimal.ZERO
    }

    private fun resolveQuantity(tx: EngineTransaction, internalScale: Int): BigDecimal =
        tx.quantity ?: if (tx.unitPrice != null && tx.unitPrice > BigDecimal.ZERO) {
            tx.netAmount.divide(tx.unitPrice, internalScale, RoundingMode.HALF_UP)
        } else {
            BigDecimal.ZERO
        }

    private fun intraDayPriority(type: EngineTransactionType): Int = when (type) {
        EngineTransactionType.BUY,
        EngineTransactionType.TRANSFER_IN,
        EngineTransactionType.REINVESTMENT,
        EngineTransactionType.BONUS,
        -> 0
        EngineTransactionType.SPLIT,
        EngineTransactionType.MERGER,
        -> 1
        EngineTransactionType.RETURN_OF_CAPITAL,
        EngineTransactionType.UNIT_DEDUCTION,
        -> 2
        EngineTransactionType.SELL,
        EngineTransactionType.TRANSFER_OUT,
        -> 3
        else -> 4
    }
}
