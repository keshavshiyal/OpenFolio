package com.openfolio.core.data.local

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import javax.inject.Inject
import javax.inject.Singleton
import org.json.JSONArray

/**
 * File-backed sidecar storage for extracted document text, keeping multi-megabyte PDF text
 * out of SQLCipher / Room CursorWindow limits while supporting O(1)-memory page-by-page streaming.
 * When [fileCrypto] is provided, sidecar files are encrypted at rest via chunked AES-256-GCM.
 */
@Singleton
class ExtractedTextStore internal constructor(
    private val directory: File,
    private val fileCrypto: LocalFileCrypto? = null,
) {
    @Inject
    constructor(
        @ApplicationContext context: Context,
        fileCrypto: LocalFileCrypto,
    ) : this(File(context.filesDir, DIRECTORY_NAME), fileCrypto)

    internal constructor(context: Context) : this(File(context.filesDir, DIRECTORY_NAME), null)

    internal constructor(directory: File) : this(directory, null)

    fun openWriter(documentId: String): BufferedWriter {
        if (!directory.exists()) {
            directory.mkdirs()
        }
        val target = fileFor(documentId)
        val rawOut = FileOutputStream(target)
        val encryptedOut = fileCrypto?.encryptingOutputStream(rawOut) ?: rawOut
        return BufferedWriter(
            OutputStreamWriter(encryptedOut, Charsets.UTF_8),
            BUFFER_SIZE,
        )
    }

    fun writePage(writer: BufferedWriter, pageNumber: Int, pageText: String) {
        writer.write(PAGE_MARKER_PREFIX)
        writer.write(pageNumber.toString())
        writer.write(PAGE_MARKER_SUFFIX)
        writer.newLine()
        val trimmedEnd = pageText.trimEnd('\r', '\n')
        if (trimmedEnd.isNotEmpty()) {
            writer.write(trimmedEnd)
            writer.newLine()
        }
    }

    inline fun forEachPage(documentId: String, onPage: (pageNumber: Int, pageText: String) -> Unit) {
        val file = fileFor(documentId)
        if (!file.exists()) return
        openReader(file).use { reader ->
            var currentPage = -1
            val buffer = StringBuilder()
            var hasLineInPage = false
            while (true) {
                val line = reader.readLine() ?: break
                val parsedPage = parsePageMarker(line)
                if (parsedPage != null) {
                    if (currentPage > 0) {
                        onPage(currentPage, buffer.toString())
                    }
                    currentPage = parsedPage
                    buffer.setLength(0)
                    hasLineInPage = false
                } else {
                    if (currentPage < 0) {
                        currentPage = 1
                    }
                    if (hasLineInPage) {
                        buffer.append('\n')
                    }
                    buffer.append(line)
                    hasLineInPage = true
                }
            }
            if (currentPage > 0) {
                onPage(currentPage, buffer.toString())
            }
        }
    }

    fun readPagesRange(documentId: String, pageRange: IntRange): Map<Int, String> {
        if (pageRange.isEmpty()) return emptyMap()
        val result = LinkedHashMap<Int, String>()
        forEachPage(documentId) { pageNumber, pageText ->
            if (pageNumber in pageRange) {
                result[pageNumber] = pageText
            }
        }
        return result
    }

    fun getMaxPageNumber(documentId: String): Int {
        val file = fileFor(documentId)
        if (!file.exists()) return 0
        var maxPage = 0
        openReader(file).use { reader ->
            while (true) {
                val line = reader.readLine() ?: break
                val parsed = parsePageMarker(line)
                if (parsed != null && parsed > maxPage) {
                    maxPage = parsed
                }
            }
        }
        return maxPage
    }

    fun readSample(documentId: String, maxChars: Int = 16_000): String {
        if (maxChars <= 0) return ""
        val file = fileFor(documentId)
        if (!file.exists()) return ""
        val sb = StringBuilder(minOf(maxChars, 4096))
        openReader(file).use { reader ->
            while (sb.length < maxChars) {
                val line = reader.readLine() ?: break
                if (parsePageMarker(line) != null) continue
                if (sb.isEmpty() && line.isBlank()) continue
                if (sb.isNotEmpty()) {
                    if (sb.length + 1 >= maxChars) break
                    sb.append('\n')
                }
                val remaining = maxChars - sb.length
                if (line.length <= remaining) {
                    sb.append(line)
                } else {
                    sb.append(line, 0, remaining)
                    break
                }
            }
        }
        return sb.toString()
    }

    fun hasText(documentId: String): Boolean {
        val file = fileFor(documentId)
        if (!file.exists() || file.length() == 0L) return false
        openReader(file).use { reader ->
            while (true) {
                val line = reader.readLine() ?: return false
                if (parsePageMarker(line) == null && line.isNotBlank()) {
                    return true
                }
            }
        }
    }

    fun delete(documentId: String) {
        val file = fileFor(documentId)
        if (file.exists()) {
            file.delete()
        }
        val boundsFile = boundsFileFor(documentId)
        if (boundsFile.exists()) {
            boundsFile.delete()
        }
    }

    fun writeBounds(documentId: String, boundsByPage: Map<Int, List<PageLineBox>>) {
        if (boundsByPage.isEmpty()) return
        if (!directory.exists()) {
            directory.mkdirs()
        }
        val array = JSONArray()
        boundsByPage.keys.sorted().forEach { page ->
            boundsByPage[page].orEmpty().forEach { box ->
                array.put(box.toJsonObject())
            }
        }
        if (array.length() == 0) return
        val target = boundsFileFor(documentId)
        val rawOut = FileOutputStream(target)
        val encryptedOut = fileCrypto?.encryptingOutputStream(rawOut) ?: rawOut
        BufferedWriter(OutputStreamWriter(encryptedOut, Charsets.UTF_8), BUFFER_SIZE).use { writer ->
            writer.write(array.toString())
        }
    }

    fun readBounds(documentId: String): Map<Int, List<PageLineBox>> {
        val target = boundsFileFor(documentId)
        if (!target.exists()) return emptyMap()
        val raw = runCatching {
            openReader(target).use { it.readText() }
        }.getOrNull().orEmpty()
        if (raw.isBlank()) return emptyMap()
        return PageLineBox.fromJsonArray(raw).groupBy { it.page }
    }

    fun pathFor(documentId: String): String = fileFor(documentId).absolutePath

    fun boundsFileFor(documentId: String): File {
        requireValidDocumentId(documentId)
        return File(directory, "$documentId.bounds")
    }

    @PublishedApi
    internal fun openReader(file: File): BufferedReader {
        val input = fileCrypto?.openPlaintextInputStream(file) ?: FileInputStream(file)
        return BufferedReader(InputStreamReader(input, Charsets.UTF_8), BUFFER_SIZE)
    }

    @PublishedApi
    internal fun fileFor(documentId: String): File {
        requireValidDocumentId(documentId)
        return File(directory, "$documentId.txt")
    }

    private fun requireValidDocumentId(documentId: String) {
        require(
            documentId.isNotBlank() &&
                !documentId.contains('/') &&
                !documentId.contains('\\') &&
                !documentId.contains(".."),
        ) {
            "Invalid documentId for sidecar storage: $documentId"
        }
    }

    @PublishedApi
    internal fun parsePageMarker(line: String): Int? {
        val prefix = when {
            line.startsWith(PAGE_MARKER_PREFIX) && line.endsWith(PAGE_MARKER_SUFFIX) -> PAGE_MARKER_PREFIX
            line.startsWith(ALT_PAGE_MARKER_PREFIX) && line.endsWith(PAGE_MARKER_SUFFIX) -> ALT_PAGE_MARKER_PREFIX
            else -> return null
        }
        val numPart = line.substring(prefix.length, line.length - PAGE_MARKER_SUFFIX.length)
        return numPart.toIntOrNull()?.takeIf { it > 0 }
    }

    companion object {
        const val DIRECTORY_NAME = "extracted_text"
        const val PAGE_MARKER_PREFIX = "<<<OPENFOLIO_PAGE:"
        const val ALT_PAGE_MARKER_PREFIX = "<<<PAGE:"
        const val PAGE_MARKER_SUFFIX = ">>>"
        const val BUFFER_SIZE = 32 * 1024
    }
}
