package com.openfolio.finance.math

import com.openfolio.finance.model.EngineAssetClass
import com.openfolio.finance.model.EngineTransactionType
import java.math.BigDecimal

/**
 * Asset-class-aware validation for imported / AI-extracted draft transactions.
 * Avoids false math warnings on non-unitized assets (FD, RD, PPF, Cash, House, Vehicle, Loans)
 * and jewellery making-charge premiums.
 */
object DraftMathValidator {

    private val UNIT_MULTIPLICATIVE_TYPES = setOf(
        EngineTransactionType.BUY,
        EngineTransactionType.SELL,
        EngineTransactionType.REINVESTMENT,
        EngineTransactionType.TRANSFER_IN,
        EngineTransactionType.TRANSFER_OUT,
    )

    private val NON_UNITIZED_CLASSES = setOf(
        EngineAssetClass.FD,
        EngineAssetClass.RD,
        EngineAssetClass.PPF,
        EngineAssetClass.EPF,
        EngineAssetClass.CASH,
        EngineAssetClass.HOUSE,
        EngineAssetClass.LAND,
        EngineAssetClass.VEHICLE,
        EngineAssetClass.LOAN,
        EngineAssetClass.CREDIT_CARD,
    )

    fun hasMathMismatch(
        assetClass: EngineAssetClass,
        transactionType: EngineTransactionType,
        quantityRaw: String,
        priceRaw: String,
        netAmountRaw: String,
    ): Boolean {
        if (transactionType !in UNIT_MULTIPLICATIVE_TYPES) return false
        if (assetClass in NON_UNITIZED_CLASSES) return false

        val qty = parseFinancialBigDecimal(quantityRaw)?.abs() ?: return true
        val price = parseFinancialBigDecimal(priceRaw)?.abs() ?: return true
        val net = parseFinancialBigDecimal(netAmountRaw)?.abs() ?: return true

        if (qty <= BigDecimal.ZERO || price <= BigDecimal.ZERO || net <= BigDecimal.ZERO) {
            return false
        }

        val expected = qty.multiply(price)
        val diff = expected.subtract(net).abs()

        // Physical gold/commodities often carry 3% GST + 8-25% making charges
        val tolerancePct = when (assetClass) {
            EngineAssetClass.GOLD, EngineAssetClass.COMMODITY -> BigDecimal("0.35")
            else -> BigDecimal("0.05")
        }
        val tolerance = maxOf(BigDecimal("1.00"), expected.multiply(tolerancePct))
        return diff > tolerance
    }

    fun isFlaggedForReview(
        confidence: Int,
        assetClass: EngineAssetClass,
        transactionType: EngineTransactionType,
        quantityRaw: String,
        priceRaw: String,
        netAmountRaw: String,
        lowConfidenceThreshold: Int = 80,
    ): Boolean {
        if (confidence < lowConfidenceThreshold) return true
        return hasMathMismatch(assetClass, transactionType, quantityRaw, priceRaw, netAmountRaw)
    }

    fun parseFinancialBigDecimal(raw: String?): BigDecimal? {
        if (raw.isNullOrBlank()) return null
        val trimmed = raw.trim()
        val unwrapped = if (trimmed.startsWith("(") && trimmed.endsWith(")") && trimmed.length > 2) {
            "-${trimmed.substring(1, trimmed.length - 1)}"
        } else {
            trimmed
        }
        val cleaned = unwrapped.replace(Regex("[,₹$€£\\s]+"), "")
        if (cleaned.isBlank() ||
            cleaned.equals("NaN", ignoreCase = true) ||
            cleaned.equals("Infinity", ignoreCase = true) ||
            cleaned.equals("-Infinity", ignoreCase = true) ||
            cleaned.equals("+Infinity", ignoreCase = true)
        ) {
            return null
        }
        return runCatching { BigDecimal(cleaned) }.getOrNull()
    }
}
