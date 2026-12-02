package com.openfolio.core.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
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
) {
    val typography = MaterialTheme.typography
    val textStyle = when (style) {
        MoneyTextStyle.Display -> typography.displaySmall
        MoneyTextStyle.Title -> typography.titleLarge
        MoneyTextStyle.Body -> typography.bodyLarge
    }

    Text(
        text = if (showValues) formatCurrency(amount, currencyCode) else "— — —",
        modifier = modifier,
        style = textStyle.withTabularFigures(),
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

private fun TextStyle.withTabularFigures(): TextStyle =
    copy(fontFeatureSettings = "tnum")
