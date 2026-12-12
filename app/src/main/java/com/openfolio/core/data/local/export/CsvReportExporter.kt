package com.openfolio.core.data.local.export

import com.openfolio.core.data.local.OpenFolioDatabase
import com.openfolio.core.data.local.entity.AssetEntity
import com.openfolio.core.data.local.entity.AssetStatus
import com.openfolio.core.data.local.entity.AssetValuationEntity
import com.openfolio.core.data.local.entity.DocumentEntity
import com.openfolio.core.data.local.entity.FxRateEntity
import com.openfolio.core.data.local.entity.LotEntity
import com.openfolio.core.data.local.entity.TransactionEntity
import com.openfolio.core.data.local.entity.TransactionType
import com.openfolio.core.domain.calculator.FifoCostBasisCalculator
import com.openfolio.core.domain.calculator.buildFxRateMap
import com.openfolio.core.domain.calculator.buildHistoricalFxRateMap
import com.openfolio.core.domain.calculator.toEngineAsset
import com.openfolio.core.domain.calculator.toEngineTransaction
import com.openfolio.core.domain.calculator.toEngineValuationPoint
import com.openfolio.core.utils.Rfc4180CsvWriter
import com.openfolio.feature.assets.toDisplayTitle
import com.openfolio.finance.engine.PortfolioValuationEngine
import java.io.BufferedWriter
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.math.BigDecimal
import java.math.RoundingMode
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

enum class CsvReportType(
    val title: String,
    val description: String,
    val filePrefix: String,
) {
    CURRENT_HOLDINGS(
        title = "Current Holdings",
        description = "Active assets with units held, average cost, invested value, and P&L",
        filePrefix = "openfolio_current_holdings",
    ),
    ASSET_SUMMARY(
        title = "Asset-Wise Summary",
        description = "Per-asset totals for buys, sells, dividends, fees, holdings, and realized P&L",
        filePrefix = "openfolio_assets_summary",
    ),
    TRANSACTIONS(
        title = "All Transactions",
        description = "Complete chronological ledger with dates, quantities, prices, and provenance",
        filePrefix = "openfolio_transactions",
    ),
    LIABILITIES_CHARGES(
        title = "Liabilities, Fees & Taxes",
        description = "All recorded fees, taxes, charges, and liability outflows across assets",
        filePrefix = "openfolio_liabilities_charges",
    ),
    FIFO_LOTS(
        title = "FIFO Cost-Basis Lots",
        description = "Open acquisition tax lots with remaining units and per-unit cost basis",
        filePrefix = "openfolio_fifo_lots",
    ),
    REALIZED_GAINS_INCOME(
        title = "Realized Gains & Income",
        description = "Capital gains on sales (FIFO) plus dividends and interest income",
        filePrefix = "openfolio_realized_gains_income",
    ),
    PORTFOLIO_SNAPSHOT(
        title = "Portfolio Snapshot",
        description = "Executive wealth summary with asset allocation, invested cost, and active holdings",
        filePrefix = "openfolio_portfolio_snapshot",
    ),
    CAPITAL_GAINS(
        title = "Capital Gains (STCG / LTCG)",
        description = "Tax-ready FIFO lot breakdown applying Equity vs. Non-Equity holding periods",
        filePrefix = "openfolio_capital_gains",
    ),
}

data class CsvReportExportResult(
    val reportType: CsvReportType,
    val rowCount: Int,
    val fileName: String,
)

interface CsvReportExporter {
    fun getDefaultFileName(reportType: CsvReportType): String

    suspend fun exportReport(
        reportType: CsvReportType,
        outputStream: OutputStream,
    ): CsvReportExportResult
}

@Singleton
class CsvReportExporterImpl @Inject constructor(
    private val database: OpenFolioDatabase,
    private val reportBuilder: FinancialReportBuilder = FinancialReportBuilder(),
) : CsvReportExporter {

    private val timestampFormatter = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")
        .withZone(ZoneId.systemDefault())
    private val displayInstantFormatter = DateTimeFormatter.ISO_LOCAL_DATE
        .withZone(ZoneId.systemDefault())

    override fun getDefaultFileName(reportType: CsvReportType): String {
        val stamp = timestampFormatter.format(Instant.now())
        return "${reportType.filePrefix}_${stamp}.csv"
    }

    override suspend fun exportReport(
        reportType: CsvReportType,
        outputStream: OutputStream,
    ): CsvReportExportResult = withContext(Dispatchers.IO) {
        val assets = database.assetDao().getAllOnce()
        val transactions = database.transactionDao().getAllOnce()
        val lots = database.lotDao().getAllOnce()
        val documents = database.documentDao().getAllDocumentsOnce()
        val valuations = runCatching { database.assetValuationDao().getAllOnce() }.getOrDefault(emptyList())
        val fxRates = runCatching { database.fxRateDao().getAllOnce() }.getOrDefault(emptyList())

        exportFromSnapshot(
            reportType = reportType,
            assets = assets,
            transactions = transactions,
            lots = lots,
            documents = documents,
            outputStream = outputStream,
            valuations = valuations,
            fxRates = fxRates,
        )
    }

    internal fun exportFromSnapshot(
        reportType: CsvReportType,
        assets: List<AssetEntity>,
        transactions: List<TransactionEntity>,
        lots: List<LotEntity>,
        documents: List<DocumentEntity>,
        outputStream: OutputStream,
        valuations: List<AssetValuationEntity> = emptyList(),
        fxRates: List<FxRateEntity> = emptyList(),
    ): CsvReportExportResult {
        val assetsById = assets.associateBy { it.id }
        val docsById = documents.associateBy { it.id }
        val activeTransactions = transactions.filter {
            it.status != com.openfolio.core.data.local.entity.TransactionStatus.DRAFT
        }
        val portfolio = PortfolioValuationEngine.evaluatePortfolio(
            assets = assets.map { it.toEngineAsset() },
            transactionsByAsset = activeTransactions.map { it.toEngineTransaction() }.groupBy { it.assetId },
            valuationsByAsset = valuations.map { it.toEngineValuationPoint() }.groupBy { it.assetId },
            fxRatesToBase = fxRates.buildFxRateMap("INR"),
            baseCurrency = "INR",
            historicalFxRates = fxRates.buildHistoricalFxRateMap("INR"),
        )

        val writer = BufferedWriter(OutputStreamWriter(outputStream, StandardCharsets.UTF_8))
        var rowCount = 0

        fun Rfc4180CsvWriter.writeSafeRow(fields: Array<String>) {
            writeNext(Array(fields.size) { idx -> sanitizeCsvCell(fields[idx]) })
        }

        Rfc4180CsvWriter(writer).use { rawCsv ->
            val csv = object {
                fun writeNext(fields: Array<String>) = rawCsv.writeSafeRow(fields)
            }
            when (reportType) {
                CsvReportType.CURRENT_HOLDINGS -> {
                    csv.writeNext(
                        arrayOf(
                            "Asset ID",
                            "Asset Name",
                            "Asset Class",
                            "Status",
                            "Currency",
                            "Quantity Held",
                            "Avg Cost Basis",
                            "Total Invested",
                            "Current Price",
                            "Current Value",
                            "Unrealized P&L",
                            "Realized P&L",
                            "XIRR (%)",
                            "Valuation Method",
                            "Identifiers",
                            "Last Updated",
                        ),
                    )
                    val activeHoldings = assets
                        .filter { it.totalQuantity > BigDecimal.ZERO || it.status == AssetStatus.ACTIVE }
                        .sortedWith(compareBy<AssetEntity> { it.assetClass.name }.thenBy { it.displayName.lowercase() })

                    for (asset in activeHoldings) {
                        val summary = portfolio.assetSummaries[asset.id]
                        val currentValue = summary?.currentValue
                        val unrealizedPnl = summary?.unrealizedPnL
                        csv.writeNext(
                            arrayOf(
                                asset.id,
                                asset.displayName,
                                asset.assetClass.toDisplayTitle(),
                                (summary?.status?.name ?: asset.status.name),
                                asset.currency,
                                formatQty(summary?.totalQuantity ?: asset.totalQuantity),
                                formatUnitCost(summary?.averageCost ?: asset.averageCost),
                                formatMoney(summary?.totalInvested ?: asset.totalInvested),
                                (summary?.currentUnitPrice ?: asset.currentPrice)?.let(::formatUnitCost).orEmpty(),
                                currentValue?.let(::formatMoney).orEmpty(),
                                unrealizedPnl?.let(::formatMoney).orEmpty(),
                                formatMoney(summary?.realizedPnL ?: asset.realizedPnL),
                                summary?.xirrPercent?.let(::formatMoney).orEmpty(),
                                summary?.valuationMethod?.name.orEmpty(),
                                formatIdentifiers(asset.identifiersJson),
                                displayInstantFormatter.format(Instant.ofEpochMilli(asset.updatedAt)),
                            ),
                        )
                        rowCount++
                    }
                }

                CsvReportType.ASSET_SUMMARY -> {
                    csv.writeNext(
                        arrayOf(
                            "Asset ID",
                            "Asset Name",
                            "Asset Class",
                            "Status",
                            "Transactions Count",
                            "Total Bought Qty",
                            "Total Bought Amount",
                            "Total Sold Qty",
                            "Total Sold Proceeds",
                            "Dividends & Interest",
                            "Fees & Taxes",
                            "Current Qty",
                            "Avg Cost Basis",
                            "Current Invested",
                            "Current Value",
                            "Realized P&L",
                            "Unrealized P&L",
                            "XIRR (%)",
                        ),
                    )
                    val txnsByAsset = activeTransactions.groupBy { it.assetId }
                    for (asset in assets.sortedBy { it.displayName.lowercase() }) {
                        val assetTxns = txnsByAsset[asset.id].orEmpty()
                        val summary = portfolio.assetSummaries[asset.id]
                        var boughtQty = BigDecimal.ZERO
                        var boughtAmt = BigDecimal.ZERO
                        var soldQty = BigDecimal.ZERO
                        var soldAmt = BigDecimal.ZERO
                        var incomeAmt = BigDecimal.ZERO
                        var chargesAmt = BigDecimal.ZERO

                        for (tx in assetTxns) {
                            when (tx.type) {
                                TransactionType.BUY, TransactionType.TRANSFER_IN, TransactionType.REINVESTMENT -> {
                                    boughtQty = boughtQty.add(tx.quantity ?: BigDecimal.ZERO)
                                    boughtAmt = boughtAmt.add(tx.netAmount)
                                }
                                TransactionType.SELL, TransactionType.TRANSFER_OUT -> {
                                    soldQty = soldQty.add(tx.quantity ?: BigDecimal.ZERO)
                                    soldAmt = soldAmt.add(tx.netAmount)
                                }
                                TransactionType.DIVIDEND, TransactionType.INTEREST -> {
                                    incomeAmt = incomeAmt.add(tx.netAmount)
                                }
                                TransactionType.FEE, TransactionType.TAX, TransactionType.CHARGE -> {
                                    chargesAmt = chargesAmt.add(tx.netAmount)
                                }
                                else -> Unit
                            }
                            chargesAmt = chargesAmt
                                .add(tx.fees ?: BigDecimal.ZERO)
                                .add(tx.taxes ?: BigDecimal.ZERO)
                        }

                        csv.writeNext(
                            arrayOf(
                                asset.id,
                                asset.displayName,
                                asset.assetClass.toDisplayTitle(),
                                (summary?.status?.name ?: asset.status.name),
                                assetTxns.size.toString(),
                                formatQty(boughtQty),
                                formatMoney(boughtAmt),
                                formatQty(soldQty),
                                formatMoney(soldAmt),
                                formatMoney(incomeAmt),
                                formatMoney(chargesAmt),
                                formatQty(summary?.totalQuantity ?: asset.totalQuantity),
                                formatUnitCost(summary?.averageCost ?: asset.averageCost),
                                formatMoney(summary?.totalInvested ?: asset.totalInvested),
                                (summary?.currentValue ?: asset.totalInvested).let(::formatMoney),
                                formatMoney(summary?.realizedPnL ?: asset.realizedPnL),
                                summary?.unrealizedPnL?.let(::formatMoney).orEmpty(),
                                summary?.xirrPercent?.let(::formatMoney).orEmpty(),
                            ),
                        )
                        rowCount++
                    }
                }

                CsvReportType.TRANSACTIONS -> {
                    csv.writeNext(
                        arrayOf(
                            "Transaction ID",
                            "Trade Date",
                            "Asset Name",
                            "Asset Class",
                            "Type",
                            "Quantity",
                            "Unit Price",
                            "Gross Amount",
                            "Fees",
                            "Taxes",
                            "Net Amount",
                            "Currency",
                            "Broker",
                            "Source Document",
                            "Confidence",
                            "Status",
                            "Notes",
                            "Corporate Action Factor",
                            "Transfer Link ID",
                            "Incomplete Flag",
                        ),
                    )
                    val sorted = transactions.sortedWith(
                        compareByDescending<TransactionEntity> { it.tradeDate }
                            .thenByDescending { it.createdAt },
                    )
                    for (tx in sorted) {
                        val asset = assetsById[tx.assetId]
                        val docName = tx.documentId?.let { docsById[it]?.fileName } ?: "Manual"
                        csv.writeNext(
                            arrayOf(
                                tx.id,
                                tx.tradeDate.toString(),
                                asset?.displayName ?: tx.assetId,
                                asset?.assetClass?.toDisplayTitle().orEmpty(),
                                tx.type.name,
                                tx.quantity?.let(::formatQty).orEmpty(),
                                tx.unitPrice?.let(::formatMoney).orEmpty(),
                                formatMoney(tx.grossAmount),
                                tx.fees?.let(::formatMoney) ?: "0.00",
                                tx.taxes?.let(::formatMoney) ?: "0.00",
                                formatMoney(tx.netAmount),
                                tx.currency,
                                tx.broker.orEmpty(),
                                docName,
                                tx.confidence?.let { "${(it * 100).toInt()}%" }.orEmpty(),
                                tx.status.name,
                                tx.notes ?: tx.description.orEmpty(),
                                tx.splitRatioOrAllocationFactor?.stripTrailingZeros()?.toPlainString().orEmpty(),
                                tx.transferLinkId.orEmpty(),
                                if (tx.isIncomplete) "YES" else "NO",
                            ),
                        )
                        rowCount++
                    }
                }

                CsvReportType.LIABILITIES_CHARGES -> {
                    csv.writeNext(
                        arrayOf(
                            "Trade Date",
                            "Asset Name",
                            "Asset Class",
                            "Category",
                            "Amount",
                            "Currency",
                            "Broker",
                            "Related Transaction Type",
                            "Source Document",
                            "Notes",
                            "Transaction ID",
                        ),
                    )
                    val sorted = transactions.sortedWith(
                        compareByDescending<TransactionEntity> { it.tradeDate }
                            .thenByDescending { it.createdAt },
                    )
                    for (tx in sorted) {
                        val asset = assetsById[tx.assetId]
                        val docName = tx.documentId?.let { docsById[it]?.fileName } ?: "Manual"
                        val assetName = asset?.displayName ?: tx.assetId
                        val assetClassTitle = asset?.assetClass?.toDisplayTitle().orEmpty()

                        if (tx.type in LIABILITY_TRANSACTION_TYPES) {
                            csv.writeNext(
                                arrayOf(
                                    tx.tradeDate.toString(),
                                    assetName,
                                    assetClassTitle,
                                    tx.type.name,
                                    formatMoney(tx.netAmount),
                                    tx.currency,
                                    tx.broker.orEmpty(),
                                    tx.type.name,
                                    docName,
                                    tx.notes ?: tx.description.orEmpty(),
                                    tx.id,
                                ),
                            )
                            rowCount++
                        } else {
                            val fee = tx.fees ?: BigDecimal.ZERO
                            if (fee > BigDecimal.ZERO) {
                                csv.writeNext(
                                    arrayOf(
                                        tx.tradeDate.toString(),
                                        assetName,
                                        assetClassTitle,
                                        "TRADE_FEE",
                                        formatMoney(fee),
                                        tx.currency,
                                        tx.broker.orEmpty(),
                                        tx.type.name,
                                        docName,
                                        tx.notes.orEmpty(),
                                        tx.id,
                                    ),
                                )
                                rowCount++
                            }
                            val tax = tx.taxes ?: BigDecimal.ZERO
                            if (tax > BigDecimal.ZERO) {
                                csv.writeNext(
                                    arrayOf(
                                        tx.tradeDate.toString(),
                                        assetName,
                                        assetClassTitle,
                                        "TRADE_TAX",
                                        formatMoney(tax),
                                        tx.currency,
                                        tx.broker.orEmpty(),
                                        tx.type.name,
                                        docName,
                                        tx.notes.orEmpty(),
                                        tx.id,
                                    ),
                                )
                                rowCount++
                            }
                        }
                    }
                }

                CsvReportType.FIFO_LOTS -> {
                    csv.writeNext(
                        arrayOf(
                            "Lot ID",
                            "Asset Name",
                            "Asset Class",
                            "Acquired Date",
                            "Original Quantity",
                            "Remaining Quantity",
                            "Cost Per Unit",
                            "Remaining Cost Basis",
                            "Currency",
                            "Source Transaction ID",
                        ),
                    )
                    val openLots = lots
                        .filter { it.remainingQuantity > BigDecimal.ZERO }
                        .sortedWith(
                            compareBy<LotEntity> { assetsById[it.assetId]?.displayName?.lowercase() ?: it.assetId }
                                .thenBy { it.acquiredDate },
                        )
                    for (lot in openLots) {
                        val asset = assetsById[lot.assetId]
                        val remainingCost = lot.remainingQuantity.multiply(lot.costPerUnit)
                            .setScale(2, RoundingMode.HALF_UP)
                        csv.writeNext(
                            arrayOf(
                                lot.id,
                                asset?.displayName ?: lot.assetId,
                                asset?.assetClass?.toDisplayTitle().orEmpty(),
                                lot.acquiredDate.toString(),
                                formatQty(lot.originalQuantity),
                                formatQty(lot.remainingQuantity),
                                formatMoney(lot.costPerUnit),
                                formatMoney(remainingCost),
                                asset?.currency ?: "INR",
                                lot.sourceTransactionId,
                            ),
                        )
                        rowCount++
                    }
                }

                CsvReportType.REALIZED_GAINS_INCOME -> {
                    csv.writeNext(
                        arrayOf(
                            "Trade Date",
                            "Asset Name",
                            "Asset Class",
                            "Event Type",
                            "Quantity",
                            "Unit Price",
                            "Proceeds / Income",
                            "FIFO Cost Basis",
                            "Realized Gain / Loss",
                            "STCG",
                            "LTCG",
                            "Currency",
                            "Broker",
                            "Source Document",
                            "Transaction ID",
                        ),
                    )
                    val detailedGains = portfolio.assetSummaries.values
                        .flatMap { it.transactionGains.entries }
                        .associate { it.key to it.value }
                    val fallbackDetailed = if (detailedGains.isEmpty()) {
                        FifoCostBasisCalculator.calculateTransactionGainsDetailed(activeTransactions, assetsById)
                    } else {
                        null
                    }
                    val events = activeTransactions
                        .filter {
                            it.type in setOf(
                                TransactionType.SELL,
                                TransactionType.TRANSFER_OUT,
                                TransactionType.DIVIDEND,
                                TransactionType.REINVESTMENT,
                                TransactionType.INTEREST,
                                TransactionType.RETURN_OF_CAPITAL,
                                TransactionType.BONUS,
                                TransactionType.SPLIT,
                            )
                        }
                        .sortedWith(
                            compareByDescending<TransactionEntity> { it.tradeDate }
                                .thenByDescending { it.createdAt },
                        )

                    for (tx in events) {
                        val asset = assetsById[tx.assetId]
                        val docName = tx.documentId?.let { docsById[it]?.fileName } ?: "Manual"
                        val detail = detailedGains[tx.id]
                        val gain = detail?.realizedGain ?: fallbackDetailed?.gainsByTransactionId?.get(tx.id)
                        val isSelfTransfer = detail?.isSelfTransfer == true ||
                            tx.id in fallbackDetailed?.selfTransferTransactionIds.orEmpty()
                        val costBasis = detail?.matchedCostBasis ?: if (gain != null && !isSelfTransfer) {
                            tx.netAmount.subtract(gain).setScale(2, RoundingMode.HALF_UP)
                        } else {
                            BigDecimal.ZERO
                        }
                        val effectiveGain = when {
                            isSelfTransfer -> BigDecimal.ZERO
                            tx.type == TransactionType.DIVIDEND ||
                                tx.type == TransactionType.REINVESTMENT ||
                                tx.type == TransactionType.INTEREST -> tx.netAmount
                            else -> gain ?: BigDecimal.ZERO
                        }
                        csv.writeNext(
                            arrayOf(
                                tx.tradeDate.toString(),
                                asset?.displayName ?: tx.assetId,
                                asset?.assetClass?.toDisplayTitle().orEmpty(),
                                tx.type.name,
                                tx.quantity?.let(::formatQty).orEmpty(),
                                tx.unitPrice?.let(::formatUnitCost).orEmpty(),
                                formatMoney(tx.netAmount),
                                formatMoney(costBasis),
                                formatMoney(effectiveGain),
                                formatMoney(detail?.stcgGain ?: BigDecimal.ZERO),
                                formatMoney(detail?.ltcgGain ?: BigDecimal.ZERO),
                                tx.currency,
                                tx.broker.orEmpty(),
                                docName,
                                tx.id,
                            ),
                        )
                        rowCount++
                    }
                }

                CsvReportType.PORTFOLIO_SNAPSHOT -> {
                    csv.writeNext(
                        arrayOf(
                            "Section",
                            "Name",
                            "Class",
                            "Status",
                            "Quantity",
                            "Average Cost",
                            "Invested Amount",
                            "Current Unit Price",
                            "Current Value",
                            "Current Value Base",
                            "Unrealized P&L",
                            "Realized P&L",
                            "XIRR (%)",
                            "Currency",
                            "Valuation Method",
                            "As-Of Date",
                        ),
                    )
                    val inputSnapshot = ReportInputSnapshot(
                        assets = assets,
                        transactions = activeTransactions,
                        valuations = valuations,
                        fxRates = fxRates,
                        documentsById = docsById,
                        baseCurrency = portfolio.baseCurrency,
                    )
                    val snapshotReport = reportBuilder.buildPortfolioSnapshot(inputSnapshot, portfolio)
                    csv.writeNext(
                        arrayOf(
                            "SUMMARY",
                            "Total Portfolio Net Worth",
                            "ALL",
                            "ACTIVE",
                            "",
                            "",
                            formatMoney(snapshotReport.totalInvested),
                            "",
                            formatMoney(snapshotReport.totalAssets),
                            formatMoney(snapshotReport.netWorth),
                            snapshotReport.totalUnrealizedPnL?.let(::formatMoney).orEmpty(),
                            formatMoney(snapshotReport.totalRealizedPnL),
                            snapshotReport.portfolioXirrPercent?.let(::formatMoney).orEmpty(),
                            snapshotReport.baseCurrency,
                            "PORTFOLIO_ENGINE",
                            snapshotReport.generatedDate.toString(),
                        ),
                    )
                    rowCount++
                    for (holding in snapshotReport.holdings) {
                        csv.writeNext(
                            arrayOf(
                                if (holding.isLiability) "LIABILITY" else "HOLDING",
                                holding.assetName,
                                holding.assetClassLabel,
                                holding.status,
                                formatQty(holding.quantity),
                                formatUnitCost(holding.averageCost),
                                formatMoney(holding.investedAmount),
                                holding.currentUnitPrice?.let(::formatUnitCost).orEmpty(),
                                holding.currentValue?.let(::formatMoney).orEmpty(),
                                formatMoney(holding.currentValueBase),
                                holding.unrealizedPnL?.let(::formatMoney).orEmpty(),
                                formatMoney(holding.realizedPnL),
                                holding.xirrPercent?.let(::formatMoney).orEmpty(),
                                holding.currency,
                                holding.valuationMethod,
                                snapshotReport.generatedDate.toString(),
                            ),
                        )
                        rowCount++
                    }
                }

                CsvReportType.CAPITAL_GAINS -> {
                    csv.writeNext(
                        arrayOf(
                            "Sell Date",
                            "Buy Date",
                            "Asset Name",
                            "Asset Class",
                            "Tax Category",
                            "Classification",
                            "Holding Days",
                            "LTCG Threshold Days",
                            "Holding Rule",
                            "Quantity Sold",
                            "Cost Basis",
                            "Sale Proceeds",
                            "Realized Gain/Loss",
                            "STCG Amount",
                            "LTCG Amount",
                            "Currency",
                            "Broker",
                            "Transaction ID",
                            "Taxable Gain",
                            "Estimated Tax",
                            "Tax Rule Version",
                            "Provisional",
                        ),
                    )
                    val inputSnapshot = ReportInputSnapshot(
                        assets = assets,
                        transactions = activeTransactions,
                        valuations = valuations,
                        fxRates = fxRates,
                        documentsById = docsById,
                        baseCurrency = portfolio.baseCurrency,
                    )
                    val gainsReport = reportBuilder.buildCapitalGainsReport(inputSnapshot, portfolio)
                    for (row in gainsReport.rows) {
                        csv.writeNext(
                            arrayOf(
                                row.sellDate.toString(),
                                row.buyDate?.toString().orEmpty(),
                                row.assetName,
                                row.assetClassLabel,
                                row.assetCategory,
                                row.classification,
                                row.holdingDays?.toString().orEmpty(),
                                row.holdingThresholdDays?.toString().orEmpty(),
                                row.taxRuleDescription,
                                formatQty(row.quantitySold),
                                formatMoney(row.costBasis),
                                formatMoney(row.proceeds),
                                formatMoney(row.realizedGain),
                                formatMoney(row.stcgAmount),
                                formatMoney(row.ltcgAmount),
                                row.currency,
                                row.broker,
                                row.transactionId,
                                formatMoney(row.taxableGain),
                                row.estimatedTax?.let(::formatMoney).orEmpty(),
                                row.taxRuleVersion,
                                if (row.isProvisionalTax) "YES" else "NO",
                            ),
                        )
                        rowCount++
                    }
                }
            }
            rawCsv.flush()
        }

        return CsvReportExportResult(
            reportType = reportType,
            rowCount = rowCount,
            fileName = getDefaultFileName(reportType),
        )
    }

    private fun formatQty(value: BigDecimal): String =
        value.stripTrailingZeros().toPlainString()

    private fun formatMoney(value: BigDecimal): String =
        value.setScale(2, RoundingMode.HALF_UP).toPlainString()

    private fun formatUnitCost(value: BigDecimal): String {
        val absVal = value.abs()
        return if (absVal > BigDecimal.ZERO && absVal < BigDecimal.ONE) {
            value.setScale(8, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
        } else {
            value.setScale(2, RoundingMode.HALF_UP).toPlainString()
        }
    }

    private fun formatIdentifiers(identifiersJson: String): String {
        val obj = runCatching { JSONObject(identifiersJson) }.getOrNull() ?: return ""
        return obj.keys().asSequence()
            .mapNotNull { key ->
                val v = obj.optString(key).trim()
                if (v.isNotBlank()) "$key=$v" else null
            }
            .joinToString("; ")
    }

    private companion object {
        val NUMERIC_CELL_REGEX = Regex("^-\\d+(\\.\\d+)?$")
        val LIABILITY_TRANSACTION_TYPES = setOf(
            TransactionType.FEE,
            TransactionType.TAX,
            TransactionType.CHARGE,
        )

        fun sanitizeCsvCell(value: String): String {
            if (value.isEmpty()) return value
            val first = value[0]
            if (first == '=' || first == '+' || first == '@' || first == '\t' || first == '\r' || first == '\n') {
                return "'$value"
            }
            if (first == '-' && !NUMERIC_CELL_REGEX.matches(value.trim())) {
                return "'$value"
            }
            return value
        }
    }
}
