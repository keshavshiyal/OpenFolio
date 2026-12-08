package com.openfolio.feature.review

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.openfolio.core.data.local.LocalFileCrypto
import com.openfolio.core.data.local.NormalizedBoundingBox
import com.openfolio.core.ui.components.withTabularFigures
import com.openfolio.core.ui.theme.LocalOpenFolioColors
import java.io.File
import java.io.FileInputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

fun calculateInSampleSize(
    options: BitmapFactory.Options,
    reqWidth: Int,
    reqHeight: Int,
): Int {
    val height = options.outHeight
    val width = options.outWidth
    var inSampleSize = 1

    if (height > reqHeight || width > reqWidth) {
        val halfHeight = height / 2
        val halfWidth = width / 2

        while ((halfHeight / inSampleSize) >= reqHeight && (halfWidth / inSampleSize) >= reqWidth) {
            inSampleSize *= 2
        }
    }

    return inSampleSize.coerceAtLeast(1)
}

fun decodeSampledBitmapFromFile(
    filePath: String,
    reqWidth: Int = 1080,
    reqHeight: Int = 1920,
    fileCrypto: LocalFileCrypto? = null,
): Bitmap? {
    val file = File(filePath)
    if (!file.exists() || !file.canRead()) return null

    fun openStream() = fileCrypto?.openPlaintextInputStream(file) ?: FileInputStream(file)

    val options = BitmapFactory.Options().apply {
        inJustDecodeBounds = true
    }
    openStream().use { stream ->
        BitmapFactory.decodeStream(stream, null, options)
    }
    if (options.outWidth <= 0 || options.outHeight <= 0) {
        return null
    }

    options.inSampleSize = calculateInSampleSize(options, reqWidth, reqHeight)
    options.inJustDecodeBounds = false
    return openStream().use { stream ->
        BitmapFactory.decodeStream(stream, null, options)
    }
}

class PdfResourceHolder(
    val bitmap: Bitmap,
    val pageCount: Int = 1,
    val renderer: PdfRenderer? = null,
    val pfd: ParcelFileDescriptor? = null,
) {
    fun close() {
        if (!bitmap.isRecycled) bitmap.recycle()
        try { renderer?.close() } catch (_: Exception) {}
        try { pfd?.close() } catch (_: Exception) {}
    }
}

fun renderPdfFirstPage(
    filePath: String,
    password: String? = null,
    maxWidth: Int = 1440,
    maxHeight: Int = 1920,
    fileCrypto: LocalFileCrypto? = null,
    scratchDir: File? = null,
): PdfResourceHolder = renderPdfPage(
    filePath = filePath,
    pageNumber = 1,
    password = password,
    maxWidth = maxWidth,
    maxHeight = maxHeight,
    fileCrypto = fileCrypto,
    scratchDir = scratchDir,
)

fun renderPdfPage(
    filePath: String,
    pageNumber: Int = 1,
    password: String? = null,
    maxWidth: Int = 1440,
    maxHeight: Int = 1920,
    fileCrypto: LocalFileCrypto? = null,
    scratchDir: File? = null,
): PdfResourceHolder {
    val sourceFile = File(filePath)
    if (!sourceFile.exists() || !sourceFile.canRead()) {
        throw IllegalArgumentException("PDF file does not exist or is unreadable: $filePath")
    }

    val tempScratch = scratchDir ?: sourceFile.parentFile ?: File(".")
    return if (fileCrypto != null) {
        fileCrypto.withDecryptedTempFile(sourceFile, tempScratch, "pdf") { readableFile ->
            renderPdfPageFromReadableFile(readableFile, filePath, pageNumber, password, maxWidth, maxHeight)
        }
    } else {
        renderPdfPageFromReadableFile(sourceFile, filePath, pageNumber, password, maxWidth, maxHeight)
    }
}

private fun renderPdfPageFromReadableFile(
    readableFile: File,
    filePath: String,
    pageNumber: Int,
    password: String?,
    maxWidth: Int,
    maxHeight: Int,
): PdfResourceHolder {
    if (password.isNullOrBlank()) {
        val pfd = runCatching {
            ParcelFileDescriptor.open(readableFile, ParcelFileDescriptor.MODE_READ_ONLY)
        }.getOrNull()
        if (pfd != null) {
            try {
                val renderer = PdfRenderer(pfd)
                try {
                    val count = renderer.pageCount
                    if (count > 0) {
                        val pageIdx = (pageNumber - 1).coerceIn(0, count - 1)
                        val page = renderer.openPage(pageIdx)
                        try {
                            val scale = minOf(
                                maxWidth.toFloat() / page.width.coerceAtLeast(1),
                                maxHeight.toFloat() / page.height.coerceAtLeast(1),
                                2f,
                            ).coerceAtLeast(1f)
                            val bitmapWidth = (page.width * scale).toInt().coerceAtLeast(1)
                            val bitmapHeight = (page.height * scale).toInt().coerceAtLeast(1)
                            val bitmap = Bitmap.createBitmap(
                                bitmapWidth,
                                bitmapHeight,
                                Bitmap.Config.ARGB_8888,
                            )
                            try {
                                val canvas = Canvas(bitmap)
                                canvas.drawColor(Color.WHITE)
                                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                return PdfResourceHolder(bitmap, count, null, null)
                            } catch (t: Throwable) {
                                if (!bitmap.isRecycled) bitmap.recycle()
                                throw t
                            }
                        } finally {
                            page.close()
                        }
                    }
                } finally {
                    try { renderer.close() } catch (_: Exception) {}
                }
            } catch (_: Exception) {
            } finally {
                try { pfd.close() } catch (_: Exception) {}
            }
        }
    }

    val doc = if (password.isNullOrBlank()) {
        com.tom_roush.pdfbox.pdmodel.PDDocument.load(readableFile)
    } else {
        com.tom_roush.pdfbox.pdmodel.PDDocument.load(readableFile, password)
    }
    return doc.use { pdDoc ->
        val count = pdDoc.numberOfPages
        if (count == 0) {
            throw IllegalArgumentException("PDF has no pages: $filePath")
        }
        val pageIdx = (pageNumber - 1).coerceIn(0, count - 1)
        val pdfBoxRenderer = com.tom_roush.pdfbox.rendering.PDFRenderer(pdDoc)
        val bitmap = pdfBoxRenderer.renderImageWithDPI(pageIdx, 150f)
        PdfResourceHolder(bitmap, count, null, null)
    }
}

@Composable
fun PdfPreview(
    filePath: String,
    modifier: Modifier = Modifier,
    password: String? = null,
    targetPage: Int? = null,
    highlightBox: NormalizedBoundingBox? = null,
    onPasswordSubmitted: ((String) -> Unit)? = null,
    onPreviewUnlocked: ((String) -> Unit)? = null,
) {
    val colors = LocalOpenFolioColors.current
    val appContext = LocalContext.current.applicationContext
    val fileCrypto = remember(appContext) { LocalFileCrypto(appContext) }
    val scratchDir = remember(appContext) { File(appContext.cacheDir, LocalFileCrypto.DEC_TEMP_DIR_NAME) }

    var localPassword by rememberSaveable(filePath) { mutableStateOf<String?>(null) }
    val effectivePassword = password?.takeIf { it.isNotBlank() } ?: localPassword

    var currentPage by remember(filePath, effectivePassword) { mutableIntStateOf(targetPage?.coerceAtLeast(1) ?: 1) }
    var pageCount by remember(filePath, effectivePassword) { mutableIntStateOf(1) }
    var resourceHolder by remember(filePath, effectivePassword) { mutableStateOf<PdfResourceHolder?>(null) }
    var isLoading by remember(filePath, effectivePassword, currentPage) { mutableStateOf(true) }
    var errorMessage by remember(filePath, effectivePassword, currentPage) { mutableStateOf<String?>(null) }
    var requiresPassword by remember(filePath, effectivePassword, currentPage) { mutableStateOf(false) }
    var inlinePasswordInput by remember(filePath) { mutableStateOf("") }
    var inlinePasswordVisible by rememberSaveable(filePath) { mutableStateOf(false) }
    var inlinePasswordError by remember(filePath, effectivePassword) { mutableStateOf<String?>(null) }

    LaunchedEffect(targetPage) {
        if (targetPage != null && targetPage >= 1 && targetPage != currentPage) {
            currentPage = targetPage
        }
    }

    DisposableEffect(filePath, effectivePassword) {
        onDispose {
            resourceHolder?.close()
            resourceHolder = null
        }
    }

    LaunchedEffect(filePath, effectivePassword, currentPage) {
        isLoading = true
        errorMessage = null
        requiresPassword = false
        var pendingHolder: PdfResourceHolder? = null
        try {
            withContext(Dispatchers.IO) {
                coroutineContext.ensureActive()
                val result = renderPdfPage(
                    filePath = filePath,
                    pageNumber = currentPage,
                    password = effectivePassword,
                    fileCrypto = fileCrypto,
                    scratchDir = scratchDir,
                )
                if (!coroutineContext.isActive) {
                    result.close()
                    throw CancellationException()
                }
                pendingHolder = result
            }
            val completed = pendingHolder
            pendingHolder = null
            resourceHolder?.close()
            resourceHolder = completed
            if (completed != null) {
                pageCount = completed.pageCount.coerceAtLeast(1)
                if (currentPage > pageCount) currentPage = pageCount
            }
            inlinePasswordError = null
            val acceptedPassword = effectivePassword
            if (!acceptedPassword.isNullOrBlank()) {
                onPreviewUnlocked?.invoke(acceptedPassword)
            }
        } catch (ce: CancellationException) {
            pendingHolder?.close()
            throw ce
        } catch (ex: Exception) {
            pendingHolder?.close()
            val isPasswordError = ex is com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException ||
                ex.cause is com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException ||
                ex.message?.contains("password", ignoreCase = true) == true
            if (isPasswordError) {
                requiresPassword = true
                if (!effectivePassword.isNullOrBlank()) {
                    inlinePasswordError = "Incorrect password. Please try again."
                }
            } else {
                errorMessage = "Preview unavailable"
            }
        } finally {
            isLoading = false
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        when {
            isLoading && resourceHolder == null -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(28.dp),
                        color = colors.brand,
                        strokeWidth = 2.dp,
                    )
                }
            }
            requiresPassword -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(
                        modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = colors.surface,
                        shadowElevation = 1.dp,
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Lock,
                                    contentDescription = null,
                                    tint = colors.brand,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = "Password Required to Preview",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = colors.content,
                                )
                            }
                            OutlinedTextField(
                                value = inlinePasswordInput,
                                onValueChange = {
                                    inlinePasswordInput = it
                                    inlinePasswordError = null
                                },
                                label = { Text("PDF Password") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                visualTransformation = if (inlinePasswordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                                trailingIcon = {
                                    val icon = if (inlinePasswordVisible) Icons.Filled.Visibility else Icons.Filled.VisibilityOff
                                    IconButton(onClick = { inlinePasswordVisible = !inlinePasswordVisible }) {
                                        Icon(icon, contentDescription = if (inlinePasswordVisible) "Hide password" else "Show password")
                                    }
                                },
                                isError = !inlinePasswordError.isNullOrBlank(),
                                supportingText = if (!inlinePasswordError.isNullOrBlank()) {
                                    { Text(inlinePasswordError!!, color = colors.lossGlyph) }
                                } else null,
                            )
                            Button(
                                onClick = {
                                    val trimmed = inlinePasswordInput.trim()
                                    if (trimmed.isNotEmpty()) {
                                        localPassword = trimmed
                                        onPasswordSubmitted?.invoke(trimmed)
                                    }
                                },
                                enabled = inlinePasswordInput.isNotBlank(),
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colors.brand,
                                    contentColor = colors.onAccent,
                                ),
                            ) {
                                Text("Unlock Preview")
                            }
                        }
                    }
                }
            }
            errorMessage != null || resourceHolder == null -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = errorMessage ?: "Preview unavailable",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.muted,
                    )
                }
            }
            else -> {
                val activeHighlight = highlightBox?.takeIf { it.page == currentPage }
                ZoomableBitmapPreview(
                    bitmap = resourceHolder!!.bitmap,
                    highlightBox = activeHighlight,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        if (pageCount > 1 && resourceHolder != null) {
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 8.dp),
                shape = CircleShape,
                color = colors.surface.copy(alpha = 0.92f),
                shadowElevation = 2.dp,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    IconButton(
                        onClick = { if (currentPage > 1) currentPage-- },
                        enabled = currentPage > 1,
                        modifier = Modifier.size(30.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = "Previous page",
                            tint = if (currentPage > 1) colors.content else colors.muted.copy(alpha = 0.4f),
                        )
                    }
                    Text(
                        text = "Page $currentPage / $pageCount",
                        style = MaterialTheme.typography.labelSmall.withTabularFigures(),
                        color = colors.content,
                        modifier = Modifier.padding(horizontal = 6.dp),
                    )
                    IconButton(
                        onClick = { if (currentPage < pageCount) currentPage++ },
                        enabled = currentPage < pageCount,
                        modifier = Modifier.size(30.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = "Next page",
                            tint = if (currentPage < pageCount) colors.content else colors.muted.copy(alpha = 0.4f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ImagePreview(
    filePath: String,
    modifier: Modifier = Modifier,
    highlightBox: NormalizedBoundingBox? = null,
) {
    val colors = LocalOpenFolioColors.current
    val appContext = LocalContext.current.applicationContext
    val fileCrypto = remember(appContext) { LocalFileCrypto(appContext) }
    var isLoading by remember(filePath) { mutableStateOf(true) }
    var errorMessage by remember(filePath) { mutableStateOf<String?>(null) }
    var bitmap by remember(filePath) { mutableStateOf<Bitmap?>(null) }

    DisposableEffect(filePath) {
        onDispose {
            bitmap?.let { if (!it.isRecycled) it.recycle() }
        }
    }

    LaunchedEffect(filePath) {
        isLoading = true
        errorMessage = null
        var pendingBitmap: Bitmap? = null
        try {
            withContext(Dispatchers.IO) {
                coroutineContext.ensureActive()
                val result = decodeSampledBitmapFromFile(filePath, fileCrypto = fileCrypto)
                if (!coroutineContext.isActive) {
                    result?.let { if (!it.isRecycled) it.recycle() }
                    throw CancellationException()
                }
                pendingBitmap = result
            }
            val completed = pendingBitmap
            pendingBitmap = null
            if (completed != null) {
                bitmap?.let { if (!it.isRecycled) it.recycle() }
                bitmap = completed
            } else {
                errorMessage = "Preview unavailable"
            }
        } catch (ce: CancellationException) {
            pendingBitmap?.let { if (!it.isRecycled) it.recycle() }
            throw ce
        } catch (_: Exception) {
            pendingBitmap?.let { if (!it.isRecycled) it.recycle() }
            errorMessage = "Preview unavailable"
        } finally {
            isLoading = false
        }
    }

    when {
        isLoading -> {
            Box(
                modifier = modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(28.dp),
                    color = colors.brand,
                    strokeWidth = 2.dp,
                )
            }
        }
        errorMessage != null || bitmap == null -> {
            Box(
                modifier = modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = errorMessage ?: "Preview unavailable",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.muted,
                )
            }
        }
        else -> {
            ZoomableBitmapPreview(
                bitmap = bitmap!!,
                highlightBox = highlightBox,
                modifier = modifier,
            )
        }
    }
}

@Composable
private fun ZoomableBitmapPreview(
    bitmap: Bitmap,
    modifier: Modifier = Modifier,
    highlightBox: NormalizedBoundingBox? = null,
) {
    val colors = LocalOpenFolioColors.current
    var scale by remember(bitmap) { mutableFloatStateOf(1f) }
    var offset by remember(bitmap) { mutableStateOf(Offset.Zero) }
    val brandHighlightColor = colors.brand

    Box(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
            .pointerInput(bitmap) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val newScale = (scale * zoom).coerceIn(1f, 4f)
                    scale = newScale
                    if (newScale > 1f) {
                        offset += pan
                    } else {
                        offset = Offset.Zero
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    scaleX = scale,
                    scaleY = scale,
                    translationX = offset.x,
                    translationY = offset.y,
                ),
        ) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = "Document preview",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
            if (highlightBox != null) {
                ComposeCanvas(modifier = Modifier.fillMaxSize()) {
                    val bmpW = bitmap.width.coerceAtLeast(1).toFloat()
                    val bmpH = bitmap.height.coerceAtLeast(1).toFloat()
                    val containerRatio = size.width / size.height.coerceAtLeast(1f)
                    val bitmapRatio = bmpW / bmpH

                    val (drawnW, drawnH) = if (bitmapRatio > containerRatio) {
                        size.width to (size.width / bitmapRatio)
                    } else {
                        (size.height * bitmapRatio) to size.height
                    }
                    val originX = (size.width - drawnW) / 2f
                    val originY = (size.height - drawnH) / 2f

                    val pad = 4.dp.toPx()
                    val leftPx = (originX + highlightBox.left * drawnW - pad).coerceAtLeast(originX)
                    val topPx = (originY + highlightBox.top * drawnH - pad).coerceAtLeast(originY)
                    val rightPx = (originX + highlightBox.right * drawnW + pad).coerceAtMost(originX + drawnW)
                    val bottomPx = (originY + highlightBox.bottom * drawnH + pad).coerceAtMost(originY + drawnH)

                    if (rightPx > leftPx && bottomPx > topPx) {
                        val rectOffset = Offset(leftPx, topPx)
                        val rectSize = Size(rightPx - leftPx, bottomPx - topPx)
                        drawRect(
                            color = brandHighlightColor.copy(alpha = 0.22f),
                            topLeft = rectOffset,
                            size = rectSize,
                        )
                        drawRect(
                            color = brandHighlightColor,
                            topLeft = rectOffset,
                            size = rectSize,
                            style = Stroke(width = 2.dp.toPx()),
                        )
                    }
                }
            }
        }
    }
}
