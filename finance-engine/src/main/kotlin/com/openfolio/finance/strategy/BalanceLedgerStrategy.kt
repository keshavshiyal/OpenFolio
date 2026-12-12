package com.openfolio.finance.strategy

import com.openfolio.finance.math.BigDecimalMath
import com.openfolio.finance.model.AssetValuationSummary
import com.openfolio.finance.model.EngineAsset
import com.openfolio.finance.model.EngineAssetClass
import com.openfolio.finance.model.EngineAssetStatus
import com.openfolio.finance.model.EngineTransaction
import com.openfolio.finance.model.EngineTransactionType
import com.openfolio.finance.model.EngineValuationPoint
import com.openfolio.finance.model.MarketQuote
import com.openfolio.finance.model.ValuationMethod
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate

/**
 * Running balance-ledger strategy for CASH (bank accounts / wallets) and CREDIT_CARD (revolving credit).
 * For CASH: Interest & dividends increase balance directly; withdrawals reduce balance without bogus FIFO P&L.
 * For foreign currency CASH: Tracks weighted FX cost basis to decompose FX gain/loss.
 */
class BalanceLedgerStrategy : AssetCalculationStrategy {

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
            baseCurrency = "INR",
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
            baseCurrency = "INR",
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
        val warnings = mutableListOf<String>()
        val fxResolution = StrategySupport.resolveFxAndValidateQuote(
            asset = asset,
            marketQuote = marketQuote,
            asOfDate = asOfDate,
            context = context,
            warnings = warnings,
        )
        val isFxUnresolved = fxResolution.isFxUnresolved
        val effectiveFx = fxResolution.effectiveFx ?: BigDecimal.ZERO

        val isCreditCard = asset.assetClass == EngineAssetClass.CREDIT_CARD
        val relevantTxns = transactions
            .filter { !it.tradeDate.isAfter(asOfDate) }
            .sortedWith(compareBy<EngineTransaction> { it.tradeDate }.thenBy { it.createdAt }.thenBy { it.id })

        var balance = if (relevantTxns.isEmpty()) asset.totalQuantity.max(asset.totalInvested) else BigDecimal.ZERO
        var totalInterestOrIncome = BigDecimal.ZERO
        var totalCharges = BigDecimal.ZERO

        for (tx in relevantTxns) {
            if (isCreditCard) {
                when (tx.type) {
                    EngineTransactionType.BUY,
                    EngineTransactionType.TRANSFER_IN,
                    EngineTransactionType.INTEREST,
                    EngineTransactionType.FEE,
                    EngineTransactionType.TAX,
                    EngineTransactionType.CHARGE,
                    -> {
                        balance = balance.add(tx.netAmount)
                        if (tx.type in setOf(EngineTransactionType.FEE, EngineTransactionType.TAX, EngineTransactionType.CHARGE, EngineTransactionType.INTEREST)) {
                            totalCharges = totalCharges.add(tx.netAmount)
                        }
                    }
                    EngineTransactionType.REPAYMENT,
                    EngineTransactionType.SELL,
                    EngineTransactionType.TRANSFER_OUT,
                    -> {
                        balance = balance.subtract(tx.netAmount)
                    }
                    EngineTransactionType.VALUATION -> {
                        balance = tx.netAmount
                    }
                    else -> Unit
                }
            } else {
                when (tx.type) {
                    EngineTransactionType.BUY,
                    EngineTransactionType.TRANSFER_IN,
                    EngineTransactionType.DIVIDEND,
                    EngineTransactionType.INTEREST,
                    EngineTransactionType.REINVESTMENT,
                    -> {
                        balance = balance.add(tx.netAmount)
                        if (tx.type == EngineTransactionType.INTEREST || tx.type == EngineTransactionType.DIVIDEND) {
                            totalInterestOrIncome = totalInterestOrIncome.add(tx.netAmount)
                        }
                    }
                    EngineTransactionType.SELL,
                    EngineTransactionType.TRANSFER_OUT,
                    EngineTransactionType.FEE,
                    EngineTransactionType.TAX,
                    EngineTransactionType.CHARGE,
                    -> {
                        balance = balance.subtract(tx.netAmount)
                        if (tx.type in setOf(EngineTransactionType.FEE, EngineTransactionType.TAX, EngineTransactionType.CHARGE)) {
                            totalCharges = totalCharges.add(tx.netAmount)
                        }
                    }
                    EngineTransactionType.VALUATION -> {
                        balance = tx.netAmount
                    }
                    else -> Unit
                }
            }
        }

        val latestVal = StrategySupport.resolveLatestValuation(valuations, asOfDate)
        val lastTxnDate = relevantTxns.lastOrNull()?.tradeDate
        if (latestVal != null && (lastTxnDate == null || !latestVal.valuationDate.isBefore(lastTxnDate))) {
            balance = latestVal.totalValue
        }

        val effectiveBalanceRaw = balance.max(BigDecimal.ZERO)
        val effectiveBalance = effectiveBalanceRaw.setScale(2, RoundingMode.HALF_UP)

        val historicalFx = if (isFxUnresolved) {
            null
        } else {
            StrategySupport.computeWeightedHistoricalFxRate(
                transactions = relevantTxns,
                baseCurrency = context.baseCurrency,
                historicalFxRates = context.historicalFxRates,
                fallbackRate = effectiveFx,
                warnings = warnings,
            )
        }
        val investedBase = if (isFxUnresolved) {
            BigDecimal.ZERO
        } else {
            effectiveBalanceRaw.multiply(historicalFx ?: effectiveFx, BigDecimalMath.CALC_CONTEXT).setScale(2, RoundingMode.HALF_UP)
        }
        val currentBase = if (isFxUnresolved) {
            BigDecimal.ZERO
        } else {
            effectiveBalanceRaw.multiply(effectiveFx, BigDecimalMath.CALC_CONTEXT).setScale(2, RoundingMode.HALF_UP)
        }
        val fxDecomp = if (isFxUnresolved) {
            null
        } else {
            StrategySupport.decomposeFxReturn(effectiveBalanceRaw, effectiveBalanceRaw, historicalFx, effectiveFx)
        }
        val unrealizedBase = if (isFxUnresolved) null else (fxDecomp?.fxGainBase ?: BigDecimal.ZERO)

        val status = when {
            effectiveBalance > BigDecimal.ZERO -> EngineAssetStatus.ACTIVE
            relevantTxns.isNotEmpty() -> EngineAssetStatus.CLOSED
            else -> EngineAssetStatus.CLOSED
        }

        val cashIncomeScaled = totalInterestOrIncome.setScale(2, RoundingMode.HALF_UP)
        val netReturnRaw = totalInterestOrIncome.subtract(totalCharges, BigDecimalMath.CALC_CONTEXT)

        return AssetValuationSummary(
            assetId = asset.id,
            assetClass = asset.assetClass,
            valuationMethod = ValuationMethod.BALANCE_LEDGER,
            isLiability = isCreditCard,
            currency = asset.currency,
            fxRateToBase = effectiveFx,
            totalQuantity = effectiveBalance,
            totalInvested = effectiveBalance,
            totalInvestedBase = investedBase,
            averageCost = if (effectiveBalance > BigDecimal.ZERO) BigDecimal.ONE else BigDecimal.ZERO,
            currentUnitPrice = if (effectiveBalance > BigDecimal.ZERO) BigDecimal.ONE else null,
            currentValue = effectiveBalance,
            currentValueBase = currentBase,
            hasMarketOrAppraisedValue = true,
            unrealizedPnL = BigDecimal.ZERO,
            unrealizedPnLBase = unrealizedBase,
            unrealizedPnLPercent = if (!isFxUnresolved && fxDecomp != null) BigDecimalMath.ratioPercent(unrealizedBase!!, investedBase) else BigDecimal.ZERO,
            dayChangeAmount = null,
            dayChangeAmountBase = null,
            dayChangePercent = null,
            realizedPnL = BigDecimal.ZERO,
            realizedPnLBase = BigDecimal.ZERO,
            totalIncome = cashIncomeScaled,
            totalIncomeBase = if (isFxUnresolved) BigDecimal.ZERO else totalInterestOrIncome.multiply(effectiveFx, BigDecimalMath.CALC_CONTEXT).setScale(2, RoundingMode.HALF_UP),
            totalCharges = totalCharges.setScale(2, RoundingMode.HALF_UP),
            totalChargesBase = if (isFxUnresolved) BigDecimal.ZERO else totalCharges.multiply(effectiveFx, BigDecimalMath.CALC_CONTEXT).setScale(2, RoundingMode.HALF_UP),
            netTotalReturn = netReturnRaw.setScale(2, RoundingMode.HALF_UP),
            netTotalReturnBase = if (isFxUnresolved) {
                BigDecimal.ZERO
            } else {
                netReturnRaw.multiply(effectiveFx, BigDecimalMath.CALC_CONTEXT).add(unrealizedBase ?: BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP)
            },
            netTotalReturnPercent = null,
            xirrPercent = null,
            cagrPercent = null,
            stcgRealized = BigDecimal.ZERO,
            ltcgRealized = BigDecimal.ZERO,
            accruedInterest = BigDecimal.ZERO,
            projectedMaturityValue = null,
            fxDecomposition = fxDecomp,
            priceSource = "BALANCE_LEDGER",
            status = status,
            warnings = warnings.distinct(),
            isFxUnresolved = isFxUnresolved,
            cashIncome = cashIncomeScaled,
            cashIncomeBase = if (isFxUnresolved) BigDecimal.ZERO else totalInterestOrIncome.multiply(effectiveFx, BigDecimalMath.CALC_CONTEXT).setScale(2, RoundingMode.HALF_UP),
        )
    }
}
