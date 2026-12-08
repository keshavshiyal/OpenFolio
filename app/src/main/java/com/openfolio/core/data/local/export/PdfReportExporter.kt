package com.openfolio.core.data.local.export

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.openfolio.core.data.local.OpenFolioDatabase
import com.openfolio.core.data.repository.SettingsRepository
import java.io.OutputStream
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class PdfReportType(
    val title: String,
    val subtitle: String,
    val filePrefix: String,
) {
    CAPITAL_GAINS(
        title = "Capital Gains Report (STCG / LTCG)",
        subtitle = "FIFO lot-level realized gains applying Equity vs. Non-Equity holding rules",
        filePrefix = "openfolio_capital_gains_report",
    ),
    PORTFOLIO_SNAPSHOT(
        title = "Portfolio Snapshot",
        subtitle = "Executive wealth summary, asset allocation, and active holdings valuation",
        filePrefix = "openfolio_portfolio_snapshot",
    ),
    TRANSACTION_LEDGER(
        title = "Complete Transaction Ledger",
        subtitle = "Chronological transaction history with document provenance",
        filePrefix = "openfolio_transaction_ledger",
    ),
}

data class PdfReportExportResult(
    val reportType: PdfReportType,
    val pageCount: Int,
    val rowCount: Int,
    val fileName: String,
)

interface PdfReportExporter {
    fun getDefaultFileName(reportType: PdfReportType): String

    suspend fun exportReport(
        reportType: PdfReportType,
        outputStream: OutputStream,
    ): PdfReportExportResult
}

@Singleton
class PdfReportExporterImpl @Inject constructor(
    private val database: OpenFolioDatabase,
    private val settingsRepository: SettingsRepository? = null,
    private val reportBuilder: FinancialReportBuilder = FinancialReportBuilder(),
) : PdfReportExporter {

    private val timestampFormatter = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")
        .withZone(ZoneId.systemDefault())

    override fun getDefaultFileName(reportType: PdfReportType): String {
        val stamp = timestampFormatter.format(Instant.now())
        return "${reportType.filePrefix}_$stamp.pdf"
    }

    override suspend fun exportReport(
        reportType: PdfReportType,
        outputStream: OutputStream,
    ): PdfReportExportResult = withContext(Dispatchers.IO) {
        val baseCurrency = settingsRepository?.getBaseCurrency() ?: "INR"
        val snapshot = reportBuilder.loadFromDatabase(database, baseCurrency = baseCurrency)
        val portfolio = reportBuilder.evaluatePortfolio(snapshot)

        val document = PdfDocument()
        val rowCount: Int
        val pageCount: Int
        try {
            val renderResult = when (reportType) {
                PdfReportType.CAPITAL_GAINS -> renderCapitalGainsPdf(
                    document = document,
                    report = reportBuilder.buildCapitalGainsReport(snapshot, portfolio),
                )
                PdfReportType.PORTFOLIO_SNAPSHOT -> renderPortfolioSnapshotPdf(
                    document = document,
                    report = reportBuilder.buildPortfolioSnapshot(snapshot, portfolio),
                )
                PdfReportType.TRANSACTION_LEDGER -> renderTransactionLedgerPdf(
                    document = document,
                    report = reportBuilder.buildTransactionLedger(snapshot),
                )
            }
            pageCount = renderResult.first
            rowCount = renderResult.second
            document.writeTo(outputStream)
            outputStream.flush()
        } finally {
            document.close()
        }

        PdfReportExportResult(
            reportType = reportType,
            pageCount = pageCount,
            rowCount = rowCount,
            fileName = getDefaultFileName(reportType),
        )
    }

    private data class ColumnSpec(
        val header: String,
        val width: Float,
        val alignRight: Boolean = false,
    )

    private data class KpiBox(
        val label: String,
        val value: String,
        val note: String? = null,
        val accentColor: Int = COLOR_TEXT_PRIMARY,
    )

    private fun renderPortfolioSnapshotPdf(
        document: PdfDocument,
        report: PortfolioSnapshotReport,
    ): Pair<Int, Int> {
        val kpis = listOf(
            KpiBox(
                label = "Net Worth (${report.baseCurrency})",
                value = formatPdfAmount(report.netWorth, report.baseCurrency),
                accentColor = COLOR_BRAND_TEAL,
            ),
            KpiBox(
                label = "Total Assets",
                value = formatPdfAmount(report.totalAssets, report.baseCurrency),
            ),
            KpiBox(
                label = "Total Liabilities",
                value = formatPdfAmount(report.totalLiabilities, report.baseCurrency),
                accentColor = if (report.totalLiabilities > BigDecimal.ZERO) COLOR_LOSS else COLOR_TEXT_PRIMARY,
            ),
            KpiBox(
                label = "Unrealized / Realized P&L",
                value = formatPdfSignedAmount(report.totalUnrealizedPnL ?: BigDecimal.ZERO, report.baseCurrency),
                note = "Realized ${formatPdfSignedAmount(report.totalRealizedPnL, report.baseCurrency)}",
                accentColor = if ((report.totalUnrealizedPnL ?: BigDecimal.ZERO) >= BigDecimal.ZERO) COLOR_GAIN else COLOR_LOSS,
            ),
        )

        val allocationSubtitle = if (report.allocations.isEmpty()) {
            "Active Holdings Valuation (XIRR: ${report.portfolioXirrPercent?.let { "${it.setScale(1, RoundingMode.HALF_UP)}%" } ?: "N/A"})"
        } else {
            "Allocation: " + report.allocations.take(5).joinToString(" | ") { "${it.label} ${it.percentage}%" }
        }

        val columns = listOf(
            ColumnSpec("Asset", 142f),
            ColumnSpec("Class", 68f),
            ColumnSpec("Qty", 46f, alignRight = true),
            ColumnSpec("Avg Cost", 62f, alignRight = true),
            ColumnSpec("Invested", 68f, alignRight = true),
            ColumnSpec("Cur Value", 68f, alignRight = true),
            ColumnSpec("Gain / Loss", 69f, alignRight = true),
        )
        val rows = report.holdings.map { h ->
            val gainVal = h.unrealizedPnL ?: h.realizedPnL
            listOf(
                h.assetName,
                h.assetClassLabel,
                formatPdfQty(h.quantity),
                formatPdfMoney(h.averageCost),
                formatPdfMoney(h.investedAmount),
                formatPdfMoney(h.currentValue ?: h.investedAmount) + if (h.currency != report.baseCurrency) " ${h.currency}" else "",
                formatPdfSignedMoney(gainVal),
            )
        }
        val totalPages = renderPagedTableReport(
            document = document,
            title = PdfReportType.PORTFOLIO_SNAPSHOT.title,
            subtitle = allocationSubtitle,
            generatedDate = report.generatedDate.toString(),
            baseCurrency = report.baseCurrency,
            kpis = kpis,
            columns = columns,
            rows = rows,
            emptyMessage = "No active holdings recorded in this vault.",
        )
        return totalPages to rows.size
    }

    private fun renderCapitalGainsPdf(
        document: PdfDocument,
        report: CapitalGainsReport,
    ): Pair<Int, Int> {
        val kpis = listOf(
            KpiBox(
                label = "Equity STCG / LTCG",
                value = formatPdfSignedAmount(report.equityStcgTotal.add(report.equityLtcgTotal), report.baseCurrency),
                note = "ST: ${formatPdfSignedMoney(report.equityStcgTotal)} | LT: ${formatPdfSignedMoney(report.equityLtcgTotal)}",
                accentColor = if (report.equityStcgTotal.add(report.equityLtcgTotal) >= BigDecimal.ZERO) COLOR_GAIN else COLOR_LOSS,
            ),
            KpiBox(
                label = "Non-Equity STCG / LTCG",
                value = formatPdfSignedAmount(report.nonEquityStcgTotal.add(report.nonEquityLtcgTotal), report.baseCurrency),
                note = "ST: ${formatPdfSignedMoney(report.nonEquityStcgTotal)} | LT: ${formatPdfSignedMoney(report.nonEquityLtcgTotal)}",
                accentColor = if (report.nonEquityStcgTotal.add(report.nonEquityLtcgTotal) >= BigDecimal.ZERO) COLOR_GAIN else COLOR_LOSS,
            ),
            KpiBox(
                label = "Total Taxable Gains",
                value = formatPdfSignedAmount(report.totalRealizedGain, report.baseCurrency),
                note = "STCG ${formatPdfSignedMoney(report.totalStcg)} | LTCG ${formatPdfSignedMoney(report.totalLtcg)}",
                accentColor = if (report.totalRealizedGain >= BigDecimal.ZERO) COLOR_BRAND_TEAL else COLOR_LOSS,
            ),
            KpiBox(
                label = "Dividend & Interest",
                value = formatPdfAmount(report.dividendAndInterestIncome, report.baseCurrency),
                note = "Gross income credited",
            ),
        )

        val columns = listOf(
            ColumnSpec("Sell Date", 58f),
            ColumnSpec("Buy Date", 58f),
            ColumnSpec("Asset", 105f),
            ColumnSpec("Rule / Term", 96f),
            ColumnSpec("Qty", 40f, alignRight = true),
            ColumnSpec("Cost", 55f, alignRight = true),
            ColumnSpec("Proceeds", 55f, alignRight = true),
            ColumnSpec("Gain / Loss", 56f, alignRight = true),
        )
        val rows = report.rows.map { r ->
            val termTag = buildString {
                append(r.classification)
                append(" ")
                append(if (r.assetCategory == "Equity") "Eq" else "NonEq")
                r.holdingDays?.let { append(" (${it}d)") }
            }
            listOf(
                r.sellDate.toString(),
                r.buyDate?.toString() ?: "—",
                r.assetName,
                termTag,
                formatPdfQty(r.quantitySold),
                formatPdfMoney(r.costBasis),
                formatPdfMoney(r.proceeds),
                formatPdfSignedMoney(r.realizedGain),
            )
        }
        val totalPages = renderPagedTableReport(
            document = document,
            title = PdfReportType.CAPITAL_GAINS.title,
            subtitle = "FIFO lot matching: Equity (>=365d LTCG), Property/Gold/Listed Debenture (>=730d LTCG), Debt MF (STCG)",
            generatedDate = report.generatedDate.toString(),
            baseCurrency = report.baseCurrency,
            kpis = kpis,
            columns = columns,
            rows = rows,
            emptyMessage = "No realized exits or capital gains events found.",
        )
        return totalPages to rows.size
    }

    private fun renderTransactionLedgerPdf(
        document: PdfDocument,
        report: TransactionLedgerReport,
    ): Pair<Int, Int> {
        val kpis = listOf(
            KpiBox(
                label = "Total Entries",
                value = report.totalCount.toString(),
                note = "Confirmed ledger entries",
                accentColor = COLOR_BRAND_TEAL,
            ),
            KpiBox(
                label = "Total Buys / Inflows",
                value = formatPdfAmount(report.totalBuys, report.baseCurrency),
            ),
            KpiBox(
                label = "Total Sells / Redemptions",
                value = formatPdfAmount(report.totalSells, report.baseCurrency),
            ),
            KpiBox(
                label = "Income & Charges",
                value = formatPdfAmount(report.totalIncome, report.baseCurrency),
                note = "Fees+Tax: ${formatPdfMoney(report.totalCharges)}",
            ),
        )

        val columns = listOf(
            ColumnSpec("Date", 58f),
            ColumnSpec("Asset", 118f),
            ColumnSpec("Type", 66f),
            ColumnSpec("Qty", 46f, alignRight = true),
            ColumnSpec("Price", 56f, alignRight = true),
            ColumnSpec("Net Amt", 66f, alignRight = true),
            ColumnSpec("Fee+Tax", 48f, alignRight = true),
            ColumnSpec("Source", 65f),
        )
        val rows = report.rows.map { row ->
            val charges = row.fees.add(row.taxes)
            listOf(
                row.tradeDate.toString(),
                row.assetName,
                row.type,
                row.quantity?.let(::formatPdfQty) ?: "—",
                row.unitPrice?.let(::formatPdfMoney) ?: "—",
                formatPdfMoney(row.netAmount),
                if (charges > BigDecimal.ZERO) formatPdfMoney(charges) else "0.00",
                row.documentName.ifBlank { row.entrySource },
            )
        }
        val totalPages = renderPagedTableReport(
            document = document,
            title = PdfReportType.TRANSACTION_LEDGER.title,
            subtitle = "Chronological ledger ordered by trade date (ISO YYYY-MM-DD)",
            generatedDate = report.generatedDate.toString(),
            baseCurrency = report.baseCurrency,
            kpis = kpis,
            columns = columns,
            rows = rows,
            emptyMessage = "No confirmed transactions recorded.",
        )
        return totalPages to rows.size
    }

    private fun renderPagedTableReport(
        document: PdfDocument,
        title: String,
        subtitle: String,
        generatedDate: String,
        baseCurrency: String,
        kpis: List<KpiBox>,
        columns: List<ColumnSpec>,
        rows: List<List<String>>,
        emptyMessage: String,
    ): Int {
        val firstPageRowsTop = PAGE_MARGIN + HEADER_BANNER_HEIGHT + 12f + KPI_CARD_HEIGHT + 16f
        val contPageRowsTop = PAGE_MARGIN + CONT_HEADER_HEIGHT + 14f
        val firstCapacity = ((CONTENT_BOTTOM - (firstPageRowsTop + TABLE_HEADER_HEIGHT)) / ROW_HEIGHT)
            .toInt()
            .coerceAtLeast(1)
        val contCapacity = ((CONTENT_BOTTOM - (contPageRowsTop + TABLE_HEADER_HEIGHT)) / ROW_HEIGHT)
            .toInt()
            .coerceAtLeast(1)

        val chunks: List<List<List<String>>> = if (rows.isEmpty()) {
            listOf(emptyList())
        } else {
            val out = mutableListOf<List<List<String>>>()
            var cursor = 0
            val firstSlice = rows.subList(0, minOf(firstCapacity, rows.size))
            out.add(firstSlice)
            cursor = firstSlice.size
            while (cursor < rows.size) {
                val end = minOf(cursor + contCapacity, rows.size)
                out.add(rows.subList(cursor, end))
                cursor = end
            }
            out
        }

        val totalPages = chunks.size
        chunks.forEachIndexed { pageIndex, pageRows ->
            val pageNumber = pageIndex + 1
            val pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
            val page = document.startPage(pageInfo)
            val canvas = page.canvas

            val tableTop = if (pageIndex == 0) {
                drawPrimaryHeaderBanner(canvas, title, subtitle, generatedDate, baseCurrency)
                drawKpiStrip(canvas, kpis, PAGE_MARGIN + HEADER_BANNER_HEIGHT + 12f)
                firstPageRowsTop
            } else {
                drawContinuationHeader(canvas, title, generatedDate, baseCurrency)
                contPageRowsTop
            }

            if (pageRows.isEmpty()) {
                drawEmptyNotice(canvas, tableTop, emptyMessage)
            } else {
                drawTable(canvas, columns, pageRows, tableTop)
            }

            drawPageFooter(canvas, generatedDate, pageNumber, totalPages)
            document.finishPage(page)
        }
        return totalPages
    }

    private fun drawPrimaryHeaderBanner(
        canvas: Canvas,
        title: String,
        subtitle: String,
        generatedDate: String,
        baseCurrency: String,
    ) {
        val rect = RectF(PAGE_MARGIN, PAGE_MARGIN, PAGE_WIDTH - PAGE_MARGIN, PAGE_MARGIN + HEADER_BANNER_HEIGHT)
        val bannerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_BRAND_TEAL
            style = Paint.Style.FILL
        }
        canvas.drawRoundRect(rect, 8f, 8f, bannerPaint)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 15f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_ON_TEAL_MUTED
            textSize = 8.5f
            typeface = Typeface.DEFAULT
        }
        val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 8.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
        }

        canvas.drawText(title, rect.left + 14f, rect.top + 23f, titlePaint)
        canvas.drawText(
            truncateTextToWidth(subtitle, subtitlePaint, rect.width() - 165f),
            rect.left + 14f,
            rect.top + 38f,
            subtitlePaint,
        )
        canvas.drawText("Base: $baseCurrency", rect.right - 14f, rect.top + 22f, metaPaint)
        canvas.drawText("Date: $generatedDate", rect.right - 14f, rect.top + 37f, subtitlePaint.apply { textAlign = Paint.Align.RIGHT })
    }

    private fun drawContinuationHeader(
        canvas: Canvas,
        title: String,
        generatedDate: String,
        baseCurrency: String,
    ) {
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_BRAND_TEAL
            textSize = 11f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_MUTED
            textSize = 8.5f
            textAlign = Paint.Align.RIGHT
        }
        val linePaint = Paint().apply {
            color = COLOR_BORDER
            strokeWidth = 0.8f
        }
        val yText = PAGE_MARGIN + 14f
        canvas.drawText("$title (Continued)", PAGE_MARGIN, yText, titlePaint)
        canvas.drawText("$baseCurrency • $generatedDate", PAGE_WIDTH - PAGE_MARGIN, yText, metaPaint)
        canvas.drawLine(PAGE_MARGIN, PAGE_MARGIN + CONT_HEADER_HEIGHT, PAGE_WIDTH - PAGE_MARGIN, PAGE_MARGIN + CONT_HEADER_HEIGHT, linePaint)
    }

    private fun drawKpiStrip(
        canvas: Canvas,
        kpis: List<KpiBox>,
        topY: Float,
    ) {
        if (kpis.isEmpty()) return
        val gap = 8f
        val availableWidth = CONTENT_WIDTH - gap * (kpis.size - 1)
        val cardWidth = availableWidth / kpis.size

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_SURFACE_SUBTLE
            style = Paint.Style.FILL
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_BORDER
            style = Paint.Style.STROKE
            strokeWidth = 0.8f
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_MUTED
            textSize = 7.5f
            typeface = Typeface.DEFAULT
        }
        val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 11f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val notePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_MUTED
            textSize = 7f
        }

        kpis.forEachIndexed { idx, box ->
            val left = PAGE_MARGIN + idx * (cardWidth + gap)
            val rect = RectF(left, topY, left + cardWidth, topY + KPI_CARD_HEIGHT)
            canvas.drawRoundRect(rect, 6f, 6f, bgPaint)
            canvas.drawRoundRect(rect, 6f, 6f, borderPaint)

            val pad = 8f
            val innerW = cardWidth - pad * 2
            canvas.drawText(truncateTextToWidth(box.label, labelPaint, innerW), left + pad, topY + 14f, labelPaint)
            valuePaint.color = box.accentColor
            canvas.drawText(truncateTextToWidth(box.value, valuePaint, innerW), left + pad, topY + 30f, valuePaint)
            box.note?.let { note ->
                canvas.drawText(truncateTextToWidth(note, notePaint, innerW), left + pad, topY + 42f, notePaint)
            }
        }
    }

    private fun drawTable(
        canvas: Canvas,
        columns: List<ColumnSpec>,
        rows: List<List<String>>,
        topY: Float,
    ) {
        val headerBgPaint = Paint().apply {
            color = COLOR_TABLE_HEADER_BG
            style = Paint.Style.FILL
        }
        val altRowBgPaint = Paint().apply {
            color = COLOR_TABLE_ALT_ROW
            style = Paint.Style.FILL
        }
        val borderPaint = Paint().apply {
            color = COLOR_BORDER
            strokeWidth = 0.6f
        }
        val headerTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_BRAND_TEAL
            textSize = 8f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val cellTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_PRIMARY
            textSize = 7.8f
            typeface = Typeface.DEFAULT
        }

        // Table Header Bar
        canvas.drawRect(PAGE_MARGIN, topY, PAGE_WIDTH - PAGE_MARGIN, topY + TABLE_HEADER_HEIGHT, headerBgPaint)
        canvas.drawLine(PAGE_MARGIN, topY, PAGE_WIDTH - PAGE_MARGIN, topY, borderPaint)
        canvas.drawLine(PAGE_MARGIN, topY + TABLE_HEADER_HEIGHT, PAGE_WIDTH - PAGE_MARGIN, topY + TABLE_HEADER_HEIGHT, borderPaint)

        var xCursor = PAGE_MARGIN
        val headerBaseline = topY + TABLE_HEADER_HEIGHT - 6f
        columns.forEach { col ->
            headerTextPaint.textAlign = if (col.alignRight) Paint.Align.RIGHT else Paint.Align.LEFT
            val textX = if (col.alignRight) xCursor + col.width - CELL_PAD_X else xCursor + CELL_PAD_X
            canvas.drawText(
                truncateTextToWidth(col.header, headerTextPaint, col.width - CELL_PAD_X * 2),
                textX,
                headerBaseline,
                headerTextPaint,
            )
            xCursor += col.width
        }

        var rowY = topY + TABLE_HEADER_HEIGHT
        rows.forEachIndexed { idx, rowValues ->
            if (idx % 2 == 1) {
                canvas.drawRect(PAGE_MARGIN, rowY, PAGE_WIDTH - PAGE_MARGIN, rowY + ROW_HEIGHT, altRowBgPaint)
            }
            var cellX = PAGE_MARGIN
            val baseline = rowY + ROW_HEIGHT - 5.5f
            columns.forEachIndexed { colIdx, col ->
                val raw = rowValues.getOrNull(colIdx).orEmpty()
                cellTextPaint.textAlign = if (col.alignRight) Paint.Align.RIGHT else Paint.Align.LEFT
                val textX = if (col.alignRight) cellX + col.width - CELL_PAD_X else cellX + CELL_PAD_X
                canvas.drawText(
                    truncateTextToWidth(raw, cellTextPaint, col.width - CELL_PAD_X * 2),
                    textX,
                    baseline,
                    cellTextPaint,
                )
                cellX += col.width
            }
            canvas.drawLine(PAGE_MARGIN, rowY + ROW_HEIGHT, PAGE_WIDTH - PAGE_MARGIN, rowY + ROW_HEIGHT, borderPaint)
            rowY += ROW_HEIGHT
        }
    }

    private fun drawEmptyNotice(
        canvas: Canvas,
        topY: Float,
        message: String,
    ) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_MUTED
            textSize = 10f
        }
        canvas.drawText(message, PAGE_MARGIN, topY + 24f, paint)
    }

    private fun drawPageFooter(
        canvas: Canvas,
        generatedDate: String,
        pageNumber: Int,
        totalPages: Int,
    ) {
        val dividerY = PAGE_HEIGHT - FOOTER_HEIGHT
        val linePaint = Paint().apply {
            color = COLOR_BORDER
            strokeWidth = 0.8f
        }
        canvas.drawLine(PAGE_MARGIN, dividerY, PAGE_WIDTH - PAGE_MARGIN, dividerY, linePaint)

        val disclaimerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_MUTED
            textSize = 6.8f
        }
        val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_MUTED
            textSize = 7.2f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        val lines = wrapText(LegalNotices.PDF_FOOTER_DISCLAIMER, disclaimerPaint, CONTENT_WIDTH)
        lines.take(2).forEachIndexed { idx, line ->
            canvas.drawText(line, PAGE_MARGIN, dividerY + 11f + idx * 9.5f, disclaimerPaint)
        }

        val bottomY = PAGE_HEIGHT - 12f
        metaPaint.textAlign = Paint.Align.LEFT
        canvas.drawText("OpenFolio Private Ledger • Generated $generatedDate", PAGE_MARGIN, bottomY, metaPaint)
        metaPaint.textAlign = Paint.Align.RIGHT
        canvas.drawText("Page $pageNumber of $totalPages", PAGE_WIDTH - PAGE_MARGIN, bottomY, metaPaint)
    }

    private fun truncateTextToWidth(text: String, paint: Paint, maxWidth: Float): String {
        if (maxWidth <= 4f || text.isEmpty()) return ""
        if (paint.measureText(text) <= maxWidth) return text
        val ellipsis = "…"
        var low = 0
        var high = text.length
        while (low < high) {
            val mid = (low + high + 1) / 2
            val candidate = text.substring(0, mid) + ellipsis
            if (paint.measureText(candidate) <= maxWidth) {
                low = mid
            } else {
                high = mid - 1
            }
        }
        return if (low > 0) text.substring(0, low) + ellipsis else ellipsis
    }

    private fun wrapText(text: String, paint: Paint, maxWidth: Float): List<String> {
        val words = text.split(" ")
        val lines = mutableListOf<String>()
        var current = StringBuilder()
        for (word in words) {
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (paint.measureText(candidate) <= maxWidth) {
                current = StringBuilder(candidate)
            } else {
                if (current.isNotEmpty()) lines.add(current.toString())
                current = StringBuilder(word)
            }
        }
        if (current.isNotEmpty()) lines.add(current.toString())
        return lines
    }

    private fun formatPdfQty(value: BigDecimal): String =
        value.setScale(4, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

    private fun formatPdfMoney(value: BigDecimal): String =
        value.setScale(2, RoundingMode.HALF_UP).toPlainString()

    private fun formatPdfSignedMoney(value: BigDecimal): String {
        val scaled = value.setScale(2, RoundingMode.HALF_UP)
        return if (scaled > BigDecimal.ZERO) "+${scaled.toPlainString()}" else scaled.toPlainString()
    }

    private fun formatPdfAmount(value: BigDecimal, currency: String): String =
        "$currency ${formatPdfMoney(value)}"

    private fun formatPdfSignedAmount(value: BigDecimal, currency: String): String {
        val scaled = value.setScale(2, RoundingMode.HALF_UP)
        return when {
            scaled > BigDecimal.ZERO -> "+$currency ${scaled.toPlainString()}"
            scaled < BigDecimal.ZERO -> "-$currency ${scaled.abs().toPlainString()}"
            else -> "$currency 0.00"
        }
    }

    private companion object {
        const val PAGE_WIDTH = 595
        const val PAGE_HEIGHT = 842
        const val PAGE_MARGIN = 36f
        const val CONTENT_WIDTH = PAGE_WIDTH - PAGE_MARGIN * 2f
        const val HEADER_BANNER_HEIGHT = 50f
        const val CONT_HEADER_HEIGHT = 22f
        const val KPI_CARD_HEIGHT = 48f
        const val TABLE_HEADER_HEIGHT = 20f
        const val ROW_HEIGHT = 17.5f
        const val FOOTER_HEIGHT = 44f
        const val CONTENT_BOTTOM = PAGE_HEIGHT - FOOTER_HEIGHT - 10f
        const val CELL_PAD_X = 4f

        val COLOR_BRAND_TEAL = Color.rgb(15, 110, 92)       // #0F6E5C
        val COLOR_ON_TEAL_MUTED = Color.rgb(218, 240, 235)
        val COLOR_SURFACE_SUBTLE = Color.rgb(246, 249, 248)
        val COLOR_TABLE_HEADER_BG = Color.rgb(230, 242, 239)
        val COLOR_TABLE_ALT_ROW = Color.rgb(249, 250, 249)
        val COLOR_BORDER = Color.rgb(214, 222, 219)
        val COLOR_TEXT_PRIMARY = Color.rgb(26, 29, 31)      // #1A1D1F
        val COLOR_TEXT_MUTED = Color.rgb(98, 108, 112)
        val COLOR_GAIN = Color.rgb(31, 122, 77)             // #1F7A4D
        val COLOR_LOSS = Color.rgb(169, 50, 38)             // #A93226
    }
}
