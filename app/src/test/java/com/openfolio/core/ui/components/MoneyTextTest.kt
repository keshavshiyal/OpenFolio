package com.openfolio.core.ui.components

import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Test

class MoneyTextTest {
    @Test
    fun formatsRupeesUsingIndianDigitGroupingWithTwoDecimals() {
        assertEquals(
            "₹ 24,58,300.00",
            formatIndianRupees(BigDecimal("2458300")),
        )
    }

    @Test
    fun formatsFractionalAmountsRoundedToTwoDecimals() {
        assertEquals(
            "₹ 1,234.56",
            formatIndianRupees(BigDecimal("1234.56")),
        )
        assertEquals(
            "₹ 1,234.57",
            formatIndianRupees(BigDecimal("1234.567")),
        )
        assertEquals(
            "₹ 1,234.50",
            formatIndianRupees(BigDecimal("1234.5")),
        )
    }

    @Test
    fun formatsNegativeAmountsWithIndianGroupingAndTwoDecimals() {
        assertEquals(
            "-₹ 1,23,456.00",
            formatIndianRupees(BigDecimal("-123456")),
        )
        assertEquals(
            "-₹ 1,23,456.78",
            formatIndianRupees(BigDecimal("-123456.78")),
        )
    }

    @Test
    fun formatsMultiCurrencyAndSubCentCryptoUnitPrices() {
        assertEquals("$ 12,34,567.89".replace("12,34,567.89", "1,234,567.89"), formatCurrency(BigDecimal("1234567.89"), "USD"))
        assertEquals("€ 98,765.40", formatCurrency(BigDecimal("98765.40"), "EUR"))
        assertEquals("£ 1,250.00", formatCurrency(BigDecimal("1250"), "GBP"))
        assertEquals("₹ 0.00015", formatUnitPrice(BigDecimal("0.00015"), "INR"))
        assertEquals("$ 0.0000042", formatUnitPrice(BigDecimal("0.0000042"), "USD"))
    }

    @Test
    fun formatsCompactCurrencyForChartAxes() {
        assertEquals("₹5.2L", formatCompactCurrency(BigDecimal("518717.94"), "INR"))
        assertEquals("₹1.5Cr", formatCompactCurrency(BigDecimal("15000000"), "INR"))
        assertEquals("₹45K", formatCompactCurrency(BigDecimal("45000"), "INR"))
        assertEquals("$1.2M", formatCompactCurrency(BigDecimal("1200000"), "USD"))
        assertEquals("$450K", formatCompactCurrency(BigDecimal("450000"), "USD"))
    }
}
