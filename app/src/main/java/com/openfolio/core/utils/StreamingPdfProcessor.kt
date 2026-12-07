package com.openfolio.core.utils

import android.content.Context
import android.graphics.BitmapFactory
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.openfolio.core.data.local.LocalFileCrypto
import com.openfolio.core.data.local.PageLineBox
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.rendering.ImageType
import com.tom_roush.pdfbox.rendering.PDFRenderer
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

data class PdfPageContent(
    val pageNumber: Int,
    val totalPages: Int,
    val text: String,
    val usedOcr: Boolean,
    val ocrLimitReached: Boolean = false,
    val lineBoxes: List<PageLineBox> = emptyList(),
)

data class ImageOcrExtractionResult(
    val text: String,
    val lineBoxes: List<PageLineBox> = emptyList(),
)

data class StreamingPdfResult(
    val totalPages: Int,
    val ocrPagesProcessed: Int,
    val ocrLimitExceeded: Boolean,
)

/**
 * Memory-bounded, page-by-page PDF and OCR processor.
 *
 * Uses PDFBox mixed memory mode (8 MB RAM cap spilling to disk scratch), processes one page at a time,
 * lazily initializes PDFRenderer and ML Kit TextRecognition only for low-text pages, renders RGB_565
 * bitmaps, recycles bitmaps immediately, and respects coroutine cancellation between pages.
 */
@Singleton
class StreamingPdfProcessor @Inject constructor(
    @ApplicationContext private val context: Context,
    private val fileCrypto: LocalFileCrypto? = null,
) {
    suspend fun processPages(
        file: File,
        password: String? = null,
        maxOcrPages: Int = DEFAULT_MAX_OCR_PAGES,
        onPage: suspend (PdfPageContent) -> Unit,
    ): StreamingPdfResult = withContext(Dispatchers.IO) {
        val scratchRoot = File(context.cacheDir, SCRATCH_DIR_NAME).apply { mkdirs() }
        cleanupStaleScratch(scratchRoot)
        val jobScratch = File(scratchRoot, UUID.randomUUID().toString()).apply { mkdirs() }
        val memorySetting = MemoryUsageSetting.setupMixed(MAX_PDF_MAIN_MEMORY_BYTES)
            .setTempDir(jobScratch)

        var recognizer: TextRecognizer? = null
        try {
            val document = loadDocument(file, password, memorySetting)
            document.use { doc ->
                val totalPages = doc.numberOfPages
                val stripper = BoundingBoxPdfTextStripper().apply {
                    sortByPosition = true
                    suppressDuplicateOverlappingText = true
                }
                var renderer: PDFRenderer? = null
                var ocrPagesUsed = 0
                var ocrLimitExceeded = false

                for (pageNumber in 1..totalPages) {
                    currentCoroutineContext().ensureActive()
                    val pdPage = doc.getPage(pageNumber - 1)
                    val cropBox = pdPage.cropBox ?: pdPage.mediaBox
                    stripper.prepareForPage(
                        pageNumber = pageNumber,
                        pageWidth = cropBox?.width ?: 595f,
                        pageHeight = cropBox?.height ?: 842f,
                    )
                    stripper.startPage = pageNumber
                    stripper.endPage = pageNumber
                    val digitalText = stripper.getText(doc)
                    var resolvedText = digitalText
                    var resolvedBoxes = stripper.collectedLineBoxes()
                    var usedOcr = false
                    var limitHitOnPage = false

                    if (digitalText.trim().length < MIN_DIGITAL_TEXT_LENGTH) {
                        if (ocrPagesUsed < maxOcrPages) {
                            ocrPagesUsed++
                            usedOcr = true
                            val activeRenderer = renderer ?: PDFRenderer(doc).also { renderer = it }
                            val activeRecognizer = recognizer
                                ?: TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                                    .also { recognizer = it }

                            val bitmap = activeRenderer.renderImageWithDPI(
                                pageNumber - 1,
                                OCR_DPI,
                                ImageType.RGB,
                            )
                            try {
                                currentCoroutineContext().ensureActive()
                                val visionText = activeRecognizer
                                    .process(InputImage.fromBitmap(bitmap, 0))
                                    .awaitCancellable()
                                val ocrText = reconstructLinesFromVisionText(visionText)
                                val ocrBoxes = extractVisionLineBoxes(
                                    visionText = visionText,
                                    pageNumber = pageNumber,
                                    imageWidth = bitmap.width,
                                    imageHeight = bitmap.height,
                                )
                                resolvedText = when {
                                    ocrText.isNotBlank() && digitalText.isNotBlank() -> "$digitalText\n$ocrText"
                                    ocrText.isNotBlank() -> ocrText
                                    else -> digitalText
                                }
                                if (ocrBoxes.isNotEmpty()) {
                                    resolvedBoxes = ocrBoxes
                                }
                            } finally {
                                bitmap.recycle()
                            }
                        } else {
                            ocrLimitExceeded = true
                            limitHitOnPage = true
                        }
                    }

                    onPage(
                        PdfPageContent(
                            pageNumber = pageNumber,
                            totalPages = totalPages,
                            text = resolvedText,
                            usedOcr = usedOcr,
                            ocrLimitReached = limitHitOnPage,
                            lineBoxes = resolvedBoxes,
                        ),
                    )
                }

                StreamingPdfResult(
                    totalPages = totalPages,
                    ocrPagesProcessed = ocrPagesUsed,
                    ocrLimitExceeded = ocrLimitExceeded,
                )
            }
        } finally {
            try {
                recognizer?.close()
            } catch (_: Exception) {
            }
            jobScratch.deleteRecursively()
        }
    }

    suspend fun extractImageText(file: File): String = extractImageTextWithBoxes(file).text

    suspend fun extractImageTextWithBoxes(file: File): ImageOcrExtractionResult = withContext(Dispatchers.IO) {
        currentCoroutineContext().ensureActive()
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val bitmap = (fileCrypto?.openPlaintextInputStream(file) ?: FileInputStream(file)).use { stream ->
            BitmapFactory.decodeStream(stream)
        } ?: throw IOException("Unable to decode image for OCR.")
        try {
            val image = InputImage.fromBitmap(bitmap, 0)
            val visionText = recognizer.process(image).awaitCancellable()
            ImageOcrExtractionResult(
                text = reconstructLinesFromVisionText(visionText),
                lineBoxes = extractVisionLineBoxes(
                    visionText = visionText,
                    pageNumber = 1,
                    imageWidth = bitmap.width,
                    imageHeight = bitmap.height,
                ),
            )
        } finally {
            bitmap.recycle()
            try {
                recognizer.close()
            } catch (_: Exception) {
            }
        }
    }

    private fun loadDocument(
        file: File,
        password: String?,
        memorySetting: MemoryUsageSetting,
    ): PDDocument {
        val crypto = fileCrypto
        return try {
            if (crypto != null && crypto.isEncrypted(file)) {
                crypto.openPlaintextInputStream(file).use { stream ->
                    if (password.isNullOrBlank()) {
                        PDDocument.load(stream, memorySetting)
                    } else {
                        PDDocument.load(stream, password, memorySetting)
                    }
                }
            } else if (password.isNullOrBlank()) {
                PDDocument.load(file, memorySetting)
            } else {
                PDDocument.load(file, password, memorySetting)
            }
        } catch (e: Exception) {
            val isPassword = e is InvalidPasswordException ||
                e.message?.contains("password", ignoreCase = true) == true ||
                e.cause is InvalidPasswordException
            if (isPassword) {
                if (e is InvalidPasswordException) throw e
                throw IOException("This PDF is password-protected. Please enter password.", e)
            }
            throw e
        }
    }

    internal fun cleanupStaleScratch(scratchRoot: File, maxAgeMillis: Long = STALE_SCRATCH_MAX_AGE_MS) {
        val children = scratchRoot.listFiles() ?: return
        val cutoff = System.currentTimeMillis() - maxAgeMillis
        for (child in children) {
            if (child.lastModified() < cutoff) {
                child.deleteRecursively()
            }
        }
    }

    internal companion object {
        const val MAX_PDF_MAIN_MEMORY_BYTES = 8L * 1024L * 1024L
        const val MIN_DIGITAL_TEXT_LENGTH = 40
        const val DEFAULT_MAX_OCR_PAGES = 150
        const val OCR_DPI = 150f
        const val SCRATCH_DIR_NAME = "pdfbox_scratch"
        const val STALE_SCRATCH_MAX_AGE_MS = 6L * 60L * 60L * 1000L

        fun reconstructLinesFromVisionText(visionText: Text): String {
            val allLines = mutableListOf<Text.Line>()
            for (block in visionText.textBlocks) {
                allLines.addAll(block.lines)
            }
            if (allLines.isEmpty()) {
                return visionText.text
            }
            val withBounds = allLines.filter { it.boundingBox != null && it.text.isNotBlank() }
            if (withBounds.isEmpty()) {
                return visionText.text
            }

            val sortedByY = withBounds.sortedWith(
                compareBy<Text.Line> { it.boundingBox!!.centerY() }
                    .thenBy { it.boundingBox!!.left },
            )
            val visualRows = mutableListOf<MutableList<Text.Line>>()
            val rowBounds = mutableListOf<Pair<Float, Float>>()

            for (line in sortedByY) {
                val box = line.boundingBox!!
                val centerY = box.centerY().toFloat()
                var matchedRowIdx = -1
                for (i in visualRows.lastIndex downTo 0) {
                    val (top, bottom) = rowBounds[i]
                    val rowHeight = (bottom - top).coerceAtLeast(8f)
                    val tolerance = rowHeight * 0.45f
                    if (centerY in (top - tolerance)..(bottom + tolerance)) {
                        matchedRowIdx = i
                        break
                    }
                    if (centerY - bottom > rowHeight * 1.5f) {
                        break
                    }
                }
                if (matchedRowIdx >= 0) {
                    visualRows[matchedRowIdx].add(line)
                    val (oldTop, oldBottom) = rowBounds[matchedRowIdx]
                    rowBounds[matchedRowIdx] = minOf(oldTop, box.top.toFloat()) to maxOf(oldBottom, box.bottom.toFloat())
                } else {
                    visualRows.add(mutableListOf(line))
                    rowBounds.add(box.top.toFloat() to box.bottom.toFloat())
                }
            }

            return visualRows.joinToString("\n") { row ->
                row.sortedBy { it.boundingBox!!.left }
                    .joinToString("  ") { it.text.trim() }
            }
        }

        fun extractVisionLineBoxes(
            visionText: Text,
            pageNumber: Int,
            imageWidth: Int,
            imageHeight: Int,
        ): List<PageLineBox> {
            val w = imageWidth.coerceAtLeast(1).toFloat()
            val h = imageHeight.coerceAtLeast(1).toFloat()
            val out = mutableListOf<PageLineBox>()
            for (block in visionText.textBlocks) {
                for (line in block.lines) {
                    val box = line.boundingBox ?: continue
                    val cleanText = line.text.trim()
                    if (cleanText.isBlank()) continue
                    val l = (box.left / w).coerceIn(0f, 1f)
                    val t = (box.top / h).coerceIn(0f, 1f)
                    val r = (box.right / w).coerceIn(0f, 1f)
                    val b = (box.bottom / h).coerceIn(0f, 1f)
                    if (r > l && b > t) {
                        out.add(PageLineBox(pageNumber, cleanText, l, t, r, b))
                    }
                }
            }
            return out
        }
    }

    private class BoundingBoxPdfTextStripper : PDFTextStripper() {
        private var currentPageNumber = 1
        private var pageW = 595f
        private var pageH = 842f
        private val boxes = mutableListOf<PageLineBox>()

        fun prepareForPage(pageNumber: Int, pageWidth: Float, pageHeight: Float) {
            currentPageNumber = pageNumber
            pageW = pageWidth.coerceAtLeast(1f)
            pageH = pageHeight.coerceAtLeast(1f)
            boxes.clear()
        }

        fun collectedLineBoxes(): List<PageLineBox> = boxes.toList()

        override fun writeString(text: String?, textPositions: MutableList<TextPosition>?) {
            super.writeString(text, textPositions)
            if (text.isNullOrBlank() || textPositions.isNullOrEmpty()) return
            var minX = Float.MAX_VALUE
            var maxX = 0f
            var minY = Float.MAX_VALUE
            var maxY = 0f
            for (pos in textPositions) {
                val x = pos.xDirAdj
                val yBottom = pos.yDirAdj
                val yTop = yBottom - pos.heightDir.coerceAtLeast(6f)
                val xEnd = x + pos.widthDirAdj.coerceAtLeast(1f)
                if (x < minX) minX = x
                if (xEnd > maxX) maxX = xEnd
                if (yTop < minY) minY = yTop
                if (yBottom > maxY) maxY = yBottom
            }
            if (minX < maxX && minY < maxY) {
                val l = (minX / pageW).coerceIn(0f, 1f)
                val t = (minY / pageH).coerceIn(0f, 1f)
                val r = (maxX / pageW).coerceIn(0f, 1f)
                val b = (maxY / pageH).coerceIn(0f, 1f)
                if (r > l && b > t) {
                    boxes.add(
                        PageLineBox(
                            page = currentPageNumber,
                            text = text.trim(),
                            left = l,
                            top = t,
                            right = r,
                            bottom = b,
                        ),
                    )
                }
            }
        }
    }
}
