package com.openfolio.core.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import java.math.BigDecimal
import java.math.RoundingMode

enum class MoneyTextStyle {
    Display,
    Title,
    Body,
}

@Composable
fun MoneyText(
    amount: BigDecimal,
    modifier: Modifier = Modifier,
    style: MoneyTextStyle = MoneyTextStyle.Body,
    showValues: Boolean = true,
    currencyCode: String = "INR",
    color: Color = Color.Unspecified,
    textStyleOverride: TextStyle? = null,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    fitToWidth: Boolean = false,
) {
    val typography = MaterialTheme.typography
    val textStyle = (textStyleOverride ?: when (style) {
        MoneyTextStyle.Display -> typography.displaySmall
        MoneyTextStyle.Title -> typography.titleLarge
        MoneyTextStyle.Body -> typography.bodyLarge
    }).withTabularFigures()

    val displayText = if (showValues) formatCurrency(amount, currencyCode) else "— — —"
    val initialSize = if (textStyle.fontSize != TextUnit.Unspecified) textStyle.fontSize else 16.sp
    var resolvedFontSize by remember(displayText, initialSize, fitToWidth) {
        mutableStateOf(initialSize)
    }

    Text(
        text = displayText,
        modifier = modifier,
        color = color,
        style = if (fitToWidth) textStyle.copy(fontSize = resolvedFontSize) else textStyle,
        maxLines = if (fitToWidth) 1 else maxLines,
        softWrap = !fitToWidth,
        overflow = if (fitToWidth) TextOverflow.Clip else overflow,
        onTextLayout = { layoutResult ->
            if (fitToWidth && layoutResult.didOverflowWidth && resolvedFontSize.value > 10.5f) {
                resolvedFontSize = (resolvedFontSize.value * 0.9f).coerceAtLeast(10.5f).sp
            }
        },
    )
}

fun formatIndianRupees(
    amount: BigDecimal,
): String = formatCurrency(amount, "INR")

fun formatCurrency(
    amount: BigDecimal,
    currencyCode: String = "INR",
): String {
    val code = currencyCode.trim().uppercase().ifBlank { "INR" }
    val rounded = amount.setScale(2, RoundingMode.HALF_UP)
    val absAmount = rounded.abs()
    val plainString = absAmount.toPlainString()
    val parts = plainString.split('.')
    val integerPart = parts[0]
    val fractionPart = if (parts.size > 1) parts[1] else "00"
    val groupedInteger = if (code == "INR") {
        groupIndianDigits(integerPart)
    } else {
        groupInternationalDigits(integerPart)
    }
    val sign = if (rounded.signum() < 0) "-" else ""
    val prefix = currencySymbolFor(code)
    return "$sign$prefix $groupedInteger.$fractionPart"
}

/**
 * Compact currency formatter for chart Y-axis ticks and dense summary indicators
 * (e.g., ₹ 5.2L, ₹ 1.4Cr for INR; $ 12.5K, $ 1.2M for international currencies).
 */
fun formatCompactCurrency(
    amount: BigDecimal,
    currencyCode: String = "INR",
): String {
    val code = currencyCode.trim().uppercase().ifBlank { "INR" }
    val sign = if (amount.signum() < 0) "-" else ""
    val absAmount = amount.abs()
    val symbol = currencySymbolFor(code)

    val (divisor, suffix) = if (code == "INR") {
        when {
            absAmount >= BigDecimal("10000000") -> BigDecimal("10000000") to "Cr"
            absAmount >= BigDecimal("100000") -> BigDecimal("100000") to "L"
            absAmount >= BigDecimal("1000") -> BigDecimal("1000") to "K"
            else -> BigDecimal.ONE to ""
        }
    } else {
        when {
            absAmount >= BigDecimal("1000000000") -> BigDecimal("1000000000") to "B"
            absAmount >= BigDecimal("1000000") -> BigDecimal("1000000") to "M"
            absAmount >= BigDecimal("1000") -> BigDecimal("1000") to "K"
            else -> BigDecimal.ONE to ""
        }
    }

    if (suffix.isEmpty()) {
        val rounded = absAmount.setScale(0, RoundingMode.HALF_UP).toPlainString()
        return "$sign$symbol$rounded"
    }

    val scaled = absAmount.divide(divisor, 1, RoundingMode.HALF_UP)
        .stripTrailingZeros()
        .toPlainString()
    return "$sign$symbol$scaled$suffix"
}

/**
 * High-precision formatter for unit prices / crypto sats so sub-cent unit prices do not collapse to 0.00.
 */
fun formatUnitPrice(
    amount: BigDecimal,
    currencyCode: String = "INR",
): String {
    val absVal = amount.abs()
    if (absVal > BigDecimal.ZERO && absVal < BigDecimal.ONE) {
        val code = currencyCode.trim().uppercase().ifBlank { "INR" }
        val sign = if (amount.signum() < 0) "-" else ""
        val prefix = currencySymbolFor(code)
        val trimmed = absVal.setScale(8, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
        val withMinDecimals = if ('.' in trimmed) {
            val decLen = trimmed.substringAfter('.').length
            if (decLen < 2) "${trimmed}${"0".repeat(2 - decLen)}" else trimmed
        } else {
            "$trimmed.00"
        }
        return "$sign$prefix $withMinDecimals"
    }
    return formatCurrency(amount, currencyCode)
}

fun currencySymbolFor(currencyCode: String): String = when (currencyCode.trim().uppercase()) {
    "INR", "" -> "₹"
    "USD" -> "$"
    "EUR" -> "€"
    "GBP" -> "£"
    "AED" -> "AED"
    "SGD" -> "S$"
    "JPY" -> "¥"
    else -> currencyCode.trim().uppercase()
}

private fun groupInternationalDigits(digits: String): String {
    if (digits.length <= 3) return digits
    return digits.reversed().chunked(3).joinToString(",").reversed()
}

private fun groupIndianDigits(digits: String): String {
    if (digits.length <= 3) return digits

    val firstGroupLength = (digits.length - 3) % 2
    val groups = buildList {
        if (firstGroupLength > 0) add(digits.take(firstGroupLength))
        var index = firstGroupLength
        while (index < digits.length - 3) {
            add(digits.substring(index, index + 2))
            index += 2
        }
        add(digits.takeLast(3))
    }
    return groups.joinToString(",")
}

fun TextStyle.withTabularFigures(): TextStyle =
    copy(fontFeatureSettings = "tnum")
