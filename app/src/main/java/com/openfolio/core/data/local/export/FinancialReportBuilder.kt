package com.openfolio.core.data.local.export

import com.openfolio.core.data.local.OpenFolioDatabase
import com.openfolio.core.data.local.entity.AssetClass
import com.openfolio.core.data.local.entity.AssetEntity
import com.openfolio.core.data.local.entity.AssetStatus
import com.openfolio.core.data.local.entity.AssetValuationEntity
import com.openfolio.core.data.local.entity.DocumentEntity
import com.openfolio.core.data.local.entity.FxRateEntity
import com.openfolio.core.data.local.entity.TransactionEntity
import com.openfolio.core.data.local.entity.TransactionStatus
import com.openfolio.core.data.local.entity.TransactionType
import com.openfolio.core.domain.calculator.buildFxRateMap
import com.openfolio.core.domain.calculator.buildHistoricalFxRateMap
import com.openfolio.core.domain.calculator.toEngineAsset
import com.openfolio.core.domain.calculator.toEngineTransaction
import com.openfolio.core.domain.calculator.toEngineValuationPoint
import com.openfolio.feature.assets.toDisplayTitle
import com.openfolio.finance.engine.PortfolioValuationEngine
import com.openfolio.finance.model.AssetValuationSummary
import com.openfolio.finance.model.PortfolioSummary
import com.openfolio.finance.model.TaxTerm
import com.openfolio.finance.model.ValuationMethod
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class PortfolioSnapshotHoldingRow(
    val assetId: String,
    val assetName: String,
    val assetClass: AssetClass,
    val assetClassLabel: String,
    val status: String,
    val currency: String,
    val quantity: BigDecimal,
    val averageCost: BigDecimal,
    val investedAmount: BigDecimal,
    val currentUnitPrice: BigDecimal?,
    val currentValue: BigDecimal?,
    val currentValueBase: BigDecimal,
    val unrealizedPnL: BigDecimal?,
    val realizedPnL: BigDecimal,
    val xirrPercent: BigDecimal?,
    val valuationMethod: String,
    val isLiability: Boolean,
)

data class PortfolioAllocationItem(
    val label: String,
    val percentage: Int,
    val amountBase: BigDecimal,
)

data class PortfolioSnapshotReport(
    val generatedDate: LocalDate,
    val baseCurrency: String,
    val netWorth: BigDecimal,
    val totalAssets: BigDecimal,
    val totalLiabilities: BigDecimal,
    val totalInvested: BigDecimal,
    val totalUnrealizedPnL: BigDecimal?,
    val totalUnrealizedPnLPercent: BigDecimal?,
    val totalRealizedPnL: BigDecimal,
    val totalIncome: BigDecimal,
    val totalCharges: BigDecimal,
    val portfolioXirrPercent: BigDecimal?,
    val allocations: List<PortfolioAllocationItem>,
    val holdings: List<PortfolioSnapshotHoldingRow>,
)

data class CapitalGainsRow(
    val transactionId: String,
    val sellDate: LocalDate,
    val buyDate: LocalDate?,
    val assetId: String,
    val assetName: String,
    val assetClassLabel: String,
    val assetCategory: String,
    val taxRuleDescription: String,
    val quantitySold: BigDecimal,
    val costBasis: BigDecimal,
    val proceeds: BigDecimal,
    val realizedGain: BigDecimal,
    val stcgAmount: BigDecimal,
    val ltcgAmount: BigDecimal,
    val classification: String,
    val holdingDays: Long?,
    val holdingThresholdDays: Long?,
    val currency: String,
    val broker: String,
    val taxableGain: BigDecimal = realizedGain,
    val estimatedTax: BigDecimal? = null,
    val isProvisionalTax: Boolean = false,
    val taxRuleVersion: String = "",
)

data class CapitalGainsReport(
    val generatedDate: LocalDate,
    val baseCurrency: String,
    val equityStcgTotal: BigDecimal,
    val equityLtcgTotal: BigDecimal,
    val nonEquityStcgTotal: BigDecimal,
    val nonEquityLtcgTotal: BigDecimal,
    val totalStcg: BigDecimal,
    val totalLtcg: BigDecimal,
    val totalRealizedGain: BigDecimal,
    val dividendAndInterestIncome: BigDecimal,
    val rows: List<CapitalGainsRow>,
    val vdaGainTotal: BigDecimal = BigDecimal.ZERO,
    val vdaTaxableTotal: BigDecimal = BigDecimal.ZERO,
    val estimatedTaxTotal: BigDecimal? = null,
    val hasProvisionalTax: Boolean = false,
)

data class TransactionLedgerRow(
    val transactionId: String,
    val tradeDate: LocalDate,
    val assetName: String,
    val assetClassLabel: String,
    val type: String,
    val quantity: BigDecimal?,
    val unitPrice: BigDecimal?,
    val grossAmount: BigDecimal,
    val fees: BigDecimal,
    val taxes: BigDecimal,
    val netAmount: BigDecimal,
    val currency: String,
    val broker: String,
    val documentName: String,
    val confidenceScore: Float?,
    val entrySource: String,
    val notes: String,
    val splitRatioOrAllocationFactor: BigDecimal? = null,
    val transferLinkId: String? = null,
    val isIncomplete: Boolean = false,
)

data class TransactionLedgerReport(
    val generatedDate: LocalDate,
    val baseCurrency: String,
    val totalCount: Int,
    val totalBuys: BigDecimal,
    val totalSells: BigDecimal,
    val totalIncome: BigDecimal,
    val totalCharges: BigDecimal,
    val rows: List<TransactionLedgerRow>,
)

data class ReportInputSnapshot(
    val assets: List<AssetEntity>,
    val transactions: List<TransactionEntity>,
    val valuations: List<AssetValuationEntity>,
    val fxRates: List<FxRateEntity>,
    val documentsById: Map<String, DocumentEntity>,
    val baseCurrency: String,
    val asOfDate: LocalDate = LocalDate.now(),
)

/**
 * Pure report builder producing Capital Gains (STCG/LTCG with FIFO lot slices),
 * Portfolio Snapshot, and Transaction Ledger data structures shared across PDF and CSV exporters.
 */
class FinancialReportBuilder {

    suspend fun loadFromDatabase(
        database: OpenFolioDatabase,
        baseCurrency: String = "INR",
        asOfDate: LocalDate = LocalDate.now(),
    ): ReportInputSnapshot = withContext(Dispatchers.IO) {
        val assets = database.assetDao().getAllOnce()
        val transactions = database.transactionDao().getAllOnce()
            .filter { it.status != TransactionStatus.DRAFT }
        val valuations = database.assetValuationDao().getAllOnce()
        val fxRates = database.fxRateDao().getAllOnce()
        val docsById = database.documentDao().getAllDocumentsOnce().associateBy { it.id }
        ReportInputSnapshot(
            assets = assets,
            transactions = transactions,
            valuations = valuations,
            fxRates = fxRates,
            documentsById = docsById,
            baseCurrency = baseCurrency,
            asOfDate = asOfDate,
        )
    }

    fun evaluatePortfolio(snapshot: ReportInputSnapshot): PortfolioSummary {
        val fxMap = snapshot.fxRates.buildFxRateMap(snapshot.baseCurrency)
        val historicalFxMap = snapshot.fxRates.buildHistoricalFxRateMap(snapshot.baseCurrency)
        return PortfolioValuationEngine.evaluatePortfolio(
            assets = snapshot.assets.map { it.toEngineAsset() },
            transactionsByAsset = snapshot.transactions.map { it.toEngineTransaction() }.groupBy { it.assetId },
            valuationsByAsset = snapshot.valuations.map { it.toEngineValuationPoint() }.groupBy { it.assetId },
            fxRatesToBase = fxMap,
            baseCurrency = snapshot.baseCurrency,
            asOfDate = snapshot.asOfDate,
            historicalFxRates = historicalFxMap,
        )
    }

    fun buildPortfolioSnapshot(
        snapshot: ReportInputSnapshot,
        portfolio: PortfolioSummary = evaluatePortfolio(snapshot),
    ): PortfolioSnapshotReport {
        val holdings = snapshot.assets
            .mapNotNull { asset ->
                val summary: AssetValuationSummary? = portfolio.assetSummaries[asset.id]
                val effectiveStatus = summary?.status?.name ?: asset.status.name
                val effectiveQty = summary?.totalQuantity ?: asset.totalQuantity
                val effectiveInvested = summary?.totalInvested ?: asset.totalInvested
                val currentValue = summary?.currentValue ?: asset.currentPrice?.let { price ->
                    asset.totalQuantity.multiply(price).setScale(2, RoundingMode.HALF_UP)
                }
                val currentValueBase = summary?.currentValueBase ?: currentValue ?: effectiveInvested
                val hasActiveExposure = effectiveStatus == AssetStatus.ACTIVE.name ||
                    effectiveQty > BigDecimal.ZERO ||
                    effectiveInvested > BigDecimal.ZERO ||
                    currentValueBase > BigDecimal.ZERO
                if (!hasActiveExposure) {
                    return@mapNotNull null
                }
                PortfolioSnapshotHoldingRow(
                    assetId = asset.id,
                    assetName = asset.displayName,
                    assetClass = asset.assetClass,
                    assetClassLabel = asset.assetClass.toDisplayTitle(),
                    status = effectiveStatus,
                    currency = asset.currency,
                    quantity = effectiveQty,
                    averageCost = summary?.averageCost ?: asset.averageCost,
                    investedAmount = effectiveInvested,
                    currentUnitPrice = summary?.currentUnitPrice ?: asset.currentPrice,
                    currentValue = currentValue,
                    currentValueBase = currentValueBase,
                    unrealizedPnL = summary?.unrealizedPnL ?: currentValue?.subtract(effectiveInvested),
                    realizedPnL = summary?.realizedPnL ?: asset.realizedPnL,
                    xirrPercent = summary?.xirrPercent,
                    valuationMethod = (summary?.valuationMethod ?: ValuationMethod.COST_BASIS_FALLBACK).name,
                    isLiability = summary?.isLiability
                        ?: (asset.assetClass == AssetClass.LOAN || asset.assetClass == AssetClass.CREDIT_CARD),
                )
            }
            .sortedByDescending { it.currentValueBase }

        return PortfolioSnapshotReport(
            generatedDate = snapshot.asOfDate,
            baseCurrency = portfolio.baseCurrency,
            netWorth = portfolio.netWorth,
            totalAssets = portfolio.totalAssets,
            totalLiabilities = portfolio.totalLiabilities,
            totalInvested = portfolio.totalInvested,
            totalUnrealizedPnL = portfolio.totalUnrealizedPnL,
            totalUnrealizedPnLPercent = portfolio.totalUnrealizedPnLPercent,
            totalRealizedPnL = portfolio.totalRealizedPnL,
            totalIncome = portfolio.totalIncome,
            totalCharges = portfolio.totalCharges,
            portfolioXirrPercent = portfolio.portfolioXirrPercent,
            allocations = portfolio.allocations.map {
                PortfolioAllocationItem(
                    label = it.label,
                    percentage = it.percentage,
                    amountBase = it.amountBase,
                )
            },
            holdings = holdings,
        )
    }

    fun buildCapitalGainsReport(
        snapshot: ReportInputSnapshot,
        portfolio: PortfolioSummary = evaluatePortfolio(snapshot),
    ): CapitalGainsReport {
        val assetsById = snapshot.assets.associateBy { it.id }
        val sortedTxns = snapshot.transactions.sortedWith(
            compareBy<TransactionEntity> { it.tradeDate }.thenBy { it.id },
        )

        var equityStcg = BigDecimal.ZERO
        var equityLtcg = BigDecimal.ZERO
        var nonEquityStcg = BigDecimal.ZERO
        var nonEquityLtcg = BigDecimal.ZERO
        var vdaGainTotal = BigDecimal.ZERO
        var vdaTaxableTotal = BigDecimal.ZERO
        var estimatedTaxSum = BigDecimal.ZERO
        var anyEstimatedTax = false
        var hasProvisionalTax = false
        var incomeTotal = BigDecimal.ZERO

        val rows = buildList {
            for (tx in sortedTxns) {
                if (tx.type == TransactionType.DIVIDEND || tx.type == TransactionType.INTEREST) {
                    incomeTotal = incomeTotal.add(tx.netAmount)
                }

                val asset = assetsById[tx.assetId]
                val engineAsset = asset?.toEngineAsset()
                val summary = portfolio.assetSummaries[tx.assetId]
                val detail = summary?.transactionGains?.get(tx.id) ?: continue
                if (detail.isSelfTransfer) continue

                val fallbackRule = engineAsset?.let(PortfolioValuationEngine::resolveCapitalGainsRule)
                val isEquity = fallbackRule?.isEquity ?: detail.isEquityAsset
                val ruleDescription = detail.taxRuleDescription.ifBlank {
                    fallbackRule?.ruleDescription
                        ?: if (isEquity) "Equity (>=365d LTCG)" else "Non-Equity"
                }
                val assetCategory = if (isEquity) "Equity" else "Non-Equity"
                val thresholdDays = fallbackRule?.longTermThresholdDays ?: detail.holdingThresholdDays

                val slices = detail.lotSlices
                if (slices.isNotEmpty()) {
                    for (slice in slices) {
                        val isVda = slice.taxTerm == TaxTerm.VDA_FLAT_30
                        val isLongTerm = slice.taxTerm == TaxTerm.LONG_TERM
                        val stcg = if (!isLongTerm && !isVda && slice.taxTerm != TaxTerm.EXEMPT) slice.realizedGain else BigDecimal.ZERO
                        val ltcg = if (isLongTerm) slice.realizedGain else BigDecimal.ZERO
                        if (isVda) {
                            vdaGainTotal = vdaGainTotal.add(slice.realizedGain)
                            vdaTaxableTotal = vdaTaxableTotal.add(slice.taxableGain)
                            nonEquityStcg = nonEquityStcg.add(slice.realizedGain)
                        } else if (isEquity) {
                            equityStcg = equityStcg.add(stcg)
                            equityLtcg = equityLtcg.add(ltcg)
                        } else {
                            nonEquityStcg = nonEquityStcg.add(stcg)
                            nonEquityLtcg = nonEquityLtcg.add(ltcg)
                        }
                        slice.estimatedTax?.let {
                            estimatedTaxSum = estimatedTaxSum.add(it)
                            anyEstimatedTax = true
                        }
                        if (slice.isProvisionalTax) hasProvisionalTax = true

                        val classification = when (slice.taxTerm) {
                            TaxTerm.LONG_TERM -> "LTCG"
                            TaxTerm.SHORT_TERM -> "STCG"
                            TaxTerm.VDA_FLAT_30 -> "VDA_30%"
                            TaxTerm.EXEMPT -> "EXEMPT"
                            TaxTerm.UNKNOWN -> "UNKNOWN"
                        }
                        add(
                            CapitalGainsRow(
                                transactionId = tx.id,
                                sellDate = slice.sellDate,
                                buyDate = slice.buyDate,
                                assetId = tx.assetId,
                                assetName = asset?.displayName ?: tx.assetId,
                                assetClassLabel = asset?.assetClass?.toDisplayTitle().orEmpty(),
                                assetCategory = if (isVda) "VDA / Crypto" else assetCategory,
                                taxRuleDescription = ruleDescription,
                                quantitySold = slice.quantity,
                                costBasis = slice.costBasis,
                                proceeds = slice.proceeds,
                                realizedGain = slice.realizedGain,
                                stcgAmount = stcg,
                                ltcgAmount = ltcg,
                                classification = classification,
                                holdingDays = slice.holdingDays,
                                holdingThresholdDays = thresholdDays.takeIf { it != Long.MAX_VALUE },
                                currency = tx.currency,
                                broker = tx.broker.orEmpty(),
                                taxableGain = slice.taxableGain,
                                estimatedTax = slice.estimatedTax,
                                isProvisionalTax = slice.isProvisionalTax,
                                taxRuleVersion = slice.taxRuleVersion,
                            ),
                        )
                    }
                } else {
                    val hasGainActivity = detail.realizedGain.compareTo(BigDecimal.ZERO) != 0 ||
                        detail.stcgGain.compareTo(BigDecimal.ZERO) != 0 ||
                        detail.ltcgGain.compareTo(BigDecimal.ZERO) != 0 ||
                        tx.type == TransactionType.SELL ||
                        tx.type == TransactionType.REPAYMENT
                    if (!hasGainActivity) continue

                    val stcg = detail.stcgGain
                    val ltcg = detail.ltcgGain
                    if (isEquity) {
                        equityStcg = equityStcg.add(stcg)
                        equityLtcg = equityLtcg.add(ltcg)
                    } else {
                        nonEquityStcg = nonEquityStcg.add(stcg)
                        nonEquityLtcg = nonEquityLtcg.add(ltcg)
                    }
                    vdaGainTotal = vdaGainTotal.add(detail.vdaGain)
                    vdaTaxableTotal = vdaTaxableTotal.add(detail.vdaTaxableGain)
                    detail.estimatedTax?.let {
                        estimatedTaxSum = estimatedTaxSum.add(it)
                        anyEstimatedTax = true
                    }
                    if (detail.isProvisionalTax) hasProvisionalTax = true

                    val classification = when {
                        detail.vdaGain.compareTo(BigDecimal.ZERO) != 0 -> "VDA_30%"
                        ltcg.compareTo(BigDecimal.ZERO) != 0 && stcg.compareTo(BigDecimal.ZERO) == 0 -> "LTCG"
                        stcg.compareTo(BigDecimal.ZERO) != 0 && ltcg.compareTo(BigDecimal.ZERO) == 0 -> "STCG"
                        else -> if (ltcg.abs() > stcg.abs()) "LTCG" else "STCG"
                    }
                    val proceeds = if (detail.matchedCostBasis > BigDecimal.ZERO) {
                        detail.matchedCostBasis.add(detail.realizedGain)
                    } else {
                        tx.netAmount
                    }
                    val heldDays = fallbackRule?.let { null }
                    add(
                        CapitalGainsRow(
                            transactionId = tx.id,
                            sellDate = tx.tradeDate,
                            buyDate = null,
                            assetId = tx.assetId,
                            assetName = asset?.displayName ?: tx.assetId,
                            assetClassLabel = asset?.assetClass?.toDisplayTitle().orEmpty(),
                            assetCategory = assetCategory,
                            taxRuleDescription = ruleDescription,
                            quantitySold = tx.quantity ?: BigDecimal.ONE,
                            costBasis = detail.matchedCostBasis,
                            proceeds = proceeds,
                            realizedGain = detail.realizedGain,
                            stcgAmount = stcg,
                            ltcgAmount = ltcg,
                            classification = classification,
                            holdingDays = heldDays,
                            holdingThresholdDays = thresholdDays.takeIf { it != Long.MAX_VALUE },
                            currency = tx.currency,
                            broker = tx.broker.orEmpty(),
                            taxableGain = detail.taxableGain,
                            estimatedTax = detail.estimatedTax,
                            isProvisionalTax = detail.isProvisionalTax,
                            taxRuleVersion = detail.taxRuleVersion,
                        ),
                    )
                }
            }
        }

        val totalStcg = equityStcg.add(nonEquityStcg)
        val totalLtcg = equityLtcg.add(nonEquityLtcg)
        return CapitalGainsReport(
            generatedDate = snapshot.asOfDate,
            baseCurrency = snapshot.baseCurrency,
            equityStcgTotal = equityStcg.setScale(2, RoundingMode.HALF_UP),
            equityLtcgTotal = equityLtcg.setScale(2, RoundingMode.HALF_UP),
            nonEquityStcgTotal = nonEquityStcg.setScale(2, RoundingMode.HALF_UP),
            nonEquityLtcgTotal = nonEquityLtcg.setScale(2, RoundingMode.HALF_UP),
            totalStcg = totalStcg.setScale(2, RoundingMode.HALF_UP),
            totalLtcg = totalLtcg.setScale(2, RoundingMode.HALF_UP),
            totalRealizedGain = totalStcg.add(totalLtcg).setScale(2, RoundingMode.HALF_UP),
            dividendAndInterestIncome = incomeTotal.setScale(2, RoundingMode.HALF_UP),
            rows = rows,
            vdaGainTotal = vdaGainTotal.setScale(2, RoundingMode.HALF_UP),
            vdaTaxableTotal = vdaTaxableTotal.setScale(2, RoundingMode.HALF_UP),
            estimatedTaxTotal = if (anyEstimatedTax) estimatedTaxSum.setScale(2, RoundingMode.HALF_UP) else null,
            hasProvisionalTax = hasProvisionalTax,
        )
    }

    fun buildTransactionLedger(snapshot: ReportInputSnapshot): TransactionLedgerReport {
        val assetsById = snapshot.assets.associateBy { it.id }
        val sortedTxns = snapshot.transactions.sortedWith(
            compareBy<TransactionEntity> { it.tradeDate }.thenBy { it.id },
        )

        var buys = BigDecimal.ZERO
        var sells = BigDecimal.ZERO
        var income = BigDecimal.ZERO
        var charges = BigDecimal.ZERO

        val rows = sortedTxns.map { tx ->
            when (tx.type) {
                TransactionType.BUY, TransactionType.REINVESTMENT, TransactionType.TRANSFER_IN ->
                    buys = buys.add(tx.netAmount)
                TransactionType.SELL, TransactionType.REPAYMENT, TransactionType.TRANSFER_OUT ->
                    sells = sells.add(tx.netAmount)
                TransactionType.DIVIDEND, TransactionType.INTEREST ->
                    income = income.add(tx.netAmount)
                TransactionType.FEE, TransactionType.TAX, TransactionType.CHARGE ->
                    charges = charges.add(tx.netAmount)
                else -> Unit
            }
            val feeAmt = tx.fees ?: BigDecimal.ZERO
            val taxAmt = tx.taxes ?: BigDecimal.ZERO
            charges = charges.add(feeAmt).add(taxAmt)

            val asset = assetsById[tx.assetId]
            val docName = tx.documentId?.let { snapshot.documentsById[it]?.fileName }.orEmpty()
            val entrySource = if (tx.documentId == null) {
                "Manual"
            } else {
                "Document / AI"
            }
            TransactionLedgerRow(
                transactionId = tx.id,
                tradeDate = tx.tradeDate,
                assetName = asset?.displayName ?: tx.assetId,
                assetClassLabel = asset?.assetClass?.toDisplayTitle().orEmpty(),
                type = tx.type.name,
                quantity = tx.quantity,
                unitPrice = tx.unitPrice,
                grossAmount = tx.grossAmount,
                fees = feeAmt,
                taxes = taxAmt,
                netAmount = tx.netAmount,
                currency = tx.currency,
                broker = tx.broker.orEmpty(),
                documentName = docName,
                confidenceScore = tx.confidence?.toFloat(),
                entrySource = entrySource,
                notes = tx.notes ?: tx.description.orEmpty(),
                splitRatioOrAllocationFactor = tx.splitRatioOrAllocationFactor,
                transferLinkId = tx.transferLinkId,
                isIncomplete = tx.isIncomplete,
            )
        }

        return TransactionLedgerReport(
            generatedDate = snapshot.asOfDate,
            baseCurrency = snapshot.baseCurrency,
            totalCount = rows.size,
            totalBuys = buys.setScale(2, RoundingMode.HALF_UP),
            totalSells = sells.setScale(2, RoundingMode.HALF_UP),
            totalIncome = income.setScale(2, RoundingMode.HALF_UP),
            totalCharges = charges.setScale(2, RoundingMode.HALF_UP),
            rows = rows,
        )
    }
}
