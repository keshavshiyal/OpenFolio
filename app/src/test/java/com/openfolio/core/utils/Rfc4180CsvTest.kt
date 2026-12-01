package com.openfolio.core.utils

import java.io.StringReader
import java.io.StringWriter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class Rfc4180CsvTest {

    @Test
    fun parsesBasicAndQuotedFieldsWithEscapedQuotesAndEmbeddedNewlines() {
        val csv = """
            Asset,Description,Amount
            "TCS, Ltd","Line 1
            Line ""2"" here","1,234.50"
            INFY,"Plain text",999.00
        """.trimIndent()

        val rows = Rfc4180CsvReader(StringReader(csv)).use { it.readAll() }

        assertEquals(3, rows.size)
        assertEquals(listOf("Asset", "Description", "Amount"), rows[0])
        assertEquals(
            listOf("TCS, Ltd", "Line 1\nLine \"2\" here", "1,234.50"),
            rows[1],
        )
        assertEquals(listOf("INFY", "Plain text", "999.00"), rows[2])
    }

    @Test
    fun handlesCrlfTrailingCommaEmptyFieldsAndUtf8Bom() {
        val csv = "\uFEFFColA,ColB,ColC\r\n,mid,\r\n\"\",\"\",\"\"\r\n"

        val rows = Rfc4180CsvReader(StringReader(csv)).use { it.readAll() }

        assertEquals(3, rows.size)
        assertEquals(listOf("ColA", "ColB", "ColC"), rows[0])
        assertEquals(listOf("", "mid", ""), rows[1])
        assertEquals(listOf("", "", ""), rows[2])
    }

    @Test
    fun returnsNullOnEmptyInputAndPreservesTrailingEmptyCellWithoutNewline() {
        assertNull(Rfc4180CsvReader(StringReader("")).use { it.readNext() })

        val rows = Rfc4180CsvReader(StringReader("A,B,")).use { it.readAll() }
        assertEquals(listOf(listOf("A", "B", "")), rows)
    }

    @Test
    fun writerEscapesSpecialCharactersAndRoundTripsThroughReader() {
        val inputRows = listOf(
            listOf("Asset", "Notes", "Amount"),
            listOf("Acme, Corp", "Said \"Buy\"\nNow", "1234.56"),
            listOf("Simple", "Plain", ""),
        )
        val buffer = StringWriter()
        Rfc4180CsvWriter(buffer).use { writer ->
            inputRows.forEach { writer.writeNext(it) }
        }

        val parsed = Rfc4180CsvReader(StringReader(buffer.toString())).use { it.readAll() }
        assertEquals(inputRows, parsed)
    }

    @Test
    fun supportsCustomSeparatorAndSkipLines() {
        val csv = "Metadata row\nCol1;Col2\n\"A;B\";C"
        val rows = Rfc4180CsvReader(
            reader = StringReader(csv),
            separator = ';',
            skipLines = 1,
        ).use { it.readAll() }

        assertEquals(2, rows.size)
        assertEquals(listOf("Col1", "Col2"), rows[0])
        assertEquals(listOf("A;B", "C"), rows[1])
    }

    @Test
    fun rejectsFieldExceedingMaxFieldLength() {
        val huge = "\"${"a".repeat(20)}\""
        val error = assertThrows(IllegalStateException::class.java) {
            Rfc4180CsvReader(StringReader(huge), maxFieldLength = 10).use { it.readAll() }
        }
        assertEquals("CSV field exceeds maximum allowed length of 10 characters", error.message)
    }
}
