package com.openfolio.finance.strategy

import com.openfolio.finance.math.BigDecimalMath
import com.openfolio.finance.model.AssetParameters
import com.openfolio.finance.model.AssetValuationSummary
import com.openfolio.finance.model.CalculatedLot
import com.openfolio.finance.model.CompoundingFrequency
import com.openfolio.finance.model.CostBasisReconciliation
import com.openfolio.finance.model.EngineAsset
import com.openfolio.finance.model.EngineAssetClass
import com.openfolio.finance.model.EngineAssetStatus
import com.openfolio.finance.model.EngineTransaction
import com.openfolio.finance.model.EngineTransactionType
import com.openfolio.finance.model.EngineValuationPoint
import com.openfolio.finance.model.FixedIncomeInstrumentType
import com.openfolio.finance.model.MarketQuote
import com.openfolio.finance.model.RealizedLotSlice
import com.openfolio.finance.model.TaxTerm
import com.openfolio.finance.model.TransactionGainDetail
import com.openfolio.finance.model.TransferredLotSlice
import com.openfolio.finance.model.ValuationMethod
import com.openfolio.finance.tax.IndianTaxRuleEngine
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
        val fxRateToBase: BigDecimal? = null,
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
            fxRateToBase = fxRateToBase,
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
        context = EvaluationContext(
            baseCurrency = asset.currency,
            fxRateToBase = fxRateToBase,
            includeAnalytics = true,
        ),
    )

    override fun calculate(
        asset: EngineAsset,
        transactions: List<EngineTransaction>,
        valuations: List<EngineValuationPoint>,
        marketQuote: MarketQuote?,
        asOfDate: LocalDate,
        fxRateToBase: BigDecimal,
        includeAnalytics: Boolean,
    ): AssetValuationSummary = calculate(
        asset = asset,
        transactions = transactions,
        valuations = valuations,
        marketQuote = marketQuote,
        asOfDate = asOfDate,
        context = EvaluationContext(
            baseCurrency = asset.currency,
            fxRateToBase = fxRateToBase,
            includeAnalytics = includeAnalytics,
        ),
    )

    override fun calculate(
        asset: EngineAsset,
        transactions: List<EngineTransaction>,
        valuations: List<EngineValuationPoint>,
        marketQuote: MarketQuote?,
        asOfDate: LocalDate,
        context: EvaluationContext,
    ): AssetValuationSummary {
        val isCrypto = asset.assetClass == EngineAssetClass.CRYPTO
        val internalScale = if (isCrypto) 18 else 12
        val dustThreshold = if (isCrypto) BigDecimal("1e-10") else BigDecimal("1e-6")
        val warnings = mutableListOf<String>()

        val fxResolution = StrategySupport.resolveFxAndValidateQuote(
            asset = asset,
            marketQuote = marketQuote,
            asOfDate = asOfDate,
            context = context,
            warnings = warnings,
        )
        val effectiveFx = fxResolution.effectiveFx
        val validatedQuote = fxResolution.validatedQuote

        val resolvedBondType = if (asset.assetClass == EngineAssetClass.BOND) {
            StrategySupport.resolveFixedIncomeInstrumentType(asset)
        } else {
            null
        }
        val cgRule = StrategySupport.resolveCapitalGainsRule(asset, asOfDate)
        var isProvisional = cgRule.isProvisional

        // Snapshot fallback when repository or unit test passes pre-computed AssetEntity without raw txns
        if (transactions.isEmpty()) {
            val hasPrecomputedSnapshot = asset.totalQuantity > BigDecimal.ZERO ||
                asset.totalInvested > BigDecimal.ZERO ||
                asset.realizedPnL.compareTo(BigDecimal.ZERO) != 0
            return if (hasPrecomputedSnapshot) {
                evaluateSnapshotWithoutTransactions(
                    asset = asset,
                    valuations = valuations,
                    marketQuote = validatedQuote,
                    asOfDate = asOfDate,
                    effectiveFx = effectiveFx,
                    isFxUnresolved = fxResolution.isFxUnresolved,
                    isProvisional = isProvisional,
                    warnings = warnings,
                )
            } else {
                evaluateEmptyRelevantTransactions(
                    asset = asset,
                    effectiveFx = effectiveFx,
                    isFxUnresolved = fxResolution.isFxUnresolved,
                    isProvisional = isProvisional,
                    warnings = warnings,
                )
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
            return evaluateEmptyRelevantTransactions(
                asset = asset,
                effectiveFx = effectiveFx,
                isFxUnresolved = fxResolution.isFxUnresolved,
                isProvisional = isProvisional,
                warnings = warnings,
            )
        }

        val lots = mutableListOf<MutableLot>()
        val pendingTransfersByLinkId = mutableMapOf<String, MutableList<TransferredLotSlice>>()
        val pendingIntraAssetTransfers = mutableListOf<TransferredLotSlice>()
        val transferredOutLotsByTxnId = mutableMapOf<String, List<TransferredLotSlice>>()
        val transferredOutLotsByLinkId = mutableMapOf<String, List<TransferredLotSlice>>()

        var cumulativeRealizedPnL = BigDecimal.ZERO
        var cumulativeRealizedPnLBase = BigDecimal.ZERO
        var stcgRealized = BigDecimal.ZERO
        var ltcgRealized = BigDecimal.ZERO
        var vdaRealized = BigDecimal.ZERO
        var vdaTaxableGain = BigDecimal.ZERO
        var totalEstimatedTax = BigDecimal.ZERO
        var anyEstimatedTaxKnown = false
        var cashIncome = BigDecimal.ZERO
        var capitalizedIncome = BigDecimal.ZERO
        var totalCharges = BigDecimal.ZERO
        var unmatchedSellQuantity = BigDecimal.ZERO
        var unlinkedTransferInQuantity = BigDecimal.ZERO
        var untrackedCostBasis = BigDecimal.ZERO
        var hasIncompleteTxns = false

        // Reconciliation trackers (all in unrounded internal precision)
        var purchasesCost = BigDecimal.ZERO
        var transfersInCost = BigDecimal.ZERO
        var adjustmentsCost = BigDecimal.ZERO
        var disposalsCost = BigDecimal.ZERO
        var transfersOutCost = BigDecimal.ZERO

        val gainsMap = mutableMapOf<String, TransactionGainDetail>()
        val unmatchedSellTxnIds = mutableSetOf<String>()
        val unlinkedTransferInTxnIds = mutableSetOf<String>()

        val lockInDays = (asset.parameters as? AssetParameters.MutualFund)?.lockInDays ?: 0L

        for (tx in relevantTxns) {
            if (tx.isIncomplete) {
                hasIncompleteTxns = true
                warnings.add("Transaction ${tx.id} (${tx.tradeDate}) is marked incomplete and needs review.")
            }

            val txFx = StrategySupport.resolveTransactionFxRate(
                tx = tx,
                baseCurrency = context.baseCurrency,
                historicalFxRates = context.historicalFxRates,
                fallbackCurrentFx = effectiveFx,
                warnings = warnings,
            )

            when (tx.type) {
                EngineTransactionType.BUY,
                EngineTransactionType.REINVESTMENT,
                -> {
                    val qtyResult = resolveTradeQuantity(tx, internalScale)
                    if (qtyResult.isIncomplete) {
                        hasIncompleteTxns = true
                        warnings.add("Missing quantity for ${tx.type.name} on ${tx.tradeDate}; enter quantity or unit price.")
                    }
                    val qty = qtyResult.quantity
                    val invested = resolveBuyTotalCost(tx)
                    if (tx.type == EngineTransactionType.REINVESTMENT) {
                        capitalizedIncome = capitalizedIncome.add(invested, BigDecimalMath.CALC_CONTEXT)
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
                                acquiredDate = tx.originalAcquisitionDate ?: tx.tradeDate,
                                originalQuantity = qty,
                                remainingQuantity = qty,
                                costPerUnit = costPerUnit,
                                sourceTransactionId = tx.id,
                                lockedUntilDate = lockUntil,
                                fxRateToBase = txFx,
                            ),
                        )
                        purchasesCost = purchasesCost.add(qty.multiply(costPerUnit, BigDecimalMath.CALC_CONTEXT), BigDecimalMath.CALC_CONTEXT)
                    } else if (invested > BigDecimal.ZERO) {
                        untrackedCostBasis = untrackedCostBasis.add(invested, BigDecimalMath.CALC_CONTEXT)
                        purchasesCost = purchasesCost.add(invested, BigDecimalMath.CALC_CONTEXT)
                        isProvisional = true
                    }
                }

                EngineTransactionType.TRANSFER_IN -> {
                    val requestedQty = resolveTradeQuantity(tx, internalScale).quantity
                    val linkSlices = tx.transferredLots.takeIf { it.isNotEmpty() }
                        ?: tx.transferLinkId?.let { pendingTransfersByLinkId.remove(it) }
                        ?: consumeMatchingIntraAssetTransfers(pendingIntraAssetTransfers, requestedQty, dustThreshold)

                    if (linkSlices.isNotEmpty()) {
                        for (slice in linkSlices) {
                            if (slice.quantity <= BigDecimal.ZERO) continue
                            val migratedCost = slice.quantity.multiply(slice.costPerUnit, BigDecimalMath.CALC_CONTEXT)
                            lots.add(
                                MutableLot(
                                    id = slice.lotId ?: UUID.randomUUID().toString(),
                                    assetId = asset.id,
                                    accountId = tx.accountId,
                                    acquiredDate = slice.acquiredDate,
                                    originalQuantity = slice.originalQuantity ?: slice.quantity,
                                    remainingQuantity = slice.quantity,
                                    costPerUnit = slice.costPerUnit,
                                    sourceTransactionId = slice.sourceTransactionId ?: tx.id,
                                    lockedUntilDate = slice.lockedUntilDate,
                                    fxRateToBase = slice.fxRateToBase ?: txFx,
                                ),
                            )
                            transfersInCost = transfersInCost.add(migratedCost, BigDecimalMath.CALC_CONTEXT)
                        }
                    } else if (!tx.isSelfTransfer && tx.netAmount > BigDecimal.ZERO && requestedQty > BigDecimal.ZERO) {
                        // External transfer-in with explicit cost basis provided
                        val costPerUnit = tx.netAmount.divide(requestedQty, internalScale, RoundingMode.HALF_UP)
                        val acqDate = tx.originalAcquisitionDate ?: tx.tradeDate
                        lots.add(
                            MutableLot(
                                assetId = asset.id,
                                accountId = tx.accountId,
                                acquiredDate = acqDate,
                                originalQuantity = requestedQty,
                                remainingQuantity = requestedQty,
                                costPerUnit = costPerUnit,
                                sourceTransactionId = tx.id,
                                fxRateToBase = txFx,
                            ),
                        )
                        transfersInCost = transfersInCost.add(requestedQty.multiply(costPerUnit, BigDecimalMath.CALC_CONTEXT), BigDecimalMath.CALC_CONTEXT)
                    } else {
                        // NEVER create a zero-cost lot on unlinked/costless TRANSFER_IN
                        val unlinkedQty = if (requestedQty > BigDecimal.ZERO) requestedQty else BigDecimal.ZERO
                        unlinkedTransferInQuantity = unlinkedTransferInQuantity.add(unlinkedQty)
                        unlinkedTransferInTxnIds.add(tx.id)
                        hasIncompleteTxns = true
                        warnings.add(
                            "Transfer-in on ${tx.tradeDate} (${unlinkedQty.stripTrailingZeros().toPlainString()} units) lacks cost basis or linked transfer-out; zero-cost lot prevented.",
                        )
                    }
                }

                EngineTransactionType.BONUS -> {
                    val qty = when {
                        tx.quantity != null && tx.quantity > BigDecimal.ZERO -> tx.quantity
                        tx.splitRatioOrAllocationFactor != null && tx.splitRatioOrAllocationFactor > BigDecimal.ZERO -> {
                            val activeQty = lots.fold(BigDecimal.ZERO) { acc, l -> acc.add(l.remainingQuantity) }
                            activeQty.multiply(tx.splitRatioOrAllocationFactor, BigDecimalMath.CALC_CONTEXT)
                        }
                        else -> BigDecimal.ZERO
                    }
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
                                fxRateToBase = txFx,
                            ),
                        )
                    } else {
                        hasIncompleteTxns = true
                        warnings.add("Bonus issue on ${tx.tradeDate} has missing quantity/ratio.")
                    }
                }

                EngineTransactionType.SPLIT -> {
                    val ratio = tx.splitRatioOrAllocationFactor ?: tx.quantity
                    if (ratio != null && ratio > BigDecimal.ZERO && ratio.compareTo(BigDecimal.ONE) != 0) {
                        val preCost = lots.fold(BigDecimal.ZERO) { acc, l ->
                            acc.add(l.remainingQuantity.multiply(l.costPerUnit, BigDecimalMath.CALC_CONTEXT))
                        }
                        for (lot in lots) {
                            if (lot.remainingQuantity > BigDecimal.ZERO) {
                                lot.remainingQuantity = lot.remainingQuantity.multiply(ratio, BigDecimalMath.CALC_CONTEXT)
                                lot.originalQuantity = lot.originalQuantity.multiply(ratio, BigDecimalMath.CALC_CONTEXT)
                                lot.costPerUnit = lot.costPerUnit.divide(ratio, internalScale, RoundingMode.HALF_UP)
                            }
                        }
                        val postCost = lots.fold(BigDecimal.ZERO) { acc, l ->
                            acc.add(l.remainingQuantity.multiply(l.costPerUnit, BigDecimalMath.CALC_CONTEXT))
                        }
                        adjustmentsCost = adjustmentsCost.add(preCost.subtract(postCost, BigDecimalMath.CALC_CONTEXT), BigDecimalMath.CALC_CONTEXT)
                    }
                }

                EngineTransactionType.MERGER -> {
                    val explicitFactor = tx.splitRatioOrAllocationFactor
                    if (explicitFactor != null && explicitFactor > BigDecimal.ZERO) {
                        val preCost = lots.fold(BigDecimal.ZERO) { acc, l ->
                            acc.add(l.remainingQuantity.multiply(l.costPerUnit, BigDecimalMath.CALC_CONTEXT))
                        }
                        if (explicitFactor <= BigDecimal.ONE) {
                            // Demerger cost allocation factor (retains `factor` fraction of cost basis)
                            for (lot in lots) {
                                if (lot.remainingQuantity > BigDecimal.ZERO) {
                                    lot.costPerUnit = lot.costPerUnit.multiply(explicitFactor).setScale(internalScale, RoundingMode.HALF_UP)
                                }
                            }
                            val postCost = lots.fold(BigDecimal.ZERO) { acc, l ->
                                acc.add(l.remainingQuantity.multiply(l.costPerUnit, BigDecimalMath.CALC_CONTEXT))
                            }
                            adjustmentsCost = adjustmentsCost.add(preCost.subtract(postCost, BigDecimalMath.CALC_CONTEXT), BigDecimalMath.CALC_CONTEXT)
                        } else {
                            // Share-swap merger ratio (> 1): adjust share quantity and per-unit cost preserving total basis
                            for (lot in lots) {
                                if (lot.remainingQuantity > BigDecimal.ZERO) {
                                    lot.remainingQuantity = lot.remainingQuantity.multiply(explicitFactor, BigDecimalMath.CALC_CONTEXT)
                                    lot.originalQuantity = lot.originalQuantity.multiply(explicitFactor, BigDecimalMath.CALC_CONTEXT)
                                    lot.costPerUnit = lot.costPerUnit.divide(explicitFactor, internalScale, RoundingMode.HALF_UP)
                                }
                            }
                            val postCost = lots.fold(BigDecimal.ZERO) { acc, l ->
                                acc.add(l.remainingQuantity.multiply(l.costPerUnit, BigDecimalMath.CALC_CONTEXT))
                            }
                            adjustmentsCost = adjustmentsCost.add(preCost.subtract(postCost, BigDecimalMath.CALC_CONTEXT), BigDecimalMath.CALC_CONTEXT)
                        }
                    } else if (tx.quantity != null && tx.quantity > BigDecimal.ZERO) {
                        if (tx.quantity < BigDecimal.ONE) {
                            val preCost = lots.fold(BigDecimal.ZERO) { acc, l ->
                                acc.add(l.remainingQuantity.multiply(l.costPerUnit, BigDecimalMath.CALC_CONTEXT))
                            }
                            for (lot in lots) {
                                if (lot.remainingQuantity > BigDecimal.ZERO) {
                                    lot.costPerUnit = lot.costPerUnit.multiply(tx.quantity).setScale(internalScale, RoundingMode.HALF_UP)
                                }
                            }
                            val postCost = lots.fold(BigDecimal.ZERO) { acc, l ->
                                acc.add(l.remainingQuantity.multiply(l.costPerUnit, BigDecimalMath.CALC_CONTEXT))
                            }
                            adjustmentsCost = adjustmentsCost.add(preCost.subtract(postCost, BigDecimalMath.CALC_CONTEXT), BigDecimalMath.CALC_CONTEXT)
                        } else {
                            val activeQty = lots.fold(BigDecimal.ZERO) { acc, l -> acc.add(l.remainingQuantity) }
                            if (activeQty > BigDecimal.ZERO) {
                                val ratio = tx.quantity.divide(activeQty, internalScale, RoundingMode.HALF_UP)
                                if (ratio > BigDecimal.ZERO) {
                                    for (lot in lots) {
                                        if (lot.remainingQuantity > BigDecimal.ZERO) {
                                            lot.remainingQuantity = lot.remainingQuantity.multiply(ratio, BigDecimalMath.CALC_CONTEXT)
                                            lot.originalQuantity = lot.originalQuantity.multiply(ratio, BigDecimalMath.CALC_CONTEXT)
                                            lot.costPerUnit = lot.costPerUnit.divide(ratio, internalScale, RoundingMode.HALF_UP)
                                        }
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
                        val preCost = activeLots.fold(BigDecimal.ZERO) { acc, l ->
                            acc.add(l.remainingQuantity.multiply(l.costPerUnit, BigDecimalMath.CALC_CONTEXT))
                        }
                        val rocPerUnit = tx.netAmount.divide(activeQty, internalScale, RoundingMode.HALF_UP)
                        var excessGain = BigDecimal.ZERO
                        for (lot in activeLots) {
                            val reduction = minOf(lot.costPerUnit, rocPerUnit)
                            lot.costPerUnit = lot.costPerUnit.subtract(reduction)
                            val overflowPerUnit = rocPerUnit.subtract(reduction)
                            if (overflowPerUnit > BigDecimal.ZERO) {
                                excessGain = excessGain.add(overflowPerUnit.multiply(lot.remainingQuantity, BigDecimalMath.CALC_CONTEXT))
                            }
                        }
                        val postCost = activeLots.fold(BigDecimal.ZERO) { acc, l ->
                            acc.add(l.remainingQuantity.multiply(l.costPerUnit, BigDecimalMath.CALC_CONTEXT))
                        }
                        adjustmentsCost = adjustmentsCost.add(preCost.subtract(postCost, BigDecimalMath.CALC_CONTEXT), BigDecimalMath.CALC_CONTEXT)
                        if (excessGain > BigDecimal.ZERO) {
                            cumulativeRealizedPnL = cumulativeRealizedPnL.add(excessGain, BigDecimalMath.CALC_CONTEXT)
                            if (txFx != null) {
                                cumulativeRealizedPnLBase = cumulativeRealizedPnLBase.add(excessGain.multiply(txFx, BigDecimalMath.CALC_CONTEXT), BigDecimalMath.CALC_CONTEXT)
                            }
                            ltcgRealized = ltcgRealized.add(excessGain, BigDecimalMath.CALC_CONTEXT)
                        }
                    }
                }

                EngineTransactionType.UNIT_DEDUCTION -> {
                    val deductQty = resolveTradeQuantity(tx, internalScale).quantity
                    if (deductQty > BigDecimal.ZERO) {
                        val preQty = lots.fold(BigDecimal.ZERO) { acc, l -> acc.add(l.remainingQuantity) }
                        val preInvested = lots.fold(BigDecimal.ZERO) { acc, l ->
                            acc.add(l.remainingQuantity.multiply(l.costPerUnit, BigDecimalMath.CALC_CONTEXT))
                        }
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
                            val remainingCost = lots.fold(BigDecimal.ZERO) { acc, l ->
                                acc.add(l.remainingQuantity.multiply(l.costPerUnit, BigDecimalMath.CALC_CONTEXT))
                            }
                            if (remainingCost > BigDecimal.ZERO) {
                                val scaleFactor = preInvested.divide(remainingCost, internalScale, RoundingMode.HALF_UP)
                                for (lot in lots) {
                                    if (lot.remainingQuantity > BigDecimal.ZERO) {
                                        lot.costPerUnit = lot.costPerUnit.multiply(scaleFactor).setScale(internalScale, RoundingMode.HALF_UP)
                                    }
                                }
                            }
                        } else if (postQty <= BigDecimal.ZERO && preInvested > BigDecimal.ZERO) {
                            adjustmentsCost = adjustmentsCost.add(preInvested, BigDecimalMath.CALC_CONTEXT)
                        }
                    }
                }

                EngineTransactionType.SELL -> {
                    val qtyResult = resolveTradeQuantity(tx, internalScale)
                    if (qtyResult.isIncomplete) {
                        hasIncompleteTxns = true
                        warnings.add("Missing quantity for SELL on ${tx.tradeDate}; enter quantity or unit price.")
                    }
                    val sellQty = qtyResult.quantity
                    val proceeds = tx.netAmount
                    if (sellQty > BigDecimal.ZERO) {
                        var remainingToSell = sellQty
                        var costOfMatchedShares = BigDecimal.ZERO
                        var costOfMatchedSharesBase = BigDecimal.ZERO
                        val matchedSlices = mutableListOf<SliceMatch>()

                        for (lot in lots) {
                            if (remainingToSell <= BigDecimal.ZERO) break
                            if (lot.remainingQuantity <= BigDecimal.ZERO) continue

                            val matchQty = lot.remainingQuantity.min(remainingToSell)
                            val lotCost = matchQty.multiply(lot.costPerUnit, BigDecimalMath.CALC_CONTEXT)
                            costOfMatchedShares = costOfMatchedShares.add(lotCost, BigDecimalMath.CALC_CONTEXT)
                            val sliceFx = lot.fxRateToBase ?: txFx
                            if (sliceFx != null) {
                                costOfMatchedSharesBase = costOfMatchedSharesBase.add(lotCost.multiply(sliceFx, BigDecimalMath.CALC_CONTEXT), BigDecimalMath.CALC_CONTEXT)
                            }

                            val holdingDays = ChronoUnit.DAYS.between(lot.acquiredDate, tx.tradeDate).coerceAtLeast(0L)
                            matchedSlices.add(
                                SliceMatch(
                                    qty = matchQty,
                                    cost = lotCost,
                                    holdingDays = holdingDays,
                                    buyDate = lot.acquiredDate,
                                    costPerUnit = lot.costPerUnit,
                                    lotFx = sliceFx,
                                ),
                            )

                            lot.remainingQuantity = lot.remainingQuantity.subtract(matchQty)
                            if (lot.remainingQuantity <= dustThreshold) {
                                lot.remainingQuantity = BigDecimal.ZERO
                            }
                            remainingToSell = remainingToSell.subtract(matchQty)
                        }

                        disposalsCost = disposalsCost.add(costOfMatchedShares, BigDecimalMath.CALC_CONTEXT)

                        val matchedQty = sellQty.subtract(remainingToSell).max(BigDecimal.ZERO)
                        val isUnmatched = remainingToSell > dustThreshold
                        if (isUnmatched) {
                            unmatchedSellQuantity = unmatchedSellQuantity.add(remainingToSell)
                            unmatchedSellTxnIds.add(tx.id)
                        } else {
                            remainingToSell = BigDecimal.ZERO
                        }

                        val matchedProceeds = if (matchedQty <= BigDecimal.ZERO) {
                            BigDecimal.ZERO
                        } else if (!isUnmatched) {
                            proceeds
                        } else {
                            proceeds.multiply(matchedQty, BigDecimalMath.CALC_CONTEXT)
                                .divide(sellQty, internalScale, RoundingMode.HALF_UP)
                        }

                        val saleGain = if (matchedQty > BigDecimal.ZERO) {
                            matchedProceeds.subtract(costOfMatchedShares, BigDecimalMath.CALC_CONTEXT)
                        } else {
                            BigDecimal.ZERO
                        }
                        val saleGainBase = if (matchedQty > BigDecimal.ZERO && txFx != null) {
                            matchedProceeds.multiply(txFx, BigDecimalMath.CALC_CONTEXT).subtract(costOfMatchedSharesBase, BigDecimalMath.CALC_CONTEXT)
                        } else {
                            BigDecimal.ZERO
                        }

                        var txStcg = BigDecimal.ZERO
                        var txLtcg = BigDecimal.ZERO
                        var txVdaGain = BigDecimal.ZERO
                        var txVdaTaxable = BigDecimal.ZERO
                        var txTaxableGain = BigDecimal.ZERO
                        var txEstimatedTax = BigDecimal.ZERO
                        var txHasKnownTax = false
                        var txIsProvisional = false
                        var txRuleDesc = cgRule.ruleDescription
                        var txRuleVersion = cgRule.ruleVersion
                        var txThresholdDays = cgRule.longTermThresholdDays
                        var txIsEquity = cgRule.isEquity
                        val realizedSlices = mutableListOf<RealizedLotSlice>()

                        if (matchedQty > BigDecimal.ZERO) {
                            val sellPricePerMatchedUnit = matchedProceeds.divide(matchedQty, internalScale, RoundingMode.HALF_UP)
                            for (slice in matchedSlices) {
                                val sliceProceeds = slice.qty.multiply(sellPricePerMatchedUnit, BigDecimalMath.CALC_CONTEXT)
                                val sliceGain = sliceProceeds.subtract(slice.cost, BigDecimalMath.CALC_CONTEXT)
                                val taxEval = IndianTaxRuleEngine.evaluateSlice(
                                    asset = asset,
                                    buyDate = slice.buyDate,
                                    sellDate = tx.tradeDate,
                                    realizedGain = sliceGain,
                                    resolvedBondType = resolvedBondType,
                                )
                                txRuleDesc = taxEval.ruleDescription
                                txRuleVersion = taxEval.ruleVersion
                                txThresholdDays = taxEval.holdingDaysThreshold
                                txIsEquity = taxEval.isEquity
                                if (taxEval.isProvisional) {
                                    txIsProvisional = true
                                    isProvisional = true
                                }

                                when (taxEval.taxTerm) {
                                    TaxTerm.LONG_TERM -> txLtcg = txLtcg.add(sliceGain, BigDecimalMath.CALC_CONTEXT)
                                    TaxTerm.SHORT_TERM -> txStcg = txStcg.add(sliceGain, BigDecimalMath.CALC_CONTEXT)
                                    TaxTerm.VDA_FLAT_30 -> {
                                        txVdaGain = txVdaGain.add(sliceGain, BigDecimalMath.CALC_CONTEXT)
                                        txVdaTaxable = txVdaTaxable.add(taxEval.taxableGain, BigDecimalMath.CALC_CONTEXT)
                                    }
                                    TaxTerm.EXEMPT, TaxTerm.UNKNOWN -> Unit
                                }
                                txTaxableGain = txTaxableGain.add(taxEval.taxableGain, BigDecimalMath.CALC_CONTEXT)
                                taxEval.estimatedTax?.let { taxAmt ->
                                    txEstimatedTax = txEstimatedTax.add(taxAmt, BigDecimalMath.CALC_CONTEXT)
                                    txHasKnownTax = true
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
                                        taxTerm = taxEval.taxTerm,
                                        taxableGain = taxEval.taxableGain.setScale(2, RoundingMode.HALF_UP),
                                        estimatedTax = taxEval.estimatedTax?.setScale(2, RoundingMode.HALF_UP),
                                        taxRuleVersion = taxEval.ruleVersion,
                                        isProvisionalTax = taxEval.isProvisional,
                                    ),
                                )
                            }
                        }

                        cumulativeRealizedPnL = cumulativeRealizedPnL.add(saleGain, BigDecimalMath.CALC_CONTEXT)
                        cumulativeRealizedPnLBase = cumulativeRealizedPnLBase.add(saleGainBase, BigDecimalMath.CALC_CONTEXT)
                        stcgRealized = stcgRealized.add(txStcg, BigDecimalMath.CALC_CONTEXT)
                        ltcgRealized = ltcgRealized.add(txLtcg, BigDecimalMath.CALC_CONTEXT)
                        vdaRealized = vdaRealized.add(txVdaGain, BigDecimalMath.CALC_CONTEXT)
                        vdaTaxableGain = vdaTaxableGain.add(txVdaTaxable, BigDecimalMath.CALC_CONTEXT)
                        if (txHasKnownTax) {
                            totalEstimatedTax = totalEstimatedTax.add(txEstimatedTax, BigDecimalMath.CALC_CONTEXT)
                            anyEstimatedTaxKnown = true
                        }

                        gainsMap[tx.id] = TransactionGainDetail(
                            transactionId = tx.id,
                            realizedGain = saleGain.setScale(2, RoundingMode.HALF_UP),
                            matchedCostBasis = costOfMatchedShares.setScale(2, RoundingMode.HALF_UP),
                            unmatchedQuantity = remainingToSell,
                            hasUnknownCostBasis = isUnmatched,
                            stcgGain = txStcg.setScale(2, RoundingMode.HALF_UP),
                            ltcgGain = txLtcg.setScale(2, RoundingMode.HALF_UP),
                            lotSlices = realizedSlices,
                            holdingThresholdDays = txThresholdDays,
                            isEquityAsset = txIsEquity,
                            taxRuleDescription = txRuleDesc,
                            taxableGain = txTaxableGain.setScale(2, RoundingMode.HALF_UP),
                            estimatedTax = if (txHasKnownTax) txEstimatedTax.setScale(2, RoundingMode.HALF_UP) else null,
                            vdaGain = txVdaGain.setScale(2, RoundingMode.HALF_UP),
                            vdaTaxableGain = txVdaTaxable.setScale(2, RoundingMode.HALF_UP),
                            isProvisionalTax = txIsProvisional,
                            taxRuleVersion = txRuleVersion,
                        )
                    }
                }

                EngineTransactionType.TRANSFER_OUT -> {
                    // Custody/account transfers consume lots FIFO without fabricating realized capital gains/losses
                    // and emit exact migrated lot slices preserving original acquisition date, cost basis, and lot identity.
                    val transferQty = resolveTradeQuantity(tx, internalScale).quantity
                    if (transferQty > BigDecimal.ZERO) {
                        var rem = transferQty
                        var transferredCost = BigDecimal.ZERO
                        val migratedSlices = mutableListOf<TransferredLotSlice>()

                        // Prefer lots from tx.accountId if available; fall back to FIFO across asset lots
                        val accountOrderedLots = lots.filter { it.remainingQuantity > BigDecimal.ZERO && it.accountId == tx.accountId } +
                            lots.filter { it.remainingQuantity > BigDecimal.ZERO && it.accountId != tx.accountId }

                        for (lot in accountOrderedLots) {
                            if (rem <= BigDecimal.ZERO) break
                            if (lot.remainingQuantity <= BigDecimal.ZERO) continue
                            val match = lot.remainingQuantity.min(rem)
                            transferredCost = transferredCost.add(match.multiply(lot.costPerUnit, BigDecimalMath.CALC_CONTEXT), BigDecimalMath.CALC_CONTEXT)
                            val migratedId = if (match.compareTo(lot.remainingQuantity) == 0 && match.compareTo(lot.originalQuantity) == 0) {
                                lot.id
                            } else {
                                "${lot.id}_tr_${tx.id.take(8)}"
                            }
                            migratedSlices.add(
                                TransferredLotSlice(
                                    lotId = migratedId,
                                    acquiredDate = lot.acquiredDate,
                                    originalQuantity = if (match.compareTo(lot.originalQuantity) == 0) lot.originalQuantity else match,
                                    quantity = match,
                                    costPerUnit = lot.costPerUnit,
                                    sourceTransactionId = lot.sourceTransactionId,
                                    lockedUntilDate = lot.lockedUntilDate,
                                    fxRateToBase = lot.fxRateToBase ?: txFx,
                                ),
                            )
                            lot.remainingQuantity = lot.remainingQuantity.subtract(match)
                            if (lot.remainingQuantity <= dustThreshold) lot.remainingQuantity = BigDecimal.ZERO
                            rem = rem.subtract(match)
                        }

                        transfersOutCost = transfersOutCost.add(transferredCost, BigDecimalMath.CALC_CONTEXT)

                        if (migratedSlices.isNotEmpty()) {
                            transferredOutLotsByTxnId[tx.id] = migratedSlices
                            val linkKey = tx.transferLinkId?.takeIf(String::isNotBlank)
                            if (linkKey != null) {
                                transferredOutLotsByLinkId[linkKey] = migratedSlices
                                pendingTransfersByLinkId.getOrPut(linkKey) { mutableListOf() }.addAll(migratedSlices)
                            } else {
                                pendingIntraAssetTransfers.addAll(migratedSlices)
                            }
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
                    cashIncome = cashIncome.add(tx.netAmount, BigDecimalMath.CALC_CONTEXT)
                }

                EngineTransactionType.FEE,
                EngineTransactionType.TAX,
                EngineTransactionType.CHARGE,
                -> {
                    totalCharges = totalCharges.add(tx.netAmount, BigDecimalMath.CALC_CONTEXT)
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

        // Keep full internal precision before presentation rounding
        val rawFinalInvested = activeLots.fold(BigDecimal.ZERO) { acc, lot ->
            acc.add(lot.remainingQuantity.multiply(lot.costPerUnit, BigDecimalMath.CALC_CONTEXT), BigDecimalMath.CALC_CONTEXT)
        }.add(untrackedCostBasis, BigDecimalMath.CALC_CONTEXT)
        val finalInvested = rawFinalInvested.setScale(2, RoundingMode.HALF_UP)

        val avgCostScale = if (isCrypto) 12 else 4
        val averageCost = if (finalQuantity > BigDecimal.ZERO) {
            rawFinalInvested.divide(finalQuantity, avgCostScale, RoundingMode.HALF_UP)
        } else {
            BigDecimal.ZERO
        }

        val finalRealizedPnL = cumulativeRealizedPnL.setScale(2, RoundingMode.HALF_UP)

        val sgbParams = asset.parameters as? AssetParameters.SovereignGoldBond
        val isSgbMatured = asset.assetClass == EngineAssetClass.SGB &&
            sgbParams?.maturityDate != null &&
            !asOfDate.isBefore(sgbParams.maturityDate)

        val status = when {
            isSgbMatured && finalQuantity > BigDecimal.ZERO -> EngineAssetStatus.MATURED
            finalQuantity > BigDecimal.ZERO || untrackedCostBasis > BigDecimal.ZERO -> EngineAssetStatus.ACTIVE
            relevantTxns.isNotEmpty() -> EngineAssetStatus.SOLD
            else -> EngineAssetStatus.CLOSED
        }

        if (unmatchedSellQuantity > BigDecimal.ZERO) {
            warnings.add("Missing buy lots for ${unmatchedSellQuantity.stripTrailingZeros().toPlainString()} sold units.")
        }
        if (resolvedBondType == FixedIncomeInstrumentType.UNKNOWN) {
            isProvisional = true
            warnings.add("Bond type is unclassified; valuations and tax rules are provisional.")
        }

        val latestValuation = StrategySupport.resolveLatestValuation(valuations, asOfDate)
        val latestTxnValuation = relevantTxns.lastOrNull { it.type == EngineTransactionType.VALUATION }
        val resolvedPriceAndSource = resolveEffectiveMarketPrice(
            asset = asset,
            finalQuantity = finalQuantity,
            latestValuation = latestValuation,
            latestTxnValuation = latestTxnValuation,
            marketQuote = validatedQuote,
            activeLots = activeLots,
            asOfDate = asOfDate,
            internalScale = internalScale,
        )

        val effectiveUnitPrice = resolvedPriceAndSource.unitPrice
        val valuationMethod = resolvedPriceAndSource.method
        val hasPrice = effectiveUnitPrice != null && finalQuantity > BigDecimal.ZERO

        val rawCurrentValue = when {
            finalQuantity <= BigDecimal.ZERO && untrackedCostBasis > BigDecimal.ZERO -> untrackedCostBasis
            finalQuantity <= BigDecimal.ZERO -> BigDecimal.ZERO
            hasPrice -> finalQuantity.multiply(effectiveUnitPrice!!, BigDecimalMath.CALC_CONTEXT).add(untrackedCostBasis, BigDecimalMath.CALC_CONTEXT)
            else -> rawFinalInvested
        }
        val currentValue = rawCurrentValue.setScale(2, RoundingMode.HALF_UP)

        // Compute exact lot-weighted historical FX & base-currency cost basis from active lots
        var lotBaseInvested = BigDecimal.ZERO
        var lotNativeInvestedWithFx = BigDecimal.ZERO
        for (lot in activeLots) {
            val lotNativeCost = lot.remainingQuantity.multiply(lot.costPerUnit, BigDecimalMath.CALC_CONTEXT)
            val lotFx = lot.fxRateToBase ?: effectiveFx
            if (lotFx != null && lotNativeCost > BigDecimal.ZERO) {
                lotNativeInvestedWithFx = lotNativeInvestedWithFx.add(lotNativeCost, BigDecimalMath.CALC_CONTEXT)
                lotBaseInvested = lotBaseInvested.add(lotNativeCost.multiply(lotFx, BigDecimalMath.CALC_CONTEXT), BigDecimalMath.CALC_CONTEXT)
            }
        }
        val historicalFx = if (lotNativeInvestedWithFx > BigDecimal.ZERO && lotBaseInvested > BigDecimal.ZERO) {
            lotBaseInvested.divide(lotNativeInvestedWithFx, BigDecimalMath.CALC_CONTEXT)
        } else {
            StrategySupport.computeWeightedHistoricalFxRate(
                transactions = relevantTxns,
                baseCurrency = context.baseCurrency,
                historicalFxRates = context.historicalFxRates,
                fallbackRate = effectiveFx,
                warnings = warnings,
            )
        }

        val totalInvestedBase = when {
            lotNativeInvestedWithFx > BigDecimal.ZERO && lotBaseInvested > BigDecimal.ZERO ->
                lotBaseInvested.setScale(2, RoundingMode.HALF_UP)
            historicalFx != null ->
                rawFinalInvested.multiply(historicalFx, BigDecimalMath.CALC_CONTEXT).setScale(2, RoundingMode.HALF_UP)
            else -> BigDecimal.ZERO
        }
        val currentValueBase = if (effectiveFx != null) {
            rawCurrentValue.multiply(effectiveFx, BigDecimalMath.CALC_CONTEXT).setScale(2, RoundingMode.HALF_UP)
        } else {
            BigDecimal.ZERO
        }

        val unrealizedPnL = if (hasPrice) rawCurrentValue.subtract(rawFinalInvested, BigDecimalMath.CALC_CONTEXT).setScale(2, RoundingMode.HALF_UP) else null
        val unrealizedPnLBase = if (hasPrice && effectiveFx != null && !fxResolution.isFxUnresolved && historicalFx != null) {
            val rawMarketBase = rawCurrentValue.multiply(effectiveFx, BigDecimalMath.CALC_CONTEXT)
            val rawCostBase = if (lotNativeInvestedWithFx > BigDecimal.ZERO) lotBaseInvested else rawFinalInvested.multiply(historicalFx, BigDecimalMath.CALC_CONTEXT)
            rawMarketBase.subtract(rawCostBase, BigDecimalMath.CALC_CONTEXT).setScale(2, RoundingMode.HALF_UP)
        } else null

        val unrealizedPct = if (unrealizedPnL != null && rawFinalInvested > BigDecimal.ZERO) {
            BigDecimalMath.ratioPercent(rawCurrentValue.subtract(rawFinalInvested, BigDecimalMath.CALC_CONTEXT), rawFinalInvested)
        } else {
            null
        }

        val prevClose = validatedQuote?.previousClosePrice ?: latestValuation?.previousClosePrice ?: asset.previousClosePrice
        val (dayChangeNative, dayChangeBase, dayChangePct) = if (hasPrice) {
            StrategySupport.computeDayChange(
                quantity = finalQuantity,
                effectivePrice = effectiveUnitPrice,
                previousClosePrice = prevClose,
                fxRateToBase = effectiveFx,
                previousFxRateToBase = validatedQuote?.previousFxRateToBase,
            )
        } else {
            Triple(null, null, null)
        }

        val fxDecomp = if (hasPrice && effectiveFx != null && historicalFx != null) {
            StrategySupport.decomposeFxReturn(
                totalInvestedNative = rawFinalInvested,
                currentValueNative = rawCurrentValue,
                historicalFxRate = historicalFx,
                currentFxRate = effectiveFx,
            )
        } else {
            null
        }

        val totalIncomeRaw = cashIncome.add(capitalizedIncome, BigDecimalMath.CALC_CONTEXT)
        val totalIncomeScaled = totalIncomeRaw.setScale(2, RoundingMode.HALF_UP)
        val totalChargesScaled = totalCharges.setScale(2, RoundingMode.HALF_UP)
        val cashIncomeScaled = cashIncome.setScale(2, RoundingMode.HALF_UP)
        val capitalizedIncomeScaled = capitalizedIncome.setScale(2, RoundingMode.HALF_UP)

        val netTotalReturnRaw = (if (hasPrice) rawCurrentValue.subtract(rawFinalInvested, BigDecimalMath.CALC_CONTEXT) else BigDecimal.ZERO)
            .add(cumulativeRealizedPnL, BigDecimalMath.CALC_CONTEXT)
            .add(totalIncomeRaw, BigDecimalMath.CALC_CONTEXT)
            .subtract(totalCharges, BigDecimalMath.CALC_CONTEXT)
        val netTotalReturn = netTotalReturnRaw.setScale(2, RoundingMode.HALF_UP)

        val fxOrZero = effectiveFx ?: BigDecimal.ZERO
        val netTotalReturnBase = if (effectiveFx != null) {
            (if (hasPrice && unrealizedPnLBase != null) {
                val rawMarketBase = rawCurrentValue.multiply(effectiveFx, BigDecimalMath.CALC_CONTEXT)
                val rawCostBase = if (lotNativeInvestedWithFx > BigDecimal.ZERO) lotBaseInvested else rawFinalInvested.multiply(historicalFx ?: effectiveFx, BigDecimalMath.CALC_CONTEXT)
                rawMarketBase.subtract(rawCostBase, BigDecimalMath.CALC_CONTEXT)
            } else BigDecimal.ZERO)
                .add(cumulativeRealizedPnLBase, BigDecimalMath.CALC_CONTEXT)
                .add(totalIncomeRaw.multiply(effectiveFx, BigDecimalMath.CALC_CONTEXT), BigDecimalMath.CALC_CONTEXT)
                .subtract(totalCharges.multiply(effectiveFx, BigDecimalMath.CALC_CONTEXT), BigDecimalMath.CALC_CONTEXT)
                .setScale(2, RoundingMode.HALF_UP)
        } else {
            BigDecimal.ZERO
        }

        val totalCapitalCommitted = relevantTxns
            .filter {
                it.type == EngineTransactionType.BUY ||
                    (it.type == EngineTransactionType.TRANSFER_IN && !it.isSelfTransfer)
            }
            .fold(BigDecimal.ZERO) { acc, tx -> acc.add(tx.netAmount) }
        val netTotalReturnPct = if (totalCapitalCommitted > BigDecimal.ZERO) {
            BigDecimalMath.ratioPercent(netTotalReturnRaw, totalCapitalCommitted)
        } else {
            null
        }

        val analytics = StrategySupport.computeXirrAndCagr(
            transactions = relevantTxns,
            totalInvestedNative = rawFinalInvested,
            terminalValueNative = rawCurrentValue,
            asOfDate = asOfDate,
            skipAnalytics = !context.includeAnalytics,
        )

        val earliestBuyDate = relevantTxns
            .filter { it.type == EngineTransactionType.BUY || it.type == EngineTransactionType.TRANSFER_IN }
            .minOfOrNull { it.originalAcquisitionDate ?: it.tradeDate }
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
            priceDate = validatedQuote?.priceDate ?: latestValuation?.valuationDate,
            asOfDate = asOfDate,
        )

        val expectedClosingCost = purchasesCost
            .add(transfersInCost, BigDecimalMath.CALC_CONTEXT)
            .subtract(adjustmentsCost, BigDecimalMath.CALC_CONTEXT)
            .subtract(disposalsCost, BigDecimalMath.CALC_CONTEXT)
            .subtract(transfersOutCost, BigDecimalMath.CALC_CONTEXT)
        val discrepancy = rawFinalInvested.subtract(expectedClosingCost, BigDecimalMath.CALC_CONTEXT)
        val reconciliation = CostBasisReconciliation(
            openingCost = BigDecimal.ZERO.setScale(2),
            purchasesCost = purchasesCost.setScale(2, RoundingMode.HALF_UP),
            transfersInCost = transfersInCost.setScale(2, RoundingMode.HALF_UP),
            adjustmentsCost = adjustmentsCost.setScale(2, RoundingMode.HALF_UP),
            disposalsCost = disposalsCost.setScale(2, RoundingMode.HALF_UP),
            transfersOutCost = transfersOutCost.setScale(2, RoundingMode.HALF_UP),
            closingCost = finalInvested,
            expectedClosingCost = expectedClosingCost.setScale(2, RoundingMode.HALF_UP),
            discrepancy = discrepancy.setScale(4, RoundingMode.HALF_UP),
            isReconciled = discrepancy.abs() <= BigDecimal("0.05"),
        )

        return AssetValuationSummary(
            assetId = asset.id,
            assetClass = asset.assetClass,
            valuationMethod = valuationMethod,
            isLiability = false,
            currency = asset.currency,
            fxRateToBase = fxOrZero,
            totalQuantity = finalQuantity,
            totalInvested = finalInvested,
            totalInvestedBase = totalInvestedBase,
            averageCost = averageCost,
            currentUnitPrice = effectiveUnitPrice,
            currentValue = currentValue,
            currentValueBase = currentValueBase,
            hasMarketOrAppraisedValue = (hasPrice || finalQuantity <= BigDecimal.ZERO) && !fxResolution.isFxUnresolved,
            unrealizedPnL = unrealizedPnL,
            unrealizedPnLBase = unrealizedPnLBase,
            unrealizedPnLPercent = unrealizedPct,
            dayChangeAmount = dayChangeNative,
            dayChangeAmountBase = dayChangeBase,
            dayChangePercent = dayChangePct,
            realizedPnL = finalRealizedPnL,
            realizedPnLBase = if (effectiveFx != null) cumulativeRealizedPnLBase.setScale(2, RoundingMode.HALF_UP) else BigDecimal.ZERO,
            totalIncome = totalIncomeScaled,
            totalIncomeBase = if (effectiveFx != null) totalIncomeRaw.multiply(effectiveFx, BigDecimalMath.CALC_CONTEXT).setScale(2, RoundingMode.HALF_UP) else BigDecimal.ZERO,
            totalCharges = totalChargesScaled,
            totalChargesBase = if (effectiveFx != null) totalCharges.multiply(effectiveFx, BigDecimalMath.CALC_CONTEXT).setScale(2, RoundingMode.HALF_UP) else BigDecimal.ZERO,
            netTotalReturn = netTotalReturn,
            netTotalReturnBase = netTotalReturnBase,
            netTotalReturnPercent = netTotalReturnPct,
            xirrPercent = analytics.xirrPercent,
            cagrPercent = analytics.cagrPercent,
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
            hasUnknownCostBasis = unmatchedSellQuantity > BigDecimal.ZERO || unlinkedTransferInQuantity > BigDecimal.ZERO,
            warnings = warnings.distinct(),
            isFxUnresolved = fxResolution.isFxUnresolved,
            isProvisional = isProvisional || hasIncompleteTxns || unlinkedTransferInQuantity > BigDecimal.ZERO,
            hasIncompleteTransactions = hasIncompleteTxns,
            cashIncome = cashIncomeScaled,
            cashIncomeBase = if (effectiveFx != null) cashIncome.multiply(effectiveFx, BigDecimalMath.CALC_CONTEXT).setScale(2, RoundingMode.HALF_UP) else BigDecimal.ZERO,
            capitalizedIncome = capitalizedIncomeScaled,
            capitalizedIncomeBase = if (effectiveFx != null) capitalizedIncome.multiply(effectiveFx, BigDecimalMath.CALC_CONTEXT).setScale(2, RoundingMode.HALF_UP) else BigDecimal.ZERO,
            accruedIncome = sgbAccruedInterest,
            accruedIncomeBase = if (effectiveFx != null) sgbAccruedInterest.multiply(effectiveFx, BigDecimalMath.CALC_CONTEXT).setScale(2, RoundingMode.HALF_UP) else BigDecimal.ZERO,
            vdaRealized = vdaRealized.setScale(2, RoundingMode.HALF_UP),
            vdaTaxableGain = vdaTaxableGain.setScale(2, RoundingMode.HALF_UP),
            estimatedTax = if (anyEstimatedTaxKnown) totalEstimatedTax.setScale(2, RoundingMode.HALF_UP) else null,
            xirrStatus = analytics.xirrStatus,
            transferredOutLotsByTxnId = transferredOutLotsByTxnId,
            transferredOutLotsByLinkId = transferredOutLotsByLinkId,
            unlinkedTransferInQuantity = unlinkedTransferInQuantity,
            unlinkedTransferInTransactionIds = unlinkedTransferInTxnIds,
            reconciliation = reconciliation,
        )
    }

    private fun consumeMatchingIntraAssetTransfers(
        pendingQueue: MutableList<TransferredLotSlice>,
        requestedQty: BigDecimal,
        dustThreshold: BigDecimal,
    ): List<TransferredLotSlice> {
        if (pendingQueue.isEmpty() || requestedQty <= BigDecimal.ZERO) return emptyList()
        val consumed = mutableListOf<TransferredLotSlice>()
        var rem = requestedQty
        val iter = pendingQueue.listIterator()
        while (iter.hasNext() && rem > dustThreshold) {
            val slice = iter.next()
            if (slice.quantity <= BigDecimal.ZERO) {
                iter.remove()
                continue
            }
            val take = slice.quantity.min(rem)
            consumed.add(
                slice.copy(
                    quantity = take,
                    originalQuantity = if (take.compareTo(slice.quantity) == 0) slice.originalQuantity else take,
                ),
            )
            val leftover = slice.quantity.subtract(take)
            if (leftover <= dustThreshold) {
                iter.remove()
            } else {
                iter.set(slice.copy(quantity = leftover))
            }
            rem = rem.subtract(take)
        }
        return consumed
    }

    private fun evaluateSnapshotWithoutTransactions(
        asset: EngineAsset,
        valuations: List<EngineValuationPoint>,
        marketQuote: MarketQuote?,
        asOfDate: LocalDate,
        effectiveFx: BigDecimal?,
        isFxUnresolved: Boolean,
        isProvisional: Boolean,
        warnings: List<String>,
    ): AssetValuationSummary {
        val qty = asset.totalQuantity
        val invested = asset.totalInvested.setScale(2, RoundingMode.HALF_UP)
        val latestValuation = StrategySupport.resolveLatestValuation(valuations, asOfDate)
        val resolved = resolveEffectiveMarketPrice(asset, qty, latestValuation, null, marketQuote)
        val effectivePrice = resolved.unitPrice
        val hasPrice = effectivePrice != null && qty > BigDecimal.ZERO
        val rawCurrentValue = when {
            qty <= BigDecimal.ZERO -> BigDecimal.ZERO
            hasPrice -> qty.multiply(effectivePrice!!, BigDecimalMath.CALC_CONTEXT)
            else -> asset.totalInvested
        }
        val currentValue = rawCurrentValue.setScale(2, RoundingMode.HALF_UP)
        val unrealized = if (hasPrice) rawCurrentValue.subtract(asset.totalInvested, BigDecimalMath.CALC_CONTEXT).setScale(2, RoundingMode.HALF_UP) else null
        val unrealizedPct = if (unrealized != null && asset.totalInvested > BigDecimal.ZERO) {
            BigDecimalMath.ratioPercent(rawCurrentValue.subtract(asset.totalInvested, BigDecimalMath.CALC_CONTEXT), asset.totalInvested)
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

        val currentBase = if (effectiveFx != null) rawCurrentValue.multiply(effectiveFx, BigDecimalMath.CALC_CONTEXT).setScale(2, RoundingMode.HALF_UP) else BigDecimal.ZERO
        val investedBase = if (effectiveFx != null) asset.totalInvested.multiply(effectiveFx, BigDecimalMath.CALC_CONTEXT).setScale(2, RoundingMode.HALF_UP) else BigDecimal.ZERO
        val unrealizedBase = if (unrealized != null && effectiveFx != null) {
            rawCurrentValue.subtract(asset.totalInvested, BigDecimalMath.CALC_CONTEXT).multiply(effectiveFx, BigDecimalMath.CALC_CONTEXT).setScale(2, RoundingMode.HALF_UP)
        } else null
        val netReturn = (unrealized ?: BigDecimal.ZERO).add(asset.realizedPnL).setScale(2, RoundingMode.HALF_UP)
        val netReturnBase = if (effectiveFx != null) {
            netReturn.multiply(effectiveFx, BigDecimalMath.CALC_CONTEXT).setScale(2, RoundingMode.HALF_UP)
        } else BigDecimal.ZERO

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
            fxRateToBase = effectiveFx ?: BigDecimal.ZERO,
            totalQuantity = qty,
            totalInvested = invested,
            totalInvestedBase = investedBase,
            averageCost = asset.averageCost,
            currentUnitPrice = effectivePrice,
            currentValue = currentValue,
            currentValueBase = currentBase,
            hasMarketOrAppraisedValue = (hasPrice || qty <= BigDecimal.ZERO) && !isFxUnresolved,
            unrealizedPnL = unrealized,
            unrealizedPnLBase = unrealizedBase,
            unrealizedPnLPercent = unrealizedPct,
            dayChangeAmount = dayNative,
            dayChangeAmountBase = dayBase,
            dayChangePercent = dayPct,
            realizedPnL = asset.realizedPnL.setScale(2, RoundingMode.HALF_UP),
            realizedPnLBase = if (effectiveFx != null) asset.realizedPnL.multiply(effectiveFx, BigDecimalMath.CALC_CONTEXT).setScale(2, RoundingMode.HALF_UP) else BigDecimal.ZERO,
            totalIncome = BigDecimal.ZERO,
            totalIncomeBase = BigDecimal.ZERO,
            totalCharges = BigDecimal.ZERO,
            totalChargesBase = BigDecimal.ZERO,
            netTotalReturn = netReturn,
            netTotalReturnBase = netReturnBase,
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
            warnings = warnings.distinct(),
            isFxUnresolved = isFxUnresolved,
            isProvisional = isProvisional,
        )
    }

    private fun evaluateEmptyRelevantTransactions(
        asset: EngineAsset,
        effectiveFx: BigDecimal?,
        isFxUnresolved: Boolean,
        isProvisional: Boolean,
        warnings: List<String>,
    ): AssetValuationSummary = AssetValuationSummary(
        assetId = asset.id,
        assetClass = asset.assetClass,
        valuationMethod = ValuationMethod.COST_BASIS_FALLBACK,
        isLiability = false,
        currency = asset.currency,
        fxRateToBase = effectiveFx ?: BigDecimal.ZERO,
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
        warnings = warnings.distinct(),
        isFxUnresolved = isFxUnresolved,
        isProvisional = isProvisional,
    )

    private data class SliceMatch(
        val qty: BigDecimal,
        val cost: BigDecimal,
        val holdingDays: Long,
        val buyDate: LocalDate,
        val costPerUnit: BigDecimal,
        val lotFx: BigDecimal?,
    )

    private data class ResolvedPrice(
        val unitPrice: BigDecimal?,
        val method: ValuationMethod,
        val source: String?,
        val updatedAt: Long?,
    )

    private data class QuantityResolution(
        val quantity: BigDecimal,
        val isIncomplete: Boolean = false,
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
                    lv.totalValue.divide(finalQuantity, internalScale, RoundingMode.HALF_UP)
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
                    latestTxnValuation.netAmount.divide(finalQuantity, internalScale, RoundingMode.HALF_UP)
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
                val principal = lot.remainingQuantity.multiply(lot.costPerUnit, BigDecimalMath.CALC_CONTEXT)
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
        var lastCouponDate = issueDate
        while (!lastCouponDate.plusMonths(6).isAfter(effectiveDate)) {
            lastCouponDate = lastCouponDate.plusMonths(6)
        }
        val daysSinceCoupon = ChronoUnit.DAYS.between(lastCouponDate, effectiveDate).coerceAtLeast(0L)
        val nominalPrincipal = quantityGrams.multiply(issuePrice, BigDecimalMath.CALC_CONTEXT)
        val annualRate = (sgbParams?.couponRatePct ?: BigDecimal("2.5")).divide(BigDecimalMath.HUNDRED, BigDecimalMath.CALC_CONTEXT)
        return nominalPrincipal
            .multiply(annualRate, BigDecimalMath.CALC_CONTEXT)
            .multiply(BigDecimal.valueOf(daysSinceCoupon), BigDecimalMath.CALC_CONTEXT)
            .divide(BigDecimalMath.DAYS_IN_YEAR, 2, RoundingMode.HALF_UP)
    }

    /**
     * Derives missing quantities from GROSS amount (accounting for fees and taxes separately),
     * NEVER from netAmount when fees/taxes exist, and NEVER silently fabricates quantity=1.
     */
    private fun resolveTradeQuantity(tx: EngineTransaction, internalScale: Int): QuantityResolution {
        tx.quantity?.takeIf { it > BigDecimal.ZERO }?.let { return QuantityResolution(it) }
        val unitPrice = tx.unitPrice?.takeIf { it > BigDecimal.ZERO }
            ?: return QuantityResolution(BigDecimal.ZERO, isIncomplete = tx.netAmount > BigDecimal.ZERO || tx.grossAmount > BigDecimal.ZERO)

        val charges = tx.fees.add(tx.taxes)
        val effectiveGross = when {
            tx.grossAmount > BigDecimal.ZERO && (charges.compareTo(BigDecimal.ZERO) == 0 || tx.grossAmount.compareTo(tx.netAmount) != 0) ->
                tx.grossAmount
            tx.netAmount > BigDecimal.ZERO -> when (tx.type) {
                EngineTransactionType.SELL, EngineTransactionType.TRANSFER_OUT ->
                    tx.netAmount.add(charges)
                else ->
                    tx.netAmount.subtract(charges).max(BigDecimal.ZERO)
            }
            else -> BigDecimal.ZERO
        }
        return if (effectiveGross > BigDecimal.ZERO) {
            QuantityResolution(effectiveGross.divide(unitPrice, internalScale, RoundingMode.HALF_UP))
        } else {
            QuantityResolution(BigDecimal.ZERO, isIncomplete = true)
        }
    }

    private fun resolveBuyTotalCost(tx: EngineTransaction): BigDecimal {
        if (tx.netAmount > BigDecimal.ZERO) return tx.netAmount
        if (tx.grossAmount > BigDecimal.ZERO) return tx.grossAmount.add(tx.fees).add(tx.taxes)
        return BigDecimal.ZERO
    }

    private fun intraDayPriority(type: EngineTransactionType): Int = when (type) {
        EngineTransactionType.SPLIT,
        EngineTransactionType.MERGER,
        -> 0
        EngineTransactionType.BUY,
        EngineTransactionType.TRANSFER_IN,
        EngineTransactionType.REINVESTMENT,
        EngineTransactionType.BONUS,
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
