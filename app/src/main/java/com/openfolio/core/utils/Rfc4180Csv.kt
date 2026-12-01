package com.openfolio.core.utils

import java.io.BufferedReader
import java.io.Closeable
import java.io.Flushable
import java.io.Reader
import java.io.Writer

/**
 * Streaming RFC-4180 CSV parser that handles quoted fields, escaped quotes (`""`),
 * embedded commas, and embedded CR/LF newlines with bounded per-field memory.
 */
class Rfc4180CsvReader(
    reader: Reader,
    private val separator: Char = ',',
    private val quoteChar: Char = '"',
    private val skipLines: Int = 0,
    private val maxFieldLength: Int = DEFAULT_MAX_FIELD_LENGTH,
) : Closeable {

    private val buffered = if (reader is BufferedReader) reader else BufferedReader(reader)
    private var bomChecked = false
    private var pushedBackChar: Int? = null
    private var initialLinesSkipped = false

    init {
        require(skipLines >= 0) { "skipLines must be non-negative." }
        require(maxFieldLength > 0) { "maxFieldLength must be positive." }
    }

    private fun readChar(): Int {
        val next = pushedBackChar?.also { pushedBackChar = null } ?: buffered.read()
        if (!bomChecked) {
            bomChecked = true
            if (next == UTF8_BOM_INT) {
                return readChar()
            }
        }
        return next
    }

    private fun unreadChar(ch: Int) {
        check(pushedBackChar == null) { "Single-char pushback overflow" }
        pushedBackChar = ch
    }

    private fun ensureInitialLinesSkipped() {
        if (initialLinesSkipped) return
        initialLinesSkipped = true
        repeat(skipLines) {
            readRecordInternal() ?: return
        }
    }

    fun readNext(): List<String>? {
        ensureInitialLinesSkipped()
        return readRecordInternal()
    }

    fun readAll(): List<List<String>> {
        val result = mutableListOf<List<String>>()
        while (true) {
            val row = readNext() ?: break
            result += row
        }
        return result
    }

    private fun readRecordInternal(): List<String>? {
        val firstChar = readChar()
        if (firstChar == -1) return null

        val row = mutableListOf<String>()
        val field = StringBuilder()
        var current = firstChar

        while (true) {
            if (current == quoteChar.code) {
                parseQuotedField(field)
                row += field.toString()
                field.setLength(0)

                val delimiter = readChar()
                when (delimiter) {
                    -1 -> return row
                    separator.code -> {
                        current = readChar()
                        if (current == -1) {
                            row += ""
                            return row
                        }
                    }
                    '\r'.code -> {
                        val peek = readChar()
                        if (peek != '\n'.code && peek != -1) {
                            unreadChar(peek)
                        }
                        return row
                    }
                    '\n'.code -> return row
                    else -> {
                        // Tolerate trailing spaces or stray chars after closing quote before separator/EOL
                        current = delimiter
                        if (!delimiter.toChar().isWhitespace()) {
                            unreadChar(delimiter)
                            val remainder = parseUnquotedRemainder(field)
                            if (row.isNotEmpty()) {
                                row[row.lastIndex] = row.last() + field.toString()
                            }
                            field.setLength(0)
                            when (remainder) {
                                DelimiterResult.EOF, DelimiterResult.EOL -> return row
                                DelimiterResult.SEPARATOR -> {
                                    current = readChar()
                                    if (current == -1) {
                                        row += ""
                                        return row
                                    }
                                }
                            }
                        } else {
                            val skippedResult = consumeUntilDelimiter()
                            when (skippedResult) {
                                DelimiterResult.EOF, DelimiterResult.EOL -> return row
                                DelimiterResult.SEPARATOR -> {
                                    current = readChar()
                                    if (current == -1) {
                                        row += ""
                                        return row
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                unreadChar(current)
                val result = parseUnquotedRemainder(field)
                row += field.toString()
                field.setLength(0)
                when (result) {
                    DelimiterResult.EOF, DelimiterResult.EOL -> return row
                    DelimiterResult.SEPARATOR -> {
                        current = readChar()
                        if (current == -1) {
                            row += ""
                            return row
                        }
                    }
                }
            }
        }
    }

    private fun parseQuotedField(out: StringBuilder) {
        while (true) {
            val ch = readChar()
            if (ch == -1) return
            if (ch == quoteChar.code) {
                val peek = readChar()
                if (peek == quoteChar.code) {
                    appendBounded(out, quoteChar)
                } else {
                    if (peek != -1) {
                        unreadChar(peek)
                    }
                    return
                }
            } else {
                appendBounded(out, ch.toChar())
            }
        }
    }

    private fun parseUnquotedRemainder(out: StringBuilder): DelimiterResult {
        while (true) {
            val ch = readChar()
            when (ch) {
                -1 -> return DelimiterResult.EOF
                separator.code -> return DelimiterResult.SEPARATOR
                '\n'.code -> return DelimiterResult.EOL
                '\r'.code -> {
                    val peek = readChar()
                    if (peek != '\n'.code && peek != -1) {
                        unreadChar(peek)
                    }
                    return DelimiterResult.EOL
                }
                else -> appendBounded(out, ch.toChar())
            }
        }
    }

    private fun consumeUntilDelimiter(): DelimiterResult {
        while (true) {
            val ch = readChar()
            when (ch) {
                -1 -> return DelimiterResult.EOF
                separator.code -> return DelimiterResult.SEPARATOR
                '\n'.code -> return DelimiterResult.EOL
                '\r'.code -> {
                    val peek = readChar()
                    if (peek != '\n'.code && peek != -1) {
                        unreadChar(peek)
                    }
                    return DelimiterResult.EOL
                }
            }
        }
    }

    private fun appendBounded(out: StringBuilder, ch: Char) {
        check(out.length < maxFieldLength) {
            "CSV field exceeds maximum allowed length of $maxFieldLength characters"
        }
        out.append(ch)
    }

    override fun close() {
        buffered.close()
    }

    private enum class DelimiterResult {
        SEPARATOR,
        EOL,
        EOF,
    }

    companion object {
        private const val UTF8_BOM_INT = 0xFEFF
        const val DEFAULT_MAX_FIELD_LENGTH = 1_048_576
    }
}

/**
 * Streaming RFC-4180 CSV writer that escapes quotes (`""`) and quotes fields containing
 * separators, quote characters, or CR/LF newlines.
 */
class Rfc4180CsvWriter(
    private val writer: Writer,
    private val separator: Char = ',',
    private val quoteChar: Char = '"',
    private val lineEnd: String = "\n",
    private val quoteAll: Boolean = false,
) : Closeable, Flushable {

    fun writeNext(row: Array<String>) {
        writeNext(row.asList())
    }

    fun writeNext(row: List<String>) {
        row.forEachIndexed { index, cell ->
            if (index > 0) {
                writer.append(separator)
            }
            writeField(cell)
        }
        writer.append(lineEnd)
    }

    private fun writeField(value: String) {
        val needsQuoting = quoteAll || value.any { ch ->
            ch == separator || ch == quoteChar || ch == '\n' || ch == '\r'
        }
        if (!needsQuoting) {
            writer.write(value)
            return
        }
        writer.append(quoteChar)
        for (ch in value) {
            if (ch == quoteChar) {
                writer.append(quoteChar)
            }
            writer.append(ch)
        }
        writer.append(quoteChar)
    }

    override fun flush() {
        writer.flush()
    }

    override fun close() {
        writer.close()
    }
}
